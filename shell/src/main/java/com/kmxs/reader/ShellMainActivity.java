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

import com.alibaba.fastjson.JSONArray;
import com.kmxs.reader.bubble.BubbleGrants;
import com.kmxs.reader.bubble.BubbleNotifier;
import com.kmxs.reader.input.GhostInput;
import com.kmxs.reader.log.GhostLog;
import com.kmxs.reader.log.GhostLogSink;
import com.kmxs.reader.props.SystemProps;
import com.kmxs.reader.sdk.Shiply;
import com.kmxs.reader.shell.LaunchProfile;
import com.kmxs.reader.shell.PrivilegeConfig;
import com.kmxs.reader.shell.RootGuard;
import com.kmxs.reader.shell.ShellAssets;
import com.kmxs.reader.shell.TmpShellProcess;
import com.mmbox.xbrowser.api.IBridgeClient;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

public class ShellMainActivity extends AppCompatActivity implements GhostLog {

    private static final int MAX_LOG_LINES = 20;
    private static final long LOG_FLUSH_MS = 80L;

    private static final String AA_BIN_NAME = "android-unitywebrequest-capture";
    private static final String AA_LOG_PATH = "/sdcard/Download/log13.txt";
//    private static final String AA_API_URL = "http://192.168.9.101:9002/shadow/getInstanceIdToken/fire";
    private static final String AA_API_URL = "ws://192.168.9.101:9002/pilot/8888888";


    private static final String AA_SCAN_PKG = "com.plusaa.amula";

    private final ArrayDeque<String> logLines = new ArrayDeque<>();
    private final StringBuilder pendingLogs = new StringBuilder();
    private final Runnable flushLogs = this::flushLogsToView;

    private ScrollView logScroll;
    private TextView logView;
    private TextView userNameView;
    private boolean followHead = true;
    private boolean flushPosted;
    private boolean bubbleStarting;
    private boolean bubbleCancel;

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

        findViewById(R.id.startPoker).setOnClickListener(view -> onStartClick());
        findViewById(R.id.startAppdome).setOnClickListener(view -> onAppdomeClick());
        findViewById(R.id.startPilot).setOnClickListener(view -> onStartPilot());
        findViewById(R.id.startBubble).setOnClickListener(view -> onStartBubble());
        findViewById(R.id.startInject).setOnClickListener(view -> onInjectTest());
        findViewById(R.id.startUpdate).setOnClickListener(view -> onStartUpdate());
        findViewById(R.id.startAA).setOnClickListener(view -> onStartAA());
        findViewById(R.id.startProps).setOnClickListener(view -> onStartProps());

