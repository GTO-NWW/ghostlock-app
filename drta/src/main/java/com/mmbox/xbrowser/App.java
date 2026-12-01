package com.mmbox.xbrowser;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;

import androidx.appcompat.app.AppCompatDelegate;

import com.ghostlock.app.GhostlockApplication;
import com.kmxs.reader.api.ShellInit;
import com.mixpanel.android.mpmetrics.MixpanelAPI;
import com.mmbox.xbrowser.bridge.BrideClient;
import com.mmbox.xbrowser.sensor.SensorCollectionManager;
import com.mmbox.xbrowser.user.data.local.AppLanguageStore;
import com.mmbox.xbrowser.user.data.local.TokenManager;
import com.mmbox.xbrowser.user.data.repository.AuthRepository;
import com.mmbox.xbrowser.user.data.repository.ConsumerRepository;
import com.mmbox.xbrowser.util.DeviceUtil;
import com.tencent.bugly.crashreport.CrashReport;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Created by pugq on 1/26/26.
 *
 * <p>合并进宿主 APK 后它就是唯一的 Application：继承 {@link GhostlockApplication}，
 * 因为 GhostLock 的 MainActivity 会 {@code application as GhostlockApplication} 取仓库；
 * Shell/base 初始化走 {@link ShellInit}。
 */
public class App extends GhostlockApplication {
    public static final String MIXPANEL_TOKEN = "fdaf832087e8b7fac121267f0ff0991e";
    public static final String MIXPANEL_SERVER_URL = "https://api-eu.mixpanel.com";
    private static App _context;

    private AuthRepository authRepository;
    private ConsumerRepository consumerRepository;
    private int startedActivityCount = 0;
    private final Map<Activity, Long> pageStartTimes = new HashMap<>();

    @Override
    public void onCreate() {
        super.onCreate();
        ShellInit.setContext(this);
        AppLanguageStore.applySavedLanguage(this);
        this._context = this;
        String processName = getProcessName(this);
        if (getPackageName().equals(processName)) {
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
        CrashReport.initCrashReport(this);
        MixpanelAPI mixpanel = mixpanel(this);
        Map<String, Object> superProperties = new HashMap<>();
        superProperties.put("platform", "android");
        mixpanel.registerSuperProperties(new JSONObject(superProperties));
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);

        PreferenceUtil.instance().setup(this);
        com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore.init(this);
        com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore.validateSavedPilotBaseUrlAsync();
//        GeckoViewManager.instance().setup(this);
        BaiduLocationManager.instance().setup(this);

        TokenManager tokenManager = new TokenManager(this);
        authRepository = new AuthRepository(tokenManager);
        consumerRepository = new ConsumerRepository(tokenManager, getApplicationContext());
        consumerRepository.startBannerAutoRefresh(this);
        SensorCollectionManager.INSTANCE.initialize(this);

        ShellInit.setAuthRepository(authRepository);

        int statusBarHeight = DeviceUtil.INSTANCE.getStatusBarHeight(this);
        kotlin.Pair<Integer,Integer> screenPair = DeviceUtil.INSTANCE.getScreenSize(this);
        int screenWidth = screenPair.getFirst();
        int screenHeight = screenPair.getSecond();
//        AppServer.instance().start();

        BrideClient.instance().setup();
        BrideClient.instance().setScreenSize(screenWidth, screenHeight - statusBarHeight);

        ShellInit.setBridgeClient(BrideClient.instance());

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            close();
        }));
        RouterUtil.Companion.setContext(this);

        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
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
        mixpanel(this).track("page_viewed", new JSONObject(properties));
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

    public static App instance() {
        return _context;
    }

    public static MixpanelAPI mixpanel(Context context) {
        MixpanelAPI mixpanel = MixpanelAPI.getInstance(context, MIXPANEL_TOKEN, false);
        mixpanel.setServerURL(MIXPANEL_SERVER_URL);
        return mixpanel;
    }
}
