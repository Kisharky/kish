package app.hermesglasses

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class MemoryFact(val id: String, val text: String)
data class ModelGroup(val provider: String, val name: String, val models: List<String>)
data class AiModels(val voice: String, val voiceReady: Boolean, val thinking: String, val provider: String?)

class HermesError(message: String, val status: Int = 0) : Exception(message)

/** Where the address and sign-in are kept. */
interface Store {
    operator fun get(name: String): String?
    operator fun set(name: String, value: String?)
}

/** Waits for the browser to come back to [server] on this phone with the one-time code, and shows it a page that says [done]. */
internal fun awaitCode(server: ServerSocket, state: String, path: String, done: String): String {
    val deadline = System.currentTimeMillis() + 5 * 60_000
    while (true) {
        val left = deadline - System.currentTimeMillis()
        if (left <= 0) throw HermesError("Sign-in took too long. Please try again.")
        server.soTimeout = left.toInt()
        val socket = try { server.accept() } catch (e: SocketTimeoutException) { continue } catch (e: IOException) {
            throw if (server.isClosed) CancellationException("Sign-in was cancelled") else HermesError("Sign-in was interrupted. Please try again.")
        }
        val code = socket.use {
            it.soTimeout = 5_000
            val line = runCatching { it.getInputStream().bufferedReader().readLine() }.getOrNull().orEmpty()
            val uri = ("http://127.0.0.1" + line.split(" ").getOrElse(1) { "/" }).toHttpUrlOrNull()
            val good = uri?.encodedPath == path && uri.queryParameter("state") == state
            val found = if (good) uri?.queryParameter("code") else null
            val html = if (good) DONE_PAGE.replace("DONE", if (found != null) done else "That was turned down") else "<p>Nothing here.</p>"
            val bytes = html.toByteArray()
            runCatching {
                it.getOutputStream().apply {
                    write(("HTTP/1.1 ${if (good) "200 OK" else "404 Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\n" +
                        "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray())
                    write(bytes)
                    flush()
                }
            }
            if (good && found == null) throw HermesError("The sign-in was turned down.")
            found
        }
        if (code != null) return code
    }
}

private const val DONE_PAGE = "<!doctype html><meta name=viewport content='width=device-width'><body style='font:18px sans-serif;" +
    "background:#101425;color:#fff;text-align:center;padding-top:20vh'><h2>DONE</h2>" +
    "<p><a style='color:#8fb4ff' href='hermesglasses://open'>Back to the app</a></p>"

/** Talks to the user's own Hermes: signs in, opens voice calls and asks questions. */
class HermesClient(private val store: Store, private val log: (String) -> Unit) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(50, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS).followRedirects(false).build()
    private val refreshing = Mutex()
    private val tidying = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var address: String
        get() = store["address"].orEmpty()
        set(value) { store["address"] = normalise(value) }

    val signedIn get() = store["refresh"] != null && address.isNotEmpty()

    fun signOut() = listOf("access", "refresh", "expires", "provider", "chat", "chat_size", "apps_chat", "apps_chat_size").forEach { store[it] = null }

    // --- Sign-in: system browser + a one-time code sent to this phone only (RFC 8252 + PKCE) ---

    /** Runs a whole sign-in. [open] shows the page in the browser; the password is only ever typed there. */
    @OptIn(InternalCoroutinesApi::class)
    suspend fun signIn(open: (String) -> Unit) {
        wake()
        val verifier = random(48)
        val state = random(24)
        val challenge = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        val server = withContext(Dispatchers.IO) { ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")) }
        // Closing the server also stops the wait when the user gives up.
        val stop = currentCoroutineContext()[Job]?.invokeOnCompletion(onCancelling = true) { runCatching { server.close() } }
        try {
            val page = "$address/auth/native/authorize".toHttpUrl().newBuilder()
                .addQueryParameter("code_challenge", challenge)
                .addQueryParameter("code_challenge_method", "S256")
                .addQueryParameter("redirect_uri", "http://127.0.0.1:${server.localPort}/callback")
                .addQueryParameter("state", state).build()
            open(page.toString())
            withContext(Dispatchers.IO) {
                val code = awaitCode(server, state, "/callback", "You're signed in")
                val body = JSONObject().put("code", code).put("code_verifier", verifier)
                saveTokens(json(send(request("/auth/native/token").post(body.body()).build())))
            }
        } finally {
            stop?.dispose()
            runCatching { server.close() }
        }
        log("Signed in")
    }

    private fun saveTokens(t: JSONObject) {
        store["access"] = t.getString("access_token")
        store["refresh"] = t.getString("refresh_token")
        store["expires"] = t.optLong("expires_at").toString()
        store["provider"] = t.optString("provider")
    }

    private suspend fun accessToken(force: Boolean = false): String = refreshing.withLock {
        val now = System.currentTimeMillis() / 1000
        val expires = store["expires"]?.toLongOrNull() ?: 0
        store["access"]?.takeIf { !force && expires - now > 60 }?.let { return it }
        val refresh = store["refresh"] ?: throw HermesError("Please sign in first.")
        val body = JSONObject().put("refresh_token", refresh).put("provider", store["provider"].orEmpty())
        val r = send(request("/auth/native/refresh").post(body.body()).build())
        if (r.code == 401 || r.code == 400) {
            r.close()
            signOut()
            throw HermesError("Your sign-in ended. Please sign in again.")
        }
        saveTokens(json(r))
        store["access"]!!
    }

    // --- Requests ---

    /** Hermes Cloud sleeps when idle; the first requests wake it. Waits until Hermes itself answers. */
    suspend fun wake() = withContext(Dispatchers.IO) {
        if (address.isEmpty()) throw HermesError("Enter your Hermes address first.")
        val started = System.currentTimeMillis()
        var told = false
        while (true) {
            val up = isUp()
            if (up) return@withContext
            if (System.currentTimeMillis() - started > WAKE_MS) throw HermesError("Hermes didn't answer. Check the address and your internet.")
            if (!told) { log("Waking Hermes…"); told = true }
            delay(3_000)
        }
    }

    /** A connection kept from earlier can be dead without either side knowing, so a second one is opened when the first takes long. */
    private suspend fun isUp(): Boolean {
        var twice = false
        val up = coroutineScope {
            val answers = Channel<Boolean>(2)
            fun ask(client: OkHttpClient) = client.newCall(request("/api/status").build()).also { call ->
                launch(Dispatchers.IO) { answers.trySend(try { call.execute().use { it.code < 500 && isJson(it) } } catch (e: IOException) { false }) }
            }
            val first = ask(http)
            var second: Call? = null
            try {
                withTimeoutOrNull(2_000) { answers.receive() } ?: run {
                    twice = true
                    second = ask(http.newBuilder().connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS)).build())
                    answers.receive() || answers.receive()
                }
            } finally { first.cancel(); second?.cancel() }
        }
        if (twice) { http.connectionPool.evictAll(); Diag.log("Hermes was slow to answer, so Kish opened a new connection") } // the call itself shouldn't wait for the dead one again
        return up
    }

    /** What Hermes remembers, newest last. */
    suspend fun memories(): List<MemoryFact> {
        val graph = authed("/api/learning/graph", null, "GET")
        val nodes = graph.optJSONArray("nodes") ?: JSONArray()
        val ids = (0 until nodes.length()).map { nodes.getJSONObject(it) }.filter { it.optString("kind") == "memory" }.map { it.getString("id") }
        val cards = graph.optJSONArray("memory") ?: JSONArray()
        return ids.mapIndexedNotNull { i, id ->
            val card = cards.optJSONObject(i) ?: return@mapIndexedNotNull null
            card.optString("body").ifBlank { card.optString("title") }.trim().takeIf { it.isNotEmpty() }?.let { MemoryFact(id, it) }
        }
    }

    suspend fun forgetMemory(id: String) { authed("/api/learning/node", JSONObject().put("id", id), "DELETE") }

    suspend fun correctMemory(id: String, text: String) { authed("/api/learning/node", JSONObject().put("id", id).put("content", text), "PUT") }

    /** Hermes itself decides how to word and file a memory, so this goes through a chat. */
    suspend fun remember(text: String) {
        val chat = openChat()
        try { chat.ask("Save this to your memory about me, using your memory tool: $text", "") } finally { chat.close() }
    }

    /** The accounts this Hermes is signed in to, each with the models it offers. */
    suspend fun choices(): List<ModelGroup> {
        val rows = authed("/api/model/options?explicit_only=true", null, "GET").optJSONArray("providers") ?: return emptyList()
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.mapNotNull { row ->
            val list = row.optJSONArray("models") ?: return@mapNotNull null
            val ids = (0 until list.length()).mapNotNull { i -> (list.get(i) as? String) ?: list.optJSONObject(i)?.let { it.optString("id").ifEmpty { it.optString("name") } } }
            ModelGroup(row.optString("slug"), row.optString("name").ifEmpty { row.optString("slug") }, ids.filter { it.isNotEmpty() }).takeIf { it.models.isNotEmpty() }
        }
    }

    suspend fun models(): AiModels {
        val voice = authed("/api/audio/voice-live/status", null, "GET")
        val live = voice.optJSONObject("engines")?.optJSONObject("gpt-live")
        val thinking = runCatching { authed("/api/model/info", null, "GET") }.getOrNull()
        return AiModels(live?.optString("model").orEmpty().ifBlank { "GPT-Live" }, live?.optBoolean("available") == true,
            thinking?.optString("model").orEmpty().substringAfterLast('/').ifBlank { "Not set" }, thinking?.optString("provider").orEmpty().ifBlank { null })
    }

    private suspend fun authed(path: String, body: JSONObject?, method: String = "POST", client: OkHttpClient = http): JSONObject = withContext(Dispatchers.IO) {
        fun call(token: String) = send(request(path).header("Authorization", "Bearer $token").method(method, body?.body()).build(), client)
        var r = call(accessToken())
        if (r.code == 401) {
            r.close()
            r = call(accessToken(force = true))
        }
        json(r)
    }

    /** Hands the phone's WebRTC offer to Hermes, which opens the GPT-Live call and returns the answer. */
    suspend fun openVoiceCall(sdp: String, briefing: String = "", earlier: String = ""): JSONObject {
        fun body(history: JSONArray) = JSONObject().put("engine", "gpt-live").put("sdp", sdp).put("history", history)
        if (briefing.isBlank()) return authed(VOICE, body(JSONArray()))
        fun note(text: String) = JSONArray().put(JSONObject().put("type", "message").put("role", "developer")
            .put("content", JSONArray().put(JSONObject().put("type", "input_text").put("text", text))))
        if (earlier.isNotBlank()) try {
            return authed(VOICE, body(note("$briefing\n$earlier")))
        } catch (e: HermesError) {
            if (e.status !in listOf(400, 422, 502)) throw e
            Diag.log("the voice didn't take the earlier conversation: ${e.status}")
        }
        return try {
            authed(VOICE, body(note(briefing)))
        } catch (e: HermesError) {
            if (e.status !in listOf(400, 422, 502)) throw e
            log("The voice didn't take this app's instructions; starting without them.")
            authed(VOICE, body(JSONArray()))
        }
    }

    /** What is said in a recording, by the speech-to-text of the user's own Hermes. Empty when there are no words in it. */
    suspend fun transcribe(sound: ByteArray, type: String): String = withContext(Dispatchers.IO) {
        val slow = http.newBuilder().readTimeout(5, TimeUnit.MINUTES).writeTimeout(3, TimeUnit.MINUTES).build()
        authed("/api/audio/transcribe", JSONObject().put("data_url", "data:$type;base64,${Base64.getEncoder().encodeToString(sound)}").put("mime_type", type), client = slow).optString("transcript").trim()
    }

    suspend fun releaseVoiceCall(id: String) {
        authed("/api/audio/voice-live/release", JSONObject().put("engine", "gpt-live").put("release_id", id))
    }

    /**
     * The one chat that everything the user says goes into, on the glasses and on the watch, so that Hermes can be asked about it later.
     * It's called Kish, and it's the same one every time. [model]: "provider|model", or empty for Hermes's own choice.
     */
    suspend fun openMainChat(model: String = ""): HermesChat = open(model, HermesChat.Kind.Main)

    /** Another lasting chat, for the user's own apps: Gmail, Calendar and whatever else they connected in Hermes. */
    suspend fun openAppsChat(model: String = ""): HermesChat = open(model, HermesChat.Kind.Apps)

    /** What Hermes asks about before it does it: tool names, each "ask". Adds to what is there and leaves the rest alone. */
    suspend fun askFirst(rules: Collection<String>) {
        authed("/api/config", JSONObject().put("config", JSONObject().put("approvals", JSONObject().put("tools", JSONObject(rules.associateWith { "ask" })))), "PUT")
        val now = authed("/api/config", null, "GET").optJSONObject("approvals")?.optJSONObject("tools")
        if (rules.any { now?.optString(it) !in listOf("ask", "deny") }) throw HermesError("Hermes didn't keep the rule that it asks you first.")
    }

    /** Puts a chat away. When the main one has grown long, Hermes shortens what it re-reads each time, so answers stay quick. */
    fun leave(chat: HermesChat) {
        tidying.launch {
            try {
                if (chat.lasting && !chat.closed) chat.shorten()
            } catch (e: Exception) {
                log("Tidying the chat: ${e.message}")
            } finally {
                chat.close()
            }
        }
    }

    /** A separate chat for something done in the background, kept out of the list of chats. */
    suspend fun openChat(model: String = ""): HermesChat = open(model, HermesChat.Kind.Aside)

    private suspend fun open(model: String, kind: HermesChat.Kind): HermesChat {
        val ticket = authed("/api/auth/ws-ticket", JSONObject()).getString("ticket")
        return HermesChat(http, "$address/api/ws".toHttpUrl().newBuilder().addQueryParameter("ticket", ticket).build().toString(), store, model, kind).also { it.start() }
    }

    private fun request(path: String) = Request.Builder().url(address + path).header("Accept", "application/json")

    private fun send(r: Request, client: OkHttpClient = http): Response = try { client.newCall(r).execute() } catch (e: IOException) {
        throw HermesError("Can't reach Hermes: ${e.message ?: e.javaClass.simpleName}")
    }

    private fun json(r: Response): JSONObject = r.use {
        val text = it.body?.string().orEmpty()
        val parsed = runCatching { JSONObject(text) }.getOrNull()
        if (it.isSuccessful && parsed != null) return parsed
        val detail = parsed?.opt("detail")
        val why = (detail as? JSONObject)?.optString("message") ?: (detail as? String)
        throw HermesError(why?.takeIf { w -> w.isNotBlank() } ?: "Hermes answered with error ${it.code}.", it.code)
    }

    private fun isJson(r: Response) = r.header("Content-Type").orEmpty().contains("json")
    private fun JSONObject.body() = toString().toRequestBody("application/json".toMediaType())
    private fun random(n: Int) = base64Url(ByteArray(n).also { SecureRandom().nextBytes(it) })
    private fun base64Url(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)

    companion object {
        private const val WAKE_MS = 120_000L
        private const val VOICE = "/api/audio/voice-live/session"

        /** Only https, so the sign-in and voice never travel unprotected. */
        fun normalise(raw: String): String {
            if (BuildConfig.DEBUG && raw.trim().startsWith("http://10.0.2.2")) return raw.trim() // the emulator tests' own computer; never in the real app
            val host = raw.trim().removePrefix("https://").removePrefix("http://").substringBefore("/").substringBefore("#").trim()
            return when {
                host.isEmpty() -> ""
                // Just the agent's name from the Hermes Cloud address is enough.
                "." !in host -> "https://$host.agents.nousresearch.com"
                else -> "https://$host"
            }
        }
    }
}

