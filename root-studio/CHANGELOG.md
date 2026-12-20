# Changelog

## 未发布

- 授权改用新的记录空间，升级后须重新审批。限制内部组件访问，停止保存配对码，修复服务引用清理。
- 设备验证与超时处理仍有待办，见[维护报告](../docs/root-studio/MAINTENANCE-20261220.md)。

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
