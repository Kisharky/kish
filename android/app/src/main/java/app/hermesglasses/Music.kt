package app.hermesglasses

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.view.KeyEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.Normalizer
import android.provider.Settings as AndroidSettings

/** What to do with the music. */
enum class MusicAct { Pause, Resume, Next, Previous, Louder, Quieter, Like, Unlike, Playing, Shuffle, Ordered, Queue, Move, AddTo, Make }

/** What someone asked to hear, taken apart. Style: "kannada songs", "arijit songs". Loose: a mood or a wish, which Hermes turns into songs. */
data class Wish(val kind: Kind, val name: String = "", val by: String = "") {
    enum class Kind { Anything, Liked, Playlist, Album, Artist, Song, Style, Show, Loose }

    companion object {
        private const val ONE = "(?:song|track|tune|number|haadu|hadu|gaana|gana|ಹಾಡು|ಸಾಂಗ್|गाना)"
        /** Words for a kind of music. A singer who happens to be called that isn't meant. */
        private val STYLES = Regex("\\b(?:kannada|hindi|tamil|telugu|english|malayalam|punjabi|marathi|bengali|indian|bollywood|sandalwood|chill|party|sad|happy|romantic|love|old|new|latest|top|best|trending|" +
            "workout|gym|study|sleep|focus|relaxing|calm|rock|pop|jazz|classical|carnatic|hindustani|lofi|lo fi|hip hop|rap|edm|house|techno|metal|folk|country|blues|reggae|devotional|bhakti|dance|melody|driving|\\d0s)\\b|ಕನ್ನಡ|ಹಿಂದಿ|ತಮಿಳು|ತೆಲುಗು|ಹಳೆ|ಹಳೇ|ಹೊಸ|हिंदी|हिन्दी|पुराने|नए|कन्नड़")
        private val IN_ENGLISH = listOf("ಕನ್ನಡ" to "kannada", "ಹಿಂದಿ" to "hindi", "ತಮಿಳು" to "tamil", "ತೆಲುಗು" to "telugu", "ಹಳೇ" to "old", "ಹಳೆಯ" to "old", "ಹಳೆ" to "old", "ಹೊಸ" to "new",
            "कन्नड़" to "kannada", "हिंदी" to "hindi", "हिन्दी" to "hindi", "पुराने" to "old", "नए" to "new")
        /** Playlists are named in English, whatever the language of the songs. */
        fun english(name: String) = IN_ENGLISH.fold(name) { n, (a, b) -> n.replace(a, b) }
        fun isStyle(name: String) = STYLES.containsMatchIn(name.lowercase())

        /** Kinds of music that are hardly ever the name of a song. */
        private const val GENRE = "(?:lofi|lo fi|jazz|rock|pop|classical|carnatic|hindustani|edm|techno|house|metal|folk|reggae|blues|hip hop|rap|devotional|bhakti|chill|relaxing|workout|study|sleep)"

        private const val SONGS = "(?:songs?|music|tracks?|hits|numbers|tunes?|haadu(?:galu)?|hadu(?:galu)?|gaan[ae]|gana|ಹಾಡು(?:ಗಳು)?|ಮ್ಯೂಸಿಕ್|ಸಾಂಗ್ಸ್?|गान[ाे]|म्यूजिक)"

        fun read(what: String): Wish {
            val t = what.lowercase().trim().replace(Regex("^(?:me |us )?(?:some |any |a few |a |an |swalpa |ondu |kuch |ಸ್ವಲ್ಪ |ಒಂದು |कुछ )(?=.)"), "").replace(Regex("^the (?=(?:song|album|playlist|podcast|artist) )"), "").trim()
            fun m(r: String) = Regex("^(?:$r)$").find(t)?.groupValues?.drop(1)?.map { it.trim() }
            m("|$SONGS|something|anything|something (?:nice|good)|any $SONGS|spotify")?.let { return Wish(Kind.Anything) }
            m("(?:my |all my )?(?:liked|favou?rite|saved) $SONGS|my (?:likes|favou?rites|library|$SONGS)|nan+a? (?:ishtada )?$SONGS")?.let { return Wish(Kind.Liked) }
            m("(?:my |the )?playlist (?:called |named )?(.+)")?.let { return Wish(Kind.Playlist, it[0]) }
            m("(?:my |the )?(.+?) playlist")?.let { return Wish(Kind.Playlist, it[0]) }
            m("album (.+?)(?: by (.+))?")?.let { return Wish(Kind.Album, it[0], it[1]) }
            m("(?:the )?(.+?) album(?: by (.+))?")?.let { return Wish(Kind.Album, it[0], it[1]) }
            m("podcast (.+)")?.let { return Wish(Kind.Show, it[0]) }
            m("(?:the )?(.+?) podcast")?.let { return Wish(Kind.Show, it[0]) }
            m("(?:the )?(?:(?:new|latest|best|top|old|biggest|famous) )?(?:$SONGS|something|anything) (?:by|of) (.+)")?.let { return Wish(Kind.Artist, it[0]) }
            m("artist (.+)")?.let { return Wish(Kind.Artist, it[0]) }
            m("song (.+?)(?: by (.+))?")?.let { return Wish(Kind.Song, it[0], it[1]) }
            if (Regex("\\b(?:something|anything|similar|songs? like|music like|sounds like|in the mood|i feel|i'm feeling|that i)\\b|\\b(?:songs?|music) (?:for|to|that|from|with|about)\\b|ತರ(?:ಹದ)? ಹಾಡು").containsMatchIn(t)) return Wish(Kind.Loose, what.trim())
            m("(.+?) by (.+)")?.let { return Wish(Kind.Song, it[0], it[1]) }
            m("(.+?)(?:'s|s')? $ONE")?.let { return Wish(if (isStyle(it[0])) Kind.Style else Kind.Song, it[0]) }
            m("(.+?)(?:'s|s')? $SONGS")?.let { return Wish(Kind.Style, it[0]) }
            m("(?:(?:$GENRE|kannada|hindi|tamil|telugu|english|old|new|and|\\d0s) )*$GENRE(?: (?:beats|vibes?|mix|instrumentals?))?")?.let { return Wish(Kind.Style, t) }
            return Wish(Kind.Song, t.removePrefix("my "))
        }
    }
}

