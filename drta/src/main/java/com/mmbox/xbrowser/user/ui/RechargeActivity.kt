package com.mmbox.xbrowser.user.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.zxing.integration.android.IntentIntegrator
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import kotlinx.coroutines.launch
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import android.graphics.BitmapFactory
import android.view.View
import com.google.zxing.common.HybridBinarizer

class RechargeActivity : AppCompatActivity() {

    private lateinit var etCardKey: EditText
    private lateinit var btnActivate: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_recharge)

        findViewById<View>(R.id.btnBack).setOnClickListener {
            finish() // 关闭当前页面
        }

        etCardKey = findViewById(R.id.etCardKey)
        btnActivate = findViewById(R.id.btnActivate)

        // 激活按钮逻辑
        btnActivate.setOnClickListener {
            val code = etCardKey.text.toString().trim()
            handleActivation(code)
        }
        // 扫码逻辑
        findViewById<ImageView>(R.id.ivScan).setOnClickListener {
            val options = arrayOf(getString(R.string.choose_from_gallery), getString(R.string.scan))
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.choose_action)
                .setItems(options) { dialog, which: Int ->
                    when (which) {
                        0 -> openGallery()      // 对应 "相册选择"
                        1 -> startCameraScan()  // 对应 "相机扫码"
                    }
                }
                .show()
        }
    }

    private fun startCameraScan() {
        IntentIntegrator(this).apply {
            setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
            setPrompt(getString(R.string.scan_card_key_prompt))
            setCameraId(0)
            setBeepEnabled(true)
            setBarcodeImageEnabled(false)
            initiateScan()
        }
    }

    private val galleryLauncher = registerForActivityResult<String, android.net.Uri?>(
        ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        uri?.let { decodeImage(it) }
    }

    private fun openGallery() {
        // 限制只选择图片
        galleryLauncher.launch("image/*")
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        // 强制关闭软键盘
        currentFocus?.let {
            imm.hideSoftInputFromWindow(it.windowToken, 0)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
        if (result != null) {
            if (result.contents == null) {
                Toast.makeText(this, getString(R.string.scan_cancelled), Toast.LENGTH_LONG).show()
            } else {
                try {
                    var cardJson = org.json.JSONObject(result.contents)
                    if (cardJson.has("cardNumber")) {
                        val cardNumber = cardJson.getString("cardNumber")
                        etCardKey.setText(cardNumber)
                        Toast.makeText(this, getString(R.string.scan_success), Toast.LENGTH_SHORT).show()
//                        充值改为手动
//                        handleActivation(cardNumber)
                    } else {
                        Toast.makeText(this, getString(R.string.invalid_qr_code), Toast.LENGTH_LONG).show()
                    }
                } catch (e: org.json.JSONException) {
                    Toast.makeText(this, getString(R.string.scan_failed_invalid_qr), Toast.LENGTH_LONG).show()
                }
            }
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    private fun handleActivation(code: String) {
        if (code == "") {
            Toast.makeText(this, getString(R.string.card_key_required), Toast.LENGTH_SHORT)
        }
        // 校验, 暂时定义是小于 32 长度并且只能由大小写字母或者数字组成.
        if (code.length > 32 || !code.matches(Regex("^[A-Za-z0-9]+$"))) {
            Toast.makeText(this, getString(R.string.card_key_invalid), Toast.LENGTH_SHORT).show()
            return
        }

        // 开始激活时候禁用按钮 + 修改文字, 防抖处理, 避免一些煞...心急的用户多次点击.
        btnActivate.isEnabled = false
        btnActivate.text = getString(R.string.recharge_activating)
        btnActivate.setBackgroundColor(Color.GRAY)
        hideKeyboard()

        // 3. 发起请求
        lifecycleScope.launch {
            try {
                val repo = (application as App).consumerRepository
                val result = repo.activateCard(code)

                result.onSuccess { message ->
//                    showSuccessDialog(message)
                    val intent = Intent(this@RechargeActivity, RechargeSuccessActivity::class.java)
                    startActivity(intent)
                    finish()
                }.onFailure { e ->
                    if (e.message.toString().contains("被使用")) {
                        val intent = Intent(this@RechargeActivity, RechargeFailActivity::class.java)
                        startActivity(intent)
                        finish()
                    } else {
                        Toast.makeText(this@RechargeActivity, getString(R.string.recharge_failed_format, e.message), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(this@RechargeActivity, getString(R.string.system_error_format, e.message), Toast.LENGTH_LONG).show()
            }
            // 恢复按钮状态
            btnActivate.isEnabled = true
            btnActivate.text = getString(R.string.recharge_now)
            btnActivate.setBackgroundColor(Color.BLACK)
        }
    }

    private fun showSuccessDialog(message: String) {
        etCardKey.setText("")
        Toast.makeText(this, getString(R.string.recharge_success), Toast.LENGTH_LONG).show()
    }

    // 26.02.13 新要求,要求可以直接上传图片解码
    private fun decodeImage(uri: Uri) {
        try {
            val inputStream = contentResolver.openInputStream(uri)
            // --- 核心优化：先计算尺寸，避免 OOM 和解析失败 ---
            val options = BitmapFactory.Options()
            options.inJustDecodeBounds = true // 只读尺寸
            BitmapFactory.decodeStream(inputStream, null, options)

            // 如果图片宽度大于 1000 像素，就缩小一半
            options.inSampleSize = if (options.outWidth > 1000) 2 else 1
            options.inJustDecodeBounds = false // 真正开始读

            val newInputStream = contentResolver.openInputStream(uri)
            val bitmap = BitmapFactory.decodeStream(newInputStream, null, options)
            bitmap?.let { b ->
                val width = bitmap.width
                val height = bitmap.height
                val pixels = IntArray(width * height)

                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

                val source = com.google.zxing.RGBLuminanceSource(width, height, pixels)
                val bBitmap = com.google.zxing.BinaryBitmap(HybridBinarizer(source))

                val result = com.google.zxing.MultiFormatReader().decode(bBitmap)
                if (result != null && !result.text.isNullOrEmpty()) {
                    try {
                        var cardJson = org.json.JSONObject(result.text)
                        if (cardJson.has("cardNumber")) {
                            val cardNumber = cardJson.getString("cardNumber")
                            etCardKey.setText(cardNumber)
                            Toast.makeText(this, getString(R.string.scan_recognized), Toast.LENGTH_SHORT).show()
//                            handleActivation(cardNumber)
                        } else {
                            Toast.makeText(this, getString(R.string.invalid_qr_code), Toast.LENGTH_LONG).show()
                        }
                    } catch (e: org.json.JSONException) {
                        Toast.makeText(this, getString(R.string.qr_recognition_failed), Toast.LENGTH_LONG).show()
                    }
                } else {
                    Toast.makeText(this, getString(R.string.no_valid_qr_found), Toast.LENGTH_LONG).show()
                }
            } ?: run {
                Toast.makeText(this, getString(R.string.image_read_failed), Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.no_qr_in_image), Toast.LENGTH_LONG).show()
        }
    }
}
