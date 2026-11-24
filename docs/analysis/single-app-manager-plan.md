[简体中文](single-app-manager-plan_ZH.md) | English

# Single-app manager plan (2026-11-24)

## Current state and baseline

- Baseline commit `f44fa12a` on `main`. Implementation branch: `very-not-stable-dev`.
- This build is a new app: no released APK exists, so identity choices carry no migration cost.
  `com.ghostlock.app` is only the current development name, not a compatibility contract.
- GhostLock is one of two APKs today. It borrows `libksud.so` from an installed
  KernelSU-family manager (`data/ManagerScanner.kt`, `AndroidGhostlockRepository.kt:1035`)
  and the root script runs `"$KSUD" late-load --kmi "${AVER}-${KVER}"`
  (`src/core/attack/ops.cpp:395-398`).
- The manager owns the resulting root: after late-load, `su` grants are decided by the
  manager identity the module holds, not by GhostLock. GhostLock only probes
  `su -c 'id -u'` once (`src/core/session/handoff_probe.cpp:69-84`).
- LKM root is per boot. No component re-runs the attack after a reboot
  (`AndroidManifest.xml` has no boot receiver).
- Coverage baseline: 79 release profiles in `assets/kernel_profiles/index.conf`, 80 device
  rows in `docs/kernel_profiles/SUPPORTED_DEVICES.md`, three middleware routes, 22 profiles
  with `kernel_phys_*`, one usable backend (`route/component_catalog.hpp`).

## B0 findings (KernelSU v3.3.1, `docs/kernelsu/KernelSU_v3.3.1_32680-release.apk`)

APK `me.weishu.kernelsu`, versionCode `32680`, sha256
`b4a059ace71de2fa65cc7f12b1c58d55fc23ab25e057ee4230ce779742abe450`.

| Question | Evidence | Result |
|---|---|---|
| Does the manager ship `ksud` and the LKM images? | `unzip -l` | `lib/arm64-v8a/libksud.so` 4,990,848 B (PIE executable, sha256 `4f7d5fd6…`), `libkernelsu.so` 14,304 B (JNI bridge, sha256 `9a049296…`); also x86_64 and riscv64 |
| Which KMIs are embedded? | `strings libksud.so \| grep -E 'android1[0-9]-'` | 8 images: `android12-5.10`, `android13-5.10`, `android13-5.15`, `android14-5.15`, `android14-6.1`, `android15-6.6`, `android16-6.12`, `android17-6.18`. All five KMIs our profiles use are present |
| How is the manager identified? | `strings libksud.so \| grep -A2 'package-name'` | `ksud late-load --package-name <pkg>` — the argument is documented as "manager package name". Default package string is `me.weishu.kernelsu`; the module receives `ksu_debug_manager_appid=<uid>` as a load parameter |
| Does loading use `insmod`? | strings `load_module`, `BTF`, `ksu_bootstrap`, `KernelSU driver install syscall was blocked by seccomp` | No. ksud writes the image to `/data/adb/ksud.ko` and installs it with a driver-install syscall plus a BTF-driven `load_module`, so vermagic and module-signature enforcement do not gate loading. seccomp is the real gate, which is our W3 stage |
| What userspace does ksud install? | strings `/data/adb/ksu/...` | `/data/adb/ksu/bin/{ksud,busybox,bootctl,resetprop}`, `lib/libadbroot.so`, `log/`, `modules/`, `profile/`, plus `/data/adb/ksud.ko` |
| What does the manager UI call? | `strings libkernelsu.so \| grep ^Java_` | 21 JNI functions on `me.weishu.kernelsu.Natives`: `isManager`, `isLkmMode`, `isLateLoadMode`, `isLkmBundled`, `getSuperuserCount`, `getAppProfile`/`setAppProfile`, `isSuEnabled`/`setSuEnabled`, `uidShouldUmount`, `getUserName`, … |
| Is `QUERY_ALL_PACKAGES` needed to list root apps? | `aapt2 dump permissions <manager>.apk` | No. The upstream manager declares none, so the su list is built from kernel uids plus `PackageManager.getPackagesForUid` |

Consequences for the plan:

1. We vendor the prebuilt `libksud.so` and `libkernelsu.so` instead of building a `.ko` per
   KMI. The manager repository keeps the binaries, notices, and the pinned version, not a
   kernel toolchain.
