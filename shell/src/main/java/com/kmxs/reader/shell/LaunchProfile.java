package com.kmxs.reader.shell;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 最近一次成功启动的配置。进程被杀后用它自动恢复，不需要前台服务。
 */
public final class LaunchProfile {

    private static final String PREFS = "root_guard";
    private static final String KEY_DIR = "dir";
    private static final String KEY_NAME = "name";
    private static final String KEY_ARGS = "args";
    private static final String KEY_ENV = "env";
    private static final String KEY_LOG = "log";
    private static final String KEY_ACTIVE = "active";
    private static final String KEY_SAVED_AT = "saved_at";
    private static final char ARG_SEP = '\n';
    private static final char ENV_SEP = '\u0001';

    public String dir = TmpShellProcess.DEFAULT_DIR;
    public String name = TmpShellProcess.DEFAULT_NAME;
    public String[] args = new String[0];
    public Map<String, String> env = Collections.emptyMap();
    public String logFile;
    public boolean active;
    public long savedAt;

    public static LaunchProfile of(String dir, String name, String[] args, Map<String, String> env) {
        LaunchProfile profile = new LaunchProfile();
        profile.dir = dir;
        profile.name = name;
        profile.args = args == null ? new String[0] : args.clone();
        profile.env = env == null ? Collections.emptyMap() : new LinkedHashMap<>(env);
        profile.active = true;
        profile.savedAt = System.currentTimeMillis();
        return profile;
    }

    public static LaunchProfile load(Context context) {
        SharedPreferences prefs = prefs(context);
        String name = prefs.getString(KEY_NAME, null);
        if (TextUtils.isEmpty(name)) {
            return null;
        }
        LaunchProfile profile = new LaunchProfile();
        profile.dir = prefs.getString(KEY_DIR, TmpShellProcess.DEFAULT_DIR);
        profile.name = name;
        profile.args = split(prefs.getString(KEY_ARGS, ""), ARG_SEP);
        profile.env = parseEnv(prefs.getString(KEY_ENV, ""));
        profile.logFile = prefs.getString(KEY_LOG, null);
        profile.active = prefs.getBoolean(KEY_ACTIVE, false);
        profile.savedAt = prefs.getLong(KEY_SAVED_AT, 0L);
        return profile;
    }

    public void save(Context context) {
        prefs(context).edit()
                .putString(KEY_DIR, dir)
                .putString(KEY_NAME, name)
                .putString(KEY_ARGS, join(args, ARG_SEP))
                .putString(KEY_ENV, joinEnv(env))
                .putString(KEY_LOG, logFile)
                .putBoolean(KEY_ACTIVE, active)
                .putLong(KEY_SAVED_AT, System.currentTimeMillis())
                .apply();
    }

    public static void setActive(Context context, boolean active) {
        prefs(context).edit().putBoolean(KEY_ACTIVE, active).apply();
    }

    /**
     * 把这条配置套到长驻进程上（不启动）。
     */
    public void applyTo(TmpShellProcess shell) {
        shell.setBinary(dir, name).setExtraShellArgs(args).setEnv(env).setLogFile(logFile);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String join(String[] values, char sep) {
        return values == null ? "" : String.join(String.valueOf(sep), values);
    }

    private static String[] split(String value, char sep) {
        if (TextUtils.isEmpty(value)) {
            return new String[0];
        }
        return value.split(String.valueOf(sep), -1);
    }

    private static String joinEnv(Map<String, String> env) {
        if (env == null || env.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : env.entrySet()) {
            if (sb.length() > 0) {
                sb.append(ENV_SEP);
            }
            sb.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return sb.toString();
    }

    private static Map<String, String> parseEnv(String value) {
        if (TextUtils.isEmpty(value)) {
            return Collections.emptyMap();
        }
        Map<String, String> env = new LinkedHashMap<>();
        for (String item : value.split(String.valueOf(ENV_SEP), -1)) {
            int eq = item.indexOf('=');
            if (eq > 0) {
                env.put(item.substring(0, eq), item.substring(eq + 1));
            }
        }
        return env;
    }
}
