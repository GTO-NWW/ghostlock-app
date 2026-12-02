package com.mmbox.xbrowser.bridge.action;

import com.mmbox.xbrowser.bridge.ClickGesture;

/**
 * Created by pugq on 10/26/26.
 */

public abstract class ActionSingle extends ActionGesture {
    @Override
    public ClickGesture.Segment before() {
        return null;
    }

    @Override
    public ClickGesture.Segment after() {
        return null;
    }
}
