package com.kmxs.reader.bubble;

/**
 * Created by pugq on 10/14/26.
 */

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.IconCompat;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class IconUtils {

    /**
     * AOSP 气泡图标视图大约是这个尺寸。原图是 128dp，系统不会按 128dp 展示。
     */
    private static final float BUBBLE_ICON_DP = 60f;
    /** 副标题相对主标题的字号比例。数字需要比标题更醒目。 */
    private static final float SUBTITLE_SCALE = 1.15f;
    /** 底部时间戳相对主标题的字号比例。 */
    private static final float TIMESTAMP_SCALE = 0.72f;

    /**
     * 与 launcher {@code BaseIconFactory.LEGACY_ICON_SCALE} 一致。
     * 非 Adaptive 的 bitmap 会被再缩进气泡圆圈里。
     */
    private static float legacyIconScale() {
        return 0.7f / (1f + 2f * AdaptiveIconDrawable.getExtraInsetFraction());
    }

    /** 圆形遮罩的可见比例。四周各裁掉约 1/6。 */
    private static float adaptiveSafeFraction() {
        float extra = AdaptiveIconDrawable.getExtraInsetFraction();
        return 1f / (1f + 2f * extra);
    }

    /**
     * 在原图上动态添加文字，返回 IconCompat
     *
     * @param context     Context
     * @param baseResId   原图资源 ID
     * @param text        主标题
     * @param subtitle    副标题，空则不绘制
     * @param textDp      主标题文字大小（dp）
     * @param textColor   文字颜色
     * @param isAdaptive  是否使用 Adaptive Icon（推荐用于 Shortcut）
     * @return IconCompat
     */
    @NonNull
    public static IconCompat createIconWithText(
            @NonNull Context context,
            @DrawableRes int baseResId,
            @NonNull String text,
            @Nullable String subtitle,
            float textDp,
            int textColor,
            boolean isAdaptive) {

        // 1. 加载原图
        Drawable originalDrawable = ContextCompat.getDrawable(context, baseResId);
        if (originalDrawable == null) {
            throw new IllegalArgumentException("Drawable not found: " + baseResId);
        }

        int width = originalDrawable.getIntrinsicWidth();
        int height = originalDrawable.getIntrinsicHeight();

        // 创建可变 Bitmap。密度与屏幕一致，避免系统再按 density 缩一次。
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        bitmap.setDensity(metrics.densityDpi);
        Canvas canvas = new Canvas(bitmap);

        // 绘制原图
        originalDrawable.setBounds(0, 0, width, height);
        canvas.drawColor(Color.BLACK);
        originalDrawable.draw(canvas);

        // 2. 字号按屏上 dp 反推。
        // 非 Adaptive：气泡约 60dp，还会再乘 LEGACY_ICON_SCALE（约 0.47）。
        // Adaptive：圆圈只露出中心约 2/3，这块区域大约铺满 60dp 气泡，边缘会被裁掉。
        float density = metrics.density;
        float canvasDp = width / density;
        float safeFraction = isAdaptive ? adaptiveSafeFraction() : 1f;
        float insetPx = width * (1f - safeFraction) / 2f;
        float paddingPx = 2f * density;
        float visibleDp = isAdaptive
                ? BUBBLE_ICON_DP
                : BUBBLE_ICON_DP * legacyIconScale();
        float drawDp = textDp * canvasDp * safeFraction / visibleDp;
        float textSizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, drawDp, metrics);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(textColor);
        paint.setTextSize(textSizePx);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setShadowLayer(density, 0.5f * density, 0.5f * density, Color.BLACK);

        float contentLeft = insetPx + paddingPx;
        float contentRight = width - insetPx - paddingPx;
        float maxTextWidth = Math.max(0f, contentRight - contentLeft);
        fitTextWidth(paint, text, maxTextWidth);

        // 3. 主标题在安全区顶部横向居中。drawText 的 y 是基线。
        Paint.FontMetrics fontMetrics = paint.getFontMetrics();
        float y = insetPx + paddingPx - fontMetrics.ascent;
        canvas.drawText(text, width / 2f, y, paint);

        if (!TextUtils.isEmpty(subtitle)) {
            float titleSize = paint.getTextSize();
            paint.setTextSize(titleSize * SUBTITLE_SCALE);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setColor(Color.GREEN);
            paint.setTextAlign(Paint.Align.CENTER);
            Paint.FontMetrics subtitleMetrics = paint.getFontMetrics();
            float gap = titleSize * 0.12f;
            float subtitleY = y + fontMetrics.descent + gap - subtitleMetrics.ascent;
            canvas.drawText(subtitle, width / 2f, subtitleY, paint);
        }


//        String timestamp = new SimpleDateFormat("mm:ss", Locale.US).format(new Date());
//        paint.setColor(Color.GRAY);
//        paint.setTypeface(Typeface.DEFAULT_BOLD);
//        paint.setTextAlign(Paint.Align.LEFT);
//        paint.setTextSize(textSizePx * TIMESTAMP_SCALE);
//        fitTextWidth(paint, timestamp, maxTextWidth);
//        Paint.FontMetrics timeMetrics = paint.getFontMetrics();
//        float timeY = height - insetPx - paddingPx - timeMetrics.descent;
//        canvas.drawText(timestamp, contentLeft, timeY, paint);

        // 4. 创建 IconCompat
        if (isAdaptive) {
            return IconCompat.createWithAdaptiveBitmap(bitmap);
        } else {
            return IconCompat.createWithBitmap(bitmap);
        }
    }

    @NonNull
    public static IconCompat createIconWithText(
            @NonNull Context context,
            @DrawableRes int baseResId,
            @NonNull String text,
            float textDp,
            int textColor,
            boolean isAdaptive) {
        return createIconWithText(context, baseResId, text, null, textDp, textColor, isAdaptive);
    }

    @NonNull
    public static IconCompat createIconWithText(
            @NonNull Context context,
            @DrawableRes int baseResId,
            @NonNull String text) {
        return createIconWithText(context, baseResId, text, null, 14f, Color.RED, false);
    }

    @NonNull
    public static IconCompat createIconWithText(
            @NonNull Context context,
            @DrawableRes int baseResId,
            @NonNull String text,
            @Nullable String subtitle) {
        return createIconWithText(context, baseResId, text, subtitle, 14f, Color.RED, true);
    }

    private static void fitTextWidth(Paint paint, String text, float maxWidth) {
        float measuredWidth = paint.measureText(text);
        if (measuredWidth > maxWidth && measuredWidth > 0f) {
            paint.setTextSize(paint.getTextSize() * maxWidth / measuredWidth);
        }
    }

    /**
     * 从已有 Bitmap 添加文字
     */
    @NonNull
    public static IconCompat createIconWithText(
            @NonNull Bitmap baseBitmap,
            @NonNull String text,
            float textSizePx,
            int textColor,
            boolean isAdaptive) {

        Bitmap mutableBitmap = baseBitmap.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(mutableBitmap);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(textColor);
        paint.setTextSize(textSizePx);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setShadowLayer(2f, 1f, 1f, Color.BLACK);

        Rect textBounds = new Rect();
        paint.getTextBounds(text, 0, text.length(), textBounds);

        float x = mutableBitmap.getWidth() / 2f;
        float y = mutableBitmap.getHeight() - textBounds.height() / 2f - 8f;

        canvas.drawText(text, x, y, paint);

        if (isAdaptive) {
            return IconCompat.createWithAdaptiveBitmap(mutableBitmap);
        } else {
            return IconCompat.createWithBitmap(mutableBitmap);
        }
    }
}