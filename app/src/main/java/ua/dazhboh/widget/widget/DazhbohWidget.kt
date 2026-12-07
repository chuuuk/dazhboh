package ua.dazhboh.widget.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentWidth
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.flow.first
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.logic.ScheduleCacheHelper
import ua.dazhboh.widget.data.logic.UiStrings
import ua.dazhboh.widget.data.model.Countdown
import ua.dazhboh.widget.data.model.NextInfo
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.State
import ua.dazhboh.widget.data.model.WidgetThemeShell
import ua.dazhboh.widget.data.model.WidgetUiState
import ua.dazhboh.widget.data.prefs.AppSettings
import ua.dazhboh.widget.data.prefs.UserPreferencesRepository
import ua.dazhboh.widget.ui.LocaleHelper
import ua.dazhboh.widget.ui.MainActivity
import java.time.Instant
import kotlin.math.roundToInt

enum class WidgetLayoutMode {
    COMPACT_2X2,
    WIDE_4X2,
    LARGE_4X3
}

private data class WidgetTextBundle(
    val appName: String,
    val queueWord: String,
    val refreshLabel: String,
    val notConfiguredTitle: String,
    val notConfiguredHint: String,
    val stateOn: String,
    val stateOff: String,
    val stateEmergency: String,
    val emergencyWarning: String,
    val noSchedule: String,
    val formatChanged: String,
    val nowLabel: String,
    val byScheduleLabel: String,
    val nextLabel: String,
    val notPublished: String,
    val nextWithPower: String,
    val nextWithoutPower: String,
    val updatedAtPrefix: String,
    val staleWarning: String,
    val unitHour: String,
    val unitMin: String
)

private data class WidgetColors(
    val text: Color,
    val muted: Color,
    val countdown: Color,
    val emergencyIntervalText: Color,
    val capsuleText: Color,
    val capsuleBgDrawableRes: Int,
    val capsuleDotDrawableRes: Int,
    val barFillArgb: Int,
    val barTrackArgb: Int,
    val thumbDrawableRes: Int,
    val timePillDrawableRes: Int,
    val refreshBgDrawableRes: Int,
    val refreshRippleDrawableRes: Int,
    val refreshIconDrawableRes: Int,
    val refreshTextColor: Color
)

private data class WidgetBitmaps(
    val progressTrack2Col: Bitmap?,
    val progressTrack4Col: Bitmap?,
    val progressStep: Int,
    val timelineBars: Bitmap?,
    val tomorrowTimelineBars: Bitmap? = null,
    val bulb2x2SizeDp: Float = 34f
)

private const val OVERLAY_STEPS = 8

class DazhbohWidget2x2 : DazhbohWidget(WidgetLayoutMode.COMPACT_2X2)
class DazhbohWidget4x2 : DazhbohWidget(WidgetLayoutMode.WIDE_4X2)
class DazhbohWidget4x3 : DazhbohWidget(WidgetLayoutMode.LARGE_4X3)

open class DazhbohWidget(
    private val defaultLayout: WidgetLayoutMode = WidgetLayoutMode.COMPACT_2X2
) : GlanceAppWidget() {

    companion object {
        private val SIZE_2X2 = DpSize(110.dp, 110.dp)
        private val SIZE_4X2 = DpSize(250.dp, 110.dp)
        private val SIZE_4X3 = DpSize(250.dp, 180.dp)
    }

    override val sizeMode = SizeMode.Responsive(
        setOf(SIZE_2X2, SIZE_4X2, SIZE_4X3)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefsRepo = UserPreferencesRepository(context)
        val settings = runCatching { prefsRepo.settingsFlow.first() }.getOrDefault(AppSettings())
        val isEn = LocaleHelper.isEnglish(context, settings.language)
        val localizedCtx = LocaleHelper.getLocalizedContext(context, settings.language)

        val now = Instant.now()
        val isSystemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val uiState = ScheduleCacheHelper.buildUiState(
            settings = settings,
            now = now,
            strings = if (isEn) UiStrings.EN else UiStrings.UK,
            themeMode = settings.resolvedWidgetThemeMode,
            isSystemDark = isSystemDark
        )
        val texts = loadTexts(localizedCtx)
        val colors = resolveWidgetColors(uiState.themeShell, uiState.kind)

        // Snap progress fill end to the exact center of the overlaid circular thumb step
        // so the fill and the 1:1 circular thumb stay seamlessly aligned at ANY widget width.
        val progressStep = (uiState.progress.coerceIn(0f, 1f) * OVERLAY_STEPS)
            .roundToInt()
            .coerceIn(0, OVERLAY_STEPS)
        val syncedFillFraction = when {
            uiState.progress <= 0.01f -> 0f
            uiState.progress >= 0.99f -> 1f
            progressStep == 0 -> 0.04f
            else -> progressStep.toFloat() / OVERLAY_STEPS.toFloat()
        }

        // Compute strict 1:1 pixel dimensions from the actual rendered widget width & screen density
        // so both the 7dp progress bar end caps and 14dp timeline pill caps are true semicircles.
        val density = context.resources.displayMetrics.density.coerceIn(2f, 4f)
        val renderedMinWidthDp = runCatching {
            val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
            val opts = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)
            opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        }.getOrDefault(0)

        val twoColWidthDp = if (renderedMinWidthDp in 100..220) renderedMinWidthDp.toFloat() else 156f
        val progress2ColWidthPx = ((twoColWidthDp - 20f).coerceIn(100f, 200f) * density).roundToInt()

        val fourColWidthDp = if (renderedMinWidthDp >= 260) renderedMinWidthDp.toFloat() else 328f
        val inner4ColWidthDp = (fourColWidthDp - 28f).coerceIn(250f, 380f)
        val progress4ColWidthPx = (inner4ColWidthDp * density).roundToInt()
        val progressHeightPx = (7f * density).roundToInt()

        val progressTrack2ColBitmap = if (uiState.current != null) {
            WidgetBarRenderer.renderProgressTrackOnly(
                fillFraction = syncedFillFraction,
                fillColor = colors.barFillArgb,
                trackColor = colors.barTrackArgb,
                widthPx = progress2ColWidthPx,
                heightPx = progressHeightPx
            )
        } else null

        val progressTrack4ColBitmap = if (uiState.current != null) {
            WidgetBarRenderer.renderProgressTrackOnly(
                fillFraction = syncedFillFraction,
                fillColor = colors.barFillArgb,
                trackColor = colors.barTrackArgb,
                widthPx = progress4ColWidthPx,
                heightPx = progressHeightPx
            )
        } else null

        val timelineWidthPx = progress4ColWidthPx
        val timelineHeightPx = (14f * density).roundToInt()
        val timelineGapPx = 3.5f * density

        val timelineBarsBitmap = if (uiState.dayStrip.isNotEmpty()) {
            WidgetBarRenderer.renderTimelineBarsOnly(
                segments = uiState.dayStrip,
                widthPx = timelineWidthPx,
                heightPx = timelineHeightPx,
                gapPx = timelineGapPx
            )
        } else null

        val tomorrowTimelineBarsBitmap = if (uiState.tomorrowTimelineSegments.isNotEmpty()) {
            WidgetBarRenderer.renderTimelineBarsOnly(
                segments = uiState.tomorrowTimelineSegments,
                widthPx = timelineWidthPx,
                heightPx = timelineHeightPx,
                gapPx = timelineGapPx
            )
        } else null

        val bulb2x2SizeDp = when {
            twoColWidthDp >= 165f -> 36f
            twoColWidthDp >= 145f -> 34f
            else -> 32f
        }

        val bitmaps = WidgetBitmaps(
            progressTrack2Col = progressTrack2ColBitmap,
            progressTrack4Col = progressTrack4ColBitmap,
            progressStep = progressStep,
            timelineBars = timelineBarsBitmap,
            tomorrowTimelineBars = tomorrowTimelineBarsBitmap,
            bulb2x2SizeDp = bulb2x2SizeDp
        )

        provideContent {
            WidgetRoot(
                uiState = uiState,
                settings = settings,
                texts = texts,
                colors = colors,
                bitmaps = bitmaps,
                defaultLayout = defaultLayout
            )
        }
    }

    private fun loadTexts(ctx: Context): WidgetTextBundle {
        return WidgetTextBundle(
            appName = ctx.getString(R.string.app_name),
            queueWord = ctx.getString(R.string.queue_word),
            refreshLabel = ctx.getString(R.string.btn_refresh),
            notConfiguredTitle = ctx.getString(R.string.not_configured_title),
            notConfiguredHint = ctx.getString(R.string.not_configured_hint),
            stateOn = ctx.getString(R.string.state_power_on),
            stateOff = ctx.getString(R.string.state_power_off),
            stateEmergency = ctx.getString(R.string.state_emergency),
            emergencyWarning = ctx.getString(R.string.state_emergency_warning),
            noSchedule = ctx.getString(R.string.no_schedule),
            formatChanged = ctx.getString(R.string.format_changed),
            nowLabel = ctx.getString(R.string.now_label),
            byScheduleLabel = ctx.getString(R.string.by_schedule_label),
            nextLabel = ctx.getString(R.string.next_label),
            notPublished = ctx.getString(R.string.not_published),
            nextWithPower = ctx.getString(R.string.next_with_power),
            nextWithoutPower = ctx.getString(R.string.next_without_power),
            updatedAtPrefix = ctx.getString(R.string.updated_at_prefix),
            staleWarning = ctx.getString(R.string.stale_warning),
            unitHour = ctx.getString(R.string.unit_hour),
            unitMin = ctx.getString(R.string.unit_min)
        )
    }
}

