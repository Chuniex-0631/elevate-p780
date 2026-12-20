# Changelog

## 1.2.3 — 2026-12-21 · 终端界面（正式发布）

- 移除七个预设命令及常驻工具栏，保留单行状态、等宽输出和底部输入。
- 会话操作移入右上角菜单，清屏后不再重绘标题，复制反馈不再覆盖连接状态。
- Android 构建、同签名覆盖升级与 P780 Android 11 实机验收通过；versionCode 15。
- [终端界面与验收记录](../docs/root-studio/TERMINAL-UI-1.2.3.md) · [正式发布说明](../docs/releases/root-studio-v1.2.3.md)

## 1.2.2 — 2026-12-21 · 终端布局（正式发布）

- 输入行固定在窗口底部，工具栏在小窗口合并为可滑动的一行，状态可点开查看。
- 限制上部区域高度，给输出留出空间，减少横屏输入法全屏编辑造成的遮挡。
- Android 构建、同签名覆盖升级与 P780 软键盘/横屏实机验收通过；versionCode 14。
- [终端布局与软键盘回归](../docs/root-studio/TERMINAL-LAYOUT-1.2.2.md) · [正式发布说明](../docs/releases/root-studio-v1.2.2.md)

## 1.2.1 — 2026-12-21 · 界面评审（正式发布）

- 收拢重复入口，运行记录默认折叠。设置页增加固定保存栏和未保存修改确认。
- 终端区分返回/请求退出，清屏与退出增加确认，复制/退出提示安全边界。
- Android 构建、同签名覆盖升级与 P780 Android 11 实机验收通过；versionCode 13。
- [界面评审与实机验收](../docs/root-studio/UI-1.2.1.md) · [正式发布说明](../docs/releases/root-studio-v1.2.1.md)

## 1.2.0 — 2026-12-20 · 显示与隐私（正式发布）

- 新增显示设置、主题与字号预览、恢复默认值确认和自动跟随开关。
- 增加本地诊断摘要，使用已保存的显示偏好，不提供自动上传或复制。
- 设置保存前检查冲突，旋转时保留原始基线。诊断摘要读取当前生效值，连接提示不再展示端点。
- [回归与收尾记录](../docs/root-studio/REGRESSION-1.2.0.md)
- [实现说明与验收清单](../docs/root-studio/PLAN-1.2.0.md)。
- 修复 Android 11 P780 首次启动时 StudioDisplay.apply() 在 DecorView 尚未创建时调用 getInsetsController() 的 NullPointerException；浅色系统栏图标改为异步应用。
- Android 构建、同签名升级与 P780 实机验收通过；[正式发布说明](../docs/releases/root-studio-v1.2.0.md) · [验收记录](../docs/root-studio/VERIFY-1.2.0.md)。

### 1.1.2 显示维护（包含于 1.2.0）

- 首页改为按状态刷新，修正重启后凭据清理位置，适配窄屏及大字体。

- 修正跨块文本解码，合并显示刷新，隔离清屏前的待处理输出。
- [测试范围与待验收项目](../docs/root-studio/MAINTENANCE-1.1.2.md)。

### 1.1.1 安全维护（包含于 1.2.0）

- 限制内部组件访问，停用应用备份，移除第三方授权接口及测试入口。
- 清理敏感日志，限制锁屏通知和终端截图，复制前提示风险。
- 移除页面高频开机标识读取，修正超时和退出提示。
- [验证范围与限制](../docs/root-studio/MAINTENANCE-1.1.1.md)。

## 1.1.0 — 2026-12-20

- Product direction changed to an in-app root workbench instead of a third-party root manager.
- Added `RootTerminalActivity`: authenticated, full-duplex interactive root shell with live output.
- Added command input, run-on-IME, clear, copy output, reconnect, exit and root diagnostic quick buttons.
- Home primary action now opens Root Terminal; notification text updated.
- Removed RootGrantsActivity, SuCompatServer, su assets and automatic `/system/xbin/su` deployment.
- RootBrokerService is internal-only foreground notification support (`onBind()` returns null, manifest exported=false, no intent filter).
- Version 1.1.0 (versionCode 11); rebuilt signed APK.

## 1.0.0 — 2026-12-20

- First independent Root Studio release for P780; removes Shizuku runtime dependency.
- Automatic NSD pairing service discovery with notification inline pairing-code reply.
- Automatic ADB connect-port discovery.
- Own TLS 1.3 / STLS / CNXN / shell client and bundled P780 exploit/rootd staging.
- Per-install local RSA ADB key and self-signed client certificate.
- In-app RootBroker authorization by Binder UID/package/signature, foreground keepalive, revoke.
- Single-page onboarding, status timeline, quick root validation, stale-session and duplicate-trigger guards.
- Notification lifecycle cleanup; active-session notification is dismissible instead of ongoing.
- Custom launcher icon and rebuilt release APK.
