package com.mmbox.xbrowser.api;


import com.alibaba.fastjson.JSONObject;

/**
 * Created by pugq on 11/29/26.
 */

public interface IBridgeClient {
    void onReceiveH5Message(Object payload);

    void onReceivedSceneMessage(JSONObject userInfo);

    void resetPlatform(String platform);

    void startInit();
}

