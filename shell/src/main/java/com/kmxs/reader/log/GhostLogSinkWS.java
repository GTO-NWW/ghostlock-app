package com.kmxs.reader.log;

import android.util.Log;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

/**
 * Created by pugq on 9/25/26.
 */

class GhostLogSinkWS {
    public static JSONArray apply(String log) {
        JSONArray array = null;
        try {
            array = JSON.parseArray(log);
        } catch (Exception e) {
            e.printStackTrace();
        }
        int size = array.size();
        JSONArray retArray = new JSONArray();
        for (int i = 0; i < size; i++) {
            JSONObject child = array.getJSONObject(i);
            String payload = child.getString("payload");
            String base64 = GhostLogParser.hexToBase64(payload);

            String msgType = child.getString("msg_type");
            String e2e = child.getString("e2e_key");


            JSONObject ret = new JSONObject(true);
            ret.put("type", "deliver");//frame  deliver
            ret.put("e2e", e2e);
            ret.put("content", base64);
            retArray.add(ret);
        }
        return retArray;

    }


}
