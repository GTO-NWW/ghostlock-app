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
| What happens to the manager app right after loading? | device logs `ghostlock-debug-log/20261129-194552` and `20261129-203220`, strings `Restarting KernelSU Manager `, `am` + `force-stop`, `/me.weishu.kernelsu.ui.MainActivity` | `late-load` restarts the manager unconditionally through the fixed component `<managerPackage>/me.weishu.kernelsu.ui.MainActivity`, preceded by `am force-stop <managerPackage>`. Without `--package-name` that is the pre-installed KernelSU app (the run "opens the original KernelSU"); with it, the restart force-stops *us* |

Consequences for the plan:

1. We vendor the prebuilt `libksud.so` and `libkernelsu.so` instead of building a `.ko` per
   KMI. The manager repository keeps the binaries, notices, and the pinned version, not a
   kernel toolchain.
2. Decision 4 costs one late-load argument (`--package-name`), not a rebuild — unless the
   kernel also binds the manager APK signature (see risk R1 and test T2).
3. Loading is syscall-based, so the W3 seccomp clear is the hard prerequisite. GhostLock
   already reports that failure (`src/core/backend/cve_2026_43499_backend.cpp:334,539`).
4. New userspace residue: `/data/adb/ksud.ko` and `/data/adb/ksu/**`, accepted under L3 scope.
5. The manager restart names a hard-coded activity. Passing `--package-name` moves the
   ownership to us but the activity suffix stays `me.weishu.kernelsu.ui.MainActivity`, so the
   app declares an `activity-alias` of that name pointing at `.ui.MainActivity`. The alias is
   a queryable `me.weishu.*` symbol in our own manifest, which L2 accepts; the byte-level
   alternative (equal-length rewrite of the vendored string) stays available if it ever has to
   go.

### Manager restart: observed sequence

```
late-load --kmi android14-6.1                     (no --package-name)
  └─ managerPkg = "me.weishu.kernelsu"            (build-time default)
     load parameter ksu_debug_manager_appid = <that app's uid>
     driver ready → am force-stop <managerPkg>
                  → am start -n <managerPkg>/me.weishu.kernelsu.ui.MainActivity
       └─ the pre-installed KernelSU UI comes to front and owns the su list
```

With `--package-name com.sys.service` (run `20261129-203220`) the same sequence applies to us,
so the restart costs us the running process:

| Observation | Meaning |
|---|---|
| `[ksu] [*] ksud=… manager=com.sys.service` then `late-load exit=0` | the argument is accepted; the module records our uid as the manager (test T1) |
| the archived log stops at `temp su uid=0; watching kernelsu.ko`, no `[+] KernelSU module loaded` and no handoff-probe result | the restart force-stopped uid 10338, which kills both the app and the exec'd `libsys.so` child mid-handoff. The root script is uid 0 and survives, so it keeps writing the per-run ksu log after the app is gone |
| no second `GhostLock … build` header in the folder | the relaunch is `am start` alone; the app does not re-run by itself |
| a run that takes the "module already loaded" fast path never restarts anything | ksud is not invoked at all, so no `am force-stop`/`am start` happens. The `/proc/modules` check that selects that path is flaky (it fails under some enforce states), so the same build sometimes late-loads and restarts anyway |
| the fast path's ksu log stops at `restoring enforcing`, without the `EXIT`-trap dump | the shell is killed or frozen right after `echo 1 > /sys/fs/selinux/enforce`; the trap never runs. The script now dumps before the marker, records `selinux tail: enforce=…` before it, and appends `script tail done` as a completion witness |

Consequences to design for (risk R9):

1. Handoff verification can never be reported by the native process. Either the root script
   records the verdict on disk and the app adopts it after the restart, or the verdict is lost.
   Implemented: `RunLogTail` + `GhostlockRepository.adoptFinishedRunLogs()` copy a finished
   per-run ksu log into its own debug folder (`ghostlock-handoff-*.log`) and delete the orphan;
   an unmarked log (run still going) is left alone.
