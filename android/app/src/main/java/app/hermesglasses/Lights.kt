package app.hermesglasses

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

/** A light or a plug. [host]: where it is on the Wi-Fi. [id]: what its maker calls it. */
data class Lamp(val kind: Kind, val host: String, val id: String, val name: String, val light: Boolean = true) {
    enum class Kind(val label: String) { Hue("Philips Hue"), Wiz("WiZ"), Lifx("LIFX"), Kasa("TP-Link Kasa"), Home("Home Assistant") }
}

/**
 * Lights and plugs on the user's own Wi-Fi. Kish talks to them directly, so it's free, quick and needs nobody's account. Home Assistant covers
 * the makers that only work through their own cloud.
 */
class Lights(private val context: Context, private val store: Store) {
    private val _all = MutableStateFlow(load())
    val all: StateFlow<List<Lamp>> = _all
    val homeAddress get() = store["ha_host"].orEmpty()

    /** "Turn on the coffee machine": only if something is called that. */
    fun heard(said: String): Skill.Light? {
        if (_all.value.isEmpty()) return null
        val t = said.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}' ]"), " ").replace(Regex("\\s+"), " ").trim()
        val m = Regex("(?:turn|switch|put) (on|off) (?:the |my )?(.{2,40})|(?:turn|switch) (?:the |my )?(.{2,40}) (on|off)|(.{2,40}) (on|off|ಆನ್|ಆಫ್|ऑन|ऑफ) (?:maadu|maadi|madu|madi|karo|ಮಾಡು|ಮಾಡಿ|करो)").find(t) ?: return null
        val what = m.groupValues[2] + m.groupValues[3] + m.groupValues[5]
        return if (LightWords.pick(what, _all.value, strict = true).isEmpty()) null else Skill.Light(what, (m.groupValues[1] + m.groupValues[4] + m.groupValues[6]) in listOf("on", "ಆನ್", "ऑन"))
    }

    suspend fun run(s: Skill.Light): String {
        if (_all.value.isEmpty()) return "No lights or plugs are set up yet. In the app, go to Devices, Lights and plugs, and tap Find my lights."
        val what = if (s.what.any { it in '\u0900'..'\u0DFF' }) latin(s.what) else s.what
        val which = LightWords.pick(what, _all.value).filter { s.percent == null || it.light }
        if (which.isEmpty()) return "I don't know a light or plug called ${s.what.removePrefix("the ").removePrefix("my ")}. I know ${_all.value.take(6).joinToString(", ") { it.name }}."
        val bad = coroutineScope { which.map { l -> async { l.takeIf { !set(l, s.on ?: true, s.percent) } } }.awaitAll() }.filterNotNull()
        val done = which - bad.toSet()
        val names = done.take(4).joinToString(" and ") { it.name } + if (done.size > 4) " and ${done.size - 4} more" else ""
        return (if (done.isEmpty()) "" else if (s.percent != null) "$names at ${s.percent} percent. " else "$names ${if (s.on == true) "on" else "off"}. ") +
            if (bad.isEmpty()) "" else "I couldn't reach ${bad.joinToString(", ") { it.name }}. Is it switched on at the wall, and is the phone on the same Wi-Fi?"
    }

    private suspend fun set(l: Lamp, on: Boolean, percent: Int?): Boolean = withContext(Dispatchers.IO) {
        try {
            when (l.kind) {
                Lamp.Kind.Hue -> Lan.hue(l.host, store["hue_${l.host}"].orEmpty(), l.id, on, percent)
                Lamp.Kind.Wiz -> Lan.wiz(l.host, on, percent)
                Lamp.Kind.Lifx -> Lan.lifx(l.host, l.id, on, percent)
                Lamp.Kind.Kasa -> Lan.kasa(l.host, l.light, on, percent)
                Lamp.Kind.Home -> Lan.home(homeAddress, store["ha_token"].orEmpty(), l.id, on, percent)
            }
        } catch (e: IOException) { Diag.log("light ${l.kind}: ${e.javaClass.simpleName}"); false }
    }

    /** Asks around on the Wi-Fi. Names the user gave stay. Returns what to say. */
    suspend fun find(more: List<String> = also): String = withContext(Dispatchers.IO) {
        val found = coroutineScope {
            listOf(async { Lan.quietly { Lan.findWiz(more) } }, async { Lan.quietly { Lan.findLifx(more) } }, async { Lan.quietly { Lan.findKasa(more) } }, async { Lan.quietly { hue() } }).awaitAll().flatten()
        }
        val home = _all.value.filter { it.kind == Lamp.Kind.Home }
        keep(found.map { f -> _all.value.firstOrNull { it.kind == f.kind && it.id == f.id }?.let { f.copy(name = it.name) } ?: f } + home)
        val press = bridge && found.none { it.kind == Lamp.Kind.Hue }
        (if (found.isEmpty()) "No lights answered." else "Found ${found.size}.") + if (press) " There's a Hue bridge: press its round button, then tap Find my lights again within 30 seconds." else if (found.isEmpty()) " Is the phone on the same Wi-Fi as they are? For makers that aren't listed, use Home Assistant." else ""
    }

    private var bridge = false
    private fun hue(): List<Lamp> {
        val known = _all.value.filter { it.kind == Lamp.Kind.Hue }.map { it.host }
        val hosts = (known + Lan.hueBridges()).distinct()
        bridge = hosts.isNotEmpty()
        return hosts.flatMap { h ->
            val key = store["hue_$h"] ?: Lan.hueKey(h)?.also { store["hue_$h"] = it } ?: return@flatMap emptyList()
            Lan.hueLights(h, key)
        }
    }

    /** Home Assistant, by its address and a token from its own profile page. */
    suspend fun connectHome(address: String, token: String): String = withContext(Dispatchers.IO) {
        try {
            val a = Lan.homeAddress(address)
            val lamps = Lan.homeLamps(a, token.trim())
            store["ha_host"] = a; store["ha_token"] = token.trim()
            keep(_all.value.filter { it.kind != Lamp.Kind.Home } + lamps)
            "Connected. Home Assistant has ${lamps.size} lights and plugs."
        } catch (e: IOException) { "Home Assistant didn't answer: ${e.message}" } catch (e: org.json.JSONException) { "That address isn't Home Assistant." }
    }

    fun rename(l: Lamp, name: String) { if (name.isNotBlank()) keep(_all.value.map { if (it == l) it.copy(name = name.trim().take(40)) else it }) }
    fun clear() { store["ha_host"] = null; store["ha_token"] = null; _all.value.map { it.host }.distinct().forEach { store["hue_$it"] = null }; keep(emptyList()) }

    private fun keep(list: List<Lamp>) {
        _all.value = list
        store["lights"] = JSONArray(list.map { JSONObject().put("kind", it.kind.name).put("host", it.host).put("id", it.id).put("name", it.name).put("light", it.light) }).toString()
    }
    private fun load(): List<Lamp> = runCatching {
        val a = JSONArray(store["lights"] ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it) }.map { Lamp(Lamp.Kind.valueOf(it.getString("kind")), it.getString("host"), it.getString("id"), it.getString("name"), it.optBoolean("light", true)) }
    }.getOrDefault(emptyList())
    private fun latin(s: String) = runCatching { android.icu.text.Transliterator.getInstance("Any-Latin; Latin-ASCII; Lower").transliterate(s) }.getOrDefault(s)

    companion object {
        /** Test builds only: the computer next to a simulated phone, which a call to everyone on the Wi-Fi doesn't reach. */
        @Volatile var also: List<String> = emptyList()
    }
}

