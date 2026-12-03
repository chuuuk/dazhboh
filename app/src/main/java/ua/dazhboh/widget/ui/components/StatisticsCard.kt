package ua.dazhboh.widget.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.stats.PatternSummary
import ua.dazhboh.widget.data.stats.ScheduleStatisticsCalculator
import ua.dazhboh.widget.data.stats.ScheduleStatisticsReport
import ua.dazhboh.widget.data.stats.StatsBarItem
import ua.dazhboh.widget.data.stats.StatsPeriod
import ua.dazhboh.widget.ui.locString
import ua.dazhboh.widget.ui.theme.AccentAmber
import ua.dazhboh.widget.ui.theme.CardBg
import ua.dazhboh.widget.ui.theme.CardBorder
import ua.dazhboh.widget.ui.theme.CheckGreen
import ua.dazhboh.widget.ui.theme.InputBg
import ua.dazhboh.widget.ui.theme.InputBorder
import ua.dazhboh.widget.ui.theme.ScreenBg
import ua.dazhboh.widget.ui.theme.ScreenBorder
import ua.dazhboh.widget.ui.theme.TextDark
import ua.dazhboh.widget.ui.theme.TextMuted
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val OutageCoral = Color(0xFFE5484D)
private val OutageAmberBar = Color(0xFFF2A23A)
private val EmptyBarTrack = Color(0xFFEAE2C8)
private val TileShape = RoundedCornerShape(14.dp)
private val ChipShape = RoundedCornerShape(10.dp)
private val DashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
private val ShortDayMonthFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM")

