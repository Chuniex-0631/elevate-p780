# P780 独立版（移除外部 Shizuku）技术审查

## 当前状态

本轮仅完成源码/依赖审查，**没有交付已可用的无 Shizuku APK**。当前设备上可用的
最新版本仍是 v0.2.0（外部 Shizuku + App 内 RootBroker）。

## 已核查的上游参考

- `upstream/Shizuku` 固定到提交 `b844bc491f1790c72328e1a8e5b2349f8978f0ea`。
- 参考源码摘录：`audit/wireless/shizuku-ref/`，原样保存上游 LICENSE。
- 官方 Shizuku 13.6.0 APK 的 arm64 原生库中有：
  `libadb.so` 90,792 字节，另有 rish/libshizuku。它们只是研究参考；新 App 应
  从源码构建与审计，不应把第三方 APK 的黑盒库当作自己的“商业产品组件”。

## 自包含无线调试需要实现的组件

1. **Entry / Onboarding**：检测 API≥30、开发者选项与无线调试是否开启；引导用户
   打开配对码弹窗并输入 6 位码。配对端口与连接端口不同，不能把两者混淆。
2. **发现**：`NsdManager` 发现 `_adb-tls-pairing._tcp` 与 `_adb-tls-connect._tcp`；
   需要处理 Android 11 上 pairing 服务只在配对码弹窗显示期间存在。
3. **本地 ADB key/cert**：生成 RSA 2048 ADB 密钥，生成 ADB 需要的自定义 X.509
   certificate；保存私钥并用本机密钥包装。Shizuku 的 `AdbKey.kt` 使用
   BouncyCastle + Android Keystore。
4. **配对认证**：SPAKE2 over TLS 的 ADB pairing 协议，发送配对码派生密钥、
   peer info、加密交换证书。Shizuku 的 `AdbPairingClient.kt` 调用其原生
   `libadb` 的 JNI（BoringSSL）。这是从零实现的最难部分；用 Kotlin 参考时还需
   处理 Conscrypt/BouncyCastle/native CMake 构建链。
5. **ADB 连接**：CNXN/AUTH/STLS 握手，RSA 签名认证；ADB 消息
   OPEN/WRTE/OKAY/CLSE 流；使用 TLS 的无线端口。Shizuku `AdbClient.kt` /
   `AdbMessage.kt` 是完整协议参考。
6. **启动 uid2000 载体**：配对成功并不能让 App 自己变成 shell。通过已认证的
   ADB shell 流运行自己的载体（例如把当前 Shizuku UserService 的 root 触发部分
   改成原生 uid2000 TCP/抽象 socket 服务，或由本 App 的 shell 命令直接运行
   GhostLock54）。不依赖 Shizuku 的 binder、APP、进程或管理器。
7. **RootBroker**：v0.2.0 的 App 内授权层可以保留；只需把 RootSession 的
   uid2000 触发通道从 Shizuku binder 替换成自包含的无线 ADB 通道。

## 不能一步跳过的验收点

1. 新 App 在 Shizuku 已卸载/强制停止的环境下，用户输入配对码后能产生新 ADB
   连接并读到自身 shell 身份 `uid=2000 shell seccomp0`；
2. 通过该通道成功运行 GhostLock54，获得 rootd；不依赖外部 Shizuku 进程；
3. 原有 RootBroker：未授权拒绝 → App 内人工允许 → root 执行 → 撤销 → 拒绝；
4. 重启后 Enforcing 恢复，App 能重新走独立配对/引导流程；
5. UI/文案重构为成熟产品，但不把不具备的“开机自动 root”“持久 root”“KSU”
   写成已完成卖点。

## 产品化范围

- 产品名与图标（避免冒充 Shizuku/KernelSU）、首页连接状态、三步引导
  （打开无线调试→输入配对码→启动会话）、权限解释、隐私说明、错误恢复建议；
- 统一术语：环境连接 / Root 会话 / 已授权应用 / 安全与恢复；
- 授权管理器保留按 UID+包名+签名审批、撤销与审计；
- 研究版必须保留清晰免责声明：仅限机主自有兼容设备，临时 root 重启消失，
  无 Bootloader 解锁、无持久化、无完整 KSU 生态。

## 决策

这条路线可行但属于独立重写，不应以简单改 UI 掩盖依赖。下一步若继续，应先实现
真实无线 ADB 配对/连接的最小原生+Java 通道并实机验证，然后才能移除
`moe.shizuku.*` 权限、API JAR、provider、UserService 和外部 APK。
