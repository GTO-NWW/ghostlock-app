package com.mmbox.xbrowser;

import com.mmbox.xbrowser.api.Bubbles;

/**
 * Created by pugq on 11/27/26.
 */

public class GeckoViewManager {
    private static GeckoViewManager _instance;

    public static GeckoViewManager instance() {
        if (_instance == null) {
            synchronized (GeckoViewManager.class) {
                if (_instance == null) {
                    _instance = new GeckoViewManager();
                }
            }
        }
        return _instance;
    }

    public void clickOnUI(GeckoClickEvent event) {
//      if (handler == null) {
//         return;
//      }
//      delayHandler.sendClick(geckoView, mPoint, event);
    }

    public void clickOnUI(GeckoClickEvent before, GeckoClickEvent after) {
//      if (handler == null) {
//         return;
//      }
//      GeckoEventQueue queue = new GeckoEventQueue();
//      queue.add(before);
//      queue.add(after);
//      delayHandler.sendScroll(geckoView, mPoint, queue);
    }

    public void scrollOnUI(GeckoClickEvent before, GeckoScrollEvent scroll, GeckoClickEvent after) {
//      if (handler == null) {
//         return;
//      }
//      GeckoEventQueue queue = new GeckoEventQueue();
//      queue.add(before);
//      queue.add(scroll);
//      queue.add(after);
//      delayHandler.sendScroll(geckoView, mPoint, queue);
    }


    public void show(String method, String title) {
        Bubbles.show(method, title, "");
    }

    public void show(String method, String title, String content) {
        Bubbles.show(method, title, content);
//      BubbleNotifier.show(method, actionText, amountLabel);
    }

}
