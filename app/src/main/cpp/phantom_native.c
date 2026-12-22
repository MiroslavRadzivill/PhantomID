#define _GNU_SOURCE
#include <dirent.h>
#include <dlfcn.h>
#include <elf.h>
#include <errno.h>
#include <fcntl.h>
#include <jni.h>
#include <link.h>
#include <net/if.h>
#include <pthread.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/system_properties.h>
#include <sys/utsname.h>
#include <unistd.h>

#ifndef SIOCGIFHWADDR
#define SIOCGIFHWADDR 0x8927
#endif

#define MAX_PROPS 128
#define MAX_KEY_LEN 96
#define MAX_VAL_LEN 160

typedef struct {
    char key[MAX_KEY_LEN];
    char val[MAX_VAL_LEN];
} PropEntry;

static PropEntry g_props[MAX_PROPS];
static int g_prop_count = 0;

static char g_wifi_mac[32] = {0};
static unsigned char g_wifi_mac_bytes[6] = {0};
static int g_has_wifi_mac = 0;

static char g_pkg_name[128] = {0};
static char g_sandbox_root[256] = {0};
static int g_sandbox_mode = 0; /* 0=off, 1=markers, 2=strict */

static int g_proc_virtualize = 1;
static char g_soc_hardware[96] = "Qualcomm Technologies, Inc SM8750";
static char g_kernel_release[128] = {0};
static char g_widevine_version[64] = {0};
static int g_ram_mb = 0;

static unsigned char g_mediadrm_bytes[64];
static int g_mediadrm_len = 0;
static char g_mediadrm_hex[128] = {0};

static pthread_mutex_t g_lock = PTHREAD_MUTEX_INITIALIZER;
static int g_hooks_installed = 0;
static __thread int t_in_rescan = 0;

/* Originals */
static int (*orig_system_property_get)(const char *, char *) = NULL;
static void (*orig_system_property_read_callback)(
    const prop_info *,
    void (*)(void *, const char *, const char *, uint32_t),
    void *
) = NULL;
static int (*orig_system_property_read)(const prop_info *, char *, char *) = NULL;
static int (*orig_open)(const char *, int, ...) = NULL;
static int (*orig_openat)(int, const char *, int, ...) = NULL;
static FILE *(*orig_fopen)(const char *, const char *) = NULL;
static int (*orig_stat)(const char *, struct stat *) = NULL;
static int (*orig_lstat)(const char *, struct stat *) = NULL;
static int (*orig_fstatat)(int, const char *, struct stat *, int) = NULL;
static int (*orig_access)(const char *, int) = NULL;
static int (*orig_faccessat)(int, const char *, int, int) = NULL;
static int (*orig_mkdir)(const char *, mode_t) = NULL;
static int (*orig_mkdirat)(int, const char *, mode_t) = NULL;
static int (*orig_unlink)(const char *) = NULL;
static int (*orig_unlinkat)(int, const char *, int) = NULL;
static DIR *(*orig_opendir)(const char *) = NULL;
static int (*orig_uname)(struct utsname *) = NULL;
static int (*orig_ioctl)(int, int, ...) = NULL;
static FILE *(*orig_popen)(const char *, const char *) = NULL;
static void *(*orig_dlopen)(const char *, int) = NULL;
static void *(*orig_android_dlopen_ext)(const char *, int, const void *) = NULL;
static int (*orig_AMediaDrm_getPropertyByteArray)(void *, const char *, void *) = NULL;
static int (*orig_AMediaDrm_getPropertyString)(void *, const char *, const char **) = NULL;

typedef struct {
    const uint8_t *ptr;
    size_t size;
} AMediaDrmByteArrayCompat;

static int phdr_callback(struct dl_phdr_info *info, size_t size, void *data);

static void rescan_loaded_libraries(void) {
    if (t_in_rescan) return;
    t_in_rescan = 1;
    dl_iterate_phdr(phdr_callback, NULL);
    t_in_rescan = 0;
}

static const char *find_spoof_prop(const char *name) {
    if (!name) return NULL;
    for (int i = 0; i < g_prop_count; i++) {
        if (strcmp(g_props[i].key, name) == 0) {
            return g_props[i].val;
        }
    }
    return NULL;
}

static void mkdir_p_for_file(const char *file_path) {
    char tmp[512];
    snprintf(tmp, sizeof(tmp), "%s", file_path);
    char *slash = strrchr(tmp, '/');
    if (!slash) return;
    *slash = '\0';
    for (char *p = tmp + 1; *p; p++) {
        if (*p == '/') {
            *p = '\0';
            mkdir(tmp, 0700);
            *p = '/';
        }
    }
    mkdir(tmp, 0700);
}

static int is_marker_relative_path(const char *rel) {
    if (!rel || rel[0] == '\0') return 0;
    if (rel[0] == '.') return 1;
    if (strstr(rel, "/.") != NULL) return 1;
    if (strncmp(rel, "Android/.system", 15) == 0 ||
        strncmp(rel, "UTDID/", 6) == 0 ||
        strncmp(rel, ".DataStorage", 12) == 0 ||
        strncmp(rel, "backups/", 8) == 0 ||
        strncmp(rel, "tencent/msflogs", 15) == 0) {
        return 1;
    }
    return 0;
}

