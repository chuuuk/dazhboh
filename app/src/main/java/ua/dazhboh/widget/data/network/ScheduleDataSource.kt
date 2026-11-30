package ua.dazhboh.widget.data.network

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogStore
import ua.dazhboh.widget.data.logic.ScheduleCacheHelper
import ua.dazhboh.widget.data.model.DataSourceMode
import ua.dazhboh.widget.data.model.RegionSource
import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.model.ScheduleSource
import ua.dazhboh.widget.data.parser.ScheduleParser
import ua.dazhboh.widget.data.prefs.AppSettings
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Unified result from any [ScheduleDataSource] or the [ScheduleRepository] fallback chain.
 */
data class FetchedSchedule(
    val bundle: ScheduleBundle,
    val rawJson: String,
    val sourceFormat: String,
    val source: ScheduleSource,
    val etag: String? = null,
    val isNotModified: Boolean = false
)

/**
 * Common interface for outage schedule data sources.
 */
interface ScheduleDataSource {
    val source: ScheduleSource

    suspend fun fetchSchedule(
        region: RegionSource,
        queue: String,
        now: Instant = Instant.now()
    ): Result<FetchedSchedule>
}

class UnsupportedRegionException(message: String) : IllegalArgumentException(message)

/**
 * Resolved YASNO API v2 (region_id, dso_id) target.
 */
data class YasnoRegionTarget(
    val regionId: Int,
    val dsoId: Int
)

/**
 * Cache for YASNO's static regions/DSO catalog with a 24h TTL.
 */
interface YasnoRegionCatalogCache {
    fun getRawJson(nowEpochMs: Long): String?
    fun saveRawJson(rawJson: String, nowEpochMs: Long)
}

class InMemoryYasnoRegionCatalogCache(
    private val ttlMs: Long = TTL_24H_MS
) : YasnoRegionCatalogCache {
    @Volatile
    private var cachedJson: String? = null

    @Volatile
    private var cachedAtMs: Long = 0L

    override fun getRawJson(nowEpochMs: Long): String? {
        val json = cachedJson ?: return null
        return if (nowEpochMs - cachedAtMs in 0 until ttlMs) json else null
    }

    override fun saveRawJson(rawJson: String, nowEpochMs: Long) {
        cachedJson = rawJson
        cachedAtMs = nowEpochMs
    }

    companion object {
        const val TTL_24H_MS: Long = 24L * 60L * 60L * 1000L
    }
}

class SharedPrefsYasnoRegionCatalogCache(
    context: Context,
    private val ttlMs: Long = InMemoryYasnoRegionCatalogCache.TTL_24H_MS
) : YasnoRegionCatalogCache {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var memoryJson: String? = null

    @Volatile
    private var memoryTs: Long = 0L

    override fun getRawJson(nowEpochMs: Long): String? {
        val mem = memoryJson
        if (mem != null && nowEpochMs - memoryTs in 0 until ttlMs) {
            return mem
        }
        val storedJson = prefs.getString(KEY_REGIONS_JSON, null) ?: return null
        val storedTs = prefs.getLong(KEY_FETCHED_AT_MS, 0L)
        if (storedJson.isBlank() || storedTs <= 0L) return null
        if (nowEpochMs - storedTs !in 0 until ttlMs) return null
        memoryJson = storedJson
        memoryTs = storedTs
        return storedJson
    }

    override fun saveRawJson(rawJson: String, nowEpochMs: Long) {
        memoryJson = rawJson
        memoryTs = nowEpochMs
        prefs.edit()
            .putString(KEY_REGIONS_JSON, rawJson)
            .putLong(KEY_FETCHED_AT_MS, nowEpochMs)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "dazhboh_yasno_catalog"
        private const val KEY_REGIONS_JSON = "regions_json"
        private const val KEY_FETCHED_AT_MS = "fetched_at_ms"
    }
}

