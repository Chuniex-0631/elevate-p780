# 产品与仓库结构

| 维护区域 | 内容 |
|---|---|
| [root-studio](../root-studio/) | 当前 Android 应用。Java 页面、会话和授权记录位于 java，组件声明位于 AndroidManifest.xml，接口定义位于 aidl |
| [产品文档](root-studio/README.md) | 设计说明、历史验收、维护报告。evidence 子目录仅保存产品阶段记录 |
| [发布记录](releases/) | 产品标签与旧仓库标签分别命名，产物归属见[清单](../release/README.md) |
| [维护工具](../tools/README.md) | 索引生成、完整性检查与离线测试。旧研究工具保留历史路径 |
| [归档入口](../archive/README.md) | Elevate、研究报告、ROM、历史证据和旧工作流 |

## 变更边界

历史证据目录保留原始字节和路径。维护操作不重写设备记录，也不把本地日志、密钥或未脱敏转储加入新提交。研究快照保留当时措辞，以[当前状态](STATUS.md)判断适用范围。
