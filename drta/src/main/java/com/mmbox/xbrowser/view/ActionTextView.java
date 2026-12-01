package com.mmbox.xbrowser.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

public class ActionTextView extends AppCompatTextView {
    private Handler handler;
    private float downRawX;
    private float downRawY;
    private float touchOffsetX;
    private float touchOffsetY;
    private boolean dragging;
    private int touchSlop;
    private final Paint fuelDividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean fuelTip;
    private Drawable defaultBackground;
    // 用于区分不同提示，避免旧动画结束后关闭新提示。
    private long messageGeneration;

    public ActionTextView(@NonNull Context context) {
        super(context);
        setup();
    }

    public ActionTextView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setup();
    }

    public ActionTextView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setup();
    }

    private void setup() {
        // 初始化主线程 Handler
        handler = new Handler(Looper.getMainLooper());
        touchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        defaultBackground = getBackground();
        fuelDividerPaint.setColor(0xB3FFFFFF);
        fuelDividerPaint.setStrokeWidth(dpFloat(0.5f));
        // 初始设为隐藏
        if (getText() == null || getText().length() == 0) {
            setVisibility(View.GONE);
        }
    }

    /**
     * 重写 setText，实现自动显示/隐藏逻辑
     */
    @Override
    public void setText(CharSequence text, BufferType type) {
        super.setText(text, type);
        if (text == null || text.length() == 0) {
            setVisibility(View.GONE);
        } else {
            setVisibility(View.VISIBLE);
        }
    }

    /**
     * 外部异步调用接口
     * @param msg 提示内容
     */
    public void displayMessageAsync(String msg) {
        if (handler != null) {
            handler.post(() -> displayMessage(msg));
        }
    }

    private final Runnable hideRunnable = this::clearMessage;
    /**
     * 外部异步调用接口（带自动关闭功能）
     * @param msg 提示内容
     * @param delayMillis 自动关闭的延迟时间（毫秒），如 5000
     */
    public void displayMessageAsync(String msg, long delayMillis) {
        if (handler != null) {
            handler.removeCallbacks(hideRunnable);
            handler.post(() -> {
                displayMessage(msg);

                handler.removeCallbacks(hideRunnable);
                if (delayMillis > 0) {
                    handler.postDelayed(hideRunnable, delayMillis);
                }
            });
        }
    }

    /**
     * 内部显示逻辑：淡入效果
     */
    public void displayMessage(String msg) {
        messageGeneration++;
        // 停止可能存在的退出动画
        animate().cancel();
        handler.removeCallbacks(hideRunnable);
        if (msg != null && msg.length() > 0) {
            fuelTip = msg.startsWith("\u0001");
            if (fuelTip) {
                msg = msg.substring(1);
                setGravity(Gravity.CENTER_HORIZONTAL);
                setLineSpacing(dp(24), 1f);
                setBackground(createFuelBackground());
            } else {
                setGravity(Gravity.NO_GRAVITY);
                setLineSpacing(0, 1f);
                setBackground(defaultBackground);
            }
            // 设置初始透明度
            setAlpha(0f);
            setText(fuelTip ? createFuelText(msg) : msg);
            // 强制显示（以防之前是 GONE 状态）
            setVisibility(View.VISIBLE);
            // 使用 animate() 实现淡入，保持技术栈统一
            animate()
                    .alpha(1.0f)
                    .setDuration(200)
                    .setInterpolator(new DecelerateInterpolator())
                    .setListener(null) // 清除 clearMessage 可能留下的 EndAction
                    .start();
        } else {
            setText("");
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!fuelTip || getLayout() == null || getLayout().getLineCount() < 2) {
            return;
        }
        float y = getExtendedPaddingTop()
                + getLayout().getLineBaseline(0)
                + getPaint().descent()
                + dp(12);
        canvas.drawLine(0, y, getWidth(), y, fuelDividerPaint);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private float dpFloat(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private CharSequence createFuelText(String text) {
        int separatorIndex = text.indexOf('\u0002');
        if (separatorIndex < 0) {
            return text;
        }
        SpannableString styledText = new SpannableString(text.replace('\u0002', '|'));
        styledText.setSpan(
                new FuelSeparatorSpan(),
                separatorIndex,
                separatorIndex + 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        );
        return styledText;
    }

    private Drawable createFuelBackground() {
        float cornerRadius = dp(8);
        GradientDrawable border = new GradientDrawable();
        border.setColor(Color.parseColor("#CCCCCC"));
        border.setCornerRadius(cornerRadius);

        GradientDrawable content = new GradientDrawable();
        content.setColor(Color.parseColor("#023125"));
        content.setCornerRadius(cornerRadius);

        LayerDrawable background = new LayerDrawable(new Drawable[]{border, content});
        background.setLayerInset(1, dp(1), dp(1), dp(1), dp(1));
        return background;
    }

    private final class FuelSeparatorSpan extends ReplacementSpan {
        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            return Math.round(paint.measureText("|")) + dp(16);
        }

        @Override
        public void draw(
                Canvas canvas,
                CharSequence text,
                int start,
                int end,
                float x,
                int top,
                int y,
                int bottom,
                Paint paint
        ) {
            canvas.drawText("|", x + dp(8), y, paint);
        }
    }

    /**
     * 清除消息并优雅隐藏
     */
    public void clearMessage() {
        final long generation = messageGeneration;
        // 强制切回主线程执行，防止子线程调用导致的闪退
        post(() -> {
            if (generation != messageGeneration) return;
            // 如果已经隐藏，则不再执行
            if (getVisibility() != View.VISIBLE) return;
            // 取消之前可能正在进行的动画，防止状态冲突
            animate().cancel();
            animate()
                    .alpha(0f)                // 渐变到完全透明
                    .setDuration(2000)         // 0.8秒内消失
                    .withEndAction(() -> {
                        if (generation != messageGeneration) return;
                        setVisibility(View.GONE);
                        setAlpha(1.0f);             // 重置透明度
                        ActionTextView.super.setText("", BufferType.NORMAL);
                    })
                    .start();
        });
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (getVisibility() != View.VISIBLE) {
            return super.onTouchEvent(event);
        }

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                animate().cancel();
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                touchOffsetX = downRawX - getX();
                touchOffsetY = downRawY - getY();
                dragging = false;
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                if (!dragging && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                    dragging = true;
                }
                if (dragging) {
                    applyClampedPosition(event.getRawX() - touchOffsetX, event.getRawY() - touchOffsetY);
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                ViewParent parentUp = getParent();
                if (parentUp != null) {
                    parentUp.requestDisallowInterceptTouchEvent(false);
                }
                return true;

            default:
                return super.onTouchEvent(event);
        }
    }

    private void applyClampedPosition(float newX, float newY) {
        ViewParent parent = getParent();
        if (!(parent instanceof ViewGroup)) {
            setX(newX);
            setY(newY);
            return;
        }

        ViewGroup group = (ViewGroup) parent;
        float maxX = Math.max(0, group.getWidth() - getWidth());
        float maxY = Math.max(0, group.getHeight() - getHeight());
        float clampedX = Math.max(0, Math.min(newX, maxX));
        float clampedY = Math.max(0, Math.min(newY, maxY));
        setX(clampedX);
        setY(clampedY);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }
    }
}
