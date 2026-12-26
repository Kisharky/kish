package app.hermesglasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InterpretTest {
    private fun start(s: String, mine: String = "English") = InterpretWords.start(s, mine)

    @Test fun `starting it`() {
        for ((s, theirs) in listOf("Live translate" to "", "Start live translation" to "", "Hey Kish, live translate Spanish" to "Spanish", "translate what they're saying" to "", "Translate this conversation from Mandarin" to "Mandarin", "interpret for me" to "", "be my interpreter" to "",
            "Translate between Greek and English" to "Greek", "start translating Vietnamese to English" to "Vietnamese", "live translate Italian into English please" to "Italian", "talk to him in Arabic" to "Arabic", "ಲೈವ್ ಅನುವಾದ ಮಾಡು" to "", "translate shuru maadu" to "", "लाइव ट्रांसलेट करो" to ""))
            assertEquals(s, Interpreting("English", theirs), start(s))
        assertEquals(Interpreting("Hindi", "Tamil"), start("live translate Tamil into Hindi"))
        assertEquals(Interpreting("Kannada", "Hindi"), start("live translate Hindi", "Kannada"))
    }

    @Test fun `one sentence to translate is something else`() {
        for (s in listOf("Translate hello into Spanish", "How do you say thank you in French?", "translate this", "Translator mode", "turn on translation mode", "What's the Spanish word for dog?", "translate the sign")) assertNull(s, start(s))
    }

    @Test fun `stopping it`() {
        for (s in listOf("Stop translating", "hey Kish stop", "Okay thank you. Stop the translation.", "ಅನುವಾದ ಸಾಕು", "ट्रांसलेशन बंद करो", "stop live translation")) assertTrue(s, InterpretWords.stop(s))
        for (s in listOf("The bus stop is over there", "Stop, that's too much", "we stop at the bank", "I can't stop laughing")) assertFalse(s, InterpretWords.stop(s))
    }

    @Test fun `whose language it is`() {
        val none = { _: String -> null }
        assertEquals(true, InterpretWords.isMine("Where is the station?", "English", none))
        assertEquals(false, InterpretWords.isMine("¿Dónde está la estación de tren?", "English") { "es" })
        assertEquals(false, InterpretWords.isMine("车站在哪里", "English", none))
        assertEquals(false, InterpretWords.isMine("ಸ್ಟೇಷನ್ ಎಲ್ಲಿದೆ?", "English", none))
        assertEquals(true, InterpretWords.isMine("ಸ್ಟೇಷನ್ ಎಲ್ಲಿದೆ?", "Kannada", none))
        assertEquals(false, InterpretWords.isMine("Where is the station?", "Kannada", none))
        assertEquals(true, InterpretWords.isMine("स्टेशन कहाँ है?", "Hindi", none))
        assertNull(InterpretWords.isMine("Oh", "English", none))
        assertEquals(false, InterpretWords.isMine("Dov'è la stazione dei treni per Milano", "English", none))
    }

    @Test fun `the interpreter only translates`() {
        val said = InterpretWords.briefing(Interpreting("English", "Greek"))
        assertTrue("Greek" in said && "English" in said && "never answered" in said)
        assertTrue("notice which one" in InterpretWords.briefing(Interpreting("English")))
    }
}
