# ghostlock-manager

KernelSU management surface for the GhostLock app, GPL-3.0.

- Upstream: <https://github.com/tiann/KernelSU> tag `v3.3.1`, commit
  `0c0fdb960178fa12d80d6cbcfdcb6ad8be6a865d`.
- Vendored binaries live in the host repository under
  `third_party/kernelsu/v3.3.1/arm64-v8a/` (`libkernelsu.so` JNI bridge,
  `libksud.so` CLI). The library resolves `libksud.so` from
  `ApplicationInfo.nativeLibraryDir`, so the host app must package it.
- Adapted from upstream (GPL-3.0, see LICENSE):

| File | Origin | Change |
| --- | --- | --- |
| `manager/src/main/kotlin/me/weishu/kernelsu/Natives.kt` | `manager/app/src/main/java/me/weishu/kernelsu/Natives.kt` | trimmed to what the three screens use; `Parcelable`/`Serializable`/Compose annotations dropped; class name and `Profile` field names kept verbatim because `libkernelsu.so` binds them by name |
| module list JSON, `ksud` CLI shape | `userspace/ksud/src/module.rs`, `cli.rs` | re-implemented in Kotlin (`ksud module list` emits a JSON array of `module.prop` maps plus `enabled`/`update`/`remove`/`action`) |

Everything else in this module is original code for GhostLock.

## Why a separate build

The management surface carries the GPL-3.0 userspace and its JNI bridge; the
attack side stays Apache-2.0. Keeping it an included build makes the licence
boundary a directory boundary: nothing here may reference `com.ghostlock.app.*`.
The source names of the two vendored libraries cannot be renamed (JNI export
names and the module's own identity), which is why the neutral naming pass (L2)
stops at the file level.