2. `.ghostlock_run_state.json` is *not* left stale: all seven steps are reported `completed`
   before the backend reaches the handoff, so `RunStateCodec.parseStuckStep` stays null and no
   "run interrupted" dialog appears.
3. The per-run ksu log becomes an orphan: the next run creates a new one, so the final lines of
   a finished run are never archived. Fixed by the adoption above.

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
| Device check T1: our package is accepted | done (APP-02) | runtime appid via our own KO's `ksu_debug_manager_appid`; `Natives.isManager == true`, `UAPI 5 / 5` |
| Device check T2: signature binding | done (APP-01/02) | the release KO does bind `KSU_PACKAGE_NAME` + signature ⇒ R1 triggered; our own KO uses the debug parameter and binds nothing |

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
| `src/core/session/runtime_paths.h`, `runtime_config.h/.cpp` | file and environment names derive from one short prefix; `ksu_manager_package` field read from `GHOSTLOCK_KSU_PACKAGE`; one shared `shell_single_quote_escape` also used by `ksud_path` | L2 plus the new argument |
| `src/core/attack/ops.cpp` | root script uses the new file names; drop the six `find /data/app` ksud branches; `MANAGER='…'` plus `--package-name "$MANAGER"` on `late-load` (conditionally, so CLI runs keep upstream behaviour) | L2 plus decision 1 |
| `app/src/main/AndroidManifest.xml` | `activity-alias` `me.weishu.kernelsu.ui.MainActivity` → `.ui.MainActivity` | B0 manager restart |
| `src/core/route/tcp_zerocopy_route.cpp` | `memfd` name `sys-tcp` | L2 |
| `src/core/kernel/target.h` | `BUILD_VARIANT_LABEL = sys_oplus` | L2 |
| `src/core/session/victim_process.cpp` | victim thread name `sys_leaf_0123456` (PR_SET_NAME keeps 15) | L2 |
| `src/core/main.cpp` | `--ghostlock-app-call` → `--sys-app-call` | L2, visible in `/proc/<pid>/cmdline` |
| `data/AndroidGhostlockRepository.kt`, `shizuku/GhostlockUserService.kt`, `domain/model/GhostlockModels.kt` | `ksuLogName`, `NativeLogFileName`, `DefaultDebugLocation`, environment keys (both spawn paths pass `packageName`) | L2 |
| `src/core/tests/runtime_paths_test.cpp`, `app/src/test/**` | fixed vectors follow the new names | tests track behaviour |

Renamed values (the whole L2 surface, all now brand-free):

| Surface | Before | After |
|---|---|---|
| root script | `.ghostlock_root.sh` | `sys_root.sh` |
| per-run ksu log | `ghostlock-ksu-<stamp>.log` / `.ghostlock_ksu.log` | `sys-ksu-<stamp>.log` / `sys_ksu.log` |
| iomem cache / policy tmp | `.ghostlock_iomem` / `.ghostlock_policy.XXXXXX` | `sys_iomem` / `sys_policy.XXXXXX` |
| native stdout log | `.ghostlock_native.log` | `sys_native.log` |
| run-state file | `.ghostlock_run_state.json` | `sys_run_state.json` |
| debug directory | `Download/ghostlock-debug-log` | `Download/sys-debug` |
| archive file names | `ghostlock-<entry>-<n>.log` | `sys-<entry>-<n>.log` |
| preferences | `ghostlock_prefs`, `ghostlock_edit_session` | `sys_prefs`, `sys_edit_session` |
| extractor temp | `ghostlock_ota_<name>.img` | `sys_ota_<name>.img` |
| env vars | `GHOSTLOCK_HOME`, `GHOSTLOCK_KSU_LOG`, `GHOSTLOCK_KSUD`, `GHOSTLOCK_KSU_PACKAGE` | `SYS_HOME`, `SYS_KSU_LOG`, `SYS_KSUD`, `SYS_KSU_PACKAGE` |
| argv flag | `--ghostlock-app-call` | `--sys-app-call` |
| memfd / variant label / victim comm | `ghostlock-tcp`, `ghostlock_oplus`, `ghostleaf_…` | `sys-tcp`, `sys_oplus`, `sys_leaf_…` |
| Shizuku worker threads | `ghostlock-shizuku-*` | `sys-shizuku-*` |

