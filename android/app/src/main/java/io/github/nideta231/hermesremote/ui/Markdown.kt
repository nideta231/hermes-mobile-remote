package io.github.nideta231.hermesremote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One rendered block of an assistant message. */
sealed interface MdBlock {
    data class Text(val body: String) : MdBlock
    /** [lang] is the fence's info string ("kotlin" in ```kotlin), blank when none. */
    data class Code(val body: String, val lang: String = "") : MdBlock
    data class Table(val header: List<String>, val align: List<CellAlign>, val rows: List<List<String>>) : MdBlock
}

enum class CellAlign { Start, Center, End }

private val separatorCell = Regex("""^\s*:?-{1,}:?\s*$""")

private val fenceOpen = Regex("""^ {0,3}(`{3,}|~{3,})(.*)$""")
private val oneLineFence = Regex("""^ {0,3}```([^`]+)```\s*$""")

/**
 * Splits markdown into code fences, GitHub-style tables and plain text, in order.
 * Fences follow CommonMark: a fence of N backticks (or tildes) closes only on a line of at least
 * N of the same character, so a ````markdown block can hold ``` blocks inside it. An unclosed
 * fence (a reply still streaming) runs to the end.
 */
fun parseMarkdown(text: String): List<MdBlock> {
    val out = mutableListOf<MdBlock>()
    val lines = text.split('\n')
    val pending = mutableListOf<String>()
    fun flush() {
        if (pending.isNotEmpty()) splitTables(pending.joinToString("\n"), out)
        pending.clear()
    }
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val single = oneLineFence.find(line)
        if (single != null) {
            flush(); out += MdBlock.Code(single.groupValues[1].trim()); i++
            continue
        }
        val open = fenceOpen.find(line)
        // A backtick fence's info string may not contain a backtick (that is inline code).
        if (open == null || (open.groupValues[1][0] == '`' && '`' in open.groupValues[2])) {
            pending += line; i++
            continue
        }
        flush()
        val fence = open.groupValues[1]
        val lang = open.groupValues[2].trim().substringBefore(' ')
        val close = Regex("""^ {0,3}[${fence[0]}]{${fence.length},}\s*$""")
        val body = mutableListOf<String>()
        i++
        while (i < lines.size && !close.matches(lines[i])) body += lines[i++]
        i++  // the closing fence (past the end when unclosed)
        out += MdBlock.Code(body.joinToString("\n").trimEnd('\n'), lang)
    }
    flush()
    return out
}

private val structuralLine = Regex("""^\s*(#{1,6}\s|>|[-*+]\s|\d{1,9}[.)]\s|[-*_]{3,}\s*$|\|)""")

/**
 * Joins soft-wrapped lines of one paragraph or list item with a space, as markdown renders them,
 * so text hard-wrapped at 80-100 columns reflows to the screen instead of leaving ragged breaks.
 * Blank lines, headings, list items, quotes and table rows still start a new line.
 */
internal fun reflow(text: String): String {
    val out = StringBuilder()
    var prev: String? = null
    for (line in text.split('\n')) {
        val joins = prev != null && prev.isNotBlank() && line.isNotBlank() &&
            !structuralLine.containsMatchIn(line) && !prev.trimStart().startsWith('#') &&
            !prev.endsWith("  ") && !prev.endsWith('\\')
        if (prev != null) out.append(if (joins) ' ' else '\n')
        out.append(if (joins) line.trim() else line)
        prev = line
    }
    return out.toString()
}

private fun splitTables(text: String, out: MutableList<MdBlock>) {
    val lines = text.split('\n')
    val pending = StringBuilder()
    fun flush() {
        if (pending.isNotBlank()) out += MdBlock.Text(pending.toString().trim('\n'))
        pending.clear()
    }
    var i = 0
    while (i < lines.size) {
        val header = lines[i]
        val sep = lines.getOrNull(i + 1)
        val headerCells = if (header.contains('|')) splitRow(header) else null
        val sepCells = sep?.takeIf { it.contains('-') }
            ?.let { splitRow(it) }
            ?.takeIf { cells -> cells.isNotEmpty() && cells.all { separatorCell.matches(it) } }
        if (headerCells != null && sepCells != null && headerCells.size >= 2 && headerCells.size == sepCells.size) {
            flush()
            val cols = headerCells.size
            val rows = mutableListOf<List<String>>()
            var j = i + 2
            // GFM: the body runs until a blank line or the start of another block; pipes are optional.
            while (j < lines.size && lines[j].isNotBlank() && !startsBlock(lines[j])) {
                val cells = splitRow(lines[j])
                rows += List(cols) { cells.getOrElse(it) { "" } }
                j++
            }
            val align = sepCells.map {
                val t = it.trim()
                when {
                    t.startsWith(':') && t.endsWith(':') -> CellAlign.Center
                    t.endsWith(':') -> CellAlign.End
                    else -> CellAlign.Start
                }
            }
            out += MdBlock.Table(headerCells, align, rows)
            i = j
        } else {
            if (pending.isNotEmpty()) pending.append('\n')
            pending.append(header)
            i++
        }
    }
    flush()
}

