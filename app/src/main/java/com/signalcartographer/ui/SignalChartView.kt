package com.signalcartographer.ui

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View

/**
 * Виджет для отображения графика уровня сигнала в реальном времени
 */
class SignalChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val history = mutableListOf<Int>()
    private val maxHistorySize = 50
    
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00FF00") // Ярко-зеленый
        strokeWidth = 6f
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3300FF00") // Полупрозрачный зеленый
        style = Paint.Style.FILL
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22FFFFFF")
        strokeWidth = 2f
    }

    fun addValue(value: Int) {
        history.add(value)
        if (history.size > maxHistorySize) history.removeAt(0)
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (history.size < 2) return

        val w = width.toFloat()
        val h = height.toFloat()
        val stepX = w / (maxHistorySize - 1)

        // Рисуем сетку
        for (i in 1..4) {
            val y = h * i / 5
            canvas.drawLine(0f, y, w, y, gridPaint)
        }

        val path = Path()
        val fillPath = Path()
        
        fillPath.moveTo(0f, h)

        for (i in history.indices) {
            val normalized = (history[i] + 90).coerceIn(0, 50) / 50f
            val x = i * stepX
            val y = h - (normalized * h * 0.8f) - (h * 0.1f) // Отступы сверху и снизу

            if (i == 0) {
                path.moveTo(x, y)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }

        fillPath.lineTo((history.size - 1) * stepX, h)
        fillPath.close()

        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(path, linePaint)
    }
}

