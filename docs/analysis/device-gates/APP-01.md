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
