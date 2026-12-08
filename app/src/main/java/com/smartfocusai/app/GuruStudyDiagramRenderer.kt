package com.smartfocusai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class RenderedBitmapFile(
    val path: String,
    val width: Int,
    val height: Int,
    val summaryMarkdown: String = ""
)

/**
 * Clean **≤ 720p** Android `Canvas` NCERT/textbook study diagram & mathematical graph renderer.
 * - Math equation graphs: **ONLY** grid, axes, tick numbers, key `(x, y)` coordinates & equation (no part-name clutter).
 * - Physics optics ray diagrams: real mirror/lens equation rays with crisp arrowheads & straight pointer-line labels.
 * - Timelines & Flowcharts: razor-sharp vector textbook diagrams with exact typography.
 * - API Diagram Plate composer: frames & downscales AI-generated 2D diagrams strictly to `width ≤ 720 && height ≤ 720`.
 */
internal object GuruStudyDiagramRenderer {

    private val curvePalette: IntArray = GRAPH_CURVE_COLORS.map { it.argb.toInt() }.toIntArray()

    private val colorInk = Color.parseColor("#111827")
    private val colorSlate = Color.parseColor("#475569")
    private val colorMuted = Color.parseColor("#64748B")
    private val colorBorder = Color.parseColor("#CBD5E1")
    private val colorHeaderBg = Color.parseColor("#F8FAFC")
    private val colorGridMinor = Color.parseColor("#EEF2F7")
    private val colorGridMajor = Color.parseColor("#D5DFEC")
    private val colorSketchPaper = Color.parseColor("#FFFDF5")
    private val colorSketchHeader = Color.parseColor("#FAF5E6")
    private val colorSketchGridMinor = Color.parseColor("#EAE7D9")
    private val colorSketchGridMajor = Color.parseColor("#CFD8DC")

    private fun studyImagesDir(context: Context): File =
        File(context.filesDir, "guru_ai_images").apply { if (!exists()) mkdirs() }

    /** Saves a crisp lossless PNG (ideal for vector graphs/ray diagrams with sharp black text on white, ~25–60 KB). */
    private fun savePng(context: Context, bmp: Bitmap, prefix: String): String {
        val file = File(studyImagesDir(context), "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.png")
        try {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            file.writeBytes(out.toByteArray())
            return file.absolutePath
        } catch (e: Exception) {
            runCatching { file.delete() }
            throw e
        }
    }

    /** Saves a compact sharp JPEG (q=91) for shaded raster diagrams (≤720p, ~45–110 KB). */
    private fun saveJpeg(context: Context, bmp: Bitmap, prefix: String): String {
        val file = File(studyImagesDir(context), "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
        try {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 91, out)
            file.writeBytes(out.toByteArray())
            return file.absolutePath
        } catch (e: Exception) {
            runCatching { file.delete() }
            throw e
        }
    }

    // =============================================================================================
    // 1. MATHEMATICAL EQUATION & CONCEPTUAL STUDY GRAPH RENDERER (720 × 540, numbers + equation only)
    // =============================================================================================

