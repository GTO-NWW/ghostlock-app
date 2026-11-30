# APP-02 管理面三屏门禁（单 App 集成 / B3）

- 时间：2026-11-30 12:00–20:30（UTC+8），跨 8 轮真机
- 分支 / HEAD：`main` → 工作区分支，基线 `main` @ `6837881b`
- 设备：Xiaomi 14，内核 `6.1.138-android14-11-g0c3d559bcd85-ab14529422`（KMI `android14-6.1`）
- App：`com.sys.service`，`1.2+600`；最终 debug APK 29,696,831 B，sha256 `554dac346b7fc68c…`
- 内核模块：`third_party/kernelsu/ko/android14-6.1_kernelsu.ko`，416,456 B，sha256 `e16e27c69d504085…`
  （v3.3.1 源码 + `CONFIG_KSU=m CONFIG_KSU_DEBUG=y` + `sys_keep_permissive` + `track_throne` pin）
- 配置：单 route（`tcp_zerocopy`），cpu pair `main=2 consumer=3`，`safe_mode=0`
- 证据目录：`docs/device/sys-debug/` 下的 `113838`、`114825`、`121555`、`123249`、`124111`、
  `125408`、`201408` 等（`sys-direct-0.log.txt` + `ksu.log`）；`adb logcat` 的
  `GhostLockManager` / `ActivityTaskManager` / `AndroidRuntime` 片段按需引用

## 范围

本记录证明 **管理器身份在运行时成立，且三屏（状态 / 超级用户 / 模块）能读**：

- **T1**：内核 `uapi` 与 App 的 `managerUapi` 相等、`Natives.isManager == true`、`su -c` 可用；
- **T2**：状态屏字段正确（`LKM 模式`、`后置加载`、`已授权应用`），超级用户屏能列出应用；
- **T3**：模块页能读 `ksud module list`（安装/开关的完整往返见「未覆盖」）。

## 判：PASS（T1、T2）

最终一轮（`20261130-201408` 之后的一次覆盖安装 + 攻击）用户确认：「正常了」——管理面在**同一次开机、
同一个 App 会话内**直接显示「本应用即管理器」，不再需要手动重启 App。设备侧同时确认
`com.sys.service` 与 `com.sys.service:manager` 两个进程并存（`Start proc … :manager … for
next-top-activity {…ManagerActivity}`）。

T3 仅完成「列表可读」（`modules=0`），模块 zip 的安装/开关往返未测，见文末。

## 关键不变量（这一轮排查的主要产出）

1. **KernelSU v3.3.1 的 `su` 是虚拟路径**：`link_ksud_to_bin()` 只建
   `/data/adb/ksu/bin/ksud -> /data/adb/ksud`，不建 `/system/bin/su`；`su` 由 `su_compat` 在执行
   `execve("/system/bin/su")` 时接管，`__ksu_is_allow_uid()` 对 `is_uid_manager()` 直接放行。
   用 `[ -x /system/bin/su ]` 当「已安装」判据是错的（快路径判据已改为 `/data/adb/ksud`，
   即「本 boot 模块已装载 **且** 用户态阶段已跑过」）。
2. **驱动描述符只在进程创建时发放**：`[ksu_driver]` 由 `ksu_install_fd()` 在内核侧给出，进程内
   `reboot(2)` 走不通（app 的 seccomp 是 `SECCOMP_RET_TRAP`，实测 `ksu driver probe: blocked=1
   fd=-1`）。`libkernelsu.so` 还额外把 `get_info` 缓存成进程级静态值。⇒ **任何早于模块装载创建的
   进程永远读不到 KernelSU**，重启 App / 覆盖安装之所以有效就是因为它换了进程。
   管理面因此跑在独立进程 `:manager`（`ManagerActivity`），并在每次攻击成功后用
   `ActivityManager.killBackgroundProcesses` 丢弃它。
3. **`track_throne()` 会把运行期 appid 判成「管理器变了」并作废**：模块 init 和每次
   `packages.list` 事件都会按编译期 `KSU_PACKAGE_NAME` 重扫，本机装着官方 `me.weishu.kernelsu`
   时会把身份 crown 给它或直接 invalidate。自建 KO 里加了 debug-only pin：
   `ksu_debug_manager_appid >= 0` 时扫描让位。
4. **SELinux 由模块让步**：`u:r:kernel:s0` 在 enforcing 下写不了 app 数据目录、过不了 sysfs 参数
   的 `access(2)`，连 toybox 都 exec 不了；`sys_keep_permissive=1` 让 `setenforce(true)` 推迟到
   root script，且**恢复 enforcing 必须等 ksud 的 daemon 跑完**（它是 daemonize 的，会
   `switch_cgroups()` 进 root cgroup）。恢复动作放在移出 app cgroup 的 detach 子进程里。
