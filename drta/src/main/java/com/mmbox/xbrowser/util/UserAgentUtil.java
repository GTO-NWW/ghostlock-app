package com.mmbox.xbrowser.util;

import android.os.Build;

/**
 * Created by pugq on 5/12/26.
 */

public class UserAgentUtil {
    private static int[] VERSION = new int[]{148, 147, 146, 145, 144, 143, 142, 141, 140};
    private final static String[] EDGE = new String[]{
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/129.0.6668.100 Safari/537.36 EdgeClient/3.0.10 F5Access/3.0.10"
            , "Mozilla/5.0 (Linux; Android %s; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/130.0.6723.58 Safari/537.36 EdgeClient/3.0.10 F5Access/3.0.10"
            , "Mozilla/5.0 (Linux; Android %s; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/133.0.6943.137 Safari/537.36 EdgeClient/3.1.1 F5Access/3.1.1"
            , "Mozilla/5.0 (Linux; Android %s; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/144.0.7559.132 Safari/537.36 EdgeClient/3.2.1 F5Access/3.2.1"
    };

    //https://explore.whatismybrowser.com/useragents/explore/software_name/baidu-box-app/1
    private final static String[] Baidu = new String[]{
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/97.0.4692.98 Mobile Safari/537.36 T7/15.19 SP-engine/3.36.0 bd_dvt/1 baiduboxapp/15.20.0.10 (Baidu; P1 %s) NABar/1.0",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/97.0.4692.98 Mobile Safari/537.36 T7/15.54 SP-engine/3.57.0 bd_dvt/0 baiduboxapp/15.54.0.10 (Baidu; P1 %s) NABar/1.0",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/97.0.4692.98 Mobile Safari/537.36 T7/15.54 SP-engine/3.57.0 bd_dvt/0 baiduboxapp/15.55.0.10 (Baidu; P1 %s) NABar/1.0",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/97.0.4692.98 Mobile Safari/537.36 T7/15.53 SP-engine/3.57.0 bd_dvt/0 baiduboxapp/15.53.0.10 (Baidu; P1 %s) NABar/1.0",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/138.0.7204.179 Mobile Safari/537.36 SP-engine/3.33.0 baiduboxapp/15.6.0.11 (Baidu; P1 %s) NABar/1.0",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/114.0.5735.196 Mobile Safari/537.36 BDOS/1.0 (HarmonyOS 3.0.0) SP-engine/2.81.0 matrixstyle/0 lite baiduboxapp/6.99.0.10 (Baidu; P1 %s) NABar/1.0",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/146.0.7680.177 Mobile Safari/537.36 lite baiduboxapp/4.14.0.9 (Baidu; P1 %s) NABar/1.0",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/137.0.7151.115 Mobile Safari/537.36 SP-engine/2.81.0 matrixstyle/0 lite baiduboxapp/6.99.0.10 (Baidu; P1 %s) NABar/1.0",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/134.0.6998.135 Mobile Safari/537.36 SP-engine/2.87.0 baiduboxapp/13.49.0.10 (Baidu; P1 %s) NABar/1.0",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/123.0.6312.100 Mobile Safari/537.36 SP-engine/2.81.0 matrixstyle/0 lite baiduboxapp/6.99.0.10 (Baidu; P1 %s) NABar/1.0",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.6367.113 Mobile Safari/537.36 baiduboxapp/13.74.0.10 (Baidu; P1 %s) BDSHWK/1.0 NetType/5g Channel/searchboxlite"
    };

