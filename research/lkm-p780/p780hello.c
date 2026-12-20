#include <linux/module.h>
#include <linux/kernel.h>
__asm__(
    ".section .plt,\"aw\",@nobits\n" ".zero 1\n" ".previous\n"
    ".section .init.plt,\"aw\",@progbits\n" ".zero 1\n" ".previous\n"
    ".section .text.ftrace_trampoline,\"ax\",@progbits\n" ".zero 1\n" ".previous\n");
/* One-shot read-only P780 export CRC harvester. Addresses are for the current
 * boot only (KASLR); no memory is written. */
#define KS0 0xffffffe46fd4d588ULL
#define KS1 0xffffffe46fd77e28ULL
#define CS0 0xffffffe46fd9b3f0ULL
#define KG0 0xffffffe46fd77e28ULL
#define KG1 0xffffffe46fd9b3f0ULL
#define CG0 0xffffffe46fda2560ULL
#define CG1 0xffffffe46fda83acULL
static const char wanted[] = "__alloc_pages_nodemask,__arch_copy_to_user,__check_object_size,__close_fd,__cpu_online_mask,__free_pages,__num_online_cpus,__put_cred,__put_task_struct,__rcu_read_lock,__rcu_read_unlock,_raw_read_lock,_raw_read_unlock,_raw_spin_lock_irq,_raw_spin_lock_irqsave,_raw_spin_unlock_irq,_raw_spin_unlock_irqrestore,alloc_anon_inode,alloc_file_pseudo,anon_inode_getfile,arm64_const_caps_ready,bcmp,cpu_hwcap_keys,cpu_hwcaps,down_read,fd_install,fget,filp_open,find_task_by_vpid,fput,get_random_bytes,get_task_cred,get_unused_fd_flags,init_task,iput,kasprintf,kern_path,kfree,kick_all_cpus_sync,kimage_vaddr,kimage_voffset,kmalloc_caches,kmem_cache_alloc_trace,kmemdup,module_put,msleep,mutex_lock,mutex_unlock,override_creds,param_ops_bool,param_ops_int,param_ops_ulong,path_get,path_put,prepare_creds,probe_kernel_read,probe_kernel_write,put_unused_fd,refcount_dec_and_test_checked,refcount_inc_checked,register_kprobe,register_kretprobe,revert_creds,snprintf,static_key_disable,stop_machine,strcmp,strlen,strncpy_from_user,strrchr,strscpy,strstr,synchronize_rcu,try_module_get,unregister_kprobe,unregister_kretprobe,up_read,static_key_enable,static_key_count,security_release_secctx,security_secid_to_secctx,security_secctx_to_secid,anon_inode_getfd,abort_creds,commit_creds,set_groups,groups_sort,groups_alloc,groups_free,strscpy_pad,kfree_call_rcu,find_vpid,init_pid_ns,get_pid_task,find_pid_ns,d_path";
static int wanted_has(const char *s) {
    int p = 0;
    while (wanted[p]) {
        const char *w = &wanted[p]; int i = 0;
        while (w[i] && w[i] != ',') i++;
        int j = 0; while (j < i && s[j] && s[j] == w[j]) j++;
        if (j == i && (s[j] == 0 || s[j] == '\n')) return 1;
        p += i; while (wanted[p] == ',') p++;
    }
    return 0;
}
static void scan(const char *tag, unsigned long long ks, unsigned long long ke,
                 unsigned long long cs) {
    unsigned long long n = (ke - ks) / 24, i;
    for (i = 0; i < n; i++) {
        unsigned long long ep = ks + i * 24;
        unsigned long long namep = *(volatile unsigned long long *)(ep + 8);
        int rel; unsigned int crc; const char *name;
        if (namep < 0xffffff8000000000ULL) continue;
        name = (const char *)namep;
        if (!wanted_has(name)) continue;
        rel = *(volatile int *)(cs + i * 4);
        crc = *(volatile unsigned int *)((unsigned long long)(cs + i * 4) + (long long)rel);
        printk("P780CRC %s %08x %s\n", tag, crc, name);
    }
}
static int __init p780hello_init(void) {
    printk("P780CRC_BEGIN\n");
    scan("PLAIN", KS0, KS1, CS0);
    scan("GPL", KG0, KG1, CG0);
    printk("P780CRC_END\n");
    return 0;
}
static void __exit p780hello_exit(void) { }
module_init(p780hello_init);
module_exit(p780hello_exit);
MODULE_LICENSE("GPL");
MODULE_DESCRIPTION("P780 read-only export CRC harvest probe");
