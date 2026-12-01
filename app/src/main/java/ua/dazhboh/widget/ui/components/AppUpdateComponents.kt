package ua.dazhboh.widget.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.dazhboh.widget.BuildConfig
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.update.AppUpdateUiState
import ua.dazhboh.widget.data.update.GitHubReleaseInfo
import ua.dazhboh.widget.data.update.GitHubUpdateChecker
import ua.dazhboh.widget.data.update.UpdateButtonLabelKey
import ua.dazhboh.widget.data.update.UpdateButtonStyle
import ua.dazhboh.widget.data.update.toButtonPresentation
import ua.dazhboh.widget.ui.locString
import ua.dazhboh.widget.ui.theme.AccentAmber
import ua.dazhboh.widget.ui.theme.CardBg
import ua.dazhboh.widget.ui.theme.CardBorder
import ua.dazhboh.widget.ui.theme.CheckGreen
import ua.dazhboh.widget.ui.theme.InputBg
import ua.dazhboh.widget.ui.theme.InputBorder
import ua.dazhboh.widget.ui.theme.TextDark
import ua.dazhboh.widget.ui.theme.TextMuted
import java.util.Locale

/**
 * Compact wrap-content GitHub Releases update pill placed in the Settings footer below the divider:
 * - When [UpdateButtonStyle.NO_UPDATE]: outlined warm pill matching "Скинути" / "Reset"
 *   with label "Остання версія додатку ✔️" / "Latest app version ✔️".
 * - When [UpdateButtonStyle.UPDATE_AVAILABLE]: solid orange pill matching "Зберегти" / "Save"
 *   with label "Доступне оновлення додатку" / "App update available" and a crisp circular sync icon.
 */
