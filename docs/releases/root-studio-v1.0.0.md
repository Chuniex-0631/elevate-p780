# P780 Root Studio v1.0.0

首个独立发布的 P780 临时 Root 工作台。

## 亮点

- **告别 Shizuku**：在 App 内完成无线调试配对、TLS/ADB shell、临时 Root 与授权管理。
- **通知栏直接输入配对码**：NSD 自动发现配对服务，通知回复 6 位码后自动完成 SPAKE2；连接端口同样自动发现。
- **单页三步流程**：准备 → 自动配对 → 启动临时 Root → 授权管理；带状态、进度、超时与恢复。
- **每安装独立 ADB 密钥**：RSA 2048 + 自签客户端证书，设备本地生成、私有保存。
- **App 内 RootBroker**：按 Binder UID、包名、签名 SHA-256 审批；默认拒绝、可随时撤销；前台服务保活。
- **克制通知**：阶段通知自动替换/清理；Root 激活后为可滑除通知，不再常驻。
- **自主图标与产品文案**：P780 Root Studio 品牌首屏。

## 下载

`P780-RootStudio-1.0.0.apk`

- 大小：2,360,057 字节
- SHA-256：`182392a4c516fbbd150137407e718385602e489caaca2a35eb813b864c589d4b`
- 版本：1.0.0（versionCode 10）
- 包名：`com.p780.wirelessprobe`
- ABI：arm64-v8a
- 最低 SDK：30
- 签名：P780 Root Studio local development key（自签，仅供研究/测试，不是商店签名）

## 兼容范围

Rakuten Hand 5G / TINNO P780，Android 11，fingerprint `Rakuten/P780/P780:11/RKQ1.210715.001/264:user/release-keys`，内核 `5.4.233-qgki-gea5245e94afe-dirty`。其他固件/机型未验证，请勿运行内核利用。

## 使用方法

1. 安装 APK；打开系统开发者选项中的无线调试并允许当前网络。
2. 打开 Root Studio →「开始自动配对」。
3. 系统设置 →「使用配对码配对设备」，保持弹窗打开。
4. 下拉通知栏 →「输入配对码」→ 输入 6 位码。
5. 回 Root Studio →「启动临时 Root 会话」。
6. 成功后点「验证 Root 权限（执行 id）」，或在「Root 授权管理」中审批第三方 App。
7. 结束后重启手机恢复 Enforcing。

## 安全声明

仅用于机主自有设备的安全研究。临时 Root 只存在于本次开机；不持久、不改 boot/分区、不解锁 Bootloader、不包含 KernelSU。利用期间 SELinux 为 Permissive，会降低整机隔离，研究完成请重启。

第三方致谢与许可：详见仓库 `root-studio/docs/THIRD_PARTY_NOTICES.md`。研究记录：`docs/root-studio/`。