static int translate_sandbox_path(const char *path, char *out, size_t out_sz) {
    if (g_sandbox_mode <= 0 || g_sandbox_root[0] == '\0' || !path) return 0;

    const char *rel = NULL;
    if (strncmp(path, "/storage/emulated/0/", 20) == 0) {
        rel = path + 20;
    } else if (strncmp(path, "/sdcard/", 8) == 0) {
        rel = path + 8;
    } else if (strncmp(path, "/storage/self/primary/", 22) == 0) {
        rel = path + 22;
    } else {
        return 0;
    }

    if (strncmp(rel, "Android/obb", 11) == 0) return 0;
    if (strncmp(rel, "Android/data/", 13) == 0 && strstr(rel, "/cache") != NULL) return 0;

    if (g_sandbox_mode == 1 && !is_marker_relative_path(rel)) {
        return 0;
    }

    int n = snprintf(out, out_sz, "%s/%s", g_sandbox_root, rel);
    return (n > 0 && (size_t)n < out_sz) ? 1 : 0;
}

static int make_memfd_text(const char *tag, const char *text, size_t len) {
    int fd = (int)syscall(__NR_memfd_create, tag, 0);
    if (fd < 0) return -1;
    size_t written = 0;
    while (written < len) {
        ssize_t w = write(fd, text + written, len - written);
        if (w <= 0) break;
        written += (size_t)w;
    }
    lseek(fd, 0, SEEK_SET);
    return fd;
}

static int read_real_small_file(const char *path, char **out_buf, size_t *out_len) {
    if (!orig_openat) return -1;
    int fd = orig_openat(AT_FDCWD, path, O_RDONLY);
    if (fd < 0) return -1;
    size_t cap = 65536;
    size_t len = 0;
    char *buf = (char *)malloc(cap);
    if (!buf) {
        close(fd);
        return -1;
    }
    while (1) {
        if (len + 4096 >= cap) {
            if (cap >= 4 * 1024 * 1024) break;
            cap *= 2;
            char *nb = (char *)realloc(buf, cap);
            if (!nb) break;
            buf = nb;
        }
        ssize_t r = read(fd, buf + len, 4096);
        if (r <= 0) break;
        len += (size_t)r;
    }
    close(fd);
    buf[len] = '\0';
    *out_buf = buf;
    *out_len = len;
    return 0;
}

static int contains_sensitive_token(const char *line) {
    const char *tokens[] = {
        "lsposed", "lspd", "zygisk", "magisk", "kernelsu", "ksud",
        "xposed", "libphantom", "phantom_native", "edxp", "riru"
    };
    for (size_t i = 0; i < sizeof(tokens) / sizeof(tokens[0]); i++) {
        if (strcasestr(line, tokens[i]) != NULL) return 1;
    }
    return 0;
}

