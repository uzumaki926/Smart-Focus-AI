package com.smartfocusai.app

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class StudySlideSpec(
    val title: String,
    val bullets: List<String>
)

/**
 * Splits Markdown study answers into clean structured presentation slides and generates a valid
 * OpenXML `.pptx` file (16:9 widescreen, dark theme) that opens directly inside **Google Slides**,
 * PowerPoint, and WPS — even completely offline without OAuth setup!
 */
object GuruSlidesGenerator {

    private const val MAX_SLIDES = 14
    private const val MAX_BULLETS_PER_SLIDE = 6

    internal fun buildSlideSpecs(deckTitle: String, markdownBody: String): List<StudySlideSpec> {
        val cleanTitle = GuruMathAndMarkdown.stripInlineMarkdown(deckTitle)
            .ifBlank { "Smart Focus Study Deck" }
            .take(80)
        val blocks = GuruMathAndMarkdown.parseBlocks(markdownBody)
        val slides = mutableListOf<StudySlideSpec>()

        var currentTitle = cleanTitle
        val currentBullets = mutableListOf<String>()

        fun flushSlide() {
            if (currentBullets.isEmpty()) return
            currentBullets.chunked(MAX_BULLETS_PER_SLIDE).forEachIndexed { chunkIdx, chunk ->
                // Non-local return would exit flushSlide() itself and skip the clear() below,
                // leaving stale bullets behind — skip only this remaining chunk instead.
                if (slides.size >= MAX_SLIDES - 1) return@forEachIndexed
                val t = if (chunkIdx == 0) currentTitle else "$currentTitle (cont.)"
                slides.add(StudySlideSpec(title = t.take(85), bullets = chunk))
            }
            currentBullets.clear()
        }

        blocks.forEach { block ->
            when (block) {
                is GuruMdBlock.Heading -> {
                    flushSlide()
                    currentTitle = GuruMathAndMarkdown.stripInlineMarkdown(block.text).ifBlank { cleanTitle }
                }
                is GuruMdBlock.Paragraph -> {
                    val clean = GuruMathAndMarkdown.stripInlineMarkdown(block.text)
                    clean.split(Regex("(?<=[.!?।])\\s+"))
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .forEach { currentBullets.add(it.take(190)) }
                }
                is GuruMdBlock.BulletItem -> {
                    currentBullets.add(GuruMathAndMarkdown.stripInlineMarkdown(block.text).take(190))
                }
                is GuruMdBlock.NumberedItem -> {
                    currentBullets.add("${block.number} ${GuruMathAndMarkdown.stripInlineMarkdown(block.text)}".take(190))
                }
                is GuruMdBlock.MathBlock -> {
                    block.formattedLines.forEach { currentBullets.add("Formula: ${it.take(160)}") }
                }
                is GuruMdBlock.BlockQuote -> {
                    currentBullets.add(GuruMathAndMarkdown.stripInlineMarkdown(block.text).take(190))
                }
                is GuruMdBlock.Table -> {
                    if (block.headers.isNotEmpty()) {
                        currentBullets.add(block.headers.joinToString(" | ") { GuruMathAndMarkdown.stripInlineMarkdown(it) }.take(180))
                    }
                    block.rows.take(5).forEach { r ->
                        currentBullets.add(r.joinToString(" | ") { GuruMathAndMarkdown.stripInlineMarkdown(it) }.take(180))
                    }
                }
                is GuruMdBlock.CodeBlock -> {
                    currentBullets.add(block.code.lines().take(3).joinToString(" ; ").take(180))
                }
                GuruMdBlock.Divider -> flushSlide()
            }
        }
        flushSlide()

        val titleSlide = StudySlideSpec(
            title = cleanTitle,
            bullets = listOf(
                "Smart Focus AI · Study Presentation",
                "${slides.size.coerceAtLeast(1)} concise revision slide${if (slides.size == 1) "" else "s"}"
            )
        )
        return if (slides.isEmpty()) {
            listOf(
                titleSlide,
                StudySlideSpec(cleanTitle, listOf(GuruMathAndMarkdown.toCleanPlainText(markdownBody).take(300)))
            )
        } else {
            listOf(titleSlide) + slides
        }
    }