    //https://explore.whatismybrowser.com/useragents/explore/software_name/uc-browser/
    private final static String[] UC = new String[]{
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/123.0.6312.80 UCBrowser/15.1.3.1389 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/54.0.2673.114 UCBrowser/12.6.0.1040 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/76.0.3717.104 UCBrowser/12.6.0.1040 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/57.0.3987.45 UCBrowser/12.5.5.1035 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/70.0.3158.70 UCBrowser/12.5.5.1035 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/66.0.3729.122 UCBrowser/12.6.0.1040 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/66.0.4082.143 UCBrowser/12.6.0.1040 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/146.0.7680.177 UCBrowser/12.13.0.1289 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/146.0.7680.177 Mobile Safari/537.36 AgentWeb/5.0.0 UCBrowser/11.6.4.950",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/91.0.3359.86 UCBrowser/12.5.5.1035 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/123.0.6312.80 UCBrowser/14.9.0.1372 Mobile Safari/537.3",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/49.0.3719.133 UCBrowser/12.5.5.1035 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/81.0.4264.93 UCBrowser/12.6.0.1040 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/76.0.2583.74 UCBrowser/12.5.5.1035 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/123.0.6312.80 UCBrowser/14.9.2.1373 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/59.0.3241.110 UCBrowser/12.5.5.1035 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/63.0.3371.81 UCBrowser/12.6.0.1040 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/83.0.4321.47 UCBrowser/12.5.5.1035 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/51.0.2922.115 UCBrowser/12.6.0.1040 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/78.0.2689.58 UCBrowser/12.6.0.1040 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/123.0.6312.80 UCBrowser/15.1.3.1389 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/88.0.3162.78 UCBrowser/12.5.5.1035 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/91.0.3380.160 UCBrowser/12.5.5.1035 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/100.0.4896.58 UCBrowser/14.1.0.1341 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/75.0.4256.145 UCBrowser/12.5.5.1035 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; U; Android %s; zh-CN; %s Build/%s) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/123.0.6312.80 123.0.6312.80 UCBrowser/15.1.3.1389 Mobile Safari/537.3",


    };

    //https://explore.whatismybrowser.com/useragents/explore/software_name/qq-browser/
    private final static String[] QQ = new String[]{
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/146.0.7680.178 Mobile Safari/537.36 MQQBrowser/8.0",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/60.0.2599.42 MQQBrowser/9.6 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/93.0.4193.138 MQQBrowser/9.6 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/92.0.2990.53 MQQBrowser/9.6 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/82.0.4155.32 MQQBrowser/9.6 Mobile Safari/537.36",

            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/49.0.3999.117 MQQBrowser/9.6 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/76.0.3291.40 MQQBrowser/9.6 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/54.0.3129.116 MQQBrowser/9.6 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/49.0.3096.79 MQQBrowser/9.6 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/60.0.3242.69 MQQBrowser/9.6 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/69.0.2599.119 MQQBrowser/9.6 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/73.0.4458.49 MQQBrowser/9.6 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/75.0.4506.111 MQQBrowser/9.6 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/89.0.4389.72 MQQBrowser/6.2 TBS/046279 Mobile Safari/537.36",


            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/60.0.3708.27 MQQBrowser/6.2 TBS/044704 Mobile Safari/537.36 V1_AND_SQ_8.0.8_1218_YYB_D QQ/8.0.8.4115 NetType/WIFI WebP/0.3.0 Pixel/1080 StatusBarHeight/110",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/61.0.4297.95 MQQBrowser/6.2 TBS/044704 Mobile Safari/537.36 V1_AND_SQ_8.0.8_1218_YYB_D QQ/8.0.8.4115 NetType/WIFI WebP/0.3.0 Pixel/1080 StatusBarHeight/110",
            "Mozilla/5.0 (Linux; Android %s; %s Build/%s; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/61.0.3436.109 MQQBrowser/6.2 TBS/044704 Mobile Safari/537.36 V1_AND_SQ_8.0.8_1218_YYB_D QQ/8.0.8.4115 NetType/WIFI WebP/0.3.0 Pixel/1080 StatusBarHeight/110",


    };

    private static int randomVersion() {
        int size = VERSION.length;
        int index = WeightedRandomSelector.nextIndex(size);
        return VERSION[index];
    }

    public static void test() {
        for (int i = 0; i < 1000; i++) {
        }
    }


    public static String generate() {
//        int index = RandomUtil.randomInt(5);
//        switch (index) {
//            case 0: {
//                return generateQQ();
//            }
//            case 1: {
//                return generateUC();
//            }
//            case 2: {
//                return generateBaidu();
//            }
//            case 3: {
//                return generateEdge();
//            }
//            case 4: {
//                return generateChrome();
//            }
//            default: {
//                return generateChrome();
//            }
//        }
        return generateChrome();
    }

    public static String generateChrome() {

        int majorVersion = randomVersion();
        String ua = String.format(
                "Mozilla/5.0 (Linux; Android %s; %s) " +
                        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/%s Mobile Safari/537.36",
                Build.VERSION.RELEASE, "K", majorVersion + ".0.0.0"
        );

        return ua;
    }

    public static String generateEdge() {
        int length = EDGE.length;
        int index = RandomUtil.randomInt(length);
        String fmt = EDGE[index];
        return String.format(fmt, Build.VERSION.RELEASE, Build.MODEL, Build.ID);
    }

    public static String generateBaidu() {
        int length = Baidu.length;
        int index = RandomUtil.randomInt(length);
        String fmt = Baidu[index];
        return String.format(fmt, Build.VERSION.RELEASE, Build.MODEL, Build.ID, Build.VERSION.RELEASE);
    }

    public static String generateUC() {
        int length = UC.length;
        int index = RandomUtil.randomInt(length);
        String fmt = UC[index];
        return String.format(fmt, Build.VERSION.RELEASE, Build.MODEL, Build.ID);
    }

    public static String generateQQ() {
        int length = QQ.length;
        int index = RandomUtil.randomInt(length);
        String fmt = QQ[index];
        return String.format(fmt, Build.VERSION.RELEASE, Build.MODEL, Build.ID);
    }
}