static int maybe_fake_proc_sys_fd(const char *pathname) {
    if (!pathname) return -1;

    if (g_has_wifi_mac && strstr(pathname, "/sys/class/net/") && strstr(pathname, "/address")) {
        char buf[40];
        int n = snprintf(buf, sizeof(buf), "%s\n", g_wifi_mac);
        if (n > 0) return make_memfd_text("ph_mac", buf, (size_t)n);
    }

    if (!g_proc_virtualize) return -1;

    if (strcmp(pathname, "/sys/devices/soc0/serial_number") == 0) {
        const char *sn = find_spoof_prop("ro.serialno");
        char buf[64];
        int n = snprintf(buf, sizeof(buf), "%s\n", sn ? sn : "00000000");
        if (n > 0) return make_memfd_text("ph_soc_sn", buf, (size_t)n);
    }

    if (strncmp(pathname, "/sys/devices/system/cpu/cpu", 27) == 0) {
        const char *p = pathname + 27;
        char *endp = NULL;
        long cpu_idx = strtol(p, &endp, 10);
        if (endp > p && cpu_idx >= 0 && cpu_idx < 16 && strncmp(endp, "/cpufreq/", 9) == 0) {
            const char *leaf = endp + 9;
            int is_min = (strcmp(leaf, "cpuinfo_min_freq") == 0 || strcmp(leaf, "scaling_min_freq") == 0);
            int is_max = (strcmp(leaf, "cpuinfo_max_freq") == 0 || strcmp(leaf, "scaling_max_freq") == 0);
            if (is_min || is_max) {
                long freq_khz = 384000;
                if (is_max) {
                    if (strstr(g_soc_hardware, "SM8750") != NULL) {
                        freq_khz = (cpu_idx >= 6) ? 4473600 : 3532800;
                    } else if (strstr(g_soc_hardware, "SM8650") != NULL) {
                        freq_khz = (cpu_idx == 7) ? 3398400 : ((cpu_idx >= 2) ? 3148800 : 2265600);
                    } else if (strstr(g_soc_hardware, "Tensor G5") != NULL) {
                        freq_khz = (cpu_idx == 7) ? 3780000 : ((cpu_idx >= 2) ? 3050000 : 2250000);
                    } else if (strstr(g_soc_hardware, "Tensor G4") != NULL) {
                        freq_khz = (cpu_idx == 7) ? 3105000 : ((cpu_idx >= 4) ? 2600000 : 1950000);
                    } else {
                        freq_khz = (cpu_idx >= 6) ? 2800000 : 2000000;
                    }
                }
                char fbuf[32];
                int n = snprintf(fbuf, sizeof(fbuf), "%ld\n", freq_khz);
                if (n > 0) return make_memfd_text("ph_cpufreq", fbuf, (size_t)n);
            }
        }
    }

    if (strcmp(pathname, "/proc/cpuinfo") == 0) {
        char *raw = NULL;
        size_t raw_len = 0;
        if (read_real_small_file(pathname, &raw, &raw_len) == 0 && raw) {
            size_t out_cap = raw_len + 256;
            char *out = (char *)malloc(out_cap);
            if (out) {
                size_t out_len = 0;
                int has_hw = 0;
                char *saveptr = NULL;
                for (char *line = strtok_r(raw, "\n", &saveptr); line; line = strtok_r(NULL, "\n", &saveptr)) {
                    char tmp[512];
                    if (strncmp(line, "Hardware", 8) == 0 && strchr(line, ':')) {
                        has_hw = 1;
                        int n = snprintf(tmp, sizeof(tmp), "Hardware\t: %s\n", g_soc_hardware);
                        if (n > 0 && out_len + (size_t)n < out_cap) {
                            memcpy(out + out_len, tmp, (size_t)n);
                            out_len += (size_t)n;
                        }
                    } else if (strncmp(line, "Serial", 6) == 0 && strchr(line, ':')) {
                        int n = snprintf(tmp, sizeof(tmp), "Serial\t\t: 0000000000000000\n");
                        if (n > 0 && out_len + (size_t)n < out_cap) {
                            memcpy(out + out_len, tmp, (size_t)n);
                            out_len += (size_t)n;
                        }
                    } else {
                        size_t ll = strlen(line);
                        if (out_len + ll + 1 < out_cap) {
                            memcpy(out + out_len, line, ll);
                            out[out_len + ll] = '\n';
                            out_len += ll + 1;
                        }
                    }
                }
                if (!has_hw) {
                    char tail[160];
                    int n = snprintf(tail, sizeof(tail), "Hardware\t: %s\n", g_soc_hardware);
                    if (n > 0 && out_len + (size_t)n < out_cap) {
                        memcpy(out + out_len, tail, (size_t)n);
                        out_len += (size_t)n;
                    }
                }
                int fd = make_memfd_text("ph_cpuinfo", out, out_len);
                free(out);
                free(raw);
                return fd;
            }
            free(raw);
        }
    }

    if (strcmp(pathname, "/proc/meminfo") == 0 && g_ram_mb > 0) {
        char *raw = NULL;
        size_t raw_len = 0;
        if (read_real_small_file(pathname, &raw, &raw_len) == 0 && raw) {
            size_t out_cap = raw_len + 128;
            char *out = (char *)malloc(out_cap);
            if (out) {
                size_t out_len = 0;
                long long target_kb = (long long)g_ram_mb * 1024LL;
                char *saveptr = NULL;
                for (char *line = strtok_r(raw, "\n", &saveptr); line; line = strtok_r(NULL, "\n", &saveptr)) {
                    if (strncmp(line, "MemTotal:", 9) == 0) {
                        char tmp[128];
                        int n = snprintf(tmp, sizeof(tmp), "MemTotal:       %lld kB\n", target_kb);
                        if (n > 0 && out_len + (size_t)n < out_cap) {
                            memcpy(out + out_len, tmp, (size_t)n);
                            out_len += (size_t)n;
                        }
                    } else {
                        size_t ll = strlen(line);
                        if (out_len + ll + 1 < out_cap) {
                            memcpy(out + out_len, line, ll);
                            out[out_len + ll] = '\n';
                            out_len += ll + 1;
                        }
                    }
                }
                int fd = make_memfd_text("ph_meminfo", out, out_len);
                free(out);
                free(raw);
                return fd;
            }
            free(raw);
        }
    }

    if (strcmp(pathname, "/proc/version") == 0 && g_kernel_release[0] != '\0') {
        char buf[384];
        int n = snprintf(
            buf,
            sizeof(buf),
            "Linux version %s (build-user@build-host) (Android (11368308, based on r510928) clang version 18.0.0) #1 SMP PREEMPT Thu Jan  9 14:22:08 UTC 2025\n",
            g_kernel_release
        );
        if (n > 0) return make_memfd_text("ph_version", buf, (size_t)n);
    }

    if (strstr(pathname, "/proc/self/maps") ||
        strstr(pathname, "/proc/self/smaps") ||
        strstr(pathname, "/proc/self/mountinfo")) {
        char *raw = NULL;
        size_t raw_len = 0;
        if (read_real_small_file(pathname, &raw, &raw_len) == 0 && raw) {
            char *out = (char *)malloc(raw_len + 1);
            if (out) {
                size_t out_len = 0;
                char *saveptr = NULL;
                for (char *line = strtok_r(raw, "\n", &saveptr); line; line = strtok_r(NULL, "\n", &saveptr)) {
                    if (!contains_sensitive_token(line)) {
                        size_t ll = strlen(line);
                        memcpy(out + out_len, line, ll);
                        out[out_len + ll] = '\n';
                        out_len += ll + 1;
                    }
                }
                int fd = make_memfd_text("ph_maps", out, out_len);
                free(out);
                free(raw);
                return fd;
            }
            free(raw);
        }
    }

    return -1;
}

/* ==================== Hook Implementations ==================== */

static int hook_system_property_get(const char *name, char *value) {
    const char *spoofed = find_spoof_prop(name);
    if (spoofed && value) {
        size_t len = strnlen(spoofed, PROP_VALUE_MAX - 1);
        memcpy(value, spoofed, len);
        value[len] = '\0';
        return (int)len;
    }
    return orig_system_property_get ? orig_system_property_get(name, value) : 0;
}

typedef struct {
    void (*user_cb)(void *, const char *, const char *, uint32_t);
    void *user_cookie;
} PropCbCtx;

static void wrapped_prop_cb(void *cookie, const char *name, const char *value, uint32_t serial) {
    PropCbCtx *ctx = (PropCbCtx *)cookie;
    const char *spoofed = find_spoof_prop(name);
    ctx->user_cb(ctx->user_cookie, name, spoofed ? spoofed : value, serial);
}

