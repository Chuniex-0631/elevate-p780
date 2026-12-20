/*
 * p780_rootd - tiny authenticated root command + KSU-handoff daemon.
 *
 * This program is launched by the P780 GhostLock child only AFTER its cred has
 * been replaced with init_cred. It daemonizes itself so the exploit parent can
 * finish its waitpid() and detach. It offers only:
 *   - STATUS: report the identity/capability/SELinux state of the rooted process
 *   - EXEC <base64>: run a shell command as root for the in-app terminal
 *   - LOADKSU: try finit_module() on a P780-specific kernelsu.ko placed at the
 *     fixed staging path (not bundled until a compatible module exists)
 *
 * Transport: Linux abstract AF_UNIX socket, name derived from a random token.
 * The full 128-bit token authenticates every request. No TCP port is opened.
 */
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <poll.h>
#include <sys/ioctl.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/types.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <unistd.h>

#ifndef __NR_finit_module
#define __NR_finit_module 273
#endif

#define IO_MAX 65536
#define LINE_MAX 8192
#define KSU_DEFAULT_PATH "/data/local/tmp/p780-temproot/kernelsu.ko"
#define P780_KALLSYMS_LOOKUP_NAME_OFF UINT64_C(0x31cd7c)

static const char *g_token;

static int write_all(int fd, const void *data, size_t len) {
    const unsigned char *p = data;
    while (len) {
        ssize_t n = write(fd, p, len);
        if (n < 0) {
            if (errno == EINTR) continue;
            return -1;
        }
        p += (size_t)n;
        len -= (size_t)n;
    }
    return 0;
}

static int read_line(int fd, char *buf, size_t cap) {
    size_t len = 0;
    while (len + 1 < cap) {
        char ch;
        ssize_t n = read(fd, &ch, 1);
        if (n == 0) break;
        if (n < 0) {
            if (errno == EINTR) continue;
            return -1;
        }
        if (ch == '\n') {
            buf[len] = 0;
            return (int)len;
        }
        if (ch != '\r') buf[len++] = ch;
    }
    if (len + 1 >= cap) return -1;
    buf[len] = 0;
    return (int)len;
}

static int read_trimmed(const char *path, char *buf, size_t cap) {
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return -1;
    ssize_t n = read(fd, buf, cap - 1);
    int saved = errno;
    close(fd);
    if (n < 0) {
        errno = saved;
        return -1;
    }
    while (n > 0 && (buf[n - 1] == '\n' || buf[n - 1] == '\r' || buf[n - 1] == ' '))
        n--;
    buf[n] = 0;
    return (int)n;
}

static int token_equal(const char *a, const char *b) {
    size_t la = strlen(a), lb = strlen(b);
    unsigned diff = (unsigned)(la ^ lb);
    for (size_t i = 0; i < la; i++)
        diff |= (unsigned)((unsigned char)a[i] ^ (unsigned char)b[i]);
    return diff == 0;
}

static int token_valid(const char *token) {
    if (!token) return 0;
    size_t n = strlen(token);
    if (n < 32 || n > 96) return 0;
    for (size_t i = 0; i < n; i++) {
        char c = token[i];
        if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')))
            return 0;
    }
    return 1;
}

static void build_status(char *out, size_t cap) {
    char b[256], ctx[128] = "unknown", caps[32] = "0";
    int enforce = -1, seccomp = -1;
    if (read_trimmed("/sys/fs/selinux/enforce", b, sizeof(b)) >= 0)
        enforce = atoi(b);
    if (read_trimmed("/proc/self/attr/current", ctx, sizeof(ctx)) < 0)
        strcpy(ctx, "unknown");
    FILE *f = fopen("/proc/self/status", "r");
    if (f) {
        while (fgets(b, sizeof(b), f)) {
            if (!strncmp(b, "CapEff:", 7)) {
                char *p = b + 7;
                while (*p == ' ' || *p == '\t') p++;
                char *e = p + strlen(p);
                while (e > p && (e[-1] == '\n' || e[-1] == '\r' || e[-1] == ' ')) *--e = 0;
                snprintf(caps, sizeof(caps), "%s", p);
            } else if (!strncmp(b, "Seccomp:", 8)) {
                seccomp = atoi(b + 8);
            }
        }
        fclose(f);
    }
    int ksu = access("/sys/module/kernelsu", F_OK) == 0;
    snprintf(out, cap,
             "STATUS uid=%d euid=%d gid=%d egid=%d caps=%s seccomp=%d enforce=%d ksu=%d pid=%d ctx=%s\n",
             (int)getuid(), (int)geteuid(), (int)getgid(), (int)getegid(),
             caps, seccomp, enforce, ksu, (int)getpid(), ctx);
}

static int b64_digit(unsigned char c) {
    if (c >= 'A' && c <= 'Z') return c - 'A';
    if (c >= 'a' && c <= 'z') return c - 'a' + 26;
    if (c >= '0' && c <= '9') return c - '0' + 52;
    if (c == '+') return 62;
    if (c == '/') return 63;
    return -1;
}

