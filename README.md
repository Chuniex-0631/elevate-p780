# P780 Root Studio <sub>by Chuniex-0631</sub>

![P780 Root Studio](root-studio/docs/rootstudio-banner.png)

**Rakuten Hand 5G（TINNO P780）的独立临时 Root 工作台。**
不再依赖 Shizuku，也无需 KernelSU Manager——从无线调试配对到临时 Root、再到第三方 App 授权，全程在一个 App 内完成。

[![Release](https://img.shields.io/badge/release-v1.0.0-4cc9f0?style=for-the-badge)](https://github.com/Chuniex-0631/elevate-p780/releases)
[![Platform](https://img.shields.io/badge/platform-P780%20%C2%B7%20Android%2011%20%C2%B7%20arm64-4ade80?style=for-the-badge)](#兼容范围)
![No Shizuku](https://img.shields.io/badge/No%20Shizuku-独立配对-fb923c?style=for-the-badge)
[![License](https://img.shields.io/badge/license-MIT-94a3b8?style=for-the-badge)](LICENSE)

## 下载

**[⬇ 下载 P780 Root Studio 1.0.0 APK](release/root-studio/P780-RootStudio-1.0.0.apk)**

```text
P780-RootStudio-1.0.0.apk
2,360,057 bytes
SHA-256  182392a4c516fbbd150137407e718385602e489caaca2a35eb813b864c589d4b
versionName 1.0.0  ·  package com.p780.wirelessprobe  ·  arm64-v8a  ·  Android 11+
签名  P780 Root Studio local development key（本地自签，非商店发布签名）
```

> **仅用于机主自有、兼容的 P780。** 临时 Root 仅存在于当前开机，重启即恢复
> `Enforcing`。不会解锁 Bootloader、不会写分区、不提供持久 Root 或 KernelSU。

![Root Studio 激活状态](root-studio/docs/screenshot-active.png)

## 为什么是 Root Studio

传统临时 Root 工具通常要求额外的 Shizuku、ADB 客户端或多步命令。Root Studio 自己处理整个链路：

```text
无线调试「使用配对码配对设备」
        │  NSD 自动发现 _adb-tls-pairing._tcp.
        ▼
高优先级通知「输入配对码」 ← 用户输入 6 位码
        │  TLS 1.3 + Conscrypt exporter + SPAKE2 + 加密 PeerInfo
        ▼
自动发现 _adb-tls-connect._tcp.
        │  自实现 ADB：STLS → CNXN → shell 流
        ▼
uid=2000(shell)  /  u:r:shell:s0
        │  App 自带 GhostLock54 / rootd；经自己的 shell 暂存并启动
        ▼
临时 Root：uid=0、CapEff=0000003fffffffff、u:r:kernel:s0
        │
        ▼
RootBroker（AIDL）→ 第三方 App 按 UID + 签名申请授权 → rootd 代执行
```

### 核心特性

| | |
|---|---|
| 🧩 **彻底摆脱 Shizuku 依赖** | App 自己发现、配对、连接 ADB，不安装也不绑定外部管理器。 |
| 🔔 **通知栏直接输入配对码** | 打开系统「使用配对码配对设备」后，从通知栏直接回复 6 位码；后台完成 SPAKE2 配对。 |
| 🔎 **全自动端口发现** | 不填 IP、不填端口；配对后自动发现无线调试连接端口。 |
| 🛡️ **每安装独立 ADB 密钥** | 设备本地生成 RSA 2048 密钥与自签 TLS 客户端证书；仓库/APK 不包含静态测试密钥。 |
| 🧭 **单页三步流程** | 「已连接 → 启动临时 Root → 已激活 → 授权管理」；状态卡实时展示 rootd PID、Seccomp、SELinux。 |
| 👥 **自带 Root 授权管理器** | 第三方 App 通过 AIDL 请求；按 Binder UID、包名、签名 SHA-256 人工审批，默认拒绝，可即时撤销。 |
| 🔄 **可靠恢复与防误触** | 重启自动重置旧状态；启动期间防重复触发；超时给出错误；Root 激活后通知可关闭且可点击回到授权管理。 |
| 🔬 **完整研究记录** | 保留从临时受限 UID0 到自编译内核探针、再到独立无线 ADB 的移植与实机证据。 |

## 安装与使用

1. 从 [Releases](https://github.com/Chuniex-0631/elevate-p780/releases) 下载并安装 APK。
2. 在系统「开发者选项」打开 **无线调试**，允许当前 Wi‑Fi 网络。
3. 打开 **P780 Root Studio**，点 **「开始自动配对」**。
4. 在系统设置点 **「使用配对码配对设备」**，保持弹窗打开。
5. 下拉通知栏，点 **「输入配对码」**，输入系统显示的 6 位数字。
6. 配对成功后回到同一页面，点 **「启动临时 Root 会话」**。
7. 激活后可点 **「验证 Root 权限（执行 id）」**，或进入 **「Root 授权管理」**。
8. 研究完成后重启手机即恢复 `Enforcing`，无需手工清理。

> Android 系统限制：每次重启后需重新打开无线调试；旧版本未开启无线调试时无法自动配对，这是系统设计。

## RootBroker：给第三方 App 的授权接口

Root Studio 自带不依赖 KernelSU 的授权层。第三方 App 绑定：

```text
action  com.p780.wirelessprobe.action.ROOT_BROKER
service com.p780.wirelessprobe/.RootBrokerService
AIDL    com.p780.wirelessprobe.IRootBroker
        Bundle query(); Bundle request(); Bundle execute(String command, int timeoutMs);
```

服务在同步 AIDL 事务里读取 `Binder.getCallingUid()`，核对已审批的包名与签名。调用者不会拿到 rootd token 或 root 凭据；仅获准由 rootd 代执行命令。返回 `state`（`0` 未知、`1` 待审、`2` 已允许、`3` 已拒绝）、`ok`、`exit`、`output`。

已实机验证：未授权 `PERMISSION_DENIED` → 申请进入待审批 → App 内人工允许 → rootd 返回 `uid=0 ... context=u:r:kernel:s0` → 撤销后再次拒绝。

## 兼容范围

| 项目 | 值 |
|---|---|
| 设备 | Rakuten Hand 5G / TINNO P780 |
| Build fingerprint | `Rakuten/P780/P780:11/RKQ1.210715.001/264:user/release-keys` |
| 内核 | `5.4.233-qgki-gea5245e94afe-dirty` (Clang 11.0.2 / LLD 11.0.2) |
| ABI | arm64-v8a (arm64 only) |
| 系统 | Android 11 / API 30 |
| 测试设备 | P780, serial b940328a，研究用本地签名 |

其他固件/机型不保证可用；请勿在非兼容设备运行内核利用。

## 研究档案

本仓库同时公开了这次工作的研究链路：

- [Root Studio 无线架构与自实现 ADB](docs/root-studio/WIRELESS_ARCHITECTURE.md)
- [P780 LKM / KernelSU 移植研究、失败记录与实机证据](docs/root-studio/LKM_RESEARCH.md)
- [实机验收摘要](docs/root-studio/VERIFICATION.md)
- [Root Studio 源码、构建脚本与第三方声明](root-studio/)
- [发布说明 v1.0.0](docs/releases/root-studio-v1.0.0.md)
- 既有 P780 设备研究、Elevate 台账、探针与历史发布继续保留在本仓库 `docs/`、`evidence/`、`tools/`、`app/`、`release/`。

### 安全与边界

- **不持久**：临时 Root 只影响当前开机；rootd/daemon/SELinux 修改重启消失。
- **全机隔离降低**：利用成功会短暂将 SELinux 设为 Permissive；研究结束请重启。
- **不写 boot/system/GPT**：Root Studio 不修改分区，不解锁 Bootloader，不声称绕过 verified boot。
- **本地研究签名**：release APK 是本地开发证书签名，不是商店或生产发布签名。
- **第三方兼容库**：配对原语使用 Apache-2.0 Shizuku v13.6.0 的 arm64 `libadb.so` 兼容组件；正式商业发行前应从审查过的源码重建并复核许可。详见 [THIRD_PARTY_NOTICES](root-studio/docs/THIRD_PARTY_NOTICES.md)。

## 既有研究：Elevate

本仓库原有 Elevate Android 应用（设备助手、应用管理与历史研究资料）保留不变。  
查看 [Elevate 说明](app/elevate/README.md) · [研究状态](docs/STATUS.md) · [目录结构](docs/ARCHITECTURE.md) · [历史版本发布](docs/releases/v1.1.0.md)。

## 许可证

本仓库原创内容采用 [MIT License](LICENSE)。第三方组件的版权与许可见 [THIRD_PARTY_NOTICES](root-studio/docs/THIRD_PARTY_NOTICES.md)。
