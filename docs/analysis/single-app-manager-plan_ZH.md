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
| 装载完成后管理器 App 会怎样？ | 真机日志 `ghostlock-debug-log/20261129-194552` 与 `20261129-203220`，以及 strings `Restarting KernelSU Manager `、`am` + `force-stop`、`/me.weishu.kernelsu.ui.MainActivity` | `late-load` 会无条件重启管理器：先 `am force-stop <managerPackage>`，再 `am start -n <managerPackage>/me.weishu.kernelsu.ui.MainActivity`。不传 `--package-name` 时是设备上原本的 KernelSU App（于是"打开原本 KernelSU"）；传了就变成 force-stop **我们自己** |

对计划的影响：

1. **不建 `.ko` 构建线**，直接 vendor 预编译的 `libksud.so` 与 `libkernelsu.so`。管理器仓保留二进制、
   许可证声明与锁定的版本，不需要内核工具链。
2. 决策 4 的成本从"重编 `.ko`"降为一个 late-load 参数（`--package-name`）——除非内核同时绑定管理器
   APK 签名（见风险 R1 与测试 T2）。
3. 装载走系统调用，因此 **W3 清 seccomp 是硬前置**；GhostLock 已在
   `src/core/backend/cve_2026_43499_backend.cpp:334,539` 报告该失败。
4. 新增用户态残留：`/data/adb/ksud.ko` 与 `/data/adb/ksu/**`，按 L3 范围接受。
5. 管理器重启指向的是一个硬编码 activity。传 `--package-name` 把归属挪到我们这边，但 activity 后缀
   仍是 `me.weishu.kernelsu.ui.MainActivity`，所以 App 里声明同名 `activity-alias` 指向
   `.ui.MainActivity`。该别名是我们自己 manifest 里一个可被查询的 `me.weishu.*` 符号，L2 接受；
   若将来必须彻底抹掉，可用等长改写 vendored 字符串的字节级方案。

### 管理器重启：实测时序

```
late-load --kmi android14-6.1                     （未传 --package-name）
  └─ managerPkg = "me.weishu.kernelsu"            （编译期默认值）
     装载参数 ksu_debug_manager_appid = <该 App 的 uid>
     驱动就绪 → am force-stop <managerPkg>
              → am start -n <managerPkg>/me.weishu.kernelsu.ui.MainActivity
       └─ 原本的 KernelSU 界面来到前台，su 列表归它所有
```

传了 `--package-name com.sys.service`（运行 `20261129-203220`）后同一套动作落到我们身上，代价是
丢掉正在跑的进程：

| 观察 | 含义 |
|---|---|
| `[ksu] [*] ksud=… manager=com.sys.service` 之后 `late-load exit=0` | 参数被接受，模块把我们这个 uid 记为管理器（测试 T1） |
| 归档日志停在 `temp su uid=0; watching kernelsu.ko`，既没有 `[+] KernelSU module loaded`，也没有 handoff 探针结果 | 重启 force-stop 掉 uid 10338，App 与 exec 出来的 `libsys.so` 子进程一起死在 handoff 中间。root script 是 uid 0，活了下来，于是它在 App 消失后继续写这份按次 ksu log |
| 同一目录里没有第二条 `GhostLock … build` 头 | 重启只是 `am start`，App 不会自己再跑一遍 |
| 走"模块已加载"快路径的运行不会重启任何东西 | 根本没调用 ksud，自然没有 `am force-stop`/`am start`。选路的 `/proc/modules` 判据本身抖动（某些 enforce 状态下读不到），所以同一构建有时仍会 late-load 并重启 |
| 快路径的 ksu log 停在 `restoring enforcing`，没有 trap 里的 dump | shell 在 `echo 1 > /sys/fs/selinux/enforce` 之后被 SIGKILL 或冻结，trap 没跑。脚本现在改为在标记之前 dump、在标记之前记录 `selinux tail: enforce=…`，并在末尾追加 `script tail done` 作为完成见证 |

需要为之设计的三点（风险 R9）：

1. handoff 的验证结果永远无法由 native 进程汇报，只能由 root script 落盘、App 重启后认领，否则结果丢失。
   已实现：`RunLogTail` + `GhostlockRepository.adoptFinishedRunLogs()` 把已有结论的按次 ksu log
   复制进它自己的 debug 目录（`ghostlock-handoff-*.log`）并删除孤儿；仍无结论（还在跑）的保持原样。