static int b64_decode(const char *in, unsigned char *out, size_t *out_len) {
    unsigned val = 0;
    int bits = -8;
    size_t n = 0;
    for (const unsigned char *p = (const unsigned char *)in; *p; p++) {
        if (*p == '=') break;
        int d = b64_digit(*p);
        if (d < 0) return -1;
        val = (val << 6) | (unsigned)d;
        bits += 6;
        if (bits >= 0) {
            out[n++] = (unsigned char)((val >> bits) & 0xff);
            bits -= 8;
        }
    }
    *out_len = n;
    return 0;
}

static void handle_exec(int fd, const char *arg) {
    size_t enc_len = strlen(arg);
    if (enc_len == 0 || enc_len > 4096) {
        write_all(fd, "ERR invalid command encoding\n", strlen("ERR invalid command encoding\n"));
        return;
    }
    unsigned char *cmd = malloc(enc_len + 1);
    char *shell_cmd = malloc(enc_len + 32);
    if (!cmd || !shell_cmd) {
        free(cmd);
        free(shell_cmd);
        write_all(fd, "ERR out of memory\n", strlen("ERR out of memory\n"));
        return;
    }
    size_t cmd_len = 0;
    if (b64_decode(arg, cmd, &cmd_len) != 0 || !cmd_len || memchr(cmd, 0, cmd_len) ||
        cmd_len > 3072) {
        free(cmd);
        free(shell_cmd);
        write_all(fd, "ERR invalid command\n", strlen("ERR invalid command\n"));
        return;
    }
    memcpy(shell_cmd, cmd, cmd_len);
    shell_cmd[cmd_len] = 0;
    /* Capture both streams; keep a fixed count rather than trusting shell data. */
    size_t base_len = strlen(shell_cmd);
    memcpy(shell_cmd + base_len, " 2>&1", 6);
    free(cmd);
    FILE *pipe = popen(shell_cmd, "r");
    if (!pipe) {
        char msg[128];
        int n = snprintf(msg, sizeof(msg), "ERR popen failed errno=%d\n", errno);
        write_all(fd, msg, (size_t)n);
        free(shell_cmd);
        return;
    }
    unsigned char *output = malloc(IO_MAX);
    if (!output) {
        pclose(pipe);
        free(shell_cmd);
        write_all(fd, "ERR out of memory\n", strlen("ERR out of memory\n"));
        return;
    }
    size_t out_len = 0;
    unsigned char chunk[4096];
    size_t got;
    while ((got = fread(chunk, 1, sizeof(chunk), pipe)) > 0) {
        if (out_len < IO_MAX) {
            size_t take = IO_MAX - out_len;
            if (take > got) take = got;
            memcpy(output + out_len, chunk, take);
            out_len += take;
        }
    }
    int status = pclose(pipe);
    int code = 124;
    if (status >= 0) {
        if (WIFEXITED(status)) code = WEXITSTATUS(status);
        else if (WIFSIGNALED(status)) code = 128 + WTERMSIG(status);
    }
    char header[96];
    int hn = snprintf(header, sizeof(header), "OUTPUT %d %zu\n", code, out_len);
    if (write_all(fd, header, (size_t)hn) == 0)
        write_all(fd, output, out_len);
    free(output);
    free(shell_cmd);
}

static void handle_load_ksu(int fd) {
    if (access("/sys/module/kernelsu", F_OK) == 0) {
        write_all(fd, "KSU already_loaded\n", strlen("KSU already_loaded\n"));
        return;
    }
    const char *path = getenv("P780_KSU_MODULE");
    if (!path || !*path) path = KSU_DEFAULT_PATH;
    struct stat st;
    if (lstat(path, &st) != 0) {
        char msg[256];
        int n = snprintf(msg, sizeof(msg),
                         "ERR module_missing path=%s detail=no P780-specific kernelsu.ko deployed\n", path);
        write_all(fd, msg, (size_t)n);
        return;
    }
    if (!S_ISREG(st.st_mode)) {
        write_all(fd, "ERR module_not_regular_file\n", strlen("ERR module_not_regular_file\n"));
        return;
    }
    const char *rt = getenv("P780_RUNTIME_TEXT");
    if (!rt) {
        write_all(fd, "ERR missing_runtime_text\n", strlen("ERR missing_runtime_text\n"));
        return;
    }
    uint64_t runtime_text = strtoull(rt, NULL, 0);
    uint64_t kln = runtime_text + P780_KALLSYMS_LOOKUP_NAME_OFF;
    int mfd = open(path, O_RDONLY | O_CLOEXEC);
    if (mfd < 0) {
        char msg[128];
        int n = snprintf(msg, sizeof(msg), "ERR open_module errno=%d\n", errno);
        write_all(fd, msg, (size_t)n);
        return;
    }
    char params[128];
    snprintf(params, sizeof(params), "kln=0x%llx level=3", (unsigned long long)kln);
    errno = 0;
    long rc = syscall(__NR_finit_module, mfd, params, 0);
    int saved = errno;
    close(mfd);
    if (rc != 0) {
        char msg[160];
        int n = snprintf(msg, sizeof(msg), "ERR finit_module errno=%d\n", saved);
        write_all(fd, msg, (size_t)n);
        return;
    }
    if (access("/sys/module/kernelsu", F_OK) == 0) {
        write_all(fd, "KSU loaded\n", strlen("KSU loaded\n"));
    } else {
        write_all(fd, "ERR module_not_registered_after_finit_module\n", strlen("ERR module_not_registered_after_finit_module\n"));
    }
}

