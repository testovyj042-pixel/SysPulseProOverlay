package com.syspulse.pro.telemetry

import android.content.Context
import com.syspulse.pro.core.CoreStat
import com.syspulse.pro.core.EngineMode
import com.syspulse.pro.core.TelemetrySnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Single source of device telemetry for the whole app.
 *
 * Engine selection:
 *  - ROOT: a persistent `su` shell reads /proc/stat, cpufreq, GPU, thermal and SurfaceFlinger.
 *  - SHIZUKU: a persistent Shizuku `sh` shell runs the same batch, plus `top -n 1` as a CPU fallback.
 *  - STANDARD: public APIs only (RAM, battery, traffic, Choreographer FPS).
 *
 * Shell failures or timeouts drop back to STANDARD; the user can reconnect at any time.
 */
class TelemetryProvider(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val reader = SystemReader(context)
    private val fpsCounter = FpsCounter()
    private val cpuTracker = CpuLoadTracker()
    private val shellMutex = Mutex()

    private val script: String by lazy {
        context.assets.open(SCRIPT_ASSET).bufferedReader().use { it.readText() }
    }

    private val _mode = MutableStateFlow(EngineMode.STANDARD)
    val mode: StateFlow<EngineMode> = _mode.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _snapshot = MutableStateFlow(TelemetrySnapshot())
    val snapshot: StateFlow<TelemetrySnapshot> = _snapshot.asStateFlow()

    private val _history = MutableStateFlow<List<TelemetrySnapshot>>(emptyList())
    val history: StateFlow<List<TelemetrySnapshot>> = _history.asStateFlow()

    @Volatile
    private var shell: PersistentShell? = null
    private var loop: Job? = null

    init {
        // Connect automatically as soon as the user grants Shizuku permission.
        scope.launch {
            ShizukuManager.granted.filter { it }.collect {
                if (shell == null) connectShizuku()
            }
        }
    }

    /** Starts the sampling loop. Safe to call repeatedly. */
    fun start(intervalMs: Long = 750L) {
        if (loop?.isActive == true) return
        fpsCounter.start()
        loop = scope.launch {
            while (isActive) {
                val began = System.currentTimeMillis()
                val snap = sample()
                _snapshot.value = snap
                _history.value = (_history.value + snap).takeLast(HISTORY_SIZE)
                val spent = System.currentTimeMillis() - began
                delay((intervalMs - spent).coerceAtLeast(150L))
            }
        }
    }

    fun stop() {
        loop?.cancel()
        loop = null
        fpsCounter.stop()
    }

    /** Opens the root shell. Blocks until the user answers the root manager prompt or it times out. */
    suspend fun requestRoot(): Boolean = shellMutex.withLock {
        _busy.value = true
        try {
            disconnectLocked()
            val opened = PersistentShell.openRoot() ?: return@withLock false
            val uid = opened.run("id -u", timeoutMs = ROOT_PROMPT_TIMEOUT_MS)?.lastOrNull()?.trim()
            if (uid == "0") {
                shell = opened
                _mode.value = EngineMode.ROOT
                true
            } else {
                opened.close()
                false
            }
        } finally {
            _busy.value = false
        }
    }

    /** Opens a Shizuku shell. Returns false if permission is missing or the service is down. */
    suspend fun connectShizuku(): Boolean = shellMutex.withLock {
        if (!ShizukuManager.hasPermission()) return@withLock false
        _busy.value = true
        try {
            disconnectLocked()
            val opened = withContext(Dispatchers.IO) { ShizukuManager.openShell() } ?: return@withLock false
            val ok = opened.run("echo ok", timeoutMs = SHELL_TIMEOUT_MS)?.firstOrNull() == "ok"
            if (ok) {
                shell = opened
                _mode.value = EngineMode.SHIZUKU
                true
            } else {
                opened.close()
                false
            }
        } finally {
            _busy.value = false
        }
    }

    /** Closes the privileged shell and returns to standard mode. */
    suspend fun disconnect() = shellMutex.withLock { disconnectLocked() }

    private fun disconnectLocked() {
        shell?.close()
        shell = null
        _mode.value = EngineMode.STANDARD
    }

    private suspend fun sample(): TelemetrySnapshot {
        val base = reader.read()
        val standardFps = fpsCounter.sampleFps()

        val current = shell
        val reading: ShellReading? = if (current != null && current.alive) readShell(current) else null
        if (current != null && !current.alive) {
            // Shell timed out or died: fall back and let the user reconnect.
            if (shell === current) shell = null
            _mode.value = EngineMode.STANDARD
        }

        return TelemetrySnapshot(
            timestampMs = System.currentTimeMillis(),
            mode = _mode.value,
            cpuTotalPct = reading?.cpuTotal,
            cores = buildCores(reading),
            gpuPct = reading?.gpuPct,
            gpuMhz = reading?.gpuMhz,
            fps = if (reading != null) reading.fps else standardFps,
            socTempC = reading?.socTempC,
            batteryTempC = base.batteryTempC,
            batteryMa = base.batteryMa,
            batteryW = base.batteryW,
            ramUsedMb = base.ramUsedMb,
            ramTotalMb = base.ramTotalMb,
            netDownKbs = base.netDownKbs,
            netUpKbs = base.netUpKbs
        )
    }

    private suspend fun readShell(sh: PersistentShell): ShellReading? {
        val lines = sh.run(script, timeoutMs = SHELL_TIMEOUT_MS) ?: return null
        val sections = splitSections(lines)

        val loads = cpuTracker.update(Parsers.parseProcStat(sections["STAT"].orEmpty()))
        val total = loads["cpu"] ?: Parsers.loadFromTop(sections["TOP"].orEmpty())

        val coreLoads = HashMap<Int, Float>()
        for ((key, value) in loads) {
            if (key == "cpu") continue
            key.removePrefix("cpu").toIntOrNull()?.let { coreLoads[it] = value }
        }

        val gpu = Parsers.parseGpu(sections["GPU"].orEmpty())
        return ShellReading(
            cpuTotal = total,
            coreLoads = coreLoads,
            freqs = Parsers.parseCpuFreqs(sections["FREQ"].orEmpty()),
            gpuPct = gpu.busyPct,
            gpuMhz = gpu.mhz,
            socTempC = Parsers.hottestSocTemp(sections["THERMAL"].orEmpty()),
            fps = Parsers.fpsFromLatency(sections["FPS"].orEmpty(), System.nanoTime())
        )
    }

    private fun buildCores(reading: ShellReading?): List<CoreStat> {
        if (reading == null) return emptyList()
        val indices = (reading.coreLoads.keys + reading.freqs.keys).sorted()
        return indices.map { CoreStat(it, reading.coreLoads[it], reading.freqs[it]) }
    }

    private data class ShellReading(
        val cpuTotal: Float?,
        val coreLoads: Map<Int, Float>,
        val freqs: Map<Int, Int>,
        val gpuPct: Float?,
        val gpuMhz: Int?,
        val socTempC: Float?,
        val fps: Float?
    )

    companion object {
        const val HISTORY_SIZE = 120
        private const val SCRIPT_ASSET = "telemetry.sh"
        private const val SHELL_TIMEOUT_MS = 4_000L
        private const val ROOT_PROMPT_TIMEOUT_MS = 30_000L
    }
}
