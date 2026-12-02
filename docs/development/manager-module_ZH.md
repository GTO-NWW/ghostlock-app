# 管理面（`third_party/manager`）

状态：已实现（B3-1）；真机门禁 `APP-02` 已把 T1（身份）与 T2（状态/超级用户屏）记为 PASS，模块安装/开关仍待测。英文版：
[`manager-module.md`](manager-module.md)。

一个 APK 两个面：攻击 runtime（Apache-2.0）+ KernelSU 管理面（GPL-3.0）。本页只讲第二个面：
代码在哪、怎么构建、哪些契约不能动。

## 1. 为什么独立成一个构建

| 关注点 | 决定 |
| --- | --- |
| 许可证边界 | 管理面改编自 GPL-3.0 的 KernelSU 用户态（`libksud.so`/`libkernelsu.so` 与 `Natives` JNI 契约）。放进独立 Gradle 构建后边界就是目录边界：`third_party/manager` 下不允许出现 `com.ghostlock.app.*`。 |
| JNI 身份 | `libkernelsu.so` 导出 `Java_me_weishu_kernelsu_Natives_*`，并按名字读 `Natives$Profile` 的字段，所以包名/类名/字段名固定，不参与中性改名。 |
| 双仓 | 目录写成可原样搬到 `ghostlock-manager` 仓：只依赖 AndroidX/Compose 与宿主打包的 vendored 库，不依赖宿主模块。唯一共享的文件是 `gradle/libs.versions.toml`（只有版本元数据），由 `settings.gradle.kts` 的 `versionCatalogs` 读取；独立成仓时把该文件复制过去，保留同样的 `from(files(...))` 接线即可。 |

## 2. 结构

```
third_party/manager/                     included build（GPL-3.0，含 LICENSE 与 README）
├── settings.gradle.kts                  仓库声明 + 复用宿主 version catalog + 为 sdk.dir 镜像宿主 local.properties
├── build.gradle.kts                     插件版本取自宿主 catalog（AGP、Kotlin）
└── manager/
    ├── build.gradle.kts                 android library、Compose、consumer R8 规则
    ├── consumer-rules.pro               保住 Natives 与 Natives$Profile 的名字
    └── src/main/kotlin/
        ├── me/weishu/kernelsu/Natives.kt        JNI 桥（改编自 KernelSU v3.3.1）
        └── com/ghostlock/manager/
            ├── ManagerRepository.kt            状态 / 超级用户 / 模块操作
            ├── RootShell.kt                    `su -c` 执行器（跑 ksud CLI）
            ├── KsuStatus.kt、SuEntry.kt、ModuleEntry.kt
            ├── ManagerStrings.kt               中英 UI 文案，由模块自带
            └── ui/ManagerScreen.kt              三个页签
```

## 3. 组件与数据流

管理面唯一的权威图（攻击路径的图在 `docs/development/engineering-standards.md`）。

```mermaid
flowchart TD
    UI["ManagerScreen（Compose，3 页签）"] --> R["ManagerRepository"]
    R -->|状态 / 超级用户| J["me.weishu.kernelsu.Natives（JNI）"]
    J --> K[libkernelsu.so vendored]
    K -->|ioctl| M[kernelsu.ko]
    R -->|模块 / 安装 / 开关| S["RootShell（`su -c`）"]
    S --> C["libksud.so vendored（ksud CLI）"]
    C --> F[("/data/adb/ksu/modules/**")]
    R --> P["PackageManager"]
    A[":ghostlock GhostlockUI"] -->|route GhostlockScreen.Manager| UI
```

## 4. 所有权与生命周期

