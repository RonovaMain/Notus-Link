package dev.ronova.notus.link.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ronova.notus.link.R

// ---- parsing ---------------------------------------------------------------------------------------
sealed interface Block {
    data class Para(val text: String) : Block
    data class Heading(val level: Int, val text: String) : Block
    data class Code(val lang: String, val code: String) : Block
    data class ListItems(val items: List<Item>) : Block
    data class Quote(val text: String) : Block
    data class Table(val rows: List<List<String>>) : Block
    data class Math(val src: String) : Block
    data object Rule : Block
}

data class Item(val indent: Int, val marker: String, val text: String)

private const val DD = "\$\$"
private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
private val RULE = Regex("^(-{3,}|\\*{3,}|_{3,})$")
private val LIST = Regex("^(\\s*)([-*+]|\\d+[.)])\\s+(.*)$")
// the same rules as the desktop app: $x$ must not touch spaces, and "$5 and $6" is not a formula
private val INLINE_MATH = Regex("""\\\((.+?)\\\)|(?<![\\$\w])\$(?![\s$])([^$\n]+?)(?<![\s\\])\$(?![\d$])""")
private val TABLE_SEP = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")

private fun startsSpecial(line: String): Boolean {
    val t = line.trim()
    return t.startsWith("```") || t.startsWith(DD) || t.startsWith("\\[") || HEADING.matches(t) || RULE.matches(t) || LIST.matches(line) || t.startsWith(">") || t.startsWith("|")
}

fun parseBlocks(src: String): List<Block> {
    val lines = src.replace("\r\n", "\n").split("\n")
    val out = ArrayList<Block>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val t = line.trim()
        when {
            t.isEmpty() -> i++
            t.startsWith("```") -> {
                val lang = t.removePrefix("```").trim()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(lines[i])
                    i++
                }
                i++                                           // closing fence (a half-streamed block simply ends)
                out.add(Block.Code(lang, code.toString()))
            }
            t.startsWith(DD) || t.startsWith("\\[") -> {
                // display formula: $$ ... $$ or \[ ... \], on one line or over several
                val open = if (t.startsWith(DD)) DD else "\\["
                val close = if (open == DD) DD else "\\]"
                val rest = t.removePrefix(open)
                val buf = StringBuilder()
                var tail = ""
                var closed = false
                var j = i
                if (rest.contains(close)) {
                    buf.append(rest.substringBefore(close))
                    tail = rest.substringAfter(close)
                    closed = true
                } else {
                    buf.append(rest)
                    j = i + 1
                    while (j < lines.size) {
                        val l = lines[j]
                        if (l.contains(close)) {
                            buf.append('\n').append(l.substringBefore(close))
                            tail = l.substringAfter(close)
                            closed = true
                            break
                        }
                        buf.append('\n').append(l)
                        j++
                    }
                }
                if (closed) {
                    out.add(Block.Math(buf.toString().trim()))
                    if (tail.isNotBlank()) out.add(Block.Para(tail.trim()))
                    i = j + 1
                } else {                                      // still streaming: show the raw text until the formula is closed
                    out.add(Block.Para(lines.subList(i, lines.size).joinToString("\n")))
                    i = lines.size
                }
            }
            HEADING.matches(t) -> {
                val m = HEADING.find(t)!!
                out.add(Block.Heading(m.groupValues[1].length, m.groupValues[2].trim()))
                i++
            }
            RULE.matches(t) -> {
                out.add(Block.Rule)
                i++
            }
            LIST.matches(line) -> {
                val items = ArrayList<Item>()
                while (i < lines.size) {
                    val m = LIST.find(lines[i]) ?: break
                    items.add(Item(m.groupValues[1].length / 2, m.groupValues[2], m.groupValues[3]))
                    i++
                }
                out.add(Block.ListItems(items))
            }
            t.startsWith(">") -> {
                val sb = StringBuilder()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(lines[i].trim().removePrefix(">").trim())
                    i++
                }
                out.add(Block.Quote(sb.toString()))
            }
            t.startsWith("|") && i + 1 < lines.size && TABLE_SEP.matches(lines[i + 1]) -> {
                val rows = ArrayList<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    if (!TABLE_SEP.matches(lines[i])) {
                        rows.add(lines[i].trim().trim('|').split("|").map { it.trim() })
                    }
                    i++
                }
                out.add(Block.Table(rows))
            }
            else -> {
                val sb = StringBuilder(line)
                i++
                while (i < lines.size && lines[i].trim().isNotEmpty() && !startsSpecial(lines[i])) {
                    sb.append('\n').append(lines[i])
                    i++
                }
                out.add(Block.Para(sb.toString()))
            }
        }
    }
    return out
}

// ---- inline styles: `code`, **bold**, *italic*, ~~strike~~, [link](url) -------------------------
private class InlineColors(val codeBg: Color, val codeFg: Color, val link: Color)

