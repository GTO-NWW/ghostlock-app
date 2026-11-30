# GhostLock-App

[中文](README_ZH.md)

GhostLock uses CVE-2026-43499 to gain temporary root on supported Android kernels and load KernelSU.

## Use the app

1. Install the GhostLock APK and open it.
2. Check that your kernel is supported, then tap **Run**.

GhostLock ships the KernelSU userspace it needs (`libksud.so` + `libkernelsu.so`, KernelSU v3.3.1), so no separate manager APK is required: `ksud late-load --package-name <this app>` makes this app the manager the kernel reports, and the automatic restart after loading reopens GhostLock instead of another manager.

**Management surface.** The main screen has a **KernelSU manager** entry with three tabs: status (versions, UAPI match, SELinux, safe mode, late/lkm mode), superuser grants (per installed app), and modules (install a zip, enable/disable, uninstall, run a module action). It is the same kernel state the upstream manager shows, in reduced form. Code and licence notes: [docs/development/manager-module.md](docs/development/manager-module.md).

Support requires an exact `uname -r` match. Check the [supported devices](docs/kernel_profiles/SUPPORTED_DEVICES.md) for your kernel build.

If Shizuku is enabled, start it with ADB before running GhostLock. Tap GhostLock's status card to grant access.

Without root, W1/W2 still grant uid 0 to the attack's child process, but no kernel module is loaded. The vendored `libksud.so` covers all eight KMI flavours shipped by KernelSU v3.3.1 (`12-5.10` … `17-6.18`), so the same APK works across the supported kernels.

## Licences

The app (attack runtime, profile pipeline, extractor) is Apache-2.0. The management surface under `third_party/manager` adapts GPL-3.0 KernelSU code and keeps its own `LICENSE`; approved module binaries are vendored under `third_party/kernelsu/` with `SHA256SUMS`.

## Add a kernel profile

You can import a profile without rebuilding the app:

- **Parse OTA link** accepts a full OTA ZIP URL.
- **Parse local image** accepts `boot.img` and an optional `xbl_config.img`.
- **Import offsets.conf (v2)** accepts a HOCON profile. **Import offsets.json (v1)** converts an older JSON report in the app.

Extractor output is an unverified candidate. The app checks missing or invalid fields before execution. Generating a profile does not prove device support. See the [porting guide](docs/kernel_profiles/README.md) for validation and built-in registration.

See the [MediaTek guide](docs/kernel_profiles/MEDIATEK.md) for image-based address recovery and the rooted-device fallback.

## Command-line tools

<details>
<summary>Run the native binary with an exported profile</summary>

Requires the Android NDK, `make`, Gradle, and ADB. An adb shell run skips the app's seccomp bypass stage.

```sh
make -C src ghostlock
./gradlew exportKernelProfiles
adb push build/native/ghostlock /data/local/tmp/ghostlock
adb push "build/kernel-profiles/<release>.bin" /data/local/tmp/profile.bin
adb shell chmod 755 /data/local/tmp/ghostlock
adb shell /data/local/tmp/ghostlock --load-prebuilt-profile /data/local/tmp/profile.bin
```

</details>

<details>
<summary>Build and run the offset extractor</summary>

Requires Rust. The extractor accepts a boot image, a full OTA ZIP, or an HTTP(S) URL.

```sh
(cd tools/extract_rs && cargo build --release)
build/extract/release/ghostlock-extract boot.img --xbl-config xbl_config.img --format conf --out profile.conf
build/extract/release/ghostlock-extract OTA.zip --format conf --out profile.conf
```

Import `profile.conf` in the app. Omit `--xbl-config` if you do not have that image. The extractor rejects a patched `remove_waiter()` with exit code `6`.

</details>

## Reference

- [Profile schema](docs/kernel_profiles/PROFILE_SCHEMA.md) and [execution defaults](docs/kernel_profiles/defaults.md)
- [Native core](src/core/README.md)
- [Add a component](docs/development/adding-a-component.md), [engineering rules](docs/development/engineering-standards.md), and [writing rules](docs/development/documentation-standards.md)

## Credits and license

Licensed under [Apache License 2.0](LICENSE). Based on:

- [NebuSec/CyberMeowfia](https://github.com/NebuSec/CyberMeowfia)
- [JoinChang/ghostlock-oneplus](https://github.com/JoinChang/ghostlock-oneplus)
- [x-spy/CVE-2026-43499-popsicle](https://github.com/x-spy/CVE-2026-43499-popsicle)
