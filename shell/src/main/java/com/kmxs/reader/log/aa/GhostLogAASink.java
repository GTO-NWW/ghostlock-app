package com.kmxs.reader.log.aa;

import com.alibaba.fastjson.JSONObject;

/**
 * Created by pugq on 9/25/26.
 */

public class GhostLogAASink {

    private final static String PREFIX_AA_HTTP = "[aa/http] ";
    private final static String PREFIX_AA_WS = "[aa/ws] ";
    private final static int PREFIX_HTTP_LENGTH = PREFIX_AA_HTTP.length();
    private final static int PREFIX_WS_LENGTH = PREFIX_AA_WS.length();

    public static long AA_PID = 0;

    public static JSONObject apply(String log) {
        if (log == null || log.isEmpty()) {
            return null;
        }
        if (log.startsWith(PREFIX_AA_HTTP)) {
            return GhostLogSinkAAHTTP.apply(log.substring(PREFIX_HTTP_LENGTH));
        }
        if (log.startsWith(PREFIX_AA_WS)) {
            return GhostLogSinkAAWS.apply(log.substring(PREFIX_WS_LENGTH));
        }
        return null;
    }
}
