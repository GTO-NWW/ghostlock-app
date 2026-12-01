package com.mmbox.xbrowser;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.text.TextUtils;

/**
 * Created by pugq on 2/2/26.
 */

public class PreferenceUtil {

    private final static String PREFS_NAME = "ui_prefs";
    private final static String KEY_SHOW_POINT = "show_click_coordinates";
    private final static String KEY_DEVICE_ID = "device_id";
    private static PreferenceUtil _instance;
    private SharedPreferences sp;
    private boolean showPoint;

    private String androidId;

    public static PreferenceUtil instance() {
        if (_instance == null) {
            synchronized (PreferenceUtil.class) {
                if (_instance == null) {
                    _instance = new PreferenceUtil();
                }
            }
        }
        return _instance;
    }

    public void setup(Context context) {
        sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        showPoint = sp.getBoolean(KEY_SHOW_POINT, false);

        androidId = sp.getString(KEY_DEVICE_ID, "");
        if (TextUtils.isEmpty(androidId)) {
            androidId = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
            sp.edit().putString(KEY_DEVICE_ID, androidId).apply();
        }
    }

    public boolean showPoint() {
        return showPoint;
    }

    public String getAndroidId() {
        return androidId;
    }

    public void toggleShowPoint(boolean show) {
        this.showPoint = show;
//        GeckoViewManager.instance().toggleShowPoint(show);
        sp.edit().putBoolean(KEY_SHOW_POINT, show).apply();
    }
}
