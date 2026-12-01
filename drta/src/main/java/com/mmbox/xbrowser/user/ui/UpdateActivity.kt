package com.mmbox.xbrowser.user.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

/**
 * 热更新页面 Activity
 */
class UpdateActivity : AppCompatActivity() {

    private val apkUrl = "https://up.drta.ai/apk/lastest.apk"
    private val REQUEST_CODE_INSTALL = 1001

    // 用于记录远程版本号，拼接文件名使用
    private var remoteVersionName = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.dialog_update)

        initView()
        checkVersion()
    }

    private fun initView() {
        findViewById<ImageView>(R.id.ivClose).setOnClickListener {
            finish()
        }
        findViewById<Button>(R.id.btnUpdate).setOnClickListener {
            startDownload()
        }
    }

    /**
     * 第一步：检测版本并显示内容
     */
    private fun checkVersion() {
        lifecycleScope.launch(Dispatchers.IO) {
            val repository = (application as App).consumerRepository
            repository.getAppVersion().onSuccess { versionInfo ->
                remoteVersionName = versionInfo.version.orEmpty()
                val remoteVersionCode = remoteVersionName.replace(".", "").toIntOrNull() ?: 0
                val localVersionCode = getAppVersionCode()
                val detailText = versionInfo.detail
                    ?.takeIf { it.isNotEmpty() }
                    ?.joinToString("\n")
                    ?: getString(R.string.default_update_description)

                withContext(Dispatchers.Main) {
                    val layoutUpdateInfo = findViewById<LinearLayout>(R.id.layoutUpdateInfo)
                    val btnUpdate = findViewById<Button>(R.id.btnUpdate)
                    val tvNoUpdateTip = findViewById<TextView>(R.id.tvNoUpdateTip)
                    val tvUpdateVersion = findViewById<TextView>(R.id.tvUpdateVersion)

                    if (remoteVersionCode > localVersionCode) {
                        tvUpdateVersion.visibility = View.VISIBLE
                        tvUpdateVersion.text = "V$remoteVersionName"
                        findViewById<TextView>(R.id.tvUpdateContent).text = detailText

                        layoutUpdateInfo.visibility = View.VISIBLE
                        btnUpdate.visibility = View.VISIBLE
                        tvNoUpdateTip.visibility = View.GONE
                    } else {
                        tvUpdateVersion.visibility = View.GONE
                        layoutUpdateInfo.visibility = View.GONE
                        btnUpdate.visibility = View.GONE
                        tvNoUpdateTip.visibility = View.VISIBLE
                    }
                }
            }
        }
    }

    /**
     * 第二步：开始下载，文件名为 drta_版本号.apk
     */
    private fun startDownload() {
        val btnUpdate = findViewById<Button>(R.id.btnUpdate)
        val layoutProgress = findViewById<LinearLayout>(R.id.layoutDownloadProgress)
        val pbUpdate = findViewById<ProgressBar>(R.id.pbUpdate)
        val tvProgressText = findViewById<TextView>(R.id.tvProgressText)

        btnUpdate.visibility = View.GONE
        layoutProgress.visibility = View.VISIBLE

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val client = OkHttpClient()
                val request = Request.Builder().url(apkUrl).build()
                val response = client.newCall(request).execute()
                val body = response.body ?: throw Exception("下载内容为空")

                // 动态文件名：drta_3.01.00.apk
                val fileName = "drta_$remoteVersionName.apk"
                val apkFile = File(externalCacheDir, fileName)

                val inputStream = body.byteStream()
                val outputStream = FileOutputStream(apkFile)

                val totalBytes = body.contentLength()
                val buffer = ByteArray(8192)
                var bytesRead: Int
                var totalRead: Long = 0

                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                    outputStream.write(buffer, 0, bytesRead)
                    totalRead += bytesRead

                    if (totalBytes > 0) {
                        val progress = (totalRead * 100 / totalBytes).toInt()
                        withContext(Dispatchers.Main) {
                            pbUpdate.progress = progress
                            tvProgressText.text = getString(R.string.download_progress, progress)
                        }
                    }
                }
                outputStream.flush()
                outputStream.close()
                inputStream.close()

                withContext(Dispatchers.Main) {
                    checkInstallPermissionAndInstall(apkFile)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@UpdateActivity, getString(R.string.download_failed), Toast.LENGTH_SHORT).show()
                    btnUpdate.visibility = View.VISIBLE
                    layoutProgress.visibility = View.GONE
                }
            }
        }
    }

    /**
     * 权限检查
     */
    private fun checkInstallPermissionAndInstall(apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!packageManager.canRequestPackageInstalls()) {
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                intent.data = Uri.parse("package:$packageName")
                startActivityForResult(intent, REQUEST_CODE_INSTALL)
                return
            }
        }
        installApk(apkFile)
    }

    /**
     * 处理设置页面返回
     */
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CODE_INSTALL) {
            // 同样使用动态文件名进行查找
            val fileName = "drta_$remoteVersionName.apk"
            val apkFile = File(externalCacheDir, fileName)
            if (apkFile.exists()) {
                checkInstallPermissionAndInstall(apkFile)
            }
        }
    }

    /**
     * 执行安装
     */
    private fun installApk(file: File) {
        val intent = Intent(Intent.ACTION_VIEW)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val contentUri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.setDataAndType(contentUri, "application/vnd.android.package-archive")
        } else {
            intent.setDataAndType(Uri.fromFile(file), "application/vnd.android.package-archive")
        }
        startActivity(intent)
    }

    private fun getAppVersionCode(): Int {
        return try {
            val packageInfo = packageManager.getPackageInfo(packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode
            }
        } catch (e: Exception) {
            0
        }
    }
}
