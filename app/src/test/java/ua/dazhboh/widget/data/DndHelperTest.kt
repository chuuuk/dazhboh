package ua.dazhboh.widget.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ua.dazhboh.widget.data.logic.DndHelper
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.prefs.AppSettings
import ua.dazhboh.widget.data.prefs.UserPreferencesRepository
import ua.dazhboh.widget.notifications.DndDeliveryMode
import ua.dazhboh.widget.notifications.NotificationHelper
import ua.dazhboh.widget.ui.FormDraftState
import java.io.File
import java.time.LocalTime
import java.time.ZonedDateTime

class DndHelperTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun testWindowCrossingMidnight() {
        val start = LocalTime.of(23, 0)
        val end = LocalTime.of(7, 0)

        // Inside window
        assertTrue(DndHelper.isInDndWindow(LocalTime.of(23, 0), start, end))
        assertTrue(DndHelper.isInDndWindow(LocalTime.of(23, 30), start, end))
        assertTrue(DndHelper.isInDndWindow(LocalTime.of(0, 0), start, end))
        assertTrue(DndHelper.isInDndWindow(LocalTime.of(3, 15), start, end))
        assertTrue(DndHelper.isInDndWindow(LocalTime.of(6, 59), start, end))

        // Outside window
        assertFalse(DndHelper.isInDndWindow(LocalTime.of(7, 0), start, end))
        assertFalse(DndHelper.isInDndWindow(LocalTime.of(12, 0), start, end))
        assertFalse(DndHelper.isInDndWindow(LocalTime.of(22, 59), start, end))
    }

    @Test
    fun testSameDayWindow() {
        val start = LocalTime.of(9, 0)
        val end = LocalTime.of(17, 0)

        assertTrue(DndHelper.isInDndWindow(LocalTime.of(9, 0), start, end))
        assertTrue(DndHelper.isInDndWindow(LocalTime.of(12, 0), start, end))
        assertFalse(DndHelper.isInDndWindow(LocalTime.of(17, 0), start, end))
        assertFalse(DndHelper.isInDndWindow(LocalTime.of(8, 59), start, end))
    }

    @Test
    fun testQuietNotificationsOffByDefaultAndSuppressedDuringDnd() = runTest {
        // Default model & draft states keep quiet notifications off by default
        val defaultSettings = AppSettings()
        assertTrue(defaultSettings.dndEnabled)
        assertFalse(defaultSettings.dndSilentMode)
        assertTrue(FormDraftState().dndEnabled)
        assertFalse(FormDraftState().dndSilentMode)

        // Fresh DataStore preferences also emit dndSilentMode = false
        val dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val prefsFile = File(tempFolder.root, "dnd_defaults_test.preferences_pb")
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { prefsFile }
            )
            val repo = UserPreferencesRepository(dataStore)
            val loaded = repo.settingsFlow.first()
            assertTrue(loaded.dndEnabled)
            assertFalse(loaded.dndSilentMode)
        } finally {
            dsScope.cancel()
        }

        val insideDnd = ZonedDateTime.of(2026, 11, 26, 1, 30, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val outsideDnd = ZonedDateTime.of(2026, 11, 26, 14, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        // Default during DND -> SUPPRESS (not delivered silently)
        assertTrue(NotificationHelper.isSuppressedByDnd(defaultSettings, insideDnd))
        assertEquals(DndDeliveryMode.SUPPRESS, NotificationHelper.resolveDndMode(defaultSettings, insideDnd))

        // Explicitly enabled quiet notifications during DND -> SILENT
        val silentEnabled = defaultSettings.copy(dndSilentMode = true)
        assertEquals(DndDeliveryMode.SILENT, NotificationHelper.resolveDndMode(silentEnabled, insideDnd))

        // Outside DND window -> NORMAL
        assertFalse(NotificationHelper.isSuppressedByDnd(defaultSettings, outsideDnd))
        assertEquals(DndDeliveryMode.NORMAL, NotificationHelper.resolveDndMode(defaultSettings, outsideDnd))
        assertEquals(DndDeliveryMode.NORMAL, NotificationHelper.resolveDndMode(silentEnabled, outsideDnd))

        // DND disabled -> NORMAL even inside DND time range
        val dndOff = defaultSettings.copy(dndEnabled = false, dndSilentMode = true)
        assertEquals(DndDeliveryMode.NORMAL, NotificationHelper.resolveDndMode(dndOff, insideDnd))
    }
}
