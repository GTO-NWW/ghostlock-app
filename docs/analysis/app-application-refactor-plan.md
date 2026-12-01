[中文](app-application-refactor-plan_ZH.md) | English

# Move Application ownership into `:app` (2026-12-01)

## Status and baseline

- Branch `local/drta`; worktree state before the change: `46057958` (SYNC) plus the uncommitted
  version-catalog batch.
- Scope: `:app`, `:drta`, `:ghostlock` start-up classes, their manifests, and the call sites that
  took a `Context` from an `Application` cast.
- Before the change `com.mmbox.xbrowser.App` (`:drta`) was the only Application: it extended
  `com.ghostlock.app.GhostlockApplication` (`:ghostlock`) so that GhostLock's `EntranceActivity` could
  read `application as GhostlockApplication`. `:app` owned no Application at all.
- Consequence: `:drta` could not compile without `:ghostlock`, and every `:drta` screen reached its
  repositories with `(application as App)`.

## Problem

The dependency between the two library start-up classes ran in one direction only and was invisible
in the graph (`:drta` → `:ghostlock` came from `implementation(project(":ghostlock"))`, not from a
documented contract). Adding a third module, or building `:drta` against another host, forced the
same inheritance trick again.

## Goals and constraints

Goal: `:app` owns the single Application and installs both library runtimes separately; neither
library references the other's start-up class.

Non-goals:

- Change business behaviour: `ShellInit`, language, Bugly/Mixpanel, repositories, lifecycle
  callbacks, and the main-process gate stay where they were and run in the same order.
- Change the shell (`:shell`) or manager (`third_party/manager`) surfaces.
- Change the attack path, native code, profiles, or the GLK1 wire format.

## Changes implemented

| File | Change | Reason |
|---|---|---|
| `app/src/main/java/com/yhpl/app/GhostLockApp.kt` (new) | Application implementing the new `GhostlockHost`; installs `GhostlockApplication`, then calls `App.initialize(this)` | One owner for the merged APK's Application |
| `app/src/main/AndroidManifest.xml` | `android:name="com.yhpl.app.GhostLockApp"`; `android:name` dropped from `tools:replace` | The libraries no longer declare an application name, so there is no conflict left |
| `ghostlock/src/main/kotlin/com/ghostlock/app/GhostlockApplication.kt` | Becomes a plain composition root `GhostlockApplication(application)` | It holds no Application identity any more |
| `ghostlock/src/main/kotlin/com/ghostlock/app/GhostlockHost.kt` (new) | `interface GhostlockHost { val ghostlockRepository }` | The contract an Activity needs; replaces `application as GhostlockApplication` |
| `ghostlock/.../ui/MainActivity.kt` | `(application as GhostlockHost).ghostlockRepository` | Same repository, typed handle instead of a cast to a type the Application is not |
| `ghostlock/src/main/AndroidManifest.xml` | `android:name` removed from `<application>` | The merged APK's Application comes from `:app` |
| `drta/src/main/java/com/mmbox/xbrowser/App.java` | No longer an Application: singleton with `initialize(Application)`, `instance()`, `application()` | `:drta` must not reference `com.ghostlock.app.*` |
| `drta/src/main/AndroidManifest.xml` | `android:name` removed from `<application>` | Same as above |
| `drta/src/main/java/com/mmbox/xbrowser/**` (17 files, 31 sites) | `(application as App)` / `(requireActivity().application as App)` → `App.instance()` | The Application is no longer an `App` |
| `GeckoViewManager.java`, `WebSocketManager.java`, `RouterUtil.kt`, `BaiduLocationManager.java` (6 sites) | `App.instance().getString(...)` / `Toast.makeText(App.instance(), ...)` → `App.instance().application()` | `App.instance()` is no longer a `Context` |

## Control flow

Before: the Android runtime constructed `com.mmbox.xbrowser.App`, whose inherited
`GhostlockApplication` half was the composition root.

```mermaid
classDiagram
    class Application
    class GhostlockApplication
    class App
    Application <|-- GhostlockApplication
    GhostlockApplication <|-- App
    App : +onCreate() super() then business init
```

After: `:app` owns the Application and installs both runtimes by name. Each library start-up class
derives from nothing, so either one can be used with a different host.

```mermaid
classDiagram
    class Application
    class GhostLockApp {
      +ghostlockRepository GhostlockRepository
      +onCreate()
    }
    class GhostlockHost {
      <<interface>>
      +ghostlockRepository GhostlockRepository
    }
    class GhostlockApplication {
      +createRepository() GhostlockRepository
    }
    class DrtaApp ["com.mmbox.xbrowser.App"] {
      +initialize(Application)$
      +instance() App$
      +application() Application
    }
    Application <|-- GhostLockApp
    GhostlockHost <|.. GhostLockApp
    GhostLockApp --> GhostlockApplication : installs
    GhostLockApp ..> DrtaApp : initialize(this)
    GhostlockApplication ..> AndroidGhostlockRepository
```

