package com.mmbox.xbrowser.api;

/**
 * 会话启动契约（由 {@code :shell} 提供，业务模块 {@code :drta} 只认这个接口）。
 *
 * <p>每个方法对应一条「准备资源 → 以 root 拉起抓包/牌局进程」的既有流程，调用方只需要说
 * <b>要启动哪个通道</b>，不需要知道二进制名、参数、环境变量、日志路径、提权方式，
 * 也不需要持有 {@code Activity}（实现方自己拿进程 Application）。
 *
 * <p>启动过程会做文件拷贝、提权、spawn，全部是耗时操作；实现方在内部线程完成，
 * 结果通过 {@link Callback} 回报（一次调用只回报一次）。调用点若已有运行中的进程，
 * 按原逻辑短路并回报成功（{@code 已在运行}）。
 *
 * @see Launchers 调用入口（异步 + 主线程回调）
 */
public interface ILauncher {

    /**
     * WPK 牌局通道：拷壳层资源 → 切平台到 {@code we_poker_phone} → 授权气泡 → 起长驻进程。
     *
     * @param callback 结果回调，可为 {@code null}（只要日志/气泡提示，不关心结果）
     */
    void startWpk(Callback callback);

    /**
     * AA 抓包通道：拷壳层资源 → 切平台到 {@code aa_poker} → 授权气泡 → 清旧实例并起
     * {@code uwr} 模式的长驻进程（输出 tee 到日志文件）。
     *
     * @param callback 结果回调，可为 {@code null}
     */
    void startAa(Callback callback);

    /**
     * 只做气泡的 root 授权（通知/气泡/后台配额），成功后发一条「启动成功」气泡。
     *
     * <p>两条启动流程都会先调它，UI 上的「气泡」按钮也走这里；第二次点击在授权未完成时
     * 表示取消。
     */
    void grantBubble();

    /**
     * 启动结果。与 {@code IAuthRepository.LoginCallback} 同一形状：成功与否 + 一句可展示的说明。
     *
     * <p>实现方可能在任意线程回报；{@link Launchers} 负责把回调转到主线程。
     */
    interface Callback {
        /**
         * @param success {@code true} 表示进程已在运行（含「本来就在运行」）；{@code false} 表示没起来
         * @param message 可直接展示的中文说明（含 pid / 失败原因）
         */
        void onResult(boolean success, String message);
    }
}
