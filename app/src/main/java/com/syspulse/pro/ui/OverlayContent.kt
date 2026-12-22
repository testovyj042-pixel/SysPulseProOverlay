package com.syspulse.pro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syspulse.pro.core.Metric
import com.syspulse.pro.core.OverlayStyle
import com.syspulse.pro.core.SettingsStore
import com.syspulse.pro.telemetry.TelemetryProvider

/**
 * Content of the floating window. Reads live state from the shared provider and settings.
 * Dragging is delivered as pixel deltas; the service moves the window.
 */
@Composable
fun OverlayContent(
    telemetry: TelemetryProvider,
    settingsStore: SettingsStore,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val settings by settingsStore.settings.collectAsState()
    val snap by telemetry.snapshot.collectAsState()
    val history by telemetry.history.collectAsState()

    val background = MaterialTheme.colorScheme.surface.copy(alpha = settings.opacity)
    val textColor = MaterialTheme.colorScheme.onSurface
    val fontSize = settings.fontSp.sp
    val segments = overlaySegments(snap, settings.metrics)
    val dragModifier = Modifier.pointerInput(Unit) {
        detectDragGestures(
            onDragEnd = { onDragEnd() },
            onDrag = { change, dragAmount ->
                change.consume()
                onDrag(dragAmount.x, dragAmount.y)
            }
        )
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .then(dragModifier)
    ) {
        when (settings.style) {
            OverlayStyle.COMPACT -> {
                Text(
                    text = segments.joinToString("  ·  ").ifEmpty { "SysPulse" },
                    color = textColor,
                    fontSize = fontSize,
                    fontFamily = FontFamily.Monospace
                )
            }
            OverlayStyle.CARD -> {
                Column {
                    segments.forEach { line ->
                        Text(
                            text = line,
                            color = textColor,
                            fontSize = fontSize,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    if (Metric.CPU in settings.metrics) {
                        Sparkline(
                            values = history.map { it.cpuTotalPct },
                            maxValue = 100f,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(180.dp),
                            height = 24.dp
                        )
                    }
                    if (Metric.FPS in settings.metrics) {
                        Sparkline(
                            values = history.map { it.fps },
                            maxValue = 144f,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.width(180.dp),
                            height = 24.dp
                        )
                    }
                }
            }
        }
    }
}
