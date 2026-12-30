package dev.pdf3rn.inkey.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import dev.pdf3rn.inkey.R
import dev.pdf3rn.inkey.text.KeyGeometry
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ShiftState { OFF, ON, LOCKED }

/**
 * Draws a [Layout] and turns touches into key presses, long-press choices,
 * cursor moves on the space bar, word deletes on the delete key and swipes.
 */
@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, private val listener: Listener) : View(context) {

    interface Listener {
        fun onKeyDown(key: Key)
        fun onKey(key: Key)
        fun onText(text: String)
        fun onDelete()
        fun onDeleteWords(count: Int)
        fun onCursor(steps: Int)
        fun onSwipeStart()
        fun onSwipe(points: List<KeyGeometry.Point>)
        fun onSpaceLongPress()
    }

    private class KeyRect(val key: Key, val rect: RectF, val hit: RectF, val row: Int)

    private enum class Mode { TAP, POPUP, SWIPE, SPACE_SLIDE, DELETE_SLIDE, DONE }

    private inner class Pointer(val id: Int, var key: KeyRect?, val downX: Float, val downY: Float) {
        var mode = Mode.TAP
        var x = downX
        var y = downY
        var anchorX = downX
        var repeats = 0
        val points = ArrayList<KeyGeometry.Point>()
        var popupItems: List<String> = emptyList()
        var popupRect = RectF()
        var popupIndex = 0
        var deleteWords = 0
    }

    var theme: InkeyTheme = InkeyTheme.light
        set(v) { field = v; invalidate() }
    var layout: Layout? = null
        set(v) {
            field = v
            pointers.clear()
            handler.removeCallbacksAndMessages(null)
            computeKeys()
            requestLayout()
            invalidate()
        }
    var shift = ShiftState.OFF
        set(v) { field = v; invalidate() }
    var enterIcon: Drawable? = null
        set(v) { field = v; invalidate() }
    var enterLabel: String? = null
        set(v) { field = v; invalidate() }
    var spaceLabel: String = ""
        set(v) { field = v; invalidate() }
    var swipeEnabled = true
    var previewEnabled = true
    var trailEnabled = true
    /** How far previews may draw above the keys, over the suggestion bar. */
    var overflowTop = 0f
    var rowHeightDp = 55
        set(v) {
            field = v
            computeKeys()
            requestLayout()
        }

    private val density = resources.displayMetrics.density
    private val keys = ArrayList<KeyRect>()
    private val pointers = LinkedHashMap<Int, Pointer>()
    private val handler = Handler(Looper.getMainLooper())
    private var unitPx = 1f
    private var rowPx = 1f
    private var trail: List<KeyGeometry.Point> = emptyList()
    private var trailFadeStart = 0L

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val icShift = context.getDrawable(R.drawable.ic_shift)!!.mutate()
    private val icShiftLocked = context.getDrawable(R.drawable.ic_shift_locked)!!.mutate()
    private val icDelete = context.getDrawable(R.drawable.ic_backspace)!!.mutate()
    private val icEmoji = context.getDrawable(R.drawable.ic_emoji)!!.mutate()
    private val icEnter = context.getDrawable(R.drawable.ic_enter)!!.mutate()

    private val gap = 5 * density
    private val radius = 7 * density
    private val padTop = 4 * density
    private val padBottom = 6 * density
    private val padSide = 3 * density

    init {
        isHapticFeedbackEnabled = false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val rows = layout?.rows?.size ?: 4
        rowPx = rowHeightDp * density
        setMeasuredDimension(w, (rows * rowPx + padTop + padBottom).roundToInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = computeKeys()

    private fun computeKeys() {
        keys.clear()
        val l = layout ?: return
        val usable = width - 2 * padSide
        unitPx = usable / l.unitWidth
        rowPx = rowHeightDp * density
        l.rows.forEachIndexed { r, row ->
            val top = padTop + r * rowPx
            val rowWidth = row.keys.sumOf { it.width.toDouble() }.toFloat() * unitPx
            var x = padSide + (usable - rowWidth) / 2f
            row.keys.forEachIndexed { i, key ->
                val w = key.width * unitPx
                val hitLeft = if (i == 0) 0f else x
                val hitRight = if (i == row.keys.size - 1) width.toFloat() else x + w
                keys.add(
                    KeyRect(
                        key,
                        RectF(x + gap / 2, top + gap / 2, x + w - gap / 2, top + rowPx - gap / 2),
                        RectF(hitLeft, if (r == 0) 0f else top, hitRight, if (r == l.rows.size - 1) height.toFloat() else top + rowPx),
                        r,
                    ),
                )
                x += w
            }
        }
    }

    /** Key centers of the letters, for swipe decoding. */
    fun geometry(): KeyGeometry? {
        if (layout?.isLetters != true || keys.isEmpty()) return null
        val map = HashMap<Char, KeyGeometry.Point>()
        for (k in keys) if (k.key.isLetter) map[k.key.code.toChar()] = KeyGeometry.Point(k.rect.centerX(), k.rect.centerY())
        return KeyGeometry(map, unitPx, rowPx)
    }

    private fun keyAt(x: Float, y: Float): KeyRect? {
        var best: KeyRect? = null
        for (k in keys) if (k.hit.contains(x, y)) return k
        // Below or above every row: take the nearest key in the closest row.
        var bestD = Float.MAX_VALUE
        for (k in keys) {
            val d = hypot(k.rect.centerX() - x, k.rect.centerY() - y)
            if (d < bestD) { bestD = d; best = k }
        }
        return best
    }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        val pressed = pointers.values.filter { it.mode == Mode.TAP || it.mode == Mode.POPUP || it.mode == Mode.DELETE_SLIDE || it.mode == Mode.SPACE_SLIDE }
            .mapNotNull { it.key }.toSet()
        for (k in keys) drawKey(canvas, k, k in pressed)
        drawTrail(canvas)
        for (p in pointers.values) {
            val k = p.key ?: continue
            when {
                p.mode == Mode.POPUP -> drawPopup(canvas, p)
                p.mode == Mode.TAP && previewEnabled && k.key.style == KeyStyle.NORMAL && k.key.label.isNotEmpty() -> drawPreview(canvas, k)
                else -> {}
            }
        }
    }

    private fun drawKey(canvas: Canvas, k: KeyRect, pressed: Boolean) {
        val key = k.key
        val t = theme
        keyPaint.color = when {
            key.style == KeyStyle.ACTION -> t.accent
            pressed -> t.keyPressed
            key.style == KeyStyle.SPECIAL -> t.specialKey
            else -> t.key
        }
        if (key.style == KeyStyle.ACTION && pressed) keyPaint.alpha = 200
        canvas.drawRoundRect(k.rect, radius, radius, keyPaint)
        keyPaint.alpha = 255

        val cx = k.rect.centerX()
        val cy = k.rect.centerY()
        val iconSize = min(k.rect.height(), k.rect.width()) * 0.48f
        when (key.code) {
            Codes.SHIFT -> drawIcon(canvas, if (shift == ShiftState.LOCKED) icShiftLocked else icShift, cx, cy, iconSize,
                if (shift == ShiftState.OFF) t.keyText else t.accent)
            Codes.DELETE -> drawIcon(canvas, icDelete, cx, cy, iconSize, t.keyText)
            Codes.EMOJI -> drawIcon(canvas, icEmoji, cx, cy, iconSize, t.keyText)
            Codes.ENTER -> {
                val label = enterLabel
                if (label != null) {
                    drawLabel(canvas, label, cx, cy, 15f, t.onAccent, bold = true)
                } else {
                    drawIcon(canvas, enterIcon ?: icEnter, cx, cy, iconSize, t.onAccent)
                }
            }
            Codes.SPACE -> drawLabel(canvas, spaceLabel, cx, cy, 13f, t.hintText, bold = false)
            else -> {
                var label = key.label
                if (key.isLetter && shift != ShiftState.OFF) label = label.uppercase()
                val size = when {
                    key.style == KeyStyle.SPECIAL -> 15f
                    label.length > 1 -> 17f
                    else -> 23f
                }
                drawLabel(canvas, label, cx, cy, size, t.keyText, bold = key.style == KeyStyle.SPECIAL)
                if (key.hint.isNotEmpty()) {
                    hintPaint.color = t.hintText
                    hintPaint.textSize = 10.5f * density
                    canvas.drawText(key.hint, k.rect.right - 7 * density, k.rect.top + 13 * density, hintPaint)
                }
            }
        }
    }

    private fun drawLabel(canvas: Canvas, label: String, cx: Float, cy: Float, sp: Float, color: Int, bold: Boolean) {
        textPaint.color = color
        textPaint.textSize = sp * resources.displayMetrics.scaledDensity.coerceAtMost(density * 1.3f)
        textPaint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val fm = textPaint.fontMetrics
        canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2, textPaint)
    }

    private fun drawIcon(canvas: Canvas, d: Drawable, cx: Float, cy: Float, size: Float, color: Int) {
        val half = (size / 2).roundToInt()
        d.setBounds(cx.roundToInt() - half, cy.roundToInt() - half, cx.roundToInt() + half, cy.roundToInt() + half)
        d.setTint(color)
        d.draw(canvas)
    }

    private fun drawPreview(canvas: Canvas, k: KeyRect) {
        val w = k.rect.width() + 12 * density
        val h = rowPx * 1.05f
        val left = (k.rect.centerX() - w / 2).coerceIn(0f, width - w)
        var bottom = k.rect.top - 4 * density
        val top = max(bottom - h, -overflowTop)
        if (bottom - top < MIN_BUBBLE_DP * density) bottom = top + MIN_BUBBLE_DP * density
        val rect = RectF(left, top, left + w, bottom)
        bubble(canvas, rect)
        var label = k.key.label
        if (k.key.isLetter && shift != ShiftState.OFF) label = label.uppercase()
        drawLabel(canvas, label, rect.centerX(), rect.centerY(), 28f, theme.keyText, bold = false)
    }

    private fun bubble(canvas: Canvas, rect: RectF) {
        keyPaint.color = theme.popup
        canvas.drawRoundRect(rect, radius, radius, keyPaint)
        strokePaint.color = theme.divider
        strokePaint.strokeWidth = density
        canvas.drawRoundRect(rect, radius, radius, strokePaint)
    }

    private fun drawPopup(canvas: Canvas, p: Pointer) {
        bubble(canvas, p.popupRect)
        val cell = p.popupRect.width() / p.popupItems.size
        p.popupItems.forEachIndexed { i, item ->
            val cellRect = RectF(p.popupRect.left + i * cell, p.popupRect.top, p.popupRect.left + (i + 1) * cell, p.popupRect.bottom)
            if (i == p.popupIndex) {
                keyPaint.color = theme.popupSelected
                canvas.drawRoundRect(RectF(cellRect.left + 3 * density, cellRect.top + 3 * density, cellRect.right - 3 * density, cellRect.bottom - 3 * density), radius, radius, keyPaint)
            }
            var label = item
            if (shift != ShiftState.OFF && p.key?.key?.isLetter == true) label = label.uppercase()
            drawLabel(canvas, label, cellRect.centerX(), cellRect.centerY(), if (item.length > 2) 16f else 22f,
                if (i == p.popupIndex) theme.onAccent else theme.keyText, bold = false)
        }
    }

    private fun drawTrail(canvas: Canvas) {
        val pts = trail
        if (!trailEnabled || pts.size < 2) return
        val fade = if (trailFadeStart == 0L) 1f else 1f - (SystemClock.uptimeMillis() - trailFadeStart) / 220f
        if (fade <= 0f) { trail = emptyList(); return }
        val n = pts.size
        for (i in 1 until n) {
            val age = (n - i).toFloat() / n
            trailPaint.color = theme.trail
            trailPaint.alpha = ((1f - age * 0.85f) * 200 * fade).roundToInt().coerceIn(0, 255)
            trailPaint.strokeWidth = (2.5f + 4f * (1f - age)) * density
            canvas.drawLine(pts[i - 1].x, pts[i - 1].y, pts[i].x, pts[i].y, trailPaint)
        }
        if (trailFadeStart != 0L) postInvalidateOnAnimation()
    }

    // ---------------------------------------------------------------- touch

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                down(event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val p = pointers[event.getPointerId(i)] ?: continue
                    if (p.mode == Mode.SWIPE) {
                        for (h in 0 until event.historySize) p.points.add(KeyGeometry.Point(event.getHistoricalX(i, h), event.getHistoricalY(i, h)))
                    }
                    move(p, event.getX(i), event.getY(i))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = event.actionIndex
                pointers[event.getPointerId(i)]?.let { up(it, event.getX(i), event.getY(i)) }
            }
            MotionEvent.ACTION_CANCEL -> {
                pointers.clear()
                handler.removeCallbacksAndMessages(null)
                trail = emptyList()
                invalidate()
            }
        }
        return true
    }

    private fun down(id: Int, x: Float, y: Float) {
        // A second finger finishes the first one's tap, so fast two-thumb typing works.
        if (pointers.values.any { it.mode == Mode.SWIPE }) return
        for (other in pointers.values.toList()) {
            if (other.mode == Mode.TAP) {
                other.key?.let { if (!it.key.repeatable) listener.onKey(it.key) }
                pointers.remove(other.id)
            }
        }
        handler.removeCallbacksAndMessages(null)
        val k = keyAt(x, y) ?: return
        val p = Pointer(id, k, x, y)
        pointers[id] = p
        listener.onKeyDown(k.key)
        val key = k.key
        if (key.repeatable) {
            handler.postDelayed({ repeat(p) }, REPEAT_START_MS)
        } else if (key.popupItems.isNotEmpty() || key.code == Codes.SPACE) {
            handler.postDelayed({ longPress(p) }, LONG_PRESS_MS)
        }
        invalidate()
    }

    private fun repeat(p: Pointer) {
        if (pointers[p.id] !== p || p.mode != Mode.TAP) return
        p.repeats++
        listener.onDelete()
        handler.postDelayed({ repeat(p) }, if (p.repeats > 20) REPEAT_FAST_MS else REPEAT_MS)
    }

    private fun longPress(p: Pointer) {
        if (pointers[p.id] !== p || p.mode != Mode.TAP) return
        val k = p.key ?: return
        if (k.key.code == Codes.SPACE) {
            p.mode = Mode.DONE
            listener.onSpaceLongPress()
            invalidate()
            return
        }
        p.mode = Mode.POPUP
        p.popupItems = k.key.popupItems
        val cell = max(k.rect.width(), 36 * density)
        val w = cell * p.popupItems.size
        val h = rowPx * 0.95f
        var left = k.rect.centerX() - cell / 2
        if (left + w > width - padSide) left = width - padSide - w
        if (left < padSide) left = padSide
        var bottom = k.rect.top - 3 * density
        val top = max(bottom - h, -overflowTop)
        if (bottom - top < MIN_BUBBLE_DP * density) bottom = top + MIN_BUBBLE_DP * density
        p.popupRect = RectF(left, top, left + w, bottom)
        p.popupIndex = 0
        updatePopupIndex(p)
        listener.onKeyDown(k.key)
        invalidate()
    }

    private fun updatePopupIndex(p: Pointer) {
        val cell = p.popupRect.width() / p.popupItems.size
        p.popupIndex = ((p.x - p.popupRect.left) / cell).toInt().coerceIn(0, p.popupItems.size - 1)
    }

    private fun move(p: Pointer, x: Float, y: Float) {
        p.x = x
        p.y = y
        val k = p.key
        when (p.mode) {
            Mode.TAP -> {
                if (k == null) return
                val dx = x - p.downX
                val dist = hypot(dx, y - p.downY)
                when {
                    k.key.code == Codes.SPACE && abs(dx) > SLIDE_START * unitPx -> {
                        handler.removeCallbacksAndMessages(null)
                        p.mode = Mode.SPACE_SLIDE
                        p.anchorX = x
                    }
                    k.key.code == Codes.DELETE && dx < -SLIDE_START * unitPx * 1.5f -> {
                        handler.removeCallbacksAndMessages(null)
                        p.mode = Mode.DELETE_SLIDE
                    }
                    swipeEnabled && layout?.isLetters == true && k.key.isLetter && pointers.size == 1 &&
                        dist > SWIPE_START * unitPx -> {
                        handler.removeCallbacksAndMessages(null)
                        p.mode = Mode.SWIPE
                        p.points.add(KeyGeometry.Point(p.downX, p.downY))
                        p.points.add(KeyGeometry.Point(x, y))
                        trailFadeStart = 0L
                        listener.onSwipeStart()
                    }
                    else -> {
                        val now = keyAt(x, y)
                        if (now != null && now !== k && !k.key.repeatable && k.key.code != Codes.SPACE) {
                            handler.removeCallbacksAndMessages(null)
                            p.key = now
                            if (now.key.popupItems.isNotEmpty()) handler.postDelayed({ longPress(p) }, LONG_PRESS_MS)
                        }
                    }
                }
            }
            Mode.SWIPE -> {
                p.points.add(KeyGeometry.Point(x, y))
                trail = p.points.takeLast(TRAIL_POINTS)
            }
            Mode.POPUP -> updatePopupIndex(p)
            Mode.SPACE_SLIDE -> {
                val step = unitPx * 0.45f
                val steps = ((x - p.anchorX) / step).toInt()
                if (steps != 0) {
                    listener.onCursor(steps)
                    p.anchorX += steps * step
                }
            }
            Mode.DELETE_SLIDE -> {
                p.deleteWords = 1 + ((p.downX - x - SLIDE_START * unitPx * 1.5f) / unitPx).toInt().coerceAtLeast(0)
            }
            Mode.DONE -> {}
        }
        invalidate()
    }

    private fun up(p: Pointer, x: Float, y: Float) {
        handler.removeCallbacksAndMessages(null)
        pointers.remove(p.id)
        val k = p.key
        when (p.mode) {
            Mode.TAP -> if (k != null) {
                if (k.key.repeatable) {
                    if (p.repeats == 0) listener.onDelete()
                } else {
                    listener.onKey(k.key)
                }
            }
            Mode.POPUP -> p.popupItems.getOrNull(p.popupIndex)?.let { listener.onText(it) }
            Mode.SWIPE -> {
                p.points.add(KeyGeometry.Point(x, y))
                trail = p.points.takeLast(TRAIL_POINTS)
                trailFadeStart = SystemClock.uptimeMillis()
                listener.onSwipe(p.points.toList())
            }
            Mode.DELETE_SLIDE -> listener.onDeleteWords(max(1, p.deleteWords))
            Mode.SPACE_SLIDE, Mode.DONE -> {}
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacksAndMessages(null)
        pointers.clear()
    }

    companion object {
        private const val LONG_PRESS_MS = 330L
        private const val REPEAT_START_MS = 400L
        private const val REPEAT_MS = 60L
        private const val REPEAT_FAST_MS = 30L
        private const val SLIDE_START = 0.6f
        private const val SWIPE_START = 0.55f
        private const val TRAIL_POINTS = 80
        private const val MIN_BUBBLE_DP = 42
    }
}
