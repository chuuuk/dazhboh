package ua.dazhboh.widget.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ua.dazhboh.widget.data.diagnostics.DiagnosticLevel
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogBuffer
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogStore
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.model.DataSourceMode
import ua.dazhboh.widget.data.model.RegionSource
import ua.dazhboh.widget.data.network.InMemoryScheduleCache
import ua.dazhboh.widget.data.network.InMemoryYasnoRegionCatalogCache
import ua.dazhboh.widget.data.network.MrKaktuzScheduleDataSource
import ua.dazhboh.widget.data.network.ScheduleRepository
import ua.dazhboh.widget.data.network.UaMonitorScheduleDataSource
import ua.dazhboh.widget.data.network.YasnoScheduleDataSource
import java.io.File
import java.time.Instant
import java.time.ZonedDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

class DiagnosticLogStoreTest {

    private val fixedNow = ZonedDateTime.of(2026, 11, 26, 17, 15, 34, 120_000_000, TimeUtils.KYIV_ZONE).toInstant()

    @Before
    fun setUp() {
        DiagnosticLogStore.resetForTest()
    }

    @After
    fun tearDown() {
        DiagnosticLogStore.resetForTest()
    }

    @Test
    fun testBufferEnforcesMaxCapacityAndEvictsOldest() {
        val buffer = DiagnosticLogBuffer(maxEntries = 5)
        for (i in 1..12) {
            buffer.info("REPO", "event-$i", timestamp = fixedNow.plusSeconds(i.toLong()))
        }

        assertEquals(5, buffer.size())
        val chronological = buffer.getEntries(newestFirst = false)
        assertEquals(listOf("event-8", "event-9", "event-10", "event-11", "event-12"), chronological.map { it.message })

        val reversed = buffer.getEntries(newestFirst = true)
        assertEquals(listOf("event-12", "event-11", "event-10", "event-9", "event-8"), reversed.map { it.message })
        assertEquals(5, buffer.entriesFlow.value.size)
    }

    @Test
    fun testDefaultCapacityCapsAt200Entries() {
        val buffer = DiagnosticLogBuffer()
        assertEquals(200, buffer.maxEntries)
        for (i in 1..250) {
            buffer.info("UI", "msg-$i", timestamp = fixedNow.plusMillis(i.toLong()))
        }
        assertEquals(200, buffer.size())
        assertEquals("msg-51", buffer.getEntries().first().message)
        assertEquals("msg-250", buffer.getEntries().last().message)
    }

    @Test
    fun testClipboardFormattingSanitizesAndIncludesHeader() {
        val buffer = DiagnosticLogBuffer(maxEntries = 20)
        buffer.info("REPO", "Fetch start: mode=auto", timestamp = fixedNow)
        buffer.warn("YASNO", "Queue 4.2 missing\tin DSO 301", timestamp = fixedNow.plusSeconds(1))
        buffer.error("BACKUP", "HTTP 503\nService Unavailable", timestamp = fixedNow.plusSeconds(2))

        val formatted = buffer.formatForClipboard(
            header = "Dazhboh v1.0.8 | region=dnipropetrovska-oblast | queue=4.2 | mode=auto",
            zone = TimeUtils.KYIV_ZONE,
            newestFirst = false
        )

        val lines = formatted.lines()
        assertEquals(4, lines.size)
        assertEquals("Dazhboh v1.0.8 | region=dnipropetrovska-oblast | queue=4.2 | mode=auto", lines[0])
        assertEquals("[26.11 17:15:34.120] [INFO] [REPO] Fetch start: mode=auto", lines[1])
        assertEquals("[26.11 17:15:35.120] [WARN] [YASNO] Queue 4.2 missing in DSO 301", lines[2])
        assertEquals("[26.11 17:15:36.120] [ERROR] [BACKUP] HTTP 503 Service Unavailable", lines[3])

        buffer.clear()
        assertEquals(0, buffer.size())
        assertTrue(buffer.formatForClipboard().contains("no diagnostic entries"))
    }

