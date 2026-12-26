package app.hermesglasses.wrist

import kotlin.math.sqrt

/**
 * Recognises a wrist shaken twice, from the gyroscope: four quick turns back and forth, of which three have to be clear.
 * Raising the wrist or turning a page is one turn, and slower.
 */
class Shakes {
    private var x = 0f; private var y = 0f; private var z = 0f
    private val turns = ArrayDeque<Long>()
    private var restUntil = 0L

    /** Ignores everything for a moment: opening Kish with a knock-knock is a wrist movement too. */
    fun rest(now: Long, ms: Long) { restUntil = now + ms; turns.clear() }

    /** Takes one reading, in radians a second. True when this completes a double shake. */
    fun turn(now: Long, x: Float, y: Float, z: Float): Boolean {
        val speed = sqrt(x * x + y * y + z * z)
        if (speed < FAST) return false
        if (now < restUntil) { restUntil = maxOf(restUntil, now + 500); return false } // going on for longer is still the same shake
        val back = turns.isEmpty() || x * this.x + y * this.y + z * this.z < 0
        while (turns.isNotEmpty() && now - turns.first() > WITHIN) turns.removeFirst()
        if (!back && turns.isNotEmpty()) return false // still the same turn
        this.x = x; this.y = y; this.z = z
        turns.addLast(now)
        if (turns.size < 3) return false
        rest(now, 1_500)
        return true
    }

    private companion object { const val FAST = 6f; const val WITHIN = 1_300L }
}

/**
 * Recognises one flick of the wrist: a fast turn and straight back again. Lifting the arm, pointing at a screen or clapping turns the
 * wrist too, but slower or without coming back in time. Only used while the slides are on the watch.
 */
class Flicks {
    private var x = 0f; private var y = 0f; private var z = 0f
    private var began = 0L
    private var restUntil = 0L

    /** Takes one reading, in radians a second. True when this completes a flick. */
    fun turn(now: Long, x: Float, y: Float, z: Float): Boolean {
        val speed = sqrt(x * x + y * y + z * z)
        if (now < restUntil) return false
        if (began != 0L && now - began > WITHIN) began = 0
        if (began == 0L) {
            if (speed >= FAST) { this.x = x; this.y = y; this.z = z; began = now }
            return false
        }
        // The way back has to be the same turn the other way round, not just any movement.
        val first = sqrt(this.x * this.x + this.y * this.y + this.z * this.z)
        if (speed < BACK || (x * this.x + y * this.y + z * this.z) / (speed * first) > -0.7f) return false
        began = 0
        restUntil = now + 900 // one flick is one slide
        return true
    }

    private companion object { const val FAST = 7f; const val BACK = 4f; const val WITHIN = 450L }
}