| 对象 | 创建者 | 所有者 | 存活期 | 终结点 |
| --- | --- | --- | --- | --- |
| `ManagerRepository` | `GhostlockApp`（`remember(context)`） | 组合（composition） | 首帧到进程结束 | 随组合释放；不持有原生资源 |
| `Natives`（JNI 桥） | `libkernelsu.so` 的 `JNI_OnLoad` | 进程 | 整个进程 | 无需处理 |
| `RootShell` | `ManagerRepository` | 仓库实例 | 与仓库同寿 | 每个 `su` 子进程由 `Process.waitFor` 回收（20 s 后强杀） |
| 模块安装 zip | `installModule` | 仓库实例 | 单次操作 | `finally` 删除 |
| `libksud.so` 句柄 | `nativeLibraryDir` 路径 | APK | 进程 | 由系统卸载 |

## 4b. 管理器身份（为什么要自带 kernelsu.ko）

内核用 `is_manager() = ksu_manager_appid == current_uid() % 100000` 判断，而 `ksu_manager_appid` 只有两条来源：

1. `crown_manager()` —— 扫 `/data/app`，找包名等于编译期 `KSU_PACKAGE_NAME`、且签名匹配烘焙好的
   `KSU_EXPECTED_SIZE`/`KSU_EXPECTED_HASH` 的 APK（v3.3.1 发布版把两者都钉在 KernelSU 管理器上）；
2. `ksu_debug_manager_appid` —— 只有 `CONFIG_KSU_DEBUG` 构建才存在的模块参数。

`libksud.so` 内置的是发布版模块，两条都不满足：用它，包名 `com.sys.service` 的应用永远不是管理器，
所有超调用（以及 `su_compat` 重定向）都会被拒。因此 GhostLock 为每个 KMI 自带一份 `kernelsu.ko`
（`third_party/kernelsu/ko`，用 KernelSU v3.3.1 源码 + `CONFIG_KSU=m CONFIG_KSU_DEBUG=y` 构建），root script 里：

```
# sys_root.sh（负责 debug dump 的那个 shell）只负责装载
ksud insmod <home>/ko/<kmi>_kernelsu.ko allow_shell=0

# sys_root_tail.sh：独立会话的 worker，自己等模块出现
echo $(stat -c %u <home>) > /sys/module/kernelsu/parameters/ksu_debug_manager_appid
ksud late-load --kmi <kmi> --package-name <appId>          # 用户态阶段 + 管理器重启
```

身份写在 `late-load` 之前，所以即使管理器重启把 worker 一起带走，身份也已经落盘；两条路径（新装载与已加载）
都会写，重装换了 uid 也能在下次运行自愈。只有"模块已加载 **且** `/system/bin/su` 存在"（本次开机已跑完
用户态阶段）才跳过 `late-load`。
需要记住的后果：**管理面只在同一次开机内跑过一次攻击后可用**，因为模块是攻击装载的，不来自 boot 镜像。

已知限制：`track_throne()` 会让内核的管理器认知对齐编译期 `KSU_PACKAGE_NAME`，因此它若在我们的写入**之后**
执行，就会把 appid 置为 invalid（它认为"管理器被卸载了"）。它在模块 init 时执行（早于我们的写入），另外在
包的增删与 zygote 重启时也会执行 —— 所以装/卸任意应用、或软重启之后，身份会失效，直到下一次攻击重新写入。

## 4c. 桥接调用时机 / `ksu-module-boot`

`libkernelsu.so` 的 `get_info` 与 driver fd（`/proc/self/fd` 里的 `[ksu_driver]`）都是**进程内只取一次**
的缓存：模块装载前问过一次，这个进程余生都报 `version=-1` / `kernelUapi=0`，界面上就是
「本应用不是管理器」。因此：

- root script 在确认 `KernelSU module loaded` 后把本次 `boot_id` 写进 `<filesDir>/ksu-module-boot`；
- `ManagerRepository` 只有在标记与当前 `boot_id` 一致时才调用 `Natives`，否则返回
  `KsuStatus(moduleLoaded = false)`，界面提示「本次开机还没有装载 KernelSU —— 先执行一次攻击」；
  标记的读者是 `KsuBootMarker`（同一模块），`:ghostlock` 的 `RootStatus` 也复用它（§4d）；
- 重启后 `boot_id` 变化 ⇒ 自动回到「未装载」，不需要额外清理。