2. `.ghostlock_run_state.json` **不会**停在旧状态：七个步骤在 backend 进入 handoff 之前都已被报为
   `completed`，`RunStateCodec.parseStuckStep` 保持 null，不会弹"运行中断"对话框。
3. 按次 ksu log 变成孤儿：下一次运行会新建一份，这次运行的收尾行永远进不了归档。由上一条的认领修复。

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
| 真机 T1：我们的包名被接受 | 完成（APP-02） | 运行期 appid + 自建 KO 的 `ksu_debug_manager_appid`；`Natives.isManager == true`、`UAPI 5 / 5` |
| 真机 T2：签名绑定 | 完成（APP-01/02） | 发布版 KO 确实绑 `KSU_PACKAGE_NAME`+签名 ⇒ 触发 R1；自建 KO 走 debug 参数，不绑 |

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
| `src/core/session/runtime_paths.h`、`runtime_config.h/.cpp` | 文件名与环境变量名由同一个短前缀派生；新增 `ksu_manager_package` 字段（读 `GHOSTLOCK_KSU_PACKAGE`）；抽出公用的 `shell_single_quote_escape` 供 `ksud_path` 复用 | L2 与新参数 |
| `src/core/attack/ops.cpp` | root script 使用新文件名；删掉六条 `find /data/app` 的 ksud 分支；增加 `MANAGER='…'`，`late-load` 带 `--package-name "$MANAGER"`（条件执行，CLI 运行保持上游默认行为） | L2 与决策 1 |
| `app/src/main/AndroidManifest.xml` | `activity-alias` `me.weishu.kernelsu.ui.MainActivity` → `.ui.MainActivity` | B0 的管理器重启 |
| `src/core/route/tcp_zerocopy_route.cpp` | 中性 `memfd` 名 `sys-tcp` | L2 |
| `src/core/kernel/target.h` | `BUILD_VARIANT_LABEL = sys_oplus` | L2 |
| `src/core/session/victim_process.cpp` | victim 线程名 `sys_leaf_0123456`（PR_SET_NAME 只留 15 字符） | L2 |
| `src/core/main.cpp` | `--ghostlock-app-call` → `--sys-app-call` | L2，出现在 `/proc/<pid>/cmdline` |
| `data/AndroidGhostlockRepository.kt`、`shizuku/GhostlockUserService.kt`、`domain/model/GhostlockModels.kt` | `ksuLogName`、`NativeLogFileName`、`DefaultDebugLocation`、环境变量键（两条启动路径都传 `packageName`） | L2 |
| `src/core/tests/runtime_paths_test.cpp`、`app/src/test/**` | 固定向量跟随新名字 | 测试跟随行为 |

已改名的值（L2 面，全部去品牌）：

| 面 | 改前 | 改后 |
|---|---|---|
| root script | `.ghostlock_root.sh` | `sys_root.sh` |
| 按次 ksu log | `ghostlock-ksu-<stamp>.log` / `.ghostlock_ksu.log` | `sys-ksu-<stamp>.log` / `sys_ksu.log` |
| iomem 缓存 / policy 临时文件 | `.ghostlock_iomem` / `.ghostlock_policy.XXXXXX` | `sys_iomem` / `sys_policy.XXXXXX` |
| native stdout 日志 | `.ghostlock_native.log` | `sys_native.log` |
| 运行状态文件 | `.ghostlock_run_state.json` | `sys_run_state.json` |
| 调试目录 | `Download/ghostlock-debug-log` | `Download/sys-debug` |
| 归档文件名 | `ghostlock-<entry>-<n>.log` | `sys-<entry>-<n>.log` |
| 偏好文件 | `ghostlock_prefs`、`ghostlock_edit_session` | `sys_prefs`、`sys_edit_session` |
| 提取器临时文件 | `ghostlock_ota_<name>.img` | `sys_ota_<name>.img` |
| 环境变量 | `GHOSTLOCK_HOME`、`GHOSTLOCK_KSU_LOG`、`GHOSTLOCK_KSUD`、`GHOSTLOCK_KSU_PACKAGE` | `SYS_HOME`、`SYS_KSU_LOG`、`SYS_KSUD`、`SYS_KSU_PACKAGE` |
| argv | `--ghostlock-app-call` | `--sys-app-call` |
| memfd / 变体标签 / victim comm | `ghostlock-tcp`、`ghostlock_oplus`、`ghostleaf_…` | `sys-tcp`、`sys_oplus`、`sys_leaf_…` |
| Shizuku 工作线程 | `ghostlock-shizuku-*` | `sys-shizuku-*` |

