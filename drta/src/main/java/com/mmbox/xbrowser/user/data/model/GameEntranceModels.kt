package com.mmbox.xbrowser.user.data.model

/**
 * getPilotLines 单条 data 元素。
 */
data class GamePlatformRow(
    val platform: String? = null,
    val platformName: String? = null,
    val entrance: List<Map<String, String>>? = null
)

/**
 * 展平后用于 UI 的一条线路。
 */
data class GameLineItem(
    val baseUrl: String,
    val displayTitle: String,
    val platform: String,
    val platformName: String
) {
    constructor() : this("", "", "", "")
}
