package dev.ronova.notus.link.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em

sealed interface MathPart {
    data class Text(val text: AnnotatedString) : MathPart
    data class Table(val rows: List<List<AnnotatedString>>, val left: String, val right: String, val aligns: List<TextAlign>) : MathPart
}

/**
 * LaTeX math -> styled text (Unicode symbols, superscripts / subscripts, fractions, roots, matrices).
 * A port of notus/mathtext.py of the desktop app, so formulas look the same on the phone and on the PC.
 * No libraries: it is a "good enough" typesetter, not a full TeX engine.
 */
object MathText {
    private val GREEK: Map<String, String> = mapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ",
        "epsilon" to "ε", "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η",
        "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ",
        "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
        "pi" to "π", "varpi" to "ϖ", "rho" to "ρ", "varrho" to "ϱ",
        "sigma" to "σ", "varsigma" to "ς", "tau" to "τ", "upsilon" to "υ",
        "phi" to "φ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ",
        "omega" to "ω", "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ",
        "Lambda" to "Λ", "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ",
        "Upsilon" to "Υ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
    )

    private val RELATIONS: Map<String, String> = mapOf(
        "leq" to "≤", "le" to "≤", "geq" to "≥", "ge" to "≥",
        "neq" to "≠", "ne" to "≠", "approx" to "≈", "equiv" to "≡",
        "sim" to "∼", "simeq" to "≃", "cong" to "≅", "propto" to "∝",
        "ll" to "≪", "gg" to "≫", "to" to "→", "rightarrow" to "→",
        "leftarrow" to "←", "leftrightarrow" to "↔", "Rightarrow" to "⇒", "Leftarrow" to "⇐",
        "Leftrightarrow" to "⇔", "implies" to "⟹", "impliedby" to "⟸", "iff" to "⟺",
        "mapsto" to "↦", "longrightarrow" to "⟶", "longleftarrow" to "⟵", "uparrow" to "↑",
        "downarrow" to "↓", "in" to "∈", "notin" to "∉", "ni" to "∋",
        "subset" to "⊂", "subseteq" to "⊆", "supset" to "⊃", "supseteq" to "⊇",
        "times" to "×", "div" to "÷", "cdot" to "·", "pm" to "±",
        "mp" to "∓", "ast" to "∗", "star" to "⋆", "circ" to "∘",
        "oplus" to "⊕", "otimes" to "⊗", "cup" to "∪", "cap" to "∩",
        "setminus" to "∖", "land" to "∧", "wedge" to "∧", "lor" to "∨",
        "vee" to "∨", "perp" to "⊥", "parallel" to "∥", "mid" to "|",
        "lt" to "<", "gt" to ">", "lesssim" to "≲", "gtrsim" to "≳",
    )

    private val SYMBOLS: Map<String, String> = mapOf(
        "infty" to "∞", "partial" to "∂", "nabla" to "∇", "sum" to "∑",
        "prod" to "∏", "coprod" to "∐", "int" to "∫", "iint" to "∬",
        "iiint" to "∭", "oint" to "∮", "bigcup" to "⋃", "bigcap" to "⋂",
        "bigoplus" to "⨁", "emptyset" to "∅", "varnothing" to "∅", "forall" to "∀",
        "exists" to "∃", "nexists" to "∄", "neg" to "¬", "lnot" to "¬",
        "ldots" to "…", "dots" to "…", "cdots" to "⋯", "vdots" to "⋮",
        "ddots" to "⋱", "bullet" to "•", "angle" to "∠", "triangle" to "△",
        "therefore" to "∴", "because" to "∵", "hbar" to "ℏ", "ell" to "ℓ",
        "Re" to "ℜ", "Im" to "ℑ", "aleph" to "ℵ", "prime" to "′",
        "degree" to "°", "dagger" to "†", "langle" to "⟨", "rangle" to "⟩",
        "lfloor" to "⌊", "rfloor" to "⌋", "lceil" to "⌈", "rceil" to "⌉",
        "vert" to "|", "Vert" to "‖", "lbrace" to "{", "rbrace" to "}",
        "top" to "⊤", "bot" to "⊥", "checkmark" to "✓", "square" to "□",
        "Box" to "□", "surd" to "√",
    )

    private val FUNCS: Set<String> = setOf("Pr", "arccos", "arcsin", "arctan", "arg", "cos", "cosh", "cot", "coth", "csc", "deg", "det", "dim", "exp", "gcd", "hom", "inf", "ker", "lg", "lim", "liminf", "limsup", "ln", "log", "max", "min", "mod", "rank", "sec", "sin", "sinh", "sup", "tan", "tanh", "trace")
    private val ACCENTS: Map<String, String> = mapOf(
        "vec" to "\u20d7", "hat" to "\u0302", "widehat" to "\u0302", "bar" to "\u0304",
        "dot" to "\u0307", "ddot" to "\u0308", "tilde" to "\u0303", "widetilde" to "\u0303",
        "check" to "\u030c", "acute" to "\u0301", "grave" to "\u0300",
    )
    private val BLACKBOARD: Map<String, String> = mapOf(
        "R" to "ℝ", "N" to "ℕ", "Z" to "ℤ", "Q" to "ℚ",
        "C" to "ℂ", "P" to "ℙ", "H" to "ℍ", "E" to "𝔼",
        "F" to "𝔽", "1" to "𝟙",
    )
    private val SKIP: Set<String> = setOf("Big", "Bigg", "Bigl", "Bigr", "big", "bigg", "bigl", "bigr", "boldsymbol_", "displaystyle", "hline", "left", "limits", "nolimits", "nonumber", "notag", "right", "scriptstyle", "textstyle")

    private val VULGAR: Map<String, String> = mapOf(
        "1/2" to "½", "1/3" to "⅓", "2/3" to "⅔", "1/4" to "¼",
        "3/4" to "¾", "1/5" to "⅕", "2/5" to "⅖", "3/5" to "⅗",
        "4/5" to "⅘", "1/6" to "⅙", "5/6" to "⅚", "1/7" to "⅐",
        "1/8" to "⅛", "3/8" to "⅜", "5/8" to "⅝", "7/8" to "⅞",
        "1/9" to "⅑", "1/10" to "⅒",
    )

    private val MATRIX_BRACKETS: Map<String, String> = mapOf(
        "pmatrix" to "(\u0001)", "bmatrix" to "[\u0001]", "Bmatrix" to "{\u0001}", "vmatrix" to "|\u0001|",
        "Vmatrix" to "‖\u0001‖", "matrix" to "\u0001", "smallmatrix" to "\u0001", "array" to "\u0001",
    )

    private const val THIN = "\u2009"

    /** What \\x does for punctuation (the desktop version returns HTML here; this is the plain-text equivalent). */
    private val ESCAPES: Map<String, String> = mapOf(
        "," to "\u2009", ";" to "\u2004", ":" to "\u2005", "!" to "", " " to " ", "{" to "{", "}" to "}", "%" to "%",
        "\$" to "\$", "&" to "&", "#" to "#", "_" to "_", "|" to "‖", "\\" to "\n", "/" to "/", "-" to "-", ">" to "\u2005", "<" to "<",
    )

    private val ROW_SPLIT = Regex("\\\\\\\\")
    private val CELL_SPLIT = Regex("(?<!\\\\)&")
    private val CMD = Regex("\\\\([A-Za-z]+|.)")

    private val SUP = SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.72.em)
    private val SUB = SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.72.em)
    private val ITALIC = SpanStyle(fontStyle = FontStyle.Italic)

    private class Ctx {
        var b = AnnotatedString.Builder()
        val parts = ArrayList<MathPart>()

        fun flush() {
            if (b.length > 0) parts.add(MathPart.Text(b.toAnnotatedString()))
            b = AnnotatedString.Builder()
        }
    }

    private fun isAsciiLetter(c: Char): Boolean = (c in 'a'..'z') || (c in 'A'..'Z')

    /** One LaTeX argument starting at s[i]: {...}, \\command or a single character. */
    private fun readGroup(s: String, start: Int): Pair<String, Int> {
        var i = start
        val n = s.length
        while (i < n && s[i] == ' ') i++
        if (i >= n) return Pair("", i)
        if (s[i] == '{') {
            var depth = 0
            var j = i
            while (j < n) {
                if (s[j] == '\\') {
                    j += 2
                    continue
                }
                if (s[j] == '{') {
                    depth++
                } else if (s[j] == '}') {
                    depth--
                    if (depth == 0) return Pair(s.substring(i + 1, j), j + 1)
                }
                j++
            }
            return Pair(s.substring(i + 1), n)
        }
        if (s[i] == '\\') {
            var j = i + 1
            while (j < n && isAsciiLetter(s[j])) j++
            if (j == i + 1) j = minOf(n, i + 2)
            return Pair(s.substring(i, j), j)
        }
        return Pair(s[i].toString(), i + 1)
    }

    private fun plain(arg: String): String =
        CMD.replace(arg) { m ->
            val k = m.groupValues[1]
            SYMBOLS[k] ?: RELATIONS[k] ?: GREEK[k] ?: k
        }.replace("{", "").replace("}", "")

    private fun convStr(s: String): AnnotatedString {
        val ctx = Ctx()
        conv(s, ctx, false)
        return ctx.b.toAnnotatedString()
    }

    private fun env(name: String, bodyIn: String, display: Boolean, ctx: Ctx) {
        var body = bodyIn
        var rows = ROW_SPLIT.split(body).filter { it.trim().isNotEmpty() }
        if (name == "array") {
            val trimmed = body.trim()
            val k = readGroup(trimmed, 0).second
            body = trimmed.substring(k)
            rows = ROW_SPLIT.split(body).filter { it.trim().isNotEmpty() }
        }
        val cells = rows.map { r -> CELL_SPLIT.split(r).map { convStr(it) } }
        if (cells.isEmpty()) return
        val brackets = MATRIX_BRACKETS[name]
        if (!display && brackets != null) {                     // inline matrix: (a b; c d)
            val lr = brackets.split("\u0001")
            ctx.b.append(lr[0])
            cells.forEachIndexed { ri, row ->
                if (ri > 0) ctx.b.append("; ")
                row.forEachIndexed { ci, cell ->
                    if (ci > 0) ctx.b.append(THIN)
                    ctx.b.append(cell)
                }
            }
            ctx.b.append(lr[1])
            return
        }
        val left: String
        val right: String
        val aligns: List<TextAlign>
        if (name == "cases") {
            left = "{"
            right = ""
            aligns = listOf(TextAlign.Start, TextAlign.Start)
        } else if (brackets != null) {
            val lr = brackets.split("\u0001")
            left = lr[0]
            right = lr[1]
            aligns = List(20) { TextAlign.Center }
        } else {                                                // align, gather, ...
            left = ""
            right = ""
            aligns = List(20) { if (it % 2 == 0) TextAlign.End else TextAlign.Start }
        }
        if (!display) {                                         // a table inside a nested group: keep it as plain rows
            cells.forEachIndexed { ri, row ->
                if (ri > 0) ctx.b.append("; ")
                row.forEachIndexed { ci, cell ->
                    if (ci > 0) ctx.b.append(THIN)
                    ctx.b.append(cell)
                }
            }
            return
        }
        ctx.flush()
        ctx.parts.add(MathPart.Table(cells, left, right, aligns))
    }

    private fun command(name: String, s: String, start: Int, ctx: Ctx, display: Boolean): Int {
        var i = start
        val n = s.length
        val b = ctx.b
        if (name in SKIP) {
            if (i < n && s[i] == '.') i++
            return i
        }
        when (name) {
            "frac", "dfrac", "tfrac", "cfrac" -> {
                val (a, i1) = readGroup(s, i)
                val (c, i2) = readGroup(s, i1)
                val vulgar = VULGAR[a.trim() + "/" + c.trim()]
                if (vulgar != null) {
                    b.append(vulgar)
                } else {
                    b.withStyle(SUP) { conv(a, ctx, false) }
                    b.append("⁄")
                    b.withStyle(SUB) { conv(c, ctx, false) }
                }
                return i2
            }
            "binom" -> {
                val (a, i1) = readGroup(s, i)
                val (c, i2) = readGroup(s, i1)
                b.append("(")
                b.withStyle(SUP) { conv(a, ctx, false) }
                b.withStyle(SUB) { conv(c, ctx, false) }
                b.append(")")
                return i2
            }
            "sqrt" -> {
                var idx = ""
                var j = i
                while (j < n && s[j] == ' ') j++
                if (j < n && s[j] == '[') {
                    val k = s.indexOf("]", j)
                    if (k != -1) {
                        idx = s.substring(j + 1, k)
                        i = k + 1
                    }
                }
                val (a, i1) = readGroup(s, i)
                val mark = when (idx.trim()) {
                    "" -> "√"
                    "3" -> "∛"
                    "4" -> "∜"
                    else -> null
                }
                if (mark != null) {
                    b.append(mark)
                } else {
                    b.withStyle(SUP) { conv(idx, ctx, false) }
                    b.append("√")
                }
                if (a.trim().length <= 1) {
                    conv(a, ctx, false)
                } else {
                    b.append("(")
                    conv(a, ctx, false)
                    b.append(")")
                }
                return i1
            }
            "text", "mathrm", "operatorname", "mbox", "textrm", "mathsf", "textit", "textnormal", "mathtt" -> {
                val (a, i1) = readGroup(s, i)
                b.append(plain(a))
                return i1
            }
            "mathbf", "boldsymbol", "textbf", "bm", "pmb" -> {
                val (a, i1) = readGroup(s, i)
                b.withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { conv(a, ctx, false) }
                return i1
            }
            "mathbb" -> {
                val (a, i1) = readGroup(s, i)
                b.append(a.trim().map { BLACKBOARD[it.toString()] ?: it.toString() }.joinToString(""))
                return i1
            }
            "mathcal", "mathscr", "mathfrak", "mathit", "mathbfit" -> {
                val (a, i1) = readGroup(s, i)
                conv(a, ctx, false)
                return i1
            }
            "overline" -> {
                val (a, i1) = readGroup(s, i)
                val body = convStr(a)
                // Compose has no overline: a combining overline after every character of the plain text
                b.append(body.text.map { if (it == ' ' || it == '\u2009') it.toString() else it.toString() + "\u0305" }.joinToString(""))
                return i1
            }
            "underline", "underbrace", "overbrace" -> {
                val (a, i1) = readGroup(s, i)
                b.withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { conv(a, ctx, false) }
                return i1
            }
            "quad" -> {
                b.append("\u2003")
                return i
            }
            "qquad" -> {
                b.append("\u2003\u2003")
                return i
            }
            "label", "tag", "ref", "eqref", "color", "textcolor", "phantom", "hphantom", "vphantom" -> {
                var k = readGroup(s, i).second
                if (name == "textcolor") k = readGroup(s, k).second
                return k
            }
            "begin" -> {
                val (envName, i1) = readGroup(s, i)
                val end = "\\end{" + envName + "}"
                val k = s.indexOf(end, i1)
                val body: String
                val next: Int
                if (k != -1) {
                    body = s.substring(i1, k)
                    next = k + end.length
                } else {
                    body = s.substring(i1)
                    next = n
                }
                env(envName.trim(), body, display, ctx)
                return next
            }
        }
        if (name in ACCENTS.keys) {
            val (a0, i1) = readGroup(s, i)
            val a = a0.trim()
            val acc = ACCENTS[name] ?: ""
            if (a.length == 1 && isAsciiLetter(a[0])) {
                b.withStyle(ITALIC) { append(a + acc) }
            } else if (a.startsWith("\\") && GREEK.containsKey(a.substring(1))) {
                b.append((GREEK[a.substring(1)] ?: "") + acc)
            } else {
                conv(a, ctx, false)
                b.append(acc)
            }
            return i1
        }
        if (name in FUNCS) {
            b.append(name + THIN)
            return i
        }
        GREEK[name]?.let {
            b.append(it)
            return i
        }
        RELATIONS[name]?.let {
            b.append(if (name == "mid") it else THIN + it + THIN)
            return i
        }
        SYMBOLS[name]?.let {
            b.append(it)
            return i
        }
        b.append("\\" + name)
        return i
    }

    private fun conv(s: String, ctx: Ctx, display: Boolean) {
        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            if (ch == '\\') {
                var j = i + 1
                if (j < n && isAsciiLetter(s[j])) {
                    while (j < n && isAsciiLetter(s[j])) j++
                    i = command(s.substring(i + 1, j), s, j, ctx, display)
                } else {
                    val sym = if (j < n) s[j].toString() else ""
                    ctx.b.append(ESCAPES[sym] ?: sym)
                    i = j + 1
                }
            } else if (ch == '^' || ch == '_') {
                val (arg, ni) = readGroup(s, i + 1)
                val a = arg.trim()
                if (ch == '^' && (a == "\\circ" || a == "∘" || a == "°")) {
                    ctx.b.append("°")
                } else if (ch == '^' && (a == "\\prime" || a == "'")) {
                    ctx.b.append("′")
                } else {
                    ctx.b.withStyle(if (ch == '^') SUP else SUB) { conv(arg, ctx, false) }
                }
                i = ni
            } else if (ch == '{') {
                val (arg, ni) = readGroup(s, i)
                conv(arg, ctx, false)
                i = ni
            } else if (isAsciiLetter(ch)) {
                var j = i
                while (j < n && isAsciiLetter(s[j])) j++
                ctx.b.withStyle(ITALIC) { append(s.substring(i, j)) }
                i = j
            } else if (ch == '=' || ch == '<' || ch == '>') {
                ctx.b.append(THIN + ch + THIN)
                i++
            } else if (ch == '+' || ch == '-') {
                ctx.b.append(THIN + (if (ch == '-') "−" else "+") + THIN)
                i++
            } else if (ch == '\'') {
                ctx.b.append("′")
                i++
            } else if (ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n') {
                i++
            } else {
                ctx.b.append(ch)
                i++
            }
        }
    }

    /** Display formula: text and tables (matrices, cases, aligned equations) side by side. */
    fun render(src: String, display: Boolean): List<MathPart> {
        val ctx = Ctx()
        conv(src.trim(), ctx, display)
        ctx.flush()
        return ctx.parts
    }

    /** Inline formula appended to a running text. */
    fun appendInline(b: AnnotatedString.Builder, src: String) {
        for (p in render(src, false)) {
            if (p is MathPart.Text) b.append(p.text)
        }
    }
}
