package com.ghostlock.manager.profile

/**
 * One Linux capability: [bit] is the position in the kernel's `cap_effective`
 * bitmask (34 = `CAP_SYSLOG`, ...), [key] the KernelSU enum constant used in
 * template JSON, [display] the name without the `CAP_` prefix.
 */
data class LinuxCapability(val bit: Int, val key: String, val display: String, val description: String)

/**
 * Capability table, copied from KernelSU v3.3.1 `profile/Capabilities.kt`
 * (GPL-3.0 -> this module is GPL-3.0). Bits follow `linux/capability.h`.
 */
object Capabilities {
    val all: List<LinuxCapability> = listOf(
        LinuxCapability(0, "CAP_CHOWN", "CHOWN", "Make arbitrary changes to file UIDs and GIDs (see chown(2))"),
        LinuxCapability(1, "CAP_DAC_OVERRIDE", "DAC_OVERRIDE", "Bypass file read, write, and execute permission checks"),
        LinuxCapability(2, "CAP_DAC_READ_SEARCH", "DAC_READ_SEARCH", "Bypass file read permission checks and directory read and execute permission checks"),
        LinuxCapability(3, "CAP_FOWNER", "FOWNER", "Bypass permission checks on operations that normally require the filesystem UID of the process to match the UID of the file (e.g., chmod(2), utime(2)), excluding those operations covered by CAP_DAC_OVERRIDE and CAP_DAC_READ_SEARCH"),
        LinuxCapability(4, "CAP_FSETID", "FSETID", "Don’t clear set-user-ID and set-group-ID permission bits when a file is modified; set the set-group-ID bit for a file whose GID does not match the filesystem or any of the supplementary GIDs of the calling process"),
        LinuxCapability(5, "CAP_KILL", "KILL", "Bypass permission checks for sending signals (see kill(2))."),
        LinuxCapability(6, "CAP_SETGID", "SETGID", "Make arbitrary manipulations of process GIDs and supplementary GID list; allow setgid(2) manipulation of the caller’s effective and real group IDs"),
        LinuxCapability(7, "CAP_SETUID", "SETUID", "Make arbitrary manipulations of process UIDs (setuid(2), setreuid(2), setresuid(2), setfsuid(2)); allow changing the current process user IDs; allow changing of the current process group ID to any value in the system’s range of legal group IDs"),
        LinuxCapability(8, "CAP_SETPCAP", "SETPCAP", "If file capabilities are supported: grant or remove any capability in the caller’s permitted capability set to or from any other process. (This property supersedes the obsolete notion of giving a process all capabilities by granting all capabilities in its permitted set, and of removing all capabilities from a process by granting no capabilities in its permitted set. It does not permit any actions that were not permitted before.)"),
        LinuxCapability(9, "CAP_LINUX_IMMUTABLE", "LINUX_IMMUTABLE", "Set the FS_APPEND_FL and FS_IMMUTABLE_FL inode flags (see chattr(1))."),
        LinuxCapability(10, "CAP_NET_BIND_SERVICE", "NET_BIND_SERVICE", "Bind a socket to Internet domain"),
        LinuxCapability(11, "CAP_NET_BROADCAST", "NET_BROADCAST", "Make socket broadcasts, and listen to multicasts"),
        LinuxCapability(12, "CAP_NET_ADMIN", "NET_ADMIN", "Perform various network-related operations: interface configuration, administration of IP firewall, masquerading, and accounting, modify routing tables, bind to any address for transparent proxying, set type-of-service (TOS), clear driver statistics, set promiscuous mode, enabling multicasting, use setsockopt(2) to set the following socket options: SO_DEBUG, SO_MARK, SO_PRIORITY (for a priority outside the range 0 to 6), SO_RCVBUFFORCE, and SO_SNDBUFFORCE"),
        LinuxCapability(13, "CAP_NET_RAW", "NET_RAW", "Use RAW and PACKET sockets"),
        LinuxCapability(14, "CAP_IPC_LOCK", "IPC_LOCK", "Lock memory (mlock(2), mlockall(2), mmap(2), shmctl(2))"),
        LinuxCapability(15, "CAP_IPC_OWNER", "IPC_OWNER", "Bypass permission checks for operations on System V IPC objects"),
        LinuxCapability(16, "CAP_SYS_MODULE", "SYS_MODULE", "Load and unload kernel modules (see init_module(2) and delete_module(2)); in kernels before 2.6.25, this also granted rights for various other operations related to kernel modules"),
        LinuxCapability(17, "CAP_SYS_RAWIO", "SYS_RAWIO", "Perform I/O port operations (iopl(2) and ioperm(2)); access /proc/kcore"),
        LinuxCapability(18, "CAP_SYS_CHROOT", "SYS_CHROOT", "Use chroot(2)"),
        LinuxCapability(19, "CAP_SYS_PTRACE", "SYS_PTRACE", "Trace arbitrary processes using ptrace(2)"),
        LinuxCapability(20, "CAP_SYS_PACCT", "SYS_PACCT", "Use acct(2)"),
        LinuxCapability(21, "CAP_SYS_ADMIN", "SYS_ADMIN", "Perform a range of system administration operations including: quotactl(2), mount(2), umount(2), swapon(2), swapoff(2), sethostname(2), and setdomainname(2); set and modify process resource limits (setrlimit(2)); perform various network-related operations (e.g., setting privileged socket options, enabling multicasting, interface configuration); perform various IPC operations (e.g., SysV semaphores, POSIX message queues, System V shared memory); allow reboot and kexec_load(2); override /proc/sys kernel tunables; perform ptrace(2) PTRACE_SECCOMP_GET_FILTER operation; perform some tracing and debugging operations (see ptrace(2)); administer the lifetime of kernel tracepoints (tracefs(5)); perform the KEYCTL_CHOWN and KEYCTL_SETPERM keyctl(2) operations; perform the following keyctl(2) operations: KEYCTL_CAPABILITIES, KEYCTL_CAPSQUASH, and KEYCTL_PKEY_ OPERATIONS; set state for the Extensible Authentication Protocol (EAP) kernel module; and override the RLIMIT_NPROC resource limit; allow ioperm/iopl access to I/O ports"),
        LinuxCapability(22, "CAP_SYS_BOOT", "SYS_BOOT", "Use reboot(2) and kexec_load(2), reboot and load a new kernel for later execution"),
        LinuxCapability(23, "CAP_SYS_NICE", "SYS_NICE", "Raise process nice value (nice(2), setpriority(2)) and change the nice value for arbitrary processes; set real-time scheduling policies for calling process, and set scheduling policies and priorities for arbitrary processes (sched_setscheduler(2), sched_setparam(2)"),
        LinuxCapability(24, "CAP_SYS_RESOURCE", "SYS_RESOURCE", "Override resource Limits. Set resource limits (setrlimit(2), prlimit(2)), override quota limits (quota(2), quotactl(2)), override reserved space on ext2 filesystem (ext2_ioctl(2)), override size restrictions on IPC message queues (msg(2)) and system V shared memory segments (shmget(2)), and override the /proc/sys/fs/pipe-size-max limit"),
        LinuxCapability(25, "CAP_SYS_TIME", "SYS_TIME", "Set system clock (settimeofday(2), stime(2), adjtimex(2)); set real-time (hardware) clock"),
        LinuxCapability(26, "CAP_SYS_TTY_CONFIG", "SYS_TTY_CONFIG", "Use vhangup(2); employ various privileged ioctl(2) operations on virtual terminals"),
        LinuxCapability(27, "CAP_MKNOD", "MKNOD", "Create special files using mknod(2)"),
        LinuxCapability(28, "CAP_LEASE", "LEASE", "Establish leases on arbitrary files (see fcntl(2))"),
        LinuxCapability(29, "CAP_AUDIT_WRITE", "AUDIT_WRITE", "Write records to kernel auditing log"),
        LinuxCapability(30, "CAP_AUDIT_CONTROL", "AUDIT_CONTROL", "Enable and disable kernel auditing; change auditing filter rules; retrieve auditing status and filtering rules"),
        LinuxCapability(31, "CAP_SETFCAP", "SETFCAP", "If file capabilities are supported: grant or remove any capability in any capability set to any file"),
        LinuxCapability(32, "CAP_MAC_OVERRIDE", "MAC_OVERRIDE", "Override Mandatory Access Control (MAC). Implemented for the Smack Linux Security Module (LSM)"),
        LinuxCapability(33, "CAP_MAC_ADMIN", "MAC_ADMIN", "Allow MAC configuration or state changes. Implemented for the Smack LSM"),
        LinuxCapability(34, "CAP_SYSLOG", "SYSLOG", "Perform privileged syslog(2) operations. See syslog(2) for information on which operations require privilege"),
        LinuxCapability(35, "CAP_WAKE_ALARM", "WAKE_ALARM", "Trigger something that will wake up the system"),
        LinuxCapability(36, "CAP_BLOCK_SUSPEND", "BLOCK_SUSPEND", "Employ features that can block system suspend"),
        LinuxCapability(37, "CAP_AUDIT_READ", "AUDIT_READ", "Allow reading the audit log via a multicast netlink socket"),
        LinuxCapability(38, "CAP_PERFMON", "PERFMON", "Allow performance monitoring via perf_event_open(2)"),
        LinuxCapability(39, "CAP_BPF", "BPF", "Allow BPF operations via bpf(2)"),
        LinuxCapability(40, "CAP_CHECKPOINT_RESTORE", "CHECKPOINT_RESTORE", "Allow processes to be checkpointed via checkpoint/restore in user namespace(2)"),
    )

    private val byKey = all.associateBy { it.key }
    private val byBit = all.associateBy { it.bit }

    fun find(key: String): LinuxCapability? = byKey[key]

    fun of(bit: Int): LinuxCapability? = byBit[bit]
}
