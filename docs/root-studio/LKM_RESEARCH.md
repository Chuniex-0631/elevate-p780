# P780 KernelSU LKM 移植：2026-12-20 第一阶段记录

## 状态

**加载器门验证成功，但尚未完成 P780 专用可编译 LKM，更未完成 KernelSU
Manager/su 对接。** 本轮验证的是：P780 运行内核确实允许加载一个带正确
vermagic、modversions CRC 和 CFI jump-slot 元数据的模块，初始化函数可返回成功，
并出现在 `/proc/modules`。

最初的无操作“探针”是对已经从 P780 `/vendor/lib/modules` 取出且证明确实被当前
内核加载的 `rmnet_offload.ko` 做的改造。随后已把**自己编写并汇编编译的 AArch64
`init_module` 载荷**注入该 ABI 载体并成功运行：通过运行时 `kallsyms_lookup_name`
解析了 `printk` 并实际调用成功。见下文第 6 节。这仍不等于完成了 KernelSU 的
完整源码构建与移植。

## 1. 已核实的运行环境

从临时 root 子进程读取 `/proc/version`：

```text
Linux version 5.4.233-qgki-gea5245e94afe-dirty (android@HTSVR18)
(Android (6877366 based on r383902b1) clang version 11.0.2,
LLD 11.0.2) #1 SMP PREEMPT Tue Feb 20 18:01:03 CST 2024
```

实机配置：

```text
CONFIG_MODULES=y
CONFIG_MODULE_UNLOAD=y
CONFIG_MODVERSIONS=y
# CONFIG_MODULE_SIG is not set
# CONFIG_MODULE_FORCE_LOAD is not set
CONFIG_LOCALVERSION="-qgki"
CONFIG_LOCALVERSION_AUTO=y
CONFIG_LTO=y / CONFIG_LTO_CLANG=y / CONFIG_CFI_CLANG=y / CONFIG_CFI_CLANG_SHADOW=y
CONFIG_SHADOW_CALL_STACK=y / CONFIG_SHADOW_CALL_STACK_VMAP=y
CONFIG_STACKPROTECTOR=y / CONFIG_STACKPROTECTOR_STRONG=y
CONFIG_DEBUG_INFO=y / CONFIG_DEBUG_INFO_DWARF4=y / CONFIG_DEBUG_INFO_BTF not set
```

运行时 `/proc/modules` 有 45 个模块，`modules_disabled=0`，`kptr_restrict=2`，
`dmesg_restrict=0`。`kptr_restrict=2` 时即使临时 root 子进程读
`/proc/kallsyms` 也全为零；root dump 临时写 0，复制真实地址表后恢复 2。

完整运行数据保存在 `audit/lkm/runtime-dump2/`（真实地址 kallsyms、version、
modules、sys-module-sections 等）。临时 root 日志在
`audit/logs/lkm-root-dump.txt`。

## 2. 关键纠错：必须使用已加载模块的真实 vermagic/CRC

仓库 `vendor_boot_b_ramdisk/lib/modules/5.4-gki` 下的模块虽然也来自 P780，
但不是完整 qgki 内核的 ABI：

```text
其 modinfo vermagic = 5.4.233-gea5245e94afe-dirty ...（没有 -qgki）
其 __versions module_layout CRC = 0x1e5b7ab7
```

第一版无操作探针沿用这个元数据，`finit_module` 返回 `ENOEXEC`，内核 dmesg：

```text
clk_dummy: disagrees about version of symbol module_layout
```

启动日志中也可见 `pinctrl_msm`、`ipa_fmwk` 等同样因旧 `module_layout` CRC
被拒绝。由此确认：P780 的启动镜像旧模块不能作为最终 LKM 的版本模板。

从运行中 `/vendor/lib/modules` 取出当前确实已加载的 `rmnet_offload.ko`：

```text
vermagic = 5.4.233-qgki-gea5245e94afe-dirty SMP preempt mod_unload modversions aarch64
__versions[module_layout].crc = 0xfa04feb1
```

它的其余导入符号 CRC（包括 `printk`、`__stack_chk_fail`、`__cfi_slowpath` 等）
也与当前内核匹配。`rmnet_offload.ko` 原件 SHA-256：
`30ab894e940c4cebbb628092a23db1719462dd037ec07750de03b6f65131d48d`。

## 3. 无操作加载探针成功

