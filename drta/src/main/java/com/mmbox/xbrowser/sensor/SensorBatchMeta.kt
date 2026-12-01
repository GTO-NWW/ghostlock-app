package com.mmbox.xbrowser.sensor

data class SensorBatchMeta(
    val fileName: String,
    val brand: String,
    val model: String,
    val startAtMillis: Long,
    val endAtMillis: Long = 0L,
    val sampleCount: Int = 0,
    val failureCount: Int = 0
) {
    fun durationSeconds(nowMillis: Long = System.currentTimeMillis()): Int {
        val end = if (endAtMillis > 0L) endAtMillis else nowMillis
        val durationMs = (end - startAtMillis).coerceAtLeast(0L)
        return ((durationMs / 1000L).toInt()).coerceAtLeast(1)
    }
}
