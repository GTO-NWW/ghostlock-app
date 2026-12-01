package com.mmbox.xbrowser.user.data.model

data class VersionInfo(
    val version: String? = null,
    val detail: List<String>? = null,
    val versionCode: Int? = null,
    val downloadUrl: String? = null,
    val content: String? = null,
    val forceUpdate: Boolean = false
)
