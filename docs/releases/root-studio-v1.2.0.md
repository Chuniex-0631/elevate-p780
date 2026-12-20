# P780 Root Studio v1.2.0 · 显示与隐私

本版包含 1.1.1 安全维护、1.1.2 显示维护和 1.2.0 显示与隐私设置。核心仍是 App 内临时 Root 与 ROOT TERMINAL；不提供第三方 RootBroker/su 授权。

## 新功能

- **显示与隐私 · 本地诊断**入口：主题跟随系统/浅色/深色、输出字号 12–24sp、自动跟随输出开关。
- 设置改变先即时预览；「保存并返回」才写入独立的 `studio_display` 偏好；取消/返回放弃草稿。
- 设置保存前检查冲突，旋转时保留原始基线；未知结构版本只读回退，不覆盖原偏好。
- 本地诊断摘要仅显示版本代码、Android API 和当前已生效的显示设置；不读取终端历史、凭据、网络地址，也不提供复制/导出/上传。
- 首页与终端输出采用所选主题和字号；实时输出使用缓冲隔离与跨块 UTF-8 解码，关闭跟随后不自动滚动。

## 安全维护（1.1.1 / 1.1.2）

- 删除旧 RootBroker AIDL 与授权存储入口；Manifest 仅导出启动 Activity，其他组件全部 `exported=false`。
- `allowBackup=false`，终端内容不写入日志/备份，锁屏通知和截图限制收紧。
- 首页运行记录和通知不再展示连接端点；重启逻辑与超时/退出提示修正。

## 发布前 Android 11 修复

上游 1.2.0 源码在 P780 Android 11 实机首次启动时崩溃：

```text
NullPointerException
StudioDisplay.apply(StudioDisplay.java:43)
MainActivity.buildHome(MainActivity.java:58)
PhoneWindow.getInsetsController(...) on null DecorView
```

修复为 DecorView 安装后异步设置浅色系统栏图标并做空值/异常保护；状态栏/导航栏背景色仍立即应用。该修复已包含在正式 APK。

## P780 实机验收

- 1.1.0 同签名覆盖升级成功；启动不再崩溃。
- 设置页：浅色 + 19sp + 关闭自动跟随保存成功；重新进入仍为保存值，首页/设置/终端均应用主题与字号。
- 保存前诊断预览仍显示生效的默认值 `SYSTEM / 13sp / 开`，确认草稿不泄漏入摘要。
- 真实通知栏 RemoteInput 输入 6 位配对码完成 TLS1.3/SPAKE2 配对并自动发现连接；连接提示不含 IP/端口。
- 点击启动临时 Root 成功进入 Permissive，rootd 连接正常。
- Root 终端连接 `uid=0(root) · u:r:kernel:s0`；输入 `id` 输出：
  `uid=0(root) gid=0(root) groups=0(root) context=u:r:kernel:s0`。

## APK

- 文件：`P780-RootStudio-1.2.0.apk`
- 大小：2,368,249 字节
- SHA-256：`9c9c5924ca0895b7843ff76dc0cc19281cfb552e709162484e16c85598a9b313`
- versionName：1.2.0，versionCode：12
- 包名：`com.p780.wirelessprobe`，arm64-v8a，Android 11+（targetSdk 30）
- 签名证书 SHA-256：`66da54980698fb706dd5686081b31390d613cf2b0abeb34521b2a8bea6d8926b`（与 1.1.0 相同，本地开发签名）
- Manifest：仅 `MainActivity` 导出；设置页、Root Terminal、前台会话服务与接收器均不导出；`allowBackup=false`。

> 临时 Root 仅本次开机有效，重启恢复 Enforcing；不写分区。利用期间 SELinux 为 Permissive，完成操作请重启。
