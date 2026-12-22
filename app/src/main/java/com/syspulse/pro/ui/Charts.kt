package com.syspulse.pro.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Line chart drawn on a Canvas. Null values break the line, so gaps in telemetry stay visible.
 * [maxValue] is the top of the scale.
 */
@Composable
fun Sparkline(
    values: List<Float?>,
    maxValue: Float,
    color: Color,
    modifier: Modifier = Modifier.fillMaxWidth(),
    height: Dp = 64.dp
) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier = modifier.height(height)) {
        drawRect(color = track)
        val n = values.size
        if (n < 2 || maxValue <= 0f) return@Canvas

        val path = Path()
        var started = false
        values.forEachIndexed { i, v ->
            if (v == null) {
                started = false
                return@forEachIndexed
            }
            val x = size.width * i / (n - 1)
            val y = size.height * (1f - (v / maxValue).coerceIn(0f, 1f))
            if (!started) {
                path.moveTo(x, y)
                started = true
            } else {
                path.lineTo(x, y)
            }
        }
        drawPath(path = path, color = color, style = Stroke(width = 2.5.dp.toPx()))
    }
}
