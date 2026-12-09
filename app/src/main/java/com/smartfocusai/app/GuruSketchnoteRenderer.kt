package com.smartfocusai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.io.File
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

internal data class SketchNoteSection(val title: String, val points: List<String>)
internal data class SketchNoteDocument(val title: String, val sections: List<SketchNoteSection>)

/** Parse the model's actual text, never inventing labels or silently substituting unrelated pictures. */
internal object GuruSketchnoteParser {
    private fun plain(raw: String): String = raw
        .replace(Regex("""!\[([^]]*)]\([^)]*\)"""), "$1")
        .replace(Regex("""\[([^]]+)]\([^)]*\)"""), "$1")
        .replace("**", "").replace("__", "").replace("`", "")
        .replace(Regex("""^\s*(?:[-*•]|\d+[.)])\s+"""), "")
        .trim()

    fun parse(markdown: String, topicHint: String): SketchNoteDocument {
        var title = ""
        var currentTitle = "Key ideas"
        val current = mutableListOf<String>()
        val sections = mutableListOf<SketchNoteSection>()
        var fenced = false
        fun flush() {
            if (current.isNotEmpty()) {
                sections.add(SketchNoteSection(currentTitle, current.toList()))
                current.clear()
            }
        }
        for (raw in markdown.replace("\r\n", "\n").lines()) {
            val line = raw.trim()
            if (line.startsWith("```")) { fenced = !fenced; continue }
            if (line.isBlank() || fenced) continue
            val heading = Regex("""^#{1,6}\s+(.+)$""").find(line)
            if (heading != null) {
                val label = plain(heading.groupValues[1])
                if (label.isEmpty()) continue
                if (title.isEmpty()) title = label
                flush()
                currentTitle = label
            } else {
                val cleaned = plain(line)
                if (cleaned.isNotEmpty() && !cleaned.startsWith("[WEB_IMAGE:")) current.add(cleaned)
            }
        }
        flush()
        if (title.isBlank()) title = plain(topicHint).ifBlank { "Study notes" }
        return SketchNoteDocument(title, sections)
    }
}

/**
 * Render real text with Android Canvas, not an image model. Pages stay at 720×720, are stored in
 * app-private files, and can be saved to Gallery or exported through the existing PDF action.
 */
internal object GuruSketchnoteRenderer {
    private const val SIZE = 720
    private val colors = intArrayOf(
        Color.rgb(38, 99, 184), Color.rgb(181, 56, 62), Color.rgb(11, 128, 98),
        Color.rgb(115, 70, 180), Color.rgb(189, 111, 13), Color.rgb(4, 122, 143)
    )
    private data class Card(val title: String, val lines: List<String>)

