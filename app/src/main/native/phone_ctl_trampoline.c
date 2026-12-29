#define _POSIX_C_SOURCE 200809L
#include <arpa/inet.h>
#include <ctype.h>
#include <errno.h>
#include <limits.h>
#include <netinet/in.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/time.h>
#include <unistd.h>

static int is_exec_file(const char *path) {
    return path && path[0] != '\0' && access(path, X_OK) == 0;
}

static int is_readable_file(const char *path) {
    return path && path[0] != '\0' && access(path, R_OK) == 0;
}

static int is_unreserved(unsigned char c) {
    return (c >= 'A' && c <= 'Z') ||
           (c >= 'a' && c <= 'z') ||
           (c >= '0' && c <= '9') ||
           c == '-' || c == '_' || c == '.' || c == '~';
}

static char *url_encode(const char *src, size_t len, size_t *out_len) {
    static const char hex[] = "0123456789ABCDEF";
    char *dst = (char *)malloc(len * 3 + 1);
    if (dst == NULL) {
        return NULL;
    }
    size_t j = 0;
    for (size_t i = 0; i < len; i++) {
        unsigned char c = (unsigned char)src[i];
        if (is_unreserved(c)) {
            dst[j++] = (char)c;
        } else {
            dst[j++] = '%';
            dst[j++] = hex[(c >> 4) & 0x0F];
            dst[j++] = hex[c & 0x0F];
        }
    }
    dst[j] = '\0';
    if (out_len != NULL) {
        *out_len = j;
    }
    return dst;
}

static int parse_json_int(const char *json, const char *key, int *out_val) {
    const char *p = strstr(json, key);
    if (p == NULL) return -1;
    p += strlen(key);
    while (*p == ' ' || *p == '\t' || *p == '\r' || *p == '\n') p++;
    if (*p != ':') return -1;
    p++;
    while (*p == ' ' || *p == '\t' || *p == '\r' || *p == '\n') p++;
    char *end = NULL;
    long v = strtol(p, &end, 10);
    if (end == p || v < 1 || v > 65535) return -1;
    *out_val = (int)v;
    return 0;
}

static int parse_json_string(const char *json, const char *key, char *out_buf, size_t buf_sz) {
    if (buf_sz < 2) return -1;
    const char *p = strstr(json, key);
    if (p == NULL) return -1;
    p += strlen(key);
    while (*p == ' ' || *p == '\t' || *p == '\r' || *p == '\n') p++;
    if (*p != ':') return -1;
    p++;
    while (*p == ' ' || *p == '\t' || *p == '\r' || *p == '\n') p++;
    if (*p != '"') return -1;
    p++;
    size_t i = 0;
    while (*p != '\0' && *p != '"') {
        unsigned char c = (unsigned char)*p;
        if (c < 0x20 || c == 0x7F || c == '\\') {
            return -1;
        }
        if (i + 1 >= buf_sz) return -1;
        out_buf[i++] = (char)c;
        p++;
    }
    if (*p != '"' || i == 0) return -1;
    out_buf[i] = '\0';
    return 0;
}

static int read_endpoint_config(int *out_port, char *out_token, size_t token_sz) {
    const char *candidates[3] = {
        getenv("AGY_PHONE_CTL_EP"),
        "/data/user/0/com.antigravity.mobile/cache/phone_ctl_endpoint.json",
        "/data/data/com.antigravity.mobile/cache/phone_ctl_endpoint.json"
    };
    const char *ep_path = NULL;
    for (int i = 0; i < 3; i++) {
        if (is_readable_file(candidates[i])) {
            ep_path = candidates[i];
            break;
        }
    }
    if (ep_path == NULL) {
        return -1;
    }

    FILE *fp = fopen(ep_path, "rb");
    if (fp == NULL) {
        return -1;
    }
    char json[2049];
    size_t n = fread(json, 1, sizeof(json) - 1, fp);
    fclose(fp);
    json[n] = '\0';
    if (n == 0) {
        return -1;
    }
    if (parse_json_int(json, "\"port\"", out_port) != 0) {
        return -1;
    }
    if (parse_json_string(json, "\"token\"", out_token, token_sz) != 0) {
        return -1;
    }
    return 0;
}

