package com.mmbox.xbrowser.bridge.action;

import android.text.TextUtils;

import com.alibaba.fastjson.JSONObject;
import com.mmbox.xbrowser.bridge.ClickGesture;

import java.util.List;

/**
 * Created by pugq on 10/26/26.
 */

public class ActionButton {

    private static ActionGesture bet1 = new ActionBet1();
    private static ActionGesture bet12 = new ActionBet12();
    private static ActionGesture bet13 = new ActionBet13();
    private static ActionGesture bet1P2 = new ActionBet1P2();
    private static ActionGesture bet23 = new ActionBet23();

    private static ActionGesture fold = new ActionFold();
    private static ActionGesture check = new ActionCheck();
    private static ActionGesture slider = new ActionSlider();

    public static ClickGesture mock(JSONObject payload) {
        String action = payload.getString("action");

        if (TextUtils.isEmpty(action)) {
            return null;
        }
        String actionButton = payload.getString("action_button");
        List<ClickGesture.Segment> list = null;

        switch (actionButton) {
            case "1/3": {
                list = bet13.getSegments();
                break;
            }
            case "1/2": {
                list = bet12.getSegments();
                break;
            }
            case "2/3": {
                list = bet23.getSegments();
                break;
            }
            case "1": {
                list = bet1.getSegments();
                break;
            }
            case "1.2": {
                list = bet1P2.getSegments();
                break;
            }
            case "slider": {
                list = slider.getSegments();
            }
            default: {
                break;
            }
        }

        if (list == null || list.isEmpty()) {
            switch (action) {
                case "bet", "raise", "check", "call", "all-in", "allin": {
                    list = check.getSegments();
                    break;
                }
                case "fold": {
                    list = fold.getSegments();
                    break;
                }

            }
        }
        if (list == null || list.isEmpty()) {
            return null;
        }
        return new ClickGesture(list);
    }

}
