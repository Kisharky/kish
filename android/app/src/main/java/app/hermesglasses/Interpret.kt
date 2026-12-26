package app.hermesglasses

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.view.textclassifier.TextClassificationManager
import android.view.textclassifier.TextLanguage
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Live translation between the user, who speaks [mine], and someone next to them. [theirs]: empty when it's whatever they speak. */
data class Interpreting(val mine: String, val theirs: String = "") {
    val label get() = "${theirs.ifEmpty { "Any language" }} and $mine"
}

/** One side of a conversation on the screen. [mine]: in the user's own language. */
data class Subtitle(val mine: Boolean, val text: String)

/** The words around live translation, so they can be tested without a phone. */
object InterpretWords {
    /** Name, code, and how people call it in English, Kannada and Hindi. */
    private val LANGUAGES = listOf(
        Triple("English", "en", "english|ಇಂಗ್ಲಿಷ್|ಇಂಗ್ಲೀಷ್|ಆಂಗ್ಲ|अंग्रेज़ी|अंग्रेजी|इंग्लिश"), Triple("Kannada", "kn", "kannada|ಕನ್ನಡ|कन्नड़|कन्नड"), Triple("Hindi", "hi", "hindi|ಹಿಂದಿ|हिंदी|हिन्दी"),
        Triple("Tamil", "ta", "tamil|ತಮಿಳು|तमिल"), Triple("Telugu", "te", "telugu|ತೆಲುಗು|तेलुगु|तेलुगू"), Triple("Malayalam", "ml", "malayalam|ಮಲಯಾಳಂ|मलयालम"), Triple("Marathi", "mr", "marathi|ಮರಾಠಿ|मराठी"), Triple("Bengali", "bn", "bengali|bangla|ಬಂಗಾಳಿ|बंगाली"),
        Triple("Gujarati", "gu", "gujarati|ಗುಜರಾತಿ|गुजराती"), Triple("Punjabi", "pa", "punjabi|panjabi|ಪಂಜಾಬಿ|पंजाबी"), Triple("Urdu", "ur", "urdu|ಉರ್ದು|उर्दू"), Triple("Nepali", "ne", "nepali|ನೇಪಾಳಿ|नेपाली"), Triple("Sinhala", "si", "sinhala|sinhalese|ಸಿಂಹಳ|सिंहली"),
        Triple("Spanish", "es", "spanish|ಸ್ಪ್ಯಾನಿಷ್|स्पेनिश"), Triple("French", "fr", "french|ಫ್ರೆಂಚ್|फ्रेंच|फ़्रेंच"), Triple("German", "de", "german|ಜರ್ಮನ್|जर्मन"), Triple("Italian", "it", "italian|ಇಟಾಲಿಯನ್|इतालवी|इटालियन"), Triple("Portuguese", "pt", "portuguese|ಪೋರ್ಚುಗೀಸ್|पुर्तगाली"),
        Triple("Dutch", "nl", "dutch|ಡಚ್|डच"), Triple("Greek", "el", "greek|ಗ್ರೀಕ್|ग्रीक"), Triple("Russian", "ru", "russian|ರಷ್ಯನ್|रूसी|रशियन"), Triple("Ukrainian", "uk", "ukrainian"), Triple("Polish", "pl", "polish|ಪೋಲಿಷ್"), Triple("Turkish", "tr", "turkish|ಟರ್ಕಿಶ್|तुर्की"),
        Triple("Arabic", "ar", "arabic|ಅರೇಬಿಕ್|अरबी"), Triple("Persian", "fa", "persian|farsi|dari|ಪರ್ಷಿಯನ್|फ़ारसी|फारसी"), Triple("Hebrew", "he", "hebrew"), Triple("Mandarin", "zh", "mandarin|chinese|ಚೈನೀಸ್|चीनी|चाइनीज़"), Triple("Cantonese", "yue", "cantonese"), Triple("Japanese", "ja", "japanese|ಜಪಾನೀಸ್|ಜಪಾನಿ|जापानी"),
        Triple("Korean", "ko", "korean|ಕೊರಿಯನ್|कोरियन|कोरियाई"), Triple("Vietnamese", "vi", "vietnamese|ವಿಯೆಟ್ನಾಮೀಸ್|वियतनामी"), Triple("Thai", "th", "thai|ಥಾಯ್|थाई"), Triple("Indonesian", "id", "indonesian|bahasa"), Triple("Malay", "ms", "malay"), Triple("Filipino", "tl", "filipino|tagalog"), Triple("Swahili", "sw", "swahili"),
    )
    /** The ones on the screen to tap. Any other can be said. */
    val COMMON = listOf("", "Kannada", "Hindi", "Mandarin", "Vietnamese", "Greek", "Italian", "Spanish", "Arabic", "Tamil", "French")

