package app.hermesglasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class StockTest {
    @Test fun `reads what Hermes counted, and leaves out what isn't a count`() {
        val (items, unsure) = StockWords.read("Here you go:\n```json\n{\"items\":[{\"what\":\"Cable ties 200 mm\",\"count\":12,\"code\":9300675012345},{\"what\":\"\",\"count\":3},{\"what\":\"Tape\",\"count\":0},{\"what\":\"Glue\",\"count\":2,\"code\":null}],\"unsure\":\"The back row is hidden.\"}\n```", 5)!!
        assertEquals(listOf(Counted(5, "Cable ties 200 mm", 12, "9300675012345"), Counted(5, "Glue", 2)), items); assertEquals("The back row is hidden.", unsure)
        assertEquals("12 × Cable ties 200 mm, 2 × Glue. Logged. The back row is hidden.", StockWords.said(items, unsure))
        assertEquals("12 × Cable ties 200 mm. Logged. Code 9300675012345.", StockWords.said(items.take(1), ""))
        assertNull(StockWords.read("I can't see any shelf.")); assertEquals(0, StockWords.read("{\"items\":[],\"unsure\":\"Too dark.\"}")!!.first.size)
    }

    @Test fun `the file opens in Excel and can't run anything there`() {
        val csv = StockWords.csv(listOf(Counted(0, "=HYPERLINK(\"http://x\")", 2, "-12", "a \"b\"\nc"), Counted(0, "ಅಕ್ಕಿ 5 kg", 7)), ZoneId.of("UTC"))
        assertEquals("\"Time\",\"Item\",\"Count\",\"Code\",\"Note\"\r\n\"1970-01-01 00:00\",\"'=HYPERLINK(\"\"http://x\"\")\",\"2\",\"'-12\",\"a \"\"b\"\" c\"\r\n\"1970-01-01 00:00\",\"ಅಕ್ಕಿ 5 kg\",\"7\",\"\",\"\"\r\n", csv)
        assertTrue(StockWords.forSheet(listOf(Counted(0, "Tape", 12, "T-1"))).contains("\"Tape\",\"12\",\"T-1\""))
    }
}
