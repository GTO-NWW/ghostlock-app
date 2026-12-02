package com.mmbox.xbrowser.api;

/**
 * 会话气泡的对外契约（由 {@code :shell} 提供，业务模块 {@code :drta} 只认这个接口）。
 *
 * <p>实现方在通知栏维护一个气泡会话；调用方只描述「发生了什么」：
 *
 * @see Bubbles 调用入口（不需要 Context，也不需要知道通知渠道 / 通知 id / 快捷方式）
 */
public interface IBubble {

    /**
     * 追加一条气泡消息。
     *
     * @param method   动作类型，决定气泡图标与说话人（{@code betBox} / {@code callBox} /
     *                 {@code checkBox} / {@code foldBox} / {@code allinBox} / {@code app}，
     *                 其它值走默认外观）
     * @param title    主文本；为 {@code null} 或空表示没有可展示内容
     * @param subTitle 副文本，可为 {@code null} 或空
     */
    void show(String method, String title, String subTitle);
}
