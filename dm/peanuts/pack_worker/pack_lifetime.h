// Private preparation lifetime: worker.lock byte 0 belongs to Java; byte 1 is an
// inherited open-file-description lease. The pipe has exactly one writer, in
// the owning :pack process. No pathname on the data volume or PID registry.
#ifndef NXPACK_LIFETIME_H
#define NXPACK_LIFETIME_H
#include <errno.h>
#include <stdlib.h>
#include <string.h>
#ifdef __linux__
#include <fcntl.h>
#include <poll.h>
#include <pthread.h>
#include <signal.h>
#include <stdio.h>
#include <sys/stat.h>
#include <unistd.h>

static inline void nxpack_lifetime_stop(int fds[3]) {
    if (fds[1] >= 0) { close(fds[1]); fds[1] = -1; }
}
static inline void nxpack_lifetime_end(int fds[3]) {
    nxpack_lifetime_stop(fds);
    for (int i = 0; i < 3; i++) if (fds[i] >= 0) { close(fds[i]); fds[i] = -1; }
}
static inline int nxpack_lifetime_start(int fds[3], const char *path) {
    fds[0] = fds[1] = fds[2] = -1;
    fds[2] = open(path, O_RDWR | O_CLOEXEC | O_NOFOLLOW);
    if (fds[2] < 0) return -1;
    // Refuse a replacement owner while any previous descendant (even before
    // exec/main) still holds this generation. Downgrade on the same OFD, no gap.
    struct flock lease = {.l_type = F_WRLCK, .l_whence = SEEK_SET, .l_start = 1, .l_len = 1};
    if (fcntl(fds[2], F_OFD_SETLK, &lease)) goto fail;
    lease.l_type = F_RDLCK;
    if (fcntl(fds[2], F_OFD_SETLK, &lease)) goto fail;
    if (pipe2(fds, O_CLOEXEC)) goto fail;
    return 0;
fail:;
    int error = errno;
    nxpack_lifetime_end(fds);
    errno = error;
    return -1;
}

static int nxpack_death_fd;
static void *nxpack_lifetime_watch_thread(void *unused) {
    (void)unused;
    struct pollfd p = {.fd = nxpack_death_fd, .events = POLLIN};
    while (poll(&p, 1, -1) < 0 && errno == EINTR) {}
    // SIGKILL stops native translation/decode too, not just Python bytecode.
    // The kernel releases the inherited lease only once this process is dead.
    kill(getpid(), SIGKILL);
    _exit(1);
}
static inline int nxpack_lifetime_watch(void) {
    const char *value = getenv("NXPACK_LIFETIME");
    if (!value || !*value) {
        const char *required = getenv("NXPACK_LIFETIME_REQUIRED");
        if (!required || strcmp(required, "1")) return 0;   // standalone/non-Android worker
        errno = EINVAL; return -1;
    }
    int readfd, leasefd; char extra;
    if (sscanf(value, "%d:%d%c", &readfd, &leasefd, &extra) != 2 || readfd < 0 || leasefd < 0 || readfd == leasefd) {
        errno = EINVAL; return -1;
    }
    struct stat pipe_stat, lease_stat;
    if (fstat(readfd, &pipe_stat) || fstat(leasefd, &lease_stat)) return -1;
    if (!S_ISFIFO(pipe_stat.st_mode) || !S_ISREG(lease_stat.st_mode) || (fcntl(readfd, F_GETFL) & O_ACCMODE) != O_RDONLY) {
        errno = EINVAL; return -1;
    }
    struct flock lease = {.l_type = F_RDLCK, .l_whence = SEEK_SET, .l_start = 1, .l_len = 1};
    if (fcntl(leasefd, F_OFD_SETLK, &lease) || fcntl(readfd, F_SETFD, FD_CLOEXEC) || fcntl(leasefd, F_SETFD, FD_CLOEXEC)) return -1;
    struct pollfd p = {.fd = readfd, .events = POLLIN};
    int ready;
    do { ready = poll(&p, 1, 0); } while (ready < 0 && errno == EINTR);
    if (ready != 0) { if (ready > 0) errno = ECANCELED; return -1; }
    nxpack_death_fd = readfd;
    pthread_t thread;
    int error = pthread_create(&thread, NULL, nxpack_lifetime_watch_thread, NULL);
    if (error) { errno = error; return -1; }
    pthread_detach(thread);
    char armed[32];
    snprintf(armed, sizeof armed, "%ld", (long)getpid());
    if (setenv("NXPACK_LIFETIME_ARMED", armed, 1)) return -1;
    return 0;
}
#else
static inline void nxpack_lifetime_stop(int fds[3]) { (void)fds; }
static inline void nxpack_lifetime_end(int fds[3]) { (void)fds; }
static inline int nxpack_lifetime_start(int fds[3], const char *path) { (void)fds; (void)path; errno = ENOTSUP; return -1; }
static inline int nxpack_lifetime_watch(void) {
    const char *value = getenv("NXPACK_LIFETIME");
    const char *required = getenv("NXPACK_LIFETIME_REQUIRED");
    if ((!value || !*value) && (!required || strcmp(required, "1"))) return 0;
    errno = ENOTSUP; return -1;
}
#endif
#endif