Start-up order (unchanged semantics, one explicit sequence):

```mermaid
sequenceDiagram
    participant RT as Android runtime
    participant A as GhostLockApp
    participant G as GhostlockApplication
    participant D as com.mmbox.xbrowser.App
    participant S as ShellInit/ShellApp
    RT->>A: <init> (field: GhostlockApplication(this))
    RT->>A: onCreate()
    A->>A: super.onCreate()
    A->>D: initialize(this)
    D->>S: setContext(application) + applySavedLanguage
    alt main process (packageName == processName)
        D->>D: handleAPP() (Bugly, Mixpanel, repositories, lifecycle callbacks)
        D->>S: onAppCreate()
    end
    Note over A,G: ghostlockRepository is lazily built on first Activity access
```

Invariants:

- Exactly one Application in the merged APK, declared by `:app` (`com.yhpl.app.GhostLockApp`).
- Library manifests MUST NOT declare `android:name`; a library start-up class MUST NOT extend
  `Application` and MUST NOT reference another module's start-up class.
- `GhostLockApp` is the only implementer of `GhostlockHost`. `createRepository()` stays the only
  place that binds data implementations to domain ports.
- The main-process gate (`packageName.equals(processName)`) still guards `handleAPP()` and
  `ShellInit.onAppCreate()`; `:manager` and utility processes keep the light path.
- The repository is one instance per process (lazy in the host) instead of one per `EntranceActivity`.

## Verification evidence

- [x] `./gradlew :app:assembleDebug` — BUILD SUCCESSFUL.
- [x] `./gradlew :app:assembleRelease` — BUILD SUCCESSFUL (R8). The release dex keeps
      `com/yhpl/app/GhostLockApp`.
- [x] Merged manifest (`build/app/intermediates/merged_manifests/debug/.../AndroidManifest.xml`) —
      `android:name="com.yhpl.app.GhostLockApp"`, with drta's theme/icon/label still winning.
- [x] `dexdump` on the debug APK — `GhostLockApp` extends `Landroid/app/Application;`, implements
      `Lcom/ghostlock/app/GhostlockHost;`, its constructor calls
      `GhostlockApplication.<init>(Application)`, and `onCreate` calls
      `Application.onCreate` then `com.mmbox.xbrowser.App.initialize(Application)`.
- [x] `./gradlew :ghostlock:testDebugUnitTest` — 95 tests, the same 3 known baseline failures
      (`ExporterAgreementTest`, `NativeDocumentEquivalenceTest`, `ProfileMigrationEquivalenceTest`
      fail identically at `46057958`).
- [x] `./gradlew :profile-core:test :manager:manager:testDebugUnitTest` — BUILD SUCCESSFUL.
- [x] `./gradlew :app:lintDebug` — no errors, no `Instantiatable` findings for the new Application.
- [x] `rg "as GhostlockApplication|extends GhostlockApplication|application as App"` — no matches.

Not run: device gate (no device attached). The change does not touch the attack path, so the
required gate is an APK install with a cold start; the remaining risk is a runtime
`ClassCastException` from a cast the compiler cannot see, which the repository cast sweep removed.

## Compatibility and rollback

- `-PappId=` and `-PnativeLibName=` are unaffected: the Application class name is fixed, not
  `${applicationId}`-derived.
- Rollback is a plain revert: restore `App extends GhostlockApplication`, drop `GhostLockApp`, the
  `GhostlockHost` interface, and the `android:name` lines in the library manifests.

## Explicit preservation

- `ShellInit` / `ShellApp` (the `:shell` façade) and the drta business initialisation order.
- Every resource, theme, icon, launcher filter, and the `:app` manifest overrides.
- `EntranceActivity`'s ViewModel factory, `GhostlockViewModel`, and the repository API.
- The `:app` harness activity (`com.yhpl.app.MainActivity`) and the `:manager` process activity.

## Progress

- [x] `:ghostlock`: composition root + `GhostlockHost` + `EntranceActivity`
- [x] `:drta`: start-up singleton, 31 cast sites, 6 `Context` sites
- [x] `:app`: `GhostLockApp` + manifest identity
- [x] Verification batch (build debug/release, unit tests, lint, dex check)
- [ ] Device cold start (main process + `:manager` process)
