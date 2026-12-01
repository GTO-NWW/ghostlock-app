package com.kmxs.reader.sdk

import android.widget.Toast
import com.kmxs.reader.ShellApp
import com.tencent.upgrade.core.UpgradeReqCallbackForUserManualCheck

/**
 * Created by pugq on 10/16/26.
 */
class ShiplyUpgradeReqCallback(val manual: Boolean) : UpgradeReqCallbackForUserManualCheck() {
    override fun onFail(p0: Int, p1: String?) {
        super.onFail(p0, p1)
        if (!manual){
            return
        }
        val msg = p1 ?: "更新失败"
        Toast.makeText(ShellApp.context(), msg, Toast.LENGTH_SHORT).show()
    }

    override fun onReceivedNoStrategy() {
        super.onReceivedNoStrategy()
        if (!manual){
            return
        }
        Toast.makeText(ShellApp.context(), "暂无更新", Toast.LENGTH_SHORT).show()
    }
}