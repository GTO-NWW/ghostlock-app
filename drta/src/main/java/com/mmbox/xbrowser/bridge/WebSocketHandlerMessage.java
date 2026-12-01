package com.mmbox.xbrowser.bridge;

import android.os.Bundle;
import android.os.Handler;
import android.os.Message;

/**
 * Created by pugq on 1/28/26.
 */

public class WebSocketHandlerMessage {
    private final Bundle bundle = new Bundle();

    public WebSocketHandlerMessage putInt(String key, int content) {
        bundle.putInt(key, content);
        return this;
    }

    public WebSocketHandlerMessage putBoolean(String key, boolean content) {
        bundle.putBoolean(key, content);
        return this;
    }

    public WebSocketHandlerMessage putString(String key, String content) {
        bundle.putString(key, content);
        return this;
    }

    public void send(Handler handler, int what) {
        Message message = handler.obtainMessage(what);
        message.setData(bundle);
        message.sendToTarget();
    }
    public void sendDelay(Handler handler, int what, long delay) {
        Message message = handler.obtainMessage(what);
        message.setData(bundle);
        handler.sendMessageDelayed(message, delay);
    }

}
