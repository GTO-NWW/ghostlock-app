package com.yhpl.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.mmbox.xbrowser.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 启动页：APK 唯一的 LAUNCHER，只做「读本地 token → 选目标页」一件事。
 *
 * 路由规则与 [EntranceActivity.openDRTA] 相同（同一个 [App] 仓库、同一个判定）：
 * token 为空 → 登录页；token 非空 → DRTA 首页。启动链路因此多了一层宿主自己的页面，
 * 而不再依赖业务库里的启动页或测试入口。
 *
 * - token 读取是 `suspend`（`AuthRepository.getToken()` 走 `tokenFlow.first()`），这里用
 *   [lifecycleScope] 放到 IO 线程读，读完回主线程再 `startActivity`：页面秒开，主线程不等
 *   磁盘里的 token。`lifecycleScope` 在 Activity 销毁时自动取消，读 token 期间退出不会泄漏。
 * - 目标是显式组件、按类名启动（与 [EntranceActivity] 一致）：类找不到时提示而不是崩溃。
 * - 启动后 `finish()`，登录页/首页按返回不会回到启动页。
 * - 全屏（edge-to-edge）：启动页背景铺满整块屏幕（含状态栏/导航栏/刘海区），只有内容按
 *   `safeDrawing` 内边距避让系统栏。状态栏/导航栏全透明并保留系统栏显示，图标用浅色
 *   （白）——启动页底色是深色 `#101418`，深色图标在上面看不见。
 */
class SplashActivity : ComponentActivity() {

    companion object {
        private const val LOGIN_ACTIVITY = "com.mmbox.xbrowser.user.ui.LoginActivity"
        private const val DRTA_MAIN_ACTIVITY = "com.mmbox.xbrowser.user.ui.DRTAMainActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 全屏：内容延伸到系统栏之后，系统栏本身透明；`SystemBarStyle.dark(scrim)` 表示
        // 「深色背景条 + 浅色图标」，与启动页深色底色一致。
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent { SplashScreen() }
        route()
    }

    /** 读 token 决定去登录页还是首页；任何读失败都按「未登录」处理。 */
    private fun route() {
        lifecycleScope.launch {
            val token = withContext(Dispatchers.IO) {
                runCatching { App.instance().authRepository?.getToken() }.getOrNull()
            }
            if (token.isNullOrBlank()) {
                open(LOGIN_ACTIVITY, "DRTA登录页")
            } else {
                open(DRTA_MAIN_ACTIVITY, "DRTA首页")
            }
        }
    }

    /** 显式组件 + 失败提示，成功后关闭自己。 */
    private fun open(componentName: String, label: String) {
        val intent = Intent().apply { setClassName(packageName, componentName) }
        try {
            startActivity(intent)
            finish()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "未找到 $label ($componentName)", Toast.LENGTH_LONG).show()
            finish()
        }
    }
}

/**
 * 启动画面：图标 + 应用名 + 一条呼吸中的进度条。
 *
 * 只用 foundation（与 [EntranceActivity] 的 HarnessScreen 同一套依赖），不引入 material3；
 * 唯一的文案是 `:app` 资源里的 `app_name`。
 *
 * 分层：`background` 写在 `safeDrawingPadding` 之前，所以底色铺满全屏，只有子内容避让
 * 状态栏/导航栏/刘海（屏幕更矮或横屏时内容仍在安全区内居中）。
 */
@Composable
private fun SplashScreen() {
    val transition = rememberInfiniteTransition(label = "splash")
    val progressAlpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900), RepeatMode.Reverse),
        label = "splashProgress",
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101418))
            .safeDrawingPadding(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher),
            contentDescription = null,
            modifier = Modifier.size(96.dp),
        )
        Spacer(modifier = Modifier.height(20.dp))
        BasicText(
            text = stringResource(R.string.app_name),
            style = TextStyle(
                color = Color(0xFFF2F4F8),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Spacer(modifier = Modifier.height(28.dp))
        Box(
            modifier = Modifier
                .width(120.dp)
                .height(3.dp)
                .background(Color(0x33FFFFFF), RoundedCornerShape(2.dp)),
        ) {
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .height(3.dp)
                    .graphicsLayer { alpha = progressAlpha }
                    .background(Color(0xFF1F6FEB), RoundedCornerShape(2.dp)),
            )
        }
    }
}