static void hook_system_property_read_callback(
    const prop_info *pi,
    void (*callback)(void *, const char *, const char *, uint32_t),
    void *cookie
) {
    if (!orig_system_property_read_callback) return;
    if (!callback) {
        orig_system_property_read_callback(pi, callback, cookie);
        return;
    }
    PropCbCtx ctx = { callback, cookie };
    orig_system_property_read_callback(pi, wrapped_prop_cb, &ctx);
}

static int hook_system_property_read(const prop_info *pi, char *name, char *value) {
    if (!orig_system_property_read) return 0;
    char kbuf[PROP_NAME_MAX] = {0};
    int res = orig_system_property_read(pi, name ? name : kbuf, value);
    const char *key = name ? name : kbuf;
    const char *spoofed = find_spoof_prop(key);
    if (spoofed && value) {
        size_t len = strnlen(spoofed, PROP_VALUE_MAX - 1);
        memcpy(value, spoofed, len);
        value[len] = '\0';
        return (int)len;
    }
    return res;
}

static int hook_open(const char *pathname, int flags, ...) {
    int fake_fd = maybe_fake_proc_sys_fd(pathname);
    if (fake_fd >= 0) return fake_fd;

    char sb_path[512];
    const char *actual = translate_sandbox_path(pathname, sb_path, sizeof(sb_path)) ? sb_path : pathname;
    if (actual == sb_path && (flags & O_CREAT)) {
        mkdir_p_for_file(sb_path);
    }

    if (flags & (O_CREAT | O_TMPFILE)) {
        va_list ap;
        va_start(ap, flags);
        mode_t mode = (mode_t)va_arg(ap, int);
        va_end(ap);
        return orig_open ? orig_open(actual, flags, mode) : -1;
    }
    return orig_open ? orig_open(actual, flags) : -1;
}

static int hook_openat(int dirfd, const char *pathname, int flags, ...) {
    int fake_fd = maybe_fake_proc_sys_fd(pathname);
    if (fake_fd >= 0) return fake_fd;

    char sb_path[512];
    const char *actual = translate_sandbox_path(pathname, sb_path, sizeof(sb_path)) ? sb_path : pathname;
    if (actual == sb_path && (flags & O_CREAT)) {
        mkdir_p_for_file(sb_path);
    }

    if (flags & (O_CREAT | O_TMPFILE)) {
        va_list ap;
        va_start(ap, flags);
        mode_t mode = (mode_t)va_arg(ap, int);
        va_end(ap);
        return orig_openat ? orig_openat(dirfd, actual, flags, mode) : -1;
    }
    return orig_openat ? orig_openat(dirfd, actual, flags) : -1;
}

static FILE *hook_fopen(const char *pathname, const char *mode) {
    int fake_fd = maybe_fake_proc_sys_fd(pathname);
    if (fake_fd >= 0) {
        FILE *fp = fdopen(fake_fd, mode ? mode : "r");
        if (fp) return fp;
        close(fake_fd);
    }

    char sb_path[512];
    const char *actual = translate_sandbox_path(pathname, sb_path, sizeof(sb_path)) ? sb_path : pathname;
    if (actual == sb_path && mode && (strchr(mode, 'w') || strchr(mode, 'a') || strchr(mode, '+'))) {
        mkdir_p_for_file(sb_path);
    }
    return orig_fopen ? orig_fopen(actual, mode) : NULL;
}

static int hook_stat(const char *pathname, struct stat *statbuf) {
    char sb_path[512];
    const char *actual = translate_sandbox_path(pathname, sb_path, sizeof(sb_path)) ? sb_path : pathname;
    return orig_stat ? orig_stat(actual, statbuf) : -1;
}

static int hook_lstat(const char *pathname, struct stat *statbuf) {
    char sb_path[512];
    const char *actual = translate_sandbox_path(pathname, sb_path, sizeof(sb_path)) ? sb_path : pathname;
    return orig_lstat ? orig_lstat(actual, statbuf) : -1;
}

static int hook_fstatat(int dirfd, const char *pathname, struct stat *statbuf, int flags) {
    char sb_path[512];
    const char *actual = translate_sandbox_path(pathname, sb_path, sizeof(sb_path)) ? sb_path : pathname;
    return orig_fstatat ? orig_fstatat(dirfd, actual, statbuf, flags) : -1;
}

static int hook_access(const char *pathname, int mode) {
    char sb_path[512];
    const char *actual = translate_sandbox_path(pathname, sb_path, sizeof(sb_path)) ? sb_path : pathname;
    return orig_access ? orig_access(actual, mode) : -1;
}

static int hook_faccessat(int dirfd, const char *pathname, int mode, int flags) {
    char sb_path[512];
    const char *actual = translate_sandbox_path(pathname, sb_path, sizeof(sb_path)) ? sb_path : pathname;
    return orig_faccessat ? orig_faccessat(dirfd, actual, mode, flags) : -1;
}

static int hook_mkdir(const char *pathname, mode_t mode) {
    char sb_path[512];
    const char *actual = translate_sandbox_path(pathname, sb_path, sizeof(sb_path)) ? sb_path : pathname;
    if (actual == sb_path) mkdir_p_for_file(sb_path);
    return orig_mkdir ? orig_mkdir(actual, mode) : -1;
}

static int hook_mkdirat(int dirfd, const char *pathname, mode_t mode) {
    char sb_path[512];
    const char *actual = translate_sandbox_path(pathname, sb_path, sizeof(sb_path)) ? sb_path : pathname;
    if (actual == sb_path) mkdir_p_for_file(sb_path);
    return orig_mkdirat ? orig_mkdirat(dirfd, actual, mode) : -1;
}

static int hook_unlink(const char *pathname) {
    char sb_path[512];
    const char *actual = translate_sandbox_path(pathname, sb_path, sizeof(sb_path)) ? sb_path : pathname;
    return orig_unlink ? orig_unlink(actual) : -1;
}

