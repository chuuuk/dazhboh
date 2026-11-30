package ua.dazhboh.widget.data.network

import okhttp3.OkHttpClient
import okhttp3.Request
import ua.dazhboh.widget.data.model.RegionSource
import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.parser.ScheduleParser
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

class NetworkDataSource(
    private val client: OkHttpClient = sharedClient
) {
    companion object {
        val sharedHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(7, TimeUnit.SECONDS)
                .build()
        }

        private val sharedClient: OkHttpClient
            get() = sharedHttpClient
    }

    data class FetchResult(
        val bundle: ScheduleBundle?,
        val rawJson: String,
        val etag: String?,
        val isNotModified: Boolean,
        val isSuccess: Boolean,
        val error: String? = null,
        val sourceFormat: String = "svitlo"
    )

    fun fetchSchedule(
        region: RegionSource,
        queue: String,
        cachedEtag: String? = null,
        bypassCache: Boolean = false,
        now: Instant = Instant.now()
    ): FetchResult {
        // Try Primary URL with retries
        var lastError: String? = null
        val maxRetries = 3

        for (attempt in 1..maxRetries) {
            try {
                val reqBuilder = Request.Builder()
                    .url(region.primaryUrl)
                    .header("Cache-Control", "no-cache, no-store, must-revalidate")
                    .header("Pragma", "no-cache")
                if (!bypassCache && cachedEtag != null) {
                    reqBuilder.header("If-None-Match", cachedEtag)
                }

                client.newCall(reqBuilder.build()).execute().use { response ->
                    if (response.code == 304) {
                        return FetchResult(
                            bundle = null,
                            rawJson = "",
                            etag = cachedEtag,
                            isNotModified = true,
                            isSuccess = true
                        )
                    }

                    if (response.isSuccessful) {
                        val body = response.body?.string() ?: ""
                        val etag = response.header("ETag")
                        val bundle = ScheduleParser.parsePrimaryJson(body, region.id, queue, now)
                        return FetchResult(
                            bundle = bundle,
                            rawJson = body,
                            etag = etag,
                            isNotModified = false,
                            isSuccess = true
                        )
                    } else {
                        lastError = "HTTP ${response.code}"
                    }
                }
            } catch (e: Exception) {
                lastError = e.message
            }
        }

        // If primary failed and backupUrl is available (YASNO), try backup
        if (region.backupUrl != null) {
            for (attempt in 1..maxRetries) {
                try {
                    val req = Request.Builder()
                        .url(region.backupUrl)
                        .header("Cache-Control", "no-cache, no-store, must-revalidate")
                        .header("Pragma", "no-cache")
                        .build()
                    client.newCall(req).execute().use { response ->
                        if (response.isSuccessful) {
                            val body = response.body?.string() ?: ""
                            val bundle = ScheduleParser.parseYasnoJson(body, queue, now)
                            return FetchResult(
                                bundle = bundle,
                                rawJson = body,
                                etag = null,
                                isNotModified = false,
                                isSuccess = true,
                                sourceFormat = "yasno"
                            )
                        }
                    }
                } catch (e: Exception) {
                    lastError = "Backup failed: ${e.message}"
                }
            }
        }

        return FetchResult(
            bundle = null,
            rawJson = "",
            etag = null,
            isNotModified = false,
            isSuccess = false,
            error = lastError
        )
    }
}