只修改从 `/vendor/lib/modules/rmnet_offload.ko` 取出的副本：

1. `.init.text` 开头 8 字节覆盖为 `mov w0,#0; ret`（立即返回 0，不触碰硬件）；
2. `.modinfo` 的 `name=rmnet_offload` 改为 `name=p780probe`；
3. `__this_module.name` 改为 `p780probe`（在原有 0x380 字节结构体内原地改短名）；
4. 保留内核已验证的 `.modinfo` vermagic、`__versions` CRC、CFI 跳板、
   `.note.Linux` 等全部元数据。

探针 `.ko`：`audit/lkm/p780_noop_v2.ko`，34,888 字节，SHA-256
`6438eb625b8a39bd1d0a2d1aaec103cca6ef8fd9236f511a60555318095998fc`。

从干净 Enforcing 启动通过我们的临时 root 子进程执行
`audit/lkm/p780_load_probe`（源码同目录）：

```text
PROBE_FINIT rc=0 errno=0 (Success)
PROBE_LOADED module=/data/local/tmp/p780-temproot/p780_noop.ko
```

实机状态：

```text
enforce=Permissive
tainted=4612
p780probe 28672 0 - Live 0x0000000000000000 (O)
```

`p780probe` 作为独立模块 Live 出现，没有 panic。`tainted` 数值在加载前已经是
4612（此前失败模块加载及厂商环境导致），不是本次成功新增的诊断依据。

随后重启：

```text
boot_id=4944b6d5-58d0-41fd-9ed3-1238b33214c4
enforce=Enforcing
p780probe_gone
```

模块只在运行内存，重启消失，无持久化。探针加载日志：
`audit/logs/lkm-noop-load-try2.txt`、`audit/logs/lkm-noop-loaded-state.txt`。

## 4. 当前仍缺什么才能构建自己的 P780 LKM

探针载体证明了 loader 的硬门槛，但下一步不能继续靠改厂商 `.ko`，需要把自己的 C
代码编译成满足以下约束的模块：

- 源码/编译参数必须产生 P780 内核兼容的 `struct module`、栈保护
  （sysreg sp_el0 offset 1624）、CFI 函数跳板、Shadow Call Stack，以及正确
  `vermagic` 与 modversions 依赖；
- 目前没有 P780 `5.4.233-qgki-gea5245e94afe-dirty` 的完整精确内核源码/已准备
  构建树（generated headers、Module.symvers、modpost、CFI/SCS/Clang11 配置）；
  公开 TinnoOSS/P780 是 5.4.61，归档的 `p780-kernel-research` 只有部分对象
  （例如 rtmutex.o），不是可编译完整树；
- OPPO GhostLock54 v17.3 的 KernelSU 是另一棵已准备 OPPO 5.4.254 内核树上的
  外模块构建，含大量 OPLUS/ColorOS 专用 code 与偏移；可作源码级参考，但不能把
  其预编译产物直接加载到 P780；
- 在没有精确构建树的情况下，需要自建 Clang11/LLD11 Linux 风格的模块构建环境，
  并从 P780 真实 ELF/kallsyms 恢复出 KSU 所需的全部结构成员、SELinux 内部函数、
  CFI 槽和 symbol 版本。这是完整移植的主要工作量。

下一步方向：取得/复原可编译的 P780 `5.4.233-qgki` 内核树与对应 Clang11 工具链，
先编译一个真正的 `p780_probe.ko`（无操作→仅 kln 调用→只读 cred），再逐步移植
KernelSU。

## 5. 风险记录

一次取证前发现设备已经是 Permissive（说明本轮操作前已有临时 root 会话仍存续），
却再次运行了利用；设备随即内核崩溃并自动重启。重启后恢复 Enforcing、`_b`、
`green`。之后每次运行前都显式 gate `getenforce == Enforcing`。
这验证了重复触发同一脏 boot 的危险性，也验证重启能清除运行态；不应用于持久化
或可恢复性保证。

## 6. 自编译载荷的 kln 调用已成功（加载门之后的新进展）

新增 `probe_payload.S`：独立编写的 AArch64 汇编 `init_module`，只做以下动作：

1. 读取运行时已回填的 literal `kln_literal`；
2. 调用 `kallsyms_lookup_name("printk")`；
3. 用返回的指针调用 `printk`，打印一行 `%px` 探针结果；
4. 返回 0。

