package com.smartfocusai.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** One destination in the floating continuous-drag bottom navigation dock. */
data class BookNavItem(val icon: ImageVector, val label: String, val page: String)

/**
 * Smart Focus AI's book-style page-turn navigation: the main tabs (Focus, Routine, AI Tutor,
 * Tools) behave like pages in a physical book -- dragging the floating bottom dock's pill, or
 * swiping anywhere on the current screen, continuously peels/curls the current page to reveal the
 * next one underneath, exactly like turning a real page. Tapping a dock destination still jumps
 * straight there with a spring settle, same as before.
 *
 * Rendering safety invariants (these exist because an earlier revision froze/crashed on device):
 *  - At rest EXACTLY ONE page is composed. A second page is only ever mounted as the fixed
 *    reveal target of an in-progress turn (base/target captured at turn start, never re-picked
 *    mid-animation), so a turn can never trigger a chain of fresh heavy-page compositions while
 *    the spring is running.
 *  - Every page layer paints an opaque [FocusPalette.Bg] backdrop, so one page can never show
 *    through the other mid-turn.
 *  - The stage's swipe detector only claims clearly horizontal drags (|dx| > |dy|); vertical or
 *    diagonal-vertical movement is left entirely to nested scrolling, so lists keep scrolling.
 *  - Turn state is explicitly cleared whenever an animation lands, so progress can never get
 *    stuck mid-way with two pages and an input-blocking overlay live.
 *
 * Only ever mounted while there is no active Strict Focus lock (see MainActivity) -- a locked
 * session keeps the original simple tap-only navigation completely untouched for safety, since
 * the lock must reliably prevent ever reaching Routine/Tools, even momentarily mid-swipe.
 */
