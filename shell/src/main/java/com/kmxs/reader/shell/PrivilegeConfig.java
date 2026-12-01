package com.kmxs.reader.shell;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 提权入口配置。当前默认 {@code su}，后期换成 ksu / 自定义二进制时只改这里。
 */
public final class PrivilegeConfig {

    public enum LaunchMode {
        /**
         * {@code su -c "<payload>"}，Magisk / KernelSU 常用。
         */
        ARGS,
        /**
         * 先启动提权进程，再把 payload 写入 stdin。兼容只读 stdin 的 su。
         */
        STDIN
    }

    private final String binary;
    private final List<String> extraArgs;
    private final LaunchMode launchMode;


    public PrivilegeConfig(String binary, List<String> extraArgs, LaunchMode launchMode) {
        if (binary == null || binary.trim().isEmpty()) {
            throw new IllegalArgumentException("privilege binary is empty");
        }
        this.binary = binary;
        this.extraArgs = extraArgs == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(extraArgs));
        this.launchMode = launchMode == null ? LaunchMode.ARGS : launchMode;
    }

    public static PrivilegeConfig su() {
        if (ShellAssets.MYT){
            return sd();
        }
        return new PrivilegeConfig("su", Collections.singletonList("-c"), LaunchMode.ARGS);
    }


    public static PrivilegeConfig sd() {
        return new PrivilegeConfig("sd", Collections.singletonList("-c"), LaunchMode.ARGS);
    }
    /**
     * 当前进程已是 root 时直接用 {@code sh -c}，不再套一层 su。
     */
    public static PrivilegeConfig sh() {
        return new PrivilegeConfig("/system/bin/sh", Collections.singletonList("-c"), LaunchMode.ARGS);
    }

    public String binary() {
        return binary;
    }

    public LaunchMode launchMode() {
        return launchMode;
    }

    public List<String> argvFor(String payload) {
        List<String> argv = new ArrayList<>();
        argv.add(binary);
        argv.addAll(extraArgs);
        if (launchMode == LaunchMode.ARGS) {
            argv.add(payload);
        }
        return argv;
    }

    @Override
    public String toString() {
        return "PrivilegeConfig{"
                + "binary='" + binary + '\''
                + ", extraArgs=" + extraArgs
                + ", launchMode=" + launchMode
                + '}';
    }

    public PrivilegeConfig withBinary(String nextBinary) {
        return new PrivilegeConfig(nextBinary, extraArgs, launchMode);
    }

    public PrivilegeConfig withExtraArgs(String... nextArgs) {
        return new PrivilegeConfig(binary, nextArgs == null ? null : Arrays.asList(nextArgs), launchMode);
    }

    public PrivilegeConfig withLaunchMode(LaunchMode nextMode) {
        return new PrivilegeConfig(binary, extraArgs, nextMode);
    }
}