Header guards, namespaces, the Kotlin package and the AIDL descriptor keep the old name: they
are compile-time, not observable, and the namespace rename is a separate decision.

Deviation from the first draft: the manager package travels as the process environment
`GHOSTLOCK_KSU_PACKAGE` instead of a `--ksu-manager-package` argv flag.
`RuntimeConfig::init()` runs inside the backend (`cve_2026_43499_backend.cpp:434`), after argv
parsing, and clears the snapshot, so an argv-written field would be dropped unless the flag is
threaded through the pipeline. The variable is process identity, the same class as
`GHOSTLOCK_KSUD`, and empty still means "upstream default" for `--load-prebuilt-profile` runs.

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
| B3 T1 | device: after one run, check `Natives.isManager()` and the status screen's UAPI | **PASS**: `manager=true version=32680 kernelUapi=5 managerUapi=5 lkm=true lateLoad=true superusers=1` (APP-02) |
| B3 T2 | device: compare kernel `uapi` with the `late-load` result | **PASS** via our own `.ko`: the identity is a runtime parameter, independent of the APK signature |
| B3 T3 | device: install a test module zip and toggle it in the same boot | module list, install, and toggle work |
| B3 | device gate `APP-01` (cold boot, fixed CPU pair, single route, no module loaded) | `grep kernelsu /proc/modules` hit, `su -c 'id -u'` = 0, `getenforce` = Enforcing; archived as `docs/analysis/device-gates/APP-01.md` |
| B3 | device gate `APP-02` | status and superuser screens PASS; module zip install/toggle is still untested (APP-02 open item 1) |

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
| R8 (resolved): the root script runs as uid 0 in the **`kernel`** SELinux domain (the SID comes from `init_cred`; the log shows `selinux tail: … label=u:r:kernel:s0`), so `/storage/emulated/0` is writable only while permissive. A/B on 2026-11-30: the 00:19:44 fast-path run dumped `dmesg`/`iomem`/`kernel-info` straight into the run folder while `getenforce` said `Permissive`; the `late-load` run (module init sets enforcing first) produced no dump file at all | gate evidence silently lacked the kernel-log attachment | `dump_debug()` now runs before the enforce restore and before the marker, logs `uid`/`enforce`/`ls -ld` plus the mkdir errno, and falls back to `$HOME_DIR/sys-dump`; the app adopts that directory into its own debug folder. Proven by the 00:19:44 run (in-place dump) |
| R9: ksud force-stops the manager (us) right after `late-load` | the app and the native process die mid-handoff; the run's verdict and its log tail are lost | expected cost of being the manager; adopt the surviving root-script log after restart and treat "process killed after late-load" as a normal ending (design note below) |
| R10 (resolved): the script's `echo 1 > /sys/fs/selinux/enforce` does take effect — the native probe reports `enforce=1 (enforcing)` immediately after it, which is what makes the fast path restore the state at all | a run could leave SELinux permissive | the new `[*] enforce restore: now=… label=…` line records it whenever the tail survives; the probe value covers the runs where the tail is cut |

### Adoption (R9) — wait for the writer, not a single read
ksud restarts the manager ~1 s after `late-load`, while the root script is still polling for the module and writing its tail, so the start-up read sees a log **without a verdict**; the first implementation then skipped it forever (one attempt per ViewModel, no retry). `awaitRunLogTail()` now waits for `script tail done` (or verdict + 4 quiet polls, max 12 s), keeps the log and retries on the next foreground when the run is really still in flight, adopts verdict-less logs after 10 minutes as `no verdict`, and `awaitDirectorySettled()` does the same for the `sys-dump` fallback directory. Adoption runs on every foreground (`refreshAccessStatus`) and nothing is deleted before it is archived.

