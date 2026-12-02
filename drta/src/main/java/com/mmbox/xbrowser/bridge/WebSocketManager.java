package com.mmbox.xbrowser.bridge;

/**
 * Created by pugq on 1/27/26.
 */

import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.kmxs.reader.bubble.BubbleNotifier;
import com.kmxs.reader.log.GhostLog;
import com.mmbox.xbrowser.App;
import com.mmbox.xbrowser.BuildConfig;
import com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore;

import java.util.ArrayList;
import java.util.Iterator;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

public class WebSocketManager extends HandlerThread {

    public static final int MSG_PRE_LOGIN = 0;
    public static final int MSG_CONNECT = 1;
    private static final int MSG_HEARTBEAT = 2;
    private static final int MSG_RECONNECT = 3;

    private static final int MSG_FIRST_FRAME = 4;

    public static final int MSG_BASE64 = 5;


    public static final int MSG_DISCONNECT = 6;

    public static final int MSG_PUSH = 7;

    public static final int MSG_JSON = 8;

    public static final int MSG_FRAME = 9;
    private static final int MSG_UPLOAD_USER_INFO = 10;


    private static final long HEARTBEAT_INTERVAL = 30_000;
    private static final long RECONNECT_INTERVAL = 5_000;
    private static final long PENDING_FRAME_TTL_MS = 10_000;

    private String url;
    private String uri;
    private String token;
    private String sessionId;

    private int uid;
    private JSONObject user;
    private final OkHttpClient client;
    private WebSocket webSocket;
    private Handler workerHandler; // 运行在 HandlerThread 上的 Handler
    private boolean isManualClose = false;
    private int mSocketState = WebSocketState.IDEL;
    /**
     * 未连接时缓存的帧（仅保留最近 {@link #PENDING_FRAME_TTL_MS}）
     */
    private final ArrayList<PendingFrame> pendingFrames = new ArrayList<>();

    private PreLoginHandler preLoginHandler;
    private ActionHandler actionHandler;
    private final Reporter reporter = new Reporter();
    private final GhostLog appLog;

    private static final class PendingFrame {
        final long timeMs;
        final String frame;

        PendingFrame(long timeMs, String frame) {
            this.timeMs = timeMs;
            this.frame = frame;
        }
    }

    public WebSocketManager() {
        super("WebSocketWorker");
        this.client = App.instance().getAuthRepository().getWebSocketClient();
        this.appLog = App.instance().getAppLog();
    }

    public void preLogin(int userId, String userJson) {
        isManualClose = false;
        WebSocketHandlerMessage message = new WebSocketHandlerMessage();
        message.putInt("uid", userId);
        message.putString("user", userJson);
        message.send(workerHandler, WebSocketManager.MSG_PRE_LOGIN);
    }


    public void onWPKMessage(String content) {
        if (webSocket == null) {
            return;
        }
        WebSocketHandlerMessage message = new WebSocketHandlerMessage();
        message.putString("content", content);
        message.send(workerHandler, WebSocketManager.MSG_BASE64);
    }

    public void onWPKLoginMessage(String user, String content) {
        reporter.reportUserLoginResponse(user, content);
    }

    public void onWPKMessageJson(String content, boolean up) {
        if (webSocket == null) {
            return;
        }
        WebSocketHandlerMessage message = new WebSocketHandlerMessage();
        message.putString("content", content);
        message.putBoolean("up", up);
        message.send(workerHandler, WebSocketManager.MSG_JSON);
    }

    public void onWPKMessageFrame(String protoType, String url, String content, String key, String e2e) {
        WebSocketHandlerMessage message = new WebSocketHandlerMessage();
        message.putString("content", content);
        if (!TextUtils.isEmpty(key)) {
            message.putString("key", key);
        }
        if (!TextUtils.isEmpty(e2e)) {
            message.putString("e2e", e2e);
        }
        if (!TextUtils.isEmpty(url)) {
            message.putString("url", url);
        }
        message.putString("protoType", protoType);
        message.send(workerHandler, WebSocketManager.MSG_FRAME);
    }

    public void onWPKMessageHallFrame(String protoType, String content, int serverId, int msgId) {
        WebSocketHandlerMessage message = new WebSocketHandlerMessage();
        message.putString("content", content);
        message.putInt("serverId", serverId);
        message.putInt("msgId", msgId);
        message.putString("protoType", protoType);
        message.send(workerHandler, WebSocketManager.MSG_FRAME);
    }

    public void disconnect() {
        workerHandler.removeCallbacksAndMessages(null);
        WebSocketHandlerMessage message = new WebSocketHandlerMessage();
        message.send(workerHandler, WebSocketManager.MSG_DISCONNECT);
    }


