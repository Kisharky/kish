package app.hermesglasses

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * What the microphone really does. Android says a Bluetooth microphone is in use as soon as it was asked for, also when no sound
 * comes from it, so Kish looks at the sound itself. Shown in Devices, because only the phone it happens on can tell.
 */
object Mic {
    enum class Of(val label: String) { None("No microphone"), Glasses("Glasses"), Phone("Phone") }

    const val TAKEN = "Another app is using the microphone, so Kish hears nothing. Close that app and try again."

    val of = MutableStateFlow(Of.None)
    /** The glasses were asked for, and nothing came. */
    val gaveUp = MutableStateFlow(false)
    /** Android gives the sound to another app. */
    val taken = MutableStateFlow(false)
    /** How loud it is, 0 to 1, for the line on Home. */
    val level = MutableStateFlow(0f)
    /** The last thing that sounded like the wake phrase. Only words from its own short list can get here. */
    val heard = MutableStateFlow("")

    fun hears(loudness: Double) { level.value = (loudness / 1_500).coerceIn(0.0, 1.0).toFloat() }

    fun off() { of.value = Of.None; level.value = 0f; taken.value = false }

    /** Exactly nothing, which no working microphone sends for long. */
    fun isDead(pcm: ByteArray, bytes: Int): Boolean = (0 until bytes).all { pcm[it].toInt() == 0 }

    fun headset(context: Context): AudioDeviceInfo? = findGlasses(context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_INPUTS).toList())

    /** Keeps [taken] right for as long as [r] records. */
    fun follow(context: Context, r: AudioRecord) = r.registerAudioRecordingCallback(context.mainExecutor, object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(all: MutableList<AudioRecordingConfiguration>) {
            all.firstOrNull { it.clientAudioSessionId == r.audioSessionId }?.let {
                if (it.isClientSilenced != taken.value) Diag.log("microphone taken by another app: ${it.isClientSilenced}")
                taken.value = it.isClientSilenced
            }
        }
    })

    /** Listens until there is any sound at all, at most [ms]. */
    @SuppressLint("MissingPermission") // only while Kish may use the microphone
    suspend fun sends(context: Context, ms: Int): Boolean = withContext(Dispatchers.IO) {
        val size = maxOf(AudioRecord.getMinBufferSize(16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 6_400)
        val r = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
        try {
            headset(context)?.let { r.preferredDevice = it }
            follow(context, r)
            r.startRecording()
            val b = ByteArray(1_600) // a twentieth of a second
            var some = 0
            for (i in 0 until ms / 50) {
                if (!isActive) return@withContext false
                val n = r.read(b, 0, b.size)
                if (n < 0) return@withContext false
                // A click when the link opens is not a voice: it has to keep coming.
                if (n > 0 && !isDead(b, n) && ++some >= 4) return@withContext true
            }
            r.activeRecordingConfiguration?.let { taken.value = it.isClientSilenced }
            false
        } catch (e: IllegalStateException) {
            Diag.log("microphone check: ${e.message}"); false
        } finally {
            runCatching { r.stop() }
            r.release()
        }
    }
}
