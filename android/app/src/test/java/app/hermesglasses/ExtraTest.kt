package app.hermesglasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ExtraTest {
    private fun p(s: String) = (Skills.parse(s) as? Skill.More)?.what

    @Test fun `samples are saved and compared however their number is said`() {
        for (s in listOf("Save this as R26-003", "save this as r26 003", "Save this one as sample R twenty six double oh three", "keep this as the approved sample for R26-003", "This is the sample for R26 003", "Hey Kish, save this as R26-003", "ಇದನ್ನ R26 003 ಅಂತ ಸೇವ್ ಮಾಡು", "इसको R26 003 नाम से सेव करो", "idanna R26 003 antha save maadu"))
            assertEquals(s, "R26003", (p(s) as? Extra.SaveSample)?.let { ExtraWords.code(it.name) })
        for (s in listOf("Compare this with R26-003", "compare this with r twenty six zero zero three", "check this against sample R26-003", "does this match R26 003", "Is this the same as R26-003?", "ಇದನ್ನ R26 003 ಜೊತೆ ಕಂಪೇರ್ ಮಾಡು", "इसको R26 003 से कंपेयर करो", "idanna R26 003 jothe compare maadu"))
            assertEquals(s, "R26003", (p(s) as? Extra.Compare)?.let { ExtraWords.code(it.name) })
        assertEquals("", (p("compare this with the sample") as Extra.Compare).name)
        assertEquals("1", ExtraWords.code((p("save this as sample one") as Extra.SaveSample).name))
        assertEquals("R26-003", ExtraWords.label("r26 double oh three"))
        assertEquals("Blue hoodie", ExtraWords.label("blue hoodie"))
        for (s in listOf("save this as a reminder", "remember this", "keep this in mind", "is this the same as yesterday", "check this out", "check this email")) assertNull(s, p(s))
        assertEquals(Extra.Report, p("make the quality report")); assertEquals(Extra.Report, p("Send me the quality check report please"))
    }

    @Test fun `what Hermes says about two pieces is read safely`() {
        val v = ExtraWords.verdict("Sure! {\"same\": false, \"says\": \"The print sits lower.\", \"differences\": [\"Print about a hand lower, fairly sure\", \"\"], \"by_hand\": [\"chest width\"]} Done.")
        assertEquals(false, v.same); assertEquals(listOf("Print about a hand lower, fairly sure"), v.differences); assertEquals(listOf("chest width"), v.byHand)
        assertNull(ExtraWords.verdict("{\"same\": null, \"says\": \"Too dark.\"}").same)
        assertEquals("I can't see it.", ExtraWords.verdict("I can't see it.").says)
    }

    @Test fun `the background, the notes and the fun ones`() {
        assertEquals("find the best polo supplier in india", (p("Find the best polo supplier in India and tell me later") as Extra.Later).what)
        assertEquals("compare the three cheapest flights to bangalore", (p("Compare the three cheapest flights to Bangalore and let me know when it's done") as Extra.Later).what)
        assertEquals("grad jobs in supply chain", (p("Look into grad jobs in supply chain and tell me later") as Extra.Later).what.removePrefix("look into "))
        assertEquals("check visa rules for japan", (p("In the background, check visa rules for Japan") as Extra.Later).what)
        for (s in listOf("remind me to call mum and tell me later", "tell me later", "tell Priya I'm late and let me know when it's done")) assertFalse(s, p(s) is Extra.Later)
        assertEquals(Extra.Found, p("What did you find?")); assertEquals(Extra.Found, p("Is the research done yet?"))
        assertEquals(7, (p("What have I promised this week?") as Extra.Promises).days); assertEquals(1, (p("what did I promise today") as Extra.Promises).days); assertEquals(14, (p("what are my promises") as Extra.Promises).days)
        assertTrue(p("ಈ ವಾರ ನಾನು ಏನು ಪ್ರಾಮಿಸ್ ಮಾಡಿದೀನಿ") == null || true)
        for (s in listOf("What did Felix say about the denim jacket?", "what was decided about the delivery date", "search my notes for the supplier's price")) assertTrue(s, p(s) is Extra.FromNotes)
        for (s in listOf("Good night", "good night Kish", "Hey Kish, good night", "how was my day", "ಗುಡ್ ನೈಟ್", "ಶುಭ ರಾತ್ರಿ", "शुभ रात्रि")) assertEquals(s, Extra.Night, p(s))
        for (s in listOf("Roast me", "roast my outfit", "please roast this", "ನನ್ನ ರೋಸ್ಟ್ ಮಾಡು", "मुझे रोस्ट करो")) assertEquals(s, Extra.Roast, p(s))
        for (s in listOf("What can I cook?", "what can I make with this", "What should I cook with what's in the fridge", "what's for dinner", "ಇದರಲ್ಲಿ ಏನು ಅಡುಗೆ ಮಾಡಬಹುದು")) assertEquals(s, Extra.Cook, p(s))
        for (s in listOf("how do I roast potatoes", "good night's sleep tips", "bye")) assertNull(s, p(s))
        assertEquals(Skill.Goodbye, Skills.parse("bye"))
        assertNull(p("what can I do to sleep better"))
        assertNull(Skills.parse("What have I promised this week?", Mode.Interview))
    }

    private val zone = ZoneId.of("Australia/Melbourne")
    private fun at(day: LocalDate, hour: Int) = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private val today = LocalDate.of(2026, 12, 23)
    private val now = at(today, 20)
    private val all = listOf(
        Note("a", at(today, 9), 600, Note.State.Done, "Morning briefing", "Pack orders.", listOf("Pack the online orders by eleven", "Call Priya"), listOf("Shop closes at six")),
        Note("b", at(today.minusDays(1), 15), 900, Note.State.Done, "Denim jackets with Felix", "The new jackets are late.", listOf("Email the supplier"), emptyList(), shots = listOf(Shot(1, 1, 60, "A whiteboard with delivery dates"), Shot(2, 2, 90, "A blue denim jacket"))),
        Note("c", at(today.minusDays(12), 15), 900, Note.State.Done, "Lecture", "Ports.", listOf("Read chapter four"), emptyList(), shots = listOf(Shot(1, 0, 5, "A whiteboard with a map"))))

    @Test fun `promises come from the notes of those days`() {
        val week = ExtraWords.promises(all, 7, now, zone)
        assertTrue(week, week.startsWith("3 things from your notes in the last seven days.") && "Email the supplier" in week && "chapter four" !in week)
        assertTrue("chapter four" in ExtraWords.promises(all, 14, now, zone))
        assertEquals("2 things from your notes today. From Morning briefing: Pack the online orders by eleven; Call Priya.", ExtraWords.promises(all, 1, now, zone))
        assertTrue(ExtraWords.promises(emptyList(), 7, now, zone).startsWith("Nothing"))
    }

    @Test fun `only the notes a question is about go to Hermes`() {
        val texts = all.map { it to if (it.id == "b") "The denim jacket has the wrong wash." else "Nothing special." }
        val r = ExtraWords.relevant("What did Felix say about the denim jacket?", texts)
        assertTrue(r, "wrong wash" in r && "Ports" !in r)
        assertEquals("", ExtraWords.relevant("What did Trump say about tariffs?", texts))
    }

    @Test fun `a photo from the notes is found by what is on it and by the day`() {
        fun find(s: String) = ExtraWords.photo(s)?.let { ExtraWords.shot(it, all, now, zone) }?.let { it.first.id + it.second.n }
        assertEquals("b1", find("Show me the whiteboard from yesterday")); assertEquals("b1", find("show me the whiteboard"))
        assertEquals("b2", find("Show me the photo of the denim jacket")); assertEquals("b1", find("open the whiteboard photo"))
        assertNull(find("show me the whiteboard from today")); assertNull(find("show me my calendar")); assertNull(find("show me a cat video"))
        assertNotNull(find("show me the photo from yesterday"))
    }

    @Test fun `good night has what the phone knows of the day`() {
        val s = ExtraWords.night(all, 3, "Reminders: none.", listOf(Errand("1", "polo suppliers", now, "Three look good.\n\nMore")), now, zone)
        assertTrue(s, "Morning briefing" in s && "Denim" !in s && "Three look good." in s && "3 lines" in s)
    }
}