object LightWords {
    private val FILLER = Regex("\\b(?:the|my|all|of|in|a|please|every|lights?|lamps?|bulbs?|plugs?|sockets?|switch|power|points?|down|up|lait|laitu|laits|dipa|deepa|batti|phyan|plag|balb)\\b")
    private fun plain(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Which of [all] is meant by [said]. No name at all means every light. [strict]: every word has to be in the name. */
    fun pick(said: String, all: List<Lamp>, strict: Boolean = false): List<Lamp> {
        val t = plain(said)
        val named = all.filter { plain(it.name) == t.removePrefix("the ").removePrefix("my ") }
        if (named.isNotEmpty()) return named
        val words = t.replace(FILLER, " ").split(" ").filter { it.isNotBlank() }
        if (words.isEmpty()) return if (strict) emptyList() else if (Regex("\\b(?:plugs?|sockets?)\\b").containsMatchIn(t)) all.filter { !it.light } else all.filter { it.light }.ifEmpty { all }
        fun score(l: Lamp): Int { val n = plain(l.name).split(" "); return words.count { w -> n.any { it == w || w.length > 3 && Phonebook.sound(it) == Phonebook.sound(w) && Phonebook.sound(w).length > 2 } } }
        val best = all.maxOfOrNull(::score) ?: return emptyList()
        if (best == 0 || strict && best < words.size) return emptyList()
        return all.filter { score(it) == best }
    }
}

/** The makers' own ways of being told on and off over the Wi-Fi. */
object Lan {
    const val WIZ = 38899; const val LIFX = 56700; const val KASA = 9999
    private val web = OkHttpClient.Builder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()

