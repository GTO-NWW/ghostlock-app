[English](app-application-refactor-plan.md) | 简体中文

# 把 Application 所有权收归 :app（2026-12-01）

## 状态与基线

- 分支 `local/drta`；改动前工作树：`46057958`（SYNC）加上未提交的 version catalog 批次。
- 影响范围：`:app`、`:drta`、`:ghostlock` 的启动类与清单，以及所有从 Application 强转取 Context 的调用点。
- 改动前 `com.mmbox.xbrowser.App`（`:drta`）是唯一的 Application：它继承
  `com.ghostlock.app.GhostlockApplication`（`:ghostlock`），只为了 GhostLock 的 `EntranceActivity`
  能写 `application as GhostlockApplication`。`:app` 自己没有任何 Application。
- 后果：`:drta` 编译离不开 `:ghostlock`；`:drta` 每个界面都用 `(application as App)` 取仓库。

## 问题

两个库的启动类之间只有单向继承关系，而且这条依赖在图上看不见（`:drta` → `:ghostlock` 实际来自
`implementation(project(":ghostlock"))`，不是一份写下来的契约）。再加第三个模块，或让 `:drta`
配另一个宿主，就得再复制一遍同样的继承技巧。

## 目标与约束

目标：`:app` 拥有唯一的 Application，并分别装好两个库的运行时；两个库都不引用对方的启动类。

非目标：

- 不改业务行为：`ShellInit`、语言、Bugly/Mixpanel、仓库、生命周期回调、主进程门禁都留在原处，顺序不变。
- 不改 `:shell` 壳层与 `third_party/manager` 管理面。
- 不碰攻击路径、native 代码、profile 与 GLK1 wire 格式。

## 实施的改动

| 文件 | 改动 | 原因 |
|---|---|---|
| `app/src/main/java/com/yhpl/app/GhostLockApp.kt`（新增） | 实现 `GhostlockHost` 的 Application；先装 `GhostlockApplication`，再调 `App.initialize(this)` | 合并后 APK 只有一个 Application，归 `:app` 所有 |
| `app/src/main/AndroidManifest.xml` | `android:name="com.yhpl.app.GhostLockApp"`；`tools:replace` 去掉 `android:name` | 两个库都不再声明 application 名，已无冲突 |
| `ghostlock/src/main/kotlin/com/ghostlock/app/GhostlockApplication.kt` | 变成普通组装根 `GhostlockApplication(application)` | 不再承担 Application 身份 |
| `ghostlock/src/main/kotlin/com/ghostlock/app/GhostlockHost.kt`（新增） | `interface GhostlockHost { val ghostlockRepository }` | Activity 需要的唯一契约，替代 `application as GhostlockApplication` |
| `ghostlock/.../ui/MainActivity.kt` | `(application as GhostlockHost).ghostlockRepository` | 同一个仓库，用类型安全的句柄而不是转到它并不是的类型 |
| `ghostlock/src/main/AndroidManifest.xml` | `<application>` 去掉 `android:name` | 合并后 APK 的 Application 由 `:app` 提供 |
| `drta/src/main/java/com/mmbox/xbrowser/App.java` | 不再是 Application：单例 + `initialize(Application)`、`instance()`、`application()` | `:drta` 不得引用 `com.ghostlock.app.*` |
| `drta/src/main/AndroidManifest.xml` | `<application>` 去掉 `android:name` | 同上 |
| `drta/src/main/java/com/mmbox/xbrowser/**`（17 个文件、31 处） | `(application as App)` / `(requireActivity().application as App)` → `App.instance()` | Application 不再是 `App` |
| `GeckoViewManager.java`、`WebSocketManager.java`、`RouterUtil.kt`、`BaiduLocationManager.java`（6 处） | `App.instance().getString(...)` / `Toast.makeText(App.instance(), ...)` → `App.instance().application()` | `App.instance()` 不再是 `Context` |

## 控制流

改动前：Android 运行时构造 `com.mmbox.xbrowser.App`，它从 `GhostlockApplication` 继承来的那一半是组装根。

```mermaid
classDiagram
    class Application
    class GhostlockApplication
    class App
    Application <|-- GhostlockApplication
    GhostlockApplication <|-- App
    App : +onCreate() super() then business init
```

改动后：`:app` 拥有 Application，按名字分别安装两个运行时。两个库的启动类不再继承任何类，所以任一库都能换宿主。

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

启动顺序（语义不变，但只有一条显式序列）：

