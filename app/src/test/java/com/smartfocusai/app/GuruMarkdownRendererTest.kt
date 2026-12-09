package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuruMarkdownRendererTest {

    @Test
    fun formatsCommonLatexFormulasToReadableUnicode() {
        assertEquals("E = mc²", GuruMathAndMarkdown.formatMathExpression("E = mc^2"))
        assertEquals("H₂O + CO₂", GuruMathAndMarkdown.formatMathExpression("H_2O + CO_2"))
        assertEquals("10⁻³", GuruMathAndMarkdown.formatMathExpression("10^{-3}"))
        assertEquals("θ = 90°", GuruMathAndMarkdown.formatMathExpression("\\theta = 90^\\circ"))
        assertEquals("½mv²", GuruMathAndMarkdown.formatMathExpression("\\frac{1}{2}mv^2"))
        assertEquals("a × b ÷ c ± d", GuruMathAndMarkdown.formatMathExpression("a \\times b \\div c \\pm d"))
        assertEquals("α + β ≤ π", GuruMathAndMarkdown.formatMathExpression("\\alpha + \\beta \\leq \\pi"))
        assertEquals("∛(27) = 3", GuruMathAndMarkdown.formatMathExpression("\\sqrt[3]{27} = 3"))
        assertEquals("(-b ± √(b² − 4ac)) / 2a", GuruMathAndMarkdown.formatMathExpression("\\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}"))
    }

    @Test
    fun extractsStackedFractionForQuadraticFormula() {
        val stacked = GuruMathAndMarkdown.tryExtractStackedFraction(
            "x = \\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}"
        )
        assertNotNull(stacked)
        assertEquals("x =", stacked!!.prefix)
        assertEquals("-b ± √(b² − 4ac)", stacked.numerator)
        assertEquals("2a", stacked.denominator)
        assertEquals("", stacked.suffix)
    }

    @Test
    fun convertsInlineMathWhilePreservingCurrency() {
        val text = "The ticket costs \$50 and water is \$H_2O\$ while \$E = mc^2\$ costs \$60."
        val out = GuruMathAndMarkdown.convertInlineMathInText(text)
        assertTrue(out.contains("\$50"))
        assertTrue(out.contains("\$60"))
        assertTrue(out.contains("H₂O"))
        assertTrue(out.contains("E = mc²"))
    }

    @Test
    fun parsesHeadingsListsCodeMathTablesAndDropsDecorativeSpam() {
        val sample = """
            ## Newton's Second Law
            ================
            Force equals **mass** times acceleration.

            $$
            F = m \times a
            $$

            - Unit: **Newton (N)**
            1. Find mass
            2. Multiply by acceleration

            | Symbol | Meaning |
            | --- | --- |
            | F | Force |
            | m | Mass |

            ```python
            print(10 * 2)
            ```
        """.trimIndent()

        val blocks = GuruMathAndMarkdown.parseBlocks(sample)
        assertTrue(blocks.any { it is GuruMdBlock.Heading && it.level == 2 && it.text == "Newton's Second Law" })
        assertTrue(blocks.any { it is GuruMdBlock.MathBlock && it.formattedLines.first() == "F = m × a" })
        assertTrue(blocks.any { it is GuruMdBlock.BulletItem })
        assertTrue(blocks.count { it is GuruMdBlock.NumberedItem } == 2)
        assertTrue(blocks.any { it is GuruMdBlock.Table && it.headers == listOf("Symbol", "Meaning") && it.rows.size == 2 })
        assertTrue(blocks.any { it is GuruMdBlock.CodeBlock && it.language == "python" })
        assertFalse(blocks.any { it is GuruMdBlock.Paragraph && it.text.contains("====") })
    }

    @Test
    fun producesCleanPlainTextWithoutRawMarkdownSymbols() {
        val raw = "### **Answer**\nThe area is **\$\\pi r^2\$** with `r = 5`."
        val clean = GuruMathAndMarkdown.toCleanPlainText(raw)
        assertFalse(clean.contains("**"))
        assertFalse(clean.contains("###"))
        assertFalse(clean.contains("`"))
        assertTrue(clean.contains("π r²"))
    }
}
