/* P780 Root Studio su compatibility client (one-shot -c MVP).
 * Contains no root credential: Root Studio authenticates SO_PEERCRED and owns
 * the rootd token and policy. */
#include <errno.h>
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <signal.h>
#include <unistd.h>

static int write_all(int fd, const void *buf, size_t n) {
    const char *p = buf;
    while (n) { ssize_t r = send(fd, p, n, MSG_NOSIGNAL); if (r <= 0) return -1; p += r; n -= (size_t)r; }
    return 0;
}

int main(int argc, char **argv) {
    const char *cmd = NULL;
    for (int i = 1; i < argc; i++) {
        if (!strcmp(argv[i], "-c") && i + 1 < argc) { cmd = argv[++i]; }
        else if (!strcmp(argv[i], "-s") && i + 1 < argc) { i++; }
        else if (!strcmp(argv[i], "--")) { if (i + 1 < argc) cmd = argv[i + 1]; break; }
        else { fprintf(stderr, "P780 Root Studio su: unsupported argument %s\n", argv[i]); return 2; }
    }
    int fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (fd < 0) { perror("su socket"); return 125; }
    struct sockaddr_un a; memset(&a, 0, sizeof(a)); a.sun_family = AF_UNIX;
    const char *name = "p780-su"; size_t nl = strlen(name);
    memcpy(a.sun_path + 1, name, nl);
    socklen_t alen = (socklen_t)(offsetof(struct sockaddr_un, sun_path) + 1 + nl);
    if (connect(fd, (struct sockaddr *)&a, alen) != 0) {
        fprintf(stderr, "P780 Root Studio su: gateway unavailable (%s). Is temporary Root active?\n", strerror(errno));
        return 126;
    }
    if (cmd) {
        size_t clen = strlen(cmd); char hdr[64];
        if (clen > 16000) { fprintf(stderr, "su command too long\n"); return 125; }
        int hn = snprintf(hdr, sizeof(hdr), "SU1 %zu\n", clen);
        if (write_all(fd, hdr, (size_t)hn) != 0 || write_all(fd, cmd, clen) != 0) {
            fprintf(stderr, "P780 Root Studio su: request failed\n"); return 125;
        }
        shutdown(fd, SHUT_WR);
    } else {
        if (write_all(fd, "SU2\n", 4) != 0) { fprintf(stderr, "su request failed\n"); return 125; }
    }
    FILE *f = fdopen(fd, "r"); if (!f) return 125;
    char head[4096];
    if (!fgets(head, sizeof(head), f)) { fprintf(stderr, "P780 Root Studio su: empty response\n"); return 125; }
    if (!cmd) {
        if (strncmp(head, "RDY", 3) == 0) {
            pid_t relay = fork();
            if (relay == 0) {
                char buf[8192]; ssize_t n;
                while ((n = read(STDIN_FILENO, buf, sizeof(buf))) > 0) {
                    if (write_all(fd, buf, (size_t)n) != 0) break;
                }
                shutdown(fd, SHUT_WR); _exit(0);
            }
            char buf[8192]; size_t n;
            while ((n = fread(buf, 1, sizeof(buf), f)) > 0) { fwrite(buf, 1, n, stdout); fflush(stdout); }
            if (relay > 0) { kill(relay, SIGTERM); waitpid(relay, NULL, 0); }
            return 0;
        }
    }
    int code = 125; unsigned long len = 0;
    if (sscanf(head, "OK %d %lu", &code, &len) == 2) {
        unsigned char buf[8192];
        while (len) {
            size_t want = len > sizeof(buf) ? sizeof(buf) : (size_t)len;
            size_t got = fread(buf, 1, want, f); if (!got) break;
            fwrite(buf, 1, got, stdout); fflush(stdout); len -= got;
        }
        return code;
    }
    if (sscanf(head, "ERR %d ", &code) == 1) {
        char *q = strchr(head, ' '); q = q ? strchr(q + 1, ' ') : NULL;
        char *msg = q ? q + 1 : head;
        fprintf(stderr, "%s", msg); if (!strchr(msg, '\n')) fputc('\n', stderr);
        return code;
    }
    fprintf(stderr, "P780 Root Studio su: malformed response\n"); return 125;
}
