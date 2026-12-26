package app.hermesglasses

import app.hermesglasses.Wish.Kind.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

class MusicTest {
    private fun all(want: Skill?, vararg said: String) = said.forEach { assertEquals(it, want, Skills.parse(it)) }
    private fun music(act: MusicAct, vararg said: String) = all(Skill.Music(act), *said)

    @Test fun controls() {
        music(MusicAct.Pause, "Pause the music", "stop the song please", "haadu nillisu", "music stop maadi", "ಹಾಡು ನಿಲ್ಲಿಸು", "गाना बंद करो")
        music(MusicAct.Next, "Next song", "skip this one", "Skip this song, please", "munde haadu", "mundina haadu haaku", "ಮುಂದಿನ ಹಾಡು", "ನೆಕ್ಸ್ಟ್ ಸಾಂಗ್ ಹಾಕು", "अगला गाना", "play the next song", "Hey Kish, next song guru")
        music(MusicAct.Previous, "Previous song", "go back to the last song", "ಹಿಂದಿನ ಹಾಡು ಹಾಕು", "play that song again")
        music(MusicAct.Resume, "Resume the music", "continue playing")
        music(MusicAct.Louder, "Turn it up", "louder", "volume up", "volume jaasti maadi"); music(MusicAct.Quieter, "turn the music down", "a bit quieter", "volume kammi maadi")
        music(MusicAct.Like, "Like this song", "add this to my liked songs", "ಈ ಹಾಡು ಲೈಕ್ ಮಾಡಿ"); music(MusicAct.Unlike, "remove this song from my liked songs")
        music(MusicAct.Playing, "What's playing?", "what am I listening to"); music(MusicAct.Shuffle, "shuffle", "Shuffle the songs", "turn on shuffle"); music(MusicAct.Ordered, "turn off shuffle")
        all(Skill.Music(MusicAct.Queue, "naatu naatu"), "Queue Naatu Naatu", "add Naatu Naatu to the queue", "play Naatu Naatu next")
        all(Skill.Music(MusicAct.AddTo, "gym"), "Add this song to my gym playlist", "add this to my gym playlist")
        all(Skill.Music(MusicAct.Move, "laptop"), "Move the music to my laptop", "switch it to the laptop"); all(Skill.Music(MusicAct.Move, "tv"), "move the music to the TV")
        all(Skill.Music(MusicAct.Make, "a playlist of 90s kannada songs"), "Make me a playlist of 90s Kannada songs", "create a playlist of 90s Kannada songs")
    }

    @Test fun saidTheWayPeopleSayIt() {
        music(MusicAct.Next, "play next", "play the next", "play the next one"); music(MusicAct.Previous, "play previous", "play it again")
        music(MusicAct.Pause, "stop playing", "stop playing music", "pause it"); music(MusicAct.Resume, "resume", "turn on the music", "put the music back on")
        music(MusicAct.Louder, "turn it up a bit", "turn the volume up a little"); music(MusicAct.Quieter, "turn it down a bit more")
        // Only the conversation knows what "it" is, so Hermes gets those.
        all(null, "play it", "play that", "play this one", "play something else", "play the same")
        all(Skill.Music(MusicAct.Move, "laptop"), "play on my laptop", "play it on my laptop"); all(Skill.Music(MusicAct.Move, "glasses"), "play this through my glasses")
        all(Skill.Music(MusicAct.AddTo, ""), "add this to my playlist")
        all(Skill.Play("my liked songs", shuffle = true), "shuffle my liked songs"); all(Skill.Play("my gym playlist", shuffle = true), "Shuffle my gym playlist, please"); all(Skill.Play("spotify"), "open Spotify")
        all(Skill.Video("kgf trailer"), "Play KGF trailer", "play kgf trailer on YouTube"); all(Skill.Video("cricket highlights"), "play cricket highlights"); all(Skill.Video("arijit songs"), "play arijit songs on YouTube")
        all(Skill.Song, "who sings this", "who is singing this song", "ಇದು ಯಾವ ಹಾಡು")
    }

