package ua.dazhboh.widget.data.model

object Palettes {
    // Dot colors:
    const val DOT_GREEN = 0xFF2FB36BL
    const val DOT_RED_DARK_GRAY = 0xFFFF5A5FL
    const val DOT_RED_LIGHT_ON = 0xFFE5484DL
    const val DOT_GRAY = 0xFF9CA3AFL

    // Card & element colors
    val OFF = Palette(
        cardBg = 0xFF1C1D33L,
        cardBorder = 0xFF4A4E78L,
        text = 0xFFFFFFFFL,
        muted = 0xFF9AA0D0L,
        capsuleBg = 0xFF4A2630L,
        capsuleText = 0xFFFFC9CBL,
        capsuleDot = 0xFFFF5A5FL,
        bulbColor = 0xFF5A5F94L,
        bulbHalo = 0x00000000L,
        bulbRing = 0xFF9AA0D0L,
        bulbBase = 0xFF9AA0D0L,
        barFill = 0xFF9B8CFFL,
        barTrack = 0xFF353162L,
        thumbBorder = 0xFF9B8CFFL,
        countdownColor = 0xFFC4B5FDL
    )

    val ON = Palette(
        cardBg = 0xFFFFEFB8L,
        cardBorder = 0xFFF0CB63L,
        text = 0xFF3A2A00L,
        muted = 0xFF8A6F25L,
        capsuleBg = 0xFFD9F5E3L,
        capsuleText = 0xFF14532DL,
        capsuleDot = 0xFF2FB36BL,
        bulbColor = 0xFFFFC83DL,
        bulbHalo = 0xFFFFE08AL,
        bulbRing = 0xFFF5A623L,
        bulbBase = 0xFFBFA46AL,
        barFill = 0xFFF5A623L,
        barTrack = 0xFFF3D98AL,
        thumbBorder = 0xFFF5A623L,
        countdownColor = 0xFF3A2A00L
    )

    val EMERGENCY = Palette(
        cardBg = 0xFFE5E7EBL,
        cardBorder = 0xFF9CA3AFL,
        text = 0xFF1F2937L,
        muted = 0xFF4B5563L,
        capsuleBg = 0xFFFEE2E2L,
        capsuleText = 0xFF7F1D1DL,
        capsuleDot = 0xFFFF5A5FL,
        bulbColor = 0xFF6B7280L,
        bulbHalo = 0x00000000L,
        bulbRing = 0xFF6B7280L,
        bulbBase = 0xFF6B7280L,
        barFill = 0xFF9CA3AFL,
        barTrack = 0xFFCBD0D7L,
        thumbBorder = 0xFF9CA3AFL,
        countdownColor = 0xFF1F2937L
    )

    val NEUTRAL = Palette(
        cardBg = 0xFFE5E7EBL,
        cardBorder = 0xFF9CA3AFL,
        text = 0xFF1F2937L,
        muted = 0xFF4B5563L,
        capsuleBg = 0xFFF3F4F6L,
        capsuleText = 0xFF4B5563L,
        capsuleDot = 0xFF9CA3AFL,
        bulbColor = 0xFF6B7280L,
        bulbHalo = 0x00000000L,
        bulbRing = 0xFF6B7280L,
        bulbBase = 0xFF6B7280L,
        barFill = 0xFF9CA3AFL,
        barTrack = 0xFFCBD0D7L,
        thumbBorder = 0xFF9CA3AFL,
        countdownColor = 0xFF1F2937L
    )

    // Capsule accent variants for contrasting dark/light shells
    const val CAPSULE_ON_DARK_BG = 0xFF193F34L
    const val CAPSULE_ON_DARK_TEXT = 0xFFBBF7D0L
    const val CAPSULE_OFF_LIGHT_BG = 0xFFFEE2E2L
    const val CAPSULE_OFF_LIGHT_TEXT = 0xFF7F1D1DL
    const val CAPSULE_NEUTRAL_DARK_BG = 0xFF2E2B54L
    const val CAPSULE_NEUTRAL_DARK_TEXT = 0xFFCBD5E1L
    const val GRAY_ACTIVE_BAR_FILL = 0xFF6B7280L

    fun resolveShell(
        themeMode: WidgetThemeMode,
        kind: State,
        isSystemDark: Boolean = false
    ): WidgetThemeShell = when (themeMode) {
        WidgetThemeMode.DYNAMIC -> when (kind) {
            State.ON -> WidgetThemeShell.YELLOW
            State.OFF -> WidgetThemeShell.BLUE
            State.EMERGENCY, State.NOT_CONFIGURED, State.NO_DATA, State.UNKNOWN -> WidgetThemeShell.GRAY
        }
        WidgetThemeMode.GRAY -> WidgetThemeShell.GRAY
        WidgetThemeMode.YELLOW -> WidgetThemeShell.YELLOW
        WidgetThemeMode.BLUE -> WidgetThemeShell.BLUE
        WidgetThemeMode.SYSTEM -> if (isSystemDark) WidgetThemeShell.BLUE else WidgetThemeShell.YELLOW
    }

