package ua.dazhboh.widget.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.StripSegment
import ua.dazhboh.widget.data.model.WidgetThemeShell
import ua.dazhboh.widget.ui.locString
import kotlin.math.roundToInt

private val PopoverBg = Color(0xFFFFFDF7)
private val PopoverBorder = Color(0xFFE5DEC9)
private val PopoverBadgeBg = Color(0xFFE5E7EB)
private val PopoverBadgeText = Color(0xFF4B5563)
private val PopoverStateText = Color(0xFF374151)
private val PopoverIntervalText = Color(0xFF1F2937)
private val PopoverDurationText = Color(0xFF4B5563)
private val TimelineHours = listOf("00", "06", "12", "18", "24")
private val TimelinePillShape = RoundedCornerShape(7.dp)
private val TimelineHaloShape = RoundedCornerShape(11.dp)

@Composable
fun TimelineStrip(
    stripSegments: List<StripSegment>,
    markerFraction: Float,
    markerTimeLabel: String,
    mutedColor: Color,
    isEmergency: Boolean = false,
    themeShell: WidgetThemeShell? = null,
    textColor: Color = Color(0xFF3A2A00),
    selectedSegmentIndex: Int? = null,
    onSelectedSegmentChange: ((Int?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val pillHeight = 14.dp
    val haloPadding = 4.dp
    val haloHeight = pillHeight + haloPadding * 2 // 22.dp
    val markerSize = 22.dp
    val pillShape = TimelinePillShape
    val haloShape = TimelineHaloShape

    val totalMinutes = remember(stripSegments) {
        stripSegments
            .sumOf { (it.endMinute - it.startMinute).coerceAtLeast(1) }
            .coerceAtLeast(1)
    }

    var internalSelectedIndex by remember(stripSegments) { mutableStateOf<Int?>(null) }
    val activeSelectedIndex = if (onSelectedSegmentChange != null) selectedSegmentIndex else internalSelectedIndex
    val updateSelection: (Int?) -> Unit = { newIdx ->
        if (onSelectedSegmentChange != null) {
            onSelectedSegmentChange(newIdx)
        } else {
            internalSelectedIndex = newIdx
        }
    }
    val pillCentersPx = remember(stripSegments) { mutableStateMapOf<Int, Float>() }

    // Smoothly animate current-time marker and dark time pill position
    val animatedFraction by animateFloatAsState(
        targetValue = markerFraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
        label = "timelineMarkerFraction"
    )

    // Keep popover mounted during exit animation so fadeOut + scaleOut complete smoothly
    val popoverVisibleState = remember { MutableTransitionState(false) }
    var displayedSegment by remember(stripSegments) { mutableStateOf<StripSegment?>(null) }
    var displayedAnchorCenterPx by remember(stripSegments) { mutableStateOf(0f) }

    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(markerSize + 28.dp)
        ) {
            val density = LocalDensity.current
            val totalWidth = maxWidth
            val totalWidthPx = with(density) { totalWidth.toPx() }
            val markerOffset = (totalWidth * animatedFraction - markerSize / 2)
                .coerceIn(0.dp, (totalWidth - markerSize).coerceAtLeast(0.dp))

            var measuredPillWidthDp by remember { mutableStateOf(52.dp) }
            val pillHalfWidth = measuredPillWidthDp / 2
            val timePillOffset = (totalWidth * animatedFraction - pillHalfWidth)
                .coerceIn(0.dp, (totalWidth - measuredPillWidthDp).coerceAtLeast(0.dp))
            val timePillStart = timePillOffset
            val timePillEnd = timePillOffset + measuredPillWidthDp

            // Strip Row: Interactive pills with ~4dp gaps, centered vertically with marker
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(haloHeight),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                stripSegments.forEachIndexed { index, segment ->
                    val duration = (segment.endMinute - segment.startMinute).coerceAtLeast(1)
                    val weight = duration.toFloat() / totalMinutes.toFloat()
                    val isSelected = activeSelectedIndex == index

                    val haloProgress by animateFloatAsState(
                        targetValue = if (isSelected) 1f else 0f,
                        animationSpec = tween(durationMillis = 180),
                        label = "pillHalo_$index"
                    )

                    val baseColor = segmentBaseColor(segment.state)
                    val pillAlpha = if (segment.isPast) {
                        0.38f + (1f - 0.38f) * haloProgress
                    } else {
                        1f
                    }
                    val pillColor = baseColor.copy(alpha = pillAlpha)
                    val interactionSource = remember(index) { MutableInteractionSource() }

                    Box(
                        modifier = Modifier
                            .weight(weight)
                            .height(haloHeight)
                            .onGloballyPositioned { coords ->
                                val center = coords.positionInParent().x + coords.size.width / 2f
                                if (pillCentersPx[index] != center) {
                                    pillCentersPx[index] = center
                                }
                            }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null
                            ) {
                                updateSelection(if (isSelected) null else index)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        // Animated translucent outer halo/glow ring (~30% alpha at peak)
                        if (haloProgress > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(haloHeight)
                                    .background(
                                        baseColor.copy(alpha = 0.30f * haloProgress),
                                        haloShape
                                    )
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = (3f * haloProgress).dp)
                                .height(pillHeight)
                                .clip(pillShape)
                                .background(pillColor, pillShape)
                        )
                    }
                }
            }

            // White circular marker (~22dp) on top of the strip & halo
            val markerBorderColor = when (themeShell) {
                WidgetThemeShell.BLUE -> Color(0xFF9B8CFF)
                else -> Color(0xFFDAD5C4)
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset(markerOffset.roundToPx(), 0) }
                    .size(markerSize)
                    .background(Color.White, CircleShape)
                    .border(2.dp, markerBorderColor, CircleShape)
            )

            // Hour labels under strip: 00, 06, 12, 18, 24 — fade smoothly if overlapped by dark time pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = markerSize + 6.dp)
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val hours = TimelineHours
                val tickApproxWidth = 18.dp
                val usableTickSpan = (totalWidth - 4.dp - tickApproxWidth).coerceAtLeast(1.dp)
                val overlapMargin = 4.dp

                hours.forEachIndexed { idx, h ->
                    val tickFrac = idx / 4f
                    val tickLeft = 2.dp + usableTickSpan * tickFrac
                    val tickRight = tickLeft + tickApproxWidth
                    val overlapsPill = (timePillEnd + overlapMargin) > tickLeft &&
                            (timePillStart - overlapMargin) < tickRight
                    val tickAlpha by animateFloatAsState(
                        targetValue = if (overlapsPill) 0f else 1f,
                        animationSpec = tween(durationMillis = 180),
                        label = "tickAlpha_$h"
                    )
                    Text(
                        text = h,
                        color = mutedColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier.alpha(tickAlpha)
                    )
                }
            }

            // Contrasting time pill directly below marker
            val timePillBg = when (themeShell) {
                WidgetThemeShell.BLUE -> Color(0xFF4C4685)
                WidgetThemeShell.GRAY -> Color(0xFF4B5563)
                WidgetThemeShell.YELLOW -> Color(0xFF3A2A00)
                null -> if (isEmergency) Color(0xFF4B5563) else Color(0xFF3A2A00)
            }

            Box(
                modifier = Modifier
                    .offset(x = timePillOffset, y = markerSize + 3.dp)
                    .onGloballyPositioned { coords ->
                        val wDp = with(density) { coords.size.width.toDp() }
                        if (wDp > 0.dp && wDp != measuredPillWidthDp) {
                            measuredPillWidthDp = wDp
                        }
                    }
                    .background(timePillBg, RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = markerTimeLabel,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            // Sync MutableTransitionState with selection so enter and exit animations both run
            val selIdx = activeSelectedIndex
            val selectedSegment = selIdx?.let { stripSegments.getOrNull(it) }
            LaunchedEffect(selIdx, selectedSegment, totalWidthPx) {
                if (selIdx != null && selectedSegment != null) {
                    val totalMin = stripSegments
                        .sumOf { (it.endMinute - it.startMinute).coerceAtLeast(1) }
                        .coerceAtLeast(1)
                    val fallbackFraction =
                        ((selectedSegment.startMinute + selectedSegment.endMinute) / 2f) / totalMin.toFloat()
                    displayedSegment = selectedSegment
                    displayedAnchorCenterPx = pillCentersPx[selIdx] ?: (totalWidthPx * fallbackFraction)
                    popoverVisibleState.targetState = true
                } else {
                    popoverVisibleState.targetState = false
                }
            }

            val segForPopover = displayedSegment
            if (segForPopover != null && (popoverVisibleState.currentState || popoverVisibleState.targetState)) {
                SegmentPopover(
                    segment = segForPopover,
                    anchorCenterXPx = displayedAnchorCenterPx,
                    visibleState = popoverVisibleState,
                    isTomorrow = false,
                    onDismiss = { updateSelection(null) }
                )
            }
        }
    }
}

