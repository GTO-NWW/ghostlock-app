package com.kmxs.reader.bubble;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.kmxs.reader.shell.TmpShellProcess;

import java.io.IOException;

/**
 * 用 root 打开气泡、通知和后台运行配额。不碰 {@link TmpShellProcess} 的长驻进程。
 */
public final class BubbleGrants {

    public interface Callback {
        void onResult(TmpShellProcess.ExecResult result);
    }

    private BubbleGrants() {
    }

    public static void grantAsync(Context context, Callback callback) {
        Context app = context.getApplicationContext();
        BubbleNotifier.ensureChannels(app);
        String pkg = app.getPackageName();
        new Thread(() -> {
            TmpShellProcess.ExecResult result;
            try {
                result = TmpShellProcess.execOnce(script(pkg));
            } catch (IOException e) {
                Log.e(BubbleNotifier.TAG, "bubble grant failed", e);
                result = new TmpShellProcess.ExecResult(-1, String.valueOf(e.getMessage()));
            }
            TmpShellProcess.ExecResult done = result;
            if (callback != null) {
                new Handler(Looper.getMainLooper()).post(() -> callback.onResult(done));
            }
        }, "bubble-grant").start();
    }

    private static String script(String pkg) {
        if (pkg == null || !pkg.matches("[A-Za-z0-9_.]+")) {
            throw new IllegalArgumentException("invalid package: " + pkg);
        }
        return ""
                + "pm grant " + pkg + " android.permission.POST_NOTIFICATIONS\n"
                + "appops set " + pkg + " POST_NOTIFICATION allow\n"
                + "appops set " + pkg + " SYSTEM_ALERT_WINDOW allow\n"
                + "appops set " + pkg + " RUN_IN_BACKGROUND allow\n"
                + "appops set " + pkg + " RUN_ANY_IN_BACKGROUND allow\n"
                + "dumpsys deviceidle whitelist +" + pkg + "\n"
                + "cmd deviceidle whitelist +" + pkg + "\n"
                + "am set-inactive " + pkg + " false\n"
                + "am set-standby-bucket " + pkg + " active\n"
                + "settings put secure notification_bubbles 1\n"
                + "settings put global notification_bubbles 1\n"
                + "settings put global notification_cooldown_enabled 0\n"
                + "cmd notification set_bubbles " + pkg + " 1\n"
                + "cmd notification set_bubbles_channel " + pkg + " " + BubbleNotifier.CHANNEL_ID + " true\n"
                + "echo BUBBLE_GRANT_DONE\n";
    }
}