`probe_payload.S` 由 NDK Clang 汇编为 129 字节原始 `.text`，无 ELF 重定位、无外部
符号引用。`make_lnkprobe.py` 将这段自编译机器码注入已验证的 ABI 载体
`rmnet_offload.ko`（该模块从运行中的 P780 `/vendor/lib/modules` 取出）：

- 把 `init_module` 符号改指向 `.text+0x574` 的自编译代码；
- 清掉被覆盖范围内的 8 条旧重定位，避免 loader 回写破坏探针；
- 重命名 modinfo 与 `__this_module.name` 为 `p780lnk`；
- 保留内核已验证的 `-qgki` vermagic、`__versions` CRC、CFI 跳板与
  `.gnu.linkonce.this_module` 结构，只是 `init_module.cfi_jt` 的既有跳转重定位
  现在指向自编译入口。

模板 `p780_lnk_template.ko` SHA-256：
`a18d0f65c200f55d119521a436fd9dd79a7c8e4bcde8d0c3a529922bb2f38491`。

root helper `p780_load_compiled_probe.c` 读取 exploit 传入的
`P780_RUNTIME_TEXT`，按本次启动 slide 回填两个 literal：

```text
kln    = runtime_text + 0x31cd7c
printk = runtime_text + 0x2c938c
```

然后对 `/data/local/tmp/p780-temproot/p780_lnk_runtime.ko` 副本调用
`finit_module(fd, "", 0)`。在 `boot_id=4944b6d5-58d0-41fd-9ed3-1238b33214c4`
的干净 Enforcing 启动上实测：

```text
KASLR PMU ... runtime_text=0xffffffef6bc80000
LNK_RUNTIME runtime_text=0xffffffef6bc80000 kln=0xffffffef6bf9cd7c printk=0xffffffef6bf4938c
LNK_PATCH kln_literals=1 printk_literals=1 bytes=34888
LNK_FINIT_MODULE rc=0 errno=0 (Success)
p780lnk 28672 0 - Live ...
```

内核日志出现实际执行结果：

```text
P780PROBE kln=0xffffffef6bf9cd7c printk=0xffffffef6bf4938c resolved=0xffffffef6bf4938c
```

`resolved == printk`，说明：**自编译代码已在 P780 内核中执行、`kln` 调用链有效，
并成功调用了内核 `printk`。** 这不是仅凭 `/proc/modules` 或模块存在判断。

随后重启，当前：

```text
boot_id=181d94b4-f931-450a-a7b0-b61b5fe19d3e
enforce=Enforcing
p780lnk_gone
```

证据：`audit/logs/lkm-kln-probe-try1.txt`、
`audit/logs/lkm-kln-probe-dmesg.txt`、`audit/logs/lkm-kln-probe-loaded-state.txt`。

### 距完整 KernelSU 仍有多远

这是“自编译探针 + 已验证 ABI 载体”的里程碑，不是完整 KSU LKM 编译。后续仍需：

- 建立能独立生成 P780 兼容 CFI/SCS/modversions 模块的编译树（当前探针的 ELF
  外壳、modversions 与 CFI 跳板来自已验证的 runtime ABI 载体，只有入口和新增
  机器码是本项目自编译的）；
- 把 OPPO GhostLock54 KSU 5.4.254 源码中约 30 多个内核源文件/OPLUS 专用逻辑
  裁剪为目标 P780 版本，并恢复全部所需结构偏移、SELinux 内部函数地址、CFI 槽；
- 编译并加载自己的完整 `kernelsu.ko`，实现 policy 注入、su/ksud/Manager、
  **目前尚未达到**。

## 7. 自编译只读 cred 探针：task/cred 字段在真实模块上下文验证

在上一节 kln/printk 探针基础上，把自编译入口扩展为只读凭据探针（195 字节机器码）：

- 入口保存 callee-saved x19 与 x30；
- `mrs x19, sp_el0` 取当前 `task_struct *`；
- 读取 `[task+0x838]`（cred）、`[task+0x830]`（real_cred）、`[cred+4]`（uid）；
- 用运行时 literal 给出预期 `init_cred = runtime_text+0x2639be8`；
- 继续通过 kln 解析并调用 printk 一次性输出。

从干净 Enforcing 启动运行，`finit_module rc=0`，内核 dmesg 实测（boot 对应
slide 后 runtime_text=`0xffffffd4d1a80000`）：

