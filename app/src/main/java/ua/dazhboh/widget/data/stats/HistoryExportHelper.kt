package ua.dazhboh.widget.data.stats

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object HistoryExportHelper {
    private val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    fun defaultFileName(): String =
        "dazhboh-history-${LocalDate.now().format(dateFmt)}.json"

    fun buildHistoryJson(snapshots: Map<String, List<DailyScheduleSnapshot>>): String =
        ScheduleHistoryRepository.serializeHistoryJson(snapshots)

    fun exportToUri(context: Context, uri: Uri, payload: String): Boolean =
        runCatching {
            val out = context.contentResolver.openOutputStream(uri) ?: return@runCatching false
            out.use { it.write(payload.toByteArray()) }
            true
        }.getOrDefault(false)

    /** Builds the ACTION_CREATE_DOCUMENT intent with the required JSON mime type and filename. */
    fun createDocumentIntent(fileName: String): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, fileName)
        }
}