### Root script ordering: everything that matters happens before the force-stop
The per-run log of a `late-load` run stops at `temp su uid=0; watching kernelsu.ko`, the EXIT trap never runs (no `sys-dump`, no `[!] debug dump`), and the stop coincides with the app's death (0.1 s after `late-load` returned). The shell shares the app's cgroup, so **it does not survive `am force-stop`** on this device; runs from the pre-`--package-name` era have complete tails only because ksud's restart then targeted the (absent) `me.weishu.kernelsu` and the app never died. Fix: `selinux tail` + `dump_debug` now run *before* the module load (SELinux is still permissive there, so the dump reaches `/storage`), and the verdict comes from ksud's exit code instead of a 5 s `/proc/modules` poll that the shell never survives. A `[*] cgroup=… ppid=… pid=…` line records the cgroup for later analysis.

## T1/T2 answered (2026-11-30): the kernel binds the manager at build time

Evidence from the shipped module (`lkm-aarch64-android14-6.1_kernelsu.ko`, v3.3.1 release):

| Probe | Result |
| --- | --- |
| `strings kernelsu.ko | grep ksu_debug_manager_appid` | **0 hits** → the release build has no `CONFIG_KSU_DEBUG`, so there is no runtime manager override |
| `strings kernelsu.ko | grep me.weishu` | `KernelSU: Searching manager me.weishu.kernelsu…`, `package name me.weishu.kernelsu` → the package name is a compile-time constant |
| `kernel/manager/manager_identity.h` | `is_manager() = ksu_manager_appid == current_uid() % 100000` |
| `kernel/manager/apk_sign.c`, `throne_tracker.c` | `ksu_manager_appid` only comes from `crown_manager()` (package `KSU_PACKAGE_NAME` **and** signature `KSU_EXPECTED_SIZE`/`KSU_EXPECTED_HASH`, after scanning `/data/app`) or from the debug module parameter |

So with the official module an app called `com.sys.service` can never be the manager: `Natives.isManager` is false (supercalls are gated by `supercall/perm.c::is_manager()`), and the `su_compat` execve hook does not redirect `/system/bin/su` for us either — which is exactly the device symptom (`本应用不是管理器`, `cannot start su`). **T2 is therefore answered: the module does bind the manager's signature, so R1 (our own `.ko`) is triggered.**

### Decision: our own kernelsu.ko with CONFIG_KSU_DEBUG

| Choice | Why |
| --- | --- |
| `CONFIG_KSU_DEBUG=y` instead of `KSU_PACKAGE_NAME`/`KSU_EXPECTED_SIZE/HASH` | the debug build keeps `ksu_debug_manager_appid`, so the manager identity is a runtime value: no pinning to a package name and no pinning to a signing certificate (debug and release keys both work) |
| Build with the upstream DDK images | `docker run --privileged ghcr.io/ylarod/ddk-min:<kmi>-20260828` + `CONFIG_KSU=m CONFIG_KSU_DEBUG=y CC=clang make`, one per KMI; strip with `llvm-strip --strip-debug` (415 KB vs 413 KB release) |
| Load with `ksud insmod <ko>` then `ksud late-load` | `insmod` loads our file with the same relocation/BTF path and arbitrary params; the following `late-load` skips loading (module present) and still runs the userspace stages and the manager restart. `libksud.so`/`libkernelsu.so` stay byte-identical to the vendored release |
| Set the identity in the root script | in a detached worker that waits for the module (`sys_root_tail.sh`), before `late-load`: `echo $(stat -c %u "$HOME_DIR") > /sys/module/kernelsu/parameters/ksu_debug_manager_appid`; the parameter is 0600 root, we are uid 0. Written on both paths (late-load and already-loaded), so a reinstalled app (new uid) fixes itself on the next run |
| Keep the fallback | no KO for the KMI (or a failed insmod) → `ksud late-load` loads the embedded official module and the log says `manager appid unavailable`: the attack still works, only the management surface stays read-only-but-broken |

