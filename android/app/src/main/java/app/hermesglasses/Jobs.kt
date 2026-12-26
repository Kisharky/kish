package app.hermesglasses

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** An ordinary text, an answer in a WhatsApp chat, or a new WhatsApp message that the user sends off in WhatsApp itself. */
enum class By { Sms, Chat, WhatsApp }

/** What Kish is waiting for a yes to. */
sealed class Pending(val aloud: Boolean) {
    val at = System.currentTimeMillis()
    val id = java.util.UUID.randomUUID().toString()
    /** A button on the watch shows exactly what it does, so it stays valid longer than a spoken yes. */
    open val isOpen get() = System.currentTimeMillis() - at < 10 * 60_000

    /** [by]: how it goes out. For a WhatsApp chat, [to] has the chat's key instead of a number. */
    class Text(val to: Person, val words: String, aloud: Boolean, val by: By = By.Sms) : Pending(aloud)
    class Call(val to: Person, aloud: Boolean) : Pending(aloud)
    class Choose(val people: List<Person>, val then: suspend (Person) -> String, aloud: Boolean) : Pending(aloud)
    /** Something in one of the user's apps. Hermes waits five minutes for the answer, and forgets it after that. */
    class InApp(val what: Approval, val words: Ask, aloud: Boolean) : Pending(aloud) {
        @Volatile var settled = false
        override val isOpen get() = !settled && System.currentTimeMillis() - at < 280_000
    }
}

/**
 * The errands: calls, texts, bookings, songs, watching, remembering and screens. Anything that reaches another person is read
 * back first and only happens after a clear yes.
 *
 * [ask] puts a question to Hermes, with a photo if there is one. [endThen] hangs up and then does something. What waits for a yes
 * is kept in one place for the whole app, so the watch can answer it after the call has ended.
 */
class Jobs(private val app: GlassesApp, private val aloud: Boolean, private val ask: suspend (String, ByteArray?) -> String, private val endThen: (() -> Unit) -> Unit) {
    private val phone = Phonebook(app)

    private var pending by app::pending
    private var link: String? = null

    /** A spoken yes only counts for something that was read out, and not for long: "yes" is easily said about something else. */
    val waitingForYes get() = pending?.let { it.aloud && System.currentTimeMillis() - it.at < 90_000 } == true

    /** The page left to finish on the phone by the last answer. */
    fun takeLink(): String? = link.also { link = null }

    /** A button on the watch: [yes] or no, or which one of several people. */
    suspend fun decide(p: Pending, yes: Boolean, pick: Int = -1): String {
        if (p is Pending.InApp) { if (p.settled) return "That's already done."; p.settled = true }
        pending = null // first, so that a second tap can't send it again
        return when {
            p is Pending.InApp -> app.apps.decide(p, yes)
            !yes -> "Okay, I won't."
            p is Pending.Choose -> p.people.getOrNull(pick)?.let { p.then(it) } ?: "Okay, I won't."
            else -> carryOut(p)
        }
    }

    /** Rewrites a text that is waiting, and asks again. */
    suspend fun change(p: Pending.Text, said: String): String =
        readBack(p.to, by = p.by, words = draft("Rewrite this text message to ${p.to.name}: \"${p.words}\". The change they want: \"$said\"").second)

    suspend fun change(p: Pending.InApp, said: String): String { p.settled = true; pending = null; return app.apps.change(p, said) }

    private fun carryOut(p: Pending): String = when (p) {
        is Pending.Text -> when (p.by) {
            By.Sms -> { phone.text(p.to.number, p.words); Diag.log("text sent"); "Sent to ${p.to.name}." }
            By.Chat -> if (app.whatsapp.send(p.to.number, p.words)) "Sent to ${p.to.name} on WhatsApp." else "WhatsApp didn't take that. Open the chat on your phone and send it there."
            By.WhatsApp -> { endThen { if (!app.whatsapp.open(p.to.number, p.words)) CallService.say("WhatsApp didn't open.") }; "It's in WhatsApp${if (app.whatsapp.locked) ". Unlock your phone" else ""}, tap the arrow there to send it." }
        }
        is Pending.Call -> { endThen { phone.call(p.to.number) }; "Calling ${p.to.name}." }
        is Pending.Choose, is Pending.InApp -> error("needs more than a yes")
    }

