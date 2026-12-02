package com.kmxs.reader;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.kmxs.reader.input.GhostInput;
import com.kmxs.reader.log.GhostLog;
import com.kmxs.reader.props.SystemProps;
import com.kmxs.reader.sdk.Shiply;
import com.kmxs.reader.shell.LaunchProfile;
import com.kmxs.reader.shell.PrivilegeConfig;
import com.kmxs.reader.shell.RootGuard;
import com.kmxs.reader.shell.TmpShellProcess;
import com.mmbox.xbrowser.api.Launchers;
import com.mmbox.xbrowser.api.PokerPlatform;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

public class ShellMainActivity extends AppCompatActivity implements GhostLog {

    private static final int MAX_LOG_LINES = 20;
    private static final long LOG_FLUSH_MS = 80L;

    private final ArrayDeque<String> logLines = new ArrayDeque<>();
    private final StringBuilder pendingLogs = new StringBuilder();
    private final Runnable flushLogs = this::flushLogsToView;

    private ScrollView logScroll;
    private TextView logView;
    private TextView userNameView;
    private boolean followHead = true;
    private boolean flushPosted;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_kms_main);
        ShellApp.instance().getAppLog().setExtraLog(this);

//        BallManager.instance().setFloatPermission(this);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        logScroll = findViewById(R.id.shell_log_scroll);
        logView = findViewById(R.id.shell_log);
        logScroll.getViewTreeObserver().addOnScrollChangedListener(() -> followHead = logScroll.getScrollY() <= 48);

        /* 三条与 drta 共用的入口都走 com.mmbox.xbrowser.api.Launchers：
         * 界面只是调用点，不再持有流程与状态。 */
        findViewById(R.id.startPoker).setOnClickListener(view -> Launchers.start(PokerPlatform.WE));
        findViewById(R.id.startAppdome).setOnClickListener(view -> onAppdomeClick());
        findViewById(R.id.startPilot).setOnClickListener(view -> onStartPilot());
        findViewById(R.id.startBubble).setOnClickListener(view -> Launchers.grantBubble());
        findViewById(R.id.startInject).setOnClickListener(view -> onInjectTest());
        findViewById(R.id.startUpdate).setOnClickListener(view -> onStartUpdate());
        findViewById(R.id.startAA).setOnClickListener(view -> Launchers.start(PokerPlatform.AA));
        findViewById(R.id.startProps).setOnClickListener(view -> onStartProps());

        userNameView = findViewById(R.id.tvUserName);
        userNameView.setOnClickListener(view -> onUserNameClick());
        refreshUserName();
    }

    @Override
    protected void onDestroy() {
        /* 只摘掉「界面这一个日志订阅者」；长驻进程的 listener 归 ShellLauncher 所有，
         * 不随界面销毁清空，否则 drta 触发的启动会丢掉后续输出。 */
        ShellApp.instance().getAppLog().setExtraLog(null);
        logView.removeCallbacks(flushLogs);
        super.onDestroy();
    }

    private void onUserNameClick() {
        View content = getLayoutInflater().inflate(R.layout.dialog_login, null, false);
        EditText userNameInput = content.findViewById(R.id.etUserName);
        EditText passwordInput = content.findViewById(R.id.etPassword);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("登录")
                .setView(content)
                .setPositiveButton("登录", null)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                String userName = userNameInput.getText().toString().trim();
                String password = passwordInput.getText().toString();
                if (TextUtils.isEmpty(userName) || TextUtils.isEmpty(password)) {
                    Toast.makeText(this, "请输入用户名和密码", Toast.LENGTH_SHORT).show();
                    return;
                }
                view.setEnabled(false);
                ShellApp.instance().getAuthRepository().login(userName, password, (success, errorMessage) -> {
                    if (isFinishing()) {
                        return;
                    }
                    view.setEnabled(true);
                    if (success) {
                        dialog.dismiss();
                        refreshUserName();
                        Toast.makeText(this, "登录成功", Toast.LENGTH_SHORT).show();
                    } else {
                        String message = TextUtils.isEmpty(errorMessage) ? "登录失败" : errorMessage;
                        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                    }
                });
            });
        });
        dialog.show();
    }


    private void refreshUserName() {
        ShellApp.instance().getAuthRepository().currentUserName(name -> {
            if (isFinishing() || userNameView == null) {
                return;
            }
            userNameView.setText(TextUtils.isEmpty(name) ? "Login" : name);
        });
    }

    private void onStartPilot() {
//        String userJson = " {\"sessionToken\":null, \"user\":{\"userId\":888888}}";
//        JSONObject user = new JSONObject(JSON.parseObject(userJson).getInnerMap());
//        BrideClient.instance().onReceivedSceneMessage(user);
    }

    private void onAppdomeClick() {
        // /data/local/tmp/.g/gt_appdome --package com.zbakxmq.hwoutk --host analytics.appdome.com --out /data/local/tmp/.g/d --max-reports 1000

        TmpShellProcess shell = TmpShellProcess.get();
        shell.setExtraShellArgs("--package", "com.zbakxmq.hwoutk",
                "--host", "analytics.appdome.com",
                "--out", RootGuard.BIN_DIR + "/d",
                "--max-reports", "10000");

        shell.setBinary("/data/local/tmp", "gt_appdome");
        Map<String, String> appdomeEnv = new HashMap<>();
        appdomeEnv.put("PATH", "/system/bin:/system/xbin");
        RootGuard.rememberProfile(this, LaunchProfile.of("/data/local/tmp", "gt_appdome",
                new String[]{"--package", "com.zbakxmq.hwoutk",
                        "--host", "analytics.appdome.com",
                        "--out", RootGuard.BIN_DIR + "/d",
                        "--max-reports", "10000"}, appdomeEnv));
        shell.setEnv(appdomeEnv);

        shell.setPrivilege(PrivilegeConfig.su())
                .setListener(new TmpShellProcess.Listener() {
                    @Override
                    public void onStarted(long pid) {
                        appendLog("[started] pid=" + pid + " path=" + shell.shellPath());
                    }

                    @Override
                    public void onOutput(String line) {
                        appendLog(line);
                    }

                    @Override
                    public void onExited(int code) {
                        appendLog("[exited] code=" + code);
                    }

                    @Override
                    public void onError(Exception error) {
                        appendLog("[error] " + error.getMessage());
                    }
                });

        if (shell.isAlive()) {
            appendLog("[already running] " + shell.shellPath());
            return;
        }
        appendLog("[starting] " + shell.shellPath());
        shell.startAsync();
    }

    /**
     * 测试：jni 枚举系统属性（__system_property_foreach，普通 app 权限，不碰 root）。
     */
    private void onStartProps() {
        appendLog("[props] 以 app 权限枚举系统属性");
        new Thread(() -> {
            String dump = SystemProps.readAll();
            int count = countPropertyLines(dump);
            String savedPath = savePropsDump(dump);
            runOnUiThread(() -> {
                if (isFinishing()) {
                    return;
                }
                appendLog("[props] uid/abi/count -> " + count + " 项");
                if (savedPath != null) {
                    appendLog("[props] saved " + savedPath);
                }
                showPropsDialog(dump, count);
            });
        }, "sys-props").start();
    }

    /** 顺手落一份到 app 外部目录，方便 adb 拉出来比对。 */
    private String savePropsDump(String dump) {
        try {
            File dir = new File(getExternalFilesDir(null), "props");
            if (!dir.exists() && !dir.mkdirs()) {
                return null;
            }
            File file = new File(dir, "props.txt");
            try (FileWriter writer = new FileWriter(file)) {
                writer.write(dump);
            }
            return file.getAbsolutePath();
        } catch (IOException e) {
            return null;
        }
    }

    private static int countPropertyLines(String dump) {
        if (dump == null || dump.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (String line : dump.split("\n")) {
            if (!line.isEmpty() && line.charAt(0) != '#') {
                count++;
            }
        }
        return count;
    }

    private void showPropsDialog(String dump, int count) {
        int pad = Math.round(getResources().getDisplayMetrics().density * 12f);
        TextView text = new TextView(this);
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextSize(11f);
        text.setTextIsSelectable(true);
        text.setPadding(pad, pad, pad, pad);
        text.setText(dump);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(text, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle("系统属性 (" + count + ")")
                .setView(scroll)
                .setPositiveButton("复制", (dialog, which) -> copyProps(dump))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void copyProps(String dump) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("system props", dump));
        Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show();
    }

    private void appendLog(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        pendingLogs.append(text);
        if (text.charAt(text.length() - 1) != '\n') {
            pendingLogs.append('\n');
        }
        if (!flushPosted) {
            flushPosted = true;
            logView.postDelayed(flushLogs, LOG_FLUSH_MS);
        }
    }

    private void flushLogsToView() {
        flushPosted = false;
        if (pendingLogs.length() == 0) {
            return;
        }
        String chunk = pendingLogs.toString();
        pendingLogs.setLength(0);
        for (String line : chunk.split("\n", -1)) {
            if (line.isEmpty()) {
                continue;
            }
            logLines.addFirst(line);
            while (logLines.size() > MAX_LOG_LINES) {
                logLines.removeLast();
            }
        }
        StringBuilder rendered = new StringBuilder(logLines.size() * 64);
        for (String line : logLines) {
            rendered.append(line).append('\n');
        }
        logView.setText(rendered);
        if (followHead) {
            logScroll.post(() -> logScroll.scrollTo(0, 0));
        }
    }

    @Override
    public void message(String tag, String message) {
        appendLog(String.format("[%s] %s", tag, message));
    }

    @Override
    public void error(String message) {
        appendLog("error -> " + message);
    }

    /**
     * 注入自测：3 秒后点屏幕中心，再过 1.2 秒上滑一段。
     * 按下按钮后立刻切到目标 app，用来确认「后台也能点 / 手感是否自然」。
     */
    private void onInjectTest() {
        GhostInput input = GhostInput.get();
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        float cx = metrics.widthPixels / 2f;
        float cy = metrics.heightPixels / 2f;
        appendLog("[inject] 3s 后点击中心 + 1.2s 后上滑，请切到目标 app 且别碰屏幕");

        input.setListener((command, response) -> appendLog("[inject] " + command + " -> " + response));
        input.init(getApplicationContext());
        input.reset();
        input.probe();
        logView.postDelayed(() -> appendLog("[inject] dev " + input.lastInfo()), 900L);
        input.tapDelayed(cx, cy, 3000L, 0);
        input.swipeDelayed(cx, cy + metrics.heightPixels * 0.22f, cx, cy - metrics.heightPixels * 0.22f,
                420, 4200L);
        logView.postDelayed(() -> {
            appendLog("[inject] dev2 " + input.lastInfo());
            appendLog("[inject] ready=" + input.isReady());
        }, 5200L);
    }

    private void onStartUpdate() {
        Shiply.Companion.checkupdate(true);
    }
}