    /**
     * Resolves a high-contrast [Palette] combining the user's selected theme shell
     * with accurate power-state indicators (green/red status capsule + bulb visuals).
     */
    fun resolvePalette(
        themeMode: WidgetThemeMode,
        kind: State,
        isSystemDark: Boolean = false
    ): Palette {
        val shell = resolveShell(themeMode, kind, isSystemDark)

        // Exact legacy palettes when shell matches the natural dynamic state
        if (shell == WidgetThemeShell.YELLOW && kind == State.ON) return ON
        if (shell == WidgetThemeShell.BLUE && kind == State.OFF) return OFF
        if (shell == WidgetThemeShell.GRAY && kind == State.EMERGENCY) return EMERGENCY
        if (shell == WidgetThemeShell.GRAY &&
            (kind == State.NOT_CONFIGURED || kind == State.NO_DATA || kind == State.UNKNOWN)
        ) {
            return NEUTRAL
        }

        val shellBase = when (shell) {
            WidgetThemeShell.YELLOW -> ON
            WidgetThemeShell.BLUE -> OFF
            WidgetThemeShell.GRAY -> if (kind == State.ON || kind == State.OFF) {
                NEUTRAL.copy(
                    barFill = GRAY_ACTIVE_BAR_FILL,
                    thumbBorder = GRAY_ACTIVE_BAR_FILL
                )
            } else {
                NEUTRAL
            }
        }

        val isDarkShell = shell == WidgetThemeShell.BLUE

        val capsuleBg: Long
        val capsuleText: Long
        val capsuleDot: Long
        when (kind) {
            State.ON -> {
                capsuleDot = DOT_GREEN
                if (isDarkShell) {
                    capsuleBg = CAPSULE_ON_DARK_BG
                    capsuleText = CAPSULE_ON_DARK_TEXT
                } else {
                    capsuleBg = ON.capsuleBg
                    capsuleText = ON.capsuleText
                }
            }
            State.OFF -> {
                if (isDarkShell) {
                    capsuleBg = OFF.capsuleBg
                    capsuleText = OFF.capsuleText
                    capsuleDot = DOT_RED_DARK_GRAY
                } else {
                    capsuleBg = CAPSULE_OFF_LIGHT_BG
                    capsuleText = CAPSULE_OFF_LIGHT_TEXT
                    capsuleDot = DOT_RED_LIGHT_ON
                }
            }
            State.EMERGENCY -> {
                if (isDarkShell) {
                    capsuleBg = OFF.capsuleBg
                    capsuleText = OFF.capsuleText
                    capsuleDot = DOT_RED_DARK_GRAY
                } else {
                    capsuleBg = EMERGENCY.capsuleBg
                    capsuleText = EMERGENCY.capsuleText
                    capsuleDot = if (shell == WidgetThemeShell.YELLOW) DOT_RED_LIGHT_ON else DOT_RED_DARK_GRAY
                }
            }
            State.NOT_CONFIGURED, State.NO_DATA, State.UNKNOWN -> {
                capsuleDot = DOT_GRAY
                if (isDarkShell) {
                    capsuleBg = CAPSULE_NEUTRAL_DARK_BG
                    capsuleText = CAPSULE_NEUTRAL_DARK_TEXT
                } else {
                    capsuleBg = NEUTRAL.capsuleBg
                    capsuleText = NEUTRAL.capsuleText
                }
            }
        }

        val bulbSource = when (kind) {
            State.ON -> ON
            State.OFF -> OFF
            State.EMERGENCY -> if (isDarkShell) {
                EMERGENCY.copy(bulbColor = 0xFFFCA5A5L, bulbRing = 0xFFFCA5A5L, bulbBase = 0xFFFCA5A5L)
            } else {
                EMERGENCY
            }
            State.NOT_CONFIGURED, State.NO_DATA, State.UNKNOWN -> if (isDarkShell) {
                NEUTRAL.copy(bulbColor = 0xFFA5ADD8L, bulbRing = 0xFFA5ADD8L, bulbBase = 0xFFA5ADD8L)
            } else {
                NEUTRAL
            }
        }

        return shellBase.copy(
            capsuleBg = capsuleBg,
            capsuleText = capsuleText,
            capsuleDot = capsuleDot,
            bulbColor = bulbSource.bulbColor,
            bulbHalo = bulbSource.bulbHalo,
            bulbRing = bulbSource.bulbRing,
            bulbBase = bulbSource.bulbBase
        )
    }
}
