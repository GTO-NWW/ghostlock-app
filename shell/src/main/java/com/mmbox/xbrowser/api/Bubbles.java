package com.mmbox.xbrowser.api;

import android.util.Log;

/**
 * 气泡 API 的调用入口。
 *
 * <p>解耦约定：
 * <ul>
 *   <li>业务模块（{@code :drta}）只 import 本类，不 import {@code com.kmxs.reader.bubble.*}，
 *       因此气泡的实现（渠道、通知 id、快捷方式、样式表）可以随时改动而不影响业务侧编译；</li>
 *   <li>调用方不传 {@code Context}：实现方自己拿进程 Application，业务侧不需要知道上下文从哪来；</li>
 *   <li>实现由 {@code :shell} 在启动时装一次（{@code ShellApp#onCreate}），未安装时为静默 no-op，
 *       不会让业务侧因为「壳没起来」而崩。</li>
 * </ul>
 */
public final class Bubbles {

    private static final String TAG = "Bubbles";

    private static volatile IBubble provider;

    private Bubbles() {
    }

    /** 由 {@code :shell} 在 Application 启动时调用；重复安装以最后一次为准。 */
    public static void install(IBubble bubble) {
        provider = bubble;
    }

    /** 实现是否已就绪（例如尚未安装或已卸载）。 */
    public static boolean isAvailable() {
        return provider != null;
    }

    public static void show(String method, String title) {
        show(method, title, "");
    }

    /**
     * 追加一条气泡消息；没有实现时只记一条日志，不抛异常。
     *
     * @param method   动作类型，见 {@link IBubble#show(String, String, String)}
     * @param title    主文本
     * @param subTitle 副文本，可为 {@code null}
     */
    public static void show(String method, String title, String subTitle) {
        IBubble bubble = provider;
        if (bubble == null) {
            Log.w(TAG, "bubble provider not installed, drop: " + title);
            return;
        }
        bubble.show(method, title, subTitle);
    }
}
