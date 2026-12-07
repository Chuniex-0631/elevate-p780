# Elevate v2.1 —— 设计说明

> 2026-12-07 归档说明：本文记录最初的 v2.1 设计和当时的实现。当前应用列表的数据来源、清理交互和界面预览见[应用说明](README.md)。

> 目标：把原来的单页命令运行器改造成实用工具：首页 / 功能 / 应用 / 终端。
> 包名 `top.dcmqht.p780ipsec`，签名使用本地 `p780.keystore`。

## 一、整体结构

```
MainActivity
├── 首页      获取/重新获取 Root、状态、能力说明、清理
├── 功能      存储与系统类操作（仅手机本地可完成）
├── 应用      全量应用列表 + 详情操作
└── 终端      流式命令终端
```

底部四标签常驻，切换只改可见性。

## 二、root 通道（沿用既有机制）

1. **补丁**：`PatchData` 指向 `/system/lib64/libc++.so` 的 `sentry`（`0x62fb4`），
   trampoline 跳到 `0x790b0` 的 daemon stub（816 B，来自发布版 APK 常量）。
2. **触发**：点「获取 Root」写入补丁，再拉起系统安装器安装 `trigger.apk`
   （`ApkProvider` 提供 content URI）；installd 处理安装时命中钩子。
3. **通道**（App 私有目录）：
   ```
   files/p780_state  READY
   files/p780_cmd    命令
   files/p780_seq    序号
   files/p780_out    输出 + "SEQ n END"
   files/p780_beat   心跳
   files/p780_lock   一次性锁
   ```
4. **执行**：写 cmd、`seq++` 写 seq，轮询 out 直到 `SEQ n END`。

## 三、页面

### 首页
状态卡 + 主按钮 + 能力说明卡 + 清理。

### 功能
| 分组 | 功能 |
|---|---|
| 存储 | 存储概览、清理缓存、清理临时文件 |
| 系统 | 系统信息、root 会话诊断 |

### 应用
- 数据来源：
  - `PackageManager.getInstalledPackages`（可见应用，带名称/图标/系统标记）；
  - uid0 执行 `ls /data/data` 补全不可见包（Android 11 包可见性限制）；
  - uid0 执行 `du -sk /data/data/*` 统计数据大小（KB 自适应显示）。
- 列表：图标 + 名称 + 包名 · 大小 + 系统/用户标签；
- 顶部搜索（名称/包名）、筛选（全部/用户/系统）、刷新；
- 点击进入详情：版本、targetSdk、类型、路径、数据大小；
  操作：打开应用、应用信息（系统设置）、卸载（系统界面）、清理缓存、清理全部数据（二次确认）。

### 终端
- 顶部：复制、清屏；
- 快捷命令 chips；
- 输出区：等宽、可选中、自动滚动、**流式刷新**（每 150ms 追增量）；
- 输入行：`$` 提示符、↑/↓ 历史、发送、运行中出现「中断」；
- 回车发送，发送后自动收键盘。

## 四、流式与中断（不改 payload）

用受控脚本 `/data/local/tmp/term.sh`：

```sh
M=$(cat $D/term_cmd)
( eval "$M" ) > $D/term_out 2>&1 &
P=$!
while kill -0 $P 2>/dev/null; do
  [ -f $D/term_abort ] && { kill -9 $P; echo "[已中断]" >> $D/term_out; break; }
  sleep 0.2
done
wait $P; echo "__EXIT $?" >> $D/term_out; echo ok > $D/term_done
```

App 轮询 `term_out` 增量追加，`term_done` 出现后收尾；中断写 `term_abort`。

**心跳问题**：daemon 单线程，长命令执行期间无法更新 `p780_beat`。
App 在终端运行期间放宽存活判定（`termThread.isAlive()`），避免误报断连。

**重复 daemon**：App 仅在无存活会话时才删除 `p780_lock`，防止重复触发
产生多个 daemon（实测曾累积 3 个并导致命令重复执行）。

## 五、构建

```bash
# 1) 编译 Java
javac -encoding UTF-8 --release 11 -classpath android.jar -d classes $(find src -name '*.java')
# 2) dex
java -cp d8.jar com.android.tools.r8.D8 --lib android.jar --min-api 28 --output dex classes/*.class
# 3) 用新 classes.dex 替换发布版 APK 中的同名文件（resources.arsc 保持 STORED）
# 4) zipalign -f -p 4，再 apksigner sign
```

依赖：JDK 17、Android build-tools（d8/apksigner/zipalign）、platform android.jar。
`PatchData.java` 由发布版 daemon stub 生成，不需要 NDK。

## 六、限制

1. 应用内不能直接卸载系统应用：`pm/cmd/am` 属 `system_file`，
   installd 与 App 均无执行权限；卸载入口走系统界面，或电脑侧 `adb shell pm`；
2. 终端不是 PTY：交互式程序不可用；
3. 重启后补丁失效；不要 `pm clear` 本 App。
