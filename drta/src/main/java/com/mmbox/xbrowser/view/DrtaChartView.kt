package com.mmbox.xbrowser.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * 战绩趋势折线：按累计战绩绘制金色折线，下方填充渐变。
 * 少于两个数据点时不绘制内容。
 */
class DrtaChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#D6B778")
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = Color.parseColor("#303030")
        pathEffect = android.graphics.DashPathEffect(
            floatArrayOf(3f * density, 5f * density), 0f
        )
    }
    private val linePath = Path()
    private val fillPath = Path()

    private var values: FloatArray = FloatArray(0)

    fun setValues(series: List<Float>) {
        values = series.toFloatArray()
        invalidate()
    }

    fun clear() {
        values = FloatArray(0)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) {
            return
        }

        val chartTop = 6f * density
        val chartBottom = h - 4f * density
        val chartHeight = chartBottom - chartTop
        if (chartHeight <= 0f) {
            return
        }

        canvas.drawLine(0f, chartTop + chartHeight / 2f, w, chartTop + chartHeight / 2f, gridPaint)

        if (values.size < 2) {
            return
        }

        var min = values.min()
        var max = values.max()
        if (max - min < 1f) {
            min -= 1f
            max += 1f
        }
        val range = max - min

        linePath.reset()
        fillPath.reset()
        val stepX = w / (values.size - 1)
        values.forEachIndexed { index, value ->
            val x = stepX * index
            val ratio = (value - min) / range
            val y = chartBottom - ratio * chartHeight
            if (index == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, chartBottom)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, chartBottom)
        fillPath.close()

        fillPaint.shader = LinearGradient(
            0f, chartTop, 0f, chartBottom,
            Color.parseColor("#40D6B778"),
            Color.parseColor("#00D6B778"),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(linePath, strokePaint)
    }
}
