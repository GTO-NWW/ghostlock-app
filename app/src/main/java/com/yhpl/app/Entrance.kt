package com.yhpl.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mmbox.xbrowser.App
import kotlinx.coroutines.runBlocking

/**
 * Instrumented-test harness entry point.
 *
 * It lives in the androidTest source set, so nothing of it reaches a release APK: it
 * only exists to reach the two surfaces from inside the test APK
 * (`<applicationId>.test`). Launched by [MainActivitySmokeTest] or manually with
 * `adb shell am start -n <applicationId>.test/com.yhpl.app.MainActivity`.
 */
class EntranceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HarnessScreen(
                onOpenGhostLock = {
                    launch("com.ghostlock.app.ui.GhostlockMainActivity", "GhostLock 主界面")
                },
                onOpenDRTA = {
                    openDRTA()
                },
                onOpenShell = {
                    launch("com.kmxs.reader.ShellMainActivity", "Shell")
                },
            )
        }
    }

    /** Both targets are explicit components; a missing class is reported instead of crashing. */
    private fun launch(componentName: String, label: String) {
        val intent = Intent().apply {
            setClassName(packageName, componentName)
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "未找到 $label ($componentName)", Toast.LENGTH_LONG).show()
        }
    }

    private fun openDRTA() {
        runBlocking {
            val token = App.instance().authRepository?.getToken() ?: ""
            if (token.isNullOrBlank()) {
                launch("com.mmbox.xbrowser.user.ui.LoginActivity", "DRTA入口")
                return@runBlocking
            }
            launch("com.mmbox.xbrowser.user.ui.DRTAMainActivity", "DRTA入口")
        }
    }
}

@Composable
private fun HarnessScreen(
    onOpenGhostLock: () -> Unit,
    onOpenDRTA: () -> Unit,
    onOpenShell: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101418))
            .systemBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            text = "GhostLock 测试入口",
            style = TextStyle(
                color = Color(0xFFF2F4F8),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            ),
        )
        BasicText(
            text = "选择要打开的界面",
            style = TextStyle(color = Color(0xFF9AA4B2), fontSize = 14.sp),
        )
        HarnessButton(text = "GhostLock 主界面", onClick = onOpenGhostLock)
        HarnessButton(text = "DRTA 入口", onClick = onOpenDRTA)
        HarnessButton(text = "Shell 入口", onClick = onOpenShell)
    }
}

@Composable
private fun HarnessButton(text: String, onClick: () -> Unit) {
    BasicText(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF1F6FEB), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        style = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium),
    )
}
