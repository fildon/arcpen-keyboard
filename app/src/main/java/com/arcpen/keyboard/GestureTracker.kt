package com.arcpen.keyboard

import kotlin.math.*

/**
 * Tracks a single ArcPen gesture.
 *
 * Gesture model:
 *   1. Touch centre → isActive
 *   2. Sweep into a sector → startSector set, depth = 0, nothing targeted yet
 *   3. Cross first sector boundary → clockwise locked, depth = 1, character selected
 *   4. Each further same-direction crossing → depth++  (max 4)
 *   5. Return to centre → mid-drag commit (returned from onMove)
 *   6. Lift finger while inside the centre → final commit (returned from onUp).
 *      Lifting while still out in a sector abandons the gesture, committing nothing.
 *
 * Accents: once a letter is selected, the caller may call [enterAccents] (on a hold). That
 * starts the gesture over from the sector the finger is in, resolved against the letter's
 * accents. Returning to centre at depth 0 then commits the plain letter. Sliding out past
 * the rim of the circle dismisses the accents: the original sweep has been counting all
 * along, so it carries on as if the hold never happened.
 *
 * A depth-0 lift or tap (no crossing ever made) returns null → caller treats as space/tap.
 */
class GestureTracker {

    // Which (sector, clockwise, depth) → Char mapping to resolve gestures against.
    // Swapped by the caller when the keyboard mode changes (e.g. ALPHA vs SYMBOLS).
    var layout: Layout = CharacterLayout

    // The held letter's accents while picking one, null otherwise.
    var accents: AccentLayout? = null
        private set

    /** What gestures currently resolve to: the held letter's accents, or [layout]. */
    val activeLayout: Layout get() = accents ?: layout

    private var cx = 0f
    private var cy = 0f
    private var centerRadius = 0f

    private var outerRadius = 0f

    /** Progress of one arc: where it started, which way it is going and how far. */
    private class Sweep(val startSector: Int, private val maxDepth: Int) {
        var clockwise: Boolean? = null   // null until first sector crossing
            private set
        var depth = 0                    // 0 = in start sector, no crossing yet
            private set

        fun cross(cw: Boolean) {
            when {
                clockwise == null -> {
                    // First boundary crossed: lock direction and move to depth 1.
                    clockwise = cw
                    depth = 1
                }
                clockwise == cw -> {
                    // Continuing in the same direction.
                    depth = (depth + 1).coerceAtMost(maxDepth)
                }
                else -> {
                    // Reversal: backtrack one step. If we unwind all the way to the
                    // starting sector (depth 0) also unlock the direction so the user
                    // can freely choose CW or CCW again from there.
                    depth--
                    if (depth == 0) clockwise = null
                }
            }
        }
    }

    private var letterSweep: Sweep? = null
    private var accentSweep: Sweep? = null   // non-null exactly when accents is
    private val sweep get() = accentSweep ?: letterSweep

    var isActive = false
        private set
    val startSector get() = sweep?.startSector ?: -1
    val clockwise get() = sweep?.clockwise
    val depth get() = sweep?.depth ?: 0
    var currentSector = -1
        private set
    var inCenter = false
        private set

    // True once any gesture has been completed by returning to centre during the current
    // touch-down session (mid-drag commits). Lets the caller tell a real tap-to-space
    // apart from the resting point at the end of a multi-character gesture, which
    // also ends back at the centre with startSector == -1.
    var hasCommittedThisTouch = false
        private set

    val trail = mutableListOf<Pair<Float, Float>>()

    var preview: Char? = null
        private set

    fun initialize(cx: Float, cy: Float, centerRadius: Float, outerRadius: Float) {
        this.cx = cx
        this.cy = cy
        this.centerRadius = centerRadius
        this.outerRadius = outerRadius
    }

    fun reset() {
        isActive = false
        inCenter = false
        hasCommittedThisTouch = false
        softReset()
    }

