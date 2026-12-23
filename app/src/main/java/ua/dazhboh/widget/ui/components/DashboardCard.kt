package ua.dazhboh.widget.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.model.Countdown
import ua.dazhboh.widget.data.model.NextInfo
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.State
import ua.dazhboh.widget.data.model.WidgetThemeShell
import ua.dazhboh.widget.data.model.WidgetUiState
import ua.dazhboh.widget.ui.locString

@Composable
fun DashboardCard(
    uiState: WidgetUiState,
    addressName: String = "",
    queueName: String = "",
    isPreviewMode: Boolean = false,
    isPreviewLoading: Boolean = false,
    onResetPreview: (() -> Unit)? = null,
    onCardClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = uiState.palette
    val colorSpec = tween<Color>(durationMillis = 300)

    val cardBg by animateColorAsState(Color(palette.cardBg), colorSpec, label = "cardBg")
    val cardBorder by animateColorAsState(Color(palette.cardBorder), colorSpec, label = "cardBorder")
    val textColor by animateColorAsState(Color(palette.text), colorSpec, label = "textColor")
    val mutedColor by animateColorAsState(Color(palette.muted), colorSpec, label = "mutedColor")
    val barFillColor by animateColorAsState(Color(palette.barFill), colorSpec, label = "barFill")
    val barTrackColor by animateColorAsState(Color(palette.barTrack), colorSpec, label = "barTrack")
    val thumbBorderColor by animateColorAsState(Color(palette.thumbBorder), colorSpec, label = "thumbBorder")
    val countdownColor by animateColorAsState(Color(palette.countdownColor), colorSpec, label = "countdownColor")

    val cardShape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(cardBg, cardShape)
            .border(1.5.dp, cardBorder, cardShape)
            .clickable(enabled = onCardClick != null) { onCardClick?.invoke() }
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            .padding(18.dp)
    ) {
        AnimatedContent(
            targetState = uiState.kind == State.NOT_CONFIGURED,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
            label = "dashboardCardMode"
        ) { isNotConfigured ->
            if (isNotConfigured) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    BulbIcon(
                        state = State.NOT_CONFIGURED,
                        size = 48.dp,
                        isDarkShell = uiState.themeShell == WidgetThemeShell.BLUE
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = locString(R.string.not_configured_title),
                        color = textColor,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = locString(R.string.not_configured_hint),
                        color = mutedColor,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val appName = locString(R.string.app_name)
                val queueWord = locString(R.string.queue_word)
                var activeTodaySegmentIndex by remember(uiState.dayStrip) { mutableStateOf<Int?>(null) }
                var activeTomorrowSegmentIndex by remember(uiState.tomorrowTimelineSegments) { mutableStateOf<Int?>(null) }

                Column(modifier = Modifier.fillMaxWidth()) {
                    // Subtle unsaved preview banner with Reset button
                    AnimatedVisibility(
                        visible = isPreviewMode,
                        enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                        exit = shrinkVertically(tween(160)) + fadeOut(tween(140))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(textColor.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                                    .border(1.dp, textColor.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (isPreviewLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            strokeWidth = 1.6.dp,
                                            color = textColor
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = locString(R.string.preview_unsaved_badge),
                                        color = textColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                                if (onResetPreview != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(textColor.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                                            .clickable(onClick = onResetPreview)
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = locString(R.string.btn_reset_preview),
                                            color = textColor,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }

                    // Top row: Capsule on left, Queue/Address + state bulb icon on right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusCapsule(
                            uiState = uiState,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.End) {
                                val queueText = if (queueName.isNotBlank()) "$appName · $queueWord $queueName" else appName
                                Text(
                                    text = queueText,
                                    color = mutedColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1
                                )
                                if (addressName.isNotBlank()) {
                                    Text(
                                        text = addressName,
                                        color = mutedColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            BulbIcon(
                                state = uiState.kind,
                                size = 36.dp,
                                isDarkShell = uiState.themeShell == WidgetThemeShell.BLUE
                            )
                        }
                    }

                    AnimatedContent(
                        targetState = uiState.current != null,
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                        label = "dashboardScheduleBody"
                    ) { hasCurrent ->
                        if (hasCurrent && uiState.current != null) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Spacer(modifier = Modifier.height(12.dp))

                                val isDarkShell = uiState.themeShell == WidgetThemeShell.BLUE
                                val currentDotTarget = when (uiState.current.state) {
                                    PowerState.ON -> Color(0xFF2FB36B)
                                    PowerState.OFF -> if (isDarkShell) Color(0xFFFF5A5F) else Color(0xFFE5484D)
                                    PowerState.UNKNOWN -> Color(0xFF9CA3AF)
                                }
                                val currentDotColor by animateColorAsState(currentDotTarget, colorSpec, label = "curDot")
                                val nowLabel = if (uiState.kind == State.EMERGENCY) {
                                    locString(R.string.by_schedule_label)
                                } else {
                                    locString(R.string.now_label)
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .background(currentDotColor, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = nowLabel,
                                        color = mutedColor,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }

                                Spacer(modifier = Modifier.height(2.dp))

                                val intervalTargetColor = if (uiState.kind == State.EMERGENCY && uiState.themeShell == WidgetThemeShell.GRAY) {
                                    Color(0xFF374151)
                                } else {
                                    textColor
                                }
                                val intervalColor by animateColorAsState(intervalTargetColor, colorSpec, label = "intervalColor")
                                Text(
                                    text = uiState.current.formatRange(),
                                    color = intervalColor,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                // "Далі" row
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val nextDotTarget = when (val n = uiState.next) {
                                        is NextInfo.Interval -> when (n.state) {
                                            PowerState.ON -> Color(0xFF2FB36B)
                                            PowerState.OFF -> if (isDarkShell) Color(0xFFFF5A5F) else Color(0xFFE5484D)
                                            PowerState.UNKNOWN -> Color(0xFF9CA3AF)
                                        }
                                        NextInfo.NotPublished -> Color(0xFF9CA3AF)
                                    }
                                    val nextDotColor by animateColorAsState(nextDotTarget, colorSpec, label = "nextDot")

                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .background(nextDotColor, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))

                                    val nextPrefix = locString(R.string.next_label)
                                    val withPower = locString(R.string.next_with_power)
                                    val withoutPower = locString(R.string.next_without_power)
                                    val notPublished = locString(R.string.not_published)

                                    val nextText = when (val n = uiState.next) {
                                        is NextInfo.Interval -> {
                                            val stateDesc = if (n.state == PowerState.ON) withPower else withoutPower
                                            "$nextPrefix · $stateDesc ${n.formatRange()}"
                                        }
                                        NextInfo.NotPublished -> "$nextPrefix $notPublished"
                                    }
                                    Text(
                                        text = nextText,
                                        color = mutedColor,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                AnimatedContent(
                                    targetState = uiState.kind == State.EMERGENCY,
                                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                                    label = "countdownOrEmergency"
                                ) { isEmerg ->
                                    if (isEmerg) {
                                        Text(
                                            text = locString(R.string.state_emergency_warning),
                                            color = textColor,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    } else if (uiState.countdown != null) {
                                        val c = uiState.countdown
                                        Column {
                                            Text(
                                                text = c.label,
                                                color = mutedColor,
                                                fontSize = 11.sp,
                                                maxLines = 1
                                            )
                                            Spacer(modifier = Modifier.height(1.dp))
                                            FormattedCountdownText(
                                                countdown = c,
                                                color = countdownColor
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                ProgressBarWithThumb(
                                    progress = uiState.progress,
                                    fillColor = barFillColor,
                                    trackColor = barTrackColor,
                                    thumbBorderColor = thumbBorderColor
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                if (uiState.dayStrip.isNotEmpty()) {
                                    TimelineStrip(
                                        stripSegments = uiState.dayStrip,
                                        markerFraction = uiState.markerFraction,
                                        markerTimeLabel = uiState.markerTimeLabel,
                                        mutedColor = mutedColor,
                                        isEmergency = uiState.kind == State.EMERGENCY,
                                        themeShell = uiState.themeShell,
                                        textColor = textColor,
                                        selectedSegmentIndex = activeTodaySegmentIndex,
                                        onSelectedSegmentChange = { newIdx ->
                                            activeTodaySegmentIndex = newIdx
                                            if (newIdx != null) activeTomorrowSegmentIndex = null
                                        }
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }

                    // Today text line right below today's timeline, with Today's outage total aligned on the right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = uiState.todayLine,
                            color = textColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 2,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (uiState.todayOutageLabel.isNotBlank()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = uiState.todayOutageLabel,
                                color = mutedColor,
                                fontSize = 10.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Conditional interactive Tomorrow 24h timeline bar
                    AnimatedVisibility(
                        visible = uiState.tomorrowTimelineSegments.isNotEmpty(),
                        enter = expandVertically(tween(220)) + fadeIn(tween(200)),
                        exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            TomorrowTimelineStrip(
                                stripSegments = uiState.tomorrowTimelineSegments,
                                selectedSegmentIndex = activeTomorrowSegmentIndex,
                                onSelectedSegmentChange = { newIdx ->
                                    activeTomorrowSegmentIndex = newIdx
                                    if (newIdx != null) activeTodaySegmentIndex = null
                                }
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }

                    // Tomorrow text line right below tomorrow's timeline, with Tomorrow's outage total aligned on the right
                    AnimatedVisibility(
                        visible = uiState.tomorrowLine.isNotBlank(),
                        enter = expandVertically(tween(200)) + fadeIn(tween(200)),
                        exit = shrinkVertically(tween(150)) + fadeOut(tween(150))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (uiState.tomorrowTimelineSegments.isEmpty()) {
                                Spacer(modifier = Modifier.height(2.dp))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = uiState.tomorrowLine,
                                    color = textColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 2,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (uiState.tomorrowOutageLabel.isNotBlank()) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = uiState.tomorrowOutageLabel,
                                        color = mutedColor,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    val updatedPrefix = locString(R.string.updated_at_prefix)
                    val staleStr = locString(R.string.stale_warning)
                    val sourceSuffix = if (uiState.sourceName.isNotBlank()) " • ${uiState.sourceName}" else ""
                    val updatedText = "$updatedPrefix ${uiState.updatedAt}$sourceSuffix" +
                            if (uiState.stale) " · $staleStr" else ""
                    Text(
                        text = updatedText,
                        color = mutedColor,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun FormattedCountdownText(
    countdown: Countdown,
    color: Color,
    numberSizeSp: Float = 24f,
    unitSizeSp: Float = 13f
) {
    val hourUnit = locString(R.string.unit_hour)
    val minUnit = locString(R.string.unit_min)
    val annotated = buildAnnotatedString {
        if (countdown.hours > 0) {
            withStyle(SpanStyle(fontSize = numberSizeSp.sp, fontWeight = FontWeight.Bold)) {
                append("${countdown.hours}")
            }
            withStyle(SpanStyle(fontSize = unitSizeSp.sp, fontWeight = FontWeight.SemiBold)) {
                append(" $hourUnit ")
            }
        }
        withStyle(SpanStyle(fontSize = numberSizeSp.sp, fontWeight = FontWeight.Bold)) {
            append("${countdown.minutes}")
        }
        withStyle(SpanStyle(fontSize = unitSizeSp.sp, fontWeight = FontWeight.SemiBold)) {
            append(" $minUnit")
        }
    }
    Text(text = annotated, color = color, maxLines = 1)
}

@Composable
fun StatusCapsule(
    uiState: WidgetUiState,
    modifier: Modifier = Modifier
) {
    val palette = uiState.palette
    val colorSpec = tween<Color>(durationMillis = 300)
    val bg by animateColorAsState(Color(palette.capsuleBg), colorSpec, label = "capsuleBg")
    val text by animateColorAsState(Color(palette.capsuleText), colorSpec, label = "capsuleText")
    val dot by animateColorAsState(Color(palette.capsuleDot), colorSpec, label = "capsuleDot")

    val label = when (uiState.kind) {
        State.ON -> locString(R.string.state_power_on)
        State.OFF -> locString(R.string.state_power_off)
        State.EMERGENCY -> locString(R.string.state_emergency)
        State.UNKNOWN -> uiState.todayLine.ifBlank { locString(R.string.format_changed) }
        State.NO_DATA -> locString(R.string.no_schedule)
        State.NOT_CONFIGURED -> locString(R.string.not_configured_title)
    }

    Box(
        modifier = modifier
            .background(bg, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(dot, CircleShape)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = text,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2
            )
        }
    }
}
