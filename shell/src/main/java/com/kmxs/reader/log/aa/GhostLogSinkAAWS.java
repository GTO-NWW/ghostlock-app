package com.kmxs.reader.log.aa;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

/**
 * Created by pugq on 9/25/26.
 */

class GhostLogSinkAAWS {
    public static JSONObject apply(String log) {
        JSONObject child = JSON.parseObject(log);
        String base64 = child.getString("payload");

        JSONObject ret = new JSONObject(true);
        ret.put("type", "frame");//frame  deliver
        ret.put("content", base64);
        return ret;

    }

}
