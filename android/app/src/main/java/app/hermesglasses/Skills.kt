package app.hermesglasses

/** How Hermes should behave. [briefing] goes to the voice when a call starts and to Hermes with every question. */
enum class Mode(val label: String, val hint: String, val briefing: String) {
    Assistant("Assistant", "Answers, web search, your phone and TV", ""),
    Translator("Translator", "Kannada, English, Hindi and more",
        "TRANSLATOR MODE. Translate what is said. Between Kannada and English, say the other language. If the user names a language, " +
            "translate into that one. Say only the translation, with no explanation, unless asked."),
    Games("Game", "Chess moves, card odds, rules referee",
        "GAMES MODE. Help with chess, cards and board games. When there is a photo, read the board or cards from it, say what you see in a " +
            "few words so mistakes are caught, then give one best move and a short reason. If the photo is unclear, say so and ask for another."),
    Cooking("Cooking", "Step-by-step recipes, swaps and timers",
        "COOKING MODE. Guide the user one short step at a time and wait for 'next'. Give amounts and times clearly. Mention food safety and " +
            "allergens when they matter. Offer a timer when a step needs waiting."),
    Interview("Interview practice", "Mock interviews with spoken feedback",
        "INTERVIEW PRACTICE MODE. Play a friendly interviewer. Ask one question at a time, listen, then give one strength and one thing to " +
            "improve before the next question. Ask first which role it is for. This is practice only; don't feed answers during a real interview."),
    Fitness("Workout", "Counting, pacing and motivation",
        "WORKOUT MODE. Be a short, upbeat training partner: suggest the next exercise, sets and rests. If the user mentions pain or dizziness, " +
            "tell them to stop and get it checked."),
    Tour("Tour guide", "Stories about where you are",
        "TOUR GUIDE MODE. Tell short, true, lively stories about the places and things the user sees or asks about. Say when you aren't sure."),
    Coding("Coding", "A hands-free thinking partner for code",
        "CODING MODE. Be a thinking partner for code: ask what matters, name the likely cause first, and describe code in words instead of reading it out."),
    Focus("Focus", "Very short answers, no small talk",
        "FOCUS MODE. Answer in ten words or fewer. No small talk."),
}

/** Things the phone does itself, worked out from what the user said. Everything else goes to Hermes. */
sealed interface Skill {
    data object Look : Skill
    data object Goodbye : Skill
    data class SwitchMode(val mode: Mode) : Skill
    data class Timer(val seconds: Int) : Skill
    data object CancelTimers : Skill
    data object TimeLeft : Skill
    data class Play(val what: String, val shuffle: Boolean = false) : Skill
    /** A trailer, highlights or anything asked for on YouTube: music apps don't have those. */
    data class Video(val what: String) : Skill
    data class Music(val act: MusicAct, val what: String = "") : Skill
    data class Navigate(val place: String, val how: Travel = Travel.Drive) : Skill
    data object NextTurn : Skill
    data object StopNavigating : Skill
    data class Tv(val action: TvAction, val what: String = "", val times: Int = 1) : Skill
    data class Message(val words: String) : Skill
    data class Call(val who: String) : Skill
    data object Book : Skill
    data object Song : Skill
    data class Watch(val what: String) : Skill
    data object StopWatching : Skill
    data object RememberThis : Skill
    data object Recall : Skill
    data class Screen(val act: ScreenAct, val what: String, val where: Where) : Skill
    /** Weather, calendar, reminders and the emails that matter. */
    data object Morning : Skill
    /** Something for Gmail, Calendar, Sheets or another app connected in Hermes. */
    data object Apps : Skill
    data class Stocktake(val act: StockAct, val count: Int = 0) : Skill
    data class Slides(val act: SlideAct) : Skill
    /** [what]: which light or plug, as it was said. [on] is null when only the brightness changes. */
    data class Light(val what: String, val on: Boolean?, val percent: Int? = null) : Skill
    data object SetupCheck : Skill
    /** Live translation, on or off. */
    data class Interpret(val how: Interpreting?) : Skill
    /** Reading WhatsApp. Answering is a [Message]. */
    data class Chats(val act: ChatAct, val who: String = "") : Skill
    /** Checks of samples, questions about the notes, work in the background and a bit of fun. */
    data class More(val what: Extra) : Skill
    data class Notes(val act: NoteAct, /** With the phone's own microphone. */ val phone: Boolean = false) : Skill
}

enum class StockAct { Count, Log, Undo, Fix, Total, Sheet, Share, Clear }
enum class SlideAct { Next, Back, Start, End }
/** [Asked]: "what did my boss want?", which is only about the notes if there are any. */
enum class NoteAct { Photo, Start, Finish, Read, Asked, Still }

enum class TvAction { VolumeUp, VolumeDown, Mute, On, Off, PlayPause, Home, Back, Play, OpenApp, Hdmi, Console }
enum class ScreenAct { Play, Show, Pause, Louder, Quieter, Mute }
enum class Where(val label: String) { Laptop("laptop"), Monitor("monitor"), Both("two screens"), Facing("screen") }

object Skills {
    /** In translator mode ordinary requests are words to translate, so only a goodbye, a mode or an explicit "read this" count. */
    fun parse(said: String, mode: Mode = Mode.Assistant, chats: Boolean = true, more: Boolean = true): Skill? {
        val skill = parse(said, chats, more)
        val explicit = skill == Skill.Goodbye || skill is Skill.SwitchMode || skill is Skill.Interpret || (skill is Skill.Notes && skill.act != NoteAct.Asked) || (skill is Skill.Chats && skill.act != ChatAct.From) || (skill == Skill.Look && READ.containsMatchIn(said.lowercase()))
        // "Play knight f3" is a move, and "skip this one" a question or a step: there, music has to be mentioned.
        val elsewhere = mode in listOf(Mode.Games, Mode.Cooking, Mode.Interview, Mode.Fitness, Mode.Coding) && (skill is Skill.Play || skill is Skill.Music) &&
            !ABOUT_MUSIC.containsMatchIn(said.lowercase())
        // "I planned the meetings" is an answer in a practice interview, not a question about the calendar.
        val told = mode == Mode.Interview && (skill == Skill.Apps || skill is Skill.Stocktake || skill is Skill.Light || skill is Skill.More)
        return skill.takeIf { (mode != Mode.Translator || explicit) && !elsewhere && !told }
    }

    private val ABOUT_MUSIC = Regex("song|music|track|album|playlist|artist|spotify|podcast|volume|loud|quiet|tune|haadu|hadu|gaan|ಹಾಡು|ಮ್ಯೂಸಿಕ್|ಸಾಂಗ್|ವಾಲ್ಯೂಮ್|ಸೌಂಡ್|गान|म्यूजिक")

    private val READ = Regex("\\b(?:read|translate|look at|photo|picture)\\b")

