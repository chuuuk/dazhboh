package ua.dazhboh.widget.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ua.dazhboh.widget.data.model.DataSourceMode
import ua.dazhboh.widget.data.model.RegionSource
import ua.dazhboh.widget.data.network.YasnoAddressLookupClient
import ua.dazhboh.widget.data.network.YasnoResolvedGroup
import ua.dazhboh.widget.data.prefs.UserPreferencesRepository
import ua.dazhboh.widget.ui.FormDraftState
import ua.dazhboh.widget.ui.MainUiState
import ua.dazhboh.widget.ui.ManualRegionDefaults
import java.io.File

class AddressLookupApplyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun testAddressFirstSelectionResolvesRegionDsoAndActiveGroupWithoutTopRegionSelector() {
        val resolvedDnipro = YasnoResolvedGroup(
            group = 8,
            subgroup = 1,
            dsoName = "ДТЕК Дніпровські електромережі",
            regionId = 3,
            dsoId = 301
        )
        val summaryUk = YasnoAddressLookupClient.formatResolvedStatusText(
            queueKey = resolvedDnipro.queueKey,
            dsoName = resolvedDnipro.dsoName,
            isEnglish = false
        )
        assertEquals("Група 8.1 · За адресою: ДТЕК Дніпровські електромережі, Yasno", summaryUk)

        val summaryEn = YasnoAddressLookupClient.formatResolvedStatusText(
            queueKey = resolvedDnipro.queueKey,
            dsoName = YasnoAddressLookupClient.friendlyDsoName(301, "", isEnglish = true),
            isEnglish = true
        )
        assertEquals("Group 8.1 · By address: DTEK Dnipro Grids, Yasno", summaryEn)

        // Fresh draft with NO top-level region or queue selected -> resolves region/DSO + group 8.1
        val emptyRegionDraft = FormDraftState(
            name = "Дім",
            regionId = "",
            queue = "",
            dataSourceMode = DataSourceMode.AUTO
        )
        val applied = emptyRegionDraft.withResolvedAddressGroup(resolvedDnipro, summaryUk)

        assertEquals("dnipropetrovska-oblast", applied.regionId)
        assertEquals("8.1", applied.queue)
        assertEquals("8.1", applied.resolvedFeedQueue)
        assertEquals("8.1", applied.effectiveFeedQueue)
        assertEquals(summaryUk, applied.resolvedFeedSummary)
        assertEquals(DataSourceMode.YASNO, applied.dataSourceMode)
        assertTrue(applied.isSaveEnabled)

        // Switching from a previously manual region/queue to a resolved Kyiv address updates region & active group cleanly
        val resolvedKyiv = YasnoResolvedGroup(
            group = 14,
            subgroup = 1,
            dsoName = "ДТЕК Київські електромережі",
            regionId = 25,
            dsoId = 902
        )
        val kyivSummary = YasnoAddressLookupClient.formatResolvedStatusText(
            queueKey = resolvedKyiv.queueKey,
            dsoName = resolvedKyiv.dsoName,
            isEnglish = false
        )
        assertEquals("Група 14.1 · За адресою: ДТЕК Київські електромережі, Yasno", kyivSummary)

