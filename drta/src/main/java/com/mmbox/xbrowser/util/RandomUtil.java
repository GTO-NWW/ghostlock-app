package com.mmbox.xbrowser.util;

import java.util.Random;

/**
 * Created by pugq on 1/30/26.
 */

public class RandomUtil {
    private static final Random random = new Random();

    public static int randomToBound(int max) {
        return random.nextInt(max);
    }
    public static int randomToBound(int left, int right) {
        int bound = right - left;
        return randomToBound(bound) + left;
    }
    public static int randomInt(int max){
        return random.nextInt(max);
    }
    public static int randomInt(int left, int right){
        return random.nextInt(right - left) + left;
    }

    /** 半开区间 [left, right) 的浮点随机值。 */
    public static float randomFloat(float left, float right) {
        if (left >= right) {
            return left;
        }
        return left + random.nextFloat() * (right - left);
    }
}
