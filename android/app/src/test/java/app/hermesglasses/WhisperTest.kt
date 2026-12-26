package app.hermesglasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhisperTest {
    @Test fun `asking for hints, with or without what it's about`() {
        for ((s, t) in listOf("Whisper" to "", "Hey Kish, whisper" to "", "start whispering" to "", "whisper to me" to "", "whisper hints in my ear" to "", "Whisper about the supplier meeting" to "the supplier meeting",
            "whisper during my salary talk" to "my salary talk", "Kish, whisper, I'm meeting Priya about the jackets" to "i'm meeting priya about the jackets", "give me hints during the meeting" to "the meeting", "ವಿಸ್ಪರ್ ಮಾಡು" to "", "ಮೀಟಿಂಗ್ ಬಗ್ಗೆ ವಿಸ್ಪರ್ ಮಾಡು" to "ಮೀಟಿಂಗ್ ಬಗ್ಗೆ", "फुसफुसाओ" to ""))
            assertEquals(s, t, WhisperWords.start(s))
        for (s in listOf("Stop whispering", "Hey Kish, stop the whispering", "stop the hints", "ವಿಸ್ಪರ್ ನಿಲ್ಲಿಸು", "व्हिस्पर बंद करो")) { assertTrue(s, WhisperWords.stop(s)); assertEquals(s, Skill.More(Extra.Hush), Skills.parse(s)) }
        for (s in listOf("play careless whisper", "what is whisper", "who sings whisper")) assertNull(s, WhisperWords.start(s))
        assertEquals(Skill.More(Extra.Whisper("the supplier meeting")), Skills.parse("Whisper about the supplier meeting"))
    }

    @Test fun `a real interview is refused and a practice one isn't`() {
        for (s in listOf("my job interview", "the exam", "my driving test", "ಇಂಟರ್ವ್ಯೂ")) assertTrue(s, WhisperWords.isUnfair(s))
        for (s in listOf("a practice interview", "my mock interview with sam", "the supplier meeting", "the contest", "")) assertFalse(s, WhisperWords.isUnfair(s))
        assertTrue("STOP" in WhisperWords.briefing("", "", Language.English, emptyList(), "")); assertFalse("reply with only STOP" in WhisperWords.briefing("practice interview", "", Language.English, emptyList(), ""))
    }

    @Test fun `only a real hint is heard`() {
        val none = emptyList<String>()
        for (a in listOf("-", "–", " - ", "", "Nothing.", "No hint", "Sorry, that took too long.")) assertNull(a, WhisperWords.read(a, none))
        assertEquals("You told Felix Thursday.", WhisperWords.read("\"You told Felix Thursday.\"\n", none))
        assertNull(WhisperWords.read("you told felix thursday.", listOf("You told Felix Thursday.")))
        assertEquals(WhisperWords.STOPPED, WhisperWords.read("STOP.", none))
        assertTrue(WhisperWords.read(List(60) { "word" }.joinToString(" "), none)!!.length < 140)
        assertTrue(WhisperWords.worth("When can you deliver?")); assertFalse(WhisperWords.worth("Yeah, right, okay.")); assertTrue(WhisperWords.worth(List(40) { "word" }.joinToString(" ")))
    }

    @Test fun `what fits the topic comes first`() {
        val all = listOf(Note("a", 2_000, 60, Note.State.Done, "Lecture", "Ports.", emptyList(), listOf("Exam on 3 March")), Note("b", 1_000, 60, Note.State.Done, "Denim supplier", "Late jackets.", listOf("Email the supplier"), listOf("300 pieces")), Note("c", 3_000, 5, Note.State.Stuck))
        val b = WhisperWords.background("the denim supplier", all)
        assertTrue(b, b.indexOf("300 pieces") in 0 until b.indexOf("Exam on 3 March"))
    }
}
