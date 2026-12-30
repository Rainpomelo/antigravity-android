#define _XOPEN_SOURCE 600
#define _DEFAULT_SOURCE

#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <termios.h>
#include <unistd.h>

static volatile sig_atomic_t g_term_requested = 0;

static void handle_signal(int sig) {
    (void)sig;
    g_term_requested = 1;
}

static int write_all(int fd, const unsigned char *buf, size_t len) {
    size_t off = 0;
    while (off < len) {
        ssize_t n = write(fd, buf + off, len - off);
        if (n < 0) {
            if (errno == EINTR) continue;
            if (errno == EAGAIN || errno == EWOULDBLOCK) {
                struct pollfd pfd;
                pfd.fd = fd;
                pfd.events = POLLOUT;
                pfd.revents = 0;
                (void)poll(&pfd, 1, 50);
                continue;
            }
            return -1;
        }
        if (n == 0) return -1;
        off += (size_t)n;
    }
    return 0;
}

static void drain_master(int master_fd, int out_fd) {
    unsigned char buf[8192];
    for (;;) {
        struct pollfd pfd;
        pfd.fd = master_fd;
        pfd.events = POLLIN;
        pfd.revents = 0;
        int rc = poll(&pfd, 1, 20);
        if (rc <= 0) break;
        if (!(pfd.revents & POLLIN)) break;
        ssize_t n = read(master_fd, buf, sizeof(buf));
        if (n <= 0) break;
        if (out_fd >= 0) {
            (void)write_all(out_fd, buf, (size_t)n);
        }
    }
}

static int wait_child_briefly(pid_t child_pid, int master_fd, int out_fd, int timeout_ms, int *out_status) {
    int elapsed = 0;
    const int step_ms = 25;
    while (elapsed < timeout_ms) {
        drain_master(master_fd, out_fd);
        pid_t w = waitpid(child_pid, out_status, WNOHANG);
        if (w == child_pid) return 1;
        if (w < 0 && errno == ECHILD) return 1;
        usleep((useconds_t)step_ms * 1000U);
        elapsed += step_ms;
    }
    return 0;
}

static void parse_positive_ushort(const char *s, unsigned short *out) {
    if (!s || !s[0]) return;
    char *end = NULL;
    long v = strtol(s, &end, 10);
    if (end != s && *end == '\0' && v >= 10 && v <= 1000) {
        *out = (unsigned short)v;
    }
}

