package app.hermesglasses

import com.meta.wearable.dat.core.types.RegistrationState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Turns a request into an answer: the phone handles its own jobs, Hermes answers the rest. Used by voice calls and by quiet
 * questions from the watch. Every answer also goes to the watch.
 *
 * [aloud]: whether this is a voice call. [recent]: what was said lately, so Hermes understands "that one". [endThen]: ends the
 * call, if there is one, and then does something.
 */
class Answers(private val app: GlassesApp, private val aloud: Boolean, private val recent: () -> String, private val endThen: (() -> Unit) -> Unit) {
    private val settings = app.settings
    private var chat: HermesChat? = null
    @Volatile private var closed = false
    private var photo: ByteArray? = null
    private var saying = "" // the user's own words, which is what the chat shows
    val jobs = Jobs(app, aloud, { question, photo -> ask(question, photo) }, endThen)

    /** Opened ahead of the first question, so that answer doesn't wait for it. */
    suspend fun open() { if (chat == null) chat = openChat() }

    fun close() { closed = true; chat?.let(app.hermes::leave) }

    /** The reply to "Send it?", or null when nothing was waiting for one. */
    suspend fun confirm(said: String): String? {
        val inApp = app.pending is Pending.InApp
        return jobs.reply(said)?.also { apart = inApp; app.did(said, if (inApp) "Decided in their connected apps, in another chat." else it); app.desk.show(said, it, apart = inApp) }
    }

    /** The last answer came from the user's own apps, so it isn't carried over to anywhere else. */
    @Volatile var apart = false
        private set

