# Elevate · P780 设备工具

> 历史版本记录。当前维护入口见 [P780 Root Studio](../../docs/STATUS.md)。

Elevate 面向 Rakuten Hand 5G（TINNO P780）。当前源码基于 v2.1 的四标签界面，2026-12-07 完成应用管理、交互和入口维护。仓库随附的历史 APK 为 1.0。实机研究记录见[研究状态](../../docs/STATUS.md)，历史产物见[产物说明](../../release/README.md)。

## 四个页面

| 页面 | 可执行的操作 |
|---|---|
| 首页 | 查看本机型号、Android 版本、安全补丁和会话状态。结束会话前会再次确认。 |
| 功能 | 查看内部存储容量、内核和系统报告的启动状态。批量清理缓存或临时目录需要确认。 |
| 应用 | 按应用名、包名和系统／用户类型筛选。详情显示版本、包名、目标 SDK 和安装路径，可打开应用、进入系统存储设置或调用系统卸载界面。 |
| 终端 | 查看交互输出。清屏同时清除本次命令历史，复制输出时会向系统标记内容可能敏感。 |

应用列表、内部存储概览和系统信息均可在普通权限下使用。应用列表取自当前用户的 Android 包管理服务。为其他应用显示数据用量需要在系统中授予「用量访问权限」。没有授权时，仍可从应用详情进入系统的「存储」查看占用、清除缓存或数据。总容量、已使用空间和普通应用可用空间分别由文件系统提供，系统保留空间可能使后两项相加小于总容量。

## 界面预览

下图来自 Android 11 的 Robolectric 界面测试。应用列表使用示例数据。截图展示应用内容区，系统状态栏和导航栏由设备绘制。

| 首页 | 功能 |
|---|---|
| ![本机信息和未连接状态](screenshots/review/home.png) | ![存储概览、系统信息和会话操作](screenshots/review/features.png) |
| 应用 | 终端 |
| ![按名称和类型筛选应用](screenshots/review/apps.png) | ![终端的输出区和独立输入框](screenshots/review/terminal.png) |

[应用详情预览](screenshots/review/app-detail.png) · [320dp 宽、1.6 倍字体预览](screenshots/review/terminal-320-large.png) · [v2.1 原始设备截图](screenshots/home.png)

## 源码与验证

| 源码 | 职责 |
|---|---|
| [MainActivity.java](app/src/main/java/top/dcmqht/p780ipsec/MainActivity.java) | 四页导航、界面状态、设备信息和会话操作。 |
| [InstalledAppsPage.java](app/src/main/java/top/dcmqht/p780ipsec/InstalledAppsPage.java) | 应用目录、可见行加载、详情和系统设置跳转。 |
| [AppCatalog.java](app/src/main/java/top/dcmqht/p780ipsec/AppCatalog.java) | 可独立测试的应用搜索、筛选和排序。 |
| [ElevateUi.java](app/src/main/java/top/dcmqht/p780ipsec/ElevateUi.java) | 字号、间距、按钮、键盘焦点和选中状态。 |

仓库根目录运行以下命令可回归应用目录。有 JDK 时运行搜索、筛选和排序回归；ANDROID_HOME 或 ANDROID_SDK_ROOT 中装有 API 30 或更高版本时，还会编译应用列表界面。缺少对应工具的用例会显示跳过。

```sh
python -m unittest discover -s tools/tests -p "test_app_catalog.py" -v
```

这次维护验证了 Android 11 下的页面布局、筛选、状态恢复和清理确认。历史整包构建依赖仓库外的 Windows 工具链配置和输入。应用版本、仓库版本和已保存 APK 分开记录。历史设计与设备截图见 [v2.1 设计记录](V2-DESIGN.md)。
