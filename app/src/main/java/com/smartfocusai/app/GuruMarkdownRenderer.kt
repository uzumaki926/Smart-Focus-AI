package com.smartfocusai.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal sealed class GuruMdBlock {
    data class Heading(val level: Int, val text: String) : GuruMdBlock()
    data class Paragraph(val text: String) : GuruMdBlock()
    data class BulletItem(val text: String, val indentLevel: Int = 0) : GuruMdBlock()
    data class NumberedItem(val number: String, val text: String, val indentLevel: Int = 0) : GuruMdBlock()
    data class CodeBlock(val language: String, val code: String) : GuruMdBlock()
    data class MathBlock(val raw: String, val formattedLines: List<String>) : GuruMdBlock()
    data class BlockQuote(val text: String) : GuruMdBlock()
    data class Table(val headers: List<String>, val rows: List<List<String>>) : GuruMdBlock()
    data object Divider : GuruMdBlock()
}

internal data class StackedFraction(
    val prefix: String,
    val numerator: String,
    val denominator: String,
    val suffix: String
)

internal object GuruMathAndMarkdown {

    private val superscriptMap = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', '−' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
        'n' to 'ⁿ', 'i' to 'ⁱ',
        'a' to 'ᵃ', 'b' to 'ᵇ', 'c' to 'ᶜ', 'd' to 'ᵈ', 'e' to 'ᵉ',
        'f' to 'ᶠ', 'g' to 'ᵍ', 'h' to 'ʰ', 'j' to 'ʲ', 'k' to 'ᵏ',
        'l' to 'ˡ', 'm' to 'ᵐ', 'o' to 'ᵒ', 'p' to 'ᵖ', 'r' to 'ʳ',
        's' to 'ˢ', 't' to 'ᵗ', 'u' to 'ᵘ', 'v' to 'ᵛ', 'w' to 'ʷ',
        'x' to 'ˣ', 'y' to 'ʸ', 'z' to 'ᶻ'
    )

    private val subscriptMap = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', '−' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
        'a' to 'ₐ', 'e' to 'ₑ', 'h' to 'ₕ', 'i' to 'ᵢ', 'j' to 'ⱼ',
        'k' to 'ₖ', 'l' to 'ₗ', 'm' to 'ₘ', 'n' to 'ₙ', 'o' to 'ₒ',
        'p' to 'ₚ', 'r' to 'ᵣ', 's' to 'ₛ', 't' to 'ₜ', 'u' to 'ᵤ',
        'v' to 'ᵥ', 'x' to 'ₓ'
    )

    /** Matches a LaTeX matrix/array environment so it can be rendered as a real, visually-stacked
     * 2D grid instead of letting the generic \begin/\end stripper below dump its rows and columns
     * into a confusing wall of numbers (e.g. a 2x2 "x+1 & 2 \\ 3 & y-1" turning into unreadable
     * "x+1 2 3 y-1" with no separators). Also optionally swallows a surrounding `\left X ... \right Y`
     * sizing wrapper (X/Y being the delimiter the author chose, e.g. `\left[`...`\right]` or
     * `\left(`...`\right)`) -- this is the normal way to put brackets around a bare `array`
     * environment (which otherwise has no bracket of its own), and consuming it here means the
     * renderer below can pick the matching bracket glyph itself instead of leaving the literal
     * wrapper text behind (which would otherwise leak as "left[" / "right]" once backslashes are
     * stripped) or drawing a redundant second pair of brackets around its own default one. */
    private val matrixEnvRegex = Regex(
        """(?:\\left\s*([\[(|])\s*)?\\begin\{(pmatrix|bmatrix|vmatrix|Vmatrix|Bmatrix|matrix|array)\}(?:\{[^}]*\})?(.*?)\\end\{\2\}(?:\s*\\right\s*([\])|]))?""",
        RegexOption.DOT_MATCHES_ALL
    )

    /** Big stacked bracket pieces for each row of a multi-row matrix, keyed by environment type --
     * row 0 gets the "hook"/top piece, the last row gets the "foot"/bottom piece, and any rows in
     * between get a straight extension piece, exactly like real multi-line matrix typesetting
     * (e.g. a top-left/top-right pair over a bottom-left/bottom-right pair for a 2-row bracket
     * matrix, with a middle extension piece used for any extra rows in between). */
    private fun matrixRowBrackets(env: String, rowIndex: Int, rowCount: Int): Pair<String, String> {
        if (rowCount <= 1) {
            return when (env) {
                "pmatrix" -> "(" to ")"
                "vmatrix" -> "|" to "|"
                "Vmatrix" -> "\u2016" to "\u2016"
                "Bmatrix" -> "{" to "}"
                else -> "[" to "]"
            }
        }
        val isFirst = rowIndex == 0
        val isLast = rowIndex == rowCount - 1
        return when (env) {
            "pmatrix" -> when {
                isFirst -> "\u239B" to "\u239E"
                isLast -> "\u239D" to "\u23A0"
                else -> "\u239C" to "\u239F"
            }
            "vmatrix" -> "|" to "|"
            "Vmatrix" -> "\u2016" to "\u2016"
            "Bmatrix" -> when {
                isFirst -> "\u23A7" to "\u23AB"
                isLast -> "\u23A9" to "\u23AD"
                else -> "\u23AA" to "\u23AA"
            }
            else -> when { // bmatrix, matrix, array
                isFirst -> "\u23A1" to "\u23A4"
                isLast -> "\u23A3" to "\u23A6"
                else -> "\u23A2" to "\u23A5"
            }
        }
    }

    /** Renders every matrix/array environment in [text] as a real multi-line, column-aligned grid
     * with rows visually stacked on top of each other (like a printed textbook matrix/determinant)
     * instead of a single flattened line -- each column is padded to the widest cell in it so rows
     * line up, and the bracket shape grows across rows using the proper stacked bracket pieces. */
    private fun replaceMatrixEnvironments(text: String): String {
        var s = text
        var guard = 0
        while (guard++ < 8) {
            val m = matrixEnvRegex.find(s) ?: break
            val leftDelim = m.groupValues[1]
            val env = m.groupValues[2]
            val body = m.groupValues[3]
            // A bare `array` environment has no bracket of its own in real LaTeX -- it always
            // relies on an explicit \left[ / \left( / \left| wrapper to say which bracket style
            // to draw, so use that delimiter to pick the matching bracket glyphs below. Every
            // other environment (pmatrix, bmatrix, vmatrix, ...) already implies its own bracket
            // from the env name, so a \left/\right wrapper around one of those is redundant LaTeX
            // and is simply consumed/discarded here instead of drawing a second pair of brackets.
            val effectiveEnv = if (env == "array" && leftDelim.isNotEmpty()) {
                when (leftDelim) {
                    "(" -> "pmatrix"
                    "|" -> "vmatrix"
                    else -> "array" // "[" (or anything else) keeps the default square brackets
                }
            } else env
            val rows = body.split("\\\\")
                .map { row -> row.split("&").map { cell -> formatMathExpression(cell).trim() } }
                .filter { row -> row.any { it.isNotBlank() } }
            val rendered = if (rows.isEmpty()) {
                val (open, close) = matrixRowBrackets(effectiveEnv, 0, 1)
                "$open$close"
            } else {
                val colCount = rows.maxOf { it.size }
                val colWidths = IntArray(colCount)
                for (row in rows) {
                    row.forEachIndexed { ci, cell -> if (cell.length > colWidths[ci]) colWidths[ci] = cell.length }
                }
                // formatMathExpression's final pass collapses runs of 2+ plain ASCII spaces down
                // to one (so normal prose never gets mangled) and trims each line — a figure space
                // (U+2007, a fixed digit-width space Java/Kotlin explicitly exempt from
                // isWhitespace/trim) survives both of those untouched, so column alignment here
                // actually reaches the screen intact instead of collapsing back into a jumble.
                val pad = '\u2007'
                val gap = "$pad$pad"
                val lines = rows.mapIndexed { ri, row ->
                    val (open, close) = matrixRowBrackets(effectiveEnv, ri, rows.size)
                    val padded = (0 until colCount).joinToString(gap) { ci ->
                        (row.getOrNull(ci) ?: "").padStart(colWidths[ci], pad)
                    }
                    "$open$pad$padded$pad$close"
                }
                "\n" + lines.joinToString("\n") + "\n"
            }
            s = s.substring(0, m.range.first) + rendered + s.substring(m.range.last + 1)
        }
        return s
    }

    private val commonFractions = mapOf(
        ("1" to "2") to "½",
        ("1" to "3") to "⅓",
        ("2" to "3") to "⅔",
        ("1" to "4") to "¼",
        ("3" to "4") to "¾",
        ("1" to "5") to "⅕",
        ("2" to "5") to "⅖",
        ("3" to "5") to "⅗",
        ("4" to "5") to "⅘",
        ("1" to "6") to "⅙",
        ("5" to "6") to "⅚",
        ("1" to "8") to "⅛",
        ("3" to "8") to "⅜",
        ("5" to "8") to "⅝",
        ("7" to "8") to "⅞"
    )

    private val latexSymbols = linkedMapOf(
        // Multi-letter arrows & relations first (longest match safety)
        "\\Longleftrightarrow" to "⟺",
        "\\Longrightarrow" to "⟹",
        "\\Longleftarrow" to "⟸",
        "\\leftrightarrow" to "↔",
        "\\Leftrightarrow" to "⇔",
        "\\longrightarrow" to "→",
        "\\longleftarrow" to "←",
        "\\rightarrow" to "→",
        "\\leftarrow" to "←",
        "\\Rightarrow" to "⇒",
        "\\Leftarrow" to "⇐",
        "\\implies" to "⇒",
        "\\iff" to "⇔",
        "\\uparrow" to "↑",
        "\\downarrow" to "↓",
        "\\to" to "→",
        "\\mapsto" to "↦",
        // Logic & sets
        "\\therefore" to "∴",
        "\\because" to "∵",
        "\\subseteq" to "⊆",
        "\\supseteq" to "⊇",
        "\\emptyset" to "∅",
        "\\varnothing" to "∅",
        "\\subset" to "⊂",
        "\\supset" to "⊃",
        "\\notin" to "∉",
        "\\forall" to "∀",
        "\\exists" to "∃",
        "\\cup" to "∪",
        "\\cap" to "∩",
        "\\neg" to "¬",
        "\\land" to "∧",
        "\\lor" to "∨",
        // Relations & operators
        "\\parallel" to "∥",
        "\\triangle" to "△",
        "\\propto" to "∝",
        "\\approx" to "≈",
        "\\equiv" to "≡",
        "\\simeq" to "≃",
        "\\cong" to "≅",
        "\\infty" to "∞",
        "\\times" to "×",
        "\\bullet" to "•",
        "\\star" to "⋆",
        "\\circ" to "°",
        "\\degree" to "°",
        "\\angle" to "∠",
        "\\perp" to "⊥",
        "\\prime" to "′",
        "\\div" to "÷",
        "\\pm" to "±",
        "\\mp" to "∓",
        "\\leq" to "≤",
        "\\geq" to "≥",
        "\\neq" to "≠",
        "\\le" to "≤",
        "\\ge" to "≥",
        "\\ne" to "≠",
        "\\ll" to "≪",
        "\\gg" to "≫",
        "\\sim" to "∼",
        // Calculus & big operators
        "\\partial" to "∂",
        "\\nabla" to "∇",
        "\\iiint" to "∭",
        "\\iint" to "∬",
        "\\oint" to "∮",
        "\\prod" to "∏",
        "\\sum" to "∑",
        "\\int" to "∫",
        // \in, \cdot placed AFTER \infty/\int/\cdots: those longer commands must get first
        // chance to match (e.g. \infty, \int, \cdots) before their shorter prefix siblings
        // (\in, \cdot) run — otherwise the shorter command's own no-corruption guard below
        // would also have to block every time it's immediately followed by a letter (the
        // normal case when it's glued to the next variable/vector, e.g. "\vec{a}\cdot\vec{b}"),
        // which used to leave literal "cdot"/"in" text behind instead of "·"/"∈".
        "\\in" to "∈",
        // Dots & punctuation
        "\\cdots" to "⋯",
        "\\ldots" to "…",
        "\\vdots" to "⋮",
        "\\ddots" to "⋱",
        "\\dots" to "…",
        "\\cdot" to "·",
        "\\quad" to "  ",
        "\\qquad" to "    ",
        // Greek uppercase
        "\\Upsilon" to "Υ",
        "\\Epsilon" to "Ε",
        "\\Omicron" to "Ο",
        "\\Lambda" to "Λ",
        "\\Gamma" to "Γ",
        "\\Delta" to "Δ",
        "\\Theta" to "Θ",
        "\\Sigma" to "Σ",
        "\\Omega" to "Ω",
        "\\Alpha" to "Α",
        "\\Beta" to "Β",
        "\\Zeta" to "Ζ",
        "\\Iota" to "Ι",
        "\\Kappa" to "Κ",
        "\\Phi" to "Φ",
        "\\Psi" to "Ψ",
        "\\Eta" to "Η",
        "\\Rho" to "Ρ",
        "\\Tau" to "Τ",
        "\\Chi" to "Χ",
        "\\Pi" to "Π",
        "\\Xi" to "Ξ",
        "\\Mu" to "Μ",
        "\\Nu" to "Ν",
        // Greek lowercase
        "\\varepsilon" to "ε",
        "\\vartheta" to "θ",
        "\\varphi" to "φ",
        "\\varrho" to "ρ",
        "\\varsigma" to "ς",
        "\\varpi" to "ϖ",
        "\\upsilon" to "υ",
        "\\epsilon" to "ε",
        "\\omicron" to "ο",
        "\\lambda" to "λ",
        "\\alpha" to "α",
        "\\gamma" to "γ",
        "\\delta" to "δ",
        "\\theta" to "θ",
        "\\kappa" to "κ",
        "\\sigma" to "σ",
        "\\omega" to "ω",
        "\\beta" to "β",
        "\\zeta" to "ζ",
        "\\iota" to "ι",
        "\\eta" to "η",
        "\\rho" to "ρ",
        "\\tau" to "τ",
        "\\phi" to "φ",
        "\\chi" to "χ",
        "\\psi" to "ψ",
        "\\pi" to "π",
        "\\mu" to "μ",
        "\\nu" to "ν",
        "\\xi" to "ξ",
        // Number sets & special
        "\\hbar" to "ℏ",
        "\\ell" to "ℓ",
        "\\Re" to "ℝ",
        "\\Im" to "ℑ",
        // Common math functions
        "\\arcsin" to "arcsin",
        "\\arccos" to "arccos",
        "\\arctan" to "arctan",
        "\\sinh" to "sinh",
        "\\cosh" to "cosh",
        "\\tanh" to "tanh",
        "\\cosec" to "cosec",
        "\\sin" to "sin",
        "\\cos" to "cos",
        "\\tan" to "tan",
        "\\cot" to "cot",
        "\\sec" to "sec",
        "\\csc" to "csc",
        "\\log" to "log",
        "\\lim" to "lim",
        "\\exp" to "exp",
        "\\max" to "max",
        "\\min" to "min",
        "\\det" to "det",
        "\\gcd" to "gcd",
        "\\mod" to "mod",
        "\\ln" to "ln"
    )

    private val decorativeSpamRegex = Regex("""^[=~*_─━]{4,}\s*$""")
    private val hrRegex = Regex("""^(\s*[-*_]\s*){3,}$""")
    private val headingRegex = Regex("""^(#{1,6})\s+(.*)$""")
    private val bulletRegex = Regex("""^(\s*)[-*•+]\s+(.*)$""")
    private val numberedRegex = Regex("""^(\s*)(\d{1,3}[.)])\s+(.*)$""")
    private val tableSepRegex = Regex("""^\|?(\s*:?-{2,}:?\s*\|)+\s*:?-{2,}:?\s*\|?$""")

    /** Reads a balanced `{...}` group starting at [openBraceIdx]; returns (inner, nextIdxAfterClose). */
    private fun readBraceGroup(s: String, openBraceIdx: Int): Pair<String, Int>? {
        if (openBraceIdx >= s.length || s[openBraceIdx] != '{') return null
        var depth = 0
        var i = openBraceIdx
        while (i < s.length) {
            when (s[i]) {
                '\\' -> i += 2
                '{' -> {
                    depth++
                    i++
                }
                '}' -> {
                    depth--
                    if (depth == 0) {
                        return s.substring(openBraceIdx + 1, i) to (i + 1)
                    }
                    i++
                }
                else -> i++
            }
        }
        return s.substring(openBraceIdx + 1) to s.length
    }

    private fun skipSpaces(s: String, start: Int): Int {
        var i = start
        while (i < s.length && s[i] == ' ') i++
        return i
    }

    /**
     * Tries to parse a standalone formula line containing a single top-level `\frac{num}{den}`
     * (e.g., `x = \frac{-b \pm \sqrt{b^2 - 4ac}}{2a}`) into a clean visual stacked fraction.
     */
    fun tryExtractStackedFraction(rawLine: String): StackedFraction? {
        val trimmed = rawLine.trim()
            .removePrefix("$$").removeSuffix("$$")
            .removePrefix("\\[").removeSuffix("\\]")
            .trim()
        val match = Regex("""\\d?t?frac\b""").find(trimmed) ?: return null
        // Only stack when there's a single main fraction or top-level fraction without unbalanced prefix
        val prefixRaw = trimmed.substring(0, match.range.first)
        if (prefixRaw.count { it == '{' } != prefixRaw.count { it == '}' }) return null
        val numStart = skipSpaces(trimmed, match.range.last + 1)
        val (numRaw, afterNum) = readBraceGroup(trimmed, numStart) ?: return null
        val denStart = skipSpaces(trimmed, afterNum)
        val (denRaw, afterDen) = readBraceGroup(trimmed, denStart) ?: return null
        val suffixRaw = trimmed.substring(afterDen)

        // Skip stacking tiny common fractions like 1/2
        if (commonFractions.containsKey(numRaw.trim() to denRaw.trim()) && prefixRaw.isBlank() && suffixRaw.isBlank()) {
            return null
        }
        // Avoid stacking if suffix also contains another top-level \frac (inline reads better)
        if (Regex("""\\d?t?frac\b""").containsMatchIn(suffixRaw)) return null

        val numFormatted = formatMathExpression(numRaw)
        val denFormatted = formatMathExpression(denRaw)
        if (numFormatted.isBlank() || denFormatted.isBlank()) return null

        return StackedFraction(
            prefix = formatMathExpression(prefixRaw),
            numerator = numFormatted,
            denominator = denFormatted,
            suffix = formatMathExpression(suffixRaw)
        )
    }

    private fun toUnicodeSuperscript(text: String): String? {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (ch == ' ') continue
            val mapped = superscriptMap[ch] ?: return null
            sb.append(mapped)
        }
        return sb.toString()
    }

    private fun toUnicodeSubscript(text: String): String? {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (ch == ' ') continue
            val mapped = subscriptMap[ch] ?: return null
            sb.append(mapped)
        }
        return sb.toString()
    }

    private fun wrapIfCompound(expr: String): String {
        val t = expr.trim()
        if (t.length <= 1) return t
        val hasOuterParens = t.startsWith('(') && t.endsWith(')')
        if (hasOuterParens) return t
        val needsParens = t.any { it == '+' || it == '-' || it == '−' || it == '±' || it == ' ' || it == '/' || it == '÷' }
        return if (needsParens) "($t)" else t
    }

    /**
     * Converts raw LaTeX / messy formula expressions into crisp, readable Unicode math.
     */
    fun formatMathExpression(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""

        // Matrices/arrays need their row/column structure preserved as readable brackets --
        // handle them before the generic environment stripper below, which would otherwise
        // delete \begin/\end and leave every number run together with no separators. This must
        // run BEFORE the blanket \left/\right strip just below: matrixEnvRegex itself consumes a
        // surrounding \left X ... \right Y wrapper (picking the matching bracket glyph), and
        // running the blanket strip first would remove \left/\right before that regex ever sees
        // them, leaving a stray bare delimiter character that ends up doubled with the grid's own
        // default bracket.
        s = replaceMatrixEnvironments(s)

        // `\left` / `\right` are pure LaTeX sizing modifiers with no symbol of their own (e.g.
        // `\left[ ... \right]`, `\left( ... \right)` around a non-matrix expression). Strip any
        // remaining bare command here, keeping whatever delimiter character follows it, so it
        // never falls through to the generic "drop any unknown \command" cleanup below and leaks
        // as literal glued text like "left[" / "right)" in the rendered output -- the same bug
        // class the \cdot/\in ordering fix addresses above. The negative lookahead keeps
        // `\leftarrow`/`\leftrightarrow`/`\rightarrow` untouched so the symbol-replacement pass
        // further down still handles those normally.
        s = s.replace(Regex("""\\left(?![A-Za-z])"""), "").replace(Regex("""\\right(?![A-Za-z])"""), "")

        // Strip enclosing environments like \begin{aligned}...\end{aligned}
        s = s.replace(Regex("""\\begin\{[^}]*\}"""), "")
            .replace(Regex("""\\end\{[^}]*\}"""), "")
            .replace("\\\\", "\n")
            .replace("&=", " = ")
            .replace("&", "  ")

        // \underbrace{X}_{Y} / \overbrace{X}^{Y} → X (Y): keep the label, never the command name.
        val braceWrapCmd = Regex("""\\(?:underbrace|overbrace)\s*\{""")
        var braceGuard = 0
        while (braceGuard++ < 15) {
            val bm = braceWrapCmd.find(s) ?: break
            val bodyGroup = readBraceGroup(s, bm.range.last) ?: break
            var cursor = skipSpaces(s, bodyGroup.second)
            var label = ""
            if (cursor < s.length && (s[cursor] == '_' || s[cursor] == '^')) {
                cursor = skipSpaces(s, cursor + 1)
                val labelGroup = readBraceGroup(s, cursor)
                if (labelGroup != null) {
                    label = labelGroup.first.trim()
                    cursor = labelGroup.second
                }
            }
            val replacement = if (label.isNotEmpty()) "${bodyGroup.first} ($label)" else bodyGroup.first
            s = s.substring(0, bm.range.first) + replacement + s.substring(cursor)
        }

        // Remove spacing/sizing directives
        s = s.replace(Regex("""\\(left|right|big|Big|bigg|Bigg|displaystyle|textstyle|scriptstyle|limits|nolimits)\b"""), "")
            .replace("\\,", " ")
            .replace("\\;", " ")
            .replace("\\:", " ")
            .replace("\\!", "")
            .replace("\\ ", " ")
            .replace("~", " ")
            .replace("\\%", "%")
            .replace("\\$", "$")
            .replace("\\{", "{")
            .replace("\\}", "}")
            .replace("\\_", "_")

        // Unwrap text/font commands recursively (\text{...}, \mathrm{...}, \mathbf{...}, etc.)
        val unwrapCmd = Regex("""\\(text|textbf|textit|textrm|mathrm|mathbf|mathit|mathsf|mathtt|mathcal|mathbb|operatorname|boldsymbol|boxed)\s*\{""")
        var guard = 0
        while (guard++ < 25) {
            val m = unwrapCmd.find(s) ?: break
            val braceIdx = m.range.last
            val group = readBraceGroup(s, braceIdx) ?: break
            val cmd = m.groupValues[1]
            val inner = if (cmd == "mathbb") {
                when (group.first.trim()) {
                    "R" -> "ℝ"
                    "N" -> "ℕ"
                    "Z" -> "ℤ"
                    "Q" -> "ℚ"
                    "C" -> "ℂ"
                    else -> group.first
                }
            } else {
                group.first
            }
            s = s.substring(0, m.range.first) + inner + s.substring(group.second)
        }

        // Convert accents (\vec{x}, \hat{i}, \bar{x}, \overline{AB})
        val accentCmd = Regex("""\\(vec|hat|bar|overline|tilde|dot)\s*\{""")
        guard = 0
        while (guard++ < 20) {
            val m = accentCmd.find(s) ?: break
            val group = readBraceGroup(s, m.range.last) ?: break
            val inner = formatMathExpression(group.first)
            val decorated = when (m.groupValues[1]) {
                "vec" -> if (inner.length == 1) "${inner}\u20D7" else "vec($inner)"
                "hat" -> "${inner}\u0302"
                "bar", "overline" -> if (inner.length == 1) "${inner}\u0304" else "(${inner})\u0304"
                "tilde" -> if (inner.length == 1) "${inner}\u0303" else "~$inner"
                "dot" -> if (inner.length == 1) "${inner}\u0307" else inner
                else -> inner
            }
            s = s.substring(0, m.range.first) + decorated + s.substring(group.second)
        }

        // Replace \frac{a}{b} / \dfrac{a}{b} / \tfrac{a}{b}
        val fracCmd = Regex("""\\d?t?frac\b""")
        guard = 0
        while (guard++ < 30) {
            val m = fracCmd.find(s) ?: break
            val numStart = skipSpaces(s, m.range.last + 1)
            val numGroup = readBraceGroup(s, numStart) ?: break
            val denStart = skipSpaces(s, numGroup.second)
            val denGroup = readBraceGroup(s, denStart) ?: break

            val num = formatMathExpression(numGroup.first)
            val den = formatMathExpression(denGroup.first)
            val replacement = commonFractions[num to den]
                ?: "${wrapIfCompound(num)} / ${wrapIfCompound(den)}"
            s = s.substring(0, m.range.first) + replacement + s.substring(denGroup.second)
        }

        // Replace \sqrt[n]{x} and \sqrt{x}
        val sqrtCmd = Regex("""\\sqrt\b""")
        guard = 0
        while (guard++ < 25) {
            val m = sqrtCmd.find(s) ?: break
            var cursor = skipSpaces(s, m.range.last + 1)
            var rootPrefix = "√"
            if (cursor < s.length && s[cursor] == '[') {
                val close = s.indexOf(']', cursor + 1)
                if (close > cursor) {
                    val rootIndex = formatMathExpression(s.substring(cursor + 1, close)).trim()
                    rootPrefix = when (rootIndex) {
                        "2" -> "√"
                        "3" -> "∛"
                        "4" -> "∜"
                        else -> (toUnicodeSuperscript(rootIndex) ?: rootIndex) + "√"
                    }
                    cursor = skipSpaces(s, close + 1)
                }
            }
            val bodyGroup = readBraceGroup(s, cursor)
            if (bodyGroup != null) {
                val inner = formatMathExpression(bodyGroup.first)
                val formatted = if (inner.length == 1 && inner[0].isLetterOrDigit()) {
                    "$rootPrefix$inner"
                } else {
                    "$rootPrefix($inner)"
                }
                s = s.substring(0, m.range.first) + formatted + s.substring(bodyGroup.second)
            } else {
                s = s.substring(0, m.range.first) + rootPrefix + s.substring(m.range.last + 1)
            }
        }

        // Replace common `^\circ` / `^{\circ}` directly with degree symbol before symbol pass
        s = s.replace("^{\\circ}", "°")
            .replace("^\\circ", "°")
            .replace("^{\\degree}", "°")
            .replace("^\\degree", "°")

        // Replace LaTeX symbol commands. `latexSymbols` is carefully ORDERED so that every
        // command which is a letter-prefix of a longer one (e.g. \cdot vs \cdots, \in vs
        // \infty/\int, \le vs \leq/\leftarrow) is placed strictly AFTER that longer sibling —
        // the longer command always gets first chance to match and consume its full text.
        // Because of that, we must NOT also require "not followed by a letter" here: real
        // LaTeX is frequently glued directly to the next symbol with no space at all (e.g.
        // "\vec{a}\cdot\vec{c}", which after accent conversion looks like "a⃗\cdotc⃗") — a
        // letter-boundary guard would wrongly skip \cdot there and leave the literal word
        // "cdot" behind instead of "·". The ordering above is what keeps this safe.
        for ((cmd, uni) in latexSymbols) {
            val escaped = Regex.escape(cmd)
            s = s.replace(Regex(escaped), uni)
        }

        // Convert superscripts ^{...} and ^x
        s = replaceScriptGroups(s, '^', ::toUnicodeSuperscript)
        // Convert subscripts _{...} and _x
        s = replaceScriptGroups(s, '_', ::toUnicodeSubscript)

        // Clean leftover standalone braces used purely for LaTeX grouping
        s = s.replace("{", "").replace("}", "")

        // Never leak \underbrace / \overbrace construct names as literal text.
        s = s.replace(Regex("""\\(?:underbrace|overbrace)\b"""), "")

        // Drop any unknown leftover \command backslash prefix gently (keep word readable)
        s = s.replace(Regex("""\\([A-Za-z]+)"""), "$1")

        // Tidy spacing & ASCII minus next to spaces
        return s.lines().joinToString("\n") { line ->
            line.replace(" - ", " − ")
                .replace(Regex("""[ \t]{2,}"""), " ")
                .trim()
        }.trim()
    }

    private fun replaceScriptGroups(
        input: String,
        marker: Char,
        mapper: (String) -> String?
    ): String {
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c == marker && i + 1 < input.length) {
                val next = input[i + 1]
                if (next == '{') {
                    val group = readBraceGroup(input, i + 1)
                    if (group != null) {
                        val inner = formatMathExpression(group.first)
                        val mapped = mapper(inner)
                        if (mapped != null) {
                            out.append(mapped)
                        } else {
                            out.append(marker).append('(').append(inner).append(')')
                        }
                        i = group.second
                        continue
                    }
                } else if (next.isLetterOrDigit() || next == '+' || next == '-' || next == '−') {
                    // Handle signed 1-2 char simple exponents like ^-2 or ^2
                    if ((next == '-' || next == '+' || next == '−') &&
                        i + 2 < input.length && input[i + 2].isDigit()
                    ) {
                        val token = input.substring(i + 1, i + 3)
                        val mapped = mapper(token)
                        if (mapped != null) {
                            out.append(mapped)
                            i += 3
                            continue
                        }
                    }
                    val mapped = mapper(next.toString())
                    if (mapped != null) {
                        out.append(mapped)
                        i += 2
                        continue
                    }
                }
            }
            out.append(c)
            i++
        }
        return out.toString()
    }

    /**
     * Fixes a narrow, specific AI-output glitch some providers produce: an intended line break
     * survives as the two literal characters backslash+n (what you'd see if a model double-escaped
     * a newline while trying to keep otherwise-plain text or a JSON string valid) instead of a
     * real newline. This turns exactly that pattern back into a real line break.
     *
     * The lookahead deliberately excludes any backslash-n immediately followed by a letter, so
     * real LaTeX commands that start with "n" (`\n`u, `\n`eq, `\n`e, `\n`eg, `\n`abla, `\n`otin)
     * are never touched here — those are handled correctly later by the LaTeX-to-Unicode pass.
     */
    internal fun fixDoubleEscapedNewlines(text: String): String {
        if (!text.contains("\\n")) return text
        return text.replace(Regex("""\\n(?![A-Za-z])"""), "\n")
    }

    /** Strips a leading literal "#".."######" heading marker from one line, keeping its text. */
    private fun stripHeadingHashPrefix(line: String): String {
        val m = headingRegex.matchEntire(line.trim())
        return m?.groupValues?.get(2) ?: line
    }

    /**
     * Drops pure decorative/divider-only lines (e.g. "====", "----", "****", "━━━━") and unwraps
     * literal "### " heading markers, for UI surfaces that render plain `Text()` with no heading
     * style or divider rule of their own (quiz/flashcard cards via [humanizeForPlainText]) — chat
     * already handles both cleanly via [parseBlocks]/`GuruMarkdownText`, this gives plain-text
     * surfaces the same freedom from clutter symbols.
     */
    private fun stripHeadingAndDividerClutter(text: String): String =
        text.lines()
            .filterNot { line ->
                val trimmed = line.trim()
                trimmed.isNotEmpty() && (
                    (decorativeSpamRegex.matches(trimmed) && !hrRegex.matches(trimmed)) ||
                        hrRegex.matches(trimmed)
                    )
            }
            .joinToString("\n") { stripHeadingHashPrefix(it) }

    /**
     * Converts a raw AI response into clean, readable plain text for Clipboard copying
     * (converts LaTeX formulas to crisp Unicode and removes noisy markdown tokens).
     */
    fun toCleanPlainText(raw: String): String {
        val blocks = parseBlocks(raw)
        return blocks.joinToString("\n\n") { block ->
            when (block) {
                is GuruMdBlock.Heading -> stripInlineMarkdown(block.text)
                is GuruMdBlock.Paragraph -> stripInlineMarkdown(block.text)
                is GuruMdBlock.BulletItem -> "• ${stripInlineMarkdown(block.text)}"
                is GuruMdBlock.NumberedItem -> "${block.number} ${stripInlineMarkdown(block.text)}"
                is GuruMdBlock.CodeBlock -> block.code
                is GuruMdBlock.MathBlock -> block.formattedLines.joinToString("\n")
                is GuruMdBlock.BlockQuote -> stripInlineMarkdown(block.text)
                is GuruMdBlock.Table -> buildString {
                    append(block.headers.joinToString(" | ") { stripInlineMarkdown(it) })
                    block.rows.forEach { r ->
                        append("\n")
                        append(r.joinToString(" | ") { stripInlineMarkdown(it) })
                    }
                }
                GuruMdBlock.Divider -> "────────"
            }
        }.trim()
    }

    internal fun stripInlineMarkdown(text: String): String {
        var s = convertInlineMathInText(text)
        s = s.replace(Regex("""\[([^\]]+)\]\((https?://[^)]+)\)"""), "$1 ($2)")
        s = s.replace(Regex("""\*\*\*(.+?)\*\*\*"""), "$1")
        s = s.replace(Regex("""\*\*(.+?)\*\*"""), "$1")
        s = s.replace(Regex("""__(.+?)__"""), "$1")
        s = s.replace(Regex("""~~(.+?)~~"""), "$1")
        s = s.replace(Regex("""`([^`]+)`"""), "$1")
        s = s.replace(Regex("""(?<!\w)\*([^*\n]+)\*(?!\w)"""), "$1")
        s = s.replace("**", "")
        return s.trim()
    }

    /**
     * Flattens raw AI-generated text (markdown + `$$...$$`/`\[...\]` block math + `$...$`/`\(...\)`
     * inline math + loose un-delimited LaTeX like `\sin\theta` or `90^\circ`) into clean, readable
     * plain text for UI surfaces that render a single `Text()` and can't host the full block-based
     * `GuruMarkdownText` renderer — e.g. flashcards and test question cards. Chat already renders
     * math correctly via `GuruMarkdownText`; this gives flashcards/tests the same readability.
     */
    internal fun humanizeForPlainText(raw: String): String {
        if (raw.isBlank()) return raw
        return try {
            var s = fixDoubleEscapedNewlines(raw)
            // Quiz/flashcard answers rarely need a heading or a divider rule, but when a model
            // adds one anyway (e.g. "### Given" or a "----" separator line inside a long/short
            // reference answer), this plain-text surface has no heading style or divider widget to
            // render it with — so drop the clutter symbols instead of showing them literally.
            s = stripHeadingAndDividerClutter(s)
            // Flatten $$ ... $$ and \[ ... \] block math the same way inline math gets flattened —
            // these show up often in AI-authored test questions (e.g. "$$\tau_{max} = pE$$").
            s = Regex("""\$\$(.+?)\$\$""", RegexOption.DOT_MATCHES_ALL).replace(s) { m -> formatMathExpression(m.groupValues[1]) }
            s = Regex("""\\\[(.+?)\\]""", RegexOption.DOT_MATCHES_ALL).replace(s) { m -> formatMathExpression(m.groupValues[1]) }
            // Inline $...$ / \(...\) math plus any remaining bare backslash commands (\theta, \circ, …).
            s = formatLooseLatexOutsideCode(s)
            // Strip leftover markdown emphasis so it never leaks onto the screen as literal asterisks.
            s = s.replace(Regex("""\*\*\*(.+?)\*\*\*"""), "$1")
                .replace(Regex("""\*\*(.+?)\*\*"""), "$1")
                .replace(Regex("""__(.+?)__"""), "$1")
                .replace(Regex("""~~(.+?)~~"""), "$1")
                .replace(Regex("""`([^`]+)`"""), "$1")
                .replace(Regex("""(?<!\w)\*([^*\n]+)\*(?!\w)"""), "$1")
                .replace("**", "")
            s.trim()
        } catch (t: Throwable) {
            // Never let math humanizing crash a flashcard/question screen — show the raw text.
            raw
        }
    }

    /** Replaces inline `\(...\)` and `$...$` math (while protecting currency like `$50`). */
    internal fun convertInlineMathInText(text: String): String {
        var s = text
        // Replace \( ... \)
        s = s.replace(Regex("""\\\((.+?)\\\)""")) { m ->
            formatMathExpression(m.groupValues[1])
        }
        // Replace single-dollar inline math $...$ (skip if preceded by digit or currency like "$50 and $60")
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            if (s[i] == '$' && (i == 0 || s[i - 1] != '\\') && (i + 1 < s.length && s[i + 1] != '$')) {
                val close = findClosingInlineDollar(s, i + 1)
                if (close > i + 1) {
                    val expr = s.substring(i + 1, close)
                    // Always drop the $...$ delimiters once a well-formed inline-math span is
                    // found (currency-like spans were already excluded above by
                    // findClosingInlineDollar) — even plain variable names with no LaTeX commands
                    // inside (e.g. "$AB$", "$BA$") must never show raw dollar signs on screen.
                    // formatMathExpression is a safe no-op on already-plain text like "AB".
                    sb.append(formatMathExpression(expr))
                    i = close + 1
                    continue
                }
            }
            sb.append(s[i])
            i++
        }
        return sb.toString()
    }

    private fun findClosingInlineDollar(s: String, start: Int): Int {
        var i = start
        while (i < s.length) {
            if (s[i] == '\n') return -1
            if (s[i] == '$' && s[i - 1] != '\\') {
                // Reject "$50 ... $60" where closing $ is immediately followed by a digit
                if (i + 1 < s.length && s[i + 1].isDigit()) return -1
                // Reject space right after opening or right before closing
                if (s[start] == ' ' || s[i - 1] == ' ') return -1
                return i
            }
            i++
        }
        return -1
    }

    private fun looksLikeMath(expr: String): Boolean {
        val t = expr.trim()
        if (t.isEmpty()) return false
        // Plain currency number like "50" or "12.99" is not a formula
        if (Regex("""^\d[\d,.]*$""").matches(t)) return false
        return t.any { it in "\\^_=+-*/<>()[]{}" } ||
            Regex("""^[A-Za-z](\d)?$""").matches(t)
    }

    /**
     * Parses raw Markdown + LaTeX math text into clean UI blocks for Compose rendering.
     */
    fun parseBlocks(rawInput: String): List<GuruMdBlock> = try {
        parseBlocksImpl(rawInput)
    } catch (t: Throwable) {
        // Never let markdown parsing kill the chat screen — fall back to plain text.
        listOf(GuruMdBlock.Paragraph(rawInput))
    }

    private fun parseBlocksImpl(rawInput: String): List<GuruMdBlock> {
        val normalized = rawInput
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        if (normalized.isEmpty()) return emptyList()

        val lines = normalized.lines()
        val blocks = mutableListOf<GuruMdBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // Skip noisy ASCII separator spam like "==========" or "~~~~~~~~"
            if (decorativeSpamRegex.matches(trimmed) && !hrRegex.matches(trimmed)) {
                i++
                continue
            }

            // Fenced code blocks ```lang ... ```
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim().lowercase()
                val buf = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    if (buf.isNotEmpty()) buf.append('\n')
                    buf.append(lines[i])
                    i++
                }
                if (i < lines.size) i++ // consume closing ```
                val code = buf.toString().trimEnd()
                if (lang == "math" || lang == "latex" || lang == "tex") {
                    val formatted = formatMathExpression(code).lines().filter { it.isNotBlank() }
                    if (formatted.isNotEmpty()) blocks.add(GuruMdBlock.MathBlock(code, formatted))
                } else if (code.isNotBlank()) {
                    blocks.add(GuruMdBlock.CodeBlock(lang, code))
                }
                continue
            }

            // Block math: $$ ... $$ (single-line or multi-line)
            if (trimmed.startsWith("$$")) {
                val rawMath = if (trimmed.length > 4 && trimmed.endsWith("$$")) {
                    i++
                    trimmed.removePrefix("$$").removeSuffix("$$").trim()
                } else {
                    val buf = StringBuilder(trimmed.removePrefix("$$").trim())
                    i++
                    var guardLines = 0
                    while (i < lines.size) {
                        val cur = lines[i].trim()
                        if (cur.endsWith("$$")) {
                            val before = cur.removeSuffix("$$").trim()
                            if (before.isNotEmpty()) {
                                if (buf.isNotEmpty()) buf.append('\n')
                                buf.append(before)
                            }
                            i++
                            break
                        }
                        // Defensive guard: a missing closing "$$" must never swallow the rest of
                        // the message into one giant, half-blank formula box. If a blank line, a
                        // new block-math opener, or a runaway line count shows up first, treat the
                        // "$$" as unterminated and stop here — the accumulated text still renders
                        // as a (possibly incomplete) formula, and parsing resumes normally after it.
                        if (cur.isEmpty() || cur.startsWith("$$") || cur.startsWith("\\[") || guardLines >= 24) {
                            break
                        }
                        if (buf.isNotEmpty()) buf.append('\n')
                        buf.append(cur)
                        i++
                        guardLines++
                    }
                    buf.toString().trim()
                }
                if (rawMath.isNotBlank()) {
                    val formatted = rawMath
                        .replace("\\\\", "\n")
                        .lines()
                        .map { formatMathExpression(it) }
                        .filter { it.isNotBlank() }
                    blocks.add(GuruMdBlock.MathBlock(rawMath, formatted.ifEmpty { listOf(rawMath) }))
                }
                continue
            }

            // Block math: \[ ... \]
            if (trimmed.startsWith("\\[")) {
                val rawMath = if (trimmed.length > 4 && trimmed.endsWith("\\]")) {
                    i++
                    trimmed.removePrefix("\\[").removeSuffix("\\]").trim()
                } else {
                    val buf = StringBuilder(trimmed.removePrefix("\\[").trim())
                    i++
                    var guardLines = 0
                    while (i < lines.size) {
                        val cur = lines[i].trim()
                        if (cur.endsWith("\\]")) {
                            val before = cur.removeSuffix("\\]").trim()
                            if (before.isNotEmpty()) {
                                if (buf.isNotEmpty()) buf.append('\n')
                                buf.append(before)
                            }
                            i++
                            break
                        }
                        // Same defensive guard as the "$$" block reader above — never let a
                        // missing closing "\]" swallow the rest of the message.
                        if (cur.isEmpty() || cur.startsWith("$$") || cur.startsWith("\\[") || guardLines >= 24) {
                            break
                        }
                        if (buf.isNotEmpty()) buf.append('\n')
                        buf.append(cur)
                        i++
                        guardLines++
                    }
                    buf.toString().trim()
                }
                if (rawMath.isNotBlank()) {
                    val formatted = rawMath
                        .replace("\\\\", "\n")
                        .lines()
                        .map { formatMathExpression(it) }
                        .filter { it.isNotBlank() }
                    blocks.add(GuruMdBlock.MathBlock(rawMath, formatted.ifEmpty { listOf(rawMath) }))
                }
                continue
            }

            // Horizontal divider
            if (hrRegex.matches(trimmed)) {
                blocks.add(GuruMdBlock.Divider)
                i++
                continue
            }

            // Headings (# to ######)
            val headingMatch = headingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                val level = headingMatch.groupValues[1].length
                val title = headingMatch.groupValues[2].trim().trimEnd('#').trim()
                if (title.isNotEmpty()) {
                    blocks.add(GuruMdBlock.Heading(level, title))
                }
                i++
                continue
            }

            // Markdown table (header line + separator line)
            if (trimmed.contains('|') && i + 1 < lines.size && tableSepRegex.matches(lines[i + 1].trim())) {
                val headers = splitTableRow(trimmed)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().contains('|') && lines[i].trim().isNotEmpty()) {
                    rows.add(splitTableRow(lines[i].trim()))
                    i++
                }
                if (headers.isNotEmpty()) {
                    blocks.add(GuruMdBlock.Table(headers, rows))
                }
                continue
            }

            // Blockquote
            if (trimmed.startsWith(">")) {
                val qBuf = StringBuilder()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    val text = lines[i].trim().removePrefix(">").trim()
                    if (qBuf.isNotEmpty()) qBuf.append('\n')
                    qBuf.append(text)
                    i++
                }
                if (qBuf.isNotBlank()) blocks.add(GuruMdBlock.BlockQuote(qBuf.toString()))
                continue
            }

            // Bullet list item
            val bulletMatch = bulletRegex.matchEntire(line)
            if (bulletMatch != null) {
                val indent = (bulletMatch.groupValues[1].length / 2).coerceIn(0, 3)
                blocks.add(GuruMdBlock.BulletItem(bulletMatch.groupValues[2].trim(), indent))
                i++
                continue
            }

            // Numbered list item
            val numMatch = numberedRegex.matchEntire(line)
            if (numMatch != null) {
                val indent = (numMatch.groupValues[1].length / 2).coerceIn(0, 3)
                blocks.add(GuruMdBlock.NumberedItem(numMatch.groupValues[2], numMatch.groupValues[3].trim(), indent))
                i++
                continue
            }

            // Standalone raw LaTeX line with \frac / \sqrt / \sum / \int even without $$ delimiters
            if (trimmed.startsWith("\\") &&
                (trimmed.contains("\\frac") || trimmed.contains("\\sqrt") || trimmed.contains("\\sum") || trimmed.contains("\\int"))
            ) {
                val formatted = formatMathExpression(trimmed).lines().filter { it.isNotBlank() }
                blocks.add(GuruMdBlock.MathBlock(trimmed, formatted))
                i++
                continue
            }

            // Regular paragraph — coalesce consecutive plain text lines
            val pBuf = StringBuilder(trimmed)
            i++
            while (i < lines.size) {
                val nextLine = lines[i]
                val nt = nextLine.trim()
                if (nt.isEmpty() ||
                    nt.startsWith("```") ||
                    nt.startsWith("$$") ||
                    nt.startsWith("\\[") ||
                    nt.startsWith(">") ||
                    headingRegex.matches(nt) ||
                    bulletRegex.matches(nextLine) ||
                    numberedRegex.matches(nextLine) ||
                    hrRegex.matches(nt) ||
                    decorativeSpamRegex.matches(nt) ||
                    (nt.contains('|') && i + 1 < lines.size && tableSepRegex.matches(lines[i + 1].trim()))
                ) {
                    break
                }
                pBuf.append('\n').append(nt)
                i++
            }
            blocks.add(GuruMdBlock.Paragraph(pBuf.toString()))
        }

        return blocks
    }

    private fun splitTableRow(row: String): List<String> =
        row.trim()
            .removePrefix("|")
            .removeSuffix("|")
            .split('|')
            .map { it.trim() }

    /**
     * Converts inline Markdown & inline LaTeX formulas into a clean styled [AnnotatedString]
     * with bold, italic, inline code chips, highlighted math, and zero raw markdown clutter.
     */
    fun buildInlineAnnotated(
        rawText: String,
        bodyColor: Color,
        boldColor: Color = FocusPalette.TextPrimary,
        codeBg: Color = FocusPalette.CardSoft,
        codeColor: Color = if (FocusPalette.isDarkMode) Color(0xFFFFA07A) else Color(0xFFB83B18),
        mathColor: Color = if (FocusPalette.isDarkMode) Color(0xFFC4B5FD) else Color(0xFF4C1D95),
        linkColor: Color = FocusPalette.Violet
    ): AnnotatedString = try {
        buildInlineAnnotatedImpl(rawText, bodyColor, boldColor, codeBg, codeColor, mathColor, linkColor)
    } catch (t: Throwable) {
        // Never let inline styling crash the chat — fall back to plain text.
        AnnotatedString(rawText)
    }

    private fun buildInlineAnnotatedImpl(
        rawText: String,
        bodyColor: Color,
        boldColor: Color,
        codeBg: Color,
        codeColor: Color,
        mathColor: Color,
        linkColor: Color
    ): AnnotatedString = buildAnnotatedString {
        // Also normalize raw backslashed symbols if a model emitted "\times" or "\frac{a}{b}" outside $...$
        val hasLooseLatex = rawText.contains("\\frac") || rawText.contains("\\sqrt") ||
            rawText.contains("\\times") || rawText.contains("\\div") || rawText.contains("\\pm") ||
            rawText.contains("\\theta") || rawText.contains("\\pi") || rawText.contains("\\alpha") ||
            rawText.contains("\\beta") || rawText.contains("\\Delta") || rawText.contains("\\rightarrow") ||
            rawText.contains("\\leq") || rawText.contains("\\geq") || rawText.contains("\\neq") ||
            rawText.contains("\\approx") || rawText.contains("\\infty") || rawText.contains("\\cdot") ||
            rawText.contains("\\underbrace") || rawText.contains("\\overbrace")
        val text = if (hasLooseLatex && !rawText.contains('`')) {
            formatLooseLatexOutsideCode(rawText)
        } else {
            rawText
        }

        var i = 0
        val n = text.length
        while (i < n) {
            // Inline LaTeX \( ... \)
            if (text.startsWith("\\(", i)) {
                val close = text.indexOf("\\)", i + 2)
                if (close > i + 2) {
                    val math = formatMathExpression(text.substring(i + 2, close))
                    withStyle(SpanStyle(color = mathColor, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.SansSerif)) {
                        append(math)
                    }
                    i = close + 2
                    continue
                }
            }

            // Inline LaTeX $ ... $
            if (text[i] == '$' && (i == 0 || text[i - 1] != '\\') && (i + 1 < n && text[i + 1] != '$')) {
                val close = findClosingInlineDollar(text, i + 1)
                if (close > i + 1) {
                    val inner = text.substring(i + 1, close)
                    if (looksLikeMath(inner)) {
                        withStyle(SpanStyle(color = mathColor, fontWeight = FontWeight.SemiBold)) {
                            append(formatMathExpression(inner))
                        }
                        i = close + 1
                        continue
                    }
                }
            }

            // Inline code `...`
            if (text[i] == '`') {
                val close = text.indexOf('`', i + 1)
                if (close > i + 1) {
                    val code = text.substring(i + 1, close)
                    withStyle(
                        SpanStyle(
                            color = codeColor,
                            background = codeBg,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.5.sp
                        )
                    ) {
                        append(" $code ")
                    }
                    i = close + 1
                    continue
                }
            }

            // Bold + Italic ***...***
            if (text.startsWith("***", i)) {
                val close = text.indexOf("***", i + 3)
                if (close > i + 3) {
                    withStyle(SpanStyle(color = boldColor, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                        append(convertInlineMathInText(text.substring(i + 3, close)))
                    }
                    i = close + 3
                    continue
                }
            }

            // Bold **...**
            if (text.startsWith("**", i)) {
                val close = text.indexOf("**", i + 2)
                if (close > i + 2) {
                    val inner = text.substring(i + 2, close)
                    withStyle(SpanStyle(color = boldColor, fontWeight = FontWeight.Bold)) {
                        append(convertInlineMathInText(inner).replace("`", ""))
                    }
                    i = close + 2
                    continue
                } else {
                    // Strip stray unmatched "**" so raw markdown never leaks onto the screen
                    i += 2
                    continue
                }
            }

            // Bold __...__
            if (text.startsWith("__", i)) {
                val close = text.indexOf("__", i + 2)
                if (close > i + 2) {
                    withStyle(SpanStyle(color = boldColor, fontWeight = FontWeight.Bold)) {
                        append(convertInlineMathInText(text.substring(i + 2, close)))
                    }
                    i = close + 2
                    continue
                }
            }

            // Strikethrough ~~...~~
            if (text.startsWith("~~", i)) {
                val close = text.indexOf("~~", i + 2)
                if (close > i + 2) {
                    withStyle(SpanStyle(color = bodyColor.copy(alpha = 0.65f), textDecoration = TextDecoration.LineThrough)) {
                        append(text.substring(i + 2, close))
                    }
                    i = close + 2
                    continue
                }
            }

            // Italic *...* (only when not surrounded by spaces like "3 * 4")
            if (text[i] == '*' && i + 1 < n && text[i + 1] != ' ' && text[i + 1] != '*') {
                val close = text.indexOf('*', i + 1)
                if (close > i + 1 && text[close - 1] != ' ' && (close + 1 >= n || text[close + 1] != '*')) {
                    withStyle(SpanStyle(color = bodyColor, fontStyle = FontStyle.Italic)) {
                        append(convertInlineMathInText(text.substring(i + 1, close)))
                    }
                    i = close + 1
                    continue
                }
            }

            // Markdown link [label](url)
            if (text[i] == '[') {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = text.substring(i + 1, closeBracket)
                        val url = text.substring(closeBracket + 2, closeParen).trim()
                        if (isSafeExternalWebUrl(url)) {
                            withLink(
                                LinkAnnotation.Url(
                                    url = url,
                                    styles = TextLinkStyles(
                                        style = SpanStyle(
                                            color = linkColor,
                                            textDecoration = TextDecoration.Underline,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                )
                            ) {
                                append(label)
                            }
                            i = closeParen + 1
                            continue
                        }
                    }
                }
            }

            // Replace stray ASCII multiplication ` * ` between numbers cleanly (keeps * formatting intact)
            append(text[i])
            i++
        }
    }

    private fun formatLooseLatexOutsideCode(text: String): String {
        var s = convertInlineMathInText(text)
        // Same \left/\right sizing-modifier strip as in formatMathExpression above -- otherwise
        // an inline expression like \left(x+1\right)^2 would leak the literal words "left(" / "right)".
        s = s.replace(Regex("""\\left(?![A-Za-z])"""), "").replace(Regex("""\\right(?![A-Za-z])"""), "")
        // \underbrace{X}_{Y} / \overbrace{X}^{Y} → X (Y): keep the label, never the command name.
        val braceWrapCmd = Regex("""\\(?:underbrace|overbrace)\s*\{""")
        var braceGuard = 0
        while (braceGuard++ < 15) {
            val bm = braceWrapCmd.find(s) ?: break
            val bodyGroup = readBraceGroup(s, bm.range.last) ?: break
            var cursor = skipSpaces(s, bodyGroup.second)
            var label = ""
            if (cursor < s.length && (s[cursor] == '_' || s[cursor] == '^')) {
                cursor = skipSpaces(s, cursor + 1)
                val labelGroup = readBraceGroup(s, cursor)
                if (labelGroup != null) {
                    label = formatMathExpression(labelGroup.first).trim()
                    cursor = labelGroup.second
                }
            }
            val replacement = if (label.isNotEmpty()) "${bodyGroup.first} ($label)" else bodyGroup.first
            s = s.substring(0, bm.range.first) + replacement + s.substring(cursor)
        }
        // Only apply symbol/frac/sqrt conversion to remaining backslash commands while keeping **bold** intact
        val fracCmd = Regex("""\\d?t?frac\b""")
        var guard = 0
        while (guard++ < 15) {
            val m = fracCmd.find(s) ?: break
            val numStart = skipSpaces(s, m.range.last + 1)
            val numGroup = readBraceGroup(s, numStart) ?: break
            val denStart = skipSpaces(s, numGroup.second)
            val denGroup = readBraceGroup(s, denStart) ?: break
            val num = formatMathExpression(numGroup.first)
            val den = formatMathExpression(denGroup.first)
            val rep = commonFractions[num to den] ?: "${wrapIfCompound(num)} / ${wrapIfCompound(den)}"
            s = s.substring(0, m.range.first) + rep + s.substring(denGroup.second)
        }
        val sqrtCmd = Regex("""\\sqrt\s*\{""")
        guard = 0
        while (guard++ < 15) {
            val m = sqrtCmd.find(s) ?: break
            val grp = readBraceGroup(s, m.range.last) ?: break
            val inner = formatMathExpression(grp.first)
            val rep = if (inner.length == 1) "√$inner" else "√($inner)"
            s = s.substring(0, m.range.first) + rep + s.substring(grp.second)
        }
        // See the ordering note on the other latexSymbols pass above: the map is ordered
        // longest-prefix-first, so no letter-boundary guard is needed (and one would wrongly
        // skip e.g. backslash-cdot when it is glued directly to the next symbol with no space).
        for ((cmd, uni) in latexSymbols) {
            if (s.contains(cmd)) {
                s = s.replace(Regex(Regex.escape(cmd)), uni)
            }
        }
        // Never leak \underbrace / \overbrace construct names as literal text.
        s = s.replace(Regex("""\\(?:underbrace|overbrace)\b"""), "")
        return s
    }
}

