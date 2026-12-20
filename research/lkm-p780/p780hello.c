#include <linux/module.h>
#include <linux/kernel.h>
/* Sections the arm64 module loader expects for CONFIG_ARM64_MODULE_PLTS /
 * ftrace. Kept empty for a leaf module; loader initializes them at load time. */
__asm__(
    ".section .plt,\"aw\",@nobits\n"
    ".zero 1\n"
    ".previous\n"
    ".section .init.plt,\"aw\",@progbits\n"
    ".zero 1\n"
    ".previous\n"
    ".section .text.ftrace_trampoline,\"ax\",@progbits\n"
    ".zero 1\n"
    ".previous\n");
static int __init p780hello_init(void) { return 0; }
static void __exit p780hello_exit(void) { }
module_init(p780hello_init);
module_exit(p780hello_exit);
MODULE_LICENSE("GPL");
MODULE_DESCRIPTION("P780 standalone compile probe");
