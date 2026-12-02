package com.mrcslabs.kirikana

import android.content.Context
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import java.util.Locale

class KeyboardService : InputMethodService(), KeyboardView.Listener {

    private lateinit var keyboard: KeyboardView
    private lateinit var bar: SuggestionBar
    private lateinit var suggester: Suggester

    private val prefs by lazy { getSharedPreferences("kirikana", Context.MODE_PRIVATE) }

    /** Раскладка по умолчанию — русская. */
    private var lang = Layouts.RU
    private var symbols = false
    private var shift = Shift.OFF
    private var suggestionsOn = true
    private var multiLine = false
    private var enterAction = EditorInfo.IME_ACTION_NONE

    /** После выбранной подсказки стоит пробел, который можно забрать под знак препинания. */
    private var autoSpace = false

    /** Стёртые куски текста: свайп вправо по ⌫ возвращает последний. */
    private val erased = ArrayList<String>()
    private var deleting = false

    private val ru = Locale("ru")
    private val tr = Locale("tr")
    private val locale get() = if (lang == Layouts.RU) ru else tr

    override fun onCreate() {
        super.onCreate()
        lang = prefs.getString(PREF_LAYOUT, Layouts.RU)?.takeIf { it in Layouts.ORDER } ?: Layouts.RU
        suggester = Suggester(this)
        suggester.load(lang)
    }

