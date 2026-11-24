[English](single-app-manager-plan.md) | 中文

# 单 App 集成管理器计划（2026-11-24）

## 现状与基线

- 基线提交 `f44fa12a`（`main`）。实现分支：`very-not-stable-dev`。
- 这是一次重新开发的新 app：没有任何已发布构建，身份选择没有迁移成本。
  `com.ghostlock.app` 只是当前的开发名，不是兼容契约。
- 现在 GhostLock 只是两个 APK 中的一个：它从已装的 KernelSU 系管理器中借 `libksud.so`
  （`data/ManagerScanner.kt`、`AndroidGhostlockRepository.kt:1035`），root script 执行
  `"$KSUD" late-load --kmi "${AVER}-${KVER}"`（`src/core/attack/ops.cpp:395-398`）。
- 得到的 root 归那个管理器：late-load 之后，`su` 授权由模块持有的管理器身份决定，不是 GhostLock。
  GhostLock 只做一次 `su -c 'id -u'` 探针（`src/core/session/handoff_probe.cpp:69-84`）。
- LKM 模式按次启动：重启后没有任何组件重跑攻击（`AndroidManifest.xml` 没有 boot receiver）。
- 覆盖基线：`assets/kernel_profiles/index.conf` 79 个 release profile、
  `docs/kernel_profiles/SUPPORTED_DEVICES.md` 80 行机型、三条 middleware route、
  22 个带 `kernel_phys_*` 的 profile、一个可用 backend（`route/component_catalog.hpp`）。

## B0 结论（KernelSU v3.3.1，`docs/kernelsu/KernelSU_v3.3.1_32680-release.apk`）

APK 包名 `me.weishu.kernelsu`，versionCode `32680`，sha256
`b4a059ace71de2fa65cc7f12b1c58d55fc23ab25e057ee4230ce779742abe450`。

| 问题 | 证据 | 结论 |
|---|---|---|
| 管理器是否自带 `ksud` 与 LKM 镜像？ | `unzip -l` | `lib/arm64-v8a/libksud.so` 4,990,848 B（PIE 可执行文件，sha256 `4f7d5fd6…`）、`libkernelsu.so` 14,304 B（JNI 桥，sha256 `9a049296…`）；另有 x86_64 与 riscv64 |
| 内置哪些 KMI？ | `strings libksud.so \| grep -E 'android1[0-9]-'` | 8 个镜像：`android12-5.10`、`android13-5.10`、`android13-5.15`、`android14-5.15`、`android14-6.1`、`android15-6.6`、`android16-6.12`、`android17-6.18`。我们 profile 用到的 5 个 KMI 全在 |
| 管理器身份如何确定？ | `strings libksud.so \| grep -A2 'package-name'` | `ksud late-load --package-name <pkg>`，参数说明是"manager package name"。默认包名串是 `me.weishu.kernelsu`；模块拿到的装载参数是 `ksu_debug_manager_appid=<uid>` |
| 装载是否走 `insmod`？ | strings `load_module`、`BTF`、`ksu_bootstrap`、`KernelSU driver install syscall was blocked by seccomp` | 不走。ksud 把镜像写到 `/data/adb/ksud.ko`，再用 driver-install 系统调用 + BTF 驱动的 `load_module` 装进去，所以 vermagic 与模块签名都不构成门禁；真正的门禁是 seccomp，也就是我们的 W3 |
| ksud 会装哪些用户态？ | strings `/data/adb/ksu/...` | `/data/adb/ksu/bin/{ksud,busybox,bootctl,resetprop}`、`lib/libadbroot.so`、`log/`、`modules/`、`profile/`，以及 `/data/adb/ksud.ko` |
| 管理界面调用什么？ | `strings libkernelsu.so \| grep ^Java_` | `me.weishu.kernelsu.Natives` 上 21 个 JNI 函数：`isManager`、`isLkmMode`、`isLateLoadMode`、`isLkmBundled`、`getSuperuserCount`、`getAppProfile`/`setAppProfile`、`isSuEnabled`/`setSuEnabled`、`uidShouldUmount`、`getUserName` 等 |
| 列出 root 应用是否需要 `QUERY_ALL_PACKAGES`？ | `aapt2 dump permissions <manager>.apk` | 不需要。上游管理器一个都没声明，说明授权列表是用内核 uid + `PackageManager.getPackagesForUid` 拼出来的 |

