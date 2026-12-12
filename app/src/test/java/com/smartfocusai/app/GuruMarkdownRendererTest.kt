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
    fun formatsMatricesAsReadableSingleLineBracketNotationInsteadOfAJumbleOfNumbers() {
        // A 2x2 equation A = B must stay two visually separate, readable matrices.
        val equation = GuruMathAndMarkdown.formatMathExpression(
            "\\begin{bmatrix} x+1 & 2 \\\\ 3 & y-1 \\end{bmatrix} = \\begin{bmatrix} 4 & 2 \\\\ 3 & 5 \\end{bmatrix}"
        )
        assertEquals("[x+1, 2; 3, y-1] = [4, 2; 3, 5]", equation)

        // Two matrices multiplied side by side (no explicit operator in the LaTeX) must not merge
        // their numbers together into one unreadable run.
        val product = GuruMathAndMarkdown.formatMathExpression(
            "\\begin{bmatrix}1 & 2 \\\\ -1 & 3\\end{bmatrix} \\begin{bmatrix}2 & 0 \\\\ 1 & 4\\end{bmatrix}"
        )
        assertEquals("[1, 2; -1, 3] [2, 0; 1, 4]", product)

        // pmatrix / vmatrix use round / pipe brackets respectively, matching real math notation.
        assertEquals("(1, 0; 0, 1)", GuruMathAndMarkdown.formatMathExpression("\\begin{pmatrix}1 & 0 \\\\ 0 & 1\\end{pmatrix}"))
        assertEquals("|2, 1; 1, 3|", GuruMathAndMarkdown.formatMathExpression("\\begin{vmatrix}2 & 1 \\\\ 1 & 3\\end{vmatrix}"))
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

    @Test
    fun humanizesRawLatexInFlashcardsAndTestQuestionsInsteadOfShowingSpecialCharacters() {
        // Bare, un-delimited LaTeX commands (as flagged by the user) must never show the literal
        // backslash syntax on a flashcard/question card.
        val sinTheta = GuruMathAndMarkdown.humanizeForPlainText("Find \\sin\\theta for a right triangle.")
        assertFalse(sinTheta.contains("\\sin"))
        assertFalse(sinTheta.contains("\\theta"))
        assertTrue(sinTheta.contains("sinθ"))

        val degreeAngle = GuruMathAndMarkdown.humanizeForPlainText("The angle is \\theta = 90^\\circ exactly.")
        assertFalse(degreeAngle.contains("\\theta"))
        assertFalse(degreeAngle.contains("\\circ"))
        assertTrue(degreeAngle.contains("θ"))
        assertTrue(degreeAngle.contains("90"))

        // $$...$$ block math (as seen in AI-authored torque questions) must be flattened too.
        val blockMath = GuruMathAndMarkdown.humanizeForPlainText("Given $$\\tau_{max} = p E$$, find the torque.")
        assertFalse(blockMath.contains("$$"))
        assertFalse(blockMath.contains("\\tau"))

        // Leftover markdown emphasis must not leak onto the card either.
        val withBold = GuruMathAndMarkdown.humanizeForPlainText("**Define** momentum: \$p = mv\$.")
        assertFalse(withBold.contains("**"))
        assertTrue(withBold.contains("p = mv"))
    }
}