    fun createPptxFile(context: Context, deckTitle: String, markdownBody: String): Result<File> {
        var partialFile: File? = null
        return try {
            val slides = buildSlideSpecs(deckTitle, markdownBody)
            val dir = File(context.applicationContext.filesDir, "guru_exports")
            if (!dir.exists()) dir.mkdirs()
            val fileName = "${sanitizeExportFileName(deckTitle, "Study_Slides")}_${java.util.UUID.randomUUID()}.pptx"
            val outFile = File(dir, fileName)
            partialFile = outFile
            writePptxZip(outFile, slides)
            Result.success(outFile)
        } catch (e: Exception) {
            partialFile?.let { runCatching { it.delete() } }
            Result.failure(Exception("Slides creation failed: ${e.message ?: "Unknown error"}"))
        }
    }

    internal fun writePptxZip(outFile: File, slides: List<StudySlideSpec>) {
        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            fun addXml(path: String, xml: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            addXml("[Content_Types].xml", contentTypesXml(slides.size))
            addXml("_rels/.rels", rootRelsXml())
            addXml("ppt/presentation.xml", presentationXml(slides.size))
            addXml("ppt/_rels/presentation.xml.rels", presentationRelsXml(slides.size))
            addXml("ppt/theme/theme1.xml", themeXml())
            addXml("ppt/slideMasters/slideMaster1.xml", slideMasterXml())
            addXml("ppt/slideMasters/_rels/slideMaster1.xml.rels", slideMasterRelsXml())
            addXml("ppt/slideLayouts/slideLayout1.xml", slideLayoutXml())
            addXml("ppt/slideLayouts/_rels/slideLayout1.xml.rels", slideLayoutRelsXml())

            slides.forEachIndexed { idx, spec ->
                val num = idx + 1
                addXml("ppt/slides/slide$num.xml", slideXml(spec, isTitleSlide = idx == 0, slideIndex = num, totalSlides = slides.size))
                addXml("ppt/slides/_rels/slide$num.xml.rels", slideRelsXml())
            }
        }
    }

    private fun xmlEscape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
        .filter { it == '\n' || it == '\r' || it == '\t' || it.code >= 0x20 }