@Composable
fun BookCurlNavigationHost(
    pageOrder: List<String>,
    navItems: List<BookNavItem>,
    selectedPage: String,
    onSelectPage: (String) -> Unit,
    modifier: Modifier = Modifier,
    pageContent: @Composable (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val maxIndex = (pageOrder.size - 1).coerceAtLeast(0)
    val initialIndex = pageOrder.indexOf(selectedPage).coerceIn(0, maxIndex)
    val progressAnim = remember { Animatable(initialIndex.toFloat()) }
    var userDragActive by remember { mutableStateOf(false) }

    // Turn context: the page the turn started from and the page it is revealing. Captured once
    // when a turn begins and cleared when it lands -- the renderer never guesses indices from a
    // freely-moving progress value, which is what previously caused mid-animation page swaps.
    var turnBase by remember { mutableStateOf(-1) }
    var turnTarget by remember { mutableStateOf(-1) }

    fun settleTo(targetIndex: Int) {
        val clamped = targetIndex.coerceIn(0, maxIndex)
        val p = progressAnim.value
        val selected = pageOrder.indexOf(selectedPage).coerceIn(0, maxIndex)
        if (clamped == selected && abs(p - selected) < 0.002f) {
            // Already exactly where we should be -- just make sure no stale drag/turn state
            // survives (this path runs for dock onDragCancel-at-rest too, and a stuck
            // userDragActive=true here would permanently disable external page sync).
            userDragActive = false
            turnBase = -1
            turnTarget = -1
            return
        }
        // Set synchronously so an external LaunchedEffect(selectedPage) racing in right now
        // observes the drag/turn as active and stands down instead of fighting this animation.
        userDragActive = true
        scope.launch {
            if (turnBase < 0) turnBase = p.roundToInt().coerceIn(0, maxIndex)
            if (clamped != turnBase) {
                turnTarget = clamped
            } else {
                // Animating back to the page the turn started from: keep revealing the existing
                // neighbour so the same page pair renders in reverse -- overwriting the target
                // with the base here would collapse the turn and flip to single(round(progress)),
                // briefly showing the wrong page mid-flight.
                val keptTarget = turnTarget
                if (keptTarget < 0 || keptTarget == turnBase) {
                    turnTarget = if (p >= turnBase) {
                        (turnBase + 1).coerceAtMost(maxIndex)
                    } else {
                        (turnBase - 1).coerceAtLeast(0)
                    }
                }
            }
            progressAnim.animateTo(clamped.toFloat(), spring(dampingRatio = 0.86f, stiffness = 380f))
            turnBase = -1
            turnTarget = -1
            userDragActive = false
            if (pageOrder[clamped] != selectedPage) {
                onSelectPage(pageOrder[clamped])
            }
        }
    }

    // External navigation (BackHandler, deep link, task-focus redirect, lock auto-reset): turn
    // from whichever page is currently rendered to the newly selected one, then clear the state.
    LaunchedEffect(selectedPage) {
        val target = pageOrder.indexOf(selectedPage).coerceIn(0, maxIndex)
        if (!userDragActive && abs(progressAnim.value - target) > 0.004f) {
            if (turnBase < 0) turnBase = progressAnim.value.roundToInt().coerceIn(0, maxIndex)
            turnTarget = target
            progressAnim.animateTo(target.toFloat(), spring(dampingRatio = 0.86f, stiffness = 380f))
            turnBase = -1
            turnTarget = -1
        }
    }

    Column(modifier = modifier) {
        BookCurlPagerStage(
            pageCount = pageOrder.size,
            progress = progressAnim.value,
            turnBase = turnBase,
            turnTarget = turnTarget,
            onDragStart = {
                userDragActive = true
                if (turnBase < 0) {
                    turnBase = progressAnim.value.roundToInt().coerceIn(0, maxIndex)
                }
            },
            onDragProgress = { newProgress ->
                // A swipe stays within one page of where its turn began: the reveal target is
                // always the immediate neighbour in the swipe direction, so a single drag can
                // never walk the renderer across several fresh page compositions.
                val anchor = if (turnBase >= 0) turnBase else newProgress.roundToInt().coerceIn(0, maxIndex)
                val lo = (anchor - 1).coerceAtLeast(0)
                val hi = (anchor + 1).coerceAtMost(maxIndex)
                val clampedProgress = newProgress.coerceIn(lo.toFloat(), hi.toFloat())
                if (turnBase < 0) turnBase = clampedProgress.roundToInt().coerceIn(0, maxIndex)
                turnTarget = if (clampedProgress >= turnBase) {
                    (turnBase + 1).coerceAtMost(maxIndex)
                } else {
                    (turnBase - 1).coerceAtLeast(0)
                }
                scope.launch { progressAnim.snapTo(clampedProgress) }
            },
            onDragEnd = { velocity ->
                settleTo(resolveSnapTarget(progressAnim.value, velocity, maxIndex))
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { index -> pageContent(pageOrder[index]) }

        Spacer(Modifier.height(10.dp))

        ContinuousNavDock(
            items = navItems,
            progress = progressAnim.value,
            onTap = { index -> settleTo(index) },
            onDragStart = {
                userDragActive = true
                if (turnBase < 0) {
                    turnBase = progressAnim.value.roundToInt().coerceIn(0, maxIndex)
                }
            },
            onDragProgress = { newProgress ->
                // The pill may follow the finger across the whole dock; the reveal target only
                // hops to a new page after the finger commits well past the current one (0.75
                // hysteresis), which keeps boundary jitter from remounting pages.
                val p = newProgress.coerceIn(0f, maxIndex.toFloat())
                if (turnBase < 0) turnBase = p.roundToInt().coerceIn(0, maxIndex)
                val currentTarget = turnTarget
                if (currentTarget < 0 || abs(p - currentTarget) > 0.75f) {
                    turnTarget = p.roundToInt().coerceIn(0, maxIndex)
                }
                scope.launch { progressAnim.snapTo(p) }
            },
            onDragEnd = { _ ->
                settleTo(resolveSnapTarget(progressAnim.value, 0f, maxIndex))
            }
        )
    }
}

private fun resolveSnapTarget(progress: Float, velocityPerSecond: Float, maxIndex: Int): Int {
    var target = progress.roundToInt()
    if (abs(velocityPerSecond) > 0.35f) {
        target = if (velocityPerSecond > 0) ceil(progress).toInt() else floor(progress).toInt()
    }
    return target.coerceIn(0, maxIndex)
}

// =============================================================================================
// PAGE-CURL STAGE: hosts the live pair of turn pages + the curled-flap/shadow canvas overlay
// =============================================================================================

@Composable
private fun BookCurlPagerStage(
    pageCount: Int,
    progress: Float,
    turnBase: Int,
    turnTarget: Int,
    onDragStart: () -> Unit,
    onDragProgress: (Float) -> Unit,
    onDragEnd: (velocity: Float) -> Unit,
    modifier: Modifier = Modifier,
    pageContent: @Composable (Int) -> Unit
) {
    val latestOnDragStart = rememberUpdatedState(onDragStart)
    val latestOnDragProgress = rememberUpdatedState(onDragProgress)
    val latestOnDragEnd = rememberUpdatedState(onDragEnd)
    val latestProgress = rememberUpdatedState(progress)

    Box(
        modifier = modifier.pointerInput(pageCount) {
            // Direction-locked swipe: only a clearly horizontal drag (|dx| > |dy| past touch
            // slop) starts a page turn. Vertical-dominant movement backs off without consuming
            // anything so nested lists (e.g. the Tools key panel) keep scrolling untouched.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val downId = down.id
                val downPos = down.position
                val slop = viewConfiguration.touchSlop
                val velocityTracker = VelocityTracker()
                velocityTracker.addPosition(down.uptimeMillis, downPos)
                var lastTrackedTime = down.uptimeMillis
                var claimed = false
                var dragStartProgress = 0f

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == downId } ?: break
                    if (!change.pressed) break
                    if (!claimed && change.isConsumed) break

                    val totalDx = change.position.x - downPos.x
                    val totalDy = change.position.y - downPos.y

                    if (change.uptimeMillis > lastTrackedTime) {
                        lastTrackedTime = change.uptimeMillis
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                    }

                    if (!claimed) {
                        if (abs(totalDy) > slop && abs(totalDy) >= abs(totalDx)) {
                            // Vertical-dominant: this belongs to scrolling, not to us.
                            break
                        }
                        if (abs(totalDx) > slop && abs(totalDx) > abs(totalDy)) {
                            claimed = true
                            dragStartProgress = latestProgress.value
                            latestOnDragStart.value()
                        } else {
                            continue
                        }
                    }

                    change.consume()
                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                    latestOnDragProgress.value(dragStartProgress - totalDx / (widthPx * 0.85f))
                }

                if (claimed) {
                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                    val vel = velocityTracker.calculateVelocity().x
                    latestOnDragEnd.value(-vel / widthPx)
                }
            }
        }
    ) {
        if (pageCount <= 1) {
            Box(Modifier.fillMaxSize().background(FocusPalette.Bg)) { pageContent(0) }
            return@Box
        }

        val maxIndex = pageCount - 1
        val base = turnBase
        val target = turnTarget
        val activeTurn = base in 0..maxIndex && target in 0..maxIndex && base != target
        val restIndex = progress.roundToInt().coerceIn(0, maxIndex)
        val t = if (activeTurn) {
            ((progress - base) / (target - base)).coerceIn(0f, 1f)
        } else {
            0f
        }

        // UNDER layer -- one stable call site for the life of the stage. At rest it holds the
        // single live page; during a turn it holds the revealed target (same slot, so landing
        // the turn back on that exact page remounts nothing).
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (activeTurn) {
                        Modifier.graphicsLayer {
                            val s = 0.985f + 0.015f * t
                            scaleX = s
                            scaleY = s
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            Box(Modifier.fillMaxSize().background(FocusPalette.Bg)) {
                pageContent(if (activeTurn) target else restIndex)
            }
            if (activeTurn) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = (0.28f * (1f - t)).coerceIn(0f, 1f)))
                )
            }
        }

        if (activeTurn) {
            // Direction-aware turn: navigating toward Focus (target below base) keeps the
            // classic bottom-right peel so the revealed page sweeps in right-to-left; navigating
            // toward Tools (target above base) mirrors the whole curl horizontally so the new
            // page sweeps in from the opposite (left) side instead of always peeling the same way.
            val mirror = target > base

            // OVER layer -- the turning page, clipped along the live curl fold line, with its
            // own opaque backdrop so the revealed page can never bleed through it.
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(GenericShape { size, _ -> buildCurlClipPath(size, t, mirror) })
                    .background(FocusPalette.Bg)
            ) {
                pageContent(base)
            }

            // Curled back-flap + cast shadow, drawn above both pages (skipped at the turn's
            // exact endpoints where the geometry degenerates to nothing).
            if (t > 0.002f && t < 0.998f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (mirror) {
                        withTransform({
                            translate(size.width, 0f)
                            scale(-1f, 1f)
                        }) {
                            drawCurlFlap(size, t)
                        }
                    } else {
                        drawCurlFlap(size, t)
                    }
                }
            }
        }
    }
}