static int hook_unlinkat(int dirfd, const char *pathname, int flags) {
    char sb_path[512];
    const char *actual = translate_sandbox_path(pathname, sb_path, sizeof(sb_path)) ? sb_path : pathname;
    return orig_unlinkat ? orig_unlinkat(dirfd, actual, flags) : -1;
}

static DIR *hook_opendir(const char *name) {
    char sb_path[512];
    const char *actual = translate_sandbox_path(name, sb_path, sizeof(sb_path)) ? sb_path : name;
    return orig_opendir ? orig_opendir(actual) : NULL;
}

static int hook_uname(struct utsname *buf) {
    int res = orig_uname ? orig_uname(buf) : -1;
    if (res == 0 && buf && g_proc_virtualize) {
        snprintf(buf->nodename, sizeof(buf->nodename), "%s", "localhost");
        if (g_kernel_release[0] != '\0') {
            snprintf(buf->release, sizeof(buf->release), "%s", g_kernel_release);
            snprintf(buf->version, sizeof(buf->version), "%s", "#1 SMP PREEMPT Thu Jan  9 14:22:08 UTC 2025");
        }
    }
    return res;
}

static int hook_ioctl(int fd, int request, ...) {
    va_list ap;
    va_start(ap, request);
    void *arg = va_arg(ap, void *);
    va_end(ap);
    int res = orig_ioctl ? orig_ioctl(fd, request, arg) : -1;
    if (res == 0 && (unsigned int)request == (unsigned int)SIOCGIFHWADDR && arg && g_has_wifi_mac) {
        struct ifreq *ifr = (struct ifreq *)arg;
        if (strncmp(ifr->ifr_name, "wlan", 4) == 0 || strncmp(ifr->ifr_name, "eth", 3) == 0) {
            memcpy(ifr->ifr_hwaddr.sa_data, g_wifi_mac_bytes, 6);
        }
    }
    return res;
}

static FILE *hook_popen(const char *command, const char *type) {
    if (command && strncmp(command, "getprop ", 8) == 0 && type && type[0] == 'r') {
        const char *key = command + 8;
        while (*key == ' ') key++;
        char clean_key[MAX_KEY_LEN];
        size_t i = 0;
        while (key[i] && key[i] != ' ' && key[i] != '\n' && key[i] != '|' && i + 1 < sizeof(clean_key)) {
            clean_key[i] = key[i];
            i++;
        }
        clean_key[i] = '\0';
        const char *spoofed = find_spoof_prop(clean_key);
        if (spoofed) {
            char buf[MAX_VAL_LEN + 4];
            int n = snprintf(buf, sizeof(buf), "%s\n", spoofed);
            int fd = make_memfd_text("ph_getprop", buf, (size_t)n);
            if (fd >= 0) {
                FILE *fp = fdopen(fd, "r");
                if (fp) return fp;
                close(fd);
            }
        }
    }
    return orig_popen ? orig_popen(command, type) : NULL;
}

static int hook_AMediaDrm_getPropertyByteArray(void *drm, const char *propName, void *outArray) {
    int res = orig_AMediaDrm_getPropertyByteArray ? orig_AMediaDrm_getPropertyByteArray(drm, propName, outArray) : -1;
    if (propName && strcmp(propName, "deviceUniqueId") == 0 && g_mediadrm_len > 0 && outArray) {
        AMediaDrmByteArrayCompat *arr = (AMediaDrmByteArrayCompat *)outArray;
        arr->ptr = g_mediadrm_bytes;
        arr->size = (size_t)g_mediadrm_len;
        return 0;
    }
    return res;
}

static int hook_AMediaDrm_getPropertyString(void *drm, const char *propName, const char **outVal) {
    int res = orig_AMediaDrm_getPropertyString ? orig_AMediaDrm_getPropertyString(drm, propName, outVal) : -1;
    if (propName && outVal) {
        if (strcmp(propName, "deviceUniqueId") == 0 && g_mediadrm_hex[0] != '\0') {
            *outVal = g_mediadrm_hex;
            return 0;
        }
        if (strcmp(propName, "version") == 0 && g_widevine_version[0] != '\0') {
            *outVal = g_widevine_version;
            return 0;
        }
    }
    return res;
}

static void *hook_dlopen(const char *filename, int flag) {
    void *res = orig_dlopen ? orig_dlopen(filename, flag) : NULL;
    if (res && !t_in_rescan) {
        pthread_mutex_lock(&g_lock);
        rescan_loaded_libraries();
        pthread_mutex_unlock(&g_lock);
    }
    return res;
}

static void *hook_android_dlopen_ext(const char *filename, int flag, const void *extinfo) {
    void *res = orig_android_dlopen_ext ? orig_android_dlopen_ext(filename, flag, extinfo) : NULL;
    if (res && !t_in_rescan) {
        pthread_mutex_lock(&g_lock);
        rescan_loaded_libraries();
        pthread_mutex_unlock(&g_lock);
    }
    return res;
}

/* ==================== ELF PLT/GOT Patcher ==================== */

static int should_skip_lib(const char *name) {
    if (!name || name[0] == '\0') return 1;
    if (strstr(name, "libphantom_native.so")) return 1;
    if (strstr(name, "libjavacore.so") || strstr(name, "libopenjdk.so")) return 0;
    const char *prefixes[] = {
        "/system/", "/apex/", "/vendor/", "/product/", "/system_ext/", "/odm/", "[vdso]"
    };
    for (size_t i = 0; i < sizeof(prefixes) / sizeof(prefixes[0]); i++) {
        if (strncmp(name, prefixes[i], strlen(prefixes[i])) == 0) {
            return 1;
        }
    }
    return 0;
}