    inline fun quietly(run: () -> List<Lamp>): List<Lamp> = try { run() } catch (e: CancellationException) { throw e } catch (e: Exception) { Diag.log("finding lights: ${e.javaClass.simpleName}"); emptyList() }

    /** Everyone on the Wi-Fi, and [more]. */
    private fun everyone(more: List<String>): List<InetAddress> = (NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().filter { it.isUp && !it.isLoopback }
        .flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast } + InetAddress.getByName("255.255.255.255") + more.map(InetAddress::getByName)).distinct()

    private fun shout(port: Int, message: ByteArray, more: List<String>, ms: Int = 2_500, each: (String, ByteArray) -> Unit) = DatagramSocket().use { s ->
        s.broadcast = true
        val to = everyone(more)
        val end = System.currentTimeMillis() + ms
        var again = 0L
        val b = ByteArray(4_096)
        while (true) {
            val now = System.currentTimeMillis()
            if (now >= end) break
            if (now >= again) { again = now + 800; to.forEach { a -> runCatching { s.send(DatagramPacket(message, message.size, a, port)) } } }
            s.soTimeout = minOf(end, again).minus(now).toInt().coerceAtLeast(1)
            val p = DatagramPacket(b, b.size)
            try { s.receive(p) } catch (e: SocketTimeoutException) { continue }
            runCatching { each(p.address.hostAddress!!, b.copyOf(p.length)) }
        }
    }

    private fun tell(host: String, port: Int, message: ByteArray, good: (ByteArray) -> Boolean): Boolean = DatagramSocket().use { s ->
        s.soTimeout = 700
        val to = InetAddress.getByName(host)
        val b = ByteArray(4_096)
        repeat(4) {
            s.send(DatagramPacket(message, message.size, to, port))
            try { while (true) { val p = DatagramPacket(b, b.size); s.receive(p); if (good(b.copyOf(p.length))) return true } } catch (e: SocketTimeoutException) { }
        }
        false
    }

    // ---------- WiZ ----------

    fun findWiz(more: List<String>): List<Lamp> {
        val found = LinkedHashMap<String, Lamp>()
        shout(WIZ, """{"method":"getPilot","params":{}}""".toByteArray(), more) { host, b ->
            val r = JSONObject(String(b)).getJSONObject("result")
            found.getOrPut(r.getString("mac")) { Lamp(Lamp.Kind.Wiz, host, r.getString("mac"), "Light ${found.size + 1}") }
        }
        return found.values.toList()
    }

    fun wiz(host: String, on: Boolean, percent: Int?): Boolean = tell(host, WIZ, JSONObject().put("method", "setPilot").put("params", JSONObject().put("state", on).apply { if (percent != null) put("dimming", percent.coerceAtLeast(10)) }).toString().toByteArray()) {
        JSONObject(String(it)).optJSONObject("result")?.optBoolean("success") == true
    }

    // ---------- LIFX ----------

