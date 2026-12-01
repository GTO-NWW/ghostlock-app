package com.kmxs.reader.sdk

import android.app.Application
import android.os.Build
import com.kmxs.reader.ShellApp
import com.tencent.shiply.integration.ShiplyIntegrationHelper
import com.tencent.shiply.integration.ShiplyIntegrationHelper.getRdeliveryInstance
import com.tencent.shiply.integration.ShiplyParams
import com.tencent.upgrade.bean.UpgradeConfig
import com.tencent.upgrade.core.UpgradeManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch


/**
 * Created by pugq on 10/16/26.
 */
class Shiply {

    companion object {
        const val APP_ID = "60c710b4c9"
        const val APP_KEY = "4b58fb38-5312-47da-943a-94889dfc60e2"
        suspend fun setup(app: Application) {
            val userId =  ShellApp.instance().authRepository.currentUserId() ?: ""
            val deviceId =  ShellApp.instance().authRepository.currentDeviceId() ?: ""
            val bundleID =ShellApp.instance().authRepository.appBundleId() ?: "" // 宿主的 app 包名
            val isDebugPackage = ShellApp.instance().authRepository.appDebug() ?: false
            val versionName  = ShellApp.instance().authRepository.appVersionName() ?: ""
            val shiplyParams = ShiplyParams.Builder()
                .appId(APP_ID)
                .appKey(APP_KEY)
                .userId(userId)
                .deviceId(deviceId)
                .hostAppVersion(versionName) // 宿主的 app 版本
                .isDebugPackage(isDebugPackage)
                .devModel(Build.MODEL)
                .devManufacturer(Build.MANUFACTURER)
                .androidSystemVersion(Build.VERSION.SDK_INT.toString()) //                .logImpl(new CustomLogger()) // 自定义日志实现，建议对接到业务方自己的日志接口
                .build()

            // 初始化ShiplyPro SDK，统一接入时必须调用
            ShiplyIntegrationHelper.initialize(app, shiplyParams)

            // 初始化配置开关SDK，使用配置开关时必须调用
            getRdeliveryInstance()


            val builder: UpgradeConfig.Builder = UpgradeConfig.Builder()
            builder.appId(APP_ID)
                .appKey(APP_KEY)
                .userId(userId)
                .isDebugPackage(isDebugPackage)
                .devModel(Build.MODEL)
                .devManufacturer(Build.MANUFACTURER)

            val config = builder.build()
            UpgradeManager.getInstance().init(app, config)
            checkupdate(false)
        }

        fun setupAsync(app: Application) {
            CoroutineScope(Dispatchers.IO).launch {
                setup(app)
            }
        }

        fun checkupdate(manual: Boolean) {
            UpgradeManager.getInstance().checkUpgrade(manual, null, ShiplyUpgradeReqCallback(manual))
        }
    }

}