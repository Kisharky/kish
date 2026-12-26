package app.hermesglasses

/** One message, as the phone's notification shows it. */
data class WaLine(val who: String, val words: String, val at: Long)
/** One WhatsApp chat. [fresh]: how many of [said] nobody has heard or read yet. */
data class WaChat(val key: String, val name: String, val group: Boolean, val said: List<WaLine>, val fresh: Int)

enum class ChatAct { Read, From, Aloud, Quiet }

/** The words around WhatsApp: what a notification means, how it's read out, and which requests are about it. */
object WhatsAppWords {
    private val MANY = Regex("\\s*\\(\\d+ [^)]{2,40}\\)")
    private val SIGNS = Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{2B00}-\\x{2BFF}\\x{FE0F}\\x{200D}\\x{20E3}\\x{E0000}-\\x{E007F}\\x{200E}\\x{200F}\\x{202A}-\\x{202E}\\x{2066}-\\x{2069}]")
    private val LINK = Regex("https?://\\S+")
    private val THINGS = listOf("📷" to "a photo", "🎥" to "a video", "🎤" to "a voice message", "🎵" to "a sound", "📄" to "a document", "📍" to "their location", "👤" to "a contact", "💟" to "a sticker", "👾" to "a GIF", "📊" to "a poll")

    fun name(raw: String): String = raw.replace(MANY, "").replace(SIGNS, "").replace(Regex("\\s+"), " ").trim().ifEmpty { raw.trim() }

    /** "Cricket team (3 messages): Arjun" is a group, and Arjun wrote. */
    fun split(title: String): Pair<String, String> = title.replace(MANY, "").let { t -> t.lastIndexOf(": ").let { if (it > 0) t.substring(0, it).trim() to t.substring(it + 2).trim() else t.trim() to "" } }

    /** How a message sounds: a photo isn't "camera Photo", and nobody wants a link or ten hearts read out. */
    fun plain(words: String): String {
        val w = words.trim()
        THINGS.firstOrNull { w.startsWith(it.first) }?.let { (sign, what) ->
            val rest = w.removePrefix(sign).replace(SIGNS, "").replace(Regex("^\\s*(?:photo|video|voice message|audio|sticker|gif|document|location|live location|contact)\\b", RegexOption.IGNORE_CASE), "").replace(Regex("^\\s*\\([\\d:]+\\)"), "").trim(' ', ':', '-')
            return "($what${if (rest.isNotEmpty()) ": $rest" else ""})"
        }
        val said = w.replace(LINK, "(a link)").replace(SIGNS, "").replace(Regex("\\s+"), " ").trim()
        return said.ifEmpty { if (w.isEmpty()) "" else "(an emoji)" }
    }

    private fun end(s: String) = if (s.isNotEmpty() && s.last() in ".!?)…।") s else "$s."

    /** What one chat says. In a group with who said it, but not the same name over and over. */
    fun lines(t: WaChat, most: Int = 4, only: Int = t.said.size): String {
        val new = t.said.takeLast(only)
        val out = StringBuilder(if (new.size > most) "${new.size} messages, the last $most: " else "")
        var who = ""
        new.takeLast(most).forEach { s ->
            if (t.group && s.who != who) { out.append("${name(s.who)}: "); who = s.who }
            out.append(end(plain(s.words).take(600))).append(' ')
        }
        return out.toString().trim()
    }

    /** "Priya: I'm running late." Read out by the phone as it arrives. */
    fun arrived(t: WaChat, new: Int): String = if (t.group) "In ${t.name}, ${lines(t, 2, new)}" else "${t.name}: ${lines(t, 3, new)}"

    fun read(all: List<WaChat>): String {
        val new = all.filter { it.fresh > 0 }
        if (new.isEmpty()) return if (all.isEmpty()) "No new WhatsApp messages." else "Nothing new on WhatsApp. The last one was from ${all.first().name}."
        val few = new.take(4)
        return few.joinToString(" ") { t -> if (t.group) "In ${t.name}, ${lines(t, 3, t.fresh)}" else "${t.name} says: ${lines(t, 4, t.fresh)}" } +
            if (new.size > few.size) " And ${new.size - few.size} more chats: ${new.drop(few.size).take(4).joinToString(", ") { it.name }}." else ""
    }

    // ---------- requests ----------

    private val W = Regex("\\bwhat'?s ?apps?\\b|\\bwatsapp\\b|\\bwhats up (?=message|chat)|(?:ವಾಟ್ಸ್?|ವಾಟ್‌ಸ್?)[\\u200C\\u200D ]?(?:ಆ್ಯಪ್|ಆಪ್|ಅಪ್|ಆಪ|ಾಪ್|ಪ್|ಯಾಪ್)?[\\u0C80-\\u0CFF]*|(?:व्हाट्स|वॉट्स|व्हॉट्स|वाट्स)[\\u200C\\u200D ]?(?:ऐप|एप|अप|ऍप|ॲप|प)?[\\u0900-\\u097F]*")
    fun about(said: String) = W.containsMatchIn(said.lowercase())
    private fun even(t: String) = t.replace(W, "whatsapp").replace(Regex("\\s+"), " ").trim()

    private const val MSG = "(?:messages?|msgs?|texts?|chats?|whatsapps?|whatsapp messages?|whatsapp chats?)"
    private const val ON = "(?: (?:on|from|in|through) (?:my )?whatsapp| to me| for me| out loud| out| aloud| again| please| now| today| back| yet)*"
    private val READ = Regex("(?:(?:read|check|show|tell me|get|play)(?: me)?(?: out)?(?: my| the| all| any)*(?: new| latest| last| unread| recent)* $MSG|" +
        "(?:do i have|have i got|did i get|are there|is there|got|any)(?: any| a| some)?(?: new| unread)* $MSG|what(?:'s| is)(?: new| happening| up| going on)? (?:on|in) (?:my )?whatsapp|" +
        "who(?:'s| has| just)? (?:messaged|texted|written|wrote|whatsapp(?:ed)?)(?: me)?|(?:check|open|read) (?:my )?whatsapp)$ON|" +
        "(?:hosa |new )?(?:whatsapp|message|messages|whatsapp messages?) (?:odu|odi|nodu|nodi|torsu|check (?:maadu|maadi|madu|madi|karo)|bandideya|bandidya|idya|ideya|padho|padh do|sunao|dikhao|dekho|aaya kya|aaya hai kya|hai kya)|yaaru? message maadid(?:ru|aare|ara)|" +
        "(?:ಹೊಸ )?(?:whatsapp )?(?:ಮೆಸೇಜ್|ಮೆಸೇಜು|ಮೆಸೇಜಸ್|ಸಂದೇಶ)(?:ಗಳು|ಗಳನ್ನು|ಗಳನ್ನ|ಗಳ)? (?:ಓದು|ಓದಿ|ಓದಿಹೇಳು|ಇದ್ಯಾ|ಇದೆಯಾ|ಇದಾವಾ|ಬಂದಿದ್ಯಾ|ಬಂದಿದೆಯಾ|ಬಂತಾ|ಚೆಕ್ ಮಾಡು|ಚೆಕ್ ಮಾಡಿ|ತೋರಿಸು|ಹೇಳು)|whatsapp (?:ಓದು|ಓದಿ|ನೋಡು|ನೋಡಿ|ಚೆಕ್ ಮಾಡು|ಚೆಕ್ ಮಾಡಿ|ಅಲ್ಲಿ ಏನಿದೆ|ನಲ್ಲಿ ಏನಿದೆ|ಏನಿದೆ)|(?:ಯಾರು|ಯಾರಾದ್ರೂ|ಯಾರಾದರೂ) (?:ನಂಗೆ |ನನಗೆ )?ಮೆಸೇಜ್ ಮಾಡಿ(?:ದ್ರು|ದ್ರಾ|ದಾರೆ|ದ್ದಾರೆ|ದ್ದಾರಾ)|" +
        "(?:नए |नया |मेरे )?(?:whatsapp )?(?:के |का |पर )?(?:मैसेज|मेसेज|मैसेजेस|संदेश) (?:पढ़ो|पढ़ो|पढ़ दो|पढ़ दो|सुनाओ|दिखाओ|आया क्या|आए क्या|आया है क्या|है क्या|हैं क्या|चेक करो)|whatsapp (?:पढ़ो|पढ़ो|देखो|चेक करो|सुनाओ)|किसने मैसेज (?:किया|भेजा)")
    private const val WHO = "((?!my boss|my manager|my email|it\\b|this\\b|that\\b|the (?:sign|label|page|news|notes?)\\b|i\\b|you\\b|we\\b|he\\b|she\\b|they\\b|people\\b|everyone\\b|someone\\b|kish\\b|hermes\\b)[\\p{L}\\p{M}\\p{N}' ]{2,40}?)"
    private val FROM = listOf(
        Regex("(?:what|what all) (?:did|does|has|have) $WHO (?:say|said|write|written|send|sent|text|texted|message|messaged|want|reply|replied)(?: me| in the group)*$ON"),
        Regex("(?:any|is there a|are there|is there|do i have|did i get|have i got|got|check for|read|read me|show me)(?: any| a| the)?(?: new| latest| last)* (?:$MSG|reply|replies|word|news) from $WHO$ON"),
        Regex("(?:read|show|check)(?: me)?(?: out)? $WHO(?:'s|s'| s) (?:new |last |latest )?$MSG$ON"),
        Regex("(?:did|has|have) $WHO (?:reply|replied|write|written|text|texted|message|messaged|answer|answered|whatsapp)(?: me)?$ON"),
        Regex("$WHO(?: avaru| avru)? (?:enu|yenu|en|yen|enanta|yenanta) (?:helidru|heliddare|helida|helidlu|helidaare|kalsidru|kalisidru|kalsidaare|message maadidru|andru)"),
        Regex("$WHO ne kya (?:kaha|bola|likha|bheja)(?: hai)?"),
        Regex("$WHO(?: ಅವರು| ಅವ್ರು)? (?:ಏನು|ಏನ್|ಏನಂತ|ಏನೇನು) (?:ಹೇಳಿದ್ರು|ಹೇಳಿದರು|ಹೇಳಿದ್ದಾರೆ|ಹೇಳಿದ|ಹೇಳಿದ್ಲು|ಹೇಳಿದಳು|ಕಳಿಸಿದ್ರು|ಕಳಿಸಿದರು|ಕಳಿಸಿದ್ದಾರೆ|ಕಳಿಸಿದ|ಬರೆದ್ರು|ಮೆಸೇಜ್ ಮಾಡಿದ್ರು|ಅಂದ್ರು)"),
        Regex("$WHO ?(?:ಅವರಿಂದ|ಅವ್ರಿಂದ|ಯಿಂದ|ನಿಂದ|ಇಂದ|ಿಂದ) (?:ಏನಾದ್ರೂ |ಹೊಸ )?(?:ಮೆಸೇಜ್|whatsapp|ರಿಪ್ಲೈ) (?:ಬಂತಾ|ಬಂದಿದ್ಯಾ|ಬಂದಿದೆಯಾ|ಇದ್ಯಾ|ಇದೆಯಾ)"),
        Regex("$WHO ने क्या (?:कहा|बोला|लिखा|भेजा)(?: है)?"), Regex("$WHO का (?:कोई )?(?:मैसेज|मेसेज|जवाब|रिप्लाई) (?:पढ़ो|पढ़ो|सुनाओ|आया|आया क्या|आया है क्या)"),
    )
    private val ALOUD = Regex("(?:start |keep )?(?:read|reading|tell|announce|announcing)(?: me)?(?: out)?(?: my| the| all| every)*(?: new| incoming)* $MSG (?:as they (?:come|arrive)(?: in)?|when they (?:come|arrive)(?: in)?|out loud always|automatically)")
    private val QUIET = Regex("(?:stop|don't|no more) (?:read|reading|announcing|announce)(?: me)?(?: out)?(?: my| the| new)* $MSG(?: out| aloud| to me)*")

    /** What was asked, with who it's about. [t] is lower case without punctuation. */
    fun parse(t: String): Pair<ChatAct, String>? {
        val s = even(t)
        if (QUIET.matches(s)) return ChatAct.Quiet to ""
        if (ALOUD.matches(s)) return ChatAct.Aloud to ""
        if (READ.matches(s)) return ChatAct.Read to ""
        return FROM.firstNotNullOfOrNull { it.matchEntire(s)?.groupValues?.get(1)?.trim() }?.let { ChatAct.From to it }
    }

    // ---------- answers ----------

    private val REPLY = Regex("^(?:(?:hey )?(?:kish|keesh|quiche|kesh) |ok |okay |and |then |yes |please |can you |could you )*(?:reply|respond|answer|write back|text back|message back|say back)\\b(?: to)?(?: (?:him|her|them|it|that|this|back))?(?: (?:on|in) whatsapp)?(?: with| that| saying| and say| to say)?\\b *(.*)$")
    private val TELL = Regex("^(?:(?:hey )?(?:kish|keesh|quiche|kesh) |ok |okay |and |then |yes |please |can you |could you )*(?:tell|let|text|message|ask) (?:him|her|them)\\b(?: know)?(?: that)? *(.*)$|" +
        "(?:ಅವರಿಗೆ|ಅವ್ರಿಗೆ|ಅವಳಿಗೆ|ಅವ್ಳಿಗೆ|ಅವನಿಗೆ|ಅವ್ನಿಗೆ|ಅದಕ್ಕೆ).*(?:ಹೇಳು|ಹೇಳಿ|ಕಳಿಸು|ಕಳಿಸಿ|ರಿಪ್ಲೈ|ಉತ್ತರ)|(?:avarige|avrige|avalige|avanige|adakke) .*(?:helu|heli|kalsu|kalsi|reply)|(?:उसको|उनको|उसे|उन्हें).*(?:बोलो|बोल दो|कहो|जवाब|रिप्लाई|भेजो|भेज दो)|(?:usko|unko|use|unhe) .*(?:bolo|bol do|bhejo|reply|jawab)")

    /** "Tell her yes" and "reply that I'm coming" are about the chat that was just read. */
    fun isAnswer(said: String): Boolean { val s = even(said.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}' ]"), " ")); return REPLY.containsMatchIn(s) || TELL.containsMatchIn(s) }
    fun isReply(said: String): Boolean = REPLY.containsMatchIn(even(said.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}' ]"), " ")))

    /**
     * The message itself, when it was said word for word: "tell her I'm on my way" needs nobody to word it. Null for anything that
     * has to be turned round ("ask her if she's coming") or that comes with a wish ("politely").
     */
    fun exact(said: String): String? {
        val s = said.trim().trimEnd('.', ' ')
        val m = Regex("^(?:.*?\\b)?(?:tell|let|reply|respond|answer|text|message|whatsapp|write back|say)\\b.*?\\b(?:that|saying|say|know|him|her|them|back)[, ]+(?:that |know |saying )?(.+)$", RegexOption.IGNORE_CASE).find(s) ?: return null
        val words = m.groupValues[1].trim().trim('"', '“', '”')
        val mine = Regex("^(?:i|i'm|i’m|i'll|i’ll|i've|i’ve|we|we're|we’re|we'll|we’ll|yes|yeah|yep|no|nope|ok|okay|sure|thanks|thank you|sorry|see you|on my way|happy|good|great|congrat\\w*|haha|not|maybe|coming|done|will do|sounds good|perfect|no worries|no problem)\\b", RegexOption.IGNORE_CASE)
        if (!mine.containsMatchIn(words) || Regex("\\b(?:politely|nicely|formally|in (?:kannada|hindi|english|spanish|tamil|telugu|french|german))\\b", RegexOption.IGNORE_CASE).containsMatchIn(s) ||
            Regex("\\b(?:he|she|his|hers?|him)\\b", RegexOption.IGNORE_CASE).containsMatchIn(words)) return null
        return words.replaceFirstChar { it.uppercase() }.replace(Regex("\\bi\\b"), "I") + if (words.last().isLetterOrDigit() && words.length > 12) "." else ""
    }
}
