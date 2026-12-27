package app.hermesglasses

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Watches for the glasses' Bluetooth audio (mic and speakers) connecting and disconnecting. */
class GlassesMonitor(context: Context) {
    private val am = context.getSystemService(AudioManager::class.java)
    private val _name = MutableStateFlow<String?>(null)

    /** The connected glasses' name, or null. */
    val name: StateFlow<String?> = _name

    init {
        refresh()
        am.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = refresh()
        }, Handler(Looper.getMainLooper()))
    }

    /** Test builds only: glasses that connect without Bluetooth. Empty for none. */
    fun pretend(name: String) { pretended = name; refresh() }
    private var pretended: String? = null

    private fun refresh() {
        val now = if (pretended != null) pretended?.ifEmpty { null } else findGlasses(am.availableCommunicationDevices)?.productName?.toString()
        if (now != null && _name.value == null) Mic.gaveUp.value = false // connected again: their microphone gets a new chance
        _name.value = now
    }
}
