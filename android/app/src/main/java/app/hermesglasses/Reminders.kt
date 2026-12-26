package app.hermesglasses

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Something to be reminded of. [every]: "", "day", "weekday" or "week". [rang]: it has gone off, and is kept a while so it can be asked about. */
data class Reminder(val id: Int, val at: Long, val what: String, val every: String = "", val rang: Boolean = false) {
    /** "wake me at six" has to get someone out of bed; "call mum" only has to be noticed. */
    val isAlarm get() = Regex("\\b(?:alarm|wake)|ಅಲಾರ|ಎದ್ದೇಳ|ಎಬ್ಬಿಸ|अलार्म|जगा", RegexOption.IGNORE_CASE).containsMatchIn(what)

    fun whenItIs(zone: ZoneId = ZoneId.systemDefault()): String =
        DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH).format(Instant.ofEpochMilli(at).atZone(zone)) + if (every.isEmpty()) "" else " (every $every)"

    companion object {
        /** Bullets, stars and spaces, but no letters of any language and no new line. */
        const val MARKS = "[^\\p{L}\\p{M}\\p{N}\\n]"
        private val SET = Regex("(?m)^$MARKS*REMIND:$MARKS*(\\d{4}-\\d{2}-\\d{2})[ T](\\d{1,2}:\\d{2})(?::\\d{2})?\\s*\\|\\s*(.+?)\\s*$")
        private val DROP = Regex("(?m)^$MARKS*FORGET:$MARKS*(\\d+).*$")

        /** What an answer asks the phone to do about reminders, and what is left to say. */
        data class Orders(val say: String, val set: List<Reminder>, val drop: List<Int>)

        /** Hermes ends an answer with REMIND: or FORGET: lines. They are for the phone, not for speaking. */
        fun read(answer: String, zone: ZoneId = ZoneId.systemDefault()): Orders {
            val set = SET.findAll(answer).mapNotNull { m ->
                val at = runCatching { LocalDateTime.parse("${m.groupValues[1]}T${m.groupValues[2].padStart(5, '0')}").atZone(zone).toInstant().toEpochMilli() }.getOrNull() ?: return@mapNotNull null
                val parts = m.groupValues[3].split("|").map { it.trim().trim('*', '"') }
                val every = parts.drop(1).firstNotNullOfOrNull { Regex("every (weekday|week|day)", RegexOption.IGNORE_CASE).find(it) }?.groupValues?.get(1)?.lowercase().orEmpty()
                Reminder(0, at, parts[0].take(200), every)
            }.toList()
            return Orders(answer.replace(SET, "").replace(DROP, "").replace(Regex("(?m)^$MARKS*REMIND:.*$"), "").trim(), set, DROP.findAll(answer).map { it.groupValues[1].toInt() }.toList())
        }

        /** The next time after [now] for one that repeats. */
        fun next(r: Reminder, now: Long, zone: ZoneId = ZoneId.systemDefault()): Reminder? {
            if (r.every.isEmpty()) return null
            var t: ZonedDateTime = Instant.ofEpochMilli(r.at).atZone(zone)
            do {
                t = if (r.every == "week") t.plusWeeks(1) else t.plusDays(1)
            } while (t.toInstant().toEpochMilli() <= now || r.every == "weekday" && t.dayOfWeek.value > 5)
            return r.copy(at = t.toInstant().toEpochMilli(), rang = false)
        }

        private val ASKS = Regex("\\b(?:remind|reminders?|alarm|wake me|let me forget|nenap\\w*|nenpu\\w*|yaad dila\\w*)\\b|ನೆನಪಿ|ನೆನಪು ಮಾಡ|ರಿಮೈಂ|ಅಲಾರ|याद दिला|रिमाइ|अलार्म", RegexOption.IGNORE_CASE)

        /** Asking about reminders, rather than for one. */
        fun isQuestion(said: String) = "?" in said || Regex("^\\s*(?:what|which|when|did|do|have|is|are|any|list|how|show)\\b|ಇಟ್ಟಿದ್ದ|ಏನೇನು|ಯಾವ", RegexOption.IGNORE_CASE).containsMatchIn(said)

        /** "Did I ask for a reminder?" and "I told you to remind me": about one from before. */
        fun looksBack(said: String) = isAbout(said) && Regex("\\b(?:did (?:i|you)|had i|have i|i (?:had |have )?(?:told|asked|said|set|gave)|(?:he|ke)lidd?\\w*|ittidd?\\w*|(?:bola|kaha) tha)\\b|ಹೇಳಿದ್|ಕೇಳಿದ್|ಇಟ್ಟಿದ್|ಹಾಕಿದ್|कहा था|बोला था|लगाया था", RegexOption.IGNORE_CASE).containsMatchIn(said)

        /** Whether the words are about reminders, in any of the languages Kish speaks. */
        fun isAbout(said: String) = ASKS.containsMatchIn(said)
    }
}