static void patch_got_slot(uintptr_t addr, void *new_fn) {
    long page_size = sysconf(_SC_PAGESIZE);
    if (page_size <= 0) page_size = 4096;
    uintptr_t page_start = addr & ~((uintptr_t)page_size - 1);
    if (mprotect((void *)page_start, (size_t)page_size, PROT_READ | PROT_WRITE) == 0) {
        void **slot = (void **)addr;
        *slot = new_fn;
    }
}

static void scan_rela_table(
    uintptr_t load_bias,
    const Elf64_Rela *rela,
    size_t count,
    const Elf64_Sym *symtab,
    const char *strtab
) {
    if (!rela || !symtab || !strtab) return;
    for (size_t i = 0; i < count; i++) {
        uint32_t rtype = ELF64_R_TYPE(rela[i].r_info);
        if (rtype != R_AARCH64_JUMP_SLOT && rtype != R_AARCH64_GLOB_DAT) continue;
        uint32_t sym_idx = ELF64_R_SYM(rela[i].r_info);
        const char *sym_name = strtab + symtab[sym_idx].st_name;
        if (!sym_name) continue;

        uintptr_t target_addr = load_bias + rela[i].r_offset;
        if (strcmp(sym_name, "__system_property_get") == 0 && orig_system_property_get) {
            patch_got_slot(target_addr, (void *)hook_system_property_get);
        } else if (strcmp(sym_name, "__system_property_read_callback") == 0 && orig_system_property_read_callback) {
            patch_got_slot(target_addr, (void *)hook_system_property_read_callback);
        } else if (strcmp(sym_name, "__system_property_read") == 0 && orig_system_property_read) {
            patch_got_slot(target_addr, (void *)hook_system_property_read);
        } else if ((strcmp(sym_name, "open") == 0 || strcmp(sym_name, "open64") == 0 || strcmp(sym_name, "__open_2") == 0) && orig_open) {
            patch_got_slot(target_addr, (void *)hook_open);
        } else if ((strcmp(sym_name, "openat") == 0 || strcmp(sym_name, "openat64") == 0 || strcmp(sym_name, "__openat_2") == 0) && orig_openat) {
            patch_got_slot(target_addr, (void *)hook_openat);
        } else if (strcmp(sym_name, "fopen") == 0 && orig_fopen) {
            patch_got_slot(target_addr, (void *)hook_fopen);
        } else if ((strcmp(sym_name, "stat") == 0 || strcmp(sym_name, "stat64") == 0) && orig_stat) {
            patch_got_slot(target_addr, (void *)hook_stat);
        } else if ((strcmp(sym_name, "lstat") == 0 || strcmp(sym_name, "lstat64") == 0) && orig_lstat) {
            patch_got_slot(target_addr, (void *)hook_lstat);
        } else if ((strcmp(sym_name, "fstatat") == 0 || strcmp(sym_name, "fstatat64") == 0) && orig_fstatat) {
            patch_got_slot(target_addr, (void *)hook_fstatat);
        } else if (strcmp(sym_name, "access") == 0 && orig_access) {
            patch_got_slot(target_addr, (void *)hook_access);
        } else if (strcmp(sym_name, "faccessat") == 0 && orig_faccessat) {
            patch_got_slot(target_addr, (void *)hook_faccessat);
        } else if (strcmp(sym_name, "mkdir") == 0 && orig_mkdir) {
            patch_got_slot(target_addr, (void *)hook_mkdir);
        } else if (strcmp(sym_name, "mkdirat") == 0 && orig_mkdirat) {
            patch_got_slot(target_addr, (void *)hook_mkdirat);
        } else if (strcmp(sym_name, "unlink") == 0 && orig_unlink) {
            patch_got_slot(target_addr, (void *)hook_unlink);
        } else if (strcmp(sym_name, "unlinkat") == 0 && orig_unlinkat) {
            patch_got_slot(target_addr, (void *)hook_unlinkat);
        } else if (strcmp(sym_name, "opendir") == 0 && orig_opendir) {
            patch_got_slot(target_addr, (void *)hook_opendir);
        } else if (strcmp(sym_name, "uname") == 0 && orig_uname) {
            patch_got_slot(target_addr, (void *)hook_uname);
        } else if (strcmp(sym_name, "ioctl") == 0 && orig_ioctl) {
            patch_got_slot(target_addr, (void *)hook_ioctl);
        } else if (strcmp(sym_name, "popen") == 0 && orig_popen) {
            patch_got_slot(target_addr, (void *)hook_popen);
        } else if (strcmp(sym_name, "dlopen") == 0 && orig_dlopen) {
            patch_got_slot(target_addr, (void *)hook_dlopen);
        } else if (strcmp(sym_name, "android_dlopen_ext") == 0 && orig_android_dlopen_ext) {
            patch_got_slot(target_addr, (void *)hook_android_dlopen_ext);
        } else if (strcmp(sym_name, "AMediaDrm_getPropertyByteArray") == 0 && orig_AMediaDrm_getPropertyByteArray) {
            patch_got_slot(target_addr, (void *)hook_AMediaDrm_getPropertyByteArray);
        } else if (strcmp(sym_name, "AMediaDrm_getPropertyString") == 0 && orig_AMediaDrm_getPropertyString) {
            patch_got_slot(target_addr, (void *)hook_AMediaDrm_getPropertyString);
        }
    }
}

