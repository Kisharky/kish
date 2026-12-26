package app.hermesglasses

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import kotlinx.coroutines.flow.MutableStateFlow

/** How to get somewhere. [code]: what Google Maps calls it, or empty where its directions can only be shown, not spoken along the way. */
enum class Travel(val code: String, val said: String, val words: String) {
    Drive("d", "", "drive|driving|car"), Walk("w", "walking", "walk|walking|foot"), Bike("b", "by bike", "bike|bicycle|cycle|cycling"),
    Transit("", "by public transport", "transit|bus|train|tram|metro|public transport");

    companion object { fun of(word: String) = entries.firstOrNull { Regex("\\b(?:${it.words})\\b").containsMatchIn(word.lowercase()) } ?: Drive }
}

/**
 * Where Google Maps is taking the user right now. [next]: "In 200 m, turn left onto Chapel St". [rest]: "12 min, 4.5 km, arriving 3:52 PM".
 * [side]: whether [next] says which way. Maps often gives only the street in words, and the way as an arrow, which isn't worth guessing at.
 */
data class Guide(val next: String, val rest: String, val side: Boolean = true) {
    fun spoken() = listOf(next, if (side) "" else "Google Maps will say which way", rest).filter { it.isNotEmpty() }.joinToString(". ") + "."

    companion object {
        private val DISTANCE = Regex("^(?:in )?~?([\\d.,]+) ?(?:m|km|mi|ft|yd|metres?|meters?|kilometres?|kilometers?|miles?|feet|yards?)$", RegexOption.IGNORE_CASE)
        private val SUMS = Regex("\\b(?:min|hr|h)\\b.*[·•]|[·•] ?[\\d.,]+ ?(?:km|mi|min|hr)\\b|\\bETA\\b")
        private val STEP = Regex("^(?:turn|head|continue|keep|take|merge|make|exit|slight|sharp|at|arrive|use|stay|go|walk|enter|cross|get|board|follow|you|your|bear|leave|drive|ride|u-turn|start)\\b", RegexOption.IGNORE_CASE)
        private val ARRIVES = Regex("(\\d{1,2}:\\d{2}(?: ?[ap]\\.?m\\.?)?)(?: [A-Z]{2,5}(?:[+-][\\d:]+)?)? ETA", RegexOption.IGNORE_CASE)

        /** Maps puts the distance and the turn in either order, the time and distance left in a line of its own, and unbreakable spaces everywhere. */
        fun read(title: String, text: String, left: String, more: List<String> = emptyList()): Guide? {
            fun plain(s: String) = s.replace(Regex("[\\s\\u00A0\\u2007\\u2009\\u202F]+"), " ").trim()
            val all = (listOf(title, text) + more).map(::plain).filter { it.isNotEmpty() }.distinct()
            val rest = plain(left).ifEmpty { all.firstOrNull { SUMS.containsMatchIn(it) }.orEmpty() }
            val steps = all.filter { it != rest }.flatMap { s ->
                Regex("^([\\d.,]+ ?(?:m|km|mi|ft|yd)) [-–·•] (.+)$").find(s)?.groupValues?.drop(1) ?: listOf(s)
            }
            val far = steps.firstOrNull { DISTANCE.matches(it) }
            val turn = steps.firstOrNull { !DISTANCE.matches(it) }.orEmpty()
            if (turn.isEmpty()) return null
            val step = STEP.containsMatchIn(turn)
            val now = far != null && DISTANCE.find(far)!!.groupValues[1].trim('0', '.', ',').isEmpty()
            return Guide((if (now) "Now, " else if (far != null) "In ${far.removePrefix("In ").removePrefix("in ")}, " else "") + (if (step && far != null) turn.replaceFirstChar { it.lowercase() } else turn),
                rest.replace(Regex(" ?[·•] ?"), ", ").replace(ARRIVES, "arriving $1").trim(), step)
        }
    }
}

/** Turn by turn by voice. Google Maps finds the way and speaks the turns; Kish starts and stops it, and knows what comes next. */
object Directions {
    const val MAPS = "com.google.android.apps.maps"
    val now = MutableStateFlow<Guide?>(null)
    /** The button in Maps' own notification that ends the guiding. */
    @Volatile var end: Notification.Action? = null

    fun reader(context: Context) = ComponentName(context, MapsReader::class.java)
    fun canRead(context: Context) = context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(reader(context))

