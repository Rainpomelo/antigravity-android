#define _POSIX_C_SOURCE 200809L
#include <errno.h>
#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

static int is_exec_file(const char *path) {
    return path && path[0] != '\0' && access(path, X_OK) == 0;
}

static int is_readable_file(const char *path) {
    return path && path[0] != '\0' && access(path, R_OK) == 0;
}

int main(int argc, char **argv) {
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

    char home_script[PATH_MAX];
    home_script[0] = '\0';
    const char *home = getenv("HOME");
    if (home != NULL && home[0] != '\0') {
        snprintf(home_script, sizeof(home_script), "%s/bin/phone-ctl.sh", home);
    }

    const char *env_script = getenv("AGY_PHONE_CTL_SCRIPT");
    const char *candidates[4] = {
        env_script,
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
