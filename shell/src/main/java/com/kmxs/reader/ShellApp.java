package com.kmxs.reader;

import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.util.DisplayMetrics;

import com.kmxs.reader.bubble.BubbleNotifier;
import com.kmxs.reader.input.GhostInput;
import com.kmxs.reader.log.GhostLogDispatcher;
import com.kmxs.reader.log.GhostLogFile;
import com.kmxs.reader.sdk.Shiply;
import com.kmxs.reader.shell.ShellLauncher;
import com.kmxs.reader.shell.TmpShellProcess;
import com.mmbox.xbrowser.api.Bubbles;
import com.mmbox.xbrowser.api.IAuthRepository;
import com.mmbox.xbrowser.api.IBridgeClient;
import com.mmbox.xbrowser.api.Launchers;

import java.util.List;

/**
 * Created by pugq on 9/7/26.
 */

public class ShellApp {
    private static final ShellApp _instance = new ShellApp();
    private Application context;
    private IAuthRepository authRepository;
    private IBridgeClient bridgeClient;
    //    private ConsumerRepository consumerRepository;
    private GhostLogDispatcher appLog;

    public void setContext(Application context) {
        this.context = context;
    }

    public void onCreate() {
        /* 气泡实现由壳自己装：业务模块只依赖 com.mmbox.xbrowser.api.Bubbles，
         * 不需要（也不应该）认识 com.kmxs.reader.bubble.BubbleNotifier。 */
        Bubbles.install(BubbleNotifier::show);
        /* 会话启动（WPK / AA / 气泡授权）同理：实现在壳里，契约在 api 包，
         * 界面和 drta 都只碰 Launchers。 */
        Launchers.install(new ShellLauncher());
        String packageName = context.getPackageName();
        String processName = getProcessName(context);
        appLog = new GhostLogDispatcher();
        appLog.setFileLog(new GhostLogFile(context));
//        ScreenUtils.init(this);
        if (packageName.equals(processName)) {
            handleAPP();
        }
    }

    public void setAuthRepository(IAuthRepository authRepository) {
        this.authRepository = authRepository;
    }

    public void setBridgeClient(IBridgeClient bridgeClient) {
        this.bridgeClient = bridgeClient;
    }

    public String getProcessName(Context context) {
        int pid = android.os.Process.myPid(); // 获取当前进程 PID
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager != null) {
            List<ActivityManager.RunningAppProcessInfo> infos = manager.getRunningAppProcesses();
            if (infos != null) {
                for (ActivityManager.RunningAppProcessInfo info : infos) {
                    if (info.pid == pid) {
                        return info.processName; // 返回进程名
                    }
                }
            }
        }
        return null;
    }

    public static ShellApp instance() {
        return _instance;
    }

    public static Context context() {
        return _instance.context;
    }

    public GhostLogDispatcher getAppLog() {
        return appLog;
    }

    private void handleAPP() {
//        PilotApiBaseUrlStore.init(this);
//        PreferenceUtil.instance().setup(this);
//        TokenManager tokenManager = new TokenManager(this);
//        authRepository = new AuthRepository(tokenManager);
//        consumerRepository = new ConsumerRepository(tokenManager, getApplicationContext());

//        BallManager.instance().setup(this);
        TmpShellProcess.get().startInit();

        // 注入需要知道当前屏幕尺寸（H5 场景坐标是按这个换算的）
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
//        BrideClient.instance().setScreenSize(metrics.widthPixels, metrics.heightPixels);
        GhostInput.get().init(context);
        Shiply.Companion.setupAsync(context);
    }


//    public ConsumerRepository getConsumerRepository() {
//        return consumerRepository;
//    }


    public IAuthRepository getAuthRepository() {
        return authRepository;
    }


    public IBridgeClient getBridgeClient() {
        return bridgeClient;
    }

    public static float dpToPx(Context context, float dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }

    public static int dpToPxInt(Context context, float dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

}
