package com.yusibov.diagnostic

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.app.ActivityManager
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private data class BatteryInfo(
    val level: Int = 0,
    val temperature: Float = 0f,
    val voltage: Int = 0,
    val plugged: Boolean = false,
    val capacityMah: Int = 0,
    val healthName: String = "Неизвестно",
    val technology: String = ""
)

private data class SensorInfo(
    val light: Float? = null,
    val x: Float? = null,
    val y: Float? = null,
    val z: Float? = null
)

private data class ScreenInfo(
    val width: Int = 0,
    val height: Int = 0,
    val maxHz: Float = 0f,
    val currentHz: Float = 0f,
    val densityDpi: Int = 0,
    val diagonalInches: Float = 0f,
    val aspectRatio: String = "",
    val hdr: String = "Нет"
)

private data class CameraDetail(
    val facing: Int = CameraCharacteristics.LENS_FACING_FRONT,
    val megapixels: Double = 0.0,
    val aperture: Float? = null,
    val focalLength: Float? = null,
    val sensorWidth: Float? = null,
    val sensorHeight: Float? = null,
    val flash: Boolean = false,
    val ois: Boolean = false
)

private data class CameraInfo(
    val count: Int = 0,
    val details: List<CameraDetail> = emptyList()
) {
    val back: CameraDetail? get() = details.filter { it.facing == CameraCharacteristics.LENS_FACING_BACK }.maxByOrNull { it.megapixels }
    val front: CameraDetail? get() = details.filter { it.facing == CameraCharacteristics.LENS_FACING_FRONT }.maxByOrNull { it.megapixels }
}

private data class CpuInfo(
    val model: String = "Неизвестно",
    val manufacturer: String = "",
    val hardware: String = "—",
    val board: String = "—",
    val cores: Int = 0,
    val architecture: String = "—",
    val maxFreq: String? = null,
    val minFreq: String? = null,
    val clusters: String? = null
)

private data class Health(val label: String, val color: Color, val warning: String? = null, val rank: Int)

private data class ChargingInfo(
    val chargingWatts: Float = 0f,
    val currentMa: Int = 0,
    val voltageMv: Int = 0,
    val isMeasuring: Boolean = false
)

private data class BatteryWearInfo(
    val designCapacityMah: Int = 0,
    val currentCapacityMah: Int = 0,
    val wearPercent: Int = 0,
    val wearLabel: String = ""
)

private data class InternetSpeedResult(
    val downloadMbps: Float = 0f,
    val uploadMbps: Float = 0f,
    val pingMs: Int = 0,
    val isTesting: Boolean = false,
    val error: String? = null
)

private data class AccentChoice(val label: String, val color: Color, val auto: Boolean = false)

private data class BackgroundChoice(val label: String, val color: Color)

private val accentChoices = listOf(
    AccentChoice("Фиолетовый", Color(0xFF6750A4)),
    AccentChoice("Синий", Color(0xFF0061A4)),
    AccentChoice("Зелёный", Color(0xFF2E6B3E)),
    AccentChoice("Оранжевый", Color(0xFFB46000)),
    AccentChoice("Розовый", Color(0xFF9C4146)),
    AccentChoice("Бирюзовый", Color(0xFF006A6A))
)

private val themeModes = listOf("Светлая", "Тёмная")

private val backgroundChoices = listOf(
    BackgroundChoice("OLED", Color(0xFF000000)),
    BackgroundChoice("Графитовый", Color(0xFF121212)),
    BackgroundChoice("Тёмно-серый", Color(0xFF1E1E1E)),
    BackgroundChoice("Чёрный синий", Color(0xFF0A0A1A))
)

private val languageChoices = listOf(
    "system" to "Язык системы",
    "ru" to "Русский",
    "en" to "English",
    "es" to "Español",
    "pt" to "Português",
    "de" to "Deutsch",
    "fr" to "Français",
    "it" to "Italiano",
    "tr" to "Türkçe",
    "uk" to "Українська",
    "zh" to "中文"
)

private fun blackDarkScheme(base: ColorScheme): ColorScheme = darkColorScheme(
    primary = base.primary,
    onPrimary = base.onPrimary,
    primaryContainer = base.primaryContainer,
    onPrimaryContainer = base.onPrimaryContainer,
    secondary = base.secondary,
    onSecondary = base.onSecondary,
    secondaryContainer = base.secondaryContainer,
    onSecondaryContainer = base.onSecondaryContainer,
    tertiary = base.tertiary,
    onTertiary = base.onTertiary,
    tertiaryContainer = base.tertiaryContainer,
    onTertiaryContainer = base.onTertiaryContainer,
    background = base.background,
    onBackground = base.onBackground,
    surface = base.surface,
    onSurface = base.onSurface,
    surfaceVariant = base.surfaceVariant,
    onSurfaceVariant = base.onSurfaceVariant,
    surfaceContainerLowest = base.surfaceContainerLowest,
    surfaceContainerLow = base.surfaceContainerLow,
    surfaceContainer = base.surfaceContainer,
    surfaceContainerHigh = base.surfaceContainerHigh,
    surfaceContainerHighest = base.surfaceContainerHighest,
    surfaceBright = base.surfaceBright,
    surfaceDim = base.surfaceDim,
    surfaceTint = base.surfaceTint,
    outline = base.outline,
    outlineVariant = base.outlineVariant,
    inverseSurface = base.inverseSurface,
    inverseOnSurface = base.inverseOnSurface,
    error = base.error,
    onError = base.onError,
    errorContainer = base.errorContainer,
    onErrorContainer = base.onErrorContainer
)

private fun generatedScheme(seed: Color, dark: Boolean, backgroundColor: Color): ColorScheme = if (dark) {
    darkColorScheme(
        primary = lerp(seed, Color.White, 0.62f),
        onPrimary = lerp(seed, Color.Black, 0.75f),
        primaryContainer = lerp(seed, Color.Black, 0.38f),
        onPrimaryContainer = lerp(seed, Color.White, 0.85f),
        secondary = lerp(seed, Color.White, 0.52f),
        onSecondary = lerp(seed, Color.Black, 0.75f),
        secondaryContainer = lerp(seed, Color.Black, 0.48f),
        onSecondaryContainer = lerp(seed, Color.White, 0.85f),
        tertiary = lerp(seed, Color.White, 0.42f),
        onTertiary = lerp(seed, Color.Black, 0.75f),
        tertiaryContainer = lerp(seed, Color.Black, 0.55f),
        onTertiaryContainer = lerp(seed, Color.White, 0.85f),
        background = backgroundColor,
        surface = backgroundColor,
        surfaceDim = backgroundColor,
        surfaceContainerLowest = backgroundColor
    )
} else {
    lightColorScheme(
        primary = lerp(seed, Color.Black, 0.32f),
        onPrimary = Color.White,
        primaryContainer = lerp(seed, Color.White, 0.78f),
        onPrimaryContainer = lerp(seed, Color.Black, 0.55f),
        secondary = lerp(seed, Color.Black, 0.48f),
        onSecondary = Color.White,
        secondaryContainer = lerp(seed, Color.White, 0.84f),
        onSecondaryContainer = lerp(seed, Color.Black, 0.55f),
        tertiary = lerp(seed, Color.Black, 0.60f),
        onTertiary = Color.White,
        tertiaryContainer = lerp(seed, Color.White, 0.90f),
        onTertiaryContainer = lerp(seed, Color.Black, 0.55f),
        background = Color.White,
        surface = Color.White,
        surfaceBright = Color.White,
        surfaceContainerHighest = Color.White
    )
}

