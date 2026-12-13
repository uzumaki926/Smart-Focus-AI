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
    fun formatsMatricesAsARealVisuallyStackedTwoDimensionalGrid() {
        // A 2x2 equation A = B must render as real, multi-row, visually-stacked matrices --
        // never flattened back into the old single-line "[a, b; c, d]" bracket-with-semicolons
        // notation the user explicitly rejected (that read like a jumble, not a textbook matrix).
        val equation = GuruMathAndMarkdown.formatMathExpression(
            "\\begin{bmatrix} x+1 & 2 \\\\ 3 & y-1 \\end{bmatrix} = \\begin{bmatrix} 4 & 2 \\\\ 3 & 5 \\end{bmatrix}"
        )
        // Real stacked bracket pieces: a top-left/top-right pair over a bottom-left/bottom-right
        // pair (like print), not a single flat "[" / "]".
        assertTrue(equation.contains("\u23A1")) // top-left square-bracket corner
        assertTrue(equation.contains("\u23A4")) // top-right square-bracket corner
        assertTrue(equation.contains("\u23A3")) // bottom-left square-bracket corner
        assertTrue(equation.contains("\u23A6")) // bottom-right square-bracket corner
        assertFalse(equation.contains(";")) // never the old flattened "a, b; c, d" notation
        // Two 2-row matrices means at least 4 non-blank rendered lines (rows visually stacked).
        val nonBlankLines = equation.lines().filter { it.isNotBlank() }
        assertTrue("Expected the matrices to render across multiple stacked lines, got:\n$equation", nonBlankLines.size >= 4)
        // Every original cell value is still present somewhere in the rendered grid.
        listOf("x+1", "2", "3", "y-1", "4", "5").forEach { cell ->
            assertTrue("Missing cell \"$cell\" in rendered matrix:\n$equation", equation.contains(cell))
        }

        // Two matrices multiplied side by side (no explicit operator in the LaTeX) must still stay
        // two visually distinct, independently bracketed stacked grids.
        val product = GuruMathAndMarkdown.formatMathExpression(
            "\\begin{bmatrix}1 & 2 \\\\ -1 & 3\\end{bmatrix} \\begin{bmatrix}2 & 0 \\\\ 1 & 4\\end{bmatrix}"
        )
        assertFalse(product.contains(";"))
        assertTrue(product.lines().filter { it.isNotBlank() }.size >= 4)
        listOf("1", "2", "-1", "3", "0", "4").forEach { cell ->
            assertTrue("Missing cell \"$cell\" in rendered product:\n$product", product.contains(cell))
        }
    }

    @Test
    fun pmatrixAndVmatrixUseRealRoundAndPipeStackedBrackets() {
        // pmatrix / vmatrix use stacked round / pipe brackets respectively, matching real math
        // notation -- not the generic square bracket used for bmatrix/matrix/array.
        val pm = GuruMathAndMarkdown.formatMathExpression("\\begin{pmatrix}1 & 0 \\\\ 0 & 1\\end{pmatrix}")
        assertTrue(pm.contains("\u239B")) // top round-bracket hook
        assertTrue(pm.contains("\u239D")) // bottom round-bracket hook
        assertFalse(pm.contains("["))

        val vm = GuruMathAndMarkdown.formatMathExpression("\\begin{vmatrix}2 & 1 \\\\ 1 & 3\\end{vmatrix}")
        assertTrue(vm.contains("|"))
        assertTrue(vm.lines().filter { it.isNotBlank() }.size >= 2)
        listOf("2", "1", "3").forEach { cell -> assertTrue(vm.contains(cell)) }
    }

    @Test
    fun dotProductOfVectorsNeverLeaksLiteralCdotOrInText() {
        // Exact bug report: \vec{a} \cdot \vec{b} with the command glued directly to the next
        // vector command (no space) must render the real middle-dot symbol, never the bare word
        // "cdot" fused onto the adjacent letter (e.g. "acdotb").
        val glued = GuruMathAndMarkdown.formatMathExpression("\\vec{a}\\cdot\\vec{b}")
        assertFalse("Must not leak the literal word cdot:\n$glued", glued.contains("cdot", ignoreCase = true))
        assertTrue("Expected a middle-dot between the two vectors:\n$glued", glued.contains("\u00B7"))

        val spaced = GuruMathAndMarkdown.formatMathExpression("\\vec{a} \\cdot \\vec{b} = 0")
        assertFalse(spaced.contains("cdot", ignoreCase = true))
        assertTrue(spaced.contains("\u00B7"))

        // \in glued to a following letter (e.g. \in\mathbb{R}) must render ∈, never leak "in".
        val setMembership = GuruMathAndMarkdown.formatMathExpression("x\\in\\mathbb{R}")
        assertTrue(setMembership.contains("\u2208"))

        // \infty / \int / \cdots must still work normally (the longer siblings sit right before
        // \in/\cdot in the symbol map) and never get corrupted into a bare prefix.
        assertTrue(GuruMathAndMarkdown.formatMathExpression("x \\to \\infty").contains("\u221E"))
        assertTrue(GuruMathAndMarkdown.formatMathExpression("\\int_0^1 x dx").contains("\u222B"))
        assertTrue(GuruMathAndMarkdown.formatMathExpression("1, 2, \\cdots, n").contains("\u22EF"))
    }

    @Test
    fun matrixWrappedInLeftRightDelimitersRendersAsARealGridWithNoLeakedText() {
        // A bare `array` environment relies on \left[ ... \right] (or \left( / \left|) for its
        // bracket -- this must become one real stacked grid, never leak the literal words
        // "left[" / "right]" once backslashes are generically stripped elsewhere.
        val bracket = GuruMathAndMarkdown.formatMathExpression(
            "\\left[\\begin{array}{cc}a & b \\\\ c & d\\end{array}\\right]"
        )
        assertFalse(bracket.contains("left", ignoreCase = true))
        assertFalse(bracket.contains("right", ignoreCase = true))
        assertTrue(bracket.lines().filter { it.isNotBlank() }.size >= 2)
        listOf("a", "b", "c", "d").forEach { assertTrue(bracket.contains(it)) }

        // \left( / \right) around the same array must pick round (pmatrix-style) brackets.
        val round = GuruMathAndMarkdown.formatMathExpression(
            "\\left(\\begin{array}{cc}a & b \\\\ c & d\\end{array}\\right)"
        )
        assertFalse(round.contains("left", ignoreCase = true))
        assertFalse(round.contains("right", ignoreCase = true))
        assertTrue(round.contains("\u239B") || round.contains("("))

        // A \left(...\right) wrapper placed redundantly around an already-bracketed pmatrix must
        // not draw a second, doubled pair of brackets or leak "left(" / "right)".
        val redundant = GuruMathAndMarkdown.formatMathExpression(
            "\\left(\\begin{pmatrix}a & b \\\\ c & d\\end{pmatrix}\\right)"
        )
        assertFalse(redundant.contains("left", ignoreCase = true))
        assertFalse(redundant.contains("right", ignoreCase = true))

        // A determinant (vmatrix) using \left| ... \right| around a bare array.
        val det = GuruMathAndMarkdown.formatMathExpression(
            "\\left|\\begin{array}{cc}a & b \\\\ c & d\\end{array}\\right|"
        )
        assertFalse(det.contains("left", ignoreCase = true))
        assertFalse(det.contains("right", ignoreCase = true))
        assertTrue(det.contains("|"))

        // A standalone \left(x+1\right)^2 with no matrix at all must still just become (x+1)²,
        // never leak "left(" / "right)".
        val inline = GuruMathAndMarkdown.formatMathExpression("\\left(x+1\\right)^2")
        assertFalse(inline.contains("left", ignoreCase = true))
        assertFalse(inline.contains("right", ignoreCase = true))
        assertTrue(inline.contains("(x+1)"))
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

    @Test
    fun stripsDollarDelimitersEvenAroundPlainVariableNamesWithNoLatexCommands() {
        // A bare $AB$/$BA$ (no LaTeX command inside, just plain variable letters, as seen in real
        // matrix multiplication questions) must never leak the literal dollar signs onto the
        // screen -- the delimiters must be stripped either way, even when there's nothing to
        // "format" inside them.
        val q1 = GuruMathAndMarkdown.humanizeForPlainText("If A and B are matrices, then \$AB\$ find the result.")
        assertFalse(q1.contains("$"))
        assertTrue(q1.contains("AB"))

        val q2 = GuruMathAndMarkdown.convertInlineMathInText("Find \$BA\$ for the given matrices.")
        assertFalse(q2.contains("$"))
        assertTrue(q2.contains("BA"))

        // Currency-like dollar amounts must still be left alone.
        val price = GuruMathAndMarkdown.convertInlineMathInText("The ticket costs \$50 and water is \$60.")
        assertTrue(price.contains("\$50"))
        assertTrue(price.contains("\$60"))
    }
}