private val blockStart = Regex("""^\s{0,3}(#{1,6}\s|>|[-*_]{3,}\s*$|```|~~~)""")

/** A line that opens a heading, quote, rule or fence, which ends a table body. */
private fun startsBlock(line: String) = blockStart.containsMatchIn(line)

/** Cells of one table row; leading/trailing pipes are optional and `\|` stays a literal pipe. */
internal fun splitRow(line: String): List<String> {
    var s = line.trim()
    if (s.startsWith('|')) s = s.substring(1)
    if (s.endsWith('|') && !s.endsWith("\\|")) s = s.dropLast(1)
    val cells = mutableListOf<String>()
    val cur = StringBuilder()
    var i = 0
    var inCode = false
    while (i < s.length) {
        val c = s[i]
        when {
            c == '\\' && s.getOrNull(i + 1) == '|' -> { cur.append('|'); i++ }
            c == '`' -> { inCode = !inCode; cur.append(c) }
            c == '|' && !inCode -> { cells += cur.toString().trim(); cur.clear() }
            else -> cur.append(c)
        }
        i++
    }
    cells += cur.toString().trim()
    return cells
}

/** Longest text a chat item renders; the copy action still has the full text. */
const val MAX_DISPLAY_CHARS = 24_000

/** Longest single line rendered unwrapped; past that, Compose can't measure the width (crash). */
const val MAX_LINE_CHARS = 1_000

/** [text] cut to [MAX_DISPLAY_CHARS] with a note, so one giant message cannot freeze the list. */
fun clipForDisplay(text: String, max: Int = MAX_DISPLAY_CHARS): String =
    if (text.length <= max) text
    else text.substring(0, max).substringBeforeLast('\n', text.substring(0, max)) +
        "\n\n… (${text.length - max} more characters, use Copy to get all of it)"

/** Clipped like [clipForDisplay], and every line cut to [MAX_LINE_CHARS], for unwrapped monospace text. */
fun displaySafe(text: String): String = clipForDisplay(text).split('\n').joinToString("\n") {
    if (it.length <= MAX_LINE_CHARS) it else it.substring(0, MAX_LINE_CHARS) + " … (+${it.length - MAX_LINE_CHARS})"
}

/** Parsed replies, so a long one scrolling back into view is not parsed again on the main thread. */
private val parsed = object : LinkedHashMap<String, List<MdBlock>>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<MdBlock>>) = size > 64
}

internal fun parseCached(text: String): List<MdBlock> =
    synchronized(parsed) { parsed[text] } ?: parseMarkdown(text).also { synchronized(parsed) { parsed[text] = it } }

/** Minimal markdown: fenced code, tables, headings, bullets, **bold**, *italic*, `code`. */
@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { parseCached(text) }
    var link by remember { mutableStateOf<String?>(null) }
    val onLink: (String) -> Unit = { link = it }
    link?.let { LinkSheet(it) { link = null } }
    SelectionContainer(modifier) {
        Column {
            blocks.forEach { block ->
                when (block) {
                    is MdBlock.Code -> CodeBlock(block)
                    is MdBlock.Table -> MarkdownTable(block, onLink)
                    is MdBlock.Text -> if (block.body.isNotBlank()) {
                        Text(remember(block.body) { inline(reflow(block.body), onLink) }, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp))
                    }
                }
            }
        }
    }
}