        userNameView = findViewById(R.id.tvUserName);
        userNameView.setOnClickListener(view -> onUserNameClick());
        refreshUserName();
    }

    @Override
    protected void onDestroy() {
        ShellApp.instance().getAppLog().setExtraLog(null);
        TmpShellProcess.get().setListener(null);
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

    private void onStartBubble() {
//        if (BubbleService.isRunning()) {
//            BubbleService.stop(this);
//            appendLog("[bubble] stopped");
//            return;
//        }
        if (bubbleStarting) {
            bubbleCancel = true;
            appendLog("[bubble] cancelled");
            return;
        }
        bubbleCancel = false;
        bubbleStarting = true;
        appendLog("[bubble] granting root permissions");
        BubbleGrants.grantAsync(this, result -> {
            bubbleStarting = false;
            if (bubbleCancel) {
                bubbleCancel = false;
                if (!isFinishing()) {
                    appendLog("[bubble] cancelled");
                }
                return;
            }
            if (!isFinishing()) {
                appendLog("[bubble] grant code=" + result.code);
                if (!TextUtils.isEmpty(result.output)) {
                    appendLog(result.output.trim());
                }
            }
//            BubbleService.start(getApplicationContext());
//            if (!isFinishing()) {
//                appendLog("[bubble] every 5s");
//            }
            BubbleNotifier.show("app", "启动成功");
            ShellApp.instance().getAppLog().message("app", "启动成功");
        });
    }

    private void onStartClick() {
        if (!ShellAssets.isInstalled(this)) {
            appendLog("[shell] copying assets/shell");
        }
        ShellAssets.ensure(this, new ShellAssets.Callback() {
            @Override
            public void onReady() {
                if (!isFinishing()) {
                    startPoker();
                }
            }

            @Override
            public void onError(Exception error) {
                if (isFinishing()) {
                    return;
                }
                String message = error.getMessage() == null ? "copy failed" : error.getMessage();
                appendLog("[shell] " + message);
            }
        });
    }

    private void startPoker() {
        ShellApp.instance().getBridgeClient().resetPlatform("we_poker_phone");

        onStartBubble();

        TmpShellProcess shell = TmpShellProcess.get();
        Map<String, String> env = new HashMap<>();
        env.put("PATH", "/system/bin:/system/xbin");
        env.put("INSTANCE_ID", "fire");
        shell.setEnv(env);
        shell.setBinary(RootGuard.BIN_DIR, ShellAssets.BIN_NAME);
        shell.setExtraShellArgs("--wait", "0", RootGuard.BIN_DIR + "/" + ShellAssets.CONF_NAME);
        RootGuard.rememberProfile(this, LaunchProfile.of(RootGuard.BIN_DIR, ShellAssets.BIN_NAME,
                new String[]{"--wait", "0", RootGuard.BIN_DIR + "/" + ShellAssets.CONF_NAME}, env));

//        shell.setBinary("", "cp");
//        shell.setExtraShellArgs("/data/user/0/com.zbakxmq.hwoutk/databases/jsb.sqlite", "/data/local/tmp/test.sqlite");
        shell.setPrivilege(PrivilegeConfig.su())
                .setListener(new TmpShellProcess.Listener() {
                    @Override
                    public void onStarted(long pid) {
                        appendLog("[started] pid=" + pid + " path=" + shell.shellPath());
                        ShellApp.instance().getAppLog().message("ghost", "[started] pid=" + pid + " path=" + shell.shellPath());
                    }

                    @Override
                    public void onOutput(String line) {
//                        Log.e("myTag", line);
                        ShellApp.instance().getAppLog().message("ghost", line);
                        appendLog(line);
                        dispatchLog(line);
                    }

                    @Override
                    public void onExited(int code) {
                        appendLog("[exited] code=" + code);
                        ShellApp.instance().getAppLog().message("ghost", "[exited] code=" + code);
                    }

                    @Override
                    public void onError(Exception error) {
                        appendLog("[error] " + error.getMessage());
                        ShellApp.instance().getAppLog().message("ghost", "[error] " + error.getMessage());
                    }
                });

        if (shell.isAlive()) {
            appendLog("[already running] " + shell.shellPath());
            return;
        }
        appendLog("[starting] " + shell.shellPath());
        shell.startAsync();
    }

    private void dispatchLog(String line) {
//        if (line.contains("LOCAL payload")) {
//            Log.e("myTag", "dispatchLog: " + line);
//        }
        JSONArray nextArray = GhostLogSink.apply(line);
        if (nextArray == null) {
            return;
        }
        ShellApp.instance().getAppLog().message("ghost", nextArray.toString());
        int size = nextArray.size();
        IBridgeClient bridgeClient = ShellApp.instance().getBridgeClient();
        for (int i = 0; i < size; i++) {
            bridgeClient.onReceiveH5Message(nextArray.getJSONObject(i));
        }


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

    /**
     * UnityWebRequest 抓包（uwr 模式）：等价于
     * <pre>
     * pkill -9 -f android-unitywebrequest-capture
     * rm -f /sdcard/Download/log13.txt
     * /data/local/tmp/android-unitywebrequest-capture uwr --api-url ... --scan-pkg ... >> log 2>&1 &
     * </pre>
     * 区别：抓包进程留在前台（root 子进程）并把输出 tee 到日志文件，app 里也能实时看到。
     */
    private void onStartAA() {
        if (!ShellAssets.isInstalled(this)) {
            appendLog("[aa] copying assets/shell");
        }
        ShellAssets.ensure(this, new ShellAssets.Callback() {
            @Override
            public void onReady() {
                if (!isFinishing()) {
                    startAA();
                }
            }

            @Override
            public void onError(Exception error) {
                if (isFinishing()) {
                    return;
                }
                String message = error.getMessage() == null ? "copy failed" : error.getMessage();
                appendLog("[aa] " + message);
            }
        });
    }

    private void startAA() {
        ShellApp.instance().getBridgeClient().resetPlatform("aa_poker");
        onStartBubble();

        final String binPath = ShellAssets.binPath(AA_BIN_NAME);
        String[] args = new String[]{"uwr", "--api-url", AA_API_URL, "--scan-pkg", AA_SCAN_PKG};
        Map<String, String> env = new HashMap<>();
        env.put("PATH", "/system/bin:/system/xbin");
        env.put("INSTANCE_ID", "fire");

        TmpShellProcess shell = TmpShellProcess.get();
        // 先收掉自己手里的这份，避免 start() 里 “already running” 短路
        shell.stop();
        shell.setBinary(RootGuard.BIN_DIR, AA_BIN_NAME);
        shell.setExtraShellArgs(args);
        shell.setEnv(env);
        // 输出追加到日志文件，同时照旧回传给 app
        shell.setLogFile(AA_LOG_PATH);
        LaunchProfile profile = LaunchProfile.of(RootGuard.BIN_DIR, AA_BIN_NAME, args, env);
        profile.logFile = AA_LOG_PATH;
        RootGuard.rememberProfile(this, profile);

        shell.setPrivilege(PrivilegeConfig.su())
                .setListener(new TmpShellProcess.Listener() {
                    @Override
                    public void onStarted(long pid) {
                        appendLog("[aa] started pid=" + pid + " log=" + AA_LOG_PATH);
                        ShellApp.instance().getAppLog().message("aa", "[started] pid=" + pid);
                    }

                    @Override
                    public void onOutput(String line) {
//                        App.instance().getAppLog().message("ghost", line);
                        appendLog(line);
                        dispatchLog(line);
                    }

                    @Override
                    public void onExited(int code) {
                        appendLog("[aa] exited code=" + code);
                        ShellApp.instance().getAppLog().message("aa", "[exited] code=" + code);
                    }

                    @Override
                    public void onError(Exception error) {
                        appendLog("[aa] error " + error.getMessage());
                        ShellApp.instance().getAppLog().message("aa", "[error] " + error.getMessage());
                    }
                });

        appendLog("[aa] starting " + binPath);
        new Thread(() -> {
            try {
                // pkill -9 -f 比 pidof 覆盖更全（含带完整路径启动的旧实例）；
                // 用 [a] 括号技巧，避免 pkill 把执行这条命令的 sh/su 自己也匹配上。
                TmpShellProcess.ExecResult prep = TmpShellProcess.execOnce(
                        "mkdir -p /sdcard/Download\n"
                                + "rm -f " + AA_LOG_PATH + "\n"
                                + "pkill -9 -f \"[a]ndroid-unitywebrequest-capture\"\n"
                                + "echo AA_PREP_OK\n");
                String output = prep.output.trim();
                appendLog("[aa] prep code=" + prep.code + (output.isEmpty() ? "" : " " + output));
            } catch (IOException e) {
                appendLog("[aa] prep failed " + e.getMessage());
            }
            shell.startAsync();
        }, "aa-prep").start();
    }
}
