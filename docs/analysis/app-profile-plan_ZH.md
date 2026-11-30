[English](app-profile-plan.md) | [简体中文](app-profile-plan_ZH.md)

# 计划：管理面支持单应用 root 配置（P1–P5）

## 现状与基线

- 基线 `main` @ `6837881b`；工作区带单 App 管理面改动（`third_party/manager`，门禁 `APP-02`）。
- 起因：KernelSU 允许单个 app 覆盖自己的 root 凭据（uid/gid、附加组、能力、SELinux 域、挂载命名空间），
  非 root app 还能单独关掉模块挂载。我们的管理面只暴露布尔 `allowSu`，所有 app 都是默认
  `u:r:ksu:s0` / `uid=0` / `gid=0`。
- 从 vendored v3.3.1 源码确认的基线事实：
  1. 内核本来就收全套结构：`kernel/include/uapi/app_profile.h`（`VER=4`、`KSU_MAX_GROUPS=32`、
     名字 256、域 64、能力 `u64 effective/permitted/inheritable`、`namespaces`、`flags`）。
  2. `libkernelsu.so` 的 `setAppProfile` 逐字段映射 `Natives$Profile`
     （`manager/app/src/main/cpp/jni.cc:241-333`），`getAppProfile` 再填回来。桥不缺东西。
  3. 内核把**整个** `app_profile` 持久化到 `/data/adb/ksu/.allowlist`
     （`kernel/policy/allowlist.c:72,420,462`），自定义配置重启不丢，我们不必自己写文件。
  4. 生效点在 `escape_with_root_profile()`（`kernel/policy/app_profile.c:124-219`）：
     `cred->uid/gid`、groups、capabilities（`effective == permitted == bset`）、
     `setup_selinux(domain)`、`setup_mount_ns(namespaces)`；`FLAG_KSU_NO_NEW_PRIVS` 阻止二次提权。
  5. 模板与 sepolicy 由 vendored `libksud.so` 管：`ksud profile {list,get,set,delete}-template`
     原样写 `/data/adb/ksu/profile/templates/<id>`，`ksud profile {get,set}-sepolicy` 写
     `/data/adb/ksu/profile/selinux/<pkg>` 并 apply（`userspace/ksud/src/profile.rs`）。ksud 不校验模板内容。

## 目标与约束

1. 超级用户列表可进入单应用页面：授权开关、root 模式（默认 / 模板 / 自定义）、自定义表单
   （uid、gid、附加组、能力、SELinux 域、挂载命名空间、`NO_NEW_PRIVS`），以及非 root 的
   `umountModules` 开关。
2. 模板库：列表、查看、编辑（JSON 原文）、新建、删除；套用模板时把字段展开进 profile，
   **并且**把模板的 `rules` 写成该包的 sepolicy。
3. 校验以内核为准：`groups ≤ 32`、`1 ≤ len(domain) ≤ 63`、能力位 `0..63`、命名空间 `0..2`，
   且只有 `allowSu` 打开时自定义字段才有意义。
4. 全部落在 `third_party/manager` 内（许可证边界）：不引用 `com.ghostlock.app.*`，只用 Material3，
   文案进 `ManagerStrings`。

非目标：

- 不改内核、不改 JNI、不加 KO 参数、不改攻击路径（`src/core` 未动，`cmp_disasm` 不受影响）。
- 不做多用户 profile（内核按 `curr_uid` 索引）；共享 uid 的包只给提示，不合并成一行。
- 不做"对已运行进程立即生效"：profile 在下一次 `su` 时读取。

## 设计

### 数据流

```mermaid
flowchart LR
    UI[AppProfileScreen] -->|读| Repo[ManagerRepository]
    Repo -->|Natives.getAppProfile| JNI[libkernelsu.so]
    JNI -->|KSU_IOCTL_GET_APP_PROFILE| Kernel[kernelsu.ko]
    UI -->|保存| Repo
    Repo -->|Natives.setAppProfile| JNI2[libkernelsu.so]
    JNI2 -->|KSU_IOCTL_SET_APP_PROFILE| Kernel
    Kernel -->|整结构持久化| File[(/data/adb/ksu/.allowlist)]
    Repo -->|su -c ksud profile set-template/set-sepolicy| Ksud[libksud.so]
    Ksud --> Tpl[(/data/adb/ksu/profile/templates)]
    Ksud --> Sep[(/data/adb/ksu/profile/selinux)]
```

### 文件清单（除注明外都在模块内）

