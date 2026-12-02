package com.ghostlock.app.manager

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One-shot worker in the **`:manager` process** that writes the app's own superuser entry
 * ([OwnRootGrant]) right after a successful run.
 *
 * Why a separate process instead of the main one: `libkernelsu.so` is handed the
 * `[ksu_driver]` descriptor when the process is created, and the main process existed
 * before the module was loaded (`docs/development/manager-module.md` §4c). The success path
 * therefore drops the old `:manager` process (which may well be a pre-load one) and starts
 * this service; Android creates a fresh process for it, which can talk to the kernel.
 *
 * It is started with a short delay after the kill ([start]) because
 * `ActivityManager.killBackgroundProcesses` is asynchronous: delivering the service into the
 * dying process would write nothing. A lost race is not fatal — the marker survives and
 * [ManagerActivity] retries when the surface opens.
 */
class RootGrantService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scope.launch {
            runCatching { OwnRootGrant.applyIfPending(this@RootGrantService) }
                .onFailure { Log.w(TAG, "own grant crashed: $it") }
            withContext(Dispatchers.Main) { stopSelf(startId) }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "GhostLockRootGrant"

        /**
         * Starts the worker. `startService` is allowed from the foreground activity that
         * reports the success; a refusal (background start restricted) leaves the marker in
         * place for the surface's retry, so it is reported, not thrown.
         */
        fun start(context: Context) {
            runCatching { context.startService(Intent(context, RootGrantService::class.java)) }
                .onFailure { Log.w(TAG, "cannot start the grant worker: $it") }
        }
    }
}
