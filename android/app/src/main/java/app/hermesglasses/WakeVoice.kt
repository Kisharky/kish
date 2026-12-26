package app.hermesglasses

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Whose "Hey Kish" it was. Learnt on the phone from five of them, as a small weighing-up of the numbers [WakeNet] hears, against those of
 * other people that come with the app. It makes other voices wake Kish much less often. It's not a lock: a similar voice can get through.
 */
class WakeVoice(private val weights: FloatArray, private val bias: Float) {
    /** Above 0: more likely the user than somebody else. */
    fun score(rows: Collection<FloatArray>, all: Others): Float {
        var s = bias; var k = 0
        for (r in rows) for (v in r) { s += all.even(k, v) * weights[k]; k++ }
        return s
    }

    fun toJson(): String = JSONObject().put("b", bias.toDouble()).put("w", JSONArray(weights.map { Math.round(it * 1e6) / 1e6 })).toString()

    /** "Hey Kish" from many other people: how the numbers usually are, and [many] examples. */
    class Others(private val mid: FloatArray, private val spread: FloatArray, val many: Array<FloatArray>) {
        private val shrink = 4 / sqrt(mid.size.toFloat())
        fun even(k: Int, v: Float) = (v - mid[k]) / spread[k] * shrink

        companion object {
            /** As tools/wake/others.py writes it: how many, how long, the usual numbers, how much they vary, then the examples in steps of 0.55. */
            fun read(bytes: ByteArray): Others {
                val f = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN); val n = f.getInt(); val long = f.getInt()
                val mid = FloatArray(long) { f.getFloat() }; val spread = FloatArray(long) { f.getFloat() }
                return Others(mid, spread, Array(n) { FloatArray(long) { f.get() * .55f } })
            }
        }
    }

    companion object {
        /** How many times it has to be said. */
        const val TIMES = 5

        fun fromJson(s: String?): WakeVoice? = runCatching { JSONObject(s!!).let { o -> val a = o.getJSONArray("w"); WakeVoice(FloatArray(a.length()) { a.getDouble(it).toFloat() }, o.getDouble("b").toFloat()) } }.getOrNull()

        /** [mine]: the last second of numbers around the end of each "Hey Kish", several per time it was said. */
        fun learn(mine: List<FloatArray>, all: Others, steps: Int = 300): WakeVoice {
            val n = all.many[0].size
            val x = (mine.map { v -> FloatArray(n) { all.even(it, v[it]) } } + all.many.map { v -> FloatArray(n) { all.even(it, v[it]) } })
            val w = FloatArray(n); var b = 0f; val g = FloatArray(n)
            repeat(steps) {
                g.fill(0f); var gb = 0f
                x.forEachIndexed { i, r ->
                    var s = b; for (k in 0 until n) s += r[k] * w[k]
                    val off = (1 / (1 + exp(-s)) - if (i < mine.size) 1f else 0f) * .5f / if (i < mine.size) mine.size else all.many.size
                    for (k in 0 until n) g[k] += off * r[k]
                    gb += off
                }
                for (k in 0 until n) w[k] -= RATE * (g[k] + KEEP_SMALL * w[k])
                b -= RATE * gb
            }
            return WakeVoice(w, b)
        }
        private const val RATE = .05f
        private const val KEEP_SMALL = .01f
    }
}

/** The user's own "Hey Kish", taught in five tries and kept on this phone, encrypted. */
class OwnVoice(private val context: android.content.Context, private val store: Store) {
    private val _now = kotlinx.coroutines.flow.MutableStateFlow(WakeVoice.fromJson(store["voice"]))
    val now: kotlinx.coroutines.flow.StateFlow<WakeVoice?> = _now

    suspend fun learn(t: WakeWord.Companion.Teaching) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val v = WakeVoice.learn(t.moments, WakeWord.others(context))
        store["voice"] = v.toJson(); _now.value = v
        Diag.log("wake: learnt the user's voice from ${t.heard} tries")
    }
    fun forget() { store["voice"] = null; _now.value = null }
}