    @Override
    protected void onLooperPrepared() {
        workerHandler = new Handler(getLooper()) {
            @Override
            public void handleMessage(@NonNull Message msg) {
                int cmd = msg.what;
                switch (cmd) {
                    case MSG_PRE_LOGIN: {
                        if (mSocketState != WebSocketState.IDEL) {
                            return;
                        }
                        appLog.message("pilot", "准备链接");
//                        GeckoViewManager.instance().showMessage(App.instance().getString(com.mmbox.xbrowser.R.string.ai_preparing_connection), 5);
                        mSocketState = WebSocketState.AUTH;
                        Bundle bundle = msg.getData();
                        uid = bundle.getInt("uid");
                        if (uid > 0) {
                            user = JSON.parseObject(bundle.getString("user"));
                            preLoginHandler.preLogin(bundle);
                        } else {
                            appLog.message("pilot", "重启App");
//                            GeckoViewManager.instance().showMessage(App.instance().getString(com.mmbox.xbrowser.R.string.restart_after_login), 5);
                        }
                        break;
                    }
                    case MSG_DISCONNECT: {
                        Bundle bundle = msg.getData();
                        String message = bundle.getString("message");
                        if (TextUtils.isEmpty(message)) {
                            message = "断开";
                        }
                        appLog.message("pilot", message);
//                        GeckoViewManager.instance().showMessage(message, 5);
                        doDisConnect();
                        mSocketState = WebSocketState.IDEL;
                        break;
                    }
                    case MSG_CONNECT:
                        Bundle data = msg.getData();
                        appLog.message("pilot", "连接中");
//                        GeckoViewManager.instance().onConnected(data);
                        BubbleNotifier.show("app", "连接中");
                        doConnect(data);
                        break;
                    case MSG_UPLOAD_USER_INFO: {
                        appLog.message("pilot", "链接成功");
                        BubbleNotifier.show("app", "链接成功");
                        doUploadUserInfo();
                        break;
                    }
                    case MSG_HEARTBEAT:
                        doSendHeartbeat();
                        break;
                    case MSG_RECONNECT:
                        appLog.message("pilot", "重新链接");
                        BubbleNotifier.show("app", "重新链接");
//                        GeckoViewManager.instance().showMessage(App.instance().getString(com.mmbox.xbrowser.R.string.ai_connecting), 15);
                        Bundle bundle = new Bundle();
                        bundle.putString("url", url);
                        bundle.putString("uri", uri);
                        bundle.putString("token", token);
                        doConnect(bundle);
                        break;
                    case MSG_FIRST_FRAME: {
                        doFirstFrame();
                        mSocketState = WebSocketState.CONNECTED;
                        flushPendingFrames();
                        break;
                    }
                    case MSG_BASE64: {
                        doSendBase64(msg.getData());
                        break;
                    }
                    case MSG_JSON: {
                        doSendJson(msg.getData());
                        break;
                    }
                    case MSG_FRAME: {
                        doSendFrame(msg.getData());
                        break;
                    }
                    case MSG_PUSH: {
                        doServerPush(msg.getData());
                        break;
                    }
                    default: {
                        doOtherTips(msg.getData());
                        break;
                    }
                }
            }
        };
        // 自动触发连接
//        workerHandler.sendEmptyMessage(MSG_CONNECT);
        preLoginHandler = new PreLoginHandler(client, workerHandler);
        actionHandler = new ActionHandler();
    }


    private void doConnect(Bundle bundle) {
        if (bundle == null) {
            return;
        }
        if (isManualClose) return;
//        url = bundle.getString("url");
        uri = bundle.getString("uri");
        token = bundle.getString("token");

        String host = PilotApiBaseUrlStore.INSTANCE.getSavedPilotBaseUrl();
        if (TextUtils.isEmpty(host)) {
            host = BuildConfig.API;
            if (host.startsWith("https://")) {
                host = "wss://" + host.substring("https://".length());
            } else if (host.startsWith("http://")) {
                host = "ws://" + host.substring("http://".length());
            }
        }
        if (host.endsWith("/")) {
            host = host.substring(0, host.length() - 1);
        }

        url = host + uri.replace("/88888888", "");

        if (TextUtils.isEmpty(url)) {
            return;
        }
        if (TextUtils.isEmpty(token)) {
            return;
        }
        Request request = new Request.Builder().url(url).build();
        webSocket = client.newWebSocket(request, new MyListener());
    }

    private void doUploadUserInfo() {
        String userInfo = WebSocketFrameFactory.userInfo(user);
        sendFrame(userInfo);
    }

    private void doDisConnect() {
        if (webSocket == null) {
            return;
        }
        webSocket.close(1000, "exit");
        webSocket = null;
        this.isManualClose = true;
    }

