package app.hermesglasses

import android.Manifest
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.RegistrationState
import app.hermesglasses.ui.KishUi
import app.hermesglasses.ui.Tab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import android.provider.Settings as AndroidSettings

/** What the screens can do. */
class Actions(
    val talk: () -> Unit, val hangUp: () -> Unit, val wake: (Boolean) -> Unit,
    val signIn: (String) -> Unit, val cancelSignIn: () -> Unit, val signOut: () -> Unit,
    val connectGlasses: () -> Unit, val allowCamera: () -> Unit, val updateGlasses: () -> Unit,
    val allowPeople: () -> Unit, val allowOpening: () -> Unit, val allowReading: () -> Unit, val allowWhatsApp: () -> Unit, val allowBackground: () -> Unit, val relisten: () -> Unit, val watch: (Boolean) -> Unit, val allowUpdates: () -> Unit,
    val journal: (Boolean) -> Unit, val allowMic: () -> Unit,
)

class MainActivity : ComponentActivity() {
    private val app get() = application as GlassesApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var signingIn: Job? = null
    private var afterMic: (() -> Unit)? = null
    private var findingWatch: Job? = null

    var signInBusy by mutableStateOf(false); private set
    /** What went wrong, shown until it's closed or put right. */
    var notice by mutableStateOf<String?>(null); private set
    private var putRight: () -> Boolean = { true }
    private var connecting = 0L
    /** Bumped whenever something outside the app may have changed (permissions, sign-in), so the screens look again. */
    var version by mutableIntStateOf(0); private set
    var tab by mutableStateOf(Tab.Home)
    var touches by mutableIntStateOf(0); private set

    override fun onUserInteraction() { touches++ }