    @Test fun inAGameOrARecipeMusicHasToBeMentioned() {
        fun said(what: String, mode: Mode) = Skills.parse(what, mode)
        assertNull(said("play knight f3", Mode.Games)); assertNull(said("skip this one", Mode.Interview)); assertNull(said("resume", Mode.Interview)); assertNull(said("play it again", Mode.Cooking))
        assertEquals(Skill.Play("kannada songs"), said("play kannada songs", Mode.Cooking)); assertEquals(Skill.Music(MusicAct.Next), said("next song", Mode.Fitness))
        assertEquals(Skill.Music(MusicAct.Next), said("skip this one", Mode.Assistant))
    }

    @Test fun thingsThatOnlySoundLikeMusic() {
        // A bare "next" may be about a recipe, so Hermes decides. These must not touch the music either.
        all(null, "Next", "next step", "What's next on my list", "Add milk to my shopping list", "How do I stop the music from skipping in my car", "Who sang the next song in that film", "resume tips for a job", "make it louder than last time in the settings of my speaker please explain")
        all(Skill.Song, "What's this song?", "what song is this"); all(Skill.Tv(TvAction.VolumeUp, times = 3), "Turn the TV volume up"); all(Skill.Timer(600), "hattu nimisha timer haaku")
        all(Skill.Tv(TvAction.Play, "kesariya"), "Play Kesariya on the TV"); assertNull(Skills.parse("next song", Mode.Translator))
    }

    @Test fun playing() {
        all(Skill.Play("kesariya"), "Play Kesariya", "kesariya play maadi", "Play Kesariya on Spotify", "put on Kesariya"); all(Skill.Play("ಕನ್ನಡ ಹಾಡು"), "ಕನ್ನಡ ಹಾಡು ಹಾಕು", "ಕನ್ನಡ ಹಾಡು ಹಾಕು ಗುರು")
        all(Skill.Play("arijit songs"), "arijit songs haaku"); all(Skill.Play("some music"), "Play some music"); all(null, "Can you play chess with me")
    }

