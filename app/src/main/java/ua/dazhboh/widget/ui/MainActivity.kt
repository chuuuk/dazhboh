package ua.dazhboh.widget.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.dazhboh.widget.BuildConfig
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.update.ApkInstaller
import ua.dazhboh.widget.ui.components.AppUpdateModalOverlay
import ua.dazhboh.widget.ui.components.CompactFooter
import ua.dazhboh.widget.ui.components.DashboardCard
import ua.dazhboh.widget.ui.components.DataSourceCard
import ua.dazhboh.widget.ui.components.FloatingSaveResetBar
import ua.dazhboh.widget.ui.components.FooterModal
import ua.dazhboh.widget.ui.components.FooterModalOverlay
import ua.dazhboh.widget.ui.components.LanguageAndThemeCard
import ua.dazhboh.widget.ui.components.LocationCard
import ua.dazhboh.widget.ui.components.NotificationsCard
import ua.dazhboh.widget.ui.components.StatisticsCard
import ua.dazhboh.widget.ui.components.UpdateAvailableBanner
import ua.dazhboh.widget.ui.debug.DebugSimulationScreen
import ua.dazhboh.widget.ui.theme.AccentAmber
import ua.dazhboh.widget.ui.theme.DazhbohTheme
import ua.dazhboh.widget.ui.theme.ScreenBg
import ua.dazhboh.widget.ui.theme.TextDark
import ua.dazhboh.widget.ui.theme.TextMuted

class MainActivity : AppCompatActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Permission status is re-checked in ON_RESUME
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val creamArgb = 0xFFFFF6D6.toInt()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(creamArgb, creamArgb),
            navigationBarStyle = SystemBarStyle.light(creamArgb, creamArgb)
        )
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(creamArgb))
        window.decorView.setBackgroundColor(creamArgb)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            DazhbohTheme {
                MainScreen(
                    viewModel = viewModel,
                    onRequestNotifications = { openNotificationSettings() },
                    onRequestExactAlarms = { openExactAlarmSettings() },
                    onOpenBatteryOptimization = { openBatterySettings() },
                    onOpenInstallPermissionSettings = { openUnknownSourcesSettings() },
                    onOpenExternalUrl = { url -> openExternalUrl(url) }
                )
            }
        }
    }

    private fun openNotificationSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationManagerCompat.from(this).areNotificationsEnabled()
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        runCatching { startActivity(intent) }
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:$packageName")
            }
            runCatching { startActivity(intent) }
        }
    }

    private fun openBatterySettings() {
        val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(directIntent) }.onFailure {
            val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            runCatching { startActivity(listIntent) }.onFailure {
                val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                }
                runCatching { startActivity(fallback) }
            }
        }
    }

    private fun openUnknownSourcesSettings() {
        runCatching {
            startActivity(ApkInstaller.buildInstallPermissionIntent(this))
        }.onFailure {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
            runCatching { startActivity(fallback) }
        }
    }

    private fun openExternalUrl(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }
}

private fun checkNotificationsAllowed(context: Context): Boolean {
    return NotificationManagerCompat.from(context).areNotificationsEnabled()
}

private fun checkExactAlarmsAllowed(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val am = context.getSystemService(AlarmManager::class.java)
    return am?.canScheduleExactAlarms() ?: true
}

