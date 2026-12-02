package com.mrcslabs.kirikana

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

enum class Shift { OFF, ONCE, LOCK }

@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, private val listener: Listener) : View(context) {

    interface Listener {
        fun onKey(key: Key, dir: Dir)
        fun onBackspace(wholeWord: Boolean)
        fun onRestore()
        fun onCursorMove(steps: Int)
        fun displayCase(s: String): String
    }

    var keys: List<Key> = Layouts.letters.getValue(Layouts.RU)
        set(v) { field = v; invalidate() }
    var shift = Shift.OFF
        set(v) { field = v; invalidate() }
    var spaceLabel = ""
        set(v) { field = v; invalidate() }
    var layerLabel = "123"
        set(v) { field = v; invalidate() }
    var enterLabel = "⏎"
        set(v) { field = v; invalidate() }
    var enterAction = false
        set(v) { field = v; invalidate() }

    private val dp = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    private val bg = 0xFF1B1B1D.toInt()
    private val keyFill = 0xFF3B3B3F.toInt()
    private val fnFill = 0xFF2A2A2D.toInt()
    private val pressedFill = 0xFF56565C.toInt()
    private val activeFill = 0xFFDADADF.toInt()
    private val enterFill = 0xFF3D6FD8.toInt()

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mainText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER; textSize = 25 * sp
    }
    private val fnText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE6E6EA.toInt(); textAlign = Paint.Align.CENTER; textSize = 18 * sp
    }
    private val smallFnText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB4B4BA.toInt(); textAlign = Paint.Align.CENTER; textSize = 12 * sp
    }
    private val hintText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9C9CA3.toInt(); textAlign = Paint.Align.CENTER; textSize = 13 * sp
    }
    private val hintActive = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER; textSize = 22 * sp
        typeface = Typeface.DEFAULT_BOLD
    }

    private val rect = RectF()
    private val handler = Handler(Looper.getMainLooper())

    private class Touch(val index: Int, val x: Float, val y: Float) {
        var dir = Dir.NONE
        var spaceSteps = 0
        var repeated = false
        var cancelled = false
    }

    private val touches = HashMap<Int, Touch>()
    private var backRepeat: Runnable? = null

    private val cellW get() = width / Layouts.COLS.toFloat()
    private val cellH get() = height / Layouts.ROWS.toFloat()
    private val threshold get() = minOf(cellW, cellH) * 0.28f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (Layouts.ROWS * 58 * dp).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(bg)
        val gap = 3 * dp
        for ((i, key) in keys.withIndex()) {
            val col = i % Layouts.COLS
            val row = i / Layouts.COLS
            rect.set(col * cellW + gap, row * cellH + gap, (col + 1) * cellW - gap, (row + 1) * cellH - gap)
            val touch = touches.values.firstOrNull { it.index == i && !it.cancelled }
            keyPaint.color = when {
                key.fn == Fn.SHIFT && shift != Shift.OFF && keys !== Layouts.symbols -> activeFill
                key.fn == Fn.ENTER && enterAction -> enterFill
                touch != null -> pressedFill
                key.fn != null -> fnFill
                else -> keyFill
            }
            canvas.drawRoundRect(rect, 7 * dp, 7 * dp, keyPaint)
            if (key.fn != null) drawFn(canvas, key.fn) else drawLetter(canvas, key, touch?.dir ?: Dir.NONE, touch != null)
        }
    }

    private fun drawFn(canvas: Canvas, fn: Fn) {
        val cx = rect.centerX()
        val label = when (fn) {
            Fn.SHIFT -> if (keys === Layouts.symbols) "" else if (shift == Shift.LOCK) "⇪" else "⇧"
            Fn.BACK -> "⌫"
            Fn.LAYER -> layerLabel
            Fn.SPACE -> spaceLabel
            Fn.GLOBE -> "🌐"
            Fn.ENTER -> enterLabel
        }
        val paint = when (fn) {
            Fn.SPACE, Fn.LAYER -> smallFnText
            else -> fnText
        }
        val saved = paint.color
        if (fn == Fn.SHIFT && shift != Shift.OFF) paint.color = 0xFF1B1B1D.toInt()
        canvas.drawText(label, cx, baseline(rect.centerY(), paint), paint)
        paint.color = saved
    }

    private fun drawLetter(canvas: Canvas, key: Key, dir: Dir, pressed: Boolean) {
        val cx = rect.centerX()
        val cy = rect.centerY()
        val pad = 11 * dp
        val chosen = if (pressed && dir != Dir.NONE && key.output(dir) != null) dir else Dir.NONE

        val main = Paint(mainText)
        if (chosen != Dir.NONE) main.alpha = 90
        canvas.drawText(listener.displayCase(key.tap), cx, baseline(cy, main), main)

        fun hint(s: String?, d: Dir, x: Float, y: Float) {
            if (s == null) return
            val p = if (d == chosen) hintActive else hintText
            canvas.drawText(listener.displayCase(s), x, baseline(y, p), p)
        }
        hint(key.left, Dir.LEFT, rect.left + pad, cy)
        hint(key.right, Dir.RIGHT, rect.right - pad, cy)
        hint(key.up, Dir.UP, cx, rect.top + pad)
        hint(key.down, Dir.DOWN, cx, rect.bottom - pad)
    }

    private fun baseline(centerY: Float, p: Paint) = centerY - (p.descent() + p.ascent()) / 2

    private fun keyAt(x: Float, y: Float): Int {
        val col = (x / cellW).toInt().coerceIn(0, Layouts.COLS - 1)
        val row = (y / cellH).toInt().coerceIn(0, Layouts.ROWS - 1)
        return row * Layouts.COLS + col
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val pi = e.actionIndex
                val t = Touch(keyAt(e.getX(pi), e.getY(pi)), e.getX(pi), e.getY(pi))
                touches[e.getPointerId(pi)] = t
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                if (keys[t.index].fn == Fn.BACK) startBackRepeat(t)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                for (pi in 0 until e.pointerCount) {
                    val t = touches[e.getPointerId(pi)] ?: continue
                    val dx = e.getX(pi) - t.x
                    val dy = e.getY(pi) - t.y
                    val key = keys[t.index]
                    if (key.fn == Fn.SPACE) {
                        val steps = (dx / (16 * dp)).toInt()
                        if (steps != t.spaceSteps) {
                            listener.onCursorMove(steps - t.spaceSteps)
                            t.spaceSteps = steps
                            t.dir = Dir.LEFT // признак: пробел использован как курсор
                        }
                        continue
                    }
                    val d = direction(dx, dy)
                    if (d != t.dir) {
                        t.dir = d
                        if (key.fn == Fn.BACK && d != Dir.NONE) stopBackRepeat()
                        invalidate()
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(e.actionIndex)
                val t = touches.remove(id)
                if (t != null && !t.cancelled) release(t)
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                touches.clear(); stopBackRepeat(); invalidate()
            }
        }
        return true
    }

    private fun direction(dx: Float, dy: Float): Dir {
        if (maxOf(abs(dx), abs(dy)) < threshold) return Dir.NONE
        return if (abs(dx) > abs(dy)) {
            if (dx < 0) Dir.LEFT else Dir.RIGHT
        } else {
            if (dy < 0) Dir.UP else Dir.DOWN
        }
    }

    private fun release(t: Touch) {
        val key = keys[t.index]
        when (key.fn) {
            Fn.BACK -> {
                stopBackRepeat()
                when {
                    t.dir == Dir.LEFT -> listener.onBackspace(wholeWord = true)
                    t.dir == Dir.RIGHT -> listener.onRestore()
                    t.dir == Dir.NONE && !t.repeated -> listener.onBackspace(wholeWord = false)
                }
            }
            Fn.SPACE -> if (t.spaceSteps == 0 && t.dir == Dir.NONE) listener.onKey(key, Dir.NONE)
            null -> listener.onKey(key, if (key.output(t.dir) != null) t.dir else Dir.NONE)
            else -> listener.onKey(key, t.dir)
        }
    }

    private fun startBackRepeat(t: Touch) {
        stopBackRepeat()
        val r = object : Runnable {
            override fun run() {
                t.repeated = true
                listener.onBackspace(wholeWord = false)
                handler.postDelayed(this, 55)
            }
        }
        backRepeat = r
        handler.postDelayed(r, 420)
    }

    private fun stopBackRepeat() {
        backRepeat?.let { handler.removeCallbacks(it) }
        backRepeat = null
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopBackRepeat()
        touches.clear()
    }
}
