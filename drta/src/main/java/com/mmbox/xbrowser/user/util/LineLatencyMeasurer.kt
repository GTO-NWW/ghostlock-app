package com.mmbox.xbrowser.user.util

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object LineLatencyMeasurer {

    private val pingClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * 对根地址发起 GET 并返回耗时（毫秒），失败返回 null。
     */
    suspend fun measureLatencyMs(baseUrl: String): Long? = withContext(Dispatchers.IO) {
        val root = baseUrl.trim().trimEnd('/')
        if (root.isEmpty()) return@withContext null
        val url = "$root/"
        val request = Request.Builder().url(url).get().build()
        try {
            val t0 = SystemClock.elapsedRealtime()
            pingClient.newCall(request).execute().use {
                val ms = SystemClock.elapsedRealtime() - t0
                if (it.code in 200..499) ms else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