    override fun onCreateInputView(): View {
        keyboard = KeyboardView(this, this)
        bar = SuggestionBar(this) { pick(it) }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar)
            addView(keyboard)
        }
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        symbols = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME
        val password = cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) ||
            (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        suggestionsOn = !password && !symbols
        multiLine = info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        enterAction = if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) EditorInfo.IME_ACTION_NONE
        else info.imeOptions and EditorInfo.IME_MASK_ACTION
        autoSpace = false
        forgetErased()
        shift = Shift.OFF
        suggester.load(lang)
        refreshKeyboard()
        autoShift()
        updateSuggestions()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        suggester.save()
    }

    override fun onDestroy() {
        suggester.save()
        super.onDestroy()
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candStart: Int, candEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candStart, candEnd)
        if (!::keyboard.isInitialized) return
        autoShift()
        updateSuggestions()
    }

    // ---------- клавиатура ----------

    private fun refreshKeyboard() {
        if (!::keyboard.isInitialized) return
        keyboard.keys = if (symbols) Layouts.symbols else Layouts.letters.getValue(lang)
        keyboard.layerLabel = if (symbols) Layouts.abcLabel(lang) else "123"
        keyboard.spaceLabel = Layouts.spaceLabel(lang)
        keyboard.shift = shift
        val (label, action) = when (enterAction) {
            EditorInfo.IME_ACTION_GO -> "→" to true
            EditorInfo.IME_ACTION_SEARCH -> "⌕" to true
            EditorInfo.IME_ACTION_SEND -> "➤" to true
            EditorInfo.IME_ACTION_NEXT -> "⇥" to true
            EditorInfo.IME_ACTION_DONE -> "✓" to true
            EditorInfo.IME_ACTION_PREVIOUS -> "⇤" to true
            else -> "⏎" to false
        }
        keyboard.enterLabel = label
        keyboard.enterAction = action && !multiLine
    }

    private fun setShift(s: Shift) {
        shift = s
        if (::keyboard.isInitialized) keyboard.shift = s
    }

    /** Заглавная в начале предложения, если поле этого просит. */
    private fun autoShift() {
        if (shift == Shift.LOCK || symbols) return
        val ic = currentInputConnection ?: return
        val caps = ic.getCursorCapsMode(currentInputEditorInfo?.inputType ?: 0) != 0
        setShift(if (caps) Shift.ONCE else Shift.OFF)
    }

    override fun displayCase(s: String): String =
        if (shift != Shift.OFF && !symbols) s.uppercase(locale) else s

    override fun onKey(key: Key, dir: Dir) {
        when (key.fn) {
            Fn.SHIFT -> if (!symbols) setShift(
                when (shift) { Shift.OFF -> Shift.ONCE; Shift.ONCE -> Shift.LOCK; Shift.LOCK -> Shift.OFF }
            )
            Fn.LAYER -> { symbols = !symbols; refreshKeyboard(); autoShift() }
            Fn.SPACE -> separator(" ")
            Fn.GLOBE -> if (dir == Dir.NONE) switchLanguage() else nextKeyboard()
            Fn.ENTER -> enter()
            Fn.BACK -> onBackspace(false)
            null -> {
                val s = key.output(dir) ?: key.tap
                if (isWordText(s)) letter(s) else separator(s)
            }
        }
    }

    private fun isWordText(s: String) = s.all { it.isLetterOrDigit() } || (lang == Layouts.LAT && s == "'" && !symbols)

    private fun letter(s: String) {
        val ic = currentInputConnection ?: return
        ic.commitText(displayCase(s), 1)
        autoSpace = false
        forgetErased()
        if (shift == Shift.ONCE) setShift(Shift.OFF)
    }

    private fun separator(s: String) {
        val ic = currentInputConnection ?: return
        learnCurrentWord()
        ic.beginBatchEdit()
        if (autoSpace && s.length == 1 && s[0] in ".,!?:;") {
            val before = ic.getTextBeforeCursor(1, 0)
            if (before == " ") ic.deleteSurroundingText(1, 0)
            ic.commitText("$s ", 1)
        } else {
            ic.commitText(s, 1)
        }
        ic.endBatchEdit()
        autoSpace = false
        forgetErased()
    }

    private fun enter() {
        val ic = currentInputConnection ?: return
        learnCurrentWord()
        autoSpace = false
        forgetErased()
        if (enterAction != EditorInfo.IME_ACTION_NONE && !multiLine) {
            ic.performEditorAction(enterAction)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    override fun onBackspace(wholeWord: Boolean) {
        val ic = currentInputConnection ?: return
        autoSpace = false
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            remember(selected.toString(), merge = false)
            ic.commitText("", 1)
            return
        }
        if (!wholeWord) {
            val b = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
            if (b.isEmpty()) return
            val gone = if (b.length == 2 && Character.isSurrogatePair(b[0], b[1])) b else b.takeLast(1)
            remember(gone, merge = true)
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            return
        }
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
        var n = before.length
        while (n > 0 && before[n - 1].isWhitespace()) n--
        while (n > 0 && isWordChar(before[n - 1])) n--
        if (n == before.length) n-- // знак препинания — стереть один символ
        val count = before.length - n.coerceAtLeast(0)
        if (count > 0) {
            remember(before.takeLast(count), merge = false)
            ic.deleteSurroundingText(count, 0)
        }
    }

    /** Подряд идущие стирания по одной букве склеиваются в один кусок, стёртое слово — отдельный кусок. */
    private fun remember(text: String, merge: Boolean) {
        if (merge && deleting && erased.isNotEmpty()) {
            erased[erased.size - 1] = text + erased.last()
        } else {
            erased.add(text)
            if (erased.size > 30) erased.removeAt(0)
        }
        deleting = merge
    }

    private fun forgetErased() {
        erased.clear()
        deleting = false
    }

    override fun onRestore() {
        val ic = currentInputConnection ?: return
        val text = erased.removeLastOrNull() ?: return
        deleting = false
        autoSpace = false
        ic.commitText(text, 1)
    }

    override fun onCursorMove(steps: Int) {
        val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(kotlin.math.abs(steps)) { sendDownUpKeyEvents(code) }
    }

    private fun switchLanguage() {
        if (symbols) { symbols = false } else {
            val i = Layouts.ORDER.indexOf(lang)
            lang = Layouts.ORDER[(i + 1) % Layouts.ORDER.size]
            prefs.edit().putString(PREF_LAYOUT, lang).apply()
            suggester.load(lang)
        }
        refreshKeyboard()
        autoShift()
        updateSuggestions()
    }

    private fun nextKeyboard() {
        val switched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) switchToNextInputMethod(false) else false
        if (!switched) {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }
    }

    // ---------- подсказки ----------

    private fun isWordChar(c: Char) = c.isLetter() || (lang == Layouts.LAT && c == '\'')

    private fun currentWord(): String {
        val before = currentInputConnection?.getTextBeforeCursor(48, 0)?.toString() ?: return ""
        var i = before.length
        while (i > 0 && isWordChar(before[i - 1])) i--
        return before.substring(i).trimStart('\'')
    }

    private fun updateSuggestions() {
        if (!::bar.isInitialized) return
        if (!suggestionsOn || symbols) { bar.setWords(emptyList()); return }
        val word = currentWord()
        if (word.isEmpty()) { bar.setWords(emptyList()); return }
        val found = suggester.suggest(lang, word.lowercase(locale))
        bar.setWords(found.map { matchCase(word, it) })
    }

    private fun matchCase(typed: String, word: String): String = when {
        typed.length > 1 && typed == typed.uppercase(locale) -> word.uppercase(locale)
        typed[0].isUpperCase() -> word.substring(0, 1).uppercase(locale) + word.substring(1)
        else -> word
    }

    private fun pick(word: String) {
        val ic = currentInputConnection ?: return
        val typed = currentWord()
        ic.beginBatchEdit()
        if (typed.isNotEmpty()) ic.deleteSurroundingText(typed.length, 0)
        ic.commitText("$word ", 1)
        ic.endBatchEdit()
        forgetErased()
        if (suggestionsOn) suggester.learn(lang, word.lowercase(locale))
        autoSpace = true
        if (shift == Shift.ONCE) setShift(Shift.OFF)
    }

    private fun learnCurrentWord() {
        if (!suggestionsOn || symbols) return
        val w = currentWord()
        if (w.isNotEmpty()) suggester.learn(lang, w.lowercase(locale))
    }

    companion object {
        private const val PREF_LAYOUT = "layout_v2"
    }
}