对计划的影响：

1. **不建 `.ko` 构建线**，直接 vendor 预编译的 `libksud.so` 与 `libkernelsu.so`。管理器仓保留二进制、
   许可证声明与锁定的版本，不需要内核工具链。
2. 决策 4 的成本从"重编 `.ko`"降为一个 late-load 参数（`--package-name`）——除非内核同时绑定管理器
   APK 签名（见风险 R1 与测试 T2）。
3. 装载走系统调用，因此 **W3 清 seccomp 是硬前置**；GhostLock 已在
   `src/core/backend/cve_2026_43499_backend.cpp:334,539` 报告该失败。
4. 新增用户态残留：`/data/adb/ksud.ko` 与 `/data/adb/ksu/**`，按 L3 范围接受。

## 已定决策

| # | 决策 |
|---|---|
| 1 | 集成深度 **B**：精简管理面（su 列表、模块、状态），`ksud` 与模块镜像 vendor 自 KernelSU `v3.3.1` |
| 2 | **双仓**：`ghostlock-app`（Apache-2.0）+ `ghostlock-manager`（GPL-3.0），打包时合并 |
| 3 | 去特征范围 **L1 + L2**（对外身份与用户态痕迹），内核侧名字仍为 `kernelsu` |
| 4 | 包名 **Gradle 属性化**，每个 release 可以选择不同包名；无已发布构建，默认值可以直接取中性名 |
| 5 | 机型覆盖维持当前规模与流程，不新增第二个 CVE backend |
| 6 | 私有化构建：不再扫描别人的管理器；`cmp_disasm` 与真机门禁重跑 |

决策 1 保留管理面本身；`.ko` 改为 vendor（不构建），除非 R1 迫使自建。

### 命名占位（B1 开工前确认）

| 项 | 占位默认值 | 设置位置 |
|---|---|---|
| `appId` | `com.sys.service` | `-PappId=`，`build.gradle.kts` 默认值 |
| native 库名 | `libsys.so` | `-PnativeLibName=`，打包改名 |
| 用户态前缀 | `sys` → `sys_root.sh`、`SYS_HOME`、`sys-ksu-<stamp>.log`、`sys-tcp` | 两侧各一个常量 |
| 应用名与日志目录 | `系统服务`、`Download/sys-debug` | 5 个语言资源、`DefaultDebugLocation` |
| Kotlin 包名 | 除非采用可选改名，否则保留 `com.ghostlock.app` | `app/build.gradle.kts` |

## 目标与约束

目标：

- 一个 APK 完成：攻击 → late-load `kernelsu.ko` → 管理 root（授权、模块）。
- `ksud` 永远是我们自己的，并锁定到已知模块版本。
- `applicationId`、应用名、native 库名、用户态文件名与变量名可按构建选择，且不含 `ghostlock` 字样。

非目标：

- 内核侧改名（模块名、`/data/adb/ksu`、`su` 路径）以及 SUSFS 级隐藏。
- 第二个 CVE backend、新 route、批量扩 profile。
- Play Integrity、Zygisk、硬件证明层面的隐藏。
- 保留 `com.ghostlock.app` 这套身份或从它升级：那个名下没有发布过任何版本。

## 架构

