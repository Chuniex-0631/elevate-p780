#define _GNU_SOURCE
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <sched.h>
#include <stdio.h>
#include <string.h>
#include <sys/mount.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <unistd.h>

static int put(const char *path, const char *s, mode_t mode) {
    int fd = open(path, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, mode);
    if (fd < 0) return -1;
    ssize_t n = write(fd, s, strlen(s));
    close(fd); chmod(path, mode);
    return n == (ssize_t)strlen(s) ? 0 : -1;
}

int main(int argc, char **argv) {
    const char *base = "/data/local/tmp/su-mirror";
    DIR *d; struct dirent *de; int nsfd, dirs = 0, files = 0, links = 0, fails = 0;
    char src[512], dst[512], target[512];
    nsfd = open("/proc/1/ns/mnt", O_RDONLY | O_CLOEXEC);
    if (nsfd < 0 || setns(nsfd, CLONE_NEWNS) != 0) {
        printf("SETNS_ERR errno=%d %s\n", errno, strerror(errno)); return 2;
    }
    close(nsfd);
    mkdir(base, 0755);
    if (mount("tmpfs", base, "tmpfs", 0, "mode=0755,size=4m") != 0) {
        printf("TMPFS_ERR errno=%d %s\n", errno, strerror(errno)); return 3;
    }
    d = opendir("/system");
    if (!d) { printf("OPENDIR_ERR errno=%d\n", errno); return 4; }
    while ((de = readdir(d)) != NULL) {
        struct stat st;
        if (!strcmp(de->d_name, ".") || !strcmp(de->d_name, "..")) continue;
        snprintf(src, sizeof(src), "/system/%s", de->d_name);
        snprintf(dst, sizeof(dst), "%s/%s", base, de->d_name);
        if (lstat(src, &st) != 0) continue;
        if (S_ISLNK(st.st_mode)) {
            ssize_t n = readlink(src, target, sizeof(target) - 1);
            if (n > 0) { target[n] = 0; if (symlink(target, dst) == 0) links++; else { printf("LINK_FAIL %s errno=%d\n", de->d_name, errno); fails++; } }
        } else if (S_ISDIR(st.st_mode)) {
            if (mkdir(dst, st.st_mode & 07777) == 0 && mount(src, dst, NULL, MS_BIND | MS_REC, NULL) == 0) dirs++;
            else { printf("BIND_DIR_FAIL %s errno=%d %s\n", de->d_name, errno, strerror(errno)); fails++; }
        } else {
            int fd = open(dst, O_CREAT | O_WRONLY | O_CLOEXEC, 0600); if (fd >= 0) close(fd);
            if (fd >= 0 && mount(src, dst, NULL, MS_BIND, NULL) == 0) files++;
            else { printf("BIND_FILE_FAIL %s errno=%d %s\n", de->d_name, errno, strerror(errno)); fails++; }
        }
    }
    closedir(d);
    snprintf(dst, sizeof(dst), "%s/xbin", base); mkdir(dst, 0755);
    snprintf(dst, sizeof(dst), "%s/xbin/su", base);
    if (argc > 1) {
        int srcfd = open(argv[1], O_RDONLY | O_CLOEXEC), dstfd;
        char copybuf[8192]; ssize_t nr;
        if (srcfd < 0) { printf("OPEN_SU_ERR errno=%d\n", errno); return 5; }
        dstfd = open(dst, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0755);
        if (dstfd < 0) { printf("WRITE_SU_ERR errno=%d\n", errno); return 5; }
        while ((nr = read(srcfd, copybuf, sizeof(copybuf))) > 0) {
            if (write(dstfd, copybuf, (size_t)nr) != nr) { printf("COPY_SU_ERR errno=%d\n", errno); return 5; }
        }
        close(srcfd); close(dstfd); chmod(dst, 0755);
    } else if (put(dst, "#!/system/bin/sh\necho SU_MIRROR_PROBE_OK\nid\n", 0755) != 0) {
        printf("WRITE_SU_ERR errno=%d\n", errno); return 5;
    }
    if (mount(base, "/system", NULL, MS_BIND | MS_REC, NULL) != 0) {
        printf("BIND_ROOT_ERR errno=%d %s\n", errno, strerror(errno)); return 6;
    }
    printf("MIRROR_MOUNT_OK dirs=%d files=%d links=%d fails=%d\n", dirs, files, links, fails);
    return fails ? 7 : 0;
}
