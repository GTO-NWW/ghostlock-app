package com.kmxs.reader.api;

import android.app.Application;

import com.kmxs.reader.ShellApp;
import com.mmbox.xbrowser.api.IAuthRepository;
import com.mmbox.xbrowser.api.IBridgeClient;

/**
 * Created by pugq on 11/29/26.
 */

public class ShellInit {

    public static void setContext(Application application) {
        ShellApp.instance().setContext(application);
    }

    public static void onAppCreate() {
        ShellApp.instance().onCreate();
    }

    public static void setAuthRepository(IAuthRepository authRepository) {
        ShellApp.instance().setAuthRepository(authRepository);
    }

    public static void setBridgeClient(IBridgeClient bridgeClient) {
        ShellApp.instance().setBridgeClient(bridgeClient);
    }
}
