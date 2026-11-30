package ua.dazhboh.widget.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import ua.dazhboh.widget.BuildConfig
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.diagnostics.DiagnosticLevel
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogEntry
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogStore
import ua.dazhboh.widget.data.prefs.AppSettings
import ua.dazhboh.widget.ui.LocalLocalizedContext
import ua.dazhboh.widget.ui.locString
import ua.dazhboh.widget.ui.theme.AccentAmber
import ua.dazhboh.widget.ui.theme.InputBg
import ua.dazhboh.widget.ui.theme.InputBorder
import ua.dazhboh.widget.ui.theme.ScreenBorder
import ua.dazhboh.widget.ui.theme.TextDark
import ua.dazhboh.widget.ui.theme.TextMuted

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticLogViewer(
    settings: AppSettings,
    modifier: Modifier = Modifier,
    maxLogHeight: Dp = 320.dp
) {
    val context = LocalContext.current
    val localizedContext = LocalLocalizedContext.current ?: context
    val entries by DiagnosticLogStore.entriesFlow.collectAsStateWithLifecycle()
    val reversedEntries = remember(entries) { entries.asReversed() }
    var recentlyCopied by remember { mutableStateOf(false) }

    LaunchedEffect(recentlyCopied) {
        if (recentlyCopied) {
            delay(2000L)
            recentlyCopied = false
        }
    }

    val copiedToastText = locString(R.string.diag_log_copied_toast)

    Column(modifier = modifier.fillMaxWidth()) {
        // Action buttons: Copy Log + Clear (wraps cleanly on narrow screens / large font scales)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(
                onClick = {
                    val header = "Dazhboh v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) | " +
                        "region=${settings.regionId.ifBlank { "-" }} | " +
                        "queue=${settings.queue.ifBlank { "-" }} | " +
                        "feedQueue=${settings.effectiveFeedQueue.ifBlank { "-" }} | " +
                        "mode=${settings.resolvedDataSourceMode.key} | " +
                        "entries=${entries.size}"
                    val payload = DiagnosticLogStore.formatForClipboard(header = header, newestFirst = false)
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Dazhboh Diagnostic Log", payload))
                    recentlyCopied = true
                    Toast.makeText(context, copiedToastText, Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentAmber,
                    contentColor = TextDark
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Icon(
                    imageVector = if (recentlyCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = null,
                    tint = TextDark,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (recentlyCopied) locString(R.string.diag_log_copied) else locString(R.string.diag_log_copy),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextDark,
                    maxLines = 1
                )
            }

            Button(
                onClick = { DiagnosticLogStore.clear() },
                enabled = entries.isNotEmpty(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = InputBg,
                    contentColor = TextDark,
                    disabledContainerColor = InputBg.copy(alpha = 0.6f),
                    disabledContentColor = TextMuted
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                modifier = Modifier.border(1.dp, InputBorder, RoundedCornerShape(12.dp))
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = null,
                    tint = if (entries.isNotEmpty()) TextDark else TextMuted,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = locString(R.string.diag_log_clear),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Dedicated entry counter sub-row so "Записів: N" / "Entries: N" always fits cleanly
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = localizedContext.getString(R.string.diag_log_count, entries.size),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = TextMuted,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Scrollable reverse-chronological log container
        val logShape = RoundedCornerShape(12.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 110.dp, max = maxLogHeight)
                .background(InputBg, logShape)
                .border(1.dp, InputBorder, logShape)
                .padding(10.dp)
        ) {
            if (reversedEntries.isEmpty()) {
                Text(
                    text = locString(R.string.diag_log_empty),
                    fontSize = 12.sp,
                    color = TextMuted
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    reversedEntries.forEachIndexed { idx, entry ->
                        if (idx > 0) {
                            HorizontalDivider(
                                color = ScreenBorder.copy(alpha = 0.7f),
                                thickness = 0.75.dp,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                        DiagnosticLogRow(entry = entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticLogRow(entry: DiagnosticLogEntry) {
    val (badgeBg, badgeText) = when (entry.level) {
        DiagnosticLevel.ERROR -> Color(0xFFFEE2E2) to Color(0xFFB91C1C)
        DiagnosticLevel.WARN -> Color(0xFFFEF3C7) to Color(0xFFB45309)
        DiagnosticLevel.INFO -> Color(0xFFDCFCE7) to Color(0xFF15803D)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .background(badgeBg, RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = entry.level.code,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeText,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = entry.tag,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = entry.formatTimestamp(),
                fontSize = 10.sp,
                color = TextMuted,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = entry.message,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = TextDark,
            fontFamily = FontFamily.Monospace
        )
    }
}
