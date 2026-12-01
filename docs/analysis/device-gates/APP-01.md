# APP-01 管理器归属门禁（单 App 集成 / B2）

- 时间：2026-11-29 19:45–21:53（UTC+8）
- 分支 / HEAD：`main` / `6837881b`（工作区含 B2 改动）
- 设备：Xiaomi 14，内核 `6.1.138-android14-11-g0c3d559bcd85-ab14529422`
- 构建：app `1.2+599`，build label `2026-11-29 21:52:46`；native `build/native/ghostlock`
  sha256 `2390dc170d2b8b394d1b30e3…`（攻击代码自 `f44fa12a` 起除 root script 外未变，见 B2 的
  `cmp_disasm` 记录）
- 配置：单 route（`tcp_zerocopy`），cpu pair `main=2 consumer=3`，`safe_mode=0`
- 证据目录：`docs/device/ghostlock-debug-log/20261129-2153{16,17,19,43}/`（导出目录名，早于 L2 改名；
  改名后设备侧为 `Download/sys-debug/`）

## 范围

本记录只证明 **管理器归属与模块装载**：`--package-name` 被 ksud 接受、模块装载成功、原本的
KernelSU App 不再被拉起、管理器重启后被拉起的是本 App。`su` 授权的运行时确认属于 B3
（`Natives.isManager()`），不在本记录内。

## 判：PASS（范围如上）

失败项与未覆盖项见文末；`debug dump` 仍然失败，属独立缺陷 R8。

## 运行编排

`ksud` 在 `late-load` 成功后无条件重启管理器：`am force-stop <manager>` +
`am start -n <manager>/me.weishu.kernelsu.ui.MainActivity`。管理器是我们自己，因此**每次成功运行都会
被 force-stop**，进程内再也拿不到 handoff 结论；收尾由 root script（uid 0，不受 force-stop 影响）
写进按次 KernelSU 日志，App 下次启动时认领（`RunLogTail` +
`GhostlockRepository.adoptFinishedRunLogs()`）。

## 逐次证据

日志目录名是**认领时刻**；括号内是 `ghostlock-ksu-<stamp>` 反算出的**运行时刻**（UTC+8）。

| 运行 | 运行时刻 | 日志 | 分支 | 结论行 |
|---|---|---|---|---|
| 1 | 19:45:52 | `20261129-215316/ghostlock-handoff-0.log.txt` | `late-load`（改造前版本，ksud 行无 `manager=`） | `[+] KernelSU module loaded` |
| 2 | 20:32:20 | `20261129-215317/ghostlock-handoff-1.log.txt` | `late-load`（首次带 `manager=com.sys.service`） | `[+] KernelSU module loaded` |
| 3 | 21:49:27 | `20261129-215317/ghostlock-handoff-2.log.txt` | 模块已在 → `[+] KernelSU already loaded`，跳过 `late-load` | `[+] KernelSU module loaded` |
| 4 | 21:53:19 | `20261129-215319/ghostlock-direct-3.log.txt`（App 自身归档，尾部完整） | `late-load` | `[+] KernelSU module loaded` |
| 4' | 21:53:19 | `20261129-215343/ghostlock-handoff-0.log.txt`（同一次运行的认领副本） | — | 同上 |

运行 1/2/3 的尾部由 21:53:16–21:53:17 的启动认领写入；运行 4 被 force-stop，App 自身归档已含尾部，
21:53:43 再启动时仍按孤儿认领了一份（重复一次，无害）。

要点：

- 每次运行 ksud 行都带 `manager=com.sys.service`（运行 1 除外，它是改造前的构建），
  即 `--package-name` 已进入脚本并被执行。
- 五次运行都以 `[+] KernelSU module loaded` 收尾，`late-load exit=0`；运行 4 的 App 归档还包含完整
  攻击链（W1→W2→W3→route→handoff）与 `child is root!`。
- 运行 3 证明"模块已加载"的快路径可用：脚本跳过 `late-load`，不再触发管理器重启。
- 运行 4 证明 `late-load` 在模块已加载时仍幂等返回 0（`late-load exit=0`），没有二次装载问题。
- 原本的 KernelSU App 在 6 次运行中一次都没有被拉起（设备侧确认）；运行结束后回到前台的是本 App。

## 时间线细节（force-stop 是异步的）

| 运行 | App 归档最后一行 | 说明 |
|---|---|---|
| 2（20:32:20） | `[ksu] [*] temp su uid=0; watching kernelsu.ko` | force-stop 落在模块轮询之前，尾部只剩脚本文件 |
| 4（21:53:19） | `[ksu] [!] debug dump: cannot write …` | force-stop 落在轮询与 dump 之后，尾部完整 |

同一个构建、同一条路径，被杀的时点相差 1 s 量级，所以"进程内拿到结论"不可依赖，认领机制是必需的。

## 快路径复跑（2026-11-29 23:15 / 23:17，L2 改名后）

两次运行都走了"模块已加载"快路径，**没有重启管理器**，也不是缺陷：

| 证据 | 说明 |
|---|---|
| `boot_ms=4970475` → `5086997`（差 116 s，单调增长） | 手机没有重启，只是 App 重启/重开；KernelSU 模块自 20:32 那次 `late-load` 起一直在内核里 |
| 两次都打出 `[+] KernelSU already loaded` + `[*] kernelsu already loaded; skipping late-load` | 脚本读取 `/proc/modules` 成功，直接跳过 ksud；**只有 ksud 的 `late-load` 才会重启管理器**，所以没有闪一下重启 |
| 运行 1 尾部 `enforce=1 (enforcing)` + `KernelSU ready` + `native exited code=0` | 这次 native 没被杀（ksud 没跑），handoff 结论在进程内拿到，`su` 可用 |
| 21:53 那次同样的"模块已加载"状态下却仍跑了 `late-load` | `/proc/modules` 的可见性依赖当刻 enforce 状态，判据本身是抖动的；跑到 `late-load` 就会重启管理器 |

补充观察：快路径里脚本在 `[*] kernelsu already loaded; restoring enforcing` 之后就再没有写任何行
（23 s 后的认领副本也一样），EXIT trap 没跑 ⇒ shell 在 `echo 1 > /sys/fs/selinux/enforce` 之后被
SIGKILL 或冻结，而不是正常退出。这一点也纠正了上一节对运行 3（21:49:27）的解读：那次不是
"dump 成功"，而是**根本没 dump**。

新构建据此调整了脚本尾部：

1. `dump_debug` 改为幂等（`DUMP_DONE`），并在写 `[+] KernelSU module loaded` **之前**调用 ——
   native 的探针看到该标记就会退出，之后脚本随时可能消失；
2. 在标记前先写 `[*] selinux tail: enforce=<v> label=<域>`，R10 的 after 值不再依赖尾部存活；
3. 脚本最后追加 `[*] script tail done`：出现即证明跑到底，缺失则说明被杀/被冻，日志是唯一见证。

## 快路径 + dump 成功（2026-11-30 00:19:44）

这一轮同时给出了 R8 的对照组，以及认领失效的第一次现场：

| 观察 | 结论 |
|---|---|
| `[ksu] [*] selinux tail: enforce=0 label=u:r:kernel:s0` | root script 的 SELinux 域是 **`kernel`（来自 init_cred 的 SID）**，不是之前假设的 `untrusted_app`；uid 0 + kernel 域 |
| `kernel-info.txt` 里 `== selinux == Permissive` | dump 时刻仍是 permissive |
| `iomem.txt` / `kernel-dmesg.log`（1.9 MB）/ `kernel-info.txt` / `ksu.log` 直接落在运行目录，`pstore/` 为空 | **permissive 时 dump 写 `/storage` 成功**，不需要回落 |
| 上一轮（`late-load`，`20261130-000932`）没有 dump 文件 | 对照：enforcing 时写不进去 —— R8 的因果由此 A/B 确认，回落逻辑保留给这一支 |
| `[+] KernelSU already loaded` + `skipping late-load`，无重启 | 快路径再次验证；模块来自 00:09 那次装载 |
| App 日志在 `[ksu] restoring enforcing` 后停止，没有 `enforce restore` / `script tail done` | native 探针成功后立刻返回，App 的 tailer 在 `finally` 里被中断；尾部两行要靠下一次启动的认领才能看到 |

认领在这一轮**没有产出任何目录**（用户手动重启 App 后仍无）。排查与修复见下一节。

### 认领失效：根因与修复

