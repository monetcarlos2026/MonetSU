// Modified for MonetSU by MonetCarlos. See NOTICE.
#include <cstdio>
#include <cstdlib>
#include <fcntl.h>
#include <grp.h>
#include <linux/capability.h>
#include <sys/prctl.h>
#include <sys/syscall.h>
#include <sys/wait.h>
#include <poll.h>
#include <signal.h>
#include <unistd.h>
#include <dirent.h>
#include <ctime>
#include <cstring>
#include <libgen.h>
#include <sys/stat.h>
#include <sys/system_properties.h>
#include <cerrno>
#include <string>
#include <termios.h>
#include <vector>
#include "android.h"
#include "misc.h"
#include "selinux.h"
#include "cgroup.h"
#include "logging.h"

#ifdef DEBUG
#define JAVA_DEBUGGABLE
#endif

#define perrorf(...) fprintf(stderr, __VA_ARGS__)

#define EXIT_FATAL_SET_CLASSPATH 3
#define EXIT_FATAL_FORK 4
#define EXIT_FATAL_APP_PROCESS 5
#define EXIT_FATAL_UID 6
#define EXIT_FATAL_PM_PATH 7
#define EXIT_FATAL_KILL 9
#define EXIT_FATAL_BINDER_BLOCKED_BY_SELINUX 10
#define EXIT_FATAL_DROP_PRIVILEGES 11

#define PACKAGE_NAME "com.monetcarlos.monetsu"
#define SERVER_NAME "monetsu_server"
#define SERVER_CLASS_PATH "com.monetcarlos.monetsu.server.MonetSUService"
#define OFFLINE_CLASS_PATH "com.monetcarlos.monetsu.server.OfflineStarter"

static bool is_server_process(pid_t pid) {
    if (pid == getpid()) return false;
    char name[sizeof(SERVER_NAME) + 1];
    return get_proc_name(pid, name, sizeof(name)) == 0 && strcmp(SERVER_NAME, name) == 0;
}

// A service process can outlive an APK update. Only replace a running process
// automatically when its class path proves it belongs to an older installation.
static bool runs_previous_installation(pid_t pid, const std::string &apk_path) {
    const std::string proc = "/proc/" + std::to_string(pid);
    struct stat owner{};
    if (stat(proc.c_str(), &owner) != 0 || (owner.st_uid != 0 && owner.st_uid != 2000)) return false;

    char executable[PATH_MAX]{};
    if (readlink((proc + "/exe").c_str(), executable, sizeof(executable) - 1) < 0) return false;
    if (strcmp(executable, "/system/bin/app_process64") != 0 &&
        strcmp(executable, "/system/bin/app_process32") != 0) return false;

    auto environment = fopen((proc + "/environ").c_str(), "r");
    if (!environment) return false;
    char *entry = nullptr;
    size_t length = 0;
    std::string loaded_apk;
    while (getdelim(&entry, &length, '\0', environment) != -1) {
        if (strncmp(entry, "CLASSPATH=", 10) == 0) {
            loaded_apk = entry + 10;
            break;
        }
    }
    free(entry);
    fclose(environment);
    constexpr char apk_suffix[] = "/base.apk";
    if (loaded_apk == apk_path || loaded_apk.compare(0, 10, "/data/app/") != 0 ||
        loaded_apk.find("/" PACKAGE_NAME "-") == std::string::npos ||
        loaded_apk.size() < sizeof(apk_suffix) - 1 ||
        loaded_apk.compare(loaded_apk.size() - sizeof(apk_suffix) + 1, sizeof(apk_suffix) - 1, apk_suffix) != 0)
        return false;
    return true;
}

#if defined(__arm__)
#define ABI "arm"
#elif defined(__i386__)
#define ABI "x86"
#elif defined(__x86_64__)
#define ABI "x86_64"
#elif defined(__aarch64__)
#define ABI "arm64"
#endif