```text
P780CREDPROBE task=0xffffff804cc51000 cred=0xffffff80d4230240 real=0xffffff80d4230240 uid=0 initcred=0xffffffd4d40b9be8 printk=0xffffffd4d1d4938c
```

判读：

- `task` 位于直接映射内核堆区，形态合理；
- `cred == real_cred`，二者都指向同一个动态分配的有效凭据对象，且 `cred->uid==0`；
- `cred` 指针不等于静态 `init_cred`，这是正常的：GhostLock 子进程把 cred 换成
  `init_cred` 后执行 root helper，`execve` 会 `prepare_exec_creds()` 复制得到新的
  cred 对象，再提交给新程序。KSU 适配不能假设执行 payload 时 `current->cred`
  永远等于 `init_cred`；应按字段/能力处理动态 cred。
- 探针没有写 cred、没有修改 SELinux、没有 hook 或注册任何服务，只读取字段并
  printk。

随后重启恢复：

```text
boot_id=2c04ef6f-f8dc-45ca-b512-1c08bc192f29
enforce=Enforcing
p780lnk_gone
```

证据：`audit/logs/lkm-credprobe-try1.txt`、`audit/logs/lkm-credprobe-dmesg.txt`、
`audit/logs/lkm-credprobe-loaded-state.txt`。凭据探针 template SHA-256
`55015ac46ae78b11f78e81222284363a4fec668462afd3be647d2382e2980edc`。

## 8. 后续（尚未完成）

目前已完成“自编译入口→运行时符号解析→内核函数调用→真实 task/cred 只读验证”。
下一步应把只读探针扩为受控的自编译写探针（例如仅修改本进程 cred 的 uid，验证
commit_creds/prepare_kernel_cred 路径），随后再把 OPPO KSU 源码中的凭据、策略、
syscall-hook 与 Manager 握手逐模块接入。完整 KernelSU 仍未取得，目标保持 active。

## 9. 自编译 cred 写路径探针：kln 解析并调用 prepare_kernel_cred/commit_creds 成功

### 9.1 先做 resolve-only 验证

先用自编译入口仅调用 kln 解析三个符号并打印返回地址（242 字节）：

```text
P780RESOLVE pkc=0xffffffe22e4f6670 commit=0xffffffe22e4f6240 printk=0xffffffe22e54938c kln=0xffffffe22e59cd7c initcred=0xffffffe2308b9be8
```

与 runtime_text=`0xffffffe22e280000` 加静态偏移完全吻合：
`prepare_kernel_cred=+0x276670`、`commit_creds=+0x276240`、`printk=+0x2c938c`。
日志：`audit/logs/lkm-resolve-only-try2-dmesg.txt`。

### 9.2 自编译写凭据探针及崩溃根因修正

随后自编译入口（319 字节）执行：

```text
old = current->cred
prepare_kernel_cred = kln("prepare_kernel_cred")
new = prepare_kernel_cred(NULL)
commit_creds = kln("commit_creds")
commit_creds(new)
read current->cred / current->real_cred / current->cred->uid via sp_el0
printk(kln("printk"), ...)
```

最初三版在返回前内核崩溃并自动重启。根因不是 cred API：自编译入口用
`str x30,[sp,#-N]!` 把 LR 存在新栈帧偏移 0，随后用 `[sp,#0]` 存临时值覆盖了
保存的 x30，ret 时跳错地址。把保存的 x30 固定在 `[sp,#0]`、x19 在 `[sp,#8]`、
临时变量移到 `[sp,#16]` 之后，同一 API 路径不再崩溃。

修正后从干净 Enforcing 启动实测（runtime_text=`0xffffffea50c80000`）：

```text
LNK_FINIT_MODULE rc=0 errno=0 (Success)
P780CREDWRITE old=0xffffff80d76346c0 newarg=0xffffff8067eed900 rc=0 cur=0xffffff8067eed900 real=0xffffff8067eed900 uid=0 initcred=0xffffffea532b9be8
```

判读：

- `prepare_kernel_cred(NULL)` 返回非空动态 cred `0xffffff8067eed900`；
- `commit_creds(new)` 返回 0；
- 调用后 `current->cred == current->real_cred == newarg`，与调用前动态 cred 不同；
- `uid=0`，说明新凭据已真正安装到当前进程，而不只是计算出指针；
- 当前进程原本已是 GhostLock root，因此本轮是**凭据替换 API 验证**，不是从未授权
  进程提权，也没有修改 SELinux policy/注册 su。

