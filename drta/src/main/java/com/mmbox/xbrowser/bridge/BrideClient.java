package com.mmbox.xbrowser.bridge;

import android.util.Log;
import android.widget.Toast;

import com.alibaba.fastjson.JSONObject;
import com.mmbox.xbrowser.App;
import com.mmbox.xbrowser.GeckoClickEvent;
import com.mmbox.xbrowser.GeckoScrollEvent;
import com.mmbox.xbrowser.GeckoViewManager;
import com.mmbox.xbrowser.api.IBridgeClient;
import com.mmbox.xbrowser.util.RandomUtil;


/**
 * Created by pugq on 1/27/26.
 */

public class BrideClient implements IBridgeClient {

    private static BrideClient _instance;
    private final WebSocketManager webSocketManager;

    private int screenWidth = 0;
    private int screenHeight = 0;

    private BrideClient() {
        webSocketManager = new WebSocketManager();
    }

    public static BrideClient instance() {
        if (_instance == null) {
            synchronized (BrideClient.class) {
                if (_instance == null) {
                    _instance = new BrideClient();
                }
            }
        }
        return _instance;
    }

    public void setup() {
        webSocketManager.start();
    }

    public void setScreenSize(int width, int height) {
        this.screenWidth = width;
        this.screenHeight = height;
    }

    @Override
    public void onReceivedSceneMessage(JSONObject userInfo) {
        Log.e("myTag", "onReceivedSceneMessage: " + userInfo);
        Toast.makeText(App.instance().application(), "Scene", Toast.LENGTH_SHORT).show();
        try {
            JSONObject user = userInfo.getJSONObject("user");
            int userId = user.getIntValue("userId");
            webSocketManager.preLogin(userId, user.toString());
        } catch (Exception e) {
            e.getMessage();
        }
    }

    @Override
    public void resetPlatform(String platform) {
        WebSocketFrameFactory.resetPlatform(platform);
    }

    @Override
    public void startInit() {
//        setup();
    }


    public void disConnect() {
        webSocketManager.disconnect();
    }

    public void onReceivedBase64(String content) {
        webSocketManager.onWPKMessage(content);
    }

    public void onReceivedJson(String content, boolean up) {
        webSocketManager.onWPKMessageJson(content, up);
    }

    public void onReceivedFrame(String protoType, String url, String content, String key, String e2e) {
        webSocketManager.onWPKMessageFrame(protoType, url, content, key, e2e);
    }

    public void onReceivedHallFrame(String protoType, int serverId, int msgId, String content) {
        webSocketManager.onWPKMessageHallFrame(protoType, content, serverId, msgId);
    }

    public void onReceivedLoginResponse(String user, String resp) {
        webSocketManager.onWPKLoginMessage(user, resp);
    }

//    private org.json.JSONObject applyUserInfo(org.json.JSONObject user) {
//        JSONObject ret = null;
//        String platform = WebSocketFrameFactory.getPlatform();
//        try {
//            switch (platform) {
//                case PokerPlatform.STAR -> {
//                    ret = new JSONObject();
//                    ret.put("userId", ret.getIntValue("SID"));
//                    ret.put("nick", ret.getString("nickname"));
//                    break;
//                }
//                default -> {
//                    ret = user;
//                    break;
//                }
//            }
//        } catch (JSONException e) {
//            throw new RuntimeException(e);
//        }
//        return ret;
//    }

    public void onReceiveH5Message(Object payload) {
//        Log.e("myTag", "onReceiveH5Message: " + payload);
        if (payload instanceof JSONObject) {
            JSONObject jsonObject = (JSONObject) payload;
            String type = jsonObject.getString("type");
            JSONObject user = jsonObject.getJSONObject("userInfo");
            if (user != null) {
                Log.e("myTag", "user: " + user.toString());
                onReceivedSceneMessage(user);
                return;
            }
            if ("base64".equals(type)) {
                onReceivedBase64(jsonObject.getString("content"));
                return;
            }
            if ("json".equals(type)) {
                onReceivedJson(jsonObject.getString("content"), jsonObject.getBooleanValue("up"));
                return;
            }
            if ("http".equals(type)) {
                JSONObject content = jsonObject.getJSONObject("content");
                if (content == null) {
                    return;
                }
                String url = content.getString("url");
                long userId = content.getLongValue("userId");
                String data = content.getString("data");
                if (url.contains("/user/phone_login")) {
                    String userData = content.getString("user");
                    onReceivedLoginResponse(userData, data);
                }
                if (userId <= 0) {
                    return;
                }
                onReceivedFrame(type, url, data, "", "");
                return;
            }
            if ("hall".equals(type)) {
                int msgId = jsonObject.getIntValue("msgId");
                int serverId = jsonObject.getIntValue("serverId");
                onReceivedHallFrame(type, serverId, msgId, jsonObject.getString("content"));
                return;
            }

            if ("frame".equals(type) || "deliver".equals(type)) {
                String key = jsonObject.getString("key");
                if ("null".equals(key)) {
                    key = null;
                }
                String url = jsonObject.getString("url");
                onReceivedFrame(type, url, jsonObject.getString("content"), key, jsonObject.getString("e2e"));
                return;
            }
            if ("action".equals(type)) {
//                Log.e("myTag", "onReceiveH5Message.action: " + payload);
                String id = jsonObject.getString("id");
                String method = jsonObject.getString("method");
                JSONObject data = jsonObject.getJSONObject("data");
                handleClick(id, method, data);

            }
        }
    }


