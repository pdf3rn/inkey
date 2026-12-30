package dev.pdf3rn.inkey.keyboard

/** Special key codes. Printable keys use the code of their character. */
object Codes {
    const val SHIFT = -1
    const val SYMBOLS = -2
    const val ALPHA = -3
    const val ENTER = -4
    const val DELETE = -5
    const val SYMBOLS_MORE = -6
    const val EMOJI = -7
    const val SPACE = 32
}

enum class KeyStyle { NORMAL, SPECIAL, ACTION, SPACE }

class Key(
    val code: Int,
    val label: String,
    val width: Float = 1f,
    val style: KeyStyle = KeyStyle.NORMAL,
    /** Characters offered on long press, the first one is also the corner hint. */
    val popup: String = "",
    val repeatable: Boolean = false,
    /** Small label in the corner, a hint of what long press gives. */
    val hint: String = "",
) {
    val isLetter: Boolean get() = code > 0 && Character.isLetter(code)

    /** Long-press choices. Separated by spaces when an item is longer than one character. */
    val popupItems: List<String> =
        if (popup.contains(' ')) popup.split(' ').filter { it.isNotEmpty() } else popup.map { it.toString() }
}

class Row(val keys: List<Key>, val indent: Float = 0f)

class Layout(val id: String, val rows: List<Row>, val isLetters: Boolean) {
    /** Width of the widest row in key units. */
    val unitWidth: Float = rows.maxOf { r -> r.indent * 2 + r.keys.sumOf { it.width.toDouble() }.toFloat() }
}

enum class Language(val tag: String) { ES("es"), EN("en") }

/** How the bottom row and a few keys change with the field being edited. */
data class FieldMode(val email: Boolean = false, val url: Boolean = false)

object Layouts {
    private val esAccents = mapOf(
        'a' to "áàâäãåª", 'e' to "éèêëę", 'i' to "íìîï", 'o' to "óòôöõøº", 'u' to "úüùû",
        'n' to "ñń", 'c' to "çć", 's' to "ß§", 'y' to "ý¥", 'z' to "ž", 'l' to "ł",
    )
    private val topDigits = "1234567890"

    private fun letter(c: Char, row: Int, index: Int): Key {
        val digit = if (row == 0 && index < topDigits.length) topDigits[index].toString() else ""
        return Key(c.code, c.toString(), popup = digit + (esAccents[c] ?: ""), hint = digit)
    }

    private fun bottomRow(symbolsKey: Key, mode: FieldMode): Row {
        val left = when {
            mode.email -> Key('@'.code, "@")
            mode.url -> Key('/'.code, "/")
            else -> Key(','.code, ",", popup = ";:")
        }
        val right = when {
            mode.email || mode.url -> Key('.'.code, ".", popup = ".com .net .org .ar - _")
            else -> Key('.'.code, ".", popup = "?!,'\"-:;…¿¡()")
        }
        return Row(
            listOf(
                symbolsKey,
                left,
                Key(Codes.EMOJI, "", style = KeyStyle.SPECIAL),
                Key(Codes.SPACE, "", width = 4f, style = KeyStyle.SPACE),
                right,
                Key(Codes.ENTER, "", width = 1.5f, style = KeyStyle.ACTION),
            ),
        )
    }

    private val shiftKey get() = Key(Codes.SHIFT, "", width = 1.5f, style = KeyStyle.SPECIAL)
    private val deleteKey get() = Key(Codes.DELETE, "", width = 1.5f, style = KeyStyle.SPECIAL, repeatable = true)

    fun letters(language: Language, mode: FieldMode, numberRow: Boolean): Layout {
        val r1 = "qwertyuiop"
        val r2 = if (language == Language.ES) "asdfghjklñ" else "asdfghjkl"
        val r3 = "zxcvbnm"
        val rows = ArrayList<Row>()
        if (numberRow) rows.add(Row(topDigits.map { Key(it.code, it.toString()) }))
        rows.add(Row(r1.mapIndexed { i, c -> letter(c, if (numberRow) 1 else 0, i) }))
        rows.add(Row(r2.mapIndexed { i, c -> letter(c, 1, i) }, indent = if (r2.length < 10) 0.5f else 0f))
        rows.add(Row(listOf(shiftKey) + r3.mapIndexed { i, c -> letter(c, 2, i) } + deleteKey))
        rows.add(bottomRow(Key(Codes.SYMBOLS, "?123", width = 1.5f, style = KeyStyle.SPECIAL), mode))
        return Layout("letters-${language.tag}", rows, isLetters = true)
    }

    private fun chars(s: String, popups: Map<Char, String> = emptyMap()): List<Key> =
        s.map { Key(it.code, it.toString(), popup = popups[it] ?: "") }

    fun symbols(mode: FieldMode, backLabel: String = "ABC"): Layout {
        val popups = mapOf(
            '1' to "¹½⅓¼", '2' to "²⅔", '3' to "³¾", '0' to "°ⁿ∅", '$' to "€£¥¢₿",
            '-' to "–—_·", '(' to "[{<", ')' to "]}>", '!' to "¡", '?' to "¿", '"' to "“”«»", '\'' to "‘’", '%' to "‰",
        )
        val rows = listOf(
            Row(chars("1234567890", popups)),
            Row(chars("@#\$_&-+()/", popups)),
            Row(listOf(Key(Codes.SYMBOLS_MORE, "=\\<", width = 1.5f, style = KeyStyle.SPECIAL)) + chars("*\"':;!?", popups) + deleteKey),
            bottomRow(Key(Codes.ALPHA, backLabel, width = 1.5f, style = KeyStyle.SPECIAL), mode),
        )
        return Layout("symbols", rows, isLetters = false)
    }

