package ua.dazhboh.widget.data.stats

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import ua.dazhboh.widget.data.logic.ScheduleCacheHelper
import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.prefs.AppSettings
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local-only daily schedule snapshot repository with bounded retention and non-blocking
 * coalesced JSON persistence (`filesDir/dazhboh_schedule_history.json`).
 *
 * Uses manual `JsonElement` encoding/decoding so R8/ProGuard builds require zero reflection.
 */
class ScheduleHistoryRepository(
    private val persistenceFile: File? = null,
    private val asyncPersist: Boolean = false,
    private val maxRetentionDays: Long = DEFAULT_RETENTION_DAYS
) {
    private val lock = Any()
    // addressKey -> (dateIso -> DailyScheduleSnapshot)
    private val store = LinkedHashMap<String, LinkedHashMap<String, DailyScheduleSnapshot>>()

    private val _snapshotsFlow = MutableStateFlow<Map<String, List<DailyScheduleSnapshot>>>(emptyMap())
    val snapshotsFlow: StateFlow<Map<String, List<DailyScheduleSnapshot>>> = _snapshotsFlow.asStateFlow()

    private val writeScheduled = AtomicBoolean(false)

    init {
        if (persistenceFile != null) {
            if (asyncPersist) {
                ioExecutor.execute { loadFromDiskAndMerge() }
            } else {
                loadFromDiskAndMerge()
            }
        }
    }

    fun upsertSnapshot(snapshot: DailyScheduleSnapshot) {
        if (snapshot.addressKey.isBlank() || snapshot.dateIso.isBlank()) return
        val emitted: Map<String, List<DailyScheduleSnapshot>>
        synchronized(lock) {
            val byDate = store.getOrPut(snapshot.addressKey) { LinkedHashMap() }
            val existing = byDate[snapshot.dateIso]
            if (existing != null &&
                existing.outageWindows == snapshot.outageWindows &&
                existing.totalDayMinutes == snapshot.totalDayMinutes &&
                existing.isEmergency == snapshot.isEmergency
            ) {
                return
            }
            val initialPower = existing?.initialPowerOnMinutes ?: existing?.totalPowerOnMinutes ?: snapshot.initialPowerOnMinutes ?: snapshot.totalPowerOnMinutes
            val merged = if (existing != null) {
                snapshot.copy(
                    scheduleChangeCount = maxOf(
                        snapshot.scheduleChangeCount,
                        existing.scheduleChangeCount + 1
                    ),
                    initialPowerOnMinutes = initialPower
                )
            } else {
                snapshot.copy(
                    initialPowerOnMinutes = initialPower
                )
            }
            byDate[snapshot.dateIso] = merged
            pruneOldLocked(byDate)
            emitted = buildSnapshotMapLocked()
        }
        _snapshotsFlow.value = emitted
        schedulePersist()
    }

    fun recordBundle(
        regionId: String,
        effectiveFeedQueue: String,
        bundle: ScheduleBundle,
        now: Instant = Instant.now()
    ) {
        val key = DailyScheduleSnapshot.buildAddressKey(regionId, effectiveFeedQueue)
        if (key.isBlank()) return
        val ts = now.toEpochMilli()

        val newSnapshots = buildList {
            bundle.today?.takeIf { it.slots.isNotEmpty() }?.let { day ->
                add(
                    DailyScheduleSnapshot.fromDaySchedule(
                        addressKey = key,
                        day = day,
                        isEmergency = bundle.isEmergency,
                        updatedAtEpochMs = ts
                    )
                )
            }
            bundle.tomorrow?.takeIf { it.slots.isNotEmpty() }?.let { day ->
                add(
                    DailyScheduleSnapshot.fromDaySchedule(
                        addressKey = key,
                        day = day,
                        isEmergency = false,
                        updatedAtEpochMs = ts
                    )
                )
            }
        }
        if (newSnapshots.isEmpty()) return

        val emitted: Map<String, List<DailyScheduleSnapshot>>
        var changed = false
        synchronized(lock) {
            val byDate = store.getOrPut(key) { LinkedHashMap() }
            for (snap in newSnapshots) {
                val existing = byDate[snap.dateIso]
                val initialPower = existing?.initialPowerOnMinutes ?: existing?.totalPowerOnMinutes ?: snap.initialPowerOnMinutes ?: snap.totalPowerOnMinutes
                if (existing == null) {
                    byDate[snap.dateIso] = snap.copy(initialPowerOnMinutes = initialPower)
                    changed = true
                } else if (
                    existing.outageWindows != snap.outageWindows ||
                    existing.totalDayMinutes != snap.totalDayMinutes ||
                    existing.isEmergency != snap.isEmergency
                ) {
                    byDate[snap.dateIso] = snap.copy(
                        scheduleChangeCount = maxOf(
                            snap.scheduleChangeCount,
                            existing.scheduleChangeCount + 1
                        ),
                        initialPowerOnMinutes = initialPower
                    )
                    changed = true
                }
            }
            if (!changed) return
            pruneOldLocked(byDate)
            emitted = buildSnapshotMapLocked()
        }
        _snapshotsFlow.value = emitted
        schedulePersist()
    }

    fun getSnapshots(addressKey: String): List<DailyScheduleSnapshot> {
        if (addressKey.isBlank()) return emptyList()
        return synchronized(lock) {
            store[addressKey]?.values?.sortedBy { it.dateIso } ?: emptyList()
        }
    }

    fun clearAddress(addressKey: String) {
        if (addressKey.isBlank()) return
        val emitted: Map<String, List<DailyScheduleSnapshot>>
        synchronized(lock) {
            if (store.remove(addressKey) == null) return
            emitted = buildSnapshotMapLocked()
        }
        _snapshotsFlow.value = emitted
        schedulePersist()
    }

    fun clearAll() {
        synchronized(lock) {
            store.clear()
        }
        _snapshotsFlow.value = emptyMap()
        schedulePersist()
    }

    fun awaitPendingIo() {
        if (!asyncPersist || persistenceFile == null) return
        runCatching { ioExecutor.submit {}.get() }
    }

    private fun pruneOldLocked(byDate: LinkedHashMap<String, DailyScheduleSnapshot>) {
        if (byDate.size <= maxRetentionDays) return
        val newestDate = byDate.keys.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .maxOrNull() ?: return
        val cutoff = newestDate.minusDays(maxRetentionDays)
        val iterator = byDate.entries.iterator()
        while (iterator.hasNext()) {
            val d = runCatching { LocalDate.parse(iterator.next().key) }.getOrNull()
            if (d != null && d.isBefore(cutoff)) {
                iterator.remove()
            }
        }
    }

    private fun buildSnapshotMapLocked(): Map<String, List<DailyScheduleSnapshot>> {
        val result = LinkedHashMap<String, List<DailyScheduleSnapshot>>(store.size)
        for ((k, v) in store) {
            result[k] = v.values.sortedBy { it.dateIso }
        }
        return result
    }

    private fun loadFromDiskAndMerge() {
        val file = persistenceFile ?: return
        if (!file.isFile) return
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return
        val parsed = deserializeHistoryJson(raw)
        if (parsed.isEmpty()) return

        val emitted: Map<String, List<DailyScheduleSnapshot>>
        synchronized(lock) {
            for ((addrKey, loadedList) in parsed) {
                val byDate = store.getOrPut(addrKey) { LinkedHashMap() }
                for (snap in loadedList) {
                    val existing = byDate[snap.dateIso]
                    // Prefer newer in-memory record if already recorded before disk load finished,
                    // while preserving the highest known schedule change count for that day.
                    if (existing == null) {
                        byDate[snap.dateIso] = snap
                    } else if (snap.updatedAtEpochMs > existing.updatedAtEpochMs) {
                        byDate[snap.dateIso] = snap.copy(
                            scheduleChangeCount = maxOf(snap.scheduleChangeCount, existing.scheduleChangeCount)
                        )
                    } else if (snap.scheduleChangeCount > existing.scheduleChangeCount) {
                        byDate[snap.dateIso] = existing.copy(
                            scheduleChangeCount = snap.scheduleChangeCount
                        )
                    }
                }
                pruneOldLocked(byDate)
            }
            emitted = buildSnapshotMapLocked()
        }
        _snapshotsFlow.value = emitted
    }

    private fun schedulePersist() {
        val file = persistenceFile ?: return
        if (!asyncPersist) {
            val copy = synchronized(lock) { buildSnapshotMapLocked() }
            writeToDisk(file, copy)
            return
        }
        if (writeScheduled.compareAndSet(false, true)) {
            ioExecutor.execute {
                writeScheduled.set(false)
                val latest = synchronized(lock) { buildSnapshotMapLocked() }
                writeToDisk(file, latest)
            }
        }
    }

    private fun writeToDisk(file: File, data: Map<String, List<DailyScheduleSnapshot>>) {
        runCatching {
            file.parentFile?.mkdirs()
            val encoded = serializeHistoryJson(data)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(encoded, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        const val DEFAULT_RETENTION_DAYS = 180L

        private val json = Json { ignoreUnknownKeys = true }

        private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "dazhboh-history-io").apply { isDaemon = true }
        }

        internal fun serializeHistoryJson(data: Map<String, List<DailyScheduleSnapshot>>): String {
            val root = buildJsonObject {
                put("version", 1)
                put("addresses", buildJsonObject {
                    for ((addrKey, snapshots) in data) {
                        put(addrKey, buildJsonArray {
                            for (snap in snapshots) {
                                add(buildJsonObject {
                                    put("date", snap.dateIso)
                                    put("dayMin", snap.totalDayMinutes)
                                    put("emergency", snap.isEmergency)
                                    put("updated", snap.updatedAtEpochMs)
                                     put("changes", snap.scheduleChangeCount)
                                     if (snap.initialPowerOnMinutes != null) {
                                         put("initialPower", snap.initialPowerOnMinutes)
                                     }
                                    put("outages", buildJsonArray {
                                        for (w in snap.outageWindows) {
                                            add(buildJsonArray {
                                                add(kotlinx.serialization.json.JsonPrimitive(w.startMinute))
                                                add(kotlinx.serialization.json.JsonPrimitive(w.endMinute))
                                            })
                                        }
                                    })
                                })
                            }
                        })
                    }
                })
            }
            return root.toString()
        }

        internal fun deserializeHistoryJson(raw: String): Map<String, List<DailyScheduleSnapshot>> {
            if (raw.isBlank()) return emptyMap()
            return runCatching {
                val root = json.parseToJsonElement(raw).jsonObject
                val addressesObj: JsonObject = root["addresses"]?.jsonObject ?: return emptyMap()
                val out = LinkedHashMap<String, List<DailyScheduleSnapshot>>()
                for ((addrKey, arrEl) in addressesObj) {
                    val arr: JsonArray = arrEl.jsonArray
                    val list = arr.mapNotNull { itemEl ->
                        val obj = itemEl.jsonObject
                        val dateIso = obj["date"]?.jsonPrimitive?.content?.trim().orEmpty()
                        if (dateIso.isBlank()) return@mapNotNull null
                        // Validate ISO date
                        runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return@mapNotNull null
                        val dayMin = obj["dayMin"]?.jsonPrimitive?.intOrNull ?: 1440
                        val emergency = obj["emergency"]?.jsonPrimitive?.booleanOrNull ?: false
                        val updated = obj["updated"]?.jsonPrimitive?.longOrNull ?: 0L
                        val changes = (obj["changes"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0)
                        val initialPower = obj["initialPower"]?.jsonPrimitive?.intOrNull
                        val outages = obj["outages"]?.jsonArray.orEmpty().mapNotNull { wEl ->
                            val pair = wEl.jsonArray
                            val s = pair.getOrNull(0)?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                            val e = pair.getOrNull(1)?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                            if (e > s) OutageWindow(s, e) else null
                        }
                        DailyScheduleSnapshot(
                            addressKey = addrKey,
                            dateIso = dateIso,
                            totalDayMinutes = dayMin,
                            outageWindows = outages,
                            isEmergency = emergency,
                            updatedAtEpochMs = updated,
                            scheduleChangeCount = changes,
                            initialPowerOnMinutes = initialPower
                        )
                    }
                    if (list.isNotEmpty()) {
                        out[addrKey] = list
                    }
                }
                out
            }.getOrDefault(emptyMap())
        }
    }
}

/**
 * Global singleton schedule history store initialized in [ua.dazhboh.widget.DazhbohApp.onCreate].
 * Safe to use in-memory during pure JVM unit tests as well.
 */
object ScheduleHistoryStore {
    private const val HISTORY_FILE_NAME = "dazhboh_schedule_history.json"
    private val initLock = Any()

    @Volatile
    private var repo: ScheduleHistoryRepository = ScheduleHistoryRepository()

    @Volatile
    private var initializedFile: File? = null

    private val _snapshotsFlow = MutableStateFlow<Map<String, List<DailyScheduleSnapshot>>>(emptyMap())
    val snapshotsFlow: StateFlow<Map<String, List<DailyScheduleSnapshot>>> = _snapshotsFlow.asStateFlow()

    fun init(context: Context) {
        val targetFile = File(context.applicationContext.filesDir, HISTORY_FILE_NAME)
        synchronized(initLock) {
            if (initializedFile?.absolutePath == targetFile.absolutePath) return
            val existing = repo.snapshotsFlow.value
            val persisted = ScheduleHistoryRepository(
                persistenceFile = targetFile,
                asyncPersist = true
            )
            for ((_, list) in existing) {
                for (snap in list) {
                    persisted.upsertSnapshot(snap)
                }
            }
            repo = persisted
            initializedFile = targetFile
            _snapshotsFlow.value = persisted.snapshotsFlow.value
        }
    }

    /**
     * Exposes the underlying active repository's [StateFlow] so collectors observe
     * both asynchronous initial disk loads and live updates immediately.
     */
    fun observeAllSnapshots(): StateFlow<Map<String, List<DailyScheduleSnapshot>>> = repo.snapshotsFlow

    fun recordBundle(
        regionId: String,
        effectiveFeedQueue: String,
        bundle: ScheduleBundle,
        now: Instant = Instant.now()
    ) {
        val current = repo
        current.recordBundle(regionId, effectiveFeedQueue, bundle, now)
        _snapshotsFlow.value = current.snapshotsFlow.value
    }

    fun seedFromCachedSettings(settings: AppSettings, now: Instant = Instant.now()) {
        if (!settings.isConfigured || settings.cachedScheduleJson.isBlank()) return
        val bundle = ScheduleCacheHelper.parseCachedBundle(settings, now) ?: return
        if (!bundle.hasScheduleData()) return
        recordBundle(
            regionId = settings.regionId,
            effectiveFeedQueue = settings.effectiveFeedQueue,
            bundle = bundle,
            now = now
        )
    }

    fun getSnapshotsForSettings(settings: AppSettings): List<DailyScheduleSnapshot> {
        val key = DailyScheduleSnapshot.buildAddressKey(settings.regionId, settings.effectiveFeedQueue)
        return repo.getSnapshots(key)
    }

    fun clearForAddress(regionId: String, effectiveFeedQueue: String) {
        val key = DailyScheduleSnapshot.buildAddressKey(regionId, effectiveFeedQueue)
        val current = repo
        current.clearAddress(key)
        _snapshotsFlow.value = current.snapshotsFlow.value
    }

    fun clearAll() {
        val current = repo
        current.clearAll()
        _snapshotsFlow.value = emptyMap()
    }

    fun resetForTest() {
        synchronized(initLock) {
            initializedFile = null
            repo = ScheduleHistoryRepository()
            _snapshotsFlow.value = emptyMap()
        }
    }
}
