/*
 * ghostinput —— root 后台触摸注入器（点击 / 滑动）
 *
 * 设计目标：让注入事件在目标 app 看来和「真手指」完全一样。
 *
 * 1) 默认直接写真实触摸屏的 /dev/input/eventX（不是 uinput，也不是 InputManager 注入）。
 *    这样 deviceId / source / InputDevice.descriptor / getVendorId 全都是手机本来的触摸屏，
 *    目标 app 拿不到任何「虚拟设备」线索。
 * 2) 写不进去（个别机型节点被占）才退化成 uinput 虚拟设备，并且把真设备的
 *    name / bus / vid / pid / version / ABS 量程 / INPUT_PROP_DIRECT 全部克隆过去。
 * 3) 事件序列按 MT protocol B 严格拼：SLOT -> TRACKING_ID -> BTN_TOUCH -> 坐标 -> 压力 -> SYN。
 *    压力、TOUCH_MAJOR 都落在设备自己声明的量程内，不用魔数。
 * 4) 人手化：按下保持时间、采样间隔、滑动曲线（ease-out + 弧线）、压力曲线全部带抖动，
 *    不留固定节奏。
 * 5) 同一节点开第二个 fd 只读，实时判断「是不是有真手指按着」——真手指优先，注入让路，
 *    避免出现两根手指抢同一个 slot 的鬼畜轨迹。
 * 6) 常驻 daemon 从 abstract unix socket 收指令，不走 su、不新起进程，
 *    点击从下发到落屏 1~3ms。
 *
 * 坐标一律用 0..1 归一化（相对当前显示方向），旋转映射在 daemon 内完成。
 *
 * 用法：
 *   ghostinput probe
 *   ghostinput daemon [--device /dev/input/eventN] [--force-uinput] [--socket NAME]
 *   ghostinput tap <nx> <ny> [holdMs]
 *   ghostinput swipe <nx1> <ny1> <nx2> <ny2> [durationMs]
 */

#define _GNU_SOURCE

#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <linux/uinput.h>
#include <math.h>
#include <netinet/in.h>
#include <arpa/inet.h>
#include <poll.h>
#include <signal.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/time.h>
#include <sys/types.h>
#include <sys/un.h>
#include <time.h>
#include <unistd.h>

/* 二进制版本，和 ShellAssets.ASSET_REVISION / GhostInput.EXPECTED_VER 一起 +1 */
#define GHOST_VER "12"

#define DEFAULT_SOCKET ".ginput"
#define MAX_DEVICES 48
#define NELEM(a) (sizeof(a) / sizeof((a)[0]))

#ifndef UI_DEV_SETUP
#define UI_DEV_SETUP _IOW(UINPUT_IOCTL_BASE, 3, struct uinput_setup)
#endif

#ifndef INPUT_PROP_MAX
#define INPUT_PROP_MAX 0x1f
#endif

#define BIT_WORDS(bits) (((bits) + 8 * sizeof(unsigned long) - 1) / (8 * sizeof(unsigned long)))
#define TEST_BIT(bit, arr) (((arr)[(bit) / (8 * sizeof(unsigned long))] >> ((bit) % (8 * sizeof(unsigned long)))) & 1UL)

struct devinfo {
    char path[64];
    char name[96];
    char phys[96];
    struct input_id id;
    struct input_absinfo x;
    struct input_absinfo y;
    struct input_absinfo pressure;
    struct input_absinfo touch_major;
    struct input_absinfo abs_x;
    struct input_absinfo abs_y;
    int has_x;
    int has_y;
    int has_abs_x;
    int has_abs_y;
    int has_slot;
    int has_pressure;
    int has_major;
    int has_btn_touch;
    int has_tool_finger;
    int direct;
    int score;
};

static int g_out = -1;
static int g_mon = -1;
static int g_uinput = -1;
static int g_uinput_created;
static int g_created_node = -1;
static int g_forced_uinput;
static int g_verbose;

static struct devinfo g_dev;
static int g_using_real_device;

static volatile sig_atomic_t g_stop;
static volatile sig_atomic_t g_injecting;
static volatile sig_atomic_t g_real_down;
static volatile int g_contact_down;
static volatile long long g_real_down_at;
static int g_contact_x = -1;
static int g_contact_y = -1;
static unsigned long long g_written;
static int g_write_failed;
/* 注入期间回读到的事件数：证明内核到底收没收到我们的 write() */
static unsigned long g_echo_count;


static int g_tracking_id = -1;
/* 抖动半径按量程折算：驱动可能按 1/100 像素报点（max = 屏宽*100-1），
 * 写死 1 个单位就只有 0.01px。这里一律折成「约 1 个屏幕像素」。 */
static int g_unit_x = 1;
static int g_unit_y = 1;
static int g_disp_w;
static int g_disp_h;

static const char *g_sock_name = DEFAULT_SOCKET;
static int g_tcp_port;

/* ---------------------------------------------------------------- utils */

static long long now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (long long)ts.tv_sec * 1000LL + ts.tv_nsec / 1000000LL;
}

static void sleep_us(long long us) {
    struct timespec ts;
    if (us <= 0) {
        return;
    }
    ts.tv_sec = (time_t)(us / 1000000);
    ts.tv_nsec = (long)((us % 1000000) * 1000);
    while (clock_nanosleep(CLOCK_MONOTONIC, 0, &ts, &ts) == EINTR) {
    }
}

static unsigned int g_rng = 0x1234567u;

static void seed_rng(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    g_rng = (unsigned int)(ts.tv_nsec ^ (ts.tv_sec << 13) ^ (getpid() * 2654435761u));
    if (!g_rng) {
        g_rng = 0x9e3779b9u;
    }
}

static unsigned int rnd_u32(void) {
    g_rng ^= g_rng << 13;
    g_rng ^= g_rng >> 17;
    g_rng ^= g_rng << 5;
    return g_rng;
}

static int rnd_i(int lo, int hi);
static void logmsg(const char *fmt, ...);

/* 从 wm size 取分辨率，用来把「像素」换算成驱动单位 */
static void detect_display_size(void) {
    FILE *fp;
    char line[128];
    int w = 0;
    int h = 0;

    if (g_disp_w > 0 && g_disp_h > 0) {
        return;
    }
    fp = popen("wm size 2>/dev/null", "r");
    if (!fp) {
        return;
    }
    while (fgets(line, sizeof(line), fp)) {
        const char *p = strstr(line, "size:");
        if (!p) {
            continue;
        }
        if (sscanf(p + 5, " %dx%d", &w, &h) == 2 && w > 0 && h > 0) {
            break;
        }
    }
    pclose(fp);
    if (w > 0 && h > 0) {
        g_disp_w = w;
        g_disp_h = h;
        logmsg("display %dx%d", w, h);
    }
}