/**
 * Interactive 24-hour timeline bar for Tomorrow's schedule:
 * - Same pill height (14dp), rounded corners, spacing, and proportional widths as today's bar
 * - Full-saturation vibrant future colors (no dimmed/past styling, no current-time marker or time pill)
 * - Every pill is clickable and opens the floating SegmentPopover prefixed with "Завтра · ..."
 */
@Composable
fun TomorrowTimelineStrip(
    stripSegments: List<StripSegment>,
    selectedSegmentIndex: Int?,
    onSelectedSegmentChange: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val pillHeight = 14.dp
    val haloPadding = 4.dp
    val haloHeight = pillHeight + haloPadding * 2 // 22.dp
    val pillShape = RoundedCornerShape(pillHeight / 2)
    val haloShape = RoundedCornerShape(haloHeight / 2)

    val pillCentersPx = remember(stripSegments) { mutableStateMapOf<Int, Float>() }
    val popoverVisibleState = remember { MutableTransitionState(false) }
    var displayedSegment by remember(stripSegments) { mutableStateOf<StripSegment?>(null) }
    var displayedAnchorCenterPx by remember(stripSegments) { mutableStateOf(0f) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(haloHeight)
    ) {
        val density = LocalDensity.current
        val totalWidthPx = with(density) { maxWidth.toPx() }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(haloHeight),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val totalMinutes = stripSegments
                .sumOf { (it.endMinute - it.startMinute).coerceAtLeast(1) }
                .coerceAtLeast(1)

            stripSegments.forEachIndexed { index, segment ->
                val duration = (segment.endMinute - segment.startMinute).coerceAtLeast(1)
                val weight = duration.toFloat() / totalMinutes.toFloat()
                val isSelected = selectedSegmentIndex == index

                val haloProgress by animateFloatAsState(
                    targetValue = if (isSelected) 1f else 0f,
                    animationSpec = tween(durationMillis = 180),
                    label = "tomorrowPillHalo_$index"
                )

                val baseColor = segmentBaseColor(segment.state)
                val interactionSource = remember(index) { MutableInteractionSource() }

                Box(
                    modifier = Modifier
                        .weight(weight)
                        .height(haloHeight)
                        .onGloballyPositioned { coords ->
                            pillCentersPx[index] =
                                coords.positionInParent().x + coords.size.width / 2f
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            onSelectedSegmentChange(if (isSelected) null else index)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (haloProgress > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(haloHeight)
                                .background(
                                    baseColor.copy(alpha = 0.30f * haloProgress),
                                    haloShape
                                )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = (3f * haloProgress).dp)
                            .height(pillHeight)
                            .clip(pillShape)
                            .background(baseColor, pillShape)
                    )
                }
            }
        }

        val selIdx = selectedSegmentIndex
        val selectedSegment = selIdx?.let { stripSegments.getOrNull(it) }
        LaunchedEffect(selIdx, selectedSegment, totalWidthPx) {
            if (selIdx != null && selectedSegment != null) {
                val totalMin = stripSegments
                    .sumOf { (it.endMinute - it.startMinute).coerceAtLeast(1) }
                    .coerceAtLeast(1)
                val fallbackFraction =
                    ((selectedSegment.startMinute + selectedSegment.endMinute) / 2f) / totalMin.toFloat()
                displayedSegment = selectedSegment
                displayedAnchorCenterPx = pillCentersPx[selIdx] ?: (totalWidthPx * fallbackFraction)
                popoverVisibleState.targetState = true
            } else {
                popoverVisibleState.targetState = false
            }
        }

        val segForPopover = displayedSegment
        if (segForPopover != null && (popoverVisibleState.currentState || popoverVisibleState.targetState)) {
            SegmentPopover(
                segment = segForPopover,
                anchorCenterXPx = displayedAnchorCenterPx,
                visibleState = popoverVisibleState,
                isTomorrow = true,
                onDismiss = { onSelectedSegmentChange(null) }
            )
        }
    }
}