    /** [chats]: whether "any reply from Priya?" may be about WhatsApp. If she didn't write there, it's asked again without. [more]: the same for what may be in the notes. */
    private fun parse(said: String, chats: Boolean, more: Boolean): Skill? {
        val t = said.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}' ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (t.isEmpty()) return null
        if (more) ExtraWords.parse(said)?.let { return Skill.More(it) } // before goodbye, for "good night"
        if (isGoodbye(t)) return Skill.Goodbye
        if (InterpretWords.stop(said)) return Skill.Interpret(null)
        InterpretWords.start(said, "")?.let { return Skill.Interpret(it) }
        mode(t)?.let { return Skill.SwitchMode(it) }
        if (CANCEL_TIMER.containsMatchIn(t)) return Skill.CancelTimers
        if (TIME_LEFT.containsMatchIn(t)) return Skill.TimeLeft
        timer(t)?.let { return Skill.Timer(it) }
        val plain = t.replace(Regex(ASKED), "").replace(Regex(" (?:please|now|guru|maga|bro|for me)$"), "").trim()
        if (MORNING.matches(plain)) return Skill.Morning
        if (CHECK.matches(plain)) return Skill.SetupCheck
        NOTES.firstOrNull { it.second.matches(plain) }?.let { return Skill.Notes(it.first, it.first == NoteAct.Start && Regex("\\bphone\\b|ಫೋನ್|फोन|फ़ोन").containsMatchIn(plain)) }
        if (chats) WhatsAppWords.parse(plain)?.let { return Skill.Chats(it.first, it.second) }
        SLIDES.firstOrNull { it.second.containsMatchIn(plain) }?.let { return Skill.Slides(it.first) }
        stock(plain)?.let { return it }
        light(plain)?.let { return it }
        if (STOP_WATCH.containsMatchIn(t)) return Skill.StopWatching
        val spotify = t.replace(SPOTIFY, "spotify")
        val bare = spotify.replace(ON_SPOTIFY, " ").replace(Regex("\\s+"), " ").trim().ifEmpty { spotify }
        music(bare)?.let { return it }
        if (SONG.containsMatchIn(t)) return Skill.Song
        if (RECALL.containsMatchIn(t)) return Skill.Recall
        if (REMEMBER.containsMatchIn(t)) return Skill.RememberThis
        if (WATCH.any { it.containsMatchIn(t) }) return Skill.Watch(said.trim())
        screen(t)?.let { return it }
        tv(t)?.let { return it }
        if (Regex("\\b(?:need|get|send) (?:me )?(?:an ambulance|the police|the fire brigade)\\b").containsMatchIn(t)) return Skill.Call("an ambulance")
        if (BOOK.containsMatchIn(t)) return if (Regex("\\b(?:meeting|calendar)\\b").containsMatchIn(t)) Skill.Apps else Skill.Book
        call(t)?.let { return it }
        message(t, said)?.let { return it }
        navigate(t)?.let { return it }
        if (apps(t)) return Skill.Apps
        play(bare, onSpotify = bare != spotify)?.let { return it }
        if (LOOK.any { it.containsMatchIn(t) }) return Skill.Look
        return null
    }

    private const val DAY = "(?:today|tonight|tomorrow|this (?:week|weekend|morning|afternoon|evening)|next week|(?:on )?(?:mon|tues|wednes|thurs|fri|satur|sun)day)"
    private val MORNING = Regex("(?:a very )?(?:good morning|morning|gm|shubhodaya|subhodaya|shubh prabhat|suprabhat|ಶುಭೋದಯ|ಗುಡ್ ?ಮಾರ್ನಿಂಗ್|ಶುಭ ಮುಂಜಾನೆ|शुभ ?प्रभात|सुप्रभात|गुड ?मॉर्निंग)(?: $NAMES| guru| maga| everyone| ಕಿಶ್| ಗುರು| किश)?|" +
        "(?:give me |read me |tell me |what(?:'s| is) )?(?:my |the )?(?:morning|daily) (?:brief|briefing|update|report)|brief me(?: for (?:the day|today))?")
    private val CHECK = Regex("(?:run (?:a |the )?)?(?:setup|set up|system|self) check(?: up)?|check (?:yourself|everything|your ?self|the setup|your setup|that everything works)|is everything (?:working|okay|ok|connected|set up|fine)|" +
        "(?:ಸೆಟಪ್|ಸೆಟ್ ಅಪ್|setup) (?:ಚೆಕ್|check) (?:ಮಾಡು|ಮಾಡಿ|maadu|maadi|madu|madi)|ಎಲ್ಲಾ? ಸರಿ ?(?:ಇದ್ಯಾ|ಇದೆಯಾ|ಆಗಿದ್ಯಾ)|(?:सेटअप|सेट अप) चेक(?: करो)?|सब (?:कुछ )?ठीक है क्या")
    private val SLIDES = listOf(
        SlideAct.Next to "^(?:go to |move to |show |on to )?(?:the )?next slide$|^slide (?:next|munde|forward)$|^(?:munde|mundina|next|agli|agla) slide(?: (?:haaku|haaki|hogu|hogi|maadu|maadi|madi|torsu|dikhao|karo))?$|(?:ಮುಂದಿನ|ನೆಕ್ಸ್ಟ್|next) (?:ಸ್ಲೈಡ್|ಸ್ಲೈಡು)|(?:ಸ್ಲೈಡ್|slide) (?:ಮುಂದೆ|ಮುಂದಕ್ಕೆ)|(?:अगली|अगला|नेक्स्ट) स्लाइड",
        SlideAct.Back to "^(?:go to |go back to |show )?(?:the )?previous slide$|^(?:go )?back (?:a|one) slide$|^(?:go )?back to the (?:last|previous) slide$|^slide back$|^(?:hindina|pichli) slide(?: \\S+)?$|(?:ಹಿಂದಿನ|ಪ್ರೀವಿಯಸ್) (?:ಸ್ಲೈಡ್|ಸ್ಲೈಡು)|(?:ಸ್ಲೈಡ್|slide) (?:ಹಿಂದೆ|ಹಿಂದಕ್ಕೆ)|पिछली स्लाइड",
        SlideAct.Start to "^(?:start|begin|open|run) (?:the |my )?(?:slide ?show|slides|presentation)$|^(?:slide ?show|presentation) (?:shuru|start) (?:maadu|maadi|madi|karo)$|(?:ಪ್ರೆಸೆಂಟೇ[ಶಷ]ನ್|ಸ್ಲೈಡ್ ?ಶೋ) (?:ಶುರು|ಸ್ಟಾರ್ಟ್)|(?:प्रेजेंटेशन|स्लाइड ?शो) (?:शुरू|स्टार्ट)",
        SlideAct.End to "^(?:stop|end|exit|close|finish) (?:the |my )?(?:slide ?show|slides|presentation)$|(?:ಪ್ರೆಸೆಂಟೇ[ಶಷ]ನ್|ಸ್ಲೈಡ್ ?ಶೋ) (?:ನಿಲ್ಲಿಸ|ಮುಗಿಸ|ಸ್ಟಾಪ್|ಕ್ಲೋಸ್)|(?:प्रेजेंटेशन|स्लाइड ?शो) (?:बंद|खत्म)",
    ).map { it.first to Regex(it.second) }

    private const val PEOPLE = "(?:he|she|they|people|everyone|everybody|we|this|that|the (?:meeting|talk|briefing|conversation|manager|boss|teacher|doctor)|my (?:boss|manager|supervisor|teacher|lecturer|doctor))"
    private val NOTES = listOf(
        NoteAct.Finish to "(?:finish|stop|end|close|done with|i'm done with|that's it for|that's all for)(?: making| taking| writing)?(?: the| my| these)? notes?|(?:the )?notes (?:are )?(?:done|finished|off)|(?:stop|end|finish) (?:the )?recording|" +
            "(?:ನೋಟ್ಸ್|ನೋಟ್) (?:ಮಾಡೋದು )?(?:ನಿಲ್ಲಿಸು|ನಿಲ್ಲಿಸಿ|ಮುಗಿಸು|ಮುಗಿಸಿ|ಸಾಕು|ಸ್ಟಾಪ್.*|ಕ್ಲೋಸ್.*)|notes (?:maadodu )?(?:nillisu|nillisi|nilsu|mugisu|mugisi|saaku|saku|stop (?:maadu|maadi|karo))|(?:नोट्स|नोट) (?:बंद करो|बंद कर दो|खत्म करो|रोको|रोक दो|बस)|notes (?:band karo|khatam karo|roko)",
        NoteAct.Start to "(?:start |begin |keep |listen and )?(?:make|making|take|taking|write|writing|start|begin)(?: some| down| the| my| me| new| meeting| voice){0,2} notes(?: (?:of|on|about|from|for|during|while) (?:what )?$PEOPLE\\b.*)?(?: (?:with|on|through|from|using) (?:my |the )?(?:phone|glasses))?|" +
            "(?:note|write) down (?:what|everything)(?: $PEOPLE\\b.*)|notes on|(?:start |begin )?record(?:ing)?(?: (?:this|the)(?: (?:conversation|meeting|talk|briefing))?)?(?: (?:with|on) (?:my |the )?(?:phone|glasses))?|" +
            "(?:ಫೋನ್ ?(?:ಅಲ್ಲಿ|ನಲ್ಲಿ|ಇಂದ) )?(?:ನೋಟ್ಸ್|ನೋಟ್) (?:ಮಾಡು|ಮಾಡಿ|ಮಾಡೋ|ಮಾಡ್ಕೋ|ಮಾಡಿಕೋ|ಬರ್ಕೋ|ಬರಿ|ಬರೆದುಕೋ|ತಗೋ|ತೆಗೆದುಕೋ|ಶುರು ಮಾಡು|ಶುರು ಮಾಡಿ|ಸ್ಟಾರ್ಟ್ ಮಾಡು)|notes (?:maadu|maadi|madu|madi|maadko|madko|barko|bari|tago|tagoo|shuru maadu|start maadu)|" +
            "(?:फोन से |फ़ोन से )?(?:नोट्स|नोट) (?:बनाओ|बना लो|बनाना|लो|ले लो|लिखो|लिख लो|शुरू करो)|notes (?:banao|bana lo|lo|le lo|likho|likh lo|shuru karo)",
        NoteAct.Still to "(?:have you|did you|are you|have we) (?:still |already |just |also )?(?:made|make|making|taken|take|taking|got|get|written|write|writing|saved|save)(?: down)?(?: any| some| the| my| those)? notes?(?: .{0,30})?|are there any notes?(?: .{0,20})?|are you (?:still )?(?:making|taking) notes|(?:are|is) the notes? (?:still )?on|how long (?:have you been|are you) (?:making|taking) notes",
        NoteAct.Read to "(?:read|show|tell|give)(?: me)?(?: out)?(?: the| my)?(?: last| latest| new)? notes(?: back| again| out| to me| from today| from the meeting)*|what(?:'s| is| was| are| were| do| did)? (?:in )?(?:the|my)(?: last| latest)? notes(?: say)?|are (?:the|my) notes (?:ready|done yet)|" +
            "(?:ನೋಟ್ಸ್|ನೋಟ್) (?:ಓದು|ಓದಿ|ತೋರಿಸು|ಹೇಳು|ರೆಡಿ ಇದ್ಯಾ)|notes (?:odu|odi|torsu|helu)|(?:नोट्स|नोट) (?:पढ़ो|पढ़ दो|सुनाओ|दिखाओ)|notes (?:padho|sunao|dikhao)",
        NoteAct.Asked to "what (?:did|does|do) (?:my (?:boss|manager|supervisor|teacher|lecturer|doctor)) (?:say|want|ask|need|tell me|mention)(?: .{0,30})?|what (?:do|did) i have to do (?:for|after) (?:my (?:boss|manager)|the meeting)|what was (?:the meeting|that meeting) about",
    ).map { (act, r) -> act to Regex(r) }

    private const val STOCK = "(?:the |my |this |that )?(?:stock ?take|stock ?taking|stock ?list|stock ?count|inventory)"
    private val STOCKTAKE = listOf(
        StockAct.Sheet to "(?:put|send|save|add|export|copy|write|move) $STOCK (?:in|to|into|on|onto) .*(?:sheets?|spreadsheet|google)|(?:ಸ್ಟಾಕ್|stock).*(?:ಶೀಟ್|sheet).*(?:ಹಾಕ|ಸೇವ್|haak|save).*|(?:स्टॉक|stock).*(?:शीट|sheet).*(?:डाल|सेव|daal).*",
        StockAct.Share to "(?:share|send|export|download) (?:me )?$STOCK(?: list| as .*)?|(?:ಸ್ಟಾಕ್|stock) (?:ಶೇರ್|ಕಳಿಸ|share|kalis).*",
        StockAct.Clear to "(?:start|begin) (?:a |the )?new (?:stock ?take|stock ?list|inventory)|new stock ?take|(?:clear|reset|empty|wipe) $STOCK",
        StockAct.Total to "(?:read|read out|show|tell me|what(?:'s| is) (?:in|on)|how many (?:things |items )?(?:are |have i (?:logged |counted )?)?(?:in|on)) (?:me |out )?$STOCK(?: so far)?|what have i (?:logged|counted)(?: so far)?",
        StockAct.Count to "count (?:these|this|them|those|the (?!calories|days|hours|votes|money).{2,40}|all (?:of )?(?:these|this|them).*|(?:these|this) .{2,40})|how many .{2,40} (?:do you see|can you see|(?:are|is) (?:on|in) (?:this|the|that) (?:shelf|box|rack|pallet|carton|bin|crate|row|fridge)|are here|are in front of me)|" +
            "(?:(?:idanna|ivanna|idu|ivu|these|this) )?(?:count|enisu|enisi|lekka) ?(?:maadu|maadi|madu|madi|haaku|haaki|karo)?|(?:.{0,20} )?(?:ಎಣಿಸು|ಎಣಿಸಿ|ಎಣಿಸೋ|ಕೌಂಟ್ ಮಾಡು|ಕೌಂಟ್ ಮಾಡಿ|ಲೆಕ್ಕ ಹಾಕು|ಲೆಕ್ಕ ಹಾಕಿ)|(?:.{0,20} )?(?:गिनो|गिन दो|गिनकर बताओ|काउंट करो)",
        StockAct.Log to "log (?:this|these|it|them|that)(?: .{2,40})?|(?:add|put) (?:this|these|it|them|that) (?:to|in|on|into) (?:the |my )?(?:stock ?take|stock(?: ?list)?|inventory|sheet|spreadsheet|count)|(?:(?:idanna|ivanna|idu|ivu) )?log (?:maadu|maadi|madu|madi|karo)|(?:.{0,20} )?(?:ಲಾಗ್ ಮಾಡು|ಲಾಗ್ ಮಾಡಿ|ಸ್ಟಾಕ್ ?ಗೆ (?:ಸೇರಿಸು|ಹಾಕು))|(?:.{0,20} )?(?:लॉग करो|लॉग कर दो|स्टॉक में (?:डालो|जोड़ो))",
        StockAct.Undo to "(?:undo|remove|delete|scrap|scratch) (?:the |that )?(?:last(?: one| row| item| count| entry)?|that(?: one| row| item)?)|undo|ಕೊನೇದು ತೆಗಿ|ಕೊನೆಯದು ತೆಗೆ|konedu tegi|आखिरी (?:वाला )?हटाओ",
        StockAct.Fix to "(?:no |nope |actually |sorry |wrong )*(?:(?:make|change|correct|fix|set) (?:it|that|the count)(?: to)?|(?:it's|it is|that's|there are|there's)) (?:actually |only )?(\\d{1,5}|[a-z]+(?: [a-z]+)?)|" +
            "(?:(?:ಇಲ್ಲ|ಅಲ್ಲ|ಅದನ್ನ|ಅದನ್ನು|ಅದು|illa|alla|adanna|नहीं|इसे|उसे|nahi) )*(\\d{1,5}|[\\p{L}\\p{M}]+) (?:ಮಾಡು|ಮಾಡಿ|ಮಾಡೋ|ಅಂತ ಹಾಕು|ಅಂತ ಹಾಕಿ|maadu|maadi|madu|madi|करो|कर दो|karo|kar do)",
    ).map { (act, r) -> act to Regex("^(?:$r)$") }

    private fun stock(t: String): Skill? = STOCKTAKE.firstNotNullOfOrNull { (act, r) ->
        val m = r.find(t) ?: return@firstNotNullOfOrNull null
        if (act != StockAct.Fix) Skill.Stocktake(act)
        else count(m.groupValues[1].ifEmpty { m.groupValues[2] })?.let { Skill.Stocktake(act, it) }
    }

    private val UP_TO_20 = listOf(
        "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty",
        "ಒಂದು ಎರಡು ಮೂರು ನಾಲ್ಕು ಐದು ಆರು ಏಳು ಎಂಟು ಒಂಬತ್ತು ಹತ್ತು ಹನ್ನೊಂದು ಹನ್ನೆರಡು ಹದಿಮೂರು ಹದಿನಾಲ್ಕು ಹದಿನೈದು ಹದಿನಾರು ಹದಿನೇಳು ಹದಿನೆಂಟು ಹತ್ತೊಂಬತ್ತು ಇಪ್ಪತ್ತು",
        "ondu eradu mooru naalku aidu aaru elu entu ombattu hattu hannondu hanneradu hadimooru hadinaalku hadinaidu hadinaaru hadinelu hadinentu hattombattu ippattu",
        "एक दो तीन चार पांच छह सात आठ नौ दस ग्यारह बारह तेरह चौदह पंद्रह सोलह सत्रह अठारह उन्नीस बीस",
    ).map { it.split(" ") }
    private val TENS = listOf("twenty thirty forty fifty sixty seventy eighty ninety", "ಇಪ್ಪತ್ತು ಮೂವತ್ತು ನಲವತ್ತು ಐವತ್ತು ಅರವತ್ತು ಎಪ್ಪತ್ತು ಎಂಬತ್ತು ತೊಂಬತ್ತು", "बीस तीस चालीस पचास साठ सत्तर अस्सी नब्बे").map { it.split(" ") }

    /** "14", "fourteen", "twenty four", "ಹದಿನಾಲ್ಕು", "चौदह". */
    internal fun count(said: String): Int? {
        said.toIntOrNull()?.let { return it }
        if (said in listOf("a hundred", "one hundred", "hundred", "ನೂರು", "सौ")) return 100
        UP_TO_20.forEach { l -> l.indexOf(said).takeIf { it >= 0 }?.let { return it + 1 } }
        TENS.forEach { l -> l.indexOf(said).takeIf { it >= 0 }?.let { return (it + 2) * 10 } }
        val (ten, one) = said.split(" ").takeIf { it.size == 2 }?.let { TENS[0].indexOf(it[0]) to UP_TO_20[0].indexOf(it[1]) } ?: return null
        return if (ten >= 0 && one in 0..8) (ten + 2) * 10 + one + 1 else null
    }

    private const val LAMP = "(?:lights?|lamps?|bulbs?|plugs?|sockets?|power ?points?|fans?|heaters?|tube ?lights?|led strips?|light strips?|batti|deepa|pankha|ಲೈಟ್ಸ್|ಲೈಟ್|ಲೈಟು|ದೀಪ|ಫ್ಯಾನ್|ಪ್ಲಗ್|ಬಲ್ಬ್|लाइट|लाइट्स|बत्ती|बल्ब|पंखा|प्लग|लैंप)"
    private const val ON = "(?:on|chaa?lu|ಆನ್|ऑन|चालू)"
    private const val OFF = "(?:off|aaf|band|ಆಫ್|ऑफ|बंद|बन्द)"
    private const val DOING = "(?: (?:maadu|maadi|madu|madi|maado|karo|kar do|ಮಾಡು|ಮಾಡಿ|ಮಾಡೋ|करो|कर दो))?"
    private val LIGHTS = listOf(
        true to "(?:turn|switch|put) on (.*\\b$LAMP.*)|(?:turn|switch|put) (.*\\b$LAMP.*) on|((?:.* )?$LAMP) $ON$DOING|((?:.* )?$LAMP) (?:haaku|haaki|jalao|jala do|ಹಾಕು|ಹಾಕಿ|जलाओ|जला दो)",
        false to "(?:turn|switch|put) (?:off|out) (.*\\b$LAMP.*)|(?:turn|switch) (.*\\b$LAMP.*) off|((?:.* )?$LAMP) $OFF$DOING|((?:.* )?$LAMP) (?:aa?ri?s[ui]|bujhao|bujha do|ಆರಿಸು|ಆರಿಸಿ|ಆರ್ಸು|ಆಫ್|बुझाओ|बुझा दो)",
    ).map { (on, r) -> on to Regex("^(?:$r)$") }
    private val DIM = Regex("^(?:dim|brighten|set|turn|make|change|put) (.*\\b(?:lights?|lamps?|bulbs?).*?)(?: (?:down|up))?(?: (?:to|at) (\\d{1,3})(?: ?percent| per cent)?)?(?: brightness)?$|^((?:.* )?(?:ಲೈಟ್|लाइट|light)) (\\d{1,3}) ?(?:percent|ಪರ್ಸೆಂಟ್|परसेंट|per cent)(?: .*)?$")

    /** Lights and plugs, by what they are called. "Turn on the coffee machine" is for [Lights], which knows the names. */
    private fun light(t: String): Skill? {
        if (Regex("\\b(?:traffic|flash|torch|head|tail|high|spot) ?lights?\\b|\\b(?:tv|television|laptop|computer|phone)\\b").containsMatchIn(t)) return null
        LIGHTS.firstNotNullOfOrNull { (on, r) -> r.find(t)?.let { m -> Skill.Light(m.groupValues.drop(1).first { it.isNotEmpty() }.trim(), on) } }?.let { return it }
        val m = DIM.find(t) ?: return null
        val what = m.groupValues[1].ifEmpty { m.groupValues[3] }.trim()
        val percent = (m.groupValues[2].ifEmpty { m.groupValues[4] }).toIntOrNull()?.coerceIn(1, 100) ?: if (t.startsWith("dim")) 25 else if (t.startsWith("brighten")) 100 else return null
        return Skill.Light(what, null, percent)
    }

    private val APPS = listOf(
        "\\b(?:e ?mails?|gmail|inbox|unread)\\b", "\\b(?:calendar|calender|appointments?|meetings?|(?:my|the) (?:schedule|agenda|diary))\\b", "\\bgoogle (?:sheets?|docs?|drive|tasks?|slides?|calendar)\\b|\\bspreadsheets?\\b|\\bmy (?:to do list|to dos|tasks)\\b|\\bnotion\\b",
        "\\bwhat(?:'s| is| do i have| have i got|s)(?: happening| planned| going)? (?:on )?(?:for )?$DAY$", "\\bwhat does my (?:day|week|morning|afternoon) look like\\b", "\\b(?:am i|when am i) (?:free|busy|available)\\b", "\\b(?:any|a) (?:reply|replies|response|word|news) (?:from|yet from)\\b|\\b(?:did|has) .{2,40} (?:reply|replied|write back|written back|respond|responded|get back to me|got back to me)\\b",
        "\\b(?:move|push|shift|cancel|reschedule|delay) (?:my |the )?(?:\\d{1,2}(?: ?\\d{2})? ?(?:am|pm|o'?clock|a m|p m)|(?:one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve) (?:am|pm|o'?clock|p m|a m)|.{2,30} (?:meeting|appointment|call|interview|session|booking))\\b",
        "ಇ ?ಮೇಲ್|ಈ ?ಮೇಲ್|ಜಿ ?ಮೇಲ್|(?:^| )ಮೇಲ್(?:ಗಳು)?(?= |$)|ಇನ್ ?ಬಾಕ್ಸ್|ಕ್ಯಾಲೆಂಡರ್|ಮೀಟಿಂಗ್|ಅಪಾಯಿಂಟ್ ?ಮೆಂಟ್|ಸ್ಪ್ರೆಡ್ ?ಶೀಟ್|(?:ಇವತ್ತು|ನಾಳೆ|ಇಂದು) (?:ಏನ್|ಏನು|ಏನೇನ್|ಏನೇನು) ?(?:ಇದೆ|ಇದೇ|ಪ್ಲಾನ್)|(?:ಇವತ್ತು|ನಾಳೆ|ಇಂದು) ಏನಿದೆ|\\b(?:ivattu|naale|nale) (?:en|enu|yen|yenu|enen) ?(?:ide|idhe|plan)\\b",
        "ई ?मेल|जी ?मेल|(?:^| )मेल (?:आया|आई|आए|भेज|पढ़|देख)|इनबॉक्स|कैलेंडर|मीटिंग|अपॉइंटमेंट|(?:आज|कल) (?:क्या|मेरा क्या) (?:है|प्लान)|\\b(?:aaj|kal) kya (?:hai|plan)\\b",
    ).map { Regex(it) }
    /** Not about the user's own apps, or for the phone: reminders, what is seen, and general questions. */
    private val NOT_APPS = Regex("\\bremind|\\breminder|\\balarm|ನೆನಪಿ|ರಿಮೈಂ|याद दिला|रिमाइ|\\b(?:read|translate|look at|scan) (?:this|these)\\b|^(?:what(?:'s| is| are)|who (?:invented|made)|how (?:do|does|can|to)|why) (?:an? |the best |good )?(?:e ?mails?|calendars?|spreadsheets?|meetings?|gmail|notion|you )\\b|\\bhow (?:do|can|should) (?:i|you|we)\\b")
    private fun apps(t: String) = !NOT_APPS.containsMatchIn(t) && APPS.any { it.containsMatchIn(t) }

    /** Said right after the apps answered: "reply to her that I'm free", "tell her yes", "delete it", "what time was that?". */
    fun followsUp(said: String) = Regex("^(?:$NAMES |ok |okay |and |then |yes |please |can you |could you )*(?:reply|answer|respond|write back|forward|move|push|cancel|delete|archive|reschedule|accept|decline|open|read) (?:it|that|them|to|her|him|the|this|back|all)\\b|^(?:$NAMES |ok |okay |and |then |yes |please |can you |could you )*(?:tell|let) (?:him|her|them)\\b|^(?:and )?(?:who|what|when|where)(?:'s| is| was| did| does)? (?:it|that|they|he|she|else|time|the (?:first|second|last|next) one)\\b|" +
        "(?:ಅದಕ್ಕೆ|ಅವರಿಗೆ|ಅವಳಿಗೆ|ಅವನಿಗೆ) (?:ರಿಪ್ಲೈ|ಉತ್ತರ|.*ಹೇಳ[ುಿ])|(?:ಅದನ್ನ|ಅದನ್ನು) (?:ಡಿಲೀಟ್|ಮೂವ್|ಕ್ಯಾನ್ಸಲ್|ಓದು)|(?:उसको|उनको|उसे|उन्हें) (?:जवाब|रिप्लाई|.*(?:बोलो|बोल दो|बता दो|कह दो|लिख दो))").containsMatchIn(said.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}']+"), " ").trim())

    private const val NAMES = "(?:hermes|kish|keesh|quiche|kesh)" // how the voice tends to spell it
    private const val NAME = "(?: $NAMES)?"
    private val CALLED = Regex("^(?:hey |hi |ok |okay )?$NAMES ")
    private val BYE = Regex("^(?:ok |okay |sari |thanks |thank you |alright )*(?:bye|bye bye|goodbye|good bye|good night|stop listening|go to sleep|that's all|that is all|nothing else|saaku|saku|ಸಾಕು|ಬೈ|ಆಯ್ತು ಬೈ)$NAME(?: bye| thanks| thank you| for now)*$")

    /** Only a whole goodbye counts, so "how do I say goodbye in Kannada" doesn't end the call. */
    private fun isGoodbye(t: String) = BYE.matches(t.replace(CALLED, ""))

    private val MODE_NAMES = listOf(
        Mode.Translator to "translat(?:or|e|ion)", Mode.Games to "(?:game|games|chess|gaming)", Mode.Cooking to "(?:cooking|cook|kitchen|recipe)",
        Mode.Interview to "(?:interview|interview practice|practice interview|mock interview)", Mode.Fitness to "(?:workout|fitness|gym|exercise)",
        Mode.Coding to "(?:coding|code|programming)", Mode.Tour to "(?:tour|tour guide|guide|tourist)", Mode.Focus to "(?:focus|quiet|short)", Mode.Assistant to "(?:normal|assistant|regular|default)",
    ).map { (m, w) -> m to Regex("(?:\\b$w mode\\b)") }

    private fun mode(t: String): Mode? {
        if (Regex("\\bwhat(?:'s| is)?\\b.*\\bmode\\b|\\bwhich mode\\b").containsMatchIn(t)) return null
        return MODE_NAMES.firstOrNull { it.second.containsMatchIn(t) }?.first
    }

    private val CANCEL_TIMER = Regex("\\b(?:cancel|stop|clear|delete|turn off)\\b.*\\btimers?\\b|(?:ಟೈಮರ್|\\btimer) (?:ಕ್ಯಾನ್ಸಲ್|ನಿಲ್ಲಿಸ|ಆಫ್|cancel|nillis|off)|टाइमर (?:बंद|कैंसल|रोक)")
    private val TIME_LEFT = Regex("\\b(?:how (?:long|much)|time left|when (?:is|does|will))\\b.*\\btimer\\b|\\btimer\\b.*\\b(?:left|eshtu)\\b|ಟೈಮರ್.*ಎಷ್ಟು|ಎಷ್ಟು.*ಟೈಮರ್|टाइमर.*कितना")
    private val WORDS = mapOf(
        "a" to 1.0, "an" to 1.0, "one" to 1.0, "ondu" to 1.0, "two" to 2.0, "eradu" to 2.0, "three" to 3.0, "mooru" to 3.0, "four" to 4.0,
        "naalku" to 4.0, "nalku" to 4.0, "five" to 5.0, "aidu" to 5.0, "six" to 6.0, "aaru" to 6.0, "seven" to 7.0, "elu" to 7.0, "eight" to 8.0,
        "entu" to 8.0, "nine" to 9.0, "ombattu" to 9.0, "ten" to 10.0, "hattu" to 10.0, "eleven" to 11.0, "twelve" to 12.0, "fifteen" to 15.0,
        "hadinaidu" to 15.0, "twenty" to 20.0, "ippattu" to 20.0, "twenty five" to 25.0, "thirty" to 30.0, "moovattu" to 30.0, "forty" to 40.0,
        "forty five" to 45.0, "fifty" to 50.0, "sixty" to 60.0, "ninety" to 90.0, "half an" to 0.5, "half a" to 0.5,
    )
    private val NUMBER = (WORDS.keys.sortedByDescending { it.length } + "\\d{1,3}").joinToString("|", "(", ")")
    private val PART = Regex("\\b$NUMBER (hours?|hrs?|minutes?|mins?|nimisha|seconds?|secs?|gante)\\b( and a half)?")

    /** The same in Kannada and Hindi letters: "ಐದು ನಿಮಿಷ ಟೈಮರ್ ಹಾಕು", "दस मिनट का टाइमर लगाओ". */
    private val WORDS2 = mapOf("ಒಂದು" to 1.0, "ಎರಡು" to 2.0, "ಮೂರು" to 3.0, "ನಾಲ್ಕು" to 4.0, "ಐದು" to 5.0, "ಆರು" to 6.0, "ಏಳು" to 7.0, "ಎಂಟು" to 8.0, "ಒಂಬತ್ತು" to 9.0,
        "ಹತ್ತು" to 10.0, "ಹದಿನೈದು" to 15.0, "ಇಪ್ಪತ್ತು" to 20.0, "ಇಪ್ಪತ್ತೈದು" to 25.0, "ಮೂವತ್ತು" to 30.0, "ನಲವತ್ತು" to 40.0, "ನಲವತ್ತೈದು" to 45.0, "ಅರ್ಧ" to 0.5,
        "एक" to 1.0, "दो" to 2.0, "तीन" to 3.0, "चार" to 4.0, "पाँच" to 5.0, "पांच" to 5.0, "छह" to 6.0, "सात" to 7.0, "आठ" to 8.0, "नौ" to 9.0, "दस" to 10.0,
        "पंद्रह" to 15.0, "बीस" to 20.0, "पच्चीस" to 25.0, "तीस" to 30.0, "चालीस" to 40.0, "पैंतालीस" to 45.0, "आधा" to 0.5, "आधे" to 0.5)
    private val PART2 = Regex("(?:^| )(${WORDS2.keys.sortedByDescending { it.length }.joinToString("|")}|\\d{1,3}) ?(ನಿಮಿಷ|ಮಿನಿಟ್|ಮಿನಿಟು|ಗಂಟೆ|ಅವರ್|ಸೆಕೆಂಡ್|मिनट|घंटे|घंटा|सेकंड)")

    private fun timer2(t: String): Int? {
        if (!Regex("ಟೈಮರ್|टाइमर|\\btimer\\b").containsMatchIn(t)) return null
        return PART2.findAll(t).sumOf { m ->
            (WORDS2[m.groupValues[1]] ?: m.groupValues[1].toDouble()) * when (m.groupValues[2]) { "ಗಂಟೆ", "ಅವರ್", "घंटे", "घंटा" -> 3600.0; "ಸೆಕೆಂಡ್", "सेकंड" -> 1.0; else -> 60.0 }
        }.toInt().takeIf { it in 1..86_400 }
    }

    private fun timer(t: String): Int? {
        timer2(t)?.let { return it }
        if (!Regex("\\b(?:timer|alarm|remind me|wake me)\\b").containsMatchIn(t)) return null
        if (Regex("\\b(?:how long|how much|time left)\\b").containsMatchIn(t)) return null
        // "in ten minutes to call mum" and "at 7" are reminders: Hermes works out what and when, and the phone keeps them.
        if (Regex("\\bremind me\\b.*\\b(?:to|about|that)\\b").containsMatchIn(t)) return null
        val seconds = PART.findAll(t).sumOf { m ->
            val n = WORDS[m.groupValues[1]] ?: m.groupValues[1].toDouble()
            val unit = when (m.groupValues[2].first()) { 'h', 'g' -> 3600.0; 'm', 'n' -> 60.0; else -> 1.0 }
            (n + if (m.groupValues[3].isNotEmpty()) 0.5 else 0.0) * unit
        }.toInt()
        return seconds.takeIf { it in 1..86_400 }
    }

    private const val ASKED = "^(?:(?:hey |hi |ok |okay )?$NAMES )?(?:please |can you |could you |will you )*"
    private val SONG = Regex("\\b(?:what|which|name|yaav|yaava)(?:'s| is)? (?:this |that |the )?(?:song|music|track|tune|haadu|hadu)\\b(?! (?:should|to|do|did|was|were|are|can))|\\bshazam\\b|^who(?:'s| is)? (?:singing|sings|sang)(?: this| that| it)?(?: song| one)?$|ಇದು ಯಾವ (?:ಹಾಡು|ಸಾಂಗ್)|ಯಾವ (?:ಹಾಡು|ಸಾಂಗ್) ಇದು|(?:यह|ये) कौन सा गाना")
    private val RECALL = Regex("\\bwhere (?:did|have|do|had) (?:i|we) .{0,30}\\b(?:leave|left|put|park|parked|keep|kept|see|seen)\\b|\\bwhere(?:'s| is| are) my\\b|" +
        "\\bhave you seen my\\b|\\bwhat did (?:i|you) see\\b|\\belli (?:itte|ittidini|ittidde|bitte|bittidini)\\b")
    private val REMEMBER = Regex("\\bremember (?:this|what you see|what i see|where (?:i|my|the|this))\\b|\\bremember (?:that )?i(?:'m|'ve| am| have)? (?:just )?(?:put|putting|left|leaving|parked|parking|kept|keeping)\\b|" +
        "\\bi(?:'m|'ve| am| have)? (?:just )?(?:parked|parking|leaving my|left my|putting my|put my) .{0,30}\\bhere\\b")
    private val STOP_WATCH = Regex("\\b(?:stop|cancel) (?:watching|looking|the watch)\\b")
    // Only things that can be seen arriving or changing; "tell me when the match starts" is a question for the web.
    private val WATCH = listOf(
        Regex("\\b(?:tell|alert|notify|warn|remind) me (?:when|if|once|as soon as) .{2,80}\\b(?:shows? up|comes?|arrives?|appears?|turns? (?:up|green|red)|is here|gets? here|opens up|lights up)\\b"),
        Regex("\\blet me know (?:when|if|once) .{2,80}\\b(?:shows? up|comes?|arrives?|appears?|turns? (?:up|green|red)|is here|gets? here)\\b"),
        Regex("\\b(?:watch|look out|keep an eye|keep watch|keep a lookout) (?:out )?(?:for|on) .+"),
        Regex("\\b(?:tell|let) me (?:know )?when you see\\b"), Regex("\\bband(?:re|aaga|aga) heli\\b"),
    )
    private val BOOK = Regex(ASKED + "(?:help me )?(?:book|reserve) (?:me |us )?(?:in )?(?:a|an|the|my|some|two|three|four|tickets?|it|that|this|appointment)\\b(?! (?:called|by|about))")

    private fun call(t: String): Skill? {
        val who = Regex(ASKED + "(?:call|phone|ring|dial) (.{2,60})$").find(t)?.groupValues?.get(1)
            ?: Regex("^(.{2,40}?) ?ge (?:call|phone) (?:maadi|madi|maadu|madu|maado|haaki|haaku)(?: guru| maga| please)?$").find(t)?.groupValues?.get(1)
            ?: Regex("^(.{1,40}?) ?(?:ನಿಗೆ|ಂಗೆ|ಗೆ) (?:ಒಂದು )?(?:ಕಾಲ್|ಫೋನ್|ಕರೆ) (?:ಮಾಡು|ಮಾಡಿ|ಮಾಡೋ|ಹಾಕು|ಹಾಕಿ)(?: ಗುರು| ಮಗಾ)?$").find(t)?.groupValues?.get(1)
            ?: Regex("^(.{1,40}?) को (?:कॉल|फोन|फ़ोन) (?:करो|कर दो|लगाओ|कीजिए)$").find(t)?.groupValues?.get(1) ?: return null
        val name = who.replace(Regex(" (?:please|for me|now|on (?:speaker|loudspeaker|the phone|(?:his|her|their) mobile))$"), "").trim()
        if (Phonebook.isEmergency(name)) return Skill.Call(name) // "call an ambulance" must be answered at once
        return if (Regex("^(?:me|it|this|that|you|him|her|them|a|an|back|off)\\b").containsMatchIn(name)) null else Skill.Call(name)
    }

    private fun message(t: String, said: String): Skill? {
        val asked = Regex(ASKED + "(?:text|message|sms|whatsapp|send (?:a |an )?(?:text|message|sms|whatsapp)|send (?!me\\b|us\\b|it\\b)(?:\\S+ ){1,3}a (?:text|message|sms|whatsapp)|(?:tell|ask) (?!me\\b|us\\b|you\\b|a\\b|an\\b|some\\b|more\\b|about\\b|if\\b|what\\b|when\\b|why\\b|how\\b|which\\b|where\\b|who\\b|the (?:time|story|truth|difference|joke)\\b|hermes\\b|google\\b)) ?.{3,}").containsMatchIn(t)
        val kannada = Regex("\\S(?: |n|ni)?ge (?:ond(?:u|) )?(?:message|text|sms|whatsapp) (?:maadi|madi|maadu|maado|kalsi|kalisi|kalsu|kalisu|haaki|haaku)\\b|\\bge heli\\b|\\w(?:nge|nige) heli\\b|" +
            "ಗೆ (?:ಒಂದು )?(?:ಮೆಸೇಜ್|ಟೆಕ್ಸ್ಟ್|ಎಸ್ಎಂಎಸ್|ವಾಟ್ಸಾಪ್|ವಾಟ್ಸಪ್) (?:ಮಾಡು|ಮಾಡಿ|ಕಳಿಸು|ಕಳಿಸಿ|ಕಳ್ಸು|ಕಳ್ಸಿ|ಹಾಕು|ಹಾಕಿ)|ಗೆ ಹೇಳ(?:ು|ಿ)(?: |$)|को (?:मैसेज|मेसेज|टेक्स्ट) (?:करो|कर दो|भेजो|भेज दो)|को (?:बोलो|बता दो|कहो)(?: |$)").containsMatchIn(t)
        return if (asked || kannada) Skill.Message(said.trim()) else null
    }

    private val YES = Regex("^(?:(?:yes|yeah|yep|yup|sure|ok|okay|please|correct|right|perfect|good|great|fine|howdu|haudu|hoon|hu|sari|haan|ಹೌದು|ಸರಿ|send|send it|do it|go ahead|go for it|call|call them|call him|call her|kalsu|kalsi|kalisi|maadi|madi|ಹೂಂ|ಹೂ|ಓಕೆ|ಮಾಡು|ಮಾಡಿ|ಕಳಿಸು|ಕಳಿಸಿ|ಕಳ್ಸು|हाँ|हां|जी|ठीक है|ठीक|ओके|भेज दो|भेजो|कर दो|करो|it|now|that's|that|is|sounds)\\s*)+$")
    private val NO = Regex("^(?:no|nope|nah|don't|do not|cancel|stop|wait|never mind|nevermind|forget it|beda|byada|illa|nahi)\\b|^(?:ಬೇಡ|ಬ್ಯಾಡ|ರದ್ದು|नहीं|नही|मत|रहने दो)(?= |$)")

    /** Only a plain yes counts: "yes but change the time" is an edit, not a go-ahead. */
    fun yesNo(said: String): Boolean? {
        val t = said.lowercase().replace(Regex("[^\\p{L}\\p{M}' ]"), " ").replace(Regex("\\s+"), " ").trim()
        return when {
            NO.containsMatchIn(t) && !isEdit(t) -> false
            YES.matches(t) -> true
            else -> null
        }
    }

    fun isEdit(said: String) = Regex("\\b(?:make it|change|instead|say|add|remove|shorter|longer|nicer|polite|formal|but)\\b").containsMatchIn(said.lowercase())

    private val PC = Regex("\\b(?:on|to|onto|in) (?:the |my |both )?(laptop|computer|pc|desktop|monitor|second screen|big screen|other screen|external screen|displays|screens|both displays|both screens)\\b|\\bon both(?: of)?(?: the| my)? (?:screens|displays)\\b")
    private val FACING = Regex("\\bon (?:this|the|that|my|whichever|whatever) ?screen(?: (?:in front of me|i'm facing|i am facing|i'm looking at|here))?$|\\bon the screen i'm (?:facing|looking at)\\b")

    private fun screen(t: String): Skill.Screen? {
        val pc = PC.find(t)
        val facing = FACING.find(t)
        val found = pc ?: facing ?: Regex("\\b(?:laptop|computer|pc)\\b").find(t)?.takeIf { Regex("\\b(?:volume|pause|resume|mute|louder|quieter)\\b").containsMatchIn(t) } ?: return null
        val where = when {
            "both" in t || "displays" in found.value || "screens" in found.value -> Where.Both
            pc != null && Regex("monitor|second|big|other|external").containsMatchIn(pc.value) -> Where.Monitor
            pc == null && facing != null -> Where.Facing
            else -> Where.Laptop
        }
        val control = when {
            Regex("\\b(?:pause|resume)\\b").containsMatchIn(t) -> ScreenAct.Pause
            Regex("\\b(?:unmute|mute)\\b").containsMatchIn(t) -> ScreenAct.Mute
            Regex("\\b(?:volume|sound)\\b.*\\b(?:up|jaasti)\\b|\\blouder\\b").containsMatchIn(t) -> ScreenAct.Louder
            Regex("\\b(?:volume|sound)\\b.*\\b(?:down|kammi)\\b|\\bquieter\\b").containsMatchIn(t) -> ScreenAct.Quieter
            else -> null
        }
        if (control != null) return Skill.Screen(control, "", if (where == Where.Facing) Where.Laptop else where)
        val rest = t.replace(found.value, " ").replace(Regex("\\s+"), " ").trim()
        val m = Regex(ASKED + "(play|watch|show|open|put on|put|bring up|pull up|find)(?: me)?(?: up)? (.{2,100})$").find(rest) ?: return null
        val what = m.groupValues[2].removeSuffix(" on youtube").trim()
        val play = m.groupValues[1] in listOf("play", "watch") || Regex("\\b(?:video|trailer|song|songs|music)\\b").containsMatchIn(what)
        return Skill.Screen(if (play && where != Where.Both) ScreenAct.Play else ScreenAct.Show, what, where)
    }

    private val PORT = Regex("\\bhdmi ?(1|2|3|4|one|two|to|three|four)\\b")
    private val CONSOLE = Regex("\\b(?:turn on|switch on|switch to|start|open|go to|on maadi|on madi) ?(?:the |my )?(?:ps ?[45]|play ?station(?: [45])?|xbox|console)\\b|\\b(?:ps ?[45]|play ?station|xbox|console) (?:on|on maadi|on madi)$")

    val TV_APPS = mapOf("netflix" to "com.netflix.ninja", "youtube" to "com.google.android.youtube.tv", "prime video" to "com.amazon.amazonvideo.livingroom",
        "prime" to "com.amazon.amazonvideo.livingroom", "disney plus" to "com.disney.disneyplus", "disney" to "com.disney.disneyplus",
        "spotify" to "com.spotify.tv.android", "kayo" to "au.com.kayosports.tv", "stan" to "au.com.stan.and", "hotstar" to "in.startv.hotstar",
        "stremio" to "com.stremio.one", "plex" to "com.plexapp.android", "twitch" to "tv.twitch.android.app")

    private val ON_TV = Regex("\\b(?:on|in) (?:the |my )?(?:tv|television)\\b|\\b(?:tv|television)\\b")

    private fun tv(t: String): Skill.Tv? {
        PORT.find(t)?.let { m ->
            val n = when (m.groupValues[1]) { "1", "one" -> 1; "2", "two", "to" -> 2; "3", "three" -> 3; else -> 4 }
            return Skill.Tv(TvAction.Hdmi, times = n)
        }
        if (CONSOLE.containsMatchIn(t)) return Skill.Tv(TvAction.Console)
        if (!ON_TV.containsMatchIn(t) || t.startsWith("what ") || t.startsWith("which ")) return null
        val rest = ON_TV.replace(t, " ").replace(Regex("\\b(?:the|my)\\b"), " ").replace(Regex("\\s+"), " ").trim()
        fun has(r: String) = Regex("\\b(?:$r)\\b").containsMatchIn(t)
        val lots = if (has("lot|much|way")) 8 else 3
        return when {
            has("mute|unmute") -> Skill.Tv(TvAction.Mute)
            has("volume|sound|louder|quieter|softer") && has("up|louder|increase|raise|jaasti") -> Skill.Tv(TvAction.VolumeUp, times = lots)
            has("volume|sound|louder|quieter|softer") && has("down|quieter|softer|decrease|lower|reduce|kammi") -> Skill.Tv(TvAction.VolumeDown, times = lots)
            has("turn off|switch off|power off|off maadi|off madi") || Regex("\\b(?:turn|switch) (?:the |my )?(?:tv|television) off\\b").containsMatchIn(t) -> Skill.Tv(TvAction.Off)
            has("turn on|switch on|power on|on maadi|on madi") || Regex("\\b(?:turn|switch) (?:the |my )?(?:tv|television) on\\b").containsMatchIn(t) -> Skill.Tv(TvAction.On)
            has("pause|resume") -> Skill.Tv(TvAction.PlayPause)
            has("home screen|go home|home") -> Skill.Tv(TvAction.Home)
            has("go back|back") -> Skill.Tv(TvAction.Back)
            TV_APPS.keys.any { Regex("(?:^|\\b(?:open|start|launch|go to|switch to) (?:the )?)$it$").containsMatchIn(rest) } ->
                Skill.Tv(TvAction.OpenApp, TV_APPS.keys.first { rest.endsWith(it) })
            else -> Regex("\\b(?:play|put on|show|open)\\b (.+)").find(rest)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { Skill.Tv(TvAction.Play, it.removeSuffix(" on youtube").removeSuffix(" youtube")) }
        }
    }

    private val NAVIGATE = Regex("\\b(?:navigate(?: me)?|directions?|navigation|take me|guide me|get me) (?:to (?!make |cook |use |do |build |install |assemble )(.{2,80})|(home))$|^(?:$NAMES |please |can you |could you )*(?:walk|drive|cycle|ride|route) (?:me )?(?:to (.{2,80})|(home))$")
    private val HOW = Regex(" (?:by (?:car|foot|bike|bicycle|bus|train|tram|metro|public transport|walk)|on foot|driving|walking|cycling)\\b")
    private val STOP_NAVIGATING = Regex("\\b(?:stop|end|cancel|exit|close|quit) (?:the |my )?(?:navigation|navigating|directions|route|google maps?|maps?)\\b|(?:ನ್ಯಾವಿಗೇ[ಷಶ]ನ್|ಮ್ಯಾಪ್ಸ?|navigation|google maps?) (?:ನಿಲ್ಲಿಸ|ಸ್ಟಾಪ್|ಆಫ್|ಬಂದ್|ಕ್ಯಾನ್ಸಲ್|nillis|stop|off|band)|नेविगेशन (?:बंद|रोक)")
    private val NEXT_TURN = Regex("\\bnext (?:turn|direction)\\b|\\bwhere (?:do|should) i (?:turn|go) (?:now|next)\\b|\\bwhich way (?:now|next|do i (?:go|turn))\\b|\\bdo i turn (?:left|right|now|here)\\b|" +
        "\\bhow (?:far|long|much longer|much further|many (?:minutes|kilomet\\w+|km))(?: is it| do i have| to go| left| till| until| more)* ?(?:to go|left|we (?:get there|arrive)|i (?:get there|arrive)|there|away)?$|" +
        "\\bwhen (?:do|will|would) (?:i|we) (?:get there|arrive|reach)\\b|\\b(?:my|the) eta\\b|\\bare we there yet\\b")

    private fun navigate(t: String): Skill? {
        if (STOP_NAVIGATING.containsMatchIn(t)) return Skill.StopNavigating
        NAVIGATE.find(t)?.let { m ->
            val how = HOW.find(t)?.value ?: Regex("^(?:$NAMES |please |can you |could you )*(walk|cycle|ride)\\b").find(t)?.value.orEmpty()
            val place = m.groupValues.drop(1).first { it.isNotEmpty() }.replace(HOW, "").replace(Regex("(?: (?:please|now|on google maps?|in google maps?|using google maps?))+$"), "").trim()
            if (place.isNotEmpty()) return Skill.Navigate(place, Travel.of(how))
        }
        return if (NEXT_TURN.containsMatchIn(t)) Skill.NextTurn else null
    }
    private val PLAY = Regex("^(?:(?:hey |hi |ok |okay )?$NAMES )?(?:please |can you |could you )*(play|put on|shuffle) (.{2,80})$")
    /** What music apps don't have. */
    private val VIDEO = Regex("\\b(?:trailers?|teaser|highlights?|videos?|vlogs?|movie|film|full match|episode|interview|tutorial)\\b|ಟ್ರೈಲರ್|ವಿಡಿಯೋ|ವೀಡಿಯೋ|ट्रेलर|वीडियो")

    /** [onSpotify]: Spotify was named, which leaves no doubt that this is about music. */
    private fun play(t: String, onSpotify: Boolean): Skill? {
        if (Regex(ASKED + "(?:open|start|launch) spotify$").matches(t) || onSpotify && Regex(ASKED + "(?:play|start)$").matches(t)) return Skill.Play("spotify")
        val order = put(t, onSpotify)
        val asked = if (order == null) PLAY.find(t) else null
        val what = order ?: asked?.groupValues?.get(2)?.trim()?.replace(Regex(" (?:please|now|for me|guru|maga)$"), "") ?: return null
        // A game, or something only the conversation knows: Hermes hears that too, and can start music itself.
        if (Regex("^(?:a |an |the |some )?(?:game|games|chess|quiz|cards|trivia|along|with me)\\b|^(?:it|this|that|them|these|those|one|this one|that one|the same|something else|another(?: one)?)$").containsMatchIn(what)) return null
        val name = what.replace(Regex(" (?:on|in) you ?tube(?: music)?$"), "")
        if (Regex(" (?:on|in) you ?tube$").containsMatchIn(what) || VIDEO.containsMatchIn(name)) return Skill.Video(name)
        return Skill.Play(name, shuffle = asked?.groupValues?.get(1) == "shuffle")
    }

    /** What to put on, in the word order of Kannada and Hindi, which is a loose one: "ಕನ್ನಡ song ಹಾಕು ಯಾವ್ದಾದ್ರು", "ಹಾಕು ಗುರು ಒಂದು ಹಾಡು", "kesariya play maadi". */
    private fun put(t: String, onSpotify: Boolean): String? {
        fun String.bare(): String = replace(FILLER_FIRST, "").replace(FILLER_LAST, "").trim()
        val said = t.replace(CALLED, "").replace(ANY, " ").replace(Regex("\\s+"), " ").trim()
        val spoken = said.replace(FILLER_LAST, "")
        if (ASKING.containsMatchIn(spoken)) return null // "which song should I play" is for Hermes
        Regex("^(?:please |can you |could you )*put (.{2,60}) on$").find(spoken)?.groupValues?.get(1)?.takeIf { onSpotify || OF_MUSIC.containsMatchIn(it) }?.let { return it }
        val m = PUT_LAST.find(spoken) ?: PUT_FIRST.find(spoken) ?: return null
        val what = m.groupValues[1].bare().replace(Regex("ಹಾಡ(?:ನ್ನು|ನ್ನ|್ನ)(?= |$)"), "ಹಾಡು").replace("ಹಾಡುಗಳನ್ನು", "ಹಾಡುಗಳು")
        // "Any one on Spotify", with nothing else to go by.
        if (what.isEmpty()) return "music".takeIf { onSpotify }
        return what.takeIf { m.groupValues[2].isNotEmpty() || onSpotify || OF_MUSIC.containsMatchIn(what) || VIDEO.containsMatchIn(what) }
    }

    // Whole sentences only, so that a question about a song still reaches Hermes. A bare "next" does too: it knows whether a recipe or a song is meant.
    private const val TUNE = "(?:(?:the |this |that |my |ee |ಈ )?(?:music|song|songs|track|tune|spotify|playback|haadu|hadu|gaana|gana|ಹಾಡು|ಹಾಡನ್ನು|ಮ್ಯೂಸಿಕ್|ಸಾಂಗ್|गाना|गाने|म्यूजिक))"
    private const val DO = "(?:maadi|madi|maadu|madu|maado|mado|ಮಾಡಿ|ಮಾಡು|ಮಾಡೋ|ಮಾಡಪ್ಪ)"
    private const val MORE = "(?: a (?:bit|little)(?: more)?| more)?"
    private val MUSIC = listOf(
        MusicAct.Pause to "(?:pause|stop|turn off|switch off|kill) $TUNE|pause it|stop playing(?: it| $TUNE)?|$TUNE (?:nillisu|nillisi|nilsu|nilsi|(?:stop|pause|off) $DO|band kar(?:o| do)|ನಿಲ್ಲಿಸು|ನಿಲ್ಲಿಸಿ|(?:ಸ್ಟಾಪ್|ಪಾಸ್|ಆಫ್) $DO|बंद कर(?:ो| दो)|रोको|रोक दो)",
        MusicAct.Resume to "(?:resume|continue|unpause|restart) (?:it|$TUNE|playing)|resume|(?:start|play) (?:the |my )?(?:music|songs|spotify) again|(?:start|turn on|switch on) (?:the )?music|(?:put|turn|switch) (?:the )?music (?:back )?on|$TUNE (?:munduvarsu|munduvarsi|resume $DO|ಮುಂದುವರಿಸು|ಮುಂದುವರಿಸಿ)",
        MusicAct.Next to "(?:next|skip|change) (?:one|$TUNE)|skip (?:it|this|this one)|(?:play |go to |skip to )?the next (?:one|song|track)|play (?:the )?next(?: one| song| track)?|next $TUNE (?:play $DO|$PUT)|(?:mund(?:e|ena|ina)|bere) (?:haadu|hadu|song)(?: (?:play $DO|$PUT))?|" +
            "agla gaana(?: .+)?|(?:ಮುಂದಿನ|ನೆಕ್ಸ್ಟ್|ಬೇರೆ) (?:ಹಾಡು|ಸಾಂಗ್|song)(?: (?:play $DO|ಪ್ಲೇ $DO|$PUT))?|(?:अगला|दूसरा) गाना(?: .+)?",
        MusicAct.Previous to "(?:previous|last) (?:one|song|track)|play (?:the )?previous|play it again|(?:play |go (?:back )?to )(?:the )?(?:previous|last) (?:one|song|track)|play (?:that|this) (?:song |one )?again|hindina (?:haadu|hadu|song)(?: .+)?|ಹಿಂದಿನ ಹಾಡು(?: .+)?|पिछला गाना(?: .+)?",
        MusicAct.Louder to "(?:turn|crank) (?:it|$TUNE|the volume) up$MORE|turn up (?:it|$TUNE|the volume)$MORE|(?:make it |a bit |a little |little )*louder|volume up|(?:increase|raise) (?:the )?volume|(?:volume|sound|ವಾಲ್ಯೂಮ್|ಸೌಂಡ್) (?:jaasti|jasti|increase|ಜಾಸ್ತಿ) $DO",
        MusicAct.Quieter to "turn (?:it|$TUNE|the volume) down$MORE|turn down (?:it|$TUNE|the volume)$MORE|(?:make it |a bit |a little |little )*(?:quieter|softer)|volume down|(?:decrease|lower|reduce) (?:the )?volume|(?:volume|sound|ವಾಲ್ಯೂಮ್|ಸೌಂಡ್) (?:kammi|kadime|decrease|ಕಮ್ಮಿ|ಕಡಿಮೆ) $DO",
        MusicAct.Unlike to "unlike (?:this|that|the) (?:song|track|one)|remove (?:this|it|this song) from my (?:liked songs|likes|favou?rites|library)",
        MusicAct.Like to "(?:like|save|love|heart) (?:this|that|the) (?:song|track|one)|(?:add|save) (?:this|it|this song) to (?:my )?(?:liked songs|likes|favou?rites|library)|(?:ee |ಈ )(?:haadu|hadu|song|ಹಾಡು|ಸಾಂಗ್) (?:like|save|ಲೈಕ್|ಸೇವ್) $DO",
        MusicAct.Playing to "what(?:'s| is)? playing(?: now| right now| on spotify)?|what am i (?:listening to|hearing)(?: now| right now)?",
        MusicAct.Ordered to "(?:turn off|stop|no) shuffl(?:e|ing)|shuffle off",
        MusicAct.Shuffle to "(?:turn on )?shuffle(?: on| $TUNE)?",
        MusicAct.AddTo to "add (?:this|that|the|the current) (?:song|track) to (?:my |the )?(.+?)(?: playlist)?|add (?:this|it|that) to (?:my |the )?(.+?) playlist",
        MusicAct.Queue to "(?:add|put) (.+?) (?:to|in) (?:the |my )?queue|queue (?:up )?(.+)|play (.+) (?:next|after this)",
        MusicAct.Move to "(?:move|switch|transfer|send|continue|shift) (?:$TUNE|it) (?:to|on|onto|over to) (?:my |the )?(.+)|play (?:(?:it|this|that|$TUNE) )?(?:on|through) (?:my |the )?(laptop|computer|pc|tv|television|speakers?|phone|glasses|watch)",
        MusicAct.Make to "(?:make|create|build|put together) (?:me |us )?((?:a |an |another |new |my )*(?:.+ )?playlist\\b.*)",
    ).map { (act, r) -> act to Regex("^(?:$r)$") }

    private fun music(t: String): Skill? {
        val bare = t.replace(Regex(ASKED), "").replace(Regex(" (?:please|now|guru|maga|bro|for me)$"), "")
        return MUSIC.firstNotNullOfOrNull { (act, r) -> r.find(bare)?.let { m -> Skill.Music(act, m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty().trim().takeIf { it !in listOf("my", "the", "a") }.orEmpty()) } }
    }

    /** Only ever said about something to play. */
    private const val PLAY_IT = "play $DO|ಪ್ಲೇ $DO|play karo|play kar do|bajao|baja do|प्ले करो|बजाओ|बजा दो"
    private const val PUT = "haaku|haaki|haku|haki|haako|hako|haakappa|haktiya|haaktiya|haakbidu|hakbidu|kelbeku|kelabeku|kelsu|lagao|laga do|chalao|chala do|sunao|suna do|play|" +
        "ಹಾಕು|ಹಾಕಿ|ಹಾಕೋ|ಹಾಕೊ|ಹಾಕಪ್ಪ|ಹಾಕಮ್ಮ|ಹಾಕ್ರಿ|ಹಾಕ್ತೀಯಾ|ಹಾಕ್ತೀರಾ|ಹಾಕ್ಬಿಡು|ಹಾಕಿಬಿಡು|ಹಚ್ಚು|ಹಚ್ಚಿ|ಕೇಳಬೇಕು|ಕೇಳ್ಬೇಕು|ಕೇಳಿಸು|ಕೇಳ್ಸು|ಪ್ಲೇ|लगाओ|लगा दो|चलाओ|चला दो|सुनाओ|सुना दो|प्ले"
    private val PUT_LAST = Regex("^(?:(.{2,80}?) )?(?:($PLAY_IT)|$PUT)$")
    private val PUT_FIRST = Regex("^(?:(?:$PLAY_IT)|(?!play )(?:$PUT)) (.{2,80})()$")
    /** "Any one", "a nice one": no part of a name. */
    private val ANY = Regex("(?:^| )(?:ya+vu?da+da?r[uo]+|ena+da?ru+|koi bhi|koi|ಯಾವ[ು್]ದಾದ್?ರ[ುೂ]|ಏನಾದ್?ರ[ುೂ]|कोई भी|कोई|chenn?a+giro|chenn?a+giruva|olle|ಚೆನ್ನಾಗಿರೋ|ಚೆನ್ನಾಗಿರುವ|ಒಳ್ಳೆ|ಒಳ್ಳೆಯ|अच्छा|अच्छे)(?= |$)")
    private val ASKING = Regex("(?:^| )(?:what|which|who|how|why|where|when|should|they|did|yaava?|yaaru|yaake|hege|kaun|kaunsa|kya|kaise|ಯಾವ|ಯಾರು|ಯಾಕೆ|ಹೇಗೆ|ಎಲ್ಲಿ|कौन|कौनसा|क्या|कैसे|क्यों)(?= |$)")
    private const val FILLER = "(?:guru|maga|bro|anna|please|now|eega|iga|bega|sari|ondu|swalpa|nange|nanage|mujhe|ek|ಗುರು|ಮಗಾ|ಮಗ|ಅಣ್ಣ|ಪ್ಲೀಸ್|ಈಗ|ಬೇಗ|ಸರಿ|ಒಂದು|ಸ್ವಲ್ಪ|ನಂಗೆ|ನನಗೆ|मुझे|एक)"
    private val FILLER_FIRST = Regex("^(?:$FILLER )+(?=.)")
    private val FILLER_LAST = Regex("(?: $FILLER)+$")
    private val OF_MUSIC = Regex("\\b(?:haadu|hadu|haadugalu|hadugalu|songs?|music|gaana|gaane|gana)\\b|ಹಾಡು|ಹಾಡನ್ನ|ಹಾಡ್ನ|ಸಾಂಗ್|ಮ್ಯೂಸಿಕ್|गान|म्यूजिक")

    /** "On Spotify" says where, not what, and it can come anywhere: "Spotify ಅಲ್ಲಿ ಕನ್ನಡ song ಹಾಕು". */
    private val ON_SPOTIFY = Regex("(?:^| )(?:(?:on|in|from|through|using) (?:my |the )?spotify(?: app)?|spotify(?: app)? ?(?:alli|nalli|li|inda|mein|me|pe|par|ಅಲ್ಲಿ|ನಲ್ಲಿ|ಯಲ್ಲಿ|ದಲ್ಲಿ|ಲ್ಲಿ|ಲಿ|ಇಂದ|में|पर|पे))(?= |$)")
    private val SPOTIFY = Regex("ಸ್ಪ[ಾೋೊ]ಟಿಫ(?:ೈ|ಾಯ್|ಯ್|ಾಯಿ)|स्प[ॉोा]टिफ़?ा[ईइ]")

    private val LOOK = listOf(
        "\\blooking at\\b", "\\bwhat (?:do|can) you see\\b", "\\b(?:what(?:'s| is)|who(?:'s| is)) (?:this|that|in front of me|these|those)\\b",
        "\\bwhat (?:kind|type|brand|breed|car|plant|flower|dish|food|building|place|bird|tree) (?:of \\w+ )?(?:is|are) (?:this|that|it|these|those)\\b",
        "\\b(?:read|translate|describe|identify|check|scan) (?:this|that|it|these|the (?:sign|menu|label|page|board|screen))\\b",
        "\\bcan you see\\b", "\\b(?:take|click|snap|capture|get|tegi|tegedu|tegibeku)\\b.{0,25}\\b(?:photos?|pictures?|pics?|snaps?|selfie|look)\\b", "\\b(?:photo|picture|pic) (?:tegi|togo|tegedu|click|madi|maadi)\\w*",
        "\\b(?:use|open|check|through) (?:the |my |your )?(?:glasses |glasses' )?camera\\b", "\\b(?:in front of|around) me\\b", "ಫೋಟೋ|ಫೊಟೊ", "\\b(?:have|take) a look\\b", "\\blook at (?:this|that|it|these|the|my)\\b",
        "\\bwhat (?:does|do) (?:this|that|it) (?:say|mean)\\b", "\\b(?:best|next|my) move\\b", "\\bwhich (?:card|piece)\\b",
        "\\bhow (?:much|many) (?:is|are|calories).*\\b(?:this|these|that)\\b",
        // Kannada in English letters, and in Kannada script
        "\\b(?:idu|idhu|adu|adhu) (?:yenu|enu|yen|en|yaaru|yaru)\\b", "\\b(?:yenu|enu|yen|en) (?:idu|idhu|adu)\\b", "\\b(?:nodu|nodi|noodu|noodi)\\b",
        "\\b(?:yenu|enu|yen|en) (?:kaanista|kanista|kaansta|kansta|nodta)\\w*", "\\b(?:odi|odu) (?:idu|idanna|idna)\\b|\\b(?:idanna|idna|idu) (?:odi|odu)\\b",
        // Hindi
        "\\b(?:yeh|ye|yah|woh|wo) kya\\b", "\\bkya (?:dikh|dekh)\\w*", "\\bdekho\\b", "यह क्या|ये क्या|क्या दिख|देखो|पढ़ो",
        "ಇದು ಏನು|ಇದೇನು|ಅದು ಏನು|ಏನಿದು|ನೋಡು|ನೋಡಿ|ಏನು ಕಾಣ|ಇದನ್ನ ಓದು|ಇದನ್ನು ಓದು",
    ).map { Regex(it) }

    /** "5 minutes", "1 hour 30 minutes". */
    fun spoken(seconds: Int): String = listOf(seconds / 3600 to "hour", seconds % 3600 / 60 to "minute", seconds % 60 to "second")
        .filter { it.first > 0 }.joinToString(" ") { (n, u) -> "$n $u${if (n == 1) "" else "s"}" }
}