/** Something Hermes wants to do in one of the user's apps, and waits for: [tool] with exactly these [details]. */
data class Approval(val prompt: String, val generation: Int, val admission: String, val tool: String, val details: JSONObject?, val raw: String)

/** What came of a question: an answer, or something that needs a yes first. */
sealed interface Turn {
    data class Said(val text: String) : Turn
    data class Asks(val what: Approval) : Turn
}

/** An app connected in Hermes, by the name Hermes uses for it. */
data class Connected(val slug: String, val works: Boolean)

/**
 * One Hermes conversation. It can use web search, its own memory and what was said in earlier chats: no files, commands or messages.
 * The one for the user's apps can use those, and nothing on the web: what a stranger wrote in an email can't make it carry anything away.
 */
class HermesChat(private val http: OkHttpClient, private val url: String, private val store: Store, private val model: String, private val kind: Kind) {
    /** [key]: where its id is kept, for one that is picked up again every time. */
    enum class Kind(val tools: List<String>, val key: String?, val names: List<String>) {
        Main(listOf("web", "memory", "session_search"), "chat", listOf("Kish", "Kish glasses")),
        Aside(listOf("web", "memory", "session_search"), null, emptyList()),
        Apps(listOf("session_search", "connections"), "apps_chat", listOf("Kish apps", "Kish, your apps")),
    }
    val lasting get() = kind.key != null
    private val size get() = "${kind.key}_size"
    private val ids = AtomicInteger()
    private val replies = ConcurrentHashMap<Int, CompletableDeferred<JSONObject>>()
    private val turns = ConcurrentHashMap<String, CompletableDeferred<String>>()
    private val done = ConcurrentHashMap<String, String>() // answers that arrived before their receipt
    private lateinit var socket: WebSocket
    private lateinit var session: String
    private val asks = Channel<Approval>(Channel.UNLIMITED)
    private val refused = HashSet<String>()
    private val calls = ArrayDeque<Pair<String, JSONObject>>() // the last things it began to do, in full
    /** What an id in the user's apps stands for, from what those apps answered: "Dentist, Mon 28 Dec". */
    private val names = LinkedHashMap<String, String>()
    @Volatile var closed = false
        private set

