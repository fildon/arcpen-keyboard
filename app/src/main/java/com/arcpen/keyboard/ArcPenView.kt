package com.arcpen.keyboard

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.*

enum class ShiftState { OFF, ONCE, LOCKED }
enum class KeyboardMode { ALPHA, NUMERIC, SYMBOLS }

/**
 * The ArcPen keyboard surface.
 *
 * ALPHA mode: circular gesture area fills the view. Corner buttons live in the
 * four dead-zones outside the circle.
 *
 *   SHF ─────────────────────── DEL
 *   │                             │
 *   │        circular area        │
 *   │                             │
 *   123 ───────────────────────  ENT
 *
 * NUMERIC mode: a standard dial-pad replaces the circle. Corner buttons remain.
 *
 *   SHF (inactive) ──────────── DEL
 *   │  [ 1 ][ 2 ][ 3 ]           │
 *   │  [ 4 ][ 5 ][ 6 ]           │
 *   │  [ 7 ][ 8 ][ 9 ]           │
 *   │     [ . ][ 0 ]              │
 *   ABC ───────────────────────  ENT
 *
 * SYMBOLS mode: same circular gesture area as ALPHA, resolved against SymbolLayout
 * instead of CharacterLayout. Corner buttons remain; SHF is inactive as in NUMERIC.
 *
 *   SHF (inactive) ──────────── DEL
 *   │                             │
 *   │        circular area        │
 *   │                             │
 *   ABC ───────────────────────  ENT
 *
 * Bottom-left corner cycles ALPHA → NUMERIC → SYMBOLS → ALPHA, labelled with the
 * mode a tap switches *to* (123 / #+= / ABC).
 *
 * Wide, short screens (landscape, unfolded foldables): the height is capped so the app
 * stays visible, and the circle or dial-pad docks to the right for the right thumb. The
 * corner buttons stay in the corners of the view, leaving SHF / 123 to the left thumb.
 *
 *   SHF ──────────────────────────────── DEL
 *   │                    │                 │
 *   │      (empty)       │  circular area  │
 *   │                    │                 │
 *   123 ────────────────────────────────  ENT
 */
