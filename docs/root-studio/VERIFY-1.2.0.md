# Root Studio 1.2.0 · P780 发布验收

2026-12-20，Rakuten Hand 5G / TINNO P780，Android 11 / API 30。

## Android 构建与签名

- 源提交 `61be823` + 发布修复（`StudioDisplay.apply` Android 11 WindowInsets 崩溃）。
- APK `P780-RootStudio-1.2.0.apk`，versionCode 12 / versionName 1.2.0，2,368,249 字节。
- SHA-256 `9c9c5924ca0895b7843ff76dc0cc19281cfb552e709162484e16c85598a9b313`。
- 签名证书 SHA-256 `66da54980698fb706dd5686081b31390d613cf2b0abeb34521b2a8bea6d8926b`，与 1.1.0 相同；在干净的 1.1.0 安装上 `adb install -r` 成功。
- 包内 `versionCode=12 versionName=1.2.0`；仅 MainActivity `exported=true`，设置页、RootTerminalActivity、RootBrokerService、两个 receiver 均 `exported=false`；`allowBackup=false`。

## 发现并修复的发布阻塞

上游 1.2.0 原始源码首次启动 Android 11 崩溃：

```text
android.app.PhoneWindow.getInsetsController(PhoneWindow.java:3882)
com.p780.wirelessprobe.StudioDisplay.apply(StudioDisplay.java:43)
com.p780.wirelessprobe.MainActivity.buildHome(MainActivity.java:58)
```

原因：`setContentView` 之前 DecorView 尚未创建时调用 `Window.getInsetsController()`。修复：状态栏/导航栏背景色保持立即设置；浅色系统栏图标改为 `DecorView.post` 后应用，并保留 controller 空值与异常保护。修复后重建的 APK 主界面、设置页和终端均可正常启动。

## 显示与隐私设置

- 设置页正常展示：主题跟随系统/浅色/深色、输出字号、显示预览、自动跟随输出、保存并返回、恢复默认值、取消修改、本地诊断。
- 草稿改为浅色、字号 19sp、关闭跟随后，点「预览诊断摘要」仍显示已生效默认值：版本代码 12、Android API 30、主题 SYSTEM、字号 13sp、跟随输出开，证明未保存草稿不进入摘要。
- 保存后重新进入设置显示：浅色选中、输出字号 19sp、自动跟随输出关闭；首页/设置/终端均使用浅色主题和所选字号。
- 截图存档：`rootstudio-1.2.0-light-settings.png`。

## 无线配对与临时 Root

- 1.1.1 将 PairReplyReceiver 改为非导出；测试不再使用旧广播注入，而是真实展开通知栏点击「输入配对码」，用 RemoteInput 输入系统 6 位码。
- logcat：TLS1.3 / EXPORT_OK / SPAKE2_OK / PAIR_OK / READY。
- 已连接文案为「无线调试已连接，可以启动临时 Root 会话」，不含 IP/端口；历史只写「无线调试已连接」。
- 点击启动临时 Root，约 2.4 秒进入 Permissive，rootd 正常连接。

## Root 终端

- 终端状态：`● 已连接 · uid=0(root) · u:r:kernel:s0 · PID 13211`。
- 在 19sp 浅色设置下输入 `id` 与运行，终端显示：

```text
root@p780 # id
uid=0(root) gid=0(root) groups=0(root) context=u:r:kernel:s0
```

## 其余离线检查

- `tools/verify_repository.py`：通过。
- Windows 完整 unittest 的断言主体可运行，但 17 项在 `TemporaryDirectory` 清理只读文件时因 Windows `WinError 5` 报错；这是临时目录权限环境问题，不将其当作测试通过。发布 CI 以 Linux runner 结果为准。
- 没有把未完成的网络异常终止、任务真正取消、配对身份验证/签名连续性审计项声称为已解决。退出终端不等同于撤销已运行任务；临时 Root 仍只通过重启确保清理。
