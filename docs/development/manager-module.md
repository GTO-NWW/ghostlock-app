# Management surface (`third_party/manager`)

Status: implemented (B3-1); device gate `APP-02` records T1 (identity) and T2 (status/superuser screens) as PASS, module install/toggle still open. Chinese version:
[`manager-module_ZH.md`](manager-module_ZH.md).

The app ships **one APK with two surfaces**: the attack runtime (Apache-2.0) and
the KernelSU management surface (GPL-3.0). This page documents the second one:
where its code lives, how it is built, and which contracts it must not break.

## 1. Why it is a separate build

| Concern | Decision |
| --- | --- |
| Licence boundary | The management surface adapts GPL-3.0 KernelSU userspace (`libksud.so`/`libkernelsu.so` and the `Natives` JNI contract). Keeping it in its own Gradle build makes the boundary a directory boundary: nothing under `third_party/manager` may reference `com.ghostlock.app.*`. |
| JNI identity | `libkernelsu.so` exports `Java_me_weishu_kernelsu_Natives_*` and reads `Natives$Profile` fields by name, so the package/class/field names are fixed even though everything else uses the neutral names. |
| Two repositories | The directory is written so it can be lifted into the `ghostlock-manager` repository unchanged: it has no dependency on the host module, only on AndroidX/Compose artifacts and the vendored libraries the host packages. The one shared file is `gradle/libs.versions.toml` (version metadata only), read by `settings.gradle.kts` through `versionCatalogs`; a standalone repository copies that file and keeps the same `from(files(...))` wiring. |

## 2. Structure

```
third_party/manager/                     included build (GPL-3.0, LICENSE + README)
├── settings.gradle.kts                  repositories + host version catalog + local.properties mirror for sdk.dir
├── build.gradle.kts                     plugin versions from the host catalog (AGP, Kotlin)
└── manager/
    ├── build.gradle.kts                 android library, Compose, consumer R8 rules
    ├── consumer-rules.pro               keeps Natives and Natives$Profile names
    └── src/main/kotlin/
        ├── me/weishu/kernelsu/Natives.kt        JNI bridge (adapted from KernelSU v3.3.1)
        └── com/ghostlock/manager/
            ├── ManagerRepository.kt            status / superuser / module operations
            ├── RootShell.kt                    `su -c` runner for the ksud CLI
            ├── KsuStatus.kt, SuEntry.kt, ModuleEntry.kt
            ├── ManagerStrings.kt               en/zh UI text, owned by the module
            └── ui/ManagerScreen.kt             three tabs
```

## 3. Component and data flow

One authoritative diagram for the management surface (the attack path has its own
diagrams in `docs/development/engineering-standards.md`).

```mermaid
flowchart TD
    UI["ManagerScreen (Compose, 3 tabs)"] --> R["ManagerRepository"]
    R -->|status / superuser| J["me.weishu.kernelsu.Natives (JNI)"]
    J --> K[libkernelsu.so vendored]
    K -->|ioctl on /dev/ksu?| M[kernelsu.ko]
    R -->|modules / install / enable| S["RootShell (`su -c`)"]
    S --> C["libksud.so vendored (ksud CLI)"]
    C --> F[("/data/adb/ksu/modules/**")]
    R --> P["PackageManager"]
    A[":ghostlock GhostlockUI"] -->|route GhostlockScreen.Manager| UI
```

## 4. Ownership and lifetime

| Object | Created by | Owner | Lifetime | Terminal action |
| --- | --- | --- | --- | --- |
| `ManagerRepository` | `GhostlockApp` (`remember(context)`) | the composition | from first frame until the app process ends | dropped with the composition; holds no native resources |
| `Natives` (JNI bridge) | `libkernelsu.so` `JNI_OnLoad` | the process | whole process | none needed |
| `RootShell` | `ManagerRepository` | the repository | per repository | each `su` child is reaped by `Process.waitFor` (killed after 20 s) |
| module install zip | `installModule` | the repository | one operation | deleted in `finally` |
| `libksud.so` handle | `nativeLibraryDir` path | the APK | process | the OS unmaps it |

## 4b. Manager identity (why the app ships its own kernelsu.ko)

The kernel decides who the manager is with `is_manager() = ksu_manager_appid ==
current_uid() % 100000`, and `ksu_manager_appid` has exactly two sources:

1. `crown_manager()` — scans `/data/app` for an APK whose package equals the
   compile-time `KSU_PACKAGE_NAME` **and** whose signature matches the baked
   `KSU_EXPECTED_SIZE`/`KSU_EXPECTED_HASH` (the v3.3.1 release pins both to the
   KernelSU manager).