class ArcPenView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    // ── Callback ──────────────────────────────────────────────────────────────
    interface KeyListener {
        fun onCharacter(ch: Char)
        fun onBackspace()
        fun onSpace()
        fun onEnter()
    }

    var keyListener: KeyListener? = null
    var shiftState = ShiftState.OFF
    var mode = KeyboardMode.ALPHA
        set(value) {
            if (field == value) return
            field = value
            tracker.layout = if (value == KeyboardMode.SYMBOLS) SymbolLayout else CharacterLayout
            tracker.reset()
            pressedDial = -1
            invalidate()
        }

    // ── Geometry ──────────────────────────────────────────────────────────────
    private var cx = 0f
    private var cy = 0f
    private var outerR = 0f
    private var centerR = 0f
    private var cornerW = 0f
    private var cornerH = 0f

    // Dial-pad button layout (computed in onSizeChanged)
    private val dialRects  = mutableListOf<RectF>()
    private val dialChars  = charArrayOf('1','2','3','4','5','6','7','8','9','0','.')
    private var pressedDial = -1   // index into dialChars, or -1

    // ── Gesture state ─────────────────────────────────────────────────────────
    private val tracker = GestureTracker()

    private var touchDownX = 0f
    private var touchDownY = 0f
    private var longPressFired = false
    private var touchedCorner = -1

    private val TAP_MAX_DIST = 30f
    private val LONG_PRESS_MS = 500L

    // Hold-for-accents: the timer restarts whenever the finger drifts from this point
    // or selects a different character.
    private val ACCENT_HOLD_MS = 500L
    private val holdSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var holdX = 0f
    private var holdY = 0f
    private var holdChar: Char? = null

    private companion object {
        // Where characters are drawn: sector centre angle ± arm offset, at the depth's ring.
        val SECTOR_ANGLES = doubleArrayOf(270.0, 0.0, 90.0, 180.0)
        const val ARM_OFFSET = 20.0
        val DEPTH_RADII = floatArrayOf(0.44f, 0.60f, 0.75f, 0.89f)
        // The same span divided five ways, for letters with more than four accents per arm.
        val DEPTH_RADII_COMPRESSED = floatArrayOf(0.44f, 0.5525f, 0.665f, 0.7775f, 0.89f)
        // Text shrinks slightly to match, so that accented capitals don't touch.
        const val COMPRESSED_TEXT_SCALE = 0.9f

        const val CORNER_TL = 0  // SHF  shift
        const val CORNER_TR = 1  // DEL  backspace
        const val CORNER_BL = 2  // 123 / ABC toggle
        const val CORNER_BR = 3  // ENT  enter

        // Height of the gesture pad relative to its width.
        const val PAD_ASPECT = 0.85f
        // Never cover more than this share of the screen height.
        const val MAX_SCREEN_FRACTION = 0.6f
    }

    // ── Paints ────────────────────────────────────────────────────────────────
    private val paintBg = Paint().apply {
        color = Color.parseColor("#1A1A2E"); style = Paint.Style.FILL
    }
    private val paintCircle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#16213E"); style = Paint.Style.FILL
    }
    private val paintSectorLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0F3460"); style = Paint.Style.STROKE; strokeWidth = 2f
    }
    private val paintSectorHighlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1C1C44"); style = Paint.Style.FILL
    }
    private val paintCenter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E94560"); style = Paint.Style.FILL
    }
    private val paintCenterActive = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF6B8A"); style = Paint.Style.FILL
    }
    private val paintCenterRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E94560"); style = Paint.Style.STROKE; strokeWidth = 2f
    }
    private val paintCharNormal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CCCCCC"); style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
    }
    private val paintCharTarget = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E94560"); style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
    }
    private val paintTrail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E94560"); style = Paint.Style.STROKE
        strokeWidth = 5f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; alpha = 180
    }
    private val paintPreview = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E94560"); style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    // Corner labels — all bold so they share the same visual weight
    private val paintCornerL = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#888888"); style = Paint.Style.FILL
        textAlign = Paint.Align.LEFT; isFakeBoldText = true
    }
    private val paintCornerR = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#888888"); style = Paint.Style.FILL
        textAlign = Paint.Align.RIGHT; isFakeBoldText = true
    }
    private val paintShiftOnceL = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.FILL
        textAlign = Paint.Align.LEFT; isFakeBoldText = true
    }
    private val paintShiftLockedL = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E94560"); style = Paint.Style.FILL
        textAlign = Paint.Align.LEFT; isFakeBoldText = true
    }
    // Dial-pad
    private val paintDialBtn = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#16213E"); style = Paint.Style.FILL
    }
    private val paintDialBtnPressed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2A2A5E"); style = Paint.Style.FILL
    }
    private val paintDialBtnStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0F3460"); style = Paint.Style.STROKE; strokeWidth = 1.5f
    }
    private val paintDialDigit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.FILL; textAlign = Paint.Align.CENTER
    }

    // ── Reusable draw objects ─────────────────────────────────────────────────
    private val trailPath = Path()
    private val sectorPath = Path()
    private val oval = RectF()

    // ── Long-press runnable ───────────────────────────────────────────────────
    private val longPressRunnable = Runnable {
        if (!longPressFired) {
            longPressFired = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            keyListener?.onBackspace()
            tracker.reset()
            invalidate()
        }
    }

    private val accentRunnable = Runnable {
        if (tracker.enterAccents()) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            invalidate()
        }
    }

    // ─────────────────────────────────────────────────────────────────────────

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val maxHeight = resources.displayMetrics.heightPixels * MAX_SCREEN_FRACTION
        setMeasuredDimension(w, minOf(w * PAD_ASPECT, maxHeight).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Normally the pad fills the view. If the height was capped, keep the pad's usual
        // proportions and dock it to the right edge.
        val heightCapped = h < (w * PAD_ASPECT).toInt()
        val padW = if (heightCapped) h / PAD_ASPECT else w.toFloat()
        cx = w - padW / 2f
        cy = h / 2f
        outerR = minOf(padW, h.toFloat()) / 2f * 0.88f
        centerR = outerR * 0.26f

        cornerW = padW * 0.22f
        cornerH = h * 0.22f

        val cornerTextSize = minOf(cornerW, cornerH) * 0.38f
        paintCornerL.textSize     = cornerTextSize
        paintCornerR.textSize     = cornerTextSize
        paintShiftOnceL.textSize  = cornerTextSize
        paintShiftLockedL.textSize = cornerTextSize

        paintCharNormal.textSize = outerR * 0.11f
        paintCharTarget.textSize = outerR * 0.13f
        paintPreview.textSize    = outerR * 0.22f

        tracker.initialize(cx, cy, centerR, outerR)
        computeDialPadLayout(w.toFloat(), h.toFloat())
    }

    private fun computeDialPadLayout(w: Float, h: Float) {
        dialRects.clear()
        val btnW   = outerR * 0.52f
        val btnH   = btnW * 0.72f
        val gap    = btnW * 0.16f
        val gridW  = 3 * btnW + 2 * gap
        val gridH  = 4 * btnH + 3 * gap
        val left   = cx - gridW / 2f
        val top    = cy - gridH / 2f

        // Rows 1–3: three buttons each (digits 1–9)
        for (row in 0..2) {
            val y = top + row * (btnH + gap)
            for (col in 0..2) {
                val x = left + col * (btnW + gap)
                dialRects.add(RectF(x, y, x + btnW, y + btnH))
            }
        }
        // Row 4: "0" double-wide (cols 0–1) + "." single-wide (col 2), flush with grid
        val y4 = top + 3 * (btnH + gap)
        dialRects.add(RectF(left,                    y4, left + 2*btnW + gap, y4 + btnH))  // '0'
        dialRects.add(RectF(left + 2*(btnW + gap),   y4, left + gridW,        y4 + btnH))  // '.'

        paintDialDigit.textSize = btnH * 0.52f
    }

    // ── Draw ──────────────────────────────────────────────────────────────────

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paintBg)
        if (mode == KeyboardMode.NUMERIC) drawNumericMode(canvas) else drawRadialMode(canvas)
        drawCornerButtons(canvas)
    }

    private fun drawRadialMode(canvas: Canvas) {
        if (tracker.isActive && tracker.currentSector >= 0) {
            drawSectorHighlight(canvas, tracker.currentSector)
        }
        canvas.drawCircle(cx, cy, outerR, paintCircle)
        drawSectorLines(canvas)

        for (fraction in depthRadii(tracker.activeLayout)) {
            paintSectorLine.alpha = 60
            canvas.drawCircle(cx, cy, outerR * fraction, paintSectorLine)
        }
        paintSectorLine.alpha = 255

        drawCharacters(canvas)
        drawHeldLetter(canvas)
        drawTrail(canvas)

        val centPaint = if (tracker.isActive && tracker.inCenter) paintCenterActive else paintCenter
        canvas.drawCircle(cx, cy, centerR, centPaint)
        canvas.drawCircle(cx, cy, centerR, paintCenterRing)

        tracker.preview?.let { ch ->
            val display = if (shiftState != ShiftState.OFF) ch.uppercaseChar() else ch
            canvas.drawText(display.toString(), cx, cy + paintPreview.textSize * 0.35f, paintPreview)
        }
    }

    private fun drawNumericMode(canvas: Canvas) {
        val radius = minOf(cornerW, cornerH) * 0.22f
        dialRects.forEachIndexed { i, rect ->
            val fill = if (i == pressedDial) paintDialBtnPressed else paintDialBtn
            canvas.drawRoundRect(rect, radius, radius, fill)
            canvas.drawRoundRect(rect, radius, radius, paintDialBtnStroke)
            val textY = rect.centerY() + paintDialDigit.textSize * 0.35f
            canvas.drawText(dialChars[i].toString(), rect.centerX(), textY, paintDialDigit)
        }
    }

    // ── Alpha drawing helpers ─────────────────────────────────────────────────

    private fun drawSectorLines(canvas: Canvas) {
        for (angleDeg in floatArrayOf(45f, 135f, 225f, 315f)) {
            val rad = Math.toRadians(angleDeg.toDouble())
            canvas.drawLine(cx, cy,
                cx + outerR * cos(rad).toFloat(),
                cy + outerR * sin(rad).toFloat(),
                paintSectorLine)
        }
    }

    private fun drawSectorHighlight(canvas: Canvas, sector: Int) {
        val startAngles = floatArrayOf(225f, 315f, 45f, 135f)
        sectorPath.reset()
        sectorPath.moveTo(cx, cy)
        oval.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
        sectorPath.arcTo(oval, startAngles[sector], 90f, false)
        sectorPath.close()
        canvas.drawPath(sectorPath, paintSectorHighlight)
    }

    private fun isCompressed(layout: Layout) = layout.maxDepth > DEPTH_RADII.size

    private fun depthRadii(layout: Layout) =
        if (isCompressed(layout)) DEPTH_RADII_COMPRESSED else DEPTH_RADII

    private fun drawCharacters(canvas: Canvas) {
        val radii = depthRadii(tracker.activeLayout)
        val scale = if (isCompressed(tracker.activeLayout)) COMPRESSED_TEXT_SCALE else 1f
        for (sector in 0..3) {
            val pairs = tracker.activeLayout.sectorPairs(sector)
            for ((depthIdx, pair) in pairs.withIndex()) {
                val (ccwChar, cwChar) = pair
                val depth = depthIdx + 1
                cwChar?.let {
                    drawCharacter(canvas, it, sector, true, radii[depthIdx],
                        charPaintFor(sector, true, depth), scale)
                }
                ccwChar?.let {
                    drawCharacter(canvas, it, sector, false, radii[depthIdx],
                        charPaintFor(sector, false, depth), scale)
                }
            }
        }
    }

    private fun drawCharacter(
        canvas: Canvas, ch: Char, sector: Int, clockwise: Boolean, radius: Float,
        paint: Paint, textScale: Float = 1f
    ) {
        val display = if (shiftState != ShiftState.OFF) ch.uppercaseChar() else ch
        val angle = SECTOR_ANGLES[sector] + if (clockwise) ARM_OFFSET else -ARM_OFFSET
        val r = outerR * radius
        val fullSize = paint.textSize
        paint.textSize = fullSize * textScale
        canvas.drawText(display.toString(), charX(angle, r), charY(angle, r, paint), paint)
        paint.textSize = fullSize
    }

    /** While picking an accent, the held letter stays put: red until an accent is chosen. */
    private fun drawHeldLetter(canvas: Canvas) {
        val accents = tracker.accents ?: return
        val (sector, clockwise, depth) = accents.home
        val p = if (tracker.depth == 0) paintCharTarget else paintCharNormal
        drawCharacter(canvas, accents.base, sector, clockwise, DEPTH_RADII[depth - 1], p)
    }

    private fun charPaintFor(sector: Int, cw: Boolean, depth: Int): Paint {
        if (!tracker.isActive || tracker.startSector != sector) return paintCharNormal
        if (tracker.depth != depth || depth == 0) return paintCharNormal
        val dir = tracker.clockwise ?: return paintCharNormal
        return if (dir == cw) paintCharTarget else paintCharNormal
    }

    private fun charX(angleDeg: Double, r: Float) =
        (cx + r * cos(Math.toRadians(angleDeg))).toFloat()

    private fun charY(angleDeg: Double, r: Float, paint: Paint) =
        (cy + r * sin(Math.toRadians(angleDeg))).toFloat() + paint.textSize * 0.35f

    private fun drawTrail(canvas: Canvas) {
        val pts = tracker.trail
        if (pts.size < 2) return
        trailPath.reset()
        trailPath.moveTo(pts[0].first, pts[0].second)
        for (i in 1 until pts.size) trailPath.lineTo(pts[i].first, pts[i].second)
        canvas.drawPath(trailPath, paintTrail)
    }

    private fun drawCornerButtons(canvas: Canvas) {
        val pad = minOf(cornerW, cornerH) * 0.18f
        val ts  = paintCornerL.textSize
        val h   = height.toFloat()
        val w   = width.toFloat()

        // Top-left: SHF / CAP (dimmed outside alpha mode — numeric and symbols have no case)
        val shiftPaint = when {
            mode != KeyboardMode.ALPHA      -> paintCornerL
            shiftState == ShiftState.ONCE   -> paintShiftOnceL
            shiftState == ShiftState.LOCKED -> paintShiftLockedL
            else                            -> paintCornerL
        }
        val shiftLabel = if (shiftState == ShiftState.LOCKED) "CAP" else "SHF"
        canvas.drawText(shiftLabel, pad, pad + ts, shiftPaint)

        // Top-right: DEL
        canvas.drawText("DEL", w - pad, pad + ts, paintCornerR)

        // Bottom-left: mode toggle, labelled with the mode a tap switches to
        val modeLabel = when (mode) {
            KeyboardMode.ALPHA   -> "123"
            KeyboardMode.NUMERIC -> "#+="
            KeyboardMode.SYMBOLS -> "ABC"
        }
        canvas.drawText(modeLabel, pad, h - pad, paintCornerL)

        // Bottom-right: ENT
        canvas.drawText("ENT", w - pad, h - pad, paintCornerR)
    }

    // ── Touch handling ────────────────────────────────────────────────────────

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        // Corners are always checked first, in both modes.
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchedCorner = cornerFor(x, y)
                if (touchedCorner >= 0) return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (touchedCorner >= 0) {
                    if (event.actionMasked == MotionEvent.ACTION_UP && cornerFor(x, y) == touchedCorner) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        handleCorner(touchedCorner)
                    }
                    touchedCorner = -1
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (touchedCorner >= 0) return true
            }
        }

        return if (mode == KeyboardMode.NUMERIC) {
            handleDialPadTouch(event, x, y)
        } else {
            handleRadialTouch(event, x, y)
        }
    }

    private fun handleRadialTouch(event: MotionEvent, x: Float, y: Float): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = x
                touchDownY = y
                longPressFired = false
                tracker.onDown(x, y)
                if (tracker.isActive) postDelayed(longPressRunnable, LONG_PRESS_MS)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracker.isActive) return true
                val hadAccents = tracker.accents != null
                val committed = tracker.onMove(x, y)
                if (committed != null) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    keyListener?.onCharacter(applyShift(committed))
                } else if (hadAccents && tracker.accents == null) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)   // dismissed
                }
                if (tracker.startSector != -1) removeCallbacks(longPressRunnable)
                updateAccentHold(x, y)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                cancelAccentHold()
                if (longPressFired) { tracker.reset(); invalidate(); return true }

                val dist = sqrt((x - touchDownX).pow(2) + (y - touchDownY).pow(2))
                if (dist < TAP_MAX_DIST && tracker.startSector == -1 && !tracker.hasCommittedThisTouch) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    keyListener?.onSpace()
                    tracker.reset()
                } else {
                    val ch = tracker.onUp(x, y)
                    if (ch != null) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        keyListener?.onCharacter(applyShift(ch))
                    }
                }
                invalidate()
            }
        }
        return true
    }

    private fun updateAccentHold(x: Float, y: Float) {
        val ch = tracker.preview
        if (ch == null || tracker.accents != null) { cancelAccentHold(); return }
        val drifted = hypot(x - holdX, y - holdY) > holdSlop
        if (ch == holdChar && !drifted) return
        holdX = x
        holdY = y
        holdChar = ch
        removeCallbacks(accentRunnable)
        postDelayed(accentRunnable, ACCENT_HOLD_MS)
    }

    private fun cancelAccentHold() {
        holdChar = null
        removeCallbacks(accentRunnable)
    }

    private fun handleDialPadTouch(event: MotionEvent, x: Float, y: Float): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedDial = dialIndexAt(x, y)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val idx = dialIndexAt(x, y)
                if (idx != pressedDial) { pressedDial = idx; invalidate() }
            }
            MotionEvent.ACTION_UP -> {
                val idx = dialIndexAt(x, y)
                if (idx >= 0 && idx == pressedDial) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    keyListener?.onCharacter(dialChars[idx])
                }
                pressedDial = -1
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { pressedDial = -1; invalidate() }
        }
        return true
    }

    private fun dialIndexAt(x: Float, y: Float): Int =
        dialRects.indexOfFirst { it.contains(x, y) }

    // ── Corner / shift helpers ────────────────────────────────────────────────

    private fun cornerFor(x: Float, y: Float): Int = when {
        // The dial-pad grid reaches into the corner hitboxes; keys take priority.
        mode == KeyboardMode.NUMERIC && dialIndexAt(x, y) >= 0 -> -1
        x < cornerW && y < cornerH                   -> CORNER_TL
        x > width - cornerW && y < cornerH           -> CORNER_TR
        x < cornerW && y > height - cornerH          -> CORNER_BL
        x > width - cornerW && y > height - cornerH  -> CORNER_BR
        else                                         -> -1
    }

    private fun handleCorner(corner: Int) {
        when (corner) {
            CORNER_TL -> if (mode == KeyboardMode.ALPHA) cycleShift()
            CORNER_TR -> keyListener?.onBackspace()
            CORNER_BL -> mode = when (mode) {
                KeyboardMode.ALPHA   -> KeyboardMode.NUMERIC
                KeyboardMode.NUMERIC -> KeyboardMode.SYMBOLS
                KeyboardMode.SYMBOLS -> KeyboardMode.ALPHA
            }
            CORNER_BR -> keyListener?.onEnter()
        }
    }

    private fun cycleShift() {
        shiftState = when (shiftState) {
            ShiftState.OFF    -> ShiftState.ONCE
            ShiftState.ONCE   -> ShiftState.LOCKED
            ShiftState.LOCKED -> ShiftState.OFF
        }
        invalidate()
    }

    private fun applyShift(ch: Char): Char = when (shiftState) {
        ShiftState.OFF    -> ch
        ShiftState.ONCE   -> ch.uppercaseChar().also { shiftState = ShiftState.OFF; invalidate() }
        ShiftState.LOCKED -> ch.uppercaseChar()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPressRunnable)
        cancelAccentHold()
        super.onDetachedFromWindow()
    }
}