1. `initialize()` 里 `refreshSnapshot()` 排在认领之前，一旦它抛异常（Shizuku binder、profile 加载等）
   后面的认领就永远不执行；现在认领排到最前，且每一步各自 `runCatching`。
2. 认领只在 ViewModel 创建时跑一次；进程没被回收时"重启 App"不会重新执行。现在 `onResume`
   （`refreshAccessStatus`）也会跑一次，认领本身幂等。
3. 归档失败时旧代码仍会删掉孤儿日志 → 尾巴静默丢失；现在只有归档成功（或导出关闭）才删。
4. 脚本被提前杀死、没写结论的按次日志会被永久跳过；现在超过 10 分钟即按 `no verdict` 归档。
5. 认领过程加入可见日志（`adoption: <file> has no verdict yet` / `cannot create an archive` /
   `<-> adoption failed: …`），下一次启动即可看出卡在哪一步。

## 自动重启那一刻（2026-11-30 00:47:35）

`boot_ms=56 517`（开机 57 s）、`uid=10338`（又一次重装）→ 必走 `late-load`：

| 观察 | 结论 |
|---|---|
| `late-load kmi=android14-6.1 manager=com.sys.service` + `exit=0` | 管理器归属再次确认 |
| App 日志停在 `[ksu] [*] temp su uid=0; watching kernelsu.ko` | ksud 的 `am force-stop` 落在这里；用户确认随后被 `am start` 拉起 |
| 目录里没有 dump 文件、也没有 `sys-handoff` | 认领没产出 |

### 认领为什么"重启进 App 了却没有执行"

时间线（`t0` = `late-load exit=0`）：

```
t0       脚本写 "temp su uid=0; watching kernelsu.ko"，进入模块轮询
t0+?     ksud force-stop 管理器 → 我们的进程死（App 日志就断在这行）
t0+~1s   am start 冷启动 → onCreate → initialize() → 认领**只读一次**
t0+1~3s  脚本才继续写 selinux tail / dump / 标记 / restoring enforcing / tail done
```

认领在 `t0+~1s` 读文件时脚本**还没写结论**，旧代码把这种日志按"仍在运行"跳过，且只在
ViewModel 创建时尝试一次 → 永远不重试。也就是说不是"重启后没有主动执行"，而是**执行得太早，
而且没有第二次机会**。00:19:44 那次（快路径、App 未被杀）之所以也丢，是同一原因的另一面：
那次 App 一直活着，之后的重启又是缓存进程，`initialize()` 不会再跑。

### 修复：等写完再认领

| 改动 | 说明 |
|---|---|
| `awaitRunLogTail()` | 以 `[*] script tail done`（脚本最后一行）为完成标志；或"有结论 + 文件连续 4 次轮询不变"；最多等 `TailWaitMs=12 s`。仍然没结论则保留，下一次前台重试 |
| 陈旧规则 | 超过 10 分钟仍无结论（脚本被杀太早）→ 按 `no verdict` 归档，不再无限期滞留 |
| `awaitDirectorySettled()` | 回落目录 `sys-dump` 同理：刚写入时等它长完（3 次静默轮询）再归档 |
| 回落目录只在归档成功后删除 | 与按次日志一致，避免"没归档就删" |
| 每次前台都跑 | `onResume` → `refreshAccessStatus()` 也触发，幂等 |

下一轮复跑（装新包 → 重启手机 → 第一次运行 → 被自动拉起）预期在运行目录里看到
`sys-handoff-0.log.txt`（含 `[!] debug dump …`、`enforce restore:`、`script tail done`）
以及 `sys-dump-0.log.txt`（含 4 个内核日志 sidecar）——两者都要在，才算认领闭环。

## 带等待逻辑仍然空手（2026-11-30 00:58:49）

`build 2026-11-30 00:55:19`（= 带 `awaitRunLogTail` 的 `1.2+600`），开机后第一次运行：
`late-load exit=0` → force-stop → 自动拉起。手机 logcat（`docs/device/android_log.txt`）给出关键时间：

| 时间 | 事件 |
|---|---|
| 00:58:49 | 运行开始，`Download/sys-debug/20261130-005849` 建目录 |
| 00:59:10.911 | 旧进程 10270 的 `EntranceActivity` 窗口 channel 断开（`PROCESS ENDED`） |
| 00:59:11.003 | 新进程 11922 起来（`PROCESS STARTED`，随后有 OPEN transition、`VRI[MainActivity]`） |

也就是说 force-stop 到重启只有 **0.1 s**，而 `awaitRunLogTail` 有 12 s 等待窗口，脚本的
`script tail done` 早该在窗口内出现 —— 结果仍然没有 `sys-handoff-*`、没有 `sys-dump-*`。
推论：**认领这条路径根本没被执行到**（不是"等得不够久"）。

上一版诊断之所以看不见，是因为 `onLine` 报告只进 App 内的日志面板，启动阶段没有已打开的
调试日志文件；这次把报告同时打到 logcat（`adb logcat -s GhostLock`）：

| 新增证据点 | 位置 |
|---|---|
| `init: checking for an unclaimed run tail` | `GhostlockViewModel.initialize()` |
| `adoption: N per-run log(s) in files, export=… to …` + 每个候选的 `name/size/mtime` | `adoptFinishedRunLogs()` |
| `adoption: candidate …` / `no verdict yet` / `cannot create an archive` / `recovered log:` / `adoption done: N` | 同上 |
| `debug log insert failed: <path>` | `DebugAttackLog.open()` |
| `adoption failed`（异常栈） | `GhostlockViewModel` 的 `runCatching` |

下一次复跑只需看这三处之一：App 内日志面板首行、`adb logcat -s GhostLock`、运行目录文件。

## 脚本与 app 同 cgroup（2026-11-30 01:0x 取证）

`run-as` 现场（00:58:49 那次留下的孤儿日志，729 B）：

```
-rw-r--r-- 1 root 726866680 729 2026-11-30 00:59 sys-ksu-1795971529072.log
... [*] late-load exit=0
    [*] temp su uid=0; watching kernelsu.ko          ← 最后一行
sys-dump: No such file or directory
```

三条结论：

| 事实 | 推论 |
|---|---|
| 日志停在 `temp su … watching kernelsu.ko`，后面 `[*] selinux tail`（脚本里紧跟那 5 s 轮询之后）**没有** | 脚本在模块轮询期间停止，force-stop 到 app 死亡的时间差只有 0.1 s（00:59:10.911） |
| 没有 `sys-dump`，也没有任何 `[!] debug dump cannot write` | EXIT trap 的 `dump_debug` **没跑** → 不是优雅退出，是被 SIGKILL/冻结 |
| 21:53 那批（未传 `--package-name`）尾巴完整 | 那批 ksud 去 force-stop `me.weishu.kernelsu`（未安装），我们的 app 没死，脚本自然活着 |

也就是说：**root script 与 app 同 cgroup，app 被 force-stop 时脚本可能一起消失**（07:40 那次幸存的记录见上节，
`cgroup=… 0::/apps/uid_10340/pid_11874` 这行直接给出了同组证据，因此"脚本 uid 0 一定活得下来"这个前提不可依赖）。
之前"等待 12 s"因此可能等不到任何东西——写入方已经不在了，不是慢。

### 修复：把必须保留的东西挪到 force-stop 之前

ksud 的 `late-load` 返回后 0.1 s 就 force-stop，所以脚本在 `late-load` 之后的存活时间不足以下载 1.9 MB
dmesg。脚本顺序改为：

```
fixup → selinux tail / cgroup 行 → dump_debug → { 已加载：标记 + 恢复 enforcing
                                                 | 未加载：late-load → 按 exit code 写标记 }
     → script tail done
```

| 变化 | 目的 |
|---|---|
| `dump_debug` 移到 `late-load` **之前** | 那时 SELinux 还是 permissive（模块 init 才恢复 enforcing），dump 能写进 `/storage` 的运行目录，不再依赖脚本活着 |
| 结论行改由 `late-load` 的退出码产生，去掉 5 s `/proc/modules` 轮询 | 轮询结束前脚本就死了，永远没有结论；exit code 是 ksud 自己的判断 |
| 新增 `[*] cgroup=… ppid=… pid=…` | 记录脚本所在 cgroup，验证"同 cgroup 一起被杀"的机制 |
| 新增 `[*] module: present/absent in /proc/modules` | 幸存时才写，作为结论的二次核对 |
| 保留 `[*] enforce restore:` 与 `[*] script tail done` | 幸存时可判 R10 与"跑到底"；被杀时缺失本身也是信息 |

