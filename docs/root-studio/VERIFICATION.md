# Root Studio 实机验收摘要

设备：Rakuten Hand 5G / TINNO P780，Android 11 / API 30，arm64-v8a，研究设备已恢复干净状态。

## 1. 独立无线 ADB 链路

- `NsdManager` 自动发现 `_adb-tls-pairing._tcp.` → `PAIR_SERVICE_RESOLVED`
- 高优先级通知“发现无线调试配对服务”，含“输入配对码” RemoteInput 操作
- `TLS_OK TLSv1.3` → `EXPORT_OK 64` → `SPAKE2_OK` → `PAIR_OK`
- 配对成功自动发现 `_adb-tls-connect._tcp.` → `CONNECT_SERVICE_RESOLVED`
- 通知“无线调试连接就绪”可点击正文或“启动 Root 会话”

动态生成的每安装 RSA 2048 ADB 密钥和自签 TLS 证书下已复验，不使用静态打包密钥。

## 2. 自实现 ADB → 临时 Root

```text
P780Adb: CNXN_OK banner=device::ro.product.name=P780;...
P780Adb: SHELL_RESULT uid=2000(shell) gid=2000(shell) groups=2000(shell),...
         context=u:r:shell:s0
P780Adb: ROOT_BOOTSTRAP token=<per-boot random> stagedDir=.../files/payload
P780Adb: ROOT_TRIGGER_SENT
enforce=Permissive
/proc/net/unix p780-temproot-* = 1
```

GhostLock54 子进程输出：

```text
SELinux write_trigger=1 enforce=1->0
Child task->cred -> init_cred
Child task->real_cred -> init_cred
[CHILD] uid=0(root) gid=0(root) groups=0(root) context=u:r:kernel:s0
[CHILD] CapPrm/CapEff/CapBnd: 0000003fffffffff
```

## 3. Root Studio 单页状态机

真机流程：等待系统配对服务 → 请在通知栏输入配对码 → 配对中 → 发现连接端口 → 无线调试已连接 → 正在启动临时 Root → 临时 Root 已激活。

激活界面实测：

```text
● 已激活
临时 Root 已激活
rootd PID 6827 · Seccomp 0 · SELinux permissive · 仅本次开机有效
主按钮：打开 Root 授权管理
✓ 配对无线调试  已完成
✓ 启动临时 Root  已激活
③ 管理第三方 App 授权  可用
```

随后重启：`enforce=Enforcing`；未残留 rootd/套接字。再次打开 App 检测旧状态并提示重新开始。

## 4. 通知回收

实测阶段通知标题：

| 时刻 | P780 相关通知 |
|---|---|
| 配对弹窗 → 通知输入 | `发现无线调试配对服务`；Root Studio 会话通知 |
| 配对成功 | `无线调试连接就绪`（旧的配对通知已取消） |
| 回到 App 后 | 流程通知清除，只剩 Root Studio 会话 |
| 临时 Root 激活后 | 只剩 `临时 Root 已激活 · 点击管理授权` |

激活通知标志验证：`flags=0x10`（auto-cancel），无 ongoing / no-clear / foreground-service 标志；服务保留为普通已启动服务。关闭通知不影响 rootd；用户可重新从桌面打开 App 管理授权。

## 5. App 内 RootBroker（UID + 签名）

独立测试客户端（普通 App UID，无 root/无 INTERNET 权限）真实结果：

```text
未授权: state=0 uid=10222
申请:   state=1 uid=10222
管理页: com.p780.rootclient · uid 10222
允许:   已允许 · 20xx-xx-xx
执行:   state=2 ok=true exit=0
        uid=0(root) gid=0(root) groups=0(root) context=u:r:kernel:s0
撤销:   state=3 uid=10222
```

未激活 rootd 时，已授权请求正确返回 `ROOT_UNAVAILABLE: Connection refused`，表示请求真正到达了 RootSession 路径。

## 6. LKM / KernelSU 研究（未作为 Root Studio 依赖）

独立临时 root App 不包含任何 `kernelsu.ko`。仓库 `LKM_RESEARCH.md` 保留的工作：

- 提取 P780 `5.4.233-qgki-gea5245e94afe-dirty` 真实 module_layout CRC / vermagic；
- ABI 载体 + 自编译 AArch64 `init_module`：finit_module rc=0、kln("printk") 成功；
- task/cred 只读、prepare_kernel_cred/commit_creds、SELinux symbols 验证；
- 用 LKM 探针把独立 uid2000 目标进程 cred 安装成 init_cred 并读回 uid0/full caps；
- 用本机 `/sys/kernel/kheaders.tar.xz` 提取精确头文件，结论：只有 headers 快照，缺完整构建树/SELinux 私有头，不足以编出完整可加载 KernelSU v3.3.2。

前期探针失败（栈槽覆盖 x30）与修正均有原始记录，不能把探针误报为完整 KernelSU。

## 已知限制

- 仅对当前 P780 固件/内核验证。
- 临时 Root 不持久；SELinux Permissive 会降低全机隔离，用后重启。
- RootBroker 是代执行 broker，不是标准 `su`，不会修改第三方 App 进程 uid。
- APK 为本地开发签名；`libs/libadb.so` 为 Shizuku Apache-2.0 兼容二进制，正式商业分发前应重建/复核许可。
- 需要 Android 系统允许的无线调试；每次重启需重新启用无线调试。
