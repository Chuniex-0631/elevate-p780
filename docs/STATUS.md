# P780 Root Studio 维护状态

2026-12-20 核对 · Rakuten Hand 5G / TINNO P780 · Android 11（API 30）· arm64-v8a。其他机型及系统版本尚未验证。

| 范围 | 基准 | 说明 |
|---|---|---|
| 已发布产品 | [Root Studio 1.0.0](releases/root-studio-v1.0.0.md) | 标签 `root-studio-v1.0.0`，源码 a278364。[原版验收](root-studio/VERIFICATION.md)仅覆盖当时设备 |
| 待合并源码 | [bfbc936](https://github.com/Chuniex-0631/elevate-p780/commit/bfbc93699a6f9026a648c22b67c776c069cd2f09) | 授权身份、组件访问、配对码与维护检查已调整，未生成新 APK |
| 研究仓库 | v1.1.0 | 根目录 VERSION 保留给历史仓库标签校验 |
| Elevate | APK 1.0、源码 2.1 | [旧版应用](../app/README.md)独立归档，Standard 分支另行维护 |

## 更新前须知

现有安装包未包含维护分支的安全改动。新授权记录与旧记录隔离，升级后须重新审批。共享 UID、多签名或无法确认身份的应用会被拒绝。相同 UID、包名和证书的重装仍需验证。客户端等待超时不能证明底层任务已停止。

[维护报告](root-studio/MAINTENANCE-20261220.md) · [下一轮验收](NEXT_STEPS.md) · [历史档案](../archive/README.md)