private fun resolveWidgetColors(shell: WidgetThemeShell, kind: State): WidgetColors {
    val isDarkShell = shell == WidgetThemeShell.BLUE

    val capsuleBgRes: Int
    val capsuleText: Color
    val capsuleDotRes: Int
    when (kind) {
        State.ON -> {
            capsuleDotRes = R.drawable.dot_green
            if (isDarkShell) {
                capsuleBgRes = R.drawable.bg_capsule_on_dark
                capsuleText = Color(0xFFBBF7D0)
            } else {
                capsuleBgRes = R.drawable.bg_capsule_on
                capsuleText = Color(0xFF14532D)
            }
        }
        State.OFF -> {
            if (isDarkShell) {
                capsuleBgRes = R.drawable.bg_capsule_off
                capsuleText = Color(0xFFFFC9CB)
                capsuleDotRes = R.drawable.dot_red_dark
            } else {
                capsuleBgRes = R.drawable.bg_capsule_emergency
                capsuleText = Color(0xFF7F1D1D)
                capsuleDotRes = R.drawable.dot_red_light
            }
        }
        State.EMERGENCY -> {
            if (isDarkShell) {
                capsuleBgRes = R.drawable.bg_capsule_off
                capsuleText = Color(0xFFFFC9CB)
                capsuleDotRes = R.drawable.dot_red_dark
            } else {
                capsuleBgRes = R.drawable.bg_capsule_emergency
                capsuleText = Color(0xFF7F1D1D)
                capsuleDotRes = if (shell == WidgetThemeShell.YELLOW) R.drawable.dot_red_light else R.drawable.dot_red_dark
            }
        }
        State.NOT_CONFIGURED, State.NO_DATA, State.UNKNOWN -> {
            capsuleDotRes = R.drawable.dot_gray
            if (isDarkShell) {
                capsuleBgRes = R.drawable.bg_capsule_neutral_dark
                capsuleText = Color(0xFFCBD5E1)
            } else {
                capsuleBgRes = R.drawable.bg_capsule_neutral
                capsuleText = Color(0xFF4B5563)
            }
        }
    }

    return when (shell) {
        WidgetThemeShell.YELLOW -> WidgetColors(
            text = Color(0xFF2B1E00),
            muted = Color(0xFF7A6020),
            countdown = Color(0xFF2B1E00),
            emergencyIntervalText = Color(0xFF2B1E00),
            capsuleText = capsuleText,
            capsuleBgDrawableRes = capsuleBgRes,
            capsuleDotDrawableRes = capsuleDotRes,
            barFillArgb = 0xFFF5A623.toInt(),
            barTrackArgb = 0xFFF3D98A.toInt(),
            thumbDrawableRes = R.drawable.ic_thumb_on,
            timePillDrawableRes = R.drawable.bg_time_pill_dark,
            refreshBgDrawableRes = R.drawable.bg_widget_refresh_btn,
            refreshRippleDrawableRes = R.drawable.bg_widget_refresh_ripple,
            refreshIconDrawableRes = R.drawable.ic_widget_refresh,
            refreshTextColor = Color(0xFF2B1E00)
        )
        WidgetThemeShell.BLUE -> WidgetColors(
            text = Color(0xFFF8FAFC),
            muted = Color(0xFFA5ADD8),
            countdown = Color(0xFFC4B5FD),
            emergencyIntervalText = Color(0xFFF8FAFC),
            capsuleText = capsuleText,
            capsuleBgDrawableRes = capsuleBgRes,
            capsuleDotDrawableRes = capsuleDotRes,
            barFillArgb = 0xFF9B8CFF.toInt(),
            barTrackArgb = 0xFF353162.toInt(),
            thumbDrawableRes = R.drawable.ic_thumb_off,
            timePillDrawableRes = R.drawable.bg_time_pill_off,
            refreshBgDrawableRes = R.drawable.bg_widget_refresh_btn_blue,
            refreshRippleDrawableRes = R.drawable.bg_widget_refresh_ripple_blue,
            refreshIconDrawableRes = R.drawable.ic_widget_refresh_blue,
            refreshTextColor = Color(0xFFF8FAFC)
        )
        WidgetThemeShell.GRAY -> {
            val useActiveGrayBar = kind == State.ON || kind == State.OFF
            WidgetColors(
                text = Color(0xFF1F2937),
                muted = Color(0xFF4B5563),
                countdown = Color(0xFF1F2937),
                emergencyIntervalText = Color(0xFF374151),
                capsuleText = capsuleText,
                capsuleBgDrawableRes = capsuleBgRes,
                capsuleDotDrawableRes = capsuleDotRes,
                barFillArgb = if (useActiveGrayBar) 0xFF6B7280.toInt() else 0xFF9CA3AF.toInt(),
                barTrackArgb = 0xFFCBD0D7.toInt(),
                thumbDrawableRes = if (useActiveGrayBar) R.drawable.ic_thumb_gray else R.drawable.ic_thumb_neutral,
                timePillDrawableRes = R.drawable.bg_time_pill_gray,
                refreshBgDrawableRes = R.drawable.bg_widget_refresh_btn,
                refreshRippleDrawableRes = R.drawable.bg_widget_refresh_ripple,
                refreshIconDrawableRes = R.drawable.ic_widget_refresh,
                refreshTextColor = Color(0xFF2B1E00)
            )
        }
    }
}