@Composable
fun StatisticsCard(
    report: ScheduleStatisticsReport,
    selectedPeriod: StatsPeriod,
    onSelectPeriod: (StatsPeriod) -> Unit,
    onClearHistory: () -> Unit,
    isEnglish: Boolean,
    isConfigured: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedBarIndex by remember(report.period, report.bars.size, report.referenceDate) {
        mutableIntStateOf(report.defaultSelectedBarIndex.coerceIn(0, (report.bars.size - 1).coerceAtLeast(0)))
    }
    LaunchedEffect(report.period, report.defaultSelectedBarIndex, report.trackedDaysCount) {
        if (selectedBarIndex !in report.bars.indices || !report.bars[selectedBarIndex].hasData) {
            selectedBarIndex = report.defaultSelectedBarIndex.coerceIn(0, (report.bars.size - 1).coerceAtLeast(0))
        }
    }

    SettingsAccordionCard(
        title = locString(R.string.section_statistics),
        isComplete = isConfigured && report.hasData,
        expanded = expanded,
        onToggle = onToggleExpanded,
        modifier = modifier
    ) {
        // 1. Sliding Period Segmented Pill ("День" / "Тиждень" / "Місяць")
        SlidingPeriodSegmentedPill(
            selectedPeriod = selectedPeriod,
            onSelectPeriod = onSelectPeriod
        )

        Spacer(modifier = Modifier.height(14.dp))

        if (!isConfigured || !report.hasData) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TileShape)
                    .background(InputBg, TileShape)
                    .border(1.dp, InputBorder, TileShape)
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (!isConfigured) {
                        locString(R.string.stats_empty_not_configured)
                    } else {
                        locString(R.string.stats_empty_no_history)
                    },
                    fontSize = 12.5.sp,
                    color = TextMuted,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )
            }
        } else {
            // 2. Morphing Power Ratio Bar & Summary Metric Tiles
            PowerRatioAndMetricsSection(
                report = report,
                isEnglish = isEnglish
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 3. Interactive Clickable Bar Chart with Smooth Morphing Bar Heights & Gliding Avg Line
            InteractiveOutageBarChart(
                bars = report.bars,
                maxBarMinutes = report.maxBarOutageMinutes,
                avgBarMinutes = report.averageBarOutageMinutes,
                selectedIndex = selectedBarIndex,
                onSelectBar = { selectedBarIndex = it },
                isEnglish = isEnglish
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 4. Selected Bar Detail Card (smooth crossfade + slide + animateContentSize)
            val activeBar = report.bars.getOrNull(selectedBarIndex)
            if (activeBar != null) {
                SelectedBarDetailCard(
                    bar = activeBar,
                    isEnglish = isEnglish
                )
            }

            // 5. Weekday & Month-Day Pattern Insights
            if (report.weekdayPattern.hasComparison || report.monthDayPattern.hasComparison) {
                Spacer(modifier = Modifier.height(12.dp))
                PatternInsightsCard(
                    weekdayPattern = report.weekdayPattern,
                    monthDayPattern = report.monthDayPattern,
                    isEnglish = isEnglish
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = ScreenBorder.copy(alpha = 0.7f), thickness = 1.dp)
        Spacer(modifier = Modifier.height(8.dp))

        // Honest local-history caption + optional Clear link
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (report.totalSavedDaysCount > 0) {
                    locString(R.string.stats_history_caption_days, report.totalSavedDaysCount)
                } else {
                    locString(R.string.stats_history_caption)
                },
                fontSize = 11.sp,
                color = TextMuted,
                modifier = Modifier.weight(1f)
            )
            if (report.totalSavedDaysCount > 0) {
                Text(
                    text = locString(R.string.stats_clear_history),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onClearHistory)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun SlidingPeriodSegmentedPill(
    selectedPeriod: StatsPeriod,
    onSelectPeriod: (StatsPeriod) -> Unit
) {
    val options = listOf(
        StatsPeriod.DAY to locString(R.string.stats_period_day),
        StatsPeriod.WEEK to locString(R.string.stats_period_week),
        StatsPeriod.MONTH to locString(R.string.stats_period_month)
    )
    val selectedIndex = options.indexOfFirst { it.first == selectedPeriod }.coerceAtLeast(0)
    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(
            dampingRatio = 0.86f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "statsPeriodSlide"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(CircleShape)
            .background(InputBg, CircleShape)
            .border(1.dp, InputBorder, CircleShape)
            .padding(3.dp)
    ) {
        val density = LocalDensity.current
        val segmentWidth = maxWidth / options.size
        val segmentWidthPx = with(density) { segmentWidth.toPx() }

        // Fluid gliding amber pill indicator (placement-phase offset)
        Box(
            modifier = Modifier
                .offset { IntOffset((segmentWidthPx * animatedIndex).roundToInt(), 0) }
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(AccentAmber, CircleShape)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            options.forEach { (period, label) ->
                val isSelected = period == selectedPeriod
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White else TextDark,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    label = "statsTabText_${period.name}"
                )
                val interaction = remember(period) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelectPeriod(period) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PowerRatioAndMetricsSection(
    report: ScheduleStatisticsReport,
    isEnglish: Boolean
) {
    val onFractionTarget = (report.powerOnPercent / 100f).coerceIn(0f, 1f)
    val animatedOnFraction by animateFloatAsState(
        targetValue = onFractionTarget,
        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        label = "statsPowerOnRatio"
    )

    // Smooth dual-color Power Ratio Bar drawn cleanly in Canvas (draw-phase only)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(CircleShape)
    ) {
        val w = size.width
        val h = size.height
        val radius = CornerRadius(h / 2f, h / 2f)
        drawRoundRect(
            color = OutageCoral,
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = radius
        )
        val onW = (w * animatedOnFraction).coerceIn(0f, w)
        if (onW > 0.5f) {
            drawRoundRect(
                color = CheckGreen,
                topLeft = Offset.Zero,
                size = Size(onW, h),
                cornerRadius = radius
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // Two primary summary tiles: WITH power vs WITHOUT power
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MetricSummaryTile(
            title = locString(R.string.stats_with_power),
            dotColor = CheckGreen,
            primaryValue = ScheduleStatisticsCalculator.formatDuration(report.totalPowerOnMinutes, isEnglish),
            percentText = "${report.powerOnPercent.roundToInt()}%",
            modifier = Modifier.weight(1f)
        )
        MetricSummaryTile(
            title = locString(R.string.stats_without_power),
            dotColor = OutageCoral,
            primaryValue = ScheduleStatisticsCalculator.formatDuration(report.totalOutageMinutes, isEnglish),
            percentText = "${report.powerOffPercent.roundToInt()}%",
            modifier = Modifier.weight(1f)
        )
    }

    Spacer(modifier = Modifier.height(8.dp))

    // Min / Avg / Max single outage window duration strip
    val ws = report.windowStats
    val dash = "—"
    val minText = ws.minMinutes?.let { ScheduleStatisticsCalculator.formatDuration(it, isEnglish) } ?: dash
    val avgText = ws.avgMinutes?.let { ScheduleStatisticsCalculator.formatDuration(it, isEnglish) } ?: dash
    val maxText = ws.maxMinutes?.let { ScheduleStatisticsCalculator.formatDuration(it, isEnglish) } ?: dash

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(InputBg, TileShape)
            .border(1.dp, InputBorder, TileShape)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompactWindowStatItem(
            label = locString(R.string.stats_window_min),
            value = minText,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(24.dp)
                .background(ScreenBorder)
        )
        CompactWindowStatItem(
            label = locString(R.string.stats_window_avg),
            value = avgText,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(24.dp)
                .background(ScreenBorder)
        )
        CompactWindowStatItem(
            label = locString(R.string.stats_window_max),
            value = maxText,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MetricSummaryTile(
    title: String,
    dotColor: Color,
    primaryValue: String,
    percentText: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(TileShape)
            .background(InputBg, TileShape)
            .border(1.dp, InputBorder, TileShape)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor, CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    fontSize = 11.sp,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AnimatedMetricText(
                text = percentText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = dotColor
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        AnimatedMetricText(
            text = primaryValue,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = TextDark
        )
    }
}

@Composable
private fun CompactWindowStatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = TextMuted,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        AnimatedMetricText(
            text = value,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextDark
        )
    }
}

@Composable
private fun AnimatedMetricText(
    text: String,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight,
    color: Color
) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            val enter = slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it / 3 } +
                fadeIn(tween(220, easing = FastOutSlowInEasing))
            val exit = slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { -it / 3 } +
                fadeOut(tween(160, easing = FastOutSlowInEasing))
            enter.togetherWith(exit)
        },
        label = "metricMorph"
    ) { value ->
        Text(
            text = value,
            fontSize = fontSize,
            fontWeight = fontWeight,
            color = color,
            maxLines = 1
        )
    }
}

@Composable
private fun InteractiveOutageBarChart(
    bars: List<StatsBarItem>,
    maxBarMinutes: Int,
    avgBarMinutes: Float,
    selectedIndex: Int,
    onSelectBar: (Int) -> Unit,
    isEnglish: Boolean
) {
    val safeMax = maxBarMinutes.coerceAtLeast(60).toFloat()
    val avgFractionTarget = (avgBarMinutes / safeMax).coerceIn(0f, 1f)
    val animatedAvgFraction by animateFloatAsState(
        targetValue = avgFractionTarget,
        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        label = "avgLineFraction"
    )

    val chartAreaHeight = 128.dp
    val density = LocalDensity.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(InputBg, TileShape)
            .border(1.dp, InputBorder, TileShape)
            .padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = locString(R.string.stats_chart_title),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextDark
            )
            if (avgBarMinutes > 0f) {
                Text(
                    text = locString(
                        R.string.stats_chart_avg_badge,
                        ScheduleStatisticsCalculator.formatCompactHours(avgBarMinutes.roundToInt(), isEnglish)
                    ),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextMuted
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartAreaHeight)
        ) {
            val chartHeightPx = with(density) { chartAreaHeight.toPx() }
            val topPaddingPx = with(density) { 12.dp.toPx() }
            val bottomPaddingPx = with(density) { 4.dp.toPx() }
            val usableHeightPx = (chartHeightPx - topPaddingPx - bottomPaddingPx).coerceAtLeast(1f)

            // Subtle baseline & gliding dashed horizontal average reference line in Canvas
            Canvas(modifier = Modifier.fillMaxSize()) {
                val baseLineY = chartHeightPx - bottomPaddingPx
                drawLine(
                    color = ScreenBorder.copy(alpha = 0.7f),
                    start = Offset(0f, baseLineY),
                    end = Offset(size.width, baseLineY),
                    strokeWidth = 1.dp.toPx()
                )
                // Mid reference line (50%)
                val midY = baseLineY - usableHeightPx * 0.5f
                drawLine(
                    color = ScreenBorder.copy(alpha = 0.35f),
                    start = Offset(0f, midY),
                    end = Offset(size.width, midY),
                    strokeWidth = 1.dp.toPx()
                )
                if (animatedAvgFraction > 0.01f) {
                    val avgY = (baseLineY - usableHeightPx * animatedAvgFraction)
                        .coerceIn(topPaddingPx, baseLineY)
                    drawLine(
                        color = AccentAmber.copy(alpha = 0.9f),
                        start = Offset(0f, avgY),
                        end = Offset(size.width, avgY),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = DashEffect
                    )
                }
            }

            // Clickable Bars Row
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (bars.size == 1) 72.dp else 2.dp),
                horizontalArrangement = Arrangement.spacedBy(if (bars.size <= 3) 14.dp else 6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                bars.forEachIndexed { index, bar ->
                    val isSelected = index == selectedIndex
                    val targetHeightFraction = if (bar.hasData) {
                        if (bar.outageMinutes > 0) {
                            (bar.outageMinutes.toFloat() / safeMax).coerceIn(0.08f, 1f)
                        } else {
                            0.08f // clean low green pill for 0-outage days
                        }
                    } else {
                        0.05f
                    }

                    val animatedHeightFraction by animateFloatAsState(
                        targetValue = targetHeightFraction,
                        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
                        label = "barHeight_${bar.id}"
                    )

                    val targetColor = when {
                        !bar.hasData -> if (isSelected) CardBorder else EmptyBarTrack
                        bar.outageMinutes == 0 -> if (isSelected) CheckGreen else CheckGreen.copy(alpha = 0.55f)
                        isSelected -> OutageCoral
                        else -> OutageAmberBar.copy(alpha = 0.85f)
                    }
                    val animatedBarColor by animateColorAsState(
                        targetValue = targetColor,
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                        label = "barColor_${bar.id}"
                    )

                    val animatedScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.06f else 1f,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
                        label = "barScale_${bar.id}"
                    )

                    val interaction = remember(bar.id) { MutableInteractionSource() }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelectBar(index) }
                            )
                            .graphicsLayer {
                                scaleX = animatedScale
                                scaleY = animatedScale
                            },
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 12.dp, bottom = 4.dp)
                        ) {
                            val barWidth = (size.width * 0.68f).coerceIn(10.dp.toPx(), 34.dp.toPx())
                            val left = (size.width - barWidth) / 2f
                            val barHeight = (size.height * animatedHeightFraction)
                                .coerceAtLeast(6.dp.toPx())
                            val top = (size.height - barHeight).coerceAtLeast(0f)
                            val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())

                            if (isSelected) {
                                val haloPad = 3.dp.toPx()
                                drawRoundRect(
                                    color = animatedBarColor.copy(alpha = 0.22f),
                                    topLeft = Offset(left - haloPad, (top - haloPad).coerceAtLeast(0f)),
                                    size = Size(barWidth + haloPad * 2, (barHeight + haloPad * 2).coerceAtMost(size.height)),
                                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                )
                            }

                            drawRoundRect(
                                color = animatedBarColor,
                                topLeft = Offset(left, top),
                                size = Size(barWidth, barHeight),
                                cornerRadius = radius
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Bar X-axis labels (aligned 1:1 with bars, clickable too for generous touch targets)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (bars.size == 1) 72.dp else 2.dp),
            horizontalArrangement = Arrangement.spacedBy(if (bars.size <= 3) 14.dp else 6.dp)
        ) {
            bars.forEachIndexed { index, bar ->
                val isSelected = index == selectedIndex
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) TextDark else TextMuted,
                    animationSpec = tween(durationMillis = 200),
                    label = "barLabel_${bar.id}"
                )
                val interaction = remember(bar.id, "label") { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelectBar(index) }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = bar.shortLabel,
                        fontSize = 10.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = labelColor,
                        maxLines = 1,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectedBarDetailCard(
    bar: StatsBarItem,
    isEnglish: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(ScreenBg.copy(alpha = 0.65f), TileShape)
            .border(1.dp, CardBorder, TileShape)
            .animateContentSize(animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing))
            .padding(12.dp)
    ) {
        AnimatedContent(
            targetState = bar,
            transitionSpec = {
                val enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 8 }
                val exit = fadeOut(tween(150, easing = FastOutSlowInEasing)) +
                    slideOutVertically(tween(150, easing = FastOutSlowInEasing)) { -it / 8 }
                enter.togetherWith(exit)
            },
            label = "selectedBarDetail"
        ) { item ->
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.fullDateLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextDark
                        )
                        if (item.isToday && !item.isMultiDay) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(AccentAmber.copy(alpha = 0.24f), CircleShape)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = locString(R.string.today_prefix),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextDark
                                )
                            }
                        }
                    }

                    if (item.hasData) {
                        val badgeColor = if (item.outageCount == 0) CheckGreen else OutageCoral
                        Text(
                            text = locString(R.string.stats_outages_count, item.outageCount),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (!item.hasData) {
                    Text(
                        text = locString(R.string.stats_bar_no_data),
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                } else {
                    // Compact power-off / power-on / min-avg-max readout
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${locString(R.string.stats_without_power)}: ${ScheduleStatisticsCalculator.formatDuration(item.outageMinutes, isEnglish)}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (item.outageMinutes > 0) OutageCoral else CheckGreen
                        )
                        Text(
                            text = "${locString(R.string.stats_with_power)}: ${ScheduleStatisticsCalculator.formatDuration(item.powerOnMinutes, isEnglish)}",
                            fontSize = 12.sp,
                            color = TextDark
                        )
                    }

                    if (item.windowStats.hasOutages) {
                        Spacer(modifier = Modifier.height(4.dp))
                        val minStr = ScheduleStatisticsCalculator.formatDuration(item.windowStats.minMinutes ?: 0, isEnglish)
                        val avgStr = ScheduleStatisticsCalculator.formatDuration(item.windowStats.avgMinutes ?: 0, isEnglish)
                        val maxStr = ScheduleStatisticsCalculator.formatDuration(item.windowStats.maxMinutes ?: 0, isEnglish)
                        Text(
                            text = "${locString(R.string.stats_window_min)} $minStr · ${locString(R.string.stats_window_avg)} $avgStr · ${locString(R.string.stats_window_max)} $maxStr",
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (item.intervals.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(ChipShape)
                                .background(CheckGreen.copy(alpha = 0.14f), ChipShape)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = locString(R.string.all_day_on),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = CheckGreen
                            )
                        }
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val shownIntervals = item.intervals.take(12)
                            for (entry in shownIntervals) {
                                val text = if (item.isMultiDay) {
                                    "${entry.date.format(ShortDayMonthFmt)} · ${entry.formatRange()}"
                                } else {
                                    entry.formatRange()
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(ChipShape)
                                        .background(CardBg, ChipShape)
                                        .border(1.dp, InputBorder, ChipShape)
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = text,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextDark
                                    )
                                }
                            }
                            val remaining = item.intervals.size - shownIntervals.size
                            if (remaining > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(ChipShape)
                                        .background(AccentAmber.copy(alpha = 0.18f), ChipShape)
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "+$remaining",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextDark
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PatternInsightsCard(
    weekdayPattern: PatternSummary,
    monthDayPattern: PatternSummary,
    isEnglish: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(InputBg, TileShape)
            .border(1.dp, InputBorder, TileShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (weekdayPattern.hasComparison) {
            val least = weekdayPattern.leastOutage!!
            val most = weekdayPattern.mostOutage!!
            PatternRow(
                title = locString(R.string.stats_pattern_weekday),
                leastLabel = "${ScheduleStatisticsCalculator.shortWeekdayLabel(least.key, isEnglish)} · ${ScheduleStatisticsCalculator.formatCompactHours(least.avgOutageMinutes, isEnglish)}",
                mostLabel = "${ScheduleStatisticsCalculator.shortWeekdayLabel(most.key, isEnglish)} · ${ScheduleStatisticsCalculator.formatCompactHours(most.avgOutageMinutes, isEnglish)}"
            )
        }
        if (weekdayPattern.hasComparison && monthDayPattern.hasComparison) {
            HorizontalDivider(color = ScreenBorder.copy(alpha = 0.6f), thickness = 1.dp)
        }
        if (monthDayPattern.hasComparison) {
            val least = monthDayPattern.leastOutage!!
            val most = monthDayPattern.mostOutage!!
            val leastDay = if (isEnglish) "#${least.key}" else "${least.key}-е"
            val mostDay = if (isEnglish) "#${most.key}" else "${most.key}-е"
            PatternRow(
                title = locString(R.string.stats_pattern_monthday),
                leastLabel = "$leastDay · ${ScheduleStatisticsCalculator.formatCompactHours(least.avgOutageMinutes, isEnglish)}",
                mostLabel = "$mostDay · ${ScheduleStatisticsCalculator.formatCompactHours(most.avgOutageMinutes, isEnglish)}"
            )
        }
    }
}

@Composable
private fun PatternRow(
    title: String,
    leastLabel: String,
    mostLabel: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextDark
        )
        Spacer(modifier = Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PatternBadge(
                prefix = locString(R.string.stats_least_outages),
                value = leastLabel,
                accentColor = CheckGreen,
                modifier = Modifier.weight(1f)
            )
            PatternBadge(
                prefix = locString(R.string.stats_most_outages),
                value = mostLabel,
                accentColor = OutageCoral,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun PatternBadge(
    prefix: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(ChipShape)
            .background(accentColor.copy(alpha = 0.09f), ChipShape)
            .border(1.dp, accentColor.copy(alpha = 0.25f), ChipShape)
            .padding(horizontal = 9.dp, vertical = 6.dp)
    ) {
        Text(
            text = prefix,
            fontSize = 10.sp,
            color = accentColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = TextDark,
            maxLines = 1
        )
    }
}
