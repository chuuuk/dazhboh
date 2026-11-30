package ua.dazhboh.widget.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogStore
import java.io.IOException
import java.util.concurrent.TimeUnit

data class YasnoDsoInfo(
    val id: Int,
    val name: String
)

data class YasnoRegionOption(
    val id: Int,
    val name: String,
    val hasCities: Boolean,
    val dsos: List<YasnoDsoInfo>
)

data class YasnoAddressOption(
    val id: Int,
    val value: String
)

data class YasnoSettlementOption(
    val cityId: Int?,
    val value: String,
    val cityName: String,
    val yasnoRegionId: Int,
    val yasnoDsoId: Int,
    val dsoName: String,
    val appRegionId: String,
    val hasCities: Boolean
)

data class YasnoResolvedGroup(
    val group: Int,
    val subgroup: Int,
    val dsoName: String,
    val regionId: Int,
    val dsoId: Int
) {
    val queueKey: String
        get() = "$group.$subgroup"

    val appRegionId: String
        get() = YasnoAddressLookupClient.appRegionIdForTarget(regionId, dsoId)
}

/**
 * Lightweight client for Yasno's public address-to-group lookup API v2
 * (`https://app.yasno.ua/api/blackout-service/public/shutdowns/addresses/v2/...`).
 * Enforces a strict 6-second timeout on every HTTP request.
 */
