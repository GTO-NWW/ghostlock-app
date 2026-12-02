package com.mmbox.xbrowser.bridge.action;

import com.mmbox.xbrowser.bridge.ClickGesture;
import com.mmbox.xbrowser.util.RandomUtil;

/**
 * Created by pugq on 10/26/26.
 */

public class ActionBet23 extends ActionSingle {
    @Override
    public ClickGesture.Segment center() {
        int x = random(550, 650);
        int y = random(1850, 1950);
        int duration = RandomUtil.randomInt(40, 60);
        return new ClickGesture.Segment(x, y, x, y, duration, 0);
    }

}
