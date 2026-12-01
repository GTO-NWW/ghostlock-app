package com.mmbox.xbrowser.user.data.model

data class MyGameAccountData(
    val totalAccount: Int,
    val bannedAccount: Int,
    val rows: List<MyGameAccountItem>
)

data class MyGameAccountItem(
    val id: Long,
    val nickName: String,
    val playerId: String,
    val platform: String,
    val platformName: String,
    val gameAccount: String,
    val avatarUrl: String?
)
