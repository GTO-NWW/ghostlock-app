[English](app-profile-plan.md) | [简体中文](app-profile-plan_ZH.md)

# Plan: per-app root profiles in the management surface (P1–P5)

## Status and baseline

- Baseline `main` @ `6837881b`; working tree carries the single-app manager work
  (manager module `third_party/manager`, gate `APP-02`).
- Trigger: KernelSU lets one app override its root credentials (uid/gid,
  supplementary groups, capabilities, SELinux domain, mount namespace) and pin a
  mount-module opt-out for non-root apps. Our surface only shows the boolean
  `allowSu`, so every app gets the default `u:r:ksu:s0`, `uid=0`, `gid=0`.
- Baseline facts established from the vendored v3.3.1 sources:
  1. The kernel accepts the whole struct already: `kernel/include/uapi/app_profile.h`
     (`KSU_APP_PROFILE_VER=4`, `KSU_MAX_GROUPS=32`, name 256, domain 64,
     capabilities as `u64 effective/permitted/inheritable`, `namespaces`, `flags`).
  2. `libkernelsu.so`'s `setAppProfile` maps **every** `Natives$Profile` field
     (`manager/app/src/main/cpp/jni.cc:241-333`), and `getAppProfile` fills them
     back. Nothing is missing on the bridge.
  3. The kernel persists the whole `app_profile` to `/data/adb/ksu/.allowlist`
     (`kernel/policy/allowlist.c:72,420,462`), so a custom profile survives a
     reboot without us writing any file.
  4. The profile is applied in `escape_with_root_profile()`
     (`kernel/policy/app_profile.c:124-219`): `cred->uid/gid`, groups,
     capabilities (`effective == permitted == bset`), `setup_selinux(domain)`,
     `setup_mount_ns(namespaces)`, `FLAG_KSU_NO_NEW_PRIVS` blocks a second escape.
  5. Template and sepolicy files are managed by the vendored `libksud.so`:
     `ksud profile {list,get,set,delete}-template` writes
     `/data/adb/ksu/profile/templates/<id>` verbatim, `ksud profile
     {get,set}-sepolicy` writes `/data/adb/ksu/profile/selinux/<pkg>` and applies
     it (`userspace/ksud/src/profile.rs`). ksud does not validate template content.

## Goals and constraints

1. A per-app screen reachable from the superuser list: grant switch, root mode
   (default / template / custom), and a custom form (uid, gid, supplementary
   groups, capabilities, SELinux domain, mount namespace, `NO_NEW_PRIVS`), plus
   the non-root `umountModules` switch.
2. Template library: list, view, edit (raw JSON), create, delete; applying a
   template expands its fields into the profile **and** writes its `rules` as the
   package's sepolicy.
3. Validation mirrors the kernel, not the other way round: `groups ≤ 32`,
   `1 ≤ len(domain) ≤ 63`, capability bits `0..63`, namespace `0..2`, and
   `allowSu` must be on for any custom field to have meaning.
4. Everything stays inside `third_party/manager` (license boundary): no
   `com.ghostlock.app.*` symbols, Material3 only, strings in `ManagerStrings`.

Non-goals:

- No kernel or JNI change, no new KO parameter, no attack-path change
  (`cmp_disasm` unaffected: `src/core` is untouched).
- No support for multi-user profiles beyond what the kernel keys on
  (`curr_uid`); shared-uid groups are surfaced as a hint, not as a merged row.
- No live "apply to a running process": the profile is read on the next `su`.

## Design

### Data flow

```mermaid
flowchart LR
    UI[AppProfileScreen] -->|read| Repo[ManagerRepository]
    Repo -->|Natives.getAppProfile| JNI[libkernelsu.so]
    JNI -->|KSU_IOCTL_GET_APP_PROFILE| Kernel[kernelsu.ko]
    UI -->|save| Repo
    Repo -->|Natives.setAppProfile| JNI2[libkernelsu.so]
    JNI2 -->|KSU_IOCTL_SET_APP_PROFILE| Kernel
    Kernel -->|persist whole struct| File[(/data/adb/ksu/.allowlist)]
    Repo -->|su -c ksud profile set-template/set-sepolicy| Ksud[libksud.so]
    Ksud --> Tpl[(/data/adb/ksu/profile/templates)]
    Ksud --> Sep[(/data/adb/ksu/profile/selinux)]
```

### Files (all inside the module unless noted)