    /** The owner's own words, and the other ways to say it. Verbs and "any" move around freely in Kannada. */
    @Test fun looseWordOrder() {
        all(Skill.Play("ಕನ್ನಡ song"), "Spotify ಅಲ್ಲಿ ಕನ್ನಡ song ಹಾಕು ಯಾವ್ದಾದ್ರು", "Hey Kish, Spotify ಅಲ್ಲಿ ಕನ್ನಡ song ಹಾಕು", "ಯಾವ್ದಾದ್ರು ಕನ್ನಡ song ಹಾಕು", "ಕನ್ನಡ song ಹಾಕು Spotify ನಲ್ಲಿ", "Spotifyನಲ್ಲಿ ಒಂದು ಕನ್ನಡ song ಪ್ಲೇ ಮಾಡು", "ಸ್ಪಾಟಿಫೈನಲ್ಲಿ ಕನ್ನಡ song ಹಾಕು ಗುರು", "ಕನ್ನಡ song play ಮಾಡು", "ಹಾಕು ಗುರು ಒಂದು ಕನ್ನಡ song")
        all(Skill.Play("ಕನ್ನಡ ಹಾಡು"), "ಚೆನ್ನಾಗಿರೋ ಕನ್ನಡ ಹಾಡು ಒಂದು ಹಾಕು", "ನಂಗೆ ಕನ್ನಡ ಹಾಡು ಕೇಳ್ಬೇಕು", "ಯಾವುದಾದರೂ ಕನ್ನಡ ಹಾಡನ್ನು ಹಾಕಿ", "ಕನ್ನಡ ಹಾಡು ಹಾಕ್ತೀಯಾ")
        all(Skill.Play("kannada song"), "spotify alli kannada song haaku yaavdaadru", "yavudadru kannada song haaku", "Kannada song play maadu", "Spotify nalli kannada song haaki guru", "kannada song haaku", "koi bhi kannada song lagao", "Spotify pe kannada song chalao")
        all(Skill.Play("kesariya"), "Spotify ಅಲ್ಲಿ Kesariya ಹಾಕು", "On Spotify, play Kesariya", "Kesariya ಪ್ಲೇ ಮಾಡು"); all(Skill.Play("any kannada song"), "Can you play any Kannada song on Spotify?")
        all(Skill.Play("ಹಾಡು"), "ಹಾಡು ಹಾಕು", "ಒಂದು ಹಾಡು ಹಾಕು", "Spotify ಅಲ್ಲಿ ಯಾವ್ದಾದ್ರು ಹಾಡು ಹಾಕು"); all(Skill.Play("music"), "Spotify ಅಲ್ಲಿ ಯಾವ್ದಾದ್ರು ಹಾಕು"); all(Skill.Play("spotify"), "play on Spotify")
        music(MusicAct.Next, "next song ಹಾಕು", "Spotify ಅಲ್ಲಿ next song ಹಾಕು", "ಮುಂದಿನ song ಹಾಕು"); music(MusicAct.Pause, "Spotify ಅಲ್ಲಿ ಹಾಡು ನಿಲ್ಲಿಸು", "pause the music on Spotify")
        all(null, "ಈ ಹಾಡು ಯಾರು ಹಾಡಿದ್ದು", "ಕನ್ನಡ ಹಾಡು ಅಂದ್ರೆ ಇಷ್ಟ", "how do I play Kannada songs on Spotify", "Is Spotify free in Australia", "ಊಟ ಹಾಕು", "ಬಟ್ಟೆ ಹಾಕು ಬೇಗ", "ಯಾವ ಹಾಡು ಕೇಳ್ಬೇಕು", "what song should I play", "I like the song they play", "ಹಾಲು ಹಾಕು")
        all(Skill.Play("some music"), "put some music on"); assertEquals(Wish(Style, "ತಮಿಳು"), Wish.read("ತಮಿಳು ಹಾಡು"))
        all(Skill.Timer(300), "ಐದು ನಿಮಿಷ ಟೈಮರ್ ಹಾಕು")
        assertEquals("kannada", Wish.english(Wish.read("ಕನ್ನಡ song").name)); assertEquals(Wish(Style, "ಕನ್ನಡ"), Wish.read("ಕನ್ನಡ song")); assertEquals(Wish(Style, "kannada"), Wish.read("any kannada song")); assertEquals(Wish(Anything), Wish.read("ಹಾಡು"))
    }

    @Test fun wishes() {
        fun w(kind: Wish.Kind, name: String, by: String, vararg said: String) = said.forEach { assertEquals(it, Wish(kind, name, by), Wish.read(it)) }
        w(Anything, "", "", "some music", "music", "something", "songs"); w(Liked, "", "", "my liked songs", "my music", "my favourites", "all my favourite songs")
        w(Playlist, "gym", "", "my gym playlist", "the playlist gym", "my playlist called gym"); w(Album, "evermore", "taylor swift", "the album Evermore by Taylor Swift", "the evermore album by taylor swift")
        w(Artist, "arijit singh", "", "songs by Arijit Singh", "something by Arijit Singh", "some songs by arijit singh"); w(Song, "kesariya", "", "Kesariya", "the song Kesariya", "kesariya song")
        w(Song, "perfect", "ed sheeran", "Perfect by Ed Sheeran", "the song Perfect by Ed Sheeran"); w(Style, "arijit", "", "arijit songs", "some Arijit songs", "Arijit's songs")
        w(Style, "old kannada", "", "old Kannada songs"); w(Style, "kannada", "", "kannada haadu", "Kannada music"); w(Style, "ಕನ್ನಡ", "", "ಕನ್ನಡ ಹಾಡು"); w(Show, "huberman lab", "", "the Huberman Lab podcast")
        listOf("something calm for studying", "songs for a road trip", "music like Coldplay", "something that sounds like Raghu Dixit").forEach { assertEquals(it, Loose, Wish.read(it).kind) }
        assertTrue(Wish.isStyle("chill")); assertFalse(Wish.isStyle("arijit"))
        w(Style, "lofi", "", "some lofi"); w(Style, "lofi beats", "", "lofi beats"); w(Style, "old kannada folk", "", "old Kannada folk"); w(Song, "love story", "", "Love Story"); w(Song, "happy", "", "Happy")
        w(Artist, "raghu dixit", "", "the new song by Raghu Dixit", "the latest songs by Raghu Dixit"); w(Song, "discover weekly", "", "my discover weekly")
    }