2. Decision 4 costs one late-load argument (`--package-name`), not a rebuild — unless the
   kernel also binds the manager APK signature (see risk R1 and test T2).
3. Loading is syscall-based, so the W3 seccomp clear is the hard prerequisite. GhostLock
   already reports that failure (`src/core/backend/cve_2026_43499_backend.cpp:334,539`).
4. New userspace residue: `/data/adb/ksud.ko` and `/data/adb/ksu/**`, accepted under L3 scope.

## Approved decisions

| # | Decision |
|---|---|
| 1 | Integration depth **B**: minimal management surface (su list, modules, status), with `ksud` and the module image vendored from KernelSU `v3.3.1` |
| 2 | **Two repositories**: `ghostlock-app` (Apache-2.0) and `ghostlock-manager` (GPL-3.0), merged when packaging |
| 3 | De-fingerprinting scope **L1 + L2** (app identity and userspace traces); kernel-side names stay `kernelsu` |
| 4 | Package name **parameterised by a Gradle property**, so each release may choose another one; no released build exists, so the default can be the neutral name from day one |
| 5 | Device coverage keeps the current size and flow; no second CVE backend |
| 6 | Private build: stop scanning other managers; `cmp_disasm` and device gates are re-run |

Decision 1 keeps the management surface; the `.ko` is vendored, not built, unless R1 forces a
build.

### Naming placeholders (confirm before B1)

| Item | Placeholder default | Where it is set |
|---|---|---|
| `appId` | `com.sys.service` | `-PappId=`, default in `build.gradle.kts` |
| native library | `libsys.so` | `-PnativeLibName=`, packaging rename |
| userspace prefix | `sys` -> `sys_root.sh`, `SYS_HOME`, `sys-ksu-<stamp>.log`, `sys-tcp` | one constant per side |
| app label, debug folder | `System Service`, `Download/sys-debug` | 5 locale resources, `DefaultDebugLocation` |
| Kotlin namespace | keep `com.ghostlock.app` unless the optional rename is taken | `app/build.gradle.kts` |

## Goals and constraints

Goals:

- One APK that attacks, late-loads `kernelsu.ko`, and manages root (grant/revoke, modules).
- `ksud` is always ours and pinned to a known module version.
- `applicationId`, app label, native library names, userspace file and variable names are
  selectable per build and carry no `ghostlock` token.

Non-goals:

- Kernel-side renaming (module name, `/data/adb/ksu`, `su` path) and SUSFS-level hiding.
- A second CVE backend, new routes, or a batch profile expansion.
- Play Integrity, Zygisk, or hiding from hardware attestation.
- Keeping the `com.ghostlock.app` identity or any upgrade path from it: nothing was released under that name.

## Architecture

```mermaid
flowchart LR
    subgraph APK["one APK (applicationId = appId)"]
        APP[":app GhostLock<br/>exploit runtime · profile · extractor<br/>Apache-2.0"]
        MGR[":manager<br/>su list · modules · status<br/>GPL-3.0"]
        NAT["Natives binding<br/>me.weishu.kernelsu.Natives"]
        KSUD["libksud.so (vendored)<br/>ksud + 8 KMI images"]
        KSU["libkernelsu.so (vendored)<br/>prctl/syscall bridge"]
    end
    APP -->|Compose entry, same process| MGR
    APP -->|GHOSTLOCK_KSUD, --ksu-manager-package| KSUD
    MGR --> NAT --> KSU --> MOD[kernelsu.ko in kernel]
    KSUD -->|"late-load --kmi --package-name"| MOD
    APP --> NATIVE["lib&lt;name&gt;.so<br/>exploit runtime"]
```

- `ghostlock-manager` is a git submodule of `third_party/manager`, included as a Gradle
  included build (`settings.gradle.kts`) and pinned by commit. It holds the GPL-3.0 UI, the
  `Natives` binding (the JNI symbol names are fixed by the vendored library), the vendored
  `libksud.so` / `libkernelsu.so`, their licence notices, and the upstream source pointer.
- The JNI binding must keep `me.weishu.kernelsu.Natives` as its package and class name,
  because `libkernelsu.so` exports `Java_me_weishu_kernelsu_Natives_*` symbols.