    private fun lifx(type: Int, target: ByteArray, all: Boolean, payload: ByteArray = ByteArray(0), sequence: Int = 1): ByteArray = ByteBuffer.allocate(36 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        .putShort((36 + payload.size).toShort()).putShort((1024 or 4096 or (if (all) 8192 else 0)).toShort()).putInt(0x4B495348)
        .put(target.copyOf(8)).put(ByteArray(6)).put((if (all) 1 else 2).toByte()).put(sequence.toByte()).putLong(0).putShort(type.toShort()).putShort(0).put(payload).array()
    private fun type(b: ByteArray) = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).getShort(32).toInt()
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    fun findLifx(more: List<String>): List<Lamp> {
        val found = LinkedHashMap<String, Lamp>()
        shout(LIFX, lifx(2, ByteArray(8), all = true), more) { host, b ->
            if (type(b) != 3) return@shout
            val id = b.copyOfRange(8, 14).joinToString("") { "%02x".format(it) }
            found.getOrPut(id) { Lamp(Lamp.Kind.Lifx, host, id, "Light ${found.size + 1}") }
        }
        return found.values.map { l ->
            var name = ""
            tell(l.host, LIFX, lifx(23, hex(l.id), all = false)) { b -> (type(b) == 25).also { if (it) name = String(b, 36, 32).trimEnd('\u0000', ' ') } }
            if (name.isBlank()) l else l.copy(name = name)
        }
    }

