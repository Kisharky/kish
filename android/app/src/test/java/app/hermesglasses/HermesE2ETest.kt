package app.hermesglasses

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/** The app's own client against a real Hermes with a stand-in AI model. tools/e2e/run.sh starts it; skipped otherwise. */
class HermesE2ETest {
    private class Memory : Store {
        val map = ConcurrentHashMap<String, String>()
        override fun get(name: String) = map[name]
        override fun set(name: String, value: String?) { if (value == null) map.remove(name) else map[name] = value }
    }

    private val base = System.getenv("HERMES_E2E").orEmpty()
    private val login = System.getenv("HERMES_E2E_LOGIN").orEmpty()
    private val store = Memory()
    private val hermes = HermesClient(store) { println("app: $it") }

    private fun signedIn(test: suspend () -> Unit) {
        assumeTrue(base.isNotEmpty())
        store["address"] = base
        runBlocking {
            withTimeout(170_000) {
                hermes.signIn { url -> ProcessBuilder("python3", login, url).inheritIO().start() }
                test()
            }
        }
    }

    @Test fun asksInTextAndWithAPhoto() = signedIn {
        val chat = hermes.openChat()
        assertEquals("Stub answer from Hermes.", chat.ask("What's the weather?", "User: hello"))
        val pixel = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==")
        assertEquals("Stub answer from Hermes.", chat.ask("What am I looking at?", "", pixel))
        chat.close()
        try { chat.ask("Still there?", ""); fail("a closed chat answered") } catch (e: HermesError) { assertTrue(e.message!!.contains("dropped")) }
    }

    @Test fun everythingGoesIntoOneChat() = signedIn {
        fun seen() = java.io.File(System.getenv("HERMES_E2E_HOME"), "seen.log").readLines().map { org.json.JSONObject(it) }
        val first = hermes.openMainChat()
        first.ask("[be brief]\n\nRemind me at seven", "", shown = "Remind me at seven")
        first.close()
        val id = store["chat"]!!
        val again = hermes.openMainChat() // the next call, or the watch
        val group = hermes.choices().first { "stub" in it.models }
        again.ask("Did you set it?", "")
        assertEquals("the earlier question and answer come along", 3, seen().last { "Did you set it" in it.getString("user") }.getInt("n"))
        assertEquals(id, store["chat"])
        again.shorten(after = 0)
        assertEquals("Stub answer from Hermes.", again.ask("And now?", ""))
        again.close()
        store["chat"] = null // Kish installed again
        val found = hermes.openMainChat("${group.provider}|stub")
        assertEquals(id, store["chat"])
        assertEquals("Stub answer from Hermes.", found.ask("Still there?", ""))
        found.close()
        store["chat"] = "local-deleted"
        hermes.openMainChat().close()
        assertEquals(id, store["chat"])
        val tools = seen().last().getJSONArray("tools").let { a -> (0 until a.length()).map { a.getString(it) } }
        assertTrue("no commands or files: $tools", tools.none { t -> listOf("terminal", "file", "patch", "execute", "browser", "send", "cron").any { it in t } })
        val apart = hermes.openChat()
        apart.ask("Automatic check", "")
        assertEquals("background work stays out of it", 1, seen().last { "Automatic check" in it.getString("user") }.getInt("n"))
        apart.close()
    }

    private fun appCall(tool: String, more: String = "{}") = "CALL tool_call {\"calls\":[{\"name\":\"connectors__gmail__$tool\",\"arguments\":$more}]}"

    /** Behind Hermes's own connectors stands a pretend Gmail, tools/e2e/google.py, which writes down everything that really reaches it. */
    @Test fun nothingHappensInAnAppBeforeTheYes() = signedIn {
        val log = java.io.File(System.getenv("HERMES_E2E_HOME"), "sent.log").apply { delete() }
        fun reached() = if (log.exists()) log.readLines().map { org.json.JSONObject(it).getString("tool") } else emptyList()
        val chat = hermes.openAppsChat()
        assertEquals(listOf(Connected("gmail", true), Connected("googlecalendar", false)), chat.connected())
        hermes.askFirst(AppWords.rules(mapOf("gmail" to chat.changes("gmail"))))

        assertTrue((chat.turn(appCall("FETCH_EMAILS"), "") as Turn.Said).text.contains("ok"))
        assertEquals("reading doesn't ask", listOf("GMAIL_FETCH_EMAILS"), reached())

        val long = "It's all true. ".repeat(80) // longer than what Hermes shows of it
        for ((name, body) in listOf("SEND_EMAIL" to "See you at 3", "GMAIL_SEND_EMAIL" to long)) {
            val before = reached().size
            val a = chat.turn(appCall(name, org.json.JSONObject().put("recipient_email", "priya@example.com").put("body", body).toString()), "") as Turn.Asks
            assertEquals("nothing yet", before, reached().size)
            val words = AppWords.describe(a.what, chat::nameOf)
            assertEquals("Email to priya@example.com?", words.title); assertEquals("\"${body.trim()}\"", words.words)
            assertTrue(chat.decide(a.what, yes = true) is Turn.Said)
            assertEquals("once, after the yes", before + 1, reached().size)
        }
        for (name in listOf("TRASH_THREAD", "GMAIL_WINK")) { // one that Hermes knows deletes, and one it knows nothing about
            val before = reached().size
            val a = chat.turn(appCall(name), "") as Turn.Asks
            chat.refuse(a.what)
            assertTrue("the chat goes on", (chat.turn("Hello again", "") as Turn.Said).text.isNotEmpty())
            assertEquals("not after a no", before, reached().size)
        }
        chat.close()

        // The other chats can't reach the apps at all.
        val other = hermes.openChat()
        val before = reached().size
        other.ask(appCall("FETCH_EMAILS"), "")
        assertEquals(before, reached().size)
        other.close()
        val id = store["apps_chat"]!!
        hermes.openAppsChat().close()
        assertEquals("the same one every time", id, store["apps_chat"])
        val seen = java.io.File(System.getenv("HERMES_E2E_HOME"), "seen.log").readLines().map { org.json.JSONObject(it) }.last { "Hello again" in it.getString("user") }.getJSONArray("tools").toString()
        assertTrue("the apps' chat has no web and no files: $seen", listOf("web", "terminal", "file", "browser", "execute").none { it in seen })
    }

