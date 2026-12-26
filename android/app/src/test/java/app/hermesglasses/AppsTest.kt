package app.hermesglasses

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class AppsTest {
    private fun all(skill: Skill?, vararg said: String) = said.forEach { assertEquals(it, skill, Skills.parse(it, chats = false)) }

    @Test fun `email and calendar in three languages`() = all(Skill.Apps, "What's on tomorrow?", "Hey Kish, what's on my calendar today", "Any reply from the recruiter?", "Did Priya reply?", "Move my 3 pm to 4", "Move my 3 p.m. meeting to Monday",
        "Cancel my dentist appointment", "Do I have any unread emails?", "Email Priya that I'll be there at five", "Am I free on Friday?", "What do I have on Monday", "Reschedule the interview to Tuesday, please", "Book a meeting with Sam tomorrow at 3",
        "What does my day look like?", "Add milk to my google tasks", "ನಾಳೆ ಏನಿದೆ?", "ನಾಳೆ ಏನ್ ಇದೆ ಕ್ಯಾಲೆಂಡರ್ ಅಲ್ಲಿ", "ಯಾವ್ದಾದ್ರೂ ಇಮೇಲ್ ಬಂದಿದ್ಯಾ", "naale en ide", "कल क्या है?", "कोई ईमेल आया क्या", "मेरी मीटिंग कितने बजे है")

    @Test fun `what only sounds like it goes elsewhere`() {
        all(null, "What's an email?", "How do I write a good email?", "What is a calendar year", "ಟೇಬಲ್ ಮೇಲೆ ಏನಿದೆ", "Who won the cricket today?", "Next step", "next")
        assertTrue(Skills.parse("Remind me about the meeting at three") !is Skill.Apps)
        assertEquals(Skill.Look, Skills.parse("Read this email"))
        assertTrue(Skills.parse("Text Priya that my meeting runs late") is Skill.Message)
        assertTrue(Skills.parse("Open my calendar on my laptop") is Skill.Screen)
        assertNull("an answer in a practice interview", Skills.parse("I moved the meeting and emailed everyone", Mode.Interview))
        assertNull("to be translated", Skills.parse("What's on tomorrow?", Mode.Translator))
    }

    @Test fun `follow-ups right after the apps answered`() {
        for (s in listOf("Reply to her that I'm free", "Tell her yes", "Okay, tell them I'll be there", "ಅವಳಿಗೆ ಹೌದು ಅಂತ ಹೇಳು", "उसको हाँ बोल दो", "Okay, delete it", "Move it to Friday", "Who else was that?", "what time was it", "ಅವರಿಗೆ ರಿಪ್ಲೈ ಮಾಡು")) assertTrue(s, Skills.followsUp(s))
        for (s in listOf("What's the weather?", "Play some music", "What am I looking at?", "Who won the match?", "Tell Ravi I'm late", "ಅಮ್ಮಂಗೆ ಬರ್ತೀನಿ ಅಂತ ಹೇಳು")) assertFalse(s, Skills.followsUp(s))
    }

    @Test fun `good morning, but only when that's all it is`() {
        all(Skill.Morning, "Good morning", "Good morning, Kish!", "Hey Kish, good morning", "Morning", "ಶುಭೋದಯ", "ಗುಡ್ ಮಾರ್ನಿಂಗ್ ಕಿಶ್", "सुप्रभात", "गुड मॉर्निंग", "Give me my morning brief", "What's my morning briefing?")
        for (s in listOf("Good morning, what's the weather?", "How do you say good morning in Kannada", "Text Amma good morning")) assertTrue(s, Skills.parse(s) != Skill.Morning)
    }

    @Test fun `slides, without catching a recipe`() {
        all(Skill.Slides(SlideAct.Next), "Next slide", "Next slide please", "Go to the next slide", "ಮುಂದಿನ ಸ್ಲೈಡ್", "ನೆಕ್ಸ್ಟ್ ಸ್ಲೈಡ್ ಹಾಕು", "next ಸ್ಲೈಡ್", "अगली स्लाइड", "next slide haaku")
        all(Skill.Slides(SlideAct.Back), "Previous slide", "Go back a slide", "ಹಿಂದಿನ ಸ್ಲೈಡ್", "पिछली स्लाइड")
        all(Skill.Slides(SlideAct.Start), "Start the presentation", "Start the slideshow", "प्रेजेंटेशन शुरू करो", "ಪ್ರೆಸೆಂಟೇಶನ್ ಶುರು ಮಾಡು")
        all(Skill.Slides(SlideAct.End), "End the slideshow", "Stop the presentation")
        assertNull(Skills.parse("next step", Mode.Cooking)); assertNull(Skills.parse("What's on the next slide of history?"))
    }

    @Test fun `a stocktake by voice`() {
        all(Skill.Stocktake(StockAct.Count), "Count these", "Count the boxes on this shelf", "How many bottles are on this shelf?", "ಇದನ್ನ ಎಣಿಸು", "ಎಣಿಸು", "इन्हें गिनो", "count maadu")
        all(Skill.Stocktake(StockAct.Log), "Log this", "Log these please", "Add this to the stocktake", "ಇದನ್ನ ಲಾಗ್ ಮಾಡು", "इसे लॉग करो")
        all(Skill.Stocktake(StockAct.Fix, 14), "Make it 14", "No, it's 14", "Change it to 14"); all(Skill.Stocktake(StockAct.Fix, 5), "Make it five"); all(Skill.Stocktake(StockAct.Fix, 14), "Make it fourteen", "ಹದಿನಾಲ್ಕು ಮಾಡು", "14 ಮಾಡಿ", "14 कर दो", "चौदह करो", "hadinaalku maadu"); all(Skill.Stocktake(StockAct.Fix, 24), "Actually, it's twenty-four", "make it twenty four"); all(Skill.Stocktake(StockAct.Fix, 100), "make it a hundred")
        all(Skill.Stocktake(StockAct.Undo), "Undo", "Remove the last one", "Undo that")
        all(Skill.Stocktake(StockAct.Sheet), "Put the stocktake in my Google Sheet", "Send the stocktake to Google Sheets")
        all(Skill.Stocktake(StockAct.Share), "Share the stocktake", "Export the stocktake"); all(Skill.Stocktake(StockAct.Total), "Read me the stocktake", "What's in the stocktake?"); all(Skill.Stocktake(StockAct.Clear), "Start a new stocktake")
        for (s in listOf("Count to ten in Kannada", "Count the calories in this", "How many countries are there in Africa?", "Make it shorter")) assertTrue(s, Skills.parse(s) !is Skill.Stocktake)
    }

    @Test fun `lights and plugs by voice`() {
        all(Skill.Light("the bedroom light", false), "Turn off the bedroom light", "Switch the bedroom light off"); all(Skill.Light("the lights", true), "Turn on the lights", "Turn the lights on please")
        all(Skill.Light("lights", false), "Lights off", "lights off maadu"); all(Skill.Light("bedroom light", false), "bedroom light aarsu", "bedroom light band karo"); all(Skill.Light("batti", false), "batti band karo"); all(Skill.Light("batti", true), "batti jalao"); all(Skill.Light("ಲೈಟ್", false), "ಲೈಟ್ ಆಫ್ ಮಾಡು", "ಲೈಟ್ ಆರಿಸು"); all(Skill.Light("ಬೆಡ್ರೂಮ್ ಲೈಟ್", true), "ಬೆಡ್ರೂಮ್ ಲೈಟ್ ಆನ್ ಮಾಡು", "ಬೆಡ್ರೂಮ್ ಲೈಟ್ ಹಾಕು")
        all(Skill.Light("लाइट", false), "लाइट बंद करो"); all(Skill.Light("पंखा", true), "पंखा चालू करो")
        all(Skill.Light("the lamp", null, 30), "Dim the lamp to 30 percent", "Set the lamp to 30%"); all(Skill.Light("the bedroom lights", null, 25), "Dim the bedroom lights")
        for (s in listOf("Is the traffic light green?", "Turn off the TV", "Turn on the music", "What's a good reading light?", "Turn on the flashlight")) assertTrue(s, Skills.parse(s) !is Skill.Light)
    }

    @Test fun `the setup check by voice`() = all(Skill.SetupCheck, "Check yourself", "Run a setup check", "Is everything working?", "ಸೆಟಪ್ ಚೆಕ್ ಮಾಡು", "सेटअप चेक करो")

    @Test fun `yes and no in every language`() {
        for (s in listOf("Yes", "Yeah, send it", "ಹೌದು", "ಸರಿ ಕಳಿಸು", "हाँ", "हां भेज दो", "ठीक है")) assertEquals(s, true, Skills.yesNo(s))
        for (s in listOf("No", "ಬೇಡ", "नहीं", "मत भेजो")) assertEquals(s, false, Skills.yesNo(s))
        for (s in listOf("Yes but change the time", "delete it", "change it")) assertNull(s, Skills.yesNo(s))
    }

    // ---------- what is shown before anything happens ----------

    private fun ask(tool: String, details: String?, names: Map<String, String> = emptyMap()) = AppWords.describe(Approval("p", 1, "a", tool, details?.let(::JSONObject), "$tool ${details ?: "{\"body\": \"cut"}"), names::get)

    @Test fun `an email is read back with everyone who gets it`() {
        val a = ask("connectors__gmail__GMAIL_SEND_EMAIL", """{"recipient_email":"priya@example.com","cc":["boss@example.com"],"subject":"Friday","body":"I'm free at 3.","user_id":"me","is_html":false,"attachment":{"name":"cv.pdf"}}""")
        assertEquals("Email to priya@example.com?", a.title); assertEquals("Send", a.verb)
        assertEquals("Copy to: boss@example.com\nSubject: Friday\n\"I'm free at 3.\"\nattachment: name cv.pdf", a.words)
        assertTrue(a.aloud, a.aloud.startsWith("Email to priya@example.com. Copy to: boss@example.com.") && a.aloud.endsWith("Shall I send it?"))
        val r = ask("connectors__gmail__REPLY_TO_THREAD", """{"thread_id":"18f2ab","message_body":"Yes!"}""", mapOf("18f2ab" to "Interview, from Dana"))
        assertEquals("Reply to Interview, from Dana?", r.title); assertEquals("\"Yes!\"", r.words)
        assertTrue(ask("connectors__gmail__SEND_EMAIL", """{"recipient_email":"a@b.co","body":"${"word ".repeat(300)}"}""").aloud.let { it.length < 480 && "on your watch" in it })
    }

    @Test fun `an event is named, not numbered`() {
        val names = mapOf("ev123456" to "Dentist, Mon 28 Dec, 3:00 pm")
        val d = ask("connectors__googlecalendar__GOOGLECALENDAR_DELETE_EVENT", """{"calendar_id":"primary","event_id":"ev123456"}""", names)
        assertEquals("Delete Dentist, Mon 28 Dec, 3:00 pm?", d.title); assertEquals("Delete", d.verb); assertEquals("", d.words)
        val m = ask("connectors__googlecalendar__PATCH_EVENT", """{"calendar_id":"team@example.com","event_id":"ev123456","start_time":"2026-12-28T16:00:00"}""", names)
        assertEquals("Change Dentist, Mon 28 Dec, 3:00 pm?", m.title); assertEquals("Now at: Mon 28 Dec, 4:00 pm\ncalendar id: team@example.com", m.words)
        val c = ask("connectors__googlecalendar__CREATE_EVENT", """{"summary":"Coffee","start_datetime":"2026-12-29T10:00:00","event_duration_hour":0,"event_duration_minutes":30,"attendees":["sam@example.com"],"timezone":"Australia/Melbourne"}""")
        assertEquals("Add Coffee?", c.title); assertEquals("Tue 29 Dec, 10:00 am\nFor: 30 min\nInvites: sam@example.com", c.words)
    }

    @Test fun `anything else is shown in full, and never looks harmless when it can't be read`() {
        val s = ask("connectors__googlesheets__GOOGLESHEETS_SPREADSHEETS_VALUES_APPEND", """{"spreadsheetId":"sheet99","range":"A1","values":[["Tape",12],["Glue",3]]}""", mapOf("sheet99" to "Kish stocktake"))
        assertEquals("Google Sheets: spreadsheets values append?", s.title); assertTrue(s.words, "Kish stocktake" in s.words && "Tape, 12; Glue, 3" in s.words)
        val cut = ask("connectors__gmail__SEND_EMAIL", null); assertTrue(cut.words, "cut" in cut.words); assertTrue("too long" in cut.aloud)
    }

    @Test fun `Hermes is told to ask about everything that isn't reading`() {
        val r = AppWords.rules(mapOf("gmail" to listOf("GMAIL_SEND_EMAIL", "GMAIL_WINK", "GMAIL_BATCH_MODIFY_MESSAGES")))
        fun asks(name: String) = r.any { g -> Regex(g.split("*").joinToString(".*") { Regex.escape(it) }, RegexOption.IGNORE_CASE).matches(name) }
        for (n in listOf("connectors__gmail__GMAIL_SEND_EMAIL", "connectors__gmail__SEND_EMAIL", "connectors__gmail__WINK", "connectors__gmail__GMAIL_WINK", "connectors__gmail__BATCH_MODIFY_MESSAGES", "connectors__googlecalendar__GOOGLECALENDAR_DELETE_EVENT", "connectors__slack__SEND_MESSAGE")) assertTrue(n, asks(n))
        for (n in listOf("connectors__gmail__FETCH_EMAILS", "connectors__gmail__GMAIL_FETCH_EMAILS", "connectors__googlecalendar__EVENTS_LIST", "web_search")) assertFalse(n, asks(n))
    }

    @Test fun `times the way people say them`() {
        val melbourne = ZoneId.of("Australia/Melbourne")
        assertEquals("Mon 28 Dec, 3:00 pm", AppWords.time("2026-12-28T15:00:00+11:00", melbourne)); assertEquals("Mon 28 Dec, 3:00 pm", AppWords.time("2026-12-28T04:00:00Z", melbourne))
        assertEquals("Mon 28 Dec", AppWords.time("2026-12-28", melbourne)); assertEquals("next Friday", AppWords.time("next Friday", melbourne))
    }
}