/**
 * Clean, ChatGPT-grade rich Markdown & Math Formula renderer for AI Tutor replies.
 */
@Composable
internal fun GuruMarkdownText(
    text: String,
    accent: Color = FocusPalette.Cyan,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val blocks = remember(text) { GuruMathAndMarkdown.parseBlocks(text) }
    val isDark = FocusPalette.isDarkMode
    val bodyColor = FocusPalette.TextPrimary
    val focusSafeUriHandler = remember(context) {
        object : UriHandler {
            override fun openUri(uri: String) {
                openExternalWebUrlSafe(context, uri)
            }
        }
    }

    CompositionLocalProvider(LocalUriHandler provides focusSafeUriHandler) {
        SelectionContainer {
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            blocks.forEach { block ->
                when (block) {
                    is GuruMdBlock.Heading -> {
                        val (fontSize, lineHeight, topPad) = when (block.level) {
                            1 -> Triple(21.sp, 29.sp, 8.dp)
                            2 -> Triple(19.sp, 27.sp, 6.dp)
                            3 -> Triple(17.5.sp, 25.sp, 4.dp)
                            else -> Triple(16.5.sp, 24.sp, 2.dp)
                        }
                        val styled = remember(block.text, isDark) {
                            GuruMathAndMarkdown.buildInlineAnnotated(
                                rawText = block.text,
                                bodyColor = FocusPalette.TextPrimary,
                                boldColor = FocusPalette.TextPrimary
                            )
                        }
                        Column(modifier = Modifier.padding(top = topPad)) {
                            Text(
                                text = styled,
                                color = FocusPalette.TextPrimary,
                                fontSize = fontSize,
                                lineHeight = lineHeight,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp
                            )
                            if (block.level <= 2) {
                                Spacer(Modifier.height(4.dp))
                                HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.55f))
                            }
                        }
                    }

                    is GuruMdBlock.Paragraph -> {
                        val styled = remember(block.text, isDark) {
                            GuruMathAndMarkdown.buildInlineAnnotated(
                                rawText = block.text,
                                bodyColor = bodyColor
                            )
                        }
                        Text(
                            text = styled,
                            color = bodyColor,
                            fontSize = 16.sp,
                            lineHeight = 26.sp,
                            letterSpacing = 0.12.sp
                        )
                    }

                    is GuruMdBlock.BulletItem -> {
                        val styled = remember(block.text, isDark) {
                            GuruMathAndMarkdown.buildInlineAnnotated(
                                rawText = block.text,
                                bodyColor = bodyColor
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 14).dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 10.dp, end = 10.dp)
                                    .size(if (block.indentLevel == 0) 6.dp else 5.dp)
                                    .background(
                                        if (block.indentLevel == 0) accent else FocusPalette.TextSecondary,
                                        CircleShape
                                    )
                            )
                            Text(
                                text = styled,
                                color = bodyColor,
                                fontSize = 16.sp,
                                lineHeight = 26.sp,
                                letterSpacing = 0.1.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is GuruMdBlock.NumberedItem -> {
                        val styled = remember(block.text, isDark) {
                            GuruMathAndMarkdown.buildInlineAnnotated(
                                rawText = block.text,
                                bodyColor = bodyColor
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 14).dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = block.number,
                                color = accent,
                                fontSize = 15.5.sp,
                                lineHeight = 26.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .widthIn(min = 24.dp)
                                    .padding(end = 6.dp)
                            )
                            Text(
                                text = styled,
                                color = bodyColor,
                                fontSize = 16.sp,
                                lineHeight = 26.sp,
                                letterSpacing = 0.1.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is GuruMdBlock.MathBlock -> {
                        FormulaCard(
                            raw = block.raw,
                            formattedLines = block.formattedLines,
                            accent = FocusPalette.Cyan,
                            onCopy = {
                                copyTextQuick(context, block.formattedLines.joinToString("\n"), "Formula copied")
                            }
                        )
                    }

                    is GuruMdBlock.CodeBlock -> {
                        if (block.language == "graph" || block.language == "plot") {
                            InlineMathGraphCard(block.code, accent)
                        } else {
                            CodeSnippetCard(
                                language = block.language,
                                code = block.code,
                                onCopy = { copyTextQuick(context, block.code, "Code copied") }
                            )
                        }
                    }

                    is GuruMdBlock.BlockQuote -> {
                        val styled = remember(block.text, isDark) {
                            GuruMathAndMarkdown.buildInlineAnnotated(
                                rawText = block.text,
                                bodyColor = FocusPalette.TextSecondary
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .clip(RoundedCornerShape(10.dp))
                                .background(accent.copy(alpha = 0.08f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.5.dp)
                                    .fillMaxHeight()
                                    .background(accent)
                            )
                            Text(
                                text = styled,
                                color = FocusPalette.TextSecondary,
                                fontSize = 15.sp,
                                lineHeight = 24.sp,
                                fontStyle = FontStyle.Italic,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }

                    is GuruMdBlock.Table -> {
                        MarkdownTableCard(headers = block.headers, rows = block.rows)
                    }

                    GuruMdBlock.Divider -> {
                        HorizontalDivider(
                            color = FocusPalette.Border.copy(alpha = 0.8f),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun InlineMathGraphCard(code: String, accent: Color) {
    val context = LocalContext.current
    val parsed = remember(code) { runCatching { MathExprParser.parseGraphCodeBlock(code) }.getOrNull() }
    var rendered by remember(code) { mutableStateOf<RenderedBitmapFile?>(null) }
    var finished by remember(code) { mutableStateOf(false) }
    LaunchedEffect(code) {
        if (parsed != null && parsed.equations.isNotEmpty()) {
            rendered = withContext(Dispatchers.Default) {
                runCatching {
                    GuruStudyDiagramRenderer.renderMathGraph(
                        context.applicationContext,
                        parsed.equations,
                        parsed.title,
                        sketchStyle = parsed.sketchStyle,
                        xRange = if (parsed.xMin != null && parsed.xMax != null) parsed.xMin to parsed.xMax else null,
                        yRange = if (parsed.yMin != null && parsed.yMax != null) parsed.yMin to parsed.yMax else null,
                        cacheOnly = true
                    )
                }.getOrNull()
            }
        }
        finished = true
    }
    DisposableEffect(rendered?.path) {
        val temporaryPath = rendered?.path
        onDispose { if (temporaryPath != null) runCatching { File(temporaryPath).delete() } }
    }
    Surface(
        color = FocusPalette.Surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, FocusPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text((parsed?.title ?: "").ifBlank { "Graph" }, color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            val result = rendered
            when {
                result != null -> {
                    AsyncChatThumbnail(result.path, 720, Modifier.fillMaxWidth().aspectRatio(720f / 540f))
                    parsed?.equations.orEmpty().forEachIndexed { index, eq ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).background(Color(GRAPH_CURVE_COLORS[index % GRAPH_CURVE_COLORS.size].argb), CircleShape))
                            Spacer(Modifier.width(7.dp))
                            Text(eq.displayLabel, color = FocusPalette.TextPrimary, fontSize = 12.sp)
                        }
                    }
                }
                !finished -> Text("Drawing graph…", color = FocusPalette.TextMuted, fontSize = 12.sp)
                else -> {
                    Text("Could not parse this graph. Check the equations:", color = FocusPalette.TextMuted, fontSize = 12.sp)
                    Text(code, color = FocusPalette.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun FormulaCard(
    raw: String,
    formattedLines: List<String>,
    accent: Color,
    onCopy: () -> Unit
) {
    // Pair raw/formatted lines, splitting "A or B" alternatives onto separate rows so each
    // side can render as a stacked fraction instead of one long cut-off line.
    val (rawLines, pairedFormatted) = remember(raw, formattedLines) {
        val baseRaw = raw.replace("\\\\", "\n").lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (baseRaw.size != formattedLines.size) {
            baseRaw to formattedLines
        } else {
            val outRaw = mutableListOf<String>()
            val outFmt = mutableListOf<String>()
            val orSplit = Regex("""\s+or\s+""")
            val orWrap = Regex("""\\(?:text|mathrm|mathbf|operatorname)\s*\{\s*or\s*\}""", RegexOption.IGNORE_CASE)
            baseRaw.forEachIndexed { idx, rLine ->
                val fLine = formattedLines[idx]
                val rParts = rLine.replace(orWrap, " or ").split(orSplit)
                val fParts = fLine.replace(orWrap, " or ").split(orSplit)
                if (rParts.size > 1 && rParts.size == fParts.size) {
                    rParts.forEachIndexed { i, part ->
                        if (i > 0) {
                            outRaw.add("or")
                            outFmt.add("or")
                        }
                        outRaw.add(part.trim())
                        outFmt.add(fParts[i].trim())
                    }
                } else {
                    outRaw.add(rLine)
                    outFmt.add(fLine)
                }
            }
            outRaw to outFmt
        }
    }
    Surface(
        color = FocusPalette.Surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, FocusPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(FocusPalette.CardSoft)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "FORMULA",
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.9.sp
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onCopy)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy formula",
                        tint = FocusPalette.TextSecondary,
                        modifier = Modifier.size(12.dp)
                    )
                    Text("Copy", color = FocusPalette.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (rawLines.size == pairedFormatted.size) {
                    rawLines.forEachIndexed { idx, rLine ->
                        if (rLine.equals("or", ignoreCase = true)) {
                            Text(
                                text = "or",
                                color = FocusPalette.TextMuted,
                                fontSize = 13.sp,
                                fontStyle = FontStyle.Italic,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                        } else {
                            val stacked = remember(rLine) { GuruMathAndMarkdown.tryExtractStackedFraction(rLine) }
                            if (stacked != null) {
                                StackedFractionRow(stacked)
                            } else {
                                Text(
                                    text = pairedFormatted[idx],
                                    color = FocusPalette.TextPrimary,
                                    fontSize = 18.sp,
                                    lineHeight = 27.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.3.sp
                                )
                            }
                        }
                    }
                } else {
                    pairedFormatted.forEach { fLine ->
                        Text(
                            text = fLine,
                            color = FocusPalette.TextPrimary,
                            fontSize = 18.sp,
                            lineHeight = 27.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.3.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StackedFractionRow(frac: StackedFraction) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (frac.prefix.isNotBlank()) {
            Text(
                text = frac.prefix,
                color = FocusPalette.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Column(
            modifier = Modifier.width(IntrinsicSize.Max),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = frac.numerator,
                color = FocusPalette.TextPrimary,
                fontSize = 16.5.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.8.dp)
                    .background(FocusPalette.Coral)
            )
            Text(
                text = frac.denominator,
                color = FocusPalette.TextPrimary,
                fontSize = 16.5.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        if (frac.suffix.isNotBlank()) {
            Text(
                text = frac.suffix,
                color = FocusPalette.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun CodeSnippetCard(
    language: String,
    code: String,
    onCopy: () -> Unit
) {
    Surface(
        color = Color(0xFF161412),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFF2B2826)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF23201E))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = language.ifBlank { "code" }.uppercase(),
                    color = FocusPalette.CoralMid,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onCopy)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy code",
                        tint = Color(0xFFD6CEC6),
                        modifier = Modifier.size(12.dp)
                    )
                    Text("Copy", color = Color(0xFFD6CEC6), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
            Text(
                text = code,
                color = Color(0xFFF2F5F1),
                fontFamily = FontFamily.Monospace,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp)
            )
        }
    }
}

@Composable
private fun MarkdownTableCard(
    headers: List<String>,
    rows: List<List<String>>
) {
    val colCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0)
    if (colCount == 0) return

    Surface(
        color = FocusPalette.Card,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, FocusPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier
                    .background(FocusPalette.CardSoft)
                    .padding(vertical = 8.dp)
            ) {
                for (c in 0 until colCount) {
                    val cell = headers.getOrNull(c).orEmpty()
                    Text(
                        text = GuruMathAndMarkdown.stripInlineMarkdown(cell),
                        color = FocusPalette.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .widthIn(min = 105.dp, max = 190.dp)
                            .padding(horizontal = 10.dp)
                    )
                }
            }
            HorizontalDivider(color = FocusPalette.Border)
            rows.forEachIndexed { rIdx, row ->
                Row(
                    modifier = Modifier
                        .background(if (rIdx % 2 == 1) FocusPalette.Surface.copy(alpha = 0.65f) else Color.Transparent)
                        .padding(vertical = 8.dp)
                ) {
                    for (c in 0 until colCount) {
                        val cell = row.getOrNull(c).orEmpty()
                        val isDarkCell = FocusPalette.isDarkMode
                        val styled = remember(cell, isDarkCell) {
                            GuruMathAndMarkdown.buildInlineAnnotated(cell, FocusPalette.TextPrimary)
                        }
                        Text(
                            text = styled,
                            color = FocusPalette.TextPrimary,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier
                                .widthIn(min = 105.dp, max = 190.dp)
                                .padding(horizontal = 10.dp)
                        )
                    }
                }
                if (rIdx < rows.lastIndex) {
                    HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.45f))
                }
            }
        }
    }
}

private fun copyTextQuick(context: Context, text: String, toastLabel: String) {
    // S16: this copies AI-generated reply/code text, so route it through the shared helper that
    // marks the clip EXTRA_IS_SENSITIVE (hides the API 33+ clipboard preview) and auto-clears it.
    copySensitiveTextToClipboard(context, toastLabel, text, showToast = false)
    Toast.makeText(context, toastLabel, Toast.LENGTH_SHORT).show()
}
