package com.mmbox.xbrowser.bridge;

import com.alibaba.fastjson.JSONObject;
import com.mmbox.xbrowser.util.RandomUtil;


/**
 * Created by pugq on 7/5/26.
 */

class ScalePoint {
    public double x;
    public double y;
    public double width;
    public double height;

    public ScalePoint(double x, double y, double width, double height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public float getRandomX() {
        float xOffset = RandomUtil.randomFloat((float) (width * 0.3f), (float) (width * 0.7f));
        return round2((float) (x + xOffset));
    }

    public float getCenterX() {
        float xOffset = RandomUtil.randomFloat((float) (width * 0.4f), (float) (width * 0.6f));
        return round2((float) (x + xOffset));
    }

    public float getRandomY() {
        float yOffset = RandomUtil.randomFloat((float) (height * 0.3f), (float) (height * 0.7f));
        return round2((float) (y - yOffset));
    }

    public float getStartY() {
        return round2((float) y);
    }

    public float getEndY() {
        return round2((float) (y - height));
    }

    public static float round2(float value) {
        return Math.round(value * 100f) / 100f;
    }

    public static ScalePoint from(int screenWidth, JSONObject data) {
        if (!data.containsKey("width") || !data.containsKey("height") || !data.containsKey("w") || !data.containsKey("h")) {
            return null;
        }
        double width = data.getDoubleValue("width");
        double height = data.getDoubleValue("height");
        double w = data.getDoubleValue("w");
        double h = data.getDoubleValue("h");
        if (w <= 0 || h <= 0) {
            return null;
        }
        double x = data.getDoubleValue("x");
        double y = data.getDoubleValue("y");
        if (width <= 0 || height <= 0 || x <= 0 || y <= 0) {
            return null;
        }
        double scale = screenWidth / w;
        width = width * scale;
        height = height * scale;
        x = x * scale;
        y = y * scale;
        ScalePoint ret = new ScalePoint(x, y, width, height);
        return ret;
    }
}