    @Test fun picksTheRightSong() {
        val found = listOf(Tune("spotify:track:1", "Perfect Duet", "Ed Sheeran and Beyoncé"), Tune("spotify:track:2", "Perfect", "Simple Plan"), Tune("spotify:track:3", "Perfect - Live", "Ed Sheeran"))
        assertEquals("Perfect", Music.best("perfect", "", found)!!.name); assertEquals("spotify:track:3", Music.best("perfect", "ed sheeran", found)!!.uri)
        assertEquals("spotify:track:9", Music.best("kesariya", "", listOf(Tune("spotify:track:9", "Kesariya (From \"Brahmastra\")", "Pritam"), Tune("spotify:track:8", "Kesariya Dance Mix", "Pritam")))!!.uri)
        assertTrue(Music.same("Beyoncé", "beyonce")); assertTrue(Music.named(Tune("x", "Arijit Singh"), "arijit")); assertFalse(Music.named(Tune("x", "Arijitish"), "arijit")); assertNull(Music.best("x", "", emptyList()))
    }

    @Test fun hermesCanPlayThings() {
        val o = Music.Lines.read("ಸರಿ ಗುರು, calm songs ಹಾಕ್ತೀನಿ.\n**PLAY:** 1. Weightless - Marconi Union | \"Ninna Danigagi – Vijay Prakash\" |  ")
        assertEquals("ಸರಿ ಗುರು, calm songs ಹಾಕ್ತೀನಿ.", o.say); assertEquals(listOf("Weightless - Marconi Union", "Ninna Danigagi - Vijay Prakash"), o.play)
        assertEquals(listOf("Rainy day", "A - B"), Music.Lines.read("PLAYLIST: Rainy day | A - B").make); assertEquals("next", Music.Lines.read("Okay.\nMUSIC: next").act)
        assertTrue(Music.Lines.read("They play: badly. The playlist is long.").none); assertTrue(Music.Lines.read("PLAYLIST: only a name").none)
    }

    // ---------- against a stand-in Spotify ----------

    private class Seen(val method: String, val path: String, val query: Map<String, String>, val body: String, val auth: String)
    private val seen = CopyOnWriteArrayList<Seen>()
    private val store = object : Store {
        val map = ConcurrentHashMap<String, String>()
        override fun get(name: String) = map[name]
        override fun set(name: String, value: String?) { if (value == null) map.remove(name) else map[name] = value }
    }
    private var reply: (Seen) -> Pair<Int, String> = { 200 to "{}" }
    private val server = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1")).also { s -> Thread { while (!s.isClosed) runCatching { val x = s.accept(); Thread { x.use(::serve) }.start() } }.start() }
    private val here = "http://127.0.0.1:${server.localPort}"
    private val spotify = Spotify(store, here, "$here/v1")
    @After fun stop() = server.close()