    private val L = "(" + LANGUAGES.joinToString("|") { it.third } + ")"
    fun language(word: String): String? = LANGUAGES.firstOrNull { l -> Regex(l.third).matches(word) }?.first
    fun code(name: String): String = LANGUAGES.firstOrNull { it.first == name }?.second.orEmpty()

    private val START = Regex("(?:(?:start|begin|turn on|switch on|open|do|give me) (?:the |a |my )?(?:live )?|live )(?:translation|translating|translate|translator|interpreter|interpreting|subtitles)\\b(.*)|" +
        "(?:start|begin|keep) (?:the )?(?:translating|interpreting|translation)\\b(.*)|(?:translate|interpret)(?: this| the| our)? (?:conversation|talk|chat|meeting|live|everything)\\b(.*)|" +
        "(?:translate|interpret) (?:for (?:me|us)|between us|between .+|what (?:he|she|they|people|this (?:man|woman|person|guy|lady)|everyone)(?:'s| is| are|'re)? (?:say|says|saying|speaking|talking).*)(.*)|" +
        "(?:be|act as) (?:my|our|an|the) (?:interpreter|translator)\\b(.*)|(?:help me )?(?:talk|speak) (?:to|with) (?:him|her|them|this (?:man|woman|person|guy|lady)) in (.*)|" +
        "(?:live |ಲೈವ್ )?(?:translate|translation|ಅನುವಾದ|ಟ್ರಾನ್ಸ್ ?ಲೇಟ್|ಟ್ರಾನ್ಸ್‌ಲೇಟ್|ಟ್ರಾನ್ಸ್ಲೇಷನ್) (?:ಶುರು|ಸ್ಟಾರ್ಟ್|shuru|start) (?:ಮಾಡು|ಮಾಡಿ|maadu|maadi|madu|madi|karo)(.*)|(?:live|ಲೈವ್) (?:translate|ಅನುವಾದ|ಟ್ರಾನ್ಸ್ ?ಲೇಟ್) (?:ಮಾಡು|ಮಾಡಿ|maadu|maadi|karo)(.*)|" +
        "(?:लाइव |live )?(?:अनुवाद|ट्रांसलेशन|ट्रांसलेट) (?:शुरू|चालू) (?:करो|कर दो|कीजिए)(.*)|(?:लाइव|live) (?:अनुवाद|ट्रांसलेट) (?:करो|कर दो)(.*)")
    private val STOP = Regex("(?:(?:hey |ok |okay )?(?:kish|keesh|quiche|kesh) )?(?:(?:stop|end|finish|turn off|switch off|quit) (?:the |my )?(?:live )?(?:translating|translation|translator|interpreting|interpreter|subtitles)|that's enough translating|no more translating|" +
        "(?:ಅನುವಾದ|ಟ್ರಾನ್ಸ್ ?ಲೇಷನ್|ಟ್ರಾನ್ಸ್‌ಲೇಟ್|ಟ್ರಾನ್ಸ್ಲೇಟ್) (?:ನಿಲ್ಲಿಸು|ನಿಲ್ಲಿಸಿ|ಸಾಕು|ಸ್ಟಾಪ್ ಮಾಡು|ಮುಗಿಸು)|translat(?:e|ion|ing) (?:nillisu|nillisi|nilsu|saaku|saku|band karo|bandh karo)|(?:अनुवाद|ट्रांसलेशन|ट्रांसलेट) (?:बंद|बन्द|रोक|खत्म).*)|" +
        "(?:hey |ok |okay )?(?:kish|keesh|quiche|kesh) (?:stop|enough|that's enough|saaku|saku|ಸಾಕು|ನಿಲ್ಲಿಸು|बस|रुको)")