成功后模块 p780lnk 仍 Live、设备 Permissive，随后重启恢复：

```text
boot_id=0c81d98c-1524-4b68-bdd9-d86afb59ee94
enforce=Enforcing
p780lnk_gone
```

证据：`audit/logs/lkm-credwrite-fixed-try1.txt`、
`audit/logs/lkm-credwrite-fixed-dmesg.txt`、`audit/logs/lkm-credwrite-fixed-state.txt`。
最终自编译模板 `p780_lnk_template.ko` SHA-256
`20777c8cebed5c56260962e277fe1e7f2aff03eaf57f685a67004940a5aecbcc`。

### 9.3 现在的位置

已实机验证的内核能力：正确模块 ABI、自编译入口执行、kln 任意符号解析、
printk 调用、task/cred 布局读取、动态 cred 分配和 `commit_creds` 原子替换。
这些是 KernelSU 凭据路径的基础，但**还不是 KernelSU**：仍然没有 KSU 的完整
policy/allowlist/sepolicy 注入、syscall hooks、su/ksud、Manager 握手，也没有
独立可重复的完整内核构建树。目标保持 active。

## 10. 自编译 SELinux hook-surface 只读探针

为下一步 KSU policy 注入确认目标内核 SAM 的可达性。先用离线 runtime kallsyms
确认这些符号存在，再由自编译入口逐个调用 `kln` 并只读打印：

```text
selinux_state, selinux_enabled, security_hook_heads,
avc_has_perm, selinux_hooks, printk
```

干净启动后临时 root/加载探针，runtime_text=`0xffffffe73e480000`，内核日志：

```text
P780SELINUX state=0xffffffe740c56000 state_q0=0xffffffe740c70000 enabled_ptr=0xffffffe7404fd1a8 enabled=1 hooks=0xffffffe7404fcb38 avc=0xffffffe73ead25f8 selhooks=0xffffffe7404fd1c8
```

对应静态偏移（由 `_text` 起算）核对：

- `selinux_state = +0x27d6000`；
- `selinux_enabled = +0x207d1a8`，读得 int 值 `1`；
- `security_hook_heads = +0x207cb38`；
- `selinux_hooks = +0x207d1c8`；
- `avc_has_perm = +0x6525f8`；符号可见且 kln 返回非零。

`selinux_state` 的首个 qword 是另一个内核指针（`...c70000`），不是布尔位图；不能
把 Q0 当作 enforcing。该轮仅证明 KSU 所需的 SELinux 状态/hook 表/AVC 入口可由
自编译模块通过 kln 找到，未读取内部结构完整布局、未注册 hook、未改 policy。

测试后重启：

```text
boot_id=8ec6bce2-6901-4102-9096-17b652422f17
enforce=Enforcing
p780lnk_gone
```

证据：`audit/logs/lkm-selinux-probe-dmesg.txt`、`audit/logs/lkm-selinux-probe-try1.txt`、
`audit/logs/lkm-selinux-probe-state.txt`。SELinux probe template SHA-256
`39d55ce894b646b87715217d379f85f92fa3ded47cbb75e706267e7ccd0482f5`。

### 10.1 仍未完成

这一轮之后仍只有“自编译入口 + 载体”的探针能力，距真正 KernelSU 还缺：
完整 P780 KSU 源码构建、sepolicy 注入、`security_hook_heads`/`selinux_ops` 的
精确函数级适配、allowlist/supercall/syscall-hook、su/ksud/Manager 协议。
目标保持 active。

## 11. 跨进程 uid2000 → root 授权成功（KSU su 目标语义的底层验证）

前几轮都是给当前 root helper（本来就是 uid0）读取/替换 cred。本轮第一次把**一个
独立的、原本 uid2000 的普通进程**提升为 root：

1. 新写 `p780_grant_target.c` 并在 adb shell（uid2000）中后台运行。它把自己的
   pid 写入 `/data/local/tmp/p780_target.pid`，然后每 50ms 轮询 `getuid()` 并
   输出 `/proc/self/status` 与 `/proc/self/attr/current` 到证明文件。
2. 提权前（同 uid2000 的 adb shell 读取目标状态）：

```text
target_pid=6023
before_uid=Uid: 2000 2000 2000 2000
before_caps=CapEff: 0000000000000000
before_attr=u:r:shell:s0
before_state=WAITING uid=2000
```