```mermaid
flowchart LR
    subgraph APK["一个 APK（applicationId = appId）"]
        APP[":app GhostLock<br/>攻击 runtime · profile · 提取器<br/>Apache-2.0"]
        MGR[":manager<br/>su 列表 · 模块 · 状态<br/>GPL-3.0"]
        NAT["Natives 绑定<br/>me.weishu.kernelsu.Natives"]
        KSUD["libksud.so（vendor）<br/>ksud + 8 个 KMI 镜像"]
        KSU["libkernelsu.so（vendor）<br/>prctl/系统调用桥"]
    end
    APP -->|Compose 入口，同进程| MGR
    APP -->|GHOSTLOCK_KSUD、--ksu-manager-package| KSUD
    MGR --> NAT --> KSU --> MOD[内核中的 kernelsu.ko]
    KSUD -->|"late-load --kmi --package-name"| MOD
    APP --> NATIVE["lib&lt;name&gt;.so<br/>攻击 runtime"]
```

- `ghostlock-manager` 作为 `third_party/manager` 子模块，用 Gradle included build 引入
  （`settings.gradle.kts`），按提交号锁定。它装 GPL-3.0 界面、`Natives` 绑定（JNI 符号名由 vendored
  库决定，不能改）、vendored 的 `libksud.so` / `libkernelsu.so`、许可证声明与上游源码地址。
- JNI 绑定必须保持 `me.weishu.kernelsu.Natives` 这个包名与类名，因为 `libkernelsu.so` 导出的是
  `Java_me_weishu_kernelsu_Natives_*` 符号。
- `ksud` 从我们自己的 `nativeLibraryDir` 解析，现有打包方式已支持（`useLegacyPackaging = true`，
  可执行位保留）。
- 管理器包名以 `--package-name <appId>` 传给 `late-load`；Kotlin 通过新增的进程参数
  `--ksu-manager-package` 交给 native，root script 再嵌入。GLK1 wire 不新增字段。
- Shizuku、profile 流水线、GLK1 wire、三条 route 均不动。

## 改动后的控制流

```mermaid
sequenceDiagram
    participant U as 用户
    participant A as :app
    participant N as lib-name.so
    participant K as ksud
    participant M as kernelsu.ko
    participant G as :manager
    U->>A: Run
    A->>N: 带 GLK1 字节与 --ksu-manager-package 启动
    N->>N: W1 SELinux、W2 cred、W3 seccomp
    N->>K: root script：load_policy，然后 late-load --kmi --package-name
    K->>K: 写 /data/adb/ksud.ko，driver install 系统调用
    K->>M: load_module，带 ksu_debug_manager_appid
    M-->>N: /proc/modules 出现 kernelsu
    N-->>A: handoff 探针（模块可见且 enforce 已恢复）
    A->>G: 切到管理界面
    G->>M: Natives 调用：isManager、app profile、feature
```

不变量：

- 攻击序列、W1/W2/W3 的 verify 顺序、资源准备与回收顺序不变；只改 root script 文本与用户态名字。
- `ksud` 仍在攻击前解析并通过 `GHOSTLOCK_KSUD` 传入，和今天一致；新包名参数与它并列，不走 profile。
- profile 门禁（精确 `uname -r`）与 GLK1 v2 wire 保持不变。

## 所有权与生命周期（核心代码审查）

| 资源 | 创建 | 所有者 | 使用者 | 终结点 | 释放者 |
|---|---|---|---|---|---|
| `nativeLibraryDir` 上的 `libksud.so`、`libkernelsu.so` | APK 打包 | Android 包管理器 | Kotlin 解析、root script、`Natives` | 进程退出 | 卸载 |
| `libksud.so` 内的 `kernelsu.ko` 镜像 | vendor 的上游构建 | ksud | ksud `late-load` | `load_module` 之后 | 模块卸载（重启） |
| `/data/adb/ksud.ko` | ksud 每次 late-load | ksud | 内核装载器 | 装载完成 | 不删除（接受的残留） |
| `/data/adb/ksu/**` | ksud install 阶段 | ksud | 管理界面、模块运行时 | 跨重启 | 卸载 |
| `GHOSTLOCK_KSUD`、`--ksu-manager-package` 的值 | Kotlin 启动前 | `RuntimeConfig` 字符串 | root script 文本 | script 退出 | `RuntimeConfig` 析构 |
| root script fd | 既有 `ops.cpp` 路径 | `RuntimeConfig` / `UniqueFd` | root child exec | 既有终结点 | 不变 |
| 每次运行的 ksu 日志路径 | Kotlin 每次运行 | `RuntimeConfig` | handoff 探针 | 运行结束 | 不变 |

