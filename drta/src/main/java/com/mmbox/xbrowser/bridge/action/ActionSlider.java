package com.mmbox.xbrowser.bridge.action;

import com.mmbox.xbrowser.bridge.ClickGesture;
import com.mmbox.xbrowser.util.RandomUtil;

/**
 * Created by pugq on 10/26/26.
 */

public class ActionSlider extends ActionSingle {

    @Override
    public ClickGesture.Segment center() {
        int x = random(520, 680);
        int y = random(2120, 2250);

        int endX = random(560, 630);
        int endY = random(1080, 1200);

        int duration = RandomUtil.randomInt(120, 200);
        int gapMs = RandomUtil.randomInt(1000, 2000);
        return new ClickGesture.Segment(x, y, endX, endY, duration, gapMs);
    }

    @Override
    public ClickGesture.Segment after() {
        int x = random(520, 680);
        int y = random(2120, 2250);
        int duration = RandomUtil.randomInt(40, 60);
        return new ClickGesture.Segment(x, y, x, y, duration, 0);
    }
}