`cmp_disasm`（基线 `f44fa12a` 重建到 `build/baseline/f44fa12a/`，sha256 `991730479a889d58…` 与记录一致，
构建时仅补 `#undef PAGE_SIZE` 纯预处理补丁）：6 个目标指令条数完全一致、`layout` 归一后**形状全同**，
差异全在数据/字符串引用上（root script 变长导致 `.rodata` 整体位移）：`owner_thread` 1 处
（`ldr w0, [x20, #0x398]` → `#0xa30`，同页静态数据平移 +0x698）、`waiter_thread` 18、`consumer_thread` 8、
`run_main_route_threads` 31、`do_kernel5_fake_lock_route` 10、`do_one_write` 3 处 `adrp`/位移差异；
`MISSING` `multicast_owner_worker`/`multicast_waiter_worker` 仍是工具与现源码脱节（基线自比同样 FAIL）。

### 本轮构建与下一次运行的预期

| 项 | 值 |
|---|---|
| APK | `build/app/outputs/apk/debug/GhostLock-v1.2(600)-arm64-v8a-debug.apk`（26,076,686 B，sha256 `8468e87d55edc5d1…`） |
| native | `build/native/ghostlock` sha256 `fe3fd6e4539dd860…`（APK 内 `libsys.so` 为 `eeab52254db68943…`，Gradle 打包后再对齐） |
| 主机测试 | `make -C src native-host-tests` 20 项 ok |
| `lint-tidy` | 0 findings |
| Kotlin 单测 | 92 项 / 3 个基线既有失败（`ProfileMigrationEquivalenceTest`、`ExporterAgreementTest`、`NativeDocumentEquivalenceTest`） |

`late-load` 运行（重启手机后第一次）现在应该出现：

1. 运行目录里直接有 `kernel-dmesg.log` / `kernel-info.txt` / `iomem.txt` / `ksu.log`（dump 在模块装载前、permissive 下写成，不再依赖脚本幸存）；
2. `ksu.log` 尾部依次为 `selinux tail …uid=0`、`cgroup=…`、`[*] late-load exit=0`、`[+] KernelSU module loaded`；
3. 被 force-stop 后自动拉起 → 同一目录出现 `sys-handoff-0.log.txt`（认领），并且 `adoption: indexing …` 让脚本写的 dump 被 MediaStore 收录；
4. `adb logcat -s GhostLock` 里能看到 `init: checking…` → `adoption: N per-run log(s)…` → `recovered log:` → `adoption done: 1`。

如果 1 出现而 3 缺失，说明认领仍未执行；logcat 会指出是哪一步（找不到文件 / insert 失败 / 异常）。

## 脚本重排验证 PASS（2026-11-30 07:40:58）

`boot_ms=40 973`（开机 41 s）、`uid=10340` → 首次运行必走 `late-load`，结果一次到位：

| 证据 | 说明 |
|---|---|
| 运行目录里 **4 个内核附件齐全**：`kernel-dmesg.log` 754,627 B、`iomem.txt` 13,450 B、`kernel-info.txt` 35,368 B、`ksu.log` 781 B（`pstore/` 空） | dump 挪到模块装载**之前**（permissive）后成功写入运行目录，不再依赖脚本幸存 |
| `[*] selinux tail: enforce=0 label=u:r:kernel:s0 uid=0` | 同样是 R10 的基线证据：dump 时刻确为 permissive |
| `[*] cgroup=… 0::/apps/uid_10340/pid_11874 ppid=18071 pid=26045` | 坐实脚本在 app 的 `apps/uid_10340/pid_11874` cgroup 内 → force-stop 会一同回收 |
| `[*] debug dump written to /storage/…/20261130-074058` → `late-load exit=0` → `[+] KernelSU module loaded` → `[*] script tail done` | 结论行改由 ksud 退出码产生后，**尾巴完整到最后一行的完成见证**（这次脚本活到了最后） |
| 下一目录里 `sys-handoff-0.log.txt`（1,251 B）内容与上面一致 | 认领闭环：App 被 force-stop 后再启动，把尾巴归档进**运行自己的目录** |
| logcat `GhostLock`：`init: checking…` → `adoption: 1 per-run log(s)…` → `candidate sys-ksu-1795995658062.log 1023B` → `recovered log: Download/sys-debug/20261130-074058/sys-handoff-0.log.txt` → `indexing 3 file(s)` → `adoption done: 1` | 诊断出口生效 |
| 新问题：`sys-handoff-0.log.txt` 与 `sys-handoff-1.log.txt` 内容完全相同（1,251 B 各一份） | `initialize()` 与首次 `onResume()` 并发认领同一孤儿 → 已加 `Mutex`，并补测 `concurrentAdoptionArchivesOnce`（93 项，仍 3 个基线失败） |

### `module: absent in /proc/modules` 已定性（2026-11-30 07:52:56）

同一次冷启动后的首次运行给出答案：

```
[*] module probe: sysfs=no modules=no            ← 装载前，符合预期
[*] late-load exit=0
[+] KernelSU module loaded
[*] module probe after load: ready=yes sysfs=yes modules=yes   ← 等 1 s 后两边都在
[*] script tail done
```

结论：`/proc/modules` 从来没问题，只是 `/proc/modules` 与 `/sys/module/kernelsu` 的出现比 ksud 返
回晚几毫秒。加上"最多等 1 s"的有界等待后探针全绿，**快路径可达**，不需要换探测手段。上一轮那句
`module: absent in /proc/modules` 是当时紧贴退出码立即探测造成的时序假象。

本轮其余证据（`boot_ms=32 032`、`uid=10341`）：dump 附件 4 个齐全（dmesg 738,116 B / iomem
13,450 B / kernel-info 35,368 B / ksu.log 781 B），`sys-handoff-0.log.txt` **只有一份**（1,314 B，
`Mutex` 生效），logcat 里 init 与首次 resume 两次认领分别是 `0 per-run log(s)`（无孤儿），跑完后
新进程一次 `1 per-run log(s)` → `recovered log:` → `indexing 2 file(s)` → `adoption done: 1`。

## 快路径 + R10 收口 PASS（2026-11-30 08:01:03，同一次开机第三次运行）

`boot_ms` 未变（开机 ≈08:01 前后同一 boot），进程未重启（日志名 `sys-direct-2`，同一进程第 3 份）：

```
[+] KernelSU already loaded                      (native 探针)
[*] module probe: sysfs=no modules=yes          ← /proc/modules 命中
[*] kernelsu already loaded; skipping late-load  ← 快路径
[+] KernelSU module loaded
[*] kernelsu already loaded; restoring enforcing
enforce=1 (enforcing)                            (native 探针，紧接 restore 之后)
[+] KernelSU ready
native exited code=0                             ← 没被 force-stop，App 没有任何重启
```

| 结论 | 依据 |
|---|---|
| 快路径可达，且不需要 force-stop/重启 | `skipping late-load` + `native exited code=0` + 同进程第 3 份日志 |
| **R10 收口** | `[*] selinux tail: enforce=0`（dump 时 permissive）→ 脚本 `echo 1 > enforce` → native 探针读到 `enforce=1 (enforcing)`；恢复确实生效 |
| 探测方式 | `/proc/modules` 可靠；`/sys/module/kernelsu` 这次是 `no`（模块明明在 `kernel-info.txt` 里以 `kernelsu 225280 0 - Live` 出现），所以保留 OR 判定、以 `/proc/modules` 为准 |
| 尾巴最后两行 | App 的 tailer 随 native 退出停止，`enforce restore: now=…` 与 `script tail done` 只在按次日志里，等下一次冷启动会被认领进同目录 |

### 第二次运行 `code=137` 的排查（未结案）

新一轮 dump 的 `kernel-dmesg.log` 覆盖整次开机（1,580,935 B），`grep -E "Out of memory|Killed process|oom-kill"` **没有命中**
→ 不是内核 OOM。dmesg 里唯一的线索是：

```
avc: denied { write } for comm="sys_leaf_012345" name="oom_score_adj" /proc/13918/oom_score_adj
```

即 root child（`park_child_process_forever`）想把自己设成 `oom_score_adj=-1000` 让 lmkd 跳过它，**这次被 SELinux 拒了**，
所以"不可杀"保护其实没生效。已加观测（本轮构建）：

