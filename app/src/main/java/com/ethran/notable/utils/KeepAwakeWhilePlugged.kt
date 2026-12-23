package com.ethran.notable.utils

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.view.WindowManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.shipbook.shipbooksdk.Log

/**
 * Fork (claudi.38): solange die App vorne ist und das Tablet am Strom hängt, bleibt der Bildschirm
 * an, das Gerät geht also nicht in den Ruhezustand. Das Boox-OS hat dafür keine Einstellung.
 * Abgesteckt wird das Flag sofort gelöscht, dann gilt wieder der normale Schlaf-Timer.
 */
class KeepAwakeWhilePlugged(private val activity: Activity) : DefaultLifecycleObserver {

    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = apply(intent)
    }

    override fun onStart(owner: LifecycleOwner) {
        // ACTION_BATTERY_CHANGED ist sticky: registerReceiver liefert den aktuellen Stand sofort.
        val sticky = activity.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        registered = true
        sticky?.let(::apply)
    }

    override fun onStop(owner: LifecycleOwner) {
        if (registered) {
            activity.unregisterReceiver(receiver)
            registered = false
        }
    }

    private fun apply(intent: Intent) {
        val plugged = isPlugged(intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0))
        val window = activity.window ?: return
        val on = (window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        if (plugged == on) return
        if (plugged) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Log.i("KeepAwake", if (plugged) "plugged in: keeping screen on" else "unplugged: normal sleep")
    }

    companion object {
        /** EXTRA_PLUGGED: 0 = Akku, sonst AC/USB/Wireless/Dock. */
        fun isPlugged(pluggedExtra: Int): Boolean = pluggedExtra != 0
    }
}