private fun checkBatteryOptimizationIgnored(context: Context): Boolean {
    val pm = context.getSystemService(PowerManager::class.java) ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

@Composable
private fun MainScreen(
    viewModel: MainViewModel,
    onRequestNotifications: () -> Unit,
    onRequestExactAlarms: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    val baseContext = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val draft = uiState.draft
    val isSystemDark = isSystemInDarkTheme()

    LaunchedEffect(isSystemDark) {
        viewModel.onSystemDarkModeChanged(isSystemDark)
    }

    var showDebugScreen by remember { mutableStateOf(false) }
    var activeFooterModal by remember { mutableStateOf<FooterModal?>(null) }
    var locationExpanded by remember { mutableStateOf(true) }
    var statisticsExpanded by remember { mutableStateOf(false) }
    var notificationsExpanded by remember { mutableStateOf(false) }
    var dataSourceExpanded by remember { mutableStateOf(false) }
    var languageExpanded by remember { mutableStateOf(false) }
    var versionTapCount by remember { mutableStateOf(0) }
    var lastVersionTapMs by remember { mutableStateOf(0L) }

    // Dynamic in-app localized Context: switches language in 1 Compose frame with ZERO Activity.recreate()
    val localizedContext = remember(draft.language, baseContext) {
        LocaleHelper.getLocalizedContext(baseContext, draft.language)
    }

    var isNotificationsAllowed by remember { mutableStateOf(checkNotificationsAllowed(baseContext)) }
    var isExactAlarmsAllowed by remember { mutableStateOf(checkExactAlarmsAllowed(baseContext)) }
    var isBatteryOptimizationIgnored by remember { mutableStateOf(checkBatteryOptimizationIgnored(baseContext)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isNotificationsAllowed = checkNotificationsAllowed(baseContext)
                isExactAlarmsAllowed = checkExactAlarmsAllowed(baseContext)
                isBatteryOptimizationIgnored = checkBatteryOptimizationIgnored(baseContext)
                viewModel.onAppResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    CompositionLocalProvider(LocalLocalizedContext provides localizedContext) {
        if (showDebugScreen) {
            DebugSimulationScreen(
                settings = uiState.settings,
                onClose = { showDebugScreen = false }
            )
            return@CompositionLocalProvider
        }

        val selectedRegion = remember(draft.regionId, uiState.regions) {
            uiState.regions.find { it.id == draft.regionId }
        }
        val isRefreshEnabled = uiState.settings.isConfigured && !uiState.isRefreshing
        val isEnglish = LocaleHelper.isEnglish(baseContext, draft.language)

        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ScreenBg)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
            // Header: "Дажбог", subtitle, and ONE "Оновити" button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = locString(R.string.app_name),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextDark
                    )
                    Text(
                        text = locString(R.string.app_subtitle),
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                }

                HeaderRefreshButton(
                    isRefreshing = uiState.isRefreshing,
                    enabled = isRefreshEnabled,
                    onClick = viewModel::refreshNow
                )
            }

            UpdateAvailableBanner(
                state = uiState.appUpdate,
                onClick = viewModel::openUpdateDialog
            )

            if (!uiState.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFFEE2E2), RoundedCornerShape(12.dp))
                        .border(1.dp, Color(0xFFFCA5A5), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = uiState.errorMessage ?: "",
                        color = Color(0xFF7F1D1D),
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Top live 4x3 dashboard (saved schedule, instant queue preview, or NOT_CONFIGURED)
            DashboardCard(
                uiState = uiState.displayedWidgetUiState,
                addressName = if (uiState.isPreviewMode) {
                    draft.name.ifBlank { uiState.settings.name }
                } else {
                    uiState.settings.name
                },
                queueName = if (uiState.isPreviewMode) draft.queue else uiState.settings.queue,
                isPreviewMode = uiState.isPreviewMode,
                isPreviewLoading = uiState.isPreviewLoading,
                onResetPreview = viewModel::resetPreview
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Collapsible Location settings card (default expanded)
            LocationCard(
                name = draft.name,
                onNameChange = viewModel::onNameChange,
                selectedRegion = selectedRegion,
                regions = uiState.regions,
                onRegionSelect = viewModel::onRegionSelect,
                selectedQueue = draft.queue,
                onQueueSelect = viewModel::onQueueSelect,
                onManualQueueSelect = viewModel::onManualQueueSelect,
                resolvedFeedQueue = draft.resolvedFeedQueue,
                resolvedFeedSummary = draft.resolvedFeedSummary,
                addressLookup = uiState.addressLookup,
                onToggleAddressLookup = viewModel::toggleAddressLookup,
                onAddressCityQueryChange = viewModel::onAddressCityQueryChange,
                onSelectAddressSettlement = viewModel::selectAddressSettlement,
                onAddressStreetQueryChange = viewModel::onAddressStreetQueryChange,
                onSelectAddressStreet = viewModel::selectAddressStreet,
                onAddressHouseQueryChange = viewModel::onAddressHouseQueryChange,
                onSelectAddressHouse = viewModel::selectAddressHouse,
                isEnglish = isEnglish,
                isComplete = uiState.isLocationSavedAndClean,
                expanded = locationExpanded,
                onToggleExpanded = { locationExpanded = !locationExpanded }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Collapsible local Statistics spoiler (Day / Week / Month, swipeable pager & clickable chart)
            StatisticsCard(
                pages = uiState.statisticsPages,
                selectedPeriod = uiState.statsPeriod,
                onSelectPeriod = viewModel::onStatsPeriodChange,
                onClearHistory = viewModel::clearStatisticsHistory,
                isEnglish = isEnglish,
                isConfigured = uiState.settings.isConfigured,
                expanded = statisticsExpanded,
                onToggleExpanded = { statisticsExpanded = !statisticsExpanded }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Collapsible Notifications settings card (default collapsed)
            NotificationsCard(
                notifyChanges = draft.notifyChanges,
                onNotifyChangesChange = viewModel::onNotifyChangesChange,
                notifyReminders = draft.notifyReminders,
                onNotifyRemindersChange = viewModel::onNotifyRemindersChange,
                reminderMinutes = draft.reminderMinutes,
                onReminderMinutesChange = viewModel::onReminderMinutesChange,
                dndEnabled = draft.dndEnabled,
                onDndEnabledChange = viewModel::onDndEnabledChange,
                dndStart = draft.dndStart,
                onDndStartChange = viewModel::onDndStartChange,
                dndEnd = draft.dndEnd,
                onDndEndChange = viewModel::onDndEndChange,
                dndSilentMode = draft.dndSilentMode,
                onDndSilentModeChange = viewModel::onDndSilentModeChange,
                isNotificationsAllowed = isNotificationsAllowed,
                onRequestNotificationsPermission = onRequestNotifications,
                isExactAlarmsAllowed = isExactAlarmsAllowed,
                onRequestExactAlarmsPermission = onRequestExactAlarms,
                isBatteryOptimizationIgnored = isBatteryOptimizationIgnored,
                onOpenBatteryOptimization = onOpenBatteryOptimization,
                isComplete = isNotificationsAllowed && isExactAlarmsAllowed && isBatteryOptimizationIgnored,
                expanded = notificationsExpanded,
                onToggleExpanded = { notificationsExpanded = !notificationsExpanded }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Collapsible Data source selector card (default collapsed, always complete)
            DataSourceCard(
                selectedMode = draft.dataSourceMode,
                onModeSelect = viewModel::onDataSourceModeChange,
                isComplete = true,
                expanded = dataSourceExpanded,
                onToggleExpanded = { dataSourceExpanded = !dataSourceExpanded }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Collapsible Languages & themes selector card (default collapsed, always complete)
            LanguageAndThemeCard(
                selectedLanguage = draft.language,
                onLanguageChange = viewModel::onLanguageChange,
                selectedThemeMode = draft.widgetThemeMode,
                onThemeModeChange = viewModel::onWidgetThemeModeChange,
                isComplete = true,
                expanded = languageExpanded,
                onToggleExpanded = { languageExpanded = !languageExpanded }
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Redesigned footer: timestamp -> thin divider -> compact GitHub update pill -> metadata links
            CompactFooter(
                formattedUpdatedAt = uiState.formattedSourceUpdatedAt,
                appUpdateState = uiState.appUpdate,
                onUpdateClick = viewModel::onUpdateSettingsButtonClick,
                isVersionGestureEnabled = true,
                onDataClick = { activeFooterModal = FooterModal.DATA_SOURCES },
                onVersionTap = {
                    val now = SystemClock.elapsedRealtime()
                    versionTapCount = if (now - lastVersionTapMs <= 2000L) {
                        versionTapCount + 1
                    } else {
                        1
                    }
                    lastVersionTapMs = now
                    if (versionTapCount >= 5) {
                        versionTapCount = 0
                        showDebugScreen = true
                    }
                },
                onEasterEggClick = { activeFooterModal = FooterModal.EASTER_EGG }
            )

            val bottomClearance by animateDpAsState(
                targetValue = if (uiState.hasUnsavedChanges) 96.dp else 24.dp,
                animationSpec = tween(durationMillis = 220),
                label = "bottomScrollClearance"
            )
            Spacer(modifier = Modifier.height(bottomClearance))
            }

            // Floating elevated "Зберегти" / "Скинути" bar anchored above spoilers when changes are unsaved
            AnimatedVisibility(
                visible = uiState.hasUnsavedChanges,
                enter = slideInVertically(animationSpec = tween(220)) { it } + fadeIn(tween(180)),
                exit = slideOutVertically(animationSpec = tween(180)) { it } + fadeOut(tween(140)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                FloatingSaveResetBar(
                    isSaveEnabled = draft.isSaveEnabled,
                    onSave = viewModel::saveCurrentDraft,
                    onReset = viewModel::resetAllDrafts
                )
            }

            // Full-screen smooth modal popups over dimmed backdrop
            FooterModalOverlay(
                activeModal = activeFooterModal,
                onCheckForUpdates = { viewModel.checkForAppUpdate(silent = false) },
                onDismiss = { activeFooterModal = null }
            )

            // In-app GitHub Releases updater dialog
            AppUpdateModalOverlay(
                visible = uiState.showUpdateDialog,
                state = uiState.appUpdate,
                onDownloadAndInstall = viewModel::downloadAndInstallUpdate,
                onInstallDownloaded = viewModel::triggerInstallForDownloadedApk,
                onOpenInstallPermissionSettings = onOpenInstallPermissionSettings,
                onOpenReleasePage = onOpenExternalUrl,
                onCancelDownload = viewModel::cancelUpdateDownload,
                onRetryCheck = { viewModel.checkForAppUpdate(silent = false) },
                onDismiss = viewModel::dismissUpdateDialog
            )
        }
    }
}

/**
 * Isolated refresh button so the spin animation updates only the icon's graphics layer
 * without recomposing the entire MainScreen while a refresh is in progress.
 */
@Composable
private fun HeaderRefreshButton(
    isRefreshing: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val refreshRotationState = if (isRefreshing) {
        val infiniteTransition = rememberInfiniteTransition(label = "refreshSpin")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "refreshAngle"
        )
    } else {
        null
    }

    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AccentAmber,
            contentColor = TextDark,
            disabledContainerColor = AccentAmber.copy(alpha = 0.4f),
            disabledContentColor = TextDark.copy(alpha = 0.5f)
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = locString(R.string.btn_refresh),
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { rotationZ = refreshRotationState?.value ?: 0f },
            tint = TextDark
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = locString(R.string.btn_refresh),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextDark
        )
    }
}