static int handle_xdg_open_fail(const char *url, const char *reason, int err_code) {
    if (err_code != 0) {
        fprintf(stderr, "xdg-open: %s: %s\n%s\n", reason, strerror(err_code), url);
    } else {
        fprintf(stderr, "xdg-open: %s\n%s\n", reason, url);
    }
    if (geteuid() == 0) {
        execl("/system/bin/am", "am", "start", "-a", "android.intent.action.VIEW", "-d", url, (char *)NULL);
    }
    return 1;
}

static int handle_xdg_open(int argc, char **argv) {
    if (argc < 2 || argv[1] == NULL || argv[1][0] == '\0') {
        fprintf(stderr, "Usage: xdg-open <url>\n");
        return 1;
    }
    const char *url = argv[1];
    size_t url_len = strlen(url);
    if (url_len > 16384) {
        fprintf(stderr, "xdg-open: url too long\n");
        return 1;
    }

    int port = 0;
    char token[257];
    if (read_endpoint_config(&port, token, sizeof(token)) != 0) {
        return handle_xdg_open_fail(url, "cannot read PhoneControlServer endpoint", errno);
    }

    size_t enc_len = 0;
    char *enc = url_encode(url, url_len, &enc_len);
    if (enc == NULL) {
        return handle_xdg_open_fail(url, "out of memory", ENOMEM);
    }

    size_t req_cap = enc_len + 512;
    char *req = (char *)malloc(req_cap);
    if (req == NULL) {
        free(enc);
        return handle_xdg_open_fail(url, "out of memory", ENOMEM);
    }
    int req_len = snprintf(
        req,
        req_cap,
        "POST /url?uri=%s HTTP/1.1\r\n"
        "Host: 127.0.0.1:%d\r\n"
        "X-Agy-Token: %s\r\n"
        "Content-Length: 0\r\n"
        "Connection: close\r\n"
        "\r\n",
        enc,
        port,
        token
    );
    free(enc);
    if (req_len <= 0 || (size_t)req_len >= req_cap) {
        free(req);
        return handle_xdg_open_fail(url, "failed to format HTTP request", 0);
    }

    int fd = socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) {
        int saved_err = errno;
        free(req);
        return handle_xdg_open_fail(url, "socket failed", saved_err);
    }

    struct timeval tv;
    tv.tv_sec = 3;
    tv.tv_usec = 0;
    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &tv, sizeof(tv));
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof(tv));

    struct sockaddr_in addr;
    memset(&addr, 0, sizeof(addr));
    addr.sin_family = AF_INET;
    addr.sin_port = htons((uint16_t)port);
    addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);

    while (connect(fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        if (errno == EINTR) continue;
        int saved_err = errno;
        close(fd);
        free(req);
        return handle_xdg_open_fail(url, "connect to PhoneControlServer failed", saved_err);
    }

    size_t sent = 0;
    while (sent < (size_t)req_len) {
        ssize_t n = send(fd, req + sent, (size_t)req_len - sent, 0);
        if (n < 0) {
            if (errno == EINTR) continue;
            int saved_err = errno;
            close(fd);
            free(req);
            return handle_xdg_open_fail(url, "send failed", saved_err);
        }
        if (n == 0) {
            close(fd);
            free(req);
            return handle_xdg_open_fail(url, "connection closed during send", 0);
        }
        sent += (size_t)n;
    }
    free(req);

    char resp[512];
    size_t total = 0;
    while (total < sizeof(resp) - 1) {
        ssize_t n = recv(fd, resp + total, sizeof(resp) - 1 - total, 0);
        if (n < 0) {
            if (errno == EINTR) continue;
            int saved_err = errno;
            close(fd);
            return handle_xdg_open_fail(url, "recv failed", saved_err);
        }
        if (n == 0) break;
        total += (size_t)n;
        resp[total] = '\0';
        if (strchr(resp, '\n') != NULL) break;
    }
    close(fd);
    resp[total] = '\0';

    if (strncmp(resp, "HTTP/1.", 7) == 0 && strstr(resp, " 200") != NULL) {
        const char *eol = strchr(resp, '\n');
        const char *code = strstr(resp, " 200");
        if (eol == NULL || code < eol) {
            return 0;
        }
    }

    char *cr = strchr(resp, '\r');
    if (cr != NULL) *cr = '\0';
    char *lf = strchr(resp, '\n');
    if (lf != NULL) *lf = '\0';
    return handle_xdg_open_fail(url, total > 0 ? resp : "empty HTTP response", 0);
}

