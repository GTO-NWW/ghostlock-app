package com.mmbox.xbrowser;

import android.os.Bundle;
import android.widget.Toast;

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

    public void clearMessage() {
//      mLabel.clearMessage();
    }

    public void showMessage(String msg, int time) {
//      if (mLabel == null) {
//         return;
//      }
//      long delayMillis = time * 1000L;
//      mLabel.displayMessageAsync(msg, delayMillis);
//        sendMessage("app", msg);
    }

    public void onConnected(Bundle data) {
        Toast.makeText(App.instance().application(), App.instance().application().getString(R.string.ai_connecting), Toast.LENGTH_SHORT).show();
        GeckoViewManager.instance().showMessage(App.instance().application().getString(R.string.ai_connecting), 10);
        boolean clicker = data.getBoolean("clicker", false);
//      toolMenuBar.setClickerEnable(clicker);
    }

    public void showFuelLowDialog(String content) {
//      if (mLabel == null || !(mLabel.getContext() instanceof FragmentActivity)) {
//         return;
//      }

    }

    public void show(String method, String title) {
        Bubbles.show(method, title, "");
    }

    public void show(String method, String title, String content) {
        Bubbles.show(method, title, content);
//      BubbleNotifier.show(method, actionText, amountLabel);
    }

}
