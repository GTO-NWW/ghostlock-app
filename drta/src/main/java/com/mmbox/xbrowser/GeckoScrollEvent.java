package com.mmbox.xbrowser;

/**
 * Created by pugq on 1/30/26.
 */

public class GeckoScrollEvent extends GeckoUIEvent {


    public float touchEndX;
    public float touchEndY;


    public GeckoScrollEvent(float touchBeginX, float touchBeginY, float touchEndX, float touchEndY, int delay) {
        super(touchBeginX, touchBeginY, delay);
        this.touchEndX = touchEndX;
        this.touchEndY = touchEndY;
    }

}