static int phdr_callback(struct dl_phdr_info *info, size_t size, void *data) {
    (void)size;
    (void)data;
    if (should_skip_lib(info->dlpi_name)) return 0;

    const Elf64_Dyn *dyn = NULL;
    for (Elf64_Half i = 0; i < info->dlpi_phnum; i++) {
        if (info->dlpi_phdr[i].p_type == PT_DYNAMIC) {
            dyn = (const Elf64_Dyn *)(info->dlpi_addr + info->dlpi_phdr[i].p_vaddr);
            break;
        }
    }
    if (!dyn) return 0;

    const Elf64_Sym *symtab = NULL;
    const char *strtab = NULL;
    const Elf64_Rela *jmprel = NULL;
    size_t jmprel_sz = 0;
    const Elf64_Rela *rela = NULL;
    size_t rela_sz = 0;
    Elf64_Sxword pltrel_type = 0;

    for (const Elf64_Dyn *d = dyn; d->d_tag != DT_NULL; d++) {
        switch (d->d_tag) {
            case DT_SYMTAB: symtab = (const Elf64_Sym *)(d->d_un.d_ptr); break;
            case DT_STRTAB: strtab = (const char *)(d->d_un.d_ptr); break;
            case DT_JMPREL: jmprel = (const Elf64_Rela *)(d->d_un.d_ptr); break;
            case DT_PLTRELSZ: jmprel_sz = (size_t)d->d_un.d_val; break;
            case DT_PLTREL: pltrel_type = d->d_un.d_val; break;
            case DT_RELA: rela = (const Elf64_Rela *)(d->d_un.d_ptr); break;
            case DT_RELASZ: rela_sz = (size_t)d->d_un.d_val; break;
        }
    }

    if (!symtab || !strtab) return 0;
    if ((uintptr_t)symtab < info->dlpi_addr) symtab = (const Elf64_Sym *)(info->dlpi_addr + (uintptr_t)symtab);
    if ((uintptr_t)strtab < info->dlpi_addr) strtab = (const char *)(info->dlpi_addr + (uintptr_t)strtab);
    if (jmprel && (uintptr_t)jmprel < info->dlpi_addr) jmprel = (const Elf64_Rela *)(info->dlpi_addr + (uintptr_t)jmprel);
    if (rela && (uintptr_t)rela < info->dlpi_addr) rela = (const Elf64_Rela *)(info->dlpi_addr + (uintptr_t)rela);

    if (jmprel && pltrel_type == DT_RELA && jmprel_sz > 0) {
        scan_rela_table(info->dlpi_addr, jmprel, jmprel_sz / sizeof(Elf64_Rela), symtab, strtab);
    }
    if (rela && rela_sz > 0) {
        scan_rela_table(info->dlpi_addr, rela, rela_sz / sizeof(Elf64_Rela), symtab, strtab);
    }
    return 0;
}

static void parse_mac_bytes(const char *mac) {
    unsigned int b[6] = {0};
    if (sscanf(mac, "%x:%x:%x:%x:%x:%x", &b[0], &b[1], &b[2], &b[3], &b[4], &b[5]) == 6) {
        for (int i = 0; i < 6; i++) g_wifi_mac_bytes[i] = (unsigned char)b[i];
    }
}

