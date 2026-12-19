package com.callthread.app.security

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * In-memory lock state. Never persisted, so a new process always starts locked. Folding the phone recreates the
 * Activity but not the process, so it does not relock; turning the screen off does.
 */
object AppLock {
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked
    private var backgroundedAt: Long? = null

    fun unlock() { backgroundedAt = null; _unlocked.value = true }
    fun lock() { _unlocked.value = false }
    fun onBackground() { if (_unlocked.value) backgroundedAt = SystemClock.elapsedRealtime() }
    fun onForeground(timeoutSec: Int) {
        val away = backgroundedAt?.let { SystemClock.elapsedRealtime() - it }
        if (away != null && away > timeoutSec * 1000L) lock()
        backgroundedAt = null
    }

    fun registerScreenOffWatcher(context: Context) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_SCREEN_OFF) lock() }
        }
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (android.os.Build.VERSION.SDK_INT >= 33) context.registerReceiver(r, filter, Context.RECEIVER_NOT_EXPORTED) else context.registerReceiver(r, filter)
    }
}