事实比缓存更强一层：`[ksu_driver]` 描述符是**进程创建时**由内核发下来的，所以
**任何在装载前创建的进程永远读不到 KernelSU**。因此管理面跑在自己的进程里
（`ManagerActivity`，`android:process=":manager"`）：打开界面时才创建；攻击成功的收尾
（`GhostlockMainActivity` 的 `GhostlockEffect.RootGranted`）用
`ActivityManager.killBackgroundProcesses` 把它丢掉，避免「装载前瞥过一眼」留下陈旧进程（见 §4e）。
（`ksud late-load` 自己那句 `am force-stop` 在前台 activity 的情况下并不会真正换进程，实测 `Start proc`
时间戳可以证明。）

### 屏幕自身的装饰

管理面自带 chrome，不借宿主的：`ManagerScreen` 自己加 `WindowInsets.systemBars` 与
`imePadding()`（targetSdk 37 强制 edge-to-edge，不加内边距的表头会**压在状态栏下面**），返回箭头来自
模块自己的 `res/drawable/manager_arrow_back.xml`，不依赖图标字体或宿主资源——模块必须能独立编译、
独立配色（许可证边界，只允许 `MaterialTheme`，不引 Miuix）。

## 4d. 业务面的 root 探测与授权入口（`RootStatus` / `GhostlockMainActivity`）

`:drta` 的「设备与权限」页只要一个布尔值——「这台设备有没有 root」——但 `:drta` 不能依赖
`:ghostlock`。答案就是 GhostLock 自己的状态：只有跑完一轮、模块装载之后才有 root，重启之后又
没了。所以桥是 §4c 那个标记的**实时查询**（`KsuBootMarker` 是本模块里唯一的读者），不是某一刻
拍下来的快照。「设备环境」这一步又不是系统权限，光有一个布尔值不够——未就绪时点「去授权」要能
打开真正干活的那一页，所以同一处还有第二个注入点（`installRootSetup` → `GhostlockMainActivity`）：

```mermaid
sequenceDiagram
    participant P as DevicePermissionActivity (:drta)
    participant D as DeviceEnvChecker (:drta)
    participant A as GhostLockApp (:app)
    participant R as RootStatus (:ghostlock)
    participant G as GhostlockMainActivity (:ghostlock)
    participant M as KsuBootMarker (manager)
    participant F as filesDir/ksu-module-boot
    A->>D: installRootProbe { RootStatus.isRooted(this) } (Application.onCreate，只装一次)
    A->>D: installRootSetup { startActivity(GhostlockMainActivity) } (同一处，只装一次)
    P->>D: check()（进入、onResume、点「重新检测」）
    D->>R: probe.isRooted()
    R->>M: loadedThisBoot(context)
    M->>F: 读标记（两个小文件：标记 + boot_id）
    R-->>D: 本次开机装载过模块即 true
    P->>D: openRootSetup()（未就绪时点「去授权」）
    D->>G: setup.open() → 显式 Intent（NEW_TASK）
    Note over P,G: 跑完一轮装载模块后退回本页，onResume 重新 check()
```

- probe **只装一次**，每次 `check()` 重新求值；`:drta` 在页面 onResume 和「重新检测」时重新问。
  不需要重新安装、不需要监听回调、不需要重启进程：装载前就存在的进程在下一问里也能答 true，
  重启后的下一问答 false。
- `Natives.isSuEnabled()`（管理面的「Su 兼容」）**刻意不做闸门**：它的答案按进程钉死（§4c），
  主进程通常在跑攻击之前就起来了，会一辈子报「未 root」。
- 注入之后，答案不与 `:drta` 本地的 su 路径 / `test-keys` / `which su` 启发式取并集；本地启发式
  只在没注入（单模块调试、宿主 JVM 单测）或 probe 抛异常时才跑。