class ActividadPrincipal : ComponentActivity(), SensorEventListener {
    private val battery = mutableStateOf(BatteryInfo())
    private val sensorValues = mutableStateOf(SensorInfo())
    private val cpuTemperatures = mutableStateListOf<Float>()
    private val batteryTemperatures = mutableStateListOf<Float>()
    private val batteryLevels = mutableStateListOf<Float>()
    private val historyHandler = Handler(Looper.getMainLooper())
    private lateinit var sensorManager: SensorManager
    private lateinit var batteryManager: BatteryManager
    private var lightSensors: List<Sensor> = emptyList()
    private var accelerometer: Sensor? = null
    private var designCapacityMah = 0
    private var chargingInfo = mutableStateOf(ChargingInfo())
    private var batteryWear = mutableStateOf(BatteryWearInfo())
    private var internetSpeed = mutableStateOf(InternetSpeedResult())
    private var chargingMeasurementStarted = false
    private var internetTestStarted = false
    private var multitouchActive = mutableStateOf(false)
    private var multitouchPoints = mutableStateListOf<String>()
    private var soundTestPlaying = mutableStateOf(false)
    private var waterEjectPlaying = mutableStateOf(false)
    private var audioTrack: AudioTrack? = null

    private val historyRefresh = object : Runnable {
        override fun run() {
            sampleHistory()
            historyHandler.postDelayed(this, 3000)
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent ?: return
            battery.value = readBattery(intent)
            readBatteryWear()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        batteryManager = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        designCapacityMah = readDesignCapacityMah(this)
        lightSensors = sensorManager.getSensorList(Sensor.TYPE_ALL).filter { isLightSensor(it) }
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        enableEdgeToEdge()
        setContent {
            DiagnosticApp(
                battery = battery.value,
                sensors = sensorValues.value,
                availableSensors = availableSensors(),
                cpuTemperatures = cpuTemperatures,
                batteryTemperatures = batteryTemperatures,
                batteryLevels = batteryLevels,
                chargingInfo = chargingInfo.value,
                batteryWear = batteryWear.value,
                internetSpeed = internetSpeed.value,
                chargingMeasurementStarted = chargingMeasurementStarted,
                internetTestStarted = internetTestStarted,
                multitouchActive = multitouchActive.value,
                multitouchPoints = multitouchPoints,
                soundTestPlaying = soundTestPlaying.value,
                waterEjectPlaying = waterEjectPlaying.value,
                onStartChargingMeasurement = { startChargingMeasurement() },
                onStartInternetTest = { startInternetTest() },
                onStartMultitouch = { multitouchActive.value = true },
                onStopMultitouch = { multitouchActive.value = false },
                onStartSoundTest = { playSoundTest() },
                onStopSoundTest = { stopSoundTest() },
                onStartWaterEject = { playWaterEject() },
                onStopWaterEject = { stopWaterEject() }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        lightSensors.forEach { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        accelerometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        historyHandler.removeCallbacks(historyRefresh)
        historyHandler.post(historyRefresh)
    }

    override fun onPause() {
        historyHandler.removeCallbacks(historyRefresh)
        sensorManager.unregisterListener(this)
        super.onPause()
    }

    override fun onDestroy() {
        historyHandler.removeCallbacks(historyRefresh)
        unregisterReceiver(batteryReceiver)
        super.onDestroy()
    }

    private fun readBattery(intent: Intent): BatteryInfo {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL ||
            intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val voltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        val temperature = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
        val healthCode = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
        val technology = intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty()
        val percent = (level * 100 / scale).coerceIn(0, 100)
        val chargeCounter = runCatching {
            batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        }.getOrDefault(0)
        val capacityMah = if (designCapacityMah in 500..30000) designCapacityMah
        else if (percent in 1..100 && chargeCounter > 0) {
            (chargeCounter / 1000.0 * 100.0 / percent).roundToInt()
        } else 0
        val previous = battery.value
        return BatteryInfo(
            level = percent,
            temperature = temperature,
            voltage = voltage,
            plugged = plugged,
            capacityMah = if (capacityMah in 500..30000) capacityMah else previous.capacityMah,
            healthName = batteryHealthName(healthCode),
            technology = technology
        )
    }

    private fun sampleHistory() {
        val sticky = runCatching { registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        if (sticky != null) {
            val current = readBattery(sticky)
            battery.value = current
            appendSample(batteryTemperatures, current.temperature.takeIf { it in 1f..80f })
            appendSample(batteryLevels, current.level.toFloat())
        }
        appendSample(cpuTemperatures, readCpuTemperature())
    }

    private fun appendSample(history: MutableList<Float>, value: Float?) {
        if (value == null || !value.isFinite()) return
        history.add(value)
        while (history.size > 40) history.removeAt(0)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val current = sensorValues.value
        sensorValues.value = when {
            isLightSensor(event.sensor) -> current.copy(light = event.values.firstOrNull())
            event.sensor.type == Sensor.TYPE_ACCELEROMETER -> current.copy(
                x = event.values.getOrNull(0), y = event.values.getOrNull(1), z = event.values.getOrNull(2)
            )
            else -> current
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun availableSensors(): List<Sensor> = sensorManager.getSensorList(Sensor.TYPE_ALL)

    private fun startChargingMeasurement() {
        chargingMeasurementStarted = true
        chargingInfo.value = ChargingInfo(isMeasuring = true)
        Executors.newSingleThreadExecutor().execute {
            try {
                Thread.sleep(4000)
            } catch (_: InterruptedException) { }
            val intent = runCatching { contextReceiver() }.getOrNull()
            if (intent == null) {
                chargingInfo.value = ChargingInfo()
                chargingMeasurementStarted = false
                return@execute
            }
            val voltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
            val current = runCatching {
                batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)
            }.getOrDefault(0)
            val watts = (voltage * current / 1_000_000f).coerceAtLeast(0f)
            chargingInfo.value = ChargingInfo(
                chargingWatts = watts,
                currentMa = current,
                voltageMv = voltage,
                isMeasuring = false
            )
            chargingMeasurementStarted = false
        }
    }

    private fun contextReceiver(): Intent? =
        registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

    private fun startInternetTest() {
        internetTestStarted = true
        internetSpeed.value = InternetSpeedResult(isTesting = true)
        Executors.newSingleThreadExecutor().execute {
            var downloadMbps = 0f
            var uploadMbps = 0f
            var pingMs = 0
            var error: String? = null
            try {
                val startPing = System.currentTimeMillis()
                val pingConn = URL("https://www.google.com/generate_204").openConnection() as HttpURLConnection
                pingConn.connectTimeout = 6000
                pingConn.readTimeout = 6000
                pingConn.connect()
                pingConn.responseCode
                pingMs = (System.currentTimeMillis() - startPing).toInt()
                pingConn.disconnect()

                val downloadStart = System.currentTimeMillis()
                val downloadBytes = downloadTest(URL("https://speed.cloudflare.com/__down?bytes=10000000"))
                val downloadTime = (System.currentTimeMillis() - downloadStart).coerceAtLeast(1)
                downloadMbps = (downloadBytes * 8f / 1_000_000f) / (downloadTime / 1000f)

                val uploadStart = System.currentTimeMillis()
                val uploadBytes = uploadTest(URL("https://speed.cloudflare.com/__up"))
                val uploadTime = (System.currentTimeMillis() - uploadStart).coerceAtLeast(1)
                uploadMbps = (uploadBytes * 8f / 1_000_000f) / (uploadTime / 1000f)

                if (downloadBytes <= 0 && uploadBytes <= 0) {
                    error = tr("Ошибка теста")
                }
            } catch (e: Exception) {
                error = e.message.orEmpty().ifBlank { tr("Ошибка теста") }
            }
            internetSpeed.value = InternetSpeedResult(
                downloadMbps = downloadMbps,
                uploadMbps = uploadMbps,
                pingMs = pingMs,
                isTesting = false,
                error = error
            )
            internetTestStarted = false
        }
    }

    private fun playSoundTest() {
        stopSoundTest()
        soundTestPlaying.value = true
        Executors.newSingleThreadExecutor().execute {
            val sampleRate = 44100
            val durationMs = 3000
            val samples = sampleRate * durationMs / 1000
            val buffer = ByteBuffer.allocate(samples * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until samples) {
                val t = i / sampleRate.toFloat()
                val sample = (32767 * sin(2 * PI * 440.0 * t)).toInt().toShort()
                buffer.putShort(sample)
            }
            buffer.flip()
            audioTrack = AudioTrack(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
                samples * 2,
                AudioTrack.MODE_STATIC,
                AudioManager.AUDIO_SESSION_ID_GENERATE
            )
            audioTrack?.write(buffer.array(), 0, samples * 2)
            audioTrack?.play()
            try { Thread.sleep(durationMs.toLong()) } catch (_: InterruptedException) { }
            audioTrack?.stop()
            audioTrack?.release()
            audioTrack = null
            soundTestPlaying.value = false
        }
    }

    private fun stopSoundTest() {
        soundTestPlaying.value = false
        audioTrack?.stop()
        audioTrack?.release()
        audioTrack = null
    }

    private fun playWaterEject() {
        stopWaterEject()
        waterEjectPlaying.value = true
        Executors.newSingleThreadExecutor().execute {
            val sampleRate = 44100
            val durationMs = 10000
            val samples = sampleRate * durationMs / 1000
            val buffer = ByteBuffer.allocate(samples * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until samples) {
                val t = i / sampleRate.toFloat()
                val sample = (24000 * sin(2 * PI * 165.0 * t)).toInt().toShort()
                buffer.putShort(sample)
            }
            buffer.flip()
            audioTrack = AudioTrack(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
                samples * 2,
                AudioTrack.MODE_STATIC,
                AudioManager.AUDIO_SESSION_ID_GENERATE
            )
            audioTrack?.write(buffer.array(), 0, samples * 2)
            audioTrack?.play()
            try { Thread.sleep(durationMs.toLong()) } catch (_: InterruptedException) { }
            audioTrack?.stop()
            audioTrack?.release()
            audioTrack = null
            waterEjectPlaying.value = false
        }
    }

    private fun stopWaterEject() {
        waterEjectPlaying.value = false
        audioTrack?.stop()
        audioTrack?.release()
        audioTrack = null
    }

    private fun readBatteryWear() {
        val design = designCapacityMah
        val level = battery.value.level
        val measured = readCurrentCapacityMah()
        val fromCounter = runCatching {
            batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        }.getOrDefault(0)
        val estimated = if (level in 1..100 && fromCounter > 0) {
            (fromCounter / 1000.0 * 100.0 / level).roundToInt()
        } else 0
        val current = when {
            measured in 500..30000 -> measured
            estimated in 500..30000 -> estimated
            else -> 0
        }
        if (design in 500..30000 && current in 500..30000) {
            val wear = ((1f - current.toFloat() / design) * 100).coerceIn(0f, 100f).toInt()
            val label = when {
                wear < 10 -> tr("wear_excellent")
                wear < 25 -> tr("wear_good")
                wear < 40 -> tr("wear_normal")
                else -> tr("wear_poor")
            }
            batteryWear.value = BatteryWearInfo(
                designCapacityMah = design,
                currentCapacityMah = current,
                wearPercent = wear,
                wearLabel = label
            )
        } else {
            batteryWear.value = BatteryWearInfo()
        }
    }
}

@Composable
private fun DiagnosticApp(
    battery: BatteryInfo,
    sensors: SensorInfo,
    availableSensors: List<Sensor>,
    cpuTemperatures: List<Float>,
    batteryTemperatures: List<Float>,
    batteryLevels: List<Float>,
    chargingInfo: ChargingInfo,
    batteryWear: BatteryWearInfo,
    internetSpeed: InternetSpeedResult,
    chargingMeasurementStarted: Boolean,
    internetTestStarted: Boolean,
    multitouchActive: Boolean,
    multitouchPoints: MutableList<String>,
    soundTestPlaying: Boolean,
    waterEjectPlaying: Boolean,
    onStartChargingMeasurement: () -> Unit,
    onStartInternetTest: () -> Unit,
    onStartMultitouch: () -> Unit,
    onStopMultitouch: () -> Unit,
    onStartSoundTest: () -> Unit,
    onStopSoundTest: () -> Unit,
    onStartWaterEject: () -> Unit,
    onStopWaterEject: () -> Unit
) {
    val context = LocalContext.current
    var memory by remember { mutableStateOf(ActivityManager.MemoryInfo()) }
    DisposableEffect(Unit) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val refresh = object : Runnable {
            override fun run() {
                val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
                handler.postDelayed(this, 3000)
            }
        }
        handler.post(refresh)
        onDispose { handler.removeCallbacks(refresh) }
    }
    val screen = remember { readScreen(context) }
    val camera = remember { readCamera(context) }
    val cpu = remember { readCpuInfo() }
    val totalRam = memory.totalMem.coerceAtLeast(1L)
    val freeRam = memory.availMem.coerceAtMost(totalRam)
    val usedRam = totalRam - freeRam
    val freePercent = freeRam.toFloat() / totalRam
    val ramHealth = when {
        freePercent > 0.30f -> Health("Хорошее", Color(0xFF18794E), rank = 0)
        freePercent >= 0.15f -> Health("Нормально", Color(0xFF9A6700), rank = 1)
        else -> Health("Плохое", Color(0xFFC2410C), rank = 2)
    }
    val batteryHealth = batteryHealth(battery)
    val overall = if (batteryHealth.rank >= ramHealth.rank) batteryHealth else ramHealth
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val prefs = remember { context.getSharedPreferences("diagnostico", Context.MODE_PRIVATE) }
    var accentIndex by remember {
        mutableStateOf(prefs.getInt("accent_index", 0).coerceIn(0, accentChoices.lastIndex))
    }
    var backgroundIndex by remember {
        mutableStateOf(prefs.getInt("background_index", 0).coerceIn(0, backgroundChoices.lastIndex))
    }
    var themeMode by remember {
        mutableStateOf(prefs.getInt("theme_mode", -1).coerceIn(-1, themeModes.lastIndex))
    }
    var languageCode by remember {
        val saved = prefs.getString("language_code", "system") ?: "system"
        mutableStateOf(if (languageChoices.any { it.first == saved }) saved else "system")
    }
    appLanguageOverride = languageCode
    var showSettings by remember { mutableStateOf(false) }
    val dark = when (themeMode) {
        -1 -> systemDark
        0 -> false
        1 -> true
        else -> systemDark
    }
    val scheme = generatedScheme(accentChoices[accentIndex].color, dark, backgroundChoices[backgroundIndex].color)

    val view = LocalView.current
    val activity = context as? android.app.Activity
    SideEffect {
        if (activity != null && !view.isInEditMode) {
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }

    MaterialTheme(colorScheme = scheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (multitouchActive) {
                MultitouchTestScreen(onStop = onStopMultitouch)
            } else if (showSettings) {
                SettingsScreen(
                selected = accentIndex,
                themeMode = themeMode,
                languageCode = languageCode,
                dark = dark,
                backgroundIndex = backgroundIndex,
                onSelect = { index ->
                    accentIndex = index
                    prefs.edit().putInt("accent_index", index).apply()
                },
                onThemeSelect = { index ->
                    themeMode = index
                    prefs.edit().putInt("theme_mode", index).apply()
                },
                onBackgroundSelect = { index ->
                    backgroundIndex = index
                    prefs.edit().putInt("background_index", index).apply()
                },
                onLanguageSelect = { code ->
                    languageCode = code
                    appLanguageOverride = code
                    prefs.edit().putString("language_code", code).apply()
                },
                onBack = { showSettings = false },
                onStartSoundTest = onStartSoundTest,
                onStopSoundTest = onStopSoundTest,
                onStartWaterEject = onStartWaterEject,
                onStopWaterEject = onStopWaterEject,
                soundTestPlaying = soundTestPlaying,
                waterEjectPlaying = waterEjectPlaying
            )
            } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ПРОВЕРКА ТЕЛЕФОНА", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text("Как дела у телефона", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = tr("Настройки"))
                    }
                }
                HealthBanner(overall)
                SectionCard("Устройство", "Модель и система") {
                    DataRow("Производитель", prettyVendor(Build.MANUFACTURER))
                    DataRow("Модель", Build.MODEL.ifBlank { "Неизвестно" })
                    DataRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                }
                SectionCard("Состояние батареи", "Заряд, нагрев и напряжение") {
                    Text(batteryHealth.label, color = batteryHealth.color, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    if (batteryHealth.warning != null) {
                        Text("⚠ ${batteryHealth.warning}", color = batteryHealth.color, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(trFormat("battery_summary", battery.level, format(battery.temperature), volts(battery.voltage)), style = MaterialTheme.typography.bodyMedium)
                    Text(if (battery.plugged) "Сейчас заряжается" else "Сейчас разряжается", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    if (battery.capacityMah > 0) DataRow("Ёмкость батареи", trFormat("capacity_mah", battery.capacityMah))
                    DataRow("Состояние", battery.healthName)
                    if (battery.technology.isNotBlank()) DataRow("Тип батареи", battery.technology)
                    Spacer(Modifier.height(12.dp))
                    TrendChart("Нагрев батареи", batteryTemperatures, "°C", Color(0xFFB46000), 0f..60f)
                    Spacer(Modifier.height(10.dp))
                    TrendChart("Заряд батареи", batteryLevels, "%", Color(0xFF18794E), 0f..100f)
                    if (battery.plugged && !chargingMeasurementStarted) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            tr("Мощность зарядки"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr("Нажмите «Начать тест», чтобы измерить мощность зарядки (Вт)"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onStartChargingMeasurement,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(tr("Начать тест"))
                        }
                    }
                    if (chargingInfo.chargingWatts > 0f && !chargingInfo.isMeasuring) {
                        Spacer(Modifier.height(12.dp))
                        DataRow(
                            tr("Мощность зарядки"),
                            trFormat("charging_watts", chargingInfo.chargingWatts)
                        )
                        DataRow(
                            tr("Ток"),
                            trFormat("current_ma", chargingInfo.currentMa)
                        )
                        DataRow(
                            tr("Напряжение"),
                            trFormat("voltage_mv", chargingInfo.voltageMv)
                        )
                    }
                    if (chargingInfo.isMeasuring) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            tr("Измеряется…"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SectionCard("Износ батареи", "Ресурс и износ аккумулятора") {
                    DataRow(
                        tr("Производственная ёмкость"),
                        if (batteryWear.designCapacityMah > 0) trFormat("capacity_mah", batteryWear.designCapacityMah)
                        else tr("Нет данных")
                    )
                    DataRow(
                        tr("Текущая ёмкость"),
                        if (batteryWear.currentCapacityMah > 0) trFormat("capacity_mah", batteryWear.currentCapacityMah)
                        else tr("Нет данных")
                    )
                    val hasWear = batteryWear.designCapacityMah > 0 && batteryWear.currentCapacityMah > 0
                    DataRow(
                        tr("Износ"),
                        if (hasWear) trFormat("wear_percent", batteryWear.wearPercent) else tr("Нет данных")
                    )
                    if (hasWear) Text(
                        batteryWear.wearLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SectionCard(tr("Скорость интернета"), tr("Проверка загрузки и отдачи")) {
                    if (!internetTestStarted) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            tr("Нажмите «Начать тест», чтобы проверить скорость интернета"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onStartInternetTest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(tr("Начать тест"))
                        }
                    }
                    if (internetSpeed.isTesting) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            tr("Идёт тест…"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!internetSpeed.isTesting && internetSpeed.downloadMbps > 0f) {
                        Spacer(Modifier.height(12.dp))
                        DataRow(tr("Скачивание"), trFormat("download_mbps", internetSpeed.downloadMbps))
                        DataRow(tr("Отдача"), trFormat("upload_mbps", internetSpeed.uploadMbps))
                        DataRow(tr("Пинг"), trFormat("ping_ms", internetSpeed.pingMs))
                    }
                    if (!internetSpeed.isTesting && internetSpeed.error != null) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "⚠ ${internetSpeed.error}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                SectionCard("Экран", "Размер, чёткость и плавность") {
                    DataRow("Разрешение", if (screen.width > 0 && screen.height > 0) trFormat("resolution_points", screen.width, screen.height) else "Нет данных")
                    if (screen.aspectRatio.isNotBlank()) DataRow("Соотношение сторон", screen.aspectRatio)
                    if (screen.diagonalInches > 0f) DataRow("Диагональ", String.format(Locale.getDefault(), "%.2f″", screen.diagonalInches))
                    if (screen.currentHz > 0f) DataRow("Обновление сейчас", trFormat("hz", format(screen.currentHz)))
                    DataRow("Максимальное обновление", if (screen.maxHz > 0f) trFormat("hz", format(screen.maxHz)) else "Нет данных")
                    DataRow("Чёткость", if (screen.densityDpi > 0) trFormat("dpi", screen.densityDpi) else "Нет данных")
                    DataRow("Яркие цвета (HDR)", screen.hdr)
                }
                SectionCard("Процессор", "Мощность и частота") {
                    DataRow("Модель", cpu.model)
                    if (cpu.manufacturer.isNotBlank()) DataRow("Производитель", cpu.manufacturer)
                    DataRow("Количество ядер", cpu.cores.toString())
                    val bits = if (Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) "64-бит" else "32-бит"
                    DataRow("Разрядность", bits)
                    cpu.clusters?.let { DataRow("Частоты ядер", it) }
                    cpu.minFreq?.let { DataRow("Минимальная частота", it) }
                    cpu.maxFreq?.let { DataRow("Максимальная частота", it) }
                    DataRow("Платформа", cpu.hardware)
                    DataRow("Модель платы", cpu.board)
                    Spacer(Modifier.height(12.dp))
                    TrendChart("Температура процессора", cpuTemperatures, "°C", Color(0xFF6750A4), 0f..100f)
                    Text(
                        "Если данных нет, система не сообщает температуру процессора",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SectionCard("Камера", "Мегапиксели и характеристики") {
                    if (camera.count == 0) {
                        Text("Камеры не обнаружены", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        camera.back?.let { detail ->
                            Text("Основная камера", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            CameraRows(detail)
                            Spacer(Modifier.height(12.dp))
                        }
                        camera.front?.let { detail ->
                            Text("Фронтальная камера", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            CameraRows(detail)
                            Spacer(Modifier.height(12.dp))
                        }
                        DataRow("Всего камер", camera.count.toString())
                    }
                }
                SectionCard("Оперативная память", "Использование системной памяти") {
                    Text(ramHealth.label, color = ramHealth.color, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    DataRow("Всего", gib(totalRam))
                    DataRow("Занято", gib(usedRam))
                    DataRow("Свободно", gib(freeRam))
                }
                SectionCard("Датчики", trFormat("sensors_subtitle", availableSensors.size)) {
                    if (availableSensors.isEmpty()) Text("Датчики не обнаружены", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else availableSensors.forEach { sensor ->
                        Text("• ${friendlySensorName(sensor)}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Текущие показания", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    DataRow("Освещённость", sensors.light?.let { trFormat("lux", format(it)) } ?: missingSensor(availableSensors, Sensor.TYPE_LIGHT))
                    DataRow("Движение вбок", sensors.x?.let { format(it) } ?: missingSensor(availableSensors, Sensor.TYPE_ACCELEROMETER))
                    DataRow("Движение вперёд-назад", sensors.y?.let { format(it) } ?: missingSensor(availableSensors, Sensor.TYPE_ACCELEROMETER))
                    DataRow("Движение вверх-вниз", sensors.z?.let { format(it) } ?: missingSensor(availableSensors, Sensor.TYPE_ACCELEROMETER))
                }
                Text("Показания датчиков обновляются автоматически", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
                SectionCard(tr("Проверка мультитача"), tr("Коснитесь экрана пальцами")) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr("Нажмите «Начать тест», чтобы проверить количество одновременных касаний"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onStartMultitouch,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(tr("Начать тест"))
                    }
                }
            }
        }
    }
}
}

@Composable
private fun MultitouchTestScreen(onStop: () -> Unit) {
    val touches = remember { mutableStateMapOf<Long, Offset>() }
    val palette = listOf(
        Color(0xFFEF4444), Color(0xFFF59E0B), Color(0xFF22C55E), Color(0xFF3B82F6),
        Color(0xFFA855F7), Color(0xFFEC4899), Color(0xFF14B8A6), Color(0xFFFACC15),
        Color(0xFF8B5CF6), Color(0xFF06B6D4), Color(0xFFF97316), Color(0xFF84CC16)
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            if (change.pressed) {
                                touches[change.id.value] = change.position
                            } else {
                                touches.remove(change.id.value)
                            }
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            for ((id, position) in touches) {
                val color = palette[(id % palette.size).toInt()]
                drawCircle(color = color.copy(alpha = 0.35f), radius = 56.dp.toPx(), center = position)
                drawCircle(
                    color = color,
                    radius = 56.dp.toPx(),
                    center = position,
                    style = Stroke(width = 4.dp.toPx())
                )
            }
        }
        Text(
            text = trFormat("multitouch_count", touches.size),
            color = Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 56.dp)
        )
        Text(
            text = tr("Коснитесь экрана пальцами"),
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 14.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 128.dp)
        )
        Button(
            onClick = onStop,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp, vertical = 56.dp)
                .fillMaxWidth()
        ) {
            Text(tr("Остановить тест"))
        }
    }
}

@Composable
private fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    style: TextStyle = LocalTextStyle.current
) {
    MaterialText(
        text = tr(text),
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        lineHeight = lineHeight,
        style = style
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(
    selected: Int,
    themeMode: Int,
    backgroundIndex: Int,
    languageCode: String,
    dark: Boolean,
    onSelect: (Int) -> Unit,
    onThemeSelect: (Int) -> Unit,
    onBackgroundSelect: (Int) -> Unit,
    onLanguageSelect: (String) -> Unit,
    onBack: () -> Unit,
    onStartSoundTest: () -> Unit,
    onStopSoundTest: () -> Unit,
    onStartWaterEject: () -> Unit,
    onStopWaterEject: () -> Unit,
    soundTestPlaying: Boolean,
    waterEjectPlaying: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Назад"))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("НАСТРОЙКИ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text("Оформление", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }
        }
        SectionCard(tr("Язык"), tr("По умолчанию используется язык системы")) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                languageChoices.forEach { (code, label) ->
                    FilterChip(
                        selected = code == languageCode,
                        onClick = { onLanguageSelect(code) },
                        label = { Text(if (code == "system") tr(label) else label) }
                    )
                }
            }
        }
        SectionCard(tr("Тема"), tr("Светлая, тёмная или как в системе")) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                themeModes.forEachIndexed { index, label ->
                    FilterChip(
                        selected = index == themeMode,
                        onClick = { onThemeSelect(index) },
                        label = { Text(tr(label)) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                tr("В тёмной теме фон чёрный, а текст светлый. На Android 12 и новее цвета подстраиваются под обои."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (dark) {
            SectionCard(tr("Фон в тёмной теме"), tr("Цвет заднего фона при тёмной оформлении")) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    backgroundChoices.forEachIndexed { index, bg ->
                        val isSelected = index == backgroundIndex
                        FilterChip(
                            selected = isSelected,
                            onClick = { onBackgroundSelect(index) },
                            label = { Text(tr(bg.label)) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    tr("Выбранный фон используется вместо сплошного чёрного. При выборе «Система» цвета подстраиваются автоматически."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        SectionCard(tr("Цвет акцента"), tr("Основной цвет кнопок и заголовков")) {
            AccentPicker(selected = selected, onSelect = onSelect)
            Spacer(Modifier.height(8.dp))
            Text(
                tr("«Как обои» берёт цвета из оформления системы на Android 12 и новее. Остальные варианты задают цвет вручную."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        SectionCard(tr("GitHub"), tr("Оценить приложение на GitHub")) {
            val context = LocalContext.current
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = "Открыть GitHub") {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/yusibovismail803-glitch/Diagnostic"))
                        context.startActivity(intent)
                    }
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val starColor = MaterialTheme.colorScheme.primary
                    Canvas(
                        modifier = Modifier.size(24.dp),
                        onDraw = {
                            val centerX = size.width / 2f
                            val centerY = size.height / 2f
                            val outerRadius = size.minDimension / 2f
                            val innerRadius = outerRadius * 0.382f
                            val path = Path()
                            for (i in 0 until 10) {
                                val angle = (i * 36f - 90f) * Math.PI / 180
                                val radius = if (i % 2 == 0) outerRadius else innerRadius
                                val x = centerX + radius * Math.cos(angle).toFloat()
                                val y = centerY + radius * Math.sin(angle).toFloat()
                                if (i == 0) {
                                    path.moveTo(x, y)
                                } else {
                                    path.lineTo(x, y)
                                }
                            }
                            path.close()
                            drawPath(path, color = starColor)
                        }
                    )
                    Text(
                        tr("Поставить звезду на GitHub"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            tr("На GitHub нажмите «Star» возле названия репозитория"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    SectionCard(tr("Проверка звука"), tr("Проверьте динамик и микрофон")) {
        if (!soundTestPlaying) {
            Spacer(Modifier.height(8.dp))
            Text(
                tr("Нажмите «Начать тест», чтобы прослушать тестовый звук"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onStartSoundTest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(tr("Начать тест"))
            }
        }
        if (soundTestPlaying) {
            Spacer(Modifier.height(8.dp))
            Text(
                tr("Идёт воспроизведение…"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onStopSoundTest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(tr("Остановить"))
            }
        }
    }
    SectionCard(tr("Очистка динамика от воды"), tr("Звуковая волна вытесняет воду из динамика")) {
        if (!waterEjectPlaying) {
            Spacer(Modifier.height(8.dp))
            Text(
                tr("Нажмите «Начать тест», чтобы запустить очистку"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onStartWaterEject,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(tr("Начать тест"))
            }
        }
        if (waterEjectPlaying) {
            Spacer(Modifier.height(8.dp))
            Text(
                tr("Идёт очистка…"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onStopWaterEject,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(tr("Остановить"))
            }
        }
    }
}

@Composable
private fun AccentPicker(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Цвет", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        accentChoices.forEachIndexed { index, accent ->
            val isSelected = index == selected
            val brush = if (accent.auto) {
                Brush.sweepGradient(
                    listOf(
                        Color(0xFF6750A4),
                        Color(0xFF0061A4),
                        Color(0xFF2E6B3E),
                        Color(0xFFB46000),
                        Color(0xFF9C4146),
                        Color(0xFF006A6A)
                    )
                )
            } else Brush.linearGradient(listOf(accent.color, accent.color))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(brush)
                    .border(
                        width = if (isSelected) 3.dp else 2.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                        shape = CircleShape
                    )
                    .clickable(onClickLabel = accent.label) { onSelect(index) }
            )
        }
    }
}

@Composable
private fun HealthBanner(health: Health) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = health.color.copy(alpha = 0.13f))
    ) {
        Column(Modifier.padding(20.dp)) {
            Text("ОБЩАЯ ОЦЕНКА", style = MaterialTheme.typography.labelLarge, color = health.color, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(health.label, fontSize = 36.sp, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold, color = health.color)
            Text("По состоянию батареи и свободной памяти", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TrendChart(
    title: String,
    values: List<Float>,
    unit: String,
    color: Color,
    range: ClosedFloatingPointRange<Float>
) {
    val outline = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val min = range.start
    val span = (range.endInclusive - min).coerceAtLeast(1f)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                values.lastOrNull()?.let { "${format(it)}$unit" } ?: "Нет данных",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
        Spacer(Modifier.height(6.dp))
        if (values.size < 2) {
            Text("Измерения каждые 3 секунды — пока мало точек", style = MaterialTheme.typography.bodySmall, color = muted)
        } else {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            ) {
                for (i in 0..3) {
                    val y = size.height * i / 3f
                    drawLine(outline.copy(alpha = 0.45f), Offset(0f, y), Offset(size.width, y), 1f)
                }
                val step = size.width / (values.size - 1)
                val points = values.mapIndexed { index, value ->
                    val y = size.height - (((value - min) / span).coerceIn(0f, 1f) * size.height * 0.84f + size.height * 0.08f)
                    Offset(index * step, y)
                }
                val path = Path()
                points.forEachIndexed { index, point ->
                    if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
                }
                drawPath(path, color, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(color, radius = 4.dp.toPx(), center = points.last())
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${format(min)}$unit", style = MaterialTheme.typography.labelSmall, color = muted)
                Text(trFormat("points_3s", values.size), style = MaterialTheme.typography.labelSmall, color = muted)
                Text("${format(range.endInclusive)}$unit", style = MaterialTheme.typography.labelSmall, color = muted)
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun DataRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun CameraRows(camera: CameraDetail) {
    DataRow("Разрешение", megapixels(camera.megapixels))
    camera.aperture?.let { DataRow("Светосила", "f/${format(it)}") }
    camera.focalLength?.let { DataRow("Фокусное расстояние", trFormat("mm", format(it))) }
    if (camera.sensorWidth != null && camera.sensorHeight != null) {
        DataRow("Размер матрицы", trFormat("sensor_size_mm", format(camera.sensorWidth), format(camera.sensorHeight)))
    }
    DataRow("Вспышка", if (camera.flash) "Есть" else "Нет")
    DataRow("Стабилизация", if (camera.ois) "Есть" else "Нет")
}

private fun readScreen(context: Context): ScreenInfo = runCatching {
    val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    val display = wm.defaultDisplay
    val metrics = context.resources.displayMetrics
    val width = metrics.widthPixels
    val height = metrics.heightPixels
    var maxHz = 0f
    var currentHz = display.refreshRate
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        maxHz = display.supportedModes.maxOfOrNull { it.refreshRate } ?: currentHz
        currentHz = display.mode.refreshRate
    }
    val diagonal = if (metrics.xdpi > 0f && metrics.ydpi > 0f && width > 0 && height > 0) {
        val widthInches = width / metrics.xdpi
        val heightInches = height / metrics.ydpi
        kotlin.math.sqrt(widthInches * widthInches + heightInches * heightInches)
    } else 0f
    val aspect = if (width > 0 && height > 0) {
        val divisor = gcd(width, height)
        "${width / divisor}:${height / divisor}"
    } else ""
    ScreenInfo(
        width = width,
        height = height,
        maxHz = maxHz,
        currentHz = currentHz,
        densityDpi = metrics.densityDpi,
        diagonalInches = diagonal,
        aspectRatio = aspect,
        hdr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) readHdr(display) else "Нет"
    )
}.getOrElse {
    ScreenInfo(densityDpi = context.resources.displayMetrics.densityDpi)
}

private fun readHdr(display: Display): String = runCatching {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return@runCatching "Нет"
    val types = display.hdrCapabilities?.supportedHdrTypes ?: intArrayOf()
    if (types.isEmpty()) "Нет" else types.joinToString(", ") { type ->
        when (type) {
            Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
            Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
            Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
            Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
            else -> "HDR"
        }
    }
}.getOrDefault("Нет")

private fun gcd(a: Int, b: Int): Int {
    var x = a
    var y = b
    while (y != 0) {
        val t = y
        y = x % y
        x = t
    }
    return if (x == 0) 1 else x
}

private fun readCamera(context: Context): CameraInfo = runCatching {
    val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    val details = manager.cameraIdList.mapNotNull { id ->
        runCatching {
            val characteristics = manager.getCameraCharacteristics(id)
            val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val jpegSizes = map?.getOutputSizes(android.graphics.ImageFormat.JPEG)
            val maxJpeg = jpegSizes?.maxByOrNull { it.width.toLong() * it.height.toLong() }
            val pixelArray = characteristics.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
            val mpSize = maxJpeg ?: pixelArray
            val megapixels = mpSize?.let { it.width.toDouble() * it.height.toDouble() / 1_000_000.0 } ?: 0.0
            val physical = characteristics.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            val apertures = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
            val focalLengths = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            val stabilization = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            CameraDetail(
                facing = characteristics.get(CameraCharacteristics.LENS_FACING) ?: CameraCharacteristics.LENS_FACING_FRONT,
                megapixels = megapixels,
                aperture = apertures?.firstOrNull(),
                focalLength = focalLengths?.firstOrNull(),
                sensorWidth = physical?.width,
                sensorHeight = physical?.height,
                flash = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true,
                ois = stabilization?.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON) == true
            )
        }.getOrNull()
    }
    CameraInfo(count = details.size, details = details)
}.getOrElse { CameraInfo() }

private fun readSocModel(): String {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val soc = Build.SOC_MODEL
        if (!soc.isNullOrBlank() && !soc.equals("unknown", ignoreCase = true)) return soc
    }
    runCatching {
        java.io.File("/proc/cpuinfo").readLines()
            .firstOrNull { it.startsWith("Hardware", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
    }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
    return Build.HARDWARE.ifBlank { "Неизвестно" }
}

private fun readCpuInfo(): CpuInfo {
    val cores = Runtime.getRuntime().availableProcessors()
    val maxFreqs = (0 until cores).mapNotNull { index -> readCpuFreq(index, "cpuinfo_max_freq") }
    val minFreqs = (0 until cores).mapNotNull { index -> readCpuFreq(index, "cpuinfo_min_freq") }
    val clusters = if (maxFreqs.isNotEmpty()) {
        maxFreqs.groupingBy { it }.eachCount().entries
            .sortedByDescending { it.key }
            .joinToString(" + ") { "${it.value}×${formatGhz(it.key)}" }
    } else null
    val socManufacturer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val raw = Build.SOC_MANUFACTURER
        if (raw.isNullOrBlank() || raw.equals("unknown", ignoreCase = true)) "" else raw
    } else ""
    return CpuInfo(
        model = readSocModel(),
        manufacturer = socManufacturer,
        hardware = Build.HARDWARE.ifBlank { "—" },
        board = Build.BOARD.ifBlank { "—" },
        cores = cores,
        architecture = Build.SUPPORTED_ABIS.firstOrNull() ?: "—",
        maxFreq = maxFreqs.maxOrNull()?.let { formatGhz(it) },
        minFreq = minFreqs.minOrNull()?.let { formatGhz(it) },
        clusters = clusters
    )
}

private fun readCpuFreq(index: Int, file: String): Long? = runCatching {
    java.io.File("/sys/devices/system/cpu/cpu$index/cpufreq/$file").readText().trim().toLong()
}.getOrNull()

private fun readCpuTemperature(): Float? {
    val zones = runCatching { java.io.File("/sys/class/thermal").listFiles().orEmpty() }.getOrDefault(emptyArray<java.io.File>())
    val readings = zones.mapNotNull { zone ->
        runCatching {
            val type = runCatching { java.io.File(zone, "type").readText().trim().lowercase(Locale.getDefault()) }.getOrDefault("")
            val raw = java.io.File(zone, "temp").readText().trim().toFloatOrNull() ?: return@runCatching null
            val celsius = when {
                raw > 2000f -> raw / 1000f
                raw in 200f..1000f -> raw / 10f
                else -> raw
            }
            if (celsius in 0f..120f) type to celsius else null
        }.getOrNull()
    }
    val candidates = listOf(
        readings.filter { it.first.contains("cpu") },
        readings.filter { it.first.contains("soc") },
        readings.filter { it.first.contains("tsens") },
        readings
    ).firstOrNull { it.isNotEmpty() }
    return candidates?.maxByOrNull { it.second }?.second
}

private fun formatGhz(khz: Long): String = trFormat("ghz", khz / 1_000_000.0)

private fun readDesignCapacityMah(context: Context): Int {
    val powerProfile = runCatching {
        val cls = Class.forName("com.android.internal.os.PowerProfile")
        val ctor = cls.getConstructor(Context::class.java)
        val instance = ctor.newInstance(context)
        val method = cls.getMethod("getBatteryCapacity")
        (method.invoke(instance) as? Double)?.roundToInt() ?: 0
    }.getOrDefault(0)
    if (powerProfile in 500..30000) return powerProfile
    val paths = listOf(
        "/sys/class/power_supply/battery/charge_full_design",
        "/sys/class/power_supply/battery/energy_full_design",
        "/sys/class/power_supply/battery/charge_full",
        "/sys/class/power_supply/battery/charge_counter"
    )
    for (path in paths) {
        val raw = runCatching { java.io.File(path).readText().trim() }.getOrNull() ?: continue
        val value = raw.toDoubleOrNull() ?: continue
        val mah = when {
            path.endsWith("energy_full_design") -> {
                val mv = runCatching { java.io.File("/sys/class/power_supply/battery/voltage_now").readText().trim().toDouble() }.getOrNull() ?: 3850000.0
                val voltageUv = if (mv > 100000) mv else mv * 1000
                (value / voltageUv * 1_000_000.0).roundToInt()
            }
            path.endsWith("charge_counter") -> 0
            value > 100000 -> (value / 1000.0).roundToInt()
            value in 500.0..30000.0 -> value.roundToInt()
            else -> 0
        }
        if (mah in 500..30000) return mah
    }
    return 0
}

private fun readCurrentCapacityMah(): Int {
    val paths = listOf(
        "/sys/class/power_supply/battery/charge_full",
        "/sys/class/power_supply/battery/energy_full"
    )
    for (path in paths) {
        val raw = runCatching { java.io.File(path).readText().trim() }.getOrNull() ?: continue
        val value = raw.toDoubleOrNull() ?: continue
        val mah = when {
            path.endsWith("energy_full") -> {
                val mv = runCatching { java.io.File("/sys/class/power_supply/battery/voltage_now").readText().trim().toDouble() }.getOrNull() ?: 3850000.0
                val voltageUv = if (mv > 100000) mv else mv * 1000
                (value / voltageUv * 1_000_000.0).roundToInt()
            }
            value > 100000 -> (value / 1000.0).roundToInt()
            value in 500.0..30000.0 -> value.roundToInt()
            else -> 0
        }
        if (mah in 500..30000) return mah
    }
    return 0
}

private fun batteryHealth(battery: BatteryInfo): Health = when {
    battery.temperature > 45f || battery.voltage in 1..3299 ->
        Health(
            tr("Худшее"),
            Color(0xFFB42318),
            tr(
                when {
                    battery.temperature > 45f && battery.voltage in 1..3299 -> "Критическая температура и глубокий разряд"
                    battery.temperature > 45f -> "Критическая температура батареи"
                    else -> "Глубокий разряд батареи"
                }
            ),
            3
        )
    battery.temperature > 40f -> Health(tr("Плохое"), Color(0xFFC2410C), tr("Температура батареи высокая"), 2)
    battery.temperature > 35f -> Health(tr("Нормально"), Color(0xFF9A6700), rank = 1)
    battery.level < 20 && !battery.plugged ->
        Health(tr("Нормально"), Color(0xFF9A6700), tr("Низкий заряд, требуется зарядка"), 1)
    else -> Health(tr("Хорошее"), Color(0xFF18794E), rank = 0)
}

private fun batteryHealthName(code: Int): String = tr(
    when (code) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Хорошее"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Перегрев"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Изношена"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Перенапряжение"
        BatteryManager.BATTERY_HEALTH_COLD -> "Переохлаждение"
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Сбой"
        else -> "Неизвестно"
    }
)

private fun prettyVendor(value: String): String = when {
    value.isBlank() -> tr("Неизвестно")
    else -> value.lowercase(Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) }
}

private fun friendlySensorName(sensor: Sensor): String {
    if (isLightSensor(sensor)) return "Датчик освещённости"
    val name = when (sensor.type) {
        Sensor.TYPE_ACCELEROMETER -> "Акселерометр — наклон и движение"
        Sensor.TYPE_ACCELEROMETER_UNCALIBRATED -> "Акселерометр без калибровки"
        Sensor.TYPE_MAGNETIC_FIELD -> "Магнитометр — компас"
        Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED -> "Магнитометр без калибровки"
        Sensor.TYPE_GYROSCOPE -> "Гироскоп — вращение телефона"
        Sensor.TYPE_GYROSCOPE_UNCALIBRATED -> "Гироскоп без калибровки"
        Sensor.TYPE_LIGHT -> "Датчик освещённости"
        Sensor.TYPE_PROXIMITY -> "Датчик приближения (гасит экран у уха)"
        Sensor.TYPE_PRESSURE -> "Барометр — атмосферное давление"
        Sensor.TYPE_GRAVITY -> "Направление силы тяжести"
        Sensor.TYPE_LINEAR_ACCELERATION -> "Ускорение движения"
        Sensor.TYPE_ROTATION_VECTOR -> "Ориентация в пространстве"
        Sensor.TYPE_GAME_ROTATION_VECTOR -> "Поворот телефона для игр"
        Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> "Поворот по компасу"
        Sensor.TYPE_RELATIVE_HUMIDITY -> "Влажность воздуха"
        Sensor.TYPE_AMBIENT_TEMPERATURE -> "Температура воздуха"
        Sensor.TYPE_STEP_COUNTER -> "Шагомер — счётчик шагов"
        Sensor.TYPE_STEP_DETECTOR -> "Шагомер — детектор шагов"
        Sensor.TYPE_HEART_RATE -> "Пульсометр — частота пульса"
        Sensor.TYPE_HEART_BEAT -> "Датчик сердцебиения"
        Sensor.TYPE_SIGNIFICANT_MOTION -> "Датчик заметного движения"
        Sensor.TYPE_MOTION_DETECT -> "Датчик движения"
        Sensor.TYPE_STATIONARY_DETECT -> "Датчик покоя"
        Sensor.TYPE_POSE_6DOF -> "Положение телефона в пространстве"
        Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT -> "Снятие телефона с тела"
        Sensor.TYPE_HINGE_ANGLE -> "Угол сгиба (складной телефон)"
        Sensor.TYPE_HEAD_TRACKER -> "Положение головы"
        Sensor.TYPE_ORIENTATION -> "Наклон и поворот телефона"
        else -> null
    }
    if (name != null) return name
    return if (appLanguage() == "ru") trFormat("sensor_type", sensor.type) else sensor.name
}

private fun isLightSensor(sensor: Sensor): Boolean =
    sensor.type == Sensor.TYPE_LIGHT || sensor.stringType == Sensor.STRING_TYPE_LIGHT

private fun missingSensor(sensors: List<Sensor>, type: Int): String {
    val present = if (type == Sensor.TYPE_LIGHT) sensors.any { isLightSensor(it) } else sensors.any { it.type == type }
    return tr(if (present) "Ожидание данных" else "Нет датчика")
}

private fun megapixels(mp: Double): String = trFormat("mp", mp)
private fun volts(millivolts: Int): String =
    if (millivolts > 0) trFormat("volts", millivolts / 1000f) else "—"
private fun gib(bytes: Long): String = trFormat("gb", bytes / (1024.0 * 1024.0 * 1024.0))
private fun format(value: Float): String = String.format(Locale.getDefault(), "%.1f", value)

private fun downloadTest(url: URL): Long {
    val conn = url.openConnection() as HttpURLConnection
    conn.connectTimeout = 8000
    conn.readTimeout = 15000
    var total = 0L
    try {
        val input = conn.inputStream
        val buffer = ByteArray(64 * 1024)
        val deadline = System.currentTimeMillis() + 6000
        while (System.currentTimeMillis() < deadline) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
        }
        input.close()
    } finally {
        conn.disconnect()
    }
    return total
}

private fun uploadTest(url: URL): Long {
    val uploadBytes = 2_000_000L
    val conn = url.openConnection() as HttpURLConnection
    conn.connectTimeout = 8000
    conn.readTimeout = 15000
    conn.doOutput = true
    conn.requestMethod = "POST"
    conn.setRequestProperty("Content-Type", "application/octet-stream")
    conn.setFixedLengthStreamingMode(uploadBytes)
    val chunk = ByteArray(64 * 1024)
    var total = 0L
    try {
        val output = conn.outputStream
        while (total < uploadBytes) {
            val toWrite = min(chunk.size.toLong(), uploadBytes - total).toInt()
            output.write(chunk, 0, toWrite)
            total += toWrite
        }
        output.flush()
        output.close()
        conn.responseCode
    } finally {
        conn.disconnect()
    }
    return total
}