/** A fenced code block with its language and a copy button on top, like GitHub and the desktop app. */
@Composable
private fun CodeBlock(block: MdBlock.Code) {
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.padding(vertical = 4.dp).fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(block.lang.ifBlank { "code" }, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            // Outside the selection: copying the code must not pull the button's label along.
            DisableSelection { CopyButton(block.body, size = 13.dp) }
        }
        Text(
            remember(block.body) { displaySafe(block.body) },
            fontFamily = FontFamily.Monospace,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            softWrap = false,
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
        )
    }
}

/**
 * A table column's width in dp: the widest cell on one line, capped at [maxDp] so a long sentence
 * wraps, but never narrower than the longest single word (up to [hardMaxDp]) so "Workspace" is
 * never broken into "Workspac / e". Widths are measured with the real font, so a larger system
 * font size grows the column instead of splitting words.
 */
internal fun columnWidth(naturalDp: Float, longestWordDp: Float, minDp: Float = 56f, maxDp: Float = 240f, hardMaxDp: Float = 320f): Float =
    maxOf(naturalDp.coerceIn(minDp, maxDp), minOf(longestWordDp, hardMaxDp))

private val TABLE_CELL_PAD_H = 9.dp

@Composable
private fun tableCellStyle() = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp)

@Composable
private fun MarkdownTable(table: MdBlock.Table, onLink: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = tableCellStyle()
    val widths = remember(table, density, style) {
        fun widthDp(text: AnnotatedString, header: Boolean): Float = with(density) {
            measurer.measure(text, style.copy(fontWeight = if (header) FontWeight.SemiBold else null), softWrap = false, maxLines = 1)
                .size.width.toDp().value
        }
        table.header.indices.map { c ->
            val cells = listOf(true to table.header[c]) + table.rows.map { false to it.getOrElse(c) { "" } }
            var natural = 0f
            var word = 0f
            for ((header, cell) in cells) {
                val shown = inline(cell)
                natural = maxOf(natural, widthDp(shown, header))
                // The two longest words by letters are enough to find the widest one.
                shown.text.split(Regex("\\s+")).sortedByDescending { it.length }.take(2)
                    .forEach { word = maxOf(word, widthDp(AnnotatedString(it), header)) }
            }
            val pad = TABLE_CELL_PAD_H.value * 2 + 1f  // +1: rounding never wraps the widest cell
            columnWidth(natural + pad, word + pad).dp
        }
    }
    val shape = RoundedCornerShape(8.dp)
    // Wide tables scroll sideways inside the bubble instead of squeezing every column to a letter.
    Box(
        Modifier
            .padding(vertical = 6.dp)
            .clip(shape)
            .border(1.dp, colors.outline, shape)
            .horizontalScroll(rememberScrollState()),
    ) {
        Column {
            TableRow(table.header, table.align, widths, header = true, onLink = onLink)
            table.rows.forEachIndexed { r, row ->
                Box(Modifier.width(widths.fold(0.dp) { a, b -> a + b }).height(1.dp).background(colors.outline))
                TableRow(row, table.align, widths, header = false, striped = r % 2 == 1, onLink = onLink)
            }
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, align: List<CellAlign>, widths: List<androidx.compose.ui.unit.Dp>, header: Boolean, striped: Boolean = false, onLink: (String) -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    val bg = when {
        header -> colors.surfaceContainerHighest
        striped -> colors.surfaceContainer
        else -> Color.Transparent
    }
    Row(Modifier.height(IntrinsicSize.Min).background(bg)) {
        cells.forEachIndexed { c, cell ->
            if (c > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(colors.outline))
            Text(
                inline(cell, onLink),
                style = tableCellStyle(),
                fontWeight = if (header) FontWeight.SemiBold else null,
                textAlign = when (align.getOrNull(c)) {
                    CellAlign.Center -> TextAlign.Center
                    CellAlign.End -> TextAlign.End
                    else -> TextAlign.Start
                },
                modifier = Modifier.width(widths[c]).padding(horizontal = TABLE_CELL_PAD_H, vertical = 7.dp),
            )
        }
    }
}

private val inlineRe = Regex("""\*\*(.+?)\*\*|`([^`]+)`|\[([^\]]+)\]\(([^)\s]+)\)|(?<![*\w])\*(?!\s)(.+?)(?<!\s)\*(?![*\w])|(?<![\w/@.])(@[A-Za-z0-9](?:[A-Za-z0-9-]{0,38}))(?![\w-])|(https?://[^\s<>()\[\]`*]+[^\s<>()\[\]`*.,;:!?'"])""")

/** A tagged GitHub user (@name): credited contributors stand out in the changelog. */
private val mentionStyle = SpanStyle(fontWeight = FontWeight.Bold, color = Color(0xFF3DAEE9), background = Color(0x1F3DAEE9))

private fun inline(src: String, onLink: (String) -> Unit = {}): AnnotatedString = buildAnnotatedString {
    src.lines().forEachIndexed { li, raw ->
        if (li > 0) append('\n')
        var line = raw
        val heading = Regex("^#{1,6}\\s+").find(line)
        if (heading != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp)) { appendInline(line.substring(heading.range.last + 1), onLink) }
            return@forEachIndexed
        }
        if (Regex("^\\s{0,3}([-*_])\\s*(\\1\\s*){2,}$").matches(line)) {
            withStyle(SpanStyle(color = Color(0x80808080))) { append("────────────") }
            return@forEachIndexed
        }
        Regex("^\\s*>\\s?").find(line)?.let { m ->
            withStyle(SpanStyle(color = Color(0x80808080))) { append("▎ ") }
            withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(line.substring(m.range.last + 1), onLink) }
            return@forEachIndexed
        }
        Regex("^(\\s*)[-*+]\\s+").find(line)?.let { m ->
            append(m.groupValues[1] + "•  ")
            line = line.substring(m.range.last + 1)
        }
        appendInline(line, onLink)
    }
}

