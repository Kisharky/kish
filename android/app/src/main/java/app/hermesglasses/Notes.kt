package app.hermesglasses

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * "Make notes": listens through the glasses, without the camera, until told to finish. Then the user's own Hermes writes down what was
 * said and sums it up. The sound comes from [WakeWord], which already has the microphone, so "Hey Kish" keeps working in between.
 */
class Notes(private val app: GlassesApp, private val store: SecureStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val folder = File(app.filesDir, "notes")
    private val _all = MutableStateFlow(load())
    val all: StateFlow<List<Note>> = _all
    private val _now = MutableStateFlow<Note?>(null)
    /** The notes being made right now. */
    val now: StateFlow<Note?> = _now
    private val _working = MutableStateFlow(false)
    /** Something still has to be written down, so Kish shouldn't be closed yet. */
    val working: StateFlow<Boolean> = _working
    val on get() = _now.value != null
    /** Asked to use the phone's own microphone, for example with the phone on the table. */
    /** When a voice, or anything as loud, was last heard: the clock of the notes runs either way. 0 for not yet. */
    val loudAt = MutableStateFlow(0L)
    @Volatile var byPhone = false
        

    // ---------- photos ----------

    /** A photo is being taken, so the glasses can't listen. */
    @Volatile var looking = false
        private set
    private var marked: Shot? = null

    /** Keeps the place: what is said from here on comes after the photo. */
    fun mark() = synchronized(this) {
        val n = _now.value ?: return@synchronized
        looking = true
        if (marked != null) return@synchronized
        turn()
        marked = Shot((n.shots.maxOfOrNull { it.n } ?: 0) + 1, pages, (heard / RATE).toInt())
    }

    /** Takes it with the glasses and puts it in the notes. What to tell the user. */
    suspend fun photo(): String {
        val id = _now.value?.id ?: return "Kish isn't making notes."
        mark()
        return try {
            val jpeg = GlassesCamera.takePhoto(maxSide = 1600)
            withContext(Dispatchers.IO) { File(folder, id).apply { mkdirs() }.resolve(shotFile(marked!!.n)).writeBytes(store.seal(jpeg)) }
            synchronized(this) {
                val shot = marked!!
                // The notes may have been finished while the glasses were at it.
                _now.value?.takeIf { it.id == id }?.let { _now.value = it.copy(shots = it.shots + shot) } ?: change(id) { it.copy(shots = it.shots + shot) }
            }
            Diag.log("notes: photo ${marked?.n} after page ${marked?.after}")
            ADDED
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            Diag.log("notes: no photo, ${e.message}")
            "No photo. ${if (e is CameraException) e.message else "The glasses' camera didn't answer."}"
        } finally { synchronized(this) { marked = null; looking = false } }
    }

    private fun shotFile(n: Int) = "photo-$n.sealed"
    /** The photo itself. From a file, so not on the main thread. */
    suspend fun picture(n: Note, shot: Int): ByteArray? = withContext(Dispatchers.IO) { File(File(folder, n.id), shotFile(shot)).takeIf { it.exists() }?.let { store.unseal(it.readBytes()) } }

    private var page: Page? = null
    private var pages = 0
    private var heard = 0L // samples, so that breaks don't count
    private var writing: Job? = null
    private val closing = ArrayList<Job>()

    // ---------- listening ----------

    fun start(phone: Boolean = false) {
        if (on) return
        byPhone = phone
        loudAt.value = 0
        val n = Note(UUID.randomUUID().toString().take(8), System.currentTimeMillis())
        synchronized(this) { pages = 0; heard = 0; page = null; File(folder, n.id).mkdirs() }
        _now.value = n
        Diag.log("notes: started")
    }

    /** A tenth of a second of sound, from the thread that listens for the wake phrase. */
    fun hear(pcm: ByteArray, bytes: Int) {
        val n = _now.value ?: return
        if (SoundGate.level(pcm, bytes) >= QUIET) System.currentTimeMillis().let { if (it - loudAt.value > 500) loudAt.value = it }
        val over = synchronized(this) {
            if (_now.value == null) return
            try {
                val p = page ?: Page(File(File(folder, n.id), "%03d.m4a".format(Locale.ROOT, ++pages))).also { page = it }
                p.write(pcm, bytes)
                heard += bytes / 2
                // A new page now and then, in a pause if there is one: what is already on a page can't get lost any more.
                if (p.seconds >= PAGE && SoundGate.level(pcm, bytes) < QUIET || p.seconds >= PAGE_MOST) turn()
            } catch (e: Exception) {
                Diag.log("notes: $e")
                turn()
            }
            heard >= LONGEST * RATE.toLong()
        }
        if (over) scope.launch { if (on) { finish(); app.desk.alert("Notes", "Finished by itself after ${NoteWords.long(LONGEST)}. Say \"make notes\" to go on."); CallService.settle() } }
    }

    /** The same from a conversation with Kish, which has the microphone meanwhile: nothing should be missing afterwards. */
    fun hear(sound: ShortArray, rate: Int) {
        if (!on || rate < RATE) return
        val step = rate.toDouble() / RATE
        val out = ByteArray((sound.size / step).toInt() * 2)
        for (i in 0 until out.size / 2) {
            val from = (i * step).toInt(); val to = ((i + 1) * step).toInt().coerceIn(from + 1, sound.size)
            var sum = 0
            for (j in from until to) sum += sound[j]
            val v = sum / (to - from)
            out[i * 2] = v.toByte(); out[i * 2 + 1] = (v shr 8).toByte()
        }
        hear(out, out.size)
    }

    /** Puts the page away, encrypted. Not on the thread that listens, which would miss something meanwhile. */
    private fun turn() {
        val p = page ?: return
        page = null
        closing += scope.launch(Dispatchers.IO) {
            try { p.close(); put(p.file) } catch (e: Exception) { Diag.log("notes: a page was lost: $e") }
        }
    }

    private fun put(sound: File) {
        val sealed = File(sound.path.removeSuffix(".m4a") + ".sound")
        File(sealed.path + ".part").apply { writeBytes(store.seal(sound.readBytes())); renameTo(sealed) }
        sound.delete()
    }

    /** Stops listening and has it written down. Null when no notes were being made. */
    fun finish(): Note? {
        val n = _now.value ?: return null
        app.whisper.stop()
        val seconds = synchronized(this) { turn(); _now.value = null; (heard / RATE).toInt() }
        Diag.log("notes: finished after $seconds s")
        val done = n.copy(seconds = seconds, state = Note.State.Waiting)
        if (seconds < 3) scope.launch { closing.toList().joinAll(); File(folder, n.id).deleteRecursively() }
        else { save(listOf(done) + _all.value); write() }
        return done
    }

    // ---------- writing it down ----------

    /** Everything that is waiting, oldest first. Also after the phone was off or Hermes couldn't be reached. */
    fun write() {
        if (writing?.isActive == true || !app.hermes.signedIn) return
        if (_all.value.none { it.state == Note.State.Waiting }) { _working.value = false; return }
        _working.value = true
        writing = scope.launch {
            var tries = 0
            while (true) {
                val n = _all.value.lastOrNull { it.state == Note.State.Waiting } ?: break
                try {
                    write(n)
                    tries = 0
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Diag.log("notes: ${e.message}")
                    val refused = e is HermesError && e.status in 400..499 && e.status !in listOf(401, 408, 429)
                    if (refused) change(n.id) { it.copy(state = Note.State.Stuck, why = NoteWords.why(e.message.orEmpty())) }
                    else {
                        change(n.id) { it.copy(state = Note.State.Waiting, why = "Hermes can't be reached. Kish tries again by itself.") }
                        if (++tries > 6) break
                        delay(20_000L * tries * tries)
                    }
                }
            }
            _working.value = false
        }
    }

    private suspend fun write(waiting: Note) {
        while (looking) delay(100) // the last photo is still on its way from the glasses
        change(waiting.id) { it.copy(state = Note.State.Writing, why = "") }
        val n = _all.value.firstOrNull { it.id == waiting.id } ?: return
        synchronized(this) { closing.toList() }.joinAll()
        synchronized(this) { closing.removeAll { it.isCompleted } }
        app.hermes.wake()
        val dir = File(folder, n.id)
        val said = withContext(Dispatchers.IO) {
            NoteWords.together(sound(n).associate { f ->
                // Each page is written down once, also when a later one fails.
                val done = File(dir, f.nameWithoutExtension + ".said")
                val words = read(done) ?: store.unseal(f.readBytes())?.let { app.hermes.transcribe(it, "audio/mp4") }?.also { done.writeBytes(store.seal(it.toByteArray())) }.orEmpty()
                (f.nameWithoutExtension.toIntOrNull() ?: 0) to words
            }, n.shots).also { if (it.isNotBlank()) File(dir, TEXT).writeBytes(store.seal(it.toByteArray())) }
        }
        if (said.isBlank()) return change(n.id) { it.copy(state = Note.State.Done, title = "Nothing heard", summary = "No words could be made out.") }
        val chat = app.hermes.openChat(app.settings.model.value)
        var seen = n
        val answer = try {
            for (s in n.shots.filter { it.says.isEmpty() }) {
                val says = picture(n, s.n)?.let { chat.ask(NoteWords.look(app.settings.language.value), "", it, "Photo ${s.n}, ${n.whenItWas()}") }?.takeIf { !it.startsWith("Sorry, ") } ?: continue
                seen = seen.copy(shots = seen.shots.map { if (it.n == s.n) it.copy(says = says.trim().take(1_200)) else it })
                change(n.id) { it.copy(shots = seen.shots) }
            }
            chat.ask(NoteWords.ask(said, seen, app.settings.language.value), "", shown = "Notes, ${n.whenItWas()}")
        } finally { chat.close() }
        if (answer.startsWith("Sorry, ")) throw HermesError(answer)
        val read = NoteWords.read(answer, seen)
        change(n.id) { read.copy(state = Note.State.Done, why = "") }
        dir.listFiles { f -> f.extension == "said" }.orEmpty().forEach { it.delete() }
        Diag.log("notes: written, ${said.length} letters")
        app.did("Notes of a conversation at ${n.whenItWas()}", NoteWords.forHermes(read), most = 1_500)
        app.desk.alert("Notes: ${read.title}", NoteWords.short(read))
        tell(read)
    }

    private fun tell(n: Note) {
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("notes", "Notes that are ready", NotificationManager.IMPORTANCE_DEFAULT))
        nm.notify(NOTICE, Notification.Builder(app, "notes").setSmallIcon(R.drawable.ic_notification).setContentTitle("Your notes: ${n.title}").setContentText(n.summary)
            .setStyle(Notification.BigTextStyle().bigText(NoteWords.short(n))).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(app, NOTICE, Intent(app, MainActivity::class.java).putExtra("open", "notes"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
    }

    // ---------- afterwards ----------

    private fun read(f: File): String? = if (f.exists()) store.unseal(f.readBytes())?.toString(Charsets.UTF_8) else null
    /** All that was said. From a file, so not on the main thread. */
    suspend fun text(n: Note): String = withContext(Dispatchers.IO) { read(File(File(folder, n.id), TEXT)).orEmpty() }

    /** For "read me the notes". */
    fun last(): String {
        val n = _all.value.firstOrNull() ?: return "There are no notes yet. Say \"make notes\" when someone starts talking."
        return when (n.state) {
            Note.State.Done -> NoteWords.spoken(n)
            Note.State.Stuck -> "Hermes couldn't write down the last ones. ${n.why}"
            else -> "The last ones aren't ready yet. " + n.why.ifEmpty { "Hermes is still writing them down." }
        }
    }

    /** The newest finished ones, for "put the notes in a Google Doc". */
    val newest get() = _all.value.firstOrNull { it.state == Note.State.Done }

    fun again(n: Note) { change(n.id) { it.copy(state = Note.State.Waiting, why = "") }; write() }
    fun delete(n: Note) { if (playing.value == n.id) stopPlaying(); save(_all.value.filter { it.id != n.id }); File(folder, n.id).deleteRecursively() }
    /** The sound itself, for as long as it's kept. */
    fun sound(n: Note): List<File> = File(folder, n.id).listFiles { f -> f.extension == "sound" }.orEmpty().sorted()

    private val _playing = MutableStateFlow<String?>(null)
    /** Whose sound is being played. */
    val playing: StateFlow<String?> = _playing
    private var player: MediaPlayer? = null
    private val aloud get() = File(app.cacheDir, "notes.m4a")

    fun play(n: Note) { stopPlaying(); _playing.value = n.id; page(n, 0) }
    fun stopPlaying() { player?.release(); player = null; _playing.value = null; aloud.delete() }

    private fun page(n: Note, i: Int) {
        scope.launch {
            val f = sound(n).getOrNull(i) ?: return@launch stopPlaying()
            try {
                withContext(Dispatchers.IO) { aloud.writeBytes(store.unseal(f.readBytes())!!) }
                if (_playing.value != n.id) return@launch stopPlaying()
                player?.release()
                player = MediaPlayer().apply { setDataSource(aloud.path); setOnCompletionListener { page(n, i + 1) }; prepare(); start() }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { Diag.log("notes: $e"); stopPlaying() }
        }
    }

    /** The notes as a Word document with the photos in their places, for Drive, email or wherever the user sends it. */
    suspend fun document(n: Note): Intent = withContext(Dispatchers.IO) {
        val doc = NotesDoc.make(n, text(n), n.shots.mapNotNull { s -> picture(n, s.n)?.let { s.n to it } }.toMap())
        val name = n.title.replace(Regex("[^\\p{L}\\p{M}\\p{N} ._-]"), "").trim().take(60).ifEmpty { "Notes" }
        val file = File(app.cacheDir, "share").apply { mkdirs() }.resolve("$name.docx").apply { writeBytes(doc) }
        val uri = androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.share", file)
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType(NotesDoc.TYPE).putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, n.title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = android.content.ClipData.newRawUri("", uri) }, "Send the document")
    }

    suspend fun sharing(n: Note): Intent = Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, n.title).putExtra(Intent.EXTRA_TEXT, NoteWords.page(n, text(n))), "Share the notes")

    /** When Kish is opened: goes on with what was left, and throws away sound that has been written down for a week. */
    fun tidy() {
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { sort() }.onFailure { Diag.log("notes: $it") } }
            write()
        }
    }

    private fun sort() {
        if (!on) folder.listFiles().orEmpty().filter { d -> _all.value.none { it.id == d.name } }.forEach { d ->
            // Kish was closed in the middle of it. The pages that were finished are still good.
            d.listFiles().orEmpty().filter { it.extension == "m4a" }.forEach { if (Page.isWhole(it)) put(it) else it.delete() }
            val whole = d.listFiles { f -> f.extension == "sound" }.orEmpty()
            if (whole.isEmpty()) d.deleteRecursively()
            else save((_all.value + Note(d.name, whole.minOf { it.lastModified() } - PAGE * 1_000L, whole.size * PAGE, Note.State.Waiting,
                shots = d.listFiles { f -> f.name.startsWith("photo-") }.orEmpty().mapNotNull { f -> f.name.filter { it.isDigit() }.toIntOrNull() }.sorted().map { Shot(it, whole.size, 0) })).sortedByDescending { it.at })
        }
        val old = System.currentTimeMillis() - KEEP
        _all.value.filter { it.state == Note.State.Done && it.at < old }.forEach { n -> sound(n).forEach { it.delete() } }
    }

    private fun change(id: String, how: (Note) -> Note) = save(_all.value.map { if (it.id == id) how(it) else it })

    @Synchronized private fun save(list: List<Note>) {
        _all.value = list.take(200)
        store["notes"] = JSONArray(_all.value.map(NoteWords::toJson)).toString()
    }

    private fun load(): List<Note> = runCatching {
        val a = JSONArray(store["notes"] ?: "[]")
        (0 until a.length()).map { NoteWords.fromJson(a.getJSONObject(it)) }.map { if (it.state == Note.State.Writing) it.copy(state = Note.State.Waiting) else it }
    }.getOrDefault(emptyList())

    companion object {
        const val ADDED = "Photo added."
        const val RATE = 16_000
        private const val PAGE = 240
        private const val PAGE_MOST = 360
        private const val QUIET = 120.0
        const val LONGEST = 3 * 3_600
        private const val KEEP = 7 * 86_400_000L
        private const val NOTICE = 30_001
        private const val TEXT = "text"
    }

    /** A few minutes of sound as a small file (AAC, about 10 MB an hour), which any speech-to-text takes. */
    class Page(val file: File) {
        private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        private val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        private val info = MediaCodec.BufferInfo()
        private var track = -1
        private var samples = 0L
        val seconds get() = samples / RATE

        init {
            codec.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 24_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8_192)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
        }

        fun write(pcm: ByteArray, bytes: Int) {
            var at = 0
            while (at < bytes) {
                val i = codec.dequeueInputBuffer(100_000)
                if (i >= 0) {
                    val b = codec.getInputBuffer(i)!!
                    val n = minOf(b.remaining(), bytes - at)
                    b.put(pcm, at, n)
                    codec.queueInputBuffer(i, 0, n, samples * 1_000_000 / RATE, 0)
                    samples += n / 2
                    at += n
                }
                drain(false)
            }
        }

        private fun drain(end: Boolean) {
            while (true) {
                val o = codec.dequeueOutputBuffer(info, if (end) 100_000 else 0)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = muxer.addTrack(codec.outputFormat); muxer.start() }
                else if (o >= 0) {
                    if (info.size > 0 && track >= 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) muxer.writeSampleData(track, codec.getOutputBuffer(o)!!, info)
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                } else if (o == MediaCodec.INFO_TRY_AGAIN_LATER) { if (!end || ++waited > 50) return }
            }
        }
        private var waited = 0

        fun close() {
            try {
                val i = codec.dequeueInputBuffer(200_000)
                if (i >= 0) { codec.queueInputBuffer(i, 0, 0, samples * 1_000_000 / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM); drain(true) }
            } finally {
                runCatching { codec.stop() }; codec.release()
                runCatching { if (track >= 0) muxer.stop() }; muxer.release()
            }
        }

        companion object {
            /** False for a page that was never closed. */
            fun isWhole(file: File): Boolean = runCatching {
                MediaMetadataRetriever().use { r -> r.setDataSource(file.path); (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) > 1_000 }
            }.getOrDefault(false)
        }
    }
}