    private fun contentTypesXml(slideCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>""")
        append("""<Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>""")
        append("""<Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>""")
        append("""<Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>""")
        for (i in 1..slideCount) {
            append("""<Override PartName="/ppt/slides/slide$i.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""")
        }
        append("""</Types>""")
    }

    private fun rootRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>""" +
            """</Relationships>"""

    private fun presentationXml(slideCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""")
        append("""<p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst>""")
        append("""<p:sldIdLst>""")
        for (i in 1..slideCount) {
            append("""<p:sldId id="${255 + i}" r:id="rId${i + 1}"/>""")
        }
        append("""</p:sldIdLst>""")
        append("""<p:sldSz cx="12192000" cy="6858000"/>""") // 16:9 widescreen
        append("""<p:notesSz cx="6858000" cy="9144000"/>""")
        append("""</p:presentation>""")
    }

    private fun presentationRelsXml(slideCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>""")
        for (i in 1..slideCount) {
            append("""<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$i.xml"/>""")
        }
        append("""</Relationships>""")
    }

    private fun slideMasterXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""" +
            """<p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val="0B1220"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>""" +
            """<p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>""" +
            """<p:clrMap bg1="dk1" tx1="lt1" bg2="dk2" tx2="lt2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>""" +
            """<p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>""" +
            """</p:sldMaster>"""

    private fun slideMasterRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>""" +
            """</Relationships>"""

    private fun slideLayoutXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank" preserve="1">""" +
            """<p:cSld name="Blank"><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>""" +
            """<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>""" +
            """</p:sldLayout>"""

    private fun slideLayoutRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>""" +
            """</Relationships>"""

    private fun slideRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>""" +
            """</Relationships>"""

    private fun themeXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="SmartFocusDark">""" +
            """<a:themeElements><a:clrScheme name="SmartFocus">""" +
            """<a:dk1><a:srgbClr val="0B1220"/></a:dk1><a:lt1><a:srgbClr val="F8FAFC"/></a:lt1>""" +
            """<a:dk2><a:srgbClr val="1E293B"/></a:dk2><a:lt2><a:srgbClr val="CBD5E1"/></a:lt2>""" +
            """<a:accent1><a:srgbClr val="22D3EE"/></a:accent1><a:accent2><a:srgbClr val="8B5CF6"/></a:accent2>""" +
            """<a:accent3><a:srgbClr val="10B981"/></a:accent3><a:accent4><a:srgbClr val="F59E0B"/></a:accent4>""" +
            """<a:accent5><a:srgbClr val="F43F5E"/></a:accent5><a:accent6><a:srgbClr val="3B82F6"/></a:accent6>""" +
            """<a:hlink><a:srgbClr val="38BDF8"/></a:hlink><a:folHlink><a:srgbClr val="A78BFA"/></a:folHlink>""" +
            """</a:clrScheme>""" +
            """<a:fontScheme name="Clean"><a:majorFont><a:latin typeface="Calibri"/></a:majorFont><a:minorFont><a:latin typeface="Calibri"/></a:minorFont></a:fontScheme>""" +
            """<a:fmtScheme name="Basic"><a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst><a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst><a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst><a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst></a:fmtScheme>""" +
            """</a:themeElements></a:theme>"""

    private fun slideXml(spec: StudySlideSpec, isTitleSlide: Boolean, slideIndex: Int, totalSlides: Int): String {
        val titleY = if (isTitleSlide) 2250000L else 520000L
        val titleH = if (isTitleSlide) 1500000L else 920000L
        val titleSz = if (isTitleSlide) 3800 else 2800
        val bodyY = if (isTitleSlide) 3900000L else 1720000L
        val bodyH = if (isTitleSlide) 1400000L else 4350000L
        val bulletSz = if (isTitleSlide) 1900 else 1850
        val align = if (isTitleSlide) "ctr" else "l"

        val bodyParagraphs = buildString {
            spec.bullets.forEach { b ->
                val prefix = if (isTitleSlide) "" else "•  "
                append("""<a:p><a:pPr algn="$align" spcAft="12000"/>""")
                append("""<a:r><a:rPr lang="en-US" sz="$bulletSz" dirty="0"><a:solidFill><a:srgbClr val="${if (isTitleSlide) "94A3B8" else "E2E8F0"}"/></a:solidFill></a:rPr>""")
                append("""<a:t>${xmlEscape(prefix + b)}</a:t></a:r></a:p>""")
            }
        }

        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""" +
            """<p:cSld>""" +
            """<p:bg><p:bgPr><a:solidFill><a:srgbClr val="${if (isTitleSlide) "07131D" else "0B1220"}"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>""" +
            """<p:spTree>""" +
            """<p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>""" +
            // Cyan accent bar
            """<p:sp><p:nvSpPr><p:cNvPr id="2" name="AccentBar"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>""" +
            """<p:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="12192000" cy="110000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:solidFill><a:srgbClr val="22D3EE"/></a:solidFill></p:spPr></p:sp>""" +
            // Title box
            """<p:sp><p:nvSpPr><p:cNvPr id="3" name="Title"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>""" +
            """<p:spPr><a:xfrm><a:off x="760000" y="$titleY"/><a:ext cx="10672000" cy="$titleH"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:noFill/></p:spPr>""" +
            """<p:txBody><a:bodyPr wrap="square" anchor="ctr"/><a:lstStyle/>""" +
            """<a:p><a:pPr algn="$align"/><a:r><a:rPr lang="en-US" sz="$titleSz" b="1" dirty="0"><a:solidFill><a:srgbClr val="${if (isTitleSlide) "FFFFFF" else "38BDF8"}"/></a:solidFill></a:rPr>""" +
            """<a:t>${xmlEscape(spec.title)}</a:t></a:r></a:p></p:txBody></p:sp>""" +
            // Body bullets box
            """<p:sp><p:nvSpPr><p:cNvPr id="4" name="Body"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>""" +
            """<p:spPr><a:xfrm><a:off x="760000" y="$bodyY"/><a:ext cx="10672000" cy="$bodyH"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:noFill/></p:spPr>""" +
            """<p:txBody><a:bodyPr wrap="square" anchor="t"/><a:lstStyle/>$bodyParagraphs</p:txBody></p:sp>""" +
            // Footer
            """<p:sp><p:nvSpPr><p:cNvPr id="5" name="Footer"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>""" +
            """<p:spPr><a:xfrm><a:off x="760000" y="6320000"/><a:ext cx="10672000" cy="340000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:noFill/></p:spPr>""" +
            """<p:txBody><a:bodyPr wrap="square"/><a:lstStyle/>""" +
            """<a:p><a:pPr algn="r"/><a:r><a:rPr lang="en-US" sz="1100" dirty="0"><a:solidFill><a:srgbClr val="64748B"/></a:solidFill></a:rPr>""" +
            """<a:t>Smart Focus AI  ·  $slideIndex / $totalSlides</a:t></a:r></a:p></p:txBody></p:sp>""" +
            """</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>"""
    }
}