    private fun flat(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}' ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** "Live translate Spanish", "translate what they're saying". Null when it's something else, such as one sentence to translate. */
    fun start(said: String, mine: String): Interpreting? {
        val t = flat(said).replace(Regex("^(?:(?:hey|ok|okay|can you|could you|please|kish|keesh|quiche|kesh) )+"), "").replace(Regex(" (?:please|now)$"), "")
        if (!START.matches(t) || Regex("\\bmode\\b").containsMatchIn(t)) return null
        val named = Regex("(?<![\\p{L}\\p{M}])$L(?![\\p{L}\\p{M}])").findAll(t).mapNotNull { language(it.value) }.distinct().toList()
        // "Into Hindi" is about what the user wants to hear, "Spanish" about what the others speak.
        val into = Regex("(?:into|to|in) $L").find(t)?.groupValues?.get(1)?.let(::language)?.takeIf { "talk to" !in t && "speak to" !in t && "talk with" !in t && "speak with" !in t }
        val other = named.firstOrNull { it != into }
        return when {
            named.isEmpty() -> Interpreting(mine)
            other != null -> Interpreting(into ?: named.firstOrNull { it != other } ?: mine, other).let { if (it.mine == it.theirs) it.copy(theirs = "") else it }.let { if (into == null && mine in named) Interpreting(mine, named.first { n -> n != mine }.takeIf { named.size > 1 }.orEmpty()) else it }
            into == mine || named[0] == mine -> Interpreting(mine)
            else -> Interpreting(mine, named[0]) // "translate into Spanish" with nothing else: that's what the others need to hear
        }
    }

    fun stop(said: String): Boolean = flat(said).split(" ").let { w -> (1..minOf(7, w.size)).any { STOP.matches(w.takeLast(it).joinToString(" ")) } }

    /** What the user hears. */
    fun mine(l: Language): String = when (l) { Language.Kannada -> "Kannada"; Language.Hinglish -> "Hindi"; else -> "English" }

    /** For the voice, instead of everything it's told otherwise. */
    fun briefing(i: Interpreting): String {
        val them = i.theirs.ifEmpty { "another language" }
        return "LIVE INTERPRETER. For this whole call you are not an assistant. You are only an interpreter between the user, who speaks ${i.mine}, and people next to them, who speak $them${if (i.theirs.isEmpty()) ": notice which one, and keep to it" else ""}. " +
            "Translate everything you hear, while it is being said: start as soon as the first words make sense and don't wait for the end. Whenever you hear $them, say it in ${i.mine}. Whenever you hear ${i.mine}, say it in ${i.theirs.ifEmpty { "the other language" }}. " +
            "Say only the translation. No greeting, no comment, no answer, no question, no \"he says\", nothing about yourself. A question you hear is translated, never answered, also when it's about you. Say \"I\" when the speaker says \"I\". " +
            "Keep names, numbers, dates and prices exact, and keep it as short as what was said. Never hand anything to Hermes and use no tools, whatever is asked. Leave out what you can't make out. Stay silent while nobody speaks, and at the start."
    }

    private val ENGLISH = setOf("the", "is", "are", "you", "and", "to", "a", "i", "it", "in", "of", "that", "we", "for", "on", "have", "do", "can", "my", "your", "this", "not", "what", "with", "be", "was", "will", "how", "yes", "please", "it's", "i'm", "there", "at", "where", "me", "if", "don't", "would", "like")

    /** Whether [text] is in [mine]. Null while that can't be told yet. [detect]: the phone's own guess, a language code. */
    fun isMine(text: String, mine: String, detect: (String) -> String?): Boolean? {
        val letters = text.filter { it.isLetter() }
        if (letters.length < 3) return null
        val script = when {
            letters.any { it in '\u0C80'..'\u0CFF' } -> "Kannada"; letters.any { it in '\u0900'..'\u097F' } -> "Hindi"
            letters.any { it > '\u024F' && it !in '\u1E00'..'\u1EFF' } -> "" // some other script
            else -> null
        }
        if (script != null) return script == mine
        if (mine == "Kannada" || mine == "Hindi") return false // that would be in its own letters
        val words = text.lowercase().split(Regex("[^\\p{L}']+")).filter { it.isNotEmpty() }
        if (words.size < 2 && letters.length < 6) return null
        val code = detect(text)?.substringBefore('-')
        val english = words.count { it in ENGLISH }.toDouble() / words.size
        return when {
            mine != "English" -> code == code(mine)
            code == "en" || english >= 0.34 -> true
            code != null -> false
            words.size >= 4 -> english >= 0.2
            else -> null
        }
    }
}

