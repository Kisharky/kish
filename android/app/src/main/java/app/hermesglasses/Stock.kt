package app.hermesglasses

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One line of a stocktake: [count] of [what]. [code]: the number on the label. [note]: what couldn't be read. */
data class Counted(val at: Long, val what: String, val count: Int, val code: String = "", val note: String = "") {
    val spoken get() = "$count × $what${if (code.isEmpty()) "" else ", $code"}"
}

/** A stocktake by looking at things. The list stays on this phone, encrypted, until the user shares it or puts it in a sheet. */
class Stock(private val context: Context, private val store: Store) {
    private val _all = MutableStateFlow(load())
    val all: StateFlow<List<Counted>> = _all
    private var touchedAt = 0L
    private var lastAdded = 0

    /** "Make it 14" and "undo" are about the last thing counted, and only for a while. */
    val recent get() = _all.value.isNotEmpty() && System.currentTimeMillis() - touchedAt < 10 * 60_000

    /** Adds what Hermes read from a photo, and says what it was. */
    fun take(answer: String): String {
        val (found, unsure) = StockWords.read(answer) ?: return answer.takeIf { it.startsWith("Sorry, ") } ?: "I couldn't count that. Go a bit closer, with the label facing you, and try again."
        if (found.isEmpty()) return "I couldn't count anything there. ${unsure.ifEmpty { "Go a bit closer and try again." }}"
        save(_all.value + found.map { it.copy(note = unsure.take(120)) })
        lastAdded = found.size
        return StockWords.said(found, unsure)
    }

    fun undo(): String {
        val n = lastAdded.coerceIn(1, _all.value.size.coerceAtLeast(1))
        val gone = _all.value.takeLast(n)
        if (gone.isEmpty()) return "The stocktake is empty."
        save(_all.value.dropLast(n)); lastAdded = 1
        return "Removed ${gone.joinToString(", ") { it.what }}."
    }

    fun fix(count: Int): String {
        val last = _all.value.lastOrNull() ?: return "The stocktake is empty."
        save(_all.value.dropLast(1) + last.copy(count = count))
        return "Okay, $count × ${last.what}."
    }

    fun forget(c: Counted) = save(_all.value - c)
    fun clear() { save(emptyList()); touchedAt = 0 }

    fun total(): String = _all.value.let { l ->
        if (l.isEmpty()) "The stocktake is empty. Look at something and say \"count these\"."
        else "${l.size} ${if (l.size == 1) "line" else "lines"} so far. " + l.takeLast(5).joinToString("; ") { it.spoken } + if (l.size > 5) ", and ${l.size - 5} before that." else "."
    }

    /** The list as a file that Excel and Google Sheets open. */
    fun sharing(): Intent {
        val file = File(context.cacheDir, "share").apply { mkdirs() }.resolve("Stocktake ${LocalDate.now()}.csv")
        file.writeBytes(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + StockWords.csv(_all.value).toByteArray()) // with this mark, Excel shows Kannada and Hindi right
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
        return Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", uri) }, "Share the stocktake")
    }

    /** Asked for by voice: where it goes is picked on the phone. */
    fun leave(): String {
        if (_all.value.isEmpty()) return "The stocktake is empty."
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("links", "Things to finish on your phone", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(NOTE, Notification.Builder(context, "links").setSmallIcon(R.drawable.ic_notification).setContentTitle("Share the stocktake").setContentText("${_all.value.size} lines. Tap to choose where it goes.")
            .setContentIntent(PendingIntent.getActivity(context, NOTE, sharing(), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).setAutoCancel(true).build())
        return "It's on your phone. Tap the notification to choose where it goes."
    }

    @Synchronized private fun save(list: List<Counted>) {
        _all.value = list.takeLast(2_000)
        touchedAt = System.currentTimeMillis()
        store["stock"] = JSONArray(_all.value.map { JSONObject().put("at", it.at).put("what", it.what).put("count", it.count).put("code", it.code).put("note", it.note) }).toString()
    }

    private fun load(): List<Counted> = runCatching {
        val a = JSONArray(store["stock"] ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it) }.map { Counted(it.getLong("at"), it.getString("what"), it.getInt("count"), it.optString("code"), it.optString("note")) }
    }.getOrDefault(emptyList())

    private companion object { const val NOTE = 30_000 }
}

object StockWords {
    /** For Hermes, with the photo. */
    const val ASK = "\n\n[Stocktake. Count what is in front of the user in this photo, one entry for each different product, and read its label. Count only what you really see, and say so if some is hidden or blurred. " +
        "Never guess a code: leave it empty if any character is unclear. Reply with only this JSON: {\"items\": [{\"what\": \"short product name, with size or colour if that's on the label, in English\", \"count\": 3, " +
        "\"code\": \"the item number, SKU or barcode number exactly as printed, or empty\"}], \"unsure\": \"one short sentence about what you couldn't see or read, or empty\"}]"

    /** The things counted and what was unclear, or null if that's not what [answer] is. */
    fun read(answer: String, now: Long = System.currentTimeMillis()): Pair<List<Counted>, String>? {
        val o = runCatching { JSONObject(answer.substring(answer.indexOf('{'), answer.lastIndexOf('}') + 1)) }.getOrNull() ?: return null
        val a = o.optJSONArray("items") ?: return null
        val items = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { i ->
            val what = i.optString("what").trim().take(120)
            val n = i.optInt("count", 0)
            if (what.isEmpty() || n !in 1..99_999) null else Counted(now, what, n, (i.opt("code")?.takeIf { it != JSONObject.NULL }?.toString() ?: "").trim().take(60))
        }
        return items to (o.opt("unsure") as? String).orEmpty().trim()
    }

    fun said(found: List<Counted>, unsure: String): String = found.take(4).joinToString(", ") { "${it.count} × ${it.what}" } + (if (found.size > 4) " and ${found.size - 4} more" else "") + ". Logged." +
        (found.singleOrNull()?.code?.takeIf { it.isNotEmpty() }?.let { " Code $it." } ?: "") + if (unsure.isEmpty()) "" else " ${unsure.trimEnd('.')}."

    /** A cell that starts like a formula would run as one in Excel, and a label can say anything. */
    private fun cell(s: String) = "\"" + (if (s.isNotEmpty() && s[0] in "=+-@\t\r") "'$s" else s).replace("\"", "\"\"").replace("\n", " ") + "\""

    fun rows(all: List<Counted>, zone: ZoneId = ZoneId.systemDefault()): List<List<String>> =
        all.map { listOf(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(Instant.ofEpochMilli(it.at).atZone(zone)), it.what, it.count.toString(), it.code, it.note) }
    val HEAD = listOf("Time", "Item", "Count", "Code", "Note")
    fun csv(all: List<Counted>, zone: ZoneId = ZoneId.systemDefault()): String = (listOf(HEAD) + rows(all, zone)).joinToString("\r\n") { r -> r.joinToString(",") { cell(it) } } + "\r\n"

    /** For the apps chat: the rows themselves, so that nothing has to be made up. */
    fun forSheet(all: List<Counted>): String = "Write to the Google Sheet called \"Kish stocktake\": look for it by that name first, and only make a new one if it isn't there. Put a header row ${JSONArray(HEAD)} at the top if it's empty, then add " +
        "exactly these rows below what is there, in one go, as plain text and numbers: ${JSONArray(rows(all).map { JSONArray(it) })}. Say how many rows were added."
}
