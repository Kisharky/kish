package app.hermesglasses

import android.app.Application
import android.os.SystemClock
import com.meta.wearable.dat.core.Wearables
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class GlassesApp : Application() {
    /** One client for the whole app: two of them could both renew the sign-in at once, and the second would be signed out. */
    private val store by lazy { SecureStore(this) }
    val hermes by lazy { HermesClient(store, Status::log) }
    val settings by lazy { Settings(this, store) }
    val songs by lazy { Songs(this, store) }
    val music by lazy { Music(this, store) }
    val sightings by lazy { Sightings(store) }
    val reminders by lazy { Reminders(this, store) }
    val watcher by lazy { Watcher(this) }
    var songToken: String
        get() = store["audd"].orEmpty()
        set(v) { store["audd"] = v.trim().ifEmpty { null } }
    val tv by lazy { TvRemote(this) }
    val glasses by lazy { GlassesMonitor(this) }
    val energy by lazy { Energy(this) }
    val sounds by lazy { Sounds(this) }
    val updates by lazy { Updates(this) }
    val desk by lazy { WatchDesk(this) }
    /** What is waiting for the user's yes, whoever asked for it. */
    @Volatile var pending: Pending? = null
        set(v) { val old = field; field = v; if (old is Pending.InApp && old !== v && !old.settled) apps.drop(old) } // Hermes is waiting for that one
    val apps by lazy { Apps(this, store) }
    val stock by lazy { Stock(this, store) }
    val lights by lazy { Lights(this, store) }
    val whatsapp by lazy { WhatsApp(this) }
    /** Live translation that's going on, and what was said lately, newest last. */
    val interpreting = MutableStateFlow<Interpreting?>(null)
    val subtitles = MutableStateFlow<List<Subtitle>>(emptyList())
    val check by lazy { Check(this) }
    val notes by lazy { Notes(this, store) }
    val samples by lazy { Samples(this, store) }
    val errands by lazy { Errands(this, store) }
    val whisper by lazy { Whisper(this) }
    val ownVoice by lazy { OwnVoice(this, store) }

    /** What the phone did by itself since Hermes last heard from the user, so that its one long chat has no gaps. */
    private val doings = ArrayDeque<String>()
    fun did(asked: String, said: String, most: Int = 200) = synchronized(doings) {
        val time = LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
        doings.addLast("$time${if (asked.isBlank()) "" else " \"${asked.trim().take(160)}\""}: ${said.trim().take(most)}")
        while (doings.size > 8) doings.removeFirst()
    }
    fun takeDoings(): String = synchronized(doings) { doings.joinToString("; ").also { doings.clear() } }

    /** The end of the last conversation and when it was, so that the next one carries on from it. Only on this phone, encrypted, and for half a day. */
    var talk: Pair<Long, String>
        get() = store["talk"].orEmpty().let { it.substringBefore("\n").toLongOrNull().let { at -> if (at == null || System.currentTimeMillis() - at !in 0..12 * 3_600_000L) 0L to "" else at to store["talk"].orEmpty().substringAfter("\n") } }
        set(v) { store["talk"] = if (v.second.isBlank()) null else "${v.first}\n${v.second}" }

    /** Why hands-free is resting, for the screens. */
    val resting = MutableStateFlow<Rest?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _link = MutableStateFlow(Link.Connecting)
    private val _memories = MutableStateFlow<List<MemoryFact>?>(null)
    private val _ai = MutableStateFlow<AiModels?>(null)
    val link: StateFlow<Link> = _link
    /** What Hermes remembers; null until it has answered once. */
    val memories: StateFlow<List<MemoryFact>?> = _memories
    val ai: StateFlow<AiModels?> = _ai
    private var refreshing: Job? = null
    private var refreshedAt = 0L

    /**
     * Connects to Hermes and loads what the screens show. Only when the user opens the app or asks, never on a timer:
     * a steady trickle of requests would keep a hosted Hermes from ever going to sleep.
     */
    fun refresh(onlyIfOld: Boolean = false) {
        if (!hermes.signedIn || refreshing?.isActive == true) return
        if (onlyIfOld && _link.value == Link.Online && SystemClock.elapsedRealtime() - refreshedAt < 5 * 60_000) return
        refreshing = scope.launch {
            if (_link.value != Link.Online || !onlyIfOld) _link.value = Link.Connecting // a tap on Reconnect has to show something
            _link.value = try {
                hermes.wake()
                loadMemories()
                refreshedAt = SystemClock.elapsedRealtime()
                notes.write()
                errands.go()
                Link.Online
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log("refresh: ${e.message}")
                Link.Offline
            }
        }
    }

    suspend fun loadMemories() { _memories.value = hermes.memories() }
    /** False when Hermes didn't say. */
    suspend fun loadAi(): Boolean = try { _ai.value = hermes.models(); true } catch (e: CancellationException) { throw e } catch (e: Exception) { Diag.log("models: ${e.message}"); false }

    fun signedOut() {
        refreshing?.cancel()
        _link.value = Link.Connecting
        _memories.value = null
        _ai.value = null
        talk = 0L to ""
        apps.signedOut()
    }

    override fun onCreate() {
        super.onCreate()
        runCatching { Wearables.initialize(this).onFailure { error, _ -> Diag.log("glasses SDK didn't start: $error") } }
        GlassesCamera.init(this)
        Chime.open(this)
        Arrival(this).watch(scope)
    }
}
