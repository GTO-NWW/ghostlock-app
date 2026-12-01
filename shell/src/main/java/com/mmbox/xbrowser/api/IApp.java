package com.mmbox.xbrowser.api;

/**
 * Created by pugq on 11/29/26.
 */

public class IApp {

    private static IApp app;

    public static void init(IApp target) {
        app = target;
    }

    public static IApp instance() {
        return app;
    }
}
