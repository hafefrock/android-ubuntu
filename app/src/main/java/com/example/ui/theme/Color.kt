package com.example.ui.theme

import androidx.compose.ui.graphics.Color

data class TerminalColorScheme(
    val id: String,
    val name: String,
    val subtitle: String,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accentSecondary: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val promptUser: Color,
    val promptPath: Color,
    val cursor: Color,
    val ansi16: List<Color>
)

object TerminalSchemes {
    val UbuntuYaru = TerminalColorScheme(
        id = "ubuntu",
        name = "Ubuntu Yaru",
        subtitle = "Aubergine gelap dengan aksen oranye Ubuntu",
        background = Color(0xFF100D12),
        surface = Color(0xFF1B161E),
        surfaceElevated = Color(0xFF28212C),
        border = Color(0xFF3C3242),
        textPrimary = Color(0xFFF5F0F6),
        textSecondary = Color(0xFFB6AAB9),
        accent = Color(0xFFE95420),
        accentSecondary = Color(0xFFFFA078),
        success = Color(0xFF8AE234),
        warning = Color(0xFFFCE94F),
        error = Color(0xFFEF2929),
        promptUser = Color(0xFF8AE234),
        promptPath = Color(0xFF8CD5E8),
        cursor = Color(0xFFF5F0F6),
        ansi16 = listOf(
            Color(0xFF2E3436), Color(0xFFCC0000), Color(0xFF4E9A06), Color(0xFFC4A000),
            Color(0xFF3465A4), Color(0xFF75507B), Color(0xFF06989A), Color(0xFFD3D7CF),
            Color(0xFF555753), Color(0xFFEF2929), Color(0xFF8AE234), Color(0xFFFCE94F),
            Color(0xFF729FCF), Color(0xFFAD7FA8), Color(0xFF34E2E2), Color(0xFFEEEEEC)
        )
    )

    val Emerald = TerminalColorScheme(
        id = "emerald",
        name = "Obsidian Emerald",
        subtitle = "Gelap presisi dengan aksen hijau fosfor",
        background = Color(0xFF0A0D10),
        surface = Color(0xFF11161C),
        surfaceElevated = Color(0xFF182028),
        border = Color(0xFF23303C),
        textPrimary = Color(0xFFE6EDF3),
        textSecondary = Color(0xFF8B9BA8),
        accent = Color(0xFF34D399),
        accentSecondary = Color(0xFF38BDF8),
        success = Color(0xFF34D399),
        warning = Color(0xFFFBBF24),
        error = Color(0xFFF87171),
        promptUser = Color(0xFF34D399),
        promptPath = Color(0xFF38BDF8),
        cursor = Color(0xFF34D399),
        ansi16 = listOf(
            Color(0xFF1E262E), Color(0xFFF87171), Color(0xFF34D399), Color(0xFFFBBF24),
            Color(0xFF60A5FA), Color(0xFFC084FC), Color(0xFF22D3EE), Color(0xFFD1DAE3),
            Color(0xFF64748B), Color(0xFFFCA5A5), Color(0xFF6EE7B7), Color(0xFFFDE68A),
            Color(0xFF93C5FD), Color(0xFFD8B4FE), Color(0xFF67E8F9), Color(0xFFF8FAFC)
        )
    )

