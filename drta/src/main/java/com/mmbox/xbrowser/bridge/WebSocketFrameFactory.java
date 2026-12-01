package com.mmbox.xbrowser.bridge;

import android.os.Bundle;
import android.text.TextUtils;

import com.alibaba.fastjson.JSONObject;

import java.util.UUID;

/**
 * Created by pugq on 1/28/26.
 */

public class WebSocketFrameFactory {

    private static String sPlatform = "we_poker";

    public static void resetPlatform(String platform) {
        sPlatform = platform;
    }

    public static String getPlatform() {
        return sPlatform;
    }


    public static String heartbeat(String sessionId) {
        JSONObject payload = new JSONObject(true);
        payload.put("type", "heartbeat");
        payload.put("timestamp", System.currentTimeMillis() / 1000);
        payload.put("session_id", sessionId);
        return payload.toJSONString();
    }

    public static String auth(int uid, String token) {
        JSONObject frame = new JSONObject(true);
        frame.put("type", "auth");
        frame.put("client_id", String.valueOf(uid));
        frame.put("token", token);
        frame.put("device_info", "h5");
        return frame.toJSONString();
    }

    public static String base64(String content) {
        JSONObject frame = new JSONObject(true);
        JSONObject data = new JSONObject(true);
        data.put("type", "base64");
        data.put("content", content);

        frame.put("type", "wsResp");
        frame.put("message_id", UUID.randomUUID().toString());
        frame.put("data", data);
        frame.put("platform", sPlatform);

        return frame.toJSONString();
    }

    public static String h5MessageJson(String content, boolean up) {
        JSONObject frame = new JSONObject(true);
        JSONObject data = new JSONObject(true);
        data.put("type", "json");
        data.put("up", up);
        data.put("content", content);

        frame.put("type", "wsResp");
        frame.put("message_id", UUID.randomUUID().toString());
        frame.put("data", data);
        frame.put("platform", sPlatform);

        return frame.toJSONString();
    }

    public static String h5MessageFrame(Bundle bundle) {
        String content = bundle.getString("content");
        String key = bundle.getString("key");
        String url = bundle.getString("url");
        String e2e = bundle.getString("e2e");
        String protoType = bundle.getString("protoType", "frame");


        JSONObject frame = new JSONObject(true);
        JSONObject data = new JSONObject(true);
        data.put("type", protoType);
        if (!TextUtils.isEmpty(e2e)) {
            data.put("e2e", e2e);
        }
        if (!TextUtils.isEmpty(url)) {
            data.put("url", url);
        }

        if ("hall".equals(protoType)) {
            data.put("serverId", bundle.getInt("serverId", 0));
            data.put("msgId", bundle.getInt("msgId", 0));
        } else {
            data.put("key", key);
        }
        data.put("content", content);

        frame.put("type", "wsResp");
        frame.put("message_id", UUID.randomUUID().toString());
        frame.put("data", data);
        frame.put("platform", sPlatform);

        return frame.toJSONString();
    }

    public static String userInfo(JSONObject node) {
        if (node == null) {
            return "";
        }
        JSONObject data = new JSONObject(true);
        data.put("userId", node.getIntValue("userId"));
        data.put("displayId", node.getString("nickname"));
        data.put("avatar", node.getString("avatar"));
        data.put("regTime", node.getLongValue("regTime"));
        if (node.containsKey("uid")){
            data.put("uid", node.getIntValue("uid"));
        }


        JSONObject frame = new JSONObject(true);
        frame.put("type", "pushUserInfo");
        frame.put("message_id", UUID.randomUUID().toString());
        frame.put("data", data);
        frame.put("platform", sPlatform);

        return frame.toJSONString();


    }
}
