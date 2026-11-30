# TODO 备忘（本地）

> 最后更新：2026-11-30 21:40（UTC+8）
> 这是一份工作备忘，不是规范文档；落地后删条目即可。

## 1. 待决策：让 shell（uid 2000）也能拿到 root

### 现状（真机实测，Android 14 / 6.1.138-android14-11 / KMI `android14-6.1`）

| 身份 | `su` | 依据 |
|---|---|---|
| 管理器自己（本 app，uid 10356） | ✅ | `kernel/policy/allowlist.c:264` `is_uid_manager(uid)` 直接 true（`ksu_manager_appid == uid % 100000`） |
| 被授权的 app（allowSu=true） | ✅ | 同文件 allowlist 命中 |
| adb shell / 终端（uid 2000） | ❌ | `allow_shell=0` ⇒ `allowlist.c:269` 短路失效；2000 不在 allowlist；`sucompat.c` 的 execve 钩子第一关 `ksu_is_allow_uid_for_current()` 不过 ⇒ 走原 execve ⇒ 磁盘上没有 `/system/bin/su` ⇒ `sh: su: inaccessible or not found` |

补充事实：

- `ops.cpp:451` 装载时传 `allow_shell=0`；debug 版内核默认是 `true`（`kernel/core/init.c:79`，`#ifdef CONFIG_KSU_DEBUG`），我们显式关掉以对齐发布版。
- `module_param(allow_shell, bool, 0)` 权限为 0 ⇒ **sysfs 里没有该参数**（`/sys/module/kernelsu/parameters/` 只有 `ksu_debug_manager_appid`、`sys_keep_permissive`），运行期改不了，只能重装模块带参。
- 管理面状态屏的「su 已启用」= `KSU_FEATURE_SU_COMPAT`（`ksu.cc:179`），**不等于** shell 能拿 root。
- `shell_su_adb_only`（feature，默认关）：开启后 uid 2000 只有在祖先链上有 adbd / ksu 域进程时才给 root。
- 磁盘上没有 `su` 但管理器能用：`sucompat.c` 拦截 `execve("/system/bin/su")` 换成 `/data/adb/ksud`；`RootShell` 走 `ProcessBuilder("su","-c",…)`（bionic 直接 execve）能命中，mksh 会先 `access()` 判断存在所以显得「没这个命令」。模块页显示「尚未安装模块」= `su -c libksud.so module list` 成功返回空列表。

### 方案

| 方案 | 改动 | 优点 | 代价 |
|---|---|---|---|
| **A. 直接开** | `src/core/attack/ops.cpp:451`：`allow_shell=0` → `allow_shell=1` | 一个词，无需重编 KO | 任何 uid 2000 的进程（adb shell、系统服务漏洞借到 shell uid 的代码）都能 root；无 UI 开关 |
| **B. 运行期参数（建议）** | ① `third_party/kernelsu/ko` 源码照 `sys_keep_permissive` 再加一个 debug-only `module_param`（如 `sys_allow_shell`，`0644`，初始化时写 `allow_shell`）；② 8 个 KO 重编 + `SHA256SUMS`/`README.md` 更新；③ root script 不传 `allow_shell`，改由参数控制；④ 管理面状态屏加开关 → 写 sysfs 参数（需要 root 写，走 `RootShell`） | 用户可开关、默认关，与官方 KernelSU 的「允许 shell 使用 su」一致 | KO 重编（需 Docker）；新增一个跨层触点（KO 参数 ↔ 管理面 UI），要在 `manager-module.md` 记契约 |
| **C. 不动，逐个授权** | 无 | 最安全；终端类 app 有自己的 uid，可在超级用户屏单独授权 | `adb shell`/`su` 命令行用户拿不到 root |

### 决策与验证

- [ ] 用户选方案（A / B / C）
- [ ] 落地后验证：`adb shell su -c id` 输出 `uid=0`；未授权 app 仍拿不到；管理器自己不受影响
- [ ] 若选 B：`make -C src lint-tidy` 0 findings、`:manager:manager:testDebugUnitTest` 通过、真机门禁补一条到 `docs/analysis/device-gates/APP-02.md` 或新建 `APP-03`

## 2. 其他未结项（来自 B3 收尾）

- [ ] **T3 模块往返**：模块页 zip 安装 → 启用/禁用 → 同 boot 生效（当前只验证了列表可读）
- [ ] **`code=137`**：历史偶发（倾向 lmkd），复现时抓 `adb logcat -d | grep -iE "lmkd|kill.*sys.service"`
- [ ] **拆仓**：`third_party/manager` → 独立 `ghostlock-manager` 仓（GPL-3.0 边界），宿主锁提交号
- [ ] `track_throne` 的 pin 只在自建 KO 内：退回 vendored 发布版 KO 则身份机制整体失效（设计选择，需在文档里保持显式）
