package com.kmxs.reader.log.aa;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.kmxs.reader.ShellApp;

/**
 * Created by pugq on 9/25/26.
 */

class GhostLogSinkAAHTTP {
    public static JSONObject apply(String log) {
        JSONObject first = JSON.parseObject(log);
        String url = first.getString("url");
        String body = first.getString("down");
        String up = first.getString("up");

        if (url != null && url.contains("api/user/self_info")) {
            return handleUser(url, body);
        }
        JSONObject content = new JSONObject(true);
        content.put("userId",  GhostLogAASink.AA_PID);
        content.put("url", url);
        content.put("data", body);
        JSONObject ret = new JSONObject(true);
        ret.put("type", "http");
        ret.put("content", content);

        return ret;

    }

    private static JSONObject handleUser(String url, String body) {
        JSONObject bodyNode = JSON.parseObject(body);
        JSONObject dataNode = bodyNode.getJSONObject("data");
        String userInfo = dataNode.toString();
        long userId = dataNode.getLongValue("userId");
        GhostLogAASink.AA_PID = userId;


//        data.put("userId", node.getIntValue("userId"));
//        data.put("displayId", node.getString("nickname"));
//        data.put("avatar", node.getString("avatar"));
//        data.put("regTime", node.getLongValue("regTime"));
        dataNode.put("nickname",dataNode.getString("nickName"));
        dataNode.put("avatar",dataNode.getString("head"));


//        String userJson = " {\"sessionToken\":null,\"user\":{\"IsRegThreeDay\":true,\"avatar\":\"https:\\/\\/wepoker-n.oss-accelerate.aliyuncs.com\\/img\\/250429\\/2116Q2278D.png\",\"account\":\"auspice162\",\"updateUserCountDown\":0,\"userId\":30227257,\"sex\":1,\"nickname\":\"随便起的别问了\",\"canUpdateUserInfo\":1,\"regTime\":1745926416000,\"roomCardNumber\":null},\"userAgent\":\"Mozilla\\/5.0 (Android 12; Mobile; rv:155.0) Gecko\\/155.0 Firefox\\/155.0\",\"deviceId\":\"bb385f07078a48d4bac47dec8403286d\"}";
        JSONObject user = new JSONObject();
        user.put("user", dataNode);
        ShellApp.instance().getBridgeClient().onReceivedSceneMessage(user);
//        BrideClient.instance().onReceivedSceneMessage(user);


        JSONObject content = new JSONObject(true);
        content.put("url", url);
        content.put("userId", userId);

        content.put("user", userInfo);
        content.put("data", userInfo);

        JSONObject ret = new JSONObject(true);
        ret.put("type", "http");
        ret.put("content", content);
        return ret;
    }

}