    // Keeps isActive/inCenter; clears gesture so next outward sweep starts fresh.
    private fun softReset() {
        letterSweep = null
        currentSector = -1
        trail.clear()
        preview = null
        dismissAccents()
    }

    private fun dismissAccents() {
        accents = null
        accentSweep = null
    }

    /**
     * Start picking an accent for the currently selected letter. Returns false if nothing
     * is selected or the letter has no accents.
     */
    fun enterAccents(): Boolean {
        val dir = clockwise
        val base = preview
        if (accents != null || dir == null || base == null) return false
        val found = AccentLayout.forLetter(base, GestureKey(startSector, dir, depth), currentSector)
            ?: return false
        accents = found
        accentSweep = Sweep(currentSector, found.maxDepth)
        return true
    }

    private fun selectedCharacter(): Char? {
        val dir = clockwise ?: return accents?.base
        return activeLayout.getCharacter(startSector, dir, depth)
    }

    fun onDown(x: Float, y: Float) {
        if (inCenterZone(x, y)) {
            reset()
            isActive = true
            inCenter = true
            trail.add(x to y)
        }
    }

    /**
     * Returns a committed [Char] when the finger returns to centre mid-drag, null otherwise.
     */
    fun onMove(x: Float, y: Float): Char? {
        if (!isActive) return null
        val wasInsideRim = trail.lastOrNull()?.let { (px, py) -> isInsideRim(px, py) } ?: true
        trail.add(x to y)

        if (inCenterZone(x, y)) {
            if (!inCenter && (depth > 0 || accents != null)) {
                // Crossing back into centre with a live gesture → commit it.
                val committed = selectedCharacter()
                softReset()
                inCenter = true
                hasCommittedThisTouch = true
                return committed
            }
            inCenter = true
            preview = null
            return null
        }

        val sector = sectorOfAngle(angleOf(x, y))

        if (inCenter) {
            // Centre → first sector entry: record where we started, but depth stays 0.
            inCenter = false
            letterSweep = Sweep(sector, layout.maxDepth)
            currentSector = sector
        } else if (sector != currentSector) {
            val cw = isClockwiseTransition(currentSector, sector)
            letterSweep?.cross(cw)
            accentSweep?.cross(cw)
            currentSector = sector
        }

        // Only crossing the rim outwards dismisses, so accents also work for a finger that
        // was already outside the circle when it was held.
        if (accents != null && wasInsideRim && !isInsideRim(x, y)) dismissAccents()

        preview = selectedCharacter()
        return null
    }

    /**
     * Final commit on lift. A character is only submitted if the finger is back
     * inside the centre zone at lift time — lifting out in a sector abandons the
     * in-progress gesture without committing anything.
     */
    fun onUp(x: Float, y: Float): Char? {
        if (!isActive) return null
        val result = if (inCenterZone(x, y)) selectedCharacter() else null
        reset()
        return result
    }

    // ── Geometry ──────────────────────────────────────────────────────────────

    private fun inCenterZone(x: Float, y: Float) = distanceFromCenter(x, y) < centerRadius

    private fun isInsideRim(x: Float, y: Float) = distanceFromCenter(x, y) < outerRadius

    private fun distanceFromCenter(x: Float, y: Float): Float {
        val dx = x - cx; val dy = y - cy
        return sqrt(dx * dx + dy * dy)
    }

    fun angleOf(x: Float, y: Float): Double {
        val dx = (x - cx).toDouble()
        val dy = (y - cy).toDouble()
        return (Math.toDegrees(atan2(dy, dx)) + 360) % 360
    }

    fun sectorOf(x: Float, y: Float) = sectorOfAngle(angleOf(x, y))

    private fun sectorOfAngle(a: Double) = when {
        a >= 225 && a < 315 -> 0   // North
        a >= 315 || a < 45  -> 1   // East
        a >= 45  && a < 135 -> 2   // South
        else                -> 3   // West
    }

    // CW on screen: North(0) → East(1) → South(2) → West(3) → North(0)
    private fun isClockwiseTransition(from: Int, to: Int) = (to - from + 4) % 4 == 1
}
