package com.mmbox.xbrowser.user.data.model

/**
 * eladmin 常见返回格式：{ "code": 200, "message": "...", "data": ... }
 * 不同版本字段可能略有差异，因此这里字段尽量宽松。
 */
data class ApiResponse<T>(
    val code: Int? = null,
    val message: String? = null,
    val msg: String? = null,
    val data: T? = null
) {
    fun messageOrNull(): String? = message ?: msg
}


