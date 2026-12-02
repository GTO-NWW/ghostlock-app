package com.mmbox.xbrowser.bridge.action;

import com.mmbox.xbrowser.bridge.ClickGesture;
import com.mmbox.xbrowser.util.RandomUtil;

/**
 * Created by pugq on 10/26/26.
 */

public class ActionCheck extends ActionSingle {
    @Override
    public ClickGesture.Segment center() {
        int x = random(810, 960);
        int y = random(2200, 2350);
        int duration = RandomUtil.randomInt(40, 60);
        return new ClickGesture.Segment(x, y, x, y, duration, 0);
    }

}
