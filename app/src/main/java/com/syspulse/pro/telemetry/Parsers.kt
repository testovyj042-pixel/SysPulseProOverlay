package com.syspulse.pro.telemetry

/** Cumulative jiffies for one CPU line of /proc/stat. */
data class CpuTimes(val total: Long, val idle: Long)

/** Values read from the GPU sysfs nodes. */
data class GpuReading(val busyPct: Float?, val mhz: Int?)

/** Splits the batch script output into named sections introduced by "@NAME" lines. */
fun splitSections(lines: List<String>): Map<String, List<String>> {
    val map = LinkedHashMap<String, List<String>>()
    var current: MutableList<String>? = null
    for (line in lines) {
        if (line.startsWith("@")) {
            val list = mutableListOf<String>()
            current = list
            map[line.drop(1).trim()] = list
        } else {
            current?.add(line)
        }
    }
    return map
}

object Parsers {

    private val whitespace = Regex("\\s+")
    private val cpuName = Regex("^cpu\\d*$")
    private val freqLine = Regex("""cpu(\d+)/cpufreq/scaling_cur_freq\s+(\d+)""")
    private val socZone = Regex("cpu|soc|tsens", RegexOption.IGNORE_CASE)
    private val topIdle = Regex("""(?i)idle\D{0,3}(\d+(?:\.\d+)?)\s*%""")

    /** Parses /proc/stat into "cpu" (aggregate) and "cpuN" entries. */
    fun parseProcStat(lines: List<String>): Map<String, CpuTimes> {
        val result = LinkedHashMap<String, CpuTimes>()
        for (line in lines) {
            if (!line.startsWith("cpu")) continue
            val parts = line.trim().split(whitespace)
            val name = parts[0]
            if (!cpuName.matches(name)) continue
            val values = parts.drop(1).mapNotNull { it.toLongOrNull() }
            if (values.size < 4) continue
            // user nice system idle iowait irq softirq steal
            val total = values.take(8).sum()
            val idle = values[3] + (values.getOrNull(4) ?: 0L)
            result[name] = CpuTimes(total, idle)
        }
        return result
    }

    /** Maps core index to current frequency in MHz from scaling_cur_freq lines (kHz). */
    fun parseCpuFreqs(lines: List<String>): Map<Int, Int> {
        val result = HashMap<Int, Int>()
        for (line in lines) {
            val m = freqLine.find(line) ?: continue
            val index = m.groupValues[1].toIntOrNull() ?: continue
            val khz = m.groupValues[2].toIntOrNull() ?: continue
            result[index] = khz / 1000
        }
        return result
    }

    /** Hottest thermal zone whose type looks like CPU/SoC. Values above 1000 are millidegrees. */
    fun hottestSocTemp(lines: List<String>): Float? {
        return lines.mapNotNull { line ->
            val parts = line.trim().split(whitespace)
            if (parts.size < 2 || !socZone.containsMatchIn(parts[0])) return@mapNotNull null
            val raw = parts[1].toFloatOrNull() ?: return@mapNotNull null
            if (raw > 1000f) raw / 1000f else raw
        }.maxOrNull()
    }

    /** Reads key=value lines from the GPU section. Adreno (kgsl) first, Mali utilization as fallback. */
    fun parseGpu(lines: List<String>): GpuReading {
        val kv = lines.mapNotNull { line ->
            val i = line.indexOf('=')
            if (i > 0) line.substring(0, i) to line.substring(i + 1).trim() else null
        }.toMap()
        val busy = kv["busy"]?.toFloatOrNull()?.takeIf { it >= 0f }
            ?: kv["mali"]?.toFloatOrNull()?.takeIf { it >= 0f }
        val mhz = kv["mhz"]?.toIntOrNull()?.takeIf { it > 0 }
        return GpuReading(busy?.coerceIn(0f, 100f), mhz)
    }

    /** Parses SurfaceFlinger `--latency` output and counts frames presented in the last second. */
    fun fpsFromLatency(lines: List<String>, nowNs: Long): Float? {
        // First line is the refresh period; each following line: desired, actual present, ready.
        val presents = lines.drop(1).mapNotNull { line ->
            val parts = line.trim().split(whitespace)
            if (parts.size < 3) null else parts[1].toLongOrNull()
        }
        if (presents.isEmpty()) return null
        val windowStart = nowNs - 1_000_000_000L
        val count = presents.count { it > 0L && it != Long.MAX_VALUE && it > windowStart && it <= nowNs }
        return count.toFloat()
    }

    /** Fallback CPU load from `top -n 1` output (uses the "Idle" percentage). */
    fun loadFromTop(lines: List<String>): Float? {
        val m = topIdle.find(lines.joinToString(" ")) ?: return null
        val idle = m.groupValues[1].toFloatOrNull() ?: return null
        return (100f - idle).coerceIn(0f, 100f)
    }
}

/**
 * Converts cumulative /proc/stat counters into per-interval load percentages.
 * The first call only records a baseline and returns an empty map.
 */
class CpuLoadTracker {

    private var previous: Map<String, CpuTimes> = emptyMap()

    fun update(current: Map<String, CpuTimes>): Map<String, Float> {
        val out = HashMap<String, Float>()
        for ((key, now) in current) {
            val prev = previous[key] ?: continue
            val dTotal = now.total - prev.total
            val dIdle = now.idle - prev.idle
            if (dTotal > 0) {
                out[key] = ((dTotal - dIdle).toFloat() * 100f / dTotal).coerceIn(0f, 100f)
            }
        }
        previous = current
        return out
    }
}
