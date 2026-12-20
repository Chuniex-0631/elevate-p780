# P780 Root Studio

[维护状态](../docs/STATUS.md) · [验收清单](../docs/NEXT_STEPS.md) · [产品日志](CHANGELOG.md)

以下说明对应 1.0.0。维护分支中的授权与组件访问变化见[维护报告](../docs/root-studio/MAINTENANCE-20261220.md)。

![P780 Root Studio](docs/rootstudio-banner.png)

**Rakuten Hand 5G / TINNO P780 的独立临时 Root 工作台。**
不再依赖 Shizuku：App 自己完成无线调试配对、TLS ADB shell、临时 Root 引导与第三方授权管理。

> 仅用于机主自有、兼容的 P780 设备。Root 只存在于当前开机，重启恢复 Enforcing；不解锁 Bootloader、不写分区、不提供 KernelSU。

## 特性

- **无 Shizuku / KernelSU 运行时依赖**：不安装、不绑定外部管理器。
- **自动发现**：`NsdManager` 发现 `_adb-tls-pairing._tcp.`，无需填写 IP、端口。
- **通知栏直接输入配对码**：系统「使用配对码配对设备」弹窗保持前台，下拉通知输入 6 位码。
- **自动发现连接端口**：配对后自动等待 `_adb-tls-connect._tcp.`，不需要回来查端口。
- **单页完整流程**：打开无线调试 → 开始自动配对 → 启动临时 Root → 授权管理。
- **自实现 ADB**：TLS 1.3、STLS、CNXN、AUTH、OPEN/WRTE/OKAY/CLSE shell 流。
- **每安装独立 ADB 密钥**：设备本地生成 RSA 2048 + 自签客户端证书，不打包静态密钥。
- **内嵌载荷**：APK 自带 P780 GhostLock54、rootd，经自己的 uid2000 ADB shell 暂存并触发。
- **App 内 RootBroker**：导出的 AIDL 服务按 Binder UID、包名、签名 SHA-256 人工审批；默认拒绝，可撤销。
- **克制的通知生命周期**：配对提示随阶段替换；回到 App 后流程通知自动收起；Root 会话完成后为单条可关闭通知。
- **失效恢复**：检测重启后的旧状态并重置；防重复启动；启动超时提示。

![Root Studio 激活界面](docs/screenshot-active.png)

## 使用

1. 安装 [Release APK](../release/root-studio/P780-RootStudio-1.0.0.apk)。
2. 在系统开发者选项打开「无线调试」并允许当前 Wi‑Fi 网络。
3. 打开发 Root Studio，点「开始自动配对」。
4. 在系统设置点「使用配对码配对设备」，保持弹窗打开。
5. 下拉通知栏 →「输入配对码」→ 输入系统显示 6 位数字。
6. 配对成功后回到 Root Studio，点「启动临时 Root 会话」。
7. 激活后可点「验证 Root 权限（执行 id）」；点「打开 Root 授权管理」管理第三方调用者。
8. 结束研究后重启手机，恢复 Enforcing。

## RootBroker SDK 接口

导出的 action：`com.p780.wirelessprobe.action.ROOT_BROKER`  
服务组件：`com.p780.wirelessprobe/.RootBrokerService`  
AIDL：`IRootBroker`，方法 `query()`、`request()`、`execute(String command, int timeoutMs)`。

调用者只能让 rootd 代执行命令，拿不到 token 或 root 凭据。授权按 UID + 签名记录；
未授权调用返回 `PERMISSION_DENIED`（exit `-13`）；Root 会话不存在时返回 `ROOT_UNAVAILABLE`。
这不提供标准 `su`、不会修改第三方 App 进程的 uid。

## 目录

| 路径 | 说明 |
|---|---|
| `java/` | App UI、状态机、无线 ADB、RootBroker、凭据生成源码 |
| `native/p780_export.c` | JNI exporter 桥：等待实测的兼容方案之一 |
| `native/ghostlock54-p780-src/` | P780 GhostLock54 用户态源码 |
| `native/p780_rootd.c` | rootd 源码 |
| `assets/` | 打包进 APK 的预编译 exploit/rootd（SHA-256 校验） |
| `libs/` | 固定版本 BouncyCastle、HiddenApiBypass 与 arm64 ADB SPAKE2 兼容库 |
| `docs/` | 图标、截图、第三方声明 |
| `../docs/root-studio/` | 研究记录与实机验收摘要 |

## 构建

需要 Windows PowerShell、JDK 17、Android SDK Platform 35/build-tools 35、NDK r26d。

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 `
  -AndroidHome C:\Android\sdk -NdkHome C:\Android\ndk\android-ndk-r26d
```

脚本编译 AIDL/Java、JNI bridge、打包图标、资源与 `libadb.so`，并生成 `dist/P780-RootStudio-1.0.0.apk`。首次构建会在 `keys/` 生成本地开发签名密钥；该目录不入库。正式发布 APK 的签名指纹见 Release 说明。

## 安全与边界

- 仅针对 `Rakuten/P780/P780:11/RKQ1.210715.001/264`、内核 `5.4.233-qgki-gea5245e94afe-dirty` 的已验证范围。
- 利用成功需要短暂关闭 SELinux enforcing；期间整机隔离降低，请用后重启。
- 不要把 `libs/libadb.so` 当作自研源码：它是参考 Apache-2.0 Shizuku 官方 13.6.0 APK 的 arm64 兼容组件；发布工程仍应保留许可证并尽可能从源码重建。
- 这项研究与发布 APK 使用本地开发证书，不是应用商店发布签名。商业分发前应重新签名并评估合规。

## 许可证

本仓库内容继承根目录 [MIT License](../LICENSE)；第三方组件见 [THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md)。