    /** For Hermes, with every question: how to start it in any language, and what comes next. */
    fun briefing(context: Context): String = "You can start Google Maps turn-by-turn directions on their phone. When they want to go somewhere, end your answer with one separate line GO: and the place in English " +
        "letters, as exact as they were (add | walk, | bike or | transit if they said so). GO: stop ends the directions. Those lines aren't read out, and without one nothing happens." +
        (now.value?.let { " Google Maps is guiding them now. Next: ${it.next}. Left: ${it.rest.ifEmpty { "unknown" }}." }
            ?: if (canRead(context)) "" else " You can't see the next turn; if they ask for it, say they can allow that in Kish under Devices, Phone.")

    data class Order(val say: String, val place: String = "", val how: Travel = Travel.Drive, val stop: Boolean = false)
    private val LINE = Regex("(?m)^${Reminder.MARKS}*GO:[ \\t*]*(.*?)[ \\t*]*$")

    fun read(answer: String): Order {
        val parts = LINE.find(answer)?.groupValues?.get(1)?.split("|")?.map { it.trim().trim('"', '*', '`') } ?: return Order(answer)
        val say = answer.replace(LINE, "").trim()
        val stop = parts[0].trimEnd('.').lowercase() in listOf("stop", "end", "off")
        return Order(say, if (stop) "" else parts[0], Travel.of(parts.drop(1).joinToString(" ")), stop)
    }

    /** False when Maps isn't guiding, or Kish can't reach its button. */
    fun stop(): Boolean = end?.let { runCatching { it.actionIntent.send() }.isSuccess }.also { if (it == true) { now.value = null; end = null } } == true
}

/**
 * Reads what Google Maps shows while it guides. Android gives this only as "notification access", for every app at once, so anything
 * that isn't from Google Maps is dropped here before it's looked at, and messages are never even handed over (see the manifest).
 */
class MapsReader : NotificationListenerService() {
    override fun onListenerConnected() { runCatching { activeNotifications?.forEach(::look) } }
    override fun onListenerDisconnected() { Directions.now.value = null; Directions.end = null }
    override fun onNotificationPosted(n: StatusBarNotification) = look(n)
    override fun onNotificationRemoved(n: StatusBarNotification) { if (isMaps(n)) { Directions.now.value = null; Directions.end = null } }

    private fun isMaps(n: StatusBarNotification) = n.packageName == Directions.MAPS && n.isOngoing || BuildConfig.DEBUG && n.packageName == "com.android.shell"

    private fun look(n: StatusBarNotification) {
        if (!isMaps(n)) return
        val note = n.notification
        fun text(key: String) = note.extras.getCharSequence(key)?.toString().orEmpty()
        val title = text(Notification.EXTRA_TITLE)
        val body = text(Notification.EXTRA_TEXT).ifEmpty { text(Notification.EXTRA_BIG_TEXT) }
        // Older versions of Maps draw their own notification instead of filling in the usual fields.
        @Suppress("DEPRECATION") val drawn = if (title.isNotEmpty() && body.isNotEmpty()) emptyList() else
            runCatching { words((note.bigContentView ?: note.contentView)?.apply(this, FrameLayout(this))) }.getOrDefault(emptyList())
        val guide = Guide.read(title, body, text(Notification.EXTRA_SUB_TEXT), drawn)
        if (BuildConfig.DEBUG) Diag.log("directions seen: ${all(note.extras)} buttons ${note.actions?.map { it.title }} ticker ${note.tickerText} = $guide")
        if (Directions.now.value == null && guide != null) Diag.log("directions: title ${title.length}, text ${body.length}, sub ${text(Notification.EXTRA_SUB_TEXT).length}, drawn ${drawn.size}, buttons ${note.actions?.size ?: 0}")
        Directions.now.value = guide
        Directions.end = note.actions?.firstOrNull { END.containsMatchIn(it.title ?: "") }
    }

    /** Every text in it, for the simulated phone's log. */
    private fun all(b: android.os.Bundle): String = b.keySet().mapNotNull { k ->
        @Suppress("DEPRECATION") when (val v = b.get(k)) { is CharSequence -> "$k=$v"; is android.os.Bundle -> "$k={${all(v)}}"; is Array<*> -> v.filterIsInstance<android.os.Bundle>().joinToString { "$k[]={${all(it)}}" }.ifEmpty { null }; else -> null }
    }.joinToString("; ")

    private fun words(v: View?): List<String> = when (v) {
        is TextView -> listOf(v.text?.toString().orEmpty()).filter { it.isNotBlank() }
        is ViewGroup -> (0 until v.childCount).flatMap { words(v.getChildAt(it)) }
        else -> emptyList()
    }

    private companion object { val END = Regex("exit|stop|end|close|quit|ನಿಲ್ಲಿಸ|ನಿರ್ಗಮಿಸ|बंद|रोक", RegexOption.IGNORE_CASE) }
}
