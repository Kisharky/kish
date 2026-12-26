package app.hermesglasses

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private fun timeOf(at: Long): String = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH).format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

/** An approved sample to check others against. [about]: what Hermes sees on it. */
data class Sample(val id: String, val name: String, val about: String, val at: Long)
/** One piece that was held against a sample. */
data class Checked(val id: String, val sample: String, val about: String, val at: Long, val verdict: Verdict) { val whenItWas: String get() = timeOf(at) }

/** Samples and what was checked against them. Photos are files, encrypted, and only on this phone. */
class Samples(private val app: GlassesApp, private val store: SecureStore) {
    private val folder get() = File(app.filesDir, "samples").apply { mkdirs() }
    private val _all = MutableStateFlow(load("samples") { Sample(it.getString("id"), it.getString("name"), it.optString("about"), it.getLong("at")) })
    private val _checks = MutableStateFlow(load("checks") { Checked(it.getString("id"), it.getString("sample"), it.optString("about"), it.getLong("at"), ExtraWords.verdict(it.getString("verdict"))) })
    /** Newest first. */
    val all: StateFlow<List<Sample>> = _all
    val checks: StateFlow<List<Checked>> = _checks

    /** The one with this name, however it was spelt. Without a name, the last one. */
    fun find(name: String): Sample? = if (name.isBlank()) _all.value.firstOrNull() else ExtraWords.code(name).let { c -> _all.value.firstOrNull { ExtraWords.code(it.name) == c } ?: _all.value.filter { val o = ExtraWords.code(it.name); c.length > 2 && (o.endsWith(c) || c.endsWith(o)) }.singleOrNull() }

    suspend fun photo(id: String): ByteArray? = withContext(Dispatchers.IO) { File(folder, "$id.sealed").takeIf { it.exists() }?.let { store.unseal(it.readBytes()) } }
    private suspend fun keep(id: String, jpeg: ByteArray) = withContext(Dispatchers.IO) { File(folder, "$id.sealed").writeBytes(store.seal(jpeg)) }

    /** A new photo under the same name takes the old one's place. */
    suspend fun add(name: String, about: String, jpeg: ByteArray): Sample {
        val s = Sample(UUID.randomUUID().toString(), ExtraWords.label(name), about.trim().take(400), System.currentTimeMillis())
        keep(s.id, jpeg)
        val old = _all.value.filter { ExtraWords.code(it.name) == ExtraWords.code(name) }
        saveSamples(listOf(s) + (_all.value - old.toSet()))
        old.forEach { File(folder, "${it.id}.sealed").delete() }
        return s
    }

    suspend fun checked(s: Sample, v: Verdict, both: ByteArray) {
        val c = Checked(UUID.randomUUID().toString(), s.name, s.about, System.currentTimeMillis(), v)
        keep(c.id, both)
        val list = listOf(c) + _checks.value
        list.drop(MAX).forEach { File(folder, "${it.id}.sealed").delete() }
        saveChecks(list.take(MAX))
    }

    fun delete(s: Sample) { saveSamples(_all.value - s); File(folder, "${s.id}.sealed").delete() }
    fun delete(c: Checked) { saveChecks(_checks.value - c); File(folder, "${c.id}.sealed").delete() }

