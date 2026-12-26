package app.hermesglasses

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Kish's side against small stand-ins that answer the way the makers describe it. */
class LightsTest {
    private val here = "127.0.0.1"
    private val heard = CopyOnWriteArrayList<String>()

    private fun udp(port: Int, answer: (ByteArray) -> ByteArray?): DatagramSocket = DatagramSocket(port, InetAddress.getByName(here)).also { s ->
        thread(isDaemon = true) { runCatching { while (true) { val b = DatagramPacket(ByteArray(2_000), 2_000); s.receive(b); answer(b.data.copyOf(b.length))?.let { s.send(DatagramPacket(it, it.size, b.address, b.port)) } } } }
    }
    private fun web(answer: (String, String) -> Pair<Int, String>): ServerSocket = ServerSocket(0, 5, InetAddress.getByName(here)).also { s ->
        thread(isDaemon = true) { runCatching { while (true) s.accept().use { c ->
            val r = c.getInputStream().bufferedReader(); val first = r.readLine(); var n = 0; var auth = ""
            while (true) { val l = r.readLine(); if (l.isEmpty()) break; if (l.startsWith("Content-Length")) n = l.substringAfter(": ").toInt(); if (l.startsWith("Authorization")) auth = l.substringAfter(": ") }
            val body = CharArray(n).also { var got = 0; while (got < n) got += r.read(it, got, n - got) }.concatToString()
            heard += "$first $auth $body".replace(" HTTP/1.0", "").replace("  ", " ").trim()
            val (code, text) = answer(first, body)
            c.getOutputStream().write("HTTP/1.1 $code X\r\nContent-Type: application/json\r\n\r\n$text".toByteArray())
        } } }
    }

    @Test fun `WiZ lights are found and told`() = udp(Lan.WIZ) { b ->
        val o = JSONObject(String(b)); heard += o.toString()
        (if (o.getString("method") == "getPilot") """{"method":"getPilot","env":"pro","result":{"mac":"a8bb50aabbcc","state":true,"dimming":80}}""" else """{"method":"setPilot","env":"pro","result":{"success":true}}""").toByteArray()
    }.use {
        assertEquals(listOf(Lamp(Lamp.Kind.Wiz, here, "a8bb50aabbcc", "Light 1")), Lan.findWiz(listOf(here)))
        assertTrue(Lan.wiz(here, on = false, percent = null)); assertTrue(Lan.wiz(here, on = true, percent = 5))
        val p = JSONObject(heard.last()).getJSONObject("params"); assertTrue(p.getBoolean("state")); assertEquals("they go no lower than 10", 10, p.getInt("dimming"))
    }