    private void doFirstFrame() {
        sendFrame(WebSocketFrameFactory.auth(uid, token));
    }

    private void doSendBase64(Bundle bundle) {
        String base64 = bundle.getString("content");
        sendFrame(WebSocketFrameFactory.base64(base64));
    }

    private void doSendJson(Bundle bundle) {
        String json = bundle.getString("content");
        boolean up = bundle.getBoolean("up", false);
        sendFrame(WebSocketFrameFactory.h5MessageJson(json, up));
    }

    private void doSendFrame(Bundle bundle) {
        String frame = WebSocketFrameFactory.h5MessageFrame(bundle);
        if (mSocketState != WebSocketState.CONNECTED) {
            enqueuePendingFrame(frame);
            return;
        }
        sendFrame(frame);
    }

    private void enqueuePendingFrame(String frame) {
        if (TextUtils.isEmpty(frame)) {
            return;
        }
        long now = System.currentTimeMillis();
        pendingFrames.add(new PendingFrame(now, frame));
        prunePendingFrames(now);
    }

    private void prunePendingFrames(long now) {
        Iterator<PendingFrame> it = pendingFrames.iterator();
        while (it.hasNext()) {
            PendingFrame item = it.next();
            if (now - item.timeMs > PENDING_FRAME_TTL_MS) {
                it.remove();
            }
        }
    }

    private void flushPendingFrames() {
        prunePendingFrames(System.currentTimeMillis());
        if (pendingFrames.isEmpty()) {
            return;
        }
        ArrayList<PendingFrame> frames = new ArrayList<>(pendingFrames);
        pendingFrames.clear();
        for (PendingFrame item : frames) {
            sendFrame(item.frame);
        }
    }

    private void doOtherTips(Bundle bundle) {
        String json = bundle.getString("content");
        JSONObject resp = JSON.parseObject(json);
        String payloadJson = resp.getString("payload");
        JSONObject payload = JSON.parseObject(payloadJson);
        String tips = payload.getString("title") + ":" + payload.getString("content");
//        GeckoViewManager.instance().showMessage(tips, 10);
        appLog.message("pilot", tips);
    }

    private void doServerPush(Bundle bundle) {
        String json = bundle.getString("content");
        try {
            JSONObject resp = JSON.parseObject(json);
            actionHandler.onReceiveAction(resp);
        } catch (Exception e) {
        }
    }

    private void sendFrame(String frame) {
        if (webSocket == null || TextUtils.isEmpty(frame)) {
            return;
        }
        Log.e("myTag", "sendFrame: " + frame);
        webSocket.send(frame);
    }


    private void doSendHeartbeat() {
        if (webSocket != null) {
            boolean success = webSocket.send(WebSocketFrameFactory.heartbeat(sessionId));
            if (success) {
                // 成功后安排下一次心跳
                workerHandler.sendEmptyMessageDelayed(MSG_HEARTBEAT, HEARTBEAT_INTERVAL);
            }
        }
    }

    private class MyListener extends WebSocketListener {
        @Override
        public void onOpen(WebSocket webSocket, Response response) {
//            // 连接开启，开始在后台线程循环心跳
//            workerHandler.sendEmptyMessage(MSG_HEARTBEAT);
            workerHandler.sendEmptyMessage(MSG_FIRST_FRAME);
        }

        @Override
        public void onMessage(WebSocket webSocket, String text) {
            JSONObject resp = JSONObject.parseObject(text);
            String type = resp.getString("type");
            if ("heartbeat_response".equals(type)) {
                return;
            }

            // 连接AI服务
            if ("auth_response".equals(type)) {
                Boolean success = resp.getBoolean("success");
                sessionId = resp.getString("session_id");
                String rspMessage = resp.getString("message");
//                GeckoViewManager.instance().showMessage(rspMessage, 5);
                if (success != null && success) {
                    workerHandler.sendEmptyMessage(MSG_UPLOAD_USER_INFO);
                    workerHandler.sendEmptyMessageDelayed(MSG_HEARTBEAT, 2000L);
                }
            }
            // AI提示等
            else if ("ServerPushRequest".equals(type)) {
                WebSocketHandlerMessage push = new WebSocketHandlerMessage();
                push.putString("content", text);
                Log.e("myTag", "ServerPushRequest: " + text);
                push.sendDelay(workerHandler, MSG_PUSH, 100L);
            }
        }

        @Override
        public void onFailure(WebSocket webSocket, Throwable t, Response response) {
            if (!isManualClose) {
                workerHandler.sendEmptyMessageDelayed(MSG_RECONNECT, RECONNECT_INTERVAL);
            }
        }

        @Override
        public void onClosed(WebSocket webSocket, int code, String reason) {
            workerHandler.removeMessages(MSG_HEARTBEAT);
        }
    }

}
