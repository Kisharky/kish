package app.hermesglasses.watch

import android.Manifest
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.input.RemoteInputIntentHelper
import app.hermesglasses.wrist.Flicks
import app.hermesglasses.wrist.SelfUpdate
import app.hermesglasses.wrist.Shakes
import app.hermesglasses.wrist.WristDo
import app.hermesglasses.wrist.WristDo.Act
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where the user is: the front page, the modes, or one answer. */
sealed interface Page {
    data object Home : Page
    data object Modes : Page
    data class Answer(val id: String) : Page
    data object Update : Page
    data object Slides : Page
}

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("watch", Context.MODE_PRIVATE) }
    var page by mutableStateOf<Page>(Page.Home)
    /** Whether opening Kish, by a knock-knock or a double press of the Home key, starts listening at once. */
    var listenOnOpen by mutableStateOf(true); private set
    /** The microphone button is being held. */
    var holding by mutableStateOf(false); private set
    /** A text or something else on the screen that a double twist of the wrist agrees to, and when that happens. Until then it can be stopped. */
    var agreeing by mutableStateOf<String?>(null); private set
    private var agree: Job? = null
    /** What waits for a yes on the page that is open, and since when it can be read there. */
    private var shown = "" to 0L
    private var typed: (String) -> Unit = {}

    private val input = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.let(RemoteInput::getResultsFromIntent)?.getCharSequence("text")?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(typed)
    }
    private val askAlerts = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        listenOnOpen = prefs.getBoolean("listenOnOpen", true)
        setContent { KishLook { KishOnWatch(this) } }
        if (savedInstanceState == null) arrive(intent)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) askAlerts.launch(Manifest.permission.POST_NOTIFICATIONS)
        // While Kish is on the screen the phone sends every change; it forgets about a watch it hasn't heard from.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                Phone.onScreen = true
                Alerts.clear(this@MainActivity)
                feel(true)
                try {
                    while (true) { press(Act.Hello); delay(if (Phone.lost.value) 5_000 else 60_000) }
                } finally {
                    feel(false)
                    stopAgreeing() // never for something that isn't on the screen any more
                    hold(false)
                    Phone.onScreen = false
                    press(Act.Bye)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        arrive(intent)
    }

    /** From the tile: talk. From a notification: that answer. From a knock-knock, the Home key or the app list: listen, unless something waits for a yes. */
    private fun arrive(intent: Intent) {
        val card = intent.getStringExtra("card").orEmpty()
        val waiting = Phone.state.value?.cards?.firstOrNull()?.takeIf { it.ask != null }?.id
        when {
            intent.getBooleanExtra("update", false) -> page = Page.Update
            intent.getBooleanExtra("talk", false) -> { page = Page.Home; press(Act.Talk) }
            card.isNotEmpty() -> page = Page.Answer(card)
            waiting != null -> page = Page.Answer(waiting)
            intent.action == Intent.ACTION_MAIN && listenOnOpen -> { page = Page.Home; press(Act.Listen, text = WristDo.OPENED) }
            Phone.fresh.value != null -> page = Page.Answer(Phone.fresh.value!!)
        }
    }

    fun press(act: Act, id: String = "", text: String = "") = Phone.press(this, act, id, text)

    /** Android asks the user once whether Kish may install its own updates. */
    fun update() {
        if (SelfUpdate.allowed(this)) return press(Act.Update)
        runCatching { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:$packageName"))) }
            .onFailure { Phone.tell("Run the watch installer on your computer once more to allow updates") }
    }

    fun setListenWhenOpened(on: Boolean) { listenOnOpen = on; prefs.edit().putBoolean("listenOnOpen", on).apply() }

    /** The microphone button went down or up. */
    fun hold(down: Boolean) {
        if (holding == down) return
        holding = down
        if (down) Alerts.buzz(this, strong = false)
        press(if (down) Act.Hold else Act.Release)
    }

    // ---------- shaking the wrist twice ----------

    private val shakes = Shakes()
    private var lastX = 0f; private var events = 0
    private val flicks = Flicks()

    /** Called by the page that shows the whole of what waits for a yes, and with "" when it's left. */
    fun showing(id: String) { Log.i("KishWatch", "showing '$id', was ${shown.first}"); if (id != shown.first) { shown = id to SystemClock.elapsedRealtime(); stopAgreeing() } }

    /** Three seconds in which a mistake can still be stopped, by a tap or by twisting again. */
    private fun startAgreeing(id: String) {
        agree?.cancel()
        agreeing = id
        Log.i("KishWatch", "twisted: yes in three seconds")
        agree = lifecycleScope.launch {
            repeat(3) { delay(1_000); Alerts.buzz(this@MainActivity, strong = false) }
            agreeing = null
            press(Act.Yes, id)
        }
    }
    fun stopAgreeing() { if (agreeing != null) Log.i("KishWatch", "stopped"); agree?.cancel(); agree = null; agreeing = null }

    fun slide(to: String) { Alerts.buzz(this, strong = false); press(Act.Slide, text = to) }
    private val gyro = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        override fun onSensorChanged(e: SensorEvent) {
            // When it was measured, not when it arrived: a busy moment on the watch would otherwise turn one shake into two.
            val now = SystemClock.elapsedRealtime().let { t -> (e.timestamp / 1_000_000).takeIf { it in t - 5_000..t } ?: t }
            if (page == Page.Slides) { if (flicks.turn(now, e.values[0], e.values[1], e.values[2])) slide("Next"); return }
            val did = !holding && shakes.turn(now, e.values[0], e.values[1], e.values[2])
            events++
            if (e.values[0] != lastX || did) { Log.i("KishWatch", "gyro $lastX -> ${e.values[0]} at $now after $events events, late ${SystemClock.elapsedRealtime() - e.timestamp / 1_000_000} shake=$did holding=$holding page=$page shown=${shown.first.take(4)} for ${now - shown.second}"); events = 0; lastX = e.values[0] }
            if (!did) return
            Alerts.buzz(this@MainActivity, strong = false)
            if (agreeing != null) return stopAgreeing()
            val (id, since) = shown
            if (id.isNotEmpty()) { if (now - since > READ_MS) startAgreeing(id); return } // something waits for a yes here, so this isn't about listening
            page = Page.Home
            press(Act.Listen)
        }
    }

    /** The gyroscope only runs while Kish is on the screen, so it costs nothing the rest of the day. */
    private fun feel(on: Boolean) {
        val sensors = getSystemService(SensorManager::class.java)
        sensors.unregisterListener(gyro); Log.i("KishWatch", "feel $on")
        if (!on) return
        shakes.rest(SystemClock.elapsedRealtime(), 2_000)
        sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sensors.registerListener(gyro, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    private companion object { const val READ_MS = 1_500L }

    /** The watch's own keyboard and dictation. */
    fun type(label: String, then: (String) -> Unit) {
        typed = then
        val i = RemoteInputIntentHelper.createActionRemoteInputIntent()
        RemoteInputIntentHelper.putRemoteInputsExtra(i, listOf(RemoteInput.Builder("text").setLabel(label).build()))
        runCatching { input.launch(i) }.onFailure { Phone.tell("The watch's keyboard didn't open") }
    }
}