- `ksud` resolves from our own `nativeLibraryDir`, which the existing packaging already
  supports (`useLegacyPackaging = true`, executable bit preserved).
- The manager package name reaches `late-load` as `--package-name <appId>`; Kotlin passes it
  to native as a new process argument (`--ksu-manager-package`), so the root script can embed
  it. No GLK1 wire field is added.
- Shizuku, the profile pipeline, the GLK1 wire and the three routes are untouched.

## Control flow after the change

```mermaid
sequenceDiagram
    participant U as User
    participant A as :app
    participant N as lib-name.so
    participant K as ksud
    participant M as kernelsu.ko
    participant G as :manager
    U->>A: Run
    A->>N: spawn with GLK1 blob and --ksu-manager-package
    N->>N: W1 SELinux, W2 cred, W3 seccomp
    N->>K: root script: load_policy, then late-load --kmi --package-name
    K->>K: write /data/adb/ksud.ko, driver install syscall
    K->>M: load_module with ksu_debug_manager_appid
    M-->>N: /proc/modules shows kernelsu
    N-->>A: handoff probe (module visible + enforce restored)
    A->>G: switch to management screen
    G->>M: Natives calls: isManager, app profiles, features
```

Invariants:

- The attack sequence, the W1/W2/W3 verify order, and the resource prepare/cleanup order do
  not change. Only the root script text and the userspace names change.
- `ksud` resolves before the attack starts and is passed through `GHOSTLOCK_KSUD`, exactly as
  today; the new package argument travels beside it, not through the profile.
- The profile gate (exact `uname -r`) and the GLK1 v2 wire stay as they are.

## Ownership and lifecycle (core-code review)

| Resource | Created | Owner | Users | Terminus | Released by |
|---|---|---|---|---|---|
| `libksud.so`, `libkernelsu.so` on `nativeLibraryDir` | APK packaging | Android package manager | Kotlin resolver, root script, `Natives` | process exit | package uninstall |
| `kernelsu.ko` image inside `libksud.so` | vendored upstream build | ksud | ksud `late-load` | after `load_module` | kernel module unload (reboot) |
| `/data/adb/ksud.ko` | ksud, each late-load | ksud | kernel loader | after load | not deleted (accepted residue) |
| `/data/adb/ksu/**` | ksud install stage | ksud | manager UI, module runtime | across reboots | uninstall |
| `GHOSTLOCK_KSUD`, `--ksu-manager-package` values | Kotlin before spawn | `RuntimeConfig` strings | root script text | script exit | `RuntimeConfig` destruction |
| root script fd | existing `ops.cpp` path | `RuntimeConfig` / `UniqueFd` | root child exec | existing terminus | unchanged |
| per-run ksu log path | Kotlin per run | `RuntimeConfig` | handoff probe | run end | unchanged |

No new mutable global is introduced. The vendored libraries and the module file are static
resources with no lifetime inside our process; they do not enter the waiter/PI cleanup
closure.

## Change list

### B0 — verification spikes

| Check | Status | Result |
|---|---|---|
| Embedded KMI list | done | 8 images, all five KMIs we need |
| Manager identity form | done (binary level) | `late-load --package-name`, default `me.weishu.kernelsu`, load param `ksu_debug_manager_appid` |
| Load mechanism | done | syscall + BTF `load_module`, not `insmod` |
| Manager JNI surface | done | 21 functions on `me.weishu.kernelsu.Natives` |
| Device check T1: our package is accepted | todo | needs a device, see verification matrix |
| Device check T2: signature binding | todo | decides R1 |

### B1 — app identity (L1)