private fun segmentBaseColor(state: PowerState): Color = when (state) {
    PowerState.ON -> Color(0xFF2FB36B)
    PowerState.OFF -> Color(0xFFE5484D)
    PowerState.UNKNOWN -> Color(0xFF9CA3AF)
}

@Composable
private fun SegmentPopover(
    segment: StripSegment,
    anchorCenterXPx: Float,
    visibleState: MutableTransitionState<Boolean>,
    isTomorrow: Boolean = false,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val tailWidthDp = 12.dp
    val tailHeightDp = 7.dp
    val cornerRadiusDp = 16.dp
    val shadowPadDp = 6.dp
    val shadowPadPx = with(density) { shadowPadDp.toPx() }
    val tailGapPx = with(density) { 1.dp.roundToPx() }
    val minTailInsetPx = with(density) { (cornerRadiusDp + tailWidthDp / 2 + 2.dp).toPx() }

    var tailCenterXInCardPx by remember(anchorCenterXPx) { mutableStateOf<Float?>(null) }

    val positionProvider = remember(anchorCenterXPx, tailGapPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val targetCenterX = anchorBounds.left + anchorCenterXPx.roundToInt()
                val padInt = shadowPadPx.roundToInt()
                val minX = anchorBounds.left - padInt
                val maxX = (anchorBounds.right + padInt - popupContentSize.width).coerceAtLeast(minX)
                val popupX = (targetCenterX - popupContentSize.width / 2).coerceIn(minX, maxX)
                val popupY = (anchorBounds.top - popupContentSize.height - tailGapPx).coerceAtLeast(0)

                val cardWidth = (popupContentSize.width - padInt * 2).coerceAtLeast(1)
                val rawTailX = (targetCenterX - (popupX + padInt)).toFloat()
                val maxTailX = (cardWidth - minTailInsetPx).coerceAtLeast(minTailInsetPx)
                tailCenterXInCardPx = rawTailX.coerceIn(minTailInsetPx, maxTailX)

                return IntOffset(popupX, popupY)
            }
        }
    }

    val dotColor = segmentBaseColor(segment.state)
    val stateLabel = if (isTomorrow) {
        val tomorrowStatus = when (segment.state) {
            PowerState.ON -> locString(R.string.state_power_on)
            PowerState.OFF -> locString(R.string.strip_state_off)
            PowerState.UNKNOWN -> locString(R.string.strip_state_unknown)
        }
        "${locString(R.string.tomorrow_prefix)} · $tomorrowStatus"
    } else {
        when (segment.state) {
            PowerState.ON -> locString(R.string.strip_state_on)
            PowerState.OFF -> locString(R.string.strip_state_off)
            PowerState.UNKNOWN -> locString(R.string.strip_state_unknown)
        }
    }
    val timingLabel = if (isTomorrow) {
        null
    } else {
        when {
            segment.isCurrent -> locString(R.string.strip_timing_now)
            segment.isPast -> locString(R.string.strip_timing_past)
            else -> locString(R.string.strip_timing_next)
        }
    }
    val rangeText = segment.formattedRange.ifBlank {
        "%02d:%02d–%02d:%02d".format(
            segment.startMinute / 60, segment.startMinute % 60,
            (segment.endMinute / 60) % 24, segment.endMinute % 60
        )
    }
    val durationText = segment.formattedDuration

    val cardShape = RoundedCornerShape(cornerRadiusDp)

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        val dismissInteraction = remember { MutableInteractionSource() }
        var cardWidthPx by remember { mutableStateOf(0) }

        AnimatedVisibility(
            visibleState = visibleState,
            enter = fadeIn(tween(160)) + scaleIn(
                initialScale = 0.92f,
                transformOrigin = TransformOrigin(0.5f, 1f),
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f)
            ),
            exit = fadeOut(tween(120)) + scaleOut(
                targetScale = 0.94f,
                transformOrigin = TransformOrigin(0.5f, 1f),
                animationSpec = tween(120)
            )
        ) {
            Column(
                modifier = Modifier
                    .padding(start = shadowPadDp, end = shadowPadDp, top = shadowPadDp)
                    .clickable(
                        interactionSource = dismissInteraction,
                        indication = null,
                        onClick = onDismiss
                    )
            ) {
                // Floating rounded card
                Column(
                    modifier = Modifier
                        .onGloballyPositioned { cardWidthPx = it.size.width }
                        .shadow(elevation = 8.dp, shape = cardShape, clip = false)
                        .background(PopoverBg, cardShape)
                        .border(1.dp, PopoverBorder, cardShape)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    // Row 1: Dot + State label + Timing badge
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(dotColor, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stateLabel,
                            color = PopoverStateText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                        if (timingLabel != null) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .background(PopoverBadgeBg, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = timingLabel,
                                    color = PopoverBadgeText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Row 2: Large bold time range
                    Text(
                        text = rangeText,
                        color = PopoverIntervalText,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )

                    if (durationText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        // Row 3: Muted duration
                        Text(
                            text = durationText,
                            color = PopoverDurationText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }

                // Downward-pointing triangle tail seamlessly overlapping card's bottom border by 1.5dp
                if (cardWidthPx > 0) {
                    val tailHalfWidthPx = with(density) { (tailWidthDp / 2).toPx() }
                    val centerPx = tailCenterXInCardPx ?: (cardWidthPx / 2f)
                    val tailStartDp = with(density) { (centerPx - tailHalfWidthPx).coerceAtLeast(0f).toDp() }

                    Canvas(
                        modifier = Modifier
                            .offset(x = tailStartDp, y = (-1.5).dp)
                            .width(tailWidthDp)
                            .height(tailHeightDp)
                    ) {
                        val w = size.width
                        val h = size.height
                        val fillPath = Path().apply {
                            moveTo(0f, 0f)
                            lineTo(w, 0f)
                            lineTo(w / 2f, h)
                            close()
                        }
                        drawPath(path = fillPath, color = PopoverBg)

                        val strokePath = Path().apply {
                            moveTo(0f, 0f)
                            lineTo(w / 2f, h)
                            lineTo(w, 0f)
                        }
                        drawPath(
                            path = strokePath,
                            color = PopoverBorder,
                            style = Stroke(
                                width = 1.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }
            }
        }
    }
}
