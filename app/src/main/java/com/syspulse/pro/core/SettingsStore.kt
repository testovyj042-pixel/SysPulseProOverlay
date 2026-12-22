package com.syspulse.pro.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** SharedPreferences-backed overlay settings exposed as a StateFlow. */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("syspulse_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<OverlaySettings> = _settings.asStateFlow()

    fun update(transform: (OverlaySettings) -> OverlaySettings) {
        val next = transform(_settings.value)
        _settings.value = next
        write(next)
    }

    private fun read(): OverlaySettings {
        val defaults = OverlaySettings()
        val metrics = prefs.getStringSet("metrics", null)
            ?.mapNotNull { name -> runCatching { Metric.valueOf(name) }.getOrNull() }
            ?.toSet()
            ?: defaults.metrics
        val style = runCatching {
            OverlayStyle.valueOf(prefs.getString("style", defaults.style.name) ?: defaults.style.name)
        }.getOrDefault(defaults.style)
        return OverlaySettings(
            metrics = metrics,
            style = style,
            opacity = prefs.getFloat("opacity", defaults.opacity).coerceIn(0.1f, 1f),
            fontSp = prefs.getFloat("fontSp", defaults.fontSp).coerceIn(8f, 20f),
            clickThrough = prefs.getBoolean("clickThrough", defaults.clickThrough),
            posX = prefs.getInt("posX", defaults.posX),
            posY = prefs.getInt("posY", defaults.posY)
        )
    }

    private fun write(s: OverlaySettings) {
        prefs.edit()
            .putStringSet("metrics", s.metrics.map { it.name }.toSet())
            .putString("style", s.style.name)
            .putFloat("opacity", s.opacity)
            .putFloat("fontSp", s.fontSp)
            .putBoolean("clickThrough", s.clickThrough)
            .putInt("posX", s.posX)
            .putInt("posY", s.posY)
            .apply()
    }
}
