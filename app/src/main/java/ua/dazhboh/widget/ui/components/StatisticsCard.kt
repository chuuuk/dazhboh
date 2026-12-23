package ua.dazhboh.widget.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.launch
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.stats.DaySegmentItem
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
private val EmptyBarTrack = Color(0xFFEAE2C8)
private val StatsPopoverBg = Color(0xFFFFFDF7)
private val StatsPopoverBorder = Color(0xFFE5DEC9)
private val StatsPopoverStateText = Color(0xFF374151)
private val StatsPopoverRangeText = Color(0xFF1F2937)
private val StatsPopoverDurationText = Color(0xFF4B5563)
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
    val totalSavedDays = safePages.lastOrNull()?.totalSavedDaysCount ?: 0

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

        if (!isConfigured || safePages.isEmpty()) {
            EmptyStatisticsPlaceholder(isConfigured = isConfigured)
        } else {
            // Key pager state by selectedPeriod so switching Day / Week / Month always lands immediately
            // on the latest page of the new period with zero stale-index flash or lingering selection.
            key(selectedPeriod) {
                val initialPage = (safePages.size - 1).coerceAtLeast(0)
                val pagerState = rememberPagerState(
                    initialPage = initialPage,
                    pageCount = { safePages.size.coerceAtLeast(1) }
                )
                val coroutineScope = rememberCoroutineScope()

                LaunchedEffect(safePages.size) {
                    val lastIdx = (safePages.size - 1).coerceAtLeast(0)
                    if (pagerState.currentPage > lastIdx) {
                        pagerState.scrollToPage(lastIdx)
                    }
                }

                val activePageIndex = pagerState.currentPage.coerceIn(0, safePages.lastIndex)
                val activeReport = safePages[activePageIndex]

                // 2. Period navigator bar (shows active date / week range / month + tap arrows alongside swipe)
                PeriodNavigatorHeader(
                    report = activeReport,
                    canGoPrevious = activePageIndex > 0,
                    canGoNext = activePageIndex < safePages.lastIndex,
                    onPrevious = {
                        val prev = (activePageIndex - 1).coerceAtLeast(0)
                        coroutineScope.launch { pagerState.animateScrollToPage(prev) }
                    },
                    onNext = {
                        val next = (activePageIndex + 1).coerceAtMost(safePages.lastIndex)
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
                        isActivePage = pageIndex == activePageIndex,
                        isEnglish = isEnglish
                    )
                }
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
                // Week & Month modes: clean red-only outage indicator over neutral track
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
            val offPctInt = report.powerOffPercent.roundToInt().coerceIn(0, 100)
            val onPctInt = (100 - offPctInt).coerceIn(0, 100)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RatioLegendLabel(
                    dotColor = CheckGreen,
                    text = if (report.hasData) {
                        "${locString(R.string.stats_with_power)}: ${ScheduleStatisticsCalculator.formatDuration(report.totalPowerOnMinutes, isEnglish)} ($onPctInt%)"
                    } else {
                        "${locString(R.string.stats_with_power)}: —"
                    }
                )
                RatioLegendLabel(
                    dotColor = OutageCoral,
                    text = if (report.hasData) {
                        "${locString(R.string.stats_without_power)}: $offPctInt%"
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
    isActivePage: Boolean,
    isEnglish: Boolean
) {
    when (report.period) {
        StatsPeriod.DAY -> {
            // Day mode: interactive segment bar chart with main-widget-style popover + STATIC day summary card
            var selectedSegmentIdx by remember(report.pageId, report.daySegments) { mutableStateOf<Int?>(null) }

            // Dismiss any open popover when swiping away from this day page
            LaunchedEffect(isActivePage) {
                if (!isActivePage && selectedSegmentIdx != null) {
                    selectedSegmentIdx = null
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                DaySegmentBarChart(
                    segments = report.daySegments,
                    maxScaleMinutes = report.maxBarScaleMinutes,
                    selectedIndex = selectedSegmentIdx,
                    onSelectSegment = { idx ->
                        selectedSegmentIdx = if (selectedSegmentIdx == idx) null else idx
                    },
                    onDismissPopover = { selectedSegmentIdx = null },
                    isEnglish = isEnglish
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Static Day summary card — never changes when tapping segments
                StaticDaySummaryBottomCard(
                    report = report,
                    isEnglish = isEnglish
                )
            }
        }

        StatsPeriod.WEEK, StatsPeriod.MONTH -> {
            var tappedBarIndex by remember(report.pageId, report.bars) { mutableStateOf<Int?>(null) }
            val isMonthMode = report.period == StatsPeriod.MONTH

            // Clear any tapped day selection when swiping away from this page
            LaunchedEffect(isActivePage) {
                if (!isActivePage && tappedBarIndex != null) {
                    tappedBarIndex = null
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                PairedPowerBarChart(
                    bars = report.bars,
                    maxScaleMinutes = report.maxBarScaleMinutes,
                    avgOutageMinutes = report.averageBarOutageMinutes,
                    isMonthMode = isMonthMode,
                    selectedIndex = tappedBarIndex,
                    onSelectBar = { idx ->
                        if (report.hasData) {
                            tappedBarIndex = if (tappedBarIndex == idx) null else idx
                        }
                    },
                    isEnglish = isEnglish
                )

                Spacer(modifier = Modifier.height(10.dp))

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

/**
 * Interactive Day segment bar chart:
 * - Each contiguous Power ON (green) or Power OFF (red) interval is a crisp clickable vertical bar.
 * - Tapping a bar displays a floating main-widget-style popover (`DaySegmentPopover`) showing status,
 *   exact time range, and formatted duration — never altering the static bottom summary card.
 */
@Composable
private fun DaySegmentBarChart(
    segments: List<DaySegmentItem>,
    maxScaleMinutes: Int,
    selectedIndex: Int?,
    onSelectSegment: (Int) -> Unit,
    onDismissPopover: () -> Unit,
    isEnglish: Boolean
) {
    val safeMax = maxScaleMinutes.coerceAtLeast(120).toFloat()
    val chartAreaHeight = 122.dp
    val density = LocalDensity.current
    val barCentersPx = remember(segments) { mutableStateMapOf<Int, Float>() }
    val popoverVisibleState = remember(segments) { MutableTransitionState(false) }
    var displayedSegment by remember(segments) { mutableStateOf<DaySegmentItem?>(null) }
    var displayedAnchorCenterPx by remember(segments) { mutableStateOf(0f) }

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
                text = locString(R.string.stats_day_chart_title),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextDark
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactLegendDot(CheckGreen, locString(R.string.stats_with_power))
                CompactLegendDot(OutageCoral, locString(R.string.stats_without_power))
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartAreaHeight)
        ) {
            val totalWidthPx = with(density) { maxWidth.toPx() }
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
            }

            if (segments.isEmpty()) {
                // Balanced placeholder bars when no schedule is saved for this day
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    repeat(6) {
                        Canvas(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(top = 10.dp, bottom = 4.dp)
                        ) {
                            val barWidth = (size.width * 0.62f).coerceIn(10.dp.toPx(), 28.dp.toPx())
                            val left = (size.width - barWidth) / 2f
                            val barHeight = 6.dp.toPx()
                            drawRoundRect(
                                color = EmptyBarTrack,
                                topLeft = Offset(left, size.height - barHeight),
                                size = Size(barWidth, barHeight),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                            )
                        }
                    }
                }
            } else {
                val horizontalGap = if (segments.size > 7) 4.dp else 6.dp
                val hasSelection = selectedIndex != null

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(horizontalGap),
                    verticalAlignment = Alignment.Bottom
                ) {
                    segments.forEachIndexed { index, seg ->
                        val isSelected = selectedIndex == index
                        val targetFraction = (seg.durationMinutes.toFloat() / safeMax).coerceIn(0.10f, 1f)
                        val animatedFraction by animateFloatAsState(
                            targetValue = targetFraction,
                            animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
                            label = "daySegH_${seg.id}"
                        )

                        val baseColor = if (seg.isPowerOn) CheckGreen else OutageCoral
                        val targetAlpha = when {
                            isSelected -> 1f
                            hasSelection -> 0.50f
                            else -> 0.92f
                        }
                        val animatedColor by animateColorAsState(
                            targetValue = baseColor.copy(alpha = targetAlpha),
                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                            label = "daySegC_${seg.id}"
                        )
                        val interaction = remember(seg.id) { MutableInteractionSource() }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .onGloballyPositioned { coords ->
                                    val center = coords.positionInParent().x + coords.size.width / 2f
                                    if (barCentersPx[index] != center) {
                                        barCentersPx[index] = center
                                    }
                                }
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null,
                                    onClick = { onSelectSegment(index) }
                                ),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = 10.dp, bottom = 4.dp)
                            ) {
                                val widthFactor = if (segments.size == 1) 0.42f else 0.68f
                                val barWidth = (size.width * widthFactor).coerceIn(10.dp.toPx(), 42.dp.toPx())
                                val left = (size.width - barWidth) / 2f
                                val barHeight = (size.height * animatedFraction).coerceAtLeast(10.dp.toPx())
                                val top = (size.height - barHeight).coerceAtLeast(0f)
                                val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())

                                drawRoundRect(
                                    color = animatedColor,
                                    topLeft = Offset(left, top),
                                    size = Size(barWidth, barHeight),
                                    cornerRadius = radius
                                )
                            }
                        }
                    }
                }

                // Sync popover enter/exit transitions smoothly with segment selection
                val selectedSegment = selectedIndex?.let { segments.getOrNull(it) }
                LaunchedEffect(selectedIndex, selectedSegment, totalWidthPx) {
                    if (selectedIndex != null && selectedSegment != null) {
                        val fallbackCenter = totalWidthPx * ((selectedIndex + 0.5f) / segments.size.coerceAtLeast(1))
                        displayedSegment = selectedSegment
                        displayedAnchorCenterPx = barCentersPx[selectedIndex] ?: fallbackCenter
                        popoverVisibleState.targetState = true
                    } else {
                        popoverVisibleState.targetState = false
                    }
                }

                val segForPopover = displayedSegment
                if (segForPopover != null && (popoverVisibleState.currentState || popoverVisibleState.targetState)) {
                    DaySegmentPopover(
                        segment = segForPopover,
                        anchorCenterXPx = displayedAnchorCenterPx,
                        visibleState = popoverVisibleState,
                        isEnglish = isEnglish,
                        onDismiss = onDismissPopover
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (segments.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("00–04", "04–08", "08–12", "12–16", "16–20", "20–24").forEach { lbl ->
                    Text(
                        text = lbl,
                        fontSize = 10.sp,
                        color = TextMuted,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            val useStartOnly = segments.size > 6
            val horizontalGap = if (segments.size > 7) 4.dp else 6.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(horizontalGap)
            ) {
                segments.forEachIndexed { index, seg ->
                    val isSelected = selectedIndex == index
                    val labelColor by animateColorAsState(
                        targetValue = if (isSelected) TextDark else TextMuted,
                        animationSpec = tween(durationMillis = 180),
                        label = "daySegLbl_${seg.id}"
                    )
                    val interaction = remember(seg.id, "lbl") { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelectSegment(index) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (useStartOnly) seg.formatStartHourLabel() else seg.formatCompactLabel(),
                            fontSize = if (useStartOnly) 9.5.sp else 10.sp,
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
}

/**
 * Floating callout popover matching the main widget's `TimelineStrip` tooltip aesthetic:
 * - Warm off-white rounded surface (`#FFFDF7`), subtle border (`#E5DEC9`), soft shadow, and triangle tail
 * - Row 1: status color dot + `Зі світлом` / `Без світла` (or EN `Power on` / `Power off`)
 * - Row 2: bold time range (`HH:mm–HH:mm`)
 * - Row 3: exact formatted duration (`6 год`, `2 год 30 хв`, etc.)
 */
@Composable
private fun DaySegmentPopover(
    segment: DaySegmentItem,
    anchorCenterXPx: Float,
    visibleState: MutableTransitionState<Boolean>,
    isEnglish: Boolean,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val tailWidthDp = 12.dp
    val tailHeightDp = 7.dp
    val cornerRadiusDp = 16.dp
    val shadowPadDp = 6.dp
    val shadowPadPx = with(density) { shadowPadDp.toPx() }
    val tailGapPx = with(density) { 2.dp.roundToPx() }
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

    val dotColor = if (segment.isPowerOn) CheckGreen else OutageCoral
    val stateLabel = if (segment.isPowerOn) {
        locString(R.string.strip_state_on)
    } else {
        locString(R.string.strip_state_off)
    }
    val rangeText = segment.formatRange()
    val durationText = ScheduleStatisticsCalculator.formatDuration(segment.durationMinutes, isEnglish)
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
                Column(
                    modifier = Modifier
                        .onGloballyPositioned { cardWidthPx = it.size.width }
                        .shadow(elevation = 8.dp, shape = cardShape, clip = false)
                        .background(StatsPopoverBg, cardShape)
                        .border(1.dp, StatsPopoverBorder, cardShape)
                        .padding(horizontal = 15.dp, vertical = 11.dp)
                ) {
                    // Row 1: Dot + status label ("Зі світлом" / "Без світла")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .background(dotColor, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = stateLabel,
                            color = StatsPopoverStateText,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = Modifier.height(3.dp))

                    // Row 2: Bold time span
                    Text(
                        text = rangeText,
                        color = StatsPopoverRangeText,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    // Row 3: Exact formatted duration
                    Text(
                        text = durationText,
                        color = StatsPopoverDurationText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1
                    )
                }

                // Downward-pointing triangle tail seamlessly joining card bottom border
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
                        drawPath(path = fillPath, color = StatsPopoverBg)

                        val strokePath = Path().apply {
                            moveTo(0f, 0f)
                            lineTo(w / 2f, h)
                            lineTo(w, 0f)
                        }
                        drawPath(
                            path = strokePath,
                            color = StatsPopoverBorder,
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

/**
 * Static Day overview card:
 * Displays overall day metrics (outages count, total time without/with power, min/avg/max outage
 * duration, and logged schedule-change indicator) and never changes when tapping chart segments.
 */
@Composable
private fun StaticDaySummaryBottomCard(
    report: ScheduleStatisticsReport,
    isEnglish: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(ScreenBg.copy(alpha = 0.65f), TileShape)
            .border(1.dp, CardBorder, TileShape)
            .padding(12.dp)
    ) {
        // Header row: Date + Today/Yesterday tag + total outages count
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = report.periodLabel,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextDark
                )
                val badgeText = when (report.relativeDayTag) {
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

            if (report.hasData) {
                val count = report.windowStats.outageCount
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
            // Total time without power & total time with power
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

            Spacer(modifier = Modifier.height(8.dp))

            // Shortest (Min) / Average (Avg) / Longest (Max) outage duration
            val minStr = report.windowStats.minMinutes?.let { ScheduleStatisticsCalculator.formatDuration(it, isEnglish) } ?: "—"
            val avgStr = report.windowStats.avgMinutes?.let { ScheduleStatisticsCalculator.formatDuration(it, isEnglish) } ?: "—"
            val maxStr = report.windowStats.maxMinutes?.let { ScheduleStatisticsCalculator.formatDuration(it, isEnglish) } ?: "—"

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

            Spacer(modifier = Modifier.height(8.dp))

            // Schedule change indicator for this day
            val hasChanges = report.hasScheduleChanges
            val delta = report.powerOnDeltaMinutes
            val showDelta = hasChanges && delta != 0

            val changesDotColor = when {
                showDelta && delta > 0 -> CheckGreen
                showDelta && delta < 0 -> OutageCoral
                hasChanges -> AccentAmber
                else -> CheckGreen
            }
            val changesBgColor = when {
                showDelta && delta > 0 -> CheckGreen.copy(alpha = 0.14f)
                showDelta && delta < 0 -> OutageCoral.copy(alpha = 0.14f)
                hasChanges -> AccentAmber.copy(alpha = 0.14f)
                else -> CardBg
            }
            val changesBorderColor = when {
                showDelta && delta > 0 -> CheckGreen.copy(alpha = 0.35f)
                showDelta && delta < 0 -> OutageCoral.copy(alpha = 0.35f)
                hasChanges -> AccentAmber.copy(alpha = 0.35f)
                else -> InputBorder
            }
            val changesLabel = when {
                showDelta && delta > 0 -> {
                    val durStr = ScheduleStatisticsCalculator.formatDuration(delta, isEnglish)
                    "↑ +$durStr ${if (isEnglish) "power" else "світла"}"
                }
                showDelta && delta < 0 -> {
                    val durStr = ScheduleStatisticsCalculator.formatDuration(-delta, isEnglish)
                    "↓ -$durStr ${if (isEnglish) "power" else "світла"}"
                }
                hasChanges -> locString(R.string.stats_schedule_changes_logged, report.scheduleChangesCount)
                else -> locString(R.string.stats_schedule_changes_none)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ChipShape)
                    .background(changesBgColor, ChipShape)
                    .border(1.dp, changesBorderColor, ChipShape)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(changesDotColor, CircleShape)
                )
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = changesLabel,
                    fontSize = 11.5.sp,
                    fontWeight = if (report.hasScheduleChanges) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (report.hasScheduleChanges) TextDark else TextMuted,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Paired side-by-side Green (power on) & Red (power off) bar chart for Week and Month modes:
 * - Week mode (7 days): generous spacing and crisp wider paired bars with weekday labels.
 * - Month mode (28–31 days): automatically switches to slim paired bars with tight spacing and
 *   non-overlapping milestone day labels (`1`, `5`, `10`, `15`, `20`, `25`, `end`).
 */
@Composable
private fun PairedPowerBarChart(
    bars: List<StatsBarItem>,
    maxScaleMinutes: Int,
    avgOutageMinutes: Float,
    isMonthMode: Boolean,
    selectedIndex: Int?,
    onSelectBar: (Int) -> Unit,
    isEnglish: Boolean
) {
    val safeMax = maxScaleMinutes.coerceAtLeast(1440).toFloat()
    val avgFractionTarget = (avgOutageMinutes / safeMax).coerceIn(0f, 1f)
    val animatedAvgFraction by animateFloatAsState(
        targetValue = avgFractionTarget,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "pairedAvgLine"
    )

    val chartAreaHeight = 122.dp
    val density = LocalDensity.current
    val interSlotSpacing = if (isMonthMode) 1.5.dp else 6.dp
    val hasSelection = selectedIndex != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(InputBg, TileShape)
            .border(1.dp, InputBorder, TileShape)
            .padding(start = 10.dp, end = 10.dp, top = 11.dp, bottom = 9.dp)
    ) {
        // Header row: paired bar legend + dashed average badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactLegendDot(CheckGreen, locString(R.string.stats_with_power))
                CompactLegendDot(OutageCoral, locString(R.string.stats_without_power))
            }
            if (avgOutageMinutes > 0f) {
                Text(
                    text = locString(
                        R.string.stats_chart_avg_badge,
                        ScheduleStatisticsCalculator.formatCompactHours(avgOutageMinutes.roundToInt(), isEnglish)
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

            // Paired Green (power ON) + Red (power OFF) bars side-by-side (zero outer halo)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (isMonthMode) 0.dp else 2.dp),
                horizontalArrangement = Arrangement.spacedBy(interSlotSpacing),
                verticalAlignment = Alignment.Bottom
            ) {
                bars.forEachIndexed { index, bar ->
                    val isSelected = selectedIndex == index

                    val targetOnFrac = if (bar.hasData && bar.powerOnMinutes > 0) {
                        (bar.powerOnMinutes.toFloat() / safeMax).coerceIn(0.05f, 1f)
                    } else {
                        0f
                    }
                    val targetOffFrac = if (bar.hasData && bar.outageMinutes > 0) {
                        (bar.outageMinutes.toFloat() / safeMax).coerceIn(0.05f, 1f)
                    } else {
                        0f
                    }

                    val animOnFrac by animateFloatAsState(
                        targetValue = targetOnFrac,
                        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                        label = "pairOn_${bar.id}"
                    )
                    val animOffFrac by animateFloatAsState(
                        targetValue = targetOffFrac,
                        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                        label = "pairOff_${bar.id}"
                    )

                    val pairAlpha = when {
                        isSelected -> 1f
                        hasSelection -> 0.48f
                        else -> 0.92f
                    }
                    val greenColor by animateColorAsState(
                        targetValue = if (bar.hasData) CheckGreen.copy(alpha = pairAlpha) else EmptyBarTrack,
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                        label = "pairGreenC_${bar.id}"
                    )
                    val redColor by animateColorAsState(
                        targetValue = if (bar.hasData && bar.outageMinutes > 0) {
                            OutageCoral.copy(alpha = pairAlpha)
                        } else {
                            EmptyBarTrack.copy(alpha = if (hasSelection && !isSelected) 0.5f else 1f)
                        },
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                        label = "pairRedC_${bar.id}"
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
                            val innerGapPx = if (isMonthMode) 0.8.dp.toPx() else 3.dp.toPx()
                            val cornerPx = if (isMonthMode) 1.6.dp.toPx() else 4.dp.toPx()
                            val radius = CornerRadius(cornerPx, cornerPx)

                            val barWidth = if (isMonthMode) {
                                ((size.width - innerGapPx) / 2f).coerceIn(1.5.dp.toPx(), 4.5.dp.toPx())
                            } else {
                                ((size.width * 0.80f - innerGapPx) / 2f).coerceIn(6.dp.toPx(), 13.dp.toPx())
                            }
                            val pairWidth = barWidth * 2f + innerGapPx
                            val startX = ((size.width - pairWidth) / 2f).coerceAtLeast(0f)
                            val rightX = startX + barWidth + innerGapPx

                            if (!bar.hasData) {
                                val emptyH = 3.5.dp.toPx()
                                drawRoundRect(
                                    color = EmptyBarTrack,
                                    topLeft = Offset(startX, size.height - emptyH),
                                    size = Size(barWidth, emptyH),
                                    cornerRadius = radius
                                )
                                drawRoundRect(
                                    color = EmptyBarTrack,
                                    topLeft = Offset(rightX, size.height - emptyH),
                                    size = Size(barWidth, emptyH),
                                    cornerRadius = radius
                                )
                            } else {
                                // Left bar: Power ON (Green)
                                val onH = if (animOnFrac > 0.005f) {
                                    (size.height * animOnFrac).coerceAtLeast(4.dp.toPx())
                                } else {
                                    2.dp.toPx()
                                }
                                drawRoundRect(
                                    color = if (bar.powerOnMinutes > 0) greenColor else EmptyBarTrack,
                                    topLeft = Offset(startX, (size.height - onH).coerceAtLeast(0f)),
                                    size = Size(barWidth, onH),
                                    cornerRadius = radius
                                )

                                // Right bar: Power OFF (Red)
                                val offH = if (animOffFrac > 0.005f) {
                                    (size.height * animOffFrac).coerceAtLeast(4.dp.toPx())
                                } else {
                                    2.dp.toPx()
                                }
                                drawRoundRect(
                                    color = redColor,
                                    topLeft = Offset(rightX, (size.height - offH).coerceAtLeast(0f)),
                                    size = Size(barWidth, offH),
                                    cornerRadius = radius
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (!isMonthMode) {
            // Week mode: all 7 weekday labels underneath their paired columns
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(interSlotSpacing)
            ) {
                bars.forEachIndexed { index, bar ->
                    val isSelected = selectedIndex == index
                    val labelColor by animateColorAsState(
                        targetValue = if (isSelected) TextDark else TextMuted,
                        animationSpec = tween(durationMillis = 180),
                        label = "weekLbl_${bar.id}"
                    )
                    val interaction = remember(bar.id, "wlbl") { MutableInteractionSource() }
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
        } else {
            // Month mode: clean non-overlapping milestone day ticks (1, 5, 10, 15, 20, 25, end)
            val totalDays = bars.size.coerceAtLeast(1)
            val milestones = remember(totalDays) {
                listOf(1, 5, 10, 15, 20, 25, totalDays).distinct().filter { it <= totalDays }
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val widthPx = with(density) { maxWidth.toPx() }
                val labelSlotW = 20.dp
                val labelHalfPx = with(density) { (labelSlotW / 2).toPx() }
                milestones.forEach { dayNum ->
                    val idx = (dayNum - 1).coerceIn(0, totalDays - 1)
                    val isSelected = selectedIndex == idx
                    val centerFraction = (idx + 0.5f) / totalDays.toFloat()
                    val xPx = (widthPx * centerFraction - labelHalfPx)
                        .coerceIn(0f, (widthPx - labelHalfPx * 2f).coerceAtLeast(0f))
                    Text(
                        text = dayNum.toString(),
                        fontSize = 9.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) TextDark else TextMuted,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier
                            .width(labelSlotW)
                            .offset { IntOffset(xPx.roundToInt(), 0) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactLegendDot(
    color: Color,
    label: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color, CircleShape)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = TextMuted,
            maxLines = 1
        )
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
                    val dateStr = ScheduleStatisticsCalculator.formatMonthDayDate(report.scopeStart, least.key)
                    "$dateStr · ${ScheduleStatisticsCalculator.formatCompactHours(least.avgOutageMinutes, isEnglish)}"
                }
                val mostText = if (report.period == StatsPeriod.WEEK) {
                    "${ScheduleStatisticsCalculator.shortWeekdayLabel(most.key, isEnglish)} · ${ScheduleStatisticsCalculator.formatCompactHours(most.avgOutageMinutes, isEnglish)}"
                } else {
                    val dateStr = ScheduleStatisticsCalculator.formatMonthDayDate(report.scopeStart, most.key)
                    "$dateStr · ${ScheduleStatisticsCalculator.formatCompactHours(most.avgOutageMinutes, isEnglish)}"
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

            // Tapped-day drill-down preview inside Week / Month summary card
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
                            if (tappedBar.hasData) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = onClearTappedBar)
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = ScheduleStatisticsCalculator.formatDuration(tappedBar.powerOnMinutes, isEnglish),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = CheckGreen
                                    )
                                    Text(
                                        text = ScheduleStatisticsCalculator.formatDuration(tappedBar.outageMinutes, isEnglish),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (tappedBar.outageMinutes > 0) OutageCoral else TextMuted
                                    )
                                }
                            } else {
                                Text(
                                    text = "—",
                                    fontSize = 11.5.sp,
                                    color = TextMuted
                                )
                            }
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
