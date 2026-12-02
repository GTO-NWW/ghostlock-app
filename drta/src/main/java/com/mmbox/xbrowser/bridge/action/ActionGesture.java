package com.mmbox.xbrowser.bridge.action;

import com.mmbox.xbrowser.bridge.ClickGesture;
import com.mmbox.xbrowser.util.RandomUtil;

import java.util.ArrayList;
import java.util.List;


/**
 * Created by pugq on 10/26/26.
 */

public abstract class ActionGesture {

    public abstract ClickGesture.Segment before();

    public abstract ClickGesture.Segment center();

    public abstract ClickGesture.Segment after();

    public List<ClickGesture.Segment> getSegments() {
        List<ClickGesture.Segment> ret = new ArrayList();
        ClickGesture.Segment before = before();
        if (before != null) {
            ret.add(before);
        }
        ClickGesture.Segment center = center();
        if (center != null) {
            ret.add(center);
        }
        ClickGesture.Segment after = after();
        if (after != null) {
            ret.add(after);
        }
        return ret;
    }

    public int random(int left, int right) {
        int width = right - left;
        int center = (int) (left + width * 0.5);
        int offset = (int) (width * 0.3f);
        offset = RandomUtil.randomToBound(-offset, offset);
        return center + offset;
    }

}
