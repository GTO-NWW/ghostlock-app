package com.mmbox.xbrowser.bridge;

import android.util.Log;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.kmxs.reader.input.GhostInput;
import com.mmbox.xbrowser.bridge.action.ActionButton;

import java.util.ArrayList;
import java.util.List;

/**
 * 解析 payload 里的 click.touch 轨迹，还原成按顺序执行的手势。
 *
 * <p>actionType: 0 = ACTION_DOWN，2 = ACTION_MOVE，1 = ACTION_UP。
 * 每个 ACTION_DOWN 开一段新轨迹，ACTION_UP 收尾；段与段之间的停顿取上一段末点的
 * nextPositionWaitTime。
 *
 * <p>轨迹段数：
 * <ul>
 *   <li>1 段：按「抬起坐标 + 按住时长」点击；</li>
 *   <li>2 段及以上：第一段当作滑动（滑动时长取该段内部耗时），其余段仍然点击。</li>
 * </ul>
 */
public final class ClickGesture {

    /**
     * 按住/滑动时长上限，避免异常数据把 daemon 卡住。
     */
    private static final int MAX_HOLD_MS = 2000;
    private static final int SWIPE_PX = 100;

    /**
     * 一段连续轨迹。
     */
    public static final class Segment {
        float downX;
        float downY;
        float upX;
        float upY;
        /**
         * 段内耗时，不含段末的段间停顿。
         */
        int durationMs;
        /**
         * 段末到下一次按下的停顿。
         */
        long gapMs;

        public Segment() {
        }

        public Segment(float downX, float downY, float upX, float upY, int durationMs, long gapMs) {
            this.downX = downX;
            this.downY = downY;
            this.upX = upX;
            this.upY = upY;
            this.durationMs = durationMs;
            this.gapMs = gapMs;
        }

        public boolean isSwipe() {
            return Math.abs(downX - upX) >= SWIPE_PX || Math.abs(downY - upY) >= SWIPE_PX;
        }
    }

    private final List<Segment> segments;

    public long thinkTimeMs = 0L;

    public ClickGesture(List<Segment> segments) {
        this.segments = segments;
    }

    /**
     * 解析 payload 中的 click 字段，无有效轨迹时返回 null。
     */
    public static ClickGesture parse(JSONObject payload) {
        if (payload == null) {
            return null;
        }
        JSONObject click = payload.getJSONObject("click");
        if (click == null) {
//            ClickGesture parse = ActionButton.mock(payload);
//            return parse;
            return null;
        }
        JSONArray positions = click.getJSONArray("positions");
        if (positions == null || positions.isEmpty()) {
            return null;
        }

        List<Segment> segments = new ArrayList<>();
        List<JSONObject> current = new ArrayList<>();
        for (int i = 0; i < positions.size(); i++) {
            JSONObject position = positions.getJSONObject(i);
            if (position == null) {
                continue;
            }
            if (position.getIntValue("actionType") == 0 && !current.isEmpty()) {
                addSegment(segments, current);
                current = new ArrayList<>();
            }
            current.add(position);
        }
        addSegment(segments, current);
        return segments.isEmpty() ? null : new ClickGesture(segments);
    }

    private static void addSegment(List<Segment> segments, List<JSONObject> points) {
        if (points.isEmpty()) {
            return;
        }
        JSONObject down = points.get(0);
        JSONObject up = points.get(points.size() - 1);
        for (JSONObject point : points) {
            if (point.getIntValue("actionType") == 1) {
                // 取最后一次抬起
                up = point;
            }
        }
        if (!hasPoint(down) || !hasPoint(up)) {
            return;
        }

        Segment segment = new Segment();
        segment.downX = down.getFloatValue("x");
        segment.downY = down.getFloatValue("y");
        segment.upX = up.getFloatValue("x");
        segment.upY = up.getFloatValue("y");

        // 段内耗时：除末点外所有点的等待时间之和；末点等待时间是段间停顿
        long durationMs = 0L;
        for (int i = 0; i < points.size(); i++) {
            JSONObject point = points.get(i);
            int wait = Math.max(0, point.getIntValue("nextPositionWaitTime"));
            if (i < points.size() - 1) {
                durationMs += wait;
            } else {
                segment.gapMs = wait;
            }
        }
        segment.durationMs = (int) Math.min(durationMs, MAX_HOLD_MS);
        segments.add(segment);
    }

    private static boolean hasPoint(JSONObject position) {
        return position != null
                && position.getFloat("x") != null
                && position.getFloat("y") != null;
    }

    public int getSegmentCount() {
        return segments.size();
    }

    /**
     * 按原始轨迹顺序执行：多段时第一段滑动，其余段点击。
     */
    public void perform() {
        GhostInput input = GhostInput.get();
        long delayMs = 0L;
        if (thinkTimeMs > 0) {
            delayMs = thinkTimeMs;
        }
        for (int i = 0; i < segments.size(); i++) {
            Segment segment = segments.get(i);
            if (segment.isSwipe()) {
                input.swipeDelayed(segment.downX, segment.downY, segment.upX, segment.upY, segment.durationMs, delayMs);
                delayMs += segment.durationMs;
            } else {
                input.tapDelayed(segment.upX, segment.upY, delayMs, segment.durationMs);
                delayMs += segment.durationMs;
            }

            delayMs += segment.gapMs;
        }
    }

    @Override
    public String toString() {
        StringBuilder builder = new StringBuilder("ClickGesture{");
        for (int i = 0; i < segments.size(); i++) {
            Segment segment = segments.get(i);
            if (i > 0) {
                builder.append(", ");
            }
            builder.append('(').append(segment.downX).append(',').append(segment.downY)
                    .append(")->(").append(segment.upX).append(',').append(segment.upY)
                    .append(") ").append(segment.durationMs).append("ms, gap ")
                    .append(segment.gapMs).append("ms");
        }
        return builder.append('}').toString();
    }
}