/* 每像素对应多少驱动单位：本机会是 100（驱动按 1/100 像素报点）。
 * 拿不到分辨率就退化成 1，此时坐标按驱动原始值理解。 */
static void compute_unit(void) {
    int w = g_disp_w;
    int h = g_disp_h;

    if (w > 0) {
        g_unit_x = (g_dev.x.maximum + 1) / w;
    }
    if (h > 0) {
        g_unit_y = (g_dev.y.maximum + 1) / h;
    }
    if (g_unit_x < 1) {
        g_unit_x = 1;
    }
    if (g_unit_y < 1) {
        g_unit_y = 1;
    }
    logmsg("unit %d,%d (disp %dx%d)", g_unit_x, g_unit_y, g_disp_w, g_disp_h);
}

static int jitter_x(void) {
    return rnd_i(1, g_unit_x);
}

static int jitter_y(void) {
    return rnd_i(1, g_unit_y);
}

static int rnd_i(int lo, int hi) {
    if (hi <= lo) {
        return lo;
    }
    return lo + (int)(rnd_u32() % (unsigned int)(hi - lo + 1));
}

static double rnd_f(double lo, double hi) {
    double unit = (double)(rnd_u32() & 0xffffff) / (double)0xffffff;
    return lo + (hi - lo) * unit;
}

