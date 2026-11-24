# KernelSU userspace, vendored (v3.3.1)

Source: KernelSU `v3.3.1` (versionCode `32680`), release APK
`KernelSU_v3.3.1_32680-release.apk`, package `me.weishu.kernelsu`.
Release APK sha256: `b4a059ace71de2fa65cc7f12b1c58d55fc23ab25e057ee4230ce779742abe450`.

Extracted unchanged from `lib/arm64-v8a/` of that APK. `SHA256SUMS` pins the two
files; regenerate it whenever the vendored version changes.

## Files

| File | Size | Role |
| --- | --- | --- |
| `libksud.so` | 4,990,848 B | `ksud` userspace CLI. Embeds eight LKM images: `android12-5.10`, `android13-5.10`, `android13-5.15`, `android14-5.15`, `android14-6.1`, `android15-6.6`, `android16-6.12`, `android17-6.18`. Launched as an executable from `nativeLibraryDir`, so it requires `useLegacyPackaging = true`. |
| `libkernelsu.so` | 14,304 B | JNI bridge to the loaded module. Exports `Java_me_weishu_kernelsu_Natives_*`, so the Kotlin binding keeps the `me.weishu.kernelsu.Natives` package and class name. |

`ksud late-load --kmi <androidNN-M.mm> --package-name <appId>` installs the module
image for the running KMI. The module receives the manager appid as the load
parameter `ksu_debug_manager_appid`.

## Licence

The KernelSU kernel module is GPL-2.0 and the userspace is GPL-3.0; these binaries
carry the same terms. The vendored files stay unmodified, and this directory records
the exact upstream version and checksums so the corresponding source can be fetched
from the upstream repository at tag `v3.3.1`.