    /** The sample on the left and the new piece on the right, equally high. */
    suspend fun sideBySide(sample: ByteArray, now: ByteArray): ByteArray = withContext(Dispatchers.Default) {
        val a = BitmapFactory.decodeByteArray(sample, 0, sample.size); val b = BitmapFactory.decodeByteArray(now, 0, now.size)
        val high = minOf(1_200, maxOf(a.height, b.height)); val gap = 24; val top = 56
        val wa = a.width * high / a.height; val wb = b.width * high / b.height
        val out = Bitmap.createBitmap(wa + gap + wb, high + top, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
            drawBitmap(a, null, Rect(0, top, wa, top + high), smooth); drawBitmap(b, null, Rect(wa + gap, top, wa + gap + wb, top + high), smooth)
            val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 34f }
            drawText("Approved sample", 8f, 40f, pen); drawText("Now", wa + gap + 8f, 40f, pen)
        }
        ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
    }

    /** What the report is about: the checks of the last day that had any. */
    val latest: List<Checked> get() = _checks.value.let { l -> val day = l.firstOrNull()?.at?.let(::dayOf); l.takeWhile { dayOf(it.at) == day }.asReversed() }

    suspend fun report(): Intent = withContext(Dispatchers.IO) {
        val some = latest
        val day = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH).format(dayOf(some.first().at))
        val doc = NotesDoc.report("Quality check", day, some.map { NotesDoc.Checked(it.sample, it.about, it.whenItWas, it.verdict, photo(it.id)) })
        val file = File(app.cacheDir, "share").apply { mkdirs() }.resolve("Quality check ${dayOf(some.first().at)}.docx").apply { writeBytes(doc) }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.share", file)
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType(NotesDoc.TYPE).putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, "Quality check, $day").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = android.content.ClipData.newRawUri("", uri) }, "Send the report")
    }

    /** Asked for by voice: where it goes is picked on the phone. */
    suspend fun leave(): String {
        val n = latest.size
        if (n == 0) return "Nothing has been checked yet. Say \"save this as sample one\", and then \"compare this with sample one\" for the next piece."
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("links", "Things to finish on your phone", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(NOTE, Notification.Builder(app, "links").setSmallIcon(R.drawable.ic_notification).setContentTitle("Your quality report is ready").setContentText("$n ${if (n == 1) "piece" else "pieces"}. Tap to choose where it goes.")
            .setContentIntent(PendingIntent.getActivity(app, NOTE, report(), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).setAutoCancel(true).build())
        return "The report is on your phone, with $n ${if (n == 1) "piece" else "pieces"} and the photos. Tap the notification to choose where it goes."
    }

    private fun dayOf(at: Long): LocalDate = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

    @Synchronized private fun saveSamples(l: List<Sample>) { _all.value = l; store["samples"] = JSONArray(l.map { JSONObject().put("id", it.id).put("name", it.name).put("about", it.about).put("at", it.at) }).toString() }
    @Synchronized private fun saveChecks(l: List<Checked>) {
        _checks.value = l
        store["checks"] = JSONArray(l.map { c -> JSONObject().put("id", c.id).put("sample", c.sample).put("about", c.about).put("at", c.at).put("verdict", JSONObject().put("same", c.verdict.same ?: JSONObject.NULL).put("says", c.verdict.says)
            .put("differences", JSONArray(c.verdict.differences)).put("by_hand", JSONArray(c.verdict.byHand)).toString()) }).toString()
    }
    private fun <T> load(key: String, read: (JSONObject) -> T): List<T> = runCatching { val a = JSONArray(store[key] ?: "[]"); (0 until a.length()).map { read(a.getJSONObject(it)) } }.getOrDefault(emptyList())

    private companion object { const val NOTE = 30_001; const val MAX = 60 }
}

/** Something Hermes works on while the user does other things. [found] is empty until it's done. */
data class Errand(val id: String, val what: String, val at: Long, val found: String = "", val failed: Boolean = false, val tries: Int = 0) { val whenItWas: String get() = timeOf(at) }

/** Work for later: asked for in one breath, done in a chat of its own, and told on the watch and the phone when it's ready. */
class Errands(private val app: GlassesApp, private val store: Store) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _all = MutableStateFlow(load())
    /** Newest first. */
    val all: StateFlow<List<Errand>> = _all
    private val _working = MutableStateFlow(false)
    /** Hermes is on it, so the phone mustn't fall asleep over it. */
    val working: StateFlow<Boolean> = _working
    private var work: Job? = null

    fun add(what: String) {
        save(listOf(Errand(UUID.randomUUID().toString(), what.trim(), System.currentTimeMillis())) + _all.value)
        go()
    }

    fun forget(e: Errand) = save(_all.value.filter { it.id != e.id })

    /** Goes on with whatever isn't done, also after the phone was restarted. */
    fun go() {
        if (work?.isActive == true || !app.hermes.signedIn || _all.value.none { it.found.isEmpty() }) return
        _working.value = true
        work = scope.launch {
            while (true) {
                val e = _all.value.lastOrNull { it.found.isEmpty() } ?: break
                change(e.id) { it.copy(tries = it.tries + 1) }
                val (found, failed) = try { look(e.what) to false } catch (x: CancellationException) {
                    if (x is kotlinx.coroutines.TimeoutCancellationException) "It took Hermes longer than fifteen minutes, so I stopped it. Try asking for a smaller part." to true else throw x
                } catch (x: Exception) {
                    Diag.log("errand: ${x.message}")
                    if (e.tries < 2) { delay(20_000); continue }
                    "Hermes couldn't be reached. ${x.message.orEmpty()}" to true
                }
                change(e.id) { it.copy(found = found.ifBlank { "Hermes came back with nothing." }, failed = failed) }
                if (_all.value.any { it.id == e.id }) tell(e.what, found)
            }
        }.also { it.invokeOnCompletion { _working.value = false; scope.launch { delay(500); go() } } } // one more look, for something asked at the very last moment
    }

    private suspend fun look(what: String): String {
        val chat = app.hermes.openChat(app.settings.model.value)
        try {
            return chat.ask("$what\n\n[The user asked for this to be done in the background, so take the time to do it well: look things up on the web in several places, compare, and check what doesn't fit together. Today is ${LocalDate.now()}. " +
                "Don't ask anything back: if something isn't clear, choose the most likely meaning and say so. Start with the answer in one or two sentences that can be read out loud. Then an empty line, then the details that matter in short plain lines, with the names of the sources. No markdown.]",
                "", shown = what, most = 15 * 60_000L).trim()
        } finally { chat.close() }
    }

    /** For "what did you find?". The short part is spoken, all of it is on the phone and the watch. */
    fun last(): String {
        val e = _all.value.firstOrNull() ?: return "I'm not working on anything in the background. Say \"look into this and tell me later\"."
        return if (e.found.isEmpty()) "I'm still looking into it. Your watch buzzes when it's ready." else e.found
    }

    private fun tell(what: String, found: String) {
        val short = found.substringBefore("\n\n").trim()
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("errands", "Work that's done", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(what.hashCode(), Notification.Builder(app, "errands").setSmallIcon(R.drawable.ic_notification).setContentTitle(what.replaceFirstChar { it.uppercase() }.take(80)).setContentText(short)
            .setStyle(Notification.BigTextStyle().bigText(found.take(900))).setAutoCancel(true).setLocalOnly(app.desk.linked.value)
            .setContentIntent(PendingIntent.getActivity(app, 31, Intent(app, MainActivity::class.java).putExtra("open", "notes"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
        app.desk.alert(what.take(120), found)
        app.did("Look into: $what", short, 400)
    }

    private fun change(id: String, how: (Errand) -> Errand) = save(_all.value.map { if (it.id == id) how(it) else it })
    @Synchronized private fun save(l: List<Errand>) {
        _all.value = l.take(20)
        store["errands"] = JSONArray(_all.value.map { JSONObject().put("id", it.id).put("what", it.what).put("at", it.at).put("found", it.found).put("failed", it.failed).put("tries", it.tries) }).toString()
    }
    private fun load(): List<Errand> = runCatching {
        val a = JSONArray(store["errands"] ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it) }.map { Errand(it.getString("id"), it.getString("what"), it.getLong("at"), it.optString("found"), it.optBoolean("failed"), it.optInt("tries")) }
    }.getOrDefault(emptyList())
}

/** Shows a photo from the notes on the phone, for "show me the whiteboard from yesterday". */
internal fun GlassesApp.showPhoto(title: String, jpeg: ByteArray) {
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("photos", "Photos you asked for", NotificationManager.IMPORTANCE_HIGH))
    val picture = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inSampleSize = 2 }) ?: return
    nm.notify(30_002, Notification.Builder(this, "photos").setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setLargeIcon(picture).setStyle(Notification.BigPictureStyle().bigPicture(picture))
        .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setLocalOnly(true)
        .setContentIntent(PendingIntent.getActivity(this, 32, Intent(this, MainActivity::class.java).putExtra("open", "notes"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
}