3. 自编译入口（358 字节）通过 `kln("find_task_by_vpid")` 取得目标 task，然后：

```text
oldcred = task->cred
task->cred      = init_cred
task->real_cred = init_cred
dmb ish
```

运行时 root helper 读取目标 PID 并回填模块内的 pid/init_cred 字面量。实测：

```text
GRANT_RUNTIME ... runtime_text=0xffffffd089880000 target_pid=6023
GRANT_PATCH kln_literals=1 printk_literals=1 initcred_literals=1 pid_literals=1
LNK_FINIT_MODULE rc=0 errno=0 (Success)
```

内核日志：

```text
P780GRANT task=0xffffff8050dce000 newcred=0xffffffd08beb9be8 uid=0 pid=6023 oldcred=0xffffff80a52a6cc0 initcred=0xffffffd08beb9be8 printk=0xffffffd089b4938c
```

4. **目标进程自己**观察到 `getuid()==0` 并写出的真实 `/proc/self/status` 节选：

```text
TARGET_GRANTED pid=6023 uid=0 euid=0 gid=0 egid=0
Uid: 0 0 0 0
Gid: 0 0 0 0
CapPrm: 0000003fffffffff
CapEff: 0000003fffffffff
CapBnd: 0000003fffffffff
Seccomp: 0
ATTR_CURRENT=u:r:kernel:s0
```

这证明：独立 uid2000/shell/no-caps/no-seccomp 的进程确实被授予了 uid0、完整
caps、kernel SELinux 上下文，能够自己执行代码并观察新身份。与只改模块自身/当前
root helper 相比，这是 KSU 授权语义上更实质的一步。

作用范围：目标进程完成后退出；**同一时刻新开的 adb shell 仍是
`uid=2000(shell) u:r:shell:s0`**，可见授权并非全系统 shell 自动变 root。模块
当前无 allowlist/Manager/syscall-hook 机制，只是一次性的研究性目标 cred 安装。
它直接把 `init_cred` 赋给任务并靠 RCU 可见性屏障，未走 `commit_creds` 的完整引用
计数/安全钩子审计；因此不能宣称为产品级 su。

测试后已重启：

```text
boot_id=67ba7251-2e13-4edc-a2b4-edf6dcd5657c
enforce=Enforcing
p780lnk_gone
新 adb shell = uid=2000(shell), u:r:shell:s0
```

证据：`audit/logs/lkm-grant-target-before.txt`、`audit/logs/lkm-grant-proof.txt`、
`audit/logs/lkm-grant-dmesg.txt`、`audit/logs/lkm-grant-scope.txt`。
目标凭据安装 template SHA-256
`8231db5360cf7feb82f8c49948343cd02cef028816246894946216f65a2c50c9`。

### 11.1 仍未完成 / 下一步

现在已经证明可以给指定用户进程安装 root cred（KSU 的 su 授权目标语义）。但离
真正 KernelSU v3.3.2 仍有距离：

- 目前靠 root helper 写入目标 PID，并由一次性 `init_module` 直接赋 cred；KSU
  需要在运行时以系统调用 hook 识别 su 请求、持续按包名/uid 的 allowlist 授权；
- 没有 `ksud`/Manager 通信接口、supercall、包签名校验、持久 policy；
- 没有按 KSU 要求注册/隐藏 SELinux 规则并适配其完整 5.4 源文件；
- 需要把这套已验证的 cred 操作迁入可独立构建的完整 KSU 模块，而不是继续靠
  手写汇编。

目标保持 active。后续优先把本次已验证的关键偏移/调用序列与 OPPO KSU 源码的结构
需求对齐，或实现一个最小可调用接口来演示“请求→授权→su”，再验证 Manager。

## 12. OPPO KSU 源码静态盘点与具体移植阻塞

从 `upstream/ghostlock54-oppo` 的 Git 对象中提取了 `kernelsu/src/kernel/` 全部
**163 个文件、819,174 字节**到 `audit/lkm/oppo-ksu-kernel-src/`，没有运行或编译
该 OPPO 模块。关键观察：

- `ksu54_syms.c` 通过 kln 解析 22 个额外内核符号；其中 20 个在 P780 runtime
  kallsyms 中存在：