| 打点 | 位置 |
|---|---|
| `oom_score_adj write/open failed errno=…` | `victim_process.cpp`（原来 `(void)write` 静默丢弃） |
| logcat `native exit=<code> elapsed=<ms>` | `AndroidGhostlockRepository`，用来区分 137（外部 SIGKILL）与正常结束，并带上耗时 |

判定仍倾向 lmkd（只在 logcat 留痕，dmesg 没有）；复现时同时抓
`adb logcat -d | grep -iE "lmkd|kill.*sys.service"`。

## 管理器身份修复（2026-11-30 09:xx，待真机复跑）

真机首次打开 `内核管理` 时报 `本应用不是管理器` + `cannot start su`，原因与修复见计划文档
"T1/T2 已答"一节。构建交付（`1.2+600`，debug sha256 `f66c3dc9661cf524…`）：

| 归属 | 内容 |
|---|---|
| `third_party/kernelsu/ko/` | 8 个 KMI 的自建 `kernelsu.ko`（v3.3.1 源码 + `CONFIG_KSU_DEBUG=y`），`SHA256SUMS` + README（构建命令、为什么不用内置发布版） |
| root script | 模块缺失时先 `ksud insmod <filesDir>/ko/<kmi>_kernelsu.ko allow_shell=0`，再 `ksud late-load`（跳过装载，只跑用户态阶段 + 重启管理器）；两条路径都会写 `ksu_debug_manager_appid` |
| App | `KernelModules.prepare()` 从 assets 解出与 `uname -r` 对应的 KO 到 `filesDir/ko`，`SYS_KSU_KO_DIR` 传给 native（直连与 Shizuku 两条路径）；`KernelModulesTest` 锁 KMI 命名 |

复跑预期（新装后的**第一次**运行，冷机）：

```
[*] insmod exit=0 ko=/data/user/0/<pkg>/files/ko/android14-6.1_kernelsu.ko
[*] late-load kmi=android14-6.1 manager=<pkg>
[*] late-load exit=0
[+] KernelSU module loaded
[*] manager appid=1034x now=1034x          ← 新增：身份写入成功
```

随后打开 `内核管理`：状态页应显示 `本应用即管理器`、UAPI 两个数字相等；超级用户页能列出应用并可开关；
模块页能读 `ksud module list`。同一次开机内第二次跑走快路径，仍会写一次 appid（幂等）。

若日志出现 `[!] manager appid unavailable (official kernelsu.ko)`：说明 `insmod` 没生效（回落到内置官方模块），
状态页会继续报"不是管理器"，需要看同两行的 `insmod exit=` 与 `no ko for kmi=` 提示。

## 20261130-101045：模块装上了、身份没写、脚本在 insmod 之后停住

装新包（uid 10342）冷机第一次运行，结果：

| 观察 | 证据 |
| --- | --- |
| 我们的 KO 确实装载成功 | 设备上 `ls /sys/module/kernelsu/parameters/` 只有 `ksu_debug_manager_appid`（官方发布版没有这个参数）；`grep -c kernelsu /proc/modules` = 1 |
| 身份**没写** | `run-as` 取回的 `sys-ksu-1796004645073.log` 停在 `Loaded kernel module: …/ko/android14-6.1_kernelsu.ko`，之后没有 `insmod exit=`、没有 `late-load`、没有 `manager appid=`；管理面因此仍报"不是管理器" |
| 脚本是**自己退出**的，不是被杀 | `ps` 里 pid 28582 为僵尸 `Zs`，`/proc/28582/stat` 的 `exit_code=0`（正常退出，非信号）；`Download/sys-debug/20261130-101045/ksu.log` 只有 781 B 是 `dump_debug` 在装载前拍的快照，`sys-direct-0.log.txt` 的 `[ksu]` 尾巴同样止于该行 |
| 脚本读到 7586 字节就停了 | 设备上 `sys_root.sh` 共 8683 B，`insmod` 那行在 7586 B 处，仍在 mksh 读到内存的第一块（8192 B）之内 → 不是文件被截断导致的 EOF |

### 修法：把装载之后的一切交给"等待模块"的独立 worker

`sys_root.sh` 只负责 R8 那套（fixup → selinux/cgroup → dump → module probe），然后

1. `setsid sh "$HOME_DIR/sys_root_tail.sh" >>"$LOG" 2>&1 &` 起一个**独立会话**的 worker；
2. 主 shell 只做 `ksud insmod <ko>`（或快路径什么都不做）。

worker（`sys_root_tail.sh`，`write_root_tail_script()` 生成）自己不依赖装载调用的副作用，它
**轮询等模块出现**（最多 30 s），然后依次：写 `ksu_debug_manager_appid`（`uid % 100000`，回落到
`/data/data/<pkg>`）→ `ksud late-load`（模块已在则只跑用户态阶段）→ 恢复 enforcing → 双探针 →
把完整 `ksu.log` 复制进 dump 目录 → `[*] script tail done`。

要点：

- 身份写定在 late-load **之前**，所以即使 late-load 触发管理器重启把 worker 一起带走，身份也已经落盘；
- 快路径不再一律跳过 late-load：条件是 `KSU_ALREADY=1` **且** `/system/bin/su` 存在（`ksud install`
  的产物），否则说明本次开机用户态阶段没跑完（正是本轮的症状），仍然补跑一次；
- 主脚本加了一条诊断 trap（`[*] main script exit rc=`），下次若再出现"shell 提前读完脚本"能直接看到；
- worker 的第一行会记 `[*] tail: main script … bytes`，用来对比主脚本长度有没有变化；
- 顺带确认了身份写定顺序：`track_throne()` 在模块 init 时执行（早于 worker 的写入），`late-load` 的
  10–13 步不再触发它，所以"先写身份、后跑 late-load"是安全的；但之后装/卸任意应用或 zygote 重启都会
  让内核把 appid 置回 invalid（详见 `docs/development/manager-module.md` 的已知限制）。

交付：debug APK 29,873,231 B，sha256 `232f561346ba8f6d…`。

### 下一步验证（不需要重装就能先验一半）

1. **同一开机内直接再跑一次**（模块已加载 → 快路径）：日志应出现 `tail spawn … already=1`、
   `manager appid=10342 now=10342`，随后 `late-load`（因 `/system/bin/su` 缺失）补跑用户态阶段、
   `[+] KernelSU module loaded`、`script tail done`；打开 `内核管理` 应显示 `本应用即管理器`。
2. 再**重启**跑一次，验证装载路径：`tail spawn … already=0` → `insmod exit=0` → worker 的
   `tail start` → `manager appid=…` → `late-load exit=0` → `script tail done`。

## 20261130-104047：worker 起来了，但模块装载后 SELinux 变 enforcing，worker 什么都写不进

新包（uid 10343）跑一次，`ksu.log` 快照仍停在 `cgroup=`，但**磁盘上那份实时日志**（`Download/sys-debug`
里的是 `dump_debug` 在装载前拍的快照，不算证据）显示 worker 全流程走通了：

```
[*] module probe: sysfs=no modules=no
[*] tail spawn: bytes=2580 already=0
[*] tail worker pid=24213
[*] tail start pid=24213 ppid=24157 appid=10343
[*] tail: main script 7487 bytes
Loaded kernel module: /data/user/0/com.sys.service/files/ko/android14-6.1_kernelsu.ko
sys_root_tail.sh[27]: can't create …/sys-ksu-1796006447913.log: Permission denied
sys_root_tail.sh[46]: can't create …/sys-ksu-1796006447913.log: Permission denied
```

即：主脚本完整跑完（dump 成功）、worker 起来了、KO 装载成功，之后**每一次写日志都 `Permission denied`**。

### 根因：模块 init 会把 SELinux 拉回 enforcing

`kernel/core/init.c` 的 late-load 分支末尾有 `if (!getenforce()) setenforce(true)`。我们的 `ksud insmod`
只装模块、不跑 late-load 的用户态阶段，所以模块 init 一结束 enforcing 就开了。此时 root script 仍是
`u:r:kernel:s0`：

- 写 `/data/user/0/<pkg>/files/...`（`app_data_file`）被拒 → worker 的日志与 `late-load` 的输出全部丢失；
- `[ -w "$PARAM" ]`（`access(2)`，SELinux 参与判定）在 enforcing 下返回假 → 走了 `[!] manager appid
  unavailable` 分支，**身份根本没写**；
- `late-load` 因为重定向失败，`/system/bin/su` 至今仍不存在（说明用户态阶段也没跑成）。

