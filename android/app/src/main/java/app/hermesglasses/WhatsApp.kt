package app.hermesglasses

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Whose new messages are read out as they arrive. */
enum class Aloud(val label: String) { Off("Only when I ask"), People("From people"), Everyone("From groups too") }

/**
 * WhatsApp by voice. There's no other way in than its notifications: they hold the newest messages and WhatsApp's own Reply button,
 * which sends an answer without opening the app. What they say stays in the phone's memory, is never saved, and never gets into the main Hermes chat.
 */
class WhatsApp(private val app: GlassesApp) {
    private class Box(var talk: WaChat, var reply: Notification.Action?, var read: Notification.Action?, var note: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val boxes = LinkedHashMap<String, Box>()
    private val _all = MutableStateFlow<List<WaChat>>(emptyList())
    /** Newest first. */
    val all: StateFlow<List<WaChat>> = _all
    private val toSay = LinkedHashMap<String, Int>()
    private var saying: Job? = null
    private var last: Pair<String, Long>? = null

    /** The chat that was just read out or answered, which "tell her yes" is about. Null after a few minutes, or when it was several. */
    val current: WaChat? get() = synchronized(this) { last?.takeIf { System.currentTimeMillis() - it.second < 5 * 60_000 }?.let { boxes[it.first]?.talk } }
    val installed get() = APPS.any { PhoneActions(app).installed(it) }

    // ---------- what arrives ----------

    fun take(n: StatusBarNotification, old: Boolean) {
        val note = n.notification
        val x = note.extras
        if (note.flags and Notification.FLAG_GROUP_SUMMARY != 0 || n.isOngoing || note.category == Notification.CATEGORY_CALL) return
        @Suppress("DEPRECATION") val raw = x.getParcelableArray(Notification.EXTRA_MESSAGES)
        val messages = raw?.let { Notification.MessagingStyle.Message.getMessagesFromBundleArray(it) }.orEmpty()
        if (messages.isEmpty()) return // "Checking for new messages", a backup
        val title = x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString() ?: x.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val group = x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) || x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) != null && messages.mapNotNull { it.senderPerson?.name }.distinct().size > 1
        val (room, one) = if (group) WhatsAppWords.split(title) else title to ""
        val name = WhatsAppWords.name(room)
        // A message without a sender is the user's own answer, shown under the ones it was for.
        val said = messages.filter { it.senderPerson != null }.map { WaLine(it.senderPerson?.name?.toString() ?: one.ifEmpty { name }, it.text?.toString().orEmpty(), it.timestamp) }.filter { it.words.isNotBlank() }
        if (said.isEmpty()) return
        val key = n.packageName + "|" + (note.shortcutId ?: n.tag ?: name)
        val new = synchronized(this) {
            val box = boxes.remove(key)
            val known = box?.talk?.said.orEmpty()
            val fresh = said.filter { s -> known.none { it.at == s.at && it.words == s.words && it.who == s.who } }
            val actions = note.actions.orEmpty()
            boxes[key] = Box(WaChat(key, name, group, (known + fresh).takeLast(20), (box?.talk?.fresh ?: 0) + fresh.size),
                actions.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true } ?: box?.reply,
                actions.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_MARK_AS_READ }, n.key)
            while (boxes.size > 30) boxes.remove(boxes.keys.first())
            show()
            fresh.size
        }
        if (new > 0 && !old) { Diag.log("whatsapp: $new new"); announce(key, new) }
    }

    /** Read on the phone, or swept away: not new any more, but it can still be answered. */
    fun gone(n: StatusBarNotification) = synchronized(this) {
        boxes.values.firstOrNull { it.note == n.key }?.let { it.talk = it.talk.copy(fresh = 0); show() }
        Unit
    }

    fun forget() = synchronized(this) { boxes.clear(); toSay.clear(); last = null; show() }

    private fun show() { _all.value = boxes.values.map { it.talk }.reversed() }

    // ---------- read out as it arrives ----------

    /** Never from the phone's own speaker, over a conversation, or when the phone is set not to disturb. */
    private fun quiet() = app.glasses.name.value == null || Status.phase.value.inCall || app.notes.on || CallService.onThePhone ||
        app.getSystemService(NotificationManager::class.java).currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }

    private fun announce(key: String, new: Int) {
        val want = app.settings.aloud.value
        val group = synchronized(this) { boxes[key]?.talk?.group } ?: return
        if (want == Aloud.Off || group && want != Aloud.Everyone || quiet()) return
        toSay[key] = (toSay[key] ?: 0) + new
        if (saying?.isActive == true) return
        saying = scope.launch {
            while (toSay.isNotEmpty()) {
                delay(2_500) // people send three messages in a row
                val (k, count) = toSay.entries.first().toPair(); toSay.remove(k)
                val talk = synchronized(this@WhatsApp) { boxes[k]?.talk } ?: continue
                if (talk.fresh == 0 || quiet()) continue // read on the phone meanwhile
                val words = WhatsAppWords.arrived(talk, count)
                Diag.log("whatsapp: read out, ${words.length} letters")
                Chime.heard()
                val voice = PhoneVoice(app)
                voice.say(words)
                heard(k)
                delay((2_500L + words.length * 75L).coerceAtMost(40_000))
                voice.close()
            }
        }
    }

    // ---------- asked for ----------

    private fun heard(key: String, single: Boolean = true) = synchronized(this) {
        boxes[key]?.let { it.talk = it.talk.copy(fresh = 0) }
        last = if (single) key to System.currentTimeMillis() else null
        show()
    }

    fun read(): String {
        val now = _all.value
        val said = WhatsAppWords.read(now)
        val new = now.filter { it.fresh > 0 }
        new.forEach { heard(it.key, single = new.size == 1) }
        return said
    }

    /** What someone wrote. Null when there's no chat with a name like that. */
    fun from(who: String): String? {
        val t = find(who) ?: return null
        heard(t.key)
        val time = java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH).withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.ofEpochMilli(t.said.last().at))
        return "${t.name}, at $time: ${WhatsAppWords.lines(t, 4, maxOf(t.fresh, 3))}"
    }

    fun find(who: String): WaChat? {
        val all = _all.value
        val names = Phonebook.forms(who.lowercase().trim())
        return names.firstNotNullOfOrNull { n -> Phonebook.match(n, all.map { Person(it.name, it.key) }).firstOrNull() }?.let { p -> all.firstOrNull { it.key == p.number } }
    }

    /** Presses WhatsApp's own Reply button. Only after the user's yes to exactly these words. */
    fun send(key: String, words: String): Boolean {
        val action = synchronized(this) { boxes[key]?.reply } ?: return false
        val inputs = action.remoteInputs ?: return false
        val fill = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        RemoteInput.addResultsToIntent(inputs, fill, Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, words) } })
        return runCatching { action.actionIntent.send(app, 0, fill) }.onFailure { Diag.log("whatsapp: $it") }.isSuccess.also { if (it) { heard(key); Diag.log("whatsapp: answered") } }
    }

    /** Somebody who hasn't written lately: WhatsApp opens with the words in it, and the user presses send there. */
    fun open(number: String, words: String): Boolean {
        val home = app.getSystemService(TelephonyManager::class.java).let { it.simCountryIso.ifEmpty { it.networkCountryIso } }.uppercase().ifEmpty { java.util.Locale.getDefault().country }
        val full = PhoneNumberUtils.formatNumberToE164(number, home)?.filter { it.isDigit() } ?: number.filter { it.isDigit() }
        val to = Uri.parse("https://wa.me/$full").buildUpon().appendQueryParameter("text", words).build()
        return APPS.any { a -> runCatching { app.startActivity(Intent(Intent.ACTION_VIEW, to).setPackage(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }

    val locked get() = app.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    companion object {
        val APPS = listOf("com.whatsapp", "com.whatsapp.w4b")
        fun reader(context: Context) = ComponentName(context, WhatsAppReader::class.java)
        fun canRead(context: Context) = context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(reader(context))
        fun isFrom(context: Context, n: StatusBarNotification) = n.packageName in APPS || BuildConfig.DEBUG && n.packageName == context.packageName && n.notification.channelId == "pretend-whatsapp"
    }
}

/** Sees notifications only if the user switches it on, by itself, for WhatsApp. Android can't limit that to one app, so everything else is dropped before it's looked at. */
class WhatsAppReader : NotificationListenerService() {
    private val app get() = applicationContext as GlassesApp
    override fun onListenerConnected() { runCatching { activeNotifications?.sortedBy { it.postTime }?.forEach { if (WhatsApp.isFrom(this, it)) app.whatsapp.take(it, old = true) } } }
    override fun onListenerDisconnected() { if (!WhatsApp.canRead(this)) app.whatsapp.forget() }
    override fun onNotificationPosted(n: StatusBarNotification) { if (WhatsApp.isFrom(this, n)) app.whatsapp.take(n, old = false) }
    override fun onNotificationRemoved(n: StatusBarNotification) { if (WhatsApp.isFrom(this, n)) app.whatsapp.gone(n) }
}
