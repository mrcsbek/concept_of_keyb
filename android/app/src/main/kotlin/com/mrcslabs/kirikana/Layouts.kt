package com.mrcslabs.kirikana

enum class Fn { SHIFT, BACK, LAYER, SPACE, GLOBE, ENTER }

enum class Dir { NONE, LEFT, UP, RIGHT, DOWN }

class Key(
    val tap: String = "",
    val left: String? = null,
    val up: String? = null,
    val right: String? = null,
    val down: String? = null,
    val fn: Fn? = null,
) {
    fun output(dir: Dir): String? = when (dir) {
        Dir.NONE -> tap
        Dir.LEFT -> left
        Dir.UP -> up
        Dir.RIGHT -> right
        Dir.DOWN -> down
    }
}

private fun k(tap: String, left: String? = null, up: String? = null, right: String? = null, down: String? = null) =
    Key(tap, left, up, right, down)

private fun f(fn: Fn) = Key(fn = fn)

/**
 * Сетка 5×4. Края — служебные клавиши, в середине 12 буквенных.
 * Нажатие — буква в центре клавиши, свайп — буква с её края.
 * Свайпы идут к центру клавиатуры: у левого столбца вправо, у правого влево,
 * у среднего — вверх или вниз.
 */
object Layouts {
    const val COLS = 5
    const val ROWS = 4

    const val RU = "ru"
    const val LAT = "lat"

    /** Порядок переключения по 🌐: русская первая. */
    val ORDER = listOf(RU, LAT)

    val letters: Map<String, List<Key>> = mapOf(
        RU to listOf(
            f(Fn.SHIFT), k("а", right = "я"), k("о", down = "ё"), k("е", left = "э"), f(Fn.BACK),
            f(Fn.LAYER), k("и", right = "ы", down = "й"), k("у", down = "ю"), k("н", left = "м"), f(Fn.SPACE),
            f(Fn.GLOBE), k("т", up = "ч", right = "д", down = "ц"), k("с", left = "ш", up = "з", right = "ж", down = "щ"), k("р", left = "ь", up = "ъ"), k(".", left = "?", up = "!", down = "-"),
            k(",", up = ";", right = ":"), k("в", up = "б", right = "ф"), k("к", left = "х", up = "г"), k("л", left = "п"), f(Fn.ENTER),
        ),
        LAT to listOf(
            f(Fn.SHIFT), k("a", right = "'"), k("e"), k("i", left = "ı", up = "j", down = "y"), f(Fn.BACK),
            f(Fn.LAYER), k("o", right = "ö"), k("u", left = "v", right = "w", down = "ü"), k("n", left = "m", down = "h"), f(Fn.SPACE),
            f(Fn.GLOBE), k("t", right = "f"), k("s", left = "c", up = "ş", right = "ç", down = "z"), k("r"), k(".", left = "?", up = "!", down = "-"),
            k(",", up = ";", right = ":"), k("d", up = "p", right = "b"), k("k", left = "q", up = "g", right = "ğ"), k("l", left = "x"), f(Fn.ENTER),
        ),
    )

    /** Цифры и знаки: те же правила направлений. */
    val symbols: List<Key> = listOf(
        f(Fn.SHIFT), k("1", right = "!"), k("2", left = "\"", right = "#", down = "@"), k("3", left = "?"), f(Fn.BACK),
        f(Fn.LAYER), k("4", right = "("), k("5", left = "-", right = "+", down = "%"), k("6", left = ")"), f(Fn.SPACE),
        f(Fn.GLOBE), k("7", right = "/"), k("8", left = "_", up = "*", right = "="), k("9", left = "&"), k(".", left = "?", up = "!", down = "-"),
        k(",", up = ";", right = ":"), k("0", up = "€", right = "$"), k("«", left = "'", up = "\"", right = "»"), k("₽", left = "₺", up = "№"), f(Fn.ENTER),
    )

    fun spaceLabel(lang: String) = if (lang == RU) "Русский" else "TR · EN"
    fun abcLabel(lang: String) = if (lang == RU) "АБВ" else "ABC"
}
