package com.mmbox.xbrowser;

import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Created by pugq on 7/5/26.
 */

public class GeckoEventQueue {
    public Queue<GeckoUIEvent> queue = new ArrayDeque<>();

    public void add(GeckoUIEvent event) {
        queue.offer(event);
    }

    public GeckoUIEvent remove() {
        if (queue.isEmpty()) {
            return null;
        }
        return queue.poll();
    }
}