头文件 guard、命名空间、Kotlin 包名与 AIDL descriptor 保留旧名：它们只在编译期可见，包名改名是单独决策。

与初稿的偏差：管理器包名走进程环境 `GHOSTLOCK_KSU_PACKAGE`，而不是 `--ksu-manager-package` argv。
`RuntimeConfig::init()` 在 backend 内（`cve_2026_43499_backend.cpp:434`）于 argv 解析之后执行并会清空
快照，argv 写入的字段除非一路穿到 pipeline 否则会被丢掉。该变量属于进程身份，与 `GHOSTLOCK_KSUD`
同类；为空时仍表示"沿用上游默认"，`--load-prebuilt-profile` 的 CLI 运行行为不变。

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
| B3 T1 | 真机：跑一次后 `Natives.isManager()`、状态屏 `UAPI` | **PASS**：`manager=true version=32680 kernelUapi=5 managerUapi=5 lkm=true lateLoad=true superusers=1`（APP-02） |
| B3 T2 | 真机：核对内核 `uapi` 与 `late-load` 结果 | **PASS**（自建 KO 路线）：身份来自运行期参数，与 APK 签名无关 |
| B3 T3 | 真机：安装一个测试模块 zip 并在同一次启动内开关 | 模块列表、安装、开关均生效 |
| B3 | 真机门禁 `APP-01`（冷机、固定 CPU 对、单 route、模块未加载） | `grep kernelsu /proc/modules` 命中、`su -c 'id -u'` = 0、`getenforce` = Enforcing；按 `docs/analysis/device-gates/APP-01.md` 归档 |
| B3 | 真机门禁 `APP-02` | 状态/超级用户屏 PASS；模块 zip 安装与开关往返仍未测（见 APP-02 未覆盖 1） |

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
| R8（已解决）：root script 以 uid 0 运行、SELinux 域是 **`kernel`**（SID 来自 `init_cred`，日志里是 `selinux tail: … label=u:r:kernel:s0`），因此 `/storage/emulated/0` 只在 permissive 时可写。2026-11-30 的 A/B：00:19:44 快路径运行在 `getenforce` 为 `Permissive` 时把 dmesg/iomem/kernel-info 直接写进运行目录；`late-load` 运行（模块 init 先恢复 enforcing）一个 dump 文件都没有 | 门禁证据缺内核日志附件 | `dump_debug()` 现在在 enforce 恢复之前、标记之前执行，记录 `uid`/`enforce`/`ls -ld` 与 mkdir errno，失败回落到 `$HOME_DIR/sys-dump`，App 再认领进调试目录；已由 00:19:44 那次原地 dump 验证 |
| R9：ksud 在 `late-load` 之后 force-stop 管理器（也就是我们） | App 与 native 进程在 handoff 中间被杀，本次结论与日志尾巴一起丢失 | 这是当管理器的固有代价：重启后认领 root script 留下的日志，并把"late-load 之后进程被杀"当作正常收尾 |
| R10（已解决）：脚本那句 `echo 1 > /sys/fs/selinux/enforce` 确实生效——native 探针紧接着读到 `enforce=1 (enforcing)`，快路径的 enforcing 就是它恢复的 | 运行结束后可能留在 permissive | 新增的 `[*] enforce restore: now=… label=…` 行在尾部存活时记录；尾部被截断时以探针值为准 |

### 认领（R9）——等写完，而不是读一次
ksud 在 `late-load` 之后约 1 s 就重启管理器，那时 root script 还在轮询模块、还在写尾巴，所以启动时读到的是**没有结论**的日志；最初的实现把它当"仍在运行"跳过，且每个 ViewModel 只尝试一次 → 永远丢失。现在 `awaitRunLogTail()` 以 `script tail done`（或"有结论 + 连续 4 次轮询不变"，上限 12 s）为完成条件，真正在跑就保留日志、下次前台重试，超过 10 分钟无结论按 `no verdict` 归档；`awaitDirectorySettled()` 对 `sys-dump` 回落目录做同样处理。认领在每次前台（`refreshAccessStatus`）都会跑，且归档成功前不删任何东西。