这也解释了为什么之前"装载前 dump 写 /storage 成功、late-load 那次一个文件都没有"（R8）——同一条规则。

### 修法：worker 在自己的窗口里回到 permissive，结束时再恢复 enforcing

`sys_root_tail.sh`（`write_root_tail_script()`）现在：

1. 等模块出现 → 记 `WAS_ENFORCING=$(cat /sys/fs/selinux/enforce)` → 若是 1 就 `echo 0 > enforce`
   （与"脚本工作期 permissive、收尾恢复 enforcing"的既有契约一致）；
2. `set_manager_appid()`：写参数后**读回校验**，失败会记 `[!] manager appid write failed want=… now=… param=<ls -l>`；
3. `late-load`（`KSU_ALREADY=1` 且 `/system/bin/su` 存在时跳过）；
4. 再调一次 `set_manager_appid`（防止用户态阶段里有东西把 appid 置回 invalid）；
5. 双探针 → 把**完整** `ksu.log` 复制进 dump 目录（必须在 permissive 窗口内）→ `script tail done` →
   `echo 1 > enforce` 收尾。

交付：debug APK 29,687,859 B，sha256 `8c9e19b77c9e09cf…`。

### 下一步验证

同一次开机内直接再跑一次（模块已加载 → 快路径），日志里应依次出现：

```
[*] tail start pid=… appid=10343
[*] manager appid=10343 now=10343          ← 身份写入并校验通过
[*] late-load kmi=android14-6.1 manager=com.sys.service
[*] late-load exit=0
[+] KernelSU module loaded
[*] manager appid=10343 now=10343          ← 二次确认
[*] module probe after load: ready=yes …
[*] script tail done
[*] enforce restore: setting 1
```

随后 `/system/bin/su` 应该存在（`ksud install` 的产物），管理面三屏才真正可用。

## 20261130-105411：permissive 判断赶在模块 init 之前，竞态导致仍然写不进

装上一版后跑一次（uid 10344），worker 全流程都在，但身份与日志依旧被拒：

```
Loaded kernel module: /data/user/0/com.sys.service/files/ko/android14-6.1_kernelsu.ko
sys_root_tail.sh[34]: can't create /sys/module/kernelsu/parameters/ksu_debug_manager_appid: Permission denied
sys_root_tail.sh[34]: can't create …/sys-ksu-1796007251095.log: Permission denied
sys_root_tail.sh[53]: can't create …/sys-ksu-1796007251095.log: Permission denied
```

`[34]` / `[53]` 是两处 `set_manager_appid` 调用（mksh 把函数体内的重定向失败报到调用行）。

### 根因：模块可见 ≠ 模块 init 已跑完

上一版写的是"读 `enforce`，为 1 才 `echo 0`"。但 `/sys/module/kernelsu`（和参数文件）在
`mod_sysfs_setup` 阶段就出现，而 `do_init_module` 里那句 `setenforce(true)` 在这之后才执行。所以：

1. worker 轮询看到模块 → 立刻 `cat /sys/fs/selinux/enforce` → 还是 **0**（init 没跑到）→ 不降级；
2. 内核接着跑 init → `setenforce(true)` → enforcing；
3. worker 的写参数、写日志、`late-load` 的重定向全部 EACCES（`late-load` 因重定向失败根本没执行，
   所以 `/system/bin/su` 一直不存在）；
4. 第二次 `set_manager_appid` 时 enforcing 已经是 1，仍然被拒。

### 修法：降级 + 校验放进同一个短循环

```
n=0
while [ "$n" -lt 50 ]; do
  echo 0 > /sys/fs/selinux/enforce 2>/dev/null
  echo "$APPID" > "$PARAM" 2>/dev/null
  NOW=$(cat "$PARAM" 2>/dev/null)
  [ "$NOW" = "$APPID" ] && break
  sleep 0.1; n=$((n + 1))
done
```

每轮先降到 permissive 再试写并**读回校验**，最多 5 s；无论 init 何时把 enforcing 拉起来，下一轮都会
再降一次并成功。日志会记 `[*] manager appid=… now=… tries=N`（N 就是撞了几次竞态），失败则记
`[!] manager appid write failed want=… now=… enforce=… param=…`。收尾固定 `echo 1 > enforce`
（`[+] enforcing restored`），与 R10 的契约一致。

交付：debug APK 29,687,875 B，sha256 `fa4bbf284a4d83e1…`。

## 20261130-111034：enforcing 下 root script 连 `sleep` 都 exec 不了

这次日志里的关键行（`shell_log.txt` 也是同一条链）：

```
sys_root_tail.sh[39]: sleep: inaccessible or not found        ×50
sys_root_tail.sh[39]: can't create /sys/module/kernelsu/parameters/ksu_debug_manager_appid: Permission denied   ×50
sys_root_tail.sh[58]: can't create …/sys-ksu-…log: Permission denied
```

50 次 = `set_manager_appid` 的 30 次重试 + 外层；`sleep` 存在（`/system/bin/sleep -> toybox`），所以
"inaccessible" 是 **exec 被 SELinux 拒**。由此确定：模块 init 的 `setenforce(true)` 早已生效，
`u:r:kernel:s0` 在 enforcing 下：

- 不能在 app 私有目录里 create（日志全丢）；
- `access(2)` 读不到参数文件的写权限（重试 30 次全失败）；
- 连 `/system/bin/sleep` 都 exec 不了（重试变成空转）；
- `ksud late-load` 的 `>>"$LOG"` 重定向失败 → **mksh 直接跳过该命令**，所以 `/system/bin/su` 一直没装。

`echo 0 > /sys/fs/selinux/enforce` 在这个域里也不生效（50 次都没降级），所以"靠用户态降级"这条路走不通。

### 修法：给自建 KO 加一个 `sys_keep_permissive` 参数（debug-only 补丁）

KernelSU 源码两处补丁（都在 `CONFIG_KSU_DEBUG` 内，发布版模块不受影响）：

- `kernel/manager/apk_sign.c`：`module_param(sys_keep_permissive, int, 0400)`；
- `kernel/core/init.c`：late-load 分支末尾的 `setenforce(true)` 改为
  `if (sys_keep_permissive) pr_info("keeping permissive") else setenforce(true)`。

装载时传 `ksud insmod <ko> allow_shell=0 sys_keep_permissive=1`，于是 enforcing 的恢复交给 root script
自己（收尾 `echo 1 > /sys/fs/selinux/enforce`，与 R10 契约一致），中间所有用户态步骤都在 permissive 下执行：
dump、身份写入（含读回校验）、`ksud late-load` 的用户态阶段（`ksud install` → `/system/bin/su`）。

配套改动：

- `late-load` 的输出不再重定向进 `$LOG`（改为 `/dev/null`），避免"重定向失败 ⇒ 命令不执行"；
- 8 个 KO 全部重编（`sys_keep_permissive` 命中 6–8 次/个），`SHA256SUMS` 更新。

交付：debug APK 29,690,495 B，sha256 `f1a09d71c9dd8d50…`。

### 注意：本次必须重启

当前开机里装载的是**旧 KO**（没有 `sys_keep_permissive`），模块已在，不会再触发装载。要重启后重新装载。

## 20261130-113838：身份写成功了，但 `su` 还是没装（enforcing 抢在 ksud 用户态阶段之前）

重启后跑一次（uid 10346），关键进展：

```
[*] tail start pid=23699 ppid=23600 appid=10346
sys_root.sh[194]: syntax error: unexpected 'else'          ← 顺手暴露的脚本 bug（已修）
Loaded kernel module: …/ko/android14-6.1_kernelsu.ko
[*] insmod exit=0 ko=…/ko/android14-6.1_kernelsu.ko
[*] main script done
[*] main script exit rc=1
[*] manager appid=10346 now=10346 tries=0                  ← 身份写入 + 读回校验 首次即成功
[*] late-load kmi=android14-6.1 manager=com.sys.service
[*] late-load exit=0
[*] manager appid=10346 now=10346 tries=0
[*] module probe after load: ready=yes sysfs=yes modules=yes
[*] script tail done
[+] enforcing restored
```

`sys_keep_permissive=1` 生效：permissive 下参数写入与日志全部成功。但 `/system/bin/su` **仍然不存在**。

### 根因：ksud 的用户态阶段是 daemon，跑在我们的 enforcing 恢复之后

