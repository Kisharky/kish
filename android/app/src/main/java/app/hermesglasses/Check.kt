package app.hermesglasses

import android.Manifest
import android.content.pm.PackageManager
import android.os.PowerManager
import com.meta.wearable.dat.core.types.RegistrationState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** One thing the setup check looked at. [ok] is null while it's being checked. [need]: whether Kish is little use without it. */
data class Found(val what: String, val ok: Boolean?, val says: String = "", val fix: Fix? = null, val need: Boolean = true)

/** What a button under it can do about it. */
enum class Fix(val label: String) {
    Reconnect("Reconnect"), Mic("Allow the microphone"), Glasses("Connect glasses"), Camera("Allow camera"), Wake("Turn it on"), Background("Let Kish keep running"),
    OnTop("Open the setting"), Notes("Allow notifications"), Ears("Try the glasses' mic again")
}

/** Goes through everything Kish depends on, one after the other, and says what to do about what doesn't work. */
class Check(private val app: GlassesApp) {
    private val one = Mutex()
    private val _rows = MutableStateFlow<List<Found>>(emptyList())
    val rows: StateFlow<List<Found>> = _rows
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    private fun allowed(p: String) = app.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    /** [quick]: during a conversation. The microphone and the voice plainly work then, and trying them would disturb it. */
    suspend fun run(quick: Boolean = false): List<Found> = one.withLock {
        _rows.value = emptyList()
        _running.value = true
        try {
            see("Hermes") { app.hermes.wake(); app.hermes.memories(); Found("Hermes", true, "Awake and signed in") }
            see("Voice") {
                val m = app.hermes.models()
                if (m.voiceReady) Found("Voice", true, m.voice) else Found("Voice", false, "In Hermes, sign in with ChatGPT under Voice. Kish talks through it.")
            }
            see("Microphone") { mic(quick) }
            see("Glasses") { glasses() }
            see("Glasses' camera") {
                when {
                    GlassesCamera.registration.value != RegistrationState.REGISTERED -> Found("Glasses' camera", false, "Kish isn't connected to the Meta AI app yet.", Fix.Glasses)
                    !GlassesCamera.cameraAllowed() -> Found("Glasses' camera", false, "Meta AI has to allow it once.", Fix.Camera)
                    else -> Found("Glasses' camera", true, "Allowed")
                }
            }
            val phrase = app.settings.phrase.value.label
            see(phrase) { if (app.settings.wake.value) Found(phrase, true, app.resting.value?.label ?: "On") else Found(phrase, false, "Hands-free is off.", Fix.Wake) }
            see("Keeps running") {
                if (app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName)) Found("Keeps running", true, "The phone won't stop it")
                else Found("Keeps running", false, "The phone may stop Kish after a while.", Fix.Background)
            }
            see("Opens other apps") {
                if (PhoneActions(app).allowed) Found("Opens other apps", true, "Music, maps and videos") else Found("Opens other apps", false, "For music and directions, switch on Appear on top for Kish.", Fix.OnTop, need = false)
            }
            see("Notifications") { if (allowed(Manifest.permission.POST_NOTIFICATIONS)) Found("Notifications", true, "Reminders can show") else Found("Notifications", false, "Reminders and updates can't show.", Fix.Notes, need = false) }
            if (app.settings.watchSeen.value) see("Watch") { app.desk.find(); if (app.desk.linked.value) Found("Watch", true, "Connected") else Found("Watch", false, "Not in reach. Open Kish on the watch, near the phone.", need = false) }
            see("Your apps") {
                val all = app.apps.look()
                val off = all.filter { !it.works }
                when {
                    all.isEmpty() -> Found("Your apps", false, "For email and calendar: on portal.nousresearch.com, open Connectors and connect Gmail and Google Calendar.", need = false)
                    off.isNotEmpty() -> Found("Your apps", false, "${off.joinToString(" and ") { AppWords.app(it.slug) }} signed out. Reconnect on portal.nousresearch.com, under Connectors.", need = false)
                    else -> Found("Your apps", true, all.joinToString(", ") { AppWords.app(it.slug) })
                }
            }
            app.settings.laptop()?.let { pc -> see("Laptop") { try { Found("Laptop", true, pc.send(JSONObject().put("do", "hello")).optString("name")) } catch (e: LaptopError) { Found("Laptop", false, e.message!!, need = false) } } }
            _rows.value
        } finally { _running.value = false }
    }

    private suspend fun see(what: String, look: suspend () -> Found) {
        _rows.value += Found(what, null)
        val f = try {
            withTimeoutOrNull(130_000) { look() } ?: Found(what, false, "It took too long.")
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Found(what, false, e.message ?: "It didn't work.", Fix.Reconnect.takeIf { e is HermesError }) }
        Diag.log("check: $what ${if (f.ok == true) "ok" else "needs something"}")
        _rows.value = _rows.value.dropLast(1) + f
    }

    private suspend fun mic(quick: Boolean): Found = when {
        !allowed(Manifest.permission.RECORD_AUDIO) -> Found("Microphone", false, "Kish may not use it yet.", Fix.Mic)
        Mic.taken.value -> Found("Microphone", false, Mic.TAKEN)
        Mic.gaveUp.value -> Found("Microphone", false, "No sound came from the glasses' mic, so the phone's is used. Put the glasses in their case for ten seconds, then put them on again.", Fix.Ears)
        quick || Mic.of.value != Mic.Of.None -> Found("Microphone", true, "${Mic.of.value.label.takeIf { Mic.of.value != Mic.Of.None } ?: "Phone"}, and sound comes in")
        else -> if (Mic.sends(app, 2_500)) Found("Microphone", true, "Sound comes in") else Found("Microphone", false, if (Mic.taken.value) Mic.TAKEN else "No sound comes in. Close other apps that record, then check again.")
    }

    private fun glasses(): Found = when {
        !allowed(Manifest.permission.BLUETOOTH_CONNECT) -> Found("Glasses", false, "Kish may not look for them yet.", Fix.Glasses)
        app.glasses.name.value == null -> Found("Glasses", false, "Not connected. Put them on, or take them out of the case.")
        else -> Found("Glasses", true, listOfNotNull(app.glasses.name.value, Battery.glasses(app)?.second?.takeIf { it >= 0 }?.let { "$it%" }).joinToString(", "))
    }

    companion object {
        /** The same, for listening to. */
        fun spoken(all: List<Found>): String {
            val bad = all.filter { it.ok == false }
            return if (bad.isEmpty()) "Everything works." else (if (bad.size == 1) "One thing needs you. " else "${bad.size} things need you. ") + bad.take(3).joinToString(" ") { "${it.what}: ${it.says}" } + if (bad.size > 3) " The rest is in the app, under Devices." else ""
        }
    }
}