    @Test fun `LIFX lights are found by their own name and told`() = udp(Lan.LIFX) { b ->
        val m = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN); val type = m.getShort(32).toInt(); assertEquals(b.size, m.getShort(0).toInt()); heard += "$type ${b.drop(36)}"
        fun reply(t: Int, more: ByteArray) = ByteBuffer.allocate(36 + more.size).order(ByteOrder.LITTLE_ENDIAN).putShort((36 + more.size).toShort()).putShort(5120).putInt(m.getInt(4)).put(byteArrayOf(-48, 115, -43, 1, 2, 3, 0, 0)).putLong(0).putLong(0).putShort(t.toShort()).putShort(0).put(more).array()
        when (type) { 2 -> reply(3, ByteArray(5)); 23 -> reply(25, "Desk lamp".toByteArray().copyOf(32)); 117, 119 -> reply(45, ByteArray(0)); else -> null }
    }.use {
        assertEquals(listOf(Lamp(Lamp.Kind.Lifx, here, "d073d5010203", "Desk lamp")), Lan.findLifx(listOf(here)))
        assertTrue(Lan.lifx(here, "d073d5010203", on = true, percent = 50)); assertEquals("full power last", "117 [-1, -1, 44, 1, 0, 0]", heard.last())
        assertTrue(heard[heard.size - 2], heard[heard.size - 2].startsWith("119 [0, 0, 0, 0, 0, 0, -1, 127,"))
    }

    @Test fun `Kasa plugs are found by their own name and told`() {
        val info = """{"system":{"get_sysinfo":{"alias":"Coffee machine","deviceId":"80066","relay_state":0,"err_code":0}}}"""
        udp(Lan.KASA) { b -> heard += String(Lan.kasaCode(b, back = true)); Lan.kasaCode(info.toByteArray()) }.use { ServerSocket(Lan.KASA, 5, InetAddress.getByName(here)).use { s ->
            thread(isDaemon = true) { runCatching { while (true) s.accept().use { c ->
                val from = DataInputStream(c.getInputStream()); val b = ByteArray(from.readInt()).also(from::readFully); heard += String(Lan.kasaCode(b, back = true))
                val a = Lan.kasaCode("""{"system":{"set_relay_state":{"err_code":0}}}""".toByteArray()); c.getOutputStream().write(ByteBuffer.allocate(4).putInt(a.size).array() + a)
            } } }
            assertEquals(listOf(Lamp(Lamp.Kind.Kasa, here, "80066", "Coffee machine", light = false)), Lan.findKasa(listOf(here)))
            assertTrue(Lan.kasa(here, light = false, on = true, percent = null)); assertEquals("""{"system":{"set_relay_state":{"state":1}}}""", heard.last())
        } }
    }

    @Test fun `a Hue bridge wants its button pressed first`() {
        var pressed = false
        web { first, _ -> 200 to when {
            first.startsWith("POST /api ") -> if (pressed) """[{"success":{"username":"key1"}}]""" else """[{"error":{"type":101,"description":"link button not pressed"}}]"""
            first.startsWith("GET /api/key1/lights") -> """{"3":{"name":"Bedroom","type":"Extended color light"},"5":{"name":"Heater","type":"On/Off plug-in unit"}}"""
            else -> """[{"success":{"/lights/3/state/on":true}}]"""
        } }.use { s ->
            assertEquals(null, Lan.hueKey(here, s.localPort)); pressed = true; assertEquals("key1", Lan.hueKey(here, s.localPort))
            assertEquals(listOf(Lamp(Lamp.Kind.Hue, here, "3", "Bedroom"), Lamp(Lamp.Kind.Hue, here, "5", "Heater", light = false)), Lan.hueLights(here, "key1", s.localPort).sortedBy { it.id })
            assertTrue(Lan.hue(here, "key1", "3", on = true, percent = 50, port = s.localPort)); assertTrue(heard.last(), heard.last().startsWith("PUT /api/key1/lights/3/state") && "\"bri\":127" in heard.last())
        }
    }

    @Test fun `Home Assistant, for every other brand`() = web { first, _ -> if (first.startsWith("GET /api/states")) 200 to JSONArray(listOf(
        mapOf("entity_id" to "light.bedroom", "state" to "off", "attributes" to mapOf("friendly_name" to "Bedroom light")), mapOf("entity_id" to "switch.fan_plug", "state" to "on", "attributes" to mapOf<String, String>()),
        mapOf("entity_id" to "sensor.heat", "state" to "20"), mapOf("entity_id" to "light.gone", "state" to "unavailable")).map { JSONObject(it) }).toString() else 200 to "[]" }.use { s ->
        val a = Lan.homeAddress("$here:${s.localPort}/")
        assertEquals("http://$here:${s.localPort}", a); assertEquals("http://homeassistant.local:8123", Lan.homeAddress("homeassistant.local")); assertEquals("https://x.ui.nabu.casa", Lan.homeAddress("https://x.ui.nabu.casa/"))
        assertEquals(listOf(Lamp(Lamp.Kind.Home, "", "light.bedroom", "Bedroom light"), Lamp(Lamp.Kind.Home, "", "switch.fan_plug", "fan plug", light = false)), Lan.homeLamps(a, "tok"))
        assertTrue(Lan.home(a, "tok", "light.bedroom", on = true, percent = 40)); assertTrue(heard.last(), heard.last().startsWith("POST /api/services/light/turn_on Bearer tok {") && "\"brightness_pct\":40" in heard.last())
    }

    @Test fun `only things at home are talked to without protection`() { try { Lan.local("8.8.8.8", 80, "GET", "/"); assertFalse("it did", true) } catch (e: java.io.IOException) { assertTrue("your own Wi-Fi" in e.message!!) } }

    @Test fun `the right light, whatever it's called`() {
        val all = listOf(Lamp(Lamp.Kind.Hue, "", "1", "Bedroom lamp"), Lamp(Lamp.Kind.Hue, "", "2", "Kitchen left"), Lamp(Lamp.Kind.Hue, "", "3", "Kitchen right"), Lamp(Lamp.Kind.Kasa, "", "4", "Coffee machine", light = false))
        fun pick(s: String, strict: Boolean = false) = LightWords.pick(s, all, strict).map { it.id }
        assertEquals(listOf("1"), pick("the bedroom light")); assertEquals(listOf("2", "3"), pick("the kitchen lights")); assertEquals(listOf("2"), pick("the left kitchen light")); assertEquals(listOf("1", "2", "3"), pick("the lights"))
        assertEquals(listOf("4"), pick("the plug")); assertEquals(emptyList<String>(), pick("the garage light")); assertEquals(listOf("1"), pick("bedrum lait"))
        assertEquals(listOf("4"), pick("coffee machine", strict = true)); assertEquals(emptyList<String>(), pick("coffee shop music", strict = true)); assertEquals(emptyList<String>(), pick("the notifications", strict = true))
    }
}
