package ua.dazhboh.widget.data.diagnostics

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ua.dazhboh.widget.data.logic.TimeUtils
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

enum class DiagnosticLevel(val code: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR");

    companion object {
        fun fromCode(code: String?): DiagnosticLevel =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: INFO
    }
}

data class DiagnosticLogEntry(
    val timestampEpochMs: Long,
    val level: DiagnosticLevel,
    val tag: String,
    val message: String
) {
    fun formatTimestamp(zone: ZoneId = TimeUtils.KYIV_ZONE): String {
        return Instant.ofEpochMilli(timestampEpochMs)
            .atZone(zone)
            .format(TIMESTAMP_FORMATTER)
    }

    fun formatLine(zone: ZoneId = TimeUtils.KYIV_ZONE): String {
        return "[${formatTimestamp(zone)}] [${level.code}] [$tag] $message"
    }

    companion object {
        private val TIMESTAMP_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("dd.MM HH:mm:ss.SSS")
    }
}

/**
 * Thread-safe bounded ring buffer for diagnostic events and errors, with optional lightweight
 * line-oriented persistence so recent logs survive refreshes, navigation, and process restarts.
 *
 * When [asyncPersist] is true (default for Android runtime), all file reads and coalesced writes
 * execute on a single background daemon thread so Main-Thread UI calls never block on disk I/O.
 */
class DiagnosticLogBuffer(
    val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val persistenceFile: File? = null,
    private val asyncPersist: Boolean = false
) {
    private val lock = Any()
    private val entries = ArrayDeque<DiagnosticLogEntry>()
    private val _entriesFlow = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
    val entriesFlow: StateFlow<List<DiagnosticLogEntry>> = _entriesFlow.asStateFlow()
    private val writeScheduled = AtomicBoolean(false)

    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
        if (persistenceFile != null) {
            if (asyncPersist) {
                ioExecutor.execute { loadPersistedAndMerge() }
            } else {
                loadPersistedAndMerge()
            }
        }
    }

    fun log(
        level: DiagnosticLevel,
        tag: String,
        message: String,
        timestamp: Instant = Instant.now()
    ) {
        val cleanTag = sanitizeField(tag).ifBlank { "APP" }
        val cleanMessage = sanitizeMessage(message)
        val entry = DiagnosticLogEntry(
            timestampEpochMs = timestamp.toEpochMilli(),
            level = level,
            tag = cleanTag,
            message = cleanMessage
        )
        val snapshot: List<DiagnosticLogEntry>
        synchronized(lock) {
            entries.addLast(entry)
            while (entries.size > maxEntries) {
                entries.removeFirst()
            }
            snapshot = entries.toList()
        }
        _entriesFlow.value = snapshot
        schedulePersist(snapshot)
    }

    fun info(tag: String, message: String, timestamp: Instant = Instant.now()) =
        log(DiagnosticLevel.INFO, tag, message, timestamp)

    fun warn(tag: String, message: String, timestamp: Instant = Instant.now()) =
        log(DiagnosticLevel.WARN, tag, message, timestamp)

    fun error(tag: String, message: String, timestamp: Instant = Instant.now()) =
        log(DiagnosticLevel.ERROR, tag, message, timestamp)

    fun getEntries(newestFirst: Boolean = false): List<DiagnosticLogEntry> {
        val snapshot = synchronized(lock) { entries.toList() }
        return if (newestFirst) snapshot.asReversed() else snapshot
    }

    fun size(): Int = synchronized(lock) { entries.size }

    fun clear() {
        synchronized(lock) {
            entries.clear()
        }
        _entriesFlow.value = emptyList()
        schedulePersist(emptyList())
    }

    /**
     * Waits for any queued background persistence tasks to finish (useful in unit tests).
     */
    fun awaitPendingIo() {
        if (!asyncPersist || persistenceFile == null) return
        runCatching {
            ioExecutor.submit {}.get()
        }
    }

    fun formatForClipboard(
        header: String? = null,
        zone: ZoneId = TimeUtils.KYIV_ZONE,
        newestFirst: Boolean = false
    ): String {
        val list = getEntries(newestFirst = newestFirst)
        return buildString {
            if (!header.isNullOrBlank()) {
                appendLine(header.trim())
            }
            if (list.isEmpty()) {
                append("(no diagnostic entries)")
            } else {
                list.forEachIndexed { index, entry ->
                    append(entry.formatLine(zone))
                    if (index < list.lastIndex) {
                        append('\n')
                    }
                }
            }
        }
    }

    private fun loadPersistedAndMerge() {
        val file = persistenceFile ?: return
        if (!file.exists()) return
        val loaded = runCatching {
            file.readLines(Charsets.UTF_8).mapNotNull { parsePersistedLine(it) }
        }.getOrDefault(emptyList())
        if (loaded.isEmpty()) return

        val mergedSnapshot: List<DiagnosticLogEntry>
        synchronized(lock) {
            val earlyEntries = entries.toList()
            val combined = ArrayList<DiagnosticLogEntry>(loaded.size + earlyEntries.size)
            combined.addAll(loaded)
            val seen = loaded.mapTo(HashSet(loaded.size)) { Triple(it.timestampEpochMs, it.tag, it.message) }
            for (early in earlyEntries) {
                if (seen.add(Triple(early.timestampEpochMs, early.tag, early.message))) {
                    combined.add(early)
                }
            }
            val trimmed = if (combined.size > maxEntries) combined.takeLast(maxEntries) else combined
            entries.clear()
            entries.addAll(trimmed)
            mergedSnapshot = entries.toList()
        }
        _entriesFlow.value = mergedSnapshot
    }

    private fun schedulePersist(snapshot: List<DiagnosticLogEntry>) {
        val file = persistenceFile ?: return
        if (!asyncPersist) {
            writeSnapshotToFile(file, snapshot)
            return
        }
        if (writeScheduled.compareAndSet(false, true)) {
            ioExecutor.execute {
                writeScheduled.set(false)
                val latest = synchronized(lock) { entries.toList() }
                writeSnapshotToFile(file, latest)
            }
        }
    }

    private fun writeSnapshotToFile(file: File, snapshot: List<DiagnosticLogEntry>) {
        runCatching {
            file.parentFile?.mkdirs()
            if (snapshot.isEmpty()) {
                if (file.exists()) file.writeText("", Charsets.UTF_8)
                return
            }
            val serialized = buildString {
                for (entry in snapshot) {
                    append(entry.timestampEpochMs)
                    append('\t')
                    append(entry.level.code)
                    append('\t')
                    append(entry.tag)
                    append('\t')
                    append(entry.message)
                    append('\n')
                }
            }
            file.writeText(serialized, Charsets.UTF_8)
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 200

        private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "dazhboh-diag-io").apply { isDaemon = true }
        }

        private fun sanitizeField(value: String): String =
            value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim()

        private fun sanitizeMessage(value: String): String =
            value.replace('\t', ' ').replace("\r\n", " | ").replace('\n', ' ').replace('\r', ' ').trim()

        private fun parsePersistedLine(line: String): DiagnosticLogEntry? {
            if (line.isBlank()) return null
            val parts = line.split('\t', limit = 4)
            if (parts.size < 4) return null
            val ts = parts[0].toLongOrNull() ?: return null
            val level = DiagnosticLevel.fromCode(parts[1])
            val tag = parts[2].ifBlank { "APP" }
            val msg = parts[3]
            return DiagnosticLogEntry(ts, level, tag, msg)
        }
    }
}

