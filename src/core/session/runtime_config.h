#ifndef GHOSTLOCK_RUNTIME_CONFIG_H
#define GHOSTLOCK_RUNTIME_CONFIG_H

#include "profile/model.h"


#include <string>

namespace ghostlock::config {
    /* One runtime snapshot captured once from the environment. Paths own their
 * storage; callers convert to c_str() only at syscall/exec boundaries so no
 * temporary string pointer can outlive the snapshot. */
    class RuntimeConfig final {
    public:
        int32_t main_cpu = 0;
        int32_t consumer_cpu = 1;
        std::string home_dir = "/data/local/tmp";
        std::string root_script_path = "/data/local/tmp/sys_root.sh";
        /* Per-run KernelSU log (U01-S14): Kotlin passes SYS_KSU_LOG so a
   * previous run's markers can never be misread; falls back to the legacy
   * home-dir name for CLI runs. */
        std::string ksu_log_path = "/data/local/tmp/sys_ksu.log";
        /* ksud binary from SYS_KSUD, shell-escaped for the root
         * script; empty keeps the script's own search order. */
        std::string ksud_path;
        /* Manager package from SYS_KSU_PACKAGE, shell-escaped. The app
         * passes its own package (it is the manager); empty keeps the upstream
         * default, so `--load-prebuilt-profile` CLI runs are unchanged. */
        std::string ksu_manager_package;
        /* Directory holding our own kernelsu.ko per KMI (SYS_KSU_KO_DIR). The
         * vendored module is built with CONFIG_KSU_DEBUG so the manager appid can
         * be set at runtime; empty falls back to `ksud late-load`'s embedded
         * official module, which pins the manager to me.weishu.kernelsu. */
        std::string ksu_ko_dir;
        /* Kernel-log dump directory from --dump-kernel-log; empty disables the dump. */
        std::string debug_dir;

        RuntimeConfig() noexcept = default;

        /* Capture the process environment exactly once. */
        int32_t init();

        /* Merge the profile's recommended CPU pair (validated). */
        int32_t apply_profile(const ghostlock::profile::TargetProfile *profile);

        void log() const;
    };

    /* The process snapshot is owned by ExploitSession. Callers reach it through
 * this accessor; the public reference alias is gone (CPP12/SESSION-01). */
    RuntimeConfig &runtime_config_snapshot() noexcept;
} // namespace ghostlock::config

#endif