/**
 * Music on the phone. With the user's own Spotify connected it finds and plays exactly what was asked for; without it, the phone's
 * music app gets the words, and pause, next and louder still work. Hermes only works out loose wishes, as names of songs.
 */
class Music(private val app: GlassesApp, store: Store) {
    val spotify = Spotify(store)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audio = app.getSystemService(AudioManager::class.java)

    // ---------- connecting Spotify ----------

    /** How connecting is going: [waiting] for the browser, or what went wrong. */
    data class Linking(val waiting: Boolean = false, val note: String = "")
    private val _linking = MutableStateFlow(Linking())
    val linking: StateFlow<Linking> = _linking
    private var signIn: Job? = null

    /** Goes on while the user is in the browser, whatever happens to Kish's own screen meanwhile. */
    fun connect(id: String, open: (String) -> Unit) {
        if (signIn?.isActive == true) return
        spotify.clientId = id
        signIn = scope.launch {
            _linking.value = Linking(waiting = true)
            var note = ""
            try {
                spotify.connect(open)
                try { spotify.players() } catch (e: SpotifyError) { note = "Signed in, but there's a problem. ${e.message}" } // better now than at the first song
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note = if (e is SpotifyError) e.message!! else "That didn't work: ${e.javaClass.simpleName}. Try again."
            } finally {
                _linking.value = Linking(note = note)
            }
        }
    }

    fun stopConnecting() { signIn?.cancel() }
    fun disconnect() { spotify.disconnect(); _linking.value = Linking() }

    /** For Hermes, with every question: what it can do about music. */
    fun briefing(): String = if (!spotify.connected) "You can play music on their phone, so never say you can't. End your answer with one separate line PLAY: and one song, artist or kind of music, in " +
        "English letters. To control what plays, the line is MUSIC: pause, resume, next or previous. Those lines aren't read out, and without one nothing happens." else "Music comes from Spotify on their phone, and you can start it, so never say you can't. To play some, end your answer with one separate line PLAY: and up to 10 real songs " +
        "as title - artist with | between them, or one artist, album or playlist name. QUEUE: does the same after the current song. PLAYLIST: name | songs makes a new playlist. MUSIC: pause, resume, " +
        "next, previous or like does just that. Those lines aren't read out, and without one nothing happens. You can't see what is playing or what they have."

    // ---------- requests ----------

    /** The second pause, a moment after the first. Anything asked for in between calls it off, or it would stop the music that was just started again. */
    private var pausing: Job? = null

