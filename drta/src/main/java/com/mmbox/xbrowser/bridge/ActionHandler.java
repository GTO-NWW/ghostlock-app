package com.mmbox.xbrowser.bridge;

import android.text.TextUtils;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.mmbox.xbrowser.GeckoViewManager;

import org.json.JSONException;

/**
 * Created by pugq on 1/28/26.
 */

public class ActionHandler {
    private static final String FUEL_TIP_PREFIX = "\u0001";

    public void onReceiveAction(JSONObject message) {
        String type = message.getString("type");
        if (!"ServerPushRequest".equals(type)) {
            return;
        }
        String payload = message.getString("payload");
        // 空数据判断
        if (isEmptyPayload(payload)) {
            onClearAction();
        } else {
            handleAction(message);
        }

        // String payloadJson = message.getString("payload");
        // JSONObject payload = JSON.parseObject(payloadJson);
        // String action = payload.getString("action");
        // Integer amount = payload.getInteger("amount");
        // if (amount == null) {
        //     amount = 0;
        // }
        // handleAction(action, amount);
    }

    // 关闭弹窗处理
    public void onClearAction() {
        GeckoViewManager.instance().clearMessage();
    }

    private boolean isEmptyPayload(String payload) {
        if (payload == null) {
            return true;
        }
        String normalized = payload.trim();
        while (normalized.length() >= 2 &&
                ((normalized.startsWith("\"") && normalized.endsWith("\""))
                        || (normalized.startsWith("'") && normalized.endsWith("'")))) {
            normalized = normalized.substring(1, normalized.length() - 1).trim();
        }
        return normalized.isEmpty()
                || "[]".equals(normalized)
                || "{}".equals(normalized)
                || "null".equalsIgnoreCase(normalized);
    }

    private void handleAction(JSONObject data) {
        // private void handleAction(String action, int amount) {
//        Log.e("myTag", data.toJSONString());
        String payloadJson = data.getString("payload");
        if (TextUtils.isEmpty(payloadJson) || !payloadJson.startsWith("{")) {
            return;
        }

//        Log.e("myTag", "###:"+payloadJson);
        JSONObject payload = JSON.parseObject(payloadJson);
        if (payload == null) {
            return;
        }


        if ("tip".equals(data.getString("message_type"))
                && "系统消息".equals(payload.getString("title"))
                && "warning".equals(payload.getString("level"))) {
            String content = payload.getString("content");
            if (!TextUtils.isEmpty(content) && content.contains("燃油不足")) {
                GeckoViewManager.instance().showFuelLowDialog(content);
                return;
            }
        }

        String action = payload.getString("action");
        Integer amount = payload.getInteger("amount");
        String actionButton = payload.getString("action_button");
        long thinkTimeMs = payload.getLongValue("think_time");
        String method = "";
        String actionText;
        if ("tip".equals(data.getString("message_type"))
                && "info".equals(payload.getString("level"))
                && "燃油信息".equals(payload.getString("title"))) {
            String fuelTip = formatFuelTip(payload.getString("content"));
            actionText = TextUtils.isEmpty(fuelTip) ? null : FUEL_TIP_PREFIX + fuelTip;
            amount = null;
        } else {
            actionText = action;
            switch (action) {
            case "raise": {
                // 加注
                method = "raiseBox";
                actionText = "加注";
                break;
            }
            case "bet": {
                // 下注
                method = "betBox";
                actionText = "下注";
                break;
            }
            case "fold": {
                // 弃牌
                method = "foldBox";
                actionText = "弃牌";
                break;
            }
            case "check": {
                // 让牌
                method = "checkBox";
                actionText = "让牌";
                break;
            }
            case "call": {
                // 跟注
                method = "callBox";
                actionText = "跟注";
                break;
            }
            case "all-in":
            case "allin": {
                // 全下
                method = "allinBox";
                actionText = "全下";
                break;
            }
            case "show": {
                method = "show";
                actionText = payload.getString("content");
                if (TextUtils.isEmpty(actionText)) {
                    actionText = "";
                }
                break;
            }
                default: {
                    method = "";
                    if (TextUtils.isEmpty(actionText)) {
                        actionText = payload.getString("content");
                    }
                    break;
                }
            }
        }
        if (amount != null && amount > 0) {
            actionText = actionText + " : " + amount;
        }
        if (TextUtils.isEmpty(actionText)) {
            return;
        }
        org.json.JSONObject msg = new org.json.JSONObject();
        try {
            if (!TextUtils.isEmpty(actionButton)) {
                int index = -1;
                switch (actionButton) {
                    case "1/3": {
                        method = "betBox";
                        index = 0;
                        break;
                    }
                    case "1/2": {
                        method = "betBox";
                        index = 1;
                        break;
                    }
                    case "2/3": {
                        method = "betBox";
                        index = 2;
                        break;
                    }
                    case "1": {
                        method = "betBox";
                        index = 3;
                        break;
                    }
                    case "1.2": {
                        method = "betBox";
                        index = 4;
                        break;
                    }
                    case "slider": {
                        method = "slideBox";
                    }
                    default: {
                        break;
                    }
                }
                if (index >= 0) {
                    msg.put("arg0", index);
                }
            }
            msg.put("type", "action");
            msg.put("action", actionText);
            msg.put("method", method);
            msg.put("id", String.valueOf(System.currentTimeMillis()));
            GeckoViewManager.instance().sendMessage(actionText, method, msg, thinkTimeMs);
        } catch (JSONException e) {
        }

    }

    private String formatFuelTip(String content) {
        if (TextUtils.isEmpty(content)) {
            return null;
        }
        String[] parts = content.split("、", -1);
        if (parts.length != 3 || !parts[0].startsWith("游戏类型：")) {
            return null;
        }
        String gameType = parts[0].substring("游戏类型：".length());
        return gameType + "\n" + parts[1] + "\u0002" + parts[2];
    }

}