int main(int argc, char **argv) {
    unsigned short cols = 120;
    unsigned short rows = 36;
    int argi = 1;

    while (argi < argc) {
        if (strcmp(argv[argi], "--") == 0) {
            argi++;
            break;
        } else if (strcmp(argv[argi], "--cols") == 0 && argi + 1 < argc) {
            parse_positive_ushort(argv[argi + 1], &cols);
            argi += 2;
        } else if (strcmp(argv[argi], "--rows") == 0 && argi + 1 < argc) {
            parse_positive_ushort(argv[argi + 1], &rows);
            argi += 2;
        } else {
            break;
        }
    }

    if (argi >= argc) {
        fprintf(stderr, "Usage: %s [--cols N] [--rows N] [--] <program> [args...]\n", argv[0]);
        return 2;
    }

    int master_fd = posix_openpt(O_RDWR | O_NOCTTY);
    if (master_fd < 0) {
        perror("posix_openpt");
        return 1;
    }
    if (grantpt(master_fd) != 0) {
        perror("grantpt");
        close(master_fd);
        return 1;
    }
    if (unlockpt(master_fd) != 0) {
        perror("unlockpt");
        close(master_fd);
        return 1;
    }

    char slave_name[128];
    if (ptsname_r(master_fd, slave_name, sizeof(slave_name)) != 0) {
        perror("ptsname_r");
        close(master_fd);
        return 1;
    }

    struct winsize ws;
    memset(&ws, 0, sizeof(ws));
    ws.ws_col = cols;
    ws.ws_row = rows;
    (void)ioctl(master_fd, TIOCSWINSZ, &ws);

    int orig_flags = fcntl(master_fd, F_GETFD);
    if (orig_flags >= 0) {
        (void)fcntl(master_fd, F_SETFD, orig_flags | FD_CLOEXEC);
    }

    struct sigaction sa;
    memset(&sa, 0, sizeof(sa));
    sa.sa_handler = handle_signal;
    sigemptyset(&sa.sa_mask);
    sa.sa_flags = 0;
    (void)sigaction(SIGTERM, &sa, NULL);
    (void)sigaction(SIGINT, &sa, NULL);
    (void)sigaction(SIGHUP, &sa, NULL);

    struct sigaction sa_ign;
    memset(&sa_ign, 0, sizeof(sa_ign));
    sa_ign.sa_handler = SIG_IGN;
    sigemptyset(&sa_ign.sa_mask);
    (void)sigaction(SIGPIPE, &sa_ign, NULL);

    pid_t pid = fork();
    if (pid < 0) {
        perror("fork");
        close(master_fd);
        return 1;
    }

    if (pid == 0) {
        /* Child: new session & controlling PTY so pgid == pid */
        (void)signal(SIGTERM, SIG_DFL);
        (void)signal(SIGINT, SIG_DFL);
        (void)signal(SIGHUP, SIG_DFL);
        (void)signal(SIGPIPE, SIG_DFL);

        if (setsid() < 0) {
            perror("setsid");
            _exit(126);
        }

        int slave_fd = open(slave_name, O_RDWR);
        if (slave_fd < 0) {
            perror("open slave pty");
            _exit(126);
        }

        (void)ioctl(slave_fd, TIOCSCTTY, 0);
        (void)ioctl(slave_fd, TIOCSWINSZ, &ws);

        struct termios tio;
        if (tcgetattr(slave_fd, &tio) == 0) {
            tio.c_lflag |= (ISIG | ICANON | ECHO | ECHOE | ECHOK);
            tio.c_iflag |= ICRNL;
            tio.c_oflag |= (OPOST | ONLCR);
            (void)tcsetattr(slave_fd, TCSANOW, &tio);
        }

        if (dup2(slave_fd, STDIN_FILENO) < 0 ||
            dup2(slave_fd, STDOUT_FILENO) < 0 ||
            dup2(slave_fd, STDERR_FILENO) < 0) {
            perror("dup2");
            _exit(126);
        }
        if (slave_fd > STDERR_FILENO) {
            close(slave_fd);
        }
        close(master_fd);

        execvp(argv[argi], &argv[argi]);
        perror("execvp");
        _exit(127);
    }

    int stdin_open = 1;
    int stdout_open = 1;
    int status = 0;
    int child_reaped = 0;
    unsigned char buf[8192];

    while (!g_term_requested) {
        struct pollfd fds[2];
        nfds_t nfds = 0;
        int master_idx = -1;
        int stdin_idx = -1;

        fds[nfds].fd = master_fd;
        fds[nfds].events = POLLIN;
        fds[nfds].revents = 0;
        master_idx = (int)nfds++;

        if (stdin_open) {
            fds[nfds].fd = STDIN_FILENO;
            fds[nfds].events = POLLIN;
            fds[nfds].revents = 0;
            stdin_idx = (int)nfds++;
        }

        int rc = poll(fds, nfds, 100);
        if (rc < 0) {
            if (errno == EINTR) continue;
            break;
        }

        if (master_idx >= 0 && (fds[master_idx].revents & (POLLIN | POLLHUP | POLLERR))) {
            ssize_t n = read(master_fd, buf, sizeof(buf));
            if (n > 0) {
                if (stdout_open && write_all(STDOUT_FILENO, buf, (size_t)n) != 0) {
                    stdout_open = 0;
                }
            } else if (n == 0 || (n < 0 && errno == EIO)) {
                break;
            }
        }

        if (stdin_idx >= 0 && (fds[stdin_idx].revents & (POLLIN | POLLHUP | POLLERR))) {
            ssize_t n = read(STDIN_FILENO, buf, sizeof(buf));
            if (n > 0) {
                if (write_all(master_fd, buf, (size_t)n) != 0) {
                    break;
                }
            } else if (n == 0 || (n < 0 && errno != EINTR)) {
                stdin_open = 0;
                break;
            }
        }

        pid_t w = waitpid(pid, &status, WNOHANG);
        if (w == pid) {
            drain_master(master_fd, stdout_open ? STDOUT_FILENO : -1);
            child_reaped = 1;
            break;
        }
    }

    /* Clean orphan-free teardown of the entire child process group */
    if (!child_reaped) {
        int out_fd = stdout_open ? STDOUT_FILENO : -1;
        if (!stdin_open && !g_term_requested) {
            /* Give caller's graceful hangup (e.g. F7) a short window to exit */
            if (wait_child_briefly(pid, master_fd, out_fd, 400, &status)) {
                child_reaped = 1;
            }
        }
        if (!child_reaped) {
            (void)kill(-pid, SIGTERM);
            if (wait_child_briefly(pid, master_fd, out_fd, 1500, &status)) {
                child_reaped = 1;
            }
        }
        if (!child_reaped) {
            (void)kill(-pid, SIGKILL);
            while (waitpid(pid, &status, 0) < 0 && errno == EINTR) {
            }
        }
    }

    close(master_fd);

    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return 128 + WTERMSIG(status);
    return 0;
}