    /** [putRight]: whether it's no longer true. Without that, it's gone the next time the app is opened. */
    private fun tell(text: String, putRight: (() -> Boolean)? = null) {
        val at = SystemClock.elapsedRealtime()
        Status.problem.value = null
        notice = text
        this.putRight = putRight ?: { SystemClock.elapsedRealtime() - at > 3_000 }
    }
    fun closeNotice() { notice = null }
    /** A warning about something that has been allowed or solved since then goes away by itself. */
    private fun settle() { if (notice != null && putRight()) notice = null }

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val next = afterMic
        afterMic = null
        settle()
        if (allowed(Manifest.permission.RECORD_AUDIO)) next?.invoke()
        else tell("Kish needs the microphone to hear you. Allow it in the phone's settings for this app.") { allowed(Manifest.permission.RECORD_AUDIO) }
        version++
    }
    private val askNearby = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        GlassesCamera.refreshPermissions()
        settle()
        if (allowed(Manifest.permission.BLUETOOTH_CONNECT)) register()
        else tell("Allow Nearby devices so the app can find your glasses.") { allowed(Manifest.permission.BLUETOOTH_CONNECT) }
        version++
    }
    private val askPeople = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { version++ }
    private val askCamera = registerForActivityResult(Wearables.RequestPermissionContract()) { version++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        val clear = SystemBarStyle.dark(Color.TRANSPARENT) // light clock and battery icons on the dark background
        enableEdgeToEdge(clear, clear)
        super.onCreate(savedInstanceState)
        Diag.log("screen opened")
        app.notes.tidy()
        (savedInstanceState?.getString("tab") ?: intent.getStringExtra("tab") ?: "Memory".takeIf { intent.getStringExtra("open") == "notes" })?.let { name -> Tab.entries.firstOrNull { it.name == name }?.let { tab = it } }
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) forTests(intent)
        val actions = Actions(
            talk = { withMic { CallService.talk(this) } },
            hangUp = { CallService.hangUp(this) },
            wake = ::setWake,
            signIn = ::signIn,
            cancelSignIn = { signingIn?.cancel() },
            signOut = { CallService.off(this); app.hermes.signOut(); app.settings.setWake(false); app.signedOut(); Status.clear(); app.desk.clear(); tab = Tab.Home; version++ },
            connectGlasses = ::connectGlasses,
            allowCamera = { safely { askCamera.launch(Permission.CAMERA) } },
            updateGlasses = { safely { Wearables.openDATGlassesAppUpdate(this) } },
            allowPeople = {
                safely { askPeople.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS)) }
            },
            allowOpening = { safely { startActivity(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) } },
            allowReading = { allowNotifications(Directions.reader(this)) },
            allowWhatsApp = { allowNotifications(WhatsApp.reader(this)) },
            allowBackground = {
                // One question with Allow; the long list of apps only where that doesn't open.
                runCatching { startActivity(Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
                    .onFailure { safely { startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
            },
            relisten = { if (app.settings.wake.value && Status.phase.value in listOf(Phase.Preparing, Phase.Waiting, Phase.Resting)) CallService.listen(this) },
            watch = { app.settings.setWatch(it); if (it) withMic(::readyForWatch) else readyForWatch() },
            journal = { on -> if (on) withMic { CallService.remember(this) } else app.watcher.stop() }, // Android ties staying awake for it to the microphone
            allowMic = { askMic.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS)) },
            allowUpdates = { safely { startActivity(Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) } },
        )
        setContent { KishUi(app, this, actions) }
        UpdateJob.schedule(this)
        scope.launch { watching { GlassesCamera.registration.collect { settle() } } }
        // Meta reports separately why it didn't connect the glasses. Without this, Connect glasses would just seem to do nothing.
        scope.launch {
            watching {
                Wearables.registrationErrorStream.collect { error ->
                    Diag.log("glasses: not connected, $error")
                    if (SystemClock.elapsedRealtime() - connecting > 180_000) return@collect // nobody is waiting for this one
                    tell(GlassesCamera.whyNot(error.toString(), error.getLocalizedDescription(this@MainActivity))) { GlassesCamera.registration.value == RegistrationState.REGISTERED }
                }
            }
        }
    }

    private suspend fun watching(run: suspend () -> Unit) {
        try { run() } catch (e: CancellationException) { throw e } catch (e: Exception) { Diag.log("glasses: $e") }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("tab", tab.name)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getStringExtra("open") == "notes") tab = Tab.Memory
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) forTests(intent)
        safely { Wearables.handleIntent(intent) { } }
    }

    private fun allowNotifications(reader: android.content.ComponentName) {
        val one = Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(AndroidSettings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, reader.flattenToString())
        runCatching { startActivity(one) }.onFailure { safely { startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
    }

    /** Test builds only: a pretend sign-in, so an emulator can try the screens and a call. See tools/e2e/emulator.sh. */
    private fun forTests(intent: Intent) {
        intent.getStringExtra("preview")?.let {
            val store = SecureStore(this)
            store["address"] = it
            listOf("access", "refresh", "provider").forEach { name -> store[name] = "preview" }
            store["expires"] = "99999999999"
            app.settings.setName("Sam")
            app.settings.setReady()
        }
        intent.getStringExtra("spotify")?.let {
            val store = SecureStore(this)
            store["sp_client"] = "0".repeat(32); store["sp_refresh"] = "preview"; store["sp_access"] = "preview"; store["sp_expires"] = "99999999999"
            app.music.spotify.api = "$it/v1"
        }
        intent.getStringExtra("spotifyserver")?.let { app.music.spotify.accounts = it; app.music.spotify.api = "$it/v1" }
        if (intent.getBooleanExtra("wake", false)) app.settings.setWake(true)
        intent.getStringExtra("updates")?.let { app.updates.from = it; app.updates.look(now = true) }
        if (intent.getBooleanExtra("install", false)) app.updates.latest.value?.let(app.updates::install)
        intent.getStringExtra("pc")?.let { app.settings.setPc(it, "ABCDEFGHJKLMNPQR") }
        intent.getStringExtra("lights")?.let { Lights.also = listOf(it) }
        intent.getStringExtra("ear")?.let { app.settings.setEar(Ear.valueOf(it)) }
        intent.getStringExtra("glasses")?.let { app.glasses.pretend(it.removePrefix("none")) }
        intent.getStringExtra("hear")?.let {
            WakeWord.testAudio = File(filesDir, it)
            CallService.listen(this)
        }
    }

    override fun onResume() {
        super.onResume()
        GlassesCamera.refreshPermissions()
        settle()
        version++
        app.refresh(onlyIfOld = true)
        app.updates.look()
        Updates.clearNote(this)
        // Android stops the microphone when the phone restarts; opening the app brings listening back.
        if (app.settings.wake.value && app.hermes.signedIn && Status.phase.value == Phase.Off && allowed(Manifest.permission.RECORD_AUDIO)) {
            safely { CallService.listen(this) }
        }
        findingWatch?.cancel()
        findingWatch = scope.launch { app.desk.find(); readyForWatch() }
    }

    override fun onPause() {
        findingWatch?.cancel() // the microphone can only be readied while the app is on screen
        super.onPause()
    }

    /** Keeps Kish running for the watch's talk button, or lets it close if that isn't wanted any more. */
    private fun readyForWatch() {
        val phase = Status.phase.value
        if (!app.hermes.signedIn || !allowed(Manifest.permission.RECORD_AUDIO)) return
        if (app.desk.wanted && phase == Phase.Off || !app.desk.wanted && phase == Phase.Ready) safely { CallService.ready(this) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    fun allowed(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    val unrestricted get() = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun withMic(then: () -> Unit) {
        val wanted = listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS)
            .filterNot(::allowed)
        if (Manifest.permission.RECORD_AUDIO in wanted || Manifest.permission.BLUETOOTH_CONNECT in wanted) {
            afterMic = then
            askMic.launch(wanted.toTypedArray())
        } else safely(then)
    }

    private fun setWake(on: Boolean) {
        if (on) withMic { app.settings.setWake(true); CallService.listen(this) }
        else {
            app.settings.setWake(false)
            if (Status.phase.value in listOf(Phase.Preparing, Phase.Waiting, Phase.Resting)) CallService.ready(this) // closes if nothing else needs it
        }
    }

    private fun signIn(address: String) {
        app.hermes.address = address
        notice = null
        signInBusy = true
        signingIn = scope.launch {
            try {
                app.hermes.signIn { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) }
                app.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tell("Sign-in didn't work: ${e.message ?: e.javaClass.simpleName}") { app.hermes.signedIn }
            } finally {
                signInBusy = false
                version++
            }
        }
    }

    private fun connectGlasses() {
        val missing = listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN).filterNot(::allowed)
        if (missing.isEmpty()) register() else askNearby.launch(missing.toTypedArray())
    }

    private fun register() {
        notice = null
        connecting = SystemClock.elapsedRealtime()
        safely { Wearables.startRegistration(this) }
    }

    private fun safely(run: () -> Unit) {
        try { run() } catch (e: Exception) {
            Diag.log("screen: $e")
            tell("That didn't open: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
