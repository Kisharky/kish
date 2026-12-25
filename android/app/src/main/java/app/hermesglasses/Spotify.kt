package app.hermesglasses

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.BindException
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit

/** [message] is for the user's ears. */
class SpotifyError(message: String, val status: Int = 0, val reason: String = "") : Exception(message)

/** A song, artist, album, playlist or show. [album]: where a song is from, which is also how it's played. */
data class Tune(val uri: String, val name: String, val by: String = "", val album: String = "") {
    val spoken get() = if (by.isEmpty()) name else "$name by $by"
}

/** Something that plays Spotify: this phone, a laptop, a speaker, a TV. */
data class Player(val id: String, val name: String, val type: String, val active: Boolean)

/** What Spotify was last playing. [at]: when that last changed. */
data class Playing(val tune: Tune, val on: Boolean, val at: Long)

/**
 * The user's own Spotify, straight from the phone. Spotify wants everyone to make their own key (a Client ID) for this. The sign-in
 * is the same kind as for Hermes: in the browser, with a one-time code that only ever reaches this phone. What's in their library stays here:
 * Spotify doesn't allow it to be given to an AI, so Hermes only ever suggests songs and never sees what they have.
 */
class Spotify(
    private val store: Store, internal var accounts: String = "https://accounts.spotify.com", internal var api: String = "https://api.spotify.com/v1",
    private val http: OkHttpClient = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build(),
) {
    private val refreshing = Mutex()

    val connected get() = store["sp_refresh"] != null
    var clientId: String
        get() = store["sp_client"].orEmpty()
        set(v) { store["sp_client"] = v.trim().ifEmpty { null } }

    private val _changes = MutableStateFlow(0)
    /** Goes up when the sign-in begins or ends, also when Spotify ends it by itself, so that the page follows. */
    val changes: StateFlow<Int> = _changes

    fun disconnect() {
        listOf("sp_access", "sp_refresh", "sp_expires").forEach { store[it] = null }
        _changes.value++
    }

    // ---------- signing in ----------

    @OptIn(InternalCoroutinesApi::class)
    suspend fun connect(open: (String) -> Unit) {
        if (!isClientId(clientId)) throw SpotifyError("That doesn't look like a Client ID. It's 32 letters and numbers.")
        val verifier = random(48)
        val state = random(24)
        val server = withContext(Dispatchers.IO) {
            val here = InetAddress.getByName("127.0.0.1")
            try { ServerSocket(PORT, 4, here) } catch (e: BindException) { ServerSocket(0, 4, here) } // Spotify accepts any port on the phone itself
        }
        val stop = currentCoroutineContext()[Job]?.invokeOnCompletion(onCancelling = true) { runCatching { server.close() } }
        try {
            val back = "http://127.0.0.1:${server.localPort}$PATH"
            open("$accounts/authorize".toHttpUrl().newBuilder().addQueryParameter("client_id", clientId).addQueryParameter("response_type", "code")
                .addQueryParameter("redirect_uri", back).addQueryParameter("code_challenge_method", "S256")
                .addQueryParameter("code_challenge", base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))))
                .addQueryParameter("state", state).addQueryParameter("scope", SCOPES).build().toString())
            withContext(Dispatchers.IO) {
                val code = try { awaitCode(server, state, PATH, "Spotify is connected") } catch (e: HermesError) { throw SpotifyError(e.message!!) }
                save(token(FormBody.Builder().add("grant_type", "authorization_code").add("code", code).add("redirect_uri", back)
                    .add("client_id", clientId).add("code_verifier", verifier).build()))
            }
        } finally {
            stop?.dispose()
            runCatching { server.close() }
        }
    }

    private fun save(t: JSONObject) {
        store["sp_access"] = t.getString("access_token")
        t.optString("refresh_token").takeIf { it.isNotEmpty() }?.let { store["sp_refresh"] = it } // only sent when it changes
        store["sp_expires"] = (System.currentTimeMillis() / 1000 + t.optLong("expires_in", 3600)).toString()
        _changes.value++
    }

    private suspend fun accessToken(force: Boolean = false): String = refreshing.withLock {
        store["sp_access"]?.takeIf { !force && (store["sp_expires"]?.toLongOrNull() ?: 0) - System.currentTimeMillis() / 1000 > 60 }?.let { return it }
        val refresh = store["sp_refresh"] ?: throw SpotifyError("Spotify isn't connected yet. You can do that in Devices.")
        val t = try {
            token(FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", refresh).add("client_id", clientId).build())
        } catch (e: SpotifyError) {
            if (e.reason != "invalid_grant") throw e
            disconnect()
            throw SpotifyError("Your Spotify sign-in ended. Connect it again in Devices.")
        }
        save(t)
        t.getString("access_token")
    }

    private fun token(form: FormBody): JSONObject = send(Request.Builder().url("$accounts/api/token").post(form).build()).let { (status, text, _) ->
        val o = parse(text)
        if (status in 200..299 && o.has("access_token")) o
        else throw SpotifyError("Spotify didn't accept the sign-in: ${o.optString("error_description").ifEmpty { "error $status" }}.", status, o.optString("error"))
    }

    // ---------- asking Spotify ----------

    private data class Answer(val status: Int, val text: String, val wait: Long)

    private fun send(r: Request) = try {
        http.newCall(r).execute().use { Answer(it.code, it.body?.string().orEmpty(), it.header("Retry-After")?.toLongOrNull() ?: 0) }
    } catch (e: IOException) {
        throw SpotifyError("I can't reach Spotify. Is the phone online?")
    }

    private fun parse(text: String) = runCatching { JSONObject(text) }.getOrDefault(JSONObject())

    private suspend fun call(method: String, path: String, vararg query: Pair<String, String?>, body: JSONObject? = null): JSONObject = withContext(Dispatchers.IO) {
        val url = "$api$path".toHttpUrl().newBuilder().apply { query.forEach { (k, v) -> if (v != null) addQueryParameter(k, v) } }.build()
        val what: RequestBody? = body?.toString()?.toRequestBody(JSON) ?: if (method == "GET") null else "".toRequestBody(null)
        var force = false
        repeat(3) { attempt ->
            val (status, text, wait) = send(Request.Builder().url(url).header("Authorization", "Bearer ${accessToken(force)}").method(method, what).build())
            if (status in 200..299) return@withContext parse(text)
            val error = parse(text).optJSONObject("error")
            val reason = error?.optString("reason").orEmpty()
            when {
                status == 401 && !force -> force = true
                status == 429 && reason != "QUOTA_EXCEEDED" && wait in 0..3 && attempt < 2 -> delay(maxOf(wait, 1) * 1_000)
                else -> { Diag.log("spotify: $method $path $status $reason"); throw SpotifyError(explain(status, reason, error?.optString("message").orEmpty()), status, reason) }
            }
        }
        throw SpotifyError("Spotify didn't answer. Try again in a moment.")
    }

    /** The first few of each kind for some words. Spotify leaves gaps in the lists of playlists. */
    suspend fun search(words: String, vararg kinds: String, limit: Int = 5): Map<String, List<Tune>> {
        val found = call("GET", "/search", "q" to words, "type" to kinds.joinToString(","), "limit" to "$limit")
        return kinds.associateWith { k -> list(found.optJSONObject("${k}s")).mapNotNull(::tune) }
    }

    suspend fun players(): List<Player> = objects(call("GET", "/me/player/devices").optJSONArray("devices"))
        .filter { !it.optBoolean("is_restricted") && !it.isNull("id") }.map { Player(it.getString("id"), it.optString("name"), it.optString("type"), it.optBoolean("is_active")) }

    /** Null when nothing has played for a while. */
    suspend fun playing(): Playing? {
        val o = call("GET", "/me/player")
        return o.optJSONObject("item")?.let(::tune)?.let { Playing(it, o.optBoolean("is_playing"), o.optLong("timestamp")) }
    }

    /**
     * Songs are played from inside their album, with the others lined up behind: some Spotify apps ignore a bare list of songs.
     * [from]: a playlist, album or artist to play as a whole.
     */
    suspend fun play(player: String, from: Tune? = null, songs: List<Tune> = emptyList()) {
        val first = songs.firstOrNull()
        val body = when {
            from != null -> JSONObject().put("context_uri", from.uri)
            first != null && first.album.isNotEmpty() -> JSONObject().put("context_uri", first.album).put("offset", JSONObject().put("uri", first.uri))
            first != null -> JSONObject().put("uris", JSONArray(songs.map { it.uri }))
            else -> null // carry on where it stopped
        }
        call("PUT", "/me/player/play", "device_id" to player, body = body)
        if (from == null && first?.album?.isNotEmpty() == true) songs.drop(1).forEach { queue(it, player) }
    }

    suspend fun queue(song: Tune, player: String? = null) { call("POST", "/me/player/queue", "uri" to song.uri, "device_id" to player) }
    suspend fun pause() { call("PUT", "/me/player/pause") }
    suspend fun next() { call("POST", "/me/player/next") }
    suspend fun previous() { call("POST", "/me/player/previous") }
    suspend fun shuffle(on: Boolean, player: String? = null) { call("PUT", "/me/player/shuffle", "state" to "$on", "device_id" to player) }
    suspend fun move(player: String) { call("PUT", "/me/player", body = JSONObject().put("device_ids", JSONArray(listOf(player))).put("play", true)) }

    suspend fun like(song: Tune) { call("PUT", "/me/library", "uris" to song.uri) }
    suspend fun unlike(song: Tune) { call("DELETE", "/me/library", "uris" to song.uri) }
    suspend fun liked(): List<Tune> = list(call("GET", "/me/tracks", "limit" to "50")).mapNotNull { it.optJSONObject("track")?.let(::tune) }

    suspend fun playlists(): List<Tune> = list(call("GET", "/me/playlists", "limit" to "50")).mapNotNull(::tune)
    suspend fun makePlaylist(name: String, songs: List<Tune>): Tune {
        val made = tune(call("POST", "/me/playlists", body = JSONObject().put("name", name).put("public", false).put("description", "Made with Kish"))) ?: throw SpotifyError("Spotify didn't make the playlist.")
        add(made, songs)
        return made
    }
    suspend fun add(playlist: Tune, songs: List<Tune>) {
        call("POST", "/playlists/${playlist.uri.substringAfterLast(':')}/items", body = JSONObject().put("uris", JSONArray(songs.map { it.uri })))
    }

    private fun tune(o: JSONObject): Tune? {
        val uri = o.optString("uri").takeIf { it.startsWith("spotify:") } ?: return null
        return Tune(uri, o.optString("name"), objects(o.optJSONArray("artists")).joinToString(" and ") { it.optString("name") }.ifEmpty { o.optJSONObject("show")?.optString("name").orEmpty() },
            o.optJSONObject("album")?.optString("uri").orEmpty())
    }

    private fun list(page: JSONObject?) = objects(page?.optJSONArray("items"))
    private fun objects(a: JSONArray?) = (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }
    private fun random(n: Int) = base64Url(ByteArray(n).also { SecureRandom().nextBytes(it) })
    private fun base64Url(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)

    companion object {
        const val PORT = 43827
        const val PATH = "/spotify/callback"
        /** What the user registers with Spotify. The same as Hermes's own Spotify add-on uses, so one key does for both. */
        const val ADDRESS = "http://127.0.0.1:$PORT$PATH"
        private val JSON = "application/json".toMediaType()
        private const val SCOPES = "user-modify-playback-state user-read-playback-state playlist-read-private playlist-read-collaborative " +
            "playlist-modify-private playlist-modify-public user-library-read user-library-modify"

        fun isClientId(s: String) = Regex("[0-9a-f]{32}").matches(s.trim())

        fun explain(status: Int, reason: String, message: String): String {
            val m = message.lowercase()
            return when {
                reason == "PREMIUM_REQUIRED" || "premium" in m -> "Spotify only allows that with Premium."
                reason == "NO_ACTIVE_DEVICE" || status == 404 && ("device" in m || "player" in m) -> "Spotify isn't open anywhere. Open it on your phone once, then ask again."
                "restriction" in m || "restricted" in m || reason == "RESTRICTED_DEVICE" -> "Spotify doesn't allow that right now."
                "scope" in m -> "Kish needs a fresh Spotify sign-in for that. Connect it again in Devices."
                status == 403 -> "Spotify refused. Your Spotify key needs an account with Premium, and only you and people you add to it can use it."
                status == 429 -> "Spotify wants a break. Try again in a little while."
                status >= 500 -> "Spotify is having trouble. Try again in a moment."
                else -> "Spotify said no${if (message.isEmpty()) "" else ": $message"}."
            }
        }
    }
}