`ksud late-load` 会 `daemonize`（fork 后父进程立刻返回，所以 `late-load exit=0` 只是父进程的退出码），
这个 daemon 还会 `switch_cgroups()` 把自己移进 **root cgroup**（所以它能活过 `am force-stop`），然后才跑
`utils::install`（`/data/adb/ksud`、`/system/bin/su` 等）、模块挂载、sepolicy、stage scripts，最后重启管理器。

我们原来在 `script tail done` 之后立刻 `echo 1 > enforce`（约几十毫秒），daemon 的 install 还没跑完，
于是它在 **enforcing** 下以 `u:r:kernel:s0` 去写 `/data/adb` → 失败 → 阶段中断（连管理器重启都没走到）。

### 修法

1. 主脚本 `sys_root.sh` 的语法错误修掉（多余的 `fi` 让 `else` 悬空，导致 `main script exit rc=1`）；
2. `late-load` 的输出重新写回 `$LOG`（permissive 窗口内可写），这样阶段报错看得见；
3. enforcing 恢复改由一个**移出 app cgroup** 的 detach 子进程执行：它先 `echo $$ > /sys/fs/cgroup/cgroup.procs`，
   然后等 `pgrep -f 'libksud.so late-load'` 的 daemon 消失（最多 20 s）+1 s，再 `echo 1 > enforce`。
   快路径（已安装）则直接 1 s 后恢复。这样 ksud 的全部用户态阶段都在 permissive 下完成，且 daemon 退出后
   enforcing 一定回来（它不在 app cgroup 里，不会被 `am force-stop` 带走）。

交付：debug APK 29,690,611 B，sha256 `6cfef7b6164ad983…`。

## 20261130-114825：全链路 PASS（身份 + ksud 用户态阶段 + enforcing 恢复）

```
[*] tail start pid=23798 ppid=23742 appid=10347
Loaded kernel module: …/ko/android14-6.1_kernelsu.ko
[*] insmod exit=0
[*] main script done            ] main script exit rc=0
[*] manager appid=10347 now=10347 tries=0
[*] enforce restorer pid=23815
[*] late-load kmi=android14-6.1 manager=com.sys.service
[*] late-load exit=0
[+] KernelSU module loaded
[*] manager appid=10347 now=10347 tries=0
[*] module probe after load: ready=yes sysfs=yes modules=yes
[*] script tail done
[*] enforce restore: stages=1 waited=0s
enforce=1 (enforcing)
```

logcat 里能看到 daemon 跑完了全部用户态阶段并重启了管理器：

```
11:48:43.119 KernelSU ksud::late_load: [late-load start] pid=23819 … selinux=u:r:kernel:s0
11:48:43.119 KernelSU ksud::late_load: KernelSU already loaded, skip loading ko
11:48:43.164 KernelSU ksud::late_load: handle updated modules failed: No such file or directory   ← /data/adb 刚建，属正常
11:48:43.164 KernelSU ksud::late_load: Restarting KernelSU Manager com.sys.service...
```

### `/system/bin/su` 不存在是正常的

v3.3.1 的 `link_ksud_to_bin()` 只建 `/data/adb/ksu/bin/ksud -> /data/adb/ksud`，**不再**建 `/system/bin/su`；
`su` 由 `su_compat` 在执行 `execve("/system/bin/su")` 时虚拟接管，而 `__ksu_is_allow_uid()` 里
`is_uid_manager(uid)` 直接返回 true（"manager is always allowed"）。所以管理面的 `su -c` 对本应用可用，
`adb shell su` 不行（`allow_shell=0`），这一点之前把我误导了一轮。

小修：restorer 的固定等待从 1 s 提到 2 s（daemon 全程只用 ~45 ms，`pgrep` 常常抓不到这么短的进程），
并在恢复行里记录 `/data/adb/ksud` 是否存在，方便判断 install 是否落盘。
交付：debug APK 29,690,651 B，sha256 `0e29fd23a21e6622…`。

## 20261130-114825 之后：管理面显示 `UAPI 0 / 5` + 「本应用不是管理器」

脚本侧全绿，但进了 **内核管理** 页看到 `UAPI（内核 / 管理器）= 0 / 5`、状态是「本应用不是管理器」
（UI 由 `adb shell uiautomator dump` 实测，不是猜测）。`uapi=0` 说明 supercall 全被内核拒绝。

### 根因：`track_throne()` 会把我们写的 appid 判成「管理器变了」并作废

模块 init 末尾（`kernel/core/init.c:175`）和每次 `packages.list` 事件
（`manager/pkg_observer.c`）都会调 `track_throne(false)`，而它只认**编译期**的
`KSU_PACKAGE_NAME`（=`me.weishu.kernelsu`）：

```c
} else if (unlikely(np->uid != ksu_get_manager_appid())) {
    pr_info("manager uid changed, invalidate it!\n");
    ksu_invalidate_manager_uid();     // → appid = -1，本应用不再是管理器
```

本机同时装着官方 `me.weishu.kernelsu`（uid 与 10347 不同），所以只要扫描再跑一次就把身份清掉；
另一半问题更早就存在：init 里的那次 `track_throne` 会把身份**crown 给官方管理器**（我们随后才覆写）。

### 修法

1. **内核（debug-only）**：`throne_tracker.c` 在 `prune_only` 判定之后加
   `if (ksu_debug_manager_appid >= 0) { … goto prune; }` —— appid 一旦被 root script 写入即视为
   pinned，扫描不再 crown 也不再 invalidate；未写入（`-1`）时行为与上游一致。
2. **脚本**：detach 的 restorer 在 daemon 退出后、恢复 enforcing 之前**再写一次 appid**
   （此时管理器已重启完，幂等），并抓 `dmesg | grep -iE 'manager|appid'` 进日志，便于确认
   crown/invalidate 的实际时序。

8 个 KO 全部重编（含 `pinned, skip throne scan` 与 `sys_keep_permissive`，416,456 B for
`android14-6.1`），`SHA256SUMS` 已更新。

另外两处脚本清理：

- 快路径判据从 `/system/bin/su`（v3.3.1 根本不建）改成 `/data/adb/ksud`（daemon install 的产物），
  含义变为「本次开机模块已装载 **且** 用户态阶段已装好」，重启后仍会重跑一遍；
- restorer 在恢复 enforcing 前打印 `dmesg | grep -iE 'manager|appid'`（最多 8 行，前缀 `[*] kmsg `），
  下次若还丢身份，日志里能直接看到 crown/invalidate 的实际时序。

交付：debug APK 30,239,226 B，sha256 `78e5b0bf11dcca94…`（KO 变化 ⇒ **必须重启**才会装载新模块）。

## 20261130-121555：pin 已生效但管理面仍是 `UAPI 0 / 5`

新 KO（`e16e27c6…`，含 pin patch）装载成功，restorer 的 kmsg 尾巴第一次给出内核侧时序：

```
[*] kmsg [56.345] KernelSU: Searching manager me.weishu.kernelsu...
[*] kmsg [56.346] KernelSU: Found manager base.apk ... is_manager: 1
[*] kmsg [56.346] KernelSU: Crowning manager: uid=10330        ← 模块 init 按编译期包名 crown
[*] kmsg [56.450] KernelSU: ksu_manager_appid set to 10348     ← 我们的写入（restorer 再写一次）
[*] kmsg [56.471] KernelSU: ksu_manager_appid set to 10348
[*] kmsg [58.960] KernelSU: ksu_manager_appid set to 10348
[*] enforce restore: stages=1 waited=0s ksud=yes
```

三次写入全部落在 10348，且期间没有再出现 `manager uid changed, invalidate it!`。也就是说**内核侧身份是好的**，
但管理面仍然是 `UAPI（内核 / 管理器）= 0 / 5` + 「本应用不是管理器」。

### 新的怀疑点：app 进程可能根本建不出 ksu driver fd

`dispatch.c` 里 `KSU_IOCTL_GET_INFO` 的权限是 `always_allow`（不查身份），而 v3.3.1 的 supercall 通道是：

1. `reboot(0xDEADBEEF, 0xCAFEBABE, 0, &fd)` → `supercall.c` 的 kprobe 建一个匿名 inode fd（名字
   `[ksu_driver]`，debug 版还会 `pr_info("[pid] install ksu fd: N")`）；
2. 之后所有调用是 `ioctl(fd, KSU_IOCTL_*, …)`。