/**
 * Reminders and alarms for a time of day, kept by the phone: Android's own alarm clock rings them, so neither a sleeping Hermes nor a
 * closed app can forget them. Hermes only works out what was meant, in whatever language it was said. Encrypted on the phone.
 */
class Reminders(private val app: GlassesApp, private val store: Store) {
    private val _all = MutableStateFlow(load())
    /** Coming ones first, by time. */
    val all: StateFlow<List<Reminder>> = _all
    val coming get() = _all.value.filter { !it.rang }.sortedBy { it.at }

    /** For Hermes, with every question: how to set one, and what is set. */
    fun briefing(): String {
        val rang = _all.value.filter { it.rang }.sortedByDescending { it.at }.take(3)
        return "Reminders and alarms are kept by the phone, not by you. To set one, end your answer with a separate line REMIND: yyyy-MM-dd HH:mm | what, in the user's " +
            "words (add | every day, | every weekday or | every week if they asked for that). To delete one, a line FORGET: and its number. To change one, do both. " +
            "Those lines aren't read out. Without that line nothing is set, so never say it is. Ask if the time isn't clear. Set now: " +
            coming.take(12).joinToString("; ") { "#${it.id} ${it.whenItIs()}: ${it.what}" }.ifEmpty { "none" } + "." +
            if (rang.isEmpty()) "" else " Already went off: ${rang.joinToString("; ") { "${it.whenItIs()}: ${it.what}" }}."
    }

    /** Does what [answer] asks for and returns what should be said, with the plain facts for the watch's card in [facts]. */
    fun take(answer: String, facts: (String) -> Unit = {}): String {
        val o = Reminder.read(answer)
        val now = System.currentTimeMillis()
        o.drop.forEach(::remove)
        val late = o.set.filter { it.at <= now && it.every.isEmpty() }
        val added = (o.set - late.toSet()).map { add(if (it.at <= now) Reminder.next(it, now)!! else it) }
        if (added.isNotEmpty()) facts(added.joinToString("\n") { "Reminder: ${it.whenItIs()}, ${it.what}" })
        Diag.log("reminders: ${added.size} set, ${o.drop.size} removed, ${late.size} too late")
        return (o.say.ifEmpty { if (added.isNotEmpty()) "Okay, I'll remind you ${added[0].whenItIs()}." else if (o.drop.isNotEmpty()) "Okay, that's removed." else "" } +
            if (late.isNotEmpty()) " I couldn't set that one: the time has already passed." else "").trim()
    }

    @Synchronized fun add(r: Reminder): Reminder {
        val made = r.copy(id = (_all.value.maxOfOrNull { it.id } ?: 0) + 1)
        save(_all.value + made)
        arm(made)
        return made
    }

    @Synchronized fun remove(id: Int) {
        save(_all.value.filter { it.id != id })
        alarms.cancel(pending(id))
    }

    /** After a restart or an update: Android forgets alarms when the phone restarts. Ones missed meanwhile ring now. */
    fun armAll() { coming.forEach { if (it.at <= System.currentTimeMillis()) ring(it.id) else arm(it) } }

    fun snooze(id: Int) { _all.value.firstOrNull { it.id == id }?.let { add(Reminder(0, System.currentTimeMillis() + 10 * 60_000, it.what)) } }

