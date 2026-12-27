package app.hermesglasses

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Short sounds in the user's ear, on the same link as the call. */
object Chime {
    private var audio: AudioManager? = null
    fun open(context: Context) { audio = context.getSystemService(AudioManager::class.java) }

    fun heard() = play(ToneGenerator.TONE_PROP_BEEP)
    fun ready() = play(ToneGenerator.TONE_PROP_ACK)

    /** Two soft notes up: "Hey Kish" was heard. */
    fun woke() = notes("woke", 587.33, 880.0)
    /** The same two down: Kish has stopped listening, because it was told to or because it was quiet for a while. */
    fun gone() = notes("gone", 880.0, 587.33)
    /** The upper one twice: the notes really hear something now, or again. */
    fun noting() = notes("noting", 880.0, 880.0)
    /** How long either takes, in ms. */
    const val LONG = 420L

    private const val RATE = 48_000
    internal fun sound(first: Double, second: Double): ShortArray {
        val out = ShortArray((RATE * LONG / 1_000).toInt())
        fun add(f: Double, from: Double, long: Double) {
            for (i in 0 until (long * RATE).toInt()) {
                val at = (from * RATE).toInt() + i; if (at >= out.size) return
                val t = i.toDouble() / RATE
                val loud = minOf(1.0, t / .008) * exp(-t * 11) * minOf(1.0, (long - t) / .03)
                out[at] = (out[at] + 15_000 * loud * (sin(2 * PI * f * t) + .25 * sin(4 * PI * f * t))).toInt().coerceIn(-32_000, 32_000).toShort()
            }
        }
        add(first, .0, .26); add(second, .12, .3)
        return out
    }

    private fun notes(name: String, first: Double, second: Double) {
        Diag.log("sound: $name")
        runCatching {
            val pcm = sound(first, second)
            val onCall = audio?.mode == AudioManager.MODE_IN_COMMUNICATION
            val t = AudioTrack.Builder().setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(if (onCall) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).build()
            t.write(pcm, 0, pcm.size)
            t.play()
            Handler(Looper.getMainLooper()).postDelayed({ t.release() }, LONG + 800)
        }.onFailure { Diag.log("sound: $it") }
    }

    private fun play(tone: Int) {
        runCatching {
            val t = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70)
            t.startTone(tone, 200)
            Handler(Looper.getMainLooper()).postDelayed({ t.release() }, 600)
        }
    }
}

/** The phone's own voice, for when Hermes's voice isn't there yet: with the screen off, a silent failure looks like being ignored. */
class PhoneVoice(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var ready = false
    private var waiting: String? = null
    private var tts: TextToSpeech? = null
    private var speaks: Locale? = null

    init {
        // Google's voice also speaks Kannada and Hindi; the one the phone came with may stay silent for a reminder in Kannada.
        open(GOOGLE.takeIf { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess })
    }

    private fun open(engine: String?) {
        tts = TextToSpeech(context.applicationContext, { status ->
            ready = status == TextToSpeech.SUCCESS
            if (!ready && engine != null) open(null)
            else { waiting?.let(::say); waiting = null }
        }, engine)
    }

    /** The language of the letters; anything else in the phone's own language. */
    private fun language(text: String): Locale? = when {
        text.any { it in '\u0C80'..'\u0CFF' } -> Locale("kn", "IN")
        text.any { it in '\u0900'..'\u097F' } -> Locale("hi", "IN")
        else -> null
    }

    /** [soft]: only half as loud, for a hint while someone else is talking. */
    fun say(text: String, soft: Boolean = false) {
        val tts = tts
        if (!ready || tts == null) { waiting = text; return }
        val wanted = language(text)
        if (wanted != speaks) {
            speaks = wanted
            if (tts.setLanguage(wanted ?: Locale.getDefault()) < TextToSpeech.LANG_AVAILABLE) { Diag.log("voice: can't speak ${wanted?.language ?: "the phone's language"}"); tts.setLanguage(Locale.getDefault()) }
        }
        // On the call link while the app holds it; otherwise like a navigation prompt, which plays over music in the glasses.
        val onCall = audio.mode == AudioManager.MODE_IN_COMMUNICATION
        tts.setAudioAttributes(AudioAttributes.Builder()
            .setUsage(if (onCall) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, if (soft) android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0.6f) } else null, "phone")
    }

    fun close() { tts?.shutdown(); tts = null; ready = false }

    private companion object { const val GOOGLE = "com.google.android.tts" }
}