- 调用方必须重问、不要缓存：`:drta` 在 `Dispatchers.IO` 上读。
- `installRootSetup` 的契约是 `DeviceEnvChecker.RootSetup`：宿主自己用 Application 起飞
  （`FLAG_ACTIVITY_NEW_TASK`），返回是否真的发起了跳转；`:drta` 不等结果，退回页面时 `onResume`
  重新 `check()`。未注入或抛异常都返回 false，页面弹提示而不是静默/崩溃。这是宿主侧唯一知道
  `GhostlockMainActivity` 的地方——`:drta` 既不依赖 `:ghostlock`，也不自己拼类名字符串。

## 4e. 攻击成功之后：给本应用自己的授权

装载了模块的那一轮之后，本应用就是管理器（§4b），所以管理面里第一条应该看到的就是自己、已授权、
而且 profile 真的有内容。因此成功路径顺手把本应用的超级用户条目写上：`allowSu`、root 模式为**自定义**
（不是模板）、参数照搬模板 skeleton，同时日志面板收起。`rootTemplate` 故意留 `null`：内核只存这个
名字、从不去解析，写成模板只会「看起来配了、其实没生效」。

```mermaid
sequenceDiagram
    participant V as GhostlockViewModel（主进程）
    participant A as GhostlockMainActivity
    participant F as filesDir/root-grant-pending
    participant S as RootGrantService（:manager）
    participant K as 内核（setAppProfile / profile 按进程缓存）
    V->>A: RootGranted（运行退出码 0）
    A->>A: 关日志面板 + Toast
    A->>F: markPending（写文件，不用 SharedPreferences）
    A->>S: killBackgroundProcesses，稍后（500 ms）启动服务
    S->>K: setAppProfile（本应用条目）
    K-->>S: true → 清掉标记
    Note over S,K: 写失败（kill 竞态、落在装载前进程）时保留标记，<br/>打开管理面时由 ManagerActivity 补写
```

| 模板 skeleton（`TemplatesScreen.skeleton()`） | `Natives.Profile` |
| -------------------------------------------- | ----------------- |
| `namespace: INHERITED` | `namespace = Natives.Namespace.INHERITED` |
| `uid`/`gid` = `ROOT_UID`/`ROOT_GID` | `uid = 0`, `gid = 0` |
| `groups: ["SYSTEM"]` | `groups = [1000]`（经 `Groups`） |
| 8 个 `CAP_*` 名字 | 位 `1,2,13,17,19,20,21,23`（经 `Capabilities`） |
| `context: "u:r:ksu:s0"` | 同 |
| `flags: ["NO_NEW_PRIVS"]` | `AppProfileRules.FLAG_NO_NEW_PRIVS` |
| `rules: []` | 不动（不调 `set-sepolicy`） |

两条约束决定了控制流：

- **写的人必须是装载之后创建的进程**：主进程跑的就是攻击，它早于装载存在，调不到 `Natives`（§4c），
  所以写入放在 `:manager`（`RootGrantService`，外加 `ManagerActivity` 的补写）；
- **跨进程交接用文件**（`<filesDir>/root-grant-pending`），不用 `SharedPreferences`（多进程不可靠）。
  文件在 = 欠一次写入；只有 `setAppProfile` 返回 true 才清标记，所以竞争输掉也不会丢，下一个 `:manager`
  进程会重试。

每轮成功都会重新打标记，即这套值**每次覆盖写**——在 app profile 界面手改过的配置，下一轮成功就被刷回。
`nonRootUseDefault` 与 `umountModules` 保持桥接默认值。

## 5. 不能破的契约

1. `me.weishu.kernelsu.Natives` 的类名、成员名与 `Profile` 字段名/类型
   （`consumer-rules.pro` 保证 R8 不改名/不删，构建里核对 mapping）。`Profile` 还有两处
   名字之外但同样要命的细节，因为**对象是 JNI 自己造的**
   （`GetMethodID("<init>", "()V")` + `NewObject` + `Set<T>Field`）：
   - 必须有一个真正的 `()V` 构造器（`constructor() : this("")`，上游 v3.3.1 的写法）；
     缺了它 `GetMethodID` 返回 null，CheckJNI 会在**第一个 allowSu=true 的 profile** 上崩：
     `JNI DETECTED ERROR IN APPLICATION: java_object == null in call to GetObjectClass`
     （栈在 `Java_me_weishu_kernelsu_Natives_getAppProfile`）；
   - `groups` / `capabilities` 必须是**可变**列表（`mutableListOf()`）：JNI 用 `List.add`
     往里塞，`emptyList()` 会抛 `UnsupportedOperationException`。
