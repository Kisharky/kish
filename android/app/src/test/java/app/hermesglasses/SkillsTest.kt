package app.hermesglasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillsTest {
    private fun all(want: Skill?, vararg said: String) = said.forEach { assertEquals(it, want, Skills.parse(it)) }

    @Test fun looks() = all(Skill.Look, "What am I looking at?", "Hey, what is this?", "Can you read this for me", "What's the best move here?",
        "Idu yenu?", "yenu idu guru", "idanna odi", "swalpa nodi idu yenu anta", "ಇದು ಏನು?", "What kind of plant is this", "What does that sign say? Can you see it",
        "Can you take photos?", "take photo", "Click a picture of this", "ondu photo tegi", "Take a quick photo and tell me", "use the camera", "describe what's in front of me", "ಒಂದು ಫೋಟೋ ತೆಗಿ")

    @Test fun ordinaryQuestionsGoToHermes() = all(null, "What's the weather in Bengaluru?", "Who won the match yesterday", "How do you say goodbye in Kannada",
        "What is the capital of Karnataka", "Tell me a joke", "What's on TV tonight", "Let's play a game", "Can you play chess with me",
        "What does saaku mean", "Which mode are you in", "", "...")

    @Test fun goodbyes() = all(Skill.Goodbye, "Bye", "Okay bye bye.", "Goodbye Hermes!", "Bye Kish", "Hey Kish, bye bye", "That's all, thanks.", "Sari, bye", "Saaku", "Thank you, bye")

    @Test fun modes() {
        all(Skill.SwitchMode(Mode.Games), "Switch to chess mode", "game mode please")
        all(Skill.SwitchMode(Mode.Translator), "Translator mode", "turn on translation mode")
        all(Skill.SwitchMode(Mode.Assistant), "Go back to normal mode")
    }

    @Test fun timers() {
        all(Skill.Timer(600), "Set a timer for ten minutes", "Set a 10 minute timer", "hattu nimisha timer haaku")
        all(Skill.Timer(5400), "Set a timer for one hour and thirty minutes", "timer for one hour and a half", "Set a timer for 90 minutes")
        all(Skill.Timer(1500), "Set a timer for twenty five minutes")
        all(Skill.Timer(1800), "Set a timer for half an hour")
        all(Skill.CancelTimers, "Cancel my timer", "stop all the timers")
        all(Skill.TimeLeft, "How long is left on my timer", "how much time is left on the timer", "ಟೈಮರ್ ಎಷ್ಟು ಉಳಿದಿದೆ")
        all(Skill.Timer(600), "Remind me in ten minutes")
        all(null, "Remind me to call mum", "Remind me in ten minutes to call mum", "Remind me at seven to call mum", "Set an alarm for 7", "Cancel my alarm")
    }

    @Test fun phoneAndTv() {
        all(Skill.Video("arijit songs"), "Play Arijit songs on YouTube")
        all(Skill.Tv(TvAction.OpenApp, "netflix"), "open Netflix on the TV", "Netflix on TV")
        all(Skill.Navigate("lalbagh"), "Take me to Lalbagh", "navigate to Lalbagh on Google Maps", "Give me directions to Lalbagh please"); all(Skill.Navigate("home"), "Take me home", "directions home", "drive me home")
        all(Skill.Navigate("the station", Travel.Walk), "Walk me to the station", "directions to the station on foot"); all(Skill.Navigate("flinders street", Travel.Transit), "Take me to Flinders Street by train")
        all(Skill.StopNavigating, "Stop navigation", "cancel the directions", "ನ್ಯಾವಿಗೇಶನ್ ನಿಲ್ಲಿಸು"); all(Skill.NextTurn, "What's my next turn?", "how far", "How long is it to go", "when will we get there", "how long left")
        all(null, "What are the directions to make tea", "how long does rice take", "how far is the moon from the earth")
        all(Skill.Tv(TvAction.VolumeUp, times = 3), "Turn the TV volume up")
        all(Skill.Tv(TvAction.Off), "Turn off the TV", "switch the tv off")
        all(Skill.Tv(TvAction.Play, "kgf trailer"), "Play KGF trailer on the TV", "play kgf trailer on youtube on my tv")
    }

    @Test fun readsWhatGoogleMapsShows() {
        assertEquals("In 200 m, turn left onto Chapel St. 12 min, 4.5 km, arriving 3:52 PM.", Guide.read("200 m", "Turn left onto Chapel St", "12 min · 4.5 km · 3:52 PM ETA")!!.spoken())
        assertEquals(Guide("In 1.2 km, turn right", "3:52 PM"), Guide.read("Turn right", "1.2 km", "3:52 PM"))
        assertEquals("In 80 m, head north. 5 min, 400 m, arriving 9:10 AM.", Guide.read("", "", "", listOf("80 m - Head north", "5 min · 400 m · 9:10 AM ETA"))!!.spoken())
        assertEquals(null, Guide.read("", "", ""))
        // What Google Maps 11.71 really shows: unbreakable spaces, and only the street in words
        assertEquals("In 90 m, Kavanagh St. Google Maps will say which way. 15 min, 6.2 km, arriving 4:59 PM.", Guide.read("90\u00a0m", "Kavanagh St", "15\u00a0min · 6.2\u00a0km · 4:59\u202fPM\u00a0GMT+11 ETA")!!.spoken())
        assertEquals("Now, toward Fanning St", Guide.read("0\u00a0m", "toward Fanning St", "")!!.next)
        val o = Directions.read("ಸರಿ, ಹೋಗೋಣ.\n**GO: Luna Park, St Kilda | walk**")
        assertEquals(Directions.Order("ಸರಿ, ಹೋಗೋಣ.", "Luna Park, St Kilda", Travel.Walk), o); assertTrue(Directions.read("Okay.\nGO: stop").stop); assertEquals("Go: now", Directions.read("Go: now").say)
    }

    @Test fun knowsWhenAReminderIsFromBefore() {
        for (s in listOf("ನಾನು ಏನಾದ್ರು ರಿಮೈಂಡರ್ ಇಡೋಕೆ ಕೇಳಿದ್ನಾ", "ನಾನು ನಿನ್ಗೆ ರಿಮೈಂಡರ್ ಇಡು ಅಂತ ಹೇಳಿದ್ದೆ", "Did I ask you to set a reminder?", "I told you to remind me", "I had asked for an alarm")) assertTrue(s, Reminder.looksBack(s))
        for (s in listOf("Remind me at five to call mum", "ಐದು ಗಂಟೆಗೆ ನೆನಪಿಸು", "Did it rain yesterday")) assertFalse(s, Reminder.looksBack(s))
    }

    @Test fun theNextCallCarriesOn() {
        assertEquals("", Briefing.earlier(0L to ""))
        val b = Briefing.earlier(1_000L to "User: my car is on level two\nAssistant: Noted.", now = 301_000L)
        assertTrue(b, "5 minutes ago" in b && b.endsWith("Noted."))
    }

    @Test fun callsForHelpAreAnsweredAtOnce() = listOf("call an ambulance", "Call me an ambulance!", "call the police", "call triple zero", "I need an ambulance", "ಆಂಬುಲೆನ್ಸ್‌ಗೆ ಫೋನ್ ಮಾಡು").forEach {
        val s = Skills.parse(it); assertTrue("$it: $s", s is Skill.Call && Phonebook.isEmergency(s.who))
    }

    @Test fun kannadaInKannadaLetters() {
        all(Skill.Call("ಅಮ್ಮ"), "ಅಮ್ಮಂಗೆ ಫೋನ್ ಮಾಡು", "ಅಮ್ಮನಿಗೆ ಕಾಲ್ ಮಾಡು", "ಅಮ್ಮನಿಗೆ ಒಂದು ಕಾಲ್ ಮಾಡಿ ಗುರು"); all(Skill.Call("ರವಿ"), "ರವಿಗೆ ಕಾಲ್ ಮಾಡು"); all(Skill.Call("ravi"), "ravi ge call maadu", "Call Ravi on speaker")
        all(Skill.Timer(300), "ಐದು ನಿಮಿಷ ಟೈಮರ್ ಹಾಕು", "5 ನಿಮಿಷಕ್ಕೆ ಟೈಮರ್ ಹಾಕು", "पाँच मिनट का टाइमर लगाओ"); all(Skill.Timer(1800), "ಅರ್ಧ ಗಂಟೆ ಟೈಮರ್"); all(Skill.CancelTimers, "ಟೈಮರ್ ಕ್ಯಾನ್ಸಲ್ ಮಾಡು")
        listOf("ಅಮ್ಮಂಗೆ ಮೆಸೇಜ್ ಕಳಿಸು ಲೇಟ್ ಆಗುತ್ತೆ ಅಂತ", "ರವಿಗೆ ಹೇಳು ನಾನು ಬರ್ತಿದೀನಿ", "send Ravi a message saying I'm late", "ammange message kalsu late aagutte").forEach { assertEquals(it, Skill.Message(it), Skills.parse(it)) }
        all(null, "ಐದು ನಿಮಿಷದಲ್ಲಿ ಏನು ಮಾಡಬಹುದು", "send me a message when it's done", "send it")
    }

    @Test fun findsPeopleByHowTheirNameSounds() {
        val all = listOf(Person("Amma", "1"), Person("Kiran Kumar", "2"), Person("Rahul", "3"), Person("Lakshmi Aunty", "4"), Person("Ravi Landlord", "5"), Person("Ravi", "6"))
        fun who(heard: String) = Phonebook.forms(heard).firstNotNullOfOrNull { Phonebook.match(it, all).ifEmpty { null } }.orEmpty().map { it.number }
        assertEquals(listOf("1"), who("amman")); assertEquals(listOf("1"), who("ammani")); assertEquals(listOf("2"), who("kirani")); assertEquals(listOf("3"), who("raahul"))
        assertEquals(listOf("4"), who("laxmi")); assertEquals("the exact name wins", listOf("6"), who("ravi")); assertEquals(emptyList<String>(), who("suresh"))
    }

    @Test fun translatorOnlyTranslates() {
        assertNull(Skills.parse("take me to the station", Mode.Translator))
        assertNull(Skills.parse("play something", Mode.Translator))
        assertNull(Skills.parse("idu yenu", Mode.Translator))
        assertEquals(Skill.Look, Skills.parse("read this sign", Mode.Translator))
        assertEquals(Skill.Goodbye, Skills.parse("bye", Mode.Translator))
    }

    @Test fun listensForSoundAlikesSoTheyDontWakeIt() {
        val g = WakeWord.grammar(WakePhrase.Kish)
        assertTrue(g.contains("\"hey kish\"") && g.contains("\"hey kids\"") && g.contains("\"[unk]\""))
        val kish = arrayOf(WakePhrase.Kish.word) + WakePhrase.Kish.also
        assertTrue(WakeWord.isWake(heard("hey" to 1.0, "kish" to 0.9), *kish)); assertTrue(WakeWord.isWake(heard("okay" to 1.0, "quiche" to 0.6), *kish))
        for (w in WakePhrase.Kish.alike) assertFalse(w, WakeWord.isWake(heard("hey" to 1.0, w to 1.0), *kish))
    }

    @Test fun aSilentMicrophoneIsNoticed() {
        assertTrue(Mic.isDead(ByteArray(320), 320)); assertFalse(Mic.isDead(ByteArray(320).also { it[100] = 1 }, 320))
    }

    @Test fun videoFramesKeepTheirColours() {
        val i420 = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, /* U */ 20, 21, /* V */ 30, 31)
        org.junit.Assert.assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 30, 20, 31, 21), GlassesCamera.toNv21(i420, 4, 2))
    }

    private fun kind(want: Class<*>?, vararg said: String) = said.forEach { assertEquals(it, want, Skills.parse(it)?.javaClass) }

    @Test fun callsAndTexts() {
        all(Skill.Call("mum"), "Call mum", "Hey Kish, can you call Mum please")
        all(Skill.Call("amma"), "Amma ge call maadi")
        kind(Skill.Message::class.java, "Tell the landlord rent's two days late. Be nice.", "Text Ravi I'm running late", "Send a message to mum saying happy Christmas",
            "Ravi ge message maadi late agutte anta")
        all(null, "Tell me a joke", "Tell me about Mysore", "Call it a day", "Can you tell the difference between tea and coffee", "Ask what time it is", "Call me later")
        assertTrue(Phonebook.isEmergency("triple zero") && Phonebook.isEmergency("000") && Phonebook.isEmergency("an ambulance"))
        assertFalse(Phonebook.isEmergency("0400 000 000"))
    }

    @Test fun onlyAPlainYesSendsAnything() {
        listOf("Yes", "Yeah, send it", "Howdu", "Sari, kalsu", "ok go ahead", "Yes please").forEach { assertEquals(it, true, Skills.yesNo(it)) }
        listOf("No", "Don't send it", "Beda", "Cancel", "wait", "never mind").forEach { assertEquals(it, false, Skills.yesNo(it)) }
        listOf("Yes but make it shorter", "Make it nicer", "What's the weather", "I said yes to the job", "no, say ten minutes", "").forEach { assertNull(it, Skills.yesNo(it)) }
        assertTrue(Skills.isEdit("make it nicer"))
    }

    @Test fun errands() {
        all(Skill.Book, "Book me a check-up, Thursday evening", "Book the 7 am to Mumbai tomorrow", "Can you book a table for two")
        all(null, "What's a good book about India", "Who wrote the book the kite runner")
        all(Skill.Song, "What's this song?", "What song is this", "Shazam this", "yaav haadu idu")
        all(null, "What song should I play at my party")
        kind(Skill.Watch::class.java, "Tell me when my bus shows up", "Let me know when the light turns green", "Keep an eye out for a red car", "bus bandre heli")
        all(null, "Tell me when the match starts", "Tell me when India plays next")
        all(Skill.StopWatching, "Stop watching")
        all(Skill.Recall, "Where did I leave my keys?", "Where are my glasses", "Where's my wallet", "Have you seen my phone")
        all(Skill.RememberThis, "Remember where I put my keys", "Remember this", "I'm parking here", "I parked the car here", "Remember I left my bag on the chair")
        all(null, "Remember that I like filter coffee", "Where is Hampi")
    }

    @Test fun screens() {
        all(Skill.Screen(ScreenAct.Play, "kgf trailer", Where.Laptop), "Play KGF trailer on my laptop", "play kgf trailer on youtube on the computer")
        all(Skill.Screen(ScreenAct.Play, "the trailer", Where.Monitor), "Play the trailer on my monitor")
        all(Skill.Screen(ScreenAct.Show, "the biryani recipe", Where.Both), "Show me the biryani recipe on both screens")
        all(Skill.Screen(ScreenAct.Show, "the match score", Where.Facing), "Show me the match score on the screen I'm facing", "show the match score on this screen")
        all(Skill.Screen(ScreenAct.Pause, "", Where.Laptop), "Pause the laptop")
        all(Skill.Screen(ScreenAct.Louder, "", Where.Laptop), "Turn the volume up on my laptop")
        all(Skill.Tv(TvAction.Hdmi, times = 2), "Switch to HDMI 2", "switch the TV to hdmi two")
        all(Skill.Tv(TvAction.Console), "Turn on the PS5", "open PlayStation", "ps5 on maadi")
        all(Skill.Tv(TvAction.OpenApp, "netflix"), "Open Netflix on the TV")
    }

    @Test fun picksThePerson() {
        val all = listOf(Person("Ravi Landlord", "1"), Person("Ravi Kumar", "2"), Person("Mum", "3"), Person("Ramya", "4"))
        assertEquals(listOf("Ravi Landlord"), Phonebook.match("the landlord", all).map { it.name })
        assertEquals(listOf("Ravi Landlord", "Ravi Kumar"), Phonebook.match("Ravi", all).map { it.name })
        assertEquals(listOf("Mum"), Phonebook.match("my mum", all).map { it.name })
        assertEquals(emptyList<String>(), Phonebook.match("ram", all).map { it.name })
    }

    @Test fun keepsLinksAndNumbersOutOfSpeech() {
        val (say, link, call) = Jobs.split("The 7 am IndiGo has seats.\nLINK: https://www.goindigo.in/book?x=1")
        assertEquals("The 7 am IndiGo has seats.", say); assertEquals("https://www.goindigo.in/book?x=1", link); assertNull(call)
        val c = Jobs.split("Smile Dental is open Thursday until 8.\nCALL: +61 3 9000 0000 | Smile Dental")
        assertEquals(Person("Smile Dental", "+61 3 9000 0000"), c.third); assertEquals("Smile Dental is open Thursday until 8.", c.first)
        assertNull(Jobs.split("LINK: http://insecure.example").second)
        assertEquals("https://mail.google.com", Jobs.site("Gmail")); assertEquals("https://bbc.co.uk", Jobs.site("bbc dot co dot uk")); assertNull(Jobs.site("cat videos"))
        assertEquals("abcdefghijk", Jobs.firstVideo("{\"videoRenderer\":{\"videoId\":\"abcdefghijk\"}}"))
    }

    @Test fun songAnswers() {
        assertEquals("That's Warriors by Imagine Dragons.", Songs.read("""{"status":"success","result":{"artist":"Imagine Dragons","title":"Warriors"}}"""))
        assertTrue(Songs.read("""{"status":"success","result":null}""").startsWith("I couldn't recognise"))
        assertTrue(Songs.read("""{"status":"error","error":{"error_code":901,"error_message":"No api_token passed"}}""").contains("No api_token"))
        assertEquals(44 + 10, Songs.wav(ByteArray(10)).size)
    }

    private fun sound(level: Int, seed: Int = 1): ByteArray {
        val r = java.util.Random(seed.toLong())
        return ByteArray(3200).also { b -> for (i in 0 until 1600) { val v = (r.nextGaussian() * level).toInt(); b[i * 2] = v.toByte(); b[i * 2 + 1] = (v shr 8).toByte() } }
    }

    @Test fun recognisesOnlyWhenThereIsSomethingToHear() {
        val gate = SoundGate()
        repeat(100) { assertEquals(SoundGate.Step.Quiet, gate.next(sound(20, it), 3200)) }
        assertEquals(SoundGate.Step.Opens, gate.next(sound(400), 3200))
        assertEquals(SoundGate.Step.Open, gate.next(sound(400), 3200))
        val after = List(14) { gate.next(sound(20, it), 3200) }
        assertEquals(1, after.count { it == SoundGate.Step.Closes })
        assertEquals(SoundGate.Step.Quiet, after.last())
        // A fan or a car becomes background after a while, and speech over it still opens.
        repeat(400) { gate.next(sound(500, it), 3200) }
        assertEquals(SoundGate.Step.Quiet, gate.next(sound(500, 999), 3200))
        assertEquals(SoundGate.Step.Opens, gate.next(sound(1500), 3200))
    }

    @Test fun restsWhenHotOrLowWithoutFlippingBackAndForth() {
        assertNull(Energy.decide(null, 1, 80, false))
        assertEquals(Rest.Hot, Energy.decide(null, 3, 80, false))
        assertEquals(Rest.Hot, Energy.decide(Rest.Hot, 2, 80, false)); assertNull(Energy.decide(Rest.Hot, 1, 80, false)); assertNull(Energy.decide(null, 2, 80, false))
        assertEquals(Rest.LowBattery, Energy.decide(null, 0, 14, false)); assertEquals(Rest.LowBattery, Energy.decide(Rest.LowBattery, 0, 17, false))
        assertNull(Energy.decide(Rest.LowBattery, 0, 20, false)); assertNull(Energy.decide(null, 0, 5, true))
    }

    @Test fun codingMode() = all(Skill.SwitchMode(Mode.Coding), "coding mode")

    @Test fun speaksLengths() {
        assertEquals("1 hour 30 minutes", Skills.spoken(5400))
        assertEquals("1 minute 1 second", Skills.spoken(61))
    }

    private fun heard(vararg words: Pair<String, Double>) =
        words.joinToString(",", "{\"result\":[", "]}") { (w, c) -> "{\"word\":\"$w\",\"conf\":$c}" }

    @Test fun wakesOnlyOnTheWholePhrase() {
        assertTrue(WakeWord.isWake(heard("hey" to 1.0, "hermes" to 0.9), "hermes"))
        assertTrue(WakeWord.isWake(heard("[unk]" to 1.0, "ok" to 1.0, "hermes" to 0.5), "hermes"))
        assertFalse(WakeWord.isWake(heard("hermes" to 1.0), "hermes"))
        assertFalse(WakeWord.isWake(heard("hey" to 1.0, "hermes" to 0.2), "hermes"))
        assertFalse(WakeWord.isWake(heard("hey" to 1.0, "[unk]" to 1.0, "hermes" to 1.0), "hermes"))
        assertFalse(WakeWord.isWake("{\"text\":\"\"}", "hermes"))
    }
}
