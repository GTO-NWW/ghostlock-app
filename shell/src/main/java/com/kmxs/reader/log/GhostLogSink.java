package com.kmxs.reader.log;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.kmxs.reader.log.aa.GhostLogAASink;

/**
 * Created by pugq on 9/25/26.
 */

public class GhostLogSink {
    private final static String PREFIX_HTTP = "[forward/db] LOCAL payload ";
    private final static int PREFIX_HTTP_LENGTH = PREFIX_HTTP.length();

    private final static String PREFIX_WS = "[forward/ws] LOCAL payload ";
    private final static int PREFIX_WS_LENGTH = PREFIX_WS.length();

    private final static String PREFIX_USER = "[forward/phone_login] LOCAL payload ";
    private final static int PREFIX_USER_LENGTH = PREFIX_USER.length();

    private final static String PREFIX_AA = "[aa/";
    public static long PID = 0;

    public static JSONArray apply(String log) {
        if (log == null || log.isEmpty()) {
            return null;
        }
        if (log.startsWith(PREFIX_WS)) {
            return GhostLogSinkWS.apply(log.substring(PREFIX_WS_LENGTH));
        }
        if (log.startsWith(PREFIX_HTTP)) {
            return GhostLogSinkHTTP.apply(log.substring(PREFIX_HTTP_LENGTH));
        }
        if (log.startsWith(PREFIX_USER)) {
            return GhostLogSinkUser.apply(log.substring(PREFIX_USER_LENGTH));
        }
        if (log.startsWith(PREFIX_AA)) {
            JSONObject single = GhostLogAASink.apply(log);
            if (single == null) {
                return null;
            }
            JSONArray array = new JSONArray();
            array.add(single);
            return array;
        }
        return null;
    }
}
