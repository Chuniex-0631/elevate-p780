# P780 Root Studio

当前正式版本为 **1.2.3 终端界面**，详见 [1.2.3 发布说明](../docs/releases/root-studio-v1.2.3.md) 与 [终端界面与验收记录](../docs/root-studio/TERMINAL-UI-1.2.3.md)。

![P780 Root Studio](docs/rootstudio-banner.png)

Rakuten Hand 5G / TINNO P780 的独立临时 Root 工作台。Root Studio 负责自己的无线调试配对、临时 Root 获取和 **App 内 root 终端**；不再提供第三方 App 授权管理器、RootBroker SDK 或 su 兼容层。

> 仅用于机主自有、兼容 P780。Root 只存在于当前开机，重启恢复 Enforcing；不解锁 Bootloader、不写分区。

## 产品方向

Root Studio 聚焦于「取得临时 Root，然后在 App 内安全地使用它」：

- 自动 NSD 配对，通知栏输入 6 位配对码；
- 自动发现无线 ADB 连接端口并启动临时 Root；
- Root 激活后主按钮进入 **ROOT TERMINAL**；
- 交互式 root shell：连续输入命令、保留 `cd` 等 shell 状态；
- 实时 stdout/stderr 输出、复制输出、清屏、重连、退出；
- rootd token 只留在 Root Studio 私有存储，终端不向任何第三方 App 暴露凭据。

已移除：RootGrantsActivity、第三方 RootBroker 导出绑定、SuCompatServer、临时 `/system/xbin/su` 部署及 su/KernelSU 产品路线。旧实验源码只存在于 Git 历史。

## 终端界面（1.2.3 正式发布）

- 已移除全部预设命令按钮。点顶部状态可查看全文和权限提示。
- 右上角 ⋮ 提供复制全部输出、清屏、重连和请求退出。底部 ↵ 对应原运行按钮。
- 输入与输出使用相同等宽字号。详见[终端界面与验收记录](../docs/root-studio/TERMINAL-UI-1.2.3.md) · [1.2.3 发布说明](../docs/releases/root-studio-v1.2.3.md)。

## 终端布局与软键盘避让（1.2.2）

- 输入行固定在键盘上方，输出区保留高度。
- 小窗口快捷键与工具栏合并为可横滑一行，上部区域可纵向滚动。
- 单行状态可点看全文；仅开启跟随且原在底部时随窗口缩放跟随末行。
- Android 11 P780 已实测竖屏软键盘显示/收起、横屏单行工具栏与 uid0 终端输入。

## 界面评审（1.2.1）

- 首页只保留一个设置入口；系统开发者选项与 App 设置分开。
- 移除重复终端按钮/额外验证入口；运行记录默认折叠并可恢复展开状态。
- 设置页固定顶栏，无修改禁用保存；返回/系统返回共用未保存确认。
- 恢复默认只改草稿，顶部保存后生效；恢复默认与清屏/请求退出均需确认。
- Android 11 P780 真机覆盖升级、真实通知栏配对、临时 Root 与终端 uid0 已验证；详见发布说明。

## 显示与隐私（1.2.0 起）

![Root Studio 1.2.0 显示设置](docs/screenshot-1.2.0-settings.png)

- 首页新增「显示与隐私 · 本地诊断」入口。
- 主题跟随系统/浅色/深色；输出字号 12–24sp；自动跟随输出可关闭。
- 草稿先预览，保存后应用；取消/返回放弃，保存前有冲突检查。
- 本地诊断摘要只显示版本/API/已保存显示偏好，不读取终端内容。
- 连接状态与历史不再展示 IP/端口，Manifest 仅导出 MainActivity，allowBackup=false。

## 实机验收

- Root Studio 自动无线配对并启动临时 Root；
- rootd PID、Seccomp 0、SELinux permissive 状态显示；
- App 终端连接显示 `uid=0(root) · u:r:kernel:s0`；
- 在终端内执行 `id` 输出 `uid=0(root) gid=0(root) groups=0(root) context=u:r:kernel:s0`；
- 快捷诊断命令可运行并实时回显；
- 重启恢复 Enforcing，临时 Root 失效。

## 构建

需要 Windows PowerShell、JDK 17、Android SDK Platform 35/build-tools 35、NDK r26d。

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 `
  -AndroidHome C:\Android\sdk -NdkHome C:\Android\ndk\android-ndk-r26d
```

第一次构建在 `keys/` 生成本地开发签名密钥，不入库。

## 目录

| 路径 | 说明 |
|---|---|
| `java/` | 单页引导、RootTerminalActivity、rootd 会话客户端 |
| `assets/` | GhostLock54 P780 与 rootd |
| `native/` | GhostLock54/rootd 源码与 JNI bridge |
| `libs/` | BouncyCastle、HiddenApiBypass、ADB SPAKE2 兼容库 |
| `docs/` | 图标、截图、第三方声明 |

## 边界

- 临时 Root 不持久；每次开机需重新无线调试。
- 利用期间 SELinux 为 Permissive，会降低整机隔离，完成操作请重启。
- 不声称支持标准 su、libsu、KernelSU Manager 或第三方 root App。
- APK 使用本地开发签名，正式商业分发前请重新签名并复核第三方许可（见 `docs/THIRD_PARTY_NOTICES.md`）。
