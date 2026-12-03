package ua.dazhboh.widget.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.stats.PatternSummary
import ua.dazhboh.widget.data.stats.RelativeDayTag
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
    pages: List<ScheduleStatisticsReport>,
    selectedPeriod: StatsPeriod,
    onSelectPeriod: (StatsPeriod) -> Unit,
    onClearHistory: () -> Unit,
    isEnglish: Boolean,
    isConfigured: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier
) {
    val safePages = remember(pages) {
        if (pages.isNotEmpty()) pages else emptyList()
    }
    val initialPage = (safePages.size - 1).coerceAtLeast(0)
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { safePages.size.coerceAtLeast(1) }
    )
    val coroutineScope = rememberCoroutineScope()

    // Jump cleanly to the latest period page when switching between Day / Week / Month
    LaunchedEffect(selectedPeriod, safePages.size) {
        val target = (safePages.size - 1).coerceAtLeast(0)
        if (pagerState.currentPage != target) {
            pagerState.scrollToPage(target)
        }
    }

    val activeReport = safePages.getOrNull(pagerState.currentPage) ?: safePages.lastOrNull()
    val totalSavedDays = activeReport?.totalSavedDaysCount ?: 0

    // No status checkmark icon in the Statistics spoiler header (chevron only)
    SettingsAccordionCard(
        title = locString(R.string.section_statistics),
        isComplete = false,
        expanded = expanded,
        onToggle = onToggleExpanded,
        showStatusIcon = false,
        modifier = modifier
    ) {
        // 1. Sliding Period Segmented Pill ("День" / "Тиждень" / "Місяць")
        SlidingPeriodSegmentedPill(
            selectedPeriod = selectedPeriod,
            onSelectPeriod = onSelectPeriod
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (!isConfigured || safePages.isEmpty() || activeReport == null) {
            EmptyStatisticsPlaceholder(isConfigured = isConfigured)
        } else {
            // 2. Period navigator bar (shows active date / week range / month + tap arrows alongside swipe)
            PeriodNavigatorHeader(
                report = activeReport,
                canGoPrevious = pagerState.currentPage > 0,
                canGoNext = pagerState.currentPage < safePages.lastIndex,
                onPrevious = {
                    val prev = (pagerState.currentPage - 1).coerceAtLeast(0)
                    coroutineScope.launch { pagerState.animateScrollToPage(prev) }
                },
                onNext = {
                    val next = (pagerState.currentPage + 1).coerceAtMost(safePages.lastIndex)
                    coroutineScope.launch { pagerState.animateScrollToPage(next) }
                }
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 3. Symmetric Ratio Bar:
            //    - DAY mode: Green (power on) + Red (power off)
            //    - WEEK / MONTH modes: Clean Red-only outage indicator on neutral track
            SymmetricPeriodRatioBar(
                report = activeReport,
                isEnglish = isEnglish
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 4. Horizontally swipeable pager across Days / Weeks / Months
            //    Each page holds its interactive clickable bar chart + period-specific bottom card
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                key = { idx -> safePages.getOrNull(idx)?.pageId ?: "empty_$idx" },
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing))
            ) { pageIndex ->
                val pageReport = safePages.getOrNull(pageIndex) ?: activeReport
                StatisticsPeriodPageContent(
                    report = pageReport,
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
                text = if (totalSavedDays > 0) {
                    locString(R.string.stats_history_caption_days, totalSavedDays)
                } else {
                    locString(R.string.stats_history_caption)
                },
                fontSize = 11.sp,
                color = TextMuted,
                modifier = Modifier.weight(1f)
            )
            if (totalSavedDays > 0) {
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
private fun EmptyStatisticsPlaceholder(isConfigured: Boolean) {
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
}

@Composable
private fun PeriodNavigatorHeader(
    report: ScheduleStatisticsReport,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(enabled = canGoPrevious, onClick = onPrevious)
                .alpha(if (canGoPrevious) 1f else 0.28f),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = null,
                tint = TextDark,
                modifier = Modifier.size(20.dp)
            )
        }

        AnimatedContent(
            targetState = Triple(report.pageId, report.periodLabel, report.relativeDayTag),
            transitionSpec = {
                fadeIn(tween(200, easing = FastOutSlowInEasing))
                    .togetherWith(fadeOut(tween(140, easing = FastOutSlowInEasing)))
            },
            label = "periodNavTitle"
        ) { (_, label, relativeTag) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextDark
                )
                val badgeText = when (relativeTag) {
                    RelativeDayTag.TODAY -> locString(R.string.today_prefix)
                    RelativeDayTag.YESTERDAY -> locString(R.string.stats_yesterday_tag)
                    RelativeDayTag.NONE -> null
                }
                if (badgeText != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(AccentAmber.copy(alpha = 0.24f), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badgeText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextDark
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(enabled = canGoNext, onClick = onNext)
                .alpha(if (canGoNext) 1f else 0.28f),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = TextDark,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SymmetricPeriodRatioBar(
    report: ScheduleStatisticsReport,
    isEnglish: Boolean
) {
    val isDayMode = report.period == StatsPeriod.DAY
    val offFractionTarget = if (report.hasData) (report.powerOffPercent / 100f).coerceIn(0f, 1f) else 0f
    val onFractionTarget = if (report.hasData) (report.powerOnPercent / 100f).coerceIn(0f, 1f) else 0f

    val animatedOffFraction by animateFloatAsState(
        targetValue = offFractionTarget,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "statsRatioOff"
    )
    val animatedOnFraction by animateFloatAsState(
        targetValue = onFractionTarget,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "statsRatioOn"
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(CircleShape)
        ) {
            val w = size.width
            val h = size.height
            val radius = CornerRadius(h / 2f, h / 2f)

            if (!report.hasData) {
                drawRoundRect(
                    color = EmptyBarTrack,
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                    cornerRadius = radius
                )
            } else if (isDayMode) {
                // Day mode: green (power ON) + red (power OFF)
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
            } else {
                // Week & Month modes: clean red-only outage indicator over neutral track (no green segment)
                drawRoundRect(
                    color = EmptyBarTrack,
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                    cornerRadius = radius
                )
                val offW = (w * animatedOffFraction).coerceIn(0f, w)
                if (offW > 0.5f) {
                    drawRoundRect(
                        color = OutageCoral,
                        topLeft = Offset.Zero,
                        size = Size(offW, h),
                        cornerRadius = radius
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (isDayMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RatioLegendLabel(
                    dotColor = CheckGreen,
                    text = if (report.hasData) {
                        "${locString(R.string.stats_with_power)}: ${ScheduleStatisticsCalculator.formatDuration(report.totalPowerOnMinutes, isEnglish)} (${report.powerOnPercent.roundToInt()}%)"
                    } else {
                        "${locString(R.string.stats_with_power)}: —"
                    }
                )
                RatioLegendLabel(
                    dotColor = OutageCoral,
                    text = if (report.hasData) {
                        "${locString(R.string.stats_without_power)}: ${report.powerOffPercent.roundToInt()}%"
                    } else {
                        "${locString(R.string.stats_without_power)}: —"
                    }
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RatioLegendLabel(
                    dotColor = OutageCoral,
                    text = if (report.hasData) {
                        "${locString(R.string.stats_without_power)}: ${ScheduleStatisticsCalculator.formatDuration(report.totalOutageMinutes, isEnglish)} (${report.powerOffPercent.roundToInt()}%)"
                    } else {
                        "${locString(R.string.stats_without_power)}: —"
                    }
                )
                if (report.hasData) {
                    Text(
                        text = locString(R.string.stats_tracked_days_short, report.trackedDaysCount),
                        fontSize = 10.5.sp,
                        color = TextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun RatioLegendLabel(
    dotColor: Color,
    text: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor, CircleShape)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = TextDark,
            maxLines = 1
        )
    }
}

@Composable
private fun StatisticsPeriodPageContent(
    report: ScheduleStatisticsReport,
    isEnglish: Boolean
) {
    // Tapping a bar highlights it and shows bar-specific drill-down; tapping again returns to period summary
    var tappedBarIndex by remember(report.pageId) { mutableStateOf<Int?>(null) }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Interactive clickable bar chart (clean bars, zero outer halo!)
        InteractiveOutageBarChart(
            bars = report.bars,
            maxBarMinutes = report.maxBarOutageMinutes,
            avgBarMinutes = report.averageBarOutageMinutes,
            selectedIndex = tappedBarIndex,
            onSelectBar = { idx ->
                tappedBarIndex = if (tappedBarIndex == idx) null else idx
            },
            isEnglish = isEnglish
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Period-specific bottom card (Day details in Day mode, Week summary in Week mode, Month summary in Month mode)
        when (report.period) {
            StatsPeriod.DAY -> {
                DayDetailsBottomCard(
                    report = report,
                    highlightedBar = tappedBarIndex?.let { report.bars.getOrNull(it) },
                    isEnglish = isEnglish
                )
            }
            StatsPeriod.WEEK, StatsPeriod.MONTH -> {
                PeriodSummaryBottomCard(
                    report = report,
                    tappedBar = tappedBarIndex?.let { report.bars.getOrNull(it) },
                    onClearTappedBar = { tappedBarIndex = null },
                    isEnglish = isEnglish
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
private fun InteractiveOutageBarChart(
    bars: List<StatsBarItem>,
    maxBarMinutes: Int,
    avgBarMinutes: Float,
    selectedIndex: Int?,
    onSelectBar: (Int) -> Unit,
    isEnglish: Boolean
) {
    val safeMax = maxBarMinutes.coerceAtLeast(60).toFloat()
    val avgFractionTarget = (avgBarMinutes / safeMax).coerceIn(0f, 1f)
    val animatedAvgFraction by animateFloatAsState(
        targetValue = avgFractionTarget,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "avgLineFraction"
    )

    val chartAreaHeight = 122.dp
    val density = LocalDensity.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(InputBg, TileShape)
            .border(1.dp, InputBorder, TileShape)
            .padding(start = 10.dp, end = 10.dp, top = 11.dp, bottom = 9.dp)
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

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartAreaHeight)
        ) {
            val chartHeightPx = with(density) { chartAreaHeight.toPx() }
            val topPaddingPx = with(density) { 10.dp.toPx() }
            val bottomPaddingPx = with(density) { 4.dp.toPx() }
            val usableHeightPx = (chartHeightPx - topPaddingPx - bottomPaddingPx).coerceAtLeast(1f)

            Canvas(modifier = Modifier.fillMaxSize()) {
                val baseLineY = chartHeightPx - bottomPaddingPx
                drawLine(
                    color = ScreenBorder.copy(alpha = 0.7f),
                    start = Offset(0f, baseLineY),
                    end = Offset(size.width, baseLineY),
                    strokeWidth = 1.dp.toPx()
                )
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

            // Clickable bars — crisp edges strictly inside bar bounds (no translucent outer halo)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                bars.forEachIndexed { index, bar ->
                    val isSelected = selectedIndex == index
                    val targetHeightFraction = if (bar.hasData) {
                        if (bar.outageMinutes > 0) {
                            (bar.outageMinutes.toFloat() / safeMax).coerceIn(0.08f, 1f)
                        } else {
                            0.07f
                        }
                    } else {
                        0.05f
                    }

                    val animatedHeightFraction by animateFloatAsState(
                        targetValue = targetHeightFraction,
                        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                        label = "barHeight_${bar.id}"
                    )

                    val targetColor = when {
                        !bar.hasData -> if (isSelected) CardBorder else EmptyBarTrack
                        bar.outageMinutes == 0 -> if (isSelected) CheckGreen else CheckGreen.copy(alpha = 0.58f)
                        isSelected -> OutageCoral
                        else -> OutageAmberBar.copy(alpha = 0.88f)
                    }
                    val animatedBarColor by animateColorAsState(
                        targetValue = targetColor,
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                        label = "barColor_${bar.id}"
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
                            ),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 10.dp, bottom = 4.dp)
                        ) {
                            val barWidth = (size.width * 0.66f).coerceIn(10.dp.toPx(), 32.dp.toPx())
                            val left = (size.width - barWidth) / 2f
                            val barHeight = (size.height * animatedHeightFraction)
                                .coerceAtLeast(6.dp.toPx())
                            val top = (size.height - barHeight).coerceAtLeast(0f)
                            val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())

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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            bars.forEachIndexed { index, bar ->
                val isSelected = selectedIndex == index
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) TextDark else TextMuted,
                    animationSpec = tween(durationMillis = 180),
                    label = "barLabel_${bar.id}"
                )
                val interaction = remember(bar.id, "label") { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelectBar(index) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = bar.shortLabel,
                        fontSize = 10.sp,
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
private fun DayDetailsBottomCard(
    report: ScheduleStatisticsReport,
    highlightedBar: StatsBarItem?,
    isEnglish: Boolean
) {
    val activeIntervals = if (highlightedBar != null && highlightedBar.hasData) {
        highlightedBar.intervals
    } else {
        report.dayIntervals
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(ScreenBg.copy(alpha = 0.65f), TileShape)
            .border(1.dp, CardBorder, TileShape)
            .animateContentSize(animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = highlightedBar?.fullDateLabel ?: report.periodLabel,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextDark
                )
                val badgeText = if (highlightedBar == null) {
                    when (report.relativeDayTag) {
                        RelativeDayTag.TODAY -> locString(R.string.today_prefix)
                        RelativeDayTag.YESTERDAY -> locString(R.string.stats_yesterday_tag)
                        RelativeDayTag.NONE -> null
                    }
                } else null
                if (badgeText != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(AccentAmber.copy(alpha = 0.24f), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badgeText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextDark
                        )
                    }
                }
            }

            if (report.hasData) {
                val count = highlightedBar?.outageCount ?: report.windowStats.outageCount
                Text(
                    text = locString(R.string.stats_outages_count, count),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (count == 0) CheckGreen else OutageCoral
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (!report.hasData) {
            Text(
                text = locString(R.string.stats_bar_no_data),
                fontSize = 12.sp,
                color = TextMuted
            )
        } else {
            val shownOutage = highlightedBar?.outageMinutes ?: report.totalOutageMinutes
            val shownPowerOn = highlightedBar?.powerOnMinutes ?: report.totalPowerOnMinutes
            val shownStats = highlightedBar?.windowStats ?: report.windowStats

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${locString(R.string.stats_without_power)}: ${ScheduleStatisticsCalculator.formatDuration(shownOutage, isEnglish)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (shownOutage > 0) OutageCoral else CheckGreen
                )
                Text(
                    text = "${locString(R.string.stats_with_power)}: ${ScheduleStatisticsCalculator.formatDuration(shownPowerOn, isEnglish)}",
                    fontSize = 12.sp,
                    color = TextDark
                )
            }

            if (shownStats.hasOutages) {
                Spacer(modifier = Modifier.height(4.dp))
                val minStr = ScheduleStatisticsCalculator.formatDuration(shownStats.minMinutes ?: 0, isEnglish)
                val avgStr = ScheduleStatisticsCalculator.formatDuration(shownStats.avgMinutes ?: 0, isEnglish)
                val maxStr = ScheduleStatisticsCalculator.formatDuration(shownStats.maxMinutes ?: 0, isEnglish)
                Text(
                    text = "${locString(R.string.stats_window_min)} $minStr · ${locString(R.string.stats_window_avg)} $avgStr · ${locString(R.string.stats_window_max)} $maxStr",
                    fontSize = 11.sp,
                    color = TextMuted
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (activeIntervals.isEmpty()) {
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
                    for (entry in activeIntervals) {
                        Box(
                            modifier = Modifier
                                .clip(ChipShape)
                                .background(CardBg, ChipShape)
                                .border(1.dp, InputBorder, ChipShape)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = entry.formatRange(),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextDark
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeriodSummaryBottomCard(
    report: ScheduleStatisticsReport,
    tappedBar: StatsBarItem?,
    onClearTappedBar: () -> Unit,
    isEnglish: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(ScreenBg.copy(alpha = 0.65f), TileShape)
            .border(1.dp, CardBorder, TileShape)
            .animateContentSize(animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing))
            .padding(12.dp)
    ) {
        // Header: Week date range or Month label + outage count
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = report.periodLabel,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark
            )
            if (report.hasData) {
                Text(
                    text = locString(R.string.stats_outages_count, report.windowStats.outageCount),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (report.windowStats.outageCount == 0) CheckGreen else OutageCoral
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (!report.hasData) {
            Text(
                text = locString(R.string.stats_bar_no_data),
                fontSize = 12.sp,
                color = TextMuted
            )
        } else {
            // Total time without / with power
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${locString(R.string.stats_without_power)}: ${ScheduleStatisticsCalculator.formatDuration(report.totalOutageMinutes, isEnglish)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (report.totalOutageMinutes > 0) OutageCoral else CheckGreen
                )
                Text(
                    text = "${locString(R.string.stats_with_power)}: ${ScheduleStatisticsCalculator.formatDuration(report.totalPowerOnMinutes, isEnglish)}",
                    fontSize = 12.sp,
                    color = TextDark
                )
            }

            // Min / Avg / Max single outage window duration
            if (report.windowStats.hasOutages) {
                Spacer(modifier = Modifier.height(8.dp))
                val minStr = ScheduleStatisticsCalculator.formatDuration(report.windowStats.minMinutes ?: 0, isEnglish)
                val avgStr = ScheduleStatisticsCalculator.formatDuration(report.windowStats.avgMinutes ?: 0, isEnglish)
                val maxStr = ScheduleStatisticsCalculator.formatDuration(report.windowStats.maxMinutes ?: 0, isEnglish)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ChipShape)
                        .background(CardBg, ChipShape)
                        .border(1.dp, InputBorder, ChipShape)
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactStatCell(locString(R.string.stats_window_min), minStr, Modifier.weight(1f))
                    Box(modifier = Modifier.width(1.dp).height(20.dp).background(ScreenBorder))
                    CompactStatCell(locString(R.string.stats_window_avg), avgStr, Modifier.weight(1f))
                    Box(modifier = Modifier.width(1.dp).height(20.dp).background(ScreenBorder))
                    CompactStatCell(locString(R.string.stats_window_max), maxStr, Modifier.weight(1f))
                }
            }

            // Least / Most outage day breakdown for this Week or Month
            val primaryPattern: PatternSummary = if (report.period == StatsPeriod.WEEK) {
                report.weekdayPattern
            } else {
                report.monthDayPattern
            }
            if (primaryPattern.hasComparison) {
                Spacer(modifier = Modifier.height(10.dp))
                val least = primaryPattern.leastOutage!!
                val most = primaryPattern.mostOutage!!
                val leastText = if (report.period == StatsPeriod.WEEK) {
                    "${ScheduleStatisticsCalculator.shortWeekdayLabel(least.key, isEnglish)} · ${ScheduleStatisticsCalculator.formatCompactHours(least.avgOutageMinutes, isEnglish)}"
                } else {
                    val dayStr = if (isEnglish) "#${least.key}" else "${least.key}-е"
                    "$dayStr · ${ScheduleStatisticsCalculator.formatCompactHours(least.avgOutageMinutes, isEnglish)}"
                }
                val mostText = if (report.period == StatsPeriod.WEEK) {
                    "${ScheduleStatisticsCalculator.shortWeekdayLabel(most.key, isEnglish)} · ${ScheduleStatisticsCalculator.formatCompactHours(most.avgOutageMinutes, isEnglish)}"
                } else {
                    val dayStr = if (isEnglish) "#${most.key}" else "${most.key}-е"
                    "$dayStr · ${ScheduleStatisticsCalculator.formatCompactHours(most.avgOutageMinutes, isEnglish)}"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PatternBadge(
                        prefix = locString(R.string.stats_least_outages),
                        value = leastText,
                        accentColor = CheckGreen,
                        modifier = Modifier.weight(1f)
                    )
                    PatternBadge(
                        prefix = locString(R.string.stats_most_outages),
                        value = mostText,
                        accentColor = OutageCoral,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Tapped-bar drill-down preview inside Week / Month summary card
            AnimatedVisibility(
                visible = tappedBar != null,
                enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(200)),
                exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                if (tappedBar != null) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = ScreenBorder, thickness = 1.dp)
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tappedBar.fullDateLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextDark
                            )
                            Text(
                                text = if (tappedBar.hasData) {
                                    ScheduleStatisticsCalculator.formatDuration(tappedBar.outageMinutes, isEnglish)
                                } else {
                                    "—"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (tappedBar.outageMinutes > 0) OutageCoral else CheckGreen,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onClearTappedBar)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        if (!tappedBar.hasData) {
                            Text(
                                text = locString(R.string.stats_bar_no_data),
                                fontSize = 11.5.sp,
                                color = TextMuted
                            )
                        } else if (tappedBar.intervals.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(ChipShape)
                                    .background(CheckGreen.copy(alpha = 0.14f), ChipShape)
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = locString(R.string.all_day_on),
                                    fontSize = 11.sp,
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
                                val shown = tappedBar.intervals.take(10)
                                for (entry in shown) {
                                    val range = if (tappedBar.isMultiDay) {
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
                                            text = range,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = TextDark
                                        )
                                    }
                                }
                                val rem = tappedBar.intervals.size - shown.size
                                if (rem > 0) {
                                    Box(
                                        modifier = Modifier
                                            .clip(ChipShape)
                                            .background(AccentAmber.copy(alpha = 0.18f), ChipShape)
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "+$rem",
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
}

@Composable
private fun CompactStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = label, fontSize = 10.sp, color = TextMuted, maxLines = 1)
        Spacer(modifier = Modifier.height(1.dp))
        Text(text = value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextDark, maxLines = 1)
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