    private fun pairs(q: String?) = q.orEmpty().split("&").filter { "=" in it }.associate { URLDecoder.decode(it.substringBefore("="), "UTF-8") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }
    private fun serve(x: Socket) {
        val from = x.getInputStream()
        fun line() = StringBuilder().apply { while (true) { val c = from.read(); if (c < 0 || c == 10) break; if (c != 13) append(c.toChar()) } }.toString()
        val (method, target) = line().split(" ").takeIf { it.size > 1 } ?: return
        val headers = generateSequence { line().ifEmpty { null } }.associate { it.substringBefore(":").lowercase() to it.substringAfter(":").trim() }
        val body = ByteArray(headers["content-length"]?.toInt() ?: 0).also { b -> var n = 0; while (n < b.size) n += from.read(b, n, b.size - n) }
        val s = Seen(method, target.substringBefore("?"), pairs(target.substringAfter("?", "")), String(body), headers["authorization"].orEmpty())
        seen += s
        val (status, text) = reply(s)
        val bytes = text.toByteArray()
        x.getOutputStream().apply { write("HTTP/1.1 $status X\r\nConnection: close\r\n${if (status == 204) "" else "Content-Length: ${bytes.size}\r\n"}\r\n".toByteArray()); write(bytes); flush() }
    }
    private fun signedIn() { store["sp_client"] = KEY; store["sp_refresh"] = "r1"; store["sp_access"] = "a1"; store["sp_expires"] = "99999999999" }