| 批次 | 文件 | 用途 |
| --- | --- | --- |
| P1 | `profile/Groups.kt`（新） | AID 表（gid, 名字, 说明），照上游 `profile/Groups.kt`（GPL-3.0 → GPL-3.0） |
| P1 | `profile/Capabilities.kt`（新） | 能力表 0..40 |
| P1 | `AppProfileRules.kt`（新） | 内核限额、`normalize()`、`validate()` → `ProfileProblem?` |
| P1 | `test/.../AppProfileRulesTest.kt`（新） | 边界测试（32/33 组、63/64 字符域、能力位、命名空间） |
| P2 | `ProfileTemplate.kt`（新） | 模板 JSON 编解码 + `toProfile()` 展开 |
| P2 | `test/.../ProfileTemplateTest.kt`（新） | 往返、未知枚举名忽略、缺字段取默认 |
| P2 | `ManagerRepository.kt`（改） | `appProfile`、`saveAppProfile`、模板 CRUD、sepolicy 读写 |
| P3 | `ui/AppProfileScreen.kt`（新） | 单应用页面（三模式 + 自定义表单） |
| P3 | `ui/ManagerScreen.kt`（改） | 超级用户行可点 → `onOpenProfile(entry)`；表头加"模板"入口 |
| P3 | `ManagerStrings.kt`（改） | 约 30 条新文案（中/英） |
| P3 | `app/src/main/kotlin/com/ghostlock/app/ui/ManagerActivity.kt`（改，宿主） | 路由状态（列表 / 应用配置 / 模板）带 `rememberSaveable` saver |
| P4 | `ui/TemplatesScreen.kt`（新） | 模板列表、JSON 原文编辑、新建/删除；套用动作在应用配置页 |
| P5 | `docs/development/manager-module.md` + `_ZH.md` | 新一节：屏幕/契约/限额 |
| P5 | `docs/analysis/device-gates/APP-03.md`（新） | 自定义 profile + 重启持久化的真机证据 |
| P5 | `TODO.md` | 关闭该项，记录后续 |

## 要写进代码的坑（内核行为，已读源码/实测）

1. `allow_su = false` 时内核 `memset` root 配置（`allowlist.c:179-181`）—— 授权关闭时 UI 不该展示/保存
   自定义字段，`normalize()` 要清零。
2. 空 `selinux_domain` 被 `-EINVAL` 拒（`allowlist.c:143-149`）—— 默认 `u:r:ksu:s0`，校验拒绝空串。
3. 组数 > 32 时 JNI **静默** `return false`（`jni.cc:305-308`）—— `normalize()` 截断，UI 显示 `n / 32`。
4. 能力只写 `effective`（`jni.cc:318`），内核再把 `effective` 复制给 `permitted`/`bset`
   （`app_profile.c:194-196`）—— UI 要说明，别假装三套可编辑。
5. `template_name` 内核只存不解析（唯一引用是 memset）—— 套用模板必须在 `setAppProfile` 前展开字段，
   否则模板只是标签。
6. profile 在 `su` 时读取，已运行进程凭据不变 —— 页面写明"下一次 su 生效"，不做好看的假"已应用"。
7. `curr_uid` 是内核索引键：同 uid（sharedUserId）的包共用一个 profile —— 页面显式展示 uid。
8. `forbid_system_uid()` 对 `uid < 2000`（1000 除外）不给 root —— 系统应用授权"看着配好但不生效"，
   页面要对这些 uid 提示。

## 兼容与回滚

- 纯增量：不动 wire/profile/Kotlin route 契约，不升格式版本号。删掉新屏幕（以及 `ManagerScreen` 两个
  回调）即回到现状；已写入的 profile 仍然有效，因为它就是 `.allowlist` 里的 `app_profile` 记录。
- vendored 二进制保持逐字节不变；模板/sepolicy 是 ksud 拥有的文本文件。

## 验证

- JVM：`./gradlew :manager:manager:testDebugUnitTest`（现有 3 项 + 新增 `AppProfileRulesTest`、
  `ProfileTemplateTest`）。
- 宿主：`./gradlew :app:assembleDebug`（零告警）、`:app:testDebugUnitTest`（基线 3 个既有失败）。
- 真机：给测试 app 设自定义配置（`uid=2000, gid=2000, groups=[1000,1015], caps=[CAP_NET_RAW],
  domain=u:r:shell:s0, namespace=GLOBAL`），在该 app 内 `su -c 'id; grep CapEff /proc/self/status'`
  比对；重启后再验一次（证明 `.allowlist` 持久化）；最后用模板写一次 sepolicy 并 `ksud profile get-sepolicy` 回读。
- 证据归档 `docs/analysis/device-gates/APP-03.md`。

## 显式未做

- 多用户（user 10）应用：列表只取当前用户的 `getInstalledApplications`，跨用户 profile 不在范围。
- 不做上游"模板市场"那套远程模板，只支持 `/data/adb/ksu/profile/templates/` 下的本地模板。