    @Test
    fun testPersistenceSurvivesReloadAndClearWipesFile() {
        val tempFile = File.createTempFile("dazhboh-diag-test", ".tsv")
        tempFile.deleteOnExit()
        try {
            val writer = DiagnosticLogBuffer(maxEntries = 3, persistenceFile = tempFile)
            writer.info("APP", "started", fixedNow)
            writer.warn("PARSER", "preset skipped", fixedNow.plusSeconds(1))
            writer.error("YASNO", "HTTP 500", fixedNow.plusSeconds(2))
            writer.info("CACHE", "fallback used", fixedNow.plusSeconds(3))

            // Reload into a brand-new buffer instance
            val reloaded = DiagnosticLogBuffer(maxEntries = 3, persistenceFile = tempFile)
            assertEquals(3, reloaded.size())
            assertEquals(listOf("PARSER", "YASNO", "CACHE"), reloaded.getEntries().map { it.tag })
            assertEquals(
                listOf(DiagnosticLevel.WARN, DiagnosticLevel.ERROR, DiagnosticLevel.INFO),
                reloaded.getEntries().map { it.level }
            )

            reloaded.clear()
            val afterClear = DiagnosticLogBuffer(maxEntries = 3, persistenceFile = tempFile)
            assertEquals(0, afterClear.size())
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun testAsyncPersistenceCoalescesOffMainThreadAndReloadsCleanly() {
        val tempFile = File.createTempFile("dazhboh-diag-async", ".tsv")
        tempFile.deleteOnExit()
        try {
            val asyncBuffer = DiagnosticLogBuffer(
                maxEntries = 10,
                persistenceFile = tempFile,
                asyncPersist = true
            )
            for (i in 1..25) {
                asyncBuffer.info("REPO", "burst-$i", fixedNow.plusMillis(i.toLong()))
            }
            asyncBuffer.awaitPendingIo()

            val reloaded = DiagnosticLogBuffer(
                maxEntries = 10,
                persistenceFile = tempFile,
                asyncPersist = false
            )
            assertEquals(10, reloaded.size())
            assertEquals("burst-16", reloaded.getEntries().first().message)
            assertEquals("burst-25", reloaded.getEntries().last().message)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun testThreadSafetyUnderConcurrentWrites() {
        val buffer = DiagnosticLogBuffer(maxEntries = 200)
        val threads = 8
        val perThread = 40
        val pool = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(threads)

        try {
            for (t in 0 until threads) {
                pool.submit {
                    try {
                        for (i in 0 until perThread) {
                            buffer.info("T$t", "entry-$i", Instant.ofEpochMilli(fixedNow.toEpochMilli() + i))
                        }
                    } finally {
                        latch.countDown()
                    }
                }
            }
            latch.await()
            assertEquals(200, buffer.size())
            assertEquals(200, buffer.entriesFlow.value.size)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun testRepositoryLogsFallbackAndFailureTransitions() = runTest {
        val yasnoServer = MockWebServer()
        val backupServer = MockWebServer()
        yasnoServer.start()
        backupServer.start()

        try {
            val regionsJson = """
                [
                  {
                    "hasCities": true,
                    "dsos": [{ "id": 301, "name": "ДнЕМ" }],
                    "id": 3,
                    "value": "Дніпро"
                  }
                ]
            """.trimIndent()
            val presetOnlyBackupJson = """
                {
                  "schemaVersion": "1.0",
                  "status": { "ok": true, "code": "ok" },
                  "schedules": {
                    "4.2": {
                      "intervals": [
                        { "start": "2026-11-26T02:00:00+02:00", "end": "2026-11-26T09:00:00+02:00", "kind": "possible", "type": "possible", "origin": "preset" }
                      ]
                    }
                  }
                }
            """.trimIndent()

            yasnoServer.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                    "/regions" -> MockResponse().setResponseCode(200).setBody(regionsJson)
                    "/regions/3/dsos/301/planned-outages" -> MockResponse().setResponseCode(502)
                    else -> MockResponse().setResponseCode(404)
                }
            }
            backupServer.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                    "/data/dtek-dnem.json" -> MockResponse().setResponseCode(200).setBody(presetOnlyBackupJson)
                    "/ua-monitor/last-message.json" -> MockResponse().setResponseCode(503)
                    else -> MockResponse().setResponseCode(404)
                }
            }

            val yasnoBase = yasnoServer.url("/").toString().trimEnd('/')
            val repo = ScheduleRepository(
                primarySource = YasnoScheduleDataSource(
                    catalogCache = InMemoryYasnoRegionCatalogCache(),
                    regionsUrl = "$yasnoBase/regions",
                    plannedOutagesUrlTemplate = "$yasnoBase/regions/{region_id}/dsos/{dso_id}/planned-outages"
                ),
                backupSource = MrKaktuzScheduleDataSource(
                    baseUrl = backupServer.url("/data/").toString(),
                    allowLegacyPrimaryFallback = false
                ),
                localCache = InMemoryScheduleCache(),
                uaMonitorSource = UaMonitorScheduleDataSource(),
                logger = {}
            )

            val region = RegionSource(
                id = "dnipropetrovska-oblast",
                name = "Дніпропетровська область",
                nameEn = "Dnipropetrovsk Region",
                primaryUrl = backupServer.url("/ua-monitor/last-message.json").toString(),
                backupUrl = null,
                format = "svitlo",
                queues = listOf("4.2")
            )

            val result = repo.fetchSchedule(region, "4.2", now = fixedNow, mode = DataSourceMode.AUTO)
            assertTrue(result.isFailure)

            val entries = DiagnosticLogStore.getEntries()
            assertFalse(entries.isEmpty())
            assertTrue(entries.any { it.tag == "REPO" && it.message.contains("mode=auto") && it.message.contains("dnipropetrovska-oblast") })
            assertTrue(entries.any { it.tag == "YASNO" && it.level == DiagnosticLevel.ERROR && it.message.contains("HTTP 502") })
            assertTrue(entries.any { it.tag == "PARSER" && it.level == DiagnosticLevel.WARN && it.message.contains("preset") })
            assertTrue(entries.any { it.tag == "BACKUP" && it.level == DiagnosticLevel.WARN && it.message.contains("4.2") })
            assertTrue(entries.any { it.tag == "UA_MONITOR" && it.level == DiagnosticLevel.ERROR && it.message.contains("HTTP 503") })
            assertTrue(entries.any { it.tag == "REPO" && it.level == DiagnosticLevel.ERROR && it.message.contains("cache: empty") })
        } finally {
            yasnoServer.shutdown()
            backupServer.shutdown()
        }
    }
}
