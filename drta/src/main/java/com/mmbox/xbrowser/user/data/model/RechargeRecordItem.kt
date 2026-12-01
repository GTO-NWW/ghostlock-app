package com.mmbox.xbrowser.user.data.model

data class RechargeRecordItem(
    val id: Int,
    val type: String,
    val amount: Int,
    val activateCode: String,
    val activateTime: String,
    val channel: String
)