private fun AnnotatedString.Builder.appendInline(s: String, st: InlineColors) {
    val plain = StringBuilder()
    fun flush() {
        if (plain.isNotEmpty()) {
            append(plain.toString())
            plain.setLength(0)
        }
    }
    var i = 0
    while (i < s.length) {
        val ch = s[i]
        if (ch == '$' || (ch == '\\' && i + 1 < s.length && s[i + 1] == '(')) {
            val m = INLINE_MATH.matchAt(s, i)
            if (m != null) {
                flush()
                val src = m.groupValues[1].ifEmpty { m.groupValues[2] }
                withStyle(SpanStyle(fontFamily = FontFamily.Serif)) { MathText.appendInline(this, src) }
                i = m.range.last + 1
                continue
            }
        }
        if (ch == '\\' && i + 1 < s.length && "\\`*_{}[]()#+-.!|~>".indexOf(s[i + 1]) >= 0) {
            plain.append(s[i + 1])
            i += 2
            continue
        }
        if (ch == '`') {
            val end = s.indexOf('`', i + 1)
            if (end > i) {
                flush()
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = st.codeBg, color = st.codeFg)) { append(s.substring(i + 1, end)) }
                i = end + 1
                continue
            }
        }
        if (s.startsWith("**", i)) {
            val end = s.indexOf("**", i + 2)
            if (end > i + 2) {
                flush()
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendInline(s.substring(i + 2, end), st) }
                i = end + 2
                continue
            }
        }
        if (s.startsWith("~~", i)) {
            val end = s.indexOf("~~", i + 2)
            if (end > i + 2) {
                flush()
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { appendInline(s.substring(i + 2, end), st) }
                i = end + 2
                continue
            }
        }
        if (ch == '*' && i + 1 < s.length && s[i + 1] != ' ' && s[i + 1] != '*') {
            val end = s.indexOf('*', i + 1)
            if (end > i + 1) {
                flush()
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(s.substring(i + 1, end), st) }
                i = end + 1
                continue
            }
        }
        if (ch == '[') {
            val mid = s.indexOf("](", i)
            if (mid > i) {
                val close = s.indexOf(')', mid + 2)
                if (close > mid) {
                    flush()
                    withStyle(SpanStyle(color = st.link, textDecoration = TextDecoration.Underline)) { append(s.substring(i + 1, mid)) }
                    i = close + 1
                    continue
                }
            }
        }
        plain.append(ch)
        i++
    }
    flush()
}

// ---- composables -----------------------------------------------------------------------------------
@Composable
fun Markdown(text: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val accent = LocalAccent.current.accent
    val blocks = remember(text) { parseBlocks(text) }
    val colors = remember(p, accent) { InlineColors(p.inlineBg, p.codeFg, accent) }
    val body = MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (b in blocks) {
            when (b) {
                is Block.Para -> Text(buildAnnotatedString { appendInline(b.text, colors) }, style = body)
                is Block.Heading -> Text(
                    buildAnnotatedString { appendInline(b.text, colors) },
                    style = when (b.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        else -> MaterialTheme.typography.titleMedium
                    },
                    fontWeight = FontWeight.Bold,
                )
                is Block.Code -> CodeBlock(b.lang, b.code)
                is Block.Math -> DisplayMath(b.src)
                is Block.ListItems -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (item in b.items) {
                        Row(Modifier.padding(start = (item.indent * 16).dp)) {
                            Text(if (item.marker.first().isDigit()) item.marker else "•", style = body, modifier = Modifier.width(24.dp))
                            Text(buildAnnotatedString { appendInline(item.text, colors) }, style = body)
                        }
                    }
                }
                is Block.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(accent, RoundedCornerShape(2.dp)))
                    Text(
                        buildAnnotatedString { appendInline(b.text, colors) },
                        style = body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
                is Block.Table -> Column(Modifier.horizontalScroll(rememberScrollState())) {
                    b.rows.forEachIndexed { r, row ->
                        Row {
                            for (cell in row) {
                                Text(
                                    buildAnnotatedString { appendInline(cell, colors) },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (r == 0) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier
                                        .width(150.dp)
                                        .border(BorderStroke(0.5.dp, p.border))
                                        .background(if (r == 0) p.surface2 else Color.Transparent)
                                        .padding(6.dp),
                                )
                            }
                        }
                    }
                }
                Block.Rule -> Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))
            }
        }
    }
}

@Composable
fun CodeBlock(lang: String, code: String) {
    val p = LocalPalette.current
    val clipboard = LocalClipboardManager.current
    Surface(
        color = p.codeBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, p.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(p.surface2).padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(lang.ifEmpty { "code" }, style = MaterialTheme.typography.labelMedium, color = p.muted)
                TextButton(onClick = { clipboard.setText(AnnotatedString(code)) }) {
                    Text(stringResource(R.string.copy), style = MaterialTheme.typography.labelMedium)
                }
            }
            Text(
                code,
                color = p.codeFg,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                softWrap = false,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(12.dp),
            )
        }
    }
}

// ---- display math ------------------------------------------------------------------------------------
@Composable
fun DisplayMath(src: String) {
    val parts = remember(src) { MathText.render(src, true) }
    val style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Serif, fontSize = 19.sp, lineHeight = 28.sp)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            for (p in parts) {
                when (p) {
                    is MathPart.Text -> Text(p.text, style = style)
                    is MathPart.Table -> MathTable(p, style)
                }
            }
        }
    }
}

/** Matrices, cases and aligned equations: column by column, so the cells of a column line up. */
@Composable
private fun MathTable(t: MathPart.Table, style: androidx.compose.ui.text.TextStyle) {
    val columns = t.rows.maxOfOrNull { it.size } ?: 0
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (t.left.isNotEmpty()) Text(t.left, style = style.copy(fontSize = 38.sp, lineHeight = 44.sp))
        for (k in 0 until columns) {
            Column(Modifier.padding(horizontal = 8.dp), horizontalAlignment = when (t.aligns.getOrNull(k)) {
                androidx.compose.ui.text.style.TextAlign.End -> Alignment.End
                androidx.compose.ui.text.style.TextAlign.Center -> Alignment.CenterHorizontally
                else -> Alignment.Start
            }) {
                for (row in t.rows) Text(row.getOrNull(k) ?: AnnotatedString(""), style = style)
            }
        }
        if (t.right.isNotEmpty()) Text(t.right, style = style.copy(fontSize = 38.sp, lineHeight = 44.sp))
    }
}
