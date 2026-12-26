package app.hermesglasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppTest {
    private fun asked(s: String) = (Skills.parse(s) as? Skill.Chats)?.let { it.act to it.who }
    private fun chat(name: String, group: Boolean, fresh: Int, vararg said: Pair<String, String>) = WaChat("k$name", name, group, said.mapIndexed { i, (w, t) -> WaLine(w, t, i.toLong()) }, fresh)

    @Test fun `asking for new messages`() {
        for (s in listOf("Read my WhatsApp", "Read my messages", "Any new WhatsApp messages?", "Do I have any messages?", "check whatsapp", "What's new on WhatsApp?", "Who messaged me?", "read out my new messages please", "Any messages for me?",
            "whatsapp odu", "ವಾಟ್ಸಾಪ್ ಓದು", "ವಾಟ್ಸ್‌ಆ್ಯಪ್ ಮೆಸೇಜ್ ಓದಿ", "ಮೆಸೇಜ್ ಬಂದಿದ್ಯಾ?", "ಹೊಸ ಮೆಸೇಜ್ ಇದ್ಯಾ", "ಯಾರಾದ್ರೂ ಮೆಸೇಜ್ ಮಾಡಿದ್ರಾ?", "व्हाट्सएप पढ़ो", "मेरे मैसेज पढ़ो", "नया मैसेज आया क्या", "whatsapp padho"))
            assertEquals(s, ChatAct.Read to "", asked(s))
    }

    @Test fun `asking what someone wrote`() {
        for ((s, who) in listOf("What did Priya say?" to "priya", "what did priya say on whatsapp" to "priya", "Any message from the cricket team?" to "the cricket team", "Did Ravi reply?" to "ravi", "read Priya's messages" to "priya", "has amma written back?" to "amma",
            "ಪ್ರಿಯಾ ಏನು ಹೇಳಿದ್ರು?" to "ಪ್ರಿಯಾ", "प्रिया ने क्या कहा?" to "प्रिया", "priya enu helidru" to "priya"))
            assertEquals(s, ChatAct.From to who, asked(s))
    }

    @Test fun `other questions are left alone`() {
        for (s in listOf("What did my boss say?", "What did they just say?", "Read this", "Read me the notes", "What does the sign say?", "Any emails from the recruiter?", "What did you say?", "What's in the news?", "read my emails", "Send a message to Ravi", "What did I say?"))
            assertNull(s, asked(s))
    }

    @Test fun `reading out by itself on and off`() {
        assertEquals(ChatAct.Aloud, asked("Read my messages as they come in")?.first)
        assertEquals(ChatAct.Quiet, asked("Stop reading my messages")?.first)
        assertEquals(ChatAct.Quiet, asked("Don't read out my WhatsApp messages")?.first)
    }

    @Test fun `answers to the one just read`() {
        for (s in listOf("Reply that I'm on my way", "tell her yes", "Tell them I'll be late", "answer him no", "reply yes", "text her back", "ask him when he's coming", "ಅವಳಿಗೆ ಬರ್ತೀನಿ ಅಂತ ಹೇಳು", "उसको बोलो मैं आ रहा हूँ", "avrige bartini anta helu")) assertTrue(s, WhatsAppWords.isAnswer(s))
        for (s in listOf("tell me a joke", "tell Ravi I'm late", "what's the reply", "set a timer")) assertFalse(s, WhatsAppWords.isAnswer(s))
    }

    @Test fun `said word for word`() {
        assertEquals("I'm on my way.", WhatsAppWords.exact("Tell her I'm on my way."))
        assertEquals("I'll be ten minutes late.", WhatsAppWords.exact("Hey Kish, reply that I'll be ten minutes late"))
        assertEquals("Yes", WhatsAppWords.exact("tell her yes"))
        assertEquals("Okay, see you there.", WhatsAppWords.exact("reply saying okay, see you there"))
        for (s in listOf("Ask her if she's coming", "tell her politely that I can't come", "tell him he can keep it", "reply in Kannada that I'm late", "tell her yes in Hindi", "ಅವಳಿಗೆ ಬರ್ತೀನಿ ಅಂತ ಹೇಳು")) assertNull(s, WhatsAppWords.exact(s))
    }

    @Test fun `how messages sound`() {
        assertEquals("(a photo: New shelf)", WhatsAppWords.plain("📷 New shelf"))
        assertEquals("(a photo)", WhatsAppWords.plain("📷 Photo"))
        assertEquals("(a voice message)", WhatsAppWords.plain("🎤 Voice message (0:12)"))
        assertEquals("(an emoji)", WhatsAppWords.plain("❤️❤️"))
        assertEquals("See you at six", WhatsAppWords.plain("See you at six 😊👍🏽"))
        assertEquals("Look: (a link)", WhatsAppWords.plain("Look: https://example.com/a?b=c"))
        assertEquals("ನಾಳೆ ಬರ್ತೀಯಾ?", WhatsAppWords.plain("ನಾಳೆ ಬರ್ತೀಯಾ?"))
        assertEquals("Cricket team" to "Arjun", WhatsAppWords.split("Cricket team (3 messages): Arjun"))
        assertEquals("Priya", WhatsAppWords.name("Priya ❤️ (2 messages)"))
    }

    @Test fun `reading them out`() {
        val priya = chat("Priya", false, 2, "Priya" to "Old", "Priya" to "Running late", "Priya" to "Start without me")
        val team = chat("Cricket team", true, 3, "Arjun" to "Ground is wet", "Arjun" to "Match is off?", "Sam" to "No, at two")
        assertEquals("Priya says: Running late. Start without me.", WhatsAppWords.read(listOf(priya)))
        assertEquals("In Cricket team, Arjun: Ground is wet. Match is off? Sam: No, at two. Priya says: Running late. Start without me.", WhatsAppWords.read(listOf(team, priya)))
        assertEquals("Priya: Start without me.", WhatsAppWords.arrived(priya, 1))
        assertEquals("No new WhatsApp messages.", WhatsAppWords.read(emptyList()))
        assertEquals("Nothing new on WhatsApp. The last one was from Priya.", WhatsAppWords.read(listOf(priya.copy(fresh = 0))))
    }
}
