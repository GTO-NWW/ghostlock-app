package com.kmxs.reader.log;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.kmxs.reader.ShellApp;

/**
 * Created by pugq on 9/25/26.
 */

class GhostLogSinkUser {
    public static JSONArray apply(String log) {
        JSONArray array = JSON.parseArray(log);
        JSONArray retArray = new JSONArray();

        int size = array.size();
        for (int i = 0; i < size; i++) {
            JSONObject first = array.getJSONObject(i);
            JSONObject request = first.getJSONObject("request");
            JSONObject response = first.getJSONObject("response");
            String path = request.getString("path");
            String body = response.getString("body");
            JSONObject bodyNode = response.getJSONObject("body");
            long userId = bodyNode.getLongValue("userId");
            GhostLogSink.PID = userId;

//        String userJson = " {\"sessionToken\":null,\"user\":{\"IsRegThreeDay\":true,\"avatar\":\"https:\\/\\/wepoker-n.oss-accelerate.aliyuncs.com\\/img\\/250429\\/2116Q2278D.png\",\"account\":\"auspice162\",\"updateUserCountDown\":0,\"userId\":30227257,\"sex\":1,\"nickname\":\"随便起的别问了\",\"canUpdateUserInfo\":1,\"regTime\":1745926416000,\"roomCardNumber\":null},\"userAgent\":\"Mozilla\\/5.0 (Android 12; Mobile; rv:155.0) Gecko\\/155.0 Firefox\\/155.0\",\"deviceId\":\"bb385f07078a48d4bac47dec8403286d\"}";
            JSONObject user = new JSONObject();
            user.put("user", bodyNode);
//            BrideClient.instance().onReceivedSceneMessage(user);
            ShellApp.instance().getBridgeClient().onReceivedSceneMessage(user);


            JSONObject content = new JSONObject(true);
            content.put("url", path);
            content.put("userId", userId);

            content.put("user", body);
            content.put("data", body);

            JSONObject ret = new JSONObject(true);
            ret.put("type", "http");
            ret.put("content", content);
            retArray.add(ret);
        }
        return retArray;
    }

}
