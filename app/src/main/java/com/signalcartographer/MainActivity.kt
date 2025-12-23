package com.signalcartographer

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.result.contract.ActivityResultContracts
import android.net.wifi.WifiManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.signalcartographer.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Random

class MainActivity : AppCompatActivity(), SensorEventListener {
    
    private lateinit var binding: ActivityMainBinding
    private lateinit var wifiManager: WifiManager
    private lateinit var sensorManager: SensorManager
    
    private var stepSensor: Sensor? = null
    private var rotationSensor: Sensor? = null
    private var accelSensor: Sensor? = null
    
    private var currentYaw = 0f
    private var isAutoMapping = false
    private var lastX = 0f
    private var lastY = 0f
    private var stepsTaken = 0
    
    // Переменные для калибровки масштаба
    private var isCalibrating = false
    private var calibStartPoint: Pair<Float, Float>? = null
    private var calibEndPoint: Pair<Float, Float>? = null
    private var calibStepCount = 0
    private var customStepScale = 35f // По умолчанию 35 пикселей на шаг
    private var angleOffset = 0f // Смещение компаса относительно плана
    private var walkYawHistory = mutableListOf<Float>() // История направлений во время калибровки

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            val bitmap = MediaStore.Images.Media.getBitmap(contentResolver, it)
            binding.signalMapView.setFloorPlan(bitmap)
            angleOffset = 0f // Сброс калибровки для нового плана
            customStepScale = 35f
            showCalibrationDialog()
        }
    }

    private fun showCalibrationDialog() {
        Toast.makeText(this, "План загружен! Нажмите на карте точку А (старт) и Б (финиш) для калибровки масштаба", Toast.LENGTH_LONG).show()
        isCalibrating = true
        calibStartPoint = null
        calibEndPoint = null
    }

    private fun finishCalibration() {
        if (calibStartPoint != null && calibEndPoint != null && calibStepCount > 5) {
            val start = calibStartPoint!!
            val end = calibEndPoint!!
            
            val dx = end.first - start.first
            val dy = end.second - start.second
            val distPx = kotlin.math.sqrt(dx*dx + dy*dy)
            customStepScale = distPx / calibStepCount
            
            // Считаем угол вектора AB на плане (в радианах)
            // atan2(dx, -dy) так как Y в Android инвертирован (вниз - это плюс)
            val mapAngle = kotlin.math.atan2(dx.toDouble(), -dy.toDouble()).toFloat()
            
            // Средний угол компаса во время прогулки (циклическое среднее)
            val avgSensorAngle = if (walkYawHistory.isNotEmpty()) {
                var sumSin = 0.0
                var sumCos = 0.0
                for (angle in walkYawHistory) {
                    sumSin += kotlin.math.sin(angle.toDouble())
                    sumCos += kotlin.math.cos(angle.toDouble())
                }
                kotlin.math.atan2(sumSin, sumCos).toFloat()
            } else currentYaw
            
            // Вычисляем смещение: чтобы направление компаса совпадало с планом
            angleOffset = mapAngle - avgSensorAngle
            
            updateInfo("Откалибровано: ${customStepScale.toInt()} px/ш, угол: ${(angleOffset * 57.3).toInt()}°")
            isCalibrating = false
            walkYawHistory.clear()
        } else {
            Toast.makeText(this, "Слишком короткий путь для калибровки", Toast.LENGTH_SHORT).show()
            isCalibrating = false
        }
        binding.signalMapView.pointA = null
        binding.signalMapView.pointB = null
    }

    // Для ручного обнаружения шагов (акселерометр)
    private var lastAccelMagnitude = 0f
    private var stepThreshold = 12.5f // Порог для шага
    private var lastStepTime = 0L
    
    private val gpRegressor = GaussianProcessRegressor(
        lengthScale = 100.0, // Уменьшили радиус для более четких границ
        signalVariance = 1.0,
        noiseVariance = 0.2 // Увеличили шум для стабильности
    )
    private val random = Random()
    private var isEmulator: Boolean = false
    
    companion object {
        private const val LOCATION_PERMISSION_REQUEST_CODE = 1001
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        isEmulator = isRunningOnEmulator()
        wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        
        // Датчики для Active Mapping
        stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        
        if (stepSensor == null) {
            updateInfo("Hardware step sensor not found. Using fallback.")
        }
        
        setupUI()
        setupNavigationDrawer()
        requestAllPermissions()
        startRealtimeMonitoring()
    }

    private fun setupNavigationDrawer() {
        binding.btnMenu.setOnClickListener {
            binding.drawerLayout.open()
            updateWifiListInDrawer()
        }
    }

    private fun updateWifiListInDrawer() {
        val results = wifiManager.scanResults
        val sortedResults = results.sortedByDescending { it.level }
        
        val text = sortedResults.joinToString("\n\n") { scan ->
            val quality = when {
                scan.level > -50 -> "🟢 ОТЛИЧНО"
                scan.level > -70 -> "🟡 ХОРОШО"
                else -> "🔴 ПЛОХО"
            }
            "[$quality]\n" +
            "SSID: ${scan.SSID}\n" +
            "Уровень: ${scan.level} dBm\n" +
            "Частота: ${scan.frequency / 1000.0} GHz\n" +
            "Канал: ${getChannelFromFrequency(scan.frequency)}"
        }
        binding.tvWifiList.text = if (text.isEmpty()) "Сети не найдены. Проверьте GPS." else text
    }

    private fun getChannelFromFrequency(freq: Int): Int {
        return if (freq >= 2412 && freq <= 2484) {
            (freq - 2412) / 5 + 1
        } else if (freq >= 5170 && freq <= 5825) {
            (freq - 5170) / 5 + 34
        } else -1
    }

    private var pointsCounter = 0

    private fun startRealtimeMonitoring() {
        lifecycleScope.launch {
            while (true) {
                val rssi = getRssiValueAsync()
                
                withContext(Dispatchers.Main) {
                    binding.tvCurrentRssi.text = "$rssi dBm"
                    binding.realtimeChartView.addValue(rssi)
                    
                    val info = wifiManager.connectionInfo
                    binding.tvSsid.text = info.ssid?.replace("\"", "") ?: "Scanning..."
                    
                    if (isAutoMapping) {
                        binding.signalMapView.addPoint(lastX, lastY, rssi)
                        
                        // Запускаем пересчет карты в фоне БЕЗ зануления старой
                        lifecycleScope.launch(Dispatchers.Default) {
                            val heatmap = computeHeatmapAsync(gpRegressor)
                            withContext(Dispatchers.Main) {
                                binding.signalMapView.updateHeatmap(heatmap)
                            }
                        }
                    }
                }
                delay(1200) // Замеры чуть чаще
            }
        }
    }

    private fun setupUI() {
        binding.btnUploadPlan.setOnClickListener {
            pickImageLauncher.launch("image/*")
        }

        binding.signalMapView.onPointAdded = { x, y ->
            if (isCalibrating) {
                if (calibStartPoint == null) {
                    calibStartPoint = x to y
                    binding.signalMapView.pointA = PointF(x, y)
                    lastX = x
                    lastY = y
                    binding.signalMapView.setCurrentPointer(x, y, currentYaw)
                    Toast.makeText(this, "Точка А (Старт) установлена", Toast.LENGTH_SHORT).show()
                } else if (calibEndPoint == null) {
                    calibEndPoint = x to y
                    binding.signalMapView.pointB = PointF(x, y)
                    Toast.makeText(this, "Точка Б (Финиш) установлена. Идите к ней и жмите START", Toast.LENGTH_SHORT).show()
                }
            } else {
                lastX = x
                lastY = y
                binding.signalMapView.setCurrentPointer(x, y, currentYaw + angleOffset)
                lifecycleScope.launch {
                    val rssi = getRssiValueAsync()
                    binding.signalMapView.addPoint(x, y, rssi)
                }
            }
        }

        binding.btnAutoMap.setOnClickListener {
            if (isCalibrating) {
                if (!isAutoMapping) {
                    calibStepCount = 0
                    isAutoMapping = true
                    binding.btnAutoMap.text = "STOP WALK (CALIB)"
                    binding.btnAutoMap.setBackgroundColor(Color.RED)
                    registerSensors()
                } else {
                    isAutoMapping = false
                    finishCalibration()
                    updateAutoMappingUI()
                }
                return@setOnClickListener
            }

            // Если точка не задана, начинаем из центра
            if (lastX == 0f && lastY == 0f) {
                lastX = binding.signalMapView.width / 2f
                lastY = binding.signalMapView.height / 2f
                binding.signalMapView.setCurrentPointer(lastX, lastY, currentYaw + angleOffset)
            }
            
            isAutoMapping = !isAutoMapping
            updateAutoMappingUI()
        }
        
        binding.btnGenerateMap.setOnClickListener {
            if (isAutoMapping) {
                isAutoMapping = false
                updateAutoMappingUI()
            }

            if (binding.signalMapView.getPoints().isEmpty()) {
                Toast.makeText(this, "Add points or walk around first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            generateMapAsync()
        }
        
        binding.btnClear.setOnClickListener {
            binding.signalMapView.clearPoints()
            lastX = 0f
            lastY = 0f
            stepsTaken = 0
            isCalibrating = false
            calibStartPoint = null
            calibEndPoint = null
            binding.tvStepCount.text = "Steps: 0"
            updateInfo("Cleared")
        }
    }

    private fun updateAutoMappingUI() {
        if (isAutoMapping) {
            binding.btnAutoMap.text = "STOP WALK"
            binding.btnAutoMap.setBackgroundColor(Color.RED)
            binding.btnGenerateMap.isEnabled = false
            binding.btnGenerateMap.alpha = 0.5f
            registerSensors()
        } else {
            binding.btnAutoMap.text = "START WALK"
            binding.btnAutoMap.setBackgroundColor(Color.parseColor("#018786"))
            binding.btnGenerateMap.isEnabled = true
            binding.btnGenerateMap.alpha = 1.0f
            unregisterSensors()
        }
    }

    private fun registerSensors() {
        stepSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST) }
        rotationSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        
        // Если нет аппаратного шагомера, слушаем акселерометр
        if (stepSensor == null) {
            accelSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
    }

    private fun unregisterSensors() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_STEP_DETECTOR -> {
                if (isAutoMapping) {
                    processStep()
                }
            }
            Sensor.TYPE_ACCELEROMETER -> {
                if (isAutoMapping && stepSensor == null) {
                    // Простой алгоритм обнаружения шагов по ускорению
                    val x = event.values[0]
                    val y = event.values[1]
                    val z = event.values[2]
                    val magnitude = kotlin.math.sqrt(x*x + y*y + z*z)
                    
                    val currentTime = System.currentTimeMillis()
                    if (magnitude > stepThreshold && (currentTime - lastStepTime) > 300) {
                        processStep()
                        lastStepTime = currentTime
                    }
                }
            }
            Sensor.TYPE_ROTATION_VECTOR -> {
                val rotationMatrix = FloatArray(9)
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                val orientation = FloatArray(3)
                SensorManager.getOrientation(rotationMatrix, orientation)
                currentYaw = orientation[0] // Азимут (Yaw)
                
                // Обновляем направление курсора на карте
                binding.signalMapView.setCurrentPointer(lastX, lastY, currentYaw + angleOffset)
            }
        }
    }

    private fun processStep() {
        stepsTaken++
        if (isCalibrating) {
            calibStepCount++
            walkYawHistory.add(currentYaw)
        }
        
        binding.tvStepCount.text = "Steps: $stepsTaken"
        
        // Используем откалиброванный масштаб
        val stepScale = customStepScale
        
        // Двигаемся в направлении взгляда С УЧЕТОМ КАЛИБРОВКИ
        val correctedAngle = currentYaw + angleOffset
        lastX += stepScale * kotlin.math.sin(correctedAngle)
        lastY -= stepScale * kotlin.math.cos(correctedAngle)
        
        // Ограничение, чтобы не уйти за границы экрана
        lastX = lastX.coerceIn(-5000f, 5000f) // Расширяем границы
        lastY = lastY.coerceIn(-5000f, 5000f)
        
        binding.signalMapView.setCurrentPointer(lastX, lastY, correctedAngle)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onPause() {
        super.onPause()
        if (isAutoMapping) unregisterSensors()
    }

    override fun onResume() {
        super.onResume()
        if (isAutoMapping) registerSensors()
    }

    private fun generateMapAsync() {
        lifecycleScope.launch {
            binding.btnGenerateMap.isEnabled = false
            updateInfo("Calculating heatmap (Gaussian Process)...")
            
            val result = withContext(Dispatchers.Default) {
                try {
                    // Передаем текущие размеры плана или вью
                    val viewWidth = if (binding.signalMapView.width > 0) binding.signalMapView.width else 1000
                    val viewHeight = if (binding.signalMapView.height > 0) binding.signalMapView.height else 1000
                    
                    // Вычисляем карту
                    computeHeatmapAsync(gpRegressor)
                } catch (e: Exception) {
                    e.printStackTrace()
                    null
                }
            }
            
            binding.btnGenerateMap.isEnabled = true
            binding.signalMapView.updateHeatmap(result)
        }
    }
    
    /**
     * Получение значения RSSI (асинхронно)
     */
    private suspend fun getRssiValueAsync(): Int = withContext(Dispatchers.IO) {
        // Проверка прав доступа
        val hasFine = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        
        if (!hasFine && !hasCoarse) {
            return@withContext generateRandomRssi()
        }
        
        // Если эмулятор - генерируем случайное значение
        if (isEmulator) {
            return@withContext generateRandomRssi()
        }
        
        // Попытка получить реальный RSSI
        return@withContext try {
            if (!wifiManager.isWifiEnabled) {
                wifiManager.isWifiEnabled = true
                delay(1000) // Даем время на включение
            }
            
            // Запрос сканирования (для новых версий Android)
            val scanSuccess = wifiManager.startScan()
            if (!scanSuccess) {
                return@withContext generateRandomRssi()
            }
            
            // Небольшая задержка для получения результатов
            delay(500)
            
            val scanResults = wifiManager.scanResults
            if (scanResults.isNotEmpty()) {
                // Берем самый сильный сигнал
                scanResults.maxByOrNull { it.level }?.level ?: generateRandomRssi()
            } else {
                generateRandomRssi()
            }
        } catch (e: SecurityException) {
            e.printStackTrace()
            generateRandomRssi()
        } catch (e: Exception) {
            e.printStackTrace()
            generateRandomRssi()
        }
    }
    
    /**
     * Генерация случайного RSSI от -40 до -90
     */
    private fun generateRandomRssi(): Int {
        return -40 - random.nextInt(51) // -40 to -90
    }

    private fun computeHeatmapAsync(gpRegressor: GaussianProcessRegressor): Bitmap? {
        val points = binding.signalMapView.getPoints()
        if (points.isEmpty()) return null
        
        val gridWidth = 60
        val gridHeight = 40
        
        // Обучение
        val X = Array(points.size) { i -> doubleArrayOf(points[i].x.toDouble(), points[i].y.toDouble()) }
        val y = DoubleArray(points.size) { i -> points[i].rssi.toDouble() }
        gpRegressor.fit(X, y)
        
        // Границы для сетки
        val minX = points.minOf { it.x } - 100f
        val maxX = points.maxOf { it.x } + 100f
        val minY = points.minOf { it.y } - 100f
        val maxY = points.maxOf { it.y } + 100f
        
        val stepX = (maxX - minX) / gridWidth
        val stepY = (maxY - minY) / gridHeight
        
        val XTest = Array(gridWidth * gridHeight) { idx ->
            val i = idx % gridWidth
            val j = idx / gridWidth
            doubleArrayOf((minX + i * stepX).toDouble(), (minY + j * stepY).toDouble())
        }
        
        val (predictions, variances) = gpRegressor.predictWithVariance(XTest)
        
        val bitmap = Bitmap.createBitmap(gridWidth, gridHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val p = Paint()
        
        for (idx in XTest.indices) {
            val i = idx % gridWidth
            val j = idx / gridWidth
            val rssi = predictions[idx].toInt()
            val variance = variances[idx]
            
            // Прозрачность на основе неопределенности (дисперсии)
            val alpha = (255 * (1.0 - (variance / gpRegressor.signalVariance).coerceIn(0.0, 1.0))).toInt()
            p.color = rssiToColor(rssi, alpha)
            
            canvas.drawRect(i.toFloat(), j.toFloat(), i + 1f, j + 1f, p)
        }
        
        return applyBlur(bitmap, 4)
    }

    private fun applyBlur(bitmap: Bitmap, radius: Int): Bitmap {
        val result = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        // В Android 12+ можно использовать RenderEffect, но для совместимости просто растянем с фильтрацией
        canvas.drawBitmap(bitmap, null, android.graphics.Rect(0, 0, bitmap.width, bitmap.height), paint)
        return result
    }

    private fun rssiToColor(rssi: Int, alpha: Int = 255): Int {
        val normalized = ((rssi + 90).coerceIn(0, 50) / 50.0).toFloat()
        val hsv = floatArrayOf(normalized * 120f, 0.8f, 0.9f)
        return Color.HSVToColor(alpha, hsv)
    }
    
    /**
     * Проверка, запущено ли приложение на эмуляторе
     */
    private fun isRunningOnEmulator(): Boolean {
        return (Build.FINGERPRINT.startsWith("generic")
                || Build.FINGERPRINT.startsWith("unknown")
                || Build.MODEL.contains("google_sdk")
                || Build.MODEL.contains("Emulator")
                || Build.MODEL.contains("Android SDK built for x86")
                || Build.MANUFACTURER.contains("Genymotion")
                || (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic"))
                || "google_sdk" == Build.PRODUCT)
    }
    
    /**
     * Запрос всех необходимых разрешений
     */
    private fun requestAllPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        
        // ACTIVITY_RECOGNITION требуется для Android 10+ (API 29+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            permissions.add(Manifest.permission.ACTIVITY_RECOGNITION)
        }
        
        val permissionsToRequest = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()

        if (permissionsToRequest.isNotEmpty()) {
            ActivityCompat.requestPermissions(
                this,
                permissionsToRequest,
                LOCATION_PERMISSION_REQUEST_CODE
            )
        }
    }
    
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                updateInfo("Location permission granted")
            } else {
                updateInfo("Location permission denied - using random RSSI values")
                Toast.makeText(
                    this,
                    getString(R.string.location_permission_required),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
    
    private fun updateInfo(text: String) {
        binding.tvStatus.text = text
    }
}

