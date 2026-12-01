package com.mmbox.xbrowser.util;

import java.util.Random;

/**
 * Created by pugq on 5/12/26.
 */

public class WeightedRandomSelector {
    private static final Random random = new Random();

    /**
     * 根据幂律分布获取随机索引
     * @param size 数组长度
     * @return 随机选中的索引 (0 到 size-1)
     */
    public static int nextIndex(int size) {
        double firstProp = 0.222;
        double s = 0.45;

        double[] weights = new double[size];
        double totalWeight = 0;
        for (int i = 0; i < size; i++) {
            weights[i] = firstProp / Math.pow(i + 1, s);
            totalWeight += weights[i];
        }

        double r = random.nextDouble() * totalWeight;
        double cumulativeWeight = 0;
        for (int i = 0; i < size; i++) {
            cumulativeWeight += weights[i];
            if (r <= cumulativeWeight) {
                return i;
            }
        }
        return size - 1;
    }
}
