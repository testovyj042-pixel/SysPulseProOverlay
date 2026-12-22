package com.syspulse.pro.core

/** Which telemetry engine is currently feeding the dashboard. */
enum class EngineMode(val label: String) {
    ROOT("Root / KernelSU активен"),
    SHIZUKU("Shizuku активен"),
    STANDARD("Обычный режим")
}

/** One logical CPU core: load in percent and current frequency in MHz (null if unavailable). */
data class CoreStat(
    val index: Int,
    val loadPct: Float?,
    val freqMhz: Int?
)

/** Immutable point-in-time view of the device. Null means "not available in this mode". */
data class TelemetrySnapshot(
    val timestampMs: Long = System.currentTimeMillis(),
    val mode: EngineMode = EngineMode.STANDARD,
    val cpuTotalPct: Float? = null,
    val cores: List<CoreStat> = emptyList(),
    val gpuPct: Float? = null,
    val gpuMhz: Int? = null,
    val fps: Float? = null,
    val socTempC: Float? = null,
    val batteryTempC: Float? = null,
    val batteryMa: Int? = null,
    val batteryW: Float? = null,
    val ramUsedMb: Long? = null,
    val ramTotalMb: Long? = null,
    val netDownKbs: Float? = null,
    val netUpKbs: Float? = null
) {
    val maxCoreFreqMhz: Int? get() = cores.mapNotNull { it.freqMhz }.maxOrNull()
    val ramUsedPct: Float?
        get() = if (ramUsedMb != null && ramTotalMb != null && ramTotalMb > 0) {
            ramUsedMb * 100f / ramTotalMb
        } else null
}

/** Metrics a user can show in the floating overlay. */
enum class Metric(val label: String) {
    FPS("FPS"),
    CPU("CPU % + МГц"),
    GPU("GPU %"),
    TEMP("Темп SoC/Бат"),
    RAM("RAM"),
    CURRENT("Ток (мА/Вт)"),
    NET("Сеть (↓/↑)")
}

enum class OverlayStyle(val label: String) {
    COMPACT("Компактная строка"),
    CARD("Расширенная карточка")
}

data class OverlaySettings(
    val metrics: Set<Metric> = setOf(Metric.FPS, Metric.CPU, Metric.GPU, Metric.TEMP),
    val style: OverlayStyle = OverlayStyle.COMPACT,
    val opacity: Float = 0.8f,
    val fontSp: Float = 12f,
    val clickThrough: Boolean = true,
    val posX: Int = 0,
    val posY: Int = 0
)