    private void handleClick(String id, String method, JSONObject data) {
        if (data == null) {
            return;
        }
        if (!data.containsKey("width") || !data.containsKey("height") || !data.containsKey("w") || !data.containsKey("h")) {
            return;
        }
        if ("slideBox".equals(method)) {
            handleScrollEventWithoutScroll(data);
            return;
        }
        double width = data.getDoubleValue("width");
        double height = data.getDoubleValue("height");
        double w = data.getDoubleValue("w");
        double h = data.getDoubleValue("h");
        if (w <= 0 || h <= 0) {
            return;
        }
        double scale = screenWidth / w;
        double x = data.getDoubleValue("x");
        double y = data.getDoubleValue("y");
        if (width <= 0 || height <= 0 || x <= 0 || y <= 0) {
            return;
        }
        width = width * scale;
        height = height * scale;
        x = x * scale;
        y = y * scale;

        float xOffset = randomOffset(width);
        float yOffset = randomOffset(height);

        float xPos = ScalePoint.round2((float) (x + xOffset));
        float yPos = ScalePoint.round2((float) (y - yOffset));

        int delay = RandomUtil.randomInt(1000, 2000);
        GeckoViewManager.instance().clickOnUI(new GeckoClickEvent(xPos, yPos, delay));

    }

    private float randomOffset(double size) {
//        return RandomUtil.randomInt((int) (size * 0.25f), (int) (size * 0.75f));
//        return RandomUtil.randomInt((int) (size * 0.3f), (int) (size * 0.7f));
//        return RandomUtil.randomInt((int) (size * 0.25f), (int) (size * 0.75f));
        return ScalePoint.round2(RandomUtil.randomFloat((float) (size * 0.25f), (float) (size * 0.75f)));
    }


    private void handleScrollEvent(JSONObject data) {

        ScalePoint point = ScalePoint.from(screenWidth, data);
        if (point == null) {
            return;
        }
        JSONObject bg = data.getJSONObject("bg");
        ScalePoint pointBg = ScalePoint.from(screenWidth, bg);
        if (pointBg == null) {
            return;
        }
//        Log.e("myTag", String.format("handleClick: [%.2f, %.2f, %.2f, %.2f]", point.x, point.y, point.width, point.height));
//        int xOffset = RandomUtil.randomInt((int) (width * 0.3f), (int) (width * 0.7f));
//        int yOffset = RandomUtil.randomInt((int) (height * 0.3f), (int) (height * 0.7f));
//
//        int xBeginInt = (int) (x + xOffset);
//        int yBeginInt = (int) (y - yOffset);
//
//        Log.e("myTag", String.format("offset: [%d, %d] -- offset:[%d, %d]", xBeginInt, yBeginInt, xOffset, yOffset));


        int delayBefore = RandomUtil.randomInt(1000, 2000);
        GeckoClickEvent before = new GeckoClickEvent(point.getRandomX(), point.getRandomY(), delayBefore);
        int delayAfter = RandomUtil.randomInt(1000, 2000);
        GeckoClickEvent after = new GeckoClickEvent(point.getRandomX(), point.getRandomY(), delayAfter);
//        int delayScroll = RandomUtil.randomInt(1000, 2000);
//        GeckoScrollEvent scrollEvent = new GeckoScrollEvent(xBeginInt, (int) bgY, xBeginInt, (int) (bgY - bgHeight), delayScroll);
        int delayScroll = RandomUtil.randomInt(400, 800);
        float bgY = ScalePoint.round2((float) (point.getEndY() - (point.height / 2)));
        float bgEndY = pointBg.getStartY();

        float bgX = point.getCenterX();
        GeckoScrollEvent scrollEvent = new GeckoScrollEvent(bgX, bgY, bgX, bgEndY, delayScroll);

        GeckoViewManager.instance().scrollOnUI(before, scrollEvent, after);
    }


    private void handleScrollEventWithoutScroll(JSONObject data) {

        ScalePoint point = ScalePoint.from(screenWidth, data);
        if (point == null) {
            return;
        }
        JSONObject bg = data.getJSONObject("bg");
        ScalePoint pointBg = ScalePoint.from(screenWidth, bg);
        if (pointBg == null) {
            return;
        }

        float firstX = point.getRandomX();
        float firstY = point.getRandomY();
        int delayScroll = RandomUtil.randomInt(400, 800);

        int delay = RandomUtil.randomInt(1000, 2000);
        float secondX = point.getRandomX();
        float secondY = point.getRandomY();
        GeckoViewManager.instance().clickOnUI(new GeckoClickEvent(firstX, firstY, delayScroll), new GeckoClickEvent(secondX, secondY, delay));

    }

}
