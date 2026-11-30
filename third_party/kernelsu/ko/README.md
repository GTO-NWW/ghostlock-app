# kernelsu.ko (our builds)

One module per KMI, built from the KernelSU **v3.3.1** tag (`0c0fdb96`) with
`CONFIG_KSU=m CONFIG_KSU_DEBUG=y`.

## Why not the module inside `libksud.so`

The release module identifies the manager at build time:

- `KSU_PACKAGE_NAME ?= me.weishu.kernelsu` and the manager signature
  `KSU_EXPECTED_SIZE=0x033b` / `KSU_EXPECTED_HASH=c371061b…` are compiled in, and
  `crown_manager()` only crowns an APK that matches both;
- `ksu_debug_manager_appid` (the runtime override) exists **only** when
  `CONFIG_KSU_DEBUG=y`, and the release build does not set it.

So an app with its own applicationId can never be the manager with the released
module, and without manager identity every supercall (`Natives`) and the
`su_compat` redirect of `/system/bin/su` are refused. Our builds keep the debug
parameter, so the root script can name the manager at runtime:

```
echo $(stat -c %u "$HOME_DIR") > /sys/module/kernelsu/parameters/ksu_debug_manager_appid
```

Debug mode adds the parameter and some `pr_info` logging; nothing else in the
module changes.

## Build

```sh
git clone --depth 1 --branch v3.3.1 https://github.com/tiann/KernelSU /tmp/kernelsu-src
for kmi in android12-5.10 android13-5.10 android13-5.15 android14-5.15 \
           android14-6.1 android15-6.6 android16-6.12 android17-6.18; do
  docker pull "ghcr.io/ylarod/ddk-min:${kmi}-20260828"
  cp -a /tmp/kernelsu-src "/tmp/ko-build/$kmi"
  docker run --rm --privileged -v "/tmp/ko-build/$kmi":/src -w /src/kernel \
    "ghcr.io/ylarod/ddk-min:${kmi}-20260828" \
    bash -lc 'CONFIG_KSU=m CONFIG_KSU_DEBUG=y CC=clang make'
  llvm-strip --strip-debug -o "${kmi}_kernelsu.ko" "/tmp/ko-build/$kmi/kernel/kernelsu.ko"
  rm -rf "/tmp/ko-build/$kmi"
done
```

Verified with `strings kernelsu.ko | grep ksu_debug_manager_appid` (3 hits; the
release module has 0) and size parity with the release modules (416 KB vs 413 KB
for `android14-6.1`). `SHA256SUMS` pins what is shipped.

## Patches

Our builds carry two extra patches (both inside `CONFIG_KSU_DEBUG`, so the
release module is untouched).

### `sys_keep_permissive`

- `kernel/manager/apk_sign.c`: `module_param(sys_keep_permissive, int, 0400)`
- `kernel/core/init.c`: the late-load branch ends with `setenforce(true)`, which
  runs *after* the module becomes visible in `/sys/module` and before any
  userspace write. In that state the root script (`u:r:kernel:s0`) cannot create
  files in the app data dir, cannot pass the `access(2)` check on the debug
  parameter, and cannot even exec toybox applets — the identity write, the dump
  and the whole `ksud late-load` userspace stage were silently skipped
  (`... Permission denied` in APP-01 runs 111034/104047). With
  `sys_keep_permissive=1` the module defers the flip to the root script, which
  restores enforcing (`echo 1 > /sys/fs/selinux/enforce`) once the identity, the
  module load and the userspace stages are done.

Loading therefore uses:

```sh
ksud insmod <ko> allow_shell=0 sys_keep_permissive=1
```

### Pin the debug manager appid

`track_throne()` scans `/data/system/packages.list` at late-load init and on every
package-list event, and it knows only the build-time `KSU_PACKAGE_NAME`
(`me.weishu.kernelsu`). With the runtime appid written by the root script two
things went wrong (APP-01 run 114825):

- the scan compares the package it found against `ksu_get_manager_appid()`, sees a
  different uid and **invalidates** the identity (`manager uid changed, invalidate
  it!`) — after that every supercall returns 0, so the management surface reports
  `UAPI 0 / 5` and "this app is not the manager";
- with the official manager app installed, `crown_manager()` re-crowns *its* uid.

`kernel/manager/throne_tracker.c` therefore stands down once the appid is pinned:

```c
#ifdef CONFIG_KSU_DEBUG
    if (ksu_debug_manager_appid >= 0) {
        pr_info("debug manager appid %d pinned, skip throne scan\n", ksu_debug_manager_appid);
        goto prune;
    }
#endif
```

Pinned = written once by the root script; `-1` (not yet written) keeps the stock
behaviour, so the first scan after `insmod` still runs normally.

## How the app uses them

1. `:app` copies the KO matching `uname -r` into `<filesDir>/ko/` and passes
   `SYS_KSU_KO_DIR` to the native runtime (`KernelModules.kt`).
2. The root script runs `ksud insmod <dir>/<kmi>_kernelsu.ko allow_shell=0 sys_keep_permissive=1`, then
   `ksud late-load` (module already present → only the userspace stages and the
   manager restart) and finally writes the manager appid parameter.
3. No KO for the KMI, or a failed `insmod` → `late-load` loads the embedded
   release module; the log then says `manager appid unavailable` and only the
   management surface degrades (the attack itself is unaffected).
