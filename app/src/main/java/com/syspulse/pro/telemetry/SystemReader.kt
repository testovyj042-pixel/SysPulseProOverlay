package com.syspulse.pro.telemetry

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.view.Choreographer

/** Values that work without root or Shizuku. */
data class BaseReading(
    val ramUsedMb: Long?,
    val ramTotalMb: Long?,
    val batteryTempC: Float?,
    val batteryMa: Int?,
    val batteryW: Float?,
    val netDownKbs: Float?,
    val netUpKbs: Float?
)

/** Reads RAM, battery and network counters through public Android APIs. */
class SystemReader(private val context: Context) {

    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    private var lastRx = -1L
    private var lastTx = -1L
    private var lastNetNs = 0L

    fun read(): BaseReading {
        val (ramUsed, ramTotal) = readRam()
        val (temp, voltageMv) = readBatteryIntent()
        val currentUa = runCatching {
            batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        }.getOrDefault(Int.MIN_VALUE)
        val batteryMa = if (currentUa != Int.MIN_VALUE) currentUa / 1000 else null
        // mA * mV = microwatts; divide by 1e6 to get watts.
        val batteryW = if (batteryMa != null && voltageMv != null) {
            kotlin.math.abs(batteryMa) * voltageMv / 1_000_000f
        } else null
        val (down, up) = readNetworkKbs()
        return BaseReading(
            ramUsedMb = ramUsed,
            ramTotalMb = ramTotal,
            batteryTempC = temp,
            batteryMa = batteryMa,
            batteryW = batteryW,
            netDownKbs = down,
            netUpKbs = up
        )
    }

    private fun readRam(): Pair<Long?, Long?> {
        return runCatching {
            val info = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(info)
            val totalMb = info.totalMem / (1024 * 1024)
            val usedMb = (info.totalMem - info.availMem) / (1024 * 1024)
            usedMb to totalMb
        }.getOrDefault(null to null)
    }

    /** Returns battery temperature in °C and voltage in mV from the sticky broadcast. */
    private fun readBatteryIntent(): Pair<Float?, Int?> {
        val intent: Intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return null to null
        val tenthsC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val mv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        val temp = if (tenthsC != Int.MIN_VALUE) tenthsC / 10f else null
        val volt = if (mv > 0) mv else null
        return temp to volt
    }

    private fun readNetworkKbs(): Pair<Float?, Float?> {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) {
            return null to null
        }
        val now = System.nanoTime()
        val previousNs = lastNetNs
        val result = if (lastRx >= 0 && previousNs > 0L) {
            val seconds = (now - previousNs) / 1e9f
            if (seconds > 0f) {
                ((rx - lastRx) / 1024f / seconds).coerceAtLeast(0f) to
                    ((tx - lastTx) / 1024f / seconds).coerceAtLeast(0f)
            } else null to null
        } else null to null
        lastRx = rx
        lastTx = tx
        lastNetNs = now
        return result
    }
}

/**
 * Frame counter based on Choreographer. Counts frames drawn by this process.
 * Used as the FPS source in standard mode.
 */
class FpsCounter {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val choreographer: Choreographer by lazy { Choreographer.getInstance() }

    @Volatile
    private var frames = 0L
    @Volatile
    private var running = false

    private var lastFrames = 0L
    private var lastNs = 0L

    private val callback: Choreographer.FrameCallback = Choreographer.FrameCallback {
        frames++
        if (running) choreographer.postFrameCallback(callback)
    }

    fun start() {
        if (running) return
        running = true
        mainHandler.post { choreographer.postFrameCallback(callback) }
    }

    fun stop() {
        running = false
        mainHandler.post { choreographer.removeFrameCallback(callback) }
    }

    /** Average FPS since the previous call. Returns null on the first call. */
    fun sampleFps(): Float? {
        val now = System.nanoTime()
        val current = frames
        if (lastNs == 0L) {
            lastNs = now
            lastFrames = current
            return null
        }
        val seconds = (now - lastNs) / 1e9f
        val fps = if (seconds > 0f) (current - lastFrames) / seconds else null
        lastNs = now
        lastFrames = current
        return fps
    }
}
