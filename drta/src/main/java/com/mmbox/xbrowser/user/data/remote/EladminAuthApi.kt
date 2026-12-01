package com.mmbox.xbrowser.user.data.remote

import com.mmbox.xbrowser.data.model.FuelRecordResponse
import com.mmbox.xbrowser.user.data.model.ActivateCardRequest
import com.mmbox.xbrowser.user.data.model.ApiResponse
import com.mmbox.xbrowser.user.data.model.BaseResponse
import com.mmbox.xbrowser.user.data.model.ChangePasswordRequest
import com.mmbox.xbrowser.user.data.model.CodeRequest
import com.mmbox.xbrowser.user.data.model.CodeResponse
import com.mmbox.xbrowser.user.data.model.GamePlatformRow
import com.mmbox.xbrowser.user.data.model.ListDataWrapper
import com.mmbox.xbrowser.user.data.model.LoginData
import com.mmbox.xbrowser.user.data.model.LoginRequest
import com.mmbox.xbrowser.user.data.model.PilotLineRow
import com.mmbox.xbrowser.user.data.model.RechargeRecordItem
import com.mmbox.xbrowser.user.data.model.RegisterRequest
import com.mmbox.xbrowser.user.data.model.ResetPasswordRequest
import com.mmbox.xbrowser.user.data.model.VersionInfo
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

interface EladminAuthApi {
    @POST("/api/consumer/login")
    suspend fun login(@Body body: LoginRequest): ApiResponse<LoginData>

    @POST("/api/consumer/register")
    suspend fun register(@Body body: RegisterRequest): ApiResponse<Any>

    @POST("/api/consumer/sendRegisterCode")
    suspend fun sendCode(@Body body: CodeRequest): ApiResponse<CodeResponse>

    @POST("/api/consumer/sendResetPasswordCode")
    suspend fun sendCodeWhenReset(@Body body: CodeRequest): ApiResponse<CodeResponse>

    @POST("/api/consumer/resetPassword")
    suspend fun resetPassword(@Body body: ResetPasswordRequest): ApiResponse<Any>

    @POST("/api/consumer/changePassword")
    suspend fun changePassword(@Body body: ChangePasswordRequest): ApiResponse<Any>

    @POST("/api/consumer/activateCard")
    suspend fun activateCard(@Body body: ActivateCardRequest): ApiResponse<Any>

    @POST("/api/consumer/cardActivationLog")
    suspend fun getRechargeHistory(@Body body: Map<String, String> = emptyMap()): BaseResponse<ListDataWrapper<List<RechargeRecordItem>>>

    @POST("/api/consumer/getFuelRecord")
    suspend fun getFuelRecords(
        @Body body: Map<String, @JvmSuppressWildcards Any> // 传 pageNum, pageSize, keyword
    ): BaseResponse<FuelRecordResponse>

    @POST("/api/consumer/getFuelRecordByTable")
    suspend fun getFuelRecordsByTable(
        @Body body: Map<String, @JvmSuppressWildcards Any>
    ): BaseResponse<Any>

    @POST("/api/consumer/getFuelRecordSum")
    suspend fun getFuelRecordSum(
        @Body body: Map<String, @JvmSuppressWildcards Any>
    ): ApiResponse<Any>

    @GET("/api/consumer/myGameAccount")
    suspend fun myGameAccountAll(): ApiResponse<Any>

    @GET("/api/consumer/myGameAccount/{platform}")
    suspend fun myGameAccountByPlatform(
        @Path("platform") platform: String
    ): ApiResponse<Any>

    @GET("api/consumer/home")
    suspend fun getMain(): ApiResponse<Any>

    @GET("/api/consumer/app/version")
    suspend fun getVersion(): ApiResponse<List<VersionInfo>>

    @GET("/api/consumer/getFuelBillingPolicies/{platform}")
    suspend fun getFuelBillingPolicies(
        @Path("platform") platform: String
    ): ApiResponse<Any>

    @PUT("/api/consumer/gameAccountBlocked/we_poker_js/{id}")
    suspend fun putAccountBlocked(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any>
    ): ApiResponse<Any>

    @GET("/api/consumer/getPilotLines")
    suspend fun getPilotLine(): ApiResponse<List<PilotLineRow>>

    @GET("/api/consumer/getGameEntrance")
    suspend fun getGameEntrance(
        @Header("Accept-Language") language: String
    ): ApiResponse<List<GamePlatformRow>>

    @GET("/api/consumer/banner/list")
    suspend fun getBannerList(): ResponseBody

    @POST("/api/consumer/banner/click")
    suspend fun clickBanner(
        @Body body: Map<String, @JvmSuppressWildcards Any>
    ): ApiResponse<Any>




}