class YasnoAddressLookupClient(
    baseClient: OkHttpClient = NetworkDataSource.sharedHttpClient,
    private val baseUrl: String = DEFAULT_BASE_URL
) {
    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .build()

    suspend fun fetchRegions(): Result<List<YasnoRegionOption>> = withContext(Dispatchers.IO) {
        val url = "${baseUrl.trimEnd('/')}/regions"
        executeGet(url, "regions") { body ->
            val parsed = parseRegions(body)
            if (parsed.isEmpty()) {
                Result.failure(IllegalStateException("Yasno regions catalog is empty"))
            } else {
                Result.success(parsed)
            }
        }
    }

    suspend fun searchSettlements(
        regions: List<YasnoRegionOption>,
        query: String,
        isEnglish: Boolean = false
    ): Result<List<YasnoSettlementOption>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        val directMatches = mutableListOf<YasnoSettlementOption>()
        for (region in regions) {
            if (!region.hasCities && matchesNonCityRegionQuery(region, trimmed)) {
                val primaryDso = region.dsos.firstOrNull { it.id == 902 } ?: region.dsos.first()
                val displayCity = if (isEnglish && (region.id == 25 || region.name.contains("Київ", ignoreCase = true))) {
                    "Kyiv"
                } else {
                    region.name.ifBlank { "Київ" }
                }
                directMatches += YasnoSettlementOption(
                    cityId = null,
                    value = displayCity,
                    cityName = displayCity,
                    yasnoRegionId = region.id,
                    yasnoDsoId = primaryDso.id,
                    dsoName = friendlyDsoName(primaryDso.id, primaryDso.name, isEnglish),
                    appRegionId = appRegionIdForTarget(region.id, primaryDso.id),
                    hasCities = false
                )
            }
        }

        val cityTargets = regions
            .filter { it.hasCities }
            .flatMap { region -> region.dsos.map { dso -> region to dso } }

        val networkResults = coroutineScope {
            cityTargets.map { (region, dso) ->
                async {
                    Triple(region, dso, searchCities(region.id, dso.id, trimmed))
                }
            }.awaitAll()
        }

        val rawCityMatches = mutableListOf<YasnoSettlementOption>()
        var anyNetworkSuccess = false
        var lastError: Throwable? = null
        for ((region, dso, res) in networkResults) {
            if (res.isSuccess) {
                anyNetworkSuccess = true
                val friendlyDso = friendlyDsoName(dso.id, dso.name, isEnglish)
                val appRegionId = appRegionIdForTarget(region.id, dso.id)
                for (city in res.getOrThrow()) {
                    rawCityMatches += YasnoSettlementOption(
                        cityId = city.id,
                        value = city.value,
                        cityName = city.value,
                        yasnoRegionId = region.id,
                        yasnoDsoId = dso.id,
                        dsoName = friendlyDso,
                        appRegionId = appRegionId,
                        hasCities = true
                    )
                }
            } else {
                lastError = res.exceptionOrNull() ?: lastError
            }
        }

        if (directMatches.isEmpty() && !anyNetworkSuccess && lastError != null) {
            return@withContext Result.failure(lastError)
        }

        val nameDsoCounts = rawCityMatches
            .groupBy { it.cityName.lowercase() }
            .mapValues { (_, list) -> list.map { it.yasnoDsoId }.distinct().size }

        val formattedCityMatches = rawCityMatches.map { option ->
            val count = nameDsoCounts[option.cityName.lowercase()] ?: 1
            if (count > 1) {
                val tag = shortDsoTag(option.yasnoDsoId, option.dsoName, isEnglish)
                option.copy(value = "${option.cityName} ($tag)")
            } else {
                option
            }
        }

        Result.success(directMatches + formattedCityMatches)
    }

    suspend fun searchCities(
        regionId: Int,
        dsoId: Int,
        query: String
    ): Result<List<YasnoAddressOption>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        val url = buildUrl(
            path = "cities",
            params = listOf(
                "regionId" to regionId.toString(),
                "dsoId" to dsoId.toString(),
                "query" to trimmed
            )
        ) ?: return@withContext Result.failure(IllegalArgumentException("Invalid Yasno cities URL"))

        executeGet(url, "cities($regionId/$dsoId, q=$trimmed)") { body ->
            Result.success(parseAddressOptions(body))
        }
    }

    suspend fun searchStreets(
        regionId: Int,
        dsoId: Int,
        cityId: Int?,
        query: String
    ): Result<List<YasnoAddressOption>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        val directResult = queryStreetsOnce(regionId, dsoId, cityId, trimmed)
        val directList = directResult.getOrElse { return@withContext Result.failure(it) }
        if (directList.isNotEmpty()) {
            return@withContext Result.success(directList)
        }

        // Yasno stores some multi-word street names in inverted order ("вул. Прізвище Ім'я"),
        // so an exact substring query can return []. Retry using the longest token and filter client-side.
        val tokens = trimmed.split(Regex("\\s+")).filter { it.length >= 2 }
        if (tokens.size >= 2) {
            val anchor = tokens.maxByOrNull { it.length } ?: return@withContext Result.success(emptyList())
            val fallbackResult = queryStreetsOnce(regionId, dsoId, cityId, anchor)
            val fallbackList = fallbackResult.getOrElse { return@withContext Result.success(emptyList()) }
            val filtered = fallbackList.filter { option ->
                tokens.all { token -> option.value.contains(token, ignoreCase = true) }
            }
            return@withContext Result.success(if (filtered.isNotEmpty()) filtered else fallbackList)
        }

        Result.success(emptyList())
    }

    private fun queryStreetsOnce(
        regionId: Int,
        dsoId: Int,
        cityId: Int?,
        query: String
    ): Result<List<YasnoAddressOption>> {
        val params = buildList {
            add("regionId" to regionId.toString())
            add("dsoId" to dsoId.toString())
            if (cityId != null) add("cityId" to cityId.toString())
            add("query" to query)
        }
        val url = buildUrl("streets", params)
            ?: return Result.failure(IllegalArgumentException("Invalid Yasno streets URL"))
        return executeGet(url, "streets($regionId/$dsoId, city=$cityId, q=$query)") { body ->
            Result.success(parseAddressOptions(body))
        }
    }

    suspend fun searchHouses(
        regionId: Int,
        dsoId: Int,
        cityId: Int?,
        streetId: Int,
        query: String = ""
    ): Result<List<YasnoAddressOption>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        val params = buildList {
            add("regionId" to regionId.toString())
            add("dsoId" to dsoId.toString())
            if (cityId != null) add("cityId" to cityId.toString())
            add("streetId" to streetId.toString())
            add("query" to trimmed)
        }
        val url = buildUrl("houses", params)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid Yasno houses URL"))
        executeGet(url, "houses($regionId/$dsoId, city=$cityId, street=$streetId, q=$trimmed)") { body ->
            Result.success(parseAddressOptions(body))
        }
    }

    suspend fun resolveGroup(
        regionId: Int,
        dsoId: Int,
        dsoName: String,
        cityId: Int?,
        streetId: Int,
        houseId: Int
    ): Result<YasnoResolvedGroup> = withContext(Dispatchers.IO) {
        val params = buildList {
            add("regionId" to regionId.toString())
            add("dsoId" to dsoId.toString())
            if (cityId != null) add("cityId" to cityId.toString())
            add("streetId" to streetId.toString())
            add("houseId" to houseId.toString())
        }
        val url = buildUrl("group", params)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid Yasno group URL"))
        executeGet(url, "group($regionId/$dsoId, city=$cityId, street=$streetId, house=$houseId)") { body ->
            val resolved = parseResolvedGroup(body, dsoName, regionId, dsoId)
            if (resolved == null) {
                val msg = "Yasno group response invalid for house=$houseId"
                DiagnosticLogStore.warn("ADDR_LOOKUP", msg)
                Result.failure(IllegalStateException(msg))
            } else {
                DiagnosticLogStore.info(
                    "ADDR_LOOKUP",
                    "Resolved group=${resolved.queueKey} (regionId=$regionId, dsoId=$dsoId, dso=$dsoName)"
                )
                Result.success(resolved)
            }
        }
    }

    private fun buildUrl(path: String, params: List<Pair<String, String>>): String? {
        val base = "${baseUrl.trimEnd('/')}/$path".toHttpUrlOrNull() ?: return null
        val builder = base.newBuilder()
        for ((k, v) in params) {
            builder.addQueryParameter(k, v)
        }
        return builder.build().toString()
    }

    private fun <T> executeGet(
        url: String,
        label: String,
        parser: (String) -> Result<T>
    ): Result<T> {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val msg = "Yasno $label HTTP ${response.code}"
                    DiagnosticLogStore.warn("ADDR_LOOKUP", msg)
                    return Result.failure(IOException(msg))
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    val msg = "Yasno $label returned empty body"
                    DiagnosticLogStore.warn("ADDR_LOOKUP", msg)
                    return Result.failure(IOException(msg))
                }
                parser(body)
            }
        } catch (e: Exception) {
            DiagnosticLogStore.error(
                "ADDR_LOOKUP",
                "Yasno $label failed: ${e::class.java.simpleName}: ${e.message}"
            )
            Result.failure(e)
        }
    }

    companion object {
        const val DEFAULT_BASE_URL =
            "https://app.yasno.ua/api/blackout-service/public/shutdowns/addresses/v2"

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        fun parseRegions(jsonStr: String): List<YasnoRegionOption> {
            return try {
                val arr = json.parseToJsonElement(jsonStr).jsonArray
                arr.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                    val name = obj["value"]?.jsonPrimitive?.content.orEmpty()
                    val hasCities = obj["hasCities"]?.jsonPrimitive?.booleanOrNull ?: false
                    val dsos = obj["dsos"]?.jsonArray?.mapNotNull { dsoElem ->
                        val dsoObj = dsoElem.jsonObject
                        val dsoId = dsoObj["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                        val dsoName = dsoObj["name"]?.jsonPrimitive?.content.orEmpty()
                        YasnoDsoInfo(dsoId, dsoName)
                    }.orEmpty()
                    if (dsos.isEmpty()) return@mapNotNull null
                    YasnoRegionOption(id = id, name = name, hasCities = hasCities, dsos = dsos)
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseAddressOptions(jsonStr: String): List<YasnoAddressOption> {
            return try {
                val arr = json.parseToJsonElement(jsonStr).jsonArray
                arr.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                    val value = obj["value"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (value.isBlank()) return@mapNotNull null
                    YasnoAddressOption(id = id, value = value)
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseResolvedGroup(
            jsonStr: String,
            dsoName: String,
            regionId: Int,
            dsoId: Int
        ): YasnoResolvedGroup? {
            return try {
                val obj = json.parseToJsonElement(jsonStr).jsonObject
                val group = obj["group"]?.jsonPrimitive?.intOrNull ?: return null
                val subgroup = obj["subgroup"]?.jsonPrimitive?.intOrNull ?: return null
                YasnoResolvedGroup(
                    group = group,
                    subgroup = subgroup,
                    dsoName = dsoName,
                    regionId = regionId,
                    dsoId = dsoId
                )
            } catch (_: Exception) {
                null
            }
        }

        fun friendlyDsoName(dsoId: Int, rawName: String, isEnglish: Boolean = false): String = when (dsoId) {
            301 -> if (isEnglish) "DTEK Dnipro Grids" else "ДТЕК Дніпровські електромережі"
            303 -> if (isEnglish) "CEK" else "ЦЕК"
            902 -> if (isEnglish) "DTEK Kyiv Grids" else "ДТЕК Київські електромережі"
            else -> rawName.ifBlank { "DSO $dsoId" }
        }

        fun shortDsoTag(dsoId: Int, rawName: String, isEnglish: Boolean = false): String = when (dsoId) {
            301 -> if (isEnglish) "DTEK DNEM" else "ДТЕК ДнЕМ"
            303 -> if (isEnglish) "CEK" else "ЦЕК"
            902 -> if (isEnglish) "DTEK Kyiv" else "ДТЕК Київ"
            else -> rawName.ifBlank { "DSO $dsoId" }
        }

        fun appRegionIdForTarget(yasnoRegionId: Int, yasnoDsoId: Int): String = when {
            yasnoRegionId == 25 || yasnoDsoId == 902 -> "kyiv"
            yasnoDsoId == 303 -> "dnipro-cek"
            else -> "dnipropetrovska-oblast"
        }

        fun defaultDsoNameForAppRegion(appRegionId: String, isEnglish: Boolean = false): String = when (appRegionId) {
            "kyiv" -> friendlyDsoName(902, "", isEnglish)
            "dnipro-cek" -> friendlyDsoName(303, "", isEnglish)
            "dnipropetrovska-oblast", "dnipro-dnem" -> friendlyDsoName(301, "", isEnglish)
            else -> ""
        }

        fun formatResolvedStatusText(
            queueKey: String,
            dsoName: String,
            isEnglish: Boolean = false
        ): String {
            val cleanQueue = queueKey.trim()
            val cleanDso = dsoName.trim()
            return if (isEnglish) {
                "Group $cleanQueue · By address: $cleanDso, Yasno"
            } else {
                "Група $cleanQueue · За адресою: $cleanDso, Yasno"
            }
        }

        private fun matchesNonCityRegionQuery(region: YasnoRegionOption, query: String): Boolean {
            if (region.name.contains(query, ignoreCase = true)) return true
            if (region.id == 25 || region.name.contains("Київ", ignoreCase = true)) {
                return "Київ".contains(query, ignoreCase = true) ||
                    "Kyiv".contains(query, ignoreCase = true) ||
                    "Kiev".contains(query, ignoreCase = true)
            }
            return false
        }

        fun resolveTargetForAppRegion(
            appRegionId: String,
            regions: List<YasnoRegionOption>
        ): Pair<YasnoRegionOption, YasnoDsoInfo>? {
            return when (appRegionId) {
                "kyiv" -> {
                    val reg = regions.firstOrNull { it.id == 25 || it.name.contains("Київ", ignoreCase = true) }
                        ?: return null
                    val dso = reg.dsos.firstOrNull { it.id == 902 } ?: reg.dsos.first()
                    reg to dso
                }
                "dnipropetrovska-oblast", "dnipro-dnem" -> {
                    val reg = regions.firstOrNull { it.id == 3 || it.name.contains("Дніпро", ignoreCase = true) }
                        ?: return null
                    val dso = reg.dsos.firstOrNull { it.id == 301 } ?: reg.dsos.first()
                    reg to dso
                }
                "dnipro-cek" -> {
                    val reg = regions.firstOrNull { it.id == 3 || it.name.contains("Дніпро", ignoreCase = true) }
                        ?: return null
                    val dso = reg.dsos.firstOrNull { it.id == 303 } ?: return null
                    reg to dso
                }
                else -> null
            }
        }
    }
}