Known consequence: the manager identity lives in the loaded module, so **the management surface only works after a successful run in the current boot** (the module is loaded by the attack, not at boot). Documented in `docs/development/manager-module.md`.

## Progress
- [x] Manager identity fix landed (2026-11-30): our own `kernelsu.ko` per KMI (`third_party/kernelsu/ko`, v3.3.1 + `CONFIG_KSU_DEBUG=y`, built locally with the DDK images, `SHA256SUMS`), loaded with `ksud insmod` before `late-load`; the root script writes `ksu_debug_manager_appid` on both paths; `:app` unpacks the matching KMI from assets (`KernelModules`, `SYS_KSU_KO_DIR`) for the direct and Shizuku paths. Host tests 20 ok, lint 0, `cmp_disasm` shape-identical (18 annotated data-reference shifts), app tests 95 (3 pre-existing failures), manager tests 3, debug/release builds include the 8 KO assets.
- [x] **B3-1 landed**: `third_party/manager` included build (`com.ghostlock:manager`) with the GPL-3.0 `Natives` bridge (`me.weishu.kernelsu.Natives` + `Profile`, names fixed by JNI), `ManagerRepository`/`RootShell` (status + superuser via JNI, modules via vendored `ksud`), three-tab Compose surface (status/superuser/modules, en+zh text owned by the module), `consumer-rules.pro` keeping the JNI names through R8, `ModuleEntryTest` locking the `ksud module list` JSON shape. App wiring: route `GhostlockScreen.Manager`, `managerVisible` state, "KernelSU manager" card, `README*`/`AGENTS.md`/`docs/development/manager-module*` updated. Debug + release builds pass (release APK 6.7 MB, R8 keeps `Natives`/`Profile`), app tests 93 (3 pre-existing failures), module tests 3. Remaining: `APP-02` device gate (module zip install + toggle in one boot, grant root to another app), T1/T2 confirmation through the module's own `isManager`/`su`, repository split into `ghostlock-manager`.
- [x] Fast path and R10 closed on device (2026-11-30 08:01:03): `module probe: sysfs=no modules=yes` → `skipping late-load`, `native exited code=0`, no restart; the script's `enforce` restore confirmed by the native probe reading `enforce=1 (enforcing)`. `/proc/modules` is the reliable probe (`/sys/module/kernelsu` was absent while the module was loaded). Run #2's `code=137` is not a kernel OOM (whole-boot dmesg has no `Out of memory`); the only trace is an SELinux denial of the child's `oom_score_adj=-1000` write, so lmkd stays the suspect — `native exit=<code> elapsed=<ms>` and the oom_score_adj errno are now logged.
- [x] `/proc/modules` question closed (2026-11-30 07:52:56): `module probe: sysfs=no modules=no` before the load and `ready=yes sysfs=yes modules=yes` after the bounded 1 s wait — the entry simply appears a few ms after ksud returns, so the fast path is reachable. Adoption produced exactly one `sys-handoff-0.log.txt` (Mutex works).
- [x] Script reorder verified on device (APP-01, 2026-11-30 07:40:58): dump written into the run folder while permissive (dmesg 754 KB, iomem, kernel-info, ksu.log), tail complete through `script tail done`, adoption archives it into the run's own folder, logcat trace as designed. Follow-ups: adoption lock (duplicate `sys-handoff-1`), and `/sys/module/kernelsu` probe because `/proc/modules` does not list the module after `late-load`.
- [x] Script reorder + adoption hardening (2026-11-30 02:0x): dump/`selinux tail` before the module load, verdict from ksud's exit code, `cgroup=` evidence line; adoption waits for the writer, retries every foreground, logs to logcat, indexes the run folder.