```text
present: __arm64_sys_setns __flush_dcache_area __flush_icache_range __set_fixmap
__tracepoint_sys_enter alloc_uid change_pid do_mount free_uid
kallsyms_lookup_size_offset ksys_unshare mntns_operations ns_get_path printk
put_seccomp_filter selinux_blob_sizes selinux_state set_fs_pwd task_work_add
tasklist_lock
missing: oplus_invoke_syscall oplus_root_check_succ
```

  两个缺失符号都属于 ColorOS/OPLUS 的隐藏 root-check 补丁入口，不是通用 Linux/KSU
  符号；OPPO 源码在缺失时有 `not found, skip patch` 分支，但完整移植应删除/编译
  隔离这些 OPLUS 专用逻辑，而不是像原移植那样尝试匹配其机器码。

- 源码中还存在大量依赖 **OPPO 5.4.254 已准备内核头文件**才能成立的 ABI：
  `struct task_struct/cred/mm_struct/fs_struct/file/seq_file/lsm_blob_sizes`、
  `security_hook_heads` 成员偏移、SELinux 私有对象布局、内核 internal headers、
  generated headers 与内核导出符号信息。OPPO 树用 Kbuild 对 OPPO 5.4.254 编译，
  P780 是 `5.4.233-qgki`、不同 vendor config、LTO/CFI/SCS/shadow stack 和
  task/cred 偏移（已实测 `task->cred=+0x838`、`real_cred=+0x830`）。
- 当前 P780 可用资产：运行内核 ELF 恢复的符号/只读文本、`runtime-dump2` 的 kallsyms
  与之一致的静态偏移、config、若干厂商 `.ko` 和已验证可加载的 ABI 载体。
  **没有** P780 5.4.233 完整精确内核源码树、已生成 headers、Module.symvers、
  原始 Clang11/LLD11 Linux 工具链及可用 Kbuild 环境；归档公开仓库只有部分对象，
  TinnoOSS 公开树是 5.4.61。
- 因此目前可以用自编译汇编载荷和 ABI 载体做已记录的逐项内核探针（加载、kln、
  SELinux 符号、cred 替换、跨进程授权均成功），但不能诚实地宣称已生成完整
  KernelSU v3.3.2 `kernelsu.ko`，也没有 Manager 可识别的 KSU 协议实现。

要使完整移植继续，需要至少取得以下之一：

1. 与运行内核构建 hash `ea5245e94afe` 对应的完整 P780 5.4.233-qgki 源码与
   `.config/generated headers/Module.symvers`、原厂 Clang11/LLD11 构建环境；
2. 由可信来源提供的 P780 5.4.233 可编译内核树/已构建对象与匹配工具链；
3. 若以上无法获得，则必须开启长期的二进制逆向适配项目（从 ELF 恢复所有结构布局、
   SELinux 内部函数和 CFI slots），不能以当前探针外推为已支持 KSU。

目标在这些条件下处于 blocked；不应冒险把 OPPO 5.4.254 内核模块直接加载到
P780，也不应把当前探针误报成 KernelSU 已完成。

## 13. 本机提取 kheaders.tar.xz 的结果（更新 blocked 判断）

用临时 root 的 `p780_root_dump` 从 `/sys/kernel/kheaders.tar.xz` 读到
3,506,128 字节并拉回：

```text
audit/lkm/kheaders.tar.xz
sha256 bc7bd48f4fe8ce8189474154e29b7ea29e8093fa2ca3fa3b1499cb0b78705ffc
```

安全解包到 `audit/lkm/kheaders-extracted/`：9,315 个归档项、7,659 个文件、
22,471,119 字节。`include/generated/autoconf.h` 与
`include/generated/utsrelease.h` 精确对应
`5.4.233-qgki-gea5245e94afe-dirty`，并确认：

```text
CONFIG_CC_IS_CLANG=1 CONFIG_CLANG_VERSION=110002
CONFIG_LTO_CLANG=1 CONFIG_CFI_CLANG=1 CONFIG_SHADOW_CALL_STACK=1
CONFIG_KALLSYMS_ALL=1 CONFIG_MODVERSIONS=1
```

这是一份精确头文件快照（含 7,665 个 `include/`、`arch/arm64/include` 头文件，以及
`include/generated` 的 7 个生成头文件），对恢复结构布局非常有用，但归档**不是
完整构建包**：

- 没有顶层 `Makefile`、`scripts/`（包括 `scripts/mod/modpost`）、`.config`、
  `Module.symvers`；