/**
 * Source 1 (Primary): YASNO API v2.
 * Strict 5-6s timeout per request, region coverage guard (zero wasted HTTP calls for unsupported regions),
 * and 24h local caching of the `/addresses/v2/regions` catalog.
 */
class YasnoScheduleDataSource(
    baseClient: OkHttpClient = NetworkDataSource.sharedHttpClient,
    private val catalogCache: YasnoRegionCatalogCache = sharedMemoryCatalogCache,
    private val regionsUrl: String = DEFAULT_REGIONS_URL,
    private val plannedOutagesUrlTemplate: String = DEFAULT_PLANNED_OUTAGES_TEMPLATE
) : ScheduleDataSource {

    override val source: ScheduleSource = ScheduleSource.YASNO

    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .build()

    override suspend fun fetchSchedule(
        region: RegionSource,
        queue: String,
        now: Instant
    ): Result<FetchedSchedule> = withContext(Dispatchers.IO) {
        // Region coverage guard: immediately fail without any HTTP request for non-YASNO regions
        if (!isRegionSupported(region.id)) {
            DiagnosticLogStore.info("YASNO", "Skipped unsupported region=${region.id}, queue=$queue (0 HTTP calls)")
            return@withContext Result.failure(
                UnsupportedRegionException("Region '${region.id}' is not covered by YASNO API v2")
            )
        }

        val target = resolveRegionTarget(region.id, now.toEpochMilli())
            .getOrElse { err ->
                DiagnosticLogStore.error(
                    "YASNO",
                    "Catalog resolve failed for region=${region.id}, queue=$queue: ${err::class.java.simpleName}: ${err.message}"
                )
                return@withContext Result.failure(err)
            }

        val url = plannedOutagesUrlTemplate
            .replace("{region_id}", target.regionId.toString())
            .replace("{dso_id}", target.dsoId.toString())

        try {
            val request = Request.Builder()
                .url(url)
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .header("Pragma", "no-cache")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val msg = "YASNO planned-outages (region=${region.id}, dso=${target.dsoId}, queue=$queue) HTTP ${response.code}"
                    DiagnosticLogStore.error("YASNO", msg)
                    return@withContext Result.failure(IOException(msg))
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    val msg = "YASNO (region=${region.id}, dso=${target.dsoId}, queue=$queue) returned empty body"
                    DiagnosticLogStore.error("YASNO", msg)
                    return@withContext Result.failure(IOException(msg))
                }
                val parsed = ScheduleParser.parseYasnoJson(body, queue, now)
                if (parsed.isFormatChanged) {
                    val msg = "YASNO (region=${region.id}, dso=${target.dsoId}, queue=$queue) response format invalid"
                    DiagnosticLogStore.error("YASNO", msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                if (parsed.hasScheduleData()) {
                    DiagnosticLogStore.info(
                        "YASNO",
                        "Fetched region=${region.id}, dso=${target.dsoId}, queue=$queue (today=${parsed.today != null}, tomorrow=${parsed.tomorrow != null}, emergency=${parsed.isEmergency})"
                    )
                    return@withContext Result.success(
                        FetchedSchedule(
                            bundle = parsed.copy(
                                lastUpdated = now,
                                source = ScheduleSource.YASNO,
                                sourceName = ScheduleSource.YASNO.displayName()
                            ),
                            rawJson = body,
                            sourceFormat = "yasno",
                            source = ScheduleSource.YASNO
                        )
                    )
                }
                val queuePresent = ScheduleParser.hasYasnoQueue(body, queue)
                val msg = if (queuePresent) {
                    "YASNO (region=${region.id}, dso=${target.dsoId}) returned empty intervals for queue=$queue (emergency=${parsed.isEmergency})"
                } else {
                    "YASNO primary DSO ${target.dsoId} (region=${region.id}) missing queue=$queue"
                }
                DiagnosticLogStore.warn("YASNO", msg)
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: Exception) {
            DiagnosticLogStore.error(
                "YASNO",
                "Request failed (region=${region.id}, dso=${target.dsoId}, queue=$queue): ${e::class.java.simpleName}: ${e.message}"
            )
            Result.failure(e)
        }
    }

    private fun resolveRegionTarget(regionId: String, nowEpochMs: Long): Result<YasnoRegionTarget> {
        val cachedCatalogJson = catalogCache.getRawJson(nowEpochMs)
        if (cachedCatalogJson != null) {
            val parsedMap = parseRegionsCatalog(cachedCatalogJson)
            val target = parsedMap[regionId]
            if (target != null) {
                return Result.success(target)
            }
        }

        return try {
            val request = Request.Builder()
                .url(regionsUrl)
                .header("Cache-Control", "no-cache")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(IOException("YASNO regions HTTP ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return Result.failure(IOException("YASNO regions returned empty body"))
                }
                val parsedMap = parseRegionsCatalog(body)
                if (parsedMap.isEmpty()) {
                    return Result.failure(IllegalStateException("YASNO regions catalog parsed empty"))
                }
                catalogCache.saveRawJson(body, nowEpochMs)
                val target = parsedMap[regionId]
                    ?: return Result.failure(UnsupportedRegionException("Region '$regionId' absent from YASNO catalog"))
                Result.success(target)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val DEFAULT_REGIONS_URL =
            "https://app.yasno.ua/api/blackout-service/public/shutdowns/addresses/v2/regions"
        const val DEFAULT_PLANNED_OUTAGES_TEMPLATE =
            "https://app.yasno.ua/api/blackout-service/public/shutdowns/regions/{region_id}/dsos/{dso_id}/planned-outages"

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        private val sharedMemoryCatalogCache = InMemoryYasnoRegionCatalogCache()

        val SUPPORTED_REGION_IDS: Set<String> = setOf(
            "kyiv",
            "dnipropetrovska-oblast",
            "dnipro-dnem",
            "dnipro-cek"
        )

        fun isRegionSupported(regionId: String): Boolean = regionId in SUPPORTED_REGION_IDS

        /**
         * Parses YASNO `/addresses/v2/regions` JSON array into app regionId -> exact (region_id, dso_id).
         * Maps each region strictly to its designated primary DSO (e.g. DTEK DNEM 301 for Dnipropetrovsk Region
         * and Dnipro DNEM; CEK 303 only when `dnipro-cek` is explicitly selected) without cross-DSO substitution.
         */
        fun parseRegionsCatalog(jsonStr: String): Map<String, YasnoRegionTarget> {
            return try {
                val array = json.parseToJsonElement(jsonStr).jsonArray
                val result = mutableMapOf<String, YasnoRegionTarget>()
                for (elem in array) {
                    val regionObj = elem.jsonObject
                    val yasnoRegionId = regionObj["id"]?.jsonPrimitive?.intOrNull ?: continue
                    val regionValue = regionObj["value"]?.jsonPrimitive?.content.orEmpty()
                    val dsos = regionObj["dsos"]?.jsonArray ?: continue

                    val isKyiv = yasnoRegionId == 25 ||
                        regionValue.contains("Київ", ignoreCase = true) ||
                        regionValue.contains("Kyiv", ignoreCase = true)
                    val isDnipro = yasnoRegionId == 3 ||
                        regionValue.contains("Дніпро", ignoreCase = true) ||
                        regionValue.contains("Dnipro", ignoreCase = true)

                    val dsoTargets = dsos.mapNotNull { dsoElem ->
                        val dsoObj = dsoElem.jsonObject
                        val dsoId = dsoObj["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                        val dsoName = dsoObj["name"]?.jsonPrimitive?.content.orEmpty()
                        dsoId to dsoName
                    }
                    if (dsoTargets.isEmpty()) continue

                    when {
                        isKyiv -> {
                            val primary = dsoTargets.firstOrNull { (id, name) ->
                                id == 902 || name.contains("КИЇВСЬКІ", ignoreCase = true) || name.contains("ДТЕК", ignoreCase = true)
                            } ?: dsoTargets.first()
                            result["kyiv"] = YasnoRegionTarget(yasnoRegionId, primary.first)
                        }
                        isDnipro -> {
                            val dnem = dsoTargets.firstOrNull { (id, name) ->
                                id == 301 ||
                                    name.contains("ДнЕМ", ignoreCase = true) ||
                                    name.contains("DNEM", ignoreCase = true) ||
                                    name.contains("Дніпровські", ignoreCase = true) ||
                                    name.contains("ДТЕК", ignoreCase = true)
                            }
                            val cek = dsoTargets.firstOrNull { (id, name) ->
                                id == 303 ||
                                    name.contains("ЦЕК", ignoreCase = true) ||
                                    name.contains("CEK", ignoreCase = true)
                            }

                            val primaryDnipro = dnem ?: dsoTargets.first()
                            result["dnipropetrovska-oblast"] = YasnoRegionTarget(yasnoRegionId, primaryDnipro.first)

                            if (dnem != null) {
                                result["dnipro-dnem"] = YasnoRegionTarget(yasnoRegionId, dnem.first)
                            }
                            if (cek != null) {
                                result["dnipro-cek"] = YasnoRegionTarget(yasnoRegionId, cek.first)
                            }
                        }
                    }
                }
                result
            } catch (_: Exception) {
                emptyMap()
            }
        }
    }
}

/**
 * UA Monitor data source (`region.primaryUrl` configured in `sources.json`,
 * e.g. `chaichuk/UA-power-outages-monitor` `last-message.json` used in v1.0.3).
 * Uses a 6-7s timeout per request and tags results as `ScheduleSource.UA_MONITOR`.
 */
class UaMonitorScheduleDataSource(
    baseClient: OkHttpClient = NetworkDataSource.sharedHttpClient
) : ScheduleDataSource {

    override val source: ScheduleSource = ScheduleSource.UA_MONITOR

    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(7, TimeUnit.SECONDS)
        .build()

    override suspend fun fetchSchedule(
        region: RegionSource,
        queue: String,
        now: Instant
    ): Result<FetchedSchedule> = withContext(Dispatchers.IO) {
        if (region.primaryUrl.isBlank()) {
            val msg = "No UA Monitor primaryUrl configured for region=${region.id}, queue=$queue"
            DiagnosticLogStore.warn("UA_MONITOR", msg)
            return@withContext Result.failure(UnsupportedRegionException(msg))
        }

        try {
            val request = Request.Builder()
                .url(region.primaryUrl)
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .header("Pragma", "no-cache")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val msg = "UA Monitor HTTP ${response.code} for region=${region.id}, queue=$queue"
                    DiagnosticLogStore.error("UA_MONITOR", msg)
                    return@withContext Result.failure(IOException(msg))
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    val msg = "UA Monitor returned empty body for region=${region.id}, queue=$queue"
                    DiagnosticLogStore.error("UA_MONITOR", msg)
                    return@withContext Result.failure(IOException(msg))
                }
                val parsed = ScheduleParser.parsePrimaryJson(body, region.id, queue, now)
                if (parsed.isFormatChanged) {
                    val msg = "UA Monitor JSON format invalid for region=${region.id}, queue=$queue"
                    DiagnosticLogStore.error("UA_MONITOR", msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                if (!parsed.hasScheduleData()) {
                    val msg = "UA Monitor returned missing queue / empty intervals for region=${region.id}, queue=$queue (emergency=${parsed.isEmergency})"
                    DiagnosticLogStore.warn("UA_MONITOR", msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                DiagnosticLogStore.info(
                    "UA_MONITOR",
                    "Fetched region=${region.id}, queue=$queue (today=${parsed.today != null}, tomorrow=${parsed.tomorrow != null}, emergency=${parsed.isEmergency})"
                )
                Result.success(
                    FetchedSchedule(
                        bundle = parsed.copy(
                            lastUpdated = now,
                            source = ScheduleSource.UA_MONITOR,
                            sourceName = ScheduleSource.UA_MONITOR.displayName()
                        ),
                        rawJson = body,
                        sourceFormat = "svitlo",
                        source = ScheduleSource.UA_MONITOR,
                        etag = response.header("ETag")
                    )
                )
            }
        } catch (e: Exception) {
            DiagnosticLogStore.error(
                "UA_MONITOR",
                "Request failed for region=${region.id}, queue=$queue: ${e::class.java.simpleName}: ${e.message}"
            )
            Result.failure(e)
        }
    }
}

/**
 * Backup data source: `mrkaktuz/outages-data` (branch `data`, strict `fact` intervals only).
 * Uses a 6-7s timeout per request and tags results as Backup (`"Резерв"` / `"Backup"`).
 */
class MrKaktuzScheduleDataSource(
    baseClient: OkHttpClient = NetworkDataSource.sharedHttpClient,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val allowLegacyPrimaryFallback: Boolean = false
) : ScheduleDataSource {

    override val source: ScheduleSource = ScheduleSource.BACKUP

    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(7, TimeUnit.SECONDS)
        .build()

    override suspend fun fetchSchedule(
        region: RegionSource,
        queue: String,
        now: Instant
    ): Result<FetchedSchedule> = withContext(Dispatchers.IO) {
        var lastFailure: Throwable? = null

        val fileName = resolveFileName(region.id)
        if (fileName != null) {
            val url = "${baseUrl.trimEnd('/')}/$fileName"
            val mrkaktuzResult = fetchFromMrKaktuzUrl(url, region.id, fileName, queue, now)
            if (mrkaktuzResult.isSuccess) {
                return@withContext mrkaktuzResult
            }
            lastFailure = mrkaktuzResult.exceptionOrNull()
        } else {
            DiagnosticLogStore.info("BACKUP", "No mrkaktuz file mapped for region=${region.id}, queue=$queue")
        }

        if (allowLegacyPrimaryFallback && region.primaryUrl.isNotBlank()) {
            val legacyResult = fetchFromLegacyPrimaryUrl(region, queue, now)
            if (legacyResult.isSuccess) {
                return@withContext legacyResult
            }
            lastFailure = legacyResult.exceptionOrNull() ?: lastFailure
        }

        Result.failure(
            lastFailure ?: UnsupportedRegionException("No backup source available for region '${region.id}'")
        )
    }

    private fun fetchFromMrKaktuzUrl(
        url: String,
        regionId: String,
        fileName: String,
        queue: String,
        now: Instant
    ): Result<FetchedSchedule> {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .header("Pragma", "no-cache")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val msg = "mrkaktuz ($fileName) HTTP ${response.code} for region=$regionId, queue=$queue"
                    DiagnosticLogStore.error("BACKUP", msg)
                    return Result.failure(IOException(msg))
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    val msg = "mrkaktuz ($fileName) returned empty body for region=$regionId, queue=$queue"
                    DiagnosticLogStore.error("BACKUP", msg)
                    return Result.failure(IOException(msg))
                }
                val parsed = ScheduleParser.parseMrKaktuzJson(body, queue, now)
                if (parsed.isFormatChanged) {
                    val msg = "mrkaktuz ($fileName) JSON format invalid for region=$regionId, queue=$queue"
                    DiagnosticLogStore.error("BACKUP", msg)
                    return Result.failure(IllegalStateException(msg))
                }
                if (!parsed.hasScheduleData()) {
                    val msg = "mrkaktuz ($fileName) returned missing queue / empty intervals for region=$regionId, queue=$queue"
                    DiagnosticLogStore.warn("BACKUP", msg)
                    return Result.failure(IllegalStateException(msg))
                }
                DiagnosticLogStore.info(
                    "BACKUP",
                    "Fetched mrkaktuz ($fileName) region=$regionId, queue=$queue (today=${parsed.today != null}, tomorrow=${parsed.tomorrow != null}, emergency=${parsed.isEmergency})"
                )
                Result.success(
                    FetchedSchedule(
                        bundle = parsed.copy(
                            lastUpdated = now,
                            source = ScheduleSource.BACKUP,
                            sourceName = ScheduleSource.BACKUP.displayName()
                        ),
                        rawJson = body,
                        sourceFormat = "mrkaktuz",
                        source = ScheduleSource.BACKUP,
                        etag = response.header("ETag")
                    )
                )
            }
        } catch (e: Exception) {
            DiagnosticLogStore.error(
                "BACKUP",
                "mrkaktuz ($fileName) failed for region=$regionId, queue=$queue: ${e::class.java.simpleName}: ${e.message}"
            )
            Result.failure(e)
        }
    }

    private fun fetchFromLegacyPrimaryUrl(
        region: RegionSource,
        queue: String,
        now: Instant
    ): Result<FetchedSchedule> {
        return try {
            val request = Request.Builder()
                .url(region.primaryUrl)
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .header("Pragma", "no-cache")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(IOException("Backup primary HTTP ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return Result.failure(IOException("Backup primary returned empty body"))
                }
                val parsed = ScheduleParser.parsePrimaryJson(body, region.id, queue, now)
                if (parsed.isFormatChanged) {
                    return Result.failure(IllegalStateException("Backup primary JSON format invalid"))
                }
                if (!parsed.hasScheduleData()) {
                    return Result.failure(IllegalStateException("Backup primary returned missing queue / empty intervals for queue $queue"))
                }
                Result.success(
                    FetchedSchedule(
                        bundle = parsed.copy(
                            lastUpdated = now,
                            source = ScheduleSource.UA_MONITOR,
                            sourceName = ScheduleSource.UA_MONITOR.displayName()
                        ),
                        rawJson = body,
                        sourceFormat = "svitlo",
                        source = ScheduleSource.UA_MONITOR,
                        etag = response.header("ETag")
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://raw.githubusercontent.com/mrkaktuz/outages-data/data/"

        val REGION_FILE_MAP: Map<String, String> = mapOf(
            "kiivska-oblast" to "dtek-krem.json",
            "kyiv" to "dtek-kem.json",
            "dnipropetrovska-oblast" to "dtek-dnem.json",
            "dnipro-dnem" to "dtek-dnem.json",
            "odeska-oblast" to "dtek-oem.json",
            "zhytomyrska-oblast" to "ztoe.json",
            "mykolaivska-oblast" to "mykolaiv.json"
        )

        fun resolveFileName(regionId: String): String? = REGION_FILE_MAP[regionId]
    }
}

/**
 * Abstraction for Source 3 (Local Cache) so [ScheduleRepository] can be unit-tested cleanly on pure JVM.
 */
interface LocalScheduleCache {
    suspend fun read(regionId: String, queue: String, now: Instant): FetchedSchedule?
    suspend fun save(regionId: String, queue: String, fetched: FetchedSchedule)
}

/**
 * In-memory implementation of [LocalScheduleCache] for unit tests and live preview.
 */
class InMemoryScheduleCache : LocalScheduleCache {
    private val store = mutableMapOf<Pair<String, String>, FetchedSchedule>()

    override suspend fun read(regionId: String, queue: String, now: Instant): FetchedSchedule? {
        val entry = store[regionId to queue] ?: return null
        return entry.copy(
            source = ScheduleSource.CACHE,
            bundle = entry.bundle.copy(
                source = ScheduleSource.CACHE,
                sourceName = ScheduleSource.CACHE.displayName()
            )
        )
    }

    override suspend fun save(regionId: String, queue: String, fetched: FetchedSchedule) {
        val existing = store[regionId to queue]
        if (!fetched.bundle.hasScheduleData() && existing?.bundle?.hasScheduleData() == true) {
            DiagnosticLogStore.warn(
                "CACHE",
                "Blocked overwriting valid cached schedule for region=$regionId, queue=$queue with empty payload"
            )
            return
        }
        store[regionId to queue] = fetched
    }
}

/**
 * Read-only adapter around persisted [AppSettings] for Source 3 fallback when offline.
 */
class SettingsSnapshotScheduleCache(
    private val settingsProvider: suspend () -> AppSettings,
    private val onPersist: (suspend (FetchedSchedule) -> Unit)? = null
) : LocalScheduleCache {

    override suspend fun read(regionId: String, queue: String, now: Instant): FetchedSchedule? {
        val settings = settingsProvider()
        val queueMatches = settings.effectiveFeedQueue == queue || settings.queue == queue
        if (settings.regionId != regionId || !queueMatches) return null
        if (settings.cachedScheduleJson.isBlank()) return null

        val parsed = ScheduleCacheHelper.parseCachedBundle(settings, now) ?: return null
        if (!parsed.hasScheduleData()) return null

        val cachedBundle = parsed.copy(
            source = ScheduleSource.CACHE,
            sourceName = ScheduleSource.CACHE.displayName()
        )
        return FetchedSchedule(
            bundle = cachedBundle,
            rawJson = settings.cachedScheduleJson,
            sourceFormat = settings.cachedSourceFormat,
            source = ScheduleSource.CACHE,
            etag = settings.cachedEtag.takeIf { it.isNotBlank() }
        )
    }

    override suspend fun save(regionId: String, queue: String, fetched: FetchedSchedule) {
        onPersist?.invoke(fetched)
    }
}

/**
 * Schedule orchestrator supporting user-selectable [DataSourceMode]:
 * - [DataSourceMode.AUTO]: YASNO API v2 → UA Monitor (`region.primaryUrl`) → Backup (`mrkaktuz/outages-data`, `fact` only) → Local Cache
 * - [DataSourceMode.UA_MONITOR]: UA Monitor (`region.primaryUrl`) → Local Cache
 * - [DataSourceMode.YASNO]: YASNO API v2 → Local Cache
 * - [DataSourceMode.BACKUP]: Backup (`mrkaktuz/outages-data`, `fact` only) → Local Cache
 * - [DataSourceMode.CACHE]: Local Cache only (zero network calls, preserving stored `lastUpdated`)
 */
class ScheduleRepository(
    private val primarySource: ScheduleDataSource,
    private val backupSource: ScheduleDataSource,
    private val localCache: LocalScheduleCache? = null,
    private val uaMonitorSource: ScheduleDataSource? = null,
    private val logger: (String) -> Unit = { msg ->
        runCatching { android.util.Log.w("ScheduleRepository", msg) }
    }
) {
    suspend fun fetchSchedule(
        region: RegionSource,
        queue: String,
        now: Instant = Instant.now(),
        persistToCache: Boolean = true,
        mode: DataSourceMode = DataSourceMode.AUTO
    ): Result<FetchedSchedule> {
        DiagnosticLogStore.info("REPO", "Fetch start: mode=${mode.key}, region=${region.id}, queue=$queue")

        if (mode == DataSourceMode.CACHE) {
            val cached = readLocalCache(region.id, queue, now)
            return if (cached != null) {
                DiagnosticLogStore.info("CACHE", "Served cached schedule for region=${region.id}, queue=$queue (mode=cache)")
                cached
            } else {
                val msg = "Local cache is empty for region=${region.id}, queue=$queue (mode=cache)"
                DiagnosticLogStore.warn("CACHE", msg)
                Result.failure(IOException(msg))
            }
        }

        val sourcesToTry: List<Pair<String, ScheduleDataSource>> = when (mode) {
            DataSourceMode.AUTO -> buildList {
                add("yasno" to primarySource)
                if (uaMonitorSource != null) {
                    add("ua_monitor" to uaMonitorSource)
                }
                add("backup" to backupSource)
            }
            DataSourceMode.UA_MONITOR -> buildList {
                if (uaMonitorSource != null) {
                    add("ua_monitor" to uaMonitorSource)
                }
            }
            DataSourceMode.YASNO -> listOf("yasno" to primarySource)
            DataSourceMode.BACKUP -> listOf("backup" to backupSource)
            DataSourceMode.CACHE -> emptyList()
        }

        val failureReasons = mutableListOf<String>()
        for ((label, dataSource) in sourcesToTry) {
            val result = dataSource.fetchSchedule(region, queue, now)
            if (result.isSuccess) {
                val fetched = result.getOrThrow()
                if (!fetched.bundle.hasScheduleData()) {
                    val emptyReason = "empty intervals (today=${fetched.bundle.today != null}, tomorrow=${fetched.bundle.tomorrow != null})"
                    failureReasons.add("$label: $emptyReason")
                    val warnMsg = "Source $label returned $emptyReason for ${region.id}/$queue (mode=${mode.key}); continuing failover"
                    logger(warnMsg)
                    DiagnosticLogStore.warn("REPO", warnMsg)
                    continue
                }
                val msg = "Fetched ${region.id}/$queue via mode=${mode.key} from $label (${fetched.source.key}/${fetched.sourceFormat})"
                logger(msg)
                DiagnosticLogStore.info("REPO", msg)
                if (persistToCache) {
                    localCache?.save(region.id, queue, fetched)
                }
                return Result.success(fetched)
            }
            val reason = result.exceptionOrNull()?.let { "${it::class.java.simpleName}: ${it.message}" } ?: "unknown error"
            failureReasons.add("$label: $reason")
            val msg = "Source $label skipped/failed for ${region.id}/$queue (mode=${mode.key}): $reason"
            logger(msg)
            DiagnosticLogStore.warn("REPO", msg)
        }

        // Fall back to Local Cache when offline or selected source(s) failed
        val cached = readLocalCache(region.id, queue, now)
        if (cached != null) {
            DiagnosticLogStore.warn(
                "CACHE",
                "Falling back to local cache for region=${region.id}, queue=$queue (mode=${mode.key}, reasons=${failureReasons.joinToString("; ")})"
            )
            return cached
        }

        val summary = if (failureReasons.isEmpty()) "no source configured" else failureReasons.joinToString("; ")
        val failMsg = "Schedule fetch failed for mode=${mode.key}, region=${region.id}, queue=$queue ($summary; cache: empty)"
        DiagnosticLogStore.error("REPO", failMsg)
        return Result.failure(IOException(failMsg))
    }

    private suspend fun readLocalCache(
        regionId: String,
        queue: String,
        now: Instant
    ): Result<FetchedSchedule>? {
        val cached = localCache?.read(regionId, queue, now) ?: return null
        if (!cached.bundle.hasScheduleData()) return null
        return Result.success(
            cached.copy(
                source = ScheduleSource.CACHE,
                bundle = cached.bundle.copy(
                    source = ScheduleSource.CACHE,
                    sourceName = ScheduleSource.CACHE.displayName()
                )
            )
        )
    }

    companion object {
        fun createDefault(
            context: Context,
            localCache: LocalScheduleCache? = null
        ): ScheduleRepository {
            val catalogCache = SharedPrefsYasnoRegionCatalogCache(context)
            return ScheduleRepository(
                primarySource = YasnoScheduleDataSource(catalogCache = catalogCache),
                backupSource = MrKaktuzScheduleDataSource(allowLegacyPrimaryFallback = false),
                localCache = localCache,
                uaMonitorSource = UaMonitorScheduleDataSource()
            )
        }
    }
}
