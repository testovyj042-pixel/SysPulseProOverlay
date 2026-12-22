package com.syspulse.pro.telemetry

import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

/**
 * Thin wrapper around the Shizuku API: binder check, permission flow and remote shell creation.
 * The permission result arrives asynchronously through [granted].
 */
object ShizukuManager {

    const val REQUEST_CODE = 4242

    private val _granted = MutableStateFlow(false)
    val granted: StateFlow<Boolean> = _granted.asStateFlow()

    @Volatile
    private var initialized = false

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE) {
            _granted.value = grantResult == PackageManager.PERMISSION_GRANTED
        }
    }

    /** Call once from Application.onCreate. */
    fun init() {
        if (initialized) return
        initialized = true
        runCatching { Shizuku.addRequestPermissionResultListener(permissionListener) }
        _granted.value = hasPermission()
    }

    /** True when the Shizuku service (binder) is running. */
    fun isBinderAlive(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean = runCatching {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    /**
     * Asks the user for Shizuku permission. Returns true if it is already granted.
     * Otherwise the result is delivered through [granted].
     */
    fun requestPermission(): Boolean {
        if (!isBinderAlive()) return false
        if (hasPermission()) {
            _granted.value = true
            return true
        }
        runCatching { Shizuku.requestPermission(REQUEST_CODE) }
        return false
    }

    /** Opens a remote `sh` process running with Shizuku privileges, or null if unavailable. */
    fun openShell(): PersistentShell? = runCatching {
        PersistentShell.wrap(Shizuku.newProcess(arrayOf("sh"), null, null))
    }.getOrNull()
}