    fun symbolsMore(mode: FieldMode, backLabel: String = "ABC"): Layout {
        val rows = listOf(
            Row(chars("~`|•√π÷×¶∆")),
            Row(chars("£€¥¢^°={}\\")),
            Row(listOf(Key(Codes.SYMBOLS, "?123", width = 1.5f, style = KeyStyle.SPECIAL)) + chars("%©®™✓[]") + deleteKey),
            bottomRow(Key(Codes.ALPHA, backLabel, width = 1.5f, style = KeyStyle.SPECIAL), mode),
        )
        return Layout("symbols-more", rows, isLetters = false)
    }

    /** The kinds of number pad, picked from the field being edited. */
    enum class Pad { NUMBER, PHONE, DATE, TIME, DATETIME }

    fun numbers(pad: Pad): Layout {
        fun k(c: String, popup: String = "") = Key(c[0].code, c, width = 1f, popup = popup)
        if (pad == Pad.NUMBER) return numberPad()
        if (pad == Pad.PHONE) return phonePad()
        // The right-hand column and the bottom-left key change with the kind of field.
        val (r1, r2, bottomLeft) = when (pad) {
            Pad.PHONE -> Triple(k("(", ")"), k("+"), k("*", "#"))
            Pad.DATE -> Triple(k("/", "-."), k("-"), k("."))
            Pad.TIME -> Triple(k(":", "."), k("-"), k("."))
            Pad.DATETIME -> Triple(k("/", "-."), k(":"), k("."))
            Pad.NUMBER -> Triple(k("-"), k(","), k("."))
        }
        val rows = listOf(
            Row(listOf(k("1"), k("2"), k("3"), r1)),
            Row(listOf(k("4"), k("5"), k("6"), r2)),
            Row(listOf(k("7"), k("8"), k("9"), Key(Codes.DELETE, "", 1f, KeyStyle.SPECIAL, repeatable = true))),
            Row(
                listOf(
                    bottomLeft,
                    k("0", if (pad == Pad.PHONE) "+" else ""),
                    Key(Codes.SPACE, "", 1f, KeyStyle.SPACE),
                    Key(Codes.ENTER, "", 1f, KeyStyle.ACTION),
                ),
            ),
        )
        return Layout("numbers-${pad.name.lowercase()}", rows, isLetters = false)
    }

    private fun digit(c: String, hint: String = "", popup: String = "") =
        Key(c[0].code, c, popup = popup, hint = hint)

    private val padDelete get() = Key(Codes.DELETE, "", style = KeyStyle.SPECIAL, repeatable = true)
    private val padSpace get() = Key(Codes.SPACE, "", style = KeyStyle.SPACE)
    private val padEnter get() = Key(Codes.ENTER, "", style = KeyStyle.ACTION)

    /** Number fields: digits, with - , . and the editing keys around them. */
    private fun numberPad(): Layout {
        val rows = listOf(
            Row(listOf(digit("1"), digit("2"), digit("3"), digit("-", popup = "+ ±"))),
            Row(listOf(digit("4"), digit("5"), digit("6"), padSpace)),
            Row(listOf(digit("7"), digit("8"), digit("9"), padDelete)),
            Row(listOf(digit(","), digit("0"), digit("."), padEnter)),
        )
        return Layout("numbers-number", rows, isLetters = false)
    }

    /** Phone fields: the dial pad, with the letters of each digit as a hint. */
    private fun phonePad(): Layout {
        val rows = listOf(
            Row(listOf(digit("1"), digit("2", "ABC"), digit("3", "DEF"), digit("-"))),
            Row(listOf(digit("4", "GHI"), digit("5", "JKL"), digit("6", "MNO"), padSpace)),
            Row(listOf(digit("7", "PQRS"), digit("8", "TUV"), digit("9", "WXYZ"), padDelete)),
            Row(listOf(Key(Codes.SYMBOLS, "* #", style = KeyStyle.SPECIAL), digit("0", "+", "+"), digit("."), padEnter)),
        )
        return Layout("numbers-phone", rows, isLetters = false)
    }

    /**
     * The second page of the dial pad. Pause and wait type the characters dialers use for
     * them: a comma waits a moment, a semicolon waits until you confirm.
     */
    fun phoneSymbols(pause: String, wait: String): Layout {
        val rows = listOf(
            Row(listOf(digit("("), digit("/"), digit(")"), digit("-"))),
            Row(listOf(digit("N"), Key(','.code, pause), digit(","), padSpace)),
            Row(listOf(digit("*"), Key(';'.code, wait), digit("#"), padDelete)),
            Row(listOf(Key(Codes.ALPHA, "123", style = KeyStyle.SPECIAL), digit("+"), digit("."), padEnter)),
        )
        return Layout("phone-symbols", rows, isLetters = false)
    }
}
