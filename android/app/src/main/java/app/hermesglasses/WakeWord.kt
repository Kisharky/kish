package app.hermesglasses

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.SystemClock
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Waits for the wake phrase on the phone itself, offline. Nothing it hears leaves the phone or is saved.
 * "Hey Kish" has a model of its own, [WakeNet], which is quick and knows many ways of saying it; a speech model (Vosk) has the last word
 * where that isn't sure. Every other phrase is Vosk's alone.
 * The phrase must be said with "hey" (or hi / hello / ok): the name alone also turns up in ordinary speech.
 * tools/wake_check.py measures how reliably each phrase is heard.
 */
class WakeWord(private val context: Context, private val phrase: WakePhrase, private val onGlasses: Boolean, private val source: Int,
    private val onReady: () -> Unit, private val onWake: () -> Unit, private val onError: (String) -> Unit,
    /** Everything the microphone hears, for the notes the user asked for. */ private val onSound: (ByteArray, Int) -> Unit = { _, _ -> },
    /** While notes are made: "take this photo" works without the wake phrase. */ private val onPhoto: (() -> Unit)? = null,
    /** Whose "Hey Kish" counts, if the user has taught it. */ private val voice: WakeVoice? = null) {
    private val stopped = AtomicBoolean(false)
    private var worker: Thread? = null

    fun start() {
        worker = thread(name = "wake-word") {
            try {
                listen()
            } catch (e: Throwable) { // a missing native library is an Error, not an Exception
                if (!stopped.get()) onError(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Stops and waits, so the microphone is free for the call. Don't call on the main thread. */
    fun stop() {
        stopped.set(true)
        if (Thread.currentThread() !== worker) worker?.join(3_000)
    }

    @SuppressLint("MissingPermission") // the service only starts once the microphone is allowed
    private fun listen() {
        val model = model(context)
        val recognizer = Recognizer(model, RATE.toFloat(), grammar(phrase, if (onPhoto != null) NoteWords.PHOTO else emptyList())).apply { setWords(true) }
        val net = if (phrase == WakePhrase.Kish) try { WakeNet(context) } catch (e: Throwable) { Diag.log("wake model: $e"); null } else null // without it, Vosk does it alone, as it used to
        val sure = WakeJudge()
        val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), CHUNK * 4)
        val mic = AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
        var woke = false
        try {
            check(mic.state == AudioRecord.STATE_INITIALIZED) { "The microphone is busy in another app." }
            if (onGlasses) Mic.headset(context)?.let { mic.preferredDevice = it }
            Mic.follow(context, mic)
            mic.startRecording()
            var dead = 0
            if (!stopped.get()) onReady()
            val buffer = ByteArray(CHUNK)
            val gate = SoundGate()
            val before = ArrayDeque<ByteArray>()
            val longer = ArrayDeque<ByteArray>() // the net looks at a second and three quarters, so it needs more of what came before
            val recording = testAudio?.inputStream()
            testAudio = null
            while (!stopped.get() && !woke) {
                val n = mic.read(buffer, 0, buffer.size)
                if (recording != null) { // test builds: the recording first, then silence
                    val got = recording.read(buffer)
                    buffer.fill(0, maxOf(got, 0), buffer.size)
                }
                if (n < 0) throw IllegalStateException("The microphone stopped ($n).")
                if (n == 0) continue
                Mic.hears(SoundGate.level(buffer, n))
                onSound(buffer, n)
                dead = if (onGlasses && !Mic.taken.value && Mic.isDead(buffer, n)) dead + 1 else 0
                check(dead < DEAD) { "No sound from the glasses' microphone." }
                val step = gate.next(buffer, n)
                if (step == SoundGate.Step.Quiet) {
                    if (before.size == SoundGate.BEFORE) before.removeFirst()
                    before.addLast(buffer.copyOf(n))
                    if (net != null) { if (longer.size == LONGER) longer.removeFirst(); longer.addLast(before.last()) }
                    continue
                }
                if (step == SoundGate.Step.Opens) {
                    before.forEach { recognizer.acceptWaveForm(it, it.size) }
                    before.clear()
                    net?.reset(); repeat(LONGER - longer.size) { net?.hear(ByteArray(CHUNK), CHUNK) } // said right after the microphone came on: as if it had been quiet before
                    longer.forEach { net?.hear(it, it.size) }; longer.clear()
                }
                if (net != null) {
                    val score = net.hear(buffer, n)
                    if (teaching.value != null) { teach(net, score); continue }
                    if (sure.wakes(score, SystemClock.elapsedRealtime())) {
                        if (mine(net, sure)) { woke = true; break }
                    }
                }
                if (recognizer.acceptWaveForm(buffer, n)) woke = wakes(recognizer.result)
                else if (step == SoundGate.Step.Closes) woke = wakes(recognizer.finalResult)
                if (woke && net != null) woke = sure.agrees(SystemClock.elapsedRealtime()) && mine(net, sure)
                if (step == SoundGate.Step.Closes) recognizer.reset()
            }
        } finally {
            runCatching { mic.stop() }
            mic.release()
            recognizer.close()
            net?.close()
        }
        if (woke && !stopped.get()) onWake()
    }

    /** Whether the user said it, as far as that can be told. A second try right after the first counts more easily, so nobody is locked out of their own phone. */
    private fun mine(net: WakeNet, sure: WakeJudge): Boolean {
        val v = voice ?: return true
        val s = net.clearest?.let { v.score(it, others(context)) } ?: return true
        val ok = s > if (sure.triedBefore(SystemClock.elapsedRealtime())) THEIRS_AGAIN else THEIRS
        Diag.log("wake: ${if (ok) "your voice" else "somebody else"} (%.1f)".format(s))
        if (!ok) sure.turnedDown(SystemClock.elapsedRealtime())
        return ok
    }

    /** Keeps what the phrase sounded like, a few moments around it, until it was said often enough. */
    private fun teach(net: WakeNet, score: Float?) {
        val t = teaching.value ?: return
        val now = SystemClock.elapsedRealtime()
        if (score != null && score > 0 && now - t.lastAt > 1_200) { Diag.log("wake: heard ${t.heard + 1} (%.1f)".format(score)); taking = 4; teaching.value = t.copy(lastAt = now, heard = t.heard + 1) }
        if (score == null || taking <= 0) return
        taking--
        val rows = net.recent.flatMap { it.asList() }.toFloatArray()
        teaching.value = teaching.value?.let { it.copy(moments = it.moments + rows) }
    }
    private var taking = 0

    private fun wakes(result: String): Boolean {
        val said = runCatching { JSONObject(result).optString("text") }.getOrDefault("").replace("[unk]", "").trim()
        if (said.isNotEmpty()) Mic.heard.value = said
        if (onPhoto != null && NoteWords.isPhoto(result)) { onPhoto.invoke(); return false }
        return isWake(result, phrase.word, *phrase.also.toTypedArray())
    }

    /** When a score from [WakeNet] is enough. It gets easier for a few seconds after a near miss, because then people say it again. */
    class WakeJudge(private val sure: Float = SURE, private val again: Float = AGAIN, private val maybe: Float = MAYBE) {
        private var nearAt = -PATIENCE
        private var maybeAt = -AGREE
        private var above = false

        /** Whether it was said a moment ago already. The first try's own echo doesn't count. */
        fun triedBefore(now: Long) = now - nearAt in 1_000 until PATIENCE
        fun turnedDown(now: Long) { if (!triedBefore(now)) nearAt = now }

        fun wakes(score: Float?, now: Long): Boolean {
            if (score == null) return false
            val second = triedBefore(now)
            if (score >= sure || second && score >= again) return true
            if (score >= maybe) { maybeAt = now; if (!above) nearAt = now; above = true } else above = false
            return false
        }

        /** Vosk heard it. It counts if the net thought it possible, too. */
        fun agrees(now: Long) = now - maybeAt < AGREE

        companion object {
            // From tools/wake/compare.py: in 320 noisy rooms, this wakes for 92 of 100 on the first try, where Vosk alone did for 77, and for fewer things that only sound like it.
            const val SURE = 2f; const val AGAIN = 0f; const val MAYBE = -1.5f
            const val PATIENCE = 7_000L
            private const val AGREE = 3_000L
        }
    }

    companion object {
        private const val RATE = 16_000
        private const val CHUNK = 3_200 // 0.1 s
        private const val LONGER = 18
        private const val DEAD = 80 // 8 s of exactly nothing
        private const val ASSET = "wake-model"
        private const val CONFIDENCE = 0.45
        private const val THEIRS = -.5f
        private const val THEIRS_AGAIN = -1.5f
        /** While the user teaches Kish their voice. Then the phrase is counted and nothing wakes. */
        val teaching = kotlinx.coroutines.flow.MutableStateFlow<Teaching?>(null)
        data class Teaching(val heard: Int = 0, val moments: List<FloatArray> = emptyList(), val lastAt: Long = 0) { val done get() = heard >= WakeVoice.TIMES && moments.size >= WakeVoice.TIMES * 3 }

        @Volatile private var many: WakeVoice.Others? = null
        /** Other people's "Hey Kish", which come with the app. */
        @Synchronized fun others(context: Context): WakeVoice.Others = many ?: context.resources.openRawResource(R.raw.wake_others).use { WakeVoice.Others.read(it.readBytes()) }.also { many = it }

        val CALLS = listOf("hey", "hi", "hello", "ok", "okay")
        /** A recording to hear instead of the microphone. Only ever set by the emulator tests. */
        @Volatile var testAudio: File? = null
        @Volatile private var loaded: Model? = null

        fun grammar(phrase: WakePhrase, more: List<String> = emptyList()) = ((listOf(phrase.word) + phrase.also + phrase.alike).flatMap { w -> CALLS.map { "$it $w" } + w } + more + "[unk]").joinToString(",", "[", "]") { "\"$it\"" }

        /** True when a recognised sentence has the wake word right after a calling word, heard clearly enough. */
        fun isWake(result: String, vararg word: String): Boolean {
            val words = runCatching { JSONObject(result).optJSONArray("result") }.getOrNull() ?: return false
            return (1 until words.length()).any { i ->
                val w = words.getJSONObject(i)
                w.optString("word") in word && w.optDouble("conf", 0.0) >= CONFIDENCE && words.getJSONObject(i - 1).optString("word") in CALLS
            }
        }

        /** The speech model ships inside the app; Vosk needs it as real files, so it's unpacked once. */
        @Synchronized
        private fun model(context: Context): Model {
            loaded?.let { return it }
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            val dir = File(context.filesDir, ASSET)
            val done = File(dir, ".complete")
            if (!done.exists()) {
                dir.deleteRecursively()
                copy(context, ASSET, dir)
                done.createNewFile()
            }
            return Model(dir.absolutePath).also { loaded = it }
        }

        private fun copy(context: Context, asset: String, to: File) {
            val children = context.assets.list(asset).orEmpty()
            if (children.isEmpty()) {
                to.parentFile?.mkdirs()
                context.assets.open(asset).use { input -> to.outputStream().use { input.copyTo(it) } }
            } else {
                to.mkdirs()
                children.forEach { copy(context, "$asset/$it", File(to, it)) }
            }
        }
    }
}