int main(int argc, char **argv) {
    const char *prog = (argc > 0 && argv[0] != NULL) ? argv[0] : "";
    const char *base = strrchr(prog, '/');
    base = (base != NULL) ? base + 1 : prog;
    if (strcmp(base, "xdg-open") == 0) {
        return handle_xdg_open(argc, argv);
    }

    char self_path[PATH_MAX];
    char lib_dir[PATH_MAX];
    ssize_t n = readlink("/proc/self/exe", self_path, sizeof(self_path) - 1);
    if (n > 0) {
        self_path[n] = '\0';
        char *slash = strrchr(self_path, '/');
        if (slash != NULL) {
            *slash = '\0';
            snprintf(lib_dir, sizeof(lib_dir), "%s", self_path);
        } else {
            lib_dir[0] = '\0';
        }
    } else {
        lib_dir[0] = '\0';
    }

    char bash_buf[PATH_MAX];
    const char *env_bash = getenv("AGY_BASH");
    const char *bash_path = NULL;
    if (is_exec_file(env_bash)) {
        bash_path = env_bash;
    } else if (lib_dir[0] != '\0') {
        snprintf(bash_buf, sizeof(bash_buf), "%s/libbash.so", lib_dir);
        if (is_exec_file(bash_buf)) {
            bash_path = bash_buf;
        }
    }
    if (bash_path == NULL && is_exec_file("/data/adb/agy-root/bin/bash")) {
        bash_path = "/data/adb/agy-root/bin/bash";
    }
    if (bash_path == NULL) {
        fprintf(stderr, "ERROR: phone-ctl could not locate bash binary\n");
        return 127;
    }

    if (getenv("AGY_JQ") == NULL && lib_dir[0] != '\0') {
        char jq_buf[PATH_MAX];
        snprintf(jq_buf, sizeof(jq_buf), "%s/libjq.so", lib_dir);
        if (is_exec_file(jq_buf)) {
            setenv("AGY_JQ", jq_buf, 0);
        }
    }

    if (getenv("AGY_BUSYBOX") == NULL && lib_dir[0] != '\0') {
        char bb_buf[PATH_MAX];
        snprintf(bb_buf, sizeof(bb_buf), "%s/libbusybox.so", lib_dir);
        if (is_exec_file(bb_buf)) {
            setenv("AGY_BUSYBOX", bb_buf, 0);
        }
    }

    char home_script[PATH_MAX];
    home_script[0] = '\0';
    const char *home = getenv("HOME");
    if (home != NULL && home[0] != '\0') {
        snprintf(home_script, sizeof(home_script), "%s/bin/phone-ctl.sh", home);
    }

    const char *candidates[4] = {
        getenv("AGY_PHONE_CTL_SCRIPT"),
        home_script[0] != '\0' ? home_script : NULL,
        "/data/user/0/com.antigravity.mobile/files/home/bin/phone-ctl.sh",
        "/data/user/0/com.antigravity.mobile/files/phone-ctl.sh"
    };

    const char *script_path = NULL;
    for (int i = 0; i < 4; i++) {
        if (is_readable_file(candidates[i])) {
            script_path = candidates[i];
            break;
        }
    }
    if (script_path == NULL) {
        fprintf(stderr, "ERROR: phone-ctl.sh not found\n");
        return 127;
    }

    char **new_argv = (char **)calloc((size_t)(argc + 2), sizeof(char *));
    if (new_argv == NULL) {
        fprintf(stderr, "ERROR: out of memory\n");
        return 127;
    }
    new_argv[0] = "bash";
    new_argv[1] = (char *)script_path;
    for (int i = 1; i < argc; i++) {
        new_argv[i + 1] = argv[i];
    }
    new_argv[argc + 1] = NULL;

    execv(bash_path, new_argv);
    fprintf(stderr, "ERROR: execv(%s) failed: %s\n", bash_path, strerror(errno));
    free(new_argv);
    return 127;
}