private fun formatCountdownLocalized(c: Countdown, texts: WidgetTextBundle): String {
    return if (c.hours > 0) {
        "${c.hours} ${texts.unitHour} ${c.minutes} ${texts.unitMin}"
    } else {
        "${c.minutes} ${texts.unitMin}"
    }
}

private fun cardBgDrawable(shell: WidgetThemeShell): Int = when (shell) {
    WidgetThemeShell.YELLOW -> R.drawable.bg_widget_on
    WidgetThemeShell.BLUE -> R.drawable.bg_widget_off
    WidgetThemeShell.GRAY -> R.drawable.bg_widget_neutral
}

private fun dotDrawableForPower(powerState: PowerState?, shell: WidgetThemeShell): Int = when (powerState) {
    PowerState.ON -> R.drawable.dot_green
    PowerState.OFF -> if (shell == WidgetThemeShell.BLUE) R.drawable.dot_red_dark else R.drawable.dot_red_light
    PowerState.UNKNOWN, null -> R.drawable.dot_gray
}

private fun stateIconDrawable(kind: State, shell: WidgetThemeShell): Int = when (kind) {
    State.ON -> R.drawable.ic_widget_bulb_on
    State.OFF -> R.drawable.ic_widget_bulb_off
    State.EMERGENCY -> if (shell == WidgetThemeShell.BLUE) R.drawable.ic_widget_warning_dark else R.drawable.ic_widget_warning
    State.NOT_CONFIGURED, State.NO_DATA, State.UNKNOWN -> if (shell == WidgetThemeShell.BLUE) {
        R.drawable.ic_widget_bulb_neutral_dark
    } else {
        R.drawable.ic_widget_bulb_neutral
    }
}

private fun capsuleLabel(uiState: WidgetUiState, texts: WidgetTextBundle): String = when (uiState.kind) {
    State.ON -> texts.stateOn
    State.OFF -> texts.stateOff
    State.EMERGENCY -> texts.stateEmergency
    State.UNKNOWN -> uiState.todayLine.ifBlank { texts.formatChanged }
    State.NO_DATA -> texts.noSchedule
    State.NOT_CONFIGURED -> texts.notConfiguredTitle
}

private fun GlanceModifier.widgetCardSurface(shell: WidgetThemeShell): GlanceModifier {
    val base = this
        .fillMaxSize()
        .background(ImageProvider(cardBgDrawable(shell)))
        .clickable(actionStartActivity<MainActivity>())
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        base.cornerRadius(22.dp)
    } else {
        base
    }
}

@Composable
private fun WidgetRoot(
    uiState: WidgetUiState,
    settings: AppSettings,
    texts: WidgetTextBundle,
    colors: WidgetColors,
    bitmaps: WidgetBitmaps,
    defaultLayout: WidgetLayoutMode
) {
    val size = LocalSize.current
    val desc = "${texts.appName}: ${capsuleLabel(uiState, texts)}"

    if (uiState.kind == State.NOT_CONFIGURED) {
        NotConfiguredWidget(shell = uiState.themeShell, colors = colors, texts = texts, desc = desc)
        return
    }

    // Identical responsive breakpoints across all 3 providers (110x110, 250x110, 250x180)
    val layoutMode = when {
        size.width >= 210.dp && size.height >= 165.dp -> WidgetLayoutMode.LARGE_4X3
        size.width >= 210.dp -> {
            if (defaultLayout == WidgetLayoutMode.LARGE_4X3 && size.height >= 145.dp) {
                WidgetLayoutMode.LARGE_4X3
            } else {
                WidgetLayoutMode.WIDE_4X2
            }
        }
        size.width < 100.dp -> defaultLayout
        else -> WidgetLayoutMode.COMPACT_2X2
    }

    val isNoSchedule = uiState.kind == State.NO_DATA ||
        (uiState.kind == State.UNKNOWN && uiState.current == null) ||
        (uiState.kind == State.EMERGENCY && uiState.current == null && uiState.dayStrip.isEmpty())

    if (isNoSchedule) {
        if (layoutMode == WidgetLayoutMode.COMPACT_2X2) {
            NoDataWidget2x2(uiState = uiState, settings = settings, colors = colors, texts = texts, desc = desc)
        } else {
            NoDataWidget(uiState = uiState, settings = settings, colors = colors, texts = texts, desc = desc)
        }
        return
    }

    when (layoutMode) {
        WidgetLayoutMode.LARGE_4X3 -> {
            Widget4x3(uiState = uiState, settings = settings, texts = texts, colors = colors, bitmaps = bitmaps, desc = desc)
        }
        WidgetLayoutMode.WIDE_4X2 -> {
            Widget4x2(uiState = uiState, settings = settings, texts = texts, colors = colors, bitmaps = bitmaps, desc = desc)
        }
        WidgetLayoutMode.COMPACT_2X2 -> {
            Widget2x2(uiState = uiState, texts = texts, colors = colors, bitmaps = bitmaps, desc = desc)
        }
    }
}