    fun renderMathGraph(
        context: Context,
        equations: List<ParsedMathEquation>,
        titleHint: String = "",
        sketchStyle: Boolean = false,
        xRange: Pair<Double, Double>? = null,
        yRange: Pair<Double, Double>? = null,
        cacheOnly: Boolean = false
    ): RenderedBitmapFile? {
        if (equations.isEmpty()) return null
        val w = 720
        val h = 540
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            canvas.drawColor(if (sketchStyle) colorSketchPaper else Color.WHITE)

            val padL = 56f
            val padR = 26f
            // Two legend columns; leave enough room for every equation, never silently drop one.
            val padT = maxOf(66f, 35f + ((equations.size + 1) / 2) * 21f)
            val padB = 42f
            val plotRect = RectF(padL, padT, w - padR, h - padB)
            val plotW = plotRect.width().toDouble()
            val plotH = plotRect.height().toDouble()

            val usesTrig = equations.any { it is ParsedMathEquation.ExplicitY && it.usesTrig }
            val hasImplicit = equations.any { it is ParsedMathEquation.ImplicitXY }

            // Auto-compute clean domain [xMin, xMax] and range [yMin, yMax]
            var xMin: Double
            var xMax: Double
            var yMin: Double
            var yMax: Double

            if (hasImplicit) {
                val span = equations.filterIsInstance<ParsedMathEquation.ImplicitXY>()
                    .maxOfOrNull { it.suggestedSpan } ?: 8.0
                val aspect = plotW / plotH
                yMax = niceHalfSpan(span)
                yMin = -yMax
                xMax = yMax * aspect
                xMin = -xMax
            } else if (usesTrig) {
                xMin = -2.0 * PI - 0.35
                xMax = 2.0 * PI + 0.35
                val ySamples = mutableListOf<Double>()
                equations.filterIsInstance<ParsedMathEquation.ExplicitY>().forEach { eq ->
                    for (i in 0..240) {
                        val x = xMin + (xMax - xMin) * i / 240.0
                        val y = MathExprParser.eval(eq.expr, x)
                        if (y.isFinite() && abs(y) <= 12.0) ySamples.add(y)
                    }
                }
                val maxAbsY = (ySamples.maxOfOrNull { abs(it) } ?: 2.0).coerceIn(1.5, 6.0)
                yMax = ceil(maxAbsY * 1.45)
                yMin = -yMax
            } else {
                // Probe interest points (roots, vertex, intercepts) to frame quadratics/lines nicely
                val xs = mutableListOf(-5.0, 5.0)
                val ys = mutableListOf(-5.0, 5.0)
                equations.forEach { eq ->
                    when (eq) {
                        is ParsedMathEquation.ExplicitY -> {
                            val y0 = MathExprParser.eval(eq.expr, 0.0)
                            if (y0.isFinite() && abs(y0) <= 40.0) ys.add(y0)
                            MathExprParser.findRoots(eq.expr, -18.0, 18.0, 360).forEach { r ->
                                if (abs(r) <= 18.0) xs.add(r)
                            }
                            MathExprParser.findExtrema(eq.expr, -18.0, 18.0, 280).forEach { (vx, vy) ->
                                if (abs(vx) <= 18.0 && abs(vy) <= 40.0) {
                                    xs.add(vx); ys.add(vy)
                                }
                            }
                        }
                        is ParsedMathEquation.ExplicitX -> {
                            val x0 = MathExprParser.eval(eq.expr, 0.0, 0.0)
                            if (x0.isFinite() && abs(x0) <= 25.0) xs.add(x0)
                        }
                        else -> Unit
                    }
                }
                val xLow = min(-2.0, xs.minOrNull() ?: -5.0)
                val xHigh = max(2.0, xs.maxOrNull() ?: 5.0)
                val xPad = max(2.0, (xHigh - xLow) * 0.28)
                xMin = floor(xLow - xPad).coerceAtLeast(-25.0)
                xMax = ceil(xHigh + xPad).coerceAtMost(25.0)

                val sampledY = mutableListOf<Double>()
                equations.filterIsInstance<ParsedMathEquation.ExplicitY>().forEach { eq ->
                    for (i in 0..120) {
                        val x = xMin + (xMax - xMin) * i / 120.0
                        val y = MathExprParser.eval(eq.expr, x)
                        if (y.isFinite() && abs(y) <= 80.0) sampledY.add(y)
                    }
                }
                if (sampledY.isNotEmpty()) {
                    sampledY.sort()
                    val p10 = sampledY[(sampledY.size * 0.12).toInt().coerceIn(0, sampledY.lastIndex)]
                    val p90 = sampledY[(sampledY.size * 0.88).toInt().coerceIn(0, sampledY.lastIndex)]
                    ys.add(p10); ys.add(p90)
                }
                val yLow = min(-2.0, ys.minOrNull() ?: -5.0)
                val yHigh = max(2.0, ys.maxOrNull() ?: 5.0)
                val yPad = max(2.0, (yHigh - yLow) * 0.25)
                yMin = floor(yLow - yPad).coerceAtLeast(-40.0)
                yMax = ceil(yHigh + yPad).coerceAtMost(40.0)
            }

            if (xRange != null && xRange.first.isFinite() && xRange.second.isFinite() &&
                xRange.second - xRange.first > 1e-6 && xRange.second - xRange.first <= 10_000) {
                xMin = xRange.first; xMax = xRange.second
            }
            if (yRange != null && yRange.first.isFinite() && yRange.second.isFinite() &&
                yRange.second - yRange.first > 1e-6 && yRange.second - yRange.first <= 10_000) {
                yMin = yRange.first; yMax = yRange.second
            }
            fun toPx(x: Double): Float = (plotRect.left + (x - xMin) / (xMax - xMin) * plotW).toFloat()
            fun toPy(y: Double): Float = (plotRect.bottom - (y - yMin) / (yMax - yMin) * plotH).toFloat()

            // Header bar with equation(s) legend pill (NO part names — ONLY equation!)
            drawGraphHeader(
                canvas = canvas,
                w = w,
                padT = padT,
                items = equations.mapIndexed { i, e -> e.displayLabel to curvePalette[i % curvePalette.size] },
                fallbackTitle = titleHint.ifBlank { "Coordinate Graph" },
                sketchStyle = sketchStyle
            )

            // Draw gridlines & axes with exact tick numbers
            val usePiTicks = usesTrig && xMax - xMin <= 20.0 * PI
            val xStep = if (usePiTicks) PI / 2.0 else niceStep((xMax - xMin) / 10.0)
            val yStep = niceStep((yMax - yMin) / 8.0)
            drawCartesianGridAndAxes(
                canvas = canvas,
                plotRect = plotRect,
                xMin = xMin, xMax = xMax,
                yMin = yMin, yMax = yMax,
                xStep = xStep, yStep = yStep,
                usesPiTicks = usePiTicks,
                xLabel = "X", yLabel = "Y",
                showNumbers = true,
                sketchStyle = sketchStyle
            )

            // Clip curves to plot area
            canvas.save()
            canvas.clipRect(plotRect)

            val summaryLines = mutableListOf<String>()
            val keyPointsToDraw = mutableListOf<Triple<Double, Double, Int>>()

            equations.forEachIndexed { idx, eq ->
                val color = curvePalette[idx % curvePalette.size]
                val inequality = when (eq) {
                    is ParsedMathEquation.ExplicitY -> eq.inequality
                    is ParsedMathEquation.ExplicitX -> eq.inequality
                    is ParsedMathEquation.ImplicitXY -> eq.inequality
                }
                val curvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = color
                    style = Paint.Style.STROKE
                    strokeWidth = 3.2f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    if (inequality.isStrict) pathEffect = DashPathEffect(floatArrayOf(9f, 6f), 0f)
                }
                if (inequality != GraphInequality.NONE) {
                    val shade = Paint().apply { this.color = color; alpha = 28; style = Paint.Style.FILL }
                    when (eq) {
                        is ParsedMathEquation.ExplicitY -> {
                            for (i in 0 until 320) {
                                val x = xMin + (xMax - xMin) * (i + 0.5) / 320.0
                                val boundary = MathExprParser.eval(eq.expr, x)
                                if (!boundary.isFinite()) continue
                                val py = toPy(boundary.coerceIn(yMin, yMax))
                                val left = (plotRect.left + i * plotW / 320.0).toFloat()
                                val right = (plotRect.left + (i + 1) * plotW / 320.0 + 1).toFloat()
                                if (inequality == GraphInequality.GT || inequality == GraphInequality.GTE) {
                                    if (boundary <= yMax) canvas.drawRect(left, plotRect.top, right, py, shade)
                                } else if (boundary >= yMin) {
                                    canvas.drawRect(left, py, right, plotRect.bottom, shade)
                                }
                            }
                        }
                        is ParsedMathEquation.ExplicitX -> {
                            for (i in 0 until 240) {
                                val y = yMin + (yMax - yMin) * (i + 0.5) / 240.0
                                val boundary = MathExprParser.eval(eq.expr, 0.0, y)
                                if (!boundary.isFinite()) continue
                                val px = toPx(boundary.coerceIn(xMin, xMax))
                                val top = (plotRect.bottom - (i + 1) * plotH / 240.0).toFloat()
                                val bottom = (plotRect.bottom - i * plotH / 240.0 + 1).toFloat()
                                if (inequality == GraphInequality.GT || inequality == GraphInequality.GTE) {
                                    if (boundary <= xMax) canvas.drawRect(px, top, plotRect.right, bottom, shade)
                                } else if (boundary >= xMin) {
                                    canvas.drawRect(plotRect.left, top, px, bottom, shade)
                                }
                            }
                        }
                        is ParsedMathEquation.ImplicitXY -> {
                            // Sample only for the fill; the boundary itself is rendered accurately below.
                            val cols = 100; val rows = 70
                            for (r in 0 until rows) for (c in 0 until cols) {
                                val x = xMin + (xMax - xMin) * (c + 0.5) / cols
                                val y = yMin + (yMax - yMin) * (r + 0.5) / rows
                                val v = MathExprParser.eval(eq.lhsExpr, x, y) - MathExprParser.eval(eq.rhsExpr, x, y)
                                if (!v.isFinite()) continue
                                val inside = when (inequality) {
                                    GraphInequality.GT, GraphInequality.GTE -> v >= 0.0
                                    GraphInequality.LT, GraphInequality.LTE -> v <= 0.0
                                    GraphInequality.NONE -> false
                                }
                                if (inside) canvas.drawRect(
                                    (plotRect.left + c * plotW / cols).toFloat(),
                                    (plotRect.bottom - (r + 1) * plotH / rows).toFloat(),
                                    (plotRect.left + (c + 1) * plotW / cols + 1).toFloat(),
                                    (plotRect.bottom - r * plotH / rows + 1).toFloat(), shade
                                )
                            }
                        }
                    }
                }
                val legendPrefix = GRAPH_CURVE_COLORS[idx % GRAPH_CURVE_COLORS.size].name
                when (eq) {
                    is ParsedMathEquation.ExplicitY -> {
                        val samples = 640
                        val path = Path()
                        var penDown = false
                        var prevY = Double.NaN
                        val jumpLimit = (yMax - yMin) * 0.65
                        for (i in 0..samples) {
                            val x = xMin + (xMax - xMin) * i / samples.toDouble()
                            val y = MathExprParser.eval(eq.expr, x)
                            val valid = y.isFinite() && y >= yMin - (yMax - yMin) * 0.6 && y <= yMax + (yMax - yMin) * 0.6
                            if (!valid || (penDown && prevY.isFinite() && abs(y - prevY) > jumpLimit)) {
                                penDown = false
                                prevY = y
                                continue
                            }
                            val px = toPx(x)
                            val py = toPy(y)
                            if (!penDown) {
                                path.moveTo(px, py)
                                penDown = true
                            } else {
                                path.lineTo(px, py)
                            }
                            prevY = y
                        }
                        canvas.drawPath(path, curvePaint)

                        // Key numeric coordinates only (intercepts & vertex)
                        val infoParts = mutableListOf<String>()
                        val yInt = MathExprParser.eval(eq.expr, 0.0)
                        if (0.0 in xMin..xMax && yInt.isFinite() && yInt in yMin..yMax) {
                            keyPointsToDraw.add(Triple(0.0, MathExprParser.snapNearInt(yInt), color))
                            infoParts.add("y-intercept `(0, ${MathExprParser.formatNumber(yInt)})`")
                        }
                        if (!usesTrig) {
                            val roots = MathExprParser.findRoots(eq.expr, xMin, xMax, 360)
                            roots.take(3).forEach { r ->
                                keyPointsToDraw.add(Triple(r, 0.0, color))
                            }
                            if (roots.isNotEmpty()) {
                                infoParts.add("x-intercepts: " + roots.take(4).joinToString(", ") { "`(${MathExprParser.formatNumber(it)}, 0)`" })
                            }
                            val ext = MathExprParser.findExtrema(eq.expr, xMin, xMax, 300)
                            ext.take(2).forEach { (vx, vy) ->
                                if (vy in yMin..yMax) {
                                    keyPointsToDraw.add(Triple(vx, vy, color))
                                    infoParts.add("turning point `(${MathExprParser.formatNumber(vx)}, ${MathExprParser.formatNumber(vy)})`")
                                }
                            }
                        }
                        if (infoParts.isNotEmpty()) {
                            summaryLines.add("- $legendPrefix: `${eq.displayLabel}` — ${infoParts.joinToString(" · ")}")
                        } else {
                            summaryLines.add("- $legendPrefix: `${eq.displayLabel}`")
                        }
                    }

                    is ParsedMathEquation.ExplicitX -> {
                        val samples = 480
                        val path = Path()
                        var penDown = false
                        var prevX = Double.NaN
                        val jumpLimit = (xMax - xMin) * 0.65
                        for (i in 0..samples) {
                            val y = yMin + (yMax - yMin) * i / samples.toDouble()
                            val x = MathExprParser.eval(eq.expr, 0.0, y)
                            val valid = x.isFinite() && x >= xMin - (xMax - xMin) * 0.5 && x <= xMax + (xMax - xMin) * 0.5
                            if (!valid || (penDown && prevX.isFinite() && abs(x - prevX) > jumpLimit)) {
                                penDown = false
                                prevX = x
                                continue
                            }
                            val px = toPx(x)
                            val py = toPy(y)
                            if (!penDown) {
                                path.moveTo(px, py)
                                penDown = true
                            } else {
                                path.lineTo(px, py)
                            }
                            prevX = x
                        }
                        canvas.drawPath(path, curvePaint)
                        val xInt = MathExprParser.eval(eq.expr, 0.0, 0.0)
                        if (xInt.isFinite() && xInt in xMin..xMax && 0.0 in yMin..yMax) {
                            keyPointsToDraw.add(Triple(MathExprParser.snapNearInt(xInt), 0.0, color))
                        }
                        summaryLines.add("- $legendPrefix: `${eq.displayLabel}`")
                    }

                    is ParsedMathEquation.ImplicitXY -> {
                        // Crisp marching-squares contour extraction for circles, ellipses, hyperbolas
                        val cols = 120
                        val rows = 96
                        val grid = Array(rows + 1) { DoubleArray(cols + 1) }
                        for (r in 0..rows) {
                            val y = yMin + (yMax - yMin) * r / rows.toDouble()
                            for (c in 0..cols) {
                                val x = xMin + (xMax - xMin) * c / cols.toDouble()
                                grid[r][c] = MathExprParser.eval(eq.lhsExpr, x, y) - MathExprParser.eval(eq.rhsExpr, x, y)
                            }
                        }
                        val segPts = mutableListOf<Float>()
                        for (r in 0 until rows) {
                            val y0 = yMin + (yMax - yMin) * r / rows.toDouble()
                            val y1 = yMin + (yMax - yMin) * (r + 1) / rows.toDouble()
                            for (c in 0 until cols) {
                                val v00 = grid[r][c]
                                val v10 = grid[r][c + 1]
                                val v11 = grid[r + 1][c + 1]
                                val v01 = grid[r + 1][c]
                                if (!v00.isFinite() || !v10.isFinite() || !v11.isFinite() || !v01.isFinite()) continue
                                val x0 = xMin + (xMax - xMin) * c / cols.toDouble()
                                val x1 = xMin + (xMax - xMin) * (c + 1) / cols.toDouble()
                                val hits = ArrayList<Pair<Double, Double>>(4)
                                if (v00 * v10 <= 0.0 && v00 != v10) {
                                    val t = v00 / (v00 - v10)
                                    hits.add((x0 + t * (x1 - x0)) to y0)
                                }
                                if (v10 * v11 <= 0.0 && v10 != v11) {
                                    val t = v10 / (v10 - v11)
                                    hits.add(x1 to (y0 + t * (y1 - y0)))
                                }
                                if (v01 * v11 <= 0.0 && v01 != v11) {
                                    val t = v01 / (v01 - v11)
                                    hits.add((x0 + t * (x1 - x0)) to y1)
                                }
                                if (v00 * v01 <= 0.0 && v00 != v01) {
                                    val t = v00 / (v00 - v01)
                                    hits.add(x0 to (y0 + t * (y1 - y0)))
                                }
                                if (hits.size >= 2) {
                                    segPts.add(toPx(hits[0].first)); segPts.add(toPy(hits[0].second))
                                    segPts.add(toPx(hits[1].first)); segPts.add(toPy(hits[1].second))
                                    if (hits.size == 4) {
                                        segPts.add(toPx(hits[2].first)); segPts.add(toPy(hits[2].second))
                                        segPts.add(toPx(hits[3].first)); segPts.add(toPy(hits[3].second))
                                    }
                                }
                            }
                        }
                        if (segPts.isNotEmpty()) {
                            canvas.drawLines(segPts.toFloatArray(), curvePaint)
                        }
                        summaryLines.add("- $legendPrefix: `${eq.displayLabel}`")
                    }
                }
            }

            // Mark pairwise intersections of boundary curves; keep the identifying colors in the legend.
            val explicitList = equations.filterIsInstance<ParsedMathEquation.ExplicitY>()
            for (i in explicitList.indices) for (j in i + 1 until explicitList.size) {
                if (explicitList[i].inequality != GraphInequality.NONE ||
                    explicitList[j].inequality != GraphInequality.NONE) continue
                val hits = MathExprParser.findIntersections(explicitList[i].expr, explicitList[j].expr, xMin, xMax)
                    .filter { (_, y) -> y in yMin..yMax }
                hits.forEach { (ix, iy) -> keyPointsToDraw.add(Triple(ix, iy, Color.parseColor("#B45309"))) }
                if (hits.isNotEmpty()) summaryLines.add(
                    "- Intersection (${explicitList[i].displayLabel}; ${explicitList[j].displayLabel}): " +
                        hits.joinToString(", ") { "`(${MathExprParser.formatNumber(it.first)}, ${MathExprParser.formatNumber(it.second)})`" }
                )
            }

