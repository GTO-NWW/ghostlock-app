package com.mmbox.xbrowser;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;

import androidx.appcompat.app.AppCompatDelegate;

import com.kmxs.reader.api.ShellInit;
import com.kmxs.reader.log.GhostLogDispatcher;
import com.kmxs.reader.log.GhostLogFile;
import com.mixpanel.android.mpmetrics.MixpanelAPI;
import com.mmbox.xbrowser.api.DevicePermissions;
import com.mmbox.xbrowser.bridge.BrideClient;
import com.mmbox.xbrowser.sensor.SensorCollectionManager;
import com.mmbox.xbrowser.user.data.local.AppLanguageStore;
import com.mmbox.xbrowser.user.data.local.TokenManager;
import com.mmbox.xbrowser.user.data.repository.AuthRepository;
import com.mmbox.xbrowser.user.data.repository.ConsumerRepository;
import com.mmbox.xbrowser.user.permission.DevicePermissionGate;
import com.mmbox.xbrowser.util.DeviceUtil;
import com.tencent.bugly.crashreport.CrashReport;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Created by pugq on 1/26/26.
 *
 * <p>业务（:drta）模块的启动入口与运行期单例。
 *
 * <p>它<b>不是</b> Application：合并后的 APK 只有一个 Application（:app 的
 * {@code com.yhpl.app.GhostLockApp}），宿主在 {@code onCreate} 里先装 :ghostlock 的运行时，
 * 再调用 {@link #initialize(Application)} 装本类。所以本类不引用
 * {@code com.ghostlock.app.*}，:drta 与 :ghostlock 互不知道对方的启动类。
 *
 * <p>需要 Context 的地方一律用 {@link #application()}；进程内其它组件通过
 * {@link #instance()} 取仓库。
 */
public final class App {
    public static final String MIXPANEL_TOKEN = "fdaf832087e8b7fac121267f0ff0991e";
    public static final String MIXPANEL_SERVER_URL = "https://api-eu.mixpanel.com";

    private static final App INSTANCE = new App();

    private Application application;
    private AuthRepository authRepository;
    private ConsumerRepository consumerRepository;
    private int startedActivityCount = 0;
    private final Map<Activity, Long> pageStartTimes = new HashMap<>();

    private GhostLogDispatcher appLog;


    private App() {
    }

    /**
     * Installed by the host Application ({@code GhostLockApp#onCreate}) before any activity
     * exists. The business initialisation stays gated on being the main process, exactly as
     * it was when this class was the Application.
     */
    public static void initialize(Application application) {
        INSTANCE.application = application;
        INSTANCE.startup();
    }

    public static App instance() {
        return INSTANCE;
    }

    /** The host Application; the Context behind every business call that needs one. */
    public Application application() {
        return application;
    }

    private void startup() {
        ShellInit.setContext(application);
        /* 「设备与权限」三项必需条件的实现在这里装：:shell 的启动入口（Launchers）启动前
         * 要过一遍门禁，它只认 api 包的 DevicePermissions，不认本模块的页面与检测类。 */
        DevicePermissions.install(DevicePermissionGate.INSTANCE);
        AppLanguageStore.applySavedLanguage(application);
        String processName = getProcessName(application);
        appLog = new GhostLogDispatcher();
        appLog.setFileLog(new GhostLogFile(application));
        DeviceUtil.INSTANCE.init(application);
        if (application.getPackageName().equals(processName)) {
            handleAPP();
            ShellInit.onAppCreate();
        }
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

    private void handleAPP() {
        CrashReport.initCrashReport(application);
        MixpanelAPI mixpanel = mixpanel(application);
        Map<String, Object> superProperties = new HashMap<>();
        superProperties.put("platform", "android");
        mixpanel.registerSuperProperties(new JSONObject(superProperties));
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);

        PreferenceUtil.instance().setup(application);
        com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore.init(application);
        com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore.validateSavedPilotBaseUrlAsync();
//        GeckoViewManager.instance().setup(this);
        BaiduLocationManager.instance().setup(application);

        TokenManager tokenManager = new TokenManager(application);
        authRepository = new AuthRepository(tokenManager);
        consumerRepository = new ConsumerRepository(tokenManager, application);
        consumerRepository.startBannerAutoRefresh(application);
        SensorCollectionManager.INSTANCE.initialize(application);

        ShellInit.setAuthRepository(authRepository);



//        int statusBarHeight = DeviceUtil.INSTANCE.getStatusBarHeight(application);
//        kotlin.Pair<Integer,Integer> screenPair = DeviceUtil.INSTANCE.getScreenSize(application);
//        int screenWidth = screenPair.getFirst();
//        int screenHeight = screenPair.getSecond();
//        AppServer.instance().start();

        BrideClient.instance().setup();
//        BrideClient.instance().setScreenSize(screenWidth, screenHeight - statusBarHeight);
        BrideClient.instance().setScreenSize(DeviceUtil.INSTANCE.getWidth(), DeviceUtil.INSTANCE.getHeight());

        ShellInit.setBridgeClient(BrideClient.instance());

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            close();
        }));
        RouterUtil.Companion.setContext(application);

        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            }

            @Override
            public void onActivityStarted(Activity activity) {
                recordPageStarted(activity);
                startedActivityCount++;
                if (startedActivityCount == 1) {
                    SensorCollectionManager.INSTANCE.onAppForeground();
                }
            }

            @Override
            public void onActivityResumed(Activity activity) {
            }

            @Override
            public void onActivityPaused(Activity activity) {
            }

            @Override
            public void onActivityStopped(Activity activity) {
                recordPageStopped(activity);
                startedActivityCount--;
                if (startedActivityCount <= 0) {
                    startedActivityCount = 0;
                    SensorCollectionManager.INSTANCE.onAppBackground();
                }
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });
    }

    private void recordPageStarted(Activity activity) {
        pageStartTimes.put(activity, SystemClock.elapsedRealtime());
    }

    private void recordPageStopped(Activity activity) {
        Long startedAt = pageStartTimes.remove(activity);
        if (startedAt == null) return;
        double durationSeconds = (SystemClock.elapsedRealtime() - startedAt) / 1000.0;
        Map<String, Object> properties = new HashMap<>();
        properties.put("page_name", pageName(activity));
        properties.put("duration_seconds", durationSeconds);
        properties.put("platform", "android");
        mixpanel(application).track("page_viewed", new JSONObject(properties));
    }

    private String pageName(Activity activity) {
        String simpleName = activity.getClass().getSimpleName();
        if (simpleName.endsWith("Activity")) {
            simpleName = simpleName.substring(0, simpleName.length() - "Activity".length());
        }
        return toSnakeCase(simpleName);
    }

    private String toSnakeCase(String value) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isUpperCase(c) && i > 0) {
                builder.append('_');
            }
            builder.append(Character.toLowerCase(c));
        }
        return builder.toString();
    }

    public ConsumerRepository getConsumerRepository() {
        return consumerRepository;
    }

    public AuthRepository getAuthRepository() {
        return authRepository;
    }

    private static void close() {
//        AppServer.instance().stop();
    }

    public GhostLogDispatcher getAppLog() {
        return appLog;
    }


    public static MixpanelAPI mixpanel(Context context) {
        MixpanelAPI mixpanel = MixpanelAPI.getInstance(context, MIXPANEL_TOKEN, false);
        mixpanel.setServerURL(MIXPANEL_SERVER_URL);
        return mixpanel;
    }
}