/**
 * Full-width interval progress bar with a strictly square (14dp × 14dp) non-weighted circular thumb
 * so resizing between 2x2, 4x2, and 4x3 NEVER stretches the circle into an oval.
 */
@Composable
private fun CrispProgressBar(
    trackBmp: Bitmap?,
    progressStep: Int,
    colors: WidgetColors,
    compact: Boolean = false
) {
    val bmp = trackBmp ?: return
    val leftSteps = progressStep.coerceIn(0, OVERLAY_STEPS)
    val rightSteps = OVERLAY_STEPS - leftSteps
    val boxHeight = if (compact) 11.dp else 15.dp
    val trackHeight = if (compact) 5.5.dp else 7.dp
    val thumbSize = if (compact) 11.dp else 14.dp

    Box(
        modifier = GlanceModifier.fillMaxWidth().height(boxHeight),
        contentAlignment = Alignment.CenterStart
    ) {
        Image(
            provider = ImageProvider(bmp),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier.fillMaxWidth().height(trackHeight)
        )
        // Non-weighted circular thumb positioned by equal weighted spacers (9 children <= 10)
        Row(
            modifier = GlanceModifier.fillMaxWidth().height(boxHeight),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(leftSteps) {
                Spacer(modifier = GlanceModifier.defaultWeight())
            }
            Box(
                modifier = GlanceModifier.size(thumbSize),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(colors.thumbDrawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = GlanceModifier.size(thumbSize)
                )
            }
            repeat(rightSteps) {
                Spacer(modifier = GlanceModifier.defaultWeight())
            }
        }
    }
}

/**
 * 24-hour timeline strip with:
 * - Compact non-stretching floating time pill (`wrapContentWidth()`, `padding(horizontal = 8.dp, vertical = 2.dp)`) ABOVE the strip
 * - Full-width proportional colored segment bar (`segmentDuration / dayDuration`)
 * - Strictly square (16dp × 16dp) non-weighted circular white marker overlaid at the matching horizontal step
 * - Evenly spaced 00, 06, 12, 18, 24 labels below
 */
@Composable
private fun CrispTimelineStrip(
    uiState: WidgetUiState,
    bitmaps: WidgetBitmaps,
    colors: WidgetColors,
    compact: Boolean = false
) {
    val barsBmp = bitmaps.timelineBars ?: return
    val mutedColor = ColorProvider(colors.muted)
    val markerStep = (uiState.markerFraction.coerceIn(0f, 1f) * OVERLAY_STEPS)
        .roundToInt()
        .coerceIn(0, OVERLAY_STEPS)
    val rightSteps = OVERLAY_STEPS - markerStep
    val barHeight = 14.dp
    val markerSize = 18.dp
    val stripBoxHeight = 18.dp

    Column(modifier = GlanceModifier.fillMaxWidth()) {
        // 1. Compact floating current-time pill ABOVE the 24h bar (wrapContentWidth — never stretches!)
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(markerStep) {
                Spacer(modifier = GlanceModifier.defaultWeight())
            }
            Box(
                modifier = GlanceModifier
                    .wrapContentWidth()
                    .background(ImageProvider(colors.timePillDrawableRes))
                    .padding(horizontal = 8.dp, vertical = if (compact) 1.dp else 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = uiState.markerTimeLabel,
                    style = TextStyle(
                        color = ColorProvider(Color.White),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    ),
                    maxLines = 1
                )
            }
            repeat(rightSteps) {
                Spacer(modifier = GlanceModifier.defaultWeight())
            }
        }

        Spacer(modifier = GlanceModifier.height(if (compact) 2.dp else 3.dp))

        // 2. Proportional 24h colored segment bar + strictly square circular white marker
        Box(
            modifier = GlanceModifier.fillMaxWidth().height(stripBoxHeight),
            contentAlignment = Alignment.CenterStart
        ) {
            Image(
                provider = ImageProvider(barsBmp),
                contentDescription = uiState.markerTimeLabel,
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier.fillMaxWidth().height(barHeight)
            )
            Row(
                modifier = GlanceModifier.fillMaxWidth().height(stripBoxHeight),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(markerStep) {
                    Spacer(modifier = GlanceModifier.defaultWeight())
                }
                Box(
                    modifier = GlanceModifier.size(markerSize),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_strip_marker),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = GlanceModifier.size(markerSize)
                    )
                }
                repeat(rightSteps) {
                    Spacer(modifier = GlanceModifier.defaultWeight())
                }
            }
        }

        Spacer(modifier = GlanceModifier.height(if (compact) 1.dp else 2.dp))

        // 3. Evenly spaced hour labels: 00, 06, 12, 18, 24
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Text("00", style = TextStyle(color = mutedColor, fontSize = 10.sp), maxLines = 1)
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text("06", style = TextStyle(color = mutedColor, fontSize = 10.sp), maxLines = 1)
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text("12", style = TextStyle(color = mutedColor, fontSize = 10.sp), maxLines = 1)
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text("18", style = TextStyle(color = mutedColor, fontSize = 10.sp), maxLines = 1)
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text("24", style = TextStyle(color = mutedColor, fontSize = 10.sp), maxLines = 1)
        }
    }
}

@Composable
private fun NotConfiguredWidget(
    shell: WidgetThemeShell,
    colors: WidgetColors,
    texts: WidgetTextBundle,
    desc: String
) {
    Column(
        modifier = GlanceModifier
            .widgetCardSurface(shell)
            .semantics { contentDescription = desc }
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(stateIconDrawable(State.NOT_CONFIGURED, shell)),
            contentDescription = texts.notConfiguredTitle,
            modifier = GlanceModifier.size(60.dp)
        )
        Spacer(modifier = GlanceModifier.height(8.dp))
        Text(
            text = texts.notConfiguredTitle,
            style = TextStyle(
                color = ColorProvider(colors.text),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            ),
            maxLines = 2
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = texts.notConfiguredHint,
            style = TextStyle(
                color = ColorProvider(colors.muted),
                fontSize = 10.sp,
                textAlign = TextAlign.Center
            ),
            maxLines = 2
        )
    }
}

