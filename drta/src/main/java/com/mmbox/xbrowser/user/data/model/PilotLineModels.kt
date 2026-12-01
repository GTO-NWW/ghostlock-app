package com.mmbox.xbrowser.user.data.model

/**
 * getPilotLines 单条 data 元素。
 */
data class PilotLineRow(
    val host: String? = null,
    val protocols: List<String>? = null,
)

/**
 * 展平后用于 UI 的一条线路。
 */
data class PilotLineItem(
    val baseUrl: String,
    var baseWsUrl: String,
    val displayTitle: String,
)