    suspend fun start() {
        val ready = CompletableDeferred<Unit>()
        socket = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { ready.complete(Unit) }
            override fun onMessage(webSocket: WebSocket, text: String) { runCatching { receive(JSONObject(text)) } }
            // Hermes hanging up only counts as closed once this side answers, which would otherwise take a failed ping.
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                fail("Hermes closed the connection.")
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = fail("Hermes closed the connection.")
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                ready.completeExceptionally(HermesError("Can't open a Hermes chat: ${response?.code ?: t.message}"))
                fail("The connection to Hermes dropped.")
            }
        })
        withTimeoutOrNull(30_000) { ready.await() } ?: run { close(); throw HermesError("Hermes took too long to open a chat.") }
        if (lasting) pickUp() else session = create { put("hidden", true) }.getString("session_id")
    }

    /** The chat from last time, by its id or else by its name, or a new one. */
    private suspend fun pickUp() {
        store[kind.key!!]?.let { id ->
            try {
                if (use(call("session.resume", JSONObject().put("session_id", id).put("omit_messages", true)))) return
            } catch (e: HermesError) {
                if (closed) throw e // the line dropped; otherwise the chat was deleted
            }
        }
        // Hermes gives back the chat that already has the name, which is what a newly installed Kish needs.
        for (name in kind.names + "${kind.names[0]} ${java.time.LocalDate.now()}") {
            try {
                if (use(create { put("title", name) })) {
                    store[kind.key] = session
                    return
                }
            } catch (e: HermesError) {
                if (closed) throw e
            }
        }
        session = create { }.getString("session_id") // better an answer without a past than none
    }

    private suspend fun create(more: JSONObject.() -> Unit) = call("session.create", JSONObject().put("source", "gui").put("request_id", UUID.randomUUID().toString())
        .put("toolsets", JSONArray(kind.tools)).put("client", JSONObject().put("name", "hermes-glasses").put("version", "2.0.0")).apply(more))

    /** Only a chat with exactly this app's own limits will do: one the user named Kish elsewhere may be able to run commands. */
    private fun use(opened: JSONObject): Boolean {
        val tools = opened.optJSONObject("info")?.optJSONObject("launch_request")?.optJSONArray("toolsets") ?: return false
        if ((0 until tools.length()).map { tools.optString(it) }.toSet() != kind.tools.toSet()) return false
        session = opened.getString("session_id")
        return true
    }

    /** Has Hermes sum up the older part once a lot has been said, so that not everything is read again for every question. */
    suspend fun shorten(after: Int = LONG) {
        if ((store[size]?.toIntOrNull() ?: 0) < after) return
        val now = call("session.resume", JSONObject().put("session_id", session).put("omit_messages", true))
        call("session.mutate", JSONObject().put("session_id", session).put("request_id", UUID.randomUUID().toString()).put("operation", "compress")
            .put("payload", JSONObject()).put("expected_revision", now.getInt("revision")).put("expected_generation", now.getInt("execution_generation")), 170_000)
        store[size] = null
    }

    /** Asks Hermes and returns its spoken-style answer. [shown]: what the chat shows as the user's words, when [text] has instructions around them. [most]: how long it may take. */
    suspend fun ask(text: String, context: String, photo: ByteArray? = null, shown: String = text, most: Long = PATIENCE): String {
        var t = turn(text, context, photo, shown, most)
        while (t is Turn.Asks) t = decide(t.what, yes = false) // only what was asked of the apps may wait for a yes
        return (t as Turn.Said).text
    }

    /** The same, but it can also come back with something that needs a yes. Then nothing happens until [decide]. */
    suspend fun turn(text: String, context: String, photo: ByteArray? = null, shown: String = text, most: Long = PATIENCE): Turn {
        if (closed) throw HermesError("The connection to Hermes dropped.")
        synchronized(calls) { calls.clear() }
        val attached = photo?.let {
            val saved = call("image.attach_bytes", JSONObject().put("session_id", session).put("filename", "glasses.jpg")
                .put("content_base64", Base64.getEncoder().encodeToString(it)))
            JSONArray().put(JSONObject().put("path", saved.getString("path")).put("mime", saved.optString("mime", "image/jpeg")))
        }
        val receipt = call("prompt.submit", JSONObject().put("session_id", session).put("text", shown)
            .put("submission_id", UUID.randomUUID().toString()).put("voice_turn", true).put("surface", "voice-live")
            .apply { if (context.isNotBlank()) put("voice_context", context.takeLast(6_000))
                if (shown != text) put("api_text", text)
                if ("|" in model) put("model_override", JSONObject().put("provider", model.substringBefore("|")).put("model", model.substringAfter("|")))
                if (attached != null) put("attachments", attached) })
        val id = receipt.getString("admission_id")
        return outcome(id, most).also {
            if (lasting) store[size] = ((store[size]?.toIntOrNull() ?: 0) + text.length + ((it as? Turn.Said)?.text?.length ?: 400) + 800).toString()
        }
    }

    /** The user's answer to what Hermes asked, and what came of it. Only ever for this one time, with these exact details. */
    suspend fun decide(a: Approval, yes: Boolean): Turn {
        call("approval.respond", JSONObject().put("session_id", session).put("prompt_id", a.prompt).put("execution_generation", a.generation).put("choice", if (yes) "once" else "deny"))
        return outcome(a.admission)
    }

    /** Turned down, without waiting for what Hermes has to say about it. If it tries again by itself, that's turned down too. */
    suspend fun refuse(a: Approval) {
        synchronized(refused) { refused += a.admission }
        call("approval.respond", JSONObject().put("session_id", session).put("prompt_id", a.prompt).put("execution_generation", a.generation).put("choice", "deny"))
    }

    private suspend fun outcome(id: String, most: Long = PATIENCE): Turn {
        val turn = turns.getOrPut(id) { CompletableDeferred() }
        done.remove(id)?.let { turn.complete(it) }
        var over = true
        try {
            return withTimeout(most) {
                var t: Turn
                do t = select {
                    turn.onAwait { Turn.Said(it) }
                    asks.onReceive { Turn.Asks(it) }
                } while ((t as? Turn.Asks)?.what?.admission.let { it != null && it != id }) // asked elsewhere, and answered there
                over = t is Turn.Said
                t
            }
        } finally { if (over) turns.remove(id) }
    }

    /** The apps the user connected in Hermes. Null when this Hermes has none to offer. */
    suspend fun connected(): List<Connected>? {
        val r = call("connectors.list", JSONObject().put("owner", JSONObject().put("type", "account")))
        if (!r.optBoolean("available")) return null
        val all = r.optJSONArray("connectors") ?: return null
        return (0 until all.length()).map { all.getJSONObject(it) }.filter { it.optBoolean("enabled") && (it.optBoolean("connected") || it.optString("connection_status") in listOf("expired", "revoked", "failed")) }
            .map { Connected(it.getString("connector"), it.optBoolean("connected")) }
    }

    /** Everything [slug] can do that isn't plainly just reading. */
    suspend fun changes(slug: String): List<String> {
        val all = call("connectors.tools", JSONObject().put("slug", slug).put("refresh", false)).getJSONArray("tools")
        return (0 until all.length()).map { all.getJSONObject(it) }.filter { it.optString("facet") != "read" }.map { it.getString("slug") }
    }

    /** What an id in one of the apps stands for, if it came up in this chat. */
    fun nameOf(id: String): String? = synchronized(names) { names[id] }

    fun close() {
        closed = true
        if (::socket.isInitialized) socket.close(1000, null)
    }

    private suspend fun call(method: String, params: JSONObject, patience: Long = 45_000): JSONObject {
        val id = ids.incrementAndGet()
        val reply = CompletableDeferred<JSONObject>()
        replies[id] = reply
        val sent = socket.send(JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", method).put("params", params).toString())
        if (!sent || closed) { // otherwise a dead line would only show after the full wait
            replies.remove(id)
            closed = true
            throw HermesError("The connection to Hermes dropped.")
        }
        val r = try { withTimeoutOrNull(patience) { reply.await() } } finally { replies.remove(id) }
            ?: throw HermesError("Hermes took too long to answer.")
        r.optJSONObject("error")?.let { throw HermesError("Hermes refused $method: ${it.optString("message")}") }
        return r.getJSONObject("result")
    }

    private fun receive(m: JSONObject) {
        if (m.has("method") && m.has("id")) {
            // Hermes is asking for an approval or a secret. This app never grants either.
            socket.send(JSONObject().put("jsonrpc", "2.0").put("id", m.get("id"))
                .put("error", JSONObject().put("code", -32601).put("message", "not supported by this client")).toString())
            return
        }
        if (m.has("id")) {
            replies.remove(m.optInt("id"))?.complete(m)
            return
        }
        val p = m.optJSONObject("params") ?: return
        when (p.optString("type")) {
            "message.complete" -> Unit
            "approval.request" -> return asked(p)
            "connection.request" -> return skip(p)
            "tool.start" -> return began(p.optJSONObject("payload") ?: return)
            "tool.complete" -> return learn(runCatching { JSONObject(p.optJSONObject("payload")!!.getString("result")) }.getOrNull() ?: return)
            else -> return
        }
        val id = p.optString("admission_id")
        val payload = p.optJSONObject("payload")
        val answer = (payload?.opt("text") as? String)?.takeIf { it.isNotBlank() }
            ?: "Sorry, Hermes couldn't answer that."
        val turn = turns[id]
        if (turn != null) turn.complete(answer) else {
            if (done.size > 20) done.clear() // the watch and the glasses share a chat, so each also hears the other's answers
            done[id] = answer
            turns[id]?.let { t -> done.remove(id)?.let(t::complete) }
        }
    }

    private fun fail(why: String) {
        closed = true
        (replies.values).forEach { it.completeExceptionally(HermesError(why)) }
        (turns.values).forEach { it.completeExceptionally(HermesError(why)) }
    }

    /** Hermes stops before it does something in an app. Anything else it might ask for, such as installing something, is refused. */
    private fun asked(p: JSONObject) {
        val o = p.optJSONObject("payload") ?: return
        val raw = o.optString("command")
        val tool = raw.substringBefore(' ')
        val a = Approval(o.optString("prompt_id"), o.optInt("execution_generation"), p.optString("admission_id"), tool, null, raw)
        if (kind == Kind.Apps && tool.startsWith("connectors__") && synchronized(refused) { a.admission !in refused }) {
            // What it shows is cut off when it's long. What it began to do isn't, but that only counts if there's no doubt which one is meant.
            val shown = runCatching { JSONObject(raw.substringAfter(' ')) }.getOrNull()
            val full = synchronized(calls) { calls.filter { it.first == tool }.distinctBy { it.second.toString() }.singleOrNull()?.second }
            asks.trySend(a.copy(details = shown ?: full))
        } else quietly("approval.respond", JSONObject().put("session_id", session).put("prompt_id", a.prompt).put("execution_generation", a.generation).put("choice", "deny"))
    }

    /** Apps are connected in Hermes itself. Without this, Hermes would wait for someone to press Connect. */
    private fun skip(p: JSONObject) {
        val o = p.optJSONObject("payload") ?: return
        val rows = o.optJSONArray("targets") ?: JSONArray()
        quietly("connection.respond", JSONObject().put("owner", JSONObject().put("type", "session").put("session_id", session)).put("op_id", o.optString("op_id"))
            .put("result", JSONObject().put("settled_by", "continue").put("targets", JSONArray((0 until rows.length()).map { JSONObject().put("name", rows.getJSONObject(it).optString("name")).put("status", "skipped") }))))
    }

    private fun quietly(method: String, params: JSONObject) {
        socket.send(JSONObject().put("jsonrpc", "2.0").put("id", ids.incrementAndGet()).put("method", method).put("params", params).toString())
    }

    private fun began(o: JSONObject) {
        val args = o.optJSONObject("args") ?: return
        val all = args.optJSONArray("calls")
        val list = if (all != null) (0 until all.length()).mapNotNull { all.optJSONObject(it) } else listOf(args)
        synchronized(calls) {
            list.forEach { c -> calls.addLast(c.optString("name") to (c.optJSONObject("arguments") ?: runCatching { JSONObject(c.optString("arguments")) }.getOrNull() ?: return@forEach)) }
            while (calls.size > 20) calls.removeFirst()
        }
    }

    /** Remembers what the ids mean: "delete event 7f3k" can't be judged by anyone, "delete Dentist, Monday 3 pm" can. */
    private fun learn(v: Any?, deep: Int = 0) {
        if (deep > 12) return
        when (v) {
            is JSONObject -> {
                val id = listOf("id", "messageId", "threadId", "event_id", "spreadsheetId").firstNotNullOfOrNull { v.optString(it).takeIf { s -> s.length > 4 } }
                val title = listOf("summary", "subject", "title", "name").firstNotNullOfOrNull { v.optString(it).takeIf(String::isNotBlank) }
                if (id != null && title != null) synchronized(names) {
                    val at = v.optJSONObject("start")?.let { s -> s.optString("dateTime").ifEmpty { s.optString("date") } }.orEmpty()
                    val by = v.optString("sender").ifEmpty { v.optString("from") }
                    names[id] = title.take(80) + (if (at.isEmpty()) "" else ", ${AppWords.time(at)}") + (if (by.isEmpty()) "" else ", from ${by.substringBefore(" <").trim('"').take(60)}")
                    while (names.size > 400) names.remove(names.keys.first())
                }
                v.keys().forEach { k -> learn(v.opt(k), deep + 1) }
            }
            is JSONArray -> for (i in 0 until v.length()) learn(v.opt(i), deep + 1)
            is String -> if (v.length > 20 && v[0] in "{[") runCatching { if (v[0] == '{') JSONObject(v) else JSONArray(v) }.getOrNull()?.let { learn(it, deep + 1) }
        }
    }

    private companion object {
        const val LONG = 100_000 // letters, about 50 questions
        const val PATIENCE = 180_000L
    }
}