不新增可变全局。vendored 库与模块文件是静态资源，进程内没有生命周期，不进入 waiter/PI 回收闭包。

## 改动清单

### B0 —— 验证 spike

| 检查 | 状态 | 结论 |
|---|---|---|
| 内置 KMI 清单 | 完成 | 8 个镜像，我们需要的 5 个全在 |
| 管理器身份形式 | 完成（二进制层） | `late-load --package-name`，默认 `me.weishu.kernelsu`，装载参数 `ksu_debug_manager_appid` |
| 装载机制 | 完成 | 系统调用 + BTF `load_module`，不是 `insmod` |
| 管理 JNI 面 | 完成 | `me.weishu.kernelsu.Natives` 上 21 个函数 |
| 真机 T1：我们的包名被接受 | 待做 | 见验证矩阵 |
| 真机 T2：签名绑定 | 待做 | 决定 R1 |

### B1 —— 对外身份（L1）

| 文件 | 改动 | 原因 |
|---|---|---|
| `build.gradle.kts` | 新增 `appId` / `nativeLibName` 属性，默认值就是中性名；打包改名用它 | L1、决策 4 |
| `app/build.gradle.kts` | `applicationId = appId`；`namespace` 不动；打包项跟随新库名；把 vendored `libksud.so` / `libkernelsu.so` 加进 `jniLibs` | L1、决策 1 |
| `app/src/main/AndroidManifest.xml` | 删掉 `QUERY_ALL_PACKAGES` 与 7 条管理器 `<package>`；保留 `<package android:name="moe.shizuku.privileged.api" />`，`getPackageInfo` 需要它 | 不再扫描其它包，Shizuku 检测照旧 |
| `data/ManagerScanner.kt`、`ManagerScannerTest.kt`、`ManagerScannerScanTest.kt` | 删除 | 决策 6 |
| `data/AndroidGhostlockRepository.kt`、`shizuku/GhostlockUserService.kt` | `resolveKsudPath` 直接返回 `File(nativeLibraryDir, "libksud.so")`；缺失即报错 | 决策 1、6 |
| `ui/GhostlockUI.kt`、`ui/GhostlockViewModel.kt` | 去掉 *Root manager* 设置项，加管理入口 | B3 界面 |
| `res/values*/strings.xml`（5 个语言） | 新应用名，删除 `manager_*` 字符串 | L1 |
| `res/mipmap-*` | 中性图标 | L1 |
| `.gitignore` | 新打包库名 | 构建卫生 |
| Kotlin `namespace` 与包目录（可选） | 一次 IDE 重构把 `com.ghostlock.app` 换成中性包名（157 处） | L1：`dumpsys`、堆栈、`BuildConfig` 都不再带旧字样 |

### B2 —— 用户态痕迹（L2）

| 文件 | 改动 | 原因 |
|---|---|---|
| `src/core/session/runtime_paths.h`、`runtime_config.h/.cpp` | 文件名与环境变量名由同一个短前缀派生；新增管理器包名字段；同步默认值 | L2 与新参数 |
| `src/core/attack/ops.cpp` | root script 使用新文件名；删掉六条 `find /data/app` 的 ksud 分支；`late-load` 增加 `--package-name "$MANAGER"` | L2 与决策 1 |
| `src/core/main.cpp` | 解析 `--ksu-manager-package <pkg>` | 新输入 |
| `src/core/route/tcp_zerocopy_route.cpp` | 中性的 `memfd` 名字 | L2 |
| `src/core/kernel/target.h` | 中性的 `BUILD_VARIANT_LABEL` | L2 |
| `data/AndroidGhostlockRepository.kt`、`domain/model/GhostlockModels.kt` | `ksuLogName`、`NativeLogFileName`、`DefaultDebugLocation`、环境变量键、新参数 | L2 |
| `src/core/tests/runtime_paths_test.cpp`、`app/src/test/**` | 固定向量跟随新名字 | 测试跟随行为 |

