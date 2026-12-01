package com.kmxs.reader.log;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

/**
 * Created by pugq on 9/25/26.
 */

class GhostLogSinkHTTP {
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

            JSONObject content = new JSONObject(true);
            content.put("userId", GhostLogSink.PID);
            content.put("url", path);
            content.put("data", body);
            JSONObject ret = new JSONObject(true);
            ret.put("type", "http");
            ret.put("content", content);
            retArray.add(ret);
        }
        return retArray;

    }

}