    /** [note]: for Hermes only, about how the question was heard. */
    suspend fun reply(question: String, asked: Skill?, note: String = ""): String {
        // "How long left?" is only about the way while there is one.
        var skill = asked.takeIf { it != Skill.NextTurn || Directions.now.value != null }
        // "Make it 14" is only about the stocktake right after something was counted.
        if (skill is Skill.Stocktake && skill.act in listOf(StockAct.Undo, StockAct.Fix) && !app.stock.recent) skill = null
        if (skill == null && settings.mode.value != Mode.Translator) skill = app.lights.heard(question) ?: Skill.Apps.takeIf { app.apps.justUsed && Skills.followsUp(question) }
        // "Take this photo" belongs in the notes only while there are some being made.
        if (app.notes.on && NoteWords.asksPhoto(question)) skill = Skill.Notes(NoteAct.Photo)
        else if (app.notes.on && NoteWords.ends(question)) skill = Skill.Notes(NoteAct.Finish)
        // "What did my boss want?" without any notes is a question for Hermes.
        if (skill is Skill.Notes && skill.act == NoteAct.Asked && app.notes.all.value.isEmpty()) skill = null
        // "What did Priya say?" is about WhatsApp only if she wrote there, or if WhatsApp was named.
        if (skill is Skill.Chats && skill.act == ChatAct.From && !WhatsAppWords.about(question) && app.whatsapp.find(skill.who) == null || skill is Skill.Chats && !WhatsApp.canRead(app) && !WhatsAppWords.about(question))
            skill = Skills.parse(question, settings.mode.value, chats = false)
        // "Reply that I'm coming" right after a message was read. An email that was read later wins, see below.
        if (app.whatsapp.current != null && !app.apps.justUsed && WhatsAppWords.isAnswer(question) && (skill == null || skill == Skill.Apps)) skill = Skill.Message(question.trim())
        // "Tell her yes" right after an email was read is an answer to that email, not a text.
        if (skill is Skill.Message && app.apps.justUsed && Skills.followsUp(question)) skill = Skill.Apps
        // The same for the notes: "what did Sam say about the jacket?" is a question for the rest of Kish if they say nothing about it.
        var found = ""
        (skill as? Skill.More)?.what?.let { x ->
            if (x is Extra.FromNotes) found = notesAbout(question)
            if (x is Extra.FromNotes && found.isEmpty() || x is Extra.Promises && app.notes.all.value.none { it.tasks.isNotEmpty() } || x is Extra.Compare && app.samples.all.value.isEmpty() && x.name.none { it.isDigit() } && "sample" !in question.lowercase() ||
                x is Extra.Report && app.samples.checks.value.isEmpty() && !Regex("quality|sample|qc", RegexOption.IGNORE_CASE).containsMatchIn(question) || x is Extra.Found && app.errands.all.value.isEmpty())
                skill = Skills.parse(question, settings.mode.value, more = false)
        }
        val shot = if (skill == null || skill == Skill.Look || skill == Skill.Apps) shotFor(question) else null
        apart = false
        photo = null
        saying = question
        var facts = ""
        val text = try { if (shot != null) show(shot) else when (skill) {
            Skill.Goodbye -> return "Bye!"
            is Skill.SwitchMode -> { settings.setMode(skill.mode); Status.log("Mode: ${skill.mode.label}"); return "${skill.mode.label} mode." }
            is Skill.Timer -> { Timers.set(app, skill.seconds); "Timer set for ${Skills.spoken(skill.seconds)}." }
            Skill.CancelTimers -> if (Timers.cancelAll(app) > 0) "Timers cancelled." else "There are no timers running."
            Skill.TimeLeft -> Timers.running(app).let { all -> if (all.isEmpty()) "There are no timers running." else all.joinToString(" ") { (at, name) -> "${Skills.spoken(((at - System.currentTimeMillis()) / 1000).toInt().coerceAtLeast(1))} left${if (all.size > 1) " on the $name timer" else ""}." } }
            is Skill.Play -> app.music.play(skill.what, endThen, skill.shuffle) { ask(it, null) }
            is Skill.Video -> video(skill.what)
            is Skill.Music -> app.music.run(skill, endThen) { ask(it, null) }
            is Skill.Navigate -> go(skill.place, skill.how)
            Skill.NextTurn -> Directions.now.value?.spoken() ?: "Google Maps has just stopped guiding you."
            Skill.StopNavigating -> stopGoing()
            is Skill.Tv -> TvActions(app.tv, settings).run(skill)
            null -> {
                val answer = ask(question + note + if (Reminder.looksBack(question)) LOOKS_BACK else "", null, reminders = true)
                if (NEEDS_EYES.matches(answer.trim())) look(question) // "is this vegetarian?"
                else if (NEEDS_APPS.matches(answer.trim())) inApps(question, theNotes(question))
                else directed(app.reminders.take(app.music.take(jobs.spoken(insist(question, answer)), endThen)) { facts = it })
            }
            Skill.Look -> look(question)
            Skill.Apps -> inApps(question, theNotes(question))
            is Skill.Notes -> if (skill.act == NoteAct.Photo) { app.notes.photo().also { endThen { } } } else notes(skill)
            is Skill.Chats -> chats(skill)
            is Skill.Interpret -> interpret(skill, question)
            Skill.Morning -> morning(question)
            is Skill.More -> more(skill.what, question, found)
            Skill.SetupCheck -> Check.spoken(app.check.run(quick = aloud))
            is Skill.Light -> app.lights.run(skill)
            is Skill.Stocktake -> stock(skill, question)
            else -> jobs.run(skill, question)
        } } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) "The glasses' camera took too long. Try again in a moment." else throw e
        } catch (e: CameraException) {
            Status.log("Camera: ${e.message}")
            "I couldn't take a photo. ${e.message}"
        } catch (e: HermesError) {
            Status.log("Hermes: ${e.message}")
            e.message?.takeIf { it.startsWith("Sorry, ") } ?: "Sorry, I couldn't reach Hermes just now."
        }
        // What Spotify has or plays stays between the phone and the user: Spotify doesn't allow it to be passed to an AI.
        if (skill is Skill.Play || skill is Skill.Music || skill == Skill.Song && app.music.spotify.connected) app.did(question, "The phone's music app dealt with it.")
        // The same goes for what is in their email and calendar: this chat can look things up on the web, and what a stranger wrote shouldn't get in here.
        else if (skill is Skill.Chats) { apart = true; app.did(question, "The phone read that from WhatsApp.") } // what others write stays out of the main chat as well
        else if (apart) app.did(question, "Their connected apps answered that, in another chat.")
        else if (shot != null || skill is Skill.More && skill.what !is Extra.Night && skill.what !is Extra.Roast && skill.what !is Extra.Cook) app.did(question, text)
        else if (skill is Skill.Light || skill is Skill.Slides || skill is Skill.Stocktake) app.did(question, text)
        else if (skill is Skill.Timer || skill is Skill.Navigate || skill is Skill.Video || skill in listOf(Skill.CancelTimers, Skill.Song, Skill.StopNavigating)) app.did(question, text)
        app.desk.show(question, listOf(text, facts).filter { it.isNotEmpty() }.joinToString("\n\n"), photo, jobs.takeLink(), apart)
        return text
    }

    /** Google Maps speaks the turns, so it only starts once nobody is talking any more. */
    private fun go(place: String, how: Travel): String {
        val phone = PhoneActions(app)
        phone.cantNavigate()?.let { return it }
        val locked = app.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
        endThen { phone.navigate(place, how)?.let { Status.log(it); CallService.say(it); app.desk.tell(it) } }
        return "Taking you to $place${how.said.ifEmpty { null }?.let { ", $it" }.orEmpty()}." + if (locked) " Unlock your phone once if it doesn't start." else ""
    }

    private fun stopGoing() = when {
        Directions.stop() -> "Okay, the directions are off."
        Directions.canRead(app) -> "Google Maps isn't guiding you right now."
        else -> "I can't stop Google Maps yet. You can allow it in the app, under Devices, Phone."
    }

    /** Hermes starts or stops the directions with a GO: line, whatever language it was asked in. */
    private fun directed(answer: String): String {
        val o = Directions.read(answer)
        val did = if (o.stop) stopGoing() else if (o.place.isNotEmpty()) go(o.place, o.how) else return o.say
        val fine = o.stop && did.startsWith("Okay") || o.place.isNotEmpty() && did.startsWith("Taking")
        return if (fine) o.say.ifEmpty { did } else did
    }

    /** The first video for some words, in YouTube on the phone. */
    private suspend fun video(what: String): String {
        val phone = PhoneActions(app)
        if (!phone.allowed) return PhoneActions.NEEDS
        val page = Jobs.video(what)
        endThen { phone.page(page) }
        return "Here's $what on YouTube."
    }

    /** Hermes may say a reminder is set without telling the phone. Then nothing would ring, so it's asked once more. */
    private suspend fun insist(question: String, answer: String): String {
        val o = Reminder.read(answer)
        if (!Reminder.isAbout(question) || o.set.isNotEmpty() || o.drop.isNotEmpty() || "?" in answer || Reminder.isQuestion(question)) return answer
        val again = ask("$question\n\n[The phone got no REMIND: or FORGET: line from your answer, so nothing was set or deleted. If they want a reminder and gave a time, " +
            "answer again with the line. If not, give the same answer again.]", null, reminders = true)
        return if (again.startsWith("Sorry, ")) answer else again
    }

    /** Gmail, Calendar and the like have a chat of their own. */
    private suspend fun inApps(question: String, rules: String = ""): String { apart = true; return app.apps.ask(question, aloud, recent(), rules) }

    /** Weather and reminders from the main chat, calendar and email from the one for the apps, both at once. */
    private suspend fun morning(question: String): String = coroutineScope {
        val day = async { app.apps.morning() }
        val first = ask("$question\n\n[Their morning brief, spoken. Greet them in a few words, then today's weather where they are, looked up now, and what to wear or bring if that matters. Then today's reminders from the list, if there are any. " +
            "At most four short sentences. Say nothing about calendar or email: the phone adds those by itself.]", null, reminders = true).let { if (NEEDS_APPS.matches(it.trim())) "Good morning!" else app.reminders.take(it) }
        val rest = day.await()
        apart = rest.isNotEmpty()
        listOf(first, rest).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private suspend fun more(x: Extra, question: String, found: String): String = when (x) {
        is Extra.SaveSample -> {
            val jpeg = GlassesCamera.takePhoto(maxSide = 1600)
            val s = app.samples.add(x.name, aside(ExtraWords.DESCRIBE, jpeg), jpeg)
            "Saved as ${s.name}. ${s.about.ifEmpty { "I kept the photo." }}"
        }
        is Extra.Compare -> {
            val s = app.samples.find(x.name)
            val kept = s?.let { app.samples.photo(it.id) }
            if (s == null || kept == null) {
                if (app.samples.all.value.isEmpty()) "There's no sample yet. Look at the approved one and say \"save this as sample one\"."
                else "I don't have a sample called ${ExtraWords.label(x.name)}. I have ${app.samples.all.value.take(5).joinToString(", ") { it.name }}."
            } else {
                val both = app.samples.sideBySide(kept, GlassesCamera.takePhoto(maxSide = 1600))
                val v = ExtraWords.verdict(aside(ExtraWords.compare(s.name, s.about), both))
                app.samples.checked(s, v, both)
                v.says + if (v.byHand.isEmpty()) "" else " Check by hand: ${v.byHand.joinToString(", ") { it.trimEnd('.') }}."
            }
        }
        Extra.Report -> app.samples.leave()
        is Extra.Promises -> ExtraWords.promises(app.notes.all.value, x.days)
        is Extra.FromNotes -> aside(ExtraWords.fromNotes(question, found), null)
        is Extra.ShowPhoto -> shotFor(question)?.let { show(it) } ?: "I can't find that photo in your notes."
        is Extra.Later -> { app.errands.add(x.what); "I'm on it. I'll tell you when it's done." }
        Extra.Found -> app.errands.last().let { if (aloud) it.substringBefore("\n\n") + (if ("\n\n" in it) " The rest is on your phone." else "") else it }
        is Extra.Whisper -> if (WhisperWords.isUnfair(x.topic)) WhisperWords.UNFAIR
            else if (!aloud) CallService.whisper(app, x.topic)
            else { val first = !app.notes.on; if (first) app.notes.start(); val said = CallService.whisper(app, x.topic); endThen { }; said }
        Extra.Hush -> if (!app.whisper.on) "I'm not whispering." else CallService.finishNotes(app)
        Extra.Night -> night(question)
        Extra.Roast -> ask("$question\n\n${ExtraWords.ROAST_ASK}", GlassesCamera.takePhoto())
        Extra.Cook -> ask("$question\n\n${ExtraWords.COOK_ASK}", GlassesCamera.takePhoto(maxSide = 1600))
    }

    /** In a chat of its own: what is in the notes or on a sample has no place in the one long chat. */
    private suspend fun aside(question: String, photo: ByteArray?): String {
        if (photo != null) this.photo = photo
        return try {
            val c = app.hermes.openChat(settings.model.value)
            try { c.ask("$question\n\n[${settings.language.value.hermes}]", "", photo).trim() } finally { c.close() }
        } catch (e: TimeoutCancellationException) { throw HermesError("Sorry, that took too long. Please try again.") }
    }

    /** What the day was, from here and from the calendar. After that, the call ends. */
    private suspend fun night(question: String): String = coroutineScope {
        val tomorrow = async { app.apps.evening() }
        val day = ask("$question\n\n${ExtraWords.night(app.notes.all.value, app.stock.all.value.count { it.at > System.currentTimeMillis() - 16 * 3_600_000L }, app.reminders.briefing(), app.errands.all.value.filter { it.at > System.currentTimeMillis() - 16 * 3_600_000L })}", null, reminders = true)
            .let { if (NEEDS_APPS.matches(it.trim()) || it.startsWith("Sorry, ")) "Good night!" else app.reminders.take(it) }
        val rest = tomorrow.await()
        apart = rest.isNotEmpty()
        endThen { }
        listOf(rest, day).filter { it.isNotEmpty() }.joinToString(" ") // the good night comes last
    }

    private suspend fun notesAbout(question: String): String = app.notes.all.value.filter { it.state == Note.State.Done }.take(60).map { it to app.notes.text(it) }.let { ExtraWords.relevant(question, it) }

    /** "Show me the whiteboard from yesterday", if there is one in the notes. */
    private fun shotFor(question: String): Pair<Note, Shot>? = app.notes.all.value.takeIf { l -> l.any { it.shots.isNotEmpty() } }?.let { all -> ExtraWords.photo(question)?.let { ExtraWords.shot(it, all) } }

    private suspend fun show(s: Pair<Note, Shot>): String {
        val (n, shot) = s
        val jpeg = app.notes.picture(n, shot.n) ?: return "That photo is gone."
        photo = jpeg
        app.showPhoto(n.title.ifEmpty { "From your notes" }, jpeg)
        return "Here it is, from ${n.title.ifEmpty { "your notes" }}, ${n.whenItWas()}. It's on your phone.${if (shot.says.isEmpty()) "" else " ${shot.says}"}"
    }

    /** "Put the notes in a Google Doc": the apps have a chat of their own, which can't see them otherwise. */
    private suspend fun theNotes(question: String): String = app.notes.newest?.takeIf { NOTES.containsMatchIn(question) }?.let { NoteWords.forApps(it, app.notes.text(it)) }.orEmpty()

    /** The call that's going on ends, and one that only translates takes its place. */
    private fun interpret(s: Skill.Interpret, question: String): String {
        if (s.how == null) return if (app.interpreting.value == null) "Live translation isn't on." else { CallService.interpret(app, null); "Live translation is off." }
        val i = InterpretWords.start(question, InterpretWords.mine(settings.language.value)) ?: s.how
        if (!aloud) return CallService.interpret(app, i) ?: "Translating between ${i.theirs.ifEmpty { "whatever they speak" }} and ${i.mine}. Say \"stop translating\" when you're done."
        endThen { CallService.interpret(app, i)?.let(CallService::say) }
        return "Translating between ${i.theirs.ifEmpty { "whatever they speak" }} and ${i.mine}. Say stop translating when you're done."
    }

    private fun chats(s: Skill.Chats): String {
        if (!WhatsApp.canRead(app)) return "I can't get into WhatsApp yet. In the app, go to Devices and tap Allow WhatsApp."
        return when (s.act) {
            ChatAct.Read -> app.whatsapp.read()
            ChatAct.From -> app.whatsapp.from(s.who) ?: "Nothing from ${s.who.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }} on WhatsApp lately."
            ChatAct.Aloud -> { if (settings.aloud.value == Aloud.Off) settings.setAloud(Aloud.People); "Okay, I'll read new WhatsApp messages to you as they come, while you wear your glasses." }
            ChatAct.Quiet -> { settings.setAloud(Aloud.Off); "Okay, I'll only read them when you ask." }
        }
    }

    /** Kish hangs up once it has said so: nobody should be talking to an assistant while someone else speaks. */
    private fun notes(s: Skill.Notes): String = when (s.act) {
        NoteAct.Start -> {
            if (app.notes.on) "I'm already making notes."
            else if (aloud) { app.notes.start(s.phone); endThen { }; if (app.notes.all.value.isEmpty()) "Making notes. Say \"Hey Kish, finish the notes\" when you're done." else "Making notes." }
            else CallService.makeNotes(app, s.phone) ?: "Making notes."
        }
        NoteAct.Finish -> CallService.finishNotes(app)
        NoteAct.Still -> app.notes.now.value?.let { "Yes, since ${it.whenItWas().substringAfter(", ")}." } ?: "I'm not making notes right now.${if (app.notes.all.value.isEmpty()) "" else " ${app.notes.last()}"}"
        NoteAct.Read, NoteAct.Asked, NoteAct.Photo -> app.notes.last()
    }

    private suspend fun stock(s: Skill.Stocktake, question: String): String = when (s.act) {
        StockAct.Count, StockAct.Log -> app.stock.take(ask(question + StockWords.ASK, GlassesCamera.takePhoto(maxSide = 1600)))
        StockAct.Undo -> app.stock.undo()
        StockAct.Fix -> app.stock.fix(s.count)
        StockAct.Total -> app.stock.total()
        StockAct.Share -> app.stock.leave()
        StockAct.Clear -> { val n = app.stock.all.value.size; app.stock.clear(); if (n == 0) "Ready for a new stocktake. Look at something and say \"count these\"." else "Cleared $n lines. Ready for a new stocktake." }
        StockAct.Sheet -> if (app.stock.all.value.isEmpty()) "The stocktake is empty." else inApps(question, StockWords.forSheet(app.stock.all.value))
    }

    /** What was seen is noted on the phone, so it can be asked about later. */
    private suspend fun look(question: String): String {
        val answer = ask(question, GlassesCamera.takePhoto())
        if (settings.mode.value !in listOf(Mode.Games, Mode.Translator)) app.sightings.add("Looked (\"${question.take(120)}\"): $answer")
        return answer
    }

    private suspend fun ask(question: String, photo: ByteArray?): String = ask(question, photo, reminders = false)

    private suspend fun ask(question: String, photo: ByteArray?, reminders: Boolean): String {
        if (photo != null) this.photo = photo
        val doings = app.takeDoings().let { if (it.isEmpty()) "" else "\n\n[On the phone since your last answer: $it]" }
        val more = if (reminders && settings.mode.value != Mode.Translator) listOf(app.reminders.briefing(), app.music.briefing(), Directions.briefing(app), app.apps.briefing(),
            if (GlassesCamera.registration.value == RegistrationState.REGISTERED) "You have no picture with this one. If you can't answer without seeing what is in front of them, reply with only the word PHOTO and you'll get one." else "") else emptyList()
        val text = Briefing.question(settings, question, photo != null, more.filter { it.isNotEmpty() }.joinToString(" ")) + doings
        val shown = saying.ifBlank { question.substringBefore("\n\n[") } + doings
        repeat(2) { attempt ->
            try {
                val open = chat?.takeIf { !it.closed } ?: openChat().also { chat = it }
                return open.ask(text, recent(), photo, shown)
            } catch (e: TimeoutCancellationException) {
                return "Sorry, that took too long. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Status.log("Hermes: ${e.message ?: e.javaClass.simpleName}")
                // A dropped line gets one more go on a new one. Anything else would only fail again.
                if (attempt == 1 || chat?.closed != true) return "Sorry, I couldn't reach Hermes just now."
            }
        }
        return "Sorry, I couldn't reach Hermes just now."
    }

    private companion object {
        val NOTES = Regex("\\b(?:put|send|save|e-?mail|share|add|copy|write|export|upload|forward)\\b.*\\b(?:the|my|these|those|last) notes?\\b|(?:ನೋಟ್|\\bnotes).*(?:ಹಾಕ|ಕಳಿಸ|ಸೇವ್|\\b(?:haak|kalis|save|daal|bhej))|नोट.*(?:डाल|भेज|सेव)", RegexOption.IGNORE_CASE)
        val NEEDS_EYES = Regex("\\W*PHOTO\\W*")
        val NEEDS_APPS = Regex("\\W*APPS\\W*")
        const val LOOKS_BACK = "\n\n[This is about a reminder from before, not a new one. Say what is set or already went off, from the list above and from this chat, with its time. Only ask what and when if there really is none.]"
    }

    /** A chat is never left open if the call ended while it was being opened. */
    private suspend fun openChat(): HermesChat {
        val c = app.hermes.openMainChat(settings.model.value)
        if (closed) { c.close(); throw CancellationException("The call has ended") }
        return c
    }
}
