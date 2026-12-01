package com.kmxs.reader.bubble;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.Window;

import com.kmxs.reader.shell.TmpShellProcess;

import java.io.IOException;

/**
 * 系统只在进程 importance 为 FOREGROUND 时保留 {@code FLAG_AUTO_EXPAND_BUBBLE}。
 * 后台由 root {@code am start} 拉起这个 1px 透明页，发出气泡后立刻结束。
 */
public class BubbleTrampoline extends Activity {

    private static volatile String expectedToken = "";

    public static boolean launch(Context context) {
        if (1==1){
            return false;
        }
        String pkg = context.getPackageName();
        String token = Long.toHexString(System.nanoTime());
        expectedToken = token;
        String cmd = "am start -n " + pkg + "/.bubble.BubbleTrampoline"
                + " --activity-no-animation"
                + " --activity-exclude-from-recents"
                + " --activity-no-history"
                + " --es token " + token;
        try {
            TmpShellProcess.ExecResult result = TmpShellProcess.execOnce(cmd);
            Log.i(BubbleNotifier.TAG, "trampoline code=" + result.code + " " + result.output.trim());
            return result.code == 0;
        } catch (IOException e) {
            Log.e(BubbleNotifier.TAG, "trampoline failed", e);
            return false;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window window = getWindow();
        window.setLayout(1, 1);
        window.setGravity(Gravity.TOP | Gravity.START);
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            String token = getIntent() == null ? null : getIntent().getStringExtra("token");
            if (token != null && token.equals(expectedToken)) {
                BubbleNotifier.check(this, true);
            }
        } catch (RuntimeException e) {
            Log.e(BubbleNotifier.TAG, "trampoline show failed", e);
        } finally {
            finish();
            overridePendingTransition(0, 0);
        }
    }
}
