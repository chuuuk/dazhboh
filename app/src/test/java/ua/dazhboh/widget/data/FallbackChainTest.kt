package ua.dazhboh.widget.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ua.dazhboh.widget.data.logic.ScheduleCacheHelper
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.logic.UiStateMapper
import ua.dazhboh.widget.data.logic.UiStrings
import ua.dazhboh.widget.data.model.DataSourceMode
import ua.dazhboh.widget.data.model.NextInfo
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.RegionSource
import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.model.ScheduleSource
import ua.dazhboh.widget.data.model.State
import ua.dazhboh.widget.data.network.FetchedSchedule
import ua.dazhboh.widget.data.network.InMemoryScheduleCache
import ua.dazhboh.widget.data.network.InMemoryYasnoRegionCatalogCache
import ua.dazhboh.widget.data.network.MrKaktuzScheduleDataSource
import ua.dazhboh.widget.data.network.ScheduleDataSource
import ua.dazhboh.widget.data.network.ScheduleRepository
import ua.dazhboh.widget.data.network.SettingsSnapshotScheduleCache
import ua.dazhboh.widget.data.network.UaMonitorScheduleDataSource
import ua.dazhboh.widget.data.network.YasnoScheduleDataSource
import ua.dazhboh.widget.data.parser.ScheduleParser
import ua.dazhboh.widget.data.prefs.AppSettings
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class FallbackChainTest {

    private lateinit var yasnoServer: MockWebServer
    private lateinit var mrKaktuzServer: MockWebServer

    private val fixedNow = ZonedDateTime.of(2026, 11, 26, 14, 5, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

    private val kyivRegion = RegionSource(
        id = "kyiv",
        name = "Київ",
        nameEn = "Kyiv",
        primaryUrl = "",
        backupUrl = null,
        format = "svitlo",
        queues = listOf("1.1", "2.1")
    )

    private val kyivOblastRegion = RegionSource(
        id = "kiivska-oblast",
        name = "Київська область",
        nameEn = "Kyiv Region",
        primaryUrl = "",
        backupUrl = null,
        format = "svitlo",
        queues = listOf("1.1", "4.2")
    )

    private val yasnoRegionsJson = """
        [
          {
            "hasCities": false,
            "dsos": [
              { "id": 902, "name": "ТОВ «ДТЕК КИЇВСЬКІ ЕЛЕКТРОМЕРЕЖІ»" }
            ],
            "id": 25,
            "value": "Київ"
          },
          {
            "hasCities": true,
            "dsos": [
              { "id": 301, "name": "ДнЕМ" },
              { "id": 303, "name": "ЦЕК" }
            ],
            "id": 3,
            "value": "Дніпро"
          }
        ]
    """.trimIndent()

    private val yasnoPlannedAppliesJson = """
        {
          "1.1": {
            "today": {
              "slots": [
                { "start": 0, "end": 480, "type": "NotPlanned" },
                { "start": 480, "end": 750, "type": "Definite" },
                { "start": 750, "end": 1440, "type": "NotPlanned" }
              ],
              "date": "2026-11-26T00:00:00+02:00",
              "status": "ScheduleApplies"
            },
            "tomorrow": {
              "slots": [],
              "date": "2026-11-27T00:00:00+02:00",
              "status": "WaitingForSchedule"
            }
          }
        }
    """.trimIndent()

    private val yasnoEmergencyJson = """
        {
          "1.1": {
            "today": {
              "slots": [],
              "date": "2026-11-26T00:00:00+02:00",
              "status": "EmergencyShutdowns"
            },
            "tomorrow": {
              "slots": [],
              "date": "2026-11-27T00:00:00+02:00",
              "status": "WaitingForSchedule"
            }
          }
        }
    """.trimIndent()

    private val yasnoAllWaitingJson = """
        {
          "1.1": {
            "today": {
              "slots": [],
              "date": "2026-11-26T00:00:00+02:00",
              "status": "WaitingForSchedule"
            },
            "tomorrow": {
              "slots": [],
              "date": "2026-11-27T00:00:00+02:00",
              "status": "WaitingForSchedule"
            }
          }
        }
    """.trimIndent()

    private val mrKaktuzJson = """
        {
          "schemaVersion": "1.0",
          "source": {
            "id": "dtek-krem",
            "name": "ДТЕК Київські регіональні електромережі",
            "region": "Київська область"
          },
          "updatedAt": "2026-11-26T00:53:46+02:00",
          "status": {
            "ok": true,
            "code": "ok",
            "message": null
          },
          "groups": ["1.1", "4.2"],
          "schedules": {
            "1.1": {
              "group": "1",
              "subgroup": "1",
              "name": "Черга 1.1",
              "intervals": [
                {
                  "start": "2026-11-26T10:00:00+02:00",
                  "end": "2026-11-26T14:30:00+02:00",
                  "kind": "off",
                  "type": "planned",
                  "origin": "fact"
                },
                {
                  "start": "2026-11-27T00:00:00+02:00",
                  "end": "2026-11-27T04:00:00+02:00",
                  "kind": "possible",
                  "type": "possible",
                  "origin": "preset"
                }
              ]
            }
          }
        }
    """.trimIndent()

    @Before
    fun setUp() {
        yasnoServer = MockWebServer()
        mrKaktuzServer = MockWebServer()
        yasnoServer.start()
        mrKaktuzServer.start()
    }

    @After
    fun tearDown() {
        yasnoServer.shutdown()
        mrKaktuzServer.shutdown()
    }

    private fun buildRepository(
        catalogCache: InMemoryYasnoRegionCatalogCache = InMemoryYasnoRegionCatalogCache(),
        localCache: InMemoryScheduleCache = InMemoryScheduleCache(),
        includeUaMonitor: Boolean = true
    ): ScheduleRepository {
        val yasnoBase = yasnoServer.url("/").toString().trimEnd('/')
        val yasnoSource = YasnoScheduleDataSource(
            catalogCache = catalogCache,
            regionsUrl = "$yasnoBase/regions",
            plannedOutagesUrlTemplate = "$yasnoBase/regions/{region_id}/dsos/{dso_id}/planned-outages"
        )
        val mrKaktuzSource = MrKaktuzScheduleDataSource(
            baseUrl = mrKaktuzServer.url("/data/").toString(),
            allowLegacyPrimaryFallback = false
        )
        return ScheduleRepository(
            primarySource = yasnoSource,
            backupSource = mrKaktuzSource,
            localCache = localCache,
            uaMonitorSource = if (includeUaMonitor) UaMonitorScheduleDataSource() else null,
            logger = {}
        )
    }

    @Test
    fun testYasnoSuccessCachesCatalogAndMapsScheduleApplies() = runTest {
        var regionsRequests = 0
        var outagesRequests = 0
        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/regions" -> {
                        regionsRequests++
                        MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                    }
                    "/regions/25/dsos/902/planned-outages" -> {
                        outagesRequests++
                        MockResponse().setResponseCode(200).setBody(yasnoPlannedAppliesJson)
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val catalogCache = InMemoryYasnoRegionCatalogCache()
        val localCache = InMemoryScheduleCache()
        val repo = buildRepository(catalogCache = catalogCache, localCache = localCache)

        val first = repo.fetchSchedule(kyivRegion, "1.1", now = fixedNow)
        assertTrue(first.isSuccess)
        val fetched = first.getOrThrow()
        assertEquals(ScheduleSource.YASNO, fetched.source)
        assertEquals("YASNO", fetched.bundle.sourceName)
        assertFalse(fetched.bundle.isEmergency)
        assertNotNull(fetched.bundle.today)
        assertNull("WaitingForSchedule tomorrow must remain null", fetched.bundle.tomorrow)
        assertEquals(PowerState.ON, fetched.bundle.today?.slots?.get(LocalTime.of(7, 30)))
        assertEquals(PowerState.OFF, fetched.bundle.today?.slots?.get(LocalTime.of(8, 0)))
        assertEquals(PowerState.OFF, fetched.bundle.today?.slots?.get(LocalTime.of(12, 0)))
        assertEquals(PowerState.ON, fetched.bundle.today?.slots?.get(LocalTime.of(12, 30)))
        assertEquals(1, regionsRequests)
        assertEquals(1, outagesRequests)
        assertEquals(0, mrKaktuzServer.requestCount)

        // Second fetch 1 hour later must reuse cached catalog without calling /regions again
        val second = repo.fetchSchedule(kyivRegion, "1.1", now = fixedNow.plusSeconds(3600))
        assertTrue(second.isSuccess)
        assertEquals("Catalog should be cached for 24h", 1, regionsRequests)
        assertEquals(2, outagesRequests)
    }

    @Test
    fun testYasnoEmergencyShutdownsWithEmptySlotsFailsOverInsteadOfReturningEmptySchedule() = runTest {
        // Parser still preserves emergency flag directly when parsed standalone
        val parsedEmergencyOnly = ScheduleParser.parseYasnoJson(yasnoEmergencyJson, "1.1", fixedNow)
        assertTrue(parsedEmergencyOnly.isEmergency)
        assertFalse(parsedEmergencyOnly.hasScheduleData())
        val uiState = UiStateMapper.mapToUiState(parsedEmergencyOnly, emergency = true, now = fixedNow)
        assertEquals(State.EMERGENCY, uiState.kind)
        assertEquals("YASNO", uiState.sourceName)

        // In repository AUTO mode, empty slots on YASNO must fail over to Backup (mrkaktuz)
        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                "/regions/25/dsos/902/planned-outages" -> MockResponse().setResponseCode(200).setBody(yasnoEmergencyJson)
                else -> MockResponse().setResponseCode(404)
            }
        }
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/data/dtek-kem.json" -> MockResponse().setResponseCode(200).setBody(mrKaktuzJson)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val repo = buildRepository()
        val result = repo.fetchSchedule(kyivRegion, "1.1", now = fixedNow, mode = DataSourceMode.AUTO)
        assertTrue(result.isSuccess)
        val fetched = result.getOrThrow()
        assertEquals(ScheduleSource.BACKUP, fetched.source)
        assertTrue(fetched.bundle.hasScheduleData())
    }

    @Test
    fun testUnsupportedRegionSkipsYasnoWithoutHttpCallsAndFallsBackToMrKaktuz() = runTest {
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/data/dtek-krem.json" -> MockResponse().setResponseCode(200).setBody(mrKaktuzJson)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val localCache = InMemoryScheduleCache()
        val repo = buildRepository(localCache = localCache)

        val result = repo.fetchSchedule(kyivOblastRegion, "1.1", now = fixedNow)
        assertTrue(result.isSuccess)
        assertEquals("YASNO must not receive any HTTP request for unsupported region", 0, yasnoServer.requestCount)
        assertEquals(1, mrKaktuzServer.requestCount)

        val fetched = result.getOrThrow()
        assertEquals(ScheduleSource.BACKUP, fetched.source)
        assertEquals("mrkaktuz", fetched.sourceFormat)
        assertEquals("Резерв", fetched.bundle.sourceName)
        assertNotNull(fetched.bundle.today)
        assertEquals(LocalDate.of(2026, 11, 26), fetched.bundle.today?.date)
        assertEquals(PowerState.OFF, fetched.bundle.today?.slots?.get(LocalTime.of(10, 0)))
        assertEquals(PowerState.OFF, fetched.bundle.today?.slots?.get(LocalTime.of(14, 0)))
        assertEquals(PowerState.ON, fetched.bundle.today?.slots?.get(LocalTime.of(14, 30)))
        assertNull("Preset-only tomorrow intervals must not mark tomorrow as formed", fetched.bundle.tomorrow)

        // Verify persisted into local cache
        val cachedEntry = localCache.read(kyivOblastRegion.id, "1.1", fixedNow)
        assertNotNull(cachedEntry)
    }

    @Test
    fun testYasnoServerErrorFallsBackToMrKaktuz() = runTest {
        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                else -> MockResponse().setResponseCode(500)
            }
        }
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/data/dtek-kem.json" -> MockResponse().setResponseCode(200).setBody(mrKaktuzJson)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val repo = buildRepository()
        val result = repo.fetchSchedule(kyivRegion, "1.1", now = fixedNow)
        assertTrue(result.isSuccess)
        assertEquals(ScheduleSource.BACKUP, result.getOrThrow().source)
        assertEquals("Резерв", result.getOrThrow().bundle.sourceName)
    }

    @Test
    fun testYasnoEmptyPendingScheduleFallsBackToMrKaktuz() = runTest {
        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                "/regions/25/dsos/902/planned-outages" -> MockResponse().setResponseCode(200).setBody(yasnoAllWaitingJson)
                else -> MockResponse().setResponseCode(404)
            }
        }
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/data/dtek-kem.json" -> MockResponse().setResponseCode(200).setBody(mrKaktuzJson)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val repo = buildRepository()
        val result = repo.fetchSchedule(kyivRegion, "1.1", now = fixedNow)
        assertTrue(result.isSuccess)
        assertEquals(ScheduleSource.BACKUP, result.getOrThrow().source)
    }

    @Test
    fun testOfflineFallsBackToLocalCacheWithOriginalTimestamp() = runTest {
        // Step 1: Online fetch populates cache at 14:05
        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                "/regions/25/dsos/902/planned-outages" -> MockResponse().setResponseCode(200).setBody(yasnoPlannedAppliesJson)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val localCache = InMemoryScheduleCache()
        val repo = buildRepository(localCache = localCache)
        val online = repo.fetchSchedule(kyivRegion, "1.1", now = fixedNow)
        assertTrue(online.isSuccess)
        assertEquals(ScheduleSource.YASNO, online.getOrThrow().source)

        // Step 2: Both network sources fail at 15:20 -> falls back to Source 3 (Cache)
        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setResponseCode(503)
        }
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setResponseCode(503)
        }

        val offlineNow = ZonedDateTime.of(2026, 11, 26, 15, 20, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val offline = repo.fetchSchedule(kyivRegion, "1.1", now = offlineNow)
        assertTrue(offline.isSuccess)
        val cached = offline.getOrThrow()
        assertEquals(ScheduleSource.CACHE, cached.source)
        assertEquals("Кеш", cached.bundle.sourceName)
        assertEquals(fixedNow.toEpochMilli(), cached.bundle.lastUpdatedEpochMs)

        // UI state shows localized source name and stored 14:05 timestamp
        val ukUi = UiStateMapper.mapToUiState(cached.bundle, emergency = false, now = offlineNow, strings = UiStrings.UK)
        val enUi = UiStateMapper.mapToUiState(cached.bundle, emergency = false, now = offlineNow, strings = UiStrings.EN)
        assertEquals("Кеш", ukUi.sourceName)
        assertEquals("Cache", enUi.sourceName)
        assertEquals("14:05", ukUi.updatedAt)
        assertEquals("14:05", enUi.updatedAt)
    }

    @Test
    fun testOfflineWithEmptyCachePropagatesFailure() = runTest {
        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setResponseCode(503)
        }
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setResponseCode(503)
        }

        val repo = buildRepository(localCache = InMemoryScheduleCache())
        val result = repo.fetchSchedule(kyivRegion, "1.1", now = fixedNow)
        assertTrue(result.isFailure)
    }

    @Test
    fun testLocalizedSourceLabelsInUiStateMapper() {
        val backupBundle = ScheduleParser.parseMrKaktuzJson(mrKaktuzJson, "1.1", fixedNow)
        val ukBackup = UiStateMapper.mapToUiState(backupBundle, emergency = false, now = fixedNow, strings = UiStrings.UK)
        val enBackup = UiStateMapper.mapToUiState(backupBundle, emergency = false, now = fixedNow, strings = UiStrings.EN)
        assertEquals("Резерв", ukBackup.sourceName)
        assertEquals("Backup", enBackup.sourceName)

        val yasnoBundle = ScheduleParser.parseYasnoJson(yasnoPlannedAppliesJson, "1.1", fixedNow)
        val ukYasno = UiStateMapper.mapToUiState(yasnoBundle, emergency = false, now = fixedNow, strings = UiStrings.UK)
        val enYasno = UiStateMapper.mapToUiState(yasnoBundle, emergency = false, now = fixedNow, strings = UiStrings.EN)
        assertEquals("YASNO", ukYasno.sourceName)
        assertEquals("YASNO", enYasno.sourceName)
    }

    @Test
    fun testDnipropetrovskaOblastNeverSubstitutesCek303AndFallsBackToBackupOrCache() = runTest {
        val dniproOblastRegion = RegionSource(
            id = "dnipropetrovska-oblast",
            name = "Дніпропетровська область",
            nameEn = "Dnipropetrovsk Region",
            primaryUrl = "",
            backupUrl = null,
            format = "svitlo",
            queues = listOf("1.1", "4.1", "4.2", "7.1")
        )

        // Primary DSO catalog target must strictly map to ДТЕК ДнЕМ (region 3, dso 301)
        val catalog = YasnoScheduleDataSource.parseRegionsCatalog(yasnoRegionsJson)
        assertEquals(3, catalog["dnipropetrovska-oblast"]?.regionId)
        assertEquals(301, catalog["dnipropetrovska-oblast"]?.dsoId)
        assertEquals(303, catalog["dnipro-cek"]?.dsoId)

        val dnem301Json = """
            {
              "7.1": {
                "today": {
                  "slots": [
                    { "start": 0, "end": 300, "type": "NotPlanned" },
                    { "start": 300, "end": 480, "type": "Definite" },
                    { "start": 480, "end": 780, "type": "NotPlanned" },
                    { "start": 780, "end": 1200, "type": "Definite" },
                    { "start": 1200, "end": 1320, "type": "NotPlanned" },
                    { "start": 1320, "end": 1440, "type": "Definite" }
                  ],
                  "date": "2026-11-26T00:00:00+02:00",
                  "status": "ScheduleApplies"
                },
                "tomorrow": {
                  "slots": [{ "start": 0, "end": 1440, "type": "NotPlanned" }],
                  "date": "2026-11-27T00:00:00+02:00",
                  "status": "WaitingForSchedule"
                }
              }
            }
        """.trimIndent()

        val cek303Json = """
            {
              "4.2": {
                "today": {
                  "slots": [
                    { "start": 0, "end": 120, "type": "NotPlanned" },
                    { "start": 120, "end": 540, "type": "Definite" },
                    { "start": 540, "end": 750, "type": "NotPlanned" },
                    { "start": 750, "end": 1170, "type": "Definite" },
                    { "start": 1170, "end": 1380, "type": "NotPlanned" },
                    { "start": 1380, "end": 1440, "type": "Definite" }
                  ],
                  "date": "2026-11-26T00:00:00+02:00",
                  "status": "ScheduleApplies"
                }
              }
            }
        """.trimIndent()

        val dtekDnemBackupJson = """
            {
              "schemaVersion": "1.0",
              "source": {
                "id": "dtek-dnem",
                "name": "ДТЕК Дніпровські електромережі",
                "region": "Дніпропетровська область"
              },
              "updatedAt": "2026-11-26T13:37:14+02:00",
              "status": { "ok": true, "code": "ok", "message": null },
              "groups": ["4.2", "7.1"],
              "schedules": {
                "4.2": {
                  "group": "4",
                  "subgroup": "2",
                  "name": "Черга 4.2",
                  "intervals": [
                    { "start": "2026-11-26T05:00:00+02:00", "end": "2026-11-26T08:00:00+02:00", "kind": "off", "type": "planned", "origin": "fact" },
                    { "start": "2026-11-26T13:00:00+02:00", "end": "2026-11-26T20:00:00+02:00", "kind": "off", "type": "planned", "origin": "fact" }
                  ]
                }
              }
            }
        """.trimIndent()

        var dso301Hits = 0
        var dso303Hits = 0
        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                "/regions/3/dsos/301/planned-outages" -> {
                    dso301Hits++
                    MockResponse().setResponseCode(200).setBody(dnem301Json)
                }
                "/regions/3/dsos/303/planned-outages" -> {
                    dso303Hits++
                    MockResponse().setResponseCode(200).setBody(cek303Json)
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/data/dtek-dnem.json" -> MockResponse().setResponseCode(200).setBody(dtekDnemBackupJson)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val at1608 = ZonedDateTime.of(2026, 11, 26, 16, 8, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val localCache = InMemoryScheduleCache()
        val repo = buildRepository(localCache = localCache)

        // 1. Queue 7.1 is present in primary DSO 301 -> succeeds via YASNO with 0 calls to 303 or mrkaktuz
        val res71 = repo.fetchSchedule(dniproOblastRegion, "7.1", now = at1608)
        assertTrue(res71.isSuccess)
        assertEquals(ScheduleSource.YASNO, res71.getOrThrow().source)
        assertEquals(1, dso301Hits)
        assertEquals(0, dso303Hits)
        assertEquals(0, mrKaktuzServer.requestCount)
        assertEquals(PowerState.OFF, res71.getOrThrow().bundle.today?.slots?.get(LocalTime.of(13, 0)))
        assertEquals(PowerState.ON, res71.getOrThrow().bundle.today?.slots?.get(LocalTime.of(20, 0)))

        // 2. Queue 4.2 is absent from primary DSO 301 -> MUST NOT query DSO 303 (TSEK); falls back to mrkaktuz
        val res42 = repo.fetchSchedule(dniproOblastRegion, "4.2", now = at1608)
        assertTrue(res42.isSuccess)
        val fetched42 = res42.getOrThrow()
        assertEquals(ScheduleSource.BACKUP, fetched42.source)
        assertEquals("mrkaktuz", fetched42.sourceFormat)
        assertEquals("Must never silently substitute DSO 303 (TSEK) for DSO 301 (DTEK)", 0, dso303Hits)
        assertEquals(2, dso301Hits)
        assertEquals(1, mrKaktuzServer.requestCount)
        assertEquals(PowerState.OFF, fetched42.bundle.today?.slots?.get(LocalTime.of(16, 0)))
        assertEquals(PowerState.ON, fetched42.bundle.today?.slots?.get(LocalTime.of(20, 0)))

        // 3. If mrkaktuz also becomes unavailable -> falls back to Local Cache (still never querying DSO 303)
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setResponseCode(503)
        }
        val cachedRes42 = repo.fetchSchedule(dniproOblastRegion, "4.2", now = at1608.plusSeconds(600))
        assertTrue(cachedRes42.isSuccess)
        assertEquals(ScheduleSource.CACHE, cachedRes42.getOrThrow().source)
        assertEquals(0, dso303Hits)
    }

    @Test
    fun testYasnoDniproEmergencyWithIntervalsPreservesScheduleAndMapsFullUiState() = runTest {
        val dniproOblastRegion = RegionSource(
            id = "dnipropetrovska-oblast",
            name = "Дніпропетровська область",
            nameEn = "Dnipropetrovsk Region",
            primaryUrl = "",
            backupUrl = null,
            format = "svitlo",
            queues = listOf("4.2")
        )

        val yasnoDniproEmergencyWithSlots = """
            {
              "4.2": {
                "today": {
                  "slots": [
                    { "start": 0, "end": 780, "type": "NotPlanned" },
                    { "start": 780, "end": 1200, "type": "Definite" },
                    { "start": 1200, "end": 1320, "type": "NotPlanned" },
                    { "start": 1320, "end": 1440, "type": "Definite" }
                  ],
                  "date": "2026-11-26T00:00:00+02:00",
                  "status": "EmergencyShutdowns"
                },
                "tomorrow": {
                  "slots": [],
                  "date": "2026-11-27T00:00:00+02:00",
                  "status": "WaitingForSchedule"
                }
              }
            }
        """.trimIndent()

        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                "/regions/3/dsos/301/planned-outages" -> MockResponse().setResponseCode(200).setBody(yasnoDniproEmergencyWithSlots)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val at1544 = ZonedDateTime.of(2026, 11, 26, 15, 44, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val repo = buildRepository()
        val result = repo.fetchSchedule(dniproOblastRegion, "4.2", now = at1544)
        assertTrue(result.isSuccess)
        val fetched = result.getOrThrow()
        assertEquals(ScheduleSource.YASNO, fetched.source)
        assertTrue(fetched.bundle.isEmergency)
        assertTrue(fetched.bundle.hasScheduleData())

        val uiState = UiStateMapper.mapToUiState(
            schedule = fetched.bundle,
            emergency = fetched.bundle.isEmergency,
            now = at1544,
            strings = UiStrings.UK
        )
        assertEquals(State.EMERGENCY, uiState.kind)
        assertEquals("YASNO", uiState.sourceName)
        assertNotNull("Known current interval must render during emergency", uiState.current)
        assertEquals("13:00–20:00", uiState.current?.formatRange())
        assertEquals(PowerState.OFF, uiState.current?.state)
        assertTrue(uiState.next is NextInfo.Interval)
        assertEquals("20:00–22:00", (uiState.next as NextInfo.Interval).formatRange())
        assertEquals(4, uiState.dayStrip.size)
        assertFalse("todayLine must not show no-schedule fallback when slots exist", uiState.todayLine.contains("Графіка ще немає"))
        assertTrue(uiState.todayLine.contains("13:00–20:00"))
    }

    @Test
    fun testMrKaktuzPresetOnlyDelegatesToPrimaryUrlInsteadOfServingStalePreset() = runTest {
        val legacyPrimaryUrl = mrKaktuzServer.url("/legacy/last-message.json").toString()
        val dniproOblastRegion = RegionSource(
            id = "dnipropetrovska-oblast",
            name = "Дніпропетровська область",
            nameEn = "Dnipropetrovsk Region",
            primaryUrl = legacyPrimaryUrl,
            backupUrl = null,
            format = "svitlo",
            queues = listOf("1.1", "1.2", "2.1", "2.2", "3.1", "3.2", "4.1", "4.2", "5.1", "5.2", "6.1", "6.2")
        )

        val dtekDnemPresetOnlyJson = """
            {
              "schemaVersion": "1.0",
              "source": {
                "id": "dtek-dnem",
                "name": "ДТЕК Дніпровські електромережі",
                "region": "Дніпропетровська область"
              },
              "updatedAt": "2026-11-26T13:37:14+02:00",
              "status": { "ok": true, "code": "ok", "message": null },
              "groups": ["4.2"],
              "schedules": {
                "4.2": {
                  "group": "4",
                  "subgroup": "2",
                  "name": "Черга 4.2",
                  "intervals": [
                    { "start": "2026-11-26T02:00:00+02:00", "end": "2026-11-26T09:00:00+02:00", "kind": "possible", "type": "possible", "origin": "preset" },
                    { "start": "2026-11-26T12:30:00+02:00", "end": "2026-11-26T19:30:00+02:00", "kind": "possible", "type": "possible", "origin": "preset" },
                    { "start": "2026-11-26T23:00:00+02:00", "end": "2026-11-27T06:00:00+02:00", "kind": "possible", "type": "possible", "origin": "preset" }
                  ]
                }
              }
            }
        """.trimIndent()

        // Build real primaryUrl (svitlo/last-message.json) slots: 05:00-08:00 OFF, 13:00-20:00 OFF, 22:00-24:00 OFF
        val slotsJson = (0 until 48).joinToString(",") { i ->
            val h = i / 2
            val m = if (i % 2 == 0) 0 else 30
            val off = (i in 10..15) || (i in 26..39) || (i in 44..47)
            "\"%02d:%02d\": %d".format(h, m, if (off) 2 else 1)
        }
        val legacyPrimaryJson = """
            {
              "regions": [
                {
                  "cpu": "dnipropetrovska-oblast",
                  "emergency": false,
                  "schedule": {
                    "4.2": {
                      "2026-11-26": { $slotsJson }
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                // Primary DSO 301 has no 4.2 key
                "/regions/3/dsos/301/planned-outages" -> MockResponse().setResponseCode(200).setBody("{}")
                else -> MockResponse().setResponseCode(404)
            }
        }
        var mrKaktuzHits = 0
        var legacyPrimaryHits = 0
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/data/dtek-dnem.json" -> {
                    mrKaktuzHits++
                    MockResponse().setResponseCode(200).setBody(dtekDnemPresetOnlyJson)
                }
                "/legacy/last-message.json" -> {
                    legacyPrimaryHits++
                    MockResponse().setResponseCode(200).setBody(legacyPrimaryJson)
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val at1608 = ZonedDateTime.of(2026, 11, 26, 16, 8, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val repo = buildRepository(includeUaMonitor = true)
        val result = repo.fetchSchedule(dniproOblastRegion, "4.2", now = at1608, mode = DataSourceMode.AUTO)
        assertTrue(result.isSuccess)
        val fetched = result.getOrThrow()
        // AUTO tries YASNO -> UA Monitor -> Backup; UA Monitor succeeds cleanly before Backup
        assertEquals(1, legacyPrimaryHits)
        assertEquals(0, mrKaktuzHits)
        assertEquals(ScheduleSource.UA_MONITOR, fetched.source)
        assertEquals("svitlo", fetched.sourceFormat)
        assertNotNull(fetched.bundle.today)

        val uiState = UiStateMapper.mapToUiState(fetched.bundle, emergency = false, now = at1608)
        assertEquals(State.OFF, uiState.kind)
        assertEquals("UA Monitor", uiState.sourceName)
        assertEquals("13:00–20:00", uiState.current?.formatRange())
        assertTrue(uiState.next is NextInfo.Interval)
        assertEquals("20:00–22:00", (uiState.next as NextInfo.Interval).formatRange())
    }

    @Test
    fun testAutoFailsOverYasnoToUaMonitorMissingQueueToBackupMrKaktuz() = runTest {
        val uaMonitorUrl = mrKaktuzServer.url("/ua-monitor/last-message.json").toString()
        val dniproOblastRegion = RegionSource(
            id = "dnipropetrovska-oblast",
            name = "Дніпропетровська область",
            nameEn = "Dnipropetrovsk Region",
            primaryUrl = uaMonitorUrl,
            backupUrl = null,
            format = "svitlo",
            queues = listOf("1.1", "4.1", "4.2")
        )

        // UA Monitor has emergency=true for dnipropetrovska-oblast, but queue 4.2 is MISSING!
        val uaMonitorMissingQueueJson = """
            {
              "regions": [
                {
                  "cpu": "dnipropetrovska-oblast",
                  "emergency": true,
                  "schedule": {
                    "7.1": { "2026-11-26": { "00:00": 1 } }
                  }
                }
              ]
            }
        """.trimIndent()

        val mrKaktuzFactJson = """
            {
              "schemaVersion": "1.0",
              "status": { "ok": true, "code": "ok" },
              "schedules": {
                "4.2": {
                  "group": "4",
                  "subgroup": "2",
                  "intervals": [
                    { "start": "2026-11-26T13:00:00+02:00", "end": "2026-11-26T20:00:00+02:00", "kind": "off", "type": "planned", "origin": "fact" }
                  ]
                }
              }
            }
        """.trimIndent()

        var yasnoHits = 0
        var uaMonitorHits = 0
        var mrKaktuzHits = 0
        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                "/regions/3/dsos/301/planned-outages" -> {
                    yasnoHits++
                    MockResponse().setResponseCode(200).setBody("{}") // missing queue 4.2
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/ua-monitor/last-message.json" -> {
                    uaMonitorHits++
                    MockResponse().setResponseCode(200).setBody(uaMonitorMissingQueueJson)
                }
                "/data/dtek-dnem.json" -> {
                    mrKaktuzHits++
                    MockResponse().setResponseCode(200).setBody(mrKaktuzFactJson)
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val repo = buildRepository(includeUaMonitor = true)
        val result = repo.fetchSchedule(dniproOblastRegion, "4.2", now = fixedNow, mode = DataSourceMode.AUTO)
        assertTrue("AUTO must fail over through YASNO -> UA Monitor (missing queue) -> Backup", result.isSuccess)
        val fetched = result.getOrThrow()
        assertEquals(1, yasnoHits)
        assertEquals(1, uaMonitorHits)
        assertEquals(1, mrKaktuzHits)
        assertEquals(ScheduleSource.BACKUP, fetched.source)
        assertTrue(fetched.bundle.hasScheduleData())
        assertEquals(PowerState.OFF, fetched.bundle.today?.slots?.get(LocalTime.of(14, 0)))
    }

    @Test
    fun testEmptyResponsesNeverOverwriteExistingValidCache() = runTest {
        val localCache = InMemoryScheduleCache()
        val repo = buildRepository(localCache = localCache, includeUaMonitor = true)

        // Step 1: Seed valid schedule into cache at 14:05
        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                "/regions/25/dsos/902/planned-outages" -> MockResponse().setResponseCode(200).setBody(yasnoPlannedAppliesJson)
                else -> MockResponse().setResponseCode(404)
            }
        }
        val online = repo.fetchSchedule(kyivRegion, "1.1", now = fixedNow, mode = DataSourceMode.AUTO)
        assertTrue(online.isSuccess)
        assertEquals(ScheduleSource.YASNO, online.getOrThrow().source)

        // Direct attempt to save an empty schedule into cache must be ignored
        val emptyFetched = FetchedSchedule(
            bundle = ScheduleBundle(today = null, tomorrow = null, isEmergency = true),
            rawJson = "{}",
            sourceFormat = "svitlo",
            source = ScheduleSource.UA_MONITOR
        )
        localCache.save(kyivRegion.id, "1.1", emptyFetched)
        val stillValid = localCache.read(kyivRegion.id, "1.1", fixedNow.plusSeconds(60))
        assertNotNull(stillValid)
        assertTrue("Valid cached schedule must survive empty save attempts", stillValid!!.bundle.hasScheduleData())

        // Step 2: Even if a custom source returns Result.success with empty intervals, Repository must
        // refuse it and fall back to the valid cached schedule instead of overwriting it.
        val emptyReturningSource = object : ScheduleDataSource {
            override val source: ScheduleSource = ScheduleSource.UA_MONITOR
            override suspend fun fetchSchedule(region: RegionSource, queue: String, now: java.time.Instant): Result<FetchedSchedule> =
                Result.success(emptyFetched)
        }
        val failingSource = object : ScheduleDataSource {
            override val source: ScheduleSource = ScheduleSource.YASNO
            override suspend fun fetchSchedule(region: RegionSource, queue: String, now: java.time.Instant): Result<FetchedSchedule> =
                Result.failure(IllegalStateException("missing queue"))
        }
        val guardedRepo = ScheduleRepository(
            primarySource = failingSource,
            backupSource = failingSource,
            localCache = localCache,
            uaMonitorSource = emptyReturningSource,
            logger = {}
        )
        val fallback = guardedRepo.fetchSchedule(kyivRegion, "1.1", now = fixedNow.plusSeconds(300), mode = DataSourceMode.AUTO)
        assertTrue(fallback.isSuccess)
        assertEquals(ScheduleSource.CACHE, fallback.getOrThrow().source)
        assertTrue(fallback.getOrThrow().bundle.hasScheduleData())
        assertEquals(fixedNow.toEpochMilli(), fallback.getOrThrow().bundle.lastUpdatedEpochMs)
    }

    @Test
    fun testResolvedFeedQueueRoutesAllSourcesWhilePreservingDisplayQueue() = runTest {
        val uaMonitorUrl = mrKaktuzServer.url("/ua-monitor/last-message.json").toString()
        val dniproRegion = RegionSource(
            id = "dnipropetrovska-oblast",
            name = "Дніпропетровська область",
            nameEn = "Dnipropetrovsk Region",
            primaryUrl = uaMonitorUrl,
            backupUrl = null,
            format = "svitlo",
            queues = listOf("1.1", "1.2", "2.1", "2.2", "3.1", "3.2", "4.1", "4.2", "5.1", "5.2", "6.1", "6.2")
        )

        val yasnoGroup81Json = """
            {
              "8.1": {
                "today": {
                  "slots": [
                    { "start": 0, "end": 780, "type": "NotPlanned" },
                    { "start": 780, "end": 1080, "type": "Definite" },
                    { "start": 1080, "end": 1440, "type": "NotPlanned" }
                  ],
                  "date": "2026-11-26T00:00:00+02:00",
                  "status": "ScheduleApplies"
                }
              }
            }
        """.trimIndent()
        val slots81 = (0 until 48).joinToString(",") { i ->
            val h = i / 2
            val m = if (i % 2 == 0) 0 else 30
            "\"%02d:%02d\": %d".format(h, m, if (i in 26..35) 2 else 1)
        }
        val uaMonitor81Json = """
            {
              "regions": [
                {
                  "cpu": "dnipropetrovska-oblast",
                  "emergency": false,
                  "schedule": { "8.1": { "2026-11-26": { $slots81 } } }
                }
              ]
            }
        """.trimIndent()
        val mrKaktuz81Json = """
            {
              "schemaVersion": "1.0",
              "status": { "ok": true, "code": "ok" },
              "schedules": {
                "8.1": {
                  "group": "8",
                  "subgroup": "1",
                  "intervals": [
                    { "start": "2026-11-26T13:00:00+02:00", "end": "2026-11-26T18:00:00+02:00", "kind": "off", "type": "planned", "origin": "fact" }
                  ]
                }
              }
            }
        """.trimIndent()

        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                "/regions/3/dsos/301/planned-outages" -> MockResponse().setResponseCode(200).setBody(yasnoGroup81Json)
                else -> MockResponse().setResponseCode(404)
            }
        }
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/ua-monitor/last-message.json" -> MockResponse().setResponseCode(200).setBody(uaMonitor81Json)
                "/data/dtek-dnem.json" -> MockResponse().setResponseCode(200).setBody(mrKaktuz81Json)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val settings = AppSettings(
            name = "Дім",
            regionId = dniproRegion.id,
            queue = "4.2",
            resolvedFeedQueue = "8.1",
            resolvedFeedSummary = "ДТЕК Дніпровські електромережі · група 8.1"
        )
        assertEquals("8.1", settings.effectiveFeedQueue)

        val repo = buildRepository(includeUaMonitor = true)

        // All 3 live sources resolve using settings.effectiveFeedQueue ("8.1")
        val yasnoRes = repo.fetchSchedule(dniproRegion, settings.effectiveFeedQueue, now = fixedNow, mode = DataSourceMode.YASNO)
        assertTrue(yasnoRes.isSuccess)
        assertEquals(ScheduleSource.YASNO, yasnoRes.getOrThrow().source)

        val uaMonitorRes = repo.fetchSchedule(dniproRegion, settings.effectiveFeedQueue, now = fixedNow, mode = DataSourceMode.UA_MONITOR)
        assertTrue(uaMonitorRes.isSuccess)
        assertEquals(ScheduleSource.UA_MONITOR, uaMonitorRes.getOrThrow().source)

        val backupRes = repo.fetchSchedule(dniproRegion, settings.effectiveFeedQueue, now = fixedNow, mode = DataSourceMode.BACKUP)
        assertTrue(backupRes.isSuccess)
        assertEquals(ScheduleSource.BACKUP, backupRes.getOrThrow().source)

        // Cache helper parses JSON using resolvedFeedQueue ("8.1") while displaying familiar queue ("4.2")
        val cachedSettings = settings.copy(
            cachedScheduleJson = yasnoGroup81Json,
            cachedSourceFormat = "yasno",
            cachedSourceName = "yasno",
            lastFetchTimestamp = fixedNow.toEpochMilli()
        )
        val uiState = ScheduleCacheHelper.buildUiState(cachedSettings, fixedNow, UiStrings.UK)
        assertEquals(State.OFF, uiState.kind)
        assertEquals("4.2", uiState.queueLabel)
        assertEquals("13:00–18:00", uiState.current?.formatRange())
    }

    @Test
    fun testDataSourceModeUaMonitorFetchesDirectlyAndFallsBackToCache() = runTest {
        val uaMonitorUrl = mrKaktuzServer.url("/ua-monitor/last-message.json").toString()
        val region = kyivRegion.copy(primaryUrl = uaMonitorUrl)

        val slotsJson = (0 until 48).joinToString(",") { i ->
            val h = i / 2
            val m = if (i % 2 == 0) 0 else 30
            val off = i in 24..31 // 12:00-16:00 OFF
            "\"%02d:%02d\": %d".format(h, m, if (off) 2 else 1)
        }
        val uaMonitorJson = """
            {
              "regions": [
                {
                  "cpu": "kyiv",
                  "emergency": false,
                  "schedule": {
                    "1.1": {
                      "2026-11-26": { $slotsJson }
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        var uaMonitorHits = 0
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/ua-monitor/last-message.json" -> {
                    uaMonitorHits++
                    MockResponse().setResponseCode(200).setBody(uaMonitorJson)
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val localCache = InMemoryScheduleCache()
        val repo = buildRepository(localCache = localCache, includeUaMonitor = true)

        val online = repo.fetchSchedule(region, "1.1", now = fixedNow, mode = DataSourceMode.UA_MONITOR)
        assertTrue(online.isSuccess)
        val fetched = online.getOrThrow()
        assertEquals(ScheduleSource.UA_MONITOR, fetched.source)
        assertEquals("UA Monitor", fetched.bundle.sourceName)
        assertEquals("svitlo", fetched.sourceFormat)
        assertEquals("UA_MONITOR mode must not call YASNO", 0, yasnoServer.requestCount)
        assertEquals(1, uaMonitorHits)

        val ukUi = UiStateMapper.mapToUiState(fetched.bundle, emergency = false, now = fixedNow, strings = UiStrings.UK)
        val enUi = UiStateMapper.mapToUiState(fetched.bundle, emergency = false, now = fixedNow, strings = UiStrings.EN)
        assertEquals("UA Monitor", ukUi.sourceName)
        assertEquals("UA Monitor", enUi.sourceName)

        // If UA Monitor fails later -> falls back to Local Cache preserving original timestamp
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setResponseCode(503)
        }
        val later = fixedNow.plusSeconds(1800)
        val offline = repo.fetchSchedule(region, "1.1", now = later, mode = DataSourceMode.UA_MONITOR)
        assertTrue(offline.isSuccess)
        val cached = offline.getOrThrow()
        assertEquals(ScheduleSource.CACHE, cached.source)
        assertEquals(fixedNow.toEpochMilli(), cached.bundle.lastUpdatedEpochMs)
        assertEquals(0, yasnoServer.requestCount)
    }

    @Test
    fun testDataSourceModeYasnoDirectSkipsBackupAndFallsBackToCache() = runTest {
        val localCache = InMemoryScheduleCache()
        val repo = buildRepository(localCache = localCache, includeUaMonitor = true)
        val region = kyivRegion.copy(primaryUrl = mrKaktuzServer.url("/ua-monitor/last-message.json").toString())

        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                "/regions/25/dsos/902/planned-outages" -> MockResponse().setResponseCode(200).setBody(yasnoPlannedAppliesJson)
                else -> MockResponse().setResponseCode(404)
            }
        }

        // Seed cache via direct YASNO fetch
        val first = repo.fetchSchedule(region, "1.1", now = fixedNow, mode = DataSourceMode.YASNO)
        assertTrue(first.isSuccess)
        assertEquals(ScheduleSource.YASNO, first.getOrThrow().source)
        assertEquals(0, mrKaktuzServer.requestCount)

        // Now YASNO fails -> direct YASNO mode must NOT call mrkaktuz or UA Monitor; falls back to Cache
        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setResponseCode(500)
        }
        val second = repo.fetchSchedule(region, "1.1", now = fixedNow.plusSeconds(600), mode = DataSourceMode.YASNO)
        assertTrue(second.isSuccess)
        assertEquals(ScheduleSource.CACHE, second.getOrThrow().source)
        assertEquals(fixedNow.toEpochMilli(), second.getOrThrow().bundle.lastUpdatedEpochMs)
        assertEquals("Direct YASNO mode must never query mrkaktuz or UA Monitor", 0, mrKaktuzServer.requestCount)
    }

    @Test
    fun testDataSourceModeBackupDirectQueriesMrKaktuzOnlyAndFallsBackToCache() = runTest {
        val uaMonitorUrl = mrKaktuzServer.url("/ua-monitor/last-message.json").toString()
        val region = kyivOblastRegion.copy(primaryUrl = uaMonitorUrl)

        var mrKaktuzHits = 0
        var uaMonitorHits = 0
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/data/dtek-krem.json" -> {
                    mrKaktuzHits++
                    MockResponse().setResponseCode(200).setBody(mrKaktuzJson)
                }
                "/ua-monitor/last-message.json" -> {
                    uaMonitorHits++
                    MockResponse().setResponseCode(200).setBody("{}")
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val localCache = InMemoryScheduleCache()
        val repo = buildRepository(localCache = localCache, includeUaMonitor = true)

        val first = repo.fetchSchedule(region, "1.1", now = fixedNow, mode = DataSourceMode.BACKUP)
        assertTrue(first.isSuccess)
        assertEquals(ScheduleSource.BACKUP, first.getOrThrow().source)
        assertEquals(1, mrKaktuzHits)
        assertEquals(0, uaMonitorHits)
        assertEquals(0, yasnoServer.requestCount)

        // When mrkaktuz fails in BACKUP mode -> falls back directly to Cache without calling UA Monitor
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setResponseCode(503)
        }
        val fallback = repo.fetchSchedule(region, "1.1", now = fixedNow.plusSeconds(600), mode = DataSourceMode.BACKUP)
        assertTrue(fallback.isSuccess)
        assertEquals(ScheduleSource.CACHE, fallback.getOrThrow().source)
        assertEquals(0, uaMonitorHits)
        assertEquals(0, yasnoServer.requestCount)
    }

    @Test
    fun testDataSourceModeCacheMakesZeroNetworkCallsAndPreservesTimestamp() = runTest {
        val localCache = InMemoryScheduleCache()
        val repo = buildRepository(localCache = localCache, includeUaMonitor = true)
        val region = kyivRegion.copy(primaryUrl = mrKaktuzServer.url("/ua-monitor/last-message.json").toString())

        // Empty cache in CACHE mode -> fails with 0 network calls
        val emptyResult = repo.fetchSchedule(region, "1.1", now = fixedNow, mode = DataSourceMode.CACHE)
        assertTrue(emptyResult.isFailure)
        assertEquals(0, yasnoServer.requestCount)
        assertEquals(0, mrKaktuzServer.requestCount)

        // Seed cache at 14:05 via YASNO
        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                "/regions/25/dsos/902/planned-outages" -> MockResponse().setResponseCode(200).setBody(yasnoPlannedAppliesJson)
                else -> MockResponse().setResponseCode(404)
            }
        }
        assertTrue(repo.fetchSchedule(region, "1.1", now = fixedNow, mode = DataSourceMode.YASNO).isSuccess)
        val yasnoCountAfterSeed = yasnoServer.requestCount
        val backupCountAfterSeed = mrKaktuzServer.requestCount

        // Fetch in CACHE mode at 16:30 -> 0 new network calls, preserves 14:05 lastUpdated
        val later = ZonedDateTime.of(2026, 11, 26, 16, 30, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val cachedResult = repo.fetchSchedule(region, "1.1", now = later, mode = DataSourceMode.CACHE)
        assertTrue(cachedResult.isSuccess)
        val fetched = cachedResult.getOrThrow()
        assertEquals(ScheduleSource.CACHE, fetched.source)
        assertEquals(fixedNow.toEpochMilli(), fetched.bundle.lastUpdatedEpochMs)
        assertEquals("CACHE mode must make zero YASNO requests", yasnoCountAfterSeed, yasnoServer.requestCount)
        assertEquals("CACHE mode must make zero Backup/UA Monitor requests", backupCountAfterSeed, mrKaktuzServer.requestCount)

        val ukUi = UiStateMapper.mapToUiState(fetched.bundle, emergency = false, now = later, strings = UiStrings.UK)
        val enUi = UiStateMapper.mapToUiState(fetched.bundle, emergency = false, now = later, strings = UiStrings.EN)
        assertEquals("Кеш", ukUi.sourceName)
        assertEquals("Cache", enUi.sourceName)
        assertEquals("14:05", ukUi.updatedAt)
        assertEquals("14:05", enUi.updatedAt)
    }

    @Test
    fun testSettingsSnapshotCacheAndWidgetStateUseResolvedFeedQueueWhilePreservingDisplayQueue() = runTest {
        val yasnoGroup81Json = """
            {
              "8.1": {
                "today": {
                  "slots": [
                    { "start": 0, "end": 780, "type": "NotPlanned" },
                    { "start": 780, "end": 1080, "type": "Definite" },
                    { "start": 1080, "end": 1440, "type": "NotPlanned" }
                  ],
                  "date": "2026-11-26T00:00:00+02:00",
                  "status": "ScheduleApplies"
                }
              }
            }
        """.trimIndent()

        val savedSettings = AppSettings(
            name = "Дім",
            regionId = "dnipropetrovska-oblast",
            queue = "4.2",
            resolvedFeedQueue = "8.1",
            resolvedFeedSummary = "ДТЕК Дніпровські електромережі · група 8.1",
            dataSourceMode = DataSourceMode.CACHE.key,
            cachedScheduleJson = yasnoGroup81Json,
            cachedSourceFormat = "yasno",
            cachedSourceName = "yasno",
            lastFetchTimestamp = fixedNow.toEpochMilli()
        )
        assertEquals("8.1", savedSettings.effectiveFeedQueue)

        val snapshotCache = SettingsSnapshotScheduleCache(settingsProvider = { savedSettings })
        val repo = ScheduleRepository(
            primarySource = YasnoScheduleDataSource(catalogCache = InMemoryYasnoRegionCatalogCache()),
            backupSource = MrKaktuzScheduleDataSource(allowLegacyPrimaryFallback = false),
            localCache = snapshotCache,
            uaMonitorSource = UaMonitorScheduleDataSource(),
            logger = {}
        )

        val dniproRegion = RegionSource(
            id = "dnipropetrovska-oblast",
            name = "Дніпропетровська область",
            nameEn = "Dnipropetrovsk Region",
            primaryUrl = "",
            backupUrl = null,
            format = "svitlo",
            queues = listOf("1.1", "4.2", "6.2")
        )

        // Background worker queries repository with settings.effectiveFeedQueue ("8.1") in CACHE mode
        val cachedFetch = repo.fetchSchedule(
            region = dniproRegion,
            queue = savedSettings.effectiveFeedQueue,
            now = fixedNow.plusSeconds(600),
            persistToCache = false,
            mode = DataSourceMode.CACHE
        )
        assertTrue(cachedFetch.isSuccess)
        assertEquals(ScheduleSource.CACHE, cachedFetch.getOrThrow().source)
        assertTrue(cachedFetch.getOrThrow().bundle.hasScheduleData())
        assertEquals(PowerState.OFF, cachedFetch.getOrThrow().bundle.today?.slots?.get(LocalTime.of(14, 0)))

        // Widget / dashboard buildUiState parses using resolvedFeedQueue ("8.1") while displaying "4.2"
        val widgetState = ScheduleCacheHelper.buildUiState(savedSettings, fixedNow, UiStrings.UK)
        assertEquals(State.OFF, widgetState.kind)
        assertEquals("4.2", widgetState.queueLabel)
        assertEquals("13:00–18:00", widgetState.current?.formatRange())

        // Without resolvedFeedQueue, effectiveFeedQueue falls back cleanly to display queue
        val standardSettings = savedSettings.copy(resolvedFeedQueue = "", resolvedFeedSummary = "")
        assertEquals("4.2", standardSettings.effectiveFeedQueue)
    }

    @Test
    fun testAddressFirstGroup81AndManualLvivSelectionRouteCleanly() = runTest {
        val yasnoGroup81Json = """
            {
              "8.1": {
                "today": {
                  "slots": [
                    { "start": 0, "end": 780, "type": "NotPlanned" },
                    { "start": 780, "end": 1080, "type": "Definite" },
                    { "start": 1080, "end": 1440, "type": "NotPlanned" }
                  ],
                  "date": "2026-11-26T00:00:00+02:00",
                  "status": "ScheduleApplies"
                }
              }
            }
        """.trimIndent()

        val lvivSlotsJson = (0 until 48).joinToString(",") { i ->
            val h = i / 2
            val m = if (i % 2 == 0) 0 else 30
            "\"%02d:%02d\": %d".format(h, m, if (i in 24..31) 2 else 1)
        }
        val lvivUaMonitorJson = """
            {
              "regions": [
                {
                  "cpu": "lvivska-oblast",
                  "emergency": false,
                  "schedule": { "2.1": { "2026-11-26": { $lvivSlotsJson } } }
                }
              ]
            }
        """.trimIndent()

        yasnoServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/regions" -> MockResponse().setResponseCode(200).setBody(yasnoRegionsJson)
                "/regions/3/dsos/301/planned-outages" -> MockResponse().setResponseCode(200).setBody(yasnoGroup81Json)
                else -> MockResponse().setResponseCode(404)
            }
        }
        mrKaktuzServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/ua-monitor/last-message.json" -> MockResponse().setResponseCode(200).setBody(lvivUaMonitorJson)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val repo = buildRepository(includeUaMonitor = true)

        // 1. Address-first resolved group (8.1, DTEK Dnipro Grids) uses 8.1 across fetch & widget UI
        val dniproRegion = RegionSource(
            id = "dnipropetrovska-oblast",
            name = "Дніпропетровська область",
            nameEn = "Dnipropetrovsk Region",
            primaryUrl = "",
            backupUrl = null,
            format = "svitlo",
            queues = listOf("1.1", "1.2", "2.1", "2.2", "3.1", "3.2", "4.1", "4.2", "5.1", "5.2", "6.1", "6.2")
        )
        val statusUk = ua.dazhboh.widget.data.network.YasnoAddressLookupClient.formatResolvedStatusText(
            queueKey = "8.1",
            dsoName = "ДТЕК Дніпровські електромережі",
            isEnglish = false
        )
        assertEquals("Група 8.1 · За адресою: ДТЕК Дніпровські електромережі, Yasno", statusUk)

        val addressSettings = AppSettings(
            name = "Дім",
            regionId = dniproRegion.id,
            queue = "8.1",
            resolvedFeedQueue = "8.1",
            resolvedFeedSummary = statusUk,
            dataSourceMode = DataSourceMode.YASNO.key
        )
        val addressFetch = repo.fetchSchedule(
            region = dniproRegion,
            queue = addressSettings.effectiveFeedQueue,
            now = fixedNow,
            mode = addressSettings.resolvedDataSourceMode
        )
        assertTrue(addressFetch.isSuccess)
        val fetched81 = addressFetch.getOrThrow()
        assertEquals(ScheduleSource.YASNO, fetched81.source)

        val addressUi = ScheduleCacheHelper.buildUiState(
            settings = addressSettings.copy(
                cachedScheduleJson = fetched81.rawJson,
                cachedSourceFormat = fetched81.sourceFormat,
                cachedSourceName = fetched81.source.key,
                lastFetchTimestamp = fixedNow.toEpochMilli()
            ),
            now = fixedNow,
            strings = UiStrings.UK
        )
        assertEquals(State.OFF, addressUi.kind)
        assertEquals("8.1", addressUi.queueLabel)
        assertEquals("13:00–18:00", addressUi.current?.formatRange())

        // 2. Manual region + queue selection (lvivska-oblast, 2.1, AUTO) skips YASNO (0 extra calls) and fetches cleanly
        val yasnoCountBeforeManual = yasnoServer.requestCount
        val lvivRegion = RegionSource(
            id = "lvivska-oblast",
            name = "Львівська область",
            nameEn = "Lviv Region",
            primaryUrl = mrKaktuzServer.url("/ua-monitor/last-message.json").toString(),
            backupUrl = null,
            format = "svitlo",
            queues = listOf("1.1", "1.2", "2.1", "2.2", "3.1", "3.2", "4.1", "4.2", "5.1", "5.2", "6.1", "6.2")
        )
        val manualSettings = AppSettings(
            name = "Дім",
            regionId = lvivRegion.id,
            queue = "2.1",
            resolvedFeedQueue = "",
            resolvedFeedSummary = "",
            dataSourceMode = DataSourceMode.AUTO.key
        )
        val manualFetch = repo.fetchSchedule(
            region = lvivRegion,
            queue = manualSettings.effectiveFeedQueue,
            now = fixedNow,
            mode = manualSettings.resolvedDataSourceMode
        )
        assertTrue(manualFetch.isSuccess)
        assertEquals("Non-Yasno manual region must make 0 YASNO calls", yasnoCountBeforeManual, yasnoServer.requestCount)
        val fetchedLviv = manualFetch.getOrThrow()
        assertEquals(ScheduleSource.UA_MONITOR, fetchedLviv.source)

        val manualUi = ScheduleCacheHelper.buildUiState(
            settings = manualSettings.copy(
                cachedScheduleJson = fetchedLviv.rawJson,
                cachedSourceFormat = fetchedLviv.sourceFormat,
                cachedSourceName = fetchedLviv.source.key,
                lastFetchTimestamp = fixedNow.toEpochMilli()
            ),
            now = fixedNow,
            strings = UiStrings.UK
        )
        assertEquals(State.OFF, manualUi.kind)
        assertEquals("2.1", manualUi.queueLabel)
        assertEquals("12:00–16:00", manualUi.current?.formatRange())
    }
}