/**
 * Global diagnostic event and error log store.
 * Works immediately in-memory (including pure JVM unit tests) and attaches non-blocking background
 * file persistence once [init] is called from Application.onCreate().
 */
object DiagnosticLogStore {
    private const val LOG_FILE_NAME = "dazhboh_diagnostic_log.tsv"

    private val initLock = Any()

    @Volatile
    private var buffer: DiagnosticLogBuffer = DiagnosticLogBuffer(DiagnosticLogBuffer.DEFAULT_MAX_ENTRIES)

    @Volatile
    private var initializedFile: File? = null

    private val _entriesFlow = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
    val entriesFlow: StateFlow<List<DiagnosticLogEntry>> = _entriesFlow.asStateFlow()

    fun init(context: Context) {
        val targetFile = File(context.applicationContext.filesDir, LOG_FILE_NAME)
        synchronized(initLock) {
            if (initializedFile?.absolutePath == targetFile.absolutePath) return
            val existingInMemory = buffer.getEntries(newestFirst = false)
            val persistedBuffer = DiagnosticLogBuffer(
                maxEntries = DiagnosticLogBuffer.DEFAULT_MAX_ENTRIES,
                persistenceFile = targetFile,
                asyncPersist = true
            )
            for (entry in existingInMemory) {
                persistedBuffer.log(
                    level = entry.level,
                    tag = entry.tag,
                    message = entry.message,
                    timestamp = Instant.ofEpochMilli(entry.timestampEpochMs)
                )
            }
            buffer = persistedBuffer
            initializedFile = targetFile
            _entriesFlow.value = persistedBuffer.getEntries(newestFirst = false)
        }
    }

    fun log(
        level: DiagnosticLevel,
        tag: String,
        message: String,
        timestamp: Instant = Instant.now()
    ) {
        val current = buffer
        current.log(level, tag, message, timestamp)
        _entriesFlow.value = current.getEntries(newestFirst = false)
    }

    fun info(tag: String, message: String, timestamp: Instant = Instant.now()) =
        log(DiagnosticLevel.INFO, tag, message, timestamp)

    fun warn(tag: String, message: String, timestamp: Instant = Instant.now()) =
        log(DiagnosticLevel.WARN, tag, message, timestamp)

    fun error(tag: String, message: String, timestamp: Instant = Instant.now()) =
        log(DiagnosticLevel.ERROR, tag, message, timestamp)

    fun getEntries(newestFirst: Boolean = false): List<DiagnosticLogEntry> =
        buffer.getEntries(newestFirst = newestFirst)

    fun clear() {
        val current = buffer
        current.clear()
        _entriesFlow.value = emptyList()
    }

    fun formatForClipboard(
        header: String? = null,
        zone: ZoneId = TimeUtils.KYIV_ZONE,
        newestFirst: Boolean = false
    ): String = buffer.formatForClipboard(header = header, zone = zone, newestFirst = newestFirst)

    fun resetForTest(maxEntries: Int = DiagnosticLogBuffer.DEFAULT_MAX_ENTRIES) {
        synchronized(initLock) {
            initializedFile = null
            buffer = DiagnosticLogBuffer(maxEntries = maxEntries, persistenceFile = null, asyncPersist = false)
            _entriesFlow.value = emptyList()
        }
    }
}
