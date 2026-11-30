package ua.dazhboh.widget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.dazhboh.widget.data.logic.ScheduleCacheHelper
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.logic.UiStateMapper
import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.Palettes
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.model.State
import ua.dazhboh.widget.data.model.WidgetThemeMode
import ua.dazhboh.widget.data.model.WidgetThemeShell
import ua.dazhboh.widget.data.prefs.AppSettings
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class WidgetThemeModeTest {

    private fun createDay(date: LocalDate, offSlots: IntRange): DaySchedule {
        val slots = mutableMapOf<LocalTime, PowerState>()
        for (i in 0 until 48) {
            val time = LocalTime.of(i / 2, if (i % 2 == 0) 0 else 30)
            slots[time] = if (i in offSlots) PowerState.OFF else PowerState.ON
        }
        return DaySchedule(date, slots)
    }

    @Test
    fun testWidgetThemeModeSerializationAndPreferencesDefaults() {
        assertEquals(WidgetThemeMode.DYNAMIC, WidgetThemeMode.fromKey("dynamic"))
        assertEquals(WidgetThemeMode.GRAY, WidgetThemeMode.fromKey("gray"))
        assertEquals(WidgetThemeMode.YELLOW, WidgetThemeMode.fromKey("yellow"))
        assertEquals(WidgetThemeMode.BLUE, WidgetThemeMode.fromKey("blue"))
        assertEquals(WidgetThemeMode.SYSTEM, WidgetThemeMode.fromKey("system"))

        // Case-insensitive & whitespace resilient
        assertEquals(WidgetThemeMode.BLUE, WidgetThemeMode.fromKey(" BLUE "))
        assertEquals(WidgetThemeMode.SYSTEM, WidgetThemeMode.fromKey("System"))

        // Unknown / null / blank safely default to DYNAMIC
        assertEquals(WidgetThemeMode.DYNAMIC, WidgetThemeMode.fromKey(null))
        assertEquals(WidgetThemeMode.DYNAMIC, WidgetThemeMode.fromKey(""))
        assertEquals(WidgetThemeMode.DYNAMIC, WidgetThemeMode.fromKey("unknown_theme"))

        // AppSettings default and resolved mode
        val defaultSettings = AppSettings()
        assertEquals("dynamic", defaultSettings.widgetThemeMode)
        assertEquals(WidgetThemeMode.DYNAMIC, defaultSettings.resolvedWidgetThemeMode)

        val blueSettings = AppSettings(widgetThemeMode = "blue")
        assertEquals(WidgetThemeMode.BLUE, blueSettings.resolvedWidgetThemeMode)

        val invalidSettings = AppSettings(widgetThemeMode = "invalid")
        assertEquals(WidgetThemeMode.DYNAMIC, invalidSettings.resolvedWidgetThemeMode)
    }

    @Test
    fun testResolveShellAcrossAllThemeModesAndStates() {
        val allStates = State.entries

        // DYNAMIC: ON -> YELLOW, OFF -> BLUE, others -> GRAY
        assertEquals(WidgetThemeShell.YELLOW, Palettes.resolveShell(WidgetThemeMode.DYNAMIC, State.ON, isSystemDark = true))
        assertEquals(WidgetThemeShell.BLUE, Palettes.resolveShell(WidgetThemeMode.DYNAMIC, State.OFF, isSystemDark = false))
        assertEquals(WidgetThemeShell.GRAY, Palettes.resolveShell(WidgetThemeMode.DYNAMIC, State.EMERGENCY, isSystemDark = true))
        assertEquals(WidgetThemeShell.GRAY, Palettes.resolveShell(WidgetThemeMode.DYNAMIC, State.NO_DATA, isSystemDark = true))
        assertEquals(WidgetThemeShell.GRAY, Palettes.resolveShell(WidgetThemeMode.DYNAMIC, State.NOT_CONFIGURED, isSystemDark = true))
        assertEquals(WidgetThemeShell.GRAY, Palettes.resolveShell(WidgetThemeMode.DYNAMIC, State.UNKNOWN, isSystemDark = true))

        // Forced shells ignore power state and system night mode
        for (state in allStates) {
            assertEquals(WidgetThemeShell.GRAY, Palettes.resolveShell(WidgetThemeMode.GRAY, state, isSystemDark = false))
            assertEquals(WidgetThemeShell.GRAY, Palettes.resolveShell(WidgetThemeMode.GRAY, state, isSystemDark = true))

            assertEquals(WidgetThemeShell.YELLOW, Palettes.resolveShell(WidgetThemeMode.YELLOW, state, isSystemDark = false))
            assertEquals(WidgetThemeShell.YELLOW, Palettes.resolveShell(WidgetThemeMode.YELLOW, state, isSystemDark = true))

            assertEquals(WidgetThemeShell.BLUE, Palettes.resolveShell(WidgetThemeMode.BLUE, state, isSystemDark = false))
            assertEquals(WidgetThemeShell.BLUE, Palettes.resolveShell(WidgetThemeMode.BLUE, state, isSystemDark = true))

            // SYSTEM follows device light (YELLOW) vs dark (BLUE)
            assertEquals(WidgetThemeShell.YELLOW, Palettes.resolveShell(WidgetThemeMode.SYSTEM, state, isSystemDark = false))
            assertEquals(WidgetThemeShell.BLUE, Palettes.resolveShell(WidgetThemeMode.SYSTEM, state, isSystemDark = true))
        }
    }

    @Test
    fun testDynamicThemePreservesExactLegacyPalettes() {
        assertEquals(Palettes.ON, Palettes.resolvePalette(WidgetThemeMode.DYNAMIC, State.ON))
        assertEquals(Palettes.OFF, Palettes.resolvePalette(WidgetThemeMode.DYNAMIC, State.OFF))
        assertEquals(Palettes.EMERGENCY, Palettes.resolvePalette(WidgetThemeMode.DYNAMIC, State.EMERGENCY))
        assertEquals(Palettes.NEUTRAL, Palettes.resolvePalette(WidgetThemeMode.DYNAMIC, State.NO_DATA))
        assertEquals(Palettes.NEUTRAL, Palettes.resolvePalette(WidgetThemeMode.DYNAMIC, State.NOT_CONFIGURED))
        assertEquals(Palettes.NEUTRAL, Palettes.resolvePalette(WidgetThemeMode.DYNAMIC, State.UNKNOWN))
    }

    @Test
    fun testGrayYellowBlueAndSystemPreserveStatusIndicatorsAndScheduleData() {
        val today = LocalDate.of(2026, 11, 26)
        // 12:00-16:00 OFF (slots 24..31), rest ON
        val bundle = ScheduleBundle(today = createDay(today, 24..31), tomorrow = null)
        val nowOn = ZonedDateTime.of(2026, 11, 26, 10, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val nowOff = ZonedDateTime.of(2026, 11, 26, 14, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        // 1. GRAY theme with Power ON: gray shell, green dot, ON bulb, normal countdown & intervals
        val grayOn = UiStateMapper.mapToUiState(bundle, emergency = false, now = nowOn, themeMode = WidgetThemeMode.GRAY)
        assertEquals(State.ON, grayOn.kind)
        assertEquals(WidgetThemeShell.GRAY, grayOn.themeShell)
        assertEquals(Palettes.NEUTRAL.cardBg, grayOn.palette.cardBg)
        assertEquals(Palettes.DOT_GREEN, grayOn.palette.capsuleDot)
        assertEquals(Palettes.ON.bulbColor, grayOn.palette.bulbColor)
        assertEquals("00:00–12:00", grayOn.current?.formatRange())
        assertNotNull(grayOn.countdown)

        // 2. GRAY theme with Power OFF: gray shell, red dot, OFF bulb, normal countdown & intervals
        val grayOff = UiStateMapper.mapToUiState(bundle, emergency = false, now = nowOff, themeMode = WidgetThemeMode.GRAY)
        assertEquals(State.OFF, grayOff.kind)
        assertEquals(WidgetThemeShell.GRAY, grayOff.themeShell)
        assertEquals(Palettes.NEUTRAL.cardBg, grayOff.palette.cardBg)
        assertEquals(Palettes.DOT_RED_LIGHT_ON, grayOff.palette.capsuleDot)
        assertEquals(Palettes.OFF.bulbColor, grayOff.palette.bulbColor)
        assertEquals("12:00–16:00", grayOff.current?.formatRange())
        assertNotNull(grayOff.countdown)

        // 3. YELLOW theme with Power OFF: yellow shell, red dot, OFF bulb, dark-on-light text
        val yellowOff = UiStateMapper.mapToUiState(bundle, emergency = false, now = nowOff, themeMode = WidgetThemeMode.YELLOW)
        assertEquals(State.OFF, yellowOff.kind)
        assertEquals(WidgetThemeShell.YELLOW, yellowOff.themeShell)
        assertEquals(Palettes.ON.cardBg, yellowOff.palette.cardBg)
        assertEquals(Palettes.ON.text, yellowOff.palette.text)
        assertEquals(Palettes.DOT_RED_LIGHT_ON, yellowOff.palette.capsuleDot)
        assertEquals(Palettes.CAPSULE_OFF_LIGHT_BG, yellowOff.palette.capsuleBg)
        assertEquals(Palettes.OFF.bulbColor, yellowOff.palette.bulbColor)

        // 4. BLUE theme with Power ON: deep-blue shell, light text, cool blue progress accent, green dot, ON bulb, contrasting dark emerald capsule
        val blueOn = UiStateMapper.mapToUiState(bundle, emergency = false, now = nowOn, themeMode = WidgetThemeMode.BLUE)
        assertEquals(State.ON, blueOn.kind)
        assertEquals(WidgetThemeShell.BLUE, blueOn.themeShell)
        assertEquals(Palettes.OFF.cardBg, blueOn.palette.cardBg)
        assertEquals(Palettes.OFF.text, blueOn.palette.text)
        assertEquals(0xFF9B8CFFL, blueOn.palette.barFill)
        assertEquals(0xFF353162L, blueOn.palette.barTrack)
        assertEquals(0xFF9B8CFFL, blueOn.palette.thumbBorder)
        assertEquals(0xFFC4B5FDL, blueOn.palette.countdownColor)
        assertEquals(Palettes.OFF.barFill, blueOn.palette.barFill)
        assertEquals(Palettes.DOT_GREEN, blueOn.palette.capsuleDot)
        assertEquals(Palettes.CAPSULE_ON_DARK_BG, blueOn.palette.capsuleBg)
        assertEquals(Palettes.CAPSULE_ON_DARK_TEXT, blueOn.palette.capsuleText)
        assertEquals(Palettes.ON.bulbColor, blueOn.palette.bulbColor)

        // 4b. DYNAMIC Power OFF (dark-blue shell) also uses matching cool blue progress & thumb accent
        val dynamicOff = UiStateMapper.mapToUiState(bundle, emergency = false, now = nowOff, themeMode = WidgetThemeMode.DYNAMIC)
        assertEquals(WidgetThemeShell.BLUE, dynamicOff.themeShell)
        assertEquals(0xFF9B8CFFL, dynamicOff.palette.barFill)
        assertEquals(0xFF353162L, dynamicOff.palette.barTrack)
        assertEquals(0xFF9B8CFFL, dynamicOff.palette.thumbBorder)
        assertEquals(0xFFC4B5FDL, dynamicOff.palette.countdownColor)

        // 5. SYSTEM theme: light -> yellow shell, dark -> blue shell, both keep accurate state dot & bulb
        val systemLightOff = UiStateMapper.mapToUiState(
            bundle, emergency = false, now = nowOff, themeMode = WidgetThemeMode.SYSTEM, isSystemDark = false
        )
        assertEquals(State.OFF, systemLightOff.kind)
        assertEquals(WidgetThemeShell.YELLOW, systemLightOff.themeShell)
        assertEquals(Palettes.ON.cardBg, systemLightOff.palette.cardBg)
        assertEquals(Palettes.DOT_RED_LIGHT_ON, systemLightOff.palette.capsuleDot)
        assertEquals(Palettes.OFF.bulbColor, systemLightOff.palette.bulbColor)

        val systemDarkOn = UiStateMapper.mapToUiState(
            bundle, emergency = false, now = nowOn, themeMode = WidgetThemeMode.SYSTEM, isSystemDark = true
        )
        assertEquals(State.ON, systemDarkOn.kind)
        assertEquals(WidgetThemeShell.BLUE, systemDarkOn.themeShell)
        assertEquals(Palettes.OFF.cardBg, systemDarkOn.palette.cardBg)
        assertEquals(Palettes.DOT_GREEN, systemDarkOn.palette.capsuleDot)
        assertEquals(Palettes.ON.bulbColor, systemDarkOn.palette.bulbColor)
    }

    @Test
    fun testScheduleCacheHelperAppliesSettingsThemeMode() {
        val now = ZonedDateTime.of(2026, 11, 26, 12, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val unconfiguredBlue = ScheduleCacheHelper.buildUiState(
            settings = AppSettings(widgetThemeMode = WidgetThemeMode.BLUE.key),
            now = now,
            isSystemDark = false
        )
        assertEquals(State.NOT_CONFIGURED, unconfiguredBlue.kind)
        assertEquals(WidgetThemeShell.BLUE, unconfiguredBlue.themeShell)
        assertEquals(Palettes.OFF.cardBg, unconfiguredBlue.palette.cardBg)
        assertTrue(unconfiguredBlue.palette.text == Palettes.OFF.text)

        val unconfiguredSystemLight = ScheduleCacheHelper.buildUiState(
            settings = AppSettings(widgetThemeMode = WidgetThemeMode.SYSTEM.key),
            now = now,
            isSystemDark = false
        )
        assertEquals(WidgetThemeShell.YELLOW, unconfiguredSystemLight.themeShell)

        val unconfiguredSystemDark = ScheduleCacheHelper.buildUiState(
            settings = AppSettings(widgetThemeMode = WidgetThemeMode.SYSTEM.key),
            now = now,
            isSystemDark = true
        )
        assertEquals(WidgetThemeShell.BLUE, unconfiguredSystemDark.themeShell)
    }
}