private fun Path.buildCurlClipPath(size: Size, t: Float, mirror: Boolean) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    // Direction-aware mirror: for a forward turn every x coordinate is flipped about the
    // page's vertical centre line (x -> w - x) while the path is built, so the curl peels
    // from the bottom-left instead of the bottom-right. Done coordinate-wise (no Matrix
    // API needed); y coordinates are untouched.
    val mx: (Float) -> Float = if (mirror) { x -> w - x } else { x -> x }
    val bx = w * (1f - 1.35f * t)
    val climbDistance = (h + w * 1.15f) * t
    val tx: Float
    val ty: Float
    if (climbDistance <= h) {
        tx = w
        ty = h - climbDistance
    } else {
        tx = w - (climbDistance - h)
        ty = 0f
    }

    if (ty > 0f) {
        if (bx >= 0f) {
            moveTo(mx(0f), 0f)
            lineTo(mx(w), 0f)
            lineTo(mx(w), ty)
            lineTo(mx(bx), h)
            lineTo(mx(0f), h)
            close()
        } else {
            val slope = (h - ty) / (bx - w)
            val ly = (ty + slope * (0f - w)).coerceAtLeast(0f)
            moveTo(mx(0f), 0f)
            lineTo(mx(w), 0f)
            lineTo(mx(w), ty)
            lineTo(mx(0f), ly)
            close()
        }
    } else {
        if (bx >= 0f) {
            moveTo(mx(0f), 0f)
            lineTo(mx(tx.coerceAtLeast(0f)), 0f)
            lineTo(mx(bx), h)
            lineTo(mx(0f), h)
            close()
        } else {
            val denom = bx - tx
            if (abs(denom) < 0.001f) {
                moveTo(mx(0f), 0f)
                lineTo(mx(w), 0f)
                lineTo(mx(0f), h)
                close()
            } else {
                val slope = h / denom
                val ly = (slope * (0f - tx)).coerceIn(0f, h)
                moveTo(mx(0f), 0f)
                lineTo(mx(tx.coerceAtLeast(0f)), 0f)
                lineTo(mx(0f), ly)
                close()
            }
        }
    }
}

