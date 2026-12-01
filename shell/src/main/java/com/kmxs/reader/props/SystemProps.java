package com.kmxs.reader.props;

/**
 * 系统属性读取（测试功能）。
 *
 * <p>native 侧只用 bionic 公开的 {@code __system_property_foreach} /
 * {@code __system_property_read_callback}，普通 app 权限即可，不需要 root、
 * 不需要 su、也不 fork 任何进程。
 */
public final class SystemProps {

    private static boolean loaded;
    private static String loadError;

    private SystemProps() {
    }

    /**
     * 枚举当前进程能看到的系统属性。
     *
     * @return 形如 {@code key=value} 的按 key 排序的整段文本；读不到值的键标记为
     *         {@code <unreadable>}。首行是 {@code # uid=.. pid=.. abi=.. count=..} 头部。
     */
    public static String readAll() {
        String error = ensureLoaded();
        if (error != null) {
            return error;
        }
        try {
            return nativeReadAll();
        } catch (Throwable t) {
            return "native call failed: " + t;
        }
    }

    private static synchronized String ensureLoaded() {
        if (loaded) {
            return null;
        }
        if (loadError != null) {
            return loadError;
        }
        try {
            System.loadLibrary("sysprops");
            loaded = true;
            return null;
        } catch (Throwable t) {
            loadError = "System.loadLibrary(sysprops) failed: " + t;
            return loadError;
        }
    }

    private static native String nativeReadAll();
}
