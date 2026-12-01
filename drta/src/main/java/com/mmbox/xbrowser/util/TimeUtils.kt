package com.mmbox.xbrowser.util

import java.text.SimpleDateFormat
import java.util.*

object TimeUtils {
    // 将 2019-08-24T14:15:22Z 转换为 2026-02-08 13:25
    fun formatServerTime(serverTime: String?): String {
        if (serverTime.isNullOrEmpty()) return ""
        return try {
            // 注意：服务器通常是 UTC 格式
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.getDefault())
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            val date = sdf.parse(serverTime)

            val targetSdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            targetSdf.format(date!!)
        } catch (e: Exception) {
            serverTime // 转换失败就显示原样
        }
    }
}