    val TokyoNight = TerminalColorScheme(
        id = "tokyo",
        name = "Tokyo Night",
        subtitle = "Indigo malam dengan sian & ungu lembut",
        background = Color(0xFF1A1B26),
        surface = Color(0xFF1F2335),
        surfaceElevated = Color(0xFF292E42),
        border = Color(0xFF3B4261),
        textPrimary = Color(0xFFC0CAF5),
        textSecondary = Color(0xFF7A88CF),
        accent = Color(0xFF7AA2F7),
        accentSecondary = Color(0xFF7DCFFF),
        success = Color(0xFF9ECE6A),
        warning = Color(0xFFE0AF68),
        error = Color(0xFFF7768E),
        promptUser = Color(0xFF9ECE6A),
        promptPath = Color(0xFF7DCFFF),
        cursor = Color(0xFFC0CAF5),
        ansi16 = listOf(
            Color(0xFF15161E), Color(0xFFF7768E), Color(0xFF9ECE6A), Color(0xFFE0AF68),
            Color(0xFF7AA2F7), Color(0xFFBB9AF7), Color(0xFF7DCFFF), Color(0xFFA9B1D6),
            Color(0xFF414868), Color(0xFFF7768E), Color(0xFF9ECE6A), Color(0xFFE0AF68),
            Color(0xFF7AA2F7), Color(0xFFBB9AF7), Color(0xFF7DCFFF), Color(0xFFC0CAF5)
        )
    )

    val Dracula = TerminalColorScheme(
        id = "dracula",
        name = "Dracula",
        subtitle = "Arang lembut dengan aksen mint & lavender",
        background = Color(0xFF1E1F29),
        surface = Color(0xFF282A36),
        surfaceElevated = Color(0xFF343746),
        border = Color(0xFF44475A),
        textPrimary = Color(0xFFF8F8F2),
        textSecondary = Color(0xFF9BA4C4),
        accent = Color(0xFF50FA7B),
        accentSecondary = Color(0xFFBD93F9),
        success = Color(0xFF50FA7B),
        warning = Color(0xFFF1FA8C),
        error = Color(0xFFFF5555),
        promptUser = Color(0xFF50FA7B),
        promptPath = Color(0xFF8BE9FD),
        cursor = Color(0xFFF8F8F2),
        ansi16 = listOf(
            Color(0xFF21222C), Color(0xFFFF5555), Color(0xFF50FA7B), Color(0xFFF1FA8C),
            Color(0xFFBD93F9), Color(0xFFFF79C6), Color(0xFF8BE9FD), Color(0xFFF8F8F2),
            Color(0xFF6272A4), Color(0xFFFF6E6E), Color(0xFF69FF94), Color(0xFFFFFFA5),
            Color(0xFFD6ACFF), Color(0xFFFF92DF), Color(0xFFA4FFFF), Color(0xFFFFFFFF)
        )
    )

    val AmberCrt = TerminalColorScheme(
        id = "amber",
        name = "Amber CRT",
        subtitle = "Nuansa monitor klasik fosfor kuning hangat",
        background = Color(0xFF0E0B07),
        surface = Color(0xFF18130B),
        surfaceElevated = Color(0xFF231C11),
        border = Color(0xFF3A2E1B),
        textPrimary = Color(0xFFFFD180),
        textSecondary = Color(0xFFB38D52),
        accent = Color(0xFFFFB300),
        accentSecondary = Color(0xFFFFE082),
        success = Color(0xFFAEEA00),
        warning = Color(0xFFFFCA28),
        error = Color(0xFFFF6E40),
        promptUser = Color(0xFFFFB300),
        promptPath = Color(0xFFFFE082),
        cursor = Color(0xFFFFB300),
        ansi16 = listOf(
            Color(0xFF1E170D), Color(0xFFFF6E40), Color(0xFFAEEA00), Color(0xFFFFD740),
            Color(0xFFFFB74D), Color(0xFFFFAB91), Color(0xFFFFE082), Color(0xFFFFE8B3),
            Color(0xFF7D6239), Color(0xFFFF9E80), Color(0xFFCCFF90), Color(0xFFFFE57F),
            Color(0xFFFFCC80), Color(0xFFFFCCBC), Color(0xFFFFF59D), Color(0xFFFFF8E1)
        )
    )

    val all: List<TerminalColorScheme> = listOf(
        UbuntuYaru, Emerald, TokyoNight, Dracula, AmberCrt
    )

    fun byId(id: String): TerminalColorScheme =
        all.firstOrNull { it.id == id } ?: UbuntuYaru
}