- [x] B0 binary-level spikes recorded above
- [ ] B0 device spikes T1, T2
- [x] B1 identity batch: `applicationId`/native lib/jni payload are Gradle properties; manifest
      drops `QUERY_ALL_PACKAGES` and the manager `<package>` entries; `ManagerScanner` removed;
      `aapt2 dump badging` shows `com.sys.service`, `-PappId=com.example.neutral` and
      `-PnativeLibName=libneutral.so` both take effect; `libsys.so`/`libextract.so`/`libksud.so`/
      `libkernelsu.so` packaged, no `libghostlock.so`
- [x] B2 code batch (manager package, root script, `activity-alias`): `make -C src
      native-host-tests` PASS; `lint-tidy` 0 findings; `:app:testDebugUnitTest` has the same 3
      pre-existing failures as `f44fa12a` (`ProfileMigrationEquivalenceTest`,
      `ExporterAgreementTest`, `NativeDocumentEquivalenceTest`)
- [x] B2 `cmp_disasm` record: baseline `build/native/ghostlock` at `f44fa12a`
      (sha256 `991730479a889d58…`). `owner_thread` IDENTICAL (strict); `waiter_thread`
      (891), `consumer_thread` (179), `run_main_route_threads` (413),
      `do_kernel5_fake_lock_route` (173), `do_one_write` (126) are LAYOUT-SHIFT: the same
      instruction shapes, 17 `adrp` page annotations moved because `.rodata` grew. The two
      `MISSING` targets (`multicast_owner_worker`, `multicast_waiter_worker`) are missing from
      both binaries, so baseline-vs-baseline also reports `RESULT: FAIL`
- [x] B2 device gate `APP-01` recorded in `docs/analysis/device-gates/APP-01.md`: five runs
      (19:45:52, 20:32:20, 21:49:27, 21:53:19 + its 21:53:43 adoption copy) all end with
      `[+] KernelSU module loaded`; the first three tails were adopted by the new build, the
      fourth was captured live and adopted again when it died; the pre-installed KernelSU is not
      started in any of them; the "module already loaded" fast path and `late-load` idempotency
      are both exercised. Still open: `su` ownership (B3) and R8/R10 instrumentation
- [x] R9 handling: `app/.../data/RunLogTail.kt` (marker parsing),
      `GhostlockRepository.adoptFinishedRunLogs()` (archive + delete + report),
      `GhostlockViewModel.initialize()` (adopt on launch). Kotlin only, so no `cmp_disasm`
      rerun. Tests: `RunLogTailTest` (7 fixed vectors from `ops.cpp`),
      `AdoptFinishedRunLogsTest` (Robolectric: adopt once, keep an unfinished log, ignore
      unrelated files)
- [x] B2 L2 trace batch: values renamed as tabulated above; native host tests and `lint-tidy`
      stay green; `:app:testDebugUnitTest` keeps the 3 pre-existing failures; `cmp_disasm` against
      the `f44fa12a` baseline (sha256 `991730479a889d58…`) reports `owner_thread` IDENTICAL
      (strict) and 8 annotated `adrp` page operands across the other five targets — same
      instruction shapes, `.rodata` grew again
- [x] R8 instrumentation + fallback: `dump_debug()` reports `uid`/`enforce`/`ls -ld $OUT` and the
      mkdir errno, then writes to `$HOME_DIR/sys-dump` when `/storage` is not writable;
      `adoptFallbackDump()` copies those files (including `pstore-*`) into the debug folder and
      deletes the slot. R10 has an `enforce restore:` line to prove or refute the silent no-op
- [ ] B3 manager repository and packaging
- [ ] B3 device gate `APP-02` (module zip install + toggle within one boot)
- [ ] Docs synced (`README`, `README_ZH`, `AGENTS.md`)