private fun reflectAcross(point: Offset, p1: Offset, p2: Offset): Offset {
    val dx = p2.x - p1.x
    val dy = p2.y - p1.y
    val lenSq = dx * dx + dy * dy
    if (lenSq < 0.001f) return point
    val u = ((point.x - p1.x) * dx + (point.y - p1.y) * dy) / lenSq
    val projX = p1.x + u * dx
    val projY = p1.y + u * dy
    return Offset(2 * projX - point.x, 2 * projY - point.y)
}

private fun DrawScope.drawCurlFlap(size: Size, t: Float) {
    if (t <= 0.002f || t >= 0.998f) return
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val bx = w * (1f - 1.35f * t)
    val climbDistance = (h + w * 1.15f) * t
    val tx: Float
    val ty: Float
    if (climbDistance <= h) {
        tx = w
        ty = h - climbDistance
    } else {
        tx = w - (climbDistance - h)
        ty = 0f
    }

    val p1 = Offset(tx, ty)
    val p2 = Offset(bx, h)
    val foldLen = hypot(p2.x - p1.x, p2.y - p1.y)
    if (foldLen < 1f) return
    val cornerBR = reflectAcross(Offset(w, h), p1, p2)
    val cornerTR = if (ty <= 0.01f) reflectAcross(Offset(w, 0f), p1, p2) else null

    val fdx = p2.x - p1.x
    val fdy = p2.y - p1.y
    var nx = -fdy / foldLen
    var ny = fdx / foldLen
    if (nx * (w - p1.x) + ny * (h - p1.y) > 0f) {
        nx = -nx
        ny = -ny
    }

    // A. Drop shadow cast by the lifted page onto the newly revealed page underneath.
    val shadowWidth = 34f * sin(t * Math.PI.toFloat()) + 10f
    val shadowEnd = Offset(p1.x - nx * shadowWidth, p1.y - ny * shadowWidth)
    if (abs(shadowEnd.x - p1.x) + abs(shadowEnd.y - p1.y) > 1f) {
        val shadowPath = Path().apply {
            moveTo(p1.x, p1.y)
            lineTo(p2.x, p2.y)
            lineTo(p2.x - nx * shadowWidth, p2.y - ny * shadowWidth)
            lineTo(shadowEnd.x, shadowEnd.y)
            close()
        }
        drawPath(
            path = shadowPath,
            brush = Brush.linearGradient(
                0f to Color.Black.copy(alpha = 0.60f),
                0.45f to Color.Black.copy(alpha = 0.24f),
                1f to Color.Black.copy(alpha = 0f),
                start = Offset(p1.x, p1.y),
                end = shadowEnd
            )
        )
    }

    // B. Curled paper back-flap: cylindrical page-curl gradient + rim highlight.
    val flapPath = Path().apply {
        moveTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        lineTo(cornerBR.x, cornerBR.y)
        if (cornerTR != null) lineTo(cornerTR.x, cornerTR.y)
        close()
    }
    val flapDepthRaw = hypot(cornerBR.x - p2.x, cornerBR.y - p2.y)
    val flapDepth = if (flapDepthRaw < 1f) 60f else flapDepthRaw.coerceAtMost(140f)
    val flapEnd = Offset(p2.x + nx * flapDepth, p2.y + ny * flapDepth)
    if (abs(flapEnd.x - p2.x) + abs(flapEnd.y - p2.y) > 1f) {
        drawPath(
            path = flapPath,
            brush = Brush.linearGradient(
                0.0f to Color(0xFF0D1914),
                0.18f to Color(0xFF265341),
                0.42f to Color(0xFF18352A),
                1.0f to Color(0xFF0F211A),
                start = Offset(p2.x, p2.y),
                end = flapEnd
            )
        )
        drawPath(
            path = flapPath,
            color = Color(0xFF5FD3A8).copy(alpha = 0.35f),
            style = Stroke(width = 1.2.dp.toPx())
        )
    }
}