CLI 参数 `--ghostlock-app-call` 的改名如果成本仍限于 `main.cpp` 与 Kotlin 启动行，就放在本批次；
否则保留，并作为"已接受的残留"记录。

### B3 —— 集成管理器

| 文件 | 改动 | 原因 |
|---|---|---|
| 新仓 `ghostlock-manager` | `:manager` 模块：三屏（su 列表、模块、状态）、21 个函数的 `Natives` 绑定、`vendor/kernelsu/v3.3.1/arm64-v8a/{libksud.so,libkernelsu.so}` 含 sha256 与声明 | 决策 1、2 |
| 管理器的 su 屏 | 按 uid 枚举内核侧 profile（`getSuperuserCount` + `getAppProfile`），用 `getPackagesForUid` 解析名字，用 `setAppProfile` / `isSuEnabled` 开关 | B0：不需要 `QUERY_ALL_PACKAGES` |
| 管理器的模块屏 | 列 `/data/adb/modules`、安装 zip、启用/禁用、执行 action —— 走我们自己的 `ksud module …` | 决策 1 |
| 管理器的状态屏 | `isManager`、`isLkmMode`、`isLateLoadMode`、`isLkmBundled`、`getVersion`、功能开关（`isSelinuxHideEnabled`、`isKernelUmountEnabled`、`isSuEnabled`） | B0：JNI 已提供 |
| `settings.gradle.kts` | `includeBuild("third_party/manager")` | 决策 2 |
| `app/build.gradle.kts` | `implementation(project(":manager"))` | 决策 1 |
| `ui/MainActivity.kt` | 首页可达管理入口 | 界面 |
| 许可证文件 | vendored GPL-3.0 用户态与 GPL-2.0 模块的 `NOTICE`，上游 tag `v3.3.1` 与源码地址 | 决策 2 |
| `README.md`、`README_ZH.md` | 安装步骤变为一个 APK，删掉"先装 root 管理器" | 文档跟随行为 |
| `AGENTS.md` | 架构增加管理层与双仓规则 | 结构变化 |

## 兼容性与回滚

- `com.ghostlock.app` 名下没有发布过任何版本，所以不需要保留升级路径，也没有用户数据、
  Shizuku 授权或导入 profile 需要迁移。
- 不带属性的构建本身就使用中性身份；属性的作用是让后续某个 release 换名时不用改代码。
- 签名必须稳定：若 T2 证明内核绑定管理器 APK 的大小与 hash，则签名与 APK 内容都进入该身份。
- 回滚 = 一个属性 + 一行依赖 + 一个子模块提交号。管理入口藏在一个 Compose 路由后面，
  去掉依赖即回到双 APK 流程。

## 验证矩阵

