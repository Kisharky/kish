package app.hermesglasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private fun read(answer: String) = Reminder.read(answer, zone)

    @Test fun `the phone's lines are taken out and understood`() {
        val o = read("ಸರಿ guru, ಏಳು ಗಂಟೆಗೆ ನೆನಪಿಸ್ತೀನಿ.\nREMIND: 2026-12-26 19:00 | ಅಮ್ಮಂಗೆ call ಮಾಡು")
        assertEquals("ಸರಿ guru, ಏಳು ಗಂಟೆಗೆ ನೆನಪಿಸ್ತೀನಿ.", o.say)
        assertEquals(listOf(Reminder(0, at("2026-12-26T19:00"), "ಅಮ್ಮಂಗೆ call ಮಾಡು")), o.set)
    }

    @Test fun `repeats, changes and messy writing`() {
        val o = read("Done.\n**REMIND: 2026-12-28T7:05 | \"gym\" | every weekday**\n- FORGET: #3\nFORGET: 4")
        assertEquals("Done.", o.say)
        assertEquals(listOf(Reminder(0, at("2026-12-28T07:05"), "gym", "weekday")), o.set)
        assertEquals(listOf(3, 4), o.drop)
        assertEquals("Okay", read("Okay\nREMIND: tomorrow | x").say) // not understood, and never read out
        assertTrue(read("Okay\nREMIND: 2026-13-45 19:00 | x").set.isEmpty())
    }

    @Test fun `an answer in Kannada only keeps its words`() {
        assertEquals("ಸರಿ, ನೆನಪಿಸ್ತೀನಿ.", read("ಸರಿ, ನೆನಪಿಸ್ತೀನಿ.\nREMIND: 2026-12-26 19:00 | ಹಾಲು ತಗೋ").say)
        assertEquals("ಸರಿ, ತೆಗೆದೆ.", read("ಸರಿ, ತೆಗೆದೆ.\n- FORGET: 2").say)
        assertEquals("ಸೀಟ್ ಇದೆ.", Jobs.split("ಸೀಟ್ ಇದೆ.\nLINK: https://example.com/a").first)
    }

    @Test fun `ordinary answers are left alone`() {
        val text = "I can remind you if you tell me when."
        assertEquals(Reminder.Companion.Orders(text, emptyList(), emptyList()), read(text))
    }

    @Test fun `the next time`() {
        val friday = Reminder(1, at("2026-12-25T08:00"), "x", "weekday")
        assertEquals(at("2026-12-28T08:00"), Reminder.next(friday, at("2026-12-25T08:00"), zone)!!.at)
        assertEquals(at("2027-01-01T08:00"), Reminder.next(friday.copy(every = "week"), at("2026-12-25T09:00"), zone)!!.at)
        assertEquals(at("2026-12-30T08:00"), Reminder.next(friday.copy(every = "day"), at("2026-12-29T20:00"), zone)!!.at)
        assertNull(Reminder.next(friday.copy(every = ""), 0, zone))
    }

    @Test fun `asking for one in any language`() {
        listOf("Remind me at seven", "ಏಳು ಗಂಟೆಗೆ ನೆನಪಿಸು", "nenapisu aaru gantege", "kal subah yaad dilana", "मुझे सात बजे याद दिला देना", "ರಿಮೈಂಡರ್ ಇಡು", "wake me at six", "don't let me forget the milk")
            .forEach { assertTrue(it, Reminder.isAbout(it)); assertFalse(it, Reminder.isQuestion(it)) }
        listOf("What reminders do I have", "ರಿಮೈಂಡರ್ ಇಟ್ಟಿದ್ದಾ", "Did you set my reminder?").forEach { assertTrue(it, Reminder.isAbout(it) && Reminder.isQuestion(it)) }
        assertFalse(Reminder.isAbout("What's the weather"))
        assertTrue(Reminder(1, 0, "wake up").isAlarm)
        assertFalse(Reminder(1, 0, "call mum").isAlarm)
    }
}