2. `ksu_debug_manager_appid` — a module parameter that only exists when the
   module is built with `CONFIG_KSU_DEBUG`.

The module inside `libksud.so` is the release build, so it has (2) neither: with
that module an app called `com.sys.service` can never be the manager, and every
supercall (and the `su_compat` redirect) is refused. GhostLock therefore ships its
own `kernelsu.ko` per KMI (`third_party/kernelsu/ko`, built from the KernelSU
v3.3.1 tag with `CONFIG_KSU=m CONFIG_KSU_DEBUG=y`) and the root script:

```
# sys_root.sh (the shell that owns the debug dump) only loads the module
ksud insmod <home>/ko/<kmi>_kernelsu.ko allow_shell=0

# sys_root_tail.sh, a detached worker that *waits* for the module:
echo $(stat -c %u <home>) > /sys/module/kernelsu/parameters/ksu_debug_manager_appid
ksud late-load --kmi <kmi> --package-name <appId>          # userspace stages + manager restart
```

The identity write comes before `late-load`, so it is on disk even when the
manager restart reaps the worker, and it runs on both paths (fresh load and
already-loaded), so a reinstalled app (new uid) repairs its identity on the next
run. `late-load` is skipped only when the module is already loaded **and**
`/system/bin/su` exists (ksud installed the userspace side in this boot). Consequence to
remember: **the management surface works only after a run in the current boot**,
because the module is loaded by the attack, not by the boot image.

Known limitation: `track_throne()` keeps the kernel's idea of the manager aligned
with the compile-time `KSU_PACKAGE_NAME`, so when it runs *after* our write it
invalidates the appid (it sees "manager is uninstalled"). It runs at module init
(already before our write) and again on package add/remove and zygote restarts —
so installing or removing any app, or a soft reboot, drops the identity until the
next attack run re-writes it.

## 4c. When the bridge may be called / `ksu-module-boot`

`libkernelsu.so` resolves `get_info` and its driver descriptor (the `[ksu_driver]`
entry in `/proc/self/fd`) **once per process** and then keeps them. Asked before
the module is loaded, a process reports `version=-1` / `kernelUapi=0` for the rest
of its life — the UI then says "this app is not the manager" although the kernel
identity is fine. Therefore:

- after `KernelSU module loaded` the root script writes the current `boot_id` into
  `<filesDir>/ksu-module-boot`;
- `ManagerRepository` calls `Natives` only when that marker matches the current
  `boot_id`, otherwise it returns `KsuStatus(moduleLoaded = false)` and the screen
  says "KernelSU is not loaded in this boot yet — run the attack once"; the reader is
  `KsuBootMarker` (same module), which `:ghostlock`'s `RootStatus` reuses for the host
  probe (§4d);
- a reboot changes `boot_id`, so the state goes back to "not loaded" by itself.

The descriptor itself is handed out when a process is created, so the real
invariant is stronger: **any process created before the load can never talk to
the kernel**. The management surface therefore runs in its own process
(`ManagerActivity`, `android:process=":manager"`), started when the screen is
opened, and the run's success handler (`GhostlockEffect.RootGranted` in
`GhostlockMainActivity`) drops it (`ActivityManager.killBackgroundProcesses`) so a
peek before the run cannot leave a stale process behind — see §4e. `ksud late-load`'s own `am force-stop` does not replace a
process whose activity is in front — the `Start proc` timestamps in logcat prove
it.

### Screen chrome

The surface owns its own chrome instead of borrowing the host's: `ManagerScreen`
pads itself with `WindowInsets.systemBars` + `imePadding()` (targetSdk 37 draws
edge to edge, so an unpadded header ends up **underneath** the status bar) and
draws its back arrow from `res/drawable/manager_arrow_back.xml` rather than an
icon font or a host resource — the module must stay compilable and themed on its
own (license boundary, `MaterialTheme` only, no Miuix).

## 4d. Root probe and grant entry for the business module

`:drta`'s「设备与权限」page needs one boolean — "is this device rooted" — but `:drta`
must not depend on `:ghostlock`. The answer is GhostLock's own state: root exists only
after a run loaded the module, and it is gone after a reboot. The bridge is therefore a
**live query** of the marker from §4c — `KsuBootMarker` in this module is the single
reader of `<filesDir>/ksu-module-boot` — not a captured snapshot. The「设备环境」step is
not a system permission either: a boolean alone cannot take the user anywhere, so the
same bridge carries a second injection point (`installRootSetup` → `GhostlockMainActivity`),
the surface where the module actually gets loaded:

```mermaid
sequenceDiagram
    participant P as DevicePermissionActivity (:drta)
    participant D as DeviceEnvChecker (:drta)
    participant A as GhostLockApp (:app)
    participant R as RootStatus (:ghostlock)
    participant G as GhostlockMainActivity (:ghostlock)
    participant M as KsuBootMarker (manager)
    participant F as filesDir/ksu-module-boot
    A->>D: installRootProbe { RootStatus.isRooted(this) } (Application.onCreate, once)
    A->>D: installRootSetup { startActivity(GhostlockMainActivity) } (same place, once)
    P->>D: check() (on start, on resume, on「重新检测」)
    D->>R: probe.isRooted()
    R->>M: loadedThisBoot(context)
    M->>F: read marker (2 small files: marker + boot_id)
    R-->>D: true once a run loaded the module this boot
    P->>D: openRootSetup() (「去授权」while not ready)
    D->>G: setup.open() → explicit Intent (NEW_TASK)
    Note over P,G: back after a run loaded the module — onResume re-checks
```

- The probe is installed **once** and re-evaluated on every `check()`; `:drta` re-asks
  on page resume and on its re-check action. No re-installation, no listener plumbing,
  no process restart: the next query after a run answers true even in a process that
  started before the load, and the next query after a reboot answers false.
- `Natives.isSuEnabled()` (the management screen's「Su 兼容」) is deliberately **not** the
  gate: its answer is pinned per process (§4c), so the main process — usually started
  before the run — would report "not rooted" for its whole life.
- Once installed, the answer is not OR-ed with `:drta`'s local `su`-path / `test-keys` /
  `which su` heuristic; that heuristic only runs when nothing was installed (single-module
  debugging, host-JVM tests) or when the probe throws.
- Callers must re-ask, never cache: `:drta` reads it on `Dispatchers.IO`.
- `installRootSetup` fills `DeviceEnvChecker.RootSetup`: the host starts the activity from
  its Application (`FLAG_ACTIVITY_NEW_TASK`) and returns whether the launch happened;
  `:drta` awaits no result and re-`check()`s on resume. Not installed or throwing is
  reported as `false`, and the page shows a toast instead of doing nothing or crashing.
  This is the only place that knows `GhostlockMainActivity` — `:drta` neither depends on
  `:ghostlock` nor spells out its class name.

## 4e. After a successful run: the app's own grant

A run that loads the module makes this app the manager (§4b), so the first entry the
surface should show is the app itself, granted, with a profile that actually means
something. The success path therefore writes the app's own superuser entry: `allowSu`,
root mode **custom** (not a template), with the template skeleton's parameters, while the
log sheet closes. `rootTemplate` is deliberately `null`: the kernel stores the name but
never resolves it, so a template entry would look configured and change nothing.

```mermaid
sequenceDiagram
    participant V as GhostlockViewModel (main process)
    participant A as GhostlockMainActivity
    participant F as filesDir/root-grant-pending
    participant S as RootGrantService (:manager)
    participant K as kernel (setAppProfile / profile cached per process)
    V->>A: RootGranted (run exit code 0)
    A->>A: close the log sheet + toast
    A->>F: markPending (file, not SharedPreferences)
    A->>S: killBackgroundProcesses, then start after a short settle (500 ms)
    S->>K: setAppProfile(own entry)
    K-->>S: true → clear the marker
    Note over S,K: a write that fails (lost kill race, pre-load process) keeps the marker<br/>and ManagerActivity retries when the surface opens
```

| template skeleton (`TemplatesScreen.skeleton()`) | `Natives.Profile` |
| ------------------------------------------------ | ----------------- |
| `namespace: INHERITED` | `namespace = Natives.Namespace.INHERITED` |
| `uid`/`gid` = `ROOT_UID`/`ROOT_GID` | `uid = 0`, `gid = 0` |
| `groups: ["SYSTEM"]` | `groups = [1000]` (via `Groups`) |
| 8 `CAP_*` names | bits `1,2,13,17,19,20,21,23` (via `Capabilities`) |
| `context: "u:r:ksu:s0"` | same |
| `flags: ["NO_NEW_PRIVS"]` | `AppProfileRules.FLAG_NO_NEW_PRIVS` |
| `rules: []` | untouched (`set-sepolicy` is not called) |

Two invariants shape the control flow:

- **The writer has to be a post-load process.** The main process ran the attack, so it
existed before the load and cannot call `Natives` (§4c); the write therefore happens in
`:manager` (`RootGrantService`, plus the retry in `ManagerActivity`).
- **The hand-off is a file** (`<filesDir>/root-grant-pending`), not `SharedPreferences`
(not multi-process safe). Presence means "a grant is owed"; the marker is cleared only
after `setAppProfile` answers true, so a lost race is retried by the next `:manager`
process instead of being dropped.

Every successful run re-marks the entry, i.e. the profile is **overwritten** with these
values each time — a manual edit in the app-profile screen does not survive the next run.
`nonRootUseDefault` and `umountModules` keep the bridge defaults.

## 5. Contracts that must not break

1. `me.weishu.kernelsu.Natives` class name, member names and `Profile` field
   names/types (`consumer-rules.pro` keeps them through R8; the mapping is checked
   in the build). Two details of `Profile` are load-bearing beyond the names,
   because **the JNI allocates the object itself** (`GetMethodID("<init>", "()V")`
   + `NewObject` + `Set<T>Field`):
   - a real `()V` constructor (`constructor() : this("")`, upstream v3.3.1);
     without it `GetMethodID` returns null and CheckJNI aborts on the first
     profile that grants root (`JNI DETECTED ERROR IN APPLICATION: java_object ==
     null in call to GetObjectClass`, inside
     `Java_me_weishu_kernelsu_Natives_getAppProfile`);
   - `groups` / `capabilities` must stay **mutable** (`mutableListOf()`): the JNI
     appends to them through `List.add`, so `emptyList()` throws.
2. Enumeration of the superuser screen needs `QUERY_ALL_PACKAGES` in the host
   manifest: from Android 11 on, `getInstalledApplications` only returns packages
   the caller may see (measured: 3 packages without it, 433 with it on the test
   device). Apps without an allowlist entry are *not* an error — the kernel
   answers `-ENOENT` and the JNI returns the default profile (`allowSu = false`),
   so they must be listed, not skipped.
3. `ksud module list` JSON shape (`userspace/ksud/src/module.rs::list_module`):
   an array of `module.prop` maps with `enabled`/`update`/`remove`/`action` as
   `"true"`/`"false"` strings. Unit-tested in `ModuleEntryTest`.
4. The vendored `libksud.so` and `libkernelsu.so` stay byte-identical
   (`third_party/kernelsu/v3.3.1/SHA256SUMS`); the manager resolves ksud from
   `ApplicationInfo.nativeLibraryDir`, so the host must keep packaging it.
5. The manager identity is the app's own package (`SYS_KSU_PACKAGE` →
   `ksud late-load --package-name`); the management surface assumes the kernel
   already treats this app as the manager (`Natives.isManager`).