| 批次 | 命令 | 期望 |
|---|---|---|
| 全部 | `make -C src native-host-tests` | PASS |
| 全部 | `make -C src ghostlock`（NDK） | 零告警 |
| 全部 | `make -C src lint-tidy` | 零 findings |
| 全部 | `./gradlew :app:testDebugUnitTest` | PASS |
| B1 | `./gradlew :app:assembleDebug -PappId=com.example.a`，再 `aapt2 dump badging` | `package=com.example.a`；`aapt2 dump permissions` 中无 `QUERY_ALL_PACKAGES`；真机上 Shizuku 版本仍可读 |
| B1 | `unzip -l app-debug.apk` | 只有新库名，另有 `libksud.so` 与 `libkernelsu.so`；没有 `libghostlock.so` |
| B2 | `python3 tools/cmp_disasm.py <f44fa12a 基线二进制> build/native/ghostlock` | 8 个攻击函数 IDENTICAL（strict）或有已复核的注解差异；攻击代码与准备/回收顺序不变 |
| B3 T1 | 真机：跑一次后 `ksud get-info`、`Natives.isManager()`、app 内 `su -c 'id -u'` | 管理器身份被接受；`id -u` = 0 |
| B3 T2 | 真机：对照 `Natives.getVersion` 与 `late-load` 退出状态，检查是否有签名校验 | 身份未绑定签名；若绑定，退回自建 `.ko`（R1） |
| B3 T3 | 真机：安装一个测试模块 zip 并在同一次启动内开关 | 模块列表、安装、开关均生效 |
| B3 | 真机门禁 `APP-01`（冷机、固定 CPU 对、单 route、模块未加载） | `grep kernelsu /proc/modules` 命中、`su -c 'id -u'` = 0、`getenforce` = Enforcing；按 `docs/analysis/device-gates/APP-01.md` 归档 |
| B3 | 真机门禁 `APP-02` | 管理面给另一个 app 授权生效；模块安装与开关在同一次启动内生效 |

`APP-*` 是新门禁前缀；第一份门禁落地时同步写进 `AGENTS.md`。

## 明确保留

- `src/core/kernelsnitch/` 与 `LegacyProfileConverter.kt` 的 v1 转换。
- GLK1 wire 版本 `2` 与 profile schema；不新增格式版本。
- `profile/model.h` 的 route 目录与 Kotlin `RouteKind.kt` 的一致关系；不新增 route。
- 所有 profile 文件、`index.conf`、模板与提取器。
- 攻击算法本体（owner/waiter/consumer 线程、payload）与 PI 内存回收顺序。
- Shizuku 执行路径与 recommend_shizuku 行为。

## 风险

| 风险 | 影响 | 应对 |
|---|---|---|
| R1：模块绑定管理器 APK 签名（strings `GetSign — Get apk size and hash`） | 改名后的管理器被拒，vendored 镜像不可用 | 先做 T2；退回自建 `.ko`，用 `MANAGER_PACKAGE` 与固定签名 |
| R2：vendored `libksud.so` 是固定构建，下次升级有内核 UAPI 漂移 | 升级后管理调用失效 | 锁定 `v3.3.1`；每次升级重跑 T1–T3 与 `APP-01/02` |
| R3：driver-install 系统调用被 seccomp 过滤 | W3 失败的机型 late-load 也失败 | 与今天一致；script 已报告被拦的系统调用，门禁记录 seccomp 状态 |
| R4：`/data/adb/ksud.ko` 与 `/data/adb/ksu/**` 留在盘上 | 检测面 | 按 L3 范围接受，列为残留 |
| R5：子模块与双仓构建 | 可复现构建依赖固定检出 | 锁定提交号；子模块缺失时显式失败 |
| R6：root script 属攻击关键路径 | 门禁基线失效 | 用 `f44fa12a` 重建 `cmp_disasm` 基线，记录注解差异 |
| R7：Apache-2.0 APK 内含 GPL-3.0 用户态与 GPL-2.0 模块 | 许可证边界 | 双仓分离、NOTICE、锁定上游 tag 与源码地址 |

## 进度

- [x] B0 二进制层 spike 已回填
- [ ] B0 真机 spike T1、T2
- [ ] B1 身份批次（构建、`aapt2`、单测）
- [ ] B2 痕迹批次（`f44fa12a` 基线 `cmp_disasm`、真机门禁 `APP-01`）
- [ ] B3 管理器仓与打包
- [ ] B3 真机门禁 `APP-01`、`APP-02` 归档
- [ ] 文档同步（`README`、`README_ZH`、`AGENTS.md`）