    /** [after]: runs something once nobody is talking any more, because music and a call can't share the glasses. [think] asks Hermes. */
    suspend fun play(what: String, after: (() -> Unit) -> Unit, shuffle: Boolean = false, think: suspend (String) -> String): String = honest {
        pausing?.cancel()
        val wish = Wish.read(what)
        when {
            wish.kind == Wish.Kind.Anything && !spotify.connected -> {
                // Nothing to carry on with: then whatever the music app picks.
                after { scope.launch { key(KeyEvent.KEYCODE_MEDIA_PLAY); delay(3_000); if (!audio.isMusicActive) PhoneActions(app).play("")?.let(::sorry) } }
                "Okay."
            }
            !spotify.connected -> {
                if (!PhoneActions(app).allowed) return PhoneActions.NEEDS
                val words = if (wish.kind == Wish.Kind.Style) "${Wish.english(wish.name)} songs" else what
                after { PhoneActions(app).play(words)?.let(::sorry) }
                "Here's $what."
            }
            wish.kind == Wish.Kind.Loose -> {
                val said = think("They want music: \"$what\". [Reply with only one line: PLAY: and 8 to 10 real songs that fit, as title - artist, with | between them.]")
                val names = Lines.read(said).play
                if (names.isEmpty() && said.startsWith("Sorry, ")) said else begin(names, after)
            }
            else -> {
                val (from, songs) = find(wish) ?: return "I couldn't find ${wish.name} on Spotify."
                if (from == null && songs.isEmpty()) { start(after); return "Okay." }
                start(after, from, songs, shuffle)
                if (wish.kind == Wish.Kind.Liked) "Playing your liked songs." else "Playing ${from?.spoken ?: songs[0].spoken}."
            }
        }
    }