    /** Deals with the reply to "Send it?". Null when the user has moved on to something else. */
    suspend fun reply(said: String): String? {
        val p = pending?.takeIf { waitingForYes } ?: return null
        if (said.isBlank()) return null // silence is neither a yes nor a change of subject
        val answer = Skills.yesNo(said) ?: if (p is Pending.InApp && Regex("(?:yes |ok |okay )?${p.words.verb.lowercase()} (?:it|that)").matches(said.lowercase().trim().trimEnd('.', '!'))) true else null
        if (answer == false) { pending = null; return "Okay, I won't." }
        return when (p) {
            is Pending.Text -> when {
                answer == true -> decide(p, yes = true)
                Skills.isEdit(said) -> change(p, said)
                else -> { pending = null; null }
            }
            is Pending.InApp -> when {
                answer == true -> decide(p, yes = true)
                Skills.isEdit(said) -> change(p, said)
                else -> { pending = null; null }
            }
            is Pending.Call -> if (answer == true) decide(p, yes = true) else { pending = null; null }
            is Pending.Choose -> {
                pending = null
                Phonebook.match(said, p.people).singleOrNull()?.let { p.then(it) }
            }
        }
    }

    suspend fun run(skill: Skill, question: String): String = when (skill) {
        is Skill.Message -> message(skill.words)
        is Skill.Call -> call(skill.who)
        is Skill.Book -> spoken(ask("$question\n\n[Booking rules: you can't book, pay or phone yourself. For a trip, event or anything booked online, find the " +
            "best real option and end with a line LINK: and the https page where the user can finish. For something booked by phone, such as a check-up, " +
            "end with a line CALL: the phone number | the name of the place. If you don't know which place or city, ask one short question instead. Never " +
            "invent a number, time or price. Keep the spoken part to two sentences.]", null), "Finish your booking")
        Skill.Song -> (if (app.music.spotify.connected) runCatching { app.music.now() }.getOrNull() else null)?.let { "That's ${it.spoken}." }
            ?: if (aloud) app.songs.name() else "Ask me that by voice, so I can listen."
        is Skill.Watch -> if (!CallService.isRunning) "Open Kish on your phone once, then ask me again." else {
            endThen { app.watcher.lookFor(skill.what) }
            "Okay, I'll look every few seconds for up to 20 minutes and tell you. Say stop watching any time."
        }
        Skill.StopWatching -> if (app.watcher.active) { app.watcher.stop(); "I've stopped watching." } else "I'm not watching anything."
        Skill.RememberThis -> {
            val seen = ask("$question\n\n${Watcher.DESCRIBE}", GlassesCamera.takePhoto())
            app.sightings.add("$seen (They said: \"${question.take(200)}\")")
            "Got it. I'll remember that."
        }
        Skill.Recall -> recall(question)
        is Skill.Screen -> screen(skill)
        is Skill.Slides -> slides(app, skill.act)
        else -> error("not an errand: $skill")
    }

    // ---------- texts and calls ----------

    private suspend fun message(words: String): String {
        val chats = app.whatsapp
        val named = WhatsAppWords.about(words)
        // "Tell her yes" is for whoever was just read out.
        val just = chats.current?.takeIf { WhatsAppWords.isAnswer(words) }
        if (just != null) {
            val text = WhatsAppWords.exact(words) ?: draft("The user answers a WhatsApp message from ${just.name}. Their words: \"$words\"").second
            return if (text.isEmpty()) "What should I tell ${just.name}?" else readBack(Person(just.name, just.key), text, By.Chat)
        }
        if (named && !WhatsApp.canRead(app)) return "I can't get into WhatsApp yet. In the app, go to Devices and tap Allow WhatsApp."
        val sms = Regex("\\b(?:text|sms)\\b").containsMatchIn(words.lowercase()) && !named
        if (!sms && WhatsApp.canRead(app)) {
            val (to, text) = draft("The user wants to send a message. Their words: \"$words\"")
            if (to.isEmpty() || text.isEmpty()) return "Who is it for, and what should I say?"
            chats.find(to)?.let { return readBack(Person(it.name, it.key), text, By.Chat) }
            if (named) return if (!phone.canText) "${to.replaceFirstChar { it.uppercase() }} hasn't written on WhatsApp lately. To start a chat I need your contacts: go to Devices and allow calls and texts." else pick(to) { readBack(it, text, By.WhatsApp) }
            if (phone.canText) return pick(to) { readBack(it, text) }
        }
        if (!phone.canText) return "I can't send texts yet. In the app, go to Devices and allow calls and texts."
        val (to, text) = draft("The user wants to send a text message. Their words: \"$words\"")
        if (to.isEmpty() || text.isEmpty()) return "Who should I text, and what should I say?"
        return pick(to) { readBack(it, text) }
    }