| Batch | File | Purpose |
| --- | --- | --- |
| P1 | `profile/Groups.kt` (new) | AID table (gid, name, description), copied from upstream `profile/Groups.kt` (GPL-3.0 → GPL-3.0) |
| P1 | `profile/Capabilities.kt` (new) | capability table 0..40 |
| P1 | `AppProfileRules.kt` (new) | kernel limits, `normalize()`, `validate()` → `ProfileProblem?` |
| P1 | `test/.../AppProfileRulesTest.kt` (new) | boundary tests (32/33 groups, 63/64 domain, cap bits, namespace) |
| P2 | `ProfileTemplate.kt` (new) | template JSON codec (`fromJson`/`toJson`) + `toProfile()` expansion |
| P2 | `test/.../ProfileTemplateTest.kt` (new) | round-trip, unknown enum names ignored, missing fields defaulted |
| P2 | `ManagerRepository.kt` (edit) | `appProfile`, `saveAppProfile`, template CRUD, sepolicy get/set |
| P3 | `ui/AppProfileScreen.kt` (new) | the per-app screen (three modes + custom form) |
| P3 | `ui/ManagerScreen.kt` (edit) | superuser row becomes clickable → `onOpenProfile(entry)`; header gains a "templates" action |
| P3 | `ManagerStrings.kt` (edit) | ~30 new strings (EN/ZH) |
| P3 | `app/src/main/kotlin/com/ghostlock/app/ui/ManagerActivity.kt` (edit, host) | route state (`list` / `profile` / `templates`) with a `rememberSaveable` saver |
| P4 | `ui/TemplatesScreen.kt` (new) | template list, raw-JSON editor, create/delete, apply-to-app is done from the profile screen |
| P5 | `docs/development/manager-module.md` + `_ZH.md` | new section: screens/contracts/limits |
| P5 | `docs/analysis/device-gates/APP-03.md` (new) | device evidence for a custom profile + reboot persistence |
| P5 | `TODO.md` | close the item, record follow-ups |

## Pitfalls to encode in code (kernel behaviour, measured/read)

1. `allow_su = false` makes the kernel `memset` the root config
   (`allowlist.c:179-181`) — the UI must only show/save custom fields while the
   grant switch is on, and `normalize()` resets them otherwise.
2. An empty `selinux_domain` is rejected with `-EINVAL`
   (`allowlist.c:143-149`) — default `u:r:ksu:s0`, validation refuses blanks.
3. More than 32 groups makes the JNI **silently** return `false`
   (`jni.cc:305-308`) — clamp in `normalize()`, count shown as `n / 32`.
4. Capabilities only land in `effective` (`jni.cc:318`), and the kernel then
   copies `effective` into `permitted`/`bset` (`app_profile.c:194-196`) — the UI
   says so instead of pretending three sets are editable.
5. `template_name` is stored by the kernel but never resolved (only `memset`ed);
   template application must expand the fields before `setAppProfile`, otherwise
   the template is a label with no effect.
6. The profile is read at `su` time, so a running app keeps its old credentials —
   the screen says "takes effect on the next su" and offers no fake "apply".
7. `curr_uid` is the kernel's index key: every package of one uid (sharedUserId)
   shares the profile; the screen shows the uid explicitly.
8. `forbid_system_uid()` refuses root for `uid < 2000` except 1000, so a granted
   system app looks configured but cannot escalate — the screen notes it for
   those uids.

## Compatibility and rollback

- Additive: no wire/profile/Kotlin-route contract changes, no schema version
  bump. Removing the new screens (and the two `ManagerScreen` callbacks) returns
  the surface to today's behaviour; profiles already written stay valid because
  they are plain `app_profile` records in `.allowlist`.
- The vendored binaries stay byte-identical; templates/sepolicy are text files
  owned by ksud.

## Verification

- JVM: `./gradlew :manager:manager:testDebugUnitTest` (existing 3 + new
  `AppProfileRulesTest`, `ProfileTemplateTest`).
- Host: `./gradlew :app:assembleDebug` (zero warnings), `:app:testDebugUnitTest`
  (baseline: 3 pre-existing failures).
- Device: grant a test app a custom profile
  (`uid=2000, gid=2000, groups=[1000,1015], caps=[CAP_NET_RAW], domain=u:r:shell:s0,
  namespace=GLOBAL`), then inside that app `su -c 'id; grep CapEff /proc/self/status'`
  and compare; reboot and repeat (proves `.allowlist` persistence); finally set
  the package's sepolicy via a template and check `ksud profile get-sepolicy`.
- Evidence archived as `docs/analysis/device-gates/APP-03.md`.

## Remaining work (explicit)

- Multi-user (user 10) apps: the list is `getInstalledApplications` for the
  current user only; per-user profiles are out of scope.
- No editor for the full `rootTemplate` matrix of upstream (its "template
  marketplace"); we only support local templates in
  `/data/adb/ksu/profile/templates/`.
