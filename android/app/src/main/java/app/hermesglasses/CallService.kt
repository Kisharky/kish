package app.hermesglasses

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaRecorder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Waits for the wake phrase, holds the call, then goes back to waiting, all with the screen off. Android only lets the
 * microphone start while the app is open, so this stays running between calls instead of starting again for each one.
 */
class CallService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as GlassesApp
    private var call: LiveCall? = null
    private var ear: WakeWord? = null
    private var waiting: Job? = null
    private var route: AudioRoute? = null
    private var voice: PhoneVoice? = null
    private var awake: PowerManager.WakeLock? = null
    private var handsFree = false
    /** Notes need the microphone too, also when hands-free is off, the phone is warm or music plays. */
    private val wanted get() = app.settings.wake.value || app.notes.on

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = this
        voice = PhoneVoice(this)
        getSystemService(AudioManager::class.java).addOnModeChangedListener(mainExecutor, modeListener)
        app.watcher.onDone = { scope.launch { if (Status.phase.value == Phase.Watching) rest() else keepAwake(Status.phase.value) } }
        awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hermesglasses:listening").apply { setReferenceCounted(false) }
        // Glasses put away or put on, heat and battery decide whether listening is worth its power.
        combine(app.glasses.name.map { it != null }, app.energy.rest, app.settings.ear) { _, _, _ -> restReason() }.distinctUntilChanged().drop(1).onEach {
            // Bluetooth drops out for a moment now and then. Glasses that are put on count at once, and Hermes hears that it's needed.
            if (restReason() == null) { delay(300); if (app.settings.wake.value) app.refresh(onlyIfOld = true) } else delay(2_000)
            if (call == null && !onPhone && wanted && (restReason() != app.resting.value || app.notes.on && (route == null) == (app.glasses.name.value != null))) listen()
        }.launchIn(scope)
        // Waiting on the glasses' microphone makes music sound like a phone call, so while something plays, the phone's microphone waits instead.
        val audio = getSystemService(AudioManager::class.java)
        audio.registerAudioPlaybackCallback(players, Handler(Looper.getMainLooper()))
        players.onPlaybackConfigChanged(audio.activePlaybackConfigurations)
        scope.launch {
            music.drop(1).collectLatest { on ->
                delay(if (on) 1_500 else 8_000) // between two songs there is often a moment of silence
                if (call == null && !onPhone && app.settings.wake.value && !app.notes.on && app.settings.ear.value == Ear.Glasses && app.resting.value == null && (route == null) != on) listen()
            }
        }
        // Notes that are still being written down keep Kish open. When they're done, it goes back to what it was doing.
        combine(app.notes.working, app.errands.working) { a, b -> a || b }.distinctUntilChanged().drop(1).onEach { keepAwake(Status.phase.value); if (!it && call == null && Status.phase.value == Phase.Ready) rest() }.launchIn(scope)
        app.notes.now.drop(1).onEach { getSystemService(NotificationManager::class.java).notify(ID, notification(Status.phase.value)) }.launchIn(scope)
        Status.phase.onEach { keepAwake(it); if (it != Phase.Off) getSystemService(NotificationManager::class.java).notify(ID, notification(it)) }.launchIn(scope)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            TALK, LISTEN -> {
                try {
                    startForeground(ID, notification(Status.phase.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                } catch (e: Exception) { // Android refuses the microphone unless the app is on screen
                    Diag.log("microphone: $e")
                    Status.problem.value = "Kish couldn't use the microphone. Open the app and try again."
                    app.notes.finish()
                    off()
                    return START_NOT_STICKY
                }
                Mic.gaveUp.value = false // asked for by hand, so everything is tried again
                if (intent.action == TALK) talk(byVoice = false) else if (call == null) listen()
            }
            WATCH -> try {
                startForeground(ID, notification(Status.phase.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                app.watcher.journal()
                if (call == null && ear == null) rest()
            } catch (e: Exception) { off() }
            // Also when hands-free or the watch's button was switched off: whatever is still wanted decides what happens next.
            READY -> try {
                startForeground(ID, notification(Status.phase.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                if (call == null) { val before = waiting; waiting = scope.launch { before?.cancel(); before?.join(); stopEar(); rest() } }
            } catch (e: Exception) { off() }
            OFF -> { app.settings.setWake(false); app.notes.finish(); if (busy && call == null) settled() else off() } // off means off: opening the app shouldn't switch it on again
            NOTES -> { app.notes.finish(); settled() }
            HANG_UP -> if (call != null) call?.hangUp() else off()
            else -> off()
        }
        return START_NOT_STICKY
    }

    /** Waits for the wake phrase. */
    private fun listen(afterMs: Long = 0) {
        val before = waiting
        waiting = scope.launch {
            before?.cancel()
            before?.join()
            stopEar()
            Status.phase(Phase.Preparing)
            delay(afterMs)
            if (onPhone) return@launch // picks up again when the phone call ends
            val reason = if (app.notes.on) null else restReason()
            app.resting.value = reason
            if (reason != null) {
                Diag.log("resting: $reason")
                Status.phase(Phase.Resting)
                return@launch
            }
            // The glasses can't take a photo while they listen, so the phone's own microphone keeps the notes going meanwhile.
            var onGlasses = if (app.notes.on) !app.notes.byPhone && !app.notes.looking && app.glasses.name.value != null else app.settings.ear.value == Ear.Glasses && !music.value
            if (onGlasses) {
                val r = AudioRoute(this@CallService, Status::log)
                route = r
                r.start()
                onGlasses = r.ready()
                // Better the phone's microphone than none. The glasses get another chance later, or when they connect again.
                if (!onGlasses) { r.stop(); route = null; tryAgain() }
            }
            if (!onGlasses) Mic.of.value = Mic.Of.Phone
            val phrase = app.settings.phrase.value
            ear = WakeWord(applicationContext, phrase, onGlasses,
                if (onGlasses) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION,
                onReady = { Status.phase(Phase.Waiting); if (app.notes.on) scope.launch { noting(onGlasses) } },
                onWake = { scope.launch { if (call == null) talk(byVoice = true) } },
                onError = { why ->
                    Diag.log("wake word: $why")
                    if (onGlasses && app.notes.on) app.notes.byPhone = true // better the phone's microphone than notes with nothing in them
                    scope.launch { if (call == null && wanted) listen(afterMs = if (app.notes.on) 500 else 5_000) }
                }, onSound = { pcm, n -> app.notes.hear(pcm, n); app.whisper.hear(pcm, n) }, onPhoto = if (app.notes.on) ({ scope.launch { addPhoto() } }) else null, voice = app.ownVoice.now.value).also { it.start() }
        }
    }

    /** Says so when the notes have a microphone, and sees to it that something comes from it. */
    private var noted = ""
    private suspend fun noting(onGlasses: Boolean) {
        val n = app.notes.now.value ?: return
        Diag.log("notes: listening ${if (onGlasses) "through the glasses" else "through the phone"}")
        if (noted != n.id) { noted = n.id; Chime.noting() }
        if (!onGlasses) return
        val since = System.currentTimeMillis() // what the call heard before doesn't count
        delay(15_000)
        if (app.notes.now.value?.id != n.id || call != null || app.notes.loudAt.value >= since || Mic.of.value != Mic.Of.Glasses) return
        Diag.log("notes: nothing from the glasses yet, so the phone listens")
        app.notes.byPhone = true
        listen()
    }

    /** "Take this photo" while notes are made. */
    private fun addPhoto() {
        if (!app.notes.on || app.notes.looking) return
        scope.launch {
            app.notes.mark()
            if (call == null) { listen(); withTimeoutOrNull(4_000) { while (Mic.of.value != Mic.Of.Phone || Status.phase.value != Phase.Waiting) delay(50) } }
            val said = app.notes.photo()
            if (call == null && wanted) listen()
            app.desk.tell(said)
            if (app.glasses.name.value != null) { delay(1_200); if (call == null) { if (said == Notes.ADDED) Chime.heard() else say(said) } }
        }
    }

    private var again: Job? = null
    private fun tryAgain() {
        again?.cancel()
        again = scope.launch { delay(10 * 60_000); if (call == null && !onPhone && app.settings.wake.value && !app.notes.on && Mic.gaveUp.value) { Mic.gaveUp.value = false; listen() } }
    }

    private fun restReason(): Rest? = app.energy.rest.value
        ?: Rest.NoGlasses.takeIf { app.settings.ear.value == Ear.Glasses && app.glasses.name.value == null }

    /** The processor may only be kept awake while there is something to hear, say or look for. */
    private fun keepAwake(phase: Phase) {
        val needed = phase !in listOf(Phase.Off, Phase.Ready, Phase.Resting) || app.watcher.active || busy
        awake?.let { if (needed && !it.isHeld) it.acquire() else if (!needed && it.isHeld) it.release() }
    }

    /** [handOver]: a call takes the microphone over right away. */
    private suspend fun stopEar(handOver: Boolean = false) {
        val old = ear
        ear = null
        withContext(Dispatchers.IO) { old?.stop() }
        Mic.off()
        route?.stop(handOver)
        route = null
    }

    /** [hold]: listen on a button instead of having a conversation; true to stop when it goes quiet. */
    private fun talk(byVoice: Boolean, hold: Boolean? = null) {
        if (call != null) return
        Status.problem.value = null
        handsFree = byVoice
        played = music.value
        val c = LiveCall(this, app.hermes, app.settings, button = hold != null, interpreting = app.interpreting.value.takeIf { hold == null }, onEnded = { end -> scope.launch { ended(end) } })
        c.music = played
        call = c
        if (hold != null) c.hold(auto = hold) else if (byVoice && app.interpreting.value == null) Chime.woke() // at once, before the line is there: what is said from now on is kept
        val before = waiting
        waiting = scope.launch {
            before?.cancel()
            before?.join()
            stopEar(handOver = true) // the call needs the microphone
            c.start()
            if (byVoice) launch { sayIfSlow(c) }
        }
    }

    /** Hermes Cloud can take a minute to wake up. Say so once, rather than leave the user in silence. */
    private suspend fun sayIfSlow(c: LiveCall) {
        delay(9_000)
        if (call === c && Status.phase.value == Phase.Connecting) { c.ignore(6_000); voice?.say("Hermes is waking up. This can take a minute.") }
    }

    /** Asked for while another call was ending. */
    private var nextTranslation: Interpreting? = null
    private fun ended(end: LiveCall.End) {
        call = null
        if (!end.again) app.interpreting.value = null
        nextTranslation?.let { nextTranslation = null; app.interpreting.value = it; talk(byVoice = true); return }
        Status.problem.value = end.problem
        if (end.problem != null && handsFree) voice?.say("Sorry. ${end.problem}")
        when {
            end.again -> talk(handsFree)
            end.then != null -> { end.then.invoke(); if (call == null) rest(afterMs = if (app.notes.on) 200 else 6_000) } // live translation is a call of its own
            app.notes.on -> rest(afterMs = 200)
            // Music that stopped for the call starts again first, so that it's clear which microphone should wait.
            else -> rest(afterMs = if (end.problem != null) 4_000 else if (played) 3_000 else 500)
        }
    }

    private val busy get() = app.notes.working.value || app.errands.working.value

    /** Between calls: listen, just keep watching, stay ready for the watch, or close. */
    private fun rest(afterMs: Long = 0) = when {
        wanted -> listen(afterMs)
        app.watcher.active -> Status.phase(Phase.Watching)
        app.desk.wanted || busy -> Status.phase(Phase.Ready)
        else -> off()
    }

    /** Notes ended. If only they had the microphone, it's let go. */
    private fun settled() {
        if (call != null) return
        val before = waiting
        waiting = scope.launch { before?.cancel(); before?.join(); stopEar(); rest() }
    }

    /** A phone call needs the glasses' microphone more than the wake phrase does. */
    private val modeListener = AudioManager.OnModeChangedListener { mode ->
        val busy = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_RINGTONE
        if (busy && !onPhone) {
            onPhone = true
            if (call == null) { waiting?.cancel(); waiting = scope.launch { stopEar(); Status.phase(Phase.Preparing) } }
        } else if (!busy && onPhone) {
            onPhone = false
            if (call == null) rest(afterMs = 1_500)
        }
    }
    private var onPhone = false

    private val music = MutableStateFlow(false)
    /** Whether music was on when the call began. */
    private var played = false
    private val players = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            music.value = configs.any { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA }
        }
    }

    private fun off() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        running = null
        getSystemService(AudioManager::class.java).apply { removeOnModeChangedListener(modeListener); unregisterAudioPlaybackCallback(players) }
        app.watcher.onDone = null
        app.watcher.stop()
        app.notes.finish()
        waiting?.cancel()
        call?.hangUp()
        val old = ear
        ear = null
        Thread { old?.stop() }.start()
        route?.stop()
        voice?.close()
        scope.cancel()
        awake?.let { if (it.isHeld) it.release() }
        app.resting.value = null
        Status.phase(Phase.Off)
        super.onDestroy()
    }

    private fun notification(phase: Phase): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Listening and calls", NotificationManager.IMPORTANCE_LOW))
        val inCall = phase.inCall
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        fun action(label: String, name: String) = Notification.Action.Builder(null, label, PendingIntent.getService(this, name.hashCode(),
            Intent(this, CallService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)).build()
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentIntent(open).setOngoing(true)
            .setContentTitle(if (app.interpreting.value != null) "Translating" else if (inCall) "Talking to Kish" else if (app.notes.on) "Making notes" else if (phase == Phase.Watching) "Watching for you" else if (phase == Phase.Resting) "Hands-free is resting" else if (phase == Phase.Ready) "Ready for your watch" else "Say \"${app.settings.phrase.value.label}\"")
            .setContentText(if (inCall) "The microphone is on" else if (app.notes.on) "Listening since ${app.notes.now.value?.whenItWas()?.substringAfter(", ")}" else app.watcher.doing.value?.let { if (it == Watcher.JOURNAL) "Remembering what you see" else "Watching: $it" } ?: app.resting.value?.takeIf { phase == Phase.Resting }?.label ?: if (phase == Phase.Ready) "Not listening. Press talk on the watch to start" else "Listening on this phone only")
            .addAction(if (inCall) action("Hang up", HANG_UP) else if (app.notes.on) action("Finish the notes", NOTES) else action("Talk", TALK))
            .addAction(action("Turn off", OFF)).build()
    }

    companion object {
        private const val ID = 1
        private const val CHANNEL = "call"
        private const val TALK = "app.hermesglasses.TALK"
        private const val LISTEN = "app.hermesglasses.LISTEN"
        private const val HANG_UP = "app.hermesglasses.HANG_UP"
        private const val OFF = "app.hermesglasses.OFF"
        private const val WATCH = "app.hermesglasses.WATCH"
        private const val READY = "app.hermesglasses.READY"
        private const val NOTES = "app.hermesglasses.NOTES"
        private var running: CallService? = null
        val isRunning get() = running != null

        /** From the watch: starts talking if the app is already running. Android doesn't let it start by itself. Null when it worked. */
        fun talkFromWatch(): String? {
            val s = running ?: return "Open Kish on your phone once. After that this button works."
            if (s.onPhone) return "You're on a phone call."
            if (s.call?.isButton == true) s.call?.converse() else s.talk(byVoice = true)
            return null
        }
        /** From the watch: listens until [releaseFromWatch], or with [auto] until it goes quiet. Null when it worked. */
        fun holdFromWatch(auto: Boolean): String? {
            val s = running ?: return "Open Kish on your phone once. After that this works."
            if (s.onPhone) return "You're on a phone call."
            s.call?.hold(auto) ?: s.talk(byVoice = true, hold = auto)
            return null
        }
        /** Starts live translation, or ends it. Null when it worked. */
        fun interpret(app: GlassesApp, how: Interpreting?): String? {
            val s = running
            if (how == null) { app.interpreting.value = null; s?.call?.hangUp(); return null }
            if (s?.onPhone == true) return "You're on a phone call."
            app.subtitles.value = emptyList()
            // One that is just ending would take this one along: it starts as soon as that's over.
            if (s?.call != null && Status.phase.value == Phase.Ending) { s.nextTranslation = how; return null }
            app.interpreting.value = how
            if (s != null) { s.call?.converse() ?: s.talk(byVoice = true); return null }
            return try { talk(app); null } catch (e: Exception) { app.interpreting.value = null; "Open Kish on your phone once. After that this works." }
        }
        fun releaseFromWatch() { running?.call?.release() }
        /** Starts making notes, from a button on the phone or the watch. Null when it worked. */
        fun makeNotes(app: GlassesApp, phone: Boolean = false): String? {
            val s = running
            if (s?.onPhone == true) return "You're on a phone call."
            app.notes.start(phone)
            if (s != null) { if (s.call == null) s.listen(); return null }
            return try { listen(app); null } catch (e: Exception) { app.notes.finish(); "Open Kish on your phone once. After that this works." }
        }
        /** Notes with hints in the user's ear. */
        fun whisper(app: GlassesApp, topic: String): String {
            if (WhisperWords.isUnfair(topic)) return WhisperWords.UNFAIR
            if (app.whisper.on) return "I'm already whispering."
            if (!app.notes.on) makeNotes(app)?.let { return it }
            app.whisper.start(topic)
            return "Okay, I'll whisper when I have something useful. Tell them you're making notes."
        }
        fun finishNotes(app: GlassesApp): String {
            val n = app.notes.finish() ?: return "Kish isn't making notes."
            settle()
            return NoteWords.finished(n)
        }
        fun addPhoto(app: GlassesApp) { val s = running; if (s != null && app.notes.on) s.addPhoto() else app.desk.tell("Make notes first, then add photos.") }
        /** The wake phrase or whose voice it needs has changed. */
        fun listenAgain() { running?.let { if (it.call == null && it.ear != null) it.listen() } }
        /** Notes ended, so the microphone may not be needed any more. */
        fun settle() { running?.settled() }
        val inCall get() = running?.call != null
        val isButton get() = running?.call?.isButton == true
        val listening get() = running?.call?.listening == true
        fun stopFromWatch() { running?.call?.hangUp() }
        /** Says it in the call that's going on, if there is one. */
        fun tell(text: String, apart: Boolean = false) { running?.call?.tell(text, apart) }
        /** The phone's own voice, for something that went wrong when no call is open. */
        fun say(text: String) { running?.voice?.say(text) }
        /** An ordinary phone call is going on. */
        val onThePhone get() = running?.onPhone == true
        /** Ends the call that's going on, if any, and then does something. */
        fun endThen(then: () -> Unit) {
            running?.call?.let { return it.endThen(then) }
            then()
            running?.keepAwake(Status.phase.value) // it may have started watching for something
        }
        /** Stays running without listening, or closes if nothing needs it. */
        fun ready(c: Context) { c.startForegroundService(intent(c, READY)) }
        fun remember(c: Context) { c.startForegroundService(intent(c, WATCH)) }
        private fun intent(c: Context, action: String) = Intent(c, CallService::class.java).setAction(action)
        /** Starts waiting for the wake phrase if the app is already running. False if it isn't. */
        fun startListening(): Boolean { val s = running ?: return false; if (s.call == null && !s.onPhone) s.listen(); return true }
        fun talk(c: Context) { c.startForegroundService(intent(c, TALK)) }
        fun listen(c: Context) { c.startForegroundService(intent(c, LISTEN)) }
        fun hangUp(c: Context) { runCatching { c.startService(intent(c, HANG_UP)) } }
        fun off(c: Context) { c.stopService(Intent(c, CallService::class.java)) }
    }
}