/**
 * Where a translation is heard: what the others said in the user's ear, what the user said out loud from the phone for the others. The voice line
 * gives one sound for both, so it's taken out of the call and played from here. The words come a little before their sound.
 */
class Interpreter(context: Context, private val with: Interpreting, private val onAloud: (Boolean) -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val texts = context.getSystemService(TextClassificationManager::class.java)
    private val lock = Any()
    private val line = StringBuilder()
    private var mine: Boolean? = null
    private var ear: AudioTrack? = null
    private var room: AudioTrack? = null
    private var quiet = GAP // in frames of ten milliseconds
    private var aloud = false
    private val held = ArrayDeque<ShortArray>()
    /** Whether the phone may speak for the user. Off: everything stays in the ear. */
    @Volatile var speaks = true

    private fun detect(text: String): String? = runCatching {
        texts.textClassifier.detectLanguage(TextLanguage.Request.Builder(text).build()).takeIf { it.localeHypothesisCount > 0 }?.let { l -> l.getLocale(0).takeIf { l.getConfidenceScore(it) >= 0.5f }?.toLanguageTag() }
    }.getOrNull()

    /** The next words of the translation. Returns the line so far, for the screen. */
    fun said(piece: String, fresh: Boolean): Subtitle {
        if (fresh) line.clear()
        line.append(piece)
        val text = line.toString().trim()
        val now = InterpretWords.isMine(text, with.mine, ::detect)
        synchronized(lock) { if (fresh) mine = null; if (now != null) mine = now }
        return Subtitle(now ?: true, text)
    }

    private fun player(rate: Int, forRoom: Boolean): AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(if (forRoom) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setBufferSizeInBytes(rate / 5 * 2).setTransferMode(AudioTrack.MODE_STREAM).build().apply {
            if (forRoom) audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { preferredDevice = it }
            play()
        }

    /** Ten milliseconds of the voice, as they come. A stretch of speech is played on one side from its beginning to its end. */
    fun sound(data: ByteBuffer, rate: Int, channels: Int) {
        val all = data.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer().let { b -> ShortArray(b.remaining()).also { b.get(it) } }
        val frame = if (channels == 1) all else ShortArray(all.size / channels) { all[it * channels] }
        val loud = frame.any { it > 200 || it < -200 }
        synchronized(lock) {
            if (!loud && held.isEmpty()) {
                if (++quiet == GAP && aloud) { aloud = false; onAloud(false) }
                if (quiet < GAP) play(frame, rate)
                return
            }
            if (quiet >= GAP) { // a new stretch begins: its words say whose it is, and they may need a moment longer
                held.addLast(frame)
                if (mine == null && held.size < HOLD) return
                val toRoom = speaks && mine == false
                if (toRoom != aloud) { aloud = toRoom; onAloud(toRoom) }
                quiet = 0
                while (held.isNotEmpty()) play(held.removeFirst(), rate)
                return
            }
            quiet = if (loud) 0 else quiet + 1
            play(frame, rate)
        }
    }

    private fun play(frame: ShortArray, rate: Int) {
        val to = if (aloud) room ?: player(rate, true).also { room = it } else ear ?: player(rate, false).also { ear = it }
        to.write(frame, 0, frame.size, AudioTrack.WRITE_NON_BLOCKING)
    }

    fun close() = synchronized(lock) { listOf(ear, room).forEach { t -> runCatching { t?.release() } }; ear = null; room = null; if (aloud) onAloud(false) }

    private companion object {
        const val GAP = 45 // almost half a second of silence ends a stretch
        const val HOLD = 60
    }
}
