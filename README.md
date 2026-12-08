# Elevate 设备助手 · Standard

适用于 Android 9 及以上的独立普通权限版，包名为 `top.dcmqht.elevate.standard`，可与原版 Elevate 并存。应用目录和界面控件取自 Elevate v2.1 的维护提交 `c5b6b63`。本分支独立维护 APK 和源码发布。

| 页面 | 功能 |
|---|---|
| 设备 | 本机型号、制造商、Android 版本、安全补丁、系统版本、内核与架构，可跳转系统设备信息。 |
| 存储 | 内部数据分区的总容量、已用空间、应用可用空间和系统保留空间，可打开系统存储设置。 |
| 应用 | 浏览和搜索已安装应用，按系统或用户应用筛选，查看版本和占用，打开应用或系统管理界面。 |

## 安装与权限

下载预发布附件中的 APK，通过 Android 系统安装器安装。版本为 `2.1.0-beta.1`，版本码 `2010001`。源码标签为 `standard-v2.1.0-beta.1`。可从系统应用信息中卸载设备助手。

设备信息和存储概览直接使用 Android 接口。应用目录通过系统包管理服务读取当前用户的应用。查看其他应用的数据用量时可按需授予系统「用量访问权限」，单个应用的数据清理和卸载由系统页面确认。安装包只声明应用枚举、用量访问和请求系统卸载三项权限。

## 从源码构建

准备 Python 3.9+、JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0。设置 `JAVA_HOME` 及 `ANDROID_HOME`，在本目录执行

```sh
python build.py
```

默认产出未签名 APK，保存在 `build/`。使用自己的私有签名材料时执行

```sh
python build.py --ks /private/key.p12 --ks-alias my-key --ks-pass-file /private/store-password.txt
```

官方预发布包和摘要保存在 `release/`。下列命令核对该附件的签名证书、SHA-256、对齐、包名、版本、权限和组件。

```sh
python verify_release.py
```

在一次性 Android 模拟器上可验证真实 APK 的安装、三个页面和包名搜索

```sh
python tests/smoke_emulator.py --serial emulator-5554 release/Elevate-Standard-2.1.0-beta.1.apk
```