`libkernelsu.so` 的 `getVersion` 反汇编确认它走的就是这条路（先 ioctl 取 info，`< =0` 才退回
`prctl(0xDEADBEEF, 2, …)` 的 legacy 分支）。因此「全部取值为 0 且不抛异常」只可能是 **fd 没建出来**
或 ioctl 被拒。JNI 导出与 `Natives.kt` 的 20 个成员逐一对齐（`llvm-nm` 核对过），排除名字不匹配。

### 两个探针（为下一次运行准备）

1. **native 侧**（`src/core/main.cpp` 的 `probe_ksu_driver()`）：在攻击开始前，以 app 的 uid 与继承下来的
   app seccomp 过滤器做一次 `reboot(magic)` + `ioctl(GET_INFO)`，日志打印
   `[*] ksu driver probe: reboot=… errno=… fd=… ioctl=… version=… uapi=… flags=0x…`。
2. **app 侧**（`ManagerRepository.logBridge()`）：每次读状态后 `Log.i("GhostLockManager", …)` 打印
   `manager/version/kernelUapi/managerUapi/lkm/lateLoad/error` 以及 `/proc/self/fd` 里所有含
   `ksu`/`driver` 的描述符名。

判读规则：`fd=-1 errno=1` ⇒ app 进程的 seccomp 挡住 `reboot(2)`，需要把 root child 建的
`[ksu_driver]` fd 通过 socketpair 传给 app；`fd>=0` 但 `version=0` ⇒ fd 有了、ioctl 被拒（身份/权限问题）；
两个都正常而 app 侧仍为 0 ⇒ 问题在 JNI 侧，继续比官方 `libkernelsu.so`（14,480 B）与我们的（14,304 B）。

交付：debug APK 29,693,091 B，sha256 `46728b916fe307b1…`（KO 未变 ⇒ 不需要重启）。

## 20261130-123249：`native exited code=159` —— 探针自己被 seccomp 杀了

覆盖安装后管理面第一次是正常的（见下节结论），但**卸载重装 + 重启**后点执行立刻退出：

```
<b> starting native: …/libsys.so
<b> native exited code=159
```

159 = 128 + 31 = **SIGSYS**。上一版加的 `probe_ksu_driver()` 直接 `reboot(0xDEADBEEF, 0xCAFEBABE, 0, &fd)`，
而 app 的 seccomp 过滤器对未列入白名单的 syscall 用 `SECCOMP_RET_TRAP`；app 进程里有 bionic 装的 SIGSYS
handler 所以只是失败，而 `exec` 出来的 `libsys.so` 一进来就吃 SIGSYS 直接死。修法：探针临时装
`SA_NODEFER | SA_RESETHAND` 的 SIGSYS handler + `sigsetjmp`，命中就记 `blocked=1` 继续跑，随后还原。

### 顺带查明：JNI 侧 `get_info` 是**进程内缓存**的

`libkernelsu.so` 的 `getVersion` 先读全局 flag，非 0 就直接返回缓存的那对 (version, flags)；只有为 0 才去
`ioctl(fd, GET_INFO)`，失败再退 `prctl(0xDEADBEEF, 2, …)`；`scan_driver_fd()`（`opendir("/proc/self/fd")`）
把 fd 也缓存进 `[x20, #0xd28]`。结论：**App 进程如果在 KernelSU 装载之前就调用过桥接，这个进程一辈子都是 0**，
必须重启进程。这也解释了「覆盖安装后第一次打开正常（进程在装载后新建）」与「重启后不行（模块没装，进程早已
建好并缓存了 0）」。

## 20261130-124111：桥接本身没问题，是「进程内一次性缓存」

```
[*] ksu driver probe: blocked=1 reboot=-1 errno=0 fd=-1 ioctl=-1 ioctl_errno=0 version=0 uapi=0 flags=0x0
```

探针的 SIGSYS 保护生效（不再秒退），同时证明 **exec 出来的 native 子进程调不到 `reboot(2)`**
（app 的 seccomp 用 `SECCOMP_RET_TRAP`，子进程里只有 bionic 那个 handler 能兜住）。

而 app 侧日志（`adb logcat`，tag `GhostLockManager`）把结论钉死了：

```
# 攻击前就存在的进程（模块未装载时调过桥接）
11885 … bridge manager=false version=-1 kernelUapi=0 managerUapi=5 … ksuFds=[]
# 手动重启 app 之后的新进程
12729 … bridge manager=true  version=32680 kernelUapi=5 managerUapi=5 lkm=true lateLoad=true         suEnabled=true superusers=1 … ksuFds=[anon_inode:[ksu_driver]]
```

- `version=-1` 是「调用过但失败」的哨兵值，被缓存到进程结束（`libkernelsu.so` 的 `get_info` 用全局
  flag 缓存，`scan_driver_fd()` 也把 fd 缓存）；
- 成功进程里 `[ksu_driver]` 描述符、`lkm=true`、`lateLoad=true`、`superusers=1` 全对 —— 说明内核侧、
  appid、`su` 兼容、超级用户列表都是好的，唯一的问题是**进程太老**。

`ksud late-load` 确实执行了 `am force-stop com.sys.service` + `am start`，但当前进程的 activity 在前台时
这一步并不能真正换进程（12:41:32 日志有 `Restarting KernelSU Manager`，而 ActivityManager 直到 12:42:20
用户手动打开才出现新的 `Start proc`）。

### 修法：攻击成功后 App 自己重启进程

- `GhostlockEffect.RestartApp`（新 effect）：`GhostlockViewModel.runExploit()` 在 `code == 0` 时
  `delay(600)` 后发出；
- `MainActivity.restartApp()`：用 `AlarmManager.setWindow(…, +400 ms, 3 s, PendingIntent)` 预约重启，
  然后 `finishAffinity()` + `exitProcess(0)`；`PendingIntent` 活过进程死亡，App 以新 JVM 回来，
  桥接重新读模块。不用 `setExact` 所以不需要 `SCHEDULE_EXACT_ALARM`。

交付：debug APK 29,820,837 B，sha256 `8471622e131a7c5b…`（KO 仍 `e16e27c6…`，不需要重启）。

## 20261130-125408：自动重启没把 App 拉回来 → 改成「不污染缓存」而不是「重启进程」

日志确认身份与桥接都对（`ksu_manager_appid set to 10352`，进程 11907 拿到 `[ksu_driver]`、
`lkm=true lateLoad=true superusers=1`）。但两个问题：

1. 用户跑完攻击后 App 只是退回桌面，`AlarmManager` 的预约启动在 MIUI 上没把界面拉回来；
2. 真正需要的只是「别在模块装载前污染缓存」，重启进程是最重的手段。

### 修法：`ksu-module-boot` 标记（boot_id）+ 桥接按需调用

- root script 在 `module probe after load` 之后把**本次 boot_id** 写进 `$HOME_DIR/ksu-module-boot`
  （日志行 `[*] module marker boot=…`）；
- `ManagerRepository` 先比对该标记与 `/proc/sys/kernel/random/boot_id`：
  - 不一致（本次开机还没装载，例如刚重启）→ 直接返回 `moduleLoaded=false`，**一次都不调用 JNI**，
    界面显示「本次开机还没有装载 KernelSU —— 先执行一次攻击。」；
  - 一致 → 才调用 JNI，此进程一定是装载后第一次问，缓存干净。
- 因此**不再需要重启 App**：`GhostlockEffect.RestartApp` 与 `MainActivity.restartApp()` 已移除，
  跑完攻击后留在当前界面，直接进「内核管理」即可（同一进程也能读到正确状态）。
- `superusers()` 同样加了这道门（它开头就 `Natives.isManager`，早问一样会污染缓存）。

## 20261130-1918（重装 + 重启后）：真正的约束是「进程必须晚于模块装载创建」

标记门生效了（`files/ksu-module-boot` 内容 = 当前 `boot_id`，桥接是在装载**之后**才被问的），但结果仍是：

```
19:18:15 ActivityManager: Start proc 12700:com.sys.service      ← 跑攻击的那个进程
19:18:59 12700 GhostLockManager: bridge manager=false version=-1 … ksuFds=[]
19:19:32 ActivityManager: Start proc 12915:com.sys.service      ← 手动重启后
19:19:36 12915 GhostLockManager: bridge manager=true version=32680 … ksuFds=[anon_inode:[ksu_driver]]
```

