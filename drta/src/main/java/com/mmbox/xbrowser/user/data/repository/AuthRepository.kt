package com.mmbox.xbrowser.user.data.repository

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.BuildConfig
import com.mmbox.xbrowser.PreferenceUtil
import com.mmbox.xbrowser.api.IAuthRepository
import com.mmbox.xbrowser.api.LoginCallback
import com.mmbox.xbrowser.api.UserNameCallback
import com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore
import com.mmbox.xbrowser.user.data.local.TokenManager
import com.mmbox.xbrowser.user.data.model.ChangePasswordRequest
import com.mmbox.xbrowser.user.data.model.CodeRequest
import com.mmbox.xbrowser.user.data.model.LoginRequest
import com.mmbox.xbrowser.user.data.model.RegisterRequest
import com.mmbox.xbrowser.user.data.model.ResetPasswordRequest
import com.mmbox.xbrowser.user.data.remote.ApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject
import retrofit2.HttpException
import java.util.TimeZone

class AuthRepository(private val tokenManager: TokenManager) : IAuthRepository {
    private val api = ApiClient.createAuthApi(tokenManager)
    private val baseHandle = Base()

    fun getOKHttpClient(): OkHttpClient {
        return ApiClient.getClient()
    }

    fun getWebSocketClient(): OkHttpClient {
        return ApiClient.createWebSocketClient(tokenManager)
    }

    suspend fun getToken(): String? {
        val isExpired = tokenManager.isTokenExpired()
        val token = tokenManager.tokenFlow.first()
        if (!isExpired && !token.isNullOrBlank()) {
            registerStoredMixpanelUser()
            return tokenManager.tokenFlow.first()
        }
        tokenManager.clearToken()
        return null
    }

    //    suspend fun getToken(): String? = tokenManager.tokenFlow.first()
    suspend fun isTokenExpired(): Boolean = tokenManager.isTokenExpired()

    suspend fun trySilentLoginIfNeeded(): Result<Boolean> {
        return runCatching {
            val token = tokenManager.tokenFlow.first()
            val isExpired = tokenManager.isTokenExpired()
            if (!token.isNullOrBlank() && !isExpired) {
                registerStoredMixpanelUser()
                return@runCatching true
            }

            tokenManager.clearToken()
            val email = tokenManager.usernameFlow.first()
            val password = tokenManager.passwordFlow.first()
            if (email.isNullOrBlank() || password.isNullOrBlank()) {
                return@runCatching false
            }

            val loginReq = LoginRequest(
                email = email,
                password = password,
                timeZone = currentGmtTimeZone()
            )
            val resp = api.login(loginReq)
            val newToken = resp.data?.token
            if (newToken.isNullOrBlank()) {
                return@runCatching false
            }

            tokenManager.setToken(newToken)
            tokenManager.saveCredentials(email, password)

            val userJson = gson.toJsonTree(resp.data?.user)
            val userObject = userJson.asJsonObjectOrNull()
            val userId = stableUserId(userObject)
            val nickName = userJson.asJsonObjectOrNull()?.getStringSafe("nickName")
                ?: userJson.asJsonObjectOrNull()?.getStringSafe("nickname")
                ?: userJson.asJsonObjectOrNull()?.getStringSafe("name")
            val bindAccount = userJson.asJsonObjectOrNull()?.getStringSafe("email")
                ?: userJson.asJsonObjectOrNull()?.getStringSafe("account")
                ?: userJson.asJsonObjectOrNull()?.getStringSafe("username")
                ?: email
            tokenManager.saveProfile(userId, bindAccount, nickName)
            registerMixpanelUser(userId, bindAccount, nickName)
            true
        }
    }


    suspend fun login(email: String, password: String): Result<Unit> {
        return runCatching {
            val loginReq = LoginRequest(
                email = email,
                password = password,
                timeZone = currentGmtTimeZone()
            )
            val resp = try {
                api.login(loginReq)
            } catch (e: HttpException) {
                val serverMessage = parseHttpErrorMessage(e)
                throw IllegalStateException(serverMessage ?: "登录失败")
            }
            val token = resp.data?.token
            if (token.isNullOrBlank()) {
                throw IllegalStateException(resp.messageOrNull() ?: "登录失败：未返回 token")
            }
            tokenManager.setToken(token)
            tokenManager.saveCredentials(email, password)

            val userJson = gson.toJsonTree(resp.data?.user)
            val userObject = userJson.asJsonObjectOrNull()
            val userId = stableUserId(userObject)
            val nickName = userJson.asJsonObjectOrNull()?.getStringSafe("nickName")
                ?: userJson.asJsonObjectOrNull()?.getStringSafe("nickname")
                ?: userJson.asJsonObjectOrNull()?.getStringSafe("name")
            val bindAccount = userJson.asJsonObjectOrNull()?.getStringSafe("email")
                ?: userJson.asJsonObjectOrNull()?.getStringSafe("account")
                ?: userJson.asJsonObjectOrNull()?.getStringSafe("username")
                ?: email
            tokenManager.saveProfile(userId, bindAccount, nickName)
            registerMixpanelUser(userId, bindAccount, nickName)
        }
    }

    suspend fun sendCode(email: String? = null): Result<Unit> {
        return runCatching {
            val resp = api.sendCode(CodeRequest(email = email))
            val ok = baseHandle.isOK(resp)
            if (!ok) {
                throw IllegalStateException(resp.messageOrNull() ?: "发送验证码失败")
            }
        }
    }

    suspend fun sendCodeWhenReset(email: String? = null): Result<Unit> {
        return runCatching {
            val resp = api.sendCodeWhenReset(CodeRequest(email = email))
            val ok = baseHandle.isOK(resp)
            if (!ok) {
                throw IllegalStateException(resp.messageOrNull() ?: "发送验证码失败")
            }
        }
    }