            // Draw clean deduplicated numeric coordinate dots `(x, y)` (zero wordy labels!)
            val drawnCoords = mutableListOf<Pair<Float, Float>>()
            val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val dotRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            val coordBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(232, 255, 255, 255)
                style = Paint.Style.FILL
            }
            val coordTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 11.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            for ((kx, ky, col) in keyPointsToDraw.take(7)) {
                val px = toPx(kx)
                val py = toPy(ky)
                if (px < plotRect.left + 12 || px > plotRect.right - 12 || py < plotRect.top + 12 || py > plotRect.bottom - 12) continue
                if (drawnCoords.any { hypot(it.first - px, it.second - py) < 28f }) continue
                drawnCoords.add(px to py)
                dotFill.color = col
                canvas.drawCircle(px, py, 4.6f, dotFill)
                canvas.drawCircle(px, py, 4.6f, dotRing)
                val tag = "(${MathExprParser.formatNumber(kx)}, ${MathExprParser.formatNumber(ky)})"
                val tw = coordTxt.measureText(tag)
                val lx = if (px + tw + 12f < plotRect.right) px + 7f else px - tw - 9f
                val ly = if (py - 14f > plotRect.top) py - 8f else py + 17f
                canvas.drawRoundRect(RectF(lx - 2f, ly - 11f, lx + tw + 2f, ly + 3f), 3f, 3f, coordBg)
                coordTxt.color = col
                canvas.drawText(tag, lx, ly, coordTxt)
            }

            canvas.restore()

            // Crisp outer frame of plot
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorBorder
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
            }
            canvas.drawRect(plotRect, borderPaint)
            drawOuterPlateBorder(canvas, w, h)

            val savedPath = if (cacheOnly) {
                val temp = File.createTempFile("graph_", ".png", context.cacheDir)
                temp.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                temp.absolutePath
            } else savePng(context, bmp, "graph")
            return RenderedBitmapFile(
                path = savedPath,
                width = w,
                height = h,
                summaryMarkdown = summaryLines.joinToString("\n")
            )
        } finally {
            bmp.recycle()
        }
    }

    /** Renders a conceptual / LLM-sampled study graph (e.g., Demand & Supply, v-t graph, Energy profile) at `720×540`. */
    fun renderConceptualGraph(context: Context, spec: ConceptualGraphSpec): RenderedBitmapFile? {
        if (spec.curves.isEmpty()) return null
        val w = 720
        val h = 540
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)

            val padL = 68f
            val padR = 28f
            val padT = maxOf(66f, 35f + ((spec.curves.size + 1) / 2) * 21f)
            val padB = 50f
            val plotRect = RectF(padL, padT, w - padR, h - padB)
            val plotW = plotRect.width().toDouble()
            val plotH = plotRect.height().toDouble()

            drawGraphHeader(
                canvas = canvas,
                w = w,
                padT = padT,
                items = spec.curves.mapIndexed { i, c ->
                    c.label.ifBlank { "Curve ${i + 1}" } to curvePalette[i % curvePalette.size]
                },
                fallbackTitle = spec.title
            )

            val xStep = niceStep((spec.xMax - spec.xMin) / 8.0)
            val yStep = niceStep((spec.yMax - spec.yMin) / 7.0)
            drawCartesianGridAndAxes(
                canvas = canvas,
                plotRect = plotRect,
                xMin = spec.xMin, xMax = spec.xMax,
                yMin = spec.yMin, yMax = spec.yMax,
                xStep = xStep, yStep = yStep,
                usesPiTicks = false,
                xLabel = spec.xLabel, yLabel = spec.yLabel,
                showNumbers = spec.showNumbers
            )

            fun toPx(x: Double): Float = (plotRect.left + (x - spec.xMin) / (spec.xMax - spec.xMin) * plotW).toFloat()
            fun toPy(y: Double): Float = (plotRect.bottom - (y - spec.yMin) / (spec.yMax - spec.yMin) * plotH).toFloat()

            canvas.save()
            canvas.clipRect(plotRect)
            spec.curves.forEachIndexed { i, curve ->
                val col = curvePalette[i % curvePalette.size]
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = col
                    style = Paint.Style.STROKE
                    strokeWidth = 3.2f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    if (curve.dashed) pathEffect = DashPathEffect(floatArrayOf(10f, 7f), 0f)
                }
                val path = Path()
                curve.points.forEachIndexed { pi, (x, y) ->
                    val px = toPx(x); val py = toPy(y)
                    if (pi == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                canvas.drawPath(path, p)
                // Put compact label near curve end
                val last = curve.points.last()
                if (curve.label.isNotBlank()) {
                    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = col
                        textSize = 12f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    }
                    val tw = tp.measureText(curve.label)
                    val tx = (toPx(last.first) - tw - 6f).coerceIn(plotRect.left + 8f, plotRect.right - tw - 8f)
                    val ty = (toPy(last.second) - 8f).coerceIn(plotRect.top + 18f, plotRect.bottom - 10f)
                    canvas.drawText(curve.label, tx, ty, tp)
                }
            }
            // Plot markers
            val dotP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B45309"); style = Paint.Style.FILL }
            val mTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#92400E")
                textSize = 12f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            spec.markers.forEach { (mx, my, ml) ->
                val px = toPx(mx); val py = toPy(my)
                canvas.drawCircle(px, py, 5f, dotP)
                if (ml.isNotBlank()) {
                    val tw = mTxt.measureText(ml)
                    val lx = if (px + tw + 10 < plotRect.right) px + 8f else px - tw - 8f
                    canvas.drawText(ml, lx, (py - 8f).coerceAtLeast(plotRect.top + 16f), mTxt)
                }
            }
            canvas.restore()

            val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorBorder; style = Paint.Style.STROKE; strokeWidth = 1.6f }
            canvas.drawRect(plotRect, bp)
            drawOuterPlateBorder(canvas, w, h)

            val savedPath = savePng(context, bmp, "graph")
            return RenderedBitmapFile(savedPath, w, h)
        } finally {
            bmp.recycle()
        }
    }

    private fun drawGraphHeader(
        canvas: Canvas,
        w: Int,
        padT: Float,
        items: List<Pair<String, Int>>,
        fallbackTitle: String,
        sketchStyle: Boolean = false
    ) {
        val hdrPaint = Paint().apply { color = if (sketchStyle) colorSketchHeader else colorHeaderBg; style = Paint.Style.FILL }
        canvas.drawRect(0f, 0f, w.toFloat(), padT - 10f, hdrPaint)
        canvas.drawLine(0f, padT - 10f, w.toFloat(), padT - 10f, Paint().apply { color = colorBorder; strokeWidth = 1.2f })
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 13.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val swatch = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 4f; strokeCap = Paint.Cap.ROUND }
        if (items.isEmpty()) {
            textPaint.color = colorInk
            canvas.drawText(truncateToWidth(fallbackTitle, textPaint, w - 40f), 20f, 31f, textPaint)
        } else {
            val colWidth = (w - 40f) / 2f
            items.forEachIndexed { i, (label, color) ->
                val x = 20f + (i % 2) * colWidth
                val y = 27f + (i / 2) * 21f
                swatch.color = color
                canvas.drawLine(x, y - 4f, x + 16f, y - 4f, swatch)
                textPaint.color = color
                canvas.drawText(truncateToWidth(label, textPaint, colWidth - 32f), x + 23f, y, textPaint)
            }
        }
    }

    private fun drawCartesianGridAndAxes(
        canvas: Canvas,
        plotRect: RectF,
        xMin: Double, xMax: Double,
        yMin: Double, yMax: Double,
        xStep: Double, yStep: Double,
        usesPiTicks: Boolean,
        xLabel: String, yLabel: String,
        showNumbers: Boolean,
        sketchStyle: Boolean = false
    ) {
        val plotW = plotRect.width().toDouble()
        val plotH = plotRect.height().toDouble()
        fun toPx(x: Double): Float = (plotRect.left + (x - xMin) / (xMax - xMin) * plotW).toFloat()
        fun toPy(y: Double): Float = (plotRect.bottom - (y - yMin) / (yMax - yMin) * plotH).toFloat()

        val minorP = Paint().apply { color = if (sketchStyle) colorSketchGridMinor else colorGridMinor; strokeWidth = 1f }
        val majorP = Paint().apply { color = if (sketchStyle) colorSketchGridMajor else colorGridMajor; strokeWidth = 1.25f }

        // Minor vertical & horizontal gridlines (2x subdivision)
        val xHalf = xStep / 2.0
        var gx = ceil(xMin / xHalf) * xHalf
        var guard = 0
        while (gx <= xMax + 1e-6 && guard++ < 200) {
            val px = toPx(gx)
            if (px in plotRect.left..plotRect.right) canvas.drawLine(px, plotRect.top, px, plotRect.bottom, minorP)
            gx += xHalf
        }
        val yHalf = yStep / 2.0
        var gy = ceil(yMin / yHalf) * yHalf
        guard = 0
        while (gy <= yMax + 1e-6 && guard++ < 200) {
            val py = toPy(gy)
            if (py in plotRect.top..plotRect.bottom) canvas.drawLine(plotRect.left, py, plotRect.right, py, minorP)
            gy += yHalf
        }

        // Major gridlines
        gx = ceil(xMin / xStep) * xStep
        guard = 0
        while (gx <= xMax + 1e-6 && guard++ < 100) {
            val px = toPx(gx)
            if (px in plotRect.left..plotRect.right) canvas.drawLine(px, plotRect.top, px, plotRect.bottom, majorP)
            gx += xStep
        }
        gy = ceil(yMin / yStep) * yStep
        guard = 0
        while (gy <= yMax + 1e-6 && guard++ < 100) {
            val py = toPy(gy)
            if (py in plotRect.top..plotRect.bottom) canvas.drawLine(plotRect.left, py, plotRect.right, py, majorP)
            gy += yStep
        }

        // Axes positions (clamp to plot border if origin is offscreen)
        val xAxisY = if (0.0 in yMin..yMax) toPy(0.0) else plotRect.bottom
        val yAxisX = if (0.0 in xMin..xMax) toPx(0.0) else plotRect.left

        val axisP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorInk; strokeWidth = 2.1f }
        canvas.drawLine(plotRect.left, xAxisY, plotRect.right, xAxisY, axisP)
        canvas.drawLine(yAxisX, plotRect.bottom, yAxisX, plotRect.top, axisP)

        // Axis arrowheads
        drawArrowHead(canvas, plotRect.right - 12f, xAxisY, plotRect.right, xAxisY, colorInk, 8f)
        if (xMin < 0.0) drawArrowHead(canvas, plotRect.left + 12f, xAxisY, plotRect.left, xAxisY, colorInk, 7f)
        drawArrowHead(canvas, yAxisX, plotRect.top + 12f, yAxisX, plotRect.top, colorInk, 8f)
        if (yMin < 0.0) drawArrowHead(canvas, yAxisX, plotRect.bottom - 12f, yAxisX, plotRect.bottom, colorInk, 7f)

        // Tick numbers
        val tickTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlate
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val tickBg = Paint().apply { color = Color.argb(210, 255, 255, 255) }

        if (showNumbers) {
            var lastTickPx = -999f
            gx = ceil(xMin / xStep) * xStep
            guard = 0
            while (gx <= xMax + 1e-6 && guard++ < 100) {
                if (abs(gx) > xStep * 0.15) {
                    val px = toPx(gx)
                    if (px > plotRect.left + 14 && px < plotRect.right - 16 && px - lastTickPx >= 28f) {
                        canvas.drawLine(px, xAxisY - 4f, px, xAxisY + 4f, axisP)
                        val lbl = if (usesPiTicks) formatPiTick(gx) else MathExprParser.formatNumber(gx)
                        val tw = tickTxt.measureText(lbl)
                        val ty = if (xAxisY + 18f <= plotRect.bottom + 20f) xAxisY + 15f else plotRect.bottom + 15f
                        canvas.drawRect(px - tw / 2f - 1.5f, ty - 10f, px + tw / 2f + 1.5f, ty + 2f, tickBg)
                        canvas.drawText(lbl, px - tw / 2f, ty, tickTxt)
                        lastTickPx = px
                    }
                }
                gx += xStep
            }

            var lastTickPy = 9999f
            gy = ceil(yMin / yStep) * yStep
            guard = 0
            while (gy <= yMax + 1e-6 && guard++ < 100) {
                if (abs(gy) > yStep * 0.15) {
                    val py = toPy(gy)
                    if (py > plotRect.top + 14 && py < plotRect.bottom - 12 && abs(lastTickPy - py) >= 22f) {
                        canvas.drawLine(yAxisX - 4f, py, yAxisX + 4f, py, axisP)
                        val lbl = MathExprParser.formatNumber(gy)
                        val tw = tickTxt.measureText(lbl)
                        val tx = if (yAxisX - tw - 8f >= 4f) yAxisX - tw - 7f else yAxisX + 7f
                        canvas.drawRect(tx - 1.5f, py - 6f, tx + tw + 1.5f, py + 5f, tickBg)
                        canvas.drawText(lbl, tx, py + 4f, tickTxt)
                        lastTickPy = py
                    }
                }
                gy += yStep
            }
            if (0.0 in xMin..xMax && 0.0 in yMin..yMax) {
                canvas.drawText("0", yAxisX - 12f, (xAxisY + 14f).coerceAtMost(plotRect.bottom + 15f), tickTxt)
            }
        }

        // Axis labels (`X`, `Y`, or custom conceptual labels)
        val axLblP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        if (xLabel.length <= 2) {
            canvas.drawText(xLabel, plotRect.right - 12f, (xAxisY - 9f).coerceAtLeast(plotRect.top + 14f), axLblP)
            if (xMin < 0) canvas.drawText("${xLabel}'", plotRect.left + 4f, (xAxisY - 9f).coerceAtLeast(plotRect.top + 14f), axLblP)
        } else {
            val tw = axLblP.measureText(xLabel)
            canvas.drawText(xLabel, plotRect.centerX() - tw / 2f, plotRect.bottom + 36f, axLblP)
        }
        if (yLabel.length <= 2) {
            canvas.drawText(yLabel, (yAxisX + 8f).coerceAtMost(plotRect.right - 16f), plotRect.top + 14f, axLblP)
            if (yMin < 0) canvas.drawText("${yLabel}'", (yAxisX + 8f).coerceAtMost(plotRect.right - 18f), plotRect.bottom - 6f, axLblP)
        } else {
            canvas.save()
            canvas.rotate(-90f, 18f, plotRect.centerY())
            val tw = axLblP.measureText(yLabel)
            canvas.drawText(yLabel, 18f - tw / 2f, plotRect.centerY() + 4f, axLblP)
            canvas.restore()
        }
    }

    private fun formatPiTick(rad: Double): String {
        val halves = (rad / (PI / 2.0)).roundToInt()
        return when (halves) {
            0 -> "0"
            1 -> "π/2"
            -1 -> "-π/2"
            2 -> "π"
            -2 -> "-π"
            else -> if (halves % 2 == 0) "${halves / 2}π" else "${halves}π/2"
        }
    }

    private fun niceStep(rawStep: Double): Double {
        if (!rawStep.isFinite() || rawStep <= 0.0) return 1.0
        val mag = 10.0.pow(floor(log10(rawStep)))
        val norm = rawStep / mag
        val nice = when {
            norm < 1.5 -> 1.0
            norm < 3.5 -> 2.0
            norm < 7.5 -> 5.0
            else -> 10.0
        }
        return nice * mag
    }

    private fun niceHalfSpan(span: Double): Double {
        val s = niceStep(span / 4.0)
        return ceil(span / s) * s
    }

    // =============================================================================================
    // 2. PHYSICS OPTICS RAY DIAGRAM RENDERER (720 × 480, exact NCERT rays + straight leader lines)
    // =============================================================================================

    fun renderOpticsRayDiagram(context: Context, spec: OpticsRaySpec): RenderedBitmapFile {
        val w = 720
        val h = 480
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)

            // Crisp top header bar
            drawStandardHeader(canvas, w, spec.title, "PHYSICS · 720×480", Color.parseColor("#DBEAFE"), Color.parseColor("#1D4ED8"))

            when (spec.element) {
                OpticsElementType.GLASS_PRISM -> drawPrismDispersion(canvas, w, h)
                OpticsElementType.GLASS_SLAB -> drawGlassSlabRefraction(canvas, w, h)
                OpticsElementType.CONCAVE_MIRROR,
                OpticsElementType.CONVEX_MIRROR -> drawMirrorRayDiagram(canvas, w, h, spec)
                OpticsElementType.CONVEX_LENS,
                OpticsElementType.CONCAVE_LENS -> drawLensRayDiagram(canvas, w, h, spec)
            }

            // Crisp bottom NCERT summary bar
            val footerTop = h - 52f
            canvas.drawRect(0f, footerTop, w.toFloat(), h.toFloat(), Paint().apply { color = colorHeaderBg })
            canvas.drawLine(0f, footerTop, w.toFloat(), footerTop, Paint().apply { color = colorBorder; strokeWidth = 1.2f })

            val fPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorInk
                textSize = 12f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val footerText = "Position: ${spec.imagePositionText}   |   Nature: ${spec.imageNatureText}   |   Size: ${spec.imageSizeText}"
            val fitted = truncateToWidth(footerText, fPaint, w - 32f)
            val tw = fPaint.measureText(fitted)
            canvas.drawText(fitted, (w - tw) / 2f, footerTop + 31f, fPaint)

            drawOuterPlateBorder(canvas, w, h)
            val savedPath = savePng(context, bmp, "ray")
            val summary = buildString {
                appendLine("- **Image Position:** ${spec.imagePositionText}")
                appendLine("- **Nature:** ${spec.imageNatureText}")
                append("- **Size:** ${spec.imageSizeText}")
            }
            return RenderedBitmapFile(savedPath, w, h, summary)
        } finally {
            bmp.recycle()
        }
    }

    private fun drawMirrorRayDiagram(canvas: Canvas, w: Int, h: Int, spec: OpticsRaySpec) {
        val isConcave = spec.element == OpticsElementType.CONCAVE_MIRROR
        val axisY = 250f
        val poleX = if (isConcave) {
            when (spec.position) {
                OpticsObjectPosition.BETWEEN_F_AND_P -> 415f
                OpticsObjectPosition.BETWEEN_C_AND_F -> 505f
                else -> 495f
            }
        } else 365f
        val fPx = when {
            isConcave && spec.position == OpticsObjectPosition.BETWEEN_C_AND_F -> 95f
            isConcave && spec.position == OpticsObjectPosition.BETWEEN_F_AND_P -> 110f
            isConcave -> 112f
            else -> 96f
        }
        fun xOf(units: Double): Float = poleX + (units * fPx).toFloat()

        // Principal Axis
        val axisP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorSlate; strokeWidth = 1.7f }
        canvas.drawLine(34f, axisY, w - 34f, axisY, axisP)
        drawLeaderLabel(canvas, 78f, axisY, 44f, axisY + 48f, "Principal Axis", alignLeft = true)

        // Draw curved mirror aperture + hatched non-reflecting side
        val mirrorHalfH = 120f
        val curveDepth = 24f
        val mirrorPath = Path()
        val mirrorP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            style = Paint.Style.STROKE
            strokeWidth = 3.6f
        }
        val hatchP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#64748B"); strokeWidth = 1.4f }
        val steps = 28
        for (i in 0..steps) {
            val t = -1f + 2f * i / steps
            val my = axisY + t * mirrorHalfH
            val mx = if (isConcave) poleX - curveDepth * t * t else poleX + curveDepth * t * t
            if (i == 0) mirrorPath.moveTo(mx, my) else mirrorPath.lineTo(mx, my)
            if (i % 2 == 0) {
                // Hatch back side (always right side of mirror since object is on left)
                canvas.drawLine(mx, my, mx + 9f, my - 7f, hatchP)
            }
        }
        canvas.drawPath(mirrorPath, mirrorP)
        drawLeaderLabel(
            canvas,
            if (isConcave) poleX - 18f else poleX + 18f,
            axisY - 102f,
            if (isConcave) poleX + 26f else poleX + 52f,
            axisY - 134f,
            if (isConcave) "Concave Mirror" else "Convex Mirror",
            alignLeft = true
        )

        // Mark P, F, C
        val fSign = if (isConcave) -1.0 else +1.0
        val fx = xOf(fSign)
        val cx = xOf(2.0 * fSign)
        drawAxisPoint(canvas, poleX, axisY, "P", below = true)
        drawAxisPoint(canvas, fx, axisY, "F", below = true)
        drawAxisPoint(canvas, cx, axisY, "C", below = true)

        // Leader notes for F and C in neat bottom row
        drawLeaderLabel(canvas, fx, axisY + 2f, fx - (if (isConcave) 25f else -18f), axisY + 128f, "Focus (F)", alignLeft = !isConcave)
        drawLeaderLabel(canvas, cx, axisY + 2f, cx + (if (isConcave) -42f else 18f), axisY + 128f, "Centre of Curvature (C)", alignLeft = !isConcave)

        val rayInColor = Color.parseColor("#DC2626")   // Incident ray (red)
        val rayOutColor = Color.parseColor("#1D4ED8")  // Reflected ray (blue)
        val objColor = Color.parseColor("#047857")     // Object (emerald)
        val imgColor = Color.parseColor("#7C3AED")     // Image (violet)

        val rayInP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rayInColor; strokeWidth = 2.2f }
        val rayOutP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rayOutColor; strokeWidth = 2.2f }
        val dashedOutP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = rayOutColor
            strokeWidth = 1.8f
            pathEffect = DashPathEffect(floatArrayOf(7f, 6f), 0f)
        }

        if (spec.position == OpticsObjectPosition.AT_INFINITY) {
            for (dy in floatArrayOf(-68f, 68f)) {
                val ry = axisY + dy
                drawRayWithMidArrow(canvas, 55f, ry, poleX, ry, rayInP, rayInColor)
                if (isConcave) {
                    drawRayWithMidArrow(canvas, poleX, ry, fx, axisY, rayOutP, rayOutColor)
                    // Continue slightly past F
                    val ex = fx + (fx - poleX) * 0.55f
                    val ey = axisY + (axisY - ry) * 0.55f
                    canvas.drawLine(fx, axisY, ex, ey, rayOutP)
                } else {
                    // Diverge away from virtual focus F behind mirror
                    canvas.drawLine(poleX, ry, fx, axisY, dashedOutP)
                    val dx = poleX - fx
                    val dyy = ry - axisY
                    drawRayWithMidArrow(canvas, poleX, ry, poleX + dx * 1.4f, ry + dyy * 1.4f, rayOutP, rayOutColor)
                }
            }
            drawLeaderLabel(canvas, 145f, axisY - 68f, 115f, axisY - 126f, "Parallel Incident Rays", alignLeft = true)
            drawLeaderLabel(canvas, (poleX + fx) / 2f, axisY - 34f, if (isConcave) 270f else 190f, axisY - 126f, "Reflected Ray", alignLeft = true)
            return
        }

        val objH = when (spec.position) {
            OpticsObjectPosition.BETWEEN_C_AND_F -> 50f
            OpticsObjectPosition.BETWEEN_F_AND_P -> 46f
            else -> 64f
        }
        val ox = xOf(spec.objectDistUnits).coerceIn(84f, poleX - 42f)
        val oy = axisY - objH
        drawVerticalArrow(canvas, ox, axisY, oy, objColor, dashed = false, topLbl = "A", botLbl = "B")
        drawLeaderLabel(canvas, ox, oy + objH * 0.35f, (ox - 18f).coerceAtLeast(24f), oy - 44f, "Object (AB)", alignLeft = ox < 160f)

        // Ray 1: Parallel to principal axis → hits mirror at (poleX, oy)
        drawRayWithMidArrow(canvas, ox, oy, poleX, oy, rayInP, rayInColor)
        drawLeaderLabel(canvas, (ox + poleX) * 0.45f, oy, (ox + poleX) * 0.45f - 10f, axisY - 134f, "Incident Ray", alignLeft = true)

        val vUnits = spec.imageDistUnits
        val m = spec.magnification
        if (vUnits == null || m == null) {
            // Object at Focus F → parallel reflected rays to infinity
            val dx1 = fx - poleX
            val dy1 = axisY - oy
            drawRayWithMidArrow(canvas, poleX, oy, poleX + dx1 * 2.4f, oy + dy1 * 2.4f, rayOutP, rayOutColor)
            // Ray 2: To Pole P (angle i = angle r)
            drawRayWithMidArrow(canvas, ox, oy, poleX, axisY, rayInP, rayInColor)
            val dx2 = ox - poleX
            val dy2 = axisY - oy // reflected downward
            drawRayWithMidArrow(canvas, poleX, axisY, poleX + dx2 * 2.4f, axisY + dy2 * 2.4f, rayOutP, rayOutColor)
            drawLeaderLabel(canvas, poleX + dx1 * 1.4f, oy + dy1 * 1.4f, 65f, axisY + 94f, "Parallel Rays (to ∞)", alignLeft = true)
            return
        }

        val ix = xOf(vUnits).coerceIn(48f, w - 48f)
        val imgH = (objH * m).toFloat().coerceIn(-115f, 115f)
        val iy = axisY - imgH // +m = erect (above axis), -m = inverted (below axis)
        val isVirtual = vUnits > 0.0

        if (!isVirtual) {
            // Concave mirror real image
            drawRayWithMidArrow(canvas, poleX, oy, ix, iy, rayOutP, rayOutColor)
            // Extend ray slightly past image
            val ex1 = ix + (ix - poleX) * 0.14f
            val ey1 = iy + (iy - oy) * 0.14f
            canvas.drawLine(ix, iy, ex1, ey1, rayOutP)

            // Ray 2: Through Pole P (law of reflection ∠i = ∠r → guaranteed exact hit at (ix, iy)!)
            drawRayWithMidArrow(canvas, ox, oy, poleX, axisY, rayInP, rayInColor)
            drawRayWithMidArrow(canvas, poleX, axisY, ix, iy, rayOutP, rayOutColor)

            drawVerticalArrow(canvas, ix, axisY, iy, imgColor, dashed = false, topLbl = "A'", botLbl = "B'")
            drawLeaderLabel(
                canvas, ix, (axisY + iy) * 0.55f,
                if (ix > w * 0.45f) ix + 22f else ix - 22f,
                iy + 26f,
                "Image (A'B')",
                alignLeft = ix > w * 0.45f
            )
            drawLeaderLabel(canvas, (poleX + ix) * 0.55f, (oy + iy) * 0.55f, poleX + 24f, axisY + 56f, "Reflected Ray", alignLeft = true)
        } else {
            // Virtual image behind mirror (concave between F&P OR convex mirror)
            canvas.drawLine(poleX, oy, ix, iy, dashedOutP)
            val d1x = poleX - ix
            val d1y = oy - iy
            val scale1 = 150f / max(1f, hypot(d1x, d1y))
            drawRayWithMidArrow(canvas, poleX, oy, poleX + d1x * scale1, oy + d1y * scale1, rayOutP, rayOutColor)

            // Ray 2: To Pole P, reflects symmetrically, backward dashed extension meets (ix, iy)
            drawRayWithMidArrow(canvas, ox, oy, poleX, axisY, rayInP, rayInColor)
            canvas.drawLine(poleX, axisY, ix, iy, dashedOutP)
            val d2x = poleX - ix
            val d2y = axisY - iy
            val scale2 = 150f / max(1f, hypot(d2x, d2y))
            drawRayWithMidArrow(canvas, poleX, axisY, poleX + d2x * scale2, axisY + d2y * scale2, rayOutP, rayOutColor)

            drawVerticalArrow(canvas, ix, axisY, iy, imgColor, dashed = true, topLbl = "A'", botLbl = "B'")
            drawLeaderLabel(canvas, ix, iy + (axisY - iy) * 0.4f, min(w - 130f, ix + 24f), iy - 28f, "Virtual Image (A'B')", alignLeft = true)
        }
    }

    private fun drawLensRayDiagram(canvas: Canvas, w: Int, h: Int, spec: OpticsRaySpec) {
        val isConvex = spec.element == OpticsElementType.CONVEX_LENS
        val axisY = 248f
        val optX = 360f
        val fPx = when {
            isConvex && spec.position == OpticsObjectPosition.BETWEEN_C_AND_F -> 88f
            else -> 102f
        }
        fun xOf(units: Double): Float = optX + (units * fPx).toFloat()

        // Principal Axis
        val axisP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorSlate; strokeWidth = 1.7f }
        canvas.drawLine(28f, axisY, w - 28f, axisY, axisP)
        drawLeaderLabel(canvas, 68f, axisY, 36f, axisY + 46f, "Principal Axis", alignLeft = true)

        // Vertical thin-lens centerline
        val centerDash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            strokeWidth = 1.2f
            pathEffect = DashPathEffect(floatArrayOf(5f, 5f), 0f)
        }
        val lensHalfH = 114f
        canvas.drawLine(optX, axisY - lensHalfH - 8f, optX, axisY + lensHalfH + 8f, centerDash)

        // Draw sleek biconvex or biconcave glass lens silhouette
        val lensFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E0F2FE"); style = Paint.Style.FILL }
        val lensStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0284C7"); style = Paint.Style.STROKE; strokeWidth = 2.6f }
        val lensPath = Path()
        if (isConvex) {
            lensPath.moveTo(optX, axisY - lensHalfH)
            lensPath.quadTo(optX + 26f, axisY, optX, axisY + lensHalfH)
            lensPath.quadTo(optX - 26f, axisY, optX, axisY - lensHalfH)
            lensPath.close()
        } else {
            val edgeW = 18f
            lensPath.moveTo(optX - edgeW, axisY - lensHalfH)
            lensPath.lineTo(optX + edgeW, axisY - lensHalfH)
            lensPath.quadTo(optX + 4f, axisY, optX + edgeW, axisY + lensHalfH)
            lensPath.lineTo(optX - edgeW, axisY + lensHalfH)
            lensPath.quadTo(optX - 4f, axisY, optX - edgeW, axisY - lensHalfH)
            lensPath.close()
        }
        canvas.drawPath(lensPath, lensFill)
        canvas.drawPath(lensPath, lensStroke)
        drawLeaderLabel(canvas, optX, axisY - lensHalfH + 6f, optX + 34f, axisY - lensHalfH - 24f, if (isConvex) "Convex Lens" else "Concave Lens", alignLeft = true)

        // Mark 2F₁, F₁, O, F₂, 2F₂
        drawAxisPoint(canvas, xOf(-2.0), axisY, "2F₁", below = true)
        drawAxisPoint(canvas, xOf(-1.0), axisY, "F₁", below = true)
        drawAxisPoint(canvas, optX, axisY, "O", below = true)
        drawAxisPoint(canvas, xOf(+1.0), axisY, "F₂", below = true)
        drawAxisPoint(canvas, xOf(+2.0), axisY, "2F₂", below = true)

        drawLeaderLabel(canvas, optX, axisY + 2f, optX - 18f, axisY + 128f, "Optical Centre (O)", alignLeft = true)

        val rayInColor = Color.parseColor("#DC2626")
        val rayOutColor = Color.parseColor("#1D4ED8")
        val objColor = Color.parseColor("#047857")
        val imgColor = Color.parseColor("#7C3AED")
        val rayInP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rayInColor; strokeWidth = 2.2f }
        val rayOutP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rayOutColor; strokeWidth = 2.2f }
        val dashP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = rayOutColor
            strokeWidth = 1.8f
            pathEffect = DashPathEffect(floatArrayOf(7f, 6f), 0f)
        }

        if (spec.position == OpticsObjectPosition.AT_INFINITY) {
            for (dy in floatArrayOf(-64f, 64f)) {
                val ry = axisY + dy
                drawRayWithMidArrow(canvas, 50f, ry, optX, ry, rayInP, rayInColor)
                if (isConvex) {
                    val f2x = xOf(1.0)
                    drawRayWithMidArrow(canvas, optX, ry, f2x, axisY, rayOutP, rayOutColor)
                    canvas.drawLine(f2x, axisY, f2x + (f2x - optX) * 0.7f, axisY + (axisY - ry) * 0.7f, rayOutP)
                } else {
                    val f1x = xOf(-1.0)
                    canvas.drawLine(f1x, axisY, optX, ry, dashP)
                    drawRayWithMidArrow(canvas, optX, ry, optX + (optX - f1x) * 1.5f, ry + (ry - axisY) * 1.5f, rayOutP, rayOutColor)
                }
            }
            drawLeaderLabel(canvas, 130f, axisY - 64f, 68f, axisY - 128f, "Parallel Incident Rays", alignLeft = true)
            drawLeaderLabel(canvas, optX + 60f, axisY - 34f, w - 170f, axisY - 128f, "Refracted Ray", alignLeft = true)
            return
        }

        val objH = if (spec.position == OpticsObjectPosition.BETWEEN_C_AND_F) 48f else 62f
        val ox = xOf(spec.objectDistUnits).coerceIn(58f, optX - 38f)
        val oy = axisY - objH
        drawVerticalArrow(canvas, ox, axisY, oy, objColor, dashed = false, topLbl = "A", botLbl = "B")
        drawLeaderLabel(canvas, ox, oy + objH * 0.35f, max(24f, ox - 20f), oy - 44f, "Object (AB)", alignLeft = true)

        // Ray 1: Parallel to principal axis → lens at (optX, oy)
        drawRayWithMidArrow(canvas, ox, oy, optX, oy, rayInP, rayInColor)

        val vUnits = spec.imageDistUnits
        val m = spec.magnification
        if (vUnits == null || m == null) {
            val f2x = xOf(1.0)
            drawRayWithMidArrow(canvas, optX, oy, optX + (f2x - optX) * 2.4f, oy + (axisY - oy) * 2.4f, rayOutP, rayOutColor)
            drawRayWithMidArrow(canvas, ox, oy, optX, axisY, rayInP, rayInColor)
            drawRayWithMidArrow(canvas, optX, axisY, optX + (optX - ox) * 2.4f, axisY + (axisY - oy) * 2.4f, rayOutP, rayOutColor)
            drawLeaderLabel(canvas, w - 165f, axisY + 62f, w - 190f, axisY + 124f, "Parallel Rays (to ∞)", alignLeft = true)
            return
        }

        val ix = xOf(vUnits).coerceIn(46f, w - 46f)
        val imgH = (objH * m).toFloat().coerceIn(-110f, 110f)
        val iy = axisY - imgH
        val isVirtual = vUnits < 0.0

        if (!isVirtual) {
            // Convex lens real image on right side
            drawRayWithMidArrow(canvas, optX, oy, ix, iy, rayOutP, rayOutColor)
            drawRayWithMidArrow(canvas, ox, oy, optX, axisY, rayInP, rayInColor)
            drawRayWithMidArrow(canvas, optX, axisY, ix, iy, rayOutP, rayOutColor)
            drawVerticalArrow(canvas, ix, axisY, iy, imgColor, dashed = false, topLbl = "A'", botLbl = "B'")
            drawLeaderLabel(canvas, ix, (axisY + iy) * 0.55f, min(w - 135f, ix + 18f), iy + 24f, "Image (A'B')", alignLeft = true)
            drawLeaderLabel(canvas, (optX + ix) * 0.45f, (oy + iy) * 0.45f, w - 175f, axisY - 110f, "Refracted Ray", alignLeft = true)
        } else {
            // Virtual erect image on same side as object
            canvas.drawLine(ix, iy, optX, oy, dashP)
            val d1x = optX - ix
            val d1y = oy - iy
            val s1 = 180f / max(1f, hypot(d1x, d1y))
            drawRayWithMidArrow(canvas, optX, oy, optX + d1x * s1, oy + d1y * s1, rayOutP, rayOutColor)

            // Ray 2: Straight through optical centre O
            drawRayWithMidArrow(canvas, ox, oy, optX, axisY, rayInP, rayInColor)
            val d2x = optX - ox
            val d2y = axisY - oy
            val s2 = 175f / max(1f, hypot(d2x, d2y))
            drawRayWithMidArrow(canvas, optX, axisY, optX + d2x * s2, axisY + d2y * s2, rayOutP, rayOutColor)
            if (ix < ox) canvas.drawLine(ix, iy, ox, oy, dashP)

            drawVerticalArrow(canvas, ix, axisY, iy, imgColor, dashed = true, topLbl = "A'", botLbl = "B'")
            drawLeaderLabel(canvas, ix, iy + (axisY - iy) * 0.35f, max(24f, ix - 16f), iy - 30f, "Virtual Image (A'B')", alignLeft = true)
        }
    }

    private fun drawPrismDispersion(canvas: Canvas, w: Int, h: Int) {
        val apexX = 330f; val apexY = 128f
        val leftX = 215f; val baseY = 345f
        val rightX = 445f

        val prismPath = Path().apply {
            moveTo(apexX, apexY)
            lineTo(leftX, baseY)
            lineTo(rightX, baseY)
            close()
        }
        canvas.drawPath(prismPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E0F2FE") })
        canvas.drawPath(prismPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0369A1"); style = Paint.Style.STROKE; strokeWidth = 2.8f })

        // Incident white light ray
        val hitX = 266f; val hitY = 248f
        val whiteP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334155"); strokeWidth = 3.6f }
        drawRayWithMidArrow(canvas, 68f, 306f, hitX, hitY, whiteP, Color.parseColor("#334155"))
        drawLeaderLabel(canvas, 140f, 285f, 52f, 200f, "Incident White Light", alignLeft = true)

        // Screen on right
        val screenX = 610f
        canvas.drawRect(screenX, 150f, screenX + 12f, 368f, Paint().apply { color = Color.parseColor("#E2E8F0") })
        canvas.drawRect(screenX, 150f, screenX + 12f, 368f, Paint().apply { color = colorSlate; style = Paint.Style.STROKE; strokeWidth = 1.6f })

        val spectrum = listOf(
            "R" to "#DC2626", "O" to "#EA580C", "Y" to "#CA8A04",
            "G" to "#16A34A", "B" to "#2563EB", "I" to "#4F46E5", "V" to "#7C3AED"
        )
        val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11.5f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
        spectrum.forEachIndexed { i, (letter, hex) ->
            val col = Color.parseColor(hex)
            val frac = i / 6f
            val exX = 390f + frac * 14f
            val exY = 240f + frac * 28f
            val scY = 198f + frac * 144f
            val rp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; strokeWidth = 2.5f }
            canvas.drawLine(hitX, hitY, exX, exY, rp)
            canvas.drawLine(exX, exY, screenX, scY, rp)
            lblP.color = col
            canvas.drawText(letter, screenX + 20f, scY + 4f, lblP)
        }

        drawLeaderLabel(canvas, apexX, apexY + 12f, apexX + 35f, 102f, "Glass Prism (A)", alignLeft = true)
        drawLeaderLabel(canvas, 330f, baseY, 275f, 386f, "Base of Prism", alignLeft = true)
        drawLeaderLabel(canvas, screenX + 6f, 156f, 470f, 122f, "Screen (VIBGYOR)", alignLeft = true)
    }

    private fun drawGlassSlabRefraction(canvas: Canvas, w: Int, h: Int) {
        val slab = RectF(180f, 185f, 540f, 315f)
        canvas.drawRect(slab, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E0F2FE") })
        canvas.drawRect(slab, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0284C7"); style = Paint.Style.STROKE; strokeWidth = 2.6f })

        val normP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorMuted
            strokeWidth = 1.5f
            pathEffect = DashPathEffect(floatArrayOf(6f, 5f), 0f)
        }
        val ax = 285f; val ay = slab.top
        val bx = 355f; val by = slab.bottom
        canvas.drawLine(ax, ay - 62f, ax, ay + 65f, normP)
        canvas.drawLine(bx, by - 65f, bx, by + 62f, normP)

        val inP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DC2626"); strokeWidth = 2.8f }
        val midP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1D4ED8"); strokeWidth = 2.8f }
        val origDash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            strokeWidth = 1.6f
            pathEffect = DashPathEffect(floatArrayOf(7f, 6f), 0f)
        }
        drawRayWithMidArrow(canvas, ax - 115f, ay - 92f, ax, ay, inP, Color.parseColor("#DC2626"))
        drawRayWithMidArrow(canvas, ax, ay, bx, by, midP, Color.parseColor("#1D4ED8"))
        drawRayWithMidArrow(canvas, bx, by, bx + 115f, by + 92f, inP, Color.parseColor("#DC2626"))
        // Original undeviated path extension
        canvas.drawLine(ax, ay, ax + 240f, ay + 192f, origDash)

        val angP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorInk; textSize = 12f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
        canvas.drawText("∠i", ax - 28f, ay - 16f, angP)
        canvas.drawText("∠r", ax + 7f, ay + 34f, angP)
        canvas.drawText("∠e", bx + 12f, by + 30f, angP)
        canvas.drawText("Air (rarer)", 565f, 158f, angP)
        canvas.drawText("Glass (denser)", 425f, 255f, angP)
        canvas.drawText("Air (rarer)", 565f, 355f, angP)

        drawLeaderLabel(canvas, ax - 60f, ay - 48f, 48f, 140f, "Incident Ray", alignLeft = true)
        drawLeaderLabel(canvas, ax, ay - 52f, ax + 28f, 108f, "Normal (NN')", alignLeft = true)
        drawLeaderLabel(canvas, (ax + bx) / 2f, (ay + by) / 2f, 44f, 255f, "Refracted Ray", alignLeft = true)
        drawLeaderLabel(canvas, bx + 55f, by + 44f, 475f, 396f, "Emergent Ray", alignLeft = true)
        drawLeaderLabel(canvas, ax + 205f, ay + 164f, 200f, 396f, "Lateral Shift (d)", alignLeft = true)
    }

    // =============================================================================================
    // 3. HISTORY / SCIENCE TIMELINE DIAGRAM RENDERER (720 × 460 PNG)
    // =============================================================================================

    fun renderTimelineDiagram(
        context: Context,
        title: String,
        subject: String,
        events: List<TimelineEventSpec>
    ): RenderedBitmapFile? {
        if (events.size < 2) return null
        val list = events.take(6)
        val w = 720
        val h = 460
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            drawStandardHeader(canvas, w, title, "${subject.uppercase(Locale.US)} · 720×460", Color.parseColor("#FEF3C7"), Color.parseColor("#92400E"))

            val lineY = 248f
            val startX = 54f
            val endX = w - 54f
            val spineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334155"); strokeWidth = 4f; strokeCap = Paint.Cap.ROUND }
            canvas.drawLine(startX, lineY, endX, lineY, spineP)
            drawArrowHead(canvas, endX - 14f, lineY, endX + 6f, lineY, Color.parseColor("#334155"), 10f)

            val nodeColors = intArrayOf(
                Color.parseColor("#1D4ED8"), Color.parseColor("#047857"), Color.parseColor("#B45309"),
                Color.parseColor("#7C3AED"), Color.parseColor("#DC2626"), Color.parseColor("#0E7490")
            )
            val yrP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 11.5f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
            val tP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorInk; textSize = 11.5f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
            val dP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorSlate; textSize = 10f }

            val stepX = if (list.size == 1) 0f else (endX - startX - 60f) / (list.size - 1)
            val cardW = min(182f, max(126f, stepX * 1.48f))

            list.forEachIndexed { idx, ev ->
                val cx = startX + 30f + idx * stepX
                val col = nodeColors[idx % nodeColors.size]
                val above = idx % 2 == 0
                val stemEndY = if (above) lineY - 56f else lineY + 56f

                // Vertical leader stem
                canvas.drawLine(cx, lineY, cx, stemEndY, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; strokeWidth = 2.2f })
                canvas.drawCircle(cx, lineY, 8.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col })
                canvas.drawCircle(cx, lineY, 3.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })

                val cardH = 98f
                val left = (cx - cardW / 2f).coerceIn(14f, w - cardW - 14f)
                val top = if (above) stemEndY - cardH else stemEndY
                val rect = RectF(left, top, left + cardW, top + cardH)
                canvas.drawRoundRect(rect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F8FAFC") })
                canvas.drawRoundRect(rect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; style = Paint.Style.STROKE; strokeWidth = 1.6f })

                // Colored year strip inside card
                val pillRect = RectF(left, top, left + cardW, top + 24f)
                canvas.drawRoundRect(pillRect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col })
                val yrTxt = truncateToWidth(ev.year, yrP, cardW - 12f)
                canvas.drawText(yrTxt, left + (cardW - yrP.measureText(yrTxt)) / 2f, top + 16.5f, yrP)

                // Wrapped title + detail
                val titleLines = wrapText(ev.title, tP, cardW - 14f, maxLines = 2)
                var ty = top + 41f
                titleLines.forEach { ln ->
                    canvas.drawText(ln, left + 7f, ty, tP)
                    ty += 14.5f
                }
                if (ev.detail.isNotBlank()) {
                    val detLines = wrapText(ev.detail, dP, cardW - 14f, maxLines = 2)
                    ty += 2f
                    detLines.forEach { ln ->
                        if (ty < rect.bottom - 5f) {
                            canvas.drawText(ln, left + 7f, ty, dP)
                            ty += 12.5f
                        }
                    }
                }
            }

            drawOuterPlateBorder(canvas, w, h)
            val savedPath = savePng(context, bmp, "timeline")
            val summary = list.joinToString("\n") { "- **${it.year}** — **${it.title}**${if (it.detail.isNotBlank()) ": ${it.detail}" else ""}" }
            return RenderedBitmapFile(savedPath, w, h, summary)
        } finally {
            bmp.recycle()
        }
    }

    // =============================================================================================
    // 4. CS / SCIENCE FLOWCHART RENDERER (720 × 560 PNG)
    // =============================================================================================

    fun renderFlowchartDiagram(
        context: Context,
        title: String,
        subject: String,
        nodes: List<FlowchartNodeSpec>
    ): RenderedBitmapFile? {
        if (nodes.size < 2) return null
        val list = nodes.take(7)
        val w = 720
        val h = min(MAX_STUDY_IMAGE_DIM_PX, max(440, 108 + list.size * 72))
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            drawStandardHeader(canvas, w, title, "${subject.uppercase(Locale.US)} · 720×$h", Color.parseColor("#EDE9FE"), Color.parseColor("#6D28D9"))

            val cx = w / 2f
            val usableH = h - 92f
            val slotH = usableH / list.size
            val boxH = min(46f, slotH * 0.64f)
            val arrowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334155"); strokeWidth = 2.2f }
            val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorInk; textSize = 13f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
            val smallP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorSlate; textSize = 10.5f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }

            list.forEachIndexed { idx, node ->
                val cy = 72f + idx * slotH + slotH / 2f
                val isTerm = node.type == "start" || node.type == "end" || idx == 0 || idx == list.lastIndex
                val isDecision = node.type == "decision" && !isTerm
                val fillColor = when {
                    idx == 0 || node.type == "start" -> Color.parseColor("#DCFCE7")
                    idx == list.lastIndex || node.type == "end" -> Color.parseColor("#FEE2E2")
                    isDecision -> Color.parseColor("#FEF3C7")
                    else -> Color.parseColor("#EFF6FF")
                }
                val strokeColor = when {
                    idx == 0 || node.type == "start" -> Color.parseColor("#15803D")
                    idx == list.lastIndex || node.type == "end" -> Color.parseColor("#B91C1C")
                    isDecision -> Color.parseColor("#B45309")
                    else -> Color.parseColor("#1D4ED8")
                }
                val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
                val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = strokeColor; style = Paint.Style.STROKE; strokeWidth = 2.2f }

                if (isDecision) {
                    val halfW = 165f
                    val halfH = boxH * 0.66f
                    val p = Path().apply {
                        moveTo(cx, cy - halfH)
                        lineTo(cx + halfW, cy)
                        lineTo(cx, cy + halfH)
                        lineTo(cx - halfW, cy)
                        close()
                    }
                    canvas.drawPath(p, fp)
                    canvas.drawPath(p, sp)
                    val label = truncateToWidth(node.label, txtP, halfW * 1.25f)
                    canvas.drawText(label, cx - txtP.measureText(label) / 2f, cy + 4.5f, txtP)
                    if (node.noNote.isNotBlank()) {
                        canvas.drawLine(cx + halfW, cy, cx + halfW + 46f, cy, arrowP)
                        drawArrowHead(canvas, cx + halfW + 30f, cy, cx + halfW + 46f, cy, Color.parseColor("#334155"), 7f)
                        canvas.drawText("No: ${node.noNote}", cx + halfW + 52f, cy + 4f, smallP)
                    }
                } else {
                    val boxW = if (isTerm) 250f else 390f
                    val r = RectF(cx - boxW / 2f, cy - boxH / 2f, cx + boxW / 2f, cy + boxH / 2f)
                    val rad = if (isTerm) boxH / 2f else 9f
                    canvas.drawRoundRect(r, rad, rad, fp)
                    canvas.drawRoundRect(r, rad, rad, sp)
                    val label = truncateToWidth(node.label, txtP, boxW - 26f)
                    canvas.drawText(label, cx - txtP.measureText(label) / 2f, cy + 4.5f, txtP)
                }

                if (idx < list.lastIndex) {
                    val nextCy = 72f + (idx + 1) * slotH + slotH / 2f
                    val yStart = cy + (if (isDecision) boxH * 0.66f else boxH / 2f)
                    val nextIsDec = list[idx + 1].type == "decision" && idx + 1 != list.lastIndex
                    val yEnd = nextCy - (if (nextIsDec) boxH * 0.66f else boxH / 2f)
                    canvas.drawLine(cx, yStart, cx, yEnd, arrowP)
                    drawArrowHead(canvas, cx, yEnd - 10f, cx, yEnd, Color.parseColor("#334155"), 7.5f)
                    if (isDecision) {
                        val yLbl = node.yesNote.ifBlank { "Yes" }
                        canvas.drawText(yLbl, cx + 10f, (yStart + yEnd) / 2f + 4f, smallP)
                    }
                }
            }

            drawOuterPlateBorder(canvas, w, h)
            val savedPath = savePng(context, bmp, "flow")
            return RenderedBitmapFile(savedPath, w, h)
        } finally {
            bmp.recycle()
        }
    }

    // =============================================================================================
    // 5. AI-GENERATED DIAGRAM TEXTBOOK PLATE COMPOSER (strictly ≤ 720px on BOTH width & height!)
    // =============================================================================================

    fun composeStudyDiagramPlate(
        context: Context,
        rawBitmap: Bitmap,
        blueprint: StudyDiagramBlueprint,
        anchoredLabels: List<AnchoredDiagramLabel> = emptyList()
    ): RenderedBitmapFile {
        val headerH = 44
        val useCalloutMargins = anchoredLabels.size >= 2 && blueprint.kind == StudyVisualKind.LABELED_DIAGRAM
        val showPartsStrip = !useCalloutMargins &&
            blueprint.kind == StudyVisualKind.LABELED_DIAGRAM &&
            blueprint.parts.isNotEmpty()
        val partsText = if (showPartsStrip) {
            "Key Parts: " + blueprint.parts.take(7).joinToString("  •  ") { it.name }
        } else ""
        val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 11.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val maxPlateW = MAX_STUDY_IMAGE_DIM_PX
        val wrappedKey = if (showPartsStrip) wrapText(partsText, keyPaint, (maxPlateW - 28).toFloat(), maxLines = 2) else emptyList()
        val footerH = when {
            wrappedKey.isNotEmpty() -> 14 + wrappedKey.size * 15
            useCalloutMargins -> 24
            else -> 0
        }
        val pad = 8
        val leftAnchors = if (useCalloutMargins) anchoredLabels.filter { it.xNorm < 0.5f }.sortedBy { it.yNorm } else emptyList()
        val rightAnchors = if (useCalloutMargins) anchoredLabels.filter { it.xNorm >= 0.5f }.sortedBy { it.yNorm } else emptyList()
        val leftMargin = if (leftAnchors.isNotEmpty()) 136 else pad
        val rightMargin = if (rightAnchors.isNotEmpty()) 136 else pad

        val maxImgW = maxPlateW - leftMargin - rightMargin
        val maxImgH = MAX_STUDY_IMAGE_DIM_PX - headerH - footerH - pad * 2
        val scale = min(
            1.0,
            min(maxImgW.toDouble() / max(1, rawBitmap.width), maxImgH.toDouble() / max(1, rawBitmap.height))
        )
        val drawW = max(120, (rawBitmap.width * scale).roundToInt())
        val drawH = max(120, (rawBitmap.height * scale).roundToInt())
        val plateW = if (useCalloutMargins) {
            MAX_STUDY_IMAGE_DIM_PX
        } else {
            min(MAX_STUDY_IMAGE_DIM_PX, max(drawW + pad * 2, 480))
        }
        val minCalloutH = if (useCalloutMargins) {
            max(leftAnchors.size, rightAnchors.size) * 34 + 36
        } else 0
        val contentH = max(drawH, minCalloutH)
        val plateH = min(MAX_STUDY_IMAGE_DIM_PX, headerH + footerH + contentH + pad * 2)

        val scaled = if (drawW != rawBitmap.width || drawH != rawBitmap.height) {
            Bitmap.createScaledBitmap(rawBitmap, drawW, drawH, true)
        } else rawBitmap

        val plate = Bitmap.createBitmap(plateW, plateH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(plate)
            canvas.drawColor(Color.WHITE)

            // Crisp textbook header with exact real-font title (never misspelled!)
            drawStandardHeader(
                canvas = canvas,
                w = plateW,
                title = blueprint.title,
                badge = "${blueprint.subject.uppercase(Locale.US)} · ${plateW}×${plateH}",
                badgeBg = Color.parseColor("#ECFDF5"),
                badgeFg = Color.parseColor("#047857"),
                height = headerH.toFloat()
            )

            // Centered ≤720p diagram bitmap inside available core area
            val coreWidth = plateW - leftMargin - rightMargin
            val imgLeft = leftMargin + (coreWidth - drawW) / 2f
            val imgTop = headerH + pad + (contentH - drawH) / 2f
            canvas.drawBitmap(scaled, imgLeft, imgTop, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

            // Draw real-font anti-overlapping straight/elbow leader-line labels (0% AI spelling errors!)
            if (useCalloutMargins) {
                fun distributeY(list: List<AnchoredDiagramLabel>, topBound: Float, botBound: Float): List<Float> {
                    if (list.isEmpty()) return emptyList()
                    val ys = list.map { (imgTop + it.yNorm * drawH).coerceIn(topBound, botBound) }.toMutableList()
                    val minGap = min(32f, ((botBound - topBound) / max(1, list.size)).coerceAtLeast(18f))
                    for (i in 1 until ys.size) {
                        if (ys[i] - ys[i - 1] < minGap) ys[i] = ys[i - 1] + minGap
                    }
                    if (ys.last() > botBound) {
                        val overflow = ys.last() - botBound
                        for (i in ys.indices) ys[i] -= overflow
                        for (i in ys.lastIndex - 1 downTo 0) {
                            if (ys[i + 1] - ys[i] < minGap) ys[i] = ys[i + 1] - minGap
                        }
                    }
                    return ys.map { it.coerceIn(topBound, botBound) }
                }

                val lblTop = headerH + 22f
                val lblBot = (plateH - footerH - 16f).coerceAtLeast(lblTop + 20f)
                val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1E293B")
                    strokeWidth = 1.45f
                    style = Paint.Style.STROKE
                }
                val haloP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    strokeWidth = 3.2f
                    style = Paint.Style.STROKE
                }
                val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = colorInk
                    textSize = 11.2f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }

                val leftYs = distributeY(leftAnchors, lblTop, lblBot)
                leftAnchors.forEachIndexed { idx, anc ->
                    val dx = imgLeft + anc.xNorm * drawW
                    val dy = imgTop + anc.yNorm * drawH
                    val ly = leftYs[idx]
                    val elbowX = (imgLeft - 8f).coerceAtLeast(118f)
                    val path = Path().apply {
                        moveTo(dx, dy)
                        lineTo(elbowX, ly)
                        lineTo(elbowX - 8f, ly)
                    }
                    canvas.drawPath(path, haloP)
                    canvas.drawPath(path, lineP)
                    canvas.drawCircle(dx, dy, 4.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
                    canvas.drawCircle(dx, dy, 2.9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A") })
                    val shown = truncateToWidth(anc.name, lblP, (elbowX - 18f).coerceAtLeast(60f))
                    lblP.textAlign = Paint.Align.RIGHT
                    canvas.drawText(shown, elbowX - 12f, ly + 4f, lblP)
                }

                val rightYs = distributeY(rightAnchors, lblTop, lblBot)
                rightAnchors.forEachIndexed { idx, anc ->
                    val dx = imgLeft + anc.xNorm * drawW
                    val dy = imgTop + anc.yNorm * drawH
                    val ly = rightYs[idx]
                    val elbowX = (imgLeft + drawW + 8f).coerceAtMost(plateW - 118f)
                    val path = Path().apply {
                        moveTo(dx, dy)
                        lineTo(elbowX, ly)
                        lineTo(elbowX + 8f, ly)
                    }
                    canvas.drawPath(path, haloP)
                    canvas.drawPath(path, lineP)
                    canvas.drawCircle(dx, dy, 4.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
                    canvas.drawCircle(dx, dy, 2.9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A") })
                    val shown = truncateToWidth(anc.name, lblP, (plateW - elbowX - 18f).coerceAtLeast(60f))
                    lblP.textAlign = Paint.Align.LEFT
                    canvas.drawText(shown, elbowX + 12f, ly + 4f, lblP)
                }

                val fTop = (plateH - footerH).toFloat()
                canvas.drawRect(0f, fTop, plateW.toFloat(), plateH.toFloat(), Paint().apply { color = colorHeaderBg })
                canvas.drawLine(0f, fTop, plateW.toFloat(), fTop, Paint().apply { color = colorBorder; strokeWidth = 1f })
                val footP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = colorMuted
                    textSize = 9.8f
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                }
                canvas.drawText("Clean 2D diagram with verified textbook labels (re-verify key parts for exams)", plateW / 2f, fTop + 15.5f, footP)
            } else if (wrappedKey.isNotEmpty()) {
                // Clean exact-spelling parts key strip at bottom (for LABELED_DIAGRAM only — omitted for MATH_GRAPH!)
                val fTop = (plateH - footerH).toFloat()
                canvas.drawRect(0f, fTop, plateW.toFloat(), plateH.toFloat(), Paint().apply { color = colorHeaderBg })
                canvas.drawLine(0f, fTop, plateW.toFloat(), fTop, Paint().apply { color = colorBorder; strokeWidth = 1f })
                var y = fTop + 17f
                wrappedKey.forEach { line ->
                    val tw = keyPaint.measureText(line)
                    canvas.drawText(line, (plateW - tw) / 2f, y, keyPaint)
                    y += 15f
                }
            }

            drawOuterPlateBorder(canvas, plateW, plateH)
            val savedPath = saveJpeg(context, plate, "diagram")
            return RenderedBitmapFile(savedPath, plateW, plateH)
        } finally {
            if (scaled !== rawBitmap) scaled.recycle()
            plate.recycle()
        }
    }

    // =============================================================================================
    // SHARED DRAWING PRIMITIVES
    // =============================================================================================

    private fun drawStandardHeader(
        canvas: Canvas,
        w: Int,
        title: String,
        badge: String,
        badgeBg: Int,
        badgeFg: Int,
        height: Float = 52f
    ) {
        canvas.drawRect(0f, 0f, w.toFloat(), height, Paint().apply { color = colorHeaderBg })
        canvas.drawLine(0f, height, w.toFloat(), height, Paint().apply { color = colorBorder; strokeWidth = 1.2f })
        val badgeW = drawPillBadge(canvas, w - 14f, height / 2f, badge, badgeBg, badgeFg)
        val tPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = if (height < 48f) 14.5f else 15.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val fitted = truncateToWidth(title, tPaint, w - badgeW - 38f)
        canvas.drawText(fitted, 16f, height / 2f + 5.5f, tPaint)
    }

    private fun drawPillBadge(canvas: Canvas, rightX: Float, centerY: Float, text: String, bg: Int, fg: Int): Float {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tw = p.measureText(text)
        val pw = tw + 14f
        val ph = 20f
        val rect = RectF(rightX - pw, centerY - ph / 2f, rightX, centerY + ph / 2f)
        canvas.drawRoundRect(rect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg })
        canvas.drawText(text, rect.left + 7f, centerY + 3.4f, p)
        return pw
    }

    private fun drawOuterPlateBorder(canvas: Canvas, w: Int, h: Int) {
        val p = Paint().apply { color = colorBorder; style = Paint.Style.STROKE; strokeWidth = 2f }
        canvas.drawRect(1f, 1f, w - 1f, h - 1f, p)
    }

    private fun drawArrowHead(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int, size: Float) {
        val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
        val a1 = angle - Math.toRadians(27.0)
        val a2 = angle + Math.toRadians(27.0)
        val path = Path().apply {
            moveTo(x2, y2)
            lineTo((x2 - size * cos(a1)).toFloat(), (y2 - size * sin(a1)).toFloat())
            lineTo((x2 - size * cos(a2)).toFloat(), (y2 - size * sin(a2)).toFloat())
            close()
        }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL })
    }

    private fun drawRayWithMidArrow(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, paint: Paint, arrowColor: Int) {
        canvas.drawLine(x1, y1, x2, y2, paint)
        val mx = (x1 + x2) * 0.52f
        val my = (y1 + y2) * 0.52f
        if (hypot(x2 - x1, y2 - y1) > 22f) {
            drawArrowHead(canvas, x1, y1, mx, my, arrowColor, 8.5f)
        }
    }

    private fun drawVerticalArrow(
        canvas: Canvas,
        x: Float,
        baseY: Float,
        tipY: Float,
        color: Int,
        dashed: Boolean,
        topLbl: String,
        botLbl: String
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = 3.2f
            if (dashed) pathEffect = DashPathEffect(floatArrayOf(6f, 5f), 0f)
        }
        canvas.drawLine(x, baseY, x, tipY, p)
        drawArrowHead(canvas, x, baseY, x, tipY, color, 9.5f)
        val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tipOffset = if (tipY < baseY) -7f else 15f
        val baseOffset = if (tipY < baseY) 16f else -7f
        canvas.drawText(topLbl, x - 5f, tipY + tipOffset, lp)
        canvas.drawText(botLbl, x - 5f, baseY + baseOffset, lp)
    }

    private fun drawAxisPoint(canvas: Canvas, x: Float, y: Float, label: String, below: Boolean) {
        canvas.drawCircle(x, y, 3.8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorInk })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tw = p.measureText(label)
        canvas.drawText(label, x - tw / 2f, if (below) y + 19f else y - 10f, p)
    }

    /** Draws a crisp NCERT-style straight pointer/leader line with an anchor dot & readable pill label. */
    private fun drawLeaderLabel(
        canvas: Canvas,
        anchorX: Float,
        anchorY: Float,
        labelX: Float,
        labelY: Float,
        text: String,
        alignLeft: Boolean
    ) {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 10.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tw = tp.measureText(text)
        val clampedY = labelY.coerceIn(72f, 412f)
        val tx = (if (alignLeft) labelX else labelX - tw).coerceIn(10f, 710f - tw)
        val elbowX = if (anchorX < tx) tx - 4f else if (anchorX > tx + tw) tx + tw + 4f else tx + tw / 2f

        val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334155"); strokeWidth = 1.25f }
        canvas.drawLine(anchorX, anchorY, elbowX, clampedY - 3f, lineP)
        canvas.drawCircle(anchorX, anchorY, 2.8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A") })

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 255, 255, 255) }
        val r = RectF(tx - 3f, clampedY - 12f, tx + tw + 3f, clampedY + 3f)
        canvas.drawRoundRect(r, 3f, 3f, bg)
        canvas.drawText(text, tx, clampedY, tp)
    }

    private fun truncateToWidth(text: String, paint: Paint, maxW: Float): String {
        if (maxW <= 12f || paint.measureText(text) <= maxW) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxW) end--
        return text.substring(0, end).trimEnd() + "…"
    }

    private fun wrapText(text: String, paint: Paint, maxW: Float, maxLines: Int): List<String> {
        val words = text.split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val cand = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(cand) <= maxW) {
                current = cand
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = word
                if (lines.size >= maxLines) break
            }
        }
        if (lines.size < maxLines && current.isNotEmpty()) {
            lines.add(truncateToWidth(current, paint, maxW))
        } else if (lines.size == maxLines && current.isNotEmpty()) {
            lines[maxLines - 1] = truncateToWidth(lines[maxLines - 1] + " " + current, paint, maxW)
        }
        return lines.take(maxLines)
    }
}
