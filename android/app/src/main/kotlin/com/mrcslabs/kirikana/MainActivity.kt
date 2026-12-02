package com.mrcslabs.kirikana

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dp = resources.displayMetrics.density
        val pad = (20 * dp).toInt()

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }

        fun text(s: String, size: Float = 16f) = TextView(this).apply {
            this.text = s; textSize = size; setPadding(0, 0, 0, (12 * dp).toInt())
        }

        column.addView(text("КириКана", 28f))
        column.addView(text(
            "Нажатие — буква в центре клавиши, свайп — буква с её края.\n\n" +
                "Свайпы идут к центру клавиатуры: у левого столбца вправо, у правого влево, " +
                "у среднего — вверх или вниз.\n\n" +
                "Пары: а→я, о→ё, у→ю, е→э, и→ы/й, н→м, т→д/ч/ц, с→з/ш/ж/щ, в→ф/б, к→г/х, л→п, р→ь/ъ.\n\n" +
                "Над клавиатурой — три подсказки слова, лучшая в середине. Нажмите на неё, " +
                "и слово допишется вместе с пробелом. Слова, которые вы набираете часто, поднимаются выше.\n\n" +
                "🌐 нажатие — русская / латинская (турецкий и английский), свайп — другая клавиатура телефона.\n" +
                "⌫ свайп влево — стереть слово, свайп вправо — вернуть стёртое. Пробел: проведите влево или вправо, чтобы двигать курсор.\n" +
                "⇧ одно нажатие — одна заглавная, второе — все заглавные."
        ))

        column.addView(Button(this).apply {
            text = "1. Включить КириКану"
            setOnClickListener { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        })
        column.addView(Button(this).apply {
            text = "2. Выбрать КириКану"
            setOnClickListener {
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
            }
        })
        column.addView(EditText(this).apply {
            hint = "Попробуйте набрать текст здесь"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
        })

        setContentView(ScrollView(this).apply { addView(column) })
    }
}
