# P780 Root Studio <sub>by Chuniex-0631</sub>

> 1.2.1 界面评审分支 · [交互变更与待验收项](docs/root-studio/UI-1.2.1.md) · [设置页原型](docs/root-studio/settings-1.2.1.html)。正式版本仍为 1.2.0。

[当前状态](docs/STATUS.md) · [产品文档](docs/root-studio/README.md) · [维护计划](docs/NEXT_STEPS.md) · [变更记录](root-studio/CHANGELOG.md) · [历史归档](archive/README.md)

![P780 Root Studio](root-studio/docs/rootstudio-banner.png)

**Rakuten Hand 5G（TINNO P780）的独立临时 Root 工作台。**
不再依赖 Shizuku 或 KernelSU——从无线调试配对到临时 Root，再到 **App 内 ROOT TERMINAL**，全程在一个 App 内完成。

[![Release](https://img.shields.io/badge/release-v1.2.0-4cc9f0?style=for-the-badge)](https://github.com/Chuniex-0631/elevate-p780/releases/tag/root-studio-v1.2.0)
[![Platform](https://img.shields.io/badge/platform-P780%20%C2%B7%20Android%2011%20%C2%B7%20arm64-4ade80?style=for-the-badge)](#兼容范围)
![No Shizuku](https://img.shields.io/badge/No%20Shizuku-独立配对-fb923c?style=for-the-badge)
[![License](https://img.shields.io/badge/license-MIT-94a3b8?style=for-the-badge)](LICENSE)

## 版本与下载

[1.2.0 发布说明](docs/releases/root-studio-v1.2.0.md) · [回归报告](docs/root-studio/REGRESSION-1.2.0.md) · [实机验收](docs/root-studio/VERIFY-1.2.0.md)。显示设置、本地诊断预览已包含在此发布包。

> **当前发布版为 1.2.0。** 产品重心改为 App 自己的临时 Root 与内置 Root 终端；第三方授权管理器、RootBroker 对外接口和 su 兼容层均已取消。

**[⬇ 下载 P780 Root Studio 1.2.0 APK](release/root-studio/P780-RootStudio-1.2.0.apk)**

```text
P780-RootStudio-1.2.0.apk
2,368,249 bytes
SHA-256  9c9c5924ca0895b7843ff76dc0cc19281cfb552e709162484e16c85598a9b313
versionName 1.2.0 (versionCode 12)  ·  package com.p780.wirelessprobe  ·  arm64-v8a  ·  Android 11+
签名  P780 Root Studio local development key（本地自签，非商店发布签名）
```

> **仅用于机主自有、兼容的 P780。** 临时 Root 仅存在于当前开机，重启即恢复
> `Enforcing`。不会解锁 Bootloader、不会写分区、不提供持久 Root 或 KernelSU。

> v1.2.0 继续以 **ROOT TERMINAL** 为核心，并新增显示设置、浅色/深色主题、12–24sp 输出字号、自动跟随和本地诊断预览。旧版授权管理截图仅作为历史资料保留。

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
rootd ↔ App 内 Root 终端（实时 stdin/stdout、快捷诊断命令）
```

### 核心特性

| | |
|---|---|
| 🧩 **彻底摆脱 Shizuku 依赖** | App 自己发现、配对、连接 ADB，不安装也不绑定外部管理器。 |
| 🔔 **通知栏直接输入配对码** | 打开系统「使用配对码配对设备」后，从通知栏直接回复 6 位码；后台完成 SPAKE2 配对。 |
| 🔎 **全自动端口发现** | 不填 IP、不填端口；配对后自动发现无线调试连接端口。 |
| 🛡️ **每安装独立 ADB 密钥** | 设备本地生成 RSA 2048 密钥与自签 TLS 客户端证书；仓库/APK 不包含静态测试密钥。 |
| 🧭 **单页三步流程** | 「已连接 → 启动临时 Root → 已激活 → Root 终端」；状态卡实时展示 rootd PID、Seccomp、SELinux。 |
| 🧪 **App 内 Root 终端** | 激活后直接打开交互式 root shell，支持实时输出、复制、清屏、重连与常用诊断命令；不向第三方 App 暴露 rootd 凭据。 |
| 🔄 **可靠恢复与防误触** | 重启自动重置旧状态；启动期间防重复触发；超时给出错误；Root 激活后通知可关闭且可点击回到 Root 终端。 |
| 🔬 **完整研究记录** | 保留从临时受限 UID0 到自编译内核探针、再到独立无线 ADB 的移植与实机证据。 |

## 安装与使用

1. 从 [Releases](https://github.com/Chuniex-0631/elevate-p780/releases) 下载并安装 APK。
2. 在系统「开发者选项」打开 **无线调试**，允许当前 Wi‑Fi 网络。
3. 打开 **P780 Root Studio**，点 **「开始自动配对」**。
4. 在系统设置点 **「使用配对码配对设备」**，保持弹窗打开。
5. 下拉通知栏，点 **「输入配对码」**，输入系统显示的 6 位数字。
6. 配对成功后回到同一页面，点 **「启动临时 Root 会话」**。
7. 激活后点 **「打开 Root 终端」**，或先点「验证 Root 身份」。
8. 研究完成后重启手机即恢复 `Enforcing`，无需手工清理。

> Android 系统限制：每次重启后需重新打开无线调试；这是系统设计。

## 第三方授权（v1.1.0 已取消）

Root Studio 不再提供 RootBroker AIDL 授权管理器、RootGrantsActivity、标准 su/libsu 兼容或 KernelSU 产品路线。Root 仅由本 App 自带终端使用，rootd token 不离开 App 私有存储。相关旧实验仅保留在 Git 历史和研究记录中。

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

## 升级维护

[产品源码](root-studio/) · [验收记录](docs/root-studio/VERIFICATION.md) · [提交检查](CONTRIBUTING.md) · [发布约定](docs/RELEASING.md)

### 安全与边界

- **不持久**：临时 Root 只影响当前开机；rootd/daemon/SELinux 修改重启消失。
- **全机隔离降低**：利用成功会短暂将 SELinux 设为 Permissive；研究结束请重启。
- **不写 boot/system/GPT**：Root Studio 不修改分区，不解锁 Bootloader，不声称绕过 verified boot。
- **本地研究签名**：release APK 是本地开发证书签名，不是商店或生产发布签名。
- **第三方兼容库**：配对原语使用 Apache-2.0 Shizuku v13.6.0 的 arm64 `libadb.so` 兼容组件；正式商业发行前应从审查过的源码重建并复核许可。详见 [THIRD_PARTY_NOTICES](root-studio/docs/THIRD_PARTY_NOTICES.md)。

## 历史资料

[研究与证据归档](archive/README.md)收录旧版 Elevate、设备研究、KernelSU/su 实验记录和历史计划。根目录 `VERSION` 是旧仓库自身的版本标记，与 Root Studio 1.2.0 的应用版本无关。

## 许可证

本仓库原创内容采用 [MIT License](LICENSE)。第三方组件的版权与许可见 [THIRD_PARTY_NOTICES](root-studio/docs/THIRD_PARTY_NOTICES.md)。