// =============================================================================================
// CONTINUOUS DRAG + TAP NAVIGATION DOCK (generalized N-segment floating capsule)
// =============================================================================================

@Composable
private fun ContinuousNavDock(
    items: List<BookNavItem>,
    progress: Float,
    onTap: (Int) -> Unit,
    onDragStart: () -> Unit,
    onDragProgress: (Float) -> Unit,
    onDragEnd: (velocity: Float) -> Unit
) {
    val latestOnTap = rememberUpdatedState(onTap)
    val latestOnDragStart = rememberUpdatedState(onDragStart)
    val latestOnDragProgress = rememberUpdatedState(onDragProgress)
    val latestOnDragEnd = rememberUpdatedState(onDragEnd)
    val count = items.size.coerceAtLeast(1)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(FocusPalette.DockSurfaceBrush)
            .border(1.dp, Color(0xFF23423C), RoundedCornerShape(99.dp))
            .pointerInput(count) {
                val edgePaddingPx = 6.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { latestOnDragStart.value() },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val trackWidth = size.width.toFloat().coerceAtLeast(1f)
                        val usableW = (trackWidth - edgePaddingPx * 2).coerceAtLeast(1f)
                        val cellW = usableW / count
                        val relX = change.position.x - edgePaddingPx - cellW / 2f
                        latestOnDragProgress.value((relX / cellW).coerceIn(0f, (count - 1).toFloat()))
                    },
                    onDragEnd = { latestOnDragEnd.value(0f) },
                    onDragCancel = { latestOnDragEnd.value(0f) }
                )
            }
            .pointerInput(count) {
                detectTapGestures(onTap = { offset ->
                    val trackWidth = size.width.toFloat().coerceAtLeast(1f)
                    val tapped = ((offset.x / trackWidth) * count).toInt().coerceIn(0, count - 1)
                    latestOnTap.value(tapped)
                })
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp)
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cellWidth = maxWidth / count
                // Spring settle to page 0 can transiently overshoot below zero (dampingRatio
                // < 1) — clamp so the pill offset can never feed negative padding (which threw
                // "Padding must be non-negative" and crashed the app on the nav dock).
                val pillOffset = (cellWidth * progress).coerceAtLeast(0.dp)

                Box(
                    modifier = Modifier
                        .padding(start = pillOffset)
                        .width(cellWidth)
                        .height(30.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(FocusPalette.MarigoldPillBrush)
                        .border(1.dp, FocusPalette.Marigold.copy(alpha = 0.55f), RoundedCornerShape(99.dp))
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    val dist = abs(progress - index)
                    val isActive = dist < 0.48f
                    // Icon-only, compact dock: no text labels -- the active pill + icon tint
                    // alone communicate the selected destination (label kept as contentDescription
                    // for accessibility).
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = if (isActive) FocusPalette.Ink else Color(0xFFD6CEC6),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