    @Test fun signsInWithACodeOnlyThisPhoneCanUse() = runBlocking {
        reply = { 200 to """{"access_token":"a1","refresh_token":"r1","expires_in":3600}""" }
        spotify.clientId = " $KEY "
        var challenge = ""
        withTimeout(20_000) {
            spotify.connect { url ->
                val q = pairs(URI(url).rawQuery); challenge = q.getValue("code_challenge")
                assertEquals(KEY, q["client_id"]); assertEquals("S256", q["code_challenge_method"]); assertTrue(q.getValue("redirect_uri").matches(Regex("http://127\\.0\\.0\\.1:\\d+/spotify/callback")))
                Thread {
                    fun visit(u: String) = (URL(u).openConnection() as HttpURLConnection).let { it.responseCode to runCatching { it.inputStream.reader().readText() }.getOrDefault("") }
                    assertEquals(404, visit("${q["redirect_uri"]}?code=stolen&state=wrong").first) // somebody else's code is ignored
                    assertTrue(visit("${q["redirect_uri"]}?code=c1&state=${q["state"]}").second.contains("Spotify is connected"))
                }.start()
            }
        }
        assertTrue(spotify.connected)
        val form = pairs(seen.single().body)
        assertEquals("/api/token", seen.single().path); assertEquals("c1", form["code"]); assertNull(form["client_secret"])
        assertEquals(challenge, Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(form.getValue("code_verifier").toByteArray())))
        spotify.disconnect(); assertFalse(spotify.connected); assertEquals(KEY, spotify.clientId)
    }

    @Test fun turnedDownOrCancelledSignInsLeaveNothingBehind() = runBlocking {
        store["sp_client"] = KEY
        try {
            withTimeout(20_000) { spotify.connect { url -> val q = pairs(URI(url).rawQuery); Thread { runCatching { URL("${q["redirect_uri"]}?error=access_denied&state=${q["state"]}").readText() } }.start() } }
            fail("connected without a yes")
        } catch (e: SpotifyError) { assertTrue(e.message!!.contains("turned down")) }
        val job = launch { try { spotify.connect { } } catch (e: CancellationException) { throw e } }
        kotlinx.coroutines.delay(500); job.cancel(); withTimeout(5_000) { job.join() }
        assertFalse(spotify.connected)
    }

    @Test fun playsASongInsideItsAlbumWithTheRestBehindIt() = runBlocking {
        signedIn(); reply = { 204 to "" }
        spotify.play("phone1", songs = listOf(Tune("spotify:track:1", "A", "B", "spotify:album:9"), Tune("spotify:track:2", "C", "D", "spotify:album:8")))
        val (play, queue) = seen
        assertEquals("PUT /v1/me/player/play phone1", "${play.method} ${play.path} ${play.query["device_id"]}"); assertEquals("spotify:album:9", JSONObject(play.body).getString("context_uri"))
        assertEquals("spotify:track:1", JSONObject(play.body).getJSONObject("offset").getString("uri")); assertEquals("POST /v1/me/player/queue spotify:track:2", "${queue.method} ${queue.path} ${queue.query["uri"]}")
        seen.clear(); spotify.play("phone1", from = Tune("spotify:playlist:7", "Gym")); assertEquals("spotify:playlist:7", JSONObject(seen.single().body).getString("context_uri"))
        seen.clear(); spotify.play("phone1"); assertEquals("", seen.single().body)
        seen.clear(); spotify.like(Tune("spotify:track:1", "A")); assertEquals("PUT /v1/me/library spotify:track:1", seen.single().let { "${it.method} ${it.path} ${it.query["uris"]}" })
    }

    @Test fun readsWhatSpotifySends() = runBlocking {
        signedIn()
        reply = { s ->
            when (s.path) {
                "/v1/search" -> 200 to """{"tracks":{"items":[{"uri":"spotify:track:1","name":"Kesariya","artists":[{"name":"Pritam"},{"name":"Arijit Singh"}],"album":{"uri":"spotify:album:9"}}]},"playlists":{"items":[null,{"uri":"spotify:playlist:7","name":"Kannada Hits"}]}}"""
                "/v1/me/player/devices" -> 200 to """{"devices":[{"id":"p","name":"Asha's phone","type":"Smartphone","is_active":true,"is_restricted":false},{"id":null,"name":"Old TV","type":"TV","is_active":false,"is_restricted":false},{"id":"x","name":"Car","type":"Automobile","is_active":false,"is_restricted":true}]}"""
                "/v1/me/player" -> 204 to ""
                else -> 200 to """{"uri":"spotify:playlist:5","name":"Road trip"}"""
            }
        }
        val found = spotify.search("kesariya", "track", "playlist")
        assertEquals("Kesariya by Pritam and Arijit Singh", found.getValue("track").single().spoken); assertEquals("Kannada Hits", found.getValue("playlist").single().name) // the gap is skipped
        assertEquals("track,playlist", seen.last().query["type"]); assertEquals(listOf(Player("p", "Asha's phone", "Smartphone", true)), spotify.players()); assertNull(spotify.playing())
        spotify.makePlaylist("Road trip", listOf(Tune("spotify:track:1", "A")))
        assertEquals("/v1/playlists/5/items", seen.last().path); assertEquals(false, JSONObject(seen[seen.size - 2].body).getBoolean("public"))
    }

    @Test fun renewsItsSignInAndExplainsRefusals() = runBlocking {
        signedIn(); store["sp_access"] = "old"
        reply = { s -> if (s.path == "/api/token") 200 to """{"access_token":"new","expires_in":3600}""" else if (s.auth == "Bearer new") 204 to "" else 401 to """{"error":{"status":401,"message":"The access token expired"}}""" }
        spotify.next(); assertEquals(listOf("/v1/me/player/next", "/api/token", "/v1/me/player/next"), seen.map { it.path }); assertEquals("r1", store["sp_refresh"]) // kept when Spotify sends no new one
        suspend fun said(status: Int, body: String): String { reply = { status to body }; return try { spotify.pause(); "" } catch (e: SpotifyError) { e.message!! } }
        assertEquals("Spotify only allows that with Premium.", said(403, """{"error":{"status":403,"message":"Player command failed: Premium required","reason":"PREMIUM_REQUIRED"}}"""))
        assertTrue(said(404, """{"error":{"status":404,"message":"Player command failed: No active device found","reason":"NO_ACTIVE_DEVICE"}}""").contains("Open it on your phone"))
        seen.clear(); assertTrue(said(429, """{"error":{"status":429,"reason":"QUOTA_EXCEEDED"}}""").contains("break")); assertEquals("a used-up quota isn't tried again", 1, seen.size)
        store["sp_expires"] = "1"; assertTrue(said(400, """{"error":"invalid_grant","error_description":"Refresh token revoked"}""").contains("Connect it again")); assertFalse(spotify.connected)
    }

    private companion object { const val KEY = "0123456789abcdef0123456789abcdef" }
}