static void run_server(const char *dex_path, const char *main_class, const char *process_name,
                       const char *user = nullptr, bool root_dropped = false) {
    if (setenv("CLASSPATH", dex_path, true)) {
        LOGE("can't set CLASSPATH\n");
        exit(EXIT_FATAL_SET_CLASSPATH);
    }

#define ARG(v) char **v = nullptr; \
    char buf_##v[PATH_MAX]; \
    size_t v_size = 0; \
    uintptr_t v_current = 0;
#define ARG_PUSH(v, arg) v_size += sizeof(char *); \
if (v == nullptr) { \
    v = (char **) malloc(v_size); \
} else { \
    v = (char **) realloc(v, v_size);\
} \
v_current = (uintptr_t) v + v_size - sizeof(char *); \
*((char **) v_current) = arg ? strdup(arg) : nullptr;

#define ARG_END(v) ARG_PUSH(v, nullptr)

#define ARG_PUSH_FMT(v, fmt, ...) snprintf(buf_##v, PATH_MAX, fmt, __VA_ARGS__); \
    ARG_PUSH(v, buf_##v)

#ifdef JAVA_DEBUGGABLE
#define ARG_PUSH_DEBUG_ONLY(v, arg) ARG_PUSH(v, arg)
#define ARG_PUSH_DEBUG_VM_PARAMS(v) \
    if (android_get_device_api_level() >= 30) { \
        ARG_PUSH(v, "-Xcompiler-option"); \
        ARG_PUSH(v, "--debuggable"); \
        ARG_PUSH(v, "-XjdwpProvider:adbconnection"); \
        ARG_PUSH(v, "-XjdwpOptions:suspend=n,server=y"); \
    } else if (android_get_device_api_level() >= 28) { \
        ARG_PUSH(v, "-Xcompiler-option"); \
        ARG_PUSH(v, "--debuggable"); \
        ARG_PUSH(v, "-XjdwpProvider:internal"); \
        ARG_PUSH(v, "-XjdwpOptions:transport=dt_android_adb,suspend=n,server=y"); \
    } else { \
        ARG_PUSH(v, "-Xcompiler-option"); \
        ARG_PUSH(v, "--debuggable"); \
        ARG_PUSH(v, "-agentlib:jdwp=transport=dt_android_adb,suspend=n,server=y"); \
    }
#else
#define ARG_PUSH_DEBUG_VM_PARAMS(v)
#define ARG_PUSH_DEBUG_ONLY(v, arg)
#endif

    char lib_path[PATH_MAX]{0};
    snprintf(lib_path, PATH_MAX, "%s/lib/%s", dirname(dex_path), ABI);

    ARG(argv)
    ARG_PUSH(argv, "/system/bin/app_process")
    ARG_PUSH_FMT(argv, "-Djava.class.path=%s", dex_path)
    ARG_PUSH_FMT(argv, "-Dmonetsu.library.path=%s", lib_path)
    ARG_PUSH_DEBUG_VM_PARAMS(argv)
    ARG_PUSH(argv, "/system/bin")
    ARG_PUSH_FMT(argv, "--nice-name=%s", process_name)
    ARG_PUSH(argv, main_class)
    if (user) {
        ARG_PUSH(argv, user)
        ARG_PUSH(argv, dex_path)
    } else {
        if (root_dropped) {
            ARG_PUSH(argv, "--root-dropped")
        }
        ARG_PUSH_DEBUG_ONLY(argv, "--debug")
    }
    ARG_END(argv)

    LOGD("exec app_process");

    if (execvp((const char *) argv[0], argv)) {
        exit(EXIT_FATAL_APP_PROCESS);
    }
}

static pid_t spawn_detached(const char *path, const char *main_class, const char *process_name,
                            const char *user = nullptr, bool root_dropped = false) {
    // The ADB shell may close as soon as its command exits. The child
    // must finish detaching before its parent reports success; otherwise
    // Android can send SIGHUP to both children before setsid() executes.
    int ready[2];
    if (pipe2(ready, O_CLOEXEC) != 0) return -1;
    pid_t pid = fork();
    if (pid == 0) {
        close(ready[0]);
        if (setsid() == -1 || chdir("/") == -1) _exit(EXIT_FATAL_FORK);
        int fd = open("/dev/null", O_RDWR);
        if (fd < 0 || dup2(fd, STDIN_FILENO) < 0 ||
            dup2(fd, STDOUT_FILENO) < 0 || dup2(fd, STDERR_FILENO) < 0) {
            _exit(EXIT_FATAL_FORK);
        }
        if (fd > 2) close(fd);
        char ok = 1;
        ssize_t written;
        do { written = write(ready[1], &ok, 1); } while (written < 0 && errno == EINTR);
        close(ready[1]);
        if (written != 1) _exit(EXIT_FATAL_FORK);
        run_server(path, main_class, process_name, user, root_dropped);
        _exit(EXIT_FATAL_APP_PROCESS);
    }
    close(ready[1]);
    if (pid < 0) {
        close(ready[0]);
        return -1;
    }
    pollfd event{ready[0], POLLIN, 0};
    int result;
    do { result = poll(&event, 1, 3000); } while (result < 0 && errno == EINTR);
    char ok = 0;
    ssize_t count = result > 0 ? read(ready[0], &ok, 1) : -1;
    close(ready[0]);
    if (count != 1 || ok != 1) {
        // pid is our unreaped child, never a process selected from outside.
        int status;
        if (waitpid(pid, &status, WNOHANG) == 0) {
            kill(pid, SIGKILL);
            while (waitpid(pid, &status, 0) < 0 && errno == EINTR) {}
        }
        return -1;
    }
    return pid;
}

static pid_t spawn_offline_starter(const char *apk_path, const char *user) {
    std::string helper_name = std::string("monetsu_offline_") + user;
    return spawn_detached(apk_path, OFFLINE_CLASS_PATH, helper_name.c_str(), user);
}

static bool drop_root_to_shell() {
    constexpr int shell = 2000;
    if (getuid() != 0 || prctl(PR_SET_NO_NEW_PRIVS, 1, 0, 0, 0) != 0 ||
        setgroups(0, nullptr) != 0 || setresgid(shell, shell, shell) != 0 ||
        setresuid(shell, shell, shell) != 0) return false;
    if (getuid() != shell || geteuid() != shell || getgid() != shell || getegid() != shell ||
        getgroups(0, nullptr) != 0) return false;
    struct __user_cap_header_struct header = {_LINUX_CAPABILITY_VERSION_3, 0};
    struct __user_cap_data_struct capabilities[2] = {};
    if (syscall(SYS_capget, &header, capabilities) != 0) return false;
    for (const auto &set : capabilities) {
        if (set.effective || set.permitted || set.inheritable) return false;
    }
    return true;
}

static int check_selinux(const char *s, const char *t, const char *c, const char *p) {
    int res = se::selinux_check_access(s, t, c, p, nullptr);
#ifndef DEBUG
    if (res != 0) {
#endif
    printf("info: selinux_check_access %s %s %s %s: %d\n", s, t, c, p, res);
    fflush(stdout);
#ifndef DEBUG
    }
#endif
    return res;
}

static int switch_cgroup() {
    int pid = getpid();
    if (cgroup::switch_cgroup("/acct", pid)) {
        printf("info: switch cgroup succeeded, cgroup in /acct\n");
        return 0;
    }
    if (cgroup::switch_cgroup("/dev/cg2_bpf", pid)) {
        printf("info: switch cgroup succeeded, cgroup in /dev/cg2_bpf\n");
        return 0;
    }
    if (cgroup::switch_cgroup("/sys/fs/cgroup", pid)) {
        printf("info: switch cgroup succeeded, cgroup in /sys/fs/cgroup\n");
        return 0;
    }
    char buf[PROP_VALUE_MAX + 1];
    if (__system_property_get("ro.config.per_app_memcg", buf) > 0 &&
        strncmp(buf, "false", 5) != 0) {
        if (cgroup::switch_cgroup("/dev/memcg/apps", pid)) {
            printf("info: switch cgroup succeeded, cgroup in /dev/memcg/apps\n");
            return 0;
        }
    }
    printf("warn: can't switch cgroup\n");
    fflush(stdout);
    return -1;
}

int main(int argc, char *argv[]) {
    std::string apk_path;
    const char *offline_user = nullptr;
    bool prepare_only = false;
    bool start_only_if_stopped = false;
    bool root_drop = false;
    for (int i = 0; i < argc; ++i) {
        if (strncmp(argv[i], "--apk=", 6) == 0) {
            apk_path = argv[i] + 6;
        } else if (strncmp(argv[i], "--prepare-offline=", 18) == 0 ||
                   strncmp(argv[i], "--prepare-offline-only=", 23) == 0) {
            prepare_only = strncmp(argv[i], "--prepare-offline-only=", 23) == 0;
            const char *user = argv[i] + (prepare_only ? 23 : 18);
            const size_t length = strlen(user);
            offline_user = length > 0 && length <= 5 && strspn(user, "0123456789") == length ? user : nullptr;
        } else if (strcmp(argv[i], "--if-stopped") == 0) {
            start_only_if_stopped = true;
        } else if (strcmp(argv[i], "--drop-root-to-shell") == 0) {
            root_drop = true;
        }
    }

    uid_t uid = getuid();
    if (uid != 0 && uid != 2000) {
        perrorf("fatal: run MonetSU from non root nor adb user (uid=%d).\n", uid);
        exit(EXIT_FATAL_UID);
    }

    se::init();

    if (uid == 0) {
        switch_cgroup();

        if (android_get_device_api_level() >= 29) {
            printf("info: switching mount namespace to init...\n");
            switch_mnt_ns(1);
        }
    }

    if (uid == 0) {
        char *context = nullptr;
        if (se::getcon(&context) == 0) {
            int res = 0;

            res |= check_selinux("u:r:untrusted_app:s0", context, "binder", "call");
            res |= check_selinux("u:r:untrusted_app:s0", context, "binder", "transfer");

            if (res != 0) {
                perrorf("fatal: the su you are using does not allow app (u:r:untrusted_app:s0) to connect to su (%s) with binder.\n",
                        context);
                exit(EXIT_FATAL_BINDER_BLOCKED_BY_SELINUX);
            }
            se::freecon(context);
        }
    }

    printf("info: starter begin\n");
    fflush(stdout);

    if (access(apk_path.c_str(), R_OK) == 0) {
        printf("info: use apk path from argv\n");
        fflush(stdout);
    }

    if (apk_path.empty()) {
        auto f = popen("pm path " PACKAGE_NAME, "r");
        if (f) {
            char line[PATH_MAX]{0};
            fgets(line, PATH_MAX, f);
            trim(line);
            if (strstr(line, "package:") == line) {
                apk_path = line + strlen("package:");
            }
            pclose(f);
        }
    }

    if (apk_path.empty()) {
        perrorf("fatal: can't get path of manager\n");
        exit(EXIT_FATAL_PM_PATH);
    }

    printf("info: apk path is %s\n", apk_path.c_str());
    if (access(apk_path.c_str(), R_OK) != 0) {
        perrorf("fatal: can't access manager %s\n", apk_path.c_str());
        exit(EXIT_FATAL_PM_PATH);
    }

    if (prepare_only) {
        if (uid != 2000 || !offline_user) return EXIT_FATAL_UID;
        if (spawn_offline_starter(apk_path.c_str(), offline_user) < 0) return EXIT_FATAL_FORK;
        printf("info: monetsu_starter exit with 0\n");
        return EXIT_SUCCESS;
    }

    if (root_drop && !drop_root_to_shell()) {
        perrorf("fatal: unable to drop Root privileges safely\n");
        return EXIT_FATAL_DROP_PRIVILEGES;
    }

    std::vector<pid_t> candidates;
    foreach_proc([&](pid_t pid) {
        if (is_server_process(pid)) candidates.push_back(pid);
    });
    if (start_only_if_stopped) {
        for (auto pid : candidates) {
            if (is_server_process(pid) && !runs_previous_installation(pid, apk_path)) {
                printf("info: MonetSU is already running\n");
                if (uid == 2000 && offline_user) {
                    if (spawn_offline_starter(apk_path.c_str(), offline_user) < 0)
                        printf("warn: couldn't prepare offline startup\n");
                }
                return EXIT_SUCCESS;
            }
        }
    }
    if (!candidates.empty()) {
        printf(start_only_if_stopped ? "info: replacing stale MonetSU service after update...\n"
                                     : "info: killing old process...\n");
        for (auto pid : candidates) {
            if (!is_server_process(pid)) continue;
            if (start_only_if_stopped && !runs_previous_installation(pid, apk_path)) {
                printf("info: MonetSU is already running\n");
                if (uid == 2000 && offline_user) {
                    if (spawn_offline_starter(apk_path.c_str(), offline_user) < 0)
                        printf("warn: couldn't prepare offline startup\n");
                }
                return EXIT_SUCCESS;
            }
            if (kill(pid, SIGKILL) == 0) {
                printf("info: killed %d (%s)\n", pid, SERVER_NAME);
            } else if (errno != ESRCH) {
                perrorf("fatal: can't stop existing MonetSU (pid %d).\n", pid);
                return EXIT_FATAL_KILL;
            }
        }
    }

    printf("info: starting server...\n");
    fflush(stdout);
    LOGD("start_server");
    pid_t pid = spawn_detached(apk_path.c_str(), SERVER_CLASS_PATH, SERVER_NAME, nullptr, root_drop);
    if (pid < 0) {
        perrorf("fatal: can't fork\n");
        return EXIT_FATAL_FORK;
    }
    if (uid == 2000 && offline_user) {
        if (spawn_offline_starter(apk_path.c_str(), offline_user) < 0) {
            printf("warn: couldn't prepare offline startup\n");
        }
    }
    printf("info: monetsu_server pid is %d\n", pid);
    printf("info: monetsu_starter exit with 0\n");
    return EXIT_SUCCESS;
}
