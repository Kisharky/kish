package app.hermesglasses

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** Whispering that's going on. [hints]: newest last. */
data class Whispering(val topic: String, val hints: List<String> = emptyList(), val problem: String = "")

/**
 * "Hey Kish, whisper": while notes are made, Hermes also listens along and puts a short hint in the user's ear and on the watch when it
 * has one. The sound goes to Hermes in short pieces, so a hint comes ten to thirty seconds after what it's about.
 */
class Whisper(private val app: GlassesApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _now = MutableStateFlow<Whispering?>(null)
    val now: StateFlow<Whispering?> = _now
    val on get() = _now.value != null
    private var job: Job? = null
    private var voice: PhoneVoice? = null

    // The sound, from the thread that listens for the wake phrase.
    private var page: Notes.Page? = null
    private var pages = 0
    private var floor = -1.0
    @Volatile private var quietSince = 0L
    private val pieces = Channel<File>(Channel.UNLIMITED)

    fun start(topic: String) {
        if (on) return
        _now.value = Whispering(topic)
        Diag.log("whisper: on")
        while (pieces.tryReceive().getOrNull()?.delete() != null) Unit
        job = scope.launch { listen(topic) }
    }

    fun stop() {
        if (!on) return
        _now.value = null
        Diag.log("whisper: off")
        job?.cancel()
        synchronized(this) { page?.let { p -> runCatching { p.close() }; p.file.delete() }; page = null }
        scope.launch(Dispatchers.Main) { voice?.close(); voice = null }
    }

    /** A tenth of a second of sound. */
    fun hear(pcm: ByteArray, bytes: Int) {
        if (!on) return
        val level = SoundGate.level(pcm, bytes)
        floor = if (floor < 0 || level < floor) level else minOf(floor * 1.01 + 0.05, level) // how loud the room itself is
        val quiet = level < maxOf(QUIET, floor * 1.8)
        val t = SystemClock.elapsedRealtime()
        if (!quiet) quietSince = 0 else if (quietSince == 0L) quietSince = t
        synchronized(this) {
            try {
                if (page == null && quiet) return // nobody is talking, so nothing has to be written down
                val p = page ?: Notes.Page(File(app.cacheDir, "whisper-${++pages}.m4a")).also { page = it }
                p.write(pcm, bytes)
                if (quiet && (p.seconds >= SHORT && t - quietSince > 350 || p.seconds >= 3 && t - quietSince > 1_000) || p.seconds >= LONG) { page = null; scope.launch(Dispatchers.IO) { runCatching { p.close(); pieces.send(p.file) }.onFailure { p.file.delete() } } }
            } catch (e: Exception) { Diag.log("whisper: $e"); page?.file?.delete(); page = null }
        }
    }

    private suspend fun listen(topic: String) {
        var chat: HermesChat? = null
        var turns = 0
        var fails = 0
        val all = StringBuilder() // what was said, for when the chat is opened again
        var fresh = "" // what Hermes hasn't seen yet
        try {
            while (true) {
                // Someone may be waiting for an answer: after a few seconds of silence, a few words are enough to think about.
                val next = if (fresh.isEmpty()) pieces.receive() else withTimeoutOrNull(3_500) { pieces.receive() }
                val silence = next == null
                val files = mutableListOf<File>(); next?.let { files += it }; while (true) files += pieces.tryReceive().getOrNull() ?: break
                try {
                    for (f in files) { val b = withContext(Dispatchers.IO) { f.readBytes().also { f.delete() } }; fresh = "$fresh ${app.hermes.transcribe(b, "audio/mp4")}".trim() }
                    if (!WhisperWords.worth(fresh) && !(silence && fresh.count { it == ' ' } >= 4)) continue
                    val heardAt = SystemClock.elapsedRealtime()
                    // Every now and then a new chat, so that it doesn't have to read the whole meeting again each time.
                    if (turns >= TURNS) { chat?.close(); chat = null }
                    val open = chat?.takeIf { !it.closed }
                    val first = if (open == null) WhisperWords.briefing(topic, WhisperWords.background(topic, app.notes.all.value), app.settings.language.value, _now.value?.hints.orEmpty(), all.toString()) else ""
                    val c = open ?: app.hermes.openChat(app.settings.model.value).also { chat = it; turns = 0 }
                    turns++
                    val said = fresh; fresh = ""; all.append(' ').append(said); if (all.length > 6_000) all.delete(0, all.length - 4_000)
                    val hint = try { WhisperWords.read(c.ask(first + WhisperWords.turn(said), "", shown = said, most = 40_000), _now.value?.hints.orEmpty()) } catch (e: TimeoutCancellationException) { c.close(); null }
                    fails = 0
                    if (_now.value?.problem?.isNotEmpty() == true) _now.value = _now.value?.copy(problem = "")
                    if (hint == WhisperWords.STOPPED) { app.desk.alert("Whisper", WhisperWords.UNFAIR); say("This sounds like a real interview, so I'll be quiet."); delay(4_000); stop(); return }
                    if (hint != null && SystemClock.elapsedRealtime() - heardAt < TOO_LATE) tell(hint)
                } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    Diag.log("whisper: ${e.message}")
                    chat?.close(); chat = null
                    val why = NoteWords.why(e.message.orEmpty())
                    if (e is HermesError && e.status in 400..499 && e.status !in listOf(401, 408, 429) || ++fails >= 5) { _now.value = _now.value?.copy(problem = why); if (fails <= 5) app.desk.alert("Whisper", "No hints for now. $why"); if (fails < 5) return }
                    delay(5_000L * fails.coerceIn(1, 6))
                }
            }
        } finally { chat?.close(); while (pieces.tryReceive().getOrNull()?.delete() != null) Unit }
    }

    private suspend fun tell(hint: String) {
        val n = _now.value ?: return
        _now.value = n.copy(hints = (n.hints + hint).takeLast(50))
        Diag.log("whisper: a hint")
        app.desk.alert("Whisper", hint)
        // In a pause, if one comes soon.
        val until = SystemClock.elapsedRealtime() + 4_000
        while (SystemClock.elapsedRealtime() < until && (quietSince == 0L || SystemClock.elapsedRealtime() - quietSince < 400)) delay(50)
        say(hint)
    }

    /** Only into the glasses: from the phone's speaker, everybody would hear it. */
    private suspend fun say(text: String) {
        if (app.glasses.name.value == null || Status.phase.value.inCall) return
        withContext(Dispatchers.Main) { (voice ?: PhoneVoice(app).also { voice = it }).say(text, soft = true) }
    }

    private companion object {
        const val SHORT = 8L; const val LONG = 16L
        const val TURNS = 30
        const val TOO_LATE = 45_000L
        const val QUIET = 120.0
    }
}
