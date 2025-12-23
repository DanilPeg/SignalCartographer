package com.signalcartographer

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.hypot

class SignalMapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    data class SignalPoint(val x: Float, val y: Float, val rssi: Int)

    private val points = mutableListOf<SignalPoint>()
    private var heatmapBitmap: Bitmap? = null
    private var floorPlanBitmap: Bitmap? = null
    
    // Матрицы трансформации для Zoom/Pan
    private val worldMatrix = Matrix()
    private val inverseMatrix = Matrix()
    
    private var cursorX = -1f
    private var cursorY = -1f
    private var currentHeading = 0f

    // Настройки отрисовки
    private val heatmapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { 
        alpha = 180 
        isFilterBitmap = true 
    }
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.BLACK
        strokeWidth = 2f
    }
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.CYAN
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val directionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW
        strokeWidth = 8f
        strokeCap = Paint.Cap.ROUND
    }

    var onPointAdded: ((Float, Float) -> Unit)? = null

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            worldMatrix.postScale(detector.scaleFactor, detector.scaleFactor, detector.focusX, detector.focusY)
            invalidate()
            return true
        }
    })

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            worldMatrix.postTranslate(-distanceX, -distanceY)
            invalidate()
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val worldCoords = screenToWorld(e.x, e.y)
            onPointAdded?.invoke(worldCoords[0], worldCoords[1])
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            val worldCoords = screenToWorld(e.x, e.y)
            removePointNear(worldCoords[0], worldCoords[1])
        }
    })

    private fun screenToWorld(sx: Float, sy: Float): FloatArray {
        val pts = floatArrayOf(sx, sy)
        worldMatrix.invert(inverseMatrix)
        inverseMatrix.mapPoints(pts)
        return pts
    }

    private fun removePointNear(x: Float, y: Float) {
        val iterator = points.iterator()
        while (iterator.hasNext()) {
            val p = iterator.next()
            if (hypot(p.x - x, p.y - y) < 40f) { // Радиус удаления 40 "мировых" пикселей
                iterator.remove()
                invalidate()
                return
            }
        }
    }

    fun setFloorPlan(bitmap: Bitmap) {
        floorPlanBitmap = bitmap
        worldMatrix.reset()
        pointA = null
        pointB = null
        invalidate()
    }

    fun addPoint(x: Float, y: Float, rssi: Int) {
        // Проверка: не добавляем точку, если она слишком близко к предыдущей (ближе 20 пикселей)
        if (points.isNotEmpty()) {
            val last = points.last()
            val dist = hypot((x - last.x).toDouble(), (y - last.y).toDouble())
            if (dist < 20.0) return 
        }

        points.add(SignalPoint(x, y, rssi))
        invalidate()
    }

    fun setCurrentPointer(x: Float, y: Float, heading: Float) {
        cursorX = x
        cursorY = y
        currentHeading = heading
        invalidate()
    }

    fun clearPoints() {
        points.clear()
        heatmapBitmap = null
        pointA = null
        pointB = null
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        return true
    }

    // Точки калибровки
    var pointA: PointF? = null
        set(value) {
            field = value
            invalidate()
        }
    var pointB: PointF? = null
        set(value) {
            field = value
            invalidate()
        }
    private val calibPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textSize = 40f
        strokeWidth = 5f
        typeface = Typeface.DEFAULT_BOLD
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.save()
        canvas.concat(worldMatrix)

        // 1. План
        floorPlanBitmap?.let { canvas.drawBitmap(it, 0f, 0f, null) } ?: run {
            canvas.drawColor(Color.parseColor("#1A1A1A"))
        }

        // 2. Тепловая карта
        heatmapBitmap?.let {
            val dst = if (floorPlanBitmap != null) 
                RectF(0f, 0f, floorPlanBitmap!!.width.toFloat(), floorPlanBitmap!!.height.toFloat())
            else 
                RectF(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawBitmap(it, null, dst, heatmapPaint)
        }

        // 3. Точки калибровки
        pointA?.let {
            calibPaint.color = Color.MAGENTA
            canvas.drawCircle(it.x, it.y, 25f, calibPaint)
            canvas.drawText("START (A)", it.x + 35, it.y, calibPaint)
        }
        pointB?.let {
            calibPaint.color = Color.CYAN
            canvas.drawCircle(it.x, it.y, 25f, calibPaint)
            canvas.drawText("FINISH (B)", it.x + 35, it.y, calibPaint)
        }

        // 4. Точки замеров
        for (p in points) {
            markerPaint.color = rssiToColor(p.rssi)
            canvas.drawCircle(p.x, p.y, 15f, markerPaint)
            canvas.drawCircle(p.x, p.y, 15f, strokePaint)
        }

        // 5. Курсор
        if (cursorX != -1f) {
            canvas.drawCircle(cursorX, cursorY, 30f, cursorPaint)
            val arrowLen = 60f
            val dx = arrowLen * kotlin.math.sin(currentHeading)
            val dy = -arrowLen * kotlin.math.cos(currentHeading)
            canvas.drawLine(cursorX, cursorY, cursorX + dx.toFloat(), cursorY + dy.toFloat(), directionPaint)
        }

        canvas.restore()
    }

    private fun rssiToColor(rssi: Int): Int {
        val normalized = ((rssi + 90).coerceIn(0, 50) / 50.0).toFloat()
        return Color.HSVToColor(floatArrayOf(normalized * 120f, 0.8f, 0.9f))
    }

    fun updateHeatmap(bitmap: Bitmap?) {
        heatmapBitmap = bitmap
        invalidate()
    }

    fun getPoints() = points.toList()
}
