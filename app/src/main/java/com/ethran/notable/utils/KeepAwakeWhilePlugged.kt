package com.ethran.notable.utils

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.shipbook.shipbooksdk.Log

/**
 * Fork (claudi.38): solange die App vorne ist und das Tablet am Strom hängt, bleibt der Bildschirm
 * an, das Gerät geht also nicht in den Ruhezustand. Das Boox-OS hat dafür keine Einstellung.
 * Abgesteckt wird das Flag sofort gelöscht, dann gilt wieder der normale Schlaf-Timer.
 *
 * claudi.39: Das Boox-OS lässt den Wake-Lock des Fensters nach genau 90 Minuten fallen, obwohl das
 * Flag noch gesetzt ist (Log 23.12.: ACQ 07:37:31, REL 09:07:31, kein Abstecken), danach schlief
 * das Tablet nach dem normalen Timer ein. Darum wird das Flag am Strom alle [REFRESH_MS] kurz
 * gelöscht und nach [REFRESH_GAP_MS] neu gesetzt: das ist ein neuer Wake-Lock, die 90 Minuten
 * beginnen von vorn. Die Lücke ist ungefährlich, weil der Lock ON_AFTER_RELEASE hat (Freigabe zählt
 * als Aktivität, der 10-Minuten-Timer startet erst dann).
 */
class KeepAwakeWhilePlugged(private val activity: Activity) : DefaultLifecycleObserver {

    private var registered = false
    private val handler = Handler(Looper.getMainLooper())

    private val refresh = object : Runnable {
        override fun run() {
            val window = activity.window ?: return
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            handler.postDelayed(reAdd, REFRESH_GAP_MS)
        }
    }

    private val reAdd = Runnable {
        if (!plugged) return@Runnable
        activity.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Log.i("KeepAwake", "keep-screen-on renewed")
        scheduleRefresh()
    }

    private var plugged = false

    private fun scheduleRefresh() {
        handler.removeCallbacks(refresh)
        handler.removeCallbacks(reAdd)
        handler.postDelayed(refresh, REFRESH_MS)
    }

    private fun cancelRefresh() {
        handler.removeCallbacks(refresh)
        handler.removeCallbacks(reAdd)
    }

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
        cancelRefresh()
    }

    private fun apply(intent: Intent) {
        val nowPlugged = isPlugged(intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0))
        val wasPlugged = plugged
        plugged = nowPlugged
        val window = activity.window ?: return
        if (nowPlugged) {
            // Auch bei jedem onStart neu setzen und den Zähler von vorn beginnen lassen.
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            // Ein ACTION_BATTERY_CHANGED kommt bei jeder Akkuprozent-Änderung: nicht jedes Mal neu planen,
            // nur beim Anstecken bzw. wenn gerade nichts geplant ist (onStart nach onStop).
            if (!wasPlugged || !handler.hasCallbacks(refresh) && !handler.hasCallbacks(reAdd)) scheduleRefresh()
            if (!wasPlugged) Log.i("KeepAwake", "plugged in: keeping screen on")
        } else {
            cancelRefresh()
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (wasPlugged) Log.i("KeepAwake", "unplugged: normal sleep")
        }
    }

    companion object {
        /** EXTRA_PLUGGED: 0 = Akku, sonst AC/USB/Wireless/Dock. */
        fun isPlugged(pluggedExtra: Int): Boolean = pluggedExtra != 0

        /** Deutlich unter der 90-Minuten-Grenze des Boox-OS. */
        const val REFRESH_MS = 60L * 60 * 1000

        /** Lang genug, dass der WindowManager die Freigabe wirklich durchreicht (ein Layout-Durchlauf). */
        const val REFRESH_GAP_MS = 2_000L
    }
}
