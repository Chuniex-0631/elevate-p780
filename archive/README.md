# 旧研究成果归档

**归档日期 2026-12-20。** [返回 P780 Root Studio](../docs/STATUS.md)。历史结论以各自记录日期为准，旧计划不再作为开发任务。

| 专题 | 保留位置 |
|---|---|
| 研究阶段交接 | [状态快照](../docs/archive/STATUS-20261220.md) · [旧计划](../docs/archive/NEXT_STEPS-20261220.md) · [时间线](../docs/HISTORY.md) |
| 旧仓库规范 | [导航](../docs/archive/README-20261220.md) · [目录职责](../docs/archive/ARCHITECTURE-20261220.md) · [旧发布流程](../docs/archive/RELEASING-20261220.md) |
| 设备研究 | [专题报告](../docs/research/) · [ROM 清单](../docs/rom/README.md) · [源码联络记录](../docs/official-source-request-log.md) |
| 历史实验 | [早期报告](reports/) · [内核模块研究记录](../docs/root-studio/LKM_RESEARCH.md) · [旧版审计](../docs/REPOSITORY_AUDIT.md) |
| 应用历史 | [Elevate](../app/README.md) · [旧版产物](../release/README.md) · [仓库 v1.1.0](../docs/releases/v1.1.0.md) |
| 资料检索 | [全部文档](../docs/index.md) · [证据摘要](../docs/EVIDENCE_MANIFEST.md) · [隐私约定](../SECURITY.md) |

## 早期归档说明

`reports/` 保存完整 Markdown 技术报告，包括 QAS/ PFМ /Mink /TZ、GhostLock 源码核对。

`device/` 保存从真机收集的内核版本、分区映射及去掉序列号的 EDL 摘要。

`tools/` 保存历史只读检查程序；`scripts/` 保存历史 PowerShell 去预装脚本。后者能改变设备状态，请不要将其当作只读命令执行。

新增机主原始审计 ZIP、Logcat、Bugreport、APK 和 TEE 材料分别保存至 `evidence/restricted/`、`evidence/apk/`、`evidence/tee/`，不再与早期去身份化摘要混合。详见 [新增原件整理说明](../docs/archive/20261010-import-dedup.md)。

原始 Tracefs 4,096B 二进制和四份 GhostLock ZIP 已存于 [evidence](../evidence)，并通过 CRC/SHA 校验；三份 APK 和完整 Bugreport 已入 Git；另有历史 APK/ZIP 与原始 framework JAR 未迁入；详细原件清单及状态见 [文件清单](../docs/EVIDENCE_MANIFEST.md)。
