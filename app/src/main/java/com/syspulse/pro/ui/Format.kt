package com.syspulse.pro.ui

import com.syspulse.pro.core.Metric
import com.syspulse.pro.core.TelemetrySnapshot
import kotlin.math.roundToInt

/** Formats a nullable number, showing a dash when the metric is unavailable in the current mode. */
fun fmtNum(value: Float?, suffix: String = "", decimals: Int = 0): String {
    if (value == null) return "—"
    return if (decimals == 0) {
        "${value.roundToInt()}$suffix"
    } else {
        "%.${decimals}f$suffix".format(value)
    }
}

/** One short text segment per enabled metric, in a fixed display order. */
fun overlaySegments(snap: TelemetrySnapshot, metrics: Set<Metric>): List<String> {
    return Metric.values().filter { it in metrics }.map { metric ->
        when (metric) {
            Metric.FPS -> "FPS ${fmtNum(snap.fps)}"
            Metric.CPU -> "CPU ${fmtNum(snap.cpuTotalPct, "%")} ${snap.maxCoreFreqMhz?.let { "$it МГц" } ?: "—"}"
            Metric.GPU -> "GPU ${fmtNum(snap.gpuPct, "%")} ${fmtNum(snap.gpuMhz?.toFloat(), " МГц")}"
            Metric.TEMP -> "SoC ${fmtNum(snap.socTempC, "°")} · Бат ${fmtNum(snap.batteryTempC, "°")}"
            Metric.RAM -> "RAM ${fmtNum(snap.ramUsedPct, "%")}"
            Metric.CURRENT -> "${fmtNum(snap.batteryMa?.toFloat(), " мА")} · ${fmtNum(snap.batteryW, " Вт", 1)}"
            Metric.NET -> "↓${fmtNum(snap.netDownKbs)} ↑${fmtNum(snap.netUpKbs)} КБ/с"
        }
    }
}