6. `com.ghostlock.app.RootStatus.isRooted()` stays the single root answer for hosts
   (§4d); the probe contract it fills is `:drta`'s `DeviceEnvChecker.RootProbe`. The
   「去授权」entry of the same page fills `DeviceEnvChecker.RootSetup`, wired in `:app`
   (`installRootSetup` → `GhostlockMainActivity`).

## 6. Build

```sh
./gradlew :app:assembleDebug          # host + management surface
./gradlew :manager:manager:testDebugUnitTest   # module parsers
```

The included build resolves the Android SDK from its own `local.properties`;
`third_party/manager/settings.gradle.kts` mirrors the host file once when it is
missing (the file is gitignored). `ANDROID_HOME` also works.

## 7. Screens

| Tab | Source | Writes |
| --- | --- | --- |
| Status | `Natives`: version, kernel/manager UAPI, safe mode, late-load, LKM, su compat, umount, SELinux hide; `Os.uname()`; `/sys/fs/selinux/enforce`; module count | read only |
| Superuser | every installed package + `Natives.getAppProfile(pkg, uid).allowSu` (system apps hidden by default, searchable) | `Natives.setAppProfile(...copy(allowSu = …))` |
| Modules | `ksud module list` (JSON), install via SAF picker → `ksud module install`, toggle → `module enable|disable`, uninstall, per-module action | `ksud` CLI |

## 8. Open items

| Item | Note |
| --- | --- |
| `APP-02` device gate | status and superuser screens PASS (see `docs/analysis/device-gates/APP-02.md`); module zip install/toggle inside one boot, and granting root to another app, are still open. |
| T1 identity | the module's own `Natives.isManager` / `su -c 'id -u'` is the cleanest proof that the kernel accepted this app as the manager. |
| Signature binding (T2) | if the kernel also binds the APK signature, `setAppProfile`/module calls will fail and R1 falls back to building our own `.ko`. |
| Repository split | copy this directory into the `ghostlock-manager` repository, replace the local `settings.gradle.kts` with the repo's own, and pin the host dependency to a commit. |