private val linkStyle = TextLinkStyles(SpanStyle(color = Color(0xFF3DAEE9), textDecoration = TextDecoration.Underline))
private val mentionLinkStyle = TextLinkStyles(mentionStyle)

/** A tappable span: the tap asks [onLink] what to do with [url] (open or copy). */
private fun AnnotatedString.Builder.link(url: String, text: String, styles: TextLinkStyles, onLink: (String) -> Unit) {
    withLink(LinkAnnotation.Clickable(url, styles) { onLink(url) }) { append(text) }
}

private fun AnnotatedString.Builder.appendInline(s: String, onLink: (String) -> Unit = {}) {
    var i = 0
    for (m in inlineRe.findAll(s)) {
        append(s.substring(i, m.range.first))
        when {
            m.groups[1] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendInline(m.groupValues[1], onLink) }
            m.groups[6] != null -> link(githubProfile(m.groupValues[6]), m.groupValues[6], mentionLinkStyle, onLink)
            m.groups[7] != null -> link(m.groupValues[7], m.groupValues[7], linkStyle, onLink)
            m.groups[2] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0x33808080), fontSize = 13.sp)) { append(m.groupValues[2]) }
            m.groups[3] != null -> {
                val target = m.groupValues[4]
                if (target.startsWith("http://") || target.startsWith("https://")) link(target, m.groupValues[3], linkStyle, onLink)
                else withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append(m.groupValues[3]) }
            }
            m.groups[5] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(m.groupValues[5]) }
            else -> append(m.value)
        }
        i = m.range.last + 1
    }
    append(s.substring(i))
}

/** "@LastNyx" -> its GitHub profile. */
internal fun githubProfile(mention: String) = "https://github.com/" + mention.removePrefix("@")

/** Plain text with its links and @mentions tappable (user bubbles, which are not markdown). */
fun linkified(text: String, onLink: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    var i = 0
    for (m in plainLinkRe.findAll(text)) {
        append(text.substring(i, m.range.first))
        if (m.value.startsWith("@")) link(githubProfile(m.value), m.value, mentionLinkStyle, onLink)
        else link(m.value, m.value, linkStyle, onLink)
        i = m.range.last + 1
    }
    append(text.substring(i))
}

private val plainLinkRe = Regex("""https?://[^\s<>()\[\]`]+[^\s<>()\[\]`.,;:!?'"]|(?<![\w/@.])@[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})(?![\w-])""")

/** What a tapped link offers: open it in the browser, or copy it. */
@Composable
fun LinkSheet(url: String, onDismiss: () -> Unit) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    androidx.compose.material3.AlertDialog(onDismissRequest = onDismiss,
        title = { Text(if (url.startsWith("https://github.com/") && url.count { it == '/' } == 3) "@" + url.substringAfterLast('/') else "Link") },
        text = { Text(url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { runCatching { uri.openUri(url) }; onDismiss() }) { Text("Open") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { clipboard.setText(AnnotatedString(url)); onDismiss() }) { Text("Copy") }
        })
}
