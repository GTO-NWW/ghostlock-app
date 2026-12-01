package com.mmbox.xbrowser.user.data.model

data class BaseResponse<T>(
    val traceId: String?,
    val message: String?,
    val code: Int,
    val data: T?
){
    fun messageOrNull(): String? = message ?: null
    fun dataOrNull(): T? = data
}

data class ListDataWrapper<T>(
    val rows: T,
    val total: Int? = 0
)