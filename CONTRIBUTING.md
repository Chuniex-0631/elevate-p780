# 贡献与维护

## 首先确认维护范围

默认维护 [P780 Root Studio](docs/root-studio/README.md)。从[当前状态](docs/STATUS.md)确认已发布与待验证变更，在[产品日志](root-studio/CHANGELOG.md)记录用户可见变化。涉及授权、隐私或兼容性的变更应附回归结果与未验证范围。

## 环境

仓库维护使用 Python 3.11+ 和 Git，支持 Windows、Linux。维护脚本仅处理本地文件，不连接设备。研究工具、Android 应用与历史构建工作流各有额外依赖，不由维护检查自动执行。

## 日常流程

1. 产品验收记录放入 `docs/root-studio/`，更新 STATUS 和 NEXT_STEPS，保留旧验收记录。
2. 历史研究保持原路径，设备原件不得随普通维护提交。只提交经审阅和脱敏的必要材料。
3. 用 `git add` 将新增文件纳入跟踪。生成器仅索引 Git 跟踪的文件，不收录本地临时产物。
4. 执行以下命令，并将生成的文档一并纳入提交：

```sh
python tools/build_research_index.py
python tools/build_research_index.py --check
python tools/verify_repository.py
python -m unittest discover -s tools/tests -v
python -m unittest discover -s tools/boot-chain-audit -p "test_*.py" -v
```

上述维护工具可从任意工作目录按完整脚本路径运行。`--output` 的报告路径相对于调用目录；建议输出到忽略的 `reports/`。生成器不写入证据目录；`--check` 不写文件。

## 检查范围

- `verify_repository.py`：已跟踪 Python 语法、JSON、Markdown 本地文件链接，以及既有 Journey 压缩包、字节码摘要和历史迁移对象身份校验。失败返回非零退出码，Python `-O` 不会禁用证据检查。
- `build_research_index.py --check`：重新计算全部已跟踪证据的 SHA-256，与生成清单比较；同时检查文档索引是否最新。没有历史摘要的新证据须由报告说明来源，生成清单本身不证明其真实性。
- 维护测试覆盖损坏输入、工作目录独立性、临时文件排除和生成结果确定性。本地文档链接须匹配 Git 跟踪的路径及大小写。
- 在 PATH 中有 JDK 时，同一套测试会编译并运行 Elevate 目录模型的搜索、分类和排序回归。若 ANDROID_HOME 或 ANDROID_SDK_ROOT 中还有 API 30 以上的平台包，还会编译普通权限应用列表及其界面组件。
- CI：Windows / Linux、Python 3.11 / 3.13，自动执行维护检查与启动链离线测试。其他历史工作流保留原有用途。

不检查 Markdown 标题锚点或公网链接，不证明设备端成功、利用效果、权限扩大或跨重启持久性。研究工具不因通过仓库检查而获得实机有效性认证。

## 文件约定

- UTF-8 文本；原始证据使用 `.gitattributes` 禁止换行转换。
- 不移动或重命名原始材料以美化目录，避免破坏引用链。
- 每个工具目录提供 README，说明依赖、输入输出、是否改变设备、恢复方式和已知限制。
- 新增或调整工具时，更新 `tools/README.md`。更改研究结论必须有对应证据，不以代码改动代替验证。

## 结构与发布约定

新增工具放到明确的主题目录，登记 `tools/catalog.json`，并提供 README；不要继续新增散落的工具根目录脚本。内核配置工具使用 `tools/kernel-config/`，Journey 使用 `tools/journey/`。原路径兼容入口留作历史调用。

修改目录后更新迁移表并运行同一套维护测试，其中结构测试验证全部工具目录、迁移代码身份和旧入口兼容性。VERSION 仅用于旧仓库版本。产品与仓库标签约定见 [发布流程](docs/RELEASING.md)。