2. 超级用户屏的枚举依赖宿主清单里的 `QUERY_ALL_PACKAGES`：Android 11 起
   `getInstalledApplications` 只返回调用方「可见」的包（实测：不声明 3 个，声明后 433 个）。
   另外，没有 allowlist 条目的 app 不是错误——内核回 `-ENOENT`、JNI 给默认 profile
   （`allowSu = false`），这种 app 必须照常列出，不能跳过。
3. `ksud module list` 的 JSON 形状（`userspace/ksud/src/module.rs::list_module`）：
   数组元素是 `module.prop` 映射，`enabled`/`update`/`remove`/`action` 为
   `"true"`/`"false"` 字符串。由 `ModuleEntryTest` 覆盖。
4. vendored `libksud.so` 与 `libkernelsu.so` 必须逐字节不变
   （`third_party/kernelsu/v3.3.1/SHA256SUMS`）；管理面从
   `ApplicationInfo.nativeLibraryDir` 找 ksud，宿主必须继续打包它。
5. 管理器身份就是本应用包名（`SYS_KSU_PACKAGE` → `ksud late-load --package-name`）；
   管理面假定内核已把本应用当管理器（`Natives.isManager`）。
6. `com.ghostlock.app.RootStatus.isRooted()` 是宿主侧唯一的 root 答案（§4d）；它填的注入
   契约是 `:drta` 的 `DeviceEnvChecker.RootProbe`。同页「去授权」的入口契约是
   `DeviceEnvChecker.RootSetup`，实现的壳在 `:app`（`installRootSetup` → `GhostlockMainActivity`）。

## 6. 构建

```sh
./gradlew :app:assembleDebug                    # 宿主 + 管理面
./gradlew :manager:manager:testDebugUnitTest    # 模块解析单测
```

included build 的 Android SDK 从它自己的 `local.properties` 解析；
`third_party/manager/settings.gradle.kts` 在文件缺失时会从宿主镜像一次（该文件被 gitignore）。
设置 `ANDROID_HOME` 同样有效。

## 7. 三个页签

| 页签 | 数据来源 | 写入 |
| --- | --- | --- |
| 状态 | `Natives`：版本、内核/管理器 UAPI、安全模式、后置加载、LKM、su 兼容、umount、隐藏 SELinux；`Os.uname()`；`/sys/fs/selinux/enforce`；模块数 | 只读 |
| 超级用户 | 已安装应用 + `Natives.getAppProfile(pkg, uid).allowSu`（默认隐藏系统应用，可搜索） | `Natives.setAppProfile(...copy(allowSu = …))` |
| 模块 | `ksud module list`（JSON），SAF 选包 → `ksud module install`，开关 → `module enable|disable`，卸载、单模块动作 | `ksud` CLI |

## 8. 待办

| 项 | 说明 |
| --- | --- |
| `APP-02` 真机门禁 | 状态屏与超级用户屏 PASS（见 `docs/analysis/device-gates/APP-02.md`）；模块 zip 安装/开关、以及给另一个应用授权 root 仍待测。 |
| T1 身份 | 用模块自己的 `Natives.isManager` / `su -c 'id -u'` 是最干净的内核认管理器证据。 |
| T2 签名绑定 | 若内核同时绑 APK 签名，`setAppProfile`/模块操作会失败，R1 就退回自建 `.ko`。 |
| 仓库拆分 | 把该目录复制到 `ghostlock-manager` 仓，换成仓自带的 `settings.gradle.kts`，宿主依赖锁定到提交号。 |
