package com.mmbox.xbrowser.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;


/**
 * Created by pugq on 2/1/26.
 */

public class PointView extends View {
    private Paint paint1, paint2;
    private float x = 0; // 默认 X
    private float y = 0; // 默认 Y
    private final float radiusDp = 20; // 默认半径
    private float radius = 40; // 默认半径
    private Handler mHandler;

    public PointView(Context context) {
        super(context);
        init();
    }

    public PointView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public PointView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    public PointView(Context context, @Nullable AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        init();
    }

    private void init() {
        paint1 = new Paint();
        paint1.setAntiAlias(true);          // 开启抗锯齿，让边缘更平滑
        paint1.setStyle(Paint.Style.STROKE);
        paint1.setStrokeWidth(5); // 圆环的粗细
        paint1.setColor(Color.BLUE);


        paint2 = new Paint();
        paint2.setAntiAlias(true);          // 开启抗锯齿，让边缘更平滑
        paint2.setStyle(Paint.Style.FILL);
        paint2.setColor(Color.RED);


        radius = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, radiusDp, getResources().getDisplayMetrics());

        mHandler = new Handler(Looper.getMainLooper());

    }

    @Override
    public void dispatchDraw(@Nullable Canvas canvas) {
        super.dispatchDraw(canvas);
        if (x <= 0 || y <= 0) {
            return;
        }
        drawXY(canvas);
    }

    public void setXY(int x, int y) {
        this.x = x;
        this.y = y;
        this.postInvalidate();
        mHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                reset();
            }
        }, 3500L);
    }

    private void reset() {
        this.x = 0;
        this.y = 0;
        postInvalidate();
    }

    private void drawXY(Canvas canvas) {
        canvas.drawCircle(x, y, radius, paint1);
        canvas.drawCircle(x, y, 8, paint2);
    }
}
