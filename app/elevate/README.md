# Elevate：P780 临时 root 控制台

> **v2.1（2026-12-07）**：重构为四标签工具（首页 / 功能 / 应用 / 终端），
> 终端支持流式输出与中断，新增应用管理页。详见 [V2-DESIGN](V2-DESIGN.md)。

已实机验证：点「获取 Root」→ 系统安装确认 → 状态变「已连接 · uid 0」→
终端执行 `id` 得到 `uid=0(root) context=u:r:installd:s0`。

## 界面

| 首页 | 功能 | 应用 | 终端 |
|---|---|---|---|
| ![home](screenshots/home.png) | ![features](screenshots/features.png) | ![apps](screenshots/apps.png) | ![terminal](screenshots/terminal.png) |

应用详情：

![app detail](screenshots/app-detail.png)

## 用法

1. 打开 Elevate，点「获取 Root」；
2. 系统弹「要安装此应用吗？」→ 点「安装」；Play Protect 提示时点「仍然安装」；
3. 状态变「已连接 · uid 0」后：
   - **功能**：存储概览、清理缓存、清理临时文件、系统信息、会话诊断；
   - **应用**：全量应用列表（名称/包名/数据大小），详情页可打开、跳系统设置、
     卸载、清缓存、清数据；
   - **终端**：命令输入、历史、快捷命令、流式输出、运行中可中断。
4. 重启后补丁失效，需重新获取。

## 能力边界

| 可以做 | 不可以做 |
|---|---|
| uid 0 在 `installd` 域读写 `/data`（所有 App 私有数据、APK、dalvik-cache） | 写 `/system`、`/vendor` |
| 执行 `sh` 与 toybox（`ls`/`cp`/`rm`/`chmod`…） | 打开块设备、改 SELinux |
| 流式终端（文件通道 + 增量刷新）与中断 | 真正 PTY（`vi`/`top` 不可用） |

## 构建

源码在 `app/src/main/java/top/dcmqht/p780ipsec/`，`PatchData.java` 由发布版
daemon stub 生成。构建脚本与步骤见 [V2-DESIGN](V2-DESIGN.md) 第五节。

```bash
python build_elevate.py     # 需要本地 aapt2 / d8 / apksigner / NDK
```

> v2.1 的打包方式为“替换 classes.dex + 重签名”，不重新生成资源；
> 具体命令见 V2-DESIGN。
