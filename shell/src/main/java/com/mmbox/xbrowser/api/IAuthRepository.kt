package com.mmbox.xbrowser.api

/**
 * Created by pugq on 11/29/26.
 */
interface IAuthRepository {
    fun login(email: String, password: String, callback: LoginCallback)

    suspend fun currentUserName(): String?
    suspend fun currentUserId(): String?

    suspend fun currentDeviceId(): String?

    fun appBundleId(): String?
    fun appVersionName(): String?

    fun appVersionCode(): Int?
    fun appDebug(): Boolean?


    fun currentUserName(callback: UserNameCallback);

}


fun interface UserNameCallback {
    fun onUserName(name: String?)
}

fun interface LoginCallback {
    fun onResult(success: Boolean, errorMessage: String?)
}