    private fun readBack(to: Person, words: String, by: By = By.Sms): String {
        if (words.isBlank()) return "Sorry, I couldn't word that. Say it again?"
        pending = Pending.Text(to, words, aloud, by)
        return if (by == By.Sms) "To ${to.name}: \"$words\" Shall I send it?" else "WhatsApp to ${to.name}: \"$words\" Shall I send it?"
    }

    private suspend fun draft(request: String): Pair<String, String> {
        val answer = ask("$request\n\n[Write it as the user, first person, natural and short, in the language they'd use with that person, following any " +
            "tone they asked for. Add no facts. Reply with only this JSON: {\"to\": \"the person as the user named them, in English letters\", \"text\": \"the message\"}]", null)
        val o = runCatching { JSONObject(answer.substring(answer.indexOf('{'), answer.lastIndexOf('}') + 1)) }.getOrNull() ?: return "" to ""
        return o.optString("to").trim() to o.optString("text").trim()
    }

    private suspend fun call(who: String): String {
        if (Phonebook.isEmergency(who)) return "I can't make emergency calls. Dial 112 or your local emergency number on your phone right now, or ask someone near you to."
        if ("whatsapp" in who) return "I can't make WhatsApp calls, only ordinary ones. Say call, and their name, if that's fine."
        if (!phone.canCall) return "I can't make calls yet. In the app, go to Devices and allow calls and texts."
        return pick(who) { confirmCall(it) }
    }

    private fun confirmCall(to: Person): String {
        pending = Pending.Call(to, aloud)
        return "Shall I call ${to.name}?"
    }

    private suspend fun pick(name: String, then: suspend (Person) -> String): String {
        val found = withContext(Dispatchers.IO) { phone.find(name) }
        return when {
            found.isEmpty() -> "I couldn't find $name in your contacts."
            found.size == 1 -> then(found[0])
            else -> {
                val few = found.take(4)
                pending = Pending.Choose(few, then, aloud)
                "Which one: ${few.joinToString(", ") { it.name }}?"
            }
        }
    }

    /** Hermes may end an answer with LINK: or CALL:. Those lines are for the phone, not for speaking. */
    fun spoken(answer: String, title: String = "Open on your phone"): String {
        val (speech, link, call) = split(answer)
        if (link != null) { phone.leaveLink(title, link); this.link = link }
        var said = speech
        if (link != null) said += " It's on your phone to finish."
        if (call != null) {
            said += when {
                Phonebook.isEmergency(call.number) -> ""
                phone.canCall -> { pending = Pending.Call(call, aloud); " Shall I call them?" }
                else -> " The number is ${call.number}."
            }
        }
        return said.trim()
    }

    // ---------- what was seen ----------

    private suspend fun recall(question: String): String {
        val seen = app.sightings.all.value
        val time = DateTimeFormatter.ofPattern("EEE d MMM h:mm a", Locale.ENGLISH).withZone(ZoneId.systemDefault())
        val notes = seen.takeLast(120).joinToString("\n") { "- ${time.format(Instant.ofEpochMilli(it.at))}: ${it.what}" }
        return ask("$question\n\n[What the user's glasses saw, oldest first:\n${notes.ifEmpty { "(nothing yet)" }}\nIf the question is about something they saw or put somewhere, answer from these notes, newest first, " +
            "and say when it was seen. If it isn't there, say so and tell them they can say \"remember this\" next time. Otherwise answer normally.]", null)
    }

    // ---------- screens ----------

    private suspend fun screen(s: Skill.Screen): String {
        val pc = app.settings.laptop()
        var where = s.where
        if (where == Where.Facing) {
            val answer = ask("[Which screen is straight in front of the user in this photo? Answer with one word: TV, LAPTOP, MONITOR (a separate computer " +
                "screen) or NONE.]", GlassesCamera.takePhoto(maxSide = 640)).uppercase()
            where = when {
                "TV" in answer && app.tv.pairedHost != null -> return TvActions(app.tv, app.settings).run(Skill.Tv(TvAction.Play, s.what))
                "MONITOR" in answer -> Where.Monitor
                "LAPTOP" in answer || pc != null -> Where.Laptop
                else -> return "I couldn't tell which screen you're facing."
            }
        }
        if (pc == null) return "Your PC isn't connected yet. You can pair it in Devices."
        return try {
            when (s.act) {
                ScreenAct.Pause, ScreenAct.Louder, ScreenAct.Quieter, ScreenAct.Mute -> { pc.send(JSONObject().put("do", "key").put("key", s.act.name)); "Done." }
                ScreenAct.Play -> { pc.send(open(video(s.what), where)); "Playing ${s.what} on your ${where.label}." }
                ScreenAct.Show -> {
                    if (where == Where.Both) {
                        pc.send(open(page(s.what), Where.Laptop))
                        pc.send(open(video(s.what), Where.Monitor))
                    } else pc.send(open(page(s.what), where))
                    "It's on your ${where.label}."
                }
            }
        } catch (e: LaptopError) {
            e.message!!
        }
    }

