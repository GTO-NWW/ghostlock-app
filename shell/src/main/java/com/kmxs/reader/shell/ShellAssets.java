package com.kmxs.reader.shell;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;


import com.kmxs.reader.ShellApp;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 {@code assets/shell} 拷到 {@code /data/local/tmp/.g}（目录名和文件名都做了隐蔽化）。
 * 同一版本只拷一次。
 */
public final class ShellAssets {

    public interface Callback {
        void onReady();

        void onError(Exception error);
    }

    private static final String ASSET_DIR = "shell";
    private static final String DEST_DIR = RootGuard.BIN_DIR;
    private static final String PREFS = "shell_assets";
    /** 资源内容版本：改了 assets/shell 下的任何字节日志就 +1，保证装新包一定重拷。 */
    private static final int ASSET_REVISION = 2;
    
    public final static boolean MYT = false;
    private static final String KEY_VERSION = "copied_version_hidden";

    /** 抓包二进制落盘名，别用 ghosttap 这种好猜的名字。 */
    public static final String BIN_NAME = "g";
    /** 默认配置文件名。 */
    public static final String CONF_NAME = "c";
    /** 触摸注入器落盘名（按 ABI）。 */
    public static final String INPUT_ARM64 = "gi";
    public static final String INPUT_ARM = "gi32";
    public static final String INPUT_X64 = "gi64";

    private static final Map<String, String> RENAME = new HashMap<>();

    private static final Object LOCK = new Object();

    static {
        RENAME.put("ghosttap", BIN_NAME);
        RENAME.put("wpk_default.json", CONF_NAME);
        RENAME.put("ghostinput", INPUT_ARM64);
        RENAME.put("ghostinput32", INPUT_ARM);
        RENAME.put("ghostinput64", INPUT_X64);
    }

    private ShellAssets() {
    }

    public static String binPath(String name) {
        return DEST_DIR + "/" + name;
    }

    /** 用 versionCode + 资源版本组成戳，只改资源不改 versionCode 也能刷下去。 */
    private static int installStamp() {
//        return BuildConfig.VERSION_CODE * 100 + ASSET_REVISION;
        Integer versionCode = ShellApp.instance().getAuthRepository().appVersionCode();
        if (versionCode == null){
            versionCode = 1;
        }
        return versionCode * 100 + ASSET_REVISION;

    }

    public static boolean isInstalled(Context context) {
        return prefs(context).getInt(KEY_VERSION, -1) == installStamp();
//        return true;
    }

    /**
     * 当前版本已拷贝过则立刻回调；否则在后台拷贝完成后回到主线程。
     */
    public static void ensure(Context context, Callback callback) {
        Context app = context.getApplicationContext();
        if (isInstalled(app)) {
            callback.onReady();
            return;
        }
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                synchronized (LOCK) {
                    if (!isInstalled(app)) {
                        install(app);
                        prefs(app).edit().putInt(KEY_VERSION, installStamp()).commit();
                    }
                }
                main.post(callback::onReady);
            } catch (Exception error) {
                main.post(() -> callback.onError(error));
            }
        }, "shell-assets").start();
    }

    private static void install(Context context) throws IOException {
        File stage = new File(context.getCacheDir(), "shell-stage");
        deleteRecursive(stage);
        if (!stage.mkdirs() && !stage.isDirectory()) {
            throw new IOException("cannot create " + stage);
        }
        List<String[]> pairs = new ArrayList<>();
        collect(context, ASSET_DIR, stage, DEST_DIR, pairs);
        if (pairs.isEmpty()) {
            throw new IOException("assets/shell is empty");
        }
        StringBuilder script = new StringBuilder();
        for (String[] pair : pairs) {
            String dest = pair[1];
            int slash = dest.lastIndexOf('/');
            script.append("mkdir -p ").append(quote(dest.substring(0, slash))).append('\n');
            script.append("cp -f ").append(quote(pair[0])).append(' ').append(quote(dest)).append('\n');
            script.append("chmod 755 ").append(quote(dest)).append('\n');
        }
        script.append("echo SHELL_ASSETS_OK\n");
        TmpShellProcess.ExecResult result = TmpShellProcess.execOnce(script.toString());
        if (result.code != 0 || !result.output.contains("SHELL_ASSETS_OK")) {
            throw new IOException("copy exited " + result.code + " " + result.output.trim());
        }
        deleteRecursive(stage);
    }

    private static void collect(Context context, String assetDir, File stageDir, String destDir, List<String[]> pairs)
            throws IOException {
        String[] names = context.getAssets().list(assetDir);
        if (names == null) {
            return;
        }
        for (String name : names) {
            if (!isSafeName(name)) {
                throw new IOException("unsafe asset name: " + name);
            }
            String childAsset = assetDir + "/" + name;
            String[] nested = context.getAssets().list(childAsset);
            File staged = new File(stageDir, name);
            String dest = destDir + "/" + mapName(name);
            if (nested != null && nested.length > 0) {
                collect(context, childAsset, staged, dest, pairs);
            } else {
                copyAsset(context, childAsset, staged);
                pairs.add(new String[]{staged.getAbsolutePath(), dest});
            }
        }
    }

    private static void copyAsset(Context context, String assetPath, File out) throws IOException {
        File parent = out.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("cannot create " + parent);
        }
        try (InputStream in = context.getAssets().open(assetPath);
             OutputStream output = new FileOutputStream(out)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > 0) {
                    output.write(buf, 0, n);
                }
            }
        }
    }

    private static String mapName(String name) {
        String mapped = RENAME.get(name);
        return mapped == null ? name : mapped;
    }

    private static boolean isSafeName(String name) {
        return name != null && name.matches("[A-Za-z0-9._-]+") && !".".equals(name) && !"..".equals(name);
    }

    private static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void deleteRecursive(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