- 没有 `security/selinux/include/objsec.h` 等 KSU 需要的非导出私有头文件
  （仅有 12 个 `include/config/**/selinux*` 配置宏头）；
- 没有 `kernel/*.c`、`security/` 等内核源码，也没有 Clang11/LLD11 Linux 工具链。

因此它可以辅助编译一个非常小的独立外挂模块（如果自备 Kbuild/CRC/工具链），但
**单靠它不足以编译完整 KernelSU v3.3.2 LKM**；没有把未经验证的拼装宣布为独立
KSU 模块。已按用户指定启用备选：在 App 内写不依赖 KernelSU 的 root 授权管理器。

## 14. App 内 Root 授权管理器 v0.2.0（已实机端到端验证）

源码位置 `p780-temproot/`，交付 APK：

```text
P780-TempRoot-0.2.0-local.apk
size 86,627 bytes
sha256 ecb8d344c9c8e28de25e6130a35309bacf604fca7d43c143c2ca25c72d8c9f98
versionCode 3 / versionName 0.2.0 / 本地 dev key 同前
```

实现：

- `IRootBroker.aidl`：`query()`, `request()`, `execute(command, timeoutMs)`；调用方
  Binder 身份只能在同步 AIDL 事务中读取，因此用 AIDL 而不是延迟处理的 Messenger。
- `RootBrokerService`：导出 action `com.p780.temproot.action.ROOT_BROKER`。每个
  execute 都重新读取 `Binder.getCallingUid()`，核对记录状态和签名；第三方永远
  拿不到 rootd token。给获准者的是 rootd 代执行结果，不是给调用进程注入 uid0。
- `RootGrantStore`：按 Binder UID 保存 unknown/pending/granted/denied、包名、
  APK signer SHA-256、时间；默认拒绝；签名变化自动撤销；策略持久化但临时 root
  本身仍每次重启失效。
- `RootGrantsActivity`：深色授权管理页面，主界面新增“ROOT 授权管理器”入口；
  显示申请 App 的包名、UID、签名摘要、状态、时间，人工点允许/拒绝/撤销。
- 限额：命令非空且 ≤3000 字符；超时限制到 1–30 秒；rootd 原输出上限 65536 字节。

独立测试客户端源码 `p780-temproot/client/`，APK
`P780-RootClient-0.1.0-test.apk`（16,785 字节，SHA-256
`9fd05583d908b25cbc18ac4933f527df1711191961bf6991d49e61123c9e6f54`）。
它只有普通 App UID 10222、无 root 权限、无 INTERNET 权限，通过绑定
`com.p780.temproot.RootBroker` 请求和执行。

真实设备完整流程（boot `6ed69fba-9259-4540-a2d1-87f88c2bbd16`，临时 root 已激活）：

1. 客户端初始查询：`state=0 uid=10222`（未授权）；点击执行 `id` 得到
   `ok=false exit=-13 PERMISSION_DENIED`。
2. 客户端点“请求授权”，返回 `state=1` pending；App 授权管理页出现
   `com.p780.rootclient · uid 10222`、签名 `66da5498…`、状态等待审批。
3. 在 App 页面人工点“允许 root 命令”，记录 time 更新；返回客户端点“执行 id”
   得到：

```text
state=2 uid=10222
ok=true exit=0
uid=0(root) gid=0(root) groups=0(root) context=u:r:kernel:s0
6ed69fba-9259-4540-a2d1-87f88c2bbd16
```

4. 回到 App 点“撤销授权”，状态变已拒绝；同一客户端再次执行返回
   `state=3 uid=10222 ok=false exit=-13 PERMISSION_DENIED`，证明撤销即时生效。

证据 XML：`p780-temproot/evidence/broker-ui-{main,client-initial,client-denied,client-requested,grants-pending,grants-approved,grants-revoked,client-revoked-exec}.xml`。
测试后已重启：

```text
boot_id=3b5dbead-9f9d-47ae-8ae3-8e1b03aebcc3
enforce=Enforcing
adb shell uid=2000
```

已做与限制：本版授权管理器只做 root 命令 broker（适合让第三方 App 通过我们的
客户端 SDK 执行 root 命令）。尚未提供标准 `su` 可执行文件、常驻 kernel syscall
hook、自动 token 续租/开机自动启用 root、或给第三方 App 进程直接注入 uid0；
这些是产品化扩展，不是已交付能力。
