package com.syspulse.pro.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.syspulse.pro.core.CoreStat
import com.syspulse.pro.core.EngineMode
import com.syspulse.pro.core.Metric
import com.syspulse.pro.core.OverlaySettings
import com.syspulse.pro.core.OverlayStyle
import com.syspulse.pro.core.SettingsStore
import com.syspulse.pro.core.TelemetrySnapshot
import com.syspulse.pro.service.OverlayService
import com.syspulse.pro.telemetry.ShizukuManager
import com.syspulse.pro.telemetry.TelemetryProvider
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun MainScreen(telemetry: TelemetryProvider, settingsStore: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val mode by telemetry.mode.collectAsState()
    val busy by telemetry.busy.collectAsState()
    val snap by telemetry.snapshot.collectAsState()
    val history by telemetry.history.collectAsState()
    val settings by settingsStore.settings.collectAsState()
    val overlayRunning by OverlayService.running.collectAsState()
    val shizukuGranted by ShizukuManager.granted.collectAsState()

    // Re-check the overlay permission every time the screen resumes (the user may return from Settings).
    var canDraw by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canDraw = Settings.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        item {
            Text(
                text = "SysPulse Pro",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        item {
            EngineCard(
                mode = mode,
                busy = busy,
                shizukuGranted = shizukuGranted,
                onRequestRoot = { scope.launch { telemetry.requestRoot() } },
                onConnectShizuku = {
                    if (ShizukuManager.hasPermission()) {
                        scope.launch { telemetry.connectShizuku() }
                    } else {
                        ShizukuManager.requestPermission()
                    }
                },
                onDisconnect = { scope.launch { telemetry.disconnect() } }
            )
        }

        item {
            OverlaySwitchCard(
                running = overlayRunning,
                canDraw = canDraw,
                onToggle = { wantOn ->
                    when {
                        !canDraw -> {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        }
                        wantOn -> OverlayService.start(context)
                        else -> OverlayService.stop(context)
                    }
                }
            )
        }

        item { LiveDashboard(snap = snap, history = history) }

        item { CoreGrid(cores = snap.cores) }

        item {
            OverlaySettingsCard(
                settings = settings,
                onUpdate = { transform -> settingsStore.update(transform) }
            )
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun EngineCard(
    mode: EngineMode,
    busy: Boolean,
    shizukuGranted: Boolean,
    onRequestRoot: () -> Unit,
    onConnectShizuku: () -> Unit,
    onDisconnect: () -> Unit
) {
    val indicator = when (mode) {
        EngineMode.ROOT -> "🟢"
        EngineMode.SHIZUKU -> "🔵"
        EngineMode.STANDARD -> "🟡"
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = "$indicator ${mode.label}", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(8.dp))
                if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            Text(
                text = when (mode) {
                    EngineMode.ROOT -> "Чтение /proc, cpufreq, GPU, термозон и SurfaceFlinger через одну открытую su-сессию."
                    EngineMode.SHIZUKU -> "Чтение через Shizuku-сессию без root. FPS и загрузка через dumpsys и top."
                    EngineMode.STANDARD -> "Доступны RAM, батарея, сеть и FPS приложения. Для полной телеметрии нужен root или Shizuku."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRequestRoot, enabled = !busy) { Text("Запросить Root (su)") }
                OutlinedButton(onClick = onConnectShizuku, enabled = !busy) {
                    Text(if (shizukuGranted) "Подключить Shizuku" else "Выдать Shizuku")
                }
            }
            if (mode != EngineMode.STANDARD) {
                OutlinedButton(onClick = onDisconnect) { Text("Отключить привилегии") }
            }
            if (!ShizukuManager.isBinderAlive()) {
                Text(
                    text = "Shizuku не запущен: откройте приложение Shizuku и запустите сервис.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun OverlaySwitchCard(running: Boolean, canDraw: Boolean, onToggle: (Boolean) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "Запустить плавающий монитор", style = MaterialTheme.typography.titleMedium)
                Switch(checked = running, onCheckedChange = onToggle)
            }
            if (!canDraw) {
                Text(
                    text = "Нужно разрешение «Поверх других окон». Нажмите переключатель, чтобы открыть настройки.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun LiveDashboard(snap: TelemetrySnapshot, history: List<TelemetrySnapshot>) {
    val currentAbsMax = history.mapNotNull { it.batteryMa?.let { ma -> abs(ma).toFloat() } }.maxOrNull()
    val currentScale = ((currentAbsMax ?: 1000f) * 1.1f).coerceAtLeast(1000f)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = "Живой дашборд", style = MaterialTheme.typography.titleMedium)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("CPU", fmtNum(snap.cpuTotalPct, "%"), Modifier.weight(1f))
                MetricTile("GPU", fmtNum(snap.gpuPct, "%"), Modifier.weight(1f))
                MetricTile("FPS", fmtNum(snap.fps), Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(
                    "Ток",
                    "${fmtNum(snap.batteryMa?.toFloat(), " мА")} / ${fmtNum(snap.batteryW, " Вт", 1)}",
                    Modifier.weight(1f)
                )
                MetricTile(
                    "Темп SoC / Бат",
                    "${fmtNum(snap.socTempC, "°C")} / ${fmtNum(snap.batteryTempC, "°C", 1)}",
                    Modifier.weight(1f)
                )
            }

            ChartBlock("CPU %", history.map { it.cpuTotalPct }, 100f, MaterialTheme.colorScheme.primary)
            ChartBlock("GPU %", history.map { it.gpuPct }, 100f, MaterialTheme.colorScheme.secondary)
            ChartBlock("FPS", history.map { it.fps }, 144f, MaterialTheme.colorScheme.tertiary)
            ChartBlock(
                "Ток, мА (модуль)",
                history.map { it.batteryMa?.let { ma -> abs(ma).toFloat() } },
                currentScale,
                MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = value, style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun ChartBlock(title: String, values: List<Float?>, maxValue: Float, color: androidx.compose.ui.graphics.Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = title, style = MaterialTheme.typography.labelMedium)
        Sparkline(values = values, maxValue = maxValue, color = color)
    }
}

@Composable
private fun CoreGrid(cores: List<CoreStat>) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = "Ядра процессора", style = MaterialTheme.typography.titleMedium)
            if (cores.isEmpty()) {
                Text(
                    text = "Нет данных по ядрам. Нужен root или Shizuku.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                cores.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEach { core -> CoreCell(core, Modifier.weight(1f)) }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CoreCell(core: CoreStat, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = "CPU${core.index}", style = MaterialTheme.typography.labelMedium)
            Text(
                text = "${fmtNum(core.freqMhz?.toFloat(), " МГц")} · ${fmtNum(core.loadPct, "%")}",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace
            )
        }
        LinearProgressIndicator(
            progress = { ((core.loadPct ?: 0f) / 100f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun OverlaySettingsCard(settings: OverlaySettings, onUpdate: ((OverlaySettings) -> OverlaySettings) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = "Настройки оверлея", style = MaterialTheme.typography.titleMedium)

            Text(text = "Метрики", style = MaterialTheme.typography.labelLarge)
            Metric.values().forEach { metric ->
                val checked = metric in settings.metrics
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onUpdate { s ->
                                s.copy(metrics = if (checked) s.metrics - metric else s.metrics + metric)
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = {
                            onUpdate { s ->
                                s.copy(metrics = if (checked) s.metrics - metric else s.metrics + metric)
                            }
                        }
                    )
                    Text(text = metric.label)
                }
            }

            Text(text = "Стиль", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverlayStyle.values().forEach { style ->
                    FilterChip(
                        selected = settings.style == style,
                        onClick = { onUpdate { s -> s.copy(style = style) } },
                        label = { Text(style.label) }
                    )
                }
            }

            Text(text = "Прозрачность фона: ${(settings.opacity * 100).roundToInt()}%")
            Slider(
                value = settings.opacity,
                onValueChange = { v -> onUpdate { s -> s.copy(opacity = v) } },
                valueRange = 0.1f..1f
            )

            Text(text = "Размер шрифта: ${settings.fontSp.roundToInt()} sp")
            Slider(
                value = settings.fontSp,
                onValueChange = { v -> onUpdate { s -> s.copy(fontSp = v) } },
                valueRange = 8f..20f
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Сквозное нажатие (FLAG_NOT_TOUCHABLE)")
                    Text(
                        text = "Оверлей не перехватывает касания в играх. Перетаскивание работает только при выключенной опции.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.clickThrough,
                    onCheckedChange = { v -> onUpdate { s -> s.copy(clickThrough = v) } }
                )
            }
        }
    }
}