| File | Change | Reason |
|---|---|---|
| `build.gradle.kts` | add `appId` / `nativeLibName` properties whose defaults are the neutral names; use `nativeLibName` in the packaging rename | L1, decision 4 |
| `app/build.gradle.kts` | `applicationId = appId`; keep `namespace`; packaging follows the new lib names; add the vendored `libksud.so` / `libkernelsu.so` to `jniLibs` | L1, decision 1 |
| `app/src/main/AndroidManifest.xml` | drop `QUERY_ALL_PACKAGES` and the seven manager `<package>` entries; keep `<package android:name="moe.shizuku.privileged.api" />` because `getPackageInfo` needs it | we no longer scan other packages, Shizuku detection stays |
| `data/ManagerScanner.kt`, `ManagerScannerTest.kt`, `ManagerScannerScanTest.kt` | delete | decision 6 |
| `data/AndroidGhostlockRepository.kt`, `shizuku/GhostlockUserService.kt` | `resolveKsudPath` returns `File(nativeLibraryDir, "libksud.so")`; fail loudly when missing | decisions 1 and 6 |
| `ui/GhostlockUI.kt`, `ui/GhostlockViewModel.kt` | drop the *Root manager* setting; add a management entry | B3 surface |
| `res/values*/strings.xml` (5 locales) | new label, remove `manager_*` strings | L1 |
| `res/mipmap-*` | neutral icon | L1 |
| `.gitignore` | new packaged library names | build hygiene |
| Kotlin `namespace` and package directories (optional) | rename `com.ghostlock.app` to the neutral package in one IDE refactor (157 occurrences) | L1: `dumpsys`, stack traces, and `BuildConfig` stop carrying the old token |

### B2 — userspace traces (L2)

| File | Change | Reason |
|---|---|---|
| `src/core/session/runtime_paths.h`, `runtime_config.h/.cpp` | file and environment names derive from one short prefix; add the manager-package field; update defaults | L2 plus the new argument |
| `src/core/attack/ops.cpp` | root script uses the new file names; drop the six `find /data/app` ksud branches; add `--package-name "$MANAGER"` to `late-load` | L2 plus decision 1 |
| `src/core/main.cpp` | parse `--ksu-manager-package <pkg>` | new input |
| `src/core/route/tcp_zerocopy_route.cpp` | neutral `memfd` name | L2 |
| `src/core/kernel/target.h` | neutral `BUILD_VARIANT_LABEL` | L2 |
| `data/AndroidGhostlockRepository.kt`, `domain/model/GhostlockModels.kt` | `ksuLogName`, `NativeLogFileName`, `DefaultDebugLocation`, environment keys, the new argument | L2 |
| `src/core/tests/runtime_paths_test.cpp`, `app/src/test/**` | fixed vectors follow the new names | tests track behaviour |

The CLI flag `--ghostlock-app-call` may be renamed in the same batch when its cost stays
inside `main.cpp` plus the Kotlin spawn line; otherwise it stays and is recorded as accepted
residue.

### B3 — manager integration

| File | Change | Reason |
|---|---|---|
| new repo `ghostlock-manager` | `:manager` module: three screens (su list, modules, status), `Natives` binding for the 21 vendored functions, `vendor/kernelsu/v3.3.1/arm64-v8a/{libksud.so,libkernelsu.so}` with sha256 and notices | decision 1 and 2 |
| manager `su` screen | enumerate kernel-side profiles by uid (`getSuperuserCount` + `getAppProfile`), resolve names with `getPackagesForUid`, toggle with `setAppProfile` / `isSuEnabled` | B0: no `QUERY_ALL_PACKAGES` needed |
| manager `modules` screen | list `/data/adb/modules`, install a zip, enable/disable, run action — through `ksud module …` from our own binary | decision 1 |
| manager `status` screen | `isManager`, `isLkmMode`, `isLateLoadMode`, `isLkmBundled`, `getVersion`, feature toggles (`isSelinuxHideEnabled`, `isKernelUmountEnabled`, `isSuEnabled`) | B0: the JNI already exposes them |
| `settings.gradle.kts` | `includeBuild("third_party/manager")` | decision 2 |
| `app/build.gradle.kts` | `implementation(project(":manager"))` | decision 1 |
| `ui/MainActivity.kt` | management entry reachable from the home screen | B surface |
| licence files | `NOTICE` for the vendored GPL-3.0 userspace and GPL-2.0 module, upstream tag `v3.3.1` and source URL | decision 2 |
| `README.md`, `README_ZH.md` | install becomes one APK; drop the "install a root manager" step | docs follow behaviour |
| `AGENTS.md` | architecture gains the manager layer and the two-repository rule | structure change |

## Compatibility and rollback

- Nothing was released under `com.ghostlock.app`, so there is no upgrade path to preserve and
  no migration of user data, Shizuku grants, or imported profiles.
- A build without properties already uses the neutral identity; the property exists so that a
  later release can pick another name without touching code.
- The signing key must stay stable: if T2 shows the kernel binds the manager APK size and
  hash, the key and the APK content feed that identity.
