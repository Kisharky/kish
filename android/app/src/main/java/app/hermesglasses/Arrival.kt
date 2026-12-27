package app.hermesglasses

import android.Manifest
import android.app.ActivityManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Hands-free goes on by itself when the glasses connect. Once per time they connect: whoever switches it off with the glasses on
 * wants it off, until they're put away and come back.
 */
class Arrival(private val app: GlassesApp) {
    fun watch(scope: CoroutineScope) {
        scope.launch {
            app.glasses.name.map { it != null }.distinctUntilChanged().collectLatest { here ->
                // Bluetooth drops out for a moment now and then, which isn't putting them away.
                if (!here) { delay(AWAY); app.settings.greeted = false } else { delay(SETTLED); arrived() }
            }
        }
    }

    private fun arrived() {
        val s = app.settings
        if (s.greeted) return
        val may = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!s.withGlasses.value || !s.ready.value || !app.hermes.signedIn || !may) return // not greeted: it still counts once that's done
        s.greeted = true
        if (s.wake.value && CallService.isRunning) return
        s.setWake(true)
        Diag.log("the glasses are here: hands-free on")
        // Android only gives the microphone to an app that's on screen or was already running.
        if (CallService.startListening()) return
        val shown = ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        if (shown && runCatching { CallService.listen(app) }.isSuccess) return
        Updates.note(app, "Your glasses are connected", "Tap once to turn on \"${s.phrase.value.label}\".", local = true)
    }

    companion object {
        const val AWAY = 8_000L
        private const val SETTLED = 1_000L
    }
}

/** Wakes the app when something connects or goes over Bluetooth, so that [Arrival] sees the glasses even if Kish was closed. */
class BluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED && intent.action != BluetoothDevice.ACTION_ACL_DISCONNECTED) return
        if (CallService.isRunning) return // open anyway
        val wait = goAsync()
        CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { try { delay(Arrival.AWAY + 1_000) } finally { wait.finish() } }
    }
}
