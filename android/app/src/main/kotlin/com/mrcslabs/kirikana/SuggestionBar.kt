package com.mrcslabs.kirikana

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextUtils
import android.text.TextPaint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/**
 * Строка подсказок над клавиатурой: три слова, самое вероятное — в середине.
 */
@SuppressLint("ViewConstructor")
class SuggestionBar(context: Context, private val onPick: (String) -> Unit) : View(context) {

    private val dp = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    /** Слоты слева направо. */
    private var slots: List<String?> = listOf(null, null, null)
    private var pressed = -1

    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE6E6EA.toInt(); textAlign = Paint.Align.CENTER; textSize = 16 * sp
    }
    private val bold = TextPaint(text).apply { typeface = Typeface.DEFAULT_BOLD; color = 0xFFFFFFFF.toInt() }
    private val divider = Paint().apply { color = 0xFF3A3A3E.toInt(); strokeWidth = 1 * dp }
    private val pressedPaint = Paint().apply { color = 0xFF2E2E32.toInt() }

    /** words[0] — лучшая подсказка, words[1], words[2] — следующие. */
    fun setWords(words: List<String>) {
        val new = listOf(words.getOrNull(1), words.getOrNull(0), words.getOrNull(2))
        if (new != slots) { slots = new; invalidate() }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (42 * dp).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xFF1B1B1D.toInt())
        val w = width / 3f
        for (i in 0..2) {
            if (i == pressed && slots[i] != null) canvas.drawRect(i * w, 0f, (i + 1) * w, height.toFloat(), pressedPaint)
            val s = slots[i] ?: continue
            val p = if (i == 1) bold else text
            val shown = TextUtils.ellipsize(s, p, w - 12 * dp, TextUtils.TruncateAt.END).toString()
            canvas.drawText(shown, i * w + w / 2, height / 2f - (p.descent() + p.ascent()) / 2, p)
        }
        if (slots.any { it != null }) {
            canvas.drawLine(w, height * 0.25f, w, height * 0.75f, divider)
            canvas.drawLine(2 * w, height * 0.25f, 2 * w, height * 0.75f, divider)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = (e.x / (width / 3f)).toInt().coerceIn(0, 2)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressed = i; invalidate() }
            MotionEvent.ACTION_UP -> {
                val word = slots.getOrNull(pressed)
                if (pressed == i && word != null) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onPick(word)
                }
                pressed = -1; invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { pressed = -1; invalidate() }
        }
        return true
    }
}