static void handle_shell(int fd) {
    pid_t p = fork();
    if (p < 0) {
        write_all(fd, "ERR shell_fork_failed\n", 22);
        return;
    }
    if (p == 0) {
        if (dup2(fd, STDIN_FILENO) < 0 || dup2(fd, STDOUT_FILENO) < 0 ||
            dup2(fd, STDERR_FILENO) < 0) _exit(126);
        if (fd > STDERR_FILENO) close(fd);
        chdir("/");
        setenv("HOME", "/data/local/tmp", 1);
        execl("/system/bin/sh", "sh", "-i", (char *)NULL);
        execl("/system/bin/sh", "sh", (char *)NULL);
        _exit(127);
    }
    int status; while (waitpid(p, &status, 0) < 0 && errno == EINTR) {}
}

static void handle_client(int fd) {
    char line[LINE_MAX];
    if (read_line(fd, line, sizeof(line)) < 0 || strncmp(line, "AUTH ", 5) != 0 ||
        !token_equal(line + 5, g_token)) {
        write_all(fd, "ERR auth\n", strlen("ERR auth\n"));
        return;
    }
    if (read_line(fd, line, sizeof(line)) < 0) {
        write_all(fd, "ERR request\n", strlen("ERR request\n"));
        return;
    }
    if (!strcmp(line, "PING") || !strcmp(line, "STATUS")) {
        char status[1024];
        build_status(status, sizeof(status));
        write_all(fd, status, strlen(status));
    } else if (!strcmp(line, "LOADKSU")) {
        handle_load_ksu(fd);
    } else if (!strcmp(line, "SHELL")) {
        handle_shell(fd);
    } else if (!strncmp(line, "EXEC ", 5)) {
        handle_exec(fd, line + 5);
    } else {
        write_all(fd, "ERR unknown_request\n", strlen("ERR unknown_request\n"));
    }
}

static int run_daemon(void) {
    char name[96];
    snprintf(name, sizeof(name), "p780-temproot-%.16s", g_token);
    int fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (fd < 0) return 20;
    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    size_t name_len = strlen(name);
    if (name_len + 1 >= sizeof(addr.sun_path)) {
        close(fd);
        return 21;
    }
    memcpy(addr.sun_path + 1, name, name_len);
    socklen_t addr_len = (socklen_t)(offsetof(struct sockaddr_un, sun_path) + 1 + name_len);
    if (bind(fd, (struct sockaddr *)&addr, addr_len) != 0) {
        close(fd);
        return 22;
    }
    if (listen(fd, 8) != 0) {
        close(fd);
        return 23;
    }
    for (;;) {
        int cfd = accept4(fd, NULL, NULL, SOCK_CLOEXEC);
        if (cfd < 0) {
            if (errno == EINTR) continue;
            continue;
        }
        pid_t worker = fork();
        if (worker == 0) {
            handle_client(cfd);
            close(cfd);
            _exit(0);
        }
        close(cfd);
        while (waitpid(-1, NULL, WNOHANG) > 0) {}
    }
}

int main(void) {
    g_token = getenv("P780_ROOT_TOKEN");
    if (!token_valid(g_token)) return 10;
    signal(SIGPIPE, SIG_IGN);
    signal(SIGHUP, SIG_IGN);
    /* The Shizuku/ADB command runner must observe EOF as soon as the exploit
     * command returns. Drop all inherited pipe fds, including the exploit's
     * saved stdout duplicate. */
    int nullfd = open("/dev/null", O_RDWR | O_CLOEXEC);
    if (nullfd >= 0) {
        dup2(nullfd, STDIN_FILENO);
        dup2(nullfd, STDOUT_FILENO);
        dup2(nullfd, STDERR_FILENO);
    }
    for (int fd = 3; fd < 1024; fd++)
        close(fd);
    pid_t child = fork();
    if (child < 0) _exit(30);
    if (child > 0) _exit(0);
    if (setsid() < 0) _exit(31);
    signal(SIGHUP, SIG_IGN);
    signal(SIGPIPE, SIG_IGN);
    _exit(run_daemon());
}