关键差别不是「什么时候问」，而是**进程什么时候创建**：`[ksu_driver]` 这个匿名描述符是内核在**进程创建**时
发下去的（`ksu_install_fd`），进程内没有别的途径再拿到它（`reboot(2)` 在 app 的 seccomp 下是
`SECCOMP_RET_TRAP`，`libsys.so` 里实测 `blocked=1 fd=-1`）。所以：

> 任何在模块装载**之前**创建的进程，永远读不到 KernelSU；重启 app = 让进程晚于装载创建。

这也是为什么「覆盖安装」「手动重启 app」都能救回来，而「同一进程里跑完再进管理面」不行。

### 修法：管理面独立进程 `:manager`

- 新增 `ManagerActivity`（`android:process=":manager"`），`ManagerScreen` 从主界面 Compose 导航里移出，
  改由入口卡 `startActivity` 打开 —— 该进程在**打开管理面时**才创建，此时模块已装载；
- 每次攻击成功后主进程发 `GhostlockEffect.ResetManagerProcess` →
  `ActivityManager.killBackgroundProcesses(packageName)`，把（可能在装载前创建的）`:manager` 进程丢掉，
  下次进入就是新进程；主界面进程完全不受影响，不再需要「杀自己 + 闹钟拉回来」；
- `managerVisible` / `onOpenManager` / `onCloseManager` 等主界面导航状态随之删除；
- 保留 `ksu-module-boot` 标记门：装载前进入管理面时显示「本次开机还没有装载 KernelSU」而不是误报
  「本应用不是管理器」。

交付：debug APK 29,696,463 B，sha256 `a1e6bd9440d5c578…`（KO 仍 `e16e27c6…`，不需要重启）。

## 20261130-1941：功能全对，只剩「跑完被弹回桌面」

`:manager` 进程确实起来了（`Start proc 12009:com.sys.service:manager … for next-top-activity
{com.sys.service/com.ghostlock.app.ui.ManagerActivity}`），三步验收全过。剩下的体验问题：

```
19:41:29.721 Start proc 11859:com.sys.service   ← 用户点图标才创建（跑完时进程已被杀）
```

`ksud late-load` 结尾的 `am force-stop <manager>` 把 App 杀掉，而它随后的 `am start` 在这台机器上
没把界面拉回来（`late_load.rs` 的注释也写明这一步是为「让管理器拿到新的 ksu fd」）。实测
`adb shell am start -n com.sys.service/me.weishu.kernelsu.ui.MainActivity` 是可用的，所以改成
**由 root script 自己在 restorer 里补一次启动**（仍在 permissive 窗口内）：

```
if [ "$WILL_LATE_LOAD" = 1 ] && [ -n "$MANAGER" ] && [ -x /system/bin/am ]; then
  /system/bin/am start -n "$MANAGER/me.weishu.kernelsu.ui.MainActivity" >>"$LOG" 2>&1
  echo "[*] app relaunch rc=$?" >>"$LOG"
fi
```

（只在真的跑了 `late-load` 时补；同一 boot 的第二次攻击走快路径，没人杀进程，也就不重启。）

交付：debug APK 29,696,507 B，sha256 `d20e0c70ecc0d03c…`（KO 仍 `e16e27c6…`，不需要重启）。

## 20261130-200029：`am` 在本域里根本连不上 activity 服务

补启动那一版跑出来是这样：

```
[*] enforce restore: stages=1 waited=0s ksud=yes
cmd: Can't find service: activity
[*] app relaunch rc=20
```

即 restorer 里 `/system/bin/am start -n …` 拿不到 `activity` 服务（`am` 是 `cmd activity` 的壳），
而同样的组件从 `adb shell`（`shell` 域）启动是成功的。所以「跑完再拉回来」这条路在 `u:r:kernel:s0`
下不可靠。

### 修法：干脆不被杀 —— 把 ksud 的重启目标指向占位包名

`ksud late-load` 结尾的 `am force-stop <package>` + `am start` 是为了「让管理器拿到新的 ksu fd」
（`late_load.rs` 原注释）。我们的管理面已经是装载后才创建 `:manager` 进程，天然拿到 fd；而这次重启在
本机只会把界面踩到桌面。于是 `--package-name` 传占位名：

```
RESTART_TARGET='<manager>.keepalive'
"$KSUD" late-load --kmi "$KMI" --package-name "$RESTART_TARGET"
```

`am force-stop <占位>` 是空操作、`am start` 找不到组件也无声失败 ⇒ 我们的进程整轮都不受影响。
上一版加的 restorer 补启动随之删除（日志不再有 `app relaunch rc=`）。

交付：debug APK 29,696,775 B，sha256 `04efed0581ee9576…`（KO 仍 `e16e27c6…`，不需要重启）。

## 20261130-201408：跳桌面的真凶是我们自己的崩溃

占位包名生效了（`late-load kmi=android14-6.1 manager=com.sys.service restart=com.sys.service.keepalive`），
但界面照样退回桌面。logcat 里抓到了原因：

```
20:14:29.708 AndroidRuntime: java.lang.SecurityException: Permission Denial: killBackgroundProcesses()
             from pid=11648, uid=10355 requires android.permission.KILL_BACKGROUND_PROCESSES
    at android.app.ActivityManager.killBackgroundProcesses(ActivityManager.java:4927)
    at com.ghostlock.app.ui.MainActivity.handleEffect(MainActivity.kt:120)
```

上一批加的 `ResetManagerProcess`（清掉 `:manager` 进程）没声明 `KILL_BACKGROUND_PROCESSES`，异常抛在
**主线程**上，直接把 App 崩了 —— 崩了当然是桌面。MIUI 的 `SmartAppAssistant` 也把它记成
`JE_PermissionException`。修法就是补权限：

```xml
<uses-permission android:name="android.permission.KILL_BACKGROUND_PROCESSES" />
```

（教训：UI 线程里 dispatch 的 effect 必须声明权限，否则不是“功能失效”而是崩溃。）

交付：debug APK 29,696,831 B，sha256 `554dac346b7fc68c…`（KO 仍 `e16e27c6…`，不需要重启）。

## 未覆盖 / 未决

1. **`su` 授权**：内核把哪个 uid 记为管理器（`ksu_debug_manager_appid`）需用 B3 的
   `Natives.isManager()` / `su -c 'id -u'` 确认。
2. **`debug dump` 失败（R8）**：4 次 `late-load` 运行全部 `[!] debug dump: cannot write <dir>`
   （`mkdir -p "$DEBUG_DIR/pstore"` 失败），唯一成功的运行 3 是"模块已加载"分支。
   现行假设：dump 由 uid 0 但 SELinux 域仍是 `u:r:untrusted_app:s0:c82,…` 的进程执行，
   `late-load` 分支里内核已把 `enforce` 恢复为 1 才失败；运行 3 里脚本自己那句
   `echo 1 > /sys/fs/selinux/enforce` 可能根本没生效（`2>/dev/null` 吞掉了失败），
   于是仍在 permissive 才成功。两者都需要一次带插桩的运行确认（见下）。
3. **运行 3 的 SELinux 收尾**：若上述假设成立，则"模块已加载"分支会**把系统留在 permissive**，
   这是一个独立缺陷（日志只写了 `restoring enforcing`，没有验证）。
4. 认领副本与 App 自身归档可能重复（运行 4），暂按可接受处理。

## 插桩计划（下一批次，与 L2 改名同批）

在 `dump_debug()` 与 SELinux 收尾处各加几行日志，一次运行即可定性：

```sh
echo "[*] dump: id=$(id -u) enforce=$(cat /sys/fs/selinux/enforce 2>/dev/null) dir=$(ls -ld "$DEBUG_DIR" 2>&1)" >>"$LOG"
mkdir -p "$DEBUG_DIR/pstore" 2>>"$LOG" || echo "[!] debug dump: cannot write $DEBUG_DIR" >>"$LOG"
echo "[*] enforce restore: rc=$? now=$(cat /sys/fs/selinux/enforce 2>/dev/null)" >>"$LOG"
```

## 复跑方法

1. 冷机启动，KernelSU 未加载，SELinux Enforcing，固定 cpu pair `main=2 consumer=3`。
2. 直接模式跑一次；App 会闪一下重启（ksud 重启管理器）。
3. 重新打开 App：日志应出现
   `[k] previous run finished after the manager restart: kernel module loaded` 与
   `[k] recovered log: Download/sys-debug/<运行时刻>/sys-handoff-0.log.txt`。
4. 取回 `Download/sys-debug/` 全部目录与 `adb shell run-as com.sys.service ls files`。