    private fun open(url: String, where: Where) = JSONObject().put("do", "open").put("url", url).put("screen", if (where == Where.Monitor) "other" else "own")

    /** The best page for what was asked; a plain web search if Hermes doesn't have one. */
    private suspend fun page(what: String): String {
        site(what)?.let { return it }
        val link = split(ask("Find the single best web page to show the user for: \"$what\". [Reply with only one line, LINK: and its https address.]", null)).second
        return link ?: "https://www.google.com/search".toHttpUrl().newBuilder().addQueryParameter("q", what).build().toString()
    }

    companion object {
        /** What a presentation remote does, through Kish for PC. */
        suspend fun slides(app: GlassesApp, act: SlideAct): String {
            val pc = app.settings.laptop() ?: return "Your laptop isn't connected yet. You can pair it in Devices."
            return try {
                pc.send(JSONObject().put("do", "slide").put("to", act.name))
                when (act) { SlideAct.Next -> "Next slide."; SlideAct.Back -> "Back one slide."; SlideAct.Start -> "The slides are on."; SlideAct.End -> "The slides are off." }
            } catch (e: LaptopError) { if ("does not know" in e.message!!) "For slides, download the new Kish for PC once and start that one." else e.message!! }
        }

        private val http = OkHttpClient()
        private const val MARKS = Reminder.MARKS
        private val LINK = Regex("(?m)^$MARKS*LINK:$MARKS*(https://[^\\s)\\]>*]+).*$")
        private val CALL = Regex("(?m)^$MARKS*CALL:\\s*(\\+?[\\d() -]{5,20}\\d)\\s*(?:\\|\\s*(.+?))?\\W*$")

        fun split(answer: String): Triple<String, String?, Person?> {
            val link = LINK.find(answer)?.groupValues?.get(1)
            val call = CALL.find(answer)?.let { Person(it.groupValues[2].ifBlank { "them" }, it.groupValues[1].trim()) }
            return Triple(answer.replace(LINK, "").replace(CALL, "").trim(), link, call)
        }

        /** "gmail", "youtube.com": sites that need no looking up. */
        fun site(what: String): String? {
            val t = what.lowercase().trim().removePrefix("the ").removeSuffix(" website")
            return mapOf("youtube" to "https://www.youtube.com", "gmail" to "https://mail.google.com", "my email" to "https://mail.google.com",
                "google maps" to "https://maps.google.com", "maps" to "https://maps.google.com", "google" to "https://www.google.com",
                "netflix" to "https://www.netflix.com", "spotify" to "https://open.spotify.com", "calendar" to "https://calendar.google.com",
                "my calendar" to "https://calendar.google.com", "whatsapp" to "https://web.whatsapp.com", "linkedin" to "https://www.linkedin.com")[t]
                ?: t.replace(" dot ", ".").takeIf { Regex("[a-z0-9-]+(\\.[a-z0-9-]+)*\\.[a-z]{2,10}").matches(it) }?.let { "https://$it" }
        }

        /** The first ordinary YouTube video for some words, so it starts playing; the results page if that can't be read. */
        suspend fun video(what: String): String = withContext(Dispatchers.IO) {
            val results = "https://www.youtube.com/results".toHttpUrl().newBuilder().addQueryParameter("search_query", what).build()
            try {
                val page = http.newCall(Request.Builder().url(results).header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                    .header("Accept-Language", "en").build()).execute().use { it.body?.string().orEmpty() }
                firstVideo(page)?.let { "https://www.youtube.com/watch?v=$it" } ?: results.toString()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                results.toString()
            }
        }

        fun firstVideo(page: String): String? = Regex("\"videoRenderer\":\\{\"videoId\":\"([\\w-]{11})\"").find(page)?.groupValues?.get(1)
    }
}