@Composable
fun GitHubUpdateSettingsButton(
    state: AppUpdateUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val presentation = state.toButtonPresentation()
    val isUpdateAvailable = presentation.style == UpdateButtonStyle.UPDATE_AVAILABLE
    val isChecking = state is AppUpdateUiState.Checking

    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()

    val targetBg = when {
        isUpdateAvailable -> if (isPressed) Color(0xFFE09112) else AccentAmber
        isPressed -> AccentAmber
        else -> Color.Transparent
    }
    val animatedBg by animateColorAsState(
        targetValue = targetBg,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "githubUpdateBtnBg"
    )

    val downloadPercent = (state as? AppUpdateUiState.Downloading)
        ?.progressFraction
        ?.let { (it * 100).toInt() }

    val pillShape = CircleShape

    Box(
        modifier = modifier
            .wrapContentWidth()
            .heightIn(min = 40.dp)
            .clip(pillShape)
            .background(animatedBg, pillShape)
            .border(1.5.dp, AccentAmber, pillShape)
            .clickable(
                enabled = !isChecking,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .animateContentSize(
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
            )
            .padding(horizontal = 18.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = Triple(presentation.labelKey, presentation.versionName, downloadPercent),
            transitionSpec = {
                val enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 0.96f, animationSpec = tween(220, easing = FastOutSlowInEasing))
                val exit = fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                    scaleOut(targetScale = 0.96f, animationSpec = tween(160, easing = FastOutSlowInEasing))
                enter.togetherWith(exit)
            },
            label = "githubUpdatePillContent"
        ) { (labelKey, versionName, pct) ->
            val label = when (labelKey) {
                UpdateButtonLabelKey.LATEST_VERSION -> locString(R.string.update_btn_no_updates)
                UpdateButtonLabelKey.CHECKING -> locString(R.string.update_checking)
                UpdateButtonLabelKey.UPDATE_AVAILABLE -> locString(R.string.update_btn_update_available)
                UpdateButtonLabelKey.DOWNLOADING -> {
                    val suffix = pct?.let { " ($it%)" }.orEmpty()
                    locString(R.string.update_banner_downloading, versionName.orEmpty()) + suffix
                }
                UpdateButtonLabelKey.READY_TO_INSTALL ->
                    locString(R.string.update_btn_install_version, versionName.orEmpty())
                UpdateButtonLabelKey.NEEDS_INSTALL_PERMISSION ->
                    locString(R.string.update_btn_allow_install_version, versionName.orEmpty())
                UpdateButtonLabelKey.RETRY_UPDATE ->
                    locString(R.string.update_btn_retry_version, versionName.orEmpty())
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                when (labelKey) {
                    UpdateButtonLabelKey.CHECKING, UpdateButtonLabelKey.DOWNLOADING -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = TextDark
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    UpdateButtonLabelKey.UPDATE_AVAILABLE,
                    UpdateButtonLabelKey.READY_TO_INSTALL,
                    UpdateButtonLabelKey.RETRY_UPDATE -> {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            tint = TextDark,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                    }
                    UpdateButtonLabelKey.NEEDS_INSTALL_PERMISSION -> {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = TextDark,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                    }
                    UpdateButtonLabelKey.LATEST_VERSION -> {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = CheckGreen,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                    }
                }

                Text(
                    text = label,
                    fontSize = 13.5.sp,
                    fontWeight = if (labelKey == UpdateButtonLabelKey.LATEST_VERSION) {
                        FontWeight.SemiBold
                    } else {
                        FontWeight.Bold
                    },
                    color = TextDark,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun UpdateAvailableBanner(
    state: AppUpdateUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = state is AppUpdateUiState.Available ||
        state is AppUpdateUiState.Downloading ||
        state is AppUpdateUiState.ReadyToInstall ||
        state is AppUpdateUiState.NeedsInstallPermission

    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(tween(220)) + fadeIn(tween(180)),
        exit = shrinkVertically(tween(180)) + fadeOut(tween(140)),
        modifier = modifier
    ) {
        val bannerShape = RoundedCornerShape(16.dp)
        val (titleText, subtitleText) = when (state) {
            is AppUpdateUiState.Available -> locString(R.string.update_banner_title, state.release.versionName) to
                locString(R.string.update_banner_subtitle)
            is AppUpdateUiState.Downloading -> locString(R.string.update_banner_downloading, state.release.versionName) to
                formatDownloadProgress(state.downloadedBytes, state.totalBytes)
            is AppUpdateUiState.ReadyToInstall -> locString(R.string.update_banner_ready, state.release.versionName) to
                locString(R.string.update_btn_install)
            is AppUpdateUiState.NeedsInstallPermission -> locString(R.string.update_banner_permission, state.release.versionName) to
                locString(R.string.update_btn_allow_install)
            else -> "" to ""
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
                .clip(bannerShape)
                .background(CardBg, bannerShape)
                .border(1.5.dp, AccentAmber, bannerShape)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(AccentAmber.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (state is AppUpdateUiState.Downloading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = AccentAmber
                        )
                    } else {
                        Icon(
                            imageVector = if (state is AppUpdateUiState.NeedsInstallPermission) {
                                Icons.Default.Security
                            } else {
                                Icons.Rounded.Sync
                            },
                            contentDescription = null,
                            tint = TextDark,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleText,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextDark
                    )
                    if (subtitleText.isNotBlank()) {
                        Text(
                            text = subtitleText,
                            fontSize = 11.5.sp,
                            color = TextMuted
                        )
                    }
                }
            }

            if (state is AppUpdateUiState.Downloading) {
                Spacer(modifier = Modifier.height(8.dp))
                val fraction = state.progressFraction
                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = AccentAmber,
                        trackColor = CardBorder.copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                    )
                } else {
                    LinearProgressIndicator(
                        color = AccentAmber,
                        trackColor = CardBorder.copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
fun AppUpdateModalOverlay(
    visible: Boolean,
    state: AppUpdateUiState,
    onDownloadAndInstall: () -> Unit,
    onInstallDownloaded: () -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onRetryCheck: () -> Unit,
    onDismiss: () -> Unit
) {
    // Retain last displayed dialog state during exit animation to avoid flickering/snapping
    var displayedState by remember { mutableStateOf(state) }
    LaunchedEffect(visible, state) {
        if (visible) {
            displayedState = state
        }
    }

    BackHandler(enabled = visible) {
        if (state !is AppUpdateUiState.Downloading) {
            onDismiss()
        }
    }

    val dialogEasing = tween<Float>(durationMillis = 240, easing = FastOutSlowInEasing)

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = dialogEasing),
            exit = fadeOut(animationSpec = dialogEasing)
        ) {
            val scrimInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = {
                            if (state !is AppUpdateUiState.Downloading) {
                                onDismiss()
                            }
                        }
                    )
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = dialogEasing) +
                scaleIn(initialScale = 0.94f, animationSpec = dialogEasing),
            exit = fadeOut(animationSpec = dialogEasing) +
                scaleOut(targetScale = 0.94f, animationSpec = dialogEasing),
            modifier = Modifier.align(Alignment.Center)
        ) {
            val modalInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .clickable(
                        interactionSource = modalInteraction,
                        indication = null,
                        onClick = {}
                    )
            ) {
                AppUpdateDialogCard(
                    state = if (visible) state else displayedState,
                    onDownloadAndInstall = onDownloadAndInstall,
                    onInstallDownloaded = onInstallDownloaded,
                    onOpenInstallPermissionSettings = onOpenInstallPermissionSettings,
                    onOpenReleasePage = onOpenReleasePage,
                    onCancelDownload = onCancelDownload,
                    onRetryCheck = onRetryCheck,
                    onDismiss = onDismiss
                )
            }
        }
    }
}

@Composable
private fun AppUpdateDialogCard(
    state: AppUpdateUiState,
    onDownloadAndInstall: () -> Unit,
    onInstallDownloaded: () -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onRetryCheck: () -> Unit,
    onDismiss: () -> Unit
) {
    val cardShape = RoundedCornerShape(24.dp)
    val release: GitHubReleaseInfo? = when (state) {
        is AppUpdateUiState.Available -> state.release
        is AppUpdateUiState.Downloading -> state.release
        is AppUpdateUiState.ReadyToInstall -> state.release
        is AppUpdateUiState.NeedsInstallPermission -> state.release
        is AppUpdateUiState.Error -> state.release
        else -> null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 14.dp, shape = cardShape, clip = false)
            .background(Color(0xFFFFFDF7), cardShape)
            .border(1.dp, Color(0xFFE5DEC9), cardShape)
            .animateContentSize(animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing))
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(AccentAmber.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    tint = TextDark,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = locString(R.string.update_dialog_title),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextDark
                )
                if (release != null) {
                    Text(
                        text = locString(
                            R.string.update_version_transition,
                            BuildConfig.VERSION_NAME,
                            release.versionName
                        ),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextMuted
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        when (state) {
            AppUpdateUiState.Idle, AppUpdateUiState.Checking -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = AccentAmber
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = locString(R.string.update_checking),
                        fontSize = 13.sp,
                        color = TextDark
                    )
                }
            }

            is AppUpdateUiState.UpToDate -> {
                Text(
                    text = locString(R.string.update_up_to_date, state.currentVersion),
                    fontSize = 13.5.sp,
                    color = TextDark
                )
            }

            is AppUpdateUiState.Available -> {
                ReleaseNotesBox(release = state.release)
                if (!state.release.hasApkAsset) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = locString(R.string.update_no_apk_hint),
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                }
            }

            is AppUpdateUiState.Downloading -> {
                val progressText = formatDownloadProgress(state.downloadedBytes, state.totalBytes)
                Text(
                    text = locString(R.string.update_downloading_progress, progressText),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextDark
                )
                Spacer(modifier = Modifier.height(10.dp))
                val fraction = state.progressFraction
                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = AccentAmber,
                        trackColor = CardBorder.copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(CircleShape)
                    )
                } else {
                    LinearProgressIndicator(
                        color = AccentAmber,
                        trackColor = CardBorder.copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(CircleShape)
                    )
                }
            }

            is AppUpdateUiState.ReadyToInstall -> {
                ReleaseNotesBox(release = state.release)
            }

            is AppUpdateUiState.NeedsInstallPermission -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFFFBEB))
                        .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = locString(R.string.update_permission_hint),
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = TextDark
                    )
                }
            }

            is AppUpdateUiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFEE2E2))
                        .border(1.dp, Color(0xFFFCA5A5), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = locString(R.string.update_error_prefix, state.message),
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = Color(0xFF7F1D1D)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (state) {
                AppUpdateUiState.Idle, AppUpdateUiState.Checking -> {
                    TextButton(onClick = onDismiss) {
                        Text(locString(R.string.update_btn_later), color = TextMuted)
                    }
                }

                is AppUpdateUiState.UpToDate -> {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = TextDark),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 9.dp)
                    ) {
                        Text(locString(R.string.btn_got_it), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                is AppUpdateUiState.Available -> {
                    TextButton(onClick = onDismiss) {
                        Text(locString(R.string.update_btn_later), color = TextMuted)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    if (state.release.hasApkAsset) {
                        Button(
                            onClick = onDownloadAndInstall,
                            shape = RoundedCornerShape(20.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = TextDark),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text(locString(R.string.update_btn_download), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(
                            onClick = { onOpenReleasePage(state.release.htmlUrl) },
                            shape = RoundedCornerShape(20.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = TextDark),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text(locString(R.string.update_btn_open_github), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                is AppUpdateUiState.Downloading -> {
                    TextButton(onClick = onCancelDownload) {
                        Text(locString(R.string.update_btn_cancel), color = TextMuted)
                    }
                }

                is AppUpdateUiState.ReadyToInstall -> {
                    TextButton(onClick = onDismiss) {
                        Text(locString(R.string.update_btn_later), color = TextMuted)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = onInstallDownloaded,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = TextDark),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp)
                    ) {
                        Text(locString(R.string.update_btn_install), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                is AppUpdateUiState.NeedsInstallPermission -> {
                    TextButton(onClick = onDismiss) {
                        Text(locString(R.string.update_btn_later), color = TextMuted)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = onOpenInstallPermissionSettings,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = TextDark),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text(locString(R.string.update_btn_allow_install), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                is AppUpdateUiState.Error -> {
                    TextButton(onClick = { onOpenReleasePage(state.release?.htmlUrl ?: GitHubUpdateChecker.RELEASES_PAGE_URL) }) {
                        Text(locString(R.string.update_btn_open_github), color = TextMuted, fontSize = 12.sp)
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Button(
                        onClick = if (state.release?.hasApkAsset == true) onDownloadAndInstall else onRetryCheck,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = TextDark),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text(locString(R.string.update_btn_retry), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseNotesBox(release: GitHubReleaseInfo) {
    Text(
        text = locString(R.string.update_notes_label),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = TextMuted
    )
    Spacer(modifier = Modifier.height(6.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp, max = 220.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(InputBg)
            .border(1.dp, InputBorder, RoundedCornerShape(12.dp))
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Text(
            text = release.releaseNotes.ifBlank { locString(R.string.update_notes_empty) },
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            color = TextDark.copy(alpha = 0.9f)
        )
    }
}

private fun formatDownloadProgress(downloadedBytes: Long, totalBytes: Long): String {
    val downloadedMb = downloadedBytes / (1024.0 * 1024.0)
    return if (totalBytes > 0L) {
        val totalMb = totalBytes / (1024.0 * 1024.0)
        val pct = ((downloadedBytes * 100L) / totalBytes).coerceIn(0L, 100L)
        String.format(Locale.US, "%.1f / %.1f MB (%d%%)", downloadedMb, totalMb, pct)
    } else {
        String.format(Locale.US, "%.1f MB", downloadedMb)
    }
}
