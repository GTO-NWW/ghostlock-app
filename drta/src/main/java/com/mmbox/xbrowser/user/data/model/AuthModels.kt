package com.mmbox.xbrowser.user.data.model

import com.google.gson.annotations.SerializedName

data class LoginRequest(
    @SerializedName("email")
    val email: String,
    @SerializedName("password")
    val password: String,
    @SerializedName("timeZone")
    val timeZone: String
)

data class LoginData(
    val token: String? = null,
    val user: Any? = null
)

data class RegisterRequest(
    val email: String,
    val password: String,
    val nickName: String? = null,
    val code: String? = null,
    val inviteCode: String? = null,
    val deviceType: String
)

data class CodeRequest(
    val email: String? = null
)

data class CodeResponse(
    val token: String? = null,
    val user: Any? = null
)

data class ResetPasswordRequest(
    val email: String,
    val code: String,
    val password: String
)

data class ChangePasswordRequest(
    val oldPassword: String,
    val newPassword: String
)

data class MainData(
    val fuelBalance: Float? = null,
    val overallRecord: Float? = null,
    val todayEfficiency: Float? = null,
)