```mermaid
sequenceDiagram
    participant RT as Android 运行时
    participant A as GhostLockApp
    participant G as GhostlockApplication
    participant D as com.mmbox.xbrowser.App
    participant S as ShellInit/ShellApp
    RT->>A: <init>（字段：GhostlockApplication(this)）
    RT->>A: onCreate()
    A->>A: super.onCreate()
    A->>D: initialize(this)
    D->>S: setContext(application) + applySavedLanguage
    alt 主进程（packageName == processName）
        D->>D: handleAPP()（Bugly、Mixpanel、仓库、生命周期回调）
        D->>S: onAppCreate()
    end
    Note over A,G: ghostlockRepository 在首个 Activity 访问时才创建
```

不变量：

- 合并后 APK 只有一个 Application，由 `:app` 声明（`com.yhpl.app.GhostLockApp`）。
- 库清单必须（MUST）不声明 `android:name`；库启动类必须（MUST）不继承 `Application`，也不引用别的模块的启动类。
- `GhostLockApp` 是 `GhostlockHost` 的唯一实现者。`createRepository()` 仍是唯一把数据实现绑定到领域端口的地方。
- 主进程门禁（`packageName.equals(processName)`）照旧守着 `handleAPP()` 与 `ShellInit.onAppCreate()`；
  `:manager` 等工具进程仍走轻量路径。
- 仓库从「每个 `EntranceActivity` 一个实例」变为「每个进程一个实例」（宿主里 lazy）。

## 验证证据

- [x] `./gradlew :app:assembleDebug` —— BUILD SUCCESSFUL。
- [x] `./gradlew :app:assembleRelease` —— BUILD SUCCESSFUL（R8），release dex 保住了 `com/yhpl/app/GhostLockApp`。
- [x] 合并清单（`build/app/intermediates/merged_manifests/debug/.../AndroidManifest.xml`）——
      `android:name="com.yhpl.app.GhostLockApp"`，drta 的 theme/icon/label 仍然胜出。
- [x] 对 debug APK 跑 `dexdump` —— `GhostLockApp` 的父类是 `Landroid/app/Application;`，实现
      `Lcom/ghostlock/app/GhostlockHost;`；构造器调用 `GhostlockApplication.<init>(Application)`；
      `onCreate` 先调 `Application.onCreate` 再调 `com.mmbox.xbrowser.App.initialize(Application)`。
- [x] `./gradlew :ghostlock:testDebugUnitTest` —— 95 个测试，仍是那 3 个既有基线失败
      （`ExporterAgreementTest`、`NativeDocumentEquivalenceTest`、`ProfileMigrationEquivalenceTest`，
      在 `46057958` 上表现一致）。
- [x] `./gradlew :profile-core:test :manager:manager:testDebugUnitTest` —— BUILD SUCCESSFUL。
- [x] `./gradlew :app:lintDebug` —— 无 error，新 Application 无 `Instantiatable` 问题。
- [x] `rg "as GhostlockApplication|extends GhostlockApplication|application as App"` —— 无匹配。

未执行：真机门禁（无设备连接）。本次不动攻击路径，所需门禁就是装包后冷启动；残余风险是编译器看不见的
运行期 `ClassCastException`，仓库里的强转已在本次改动中全量清理。

## 兼容与回滚

- `-PappId=`、`-PnativeLibName=` 不受影响：Application 类名是固定的，不是 `${applicationId}` 派生。
- 回滚即普通 revert：恢复 `App extends GhostlockApplication`，删掉 `GhostLockApp`、`GhostlockHost`
  接口与两个库清单里的 `android:name`。

## 明确保留

- `ShellInit` / `ShellApp`（`:shell` 门面）以及 drta 业务初始化顺序。
- 全部资源、主题、图标、launcher filter，以及 `:app` 清单里的各项覆盖项。
- `EntranceActivity` 的 ViewModel 工厂、`GhostlockViewModel`、仓库 API。
- `:app` 的 harness Activity（`com.yhpl.app.MainActivity`）与 `:manager` 进程的 Activity。

## 进度

- [x] `:ghostlock`：组装根 + `GhostlockHost` + `EntranceActivity`
- [x] `:drta`：启动单例、31 处强转、6 处 `Context` 调用
- [x] `:app`：`GhostLockApp` + 清单身份
- [x] 验证批次（debug/release 构建、单测、lint、dex 核对）
- [ ] 真机冷启动（主进程 + `:manager` 进程）
