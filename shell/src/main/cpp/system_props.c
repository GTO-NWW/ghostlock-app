/*
 * system_props —— 系统属性枚举（测试用 JNI）
 *
 * 全程普通 app 权限：只走 bionic 公开的 __system_property_foreach /
 * __system_property_read_callback，不 fork su、不读 /dev/__properties__、
 * 不做任何 root 相关操作。
 *
 * 未对调用方开放的属性（selinux / 分区元数据之类）bionic 会以空 value 回调，
 * 这里标记成 <unreadable>，而不是丢掉，方便判断「读不到」和「不存在」的区别。
 */

#define _GNU_SOURCE

#include <jni.h>

#include <errno.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/system_properties.h>
#include <unistd.h>

#define MAX_ITEMS 16384
#define MAX_BYTES (1024 * 1024)
#define UNREADABLE "<unreadable>"

typedef struct {
    char **items;
    size_t count;
    size_t cap;
    size_t bytes;
    int truncated;
} prop_list;

static void capture_property(void *cookie, const char *name, const char *value, uint32_t serial) {
    (void) serial;
    prop_list *list = (prop_list *) cookie;
    if (list == NULL || name == NULL) {
        return;
    }
    if (list->count >= MAX_ITEMS || list->bytes >= MAX_BYTES) {
        list->truncated = 1;
        return;
    }
    const char *text = (value == NULL || value[0] == '\0') ? UNREADABLE : value;
    size_t need = strlen(name) + strlen(text) + 2;
    char *line = (char *) malloc(need);
    if (line == NULL) {
        list->truncated = 1;
        return;
    }
    snprintf(line, need, "%s=%s", name, text);

    if (list->count == list->cap) {
        size_t cap = list->cap == 0 ? 256 : list->cap * 2;
        char **grown = (char **) realloc(list->items, cap * sizeof(char *));
        if (grown == NULL) {
            free(line);
            list->truncated = 1;
            return;
        }
        list->items = grown;
        list->cap = cap;
    }
    list->items[list->count++] = line;
    list->bytes += need;
}

static void visit_property(const struct prop_info *info, void *cookie) {
#if __ANDROID_API__ >= 26
    /* 回调版没有长度上限，长 value 也能读全。 */
    __system_property_read_callback(info, capture_property, cookie);
#else
    /* __system_property_read_callback 从 API 26 起才在 bionic 头文件里声明；
     * minSdk 24 时退回 __system_property_read，value 超过 PROP_VALUE_MAX 会被
     * 截断，这里标记 truncated，不静默丢信息。 */
    char name[PROP_NAME_MAX + 1];
    char value[PROP_VALUE_MAX + 1];
    int len = __system_property_read(info, name, value);
    if (len >= PROP_VALUE_MAX) {
        ((prop_list *) cookie)->truncated = 1;
    }
    capture_property(cookie, name, value, 0);
#endif
}

static int compare_line(const void *a, const void *b) {
    return strcmp(*(const char *const *) a, *(const char *const *) b);
}

static void free_list(prop_list *list) {
    for (size_t i = 0; i < list->count; ++i) {
        free(list->items[i]);
    }
    free(list->items);
    memset(list, 0, sizeof(*list));
}

JNIEXPORT jstring JNICALL
Java_com_kmxs_reader_props_SystemProps_nativeReadAll(JNIEnv *env, jclass clazz) {
    (void) clazz;

    prop_list list;
    memset(&list, 0, sizeof(list));

    int status = __system_property_foreach(visit_property, &list);
    if (status != 0) {
        char message[160];
        snprintf(message, sizeof(message),
                 "__system_property_foreach failed: status=%d errno=%d", status, errno);
        free_list(&list);
        return (*env)->NewStringUTF(env, message);
    }

    if (list.count > 1) {
        qsort(list.items, list.count, sizeof(char *), compare_line);
    }

    /* 头部放一段自描述，方便直接贴出来当测试结果 */
    char header[256];
    snprintf(header, sizeof(header),
             "# uid=%d pid=%d abi=%s count=%zu%s\n",
             (int) getuid(), (int) getpid(),
#if defined(__aarch64__)
             "arm64-v8a",
#elif defined(__arm__)
             "armeabi-v7a",
#elif defined(__x86_64__)
             "x86_64",
#elif defined(__i386__)
             "x86",
#else
             "unknown",
#endif
             list.count, list.truncated ? " (truncated)" : "");

    size_t total = strlen(header) + 1;
    for (size_t i = 0; i < list.count; ++i) {
        total += strlen(list.items[i]) + 1;
    }

    char *joined = (char *) malloc(total);
    if (joined == NULL) {
        free_list(&list);
        return (*env)->NewStringUTF(env, "out of memory");
    }
    char *cursor = joined;
    size_t header_len = strlen(header);
    memcpy(cursor, header, header_len);
    cursor += header_len;
    for (size_t i = 0; i < list.count; ++i) {
        size_t len = strlen(list.items[i]);
        memcpy(cursor, list.items[i], len);
        cursor += len;
        *cursor++ = '\n';
    }
    *cursor = '\0';

    jstring result = (*env)->NewStringUTF(env, joined);
    free(joined);
    free_list(&list);
    return result;
}