    fun ring(id: Int) {
        val r = _all.value.firstOrNull { it.id == id && !it.rang } ?: return
        val next = Reminder.next(r, System.currentTimeMillis())
        synchronized(this) { save(_all.value.map { if (it.id != id) it else next ?: r.copy(rang = true) }) }
        next?.let(::arm)
        Diag.log("reminder rings")
        val nm = app.getSystemService(NotificationManager::class.java)
        val channel = if (r.isAlarm) "alarms" else "reminders"
        nm.createNotificationChannel(NotificationChannel(channel, if (r.isAlarm) "Alarms" else "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(if (r.isAlarm) RingtoneManager.TYPE_ALARM else RingtoneManager.TYPE_NOTIFICATION), AudioAttributes.Builder()
                .setUsage(if (r.isAlarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION_EVENT).build())
            enableVibration(true)
        })
        val open = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val later = PendingIntent.getBroadcast(app, id, Intent(app, ReminderReceiver::class.java).setAction(LATER).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(NOTE + id, Notification.Builder(app, channel).setSmallIcon(R.drawable.ic_notification).setContentTitle(r.what).setContentText("Reminder")
            .setStyle(Notification.BigTextStyle().bigText("Reminder")).setContentIntent(open).setAutoCancel(true).setCategory(Notification.CATEGORY_REMINDER)
            .addAction(Notification.Action.Builder(null, "In 10 minutes", later).build()).setLocalOnly(app.desk.linked.value).build()
            .apply { if (r.isAlarm) flags = flags or Notification.FLAG_INSISTENT })
        app.desk.alert("Reminder", r.what)
        // In the glasses too, but never out loud from the phone: it may be on a desk among other people.
        if (app.glasses.name.value != null && !Status.phase.value.inCall) {
            Chime.heard()
            val voice = PhoneVoice(app)
            voice.say("Reminder. ${r.what}")
            Handler(Looper.getMainLooper()).postDelayed({ voice.close() }, 15_000)
        }
    }

    private val alarms = app.getSystemService(AlarmManager::class.java)

    private fun arm(r: Reminder) {
        val show = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        alarms.setAlarmClock(AlarmManager.AlarmClockInfo(r.at, show), pending(r.id))
    }

    private fun pending(id: Int) = PendingIntent.getBroadcast(app, id, Intent(app, ReminderReceiver::class.java).setAction(RING).putExtra("id", id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun save(list: List<Reminder>) {
        val rang = list.filter { it.rang }.sortedByDescending { it.at }.take(20)
        val kept = list.filter { !it.rang } + rang
        _all.value = kept
        store["reminders"] = JSONArray(kept.map { JSONObject().put("id", it.id).put("at", it.at).put("what", it.what).put("every", it.every).put("rang", it.rang) }).toString()
    }

    private fun load(): List<Reminder> = runCatching {
        val a = JSONArray(store["reminders"] ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it) }.map { Reminder(it.getInt("id"), it.getLong("at"), it.getString("what"), it.optString("every"), it.optBoolean("rang")) }
    }.getOrDefault(emptyList())

    companion object {
        const val RING = "app.hermesglasses.RING"
        const val LATER = "app.hermesglasses.LATER"
        const val NOTE = 20_000
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as GlassesApp
        val id = intent.getIntExtra("id", 0)
        when (intent.action) {
            Reminders.RING -> app.reminders.ring(id)
            Reminders.LATER -> { app.reminders.snooze(id); context.getSystemService(NotificationManager::class.java).cancel(Reminders.NOTE + id) }
        }
        val done = goAsync() // time to reach the watch and to say it
        Handler(Looper.getMainLooper()).postDelayed({ done.finish() }, 9_000)
    }
}

/** Alarms don't survive a restart of the phone, so they're set again. Listening doesn't either, and Android only gives the microphone back once Kish is opened. */
class StartedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext as GlassesApp
        app.reminders.armAll()
        Timers.armAll(context)
        Diag.log("the phone restarted")
        if (app.hermes.signedIn && (app.settings.wake.value || app.desk.wanted))
            Updates.note(context, "Tap once to wake Kish", if (app.settings.wake.value) "Your phone restarted. After this, \"${app.settings.phrase.value.label}\" works again." else "Your phone restarted. After this, the talk button on your watch works again.", local = true)
    }
}