    suspend fun register(
        email: String,
        password: String,
        nickName: String? = null,
        code: String? = null,
        inviteCode: String? = null
    ): Result<Unit> {
        return runCatching {
            val resp = api.register(
                RegisterRequest(
                    email = email,
                    password = password,
                    nickName = nickName,
                    code = code,
                    inviteCode = inviteCode,
                    deviceType = "Android"
                )
            )
            val ok = baseHandle.isOK(resp)
            if (!ok) {
                throw IllegalStateException(resp.messageOrNull() ?: "注册失败")
            }
        }
    }

    suspend fun resetPassword(
        email: String,
        code: String,
        password: String
    ): Result<Unit> {
        return runCatching {
            val resp = api.resetPassword(
                ResetPasswordRequest(
                    email = email,
                    code = code,
                    password = password
                )
            )
            val ok = baseHandle.isOK(resp)
            if (!ok) {
                throw IllegalStateException(resp.messageOrNull() ?: "重置密码失败")
            }
        }
    }

    suspend fun changePassword(
        oldPassword: String,
        newPassword: String
    ): Result<Unit> {
        return runCatching {
            val resp = api.changePassword(
                ChangePasswordRequest(
                    oldPassword = oldPassword,
                    newPassword = newPassword
                )
            )
            val ok = baseHandle.isOK(resp)
            if (!ok) {
                throw IllegalStateException(resp.messageOrNull() ?: "修改密码失败")
            }
        }
    }

    suspend fun logout(): Result<Unit> {
//        tokenManager.setToken(null)
        return runCatching {
            tokenManager.clearToken()
            tokenManager.clearCredentials()
            App.mixpanel(tokenManager.context).reset()
            PilotApiBaseUrlStore.clearSavedPilotBaseUrl()
        }
    }

    private val gson = Gson()

    private fun JsonElement?.asJsonObjectOrNull(): JsonObject? {
        if (this == null || this.isJsonNull || !this.isJsonObject) return null
        return this.asJsonObject
    }

    private fun JsonObject.getStringSafe(name: String): String? {
        val value = get(name) ?: return null
        if (value.isJsonNull) return null
        return runCatching { value.asString }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun stableUserId(userObject: JsonObject?): String? {
        return userObject?.getStringSafe("id")
            ?: userObject?.getStringSafe("userId")
            ?: userObject?.getStringSafe("consumerId")
            ?: userObject?.getStringSafe("uid")
    }

    private fun registerMixpanelUser(userId: String?, email: String?, nickName: String?) {
        val mixpanel = App.mixpanel(tokenManager.context)
        if (!userId.isNullOrBlank()) {
            mixpanel.identify(userId)
        }
        val properties = mutableMapOf<String, Any>()
        if (!userId.isNullOrBlank()) {
            properties["user_id"] = userId
        }
        if (!email.isNullOrBlank()) {
            properties["email"] = email
        }
        if (!nickName.isNullOrBlank()) {
            properties["nick_name"] = nickName
        }
        if (properties.isNotEmpty()) {
            mixpanel.registerSuperProperties(JSONObject(properties))
        }
    }

    private suspend fun registerStoredMixpanelUser() {
        registerMixpanelUser(
            tokenManager.userIdFlow.first(),
            tokenManager.profileEmailFlow.first(),
            tokenManager.nickNameFlow.first()
        )
    }

    private fun parseHttpErrorMessage(e: HttpException): String? {
        val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull().orEmpty()
        if (body.isBlank()) return null
        val parsed = runCatching { JsonParser().parse(body) }.getOrNull() ?: return null
        if (!parsed.isJsonObject) return null
        val obj = parsed.asJsonObject

        val message = obj.get("message")?.takeUnless { it.isJsonNull }?.asString?.trim()
        if (!message.isNullOrEmpty()) return message

        val msg = obj.get("msg")?.takeUnless { it.isJsonNull }?.asString?.trim()
        if (!msg.isNullOrEmpty()) return msg

        return null
    }

    private fun currentGmtTimeZone(): String {
        val offsetMillis = TimeZone.getDefault().getOffset(System.currentTimeMillis())
        val totalMinutes = offsetMillis / 60000
        val sign = if (totalMinutes >= 0) "+" else "-"
        val absMinutes = kotlin.math.abs(totalMinutes)
        val hours = absMinutes / 60
        val minutes = absMinutes % 60
        return String.format("GMT%s%02d:%02d", sign, hours, minutes)
    }

    override fun login(
        email: String,
        password: String,
        callback: LoginCallback
    ) {

    }

    override suspend fun currentUserName(): String? {
        return tokenManager.currentUserName()
    }

    override suspend fun currentUserId(): String? {
        return tokenManager.currentUserId()
    }

    override suspend fun currentDeviceId(): String? {
        return PreferenceUtil.instance().getAndroidId()
    }

    override fun appBundleId(): String? {
        /* 库的 BuildConfig 只有 LIBRARY_PACKAGE_NAME（= namespace），不是宿主 applicationId；
         * 宿主的 applicationId 仍可被 -PappId= 覆盖，所以取运行期包名。 */
        return tokenManager.context.packageName
    }

    override fun appVersionName(): String? {
        return BuildConfig.VERSION_NAME
    }

    override fun appVersionCode(): Int? {
        return BuildConfig.VERSION_CODE
    }

    override fun appDebug(): Boolean? {
        return BuildConfig.DEBUG
    }

    override fun currentUserName(callback: UserNameCallback) {
        CoroutineScope(Dispatchers.IO).launch {
            val name = tokenManager.currentUserName()
            withContext(Dispatchers.Main) {
                callback.onUserName(name)
            }
        }
    }
}