### root script 的顺序：要紧的东西都放到 force-stop 之前
`late-load` 运行的按次日志停在 `temp su uid=0; watching kernelsu.ko`，EXIT trap 从未执行（没有 `sys-dump`、没有 `[!] debug dump`），停止时刻与 app 死亡重合（`late-load` 返回后 0.1 s）。脚本与 app 同 cgroup，**在本机活不过 `am force-stop`**；`--package-name` 之前那批尾巴完整，只是因为当时 ksud 去 force-stop 未安装的 `me.weishu.kernelsu`，我们的 app 根本没死。修法：`selinux tail` 与 `dump_debug` 挪到模块装载**之前**（那时还是 permissive，dump 能写进 `/storage`），结论行改用 ksud 的退出码，而不是脚本永远活不到的 5 s `/proc/modules` 轮询；新增 `[*] cgroup=… ppid=… pid=…` 记录 cgroup 供后续分析。

## T1/T2 已答（2026-11-30）：内核的管理器身份是编译期钉死的

证据来自发布版模块（`lkm-aarch64-android14-6.1_kernelsu.ko`，v3.3.1）：

| 探测 | 结果 |
| --- | --- |
| `strings kernelsu.ko | grep ksu_debug_manager_appid` | **0 次命中** → 发布版没有 `CONFIG_KSU_DEBUG`，没有运行时可改的管理器参数 |
| `strings kernelsu.ko | grep me.weishu` | `KernelSU: Searching manager me.weishu.kernelsu…`、`package name me.weishu.kernelsu` → 包名是编译期常量 |
| `kernel/manager/manager_identity.h` | `is_manager() = ksu_manager_appid == current_uid() % 100000` |
| `kernel/manager/apk_sign.c`、`throne_tracker.c` | `ksu_manager_appid` 只有两条来源：`crown_manager()`（包名 `KSU_PACKAGE_NAME` **且** 签名 `KSU_EXPECTED_SIZE`/`KSU_EXPECTED_HASH` 匹配，扫描 `/data/app` 得到）或 debug 模块参数 |

所以官方模块下，包名 `com.sys.service` 的应用永远不是管理器：`Natives.isManager` 为 false（超调用由
`supercall/perm.c::is_manager()` 把关），`su_compat` 的 execve 钩子也不会把 `/system/bin/su` 重定向给我们
—— 正是真机现象（`本应用不是管理器`、`cannot start su`）。**T2 因此有结论：模块确实绑管理器签名，R1（自建 `.ko`）触发。**

### 决策：自建 kernelsu.ko，`CONFIG_KSU_DEBUG=y`

| 选择 | 理由 |
| --- | --- |
| 用 `CONFIG_KSU_DEBUG=y` 而不是 `KSU_PACKAGE_NAME`/`KSU_EXPECTED_SIZE/HASH` | debug 构建保留 `ksu_debug_manager_appid`，管理器身份变成运行期值：不锁包名、不锁签名（debug 与 release keystore 都能用） |
| 用上游 DDK 镜像构建 | `docker run --privileged ghcr.io/ylarod/ddk-min:<kmi>-20260828` + `CONFIG_KSU=m CONFIG_KSU_DEBUG=y CC=clang make`，每个 KMI 一次；`llvm-strip --strip-debug` 后 415 KB（发布版 413 KB） |
| 装载方式 `ksud insmod <ko>` 再 `ksud late-load` | `insmod` 用同一套重定位/BTF 路径装载我们的文件并接受任意参数；随后的 `late-load` 因模块已在而跳过装载，仍做用户态初始化与管理器重启。`libksud.so`/`libkernelsu.so` 保持与 vendored 发布版逐字节一致 |
| 身份在 root script 里写 | 由一个等模块出现的独立 worker（`sys_root_tail.sh`）在 `late-load` 之前写 `echo $(stat -c %u "$HOME_DIR") > /sys/module/kernelsu/parameters/ksu_debug_manager_appid`（参数 0600 root，我们 uid 0）；两条路径都写，重装换了 uid 也能在下次运行自愈 |
| 保留回落 | 该 KMI 没有 KO（或 insmod 失败）→ `ksud late-load` 装内置官方模块，日志写 `manager appid unavailable`：攻击照常，只有管理面退化为不可用 |