@Composable
private fun NoDataWidget2x2(
    uiState: WidgetUiState,
    settings: AppSettings,
    colors: WidgetColors,
    texts: WidgetTextBundle,
    desc: String
) {
    val textColor = ColorProvider(colors.text)
    val mutedColor = ColorProvider(colors.muted)
    val isEmergency = uiState.kind == State.EMERGENCY
    val subtitleParts = buildList {
        if (settings.name.isNotBlank()) add(settings.name)
        if (settings.queue.isNotBlank()) add("${texts.queueWord} ${settings.queue}")
    }
    val subtitle = subtitleParts.joinToString(" · ")

    Column(
        modifier = GlanceModifier
            .widgetCardSurface(uiState.themeShell)
            .semantics { contentDescription = desc }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        // 1. Top row: full-width compact status capsule (never squeezed)
        Box(modifier = GlanceModifier.fillMaxWidth(), contentAlignment = Alignment.TopStart) {
            WidgetCapsule(
                uiState = uiState,
                colors = colors,
                texts = texts,
                compact = true,
                maxLines = 2,
                tightPadding = true
            )
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // 2. Clear status body + large state bulb filling open middle-right space
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                if (isEmergency) {
                    Text(
                        text = texts.emergencyWarning,
                        style = TextStyle(color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        maxLines = 2
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = uiState.todayLine.ifBlank { texts.noSchedule },
                        style = TextStyle(color = mutedColor, fontSize = 10.sp),
                        maxLines = 1
                    )
                } else if (uiState.todayLine.isNotBlank() && uiState.todayLine != capsuleLabel(uiState, texts)) {
                    Text(
                        text = uiState.todayLine,
                        style = TextStyle(color = textColor, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                        maxLines = 2
                    )
                }
                if (subtitle.isNotBlank()) {
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = TextStyle(color = mutedColor, fontSize = 10.sp),
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = GlanceModifier.width(6.dp))
            Image(
                provider = ImageProvider(stateIconDrawable(uiState.kind, uiState.themeShell)),
                contentDescription = capsuleLabel(uiState, texts),
                modifier = GlanceModifier.size(if (isEmergency) 26.dp else 36.dp)
            )
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // 3. Bottom row: unclipped update timestamp + compact icon-only refresh button
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = buildUpdatedString(uiState, texts),
                style = TextStyle(color = mutedColor, fontSize = 10.sp),
                modifier = GlanceModifier.defaultWeight(),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.width(4.dp))
            CompactRefreshIconButton(label = texts.refreshLabel, colors = colors)
        }
    }
}

@Composable
private fun NoDataWidget(
    uiState: WidgetUiState,
    settings: AppSettings,
    colors: WidgetColors,
    texts: WidgetTextBundle,
    desc: String
) {
    val textColor = ColorProvider(colors.text)
    val mutedColor = ColorProvider(colors.muted)
    val queueHeader = if (settings.queue.isNotBlank()) "${texts.appName} · ${texts.queueWord} ${settings.queue}" else texts.appName

    Column(
        modifier = GlanceModifier
            .widgetCardSurface(uiState.themeShell)
            .semantics { contentDescription = desc }
            .padding(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.CenterStart) {
                WidgetCapsule(uiState = uiState, colors = colors, texts = texts, compact = true)
            }
            Spacer(modifier = GlanceModifier.width(6.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = queueHeader,
                    style = TextStyle(color = mutedColor, fontSize = 10.sp),
                    maxLines = 1
                )
                if (settings.name.isNotBlank()) {
                    Text(
                        text = settings.name,
                        style = TextStyle(color = textColor, fontSize = 10.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = GlanceModifier.width(6.dp))
            Image(
                provider = ImageProvider(stateIconDrawable(uiState.kind, uiState.themeShell)),
                contentDescription = capsuleLabel(uiState, texts),
                modifier = GlanceModifier.size(if (uiState.kind == State.EMERGENCY) 26.dp else 36.dp)
            )
        }
        Spacer(modifier = GlanceModifier.defaultWeight())
        if (uiState.kind == State.EMERGENCY) {
            Column(modifier = GlanceModifier.fillMaxWidth()) {
                Text(
                    text = texts.emergencyWarning,
                    style = TextStyle(color = textColor, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Spacer(modifier = GlanceModifier.height(2.dp))
                Text(
                    text = uiState.todayLine.ifBlank { texts.noSchedule },
                    style = TextStyle(color = mutedColor, fontSize = 11.sp),
                    maxLines = 1
                )
            }
            Spacer(modifier = GlanceModifier.defaultWeight())
        }
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = buildUpdatedString(uiState, texts),
                style = TextStyle(color = mutedColor, fontSize = 10.sp),
                modifier = GlanceModifier.defaultWeight(),
                maxLines = 1
            )
            RefreshPillButton(label = texts.refreshLabel, colors = colors)
        }
    }
}

@Composable
private fun Widget2x2(
    uiState: WidgetUiState,
    texts: WidgetTextBundle,
    colors: WidgetColors,
    bitmaps: WidgetBitmaps,
    desc: String
) {
    val textColor = ColorProvider(colors.text)
    val mutedColor = ColorProvider(colors.muted)
    val countdownColor = ColorProvider(colors.countdown)
    val isEmergency = uiState.kind == State.EMERGENCY

    val bulbSize = bitmaps.bulb2x2SizeDp.dp

    Column(
        modifier = GlanceModifier
            .widgetCardSurface(uiState.themeShell)
            .semantics { contentDescription = desc }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        // Upper/middle content + balanced top-right icon with guaranteed horizontal clearance
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
        ) {
            Column(
                modifier = GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.Top
            ) {
                // 1. Top row: in EMERGENCY use a dedicated Row so the warning (!) icon never overlaps the 2-line badge;
                //    in normal states reserve explicit end padding so the status pill never touches the bulb.
                if (isEmergency) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = GlanceModifier.defaultWeight(),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            WidgetCapsule(
                                uiState = uiState,
                                colors = colors,
                                texts = texts,
                                compact = true,
                                maxLines = 2,
                                tightPadding = true
                            )
                        }
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Image(
                            provider = ImageProvider(stateIconDrawable(uiState.kind, uiState.themeShell)),
                            contentDescription = capsuleLabel(uiState, texts),
                            modifier = GlanceModifier.size(24.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .padding(end = bulbSize + 4.dp),
                        contentAlignment = Alignment.TopStart
                    ) {
                        WidgetCapsule(
                            uiState = uiState,
                            colors = colors,
                            texts = texts,
                            compact = true,
                            tightPadding = true
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.defaultWeight())

                // 2. "Зараз" + interval
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            provider = ImageProvider(dotDrawableForPower(uiState.current?.state, uiState.themeShell)),
                            contentDescription = null,
                            modifier = GlanceModifier.size(6.dp)
                        )
                        Spacer(modifier = GlanceModifier.width(4.dp))
                        Text(
                            text = texts.nowLabel,
                            style = TextStyle(color = mutedColor, fontSize = 9.5.sp, fontWeight = FontWeight.Medium),
                            maxLines = 1
                        )
                    }
                    Text(
                        text = uiState.current?.formatRange() ?: "",
                        style = TextStyle(
                            color = if (isEmergency) ColorProvider(colors.emergencyIntervalText) else textColor,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }

                Spacer(modifier = GlanceModifier.defaultWeight())

                // 3 & 4. "Далі <interval>" row + countdown / emergency warning
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    if (isEmergency) {
                        // In 2x2 EMERGENCY: bold 13sp "● Далі <interval>" and muted 10sp "Графіки не діють"
                        WidgetNextRow(uiState = uiState, colors = colors, texts = texts, verbose = false, prominentEmergency = true)
                        Spacer(modifier = GlanceModifier.height(1.dp))
                        Text(
                            text = texts.emergencyWarning,
                            style = TextStyle(
                                color = mutedColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                    } else {
                        WidgetNextRow(uiState = uiState, colors = colors, texts = texts, verbose = false)
                        Spacer(modifier = GlanceModifier.height(1.dp))
                        if (uiState.countdown != null) {
                            Text(
                                text = formatCountdownLocalized(uiState.countdown, texts),
                                style = TextStyle(color = countdownColor, fontSize = 15.5.sp, fontWeight = FontWeight.Bold),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Balanced state bulb (32–36 dp) anchored in top-right open pocket for non-emergency states
            if (!isEmergency) {
                Box(
                    modifier = GlanceModifier.fillMaxSize(),
                    contentAlignment = Alignment.TopEnd
                ) {
                    Image(
                        provider = ImageProvider(stateIconDrawable(uiState.kind, uiState.themeShell)),
                        contentDescription = capsuleLabel(uiState, texts),
                        modifier = GlanceModifier.size(bulbSize)
                    )
                }
            }
        }

        Spacer(modifier = GlanceModifier.height(4.dp))

        // 5 & 6. Full-width progress bar + unclipped Updated at
        Column(modifier = GlanceModifier.fillMaxWidth()) {
            CrispProgressBar(
                trackBmp = bitmaps.progressTrack2Col,
                progressStep = bitmaps.progressStep,
                colors = colors,
                compact = true
            )
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = buildUpdatedString(uiState, texts),
                style = TextStyle(color = mutedColor, fontSize = 9.5.sp),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun Widget4x2(
    uiState: WidgetUiState,
    settings: AppSettings,
    texts: WidgetTextBundle,
    colors: WidgetColors,
    bitmaps: WidgetBitmaps,
    desc: String
) {
    val textColor = ColorProvider(colors.text)
    val mutedColor = ColorProvider(colors.muted)
    val countdownColor = ColorProvider(colors.countdown)
    val isEmergency = uiState.kind == State.EMERGENCY
    val queueHeader = if (settings.queue.isNotBlank()) "${texts.appName} · ${texts.queueWord} ${settings.queue}" else texts.appName

    Column(
        modifier = GlanceModifier
            .widgetCardSurface(uiState.themeShell)
            .semantics { contentDescription = desc }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        // 1. Top Header Row: Status capsule left, queue header + state bulb right
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier.defaultWeight(),
                contentAlignment = Alignment.CenterStart
            ) {
                WidgetCapsule(
                    uiState = uiState,
                    colors = colors,
                    texts = texts,
                    compact = isEmergency,
                    maxLines = if (isEmergency) 2 else 1
                )
            }
            Spacer(modifier = GlanceModifier.width(6.dp))
            Text(
                text = queueHeader,
                style = TextStyle(color = mutedColor, fontSize = 10.sp, textAlign = TextAlign.End),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            Image(
                provider = ImageProvider(stateIconDrawable(uiState.kind, uiState.themeShell)),
                contentDescription = capsuleLabel(uiState, texts),
                modifier = GlanceModifier.size(if (isEmergency) 26.dp else 34.dp)
            )
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // 2. Aligned Two-Column Interval Row ("Зараз" and "Далі" on the exact same level & typography)
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        provider = ImageProvider(dotDrawableForPower(uiState.current?.state, uiState.themeShell)),
                        contentDescription = null,
                        modifier = GlanceModifier.size(7.dp)
                    )
                    Spacer(modifier = GlanceModifier.width(5.dp))
                    Text(
                        text = texts.nowLabel,
                        style = TextStyle(color = mutedColor, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1
                    )
                }
                Spacer(modifier = GlanceModifier.height(1.dp))
                Text(
                    text = uiState.current?.formatRange() ?: "",
                    style = TextStyle(
                        color = if (isEmergency) ColorProvider(colors.emergencyIntervalText) else textColor,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.width(8.dp))

            Column(modifier = GlanceModifier.defaultWeight()) {
                when (val n = uiState.next) {
                    is NextInfo.Interval -> {
                        val stateDesc = if (n.state == PowerState.ON) texts.nextWithPower else texts.nextWithoutPower
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                provider = ImageProvider(dotDrawableForPower(n.state, uiState.themeShell)),
                                contentDescription = null,
                                modifier = GlanceModifier.size(7.dp)
                            )
                            Spacer(modifier = GlanceModifier.width(5.dp))
                            Text(
                                text = "${texts.nextLabel} · $stateDesc",
                                style = TextStyle(color = mutedColor, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = GlanceModifier.height(1.dp))
                        Text(
                            text = n.formatRange(),
                            style = TextStyle(
                                color = if (isEmergency) ColorProvider(colors.emergencyIntervalText) else textColor,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                    NextInfo.NotPublished -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                provider = ImageProvider(R.drawable.dot_gray),
                                contentDescription = null,
                                modifier = GlanceModifier.size(7.dp)
                            )
                            Spacer(modifier = GlanceModifier.width(5.dp))
                            Text(
                                text = texts.nextLabel,
                                style = TextStyle(color = mutedColor, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = GlanceModifier.height(2.dp))
                        Text(
                            text = texts.notPublished,
                            style = TextStyle(color = mutedColor, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // 3. Emergency warning / countdown above progress bar + bottom-right update timestamp
        Column(modifier = GlanceModifier.fillMaxWidth()) {
            if (isEmergency) {
                Text(
                    text = texts.emergencyWarning,
                    style = TextStyle(
                        color = textColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Spacer(modifier = GlanceModifier.height(3.dp))
            } else if (uiState.countdown != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${uiState.countdown.label} ",
                        style = TextStyle(color = mutedColor, fontSize = 11.sp),
                        maxLines = 1
                    )
                    Text(
                        text = formatCountdownLocalized(uiState.countdown, texts),
                        style = TextStyle(color = countdownColor, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
                Spacer(modifier = GlanceModifier.height(3.dp))
            }
            CrispProgressBar(
                trackBmp = bitmaps.progressTrack4Col,
                progressStep = bitmaps.progressStep,
                colors = colors
            )
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = buildUpdatedString(uiState, texts),
                style = TextStyle(color = mutedColor, fontSize = 10.sp, textAlign = TextAlign.End),
                modifier = GlanceModifier.fillMaxWidth(),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun Widget4x3(
    uiState: WidgetUiState,
    settings: AppSettings,
    texts: WidgetTextBundle,
    colors: WidgetColors,
    bitmaps: WidgetBitmaps,
    desc: String
) {
    val textColor = ColorProvider(colors.text)
    val mutedColor = ColorProvider(colors.muted)
    val countdownColor = ColorProvider(colors.countdown)
    val isEmergency = uiState.kind == State.EMERGENCY
    val hasTomorrowStrip = bitmaps.tomorrowTimelineBars != null
    val queueHeader = if (settings.queue.isNotBlank()) "${texts.appName} · ${texts.queueWord} ${settings.queue}" else texts.appName
    val intervalFontSize = 22.sp
    val captionFontSize = 12.sp
    val countdownFontSize = 18.sp

    Column(
        modifier = GlanceModifier
            .widgetCardSurface(uiState.themeShell)
            .semantics { contentDescription = desc }
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // GROUP 1: Top Header Row (Status capsule + Queue / Location name + state bulb)
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier.defaultWeight(),
                contentAlignment = Alignment.CenterStart
            ) {
                WidgetCapsule(
                    uiState = uiState,
                    colors = colors,
                    texts = texts,
                    compact = isEmergency,
                    maxLines = if (isEmergency) 2 else 1
                )
            }
            Spacer(modifier = GlanceModifier.width(6.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = queueHeader,
                    style = TextStyle(color = mutedColor, fontSize = 11.sp, textAlign = TextAlign.End),
                    maxLines = 1
                )
                if (settings.name.isNotBlank()) {
                    Text(
                        text = settings.name,
                        style = TextStyle(
                            color = textColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End
                        ),
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = GlanceModifier.width(6.dp))
            Image(
                provider = ImageProvider(stateIconDrawable(uiState.kind, uiState.themeShell)),
                contentDescription = capsuleLabel(uiState, texts),
                modifier = GlanceModifier.size(
                    when {
                        isEmergency -> 26.dp
                        hasTomorrowStrip -> 36.dp
                        else -> 40.dp
                    }
                )
            )
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // GROUP 2: Two-Column Interval Row ("Зараз" vs "Далі") with enlarged bold hours
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        provider = ImageProvider(dotDrawableForPower(uiState.current?.state, uiState.themeShell)),
                        contentDescription = null,
                        modifier = GlanceModifier.size(8.dp)
                    )
                    Spacer(modifier = GlanceModifier.width(5.dp))
                    Text(
                        text = texts.nowLabel,
                        style = TextStyle(color = mutedColor, fontSize = captionFontSize, fontWeight = FontWeight.Medium),
                        maxLines = 1
                    )
                }
                Spacer(modifier = GlanceModifier.height(1.dp))
                Text(
                    text = uiState.current?.formatRange() ?: "",
                    style = TextStyle(
                        color = if (isEmergency) ColorProvider(colors.emergencyIntervalText) else textColor,
                        fontSize = intervalFontSize,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.width(8.dp))

            Column(modifier = GlanceModifier.defaultWeight()) {
                when (val n = uiState.next) {
                    is NextInfo.Interval -> {
                        val stateDesc = if (n.state == PowerState.ON) texts.nextWithPower else texts.nextWithoutPower
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                provider = ImageProvider(dotDrawableForPower(n.state, uiState.themeShell)),
                                contentDescription = null,
                                modifier = GlanceModifier.size(8.dp)
                            )
                            Spacer(modifier = GlanceModifier.width(5.dp))
                            Text(
                                text = "${texts.nextLabel} · $stateDesc",
                                style = TextStyle(color = mutedColor, fontSize = captionFontSize, fontWeight = FontWeight.Medium),
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = GlanceModifier.height(1.dp))
                        Text(
                            text = n.formatRange(),
                            style = TextStyle(
                                color = if (isEmergency) ColorProvider(colors.emergencyIntervalText) else textColor,
                                fontSize = intervalFontSize,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                    NextInfo.NotPublished -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                provider = ImageProvider(R.drawable.dot_gray),
                                contentDescription = null,
                                modifier = GlanceModifier.size(8.dp)
                            )
                            Spacer(modifier = GlanceModifier.width(5.dp))
                            Text(
                                text = texts.nextLabel,
                                style = TextStyle(color = mutedColor, fontSize = captionFontSize, fontWeight = FontWeight.Medium),
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = GlanceModifier.height(3.dp))
                        Text(
                            text = texts.notPublished,
                            style = TextStyle(color = mutedColor, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // GROUP 3: Countdown / Emergency Warning + "↻ Оновити" Button + Coupled Interval Progress Bar
        Column(modifier = GlanceModifier.fillMaxWidth()) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    if (isEmergency) {
                        Text(
                            text = texts.emergencyWarning,
                            style = TextStyle(
                                color = textColor,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    } else if (uiState.countdown != null) {
                        Text(
                            text = uiState.countdown.label,
                            style = TextStyle(color = mutedColor, fontSize = 11.sp),
                            maxLines = 1
                        )
                        Text(
                            text = formatCountdownLocalized(uiState.countdown, texts),
                            style = TextStyle(
                                color = countdownColor,
                                fontSize = countdownFontSize,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.width(8.dp))

                RefreshPillButton(label = texts.refreshLabel, colors = colors)
            }

            Spacer(modifier = GlanceModifier.height(6.dp))

            CrispProgressBar(
                trackBmp = bitmaps.progressTrack4Col,
                progressStep = bitmaps.progressStep,
                colors = colors
            )
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // GROUP 4: Today 14dp timeline + axis -> Сьогодні -> Tomorrow 14dp timeline (when formed) -> Завтра + Оновлено
        val tomorrowBars = bitmaps.tomorrowTimelineBars
        Column(modifier = GlanceModifier.fillMaxWidth()) {
            if (bitmaps.timelineBars != null) {
                CrispTimelineStrip(
                    uiState = uiState,
                    bitmaps = bitmaps,
                    colors = colors,
                    compact = hasTomorrowStrip
                )
                Spacer(modifier = GlanceModifier.height(4.dp))
            }

            // Today row: Сьогодні + inline total outage hours
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = uiState.todayLine,
                    style = TextStyle(color = textColor, fontSize = 10.sp),
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1
                )
                if (uiState.todayOutageLabel.isNotBlank()) {
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Text(
                        text = uiState.todayOutageLabel,
                        style = TextStyle(color = mutedColor, fontSize = 9.5.sp, textAlign = TextAlign.End),
                        maxLines = 1
                    )
                }
            }

            if (tomorrowBars != null) {
                Spacer(modifier = GlanceModifier.height(4.dp))
                Image(
                    provider = ImageProvider(tomorrowBars),
                    contentDescription = uiState.tomorrowLine,
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxWidth().height(14.dp)
                )
                Spacer(modifier = GlanceModifier.height(3.dp))
            }

            if (uiState.tomorrowLine.isNotBlank()) {
                if (tomorrowBars == null) {
                    Spacer(modifier = GlanceModifier.height(2.dp))
                }
                // Tomorrow row: Завтра + inline total outage hours (including 0 год / 0h)
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = uiState.tomorrowLine,
                        style = TextStyle(color = textColor, fontSize = 10.sp),
                        modifier = GlanceModifier.defaultWeight(),
                        maxLines = 1
                    )
                    if (uiState.tomorrowOutageLabel.isNotBlank()) {
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Text(
                            text = uiState.tomorrowOutageLabel,
                            style = TextStyle(color = mutedColor, fontSize = 9.5.sp, textAlign = TextAlign.End),
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = buildUpdatedString(uiState, texts),
                style = TextStyle(color = mutedColor, fontSize = 9.5.sp, textAlign = TextAlign.Start),
                modifier = GlanceModifier.fillMaxWidth(),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RefreshPillButton(
    label: String,
    colors: WidgetColors
) {
    val pillBase = GlanceModifier
        .background(ImageProvider(colors.refreshBgDrawableRes))
        .clickable(
            onClick = actionRunCallback<RefreshWidgetAction>(),
            rippleOverride = colors.refreshRippleDrawableRes
        )
    val pillModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        pillBase.cornerRadius(999.dp)
    } else {
        pillBase
    }.padding(horizontal = 12.dp, vertical = 7.dp)

    Row(
        modifier = pillModifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(colors.refreshIconDrawableRes),
            contentDescription = label,
            modifier = GlanceModifier.size(14.dp)
        )
        Spacer(modifier = GlanceModifier.width(5.dp))
        Text(
            text = label,
            style = TextStyle(
                color = ColorProvider(colors.refreshTextColor),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun CompactRefreshIconButton(
    label: String,
    colors: WidgetColors
) {
    val iconBtnBase = GlanceModifier
        .size(24.dp)
        .background(ImageProvider(colors.refreshBgDrawableRes))
        .clickable(
            onClick = actionRunCallback<RefreshWidgetAction>(),
            rippleOverride = colors.refreshRippleDrawableRes
        )
    val iconBtnModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        iconBtnBase.cornerRadius(999.dp)
    } else {
        iconBtnBase
    }

    Box(
        modifier = iconBtnModifier,
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(colors.refreshIconDrawableRes),
            contentDescription = label,
            modifier = GlanceModifier.size(13.dp)
        )
    }
}

@Composable
private fun WidgetCapsule(
    uiState: WidgetUiState,
    colors: WidgetColors,
    texts: WidgetTextBundle,
    compact: Boolean,
    modifier: GlanceModifier = GlanceModifier,
    maxLines: Int = 1,
    tightPadding: Boolean = false
) {
    val horizPad = if (tightPadding) 5.5.dp else 10.dp
    val vertPad = if (tightPadding) 2.5.dp else 5.dp
    val dotSize = if (tightPadding) 6.dp else 8.dp
    val dotGap = if (tightPadding) 3.5.dp else 6.dp
    val labelSize = when {
        tightPadding && uiState.kind == State.EMERGENCY -> 9.sp
        tightPadding && uiState.kind == State.OFF -> 9.5.sp
        tightPadding -> 10.sp
        compact -> 10.sp
        else -> 12.sp
    }

    Row(
        modifier = modifier
            .background(ImageProvider(colors.capsuleBgDrawableRes))
            .padding(horizontal = horizPad, vertical = vertPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(colors.capsuleDotDrawableRes),
            contentDescription = null,
            modifier = GlanceModifier.size(dotSize)
        )
        Spacer(modifier = GlanceModifier.width(dotGap))
        Text(
            text = capsuleLabel(uiState, texts),
            style = TextStyle(
                color = ColorProvider(colors.capsuleText),
                fontSize = labelSize,
                fontWeight = FontWeight.Bold
            ),
            maxLines = maxLines
        )
    }
}

@Composable
private fun WidgetNextRow(
    uiState: WidgetUiState,
    colors: WidgetColors,
    texts: WidgetTextBundle,
    verbose: Boolean,
    prominentEmergency: Boolean = false
) {
    val mutedColor = ColorProvider(colors.muted)
    val textColor = ColorProvider(colors.text)
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (val n = uiState.next) {
            is NextInfo.Interval -> {
                Image(
                    provider = ImageProvider(dotDrawableForPower(n.state, uiState.themeShell)),
                    contentDescription = null,
                    modifier = GlanceModifier.size(7.dp)
                )
                Spacer(modifier = GlanceModifier.width(4.dp))
                val text = if (verbose) {
                    val stateDesc = if (n.state == PowerState.ON) texts.nextWithPower else texts.nextWithoutPower
                    "${texts.nextLabel} · $stateDesc ${n.formatRange()}"
                } else {
                    "${texts.nextLabel} ${n.formatRange()}"
                }
                Text(
                    text = text,
                    style = TextStyle(
                        color = if (prominentEmergency) textColor else mutedColor,
                        fontSize = if (prominentEmergency) 13.sp else 10.sp,
                        fontWeight = if (prominentEmergency) FontWeight.Bold else FontWeight.Normal
                    ),
                    maxLines = 1
                )
            }
            NextInfo.NotPublished -> {
                Image(
                    provider = ImageProvider(R.drawable.dot_gray),
                    contentDescription = null,
                    modifier = GlanceModifier.size(7.dp)
                )
                Spacer(modifier = GlanceModifier.width(4.dp))
                Text(
                    text = "${texts.nextLabel} ${texts.notPublished}",
                    style = TextStyle(
                        color = if (prominentEmergency) textColor else mutedColor,
                        fontSize = if (prominentEmergency) 11.sp else 10.sp,
                        fontWeight = if (prominentEmergency) FontWeight.Bold else FontWeight.Normal
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

private fun buildUpdatedString(uiState: WidgetUiState, texts: WidgetTextBundle): String {
    return "${texts.updatedAtPrefix} ${uiState.updatedAt}" +
            if (uiState.stale) " · ${texts.staleWarning}" else ""
}