- Rollback is one property, one dependency line, and one submodule pin. The manager entry
  hides behind one Compose route, so removing the dependency restores the two-APK flow.

## Verification matrix

| Batch | Command | Expected |
|---|---|---|
| all | `make -C src native-host-tests` | PASS |
| all | `make -C src ghostlock` (NDK) | zero warnings |
| all | `make -C src lint-tidy` | zero findings |
| all | `./gradlew :app:testDebugUnitTest` | PASS |
| B1 | `./gradlew :app:assembleDebug -PappId=com.example.a` then `aapt2 dump badging` | `package=com.example.a`; no `QUERY_ALL_PACKAGES` in `aapt2 dump permissions`; Shizuku version still resolves on device |
| B1 | `unzip -l app-debug.apk` | new library names plus `libksud.so` and `libkernelsu.so`; no `libghostlock.so` |
| B2 | `python3 tools/cmp_disasm.py <baseline f44fa12a binary> build/native/ghostlock` | 8 attack functions IDENTICAL (strict) or annotated differences, attack-versus-cleanup order unchanged |
| B3 T1 | device: run once, then `ksud get-info`, `Natives.isManager()`, `su -c 'id -u'` from the app | manager identity accepted; `id -u` = 0 |
| B3 T2 | device: compare `Natives.getVersion` and the `late-load` exit status against the APK signature check | identity not signature-locked; if locked, fall back to building our own `.ko` (R1) |
| B3 T3 | device: install a test module zip and toggle it in the same boot | module list, install, and toggle work |
| B3 | device gate `APP-01` (cold boot, fixed CPU pair, single route, no module loaded) | `grep kernelsu /proc/modules` hit, `su -c 'id -u'` = 0, `getenforce` = Enforcing; archived as `docs/analysis/device-gates/APP-01.md` |
| B3 | device gate `APP-02` | grant from the management screen works for another app; module install and toggle work in the same boot |

`APP-*` is a new gate-record prefix; record it in `AGENTS.md` when the first gate lands.

## Explicit preservation

- `src/core/kernelsnitch/` and the v1 converter in `LegacyProfileConverter.kt`.
- GLK1 wire version `2` and the profile schema; no new format version.
- `profile/model.h` route catalog and Kotlin `RouteKind.kt` stay in sync; no new route.
- All profile files, `index.conf`, templates, and the extractor.
- Attack algorithm code (owner/waiter/consumer threads, payloads) and the PI memory cleanup
  order.
- Shizuku execution path and the recommended-Shizuku behaviour.

## Risks

| Risk | Impact | Mitigation |
|---|---|---|
| R1: the module binds the manager APK signature (strings `GetSign — Get apk size and hash`) | a renamed manager is rejected, and the vendored image is unusable | test T2 first; fall back to building our own `.ko` with `MANAGER_PACKAGE` and a pinned key |
| R2: the vendored `libksud.so` is a fixed build; kernel UAPI drift on the next bump | manager calls break after a version bump | pin `v3.3.1`, rerun T1–T3 and `APP-01/02` on every bump |
| R3: the driver-install syscall is seccomp-filtered | late-load fails where W3 fails | unchanged from today; the script already reports the blocked syscall, and the gate records seccomp state |
| R4: `/data/adb/ksud.ko` and `/data/adb/ksu/**` remain on disk | detection surface | accepted under L3 scope; listed as residue |
| R5: submodule and two-repo build | reproducible builds need a pinned checkout | pin the commit, fail loudly when the submodule is absent |
| R6: root script change on the attack path | gate baseline invalid | rebuild the `cmp_disasm` baseline from `f44fa12a` and record annotated differences |
| R7: GPL-3.0 userspace and GPL-2.0 module landscape inside an Apache-2.0 APK | licence clarity | separate repository, notices, pinned upstream tag and source pointer |

## Progress

- [x] B0 binary-level spikes recorded above
- [ ] B0 device spikes T1, T2
- [ ] B1 identity batch (build, `aapt2`, unit tests)
- [ ] B2 trace batch (`cmp_disasm` baseline from `f44fa12a`, device gate `APP-01`)
- [ ] B3 manager repository and packaging
- [ ] B3 device gates `APP-01`, `APP-02` archived
- [ ] Docs synced (`README`, `README_ZH`, `AGENTS.md`)