已知副作用：管理器身份活在已装载的模块里，因此**管理面仅在同一次开机内成功跑过一次攻击后可用**
（模块由攻击装载，不是在开机时）。已在 `docs/development/manager-module_ZH.md` 记录。

## 进度
- [x] 管理器身份修复落地（2026-11-30）：每个 KMI 自带 `kernelsu.ko`（`third_party/kernelsu/ko`，v3.3.1 + `CONFIG_KSU_DEBUG=y`，用 DDK 镜像本地构建，带 `SHA256SUMS`），`late-load` 之前用 `ksud insmod` 装载；root script 两条路径都写 `ksu_debug_manager_appid`；`:app` 从 assets 解出对应 KMI（`KernelModules`、`SYS_KSU_KO_DIR`，直连与 Shizuku 都覆盖）。主机测试 20 ok、lint 0、`cmp_disasm` 形状一致（18 处数据引用位移）、app 单测 95 项（3 个既有失败）、模块单测 3 项，debug/release 均含 8 个 KO asset。
- [x] **B3-1 落地**：`third_party/manager` included build（`com.ghostlock:manager`），含 GPL-3.0 的 `Natives` 桥（`me.weishu.kernelsu.Natives` + `Profile`，名字由 JNI 固定）、`ManagerRepository`/`RootShell`（状态与超级用户走 JNI，模块走 vendored `ksud`）、三页签 Compose 管理面（状态/超级用户/模块，中英文案由模块自带）、`consumer-rules.pro` 保 JNI 名字穿 R8、`ModuleEntryTest` 锁定 `ksud module list` 的 JSON 形状。宿主接线：路由 `GhostlockScreen.Manager`、`managerVisible` 状态、"内核管理"入口卡，`README*`/`AGENTS.md`/`docs/development/manager-module*` 已更新。Debug 与 release 构建通过（release APK 6.7 MB，R8 保住 `Natives`/`Profile`），app 单测 93 项（3 个既有失败），模块单测 3 项。剩余：`APP-02` 真机门禁（同一 boot 内装模块 zip 并开关、给另一应用授权 root）、用模块自身的 `isManager`/`su` 确认 T1/T2、拆到 `ghostlock-manager` 仓。
- [x] 快路径与 R10 已真机收口（2026-11-30 08:01:03）：`module probe: sysfs=no modules=yes` → `skipping late-load`、`native exited code=0`、无重启；脚本的 enforce 恢复被 native 探针读到 `enforce=1 (enforcing)` 证实。可靠探测是 `/proc/modules`（模块已载时 `/sys/module/kernelsu` 反而不存在）。第二次点运行的 `code=137` 不是内核 OOM（整次开机 dmesg 无 `Out of memory`），唯一线索是 SELinux 拒绝了 root child 的 `oom_score_adj=-1000` 写入，仍怀疑 lmkd —— 已加 `native exit=<code> elapsed=<ms>` 与 oom_score_adj errno 观测。
- [x] `/proc/modules` 疑点关闭（2026-11-30 07:52:56）：装载前 `sysfs=no modules=no`，有界等待 1 s 后 `ready=yes sysfs=yes modules=yes` —— 条目只是比 ksud 返回晚几毫秒，快路径可达。认领只产出一份 `sys-handoff-0.log.txt`（Mutex 生效）。
- [x] 脚本重排已真机验证（APP-01，2026-11-30 07:40:58）：permissive 下 dump 直接写进运行目录（dmesg 754 KB、iomem、kernel-info、ksu.log），尾巴完整到 `script tail done`，认领把尾巴归档进运行自己的目录，logcat 轨迹与设计一致。遗留：认领加锁（重复的 `sys-handoff-1`）、以及改用 `/sys/module/kernelsu` 探测（`late-load` 之后 `/proc/modules` 里看不到模块）。
- [x] 脚本重排 + 认领加固（2026-11-30 02:0x）：dump/`selinux tail` 移到模块装载前，结论行改用 ksud 退出码，新增 `cgroup=` 证据行；认领改为等写入方、每次前台重试、写 logcat、并给运行目录做 MediaStore 收录。