5. **`am` 在 `u:r:kernel:s0` 里连不上 activity 服务**（`cmd: Can't find service: activity`，rc=20），
   所以 root script 无法把被 force-stop 的 App 拉回来；改为给 `ksud late-load --package-name`
   传占位名 `<manager>.keepalive`，让它的 `am force-stop` 落空，App 整轮不受影响。
6. **UI 线程里 dispatch 的 effect 必须声明权限**：`killBackgroundProcesses` 少了
   `KILL_BACKGROUND_PROCESSES` 就变成主线程 `SecurityException` → 崩溃 → 表现为「跑完跳桌面」。

## 逐次证据

| 运行 | APK | 现象 | 根因 | 修法 |
|---|---|---|---|---|
| `113838` | `f1a09d71` | 身份写成功但 `su` 不出现，`sys_root.sh[194] syntax error` | 脚本多一个 `fi`；enforcing 恢复早于 ksud daemon 的 install | 修语法；恢复改 detach 子进程等 daemon 退出 |
| `114825` | `0e29fd23` | 全链路 PASS，但管理面 `UAPI 0 / 5` | `track_throne` 按编译期包名 invalidate | KO 加 pin（`CONFIG_KSU_DEBUG` 内） |
| `121555` | `78e5b0bf` | 身份 3 次写入 10348，管理面仍 `0 / 5` | 进程早于装载创建（fd 只在创建时发放） | `:manager` 独立进程 |
| `123249` | `46728b91` | 点执行 `native exited code=159` | 探针的 `reboot(2)` 触发 seccomp SIGSYS | 探针加 SIGSYS handler + `sigsetjmp` |
| `124111` | `8471622e` | 跑完管理面 `0 / 5`，手动重启 App 后正常 | 同上（进程时序） | 标记门 + 进程重启尝试 |
| `125408` | `a1e6bd94` | App 退回桌面且不自动回来 | `AlarmManager` 预约启动在 force-stop 后被取消 | 改为 `:manager` 进程 + 不杀主进程 |
| `1918` | `bf77a7b3` | 标记门通过但仍 `version=-1` | 进程创建早于装载 | 同上，确认不变量 2 |
| `194017` | `d20e0c70` | 功能全对，跑完跳桌面 | `am` 在本域不可用（rc=20） | 占位包名避免 force-stop |
| `201408` | `04efed05` | 跳桌面 | `killBackgroundProcesses` 缺权限 → 主线程崩溃 | 声明 `KILL_BACKGROUND_PROCESSES` |

最终一轮日志（`sys-direct-0.log.txt` 尾部）：

```
[*] late-load kmi=android14-6.1 manager=com.sys.service restart=com.sys.service.keepalive
[+] KernelSU module loaded
[*] manager appid=10355 now=10355 tries=0
[*] module probe after load: ready=yes sysfs=yes modules=yes
[*] module marker boot=…
[*] script tail done
[*] enforce restore: stages=1 waited=0s ksud=yes
[+] enforcing restored / KernelSU ready
```

`adb logcat` 侧（`tag GhostLockManager`）：

```
bridge manager=true version=32680 kernelUapi=5 managerUapi=5 lkm=true lateLoad=true
       suEnabled=true superusers=1 modules=0 error=null ksuFds=[anon_inode:[ksu_driver]]
```

## 验证门槛

- `make -C src native-host-tests`：20 ok
- `make -C src lint-tidy`：0 findings
- `tools/cmp_disasm.py`（基线 `f44fa12a`）：6 个攻击函数 `IDENTICAL` / `LAYOUT-SHIFT`
  （`MISSING multicast_*` 为工具既有问题，两侧都没有）
- `:app:testDebugUnitTest`：95 项，3 个基线既有失败（`ProfileMigrationEquivalenceTest`、
  `ExporterAgreementTest`、`NativeDocumentEquivalenceTest`）
- `:manager:manager:testDebugUnitTest`：3 项通过

## 未覆盖 / 未决

1. **T3 模块往返**：模块页能读列表（`modules=0`），但 "安装 zip → 启用/禁用 → 同 boot 生效"
   尚未实测；需要 `ksud module install` 的路径与 `ModuleEntryTest` 的 JSON 形状在真机上再走一遍。
2. **`code=137`**：历史上第二次运行偶发 137（倾向 lmkd），本轮未复现；复现时抓
   `adb logcat -d | grep -iE "lmkd|kill.*sys.service"`。
3. **`track_throne` 的 pin 只在自建 KO 内**：若退回 vendored 发布版 KO（无 `CONFIG_KSU_DEBUG`），
   身份机制整体失效，管理面退化 —— 这是设计选择，不是缺陷。
4. **`am` 在 `u:r:kernel:s0` 不可用**：若将来需要从 root script 拉起 UI（例如通知/引导），要走
   别的通道（`cmd activity` 同样失败）。