        val previousManualDraft = FormDraftState(
            name = "Дім",
            regionId = "lvivska-oblast",
            queue = "4.2",
            dataSourceMode = DataSourceMode.UA_MONITOR
        )
        val appliedKyiv = previousManualDraft.withResolvedAddressGroup(resolvedKyiv, kyivSummary)
        assertEquals("kyiv", appliedKyiv.regionId)
        assertEquals("14.1", appliedKyiv.queue)
        assertEquals("14.1", appliedKyiv.resolvedFeedQueue)
        assertEquals(DataSourceMode.YASNO, appliedKyiv.dataSourceMode)
    }

    @Test
    fun testSettlementSearchResolvesKyivAndDniproDsosAutomatically() = runTest {
        val regionsJson = """
            [
              {"hasCities":false,"dsos":[{"id":902,"name":"ТОВ «ДТЕК КИЇВСЬКІ ЕЛЕКТРОМЕРЕЖІ»"}],"id":25,"value":"Київ"},
              {"hasCities":true,"dsos":[{"id":301,"name":"ДнЕМ"},{"id":303,"name":"ЦЕК"}],"id":3,"value":"Дніпро"}
            ]
        """.trimIndent()
        val regions = YasnoAddressLookupClient.parseRegions(regionsJson)

        val server = MockWebServer()
        server.start()
        try {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val url = request.requestUrl ?: return MockResponse().setResponseCode(404)
                    if (url.encodedPath != "/cities") return MockResponse().setResponseCode(404)
                    val dsoId = url.queryParameter("dsoId")
                    val q = url.queryParameter("query").orEmpty()
                    return when {
                        q.contains("Крив", ignoreCase = true) && dsoId == "301" ->
                            MockResponse().setResponseCode(200).setBody("""[{"id":9,"value":"Кривий Ріг"}]""")
                        q.contains("Дніп", ignoreCase = true) && dsoId == "301" ->
                            MockResponse().setResponseCode(200).setBody("""[{"id":1,"value":"Дніпро"}]""")
                        q.contains("Дніп", ignoreCase = true) && dsoId == "303" ->
                            MockResponse().setResponseCode(200).setBody("""[{"id":2,"value":"Дніпро"}]""")
                        else -> MockResponse().setResponseCode(200).setBody("[]")
                    }
                }
            }

            val client = YasnoAddressLookupClient(baseUrl = server.url("/").toString().trimEnd('/'))

            // Kyiv resolves directly without needing a top-level region selector
            val kyivMatches = client.searchSettlements(regions, "Київ", isEnglish = false).getOrThrow()
            assertEquals(1, kyivMatches.size)
            assertEquals("kyiv", kyivMatches.first().appRegionId)
            assertEquals(25, kyivMatches.first().yasnoRegionId)
            assertEquals(902, kyivMatches.first().yasnoDsoId)
            assertFalse(kyivMatches.first().hasCities)

            // Kryvyi Rih resolves uniquely to DTEK DNEM (region 3 / dso 301 -> dnipropetrovska-oblast)
            val krMatches = client.searchSettlements(regions, "Кривий", isEnglish = false).getOrThrow()
            assertEquals(1, krMatches.size)
            assertEquals("Кривий Ріг", krMatches.first().value)
            assertEquals("dnipropetrovska-oblast", krMatches.first().appRegionId)
            assertEquals(301, krMatches.first().yasnoDsoId)
            assertEquals(9, krMatches.first().cityId)

            // Dnipro exists in both 301 and 303 -> disambiguated clearly by DSO tag
            val dniproMatches = client.searchSettlements(regions, "Дніпро", isEnglish = false).getOrThrow()
            assertEquals(2, dniproMatches.size)
            assertTrue(dniproMatches.any { it.appRegionId == "dnipropetrovska-oblast" && it.value.contains("ДТЕК") })
            assertTrue(dniproMatches.any { it.appRegionId == "dnipro-cek" && it.value.contains("ЦЕК") })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun testAllRegionsAvailablePlaceholderDefaultAndAutoSyncWithAddressLookup() {
        val classicQueues = listOf("1.1", "1.2", "2.1", "2.2", "3.1", "3.2", "4.1", "4.2", "5.1", "5.2", "6.1", "6.2")
        val kyivQueues = (1..60).map { "$it.1" }
        val allRegions = listOf(
            RegionSource("kiivska-oblast", "Київська область", "Kyiv Region", "", null, "svitlo", classicQueues),
            RegionSource("dnipropetrovska-oblast", "Дніпропетровська область", "Dnipropetrovsk Region", "", null, "svitlo", classicQueues),
            RegionSource("lvivska-oblast", "Львівська область", "Lviv Region", "", null, "svitlo", classicQueues),
            RegionSource("odeska-oblast", "Одеська область", "Odesa Region", "", null, "svitlo", classicQueues),
            RegionSource("kyiv", "Київ", "Kyiv", "", null, "svitlo", kyivQueues),
            RegionSource("dnipro-dnem", "м. Дніпро (ДнЕМ)", "Dnipro City (DNEM)", "", null, "svitlo", classicQueues),
            RegionSource("dnipro-cek", "м. Дніпро (ЦЕК)", "Dnipro City (CEK)", "", null, "svitlo", classicQueues)
        )

        // 1. All regions — including dnipropetrovska-oblast, kiivska-oblast, kyiv, dnipro-dnem, dnipro-cek — stay available
        val manualList = ManualRegionDefaults.manualRegions(allRegions)
        assertEquals(allRegions.map { it.id }, manualList.map { it.id })
        assertTrue(manualList.any { it.id == "dnipropetrovska-oblast" })
        assertTrue(manualList.any { it.id == "kiivska-oblast" })
        assertTrue(manualList.any { it.id == "kyiv" })

        // Verify real sources.json also preserves every region without exclusions
        val sourcesFile = File("src/main/assets/sources.json")
        assertTrue(sourcesFile.exists())
        val parsedRegions = RegionRepository.parseSources(sourcesFile.readText(Charsets.UTF_8))
        val parsedManual = ManualRegionDefaults.manualRegions(parsedRegions)
        assertEquals(parsedRegions.size, parsedManual.size)
        assertTrue(parsedManual.any { it.id == "dnipropetrovska-oblast" })
        assertTrue(parsedManual.any { it.id == "kiivska-oblast" })
        assertTrue(parsedManual.any { it.id == "kyiv" })

        // 2. Fresh default state shows placeholder ("— Обрати регіон —" / "— Select region —") and hides queues
        val freshDefault = ManualRegionDefaults.resolveInitialManualRegion(
            allRegions,
            activeRegionId = "",
            hasResolvedAddress = false
        )
        assertNull(freshDefault)
        assertTrue(ManualRegionDefaults.queuesForRegion(freshDefault).isEmpty())

        val ukStrings = File("src/main/res/values/strings.xml").readText(Charsets.UTF_8)
        val enStrings = File("src/main/res/values-en/strings.xml").readText(Charsets.UTF_8)
        assertTrue(ukStrings.contains("""<string name="placeholder_region">— Обрати регіон —</string>"""))
        assertTrue(enStrings.contains("""<string name="placeholder_region">— Select region —</string>"""))

        // 3. Resolving Kryvyi Rih address (regionId=3, dsoId=301, group=8.1) auto-syncs manual region & active group 8.1
        val resolvedKryvyiRih = YasnoResolvedGroup(
            group = 8,
            subgroup = 1,
            dsoName = "ДТЕК Дніпровські електромережі",
            regionId = 3,
            dsoId = 301
        )
        val krSummary = YasnoAddressLookupClient.formatResolvedStatusText(
            queueKey = resolvedKryvyiRih.queueKey,
            dsoName = resolvedKryvyiRih.dsoName,
            isEnglish = false
        )
        val syncedDraft = FormDraftState(name = "Дім").withResolvedAddressGroup(resolvedKryvyiRih, krSummary)
        assertEquals("dnipropetrovska-oblast", syncedDraft.regionId)
        assertEquals("8.1", syncedDraft.queue)

        val syncedManualRegion = ManualRegionDefaults.resolveInitialManualRegion(
            allRegions,
            activeRegionId = syncedDraft.regionId,
            hasResolvedAddress = syncedDraft.resolvedFeedQueue.isNotBlank()
        )
        assertNotNull(syncedManualRegion)
        assertEquals("dnipropetrovska-oblast", syncedManualRegion!!.id)

        val dniproQueues = ManualRegionDefaults.queuesForRegion(syncedManualRegion, syncedDraft.queue)
        assertTrue(dniproQueues.contains("1.1"))
        assertTrue(dniproQueues.contains("8.1"))
        assertTrue(dniproQueues.contains("18.1"))
        assertTrue(ManualRegionDefaults.isQueueActive(syncedManualRegion, "8.1", syncedDraft.regionId, syncedDraft.queue))
        assertFalse(ManualRegionDefaults.isQueueActive(syncedManualRegion, "1.1", syncedDraft.regionId, syncedDraft.queue))

        // 4. Resolving Kyiv address (regionId=25, dsoId=902, group=14.1) auto-syncs to kyiv with 1.1–60.1 and highlights 14.1
        val resolvedKyiv = YasnoResolvedGroup(
            group = 14,
            subgroup = 1,
            dsoName = "ДТЕК Київські електромережі",
            regionId = 25,
            dsoId = 902
        )
        val kyivDraft = syncedDraft.withResolvedAddressGroup(resolvedKyiv, "Група 14.1")
        val syncedKyivRegion = ManualRegionDefaults.resolveInitialManualRegion(
            allRegions,
            activeRegionId = kyivDraft.regionId,
            hasResolvedAddress = true
        )
        assertEquals("kyiv", syncedKyivRegion?.id)
        val kyivGroupList = ManualRegionDefaults.queuesForRegion(syncedKyivRegion, kyivDraft.queue)
        assertEquals(60, kyivGroupList.size)
        assertEquals("1.1", kyivGroupList.first())
        assertEquals("60.1", kyivGroupList.last())
        assertTrue(ManualRegionDefaults.isQueueActive(syncedKyivRegion, "14.1", kyivDraft.regionId, kyivDraft.queue))

        // 5. Existing manual region (e.g. Odesa) is reflected with standard 1.1–6.2 queues
        val existingManual = ManualRegionDefaults.resolveInitialManualRegion(
            allRegions,
            activeRegionId = "odeska-oblast",
            hasResolvedAddress = false
        )
        assertEquals("odeska-oblast", existingManual?.id)
        assertEquals(classicQueues, ManualRegionDefaults.queuesForRegion(existingManual, "2.2"))

        // 6. Switching manually from address-resolved 8.1 (YASNO) to manual Lviv 2.2 clears address override & resets mode to AUTO
        val manualDraft = syncedDraft.withManualSelection("lvivska-oblast", "2.2")
        assertEquals("lvivska-oblast", manualDraft.regionId)
        assertEquals("2.2", manualDraft.queue)
        assertEquals("", manualDraft.resolvedFeedQueue)
        assertEquals("2.2", manualDraft.effectiveFeedQueue)
        assertEquals("", manualDraft.resolvedFeedSummary)
        assertEquals(DataSourceMode.AUTO, manualDraft.dataSourceMode)
        assertTrue(manualDraft.isSaveEnabled)
    }

    @Test
    fun testPersistingResolvedAddressSelectionAutoSelectsYasnoAndSavesFeedQueue() = runTest {
        val dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val prefsFile = File(tempFolder.root, "addr_lookup_test.preferences_pb")
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { prefsFile }
            )
            val repo = UserPreferencesRepository(dataStore)

            // Seed initial user settings with AUTO mode and a manual region
            repo.saveAllSettings(
                name = "Дім",
                regionId = "lvivska-oblast",
                queue = "4.2",
                notifyChanges = true,
                notifyReminders = true,
                reminderMinutes = 15,
                dndEnabled = true,
                dndStart = "23:00",
                dndEnd = "07:00",
                language = "uk",
                dataSourceMode = DataSourceMode.AUTO.key
            )

            // Step 1: Save settlement progress
            repo.saveAddressLookupStep(cityId = 101, cityName = "Кривий Ріг")
            val afterCity = repo.settingsFlow.first()
            assertEquals(101, afterCity.addressCityId)
            assertEquals("Кривий Ріг", afterCity.addressCityName)
            assertEquals(0, afterCity.addressStreetId)
            assertEquals("", afterCity.addressStreetName)

            // Step 2: Save street progress
            repo.saveAddressLookupStep(
                cityId = 101,
                cityName = "Кривий Ріг",
                streetId = 202,
                streetName = "вул. Соборна"
            )
            val afterStreet = repo.settingsFlow.first()
            assertEquals(101, afterStreet.addressCityId)
            assertEquals(202, afterStreet.addressStreetId)
            assertEquals("вул. Соборна", afterStreet.addressStreetName)
            assertEquals(0, afterStreet.addressHouseId)

            val expectedStatus = YasnoAddressLookupClient.formatResolvedStatusText(
                queueKey = "8.1",
                dsoName = "ДТЕК Дніпровські електромережі",
                isEnglish = false
            )
            assertEquals("Група 8.1 · За адресою: ДТЕК Дніпровські електромережі, Yasno", expectedStatus)

            // Step 3: Resolve house -> persists resolved region + active group 8.1 + auto-selects DataSourceMode.YASNO
            val saveResult = repo.saveResolvedAddressSelection(
                regionId = "dnipropetrovska-oblast",
                displayQueue = "8.1",
                resolvedFeedQueue = "8.1",
                resolvedFeedSummary = expectedStatus,
                cityId = 101,
                cityName = "Кривий Ріг",
                streetId = 202,
                streetName = "вул. Соборна",
                houseId = 303,
                houseName = "12",
                autoSelectYasno = true
            )

            assertTrue(saveResult.addressChanged)
            assertTrue(saveResult.sourceModeChanged)
            assertTrue(saveResult.shouldRefresh)

            val saved = repo.settingsFlow.first()
            assertEquals("Дім", saved.name)
            assertEquals("dnipropetrovska-oblast", saved.regionId)
            assertEquals("8.1", saved.queue)
            assertEquals("8.1", saved.resolvedFeedQueue)
            assertEquals("8.1", saved.effectiveFeedQueue)
            assertEquals(expectedStatus, saved.resolvedFeedSummary)
            assertEquals(DataSourceMode.YASNO, saved.resolvedDataSourceMode)
            assertEquals(101, saved.addressCityId)
            assertEquals(202, saved.addressStreetId)
            assertEquals(303, saved.addressHouseId)
            assertEquals("12", saved.addressHouseName)

            // Matching draft produces hasUnsavedChanges == false (so save bar does not float unnecessarily)
            val matchingDraft = FormDraftState(
                name = saved.name,
                regionId = saved.regionId,
                queue = saved.queue,
                resolvedFeedQueue = saved.resolvedFeedQueue,
                resolvedFeedSummary = saved.resolvedFeedSummary,
                notifyChanges = saved.notifyScheduleChanges,
                notifyReminders = saved.notifyReminders,
                reminderMinutes = saved.reminderMinutes,
                dndEnabled = saved.dndEnabled,
                dndStart = saved.dndStartTime,
                dndEnd = saved.dndEndTime,
                dndSilentMode = saved.dndSilentMode,
                language = saved.language,
                widgetThemeMode = saved.resolvedWidgetThemeMode,
                dataSourceMode = saved.resolvedDataSourceMode
            )
            assertFalse(MainUiState(settings = saved, draft = matchingDraft).hasUnsavedChanges)
            assertTrue(
                MainUiState(
                    settings = saved,
                    draft = matchingDraft.copy(name = "Робота")
                ).hasUnsavedChanges
            )
        } finally {
            dsScope.cancel()
        }
    }
}