    suspend fun run(s: Skill.Music, after: (() -> Unit) -> Unit, think: suspend (String) -> String): String = honest {
        if (s.act !in listOf(MusicAct.Louder, MusicAct.Quieter, MusicAct.Playing)) pausing?.cancel()
        when (s.act) {
            // Twice: a player that only fell silent for the call would start again by itself when the call ends.
            MusicAct.Pause -> { key(KeyEvent.KEYCODE_MEDIA_PAUSE); after { pausing = scope.launch { delay(900); control(KeyEvent.KEYCODE_MEDIA_PAUSE) { it.pause() } } }; "Paused." }
            MusicAct.Resume -> { after { pausing?.cancel(); scope.launch { control(KeyEvent.KEYCODE_MEDIA_PLAY) { sound() } } }; "Okay." }
            MusicAct.Next -> { after { scope.launch { delay(600); control(KeyEvent.KEYCODE_MEDIA_NEXT) { it.next() } } }; "Next one." }
            MusicAct.Previous -> { after { scope.launch { delay(600); control(KeyEvent.KEYCODE_MEDIA_PREVIOUS) { it.previous() } } }; "Going back." }
            MusicAct.Louder, MusicAct.Quieter -> {
                val step = if (s.act == MusicAct.Louder) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                repeat(2) { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, step, 0) }
                if (s.act == MusicAct.Louder) "Louder." else "Quieter."
            }
            else -> if (!spotify.connected) return NOT_CONNECTED else when (s.act) {
                MusicAct.Playing -> now()?.let { "That's ${it.spoken}." } ?: "Nothing is playing on Spotify."
                MusicAct.Like -> now()?.let { spotify.like(it); "Saved ${it.name} to your liked songs." } ?: "Nothing is playing on Spotify."
                MusicAct.Unlike -> now()?.let { spotify.unlike(it); "Removed ${it.name} from your liked songs." } ?: "Nothing is playing on Spotify."
                MusicAct.Shuffle, MusicAct.Ordered -> { spotify.shuffle(s.act == MusicAct.Shuffle); if (s.act == MusicAct.Shuffle) "Shuffle is on." else "Shuffle is off." }
                MusicAct.Queue -> song(s.what)?.let { spotify.queue(it); "${it.spoken} is next." } ?: "I couldn't find ${s.what} on Spotify."
                MusicAct.Move -> move(s.what)
                MusicAct.AddTo -> {
                    if (s.what.isEmpty()) return "Which playlist? Say, add this song to gym."
                    val list = own(s.what) ?: return "I couldn't find a playlist called ${s.what}."
                    now()?.let { spotify.add(list, listOf(it)); "Added ${it.name} to ${list.name}." } ?: "Nothing is playing on Spotify."
                }
                MusicAct.Make -> {
                    val said = think("They want a new Spotify playlist: \"${s.what}\". [Reply with only one line: PLAYLIST: a short name for it | then 10 real songs that fit, as title - artist, with | between them.]")
                    make(Lines.read(said).make) ?: said.takeIf { it.startsWith("Sorry, ") } ?: "I couldn't put that playlist together. Try saying it another way."
                }
                else -> error("handled above: ${s.act}")
            }
        }
    }

    /** Does what the lines at the end of Hermes's answer ask for, and returns what is left to say. */
    suspend fun take(answer: String, after: (() -> Unit) -> Unit): String {
        val o = Lines.read(answer)
        if (o.none) return answer
        val more = if (!spotify.connected && o.act.isEmpty()) { if (o.play.isEmpty()) NOT_CONNECTED else play(o.play[0].replace(" - ", " "), after) { "" } } else honest {
            when {
                o.make.isNotEmpty() -> make(o.make) ?: "I couldn't find those songs on Spotify."
                o.play.isNotEmpty() -> begin(o.play, after)
                o.queue.isNotEmpty() -> songs(o.queue).let { all -> all.forEach { spotify.queue(it) }; if (all.isEmpty()) "I couldn't find those songs on Spotify." else "${all[0].spoken} is next." }
                else -> MusicAct.entries.firstOrNull { it.name.equals(o.act, ignoreCase = true) }?.let { run(Skill.Music(it), after) { "" } }.orEmpty()
            }
        }
        // Hermes has usually said something already; the title is still worth hearing, and so is anything that went wrong.
        return listOf(o.say, more).filter { it.isNotEmpty() }.joinToString(" ")
    }

    /** What Spotify is playing, or was until this call began. */
    suspend fun now(): Tune? = spotify.playing()?.takeIf { it.on || System.currentTimeMillis() - it.at < 3 * 60_000 }?.tune

    // ---------- finding ----------

    private suspend fun begin(names: List<String>, after: (() -> Unit) -> Unit): String {
        if (names.isEmpty()) return "I couldn't think of songs for that. Try naming one."
        if (names.size == 1 && " - " !in names[0]) {
            val (from, songs) = find(Wish.read(names[0])) ?: return "I couldn't find ${names[0]} on Spotify."
            start(after, from, songs)
            return "Playing ${from?.spoken ?: songs[0].spoken}."
        }
        val songs = songs(names)
        if (songs.isEmpty()) return "I couldn't find those songs on Spotify."
        start(after, null, songs)
        return "Playing ${songs[0].spoken}${if (songs.size > 1) ", and ${songs.size - 1} more" else ""}."
    }

    private suspend fun songs(names: List<String>): List<Tune> = names.take(10).chunked(4).flatMap { few ->
        coroutineScope { few.map { n -> async { song(n.substringBeforeLast(" - "), n.substringAfterLast(" - ", "")) } }.awaitAll() }.filterNotNull()
    }.distinctBy { it.uri }

    private suspend fun song(name: String, by: String = ""): Tune? {
        val w = if (by.isEmpty()) Wish.read(name).takeIf { it.kind == Wish.Kind.Song } ?: Wish(Wish.Kind.Song, name) else Wish(Wish.Kind.Song, name, by)
        return best(w.name, w.by, spotify.search(listOf(w.name, w.by).filter { it.isNotEmpty() }.joinToString(" "), "track").getValue("track"))
    }

    /** Something to play as a whole, or songs. Null when there is no such thing; neither when Spotify should just carry on. */
    private suspend fun find(w: Wish): Pair<Tune?, List<Tune>>? = when (w.kind) {
        Wish.Kind.Anything, Wish.Kind.Loose -> null to emptyList()
        Wish.Kind.Liked -> spotify.liked().takeIf { it.isNotEmpty() }?.let { null to it.shuffled().take(15) }
        Wish.Kind.Playlist -> (own(w.name) ?: near(w.name, spotify.search(w.name, "playlist").getValue("playlist")))?.let { it to emptyList() }
        Wish.Kind.Album -> best(w.name, w.by, spotify.search("${w.name} ${w.by}".trim(), "album").getValue("album"))?.let { it to emptyList() }
        Wish.Kind.Show -> near(w.name, spotify.search(w.name, "show").getValue("show"))?.let { it to emptyList() }
        Wish.Kind.Artist -> near(w.name, spotify.search(w.name, "artist").getValue("artist"))?.let { it to emptyList() }
        Wish.Kind.Style -> { // "arijit songs" is an artist, "kannada songs" a playlist
            val artist = if (Wish.isStyle(w.name)) null else spotify.search(w.name, "artist").getValue("artist").firstOrNull { named(it, w.name) }
            val found = if (artist != null) emptyMap() else spotify.search("${Wish.english(w.name)} songs", "playlist", "track")
            (artist ?: found["playlist"]?.firstOrNull())?.let { it to emptyList<Tune>() } ?: found["track"]?.takeIf { it.isNotEmpty() }?.let { null to it }
        }
        Wish.Kind.Song -> {
            val found = if (w.by.isEmpty()) spotify.search(w.name, "track", "artist") else mapOf("artist" to emptyList(), "track" to spotify.search("${w.name} ${w.by}", "track").getValue("track"))
            val track = best(w.name, w.by, found.getValue("track"))
            val titled = track != null && plain(track.name).startsWith(plain(w.name))
            val artist = found.getValue("artist").firstOrNull()?.takeIf { same(it.name, w.name) || !titled && named(it, w.name) }
            own(w.name, exactly = true)?.let { it to emptyList<Tune>() } ?: artist?.let { it to emptyList<Tune>() } ?: track?.let { null to listOf(it) }
        }
    }

    private var lists: List<Tune> = emptyList()
    private var listed = 0L

    private suspend fun own(name: String, exactly: Boolean = false): Tune? {
        if (System.currentTimeMillis() - listed > 5 * 60_000) { lists = spotify.playlists(); listed = System.currentTimeMillis() }
        val mine = lists
        return mine.firstOrNull { same(it.name, name) } ?: if (exactly) null else mine.firstOrNull { plain(name) in plain(it.name) || plain(it.name).length > 3 && plain(it.name) in plain(name) }
    }

    private suspend fun make(asked: List<String>): String? {
        if (asked.size < 2) return null
        val songs = songs(asked.drop(1))
        if (songs.isEmpty()) return null
        val list = spotify.makePlaylist(asked[0].take(80), songs)
        listed = 0
        return "I made ${list.name} with ${songs.size} song${if (songs.size == 1) "" else "s"}. It's in your Spotify."
    }

    // ---------- the phone's part ----------

    private fun start(after: (() -> Unit) -> Unit, from: Tune? = null, songs: List<Tune> = emptyList(), shuffle: Boolean = false) = after { scope.launch { try { sound(from, songs, shuffle) } catch (e: Exception) { if (e is CancellationException) throw e; trouble(e) } } }

    /** Plays on this phone, so that it comes out of the glasses. Spotify has to be running for that, so it's opened if it isn't. */
    private suspend fun sound(from: Tune? = null, songs: List<Tune> = emptyList(), shuffle: Boolean = false) {
        val phone = phone() ?: run {
            if (!PhoneActions(app).open(SPOTIFY)) throw SpotifyError("Open Spotify on your phone once, then ask me again.")
            var found: Player? = null
            for (i in 1..12) { delay(800); found = phone(); if (found != null) break }
            found ?: throw SpotifyError("Spotify didn't open on your phone. Open it once, then ask me again.")
        }
        // Before, so that the first song isn't always the same one, and after for a player that was asleep until now.
        suspend fun mix() { if (shuffle) try { spotify.shuffle(true, phone.id) } catch (e: SpotifyError) { Diag.log("spotify: shuffle ${e.message}") } }
        mix()
        try {
            spotify.play(phone.id, from, songs)
        } catch (e: SpotifyError) {
            // "Play some music" with nothing to carry on with: something they like, then.
            val liked = if (from == null && songs.isEmpty() && e.status in listOf(403, 404) && e.reason != "PREMIUM_REQUIRED") spotify.liked().shuffled().take(15) else emptyList()
            if (liked.isEmpty()) throw e
            spotify.play(phone.id, null, liked)
        }
        mix()
        Diag.log("spotify: playing on ${phone.type}")
    }

    private suspend fun phone(): Player? {
        val names = listOfNotNull(AndroidSettings.Global.getString(app.contentResolver, AndroidSettings.Global.DEVICE_NAME), Build.MODEL).map(::plain)
        val phones = spotify.players().filter { it.type.equals("smartphone", ignoreCase = true) }
        return phones.firstOrNull { plain(it.name) in names } ?: phones.singleOrNull()
    }

    private suspend fun move(where: String): String {
        val players = spotify.players()
        val kind = mapOf("phone" to "smartphone", "glasses" to "smartphone", "laptop" to "computer", "computer" to "computer", "pc" to "computer", "tv" to "tv", "television" to "tv", "speaker" to "speaker", "watch" to "watch")
            .entries.firstOrNull { it.key in plain(where).split(" ") }?.value
        val to = players.firstOrNull { plain(where) in plain(it.name) } ?: players.firstOrNull { kind != null && kind in it.type.lowercase() }
            ?: return "I can't see ${where.ifEmpty { "that" }} in Spotify. Open Spotify on it first." + if (players.isEmpty()) "" else " I can see ${players.joinToString(" and ") { it.name }}."
        spotify.move(to.id)
        return "It's on ${to.name} now."
    }

    /** Whatever plays on this phone gets the button press, in any music app. If nothing does, Spotify may be playing somewhere else. */
    private suspend fun control(button: Int, remote: suspend (Spotify) -> Unit) {
        val elsewhere = spotify.connected && !audio.isMusicActive && runCatching { spotify.players().firstOrNull { it.active }?.type?.equals("smartphone", ignoreCase = true) == false }.getOrDefault(false)
        if (!elsewhere && (button != KeyEvent.KEYCODE_MEDIA_PLAY || !spotify.connected)) return key(button)
        try { remote(spotify) } catch (e: CancellationException) { throw e } catch (e: Exception) { Diag.log("music: ${e.message}"); key(button) }
    }

    private fun key(code: Int) { for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) audio.dispatchMediaKeyEvent(KeyEvent(action, code)) }

    /** It went wrong after the talking was over: the phone says so itself. */
    private fun trouble(e: Exception) { Diag.log("music: $e"); sorry(if (e is SpotifyError) e.message!! else "Something went wrong with the music.") }
    private fun sorry(why: String) { Status.log(why); CallService.say(why); app.desk.tell(why) }

    private inline fun honest(run: () -> String): String = try { run() } catch (e: SpotifyError) { e.message!! }

    companion object {
        const val SPOTIFY = "com.spotify.music"
        const val NOT_CONNECTED = "I can do that once Spotify is connected. It's in the app, under Devices."

        /** Small letters without accents or marks, so "Beyoncé" is "beyonce". */
        fun plain(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFKD).replace(Regex("[\\u0300-\\u036f]"), "").replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ").trim()
        fun same(a: String, b: String) = plain(a).isNotEmpty() && (plain(a) == plain(b) || plain(a).replace(" ", "") == plain(b).replace(" ", ""))
        /** Whether [who] can be meant by [name]: "arijit" is Arijit Singh. */
        fun named(who: Tune, name: String) = same(who.name, name) || " ${plain(name)} " in " ${plain(who.name)} "
        fun near(name: String, all: List<Tune>) = all.firstOrNull { same(it.name, name) } ?: all.firstOrNull { plain(name) in plain(it.name) } ?: all.firstOrNull()

        /** Spotify's own order is by popularity; the name that was said counts first. Extras such as "(From KGF)" don't count against it. */
        fun best(name: String, by: String, all: List<Tune>): Tune? = all.withIndex().maxByOrNull { (i, t) ->
            val title = plain(t.name.replace(Regex("\\s*[(\\[].*|\\s+-\\s+.*"), ""))
            val want = plain(name)
            (if (title == want) 40 else if (title.startsWith(want) || want.startsWith(title)) 20 else if (want in plain(t.name)) 10 else 0) +
                (if (by.isEmpty()) 0 else if (plain(by) in plain(t.by)) 50 else if (plain(by).split(" ").any { it.length > 2 && it in plain(t.by) }) 25 else 0) - i * 3
        }?.value
    }

    /** The lines about music at the end of an answer. [make]: the playlist's name, then its songs. */
    data class Lines(val say: String, val play: List<String> = emptyList(), val queue: List<String> = emptyList(), val make: List<String> = emptyList(), val act: String = "") {
        val none get() = play.isEmpty() && queue.isEmpty() && make.size < 2 && act.isEmpty()

        companion object {
            private val LINE = Regex("(?m)^${Reminder.MARKS}*(PLAY|QUEUE|PLAYLIST|MUSIC):[ \\t*]*(.*?)[ \\t*]*$")

            fun read(answer: String): Lines {
                val found = LINE.findAll(answer).associate { m -> m.groupValues[1] to m.groupValues[2].split("|").map { it.trim().trim('"', '*', '`').replace(Regex("^\\d+[.)] "), "").replace(" – ", " - ").replace(" — ", " - ") }.filter { it.isNotEmpty() } }
                return Lines(answer.replace(LINE, "").trim(), found["PLAY"].orEmpty(), found["QUEUE"].orEmpty(), found["PLAYLIST"]?.takeIf { it.size > 1 }.orEmpty(), found["MUSIC"]?.firstOrNull().orEmpty())
            }
        }
    }
}