    fun lifx(host: String, id: String, on: Boolean, percent: Int?): Boolean {
        fun ack(b: ByteArray) = type(b) == 45
        if (percent != null && !tell(host, LIFX, lifx(119, hex(id), false, ByteBuffer.allocate(25).order(ByteOrder.LITTLE_ENDIAN).put(0).put(0).putShort(0).putShort(0)
                .putShort((percent * 65535 / 100).toShort()).putShort(3500).putInt(300).putFloat(1f).putShort(0).put(0).put(0).put(0).put(1).put(0).array(), 2), ::ack)) return false
        return tell(host, LIFX, lifx(117, hex(id), false, ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN).putShort(if (on) -1 else 0).putInt(300).array(), 3), ::ack)
    }

    // ---------- TP-Link Kasa ----------

    fun kasaCode(b: ByteArray, back: Boolean = false): ByteArray { var k = 171; return ByteArray(b.size) { i -> val c = b[i].toInt() and 255; val r = c xor k; k = if (back) c else r; r.toByte() } }

    fun findKasa(more: List<String>): List<Lamp> {
        val found = LinkedHashMap<String, Lamp>()
        shout(KASA, kasaCode("""{"system":{"get_sysinfo":{}}}""".toByteArray()), more) { host, b ->
            val s = JSONObject(String(kasaCode(b, back = true))).getJSONObject("system").getJSONObject("get_sysinfo")
            found.getOrPut(s.getString("deviceId")) { Lamp(Lamp.Kind.Kasa, host, s.getString("deviceId"), s.optString("alias").ifBlank { "Plug ${found.size + 1}" }, light = s.has("light_state")) }
        }
        return found.values.toList()
    }

    fun kasa(host: String, light: Boolean, on: Boolean, percent: Int?): Boolean = Socket().use { s ->
        val n = if (on) 1 else 0
        val ask = if (light) """{"smartlife.iot.smartbulb.lightingservice":{"transition_light_state":{"on_off":$n${percent?.let { ",\"brightness\":$it" } ?: ""}}}}""" else """{"system":{"set_relay_state":{"state":$n}}}"""
        s.connect(InetSocketAddress(host, KASA), 3_000); s.soTimeout = 4_000
        val b = kasaCode(ask.toByteArray())
        s.getOutputStream().apply { write(ByteBuffer.allocate(4).putInt(b.size).array() + b); flush() }
        val from = DataInputStream(s.getInputStream())
        val size = from.readInt()
        if (size !in 2..65_536) return false
        Regex("\"err_code\":(-?\\d+)").find(String(kasaCode(ByteArray(size).also(from::readFully), back = true)))?.groupValues?.get(1) == "0"
    }

    // ---------- plain web requests to something at home ----------

    /** Android only allows these over https, but what stands in a cupboard at home has no certificate. So it's done by hand, and only to private addresses. */
    fun local(host: String, port: Int, method: String, path: String, body: String? = null, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val to = InetAddress.getByName(host)
        if (!to.isSiteLocalAddress && !to.isLoopbackAddress && !to.isLinkLocalAddress) throw IOException("that address isn't on your own Wi-Fi")
        return Socket().use { s ->
            s.connect(InetSocketAddress(to, port), 4_000); s.soTimeout = 8_000
            val b = body?.toByteArray() ?: ByteArray(0)
            s.getOutputStream().apply {
                write(("$method $path HTTP/1.0\r\nHost: $host\r\nConnection: close\r\nContent-Type: application/json\r\nContent-Length: ${b.size}\r\n" + headers.map { "${it.key}: ${it.value}\r\n" }.joinToString("") + "\r\n").toByteArray() + b); flush()
            }
            val all = String(s.getInputStream().readBytes())
            (all.substringAfter(' ').substringBefore(' ').toIntOrNull() ?: throw IOException("no web answer")) to all.substringAfter("\r\n\r\n", "")
        }
    }

    // ---------- Philips Hue ----------

    fun hueBridges(): List<String> = web.newCall(Request.Builder().url("https://discovery.meethue.com/").build()).execute().use { r ->
        val a = runCatching { JSONArray(r.body?.string().orEmpty()) }.getOrNull() ?: return emptyList()
        (0 until a.length()).map { a.getJSONObject(it).getString("internalipaddress") }
    }

    /** Null until the round button on the bridge has been pressed. */
    fun hueKey(host: String, port: Int = 80): String? = JSONArray(local(host, port, "POST", "/api", """{"devicetype":"kish#phone"}""").second).optJSONObject(0)?.optJSONObject("success")?.optString("username")

    fun hueLights(host: String, key: String, port: Int = 80): List<Lamp> {
        val o = JSONObject(local(host, port, "GET", "/api/$key/lights").second)
        return o.keys().asSequence().map { id -> o.getJSONObject(id).let { Lamp(Lamp.Kind.Hue, host, id, it.optString("name", "Light $id"), light = "plug" !in it.optString("type").lowercase()) } }.toList()
    }

    fun hue(host: String, key: String, id: String, on: Boolean, percent: Int?, port: Int = 80): Boolean =
        "\"error\"" !in local(host, port, "PUT", "/api/$key/lights/$id/state", JSONObject().put("on", on).apply { if (percent != null) put("bri", (percent * 254 / 100).coerceAtLeast(1)) }.toString()).also { if (it.first != 200) return false }.second

    // ---------- Home Assistant ----------

    fun homeAddress(raw: String): String {
        val t = raw.trim().trimEnd('/')
        val u = URI(if ("://" in t) t else "http://$t")
        return "${u.scheme}://${u.host ?: throw IOException("that isn't an address")}" + if (u.port > 0) ":${u.port}" else if (u.scheme == "http") ":8123" else ""
    }

    private fun home(address: String, token: String, path: String, body: String?): String {
        val u = URI(address)
        val (code, text) = if (u.scheme == "http") local(u.host, u.port, if (body == null) "GET" else "POST", path, body, mapOf("Authorization" to "Bearer $token"))
            else web.newCall(Request.Builder().url(address + path).header("Authorization", "Bearer $token").apply { if (body != null) post(body.toRequestBody("application/json".toMediaType())) }.build()).execute().use { it.code to it.body?.string().orEmpty() }
        if (code == 401) throw IOException("it didn't accept the token.")
        if (code != 200 && code != 201) throw IOException("error $code.")
        return text
    }

    fun homeLamps(address: String, token: String): List<Lamp> {
        val a = JSONArray(home(address, token, "/api/states", null))
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { it.getString("entity_id").substringBefore('.') in listOf("light", "switch", "fan") && it.optString("state") != "unavailable" }
            .map { Lamp(Lamp.Kind.Home, "", it.getString("entity_id"), it.optJSONObject("attributes")?.optString("friendly_name").orEmpty().ifBlank { it.getString("entity_id").substringAfter('.').replace('_', ' ') }, it.getString("entity_id").startsWith("light.")) }
    }

    fun home(address: String, token: String, id: String, on: Boolean, percent: Int?): Boolean {
        home(address, token, "/api/services/${if (percent != null) "light" else "homeassistant"}/turn_${if (on) "on" else "off"}", JSONObject().put("entity_id", id).apply { if (percent != null) put("brightness_pct", percent) }.toString())
        return true
    }
}
