package com.mmbox.xbrowser.bridge;

import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.mmbox.xbrowser.BuildConfig;
import com.mmbox.xbrowser.PreferenceUtil;
import com.mmbox.xbrowser.poker.PokerPlatform;
import com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore;
import com.mmbox.xbrowser.util.VirtualMachineUtils;

import java.io.IOException;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Created by pugq on 1/27/26.
 */

public class PreLoginHandler {
    private OkHttpClient client;
    private Handler handler;

    public PreLoginHandler(OkHttpClient client, Handler handler) {
        this.client = client;
        this.handler = handler;
    }

    public void preLogin(Bundle bundle) {
        int uid = bundle.getInt("uid");

//        String url = BuildConfig.API_WS + "/api/consumer/togglePilot/start/" + uid;
//        String host = PilotApiBaseUrlStore.INSTANCE.normalizedRetrofitBaseUrl();
        String host = PilotApiBaseUrlStore.INSTANCE.normalizedApiBaseUrl();
        if (host.endsWith("/")) {
            host = host.substring(0, host.length() - 1);
        }
        String url = host + "/88888888/api/consumer/togglePilot/start";
        JSONObject postBody = new JSONObject(true);
        postBody.put("playerId", uid);
        postBody.put("device_id", PreferenceUtil.instance().getAndroidId());
        postBody.put("brand", Build.BRAND);
        postBody.put("model", Build.MODEL);
        postBody.put("appVersion", BuildConfig.VERSION_CODE);
        postBody.put("virtual", VirtualMachineUtils.INSTANCE.isVirtualMachine() ? "y" : "n");
        //兼容历史遗留问题
        String platform = WebSocketFrameFactory.getPlatform();
        if (PokerPlatform.WE.equals(platform)) {
            platform = "we_poker_js";
        }
        postBody.put("platform", platform);

        String postBodyString = postBody.toJSONString();

        RequestBody body = RequestBody.create(postBodyString, MediaType.get("application/json; charset=utf-8"));
        Request request = new Request.Builder().url(url).method("POST", body).build();
        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                preLoginFail(null);
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                String resp = getResponse(response);
                preLoinResponse(resp);
            }

            private String getResponse(Response response) {
                if (response == null) {
                    return "";
                }
                ResponseBody body = response.body();
                if (body == null) {
                    return "";
                }
                try {
                    return body.string();
                } catch (IOException e) {
                    return "";
                }

            }
        });
    }

    private void preLoginFail(String hint) {
        WebSocketHandlerMessage message = new WebSocketHandlerMessage();
        message.putString("message", hint);
        message.send(handler, WebSocketManager.MSG_DISCONNECT);
    }

    private void preLoinResponse(String resp) {
//        Log.e("myTag", "preLoinResponse: "+ resp);
        JSONObject respNode = null;
        try {
            respNode = JSON.parseObject(resp);
        } catch (Exception e) {
        }
        if (respNode == null) {
            preLoginFail("");
            return;
        }
        String nodeMessage = respNode.getString("message");
        JSONObject data = respNode.getJSONObject("data");
        if (data == null) {
            preLoginFail(nodeMessage);
            return;
        }
//        String url = data.getString("websocket_endpoint");
        String uri = data.getString("websocket_uri");
        String token = data.getString("token");
        boolean clicker = data.getBooleanValue("showClicker");
        if (TextUtils.isEmpty(uri)) {
            preLoginFail(nodeMessage);
            return;
        }

        WebSocketHandlerMessage message = new WebSocketHandlerMessage();
//        message.putString("url", url);
        message.putString("uri", uri);
        message.putString("token", token);
        message.putBoolean("clicker", clicker);
        message.send(handler, WebSocketManager.MSG_CONNECT);
    }
}
