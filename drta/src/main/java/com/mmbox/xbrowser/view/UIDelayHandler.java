package com.mmbox.xbrowser.view;


import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

import androidx.annotation.NonNull;

import com.mmbox.xbrowser.BuildConfig;
import com.mmbox.xbrowser.GeckoClickEvent;
import com.mmbox.xbrowser.GeckoEventQueue;
import com.mmbox.xbrowser.GeckoScrollEvent;
import com.mmbox.xbrowser.GeckoUIEvent;
import com.mmbox.xbrowser.util.RandomUtil;

import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Created by pugq on 7/5/26.
 */

public class UIDelayHandler extends Handler {
    private View target;
    private PointView pointView;
    private long down = SystemClock.uptimeMillis();


    private float downX;
    private float downY;

    private Queue<Float> moveX;
    private Queue<Float> moveY;

    private float upX;
    private float upY;

    private GeckoEventQueue queue = null;

    public UIDelayHandler(@NonNull Looper looper) {
        super(looper);
    }

    public void sendClick(View target, PointView pointView, GeckoClickEvent event) {
        removeCallbacksAndMessages(null);

        this.pointView = pointView;
        this.target = target;
        if (this.target == null) {
            return;
        }
        GeckoEventQueue queueSingle = new GeckoEventQueue();
        queueSingle.add(event);
        queue = queueSingle;
        sendEmptyMessage(-2);
    }

    public void sendScroll(View target, PointView pointView, GeckoEventQueue queue) {
        this.target = target;
        if (this.target == null) {
            return;
        }
        this.pointView = pointView;
        this.queue = queue;
        sendEmptyMessage(-2);
    }


    @Override
    public void handleMessage(@NonNull Message msg) {
        super.handleMessage(msg);
        int what = msg.what;
        switch (what) {
            case -2: {
                removeCallbacksAndMessages(null);
                poll();
                break;
            }
            case -1: {
                removeCallbacksAndMessages(null);
                down = SystemClock.uptimeMillis();
//                Log.e("myTag", String.format("handleMessage: down: [%s, %s]", String.valueOf(downX), String.valueOf(downY)));
                sendTouchEvent(MotionEvent.ACTION_DOWN, downX, downY);
                sendEmptyMessageDelayed(MotionEvent.ACTION_MOVE, 30 + RandomUtil.randomInt(1, 10));
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                int delay = 30 + RandomUtil.randomInt(1, 10);
                if (moveX == null || moveY == null || moveY.isEmpty() || moveX.isEmpty()) {
                    sendEmptyMessageDelayed(MotionEvent.ACTION_UP, delay);
                    return;
                }
                Float x = moveX.poll();
                Float y = moveY.poll();
//                Log.e("myTag", String.format("handleMessage: move: [%s, %s]", String.valueOf(x), String.valueOf(y)));
                sendTouchEvent(MotionEvent.ACTION_MOVE, x, y);
                sendEmptyMessageDelayed(MotionEvent.ACTION_MOVE, delay);
                break;
            }
            case MotionEvent.ACTION_UP: {
                sendTouchEvent(MotionEvent.ACTION_UP, upX, upY);
//                Log.e("myTag", String.format("handleMessage: up: [%s, %s]", String.valueOf(upX), String.valueOf(upY)));
                sendEmptyMessage(-2);
                break;
            }
            default: {
                break;
            }
        }
    }

    private void poll() {
        GeckoEventQueue todoQueue = queue;
        if (todoQueue == null) {
            return;
        }
        GeckoUIEvent event = todoQueue.remove();
        if (event == null) {
            return;
        }
        if (event instanceof GeckoScrollEvent) {
            GeckoScrollEvent scrollEvent = (GeckoScrollEvent) event;
            downX = scrollEvent.x;
            downY = scrollEvent.y;
            upX = scrollEvent.touchEndX;
            upY = scrollEvent.touchEndY;

            AccelerateDecelerateInterpolator interpolator = new AccelerateDecelerateInterpolator();
            int step = 5;
            float offset = upY - downY;
            moveX = new ArrayDeque<>();
            moveY = new ArrayDeque<>();
            for (int i = 1; i <= step; i++) {
                float percent = i * 1.0f / step;
                float y = downY + offset * interpolator.getInterpolation(percent);
                moveX.offer(downX);
                moveY.offer(y);
            }
        } else {
            // 对齐 iOS performClickInView：DOWN 用原点，MOVE/UP 相对原点做概率微抖动。
            downX = event.x;
            downY = event.y;
            float[] jittered = jitteredPoint(downX, downY);
            upX = jittered[0];
            upY = jittered[1];
            moveX = new ArrayDeque<>();
            moveY = new ArrayDeque<>();
            for (int i = 0; i < 1; i++) {
                moveX.offer(upX);
                moveY.offer(upY);
            }
        }
        if (BuildConfig.DEBUG && pointView != null) {
            pointView.setXY(Math.round(event.x), Math.round(event.y));
        }

        long delay = event.delay;
        sendEmptyMessageDelayed(-1, delay);
    }

    /**
     * 对齐 iOS STJitteredPoint：x 30% 偏移 0~2px，y 60% 偏移 0~3px，正负随机，保留两位小数。
     */
    private static float[] jitteredPoint(float baseX, float baseY) {
        float x = baseX;
        float y = baseY;
        if (RandomUtil.randomInt(100) < 30) {
            float magnitude = RandomUtil.randomInt(201) / 100f;
            float sign = RandomUtil.randomInt(2) == 0 ? 1f : -1f;
            x += magnitude * sign;
        }
        if (RandomUtil.randomInt(100) < 60) {
            float magnitude = RandomUtil.randomInt(301) / 100f;
            float sign = RandomUtil.randomInt(2) == 0 ? 1f : -1f;
            y += magnitude * sign;
        }
        return new float[]{round2(x), round2(y)};
    }

    private static float round2(float value) {
        return Math.round(value * 100f) / 100f;
    }

    private void sendTouchEvent(int action, float x, float y) {
        if (target == null) {
            removeCallbacksAndMessages(null);
            return;
        }
        long eventTime = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(down, eventTime, action, x, y, 0);
        target.dispatchTouchEvent(event);
        event.recycle();
    }
}