static int clamp_i(int v, int lo, int hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

static void logmsg(const char *fmt, ...) {
    va_list ap;
    char buf[512];
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    if (g_verbose) {
        fprintf(stderr, "%s\n", buf);
    }
}

/* --------------------------------------------------------------- driver */

static int open_explicit_device(const char *device);
static int setup_forced_uinput(void);
static void drain_monitor(void);
static void detect_display_size(void);

static int emit(int type, int code, int value) {
    struct input_event ev;
    const char *p;
    size_t off = 0;
    ssize_t n;

    if (g_out < 0) {
        return -1;
    }
    memset(&ev, 0, sizeof(ev));
    gettimeofday(&ev.time, NULL);
    ev.type = (uint16_t)type;
    ev.code = (uint16_t)code;
    ev.value = value;
    p = (const char *)&ev;
    while (off < sizeof(ev)) {
        n = write(g_out, p + off, sizeof(ev) - off);
        if (n < 0) {
            if (errno == EINTR) {
                continue;
            }
            g_write_failed = errno ? errno : -1;
            return -1;
        }
        if (n == 0) {
            break;
        }
        off += (size_t)n;
    }
    g_written++;
    return 0;
}

static int emit_syn(void) {
    return emit(EV_SYN, SYN_REPORT, 0);
}

static int next_tracking_id(void) {
    /* 驱动一般从 0 递增；从这里起步，和真手指的值域保持一致 */
    g_tracking_id += 1 + rnd_i(0, 2);
    if (g_tracking_id > 30000) {
        g_tracking_id = rnd_i(40, 400);
    }
    return g_tracking_id;
}

static int axis_value(const struct input_absinfo *info, double ratio, int has_axis) {
    int lo, hi;
    if (!has_axis) {
        return 0;
    }
    lo = info->minimum;
    hi = info->maximum;
    if (hi <= lo) {
        return lo;
    }
    return clamp_i(lo + (int)llround(ratio * (hi - lo)), lo, hi);
}

static int pressure_low(void) {
    if (g_dev.has_pressure) {
        return axis_value(&g_dev.pressure, rnd_f(0.42, 0.52), 1);
    }
    return rnd_i(115, 135);
}

static int pressure_peak(void) {
    if (g_dev.has_pressure) {
        return axis_value(&g_dev.pressure, rnd_f(0.66, 0.82), 1);
    }
    return rnd_i(175, 215);
}

static int touch_major(void) {
    if (g_dev.has_major) {
        return axis_value(&g_dev.touch_major, rnd_f(0.22, 0.34), 1);
    }
    return rnd_i(5, 9);
}

/* 坐标是屏幕像素：乘上每像素单位后夹到量程内 */
static void map_point(int dx, int dy, int *px, int *py) {
    *px = clamp_i((int)((long long)dx * g_unit_x), g_dev.x.minimum + g_unit_x,
                  g_dev.x.maximum - g_unit_x);
    *py = clamp_i((int)((long long)dy * g_unit_y), g_dev.y.minimum + g_unit_y,
                  g_dev.y.maximum - g_unit_y);
}

static int ptr_span_x(void) {
    return g_dev.x.maximum - g_dev.x.minimum;
}

/* ---------------------------------------------------------- 触摸事件序列 */

static void contact_down(int px, int py) {
    int major = touch_major();
    if (g_dev.has_slot) {
        emit(EV_ABS, ABS_MT_SLOT, 0);
    }
    emit(EV_KEY, BTN_TOUCH, 1);
    if (g_dev.has_tool_finger) {
        emit(EV_KEY, BTN_TOOL_FINGER, 1);
    }
    emit(EV_ABS, ABS_MT_TRACKING_ID, next_tracking_id());
    if (g_dev.has_abs_x) {
        emit(EV_ABS, ABS_X, px);
    }
    if (g_dev.has_abs_y) {
        emit(EV_ABS, ABS_Y, py);
    }
    emit(EV_ABS, ABS_MT_POSITION_X, px);
    emit(EV_ABS, ABS_MT_POSITION_Y, py);
    emit(EV_ABS, ABS_MT_PRESSURE, pressure_low());
    emit(EV_ABS, ABS_MT_TOUCH_MAJOR, major);
    emit(EV_ABS, ABS_MT_WIDTH_MAJOR, major + rnd_i(0, 2));
    emit_syn();
    g_contact_x = px;
    g_contact_y = py;
    g_contact_down = 1;
}

static void contact_move(int px, int py, int pressure) {
    if (g_dev.has_slot) {
        emit(EV_ABS, ABS_MT_SLOT, 0);
    }
    if (g_dev.has_abs_x) {
        emit(EV_ABS, ABS_X, px);
    }
    if (g_dev.has_abs_y) {
        emit(EV_ABS, ABS_Y, py);
    }
    emit(EV_ABS, ABS_MT_POSITION_X, px);
    emit(EV_ABS, ABS_MT_POSITION_Y, py);
    emit(EV_ABS, ABS_MT_PRESSURE, pressure);
    emit_syn();
    g_contact_x = px;
    g_contact_y = py;
}

static void contact_up(int px, int py) {
    if (g_dev.has_slot) {
        emit(EV_ABS, ABS_MT_SLOT, 0);
    }
    emit(EV_ABS, ABS_MT_POSITION_X, px);
    emit(EV_ABS, ABS_MT_POSITION_Y, py);
    emit(EV_ABS, ABS_MT_TRACKING_ID, -1);
    emit(EV_KEY, BTN_TOUCH, 0);
    if (g_dev.has_tool_finger) {
        emit(EV_KEY, BTN_TOOL_FINGER, 0);
    }
    emit_syn();
    g_contact_down = 0;
}

/* 节点被系统重开后自愈：路径还在就重开，否则就地退化成 uinput */
static int ensure_output(void) {
    int fd;

    if (g_out >= 0) {
        return 0;
    }
    if (g_dev.path[0]) {
        fd = open(g_dev.path, O_RDWR | O_CLOEXEC);
        if (fd >= 0) {
            g_out = fd;
            if (g_mon < 0) {
                g_mon = open(g_dev.path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
            }
            return 0;
        }
    }
    if (setup_forced_uinput() == 0) {
        return 0;
    }
    return -1;
}

/* 注入窗口：窗口内读到的 BTN_TOUCH 都算自己发的 */
static int inject_begin(void) {
    if (ensure_output() < 0) {
        return -1;
    }
    /* 监控 fd 掉了就补一个，否则再也看不到抬起事件 */
    if (g_mon < 0 && g_using_real_device && g_dev.path[0]) {
        g_mon = open(g_dev.path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
        g_real_down = 0;
    }
    /* 抬起事件丢了（驱动丢包 / 监控 fd 重建）时，别把自己永久锁死 */
    if (g_real_down && now_ms() - g_real_down_at > 2500LL) {
        logmsg("real_down stale %lldms, reset", now_ms() - g_real_down_at);
        g_real_down = 0;
    }
    if (g_real_down) {
        return -2;
    }
    if (g_contact_down) {
        return -3;
    }
    g_echo_count = 0;
    g_injecting = 1;
    return 0;
}

static void inject_end(void) {
    /* 等待自己的事件被 InputReader 取走，并在注入窗口内把回读队列排空，
     * 否则那些 BTN_TOUCH 事后会被误判成真手指 */
    sleep_us(rnd_i(28, 55) * 1000LL);
    drain_monitor();
    g_injecting = 0;
}

static void tap_once(int dx, int dy, int hold_ms) {
    int px = 0;
    int py = 0;
    int steps;
    int slice;
    long long until;
    int i;

    map_point(dx, dy, &px, &py);
    if (hold_ms <= 0) {
        hold_ms = rnd_i(46, 92);
    }
    hold_ms = clamp_i(hold_ms, 22, 220);
    logmsg("tap %d,%d -> %d,%d hold=%d", dx, dy, px, py, hold_ms);

    contact_down(px, py);
    /* 按住期间给 1~2 个 ±1px 的抖动，和真人指尖一样不是死点 */
    steps = hold_ms > 90 ? rnd_i(2, 3) : (hold_ms > 45 ? 1 : 0);
    slice = hold_ms / (steps + 1);
    until = now_ms() + hold_ms;
    for (i = 0; i < steps; i++) {
        sleep_us((slice + rnd_i(-4, 4)) * 1000LL);
        contact_move(clamp_i(px + rnd_i(-jitter_x(), jitter_x()),
                             g_dev.x.minimum + 1, g_dev.x.maximum - 1),
                     clamp_i(py + rnd_i(-jitter_y(), jitter_y()),
                             g_dev.y.minimum + 1, g_dev.y.maximum - 1),
                     pressure_low());
    }
    while (now_ms() < until) {
        sleep_us(rnd_i(4, 9) * 1000LL);
    }
    contact_up(px, py);
    g_contact_x = -1;
    g_contact_y = -1;
}

static int tap_result(void) {
    int err = g_write_failed;
    g_write_failed = 0;
    return err;
}

static void swipe_once(int x1, int y1, int x2, int y2, int duration_ms) {
    int sx = 0;
    int sy = 0;
    int ex = 0;
    int ey = 0;
    double arc_amp;
    int steps;
    long long start;
    double pressure_lo;
    double pressure_hi;
    int i;
    int last_x = 0;
    int last_y = 0;

    map_point(x1, y1, &sx, &sy);
    map_point(x2, y2, &ex, &ey);
    duration_ms = clamp_i(duration_ms, 60, 1800);
    logmsg("swipe %d,%d -> %d,%d dur=%d", sx, sy, ex, ey, duration_ms);

    steps = clamp_i(duration_ms / 9, 6, 42);
    /* 弧线幅度：真人滑动基本不是直线 */
    arc_amp = rnd_f(0.004, 0.014) * (double)ptr_span_x() * (rnd_i(0, 1) ? 1.0 : -1.0);
    pressure_lo = (double)pressure_low();
    pressure_hi = (double)pressure_peak();

    contact_down(sx, sy);
    start = now_ms();
    for (i = 1; i <= steps; i++) {
        double t = (double)i / (double)steps;
        /* ease-out：起手快、收尾慢，和甩列表一致 */
        double e = 1.0 - pow(1.0 - t, 3.0);
        double arc = sin(M_PI * t) * arc_amp;
        int px = clamp_i((int)llround((double)sx + ((double)ex - (double)sx) * e + arc),
                         g_dev.x.minimum + 1, g_dev.x.maximum - 1);
        int py = clamp_i((int)llround((double)sy + ((double)ey - (double)sy) * e),
                         g_dev.y.minimum + 1, g_dev.y.maximum - 1);
        double shape = sin(M_PI * t);
        int pressure = (int)llround(pressure_lo + (pressure_hi - pressure_lo) * shape);

        /* 轻微的横向手抖 */
        if (i < steps) {
            px = clamp_i(px + rnd_i(-jitter_x(), jitter_x()),
                         g_dev.x.minimum + 1, g_dev.x.maximum - 1);
            py = clamp_i(py + rnd_i(-jitter_y(), jitter_y()),
                         g_dev.y.minimum + 1, g_dev.y.maximum - 1);
        }
        contact_move(px, py, pressure);
        last_x = px;
        last_y = py;
        sleep_us(((duration_ms * 1000LL) / steps) + rnd_i(-1400, 1400));
    }
    /* 收尾压一下时间，别比声明的 duration 短太多 */
    while (now_ms() - start < duration_ms) {
        sleep_us(rnd_i(3, 7) * 1000LL);
    }
    (void)last_x;
    (void)last_y;
    contact_up(ex, ey);
}

/* ------------------------------------------------------------ 设备发现 */

static int read_name(int fd, char *out, size_t len) {
    memset(out, 0, len);
    if (ioctl(fd, EVIOCGNAME(len - 1), out) < 0) {
        return -1;
    }
    return 0;
}

static int read_phys(int fd, char *out, size_t len) {
    memset(out, 0, len);
    if (ioctl(fd, EVIOCGPHYS(len - 1), out) < 0) {
        return -1;
    }
    return 0;
}

static int read_abs(int fd, int code, struct input_absinfo *info) {
    memset(info, 0, sizeof(*info));
    return ioctl(fd, EVIOCGABS(code), info);
}

static int has_prop(int fd, int prop) {
    unsigned long bits[BIT_WORDS(INPUT_PROP_MAX + 1)];
    memset(bits, 0, sizeof(bits));
    if (ioctl(fd, EVIOCGPROP(sizeof(bits)), bits) < 0) {
        return 0;
    }
    return (int)TEST_BIT(prop, bits);
}

static int has_key(int fd, int code) {
    unsigned long bits[BIT_WORDS(KEY_MAX + 1)];
    memset(bits, 0, sizeof(bits));
    if (ioctl(fd, EVIOCGBIT(EV_KEY, sizeof(bits)), bits) < 0) {
        return 0;
    }
    return (int)TEST_BIT(code, bits);
}

static int has_abs(int fd, int code) {
    unsigned long bits[BIT_WORDS(ABS_MAX + 1)];
    memset(bits, 0, sizeof(bits));
    if (ioctl(fd, EVIOCGBIT(EV_ABS, sizeof(bits)), bits) < 0) {
        return 0;
    }
    return (int)TEST_BIT(code, bits);
}

static int name_looks_like(const char *name, const char *needle) {
    return name && strcasestr(name, needle) != NULL;
}

static int score_device(struct devinfo *d) {
    int score = 0;
    long area;

    if (!d->has_x || !d->has_y) {
        return -1;
    }
    if (d->x.maximum - d->x.minimum < 200 || d->y.maximum - d->y.minimum < 200) {
        return -1;
    }
    if (d->direct) {
        score += 40;
    }
    if (d->has_btn_touch) {
        score += 25;
    }
    if (d->has_slot) {
        score += 15;
    }
    if (d->has_pressure) {
        score += 6;
    }
    if (name_looks_like(d->name, "touch") || name_looks_like(d->name, "ts") ||
        name_looks_like(d->name, "tp") || name_looks_like(d->name, "panel")) {
        score += 12;
    }
    if (name_looks_like(d->name, "suspend") || name_looks_like(d->name, "gpio") ||
        name_looks_like(d->name, "hall") || name_looks_like(d->name, "hover") ||
        name_looks_like(d->name, "virtual") || name_looks_like(d->name, "uinput") ||
        name_looks_like(d->name, "pen")) {
        score -= 22;
    }
    area = (long)(d->x.maximum - d->x.minimum) * (long)(d->y.maximum - d->y.minimum);
    score += (int)(area / 120000L);
    return score;
}

static int probe_devices(struct devinfo *out, int max) {
    char path[64];
    int count = 0;
    int i;

    for (i = 0; i < 64 && count < max; i++) {
        struct devinfo *d;
        int fd;

        snprintf(path, sizeof(path), "/dev/input/event%d", i);
        fd = open(path, O_RDWR | O_CLOEXEC);
        if (fd < 0) {
            continue;
        }
        d = &out[count];
        memset(d, 0, sizeof(*d));
        snprintf(d->path, sizeof(d->path), "%s", path);
        if (read_name(fd, d->name, sizeof(d->name)) < 0) {
            close(fd);
            continue;
        }
        read_phys(fd, d->phys, sizeof(d->phys));
        ioctl(fd, EVIOCGID, &d->id);

        d->has_x = has_abs(fd, ABS_MT_POSITION_X) == 1 || has_abs(fd, ABS_X) == 1;
        d->has_y = has_abs(fd, ABS_MT_POSITION_Y) == 1 || has_abs(fd, ABS_Y) == 1;
        d->has_abs_x = has_abs(fd, ABS_X) == 1;
        d->has_abs_y = has_abs(fd, ABS_Y) == 1;
        d->has_slot = has_abs(fd, ABS_MT_SLOT) == 1;
        d->has_pressure = has_abs(fd, ABS_MT_PRESSURE) == 1;
        d->has_major = has_abs(fd, ABS_MT_TOUCH_MAJOR) == 1;
        d->has_btn_touch = has_key(fd, BTN_TOUCH) == 1;
        d->has_tool_finger = has_key(fd, BTN_TOOL_FINGER) == 1;
        d->direct = has_prop(fd, INPUT_PROP_DIRECT);

        if (has_abs(fd, ABS_MT_POSITION_X) == 1) {
            read_abs(fd, ABS_MT_POSITION_X, &d->x);
        } else {
            read_abs(fd, ABS_X, &d->x);
        }
        if (has_abs(fd, ABS_MT_POSITION_Y) == 1) {
            read_abs(fd, ABS_MT_POSITION_Y, &d->y);
        } else {
            read_abs(fd, ABS_Y, &d->y);
        }
        read_abs(fd, ABS_MT_PRESSURE, &d->pressure);
        read_abs(fd, ABS_MT_TOUCH_MAJOR, &d->touch_major);
        read_abs(fd, ABS_X, &d->abs_x);
        read_abs(fd, ABS_Y, &d->abs_y);

        d->score = score_device(d);
        close(fd);
        if (d->score < 0) {
            continue;
        }
        count++;
    }
    return count;
}

static int pick_device(struct devinfo *best) {
    struct devinfo list[MAX_DEVICES];
    int count = probe_devices(list, MAX_DEVICES);
    int best_score = -1;
    int i;

    for (i = 0; i < count; i++) {
        if (list[i].score > best_score) {
            best_score = list[i].score;
            *best = list[i];
        }
    }
    return best_score >= 0 ? 0 : -1;
}

static int open_best_device(void) {
    if (pick_device(&g_dev) < 0) {
        return -1;
    }
    g_out = open(g_dev.path, O_RDWR | O_CLOEXEC);
    if (g_out < 0) {
        return -1;
    }
    /* 只读 fd 用来看真手指，读和写互不影响 */
    g_mon = open(g_dev.path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
    g_using_real_device = 1;
    return 0;
}

/* ------------------------------------------------------------ uinput 退路 */

static int uinput_axis(int fd, int code, const struct input_absinfo *info) {
    struct uinput_abs_setup setup;
    int lo = info->minimum;
    int hi = info->maximum;

    if (hi <= lo) {
        return 0;
    }
    if (ioctl(fd, UI_SET_ABSBIT, code) < 0) {
        return -1;
    }
    memset(&setup, 0, sizeof(setup));
    setup.code = (uint16_t)code;
    setup.absinfo = *info;
    ioctl(fd, UI_ABS_SETUP, &setup);
    return 0;
}

static int find_node_by_name(const char *name, const char *skip_path) {
    struct devinfo list[MAX_DEVICES];
    int count = probe_devices(list, MAX_DEVICES);
    int i;

    for (i = 0; i < count; i++) {
        if (skip_path && strcmp(list[i].path, skip_path) == 0) {
            continue;
        }
        if (name && strcmp(list[i].name, name) == 0) {
            return atoi(list[i].path + strlen("/dev/input/event"));
        }
    }
    return -1;
}

static int create_uinput(void) {
    struct uinput_setup setup;
    int fd;

    fd = open("/dev/uinput", O_RDWR | O_NONBLOCK | O_CLOEXEC);
    if (fd < 0) {
        fd = open("/dev/input/uinput", O_RDWR | O_NONBLOCK | O_CLOEXEC);
    }
    if (fd < 0) {
        return -1;
    }

    ioctl(fd, UI_SET_EVBIT, EV_SYN);
    ioctl(fd, UI_SET_EVBIT, EV_KEY);
    ioctl(fd, UI_SET_EVBIT, EV_ABS);
    ioctl(fd, UI_SET_PROPBIT, INPUT_PROP_DIRECT);
    ioctl(fd, UI_SET_KEYBIT, BTN_TOUCH);
    if (g_dev.has_tool_finger) {
        ioctl(fd, UI_SET_KEYBIT, BTN_TOOL_FINGER);
    }

    if (uinput_axis(fd, ABS_MT_SLOT, &(struct input_absinfo){.maximum = 9}) < 0) {
        close(fd);
        return -1;
    }
    uinput_axis(fd, ABS_MT_TRACKING_ID, &(struct input_absinfo){.maximum = 65535});
    uinput_axis(fd, ABS_MT_POSITION_X, &g_dev.x);
    uinput_axis(fd, ABS_MT_POSITION_Y, &g_dev.y);
    uinput_axis(fd, ABS_MT_PRESSURE, &g_dev.pressure);
    uinput_axis(fd, ABS_MT_TOUCH_MAJOR, &g_dev.touch_major);
    if (g_dev.pressure.maximum <= g_dev.pressure.minimum) {
        uinput_axis(fd, ABS_MT_PRESSURE, &(struct input_absinfo){.maximum = 255});
    }
    if (g_dev.touch_major.maximum <= g_dev.touch_major.minimum) {
        uinput_axis(fd, ABS_MT_TOUCH_MAJOR, &(struct input_absinfo){.maximum = 31});
    }
    uinput_axis(fd, ABS_X, &g_dev.x);
    uinput_axis(fd, ABS_Y, &g_dev.y);

    memset(&setup, 0, sizeof(setup));
    setup.id = g_dev.id;
    snprintf(setup.name, sizeof(setup.name), "%s", g_dev.name[0] ? g_dev.name : "touchscreen");
    ioctl(fd, UI_DEV_SETUP, &setup);
    if (g_dev.phys[0]) {
        ioctl(fd, UI_SET_PHYS, g_dev.phys);
    }
    if (ioctl(fd, UI_DEV_CREATE) < 0) {
        close(fd);
        return -1;
    }
    g_uinput_created = 1;
    return fd;
}

static int setup_forced_uinput(void) {
    char skip_path[64];

    snprintf(skip_path, sizeof(skip_path), "%s", g_using_real_device ? g_dev.path : "");
    if (g_uinput >= 0) {
        ioctl(g_uinput, UI_DEV_DESTROY);
        close(g_uinput);
        g_uinput = -1;
        g_uinput_created = 0;
    }
    if (!g_dev.id.bustype) {
        g_dev.id.bustype = BUS_VIRTUAL;
    }
    g_uinput = create_uinput();
    if (g_uinput < 0) {
        return -1;
    }
    /* 等 InputReader 认领新节点（按 name 找到新出现的那个节点） */
    sleep_us(420 * 1000LL);
    g_created_node = find_node_by_name(g_dev.name[0] ? g_dev.name : "touchscreen",
                                       skip_path[0] ? skip_path : NULL);
    if (g_created_node < 0) {
        return -1;
    }
    snprintf(g_dev.path, sizeof(g_dev.path), "/dev/input/event%d", g_created_node);
    g_out = open(g_dev.path, O_RDWR | O_CLOEXEC);
    if (g_out < 0) {
        return -1;
    }
    g_mon = open(g_dev.path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
    g_using_real_device = 0;
    g_dev.has_slot = 1;
    if (g_dev.pressure.maximum <= g_dev.pressure.minimum) {
        g_dev.pressure.minimum = 0;
        g_dev.pressure.maximum = 255;
        g_dev.has_pressure = 1;
    }
    if (g_dev.touch_major.maximum <= g_dev.touch_major.minimum) {
        g_dev.touch_major.minimum = 0;
        g_dev.touch_major.maximum = 31;
        g_dev.has_major = 1;
    }
    return 0;
}

static int setup_device(void) {
    int rc;

    if (!g_forced_uinput) {
        if (open_best_device() == 0) {
            /* 试写一条 SYN，确认节点真的能收事件 */
            if (emit_syn() == 0) {
                return 0;
            }
            if (g_out >= 0) {
                close(g_out);
                g_out = -1;
            }
            if (g_mon >= 0) {
                close(g_mon);
                g_mon = -1;
            }
        }
        if (pick_device(&g_dev) < 0) {
            /* 完全没找到触摸屏也要给 uinput 一份量程 */
            memset(&g_dev, 0, sizeof(g_dev));
            g_dev.x.maximum = 1079;
            g_dev.y.maximum = 2399;
            g_dev.id.bustype = BUS_VIRTUAL;
            snprintf(g_dev.name, sizeof(g_dev.name), "touchscreen");
        }
    }
    rc = setup_forced_uinput();
    if (rc < 0) {
        return -1;
    }
    return 0;
}

/* -------------------------------------------------------------- 真手指监控 */

/* 排空监控 fd；只在主循环里调用，不另开线程 */
static void drain_monitor(void) {
    struct input_event ev;

    while (g_mon >= 0) {
        ssize_t n = read(g_mon, &ev, sizeof(ev));

        if (n < 0) {
            if (errno == EINTR) {
                continue;
            }
            /* 非阻塞 fd 读空是常态，只有真错误才认为节点没了 */
            if (errno == EAGAIN || errno == EWOULDBLOCK) {
                return;
            }
            close(g_mon);
            g_mon = -1;
            return;
        }
        if (n == 0) {
            close(g_mon);
            g_mon = -1;
            return;
        }
        if (n != (ssize_t)sizeof(ev)) {
            continue;
        }
        if (g_injecting) {
            /* 注入窗口内的都是自己写的回声，只计数 */
            g_echo_count++;
            continue;
        }
        if (ev.type != EV_KEY || ev.code != BTN_TOUCH) {
            continue;
        }
        if (ev.value) {
            g_real_down = 1;
            g_real_down_at = now_ms();
            /* 真手指接管时，把自己没释放的接触点收干净 */
            g_contact_down = 0;
        } else {
            g_real_down = 0;
        }
    }
}

/* ---------------------------------------------------------------- 指令层 */

struct reply {
    char buf[512];
    int len;
};

static void reply_add(struct reply *r, const char *fmt, ...) {
    va_list ap;
    int n;

    if (r->len >= (int)sizeof(r->buf) - 1) {
        return;
    }
    va_start(ap, fmt);
    n = vsnprintf(r->buf + r->len, sizeof(r->buf) - (size_t)r->len, fmt, ap);
    va_end(ap);
    if (n > 0) {
        r->len += n;
    }
}

static int handle_command(char *line, struct reply *out) {
    char *save = NULL;
    char *cmd = strtok_r(line, " \t\r\n", &save);

    if (!cmd) {
        return 0;
    }

    if (strcmp(cmd, "PING") == 0) {
        reply_add(out, "OK pong\n");
        return 0;
    }
    if (strcmp(cmd, "VER") == 0) {
        reply_add(out, "OK ver=%s\n", GHOST_VER);
        return 0;
    }
    if (strcmp(cmd, "QUIT") == 0) {
        g_stop = 1;
        reply_add(out, "OK bye\n");
        return 1;
    }
    if (strcmp(cmd, "RESET") == 0) {
        g_real_down = 0;
        g_contact_down = 0;
        reply_add(out, "OK reset\n");
        return 0;
    }
    if (strcmp(cmd, "INFO") == 0) {
        reply_add(out, "OK dev=%s name=%s bus=%04x vid=%04x pid=%04x x=[%d,%d] y=[%d,%d] "
                       "slot=%d tool=%d pressure=%d%s ver=%s disp=%dx%d unit=%d,%d real=%d busy=%d",
                  g_dev.path, g_dev.name, g_dev.id.bustype, g_dev.id.vendor, g_dev.id.product,
                  g_dev.x.minimum, g_dev.x.maximum, g_dev.y.minimum, g_dev.y.maximum,
                  g_dev.has_slot, g_dev.has_tool_finger, g_dev.has_pressure,
                  g_using_real_device ? "" : " uinput", GHOST_VER, g_disp_w, g_disp_h,
                  g_unit_x, g_unit_y, g_real_down, g_contact_down);
        reply_add(out, " written=%llu mon=%d\n", g_written, g_mon >= 0);
        return 0;
    }
    if (strcmp(cmd, "TAP") == 0) {
        char *xs = strtok_r(NULL, " \t\r\n", &save);
        char *ys = strtok_r(NULL, " \t\r\n", &save);
        char *hs = strtok_r(NULL, " \t\r\n", &save);
        int hold = hs ? atoi(hs) : 0;
        int rc;

        if (!xs || !ys) {
            reply_add(out, "ERR tap needs x y\n");
            return 0;
        }
        hold = hold > 0 ? hold : rnd_i(46, 92);
        rc = inject_begin();
        if (rc < 0) {
            logmsg("tap busy rc=%d", rc);
            reply_add(out, rc == -2 ? "BUSY finger\n" : (rc == -3 ? "BUSY contact\n" : "ERR nofd\n"));
            return 0;
        }
        tap_once(atoi(xs), atoi(ys), hold);
        {
            int err = tap_result();
            inject_end();
            if (err) {
                reply_add(out, "ERR write %d %s\n", err, strerror(err));
            } else {
                int px = 0;
                int py = 0;
                map_point(atof(xs), atof(ys), &px, &py);
                reply_add(out, "OK tap %d,%d hold=%d echo=%lu\n", px, py, hold, g_echo_count);
            }
        }
        return 0;
    }
    if (strcmp(cmd, "SWIPE") == 0) {
        char *x1 = strtok_r(NULL, " \t\r\n", &save);
        char *y1 = strtok_r(NULL, " \t\r\n", &save);
        char *x2 = strtok_r(NULL, " \t\r\n", &save);
        char *y2 = strtok_r(NULL, " \t\r\n", &save);
        char *ds = strtok_r(NULL, " \t\r\n", &save);
        int dur = ds ? atoi(ds) : 0;
        int rc;

        if (!x1 || !y1 || !x2 || !y2) {
            reply_add(out, "ERR swipe needs x1 y1 x2 y2\n");
            return 0;
        }
        dur = dur > 0 ? dur : rnd_i(240, 480);
        rc = inject_begin();
        if (rc < 0) {
            logmsg("swipe busy rc=%d", rc);
            reply_add(out, rc == -2 ? "BUSY finger\n" : (rc == -3 ? "BUSY contact\n" : "ERR nofd\n"));
            return 0;
        }
        swipe_once(atoi(x1), atoi(y1), atoi(x2), atoi(y2), dur);
        {
            int err = tap_result();
            inject_end();
            if (err) {
                reply_add(out, "ERR write %d %s\n", err, strerror(err));
            } else {
                reply_add(out, "OK swipe %dms echo=%lu\n", dur, g_echo_count);
            }
        }
        return 0;
    }
    if (strcmp(cmd, "DOWN") == 0) {
        char *xs = strtok_r(NULL, " \t\r\n", &save);
        char *ys = strtok_r(NULL, " \t\r\n", &save);
        int px = 0;
        int py = 0;
        int rc;

        if (!xs || !ys) {
            reply_add(out, "ERR down needs x y\n");
            return 0;
        }
        rc = inject_begin();
        if (rc < 0) {
            reply_add(out, rc == -2 ? "BUSY finger\n" : "BUSY contact\n");
            return 0;
        }
        map_point(atoi(xs), atoi(ys), &px, &py);
        contact_down(px, py);
        g_injecting = 0;
        reply_add(out, "OK down %d %d\n", px, py);
        return 0;
    }
    if (strcmp(cmd, "MOVE") == 0) {
        char *xs = strtok_r(NULL, " \t\r\n", &save);
        char *ys = strtok_r(NULL, " \t\r\n", &save);
        int px = 0;
        int py = 0;

        if (!xs || !ys) {
            reply_add(out, "ERR move needs x y\n");
            return 0;
        }
        map_point(atoi(xs), atoi(ys), &px, &py);
        contact_move(px, py, pressure_low());
        reply_add(out, "OK move %d %d\n", px, py);
        return 0;
    }
    if (strcmp(cmd, "UP") == 0) {
        int px = 0;
        int py = 0;
        if (g_contact_x >= 0 && g_contact_y >= 0) {
            px = g_contact_x;
            py = g_contact_y;
        }
        contact_up(px, py);
        g_contact_x = -1;
        g_contact_y = -1;
        reply_add(out, "OK up\n");
        return 0;
    }
    reply_add(out, "ERR unknown %s\n", cmd);
    return 0;
}

static void serve_connection(int client) {
    char buf[1024];
    size_t used = 0;

    for (;;) {
        struct pollfd pfds[2];
        ssize_t n;
        char *line;
        char *nl;
        int r;

        pfds[0].fd = client;
        pfds[0].events = POLLIN;
        pfds[0].revents = 0;
        pfds[1].fd = g_mon;
        pfds[1].events = POLLIN;
        pfds[1].revents = 0;
        r = poll(pfds, g_mon >= 0 ? 2 : 1, 400);
        if (r < 0) {
            if (errno == EINTR) {
                continue;
            }
            return;
        }
        if (r == 0) {
            continue;
        }
        /* 会话期间也要盯真手指，否则一直连着就永远发现不了 */
        if (g_mon >= 0 && (pfds[1].revents & (POLLIN | POLLHUP | POLLERR))) {
            drain_monitor();
        }
        if (!(pfds[0].revents & (POLLIN | POLLHUP | POLLERR))) {
            continue;
        }

        n = read(client, buf + used, sizeof(buf) - used - 1);
        if (n < 0) {
            if (errno == EINTR) {
                continue;
            }
            return;
        }
        if (n == 0) {
            return;
        }
        used += (size_t)n;
        buf[used] = '\0';
        line = buf;
        while ((nl = strchr(line, '\n')) != NULL) {
            struct reply out;
            int quit;

            *nl = '\0';
            out.len = 0;
            out.buf[0] = '\0';
            quit = handle_command(line, &out);
            if (out.len > 0) {
                ssize_t off = 0;
                while (off < out.len) {
                    ssize_t w = write(client, out.buf + off, (size_t)(out.len - off));
                    if (w <= 0) {
                        if (errno == EINTR) {
                            continue;
                        }
                        break;
                    }
                    off += w;
                }
            }
            if (quit) {
                return;
            }
            line = nl + 1;
        }
        used = strlen(line);
        memmove(buf, line, used);
    }
}

static int listen_socket(void) {
    int fd;

    if (g_tcp_port > 0) {
        struct sockaddr_in addr;
        int on = 1;

        fd = socket(AF_INET, SOCK_STREAM | SOCK_CLOEXEC, 0);
        if (fd < 0) {
            return -1;
        }
        setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &on, sizeof(on));
        memset(&addr, 0, sizeof(addr));
        addr.sin_family = AF_INET;
        addr.sin_port = htons((uint16_t)g_tcp_port);
        addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
        if (bind(fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
            int err = errno;
            close(fd);
            errno = err;
            return -1;
        }
        listen(fd, 4);
        return fd;
    }

    {
        struct sockaddr_un addr;

        fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
        if (fd < 0) {
            return -1;
        }
        memset(&addr, 0, sizeof(addr));
        addr.sun_family = AF_UNIX;
        addr.sun_path[0] = '\0';
        snprintf(addr.sun_path + 1, sizeof(addr.sun_path) - 1, "%s", g_sock_name);
        /* 上次残留的同名 abstract socket 先清掉 */
        connect(fd, (struct sockaddr *)&addr, sizeof(addr));
        close(fd);
        fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
        if (fd < 0) {
            return -1;
        }
        if (bind(fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
            int err = errno;
            close(fd);
            errno = err;
            return -1;
        }
        listen(fd, 4);
        return fd;
    }
}

static void on_signal(int sig) {
    (void)sig;
    g_stop = 1;
}

static int run_daemon(void) {
    int server;
    char wanted[64];

    signal(SIGPIPE, SIG_IGN);
    signal(SIGTERM, on_signal);
    signal(SIGINT, on_signal);
    signal(SIGHUP, SIG_IGN);

    snprintf(wanted, sizeof(wanted), "%s", g_dev.path);
    if (wanted[0]) {
        if (open_explicit_device(wanted) < 0) {
            fprintf(stderr, "open %s failed: %s\n", wanted, strerror(errno));
            return 4;
        }
    } else if (setup_device() < 0) {
        fprintf(stderr, "device setup failed: %s\n", strerror(errno));
        return 2;
    }
    g_tracking_id = rnd_i(60, 900);
    detect_display_size();
    compute_unit();
    /* 起 daemon 时可能正有真手指按着，先把残留状态读进来 */
    drain_monitor();

    server = listen_socket();
    if (server < 0) {
        fprintf(stderr, "listen failed: %s\n", strerror(errno));
        return 3;
    }
    fprintf(stderr, "ready pid=%d endpoint=%s dev=%s name=%s%s\n", getpid(),
            g_tcp_port > 0 ? "tcp" : "unix", g_dev.path, g_dev.name,
            g_using_real_device ? "" : " (uinput)");

    while (!g_stop) {
        struct pollfd pfds[2];
        int r;

        pfds[0].fd = server;
        pfds[0].events = POLLIN;
        pfds[0].revents = 0;
        pfds[1].fd = g_mon;
        pfds[1].events = POLLIN;
        pfds[1].revents = 0;
        r = poll(pfds, g_mon >= 0 ? 2 : 1, 200);
        if (r <= 0) {
            continue;
        }
        if (pfds[0].revents & POLLIN) {
            int client = accept4(server, NULL, NULL, SOCK_CLOEXEC);
            if (client >= 0) {
                serve_connection(client);
                close(client);
            }
        }
        if (g_mon >= 0 && (pfds[1].revents & (POLLIN | POLLHUP | POLLERR))) {
            drain_monitor();
        }
    }

    if (g_uinput_created) {
        ioctl(g_uinput, UI_DEV_DESTROY);
        close(g_uinput);
    }
    if (g_out >= 0) {
        close(g_out);
    }
    if (g_mon >= 0) {
        close(g_mon);
    }
    close(server);
    return 0;
}

static void print_device(const struct devinfo *d) {
    printf("%s score=%d direct=%d btn_touch=%d slot=%d pressure=%d name=\"%s\" "
           "x=[%d,%d] y=[%d,%d] bus=%04x vid=%04x pid=%04x\n",
           d->path, d->score, d->direct, d->has_btn_touch, d->has_slot, d->has_pressure, d->name,
           d->x.minimum, d->x.maximum, d->y.minimum, d->y.maximum,
           d->id.bustype, d->id.vendor, d->id.product);
}

static int run_probe(void) {
    struct devinfo list[MAX_DEVICES];
    int count = probe_devices(list, MAX_DEVICES);
    int best = -1;
    int i;

    for (i = 0; i < count; i++) {
        print_device(&list[i]);
        if (best < 0 || list[i].score > list[best].score) {
            best = i;
        }
    }
    if (best >= 0) {
        printf("best=%s\n", list[best].path);
    } else {
        printf("best=none\n");
    }
    return best >= 0 ? 0 : 1;
}

/* 显式指定节点（调试/校准用），不做发现也不退化 */
static int open_explicit_device(const char *device) {
    int fd;

    fd = open(device, O_RDWR | O_CLOEXEC);
    if (fd < 0) {
        return -1;
    }
    memset(&g_dev, 0, sizeof(g_dev));
    snprintf(g_dev.path, sizeof(g_dev.path), "%s", device);
    if (read_name(fd, g_dev.name, sizeof(g_dev.name)) < 0) {
        snprintf(g_dev.name, sizeof(g_dev.name), "touchscreen");
    }
    read_phys(fd, g_dev.phys, sizeof(g_dev.phys));
    ioctl(fd, EVIOCGID, &g_dev.id);
    read_abs(fd, ABS_MT_POSITION_X, &g_dev.x);
    read_abs(fd, ABS_MT_POSITION_Y, &g_dev.y);
    read_abs(fd, ABS_MT_PRESSURE, &g_dev.pressure);
    read_abs(fd, ABS_MT_TOUCH_MAJOR, &g_dev.touch_major);
    if (g_dev.x.maximum <= g_dev.x.minimum) {
        read_abs(fd, ABS_X, &g_dev.x);
    }
    if (g_dev.y.maximum <= g_dev.y.minimum) {
        read_abs(fd, ABS_Y, &g_dev.y);
    }
    g_dev.has_slot = has_abs(fd, ABS_MT_SLOT);
    g_dev.has_pressure = has_abs(fd, ABS_MT_PRESSURE);
    g_dev.has_major = has_abs(fd, ABS_MT_TOUCH_MAJOR);
    g_dev.has_btn_touch = has_key(fd, BTN_TOUCH);
    g_dev.has_tool_finger = has_key(fd, BTN_TOOL_FINGER);
    g_dev.has_abs_x = has_abs(fd, ABS_X);
    g_dev.has_abs_y = has_abs(fd, ABS_Y);
    close(fd);
    if (g_dev.x.maximum <= g_dev.x.minimum || g_dev.y.maximum <= g_dev.y.minimum) {
        return -1;
    }
    g_dev.has_x = 1;
    g_dev.has_y = 1;
    if (!g_dev.has_pressure) {
        g_dev.pressure.maximum = 255;
        g_dev.has_pressure = 1;
    }
    if (!g_dev.has_major) {
        g_dev.touch_major.maximum = 31;
    }
    g_out = open(device, O_RDWR | O_CLOEXEC);
    if (g_out < 0) {
        return -1;
    }
    g_mon = open(device, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
    g_using_real_device = 1;
    return 0;
}

static int run_once(int argc, char **argv) {
    const char *mode = argv[1];
    int pos[4] = {0, 0, 0, 0};
    int got = 0;
    int extra = 0;
    int i;

    for (i = 2; i < argc && got < 4; i++) {
        if (argv[i][0] == '-') {
            if (strcmp(argv[i], "--device") == 0 || strcmp(argv[i], "--socket") == 0) {
                i++;
            }
            continue;
        }
        pos[got++] = atoi(argv[i]);
    }
    if (got < 2) {
        fprintf(stderr, "usage: %s %s x y [ms]\n", argv[0], mode);
        return 2;
    }
    if (argc > 2 && argv[argc - 1][0] != '-') {
        extra = atoi(argv[argc - 1]);
    }
    if (strcmp(mode, "swipe") == 0 && got < 4) {
        fprintf(stderr, "usage: %s swipe x1 y1 x2 y2 [ms]\n", argv[0]);
        return 2;
    }

    signal(SIGPIPE, SIG_IGN);
    if (g_dev.path[0]) {
        char wanted[64];
        snprintf(wanted, sizeof(wanted), "%s", g_dev.path);
        if (open_explicit_device(wanted) < 0) {
            fprintf(stderr, "open %s failed\n", wanted);
            return 2;
        }
    } else if (setup_device() < 0) {
        fprintf(stderr, "setup failed: %s\n", strerror(errno));
        return 2;
    }
    g_tracking_id = rnd_i(60, 900);
    detect_display_size();
    compute_unit();
    g_injecting = 1;
    if (strcmp(mode, "swipe") == 0) {
        swipe_once(pos[0], pos[1], pos[2], pos[3], extra);
    } else {
        tap_once(pos[0], pos[1], extra);
    }
    sleep_us(40 * 1000LL);
    drain_monitor();
    g_injecting = 0;
    printf("dev=%s name=%s x=[%d,%d] y=[%d,%d] write_err=%d echo=%lu\n",
           g_dev.path, g_dev.name, g_dev.x.minimum, g_dev.x.maximum,
           g_dev.y.minimum, g_dev.y.maximum, g_write_failed, g_echo_count);
    if (g_uinput_created) {
        sleep_us(120 * 1000LL);
        ioctl(g_uinput, UI_DEV_DESTROY);
        close(g_uinput);
    }
    close(g_out);
    if (g_mon >= 0) {
        close(g_mon);
    }
    return 0;
}

static void usage(const char *self) {
    fprintf(stderr,
            "usage:\n"
            "  %s probe\n"
            "  %s daemon [--device PATH] [--force-uinput] [--socket NAME] [--tcp PORT] [-v]\n"
            "  %s tap <x> <y> [holdMs]        # 屏幕像素\n"
            "  %s swipe <x1> <y1> <x2> <y2> [durationMs]\n",
            self, self, self, self);
}

int main(int argc, char **argv) {
    int i;
    const char *device = NULL;

    if (argc < 2) {
        usage(argv[0]);
        return 2;
    }
    seed_rng();

    for (i = 2; i < argc; i++) {
        if (strcmp(argv[i], "--force-uinput") == 0) {
            g_forced_uinput = 1;
        } else if (strcmp(argv[i], "-v") == 0 || strcmp(argv[i], "--verbose") == 0) {
            g_verbose = 1;
        } else if (strcmp(argv[i], "--socket") == 0 && i + 1 < argc) {
            g_sock_name = argv[++i];
        } else if (strcmp(argv[i], "--tcp") == 0 && i + 1 < argc) {
            g_tcp_port = atoi(argv[++i]);

        } else if (strcmp(argv[i], "--device") == 0 && i + 1 < argc) {
            device = argv[++i];
        }
    }

    if (strcmp(argv[1], "probe") == 0) {
        return run_probe();
    }
    if (device) {
        snprintf(g_dev.path, sizeof(g_dev.path), "%s", device);
    }

    if (strcmp(argv[1], "tap") == 0 || strcmp(argv[1], "swipe") == 0) {
        return run_once(argc, argv);
    }
    if (strcmp(argv[1], "daemon") != 0) {
        usage(argv[0]);
        return 2;
    }
    return run_daemon();
}