    @Test fun writesDownWhatWasSaid() = signedIn {
        // Three seconds of silence as a sound file. The stand-in speech-to-text only answers if the file arrives whole.
        val wav = java.nio.ByteBuffer.allocate(44 + 96_000).order(java.nio.ByteOrder.LITTLE_ENDIAN).put("RIFF".toByteArray()).putInt(36 + 96_000).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(16_000).putInt(32_000).putShort(2).putShort(16).put("data".toByteArray()).putInt(96_000).array()
        val said = hermes.transcribe(wav, "audio/wav")
        assertEquals("So the stocktake is on Friday at nine. Please count aisle four by Thursday.", said)
        val chat = hermes.openChat()
        val answer = try { chat.ask(NoteWords.ask(said, Note("x", 0, 60), Language.English), "", shown = "Notes") } finally { chat.close() }
        assertEquals("Stub answer from Hermes.", NoteWords.read(answer, Note("x", 0, 60)).summary)
        try { hermes.transcribe("not a sound".toByteArray(), "audio/mp4"); fail("nonsense was written down") } catch (e: HermesError) { println("refused with ${e.status}: ${e.message}"); assertTrue(e.status in 400..599) }
    }

    @Test fun renewsAnExpiredSignInOnceEvenWhenAskedTwiceAtOnce() = signedIn {
        val old = store["access"]
        store["expires"] = "1"
        val chats = coroutineScope { List(3) { async { hermes.openChat() } }.awaitAll() }
        assertNotEquals(old, store["access"])
        assertTrue(hermes.signedIn)
        chats.forEach { it.close() }
    }

    @Test fun recoversFromARefusedToken() = signedIn {
        store["access"] = "not-a-token"
        hermes.openChat().close()
        assertTrue(hermes.signedIn)
    }

    @Test fun asksForANewSignInWhenItEnded() = signedIn {
        store["access"] = "x"
        store["refresh"] = "y"
        try { hermes.openChat(); fail("opened without a sign-in") } catch (e: HermesError) { assertTrue(e.message, e.message!!.contains("sign in again")) }
        assertEquals(false, hermes.signedIn)
    }

    @Test fun explainsAMissingVoiceAccount() = signedIn {
        try { hermes.openVoiceCall("v=0\r\n", "Keep it short."); fail("no voice account, yet a call opened") }
        catch (e: HermesError) { println("voice without an account: ${e.status} ${e.message}"); assertTrue(e.status in 400..599) }
    }

    @Test fun listsCorrectsAndForgetsMemories() = signedIn {
        val file = java.io.File(System.getenv("HERMES_E2E_HOME"), "memories/USER.md")
        file.parentFile!!.mkdirs()
        file.writeText("Likes filter coffee\n§\nPlays cricket on weekends")
        assertEquals(listOf("Likes filter coffee", "Plays cricket on weekends"), hermes.memories().map { it.text })
        hermes.correctMemory(hermes.memories()[0].id, "Likes strong filter coffee")
        hermes.forgetMemory(hermes.memories()[1].id)
        assertEquals(listOf("Likes strong filter coffee"), hermes.memories().map { it.text })
        assertEquals("stub", hermes.models().thinking)
        assertEquals(true, hermes.models().voiceReady) // the test account may use it, though nobody answers there
        val group = hermes.choices().also { println("models: $it") }.first { "stub" in it.models }
        val chat = hermes.openChat("${group.provider}|stub")
        assertEquals("Stub answer from Hermes.", chat.ask("Hello", ""))
        chat.close()
    }

    @Test fun signInCanBeCancelled() {
        assumeTrue(base.isNotEmpty())
        store["address"] = base
        runBlocking {
            withTimeout(20_000) {
                val job = launch { try { hermes.signIn { } } catch (e: CancellationException) { throw e } }
                delay(2_000)
                job.cancel()
                job.join()
            }
        }
        assertEquals(false, hermes.signedIn)
    }

    @Test fun addresses() {
        assertEquals("https://my-agent.agents.nousresearch.com", HermesClient.normalise(" my-agent "))
        assertEquals("https://my-agent.agents.nousresearch.com", HermesClient.normalise("https://my-agent.agents.nousresearch.com/chat#x"))
        assertEquals("https://hermes.example.org", HermesClient.normalise("http://hermes.example.org"))
        assertEquals("", HermesClient.normalise("  "))
    }
}