    private fun text(size: Float, color: Int, bold: Boolean = false): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun wrap(raw: String, paint: Paint, maxWidth: Float): List<String> {
        val lines = mutableListOf<String>()
        var current = ""
        for (word in raw.split(Regex("""\s+""")).filter { it.isNotEmpty() }) {
            val proposed = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(proposed) <= maxWidth) {
                current = proposed
                continue
            }
            if (current.isNotEmpty()) { lines.add(current); current = "" }
            var rest = word
            while (rest.isNotEmpty() && paint.measureText(rest) > maxWidth) {
                var count = paint.breakText(rest, true, maxWidth, null).coerceAtLeast(1)
                if (count < rest.length && Character.isHighSurrogate(rest[count - 1])) count--
                if (count <= 0) count = 1
                lines.add(rest.substring(0, count))
                rest = rest.substring(count)
            }
            current = rest
        }
        if (current.isNotBlank()) lines.add(current)
        return lines
    }

    private fun ellipsize(line: String, paint: Paint, maxWidth: Float): String {
        var result = line
        while (result.isNotEmpty() && paint.measureText("$result…") > maxWidth) {
            result = result.dropLast(if (result.length > 1 && Character.isLowSurrogate(result.last())) 2 else 1)
        }
        return "$result…"
    }

    private fun save(context: Context, bitmap: Bitmap): String {
        val dir = File(context.filesDir, "guru_ai_images").apply { mkdirs() }
        val file = File(dir, "notes_${UUID.randomUUID()}.png")
        try {
            file.outputStream().use { output -> check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) }
            return file.absolutePath
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    /** Return up to 12 pages; original full text remains visible/exportable in the chat. */
    fun render(
        context: Context,
        document: SketchNoteDocument,
        mindMap: Boolean,
        isCancelled: () -> Boolean = { false }
    ): List<String> {
        if (document.sections.isEmpty()) return emptyList()
        val saved = mutableListOf<String>()
        return try {
            val paths = if (mindMap) renderMindMaps(context, document, saved, isCancelled)
                else renderNotes(context, document, saved, isCancelled)
            if (isCancelled()) throw java.util.concurrent.CancellationException()
            paths
        } catch (e: Exception) {
            saved.forEach { runCatching { File(it).delete() } }
            if (e is java.util.concurrent.CancellationException) emptyList() else throw e
        }
    }

    private fun renderNotes(
        context: Context, doc: SketchNoteDocument, saved: MutableList<String>, isCancelled: () -> Boolean
    ): List<String> {
        val body = text(17f, Color.rgb(31, 41, 55))
        val cards = mutableListOf<Card>()
        for (section in doc.sections) {
            val lines = section.points.flatMap { wrap("• $it", body, 278f) }
            lines.chunked(8).forEachIndexed { i, chunk ->
                cards.add(Card(if (i == 0) section.title else "${section.title} (${i + 1})", chunk))
            }
        }
        val pages = cards.chunked(4).take(12)
        return pages.mapIndexed { pageIndex, page ->
            if (isCancelled()) throw java.util.concurrent.CancellationException()
            val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            try {
                val c = Canvas(bmp)
                c.drawColor(Color.rgb(255, 253, 247))
                val header = text(26f, Color.rgb(25, 39, 56), bold = true)
                val titleLines = wrap(doc.title, header, 610f)
                val title = titleLines.firstOrNull().orEmpty()
                c.drawText(if (titleLines.size > 1) ellipsize(title, header, 610f) else title, 30f, 44f, header)
                c.drawText("SKETCH NOTES  •  ${pageIndex + 1}/${pages.size}", 31f, 68f, text(13f, Color.rgb(100, 116, 139), true))
                page.forEachIndexed { i, card ->
                    val x = 28f + (i % 2) * 340f
                    val y = 92f + (i / 2) * 300f
                    val col = colors[(pageIndex * 4 + i) % colors.size]
                    val box = RectF(x, y, x + 324f, y + 280f)
                    c.drawRoundRect(box, 18f, 18f, Paint().apply { color = Color.WHITE })
                    c.drawRoundRect(box, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; style = Paint.Style.STROKE; strokeWidth = 2f })
                    c.drawRoundRect(RectF(x + 12f, y + 13f, x + 19f, y + 49f), 4f, 4f, Paint().apply { color = col })
                    val heading = text(18f, col, true)
                    val headingLines = wrap(card.title, heading, 275f)
                    headingLines.take(2).forEachIndexed { lineIndex, line ->
                        val shown = if (lineIndex == 1 && headingLines.size > 2) ellipsize(line, heading, 275f) else line
                        c.drawText(shown, x + 28f, y + 31f + lineIndex * 20f, heading)
                    }
                    card.lines.forEachIndexed { lineIndex, line ->
                        c.drawText(line, x + 19f, y + 76f + lineIndex * 23f, body)
                    }
                }
                save(context, bmp).also { saved.add(it) }
            } finally { bmp.recycle() }
        }
    }

    private fun renderMindMaps(
        context: Context, doc: SketchNoteDocument, saved: MutableList<String>, isCancelled: () -> Boolean
    ): List<String> {
        // If the answer has no headings, the actual ideas become branches rather than a
        // single generic "Key ideas" node. Otherwise include one brief point per branch.
        val nodes = if (doc.sections.size == 1 && doc.sections[0].title == "Key ideas") {
            doc.sections[0].points.map { SketchNoteSection(it, emptyList()) }
        } else doc.sections
        val pages = nodes.chunked(6).take(12)
        return pages.mapIndexed { pageIndex, nodes ->
            if (isCancelled()) throw java.util.concurrent.CancellationException()
            val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            try {
                val c = Canvas(bmp)
                c.drawColor(Color.rgb(255, 253, 247))
                val centerX = 360f; val centerY = 360f
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f }
                nodes.forEachIndexed { i, _ ->
                    val angle = Math.PI * 2.0 * i / nodes.size - Math.PI / 2.0
                    val x = centerX + 245f * cos(angle).toFloat()
                    val y = centerY + 225f * sin(angle).toFloat()
                    paint.color = colors[i % colors.size]
                    val branch = Path().apply { moveTo(centerX, centerY); lineTo(x, y) }
                    c.drawPath(branch, paint)
                }
                c.drawCircle(centerX, centerY, 83f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(230, 239, 254) })
                val centerText = text(19f, Color.rgb(29, 78, 150), true).apply { textAlign = Paint.Align.CENTER }
                val centerLines = wrap(doc.title, centerText, 145f)
                centerLines.take(4).forEachIndexed { i, line ->
                    val shown = if (i == 3 && centerLines.size > 4) ellipsize(line, centerText, 145f) else line
                    c.drawText(shown, centerX, centerY - 27f + i * 22f, centerText)
                }
                nodes.forEachIndexed { i, section ->
                    val angle = Math.PI * 2.0 * i / nodes.size - Math.PI / 2.0
                    val x = centerX + 245f * cos(angle).toFloat()
                    val y = centerY + 225f * sin(angle).toFloat()
                    val col = colors[i % colors.size]
                    val rect = RectF(x - 97f, y - 49f, x + 97f, y + 49f)
                    c.drawRoundRect(rect, 16f, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
                    c.drawRoundRect(rect, 16f, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; style = Paint.Style.STROKE; strokeWidth = 2.5f })
                    val labelPaint = text(16f, col, true).apply { textAlign = Paint.Align.CENTER }
                    val label = if (section.points.isNotEmpty()) "${section.title}: ${section.points.first()}" else section.title
                    val wrapped = wrap(label, labelPaint, 174f)
                    wrapped.take(3).forEachIndexed { lineIndex, line ->
                        val shown = if (lineIndex == 2 && wrapped.size > 3) ellipsize(line, labelPaint, 174f) else line
                        c.drawText(shown, x, y - 15f + lineIndex * 20f, labelPaint)
                    }
                }
                c.drawText("MIND MAP OVERVIEW  •  ${pageIndex + 1}/${pages.size}", 26f, 694f, text(13f, Color.rgb(100, 116, 139), true))
                save(context, bmp).also { saved.add(it) }
            } finally { bmp.recycle() }
        }
    }
}