- [x] B0 二进制层 spike 已回填
- [ ] B0 真机 spike T1、T2
- [x] B1 身份批次：`applicationId`/native 库名/jni 产物全部属性化；manifest 删 `QUERY_ALL_PACKAGES`
      与 7 条管理器 `<package>`；删 `ManagerScanner`；`aapt2 dump badging` 显示 `com.sys.service`，
      `-PappId=com.example.neutral -PnativeLibName=libneutral.so` 同样生效；APK 内含
      `libsys.so`/`libextract.so`/`libksud.so`/`libkernelsu.so`，无 `libghostlock.so`
- [x] B2 代码批次（管理器包名、root script、`activity-alias`）：`make -C src native-host-tests` 全 PASS；
      `lint-tidy` 0 findings；`:app:testDebugUnitTest` 与 `f44fa12a` 同样 3 个既有失败
      （`ProfileMigrationEquivalenceTest`、`ExporterAgreementTest`、`NativeDocumentEquivalenceTest`）
- [x] B2 `cmp_disasm` 记录：基线为 `f44fa12a` 的 `build/native/ghostlock`
      （sha256 `991730479a889d58…`）。`owner_thread` IDENTICAL（strict）；`waiter_thread`(891)、
      `consumer_thread`(179)、`run_main_route_threads`(413)、`do_kernel5_fake_lock_route`(173)、
      `do_one_write`(126) 为 LAYOUT-SHIFT：指令形状一致，17 处 `adrp` 页地址注解因 `.rodata` 增长而移动。
      两个 `MISSING`（`multicast_owner_worker`、`multicast_waiter_worker`）在两个二进制里都不存在，
      基线自比同样 `RESULT: FAIL`
- [x] R9 处理：`app/.../data/RunLogTail.kt`（标记解析）、`GhostlockRepository.adoptFinishedRunLogs()`
      （归档 + 删除 + 汇报）、`GhostlockViewModel.initialize()`（启动即认领）。纯 Kotlin，
      不需要重跑 `cmp_disasm`。测试：`RunLogTailTest`（7 条取自 `ops.cpp` 的固定向量）、
      `AdoptFinishedRunLogsTest`（Robolectric：只认领一次、未完成的保留、无关文件忽略）
- [x] B2 真机门禁 `APP-01` 已归档到 `docs/analysis/device-gates/APP-01.md`：五次运行（19:45:52、
      20:32:20、21:49:27、21:53:19 及其 21:53:43 的认领副本）全部以 `[+] KernelSU module loaded`
      收尾；前三次尾部由新构建启动时认领，第四次是进程内捕获、被杀后又认领一份；六次运行里原本的
      KernelSU 一次都没被拉起；"模块已加载"快路径与 `late-load` 幂等都被覆盖。
      未覆盖：`su` 归属（B3）与 R8/R10 插桩
- [x] B2 L2 痕迹批次：按上表改名；native 主机构建测试与 `lint-tidy` 保持全绿；
      `:app:testDebugUnitTest` 仍是 3 个既有失败；`cmp_disasm` 对 `f44fa12a` 基线
      （sha256 `991730479a889d58…`）报 `owner_thread` IDENTICAL（strict），其余五个目标共 8 处
      `adrp` 页地址注解差异，指令形状一致（`.rodata` 再次增长）
- [x] R8 插桩 + 回落：`dump_debug()` 记录 `uid`/`enforce`/`ls -ld $OUT` 与 mkdir errno，
      `/storage` 不可写时改写到 `$HOME_DIR/sys-dump`；`adoptFallbackDump()` 把这些文件
      （含 `pstore-*`）认领进调试目录再删除该槽位。R10 靠 `enforce restore:` 行证真伪
- [ ] B2 L2 改名 + R8 回落之后重跑真机 `APP-01`（同断言 + `sys-dump` 认领 + 新的
      `enforce restore:` 行）
- [ ] B3 管理器仓与打包
- [ ] B3 真机门禁 `APP-02`（模块 zip 安装 + 同一 boot 内开关生效）
- [ ] 文档同步（`README`、`README_ZH`、`AGENTS.md`）
