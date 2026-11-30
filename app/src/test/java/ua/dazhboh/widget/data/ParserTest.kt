package ua.dazhboh.widget.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.model.DataSourceMode
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.ScheduleSource
import ua.dazhboh.widget.data.network.YasnoAddressLookupClient
import ua.dazhboh.widget.data.parser.ScheduleParser
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class ParserTest {

    @Test
    fun testParsePrimaryJson() {
        val stream = javaClass.classLoader?.getResourceAsStream("last-message.json")
        assertNotNull("last-message.json must exist in resources", stream)
        val jsonText = stream!!.bufferedReader().readText()

        val fixedInstant = ZonedDateTime.of(2026, 11, 20, 12, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        // Kyivska oblast, queue 4.2
        val bundle = ScheduleParser.parsePrimaryJson(jsonText, "kiivska-oblast", "4.2", fixedInstant)
        assertNotNull(bundle.today)
        assertEquals(LocalDate.of(2026, 11, 20), bundle.today?.date)
        assertEquals(48, bundle.today?.slots?.size)
        assertFalse(bundle.isEmergency)
        assertEquals(ScheduleSource.UA_MONITOR, bundle.source)
        assertEquals("UA Monitor", bundle.sourceName)

        // Dnipropetrovska oblast has emergency: true
        val dniproBundle = ScheduleParser.parsePrimaryJson(jsonText, "dnipropetrovska-oblast", "4.2", fixedInstant)
        assertNotNull(dniproBundle.today)
        assertTrue(dniproBundle.isEmergency)
    }

    @Test
    fun testParseYasnoJson() {
        val stream = javaClass.classLoader?.getResourceAsStream("yasno_sample.json")
        assertNotNull(stream)
        val jsonText = stream!!.bufferedReader().readText()

        val fixedInstant = ZonedDateTime.of(2026, 11, 20, 10, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val bundle = ScheduleParser.parseYasnoJson(jsonText, "1.1", fixedInstant)
        assertNotNull(bundle.today)
        assertEquals(LocalDate.of(2026, 11, 20), bundle.today?.date)
        assertEquals(PowerState.ON, bundle.today?.slots?.get(LocalTime.of(0, 0)))
        assertEquals(PowerState.OFF, bundle.today?.slots?.get(LocalTime.of(6, 30)))
    }

    @Test
    fun testParseOblenergoJson() {
        val stream = javaClass.classLoader?.getResourceAsStream("cherkasy.json")
        assertNotNull(stream)
        val jsonText = stream!!.bufferedReader().readText()

        // Epoch 1770588000 corresponds to 2026-02-09 Kyiv time
        val fixedInstant = ZonedDateTime.of(2026, 2, 9, 10, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val bundle = ScheduleParser.parseOblenergoJson(jsonText, "1.1", fixedInstant, "Cherkasy")
        assertNotNull(bundle.today)
        assertEquals(LocalDate.of(2026, 2, 9), bundle.today?.date)
        // hour 1 = "no" -> 00:00 and 00:30 are OFF
        assertEquals(PowerState.OFF, bundle.today?.slots?.get(LocalTime.of(0, 0)))
        assertEquals(PowerState.OFF, bundle.today?.slots?.get(LocalTime.of(0, 30)))
    }

    @Test
    fun testUnexpectedJsonStructureDoesNotCrash() {
        val malformedJson = "{ \"unexpected\": 123 }"
        val bundle = ScheduleParser.parsePrimaryJson(malformedJson, "some-region", "1.1")
        assertTrue(bundle.isFormatChanged)
    }

    @Test
    fun testUnknownSlotValuesHandledAsUnknown() {
        val jsonWithUnknown = """
        {
          "regions": [
            {
              "cpu": "test-region",
              "emergency": false,
              "schedule": {
                "1.1": {
                  "2026-11-20": {
                    "00:00": 1,
                    "00:30": 99,
                    "01:00": 2
                  }
                }
              }
            }
          ]
        }
        """.trimIndent()

        val fixedInstant = ZonedDateTime.of(2026, 11, 20, 0, 15, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val bundle = ScheduleParser.parsePrimaryJson(jsonWithUnknown, "test-region", "1.1", fixedInstant)
        assertNotNull(bundle.today)
        assertEquals(PowerState.ON, bundle.today?.slots?.get(LocalTime.of(0, 0)))
        assertEquals(PowerState.UNKNOWN, bundle.today?.slots?.get(LocalTime.of(0, 30)))
        assertEquals(PowerState.OFF, bundle.today?.slots?.get(LocalTime.of(1, 0)))
    }

    @Test
    fun testSourcesJsonParsesAll18RegionsWithQueues() {
        val sourcesFile = java.io.File("src/main/assets/sources.json")
        assertTrue("sources.json must exist at ${sourcesFile.absolutePath}", sourcesFile.exists())
        val regions = RegionRepository.parseSources(sourcesFile.readText(Charsets.UTF_8))
        assertEquals(18, regions.size)
        assertTrue(regions.all { it.id.isNotBlank() && it.name.isNotBlank() && it.queues.isNotEmpty() })
        val kyiv = regions.find { it.id == "kyiv" }
        assertNotNull(kyiv)
        assertNotNull(kyiv?.backupUrl)
        val kyivOblast = regions.find { it.id == "kiivska-oblast" }
        assertEquals("Київська область", kyivOblast?.name)
        assertEquals(null, kyivOblast?.backupUrl)
        assertEquals(12, kyivOblast?.queues?.size)

        val expectedClassicQueues = listOf("1.1", "1.2", "2.1", "2.2", "3.1", "3.2", "4.1", "4.2", "5.1", "5.2", "6.1", "6.2")
        val dniproOblast = regions.find { it.id == "dnipropetrovska-oblast" }
        val dniproDnem = regions.find { it.id == "dnipro-dnem" }
        assertEquals(expectedClassicQueues, dniproOblast?.queues)
        assertEquals(expectedClassicQueues, dniproDnem?.queues)
    }

    @Test
    fun testParseYasnoDnipro42EmergencyWithSlotsPreservesIntervals() {
        val yasnoDniproEmergencyJson = """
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
                  "slots": [
                    { "start": 0, "end": 1440, "type": "NotPlanned" }
                  ],
                  "date": "2026-11-27T00:00:00+02:00",
                  "status": "WaitingForSchedule"
                },
                "updatedOn": "2026-11-26T13:40:00+00:00"
              }
            }
        """.trimIndent()

        val now = ZonedDateTime.of(2026, 11, 26, 15, 44, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val bundle = ScheduleParser.parseYasnoJson(yasnoDniproEmergencyJson, "4.2", now)

        assertTrue(bundle.isEmergency)
        assertTrue(bundle.hasScheduleData())
        assertNotNull("Intervals must be preserved alongside EmergencyShutdowns", bundle.today)
        assertEquals(48, bundle.today?.slots?.size)
        assertEquals(PowerState.ON, bundle.today?.slots?.get(LocalTime.of(12, 30)))
        assertEquals(PowerState.OFF, bundle.today?.slots?.get(LocalTime.of(13, 0)))
        assertEquals(PowerState.OFF, bundle.today?.slots?.get(LocalTime.of(15, 30)))
        assertEquals(PowerState.OFF, bundle.today?.slots?.get(LocalTime.of(19, 30)))
        assertEquals(PowerState.ON, bundle.today?.slots?.get(LocalTime.of(20, 0)))
        assertEquals(PowerState.ON, bundle.today?.slots?.get(LocalTime.of(21, 30)))
        assertEquals(PowerState.OFF, bundle.today?.slots?.get(LocalTime.of(22, 0)))
        assertEquals(null, bundle.tomorrow)

        // GPV-prefixed queue lookup must normalize cleanly
        val gpvBundle = ScheduleParser.parseYasnoJson(yasnoDniproEmergencyJson, "GPV4.2", now)
        assertTrue(gpvBundle.isEmergency)
        assertTrue(gpvBundle.hasScheduleData())
    }

    @Test
    fun testParseMrKaktuzDniproDnemFactOnlyIgnoresPresetQueue42() {
        val dtekDnemSample = """
            {
              "schemaVersion": "1.0",
              "source": {
                "id": "dtek-dnem",
                "name": "ДТЕК Дніпровські електромережі",
                "region": "Дніпропетровська область"
              },
              "updatedAt": "2026-11-26T13:37:14+02:00",
              "status": {
                "ok": true,
                "code": "ok",
                "message": null
              },
              "groups": ["4.1", "4.2"],
              "schedules": {
                "4.1": {
                  "group": "4",
                  "subgroup": "1",
                  "name": "Черга 4.1",
                  "intervals": [
                    { "start": "2026-11-26T01:00:00+02:00", "end": "2026-11-26T05:00:00+02:00", "kind": "off", "type": "planned", "origin": "fact" },
                    { "start": "2026-11-26T10:00:00+02:00", "end": "2026-11-26T14:00:00+02:00", "kind": "off", "type": "planned", "origin": "fact" },
                    { "start": "2026-11-26T19:00:00+02:00", "end": "2026-11-27T00:00:00+02:00", "kind": "off", "type": "planned", "origin": "fact" },
                    { "start": "2026-11-27T04:00:00+02:00", "end": "2026-11-27T08:00:00+02:00", "kind": "possible", "type": "possible", "origin": "preset" }
                  ]
                },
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

        val now = ZonedDateTime.of(2026, 11, 26, 15, 44, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        // Queue 4.1 uses fact intervals for today and keeps tomorrow null (preset ignored)
        val bundle41 = ScheduleParser.parseMrKaktuzJson(dtekDnemSample, "4.1", now)
        assertNotNull(bundle41.today)
        assertEquals(48, bundle41.today?.slots?.size)
        assertEquals(PowerState.OFF, bundle41.today?.slots?.get(LocalTime.of(10, 0)))
        assertEquals(PowerState.ON, bundle41.today?.slots?.get(LocalTime.of(14, 0)))
        assertEquals(PowerState.OFF, bundle41.today?.slots?.get(LocalTime.of(19, 0)))
        assertEquals(null, bundle41.tomorrow)

        // GPV4.1 lookup normalizes properly
        val bundleGpv41 = ScheduleParser.parseMrKaktuzJson(dtekDnemSample, "GPV4.1", now)
        assertNotNull(bundleGpv41.today)
        assertEquals(PowerState.OFF, bundleGpv41.today?.slots?.get(LocalTime.of(10, 0)))

        // Queue 4.2 has ONLY preset intervals -> must NOT be served as a real schedule
        val bundle42 = ScheduleParser.parseMrKaktuzJson(dtekDnemSample, "4.2", now)
        assertEquals(null, bundle42.today)
        assertEquals(null, bundle42.tomorrow)
        assertFalse("Preset-only mrkaktuz entry must not report schedule data", bundle42.hasScheduleData())
    }

    @Test
    fun testDataSourceModeKeyRoundTrip() {
        assertEquals(DataSourceMode.AUTO, DataSourceMode.fromKey(null))
        assertEquals(DataSourceMode.AUTO, DataSourceMode.fromKey("unknown"))
        for (mode in DataSourceMode.entries) {
            assertEquals(mode, DataSourceMode.fromKey(mode.key))
        }
        assertEquals(ScheduleSource.UA_MONITOR, ScheduleSource.fromKey("ua_monitor"))
        assertEquals(ScheduleSource.UA_MONITOR, ScheduleSource.fromKey("svitlo"))
        assertEquals("UA Monitor", ScheduleSource.UA_MONITOR.displayName(isEnglish = false))
        assertEquals("UA Monitor", ScheduleSource.UA_MONITOR.displayName(isEnglish = true))
    }

    @Test
    fun testParseYasnoAddressLookupResponsesAndMultiWordStreetFallback() = runTest {
        val regionsJson = """
            [
              {"hasCities":false,"dsos":[{"id":902,"name":"ТОВ «ДТЕК КИЇВСЬКІ ЕЛЕКТРОМЕРЕЖІ»"}],"id":25,"value":"Київ"},
              {"hasCities":true,"dsos":[{"id":301,"name":"ДнЕМ"},{"id":303,"name":"ЦЕК"}],"id":3,"value":"Дніпро"}
            ]
        """.trimIndent()
        val regions = YasnoAddressLookupClient.parseRegions(regionsJson)
        assertEquals(2, regions.size)
        val dniproTarget = YasnoAddressLookupClient.resolveTargetForAppRegion("dnipropetrovska-oblast", regions)
        assertNotNull(dniproTarget)
        assertEquals(3, dniproTarget!!.first.id)
        assertTrue(dniproTarget.first.hasCities)
        assertEquals(301, dniproTarget.second.id)

        val streets = YasnoAddressLookupClient.parseAddressOptions(
            """[{"id":3189,"value":"пров. Барановицький"},{"id":3864,"value":"вул. Новицького Ігоря"}]"""
        )
        assertEquals(2, streets.size)
        assertEquals(3864, streets[1].id)
        assertEquals("вул. Новицького Ігоря", streets[1].value)

        val houses = YasnoAddressLookupClient.parseAddressOptions(
            """[{"id":103361,"value":"1"},{"id":103362,"value":"10А"}]"""
        )
        assertEquals(2, houses.size)
        assertEquals(103361, houses[0].id)

        val resolved = YasnoAddressLookupClient.parseResolvedGroup(
            """{"group":8,"subgroup":1}""",
            dsoName = "ДТЕК Дніпровські електромережі",
            regionId = 3,
            dsoId = 301
        )
        assertNotNull(resolved)
        assertEquals("8.1", resolved!!.queueKey)

        // End-to-end client test with multi-word street token fallback ("Ігоря Новицького" -> "Новицького")
        val server = MockWebServer()
        server.start()
        try {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val url = request.requestUrl ?: return MockResponse().setResponseCode(404)
                    return when (url.encodedPath) {
                        "/streets" -> {
                            val q = url.queryParameter("query").orEmpty()
                            if (q == "Ігоря Новицького") {
                                MockResponse().setResponseCode(200).setBody("[]")
                            } else if (q == "Новицького") {
                                MockResponse().setResponseCode(200).setBody(
                                    """[{"id":3189,"value":"пров. Барановицький"},{"id":3864,"value":"вул. Новицького Ігоря"}]"""
                                )
                            } else {
                                MockResponse().setResponseCode(200).setBody("[]")
                            }
                        }
                        "/houses" -> MockResponse().setResponseCode(200).setBody("""[{"id":103361,"value":"1"}]""")
                        "/group" -> {
                            if (url.queryParameter("cityId") == "9" &&
                                url.queryParameter("streetId") == "3864" &&
                                url.queryParameter("houseId") == "103361"
                            ) {
                                MockResponse().setResponseCode(200).setBody("""{"group":8,"subgroup":1}""")
                            } else {
                                MockResponse().setResponseCode(404)
                            }
                        }
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            val client = YasnoAddressLookupClient(baseUrl = server.url("/").toString().trimEnd('/'))
            val foundStreets = client.searchStreets(regionId = 3, dsoId = 301, cityId = 9, query = "Ігоря Новицького").getOrThrow()
            assertEquals(1, foundStreets.size)
            assertEquals(3864, foundStreets.first().id)

            val foundHouses = client.searchHouses(regionId = 3, dsoId = 301, cityId = 9, streetId = 3864, query = "1").getOrThrow()
            assertEquals(103361, foundHouses.first().id)

            val groupRes = client.resolveGroup(
                regionId = 3,
                dsoId = 301,
                dsoName = "ДТЕК Дніпровські електромережі",
                cityId = 9,
                streetId = 3864,
                houseId = 103361
            ).getOrThrow()
            assertEquals("8.1", groupRes.queueKey)
        } finally {
            server.shutdown()
        }
    }
}
