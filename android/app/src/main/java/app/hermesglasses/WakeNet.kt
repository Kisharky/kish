package app.hermesglasses

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * Hears "Hey Kish" itself, instead of reading along like [WakeWord]'s speech model: three small networks, one after the other, all on the phone.
 * The first two turn sound into 96 numbers every 80 ms (openWakeWord's, Apache 2.0). The last, [WakeHead], is Kish's own: it looks at the
 * last second of those numbers and says how much it was the phrase. tools/wake shows how it was taught and how well it does.
 */
class WakeNet(context: Context) : AutoCloseable {
    private val first = model(context, "wake-mel.tflite") // the build sets it to take PIECE + LAP at a time
    private val second = model(context, "wake-ear.tflite")
    private val head = context.resources.openRawResource(R.raw.wake_kish).use { WakeHead.read(it.readBytes()) }

    private val sound = floats(PIECE + LAP)
    private val rowsOut = floats(ROWS * BANDS)
    private val seen = floats(SEEN * BANDS)
    private val numbers = floats(WakeHead.NUMBERS)
    private val waiting = FloatArray(PIECE + LAP)
    private var filled = 0
    private val rows = FloatArray(SEEN * BANDS)
    private var known = 0 // rows so far
    /** The last second, oldest first. */
    val recent = ArrayDeque<FloatArray>()
    private var before = NOTHING
    /** The second in which it was clearest lately, for telling whose voice it was. */
    var clearest: List<FloatArray>? = null
        private set
    private var clear = NOTHING

    fun reset() { filled = 0; known = 0; recent.clear(); before = NOTHING; clearest = null; clear = NOTHING }

    /** 16-bit sound at 16 kHz. How much the clearest moment in it was the phrase, or null if it was too short to tell. */
    fun hear(pcm: ByteArray, bytes: Int): Float? {
        var best: Float? = null
        for (i in 0 until bytes / 2) {
            waiting[filled++] = ((pcm[2 * i + 1].toInt() shl 8) or (pcm[2 * i].toInt() and 0xFF)).toFloat()
            if (filled == waiting.size) {
                piece()?.let { best = max(best ?: NOTHING, it) }
                System.arraycopy(waiting, PIECE, waiting, 0, LAP); filled = LAP
            }
        }
        return best
    }

    private fun piece(): Float? {
        sound.rewind(); waiting.forEach { sound.putFloat(it) }; sound.rewind(); rowsOut.rewind()
        first.run(sound, rowsOut)
        rowsOut.rewind()
        System.arraycopy(rows, ROWS * BANDS, rows, 0, (SEEN - ROWS) * BANDS)
        for (k in 0 until ROWS * BANDS) rows[(SEEN - ROWS) * BANDS + k] = rowsOut.getFloat() / 10 + 2
        known += ROWS
        if (known < SEEN) return null
        seen.rewind(); rows.forEach { seen.putFloat(it) }; seen.rewind(); numbers.rewind()
        second.run(seen, numbers)
        numbers.rewind()
        if (recent.size == head.length) recent.removeFirst()
        recent.addLast(FloatArray(WakeHead.NUMBERS) { numbers.getFloat() })
        if (recent.size < head.length) return null
        val now = head.score(recent)
        val both = (now + before) / 2 // two looks in a row, so that one odd moment isn't enough
        before = now
        clear -= .15f // what was clear seconds ago isn't what was said now
        if (both > clear) { clear = both; clearest = recent.toList() }
        return both.takeIf { it > NOTHING / 4 }
    }

    override fun close() { first.close(); second.close() }

    companion object {
        private const val PIECE = 1_280 // 80 ms
        private const val LAP = 480
        private const val ROWS = 8
        private const val BANDS = 32
        private const val SEEN = 76 // rows, 0.76 s
        private const val NOTHING = -100f
        private fun floats(n: Int) = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder())
        private fun model(context: Context, name: String): Interpreter {
            val bytes = context.assets.open(name).use { it.readBytes() }
            return Interpreter(ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).also { it.rewind() }, Interpreter.Options().setNumThreads(1))
        }
    }
}

/** Kish's own part: a small network over the last [length] times 96 numbers. */
class WakeHead(val length: Int, private val wide: Int, private val mid: FloatArray, private val spread: FloatArray, private val a: FloatArray, private val ab: FloatArray, private val b: FloatArray, private val bb: FloatArray,
    private val c: FloatArray, private val cb: FloatArray, private val d: FloatArray, private val db: FloatArray) {
    /** Above 0: more likely the phrase than not. */
    fun score(rows: Collection<FloatArray>): Float {
        val h = FloatArray(length * wide); var t = 0
        val x = FloatArray(NUMBERS)
        for (r in rows) {
            for (i in 0 until NUMBERS) x[i] = (r[i] - mid[i]) / spread[i]
            layer(x, a, ab, wide).copyInto(h, t * wide); t++
        }
        val u = layer(layer(h, b, bb, bb.size), c, cb, cb.size)
        var s = db[0]; for (i in u.indices) s += u[i] * d[i]
        return s
    }

    private fun layer(x: FloatArray, w: FloatArray, bias: FloatArray, n: Int): FloatArray {
        val o = bias.copyOf()
        for (i in x.indices) { val v = x[i]; if (v != 0f) { val at = i * n; for (j in 0 until n) o[j] += v * w[at + j] } }
        for (j in 0 until n) if (o[j] < 0) o[j] = 0f
        return o
    }

    companion object {
        const val NUMBERS = 96
        /** As tools/wake/train.py writes it: two whole numbers, then the weights, all little-endian. */
        fun read(bytes: ByteArray): WakeHead {
            val f = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN); val length = f.getInt(); val wide = f.getInt()
            fun next(n: Int) = FloatArray(n) { f.getFloat() }
            return WakeHead(length, wide, next(NUMBERS), next(NUMBERS), next(NUMBERS * wide), next(wide), next(length * wide * 64), next(64), next(64 * 32), next(32), next(32), next(1)).also { require(!f.hasRemaining()) }
        }
    }
}
