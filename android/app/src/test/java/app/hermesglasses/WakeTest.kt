package app.hermesglasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/** The part of "Hey Kish" that is Kish's own. What the first two networks hear comes from tools/wake, for a few scenes. */
class WakeTest {
    private fun raw(name: String) = File("src/main/res/raw/$name.bin").readBytes()
    /** Scenes from tools/wake/export.py: the last second of numbers, and what the model said in training. */
    private val scenes = javaClass.getResourceAsStream("/wake_scenes.bin")!!.readBytes().let { b ->
        val f = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN); val n = f.getInt(); val long = f.getInt()
        List(n) { f.getFloat() to List(long) { FloatArray(96) { f.getFloat() } } }
    }

    @Test fun `the phone comes to the same answer as the training did`() {
        val head = WakeHead.read(raw("wake_kish"))
        for ((want, rows) in scenes) assertEquals(want, head.score(rows), .02f)
        assertTrue(scenes.any { it.first > 2 } && scenes.any { it.first < -3 })
    }

    @Test fun `a clear one wakes at once, and an unclear one the second time`() {
        val j = WakeWord.WakeJudge()
        assertTrue(j.wakes(WakeWord.WakeJudge.SURE + .1f, 1_000))
        val k = WakeWord.WakeJudge(); val near = WakeWord.WakeJudge.AGAIN + .1f
        assertFalse(k.wakes(near, 1_000)); assertFalse("the same one, still", k.wakes(near, 1_100)); assertFalse(k.wakes(-9f, 1_200))
        assertTrue("said again", k.wakes(near, 4_000))
        assertFalse("much later", WakeWord.WakeJudge().run { wakes(near, 1_000); wakes(-9f, 1_100); wakes(near, 60_000) })
    }

    @Test fun `the speech model only counts if this one thought it possible`() {
        val j = WakeWord.WakeJudge()
        j.wakes(-20f, 5_000); assertFalse(j.agrees(5_100))
        j.wakes(WakeWord.WakeJudge.MAYBE + .1f, 6_000); assertTrue(j.agrees(7_000)); assertFalse(j.agrees(20_000))
        assertFalse(j.wakes(null, 7_000))
    }

    @Test fun `five tries tell one voice from the others`() {
        val all = WakeVoice.Others.read(raw("wake_others"))
        assertTrue(all.many.size > 200)
        val r = Random(1); val long = all.many[0].size
        // Somebody who is like everyone else, except for a manner of their own.
        val manner = FloatArray(long) { (r.nextFloat() - .5f) * 14 }
        fun mine() = all.many[r.nextInt(all.many.size)].let { o -> FloatArray(long) { o[it] + manner[it] } }
        val v = WakeVoice.learn(List(20) { mine() }, all)
        fun rows(x: FloatArray) = x.toList().chunked(96).map { it.toFloatArray() }
        assertTrue((1..20).count { v.score(rows(mine()), all) > -.5f } >= 18)
        assertTrue(all.many.take(100).count { v.score(rows(it), all) > -.5f } <= 20)
        val back = WakeVoice.fromJson(v.toJson()); assertNotNull(back); val x = rows(mine()); assertEquals(v.score(x, all), back!!.score(x, all), .01f)
        assertNull(WakeVoice.fromJson("nonsense")); assertNull(WakeVoice.fromJson(null))
    }
}