JNIEXPORT jint JNICALL
Java_com_neuromaniac_phantom_xposed_NativeBridge_nativeInitAndHook(
    JNIEnv *env,
    jclass clazz,
    jobjectArray keys,
    jobjectArray values,
    jstring wifiMac,
    jstring pkgName,
    jstring sandboxRoot,
    jint sandboxMode,
    jint procVirtualize,
    jstring socHardware,
    jint ramMb,
    jbyteArray mediaDrmBytes,
    jstring mediaDrmHex,
    jstring kernelRelease,
    jstring widevineVersion
) {
    (void)clazz;
    pthread_mutex_lock(&g_lock);

    if (!orig_system_property_get) orig_system_property_get = dlsym(RTLD_DEFAULT, "__system_property_get");
    if (!orig_system_property_read_callback) orig_system_property_read_callback = dlsym(RTLD_DEFAULT, "__system_property_read_callback");
    if (!orig_system_property_read) orig_system_property_read = dlsym(RTLD_DEFAULT, "__system_property_read");
    if (!orig_open) orig_open = dlsym(RTLD_DEFAULT, "open");
    if (!orig_openat) orig_openat = dlsym(RTLD_DEFAULT, "openat");
    if (!orig_fopen) orig_fopen = dlsym(RTLD_DEFAULT, "fopen");
    if (!orig_stat) orig_stat = dlsym(RTLD_DEFAULT, "stat");
    if (!orig_lstat) orig_lstat = dlsym(RTLD_DEFAULT, "lstat");
    if (!orig_fstatat) orig_fstatat = dlsym(RTLD_DEFAULT, "fstatat");
    if (!orig_access) orig_access = dlsym(RTLD_DEFAULT, "access");
    if (!orig_faccessat) orig_faccessat = dlsym(RTLD_DEFAULT, "faccessat");
    if (!orig_mkdir) orig_mkdir = dlsym(RTLD_DEFAULT, "mkdir");
    if (!orig_mkdirat) orig_mkdirat = dlsym(RTLD_DEFAULT, "mkdirat");
    if (!orig_unlink) orig_unlink = dlsym(RTLD_DEFAULT, "unlink");
    if (!orig_unlinkat) orig_unlinkat = dlsym(RTLD_DEFAULT, "unlinkat");
    if (!orig_opendir) orig_opendir = dlsym(RTLD_DEFAULT, "opendir");
    if (!orig_uname) orig_uname = dlsym(RTLD_DEFAULT, "uname");
    if (!orig_ioctl) orig_ioctl = dlsym(RTLD_DEFAULT, "ioctl");
    if (!orig_popen) orig_popen = dlsym(RTLD_DEFAULT, "popen");
    if (!orig_dlopen) orig_dlopen = dlsym(RTLD_DEFAULT, "dlopen");
    if (!orig_android_dlopen_ext) orig_android_dlopen_ext = dlsym(RTLD_DEFAULT, "android_dlopen_ext");
    if (!orig_AMediaDrm_getPropertyByteArray) orig_AMediaDrm_getPropertyByteArray = dlsym(RTLD_DEFAULT, "AMediaDrm_getPropertyByteArray");
    if (!orig_AMediaDrm_getPropertyString) orig_AMediaDrm_getPropertyString = dlsym(RTLD_DEFAULT, "AMediaDrm_getPropertyString");

    g_prop_count = 0;
    if (keys && values) {
        jsize n = (*env)->GetArrayLength(env, keys);
        jsize m = (*env)->GetArrayLength(env, values);
        jsize count = n < m ? n : m;
        if (count > MAX_PROPS) count = MAX_PROPS;
        for (jsize i = 0; i < count; i++) {
            jstring jk = (jstring)(*env)->GetObjectArrayElement(env, keys, i);
            jstring jv = (jstring)(*env)->GetObjectArrayElement(env, values, i);
            if (jk && jv) {
                const char *ck = (*env)->GetStringUTFChars(env, jk, NULL);
                const char *cv = (*env)->GetStringUTFChars(env, jv, NULL);
                if (ck && cv && ck[0] != '\0' && cv[0] != '\0') {
                    snprintf(g_props[g_prop_count].key, MAX_KEY_LEN, "%s", ck);
                    snprintf(g_props[g_prop_count].val, MAX_VAL_LEN, "%s", cv);
                    g_prop_count++;
                }
                if (ck) (*env)->ReleaseStringUTFChars(env, jk, ck);
                if (cv) (*env)->ReleaseStringUTFChars(env, jv, cv);
            }
            if (jk) (*env)->DeleteLocalRef(env, jk);
            if (jv) (*env)->DeleteLocalRef(env, jv);
        }
    }

    g_has_wifi_mac = 0;
    if (wifiMac) {
        const char *cm = (*env)->GetStringUTFChars(env, wifiMac, NULL);
        if (cm && cm[0] != '\0') {
            snprintf(g_wifi_mac, sizeof(g_wifi_mac), "%s", cm);
            parse_mac_bytes(g_wifi_mac);
            g_has_wifi_mac = 1;
        }
        if (cm) (*env)->ReleaseStringUTFChars(env, wifiMac, cm);
    }

    g_pkg_name[0] = '\0';
    if (pkgName) {
        const char *cp = (*env)->GetStringUTFChars(env, pkgName, NULL);
        if (cp) {
            snprintf(g_pkg_name, sizeof(g_pkg_name), "%s", cp);
            (*env)->ReleaseStringUTFChars(env, pkgName, cp);
        }
    }

    g_sandbox_root[0] = '\0';
    if (sandboxRoot) {
        const char *cs = (*env)->GetStringUTFChars(env, sandboxRoot, NULL);
        if (cs) {
            snprintf(g_sandbox_root, sizeof(g_sandbox_root), "%s", cs);
            (*env)->ReleaseStringUTFChars(env, sandboxRoot, cs);
        }
    }
    g_sandbox_mode = (int)sandboxMode;
    g_proc_virtualize = (int)procVirtualize;
    g_ram_mb = (int)ramMb;

    if (socHardware) {
        const char *ch = (*env)->GetStringUTFChars(env, socHardware, NULL);
        if (ch && ch[0] != '\0') {
            snprintf(g_soc_hardware, sizeof(g_soc_hardware), "%s", ch);
        }
        if (ch) (*env)->ReleaseStringUTFChars(env, socHardware, ch);
    }

    g_mediadrm_len = 0;
    if (mediaDrmBytes) {
        jsize bLen = (*env)->GetArrayLength(env, mediaDrmBytes);
        if (bLen > 0) {
            if (bLen > (jsize)sizeof(g_mediadrm_bytes)) bLen = (jsize)sizeof(g_mediadrm_bytes);
            (*env)->GetByteArrayRegion(env, mediaDrmBytes, 0, bLen, (jbyte *)g_mediadrm_bytes);
            g_mediadrm_len = (int)bLen;
        }
    }
    g_mediadrm_hex[0] = '\0';
    if (mediaDrmHex) {
        const char *cmh = (*env)->GetStringUTFChars(env, mediaDrmHex, NULL);
        if (cmh) {
            snprintf(g_mediadrm_hex, sizeof(g_mediadrm_hex), "%s", cmh);
            (*env)->ReleaseStringUTFChars(env, mediaDrmHex, cmh);
        }
    }

    g_kernel_release[0] = '\0';
    if (kernelRelease) {
        const char *ckr = (*env)->GetStringUTFChars(env, kernelRelease, NULL);
        if (ckr) {
            snprintf(g_kernel_release, sizeof(g_kernel_release), "%s", ckr);
            (*env)->ReleaseStringUTFChars(env, kernelRelease, ckr);
        }
    }

    g_widevine_version[0] = '\0';
    if (widevineVersion) {
        const char *cwv = (*env)->GetStringUTFChars(env, widevineVersion, NULL);
        if (cwv) {
            snprintf(g_widevine_version, sizeof(g_widevine_version), "%s", cwv);
            (*env)->ReleaseStringUTFChars(env, widevineVersion, cwv);
        }
    }

    rescan_loaded_libraries();
    g_hooks_installed = 1;

    pthread_mutex_unlock(&g_lock);
    return g_prop_count;
}
