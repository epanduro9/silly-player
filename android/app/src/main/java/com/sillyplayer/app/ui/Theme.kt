package com.sillyplayer.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.sillyplayer.app.data.AppThemeId
import com.sillyplayer.app.data.PlayerStyle

data class Palette(
    val bg: Color,
    val surface: Color,
    val card: Color,
    val accent: Color,
    val accent2: Color,
    val onAccent: Color,
    val text: Color,
    val muted: Color,
    val isLight: Boolean
)

fun paletteFor(id: AppThemeId): Palette = when (id) {
    AppThemeId.PASTEL_DREAM -> Palette(
        bg = Color(0xFF1E1B26), surface = Color(0xFF2A2636), card = Color(0xFF322D42),
        accent = Color(0xFFF5A8C4), accent2 = Color(0xFFC3B2F5), onAccent = Color(0xFF2A1A22),
        text = Color(0xFFF2EDF7), muted = Color(0xFFA89FB8), isLight = false
    )
    AppThemeId.COTTON_CANDY -> Palette(
        bg = Color(0xFFFFF8FA), surface = Color(0xFFFFFFFF), card = Color(0xFFFDEEF3),
        accent = Color(0xFFF27EA9), accent2 = Color(0xFF8FB8F5), onAccent = Color(0xFF4A1F2E),
        text = Color(0xFF3A2E35), muted = Color(0xFF75636D), isLight = true
    )
    AppThemeId.MIDNIGHT -> Palette(
        bg = Color(0xFF0B1226), surface = Color(0xFF131C38), card = Color(0xFF1A2547),
        accent = Color(0xFF4D8DFF), accent2 = Color(0xFF7DD3FC), onAccent = Color(0xFF06101F),
        text = Color(0xFFE8EEFB), muted = Color(0xFF8B98B8), isLight = false
    )
    AppThemeId.MATCHA -> Palette(
        bg = Color(0xFFF7F5EA), surface = Color(0xFFFFFFFF), card = Color(0xFFEDF2E2),
        accent = Color(0xFF6A9A5B), accent2 = Color(0xFFA8C686), onAccent = Color(0xFF14301D),
        text = Color(0xFF2F3327), muted = Color(0xFF646B5C), isLight = true
    )
    AppThemeId.SUNSET -> Palette(
        bg = Color(0xFF2B1A12), surface = Color(0xFF3A241A), card = Color(0xFF4A2E20),
        accent = Color(0xFFFF8A4C), accent2 = Color(0xFFFFB37A), onAccent = Color(0xFF2B150C),
        text = Color(0xFFFDF0E4), muted = Color(0xFFC09A80), isLight = false
    )
    AppThemeId.TVA -> Palette(
        bg = Color(0xFF3B2314), surface = Color(0xFF4A2E1B), card = Color(0xFF5A3A22),
        accent = Color(0xFFE8712A), accent2 = Color(0xFFF5E6C8), onAccent = Color(0xFF2B1808),
        text = Color(0xFFF5E6C8), muted = Color(0xFFC8A882), isLight = false
    )
    // v2.6 themes, from the owner's approved mockups (Dec 14). The gradient /
    // motif backdrops live in ThemeDecor.kt; these are the flat colours
    // cards, bars and text sit on.
    AppThemeId.OCEAN -> Palette(
        // Deep teal-to-navy water, aqua/mint accents, white text.
        bg = Color(0xFF07304A), surface = Color(0xFF0A3D59), card = Color(0xFF0E4E6B),
        accent = Color(0xFF5EEAD4), accent2 = Color(0xFF38BDF8), onAccent = Color(0xFF04303A),
        text = Color(0xFFF2FBFF), muted = Color(0xFFA8D8E8), isLight = false
    )
    AppThemeId.SNOW -> Palette(
        // v2.7 upgrade: deeper ice blues so cards and accents actually
        // read against the backdrop (v2.6 was pale-on-pale — the owner
        // called it bland next to Ocean/Frutiger). Frosted cards, a
        // stronger steel-blue accent, darker muted text.
        bg = Color(0xFFE3F0FB), surface = Color(0xFFFFFFFF), card = Color(0xFFCFE4F6),
        accent = Color(0xFF2E6FD8), accent2 = Color(0xFF7FB2E5), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFF16324F), muted = Color(0xFF4E6E8F), isLight = true
    )
    AppThemeId.NATURE -> Palette(
        // Forest green with cream text; cards a lighter leaf green (the
        // mockup's cream cards would need dark text on card surfaces,
        // which the shared components do not model — cream is accent2).
        bg = Color(0xFF1E4D2E), surface = Color(0xFF265C38), card = Color(0xFF2F6B3E),
        accent = Color(0xFF8BD17C), accent2 = Color(0xFFF3E9CF), onAccent = Color(0xFF14301D),
        text = Color(0xFFF7F0DC), muted = Color(0xFFB9CFA8), isLight = false
    )
    AppThemeId.CLOUD -> Palette(
        // Pastel sky blue fading to pink (backdrop), white pill cards.
        bg = Color(0xFFD9EEFB), surface = Color(0xFFFFFFFF), card = Color(0xFFFFFFFF),
        accent = Color(0xFF7FB2E5), accent2 = Color(0xFFF7B8D0), onAccent = Color(0xFF1B2A4A),
        text = Color(0xFF1B2A4A), muted = Color(0xFF526A8C), isLight = true
    )
    AppThemeId.FRUTIGER_AERO -> Palette(
        // Glossy aqua glass over sky blue, grass-green second accent.
        bg = Color(0xFFCDEFF7), surface = Color(0xFFE8FBFF), card = Color(0xFFBDEBF5),
        accent = Color(0xFF0FA3C8), accent2 = Color(0xFF5FBF4D), onAccent = Color(0xFF04303A),
        text = Color(0xFF083B57), muted = Color(0xFF3D6A82), isLight = true
    )
    // v2.7 themes, from the owner's approved mockups (Dec 14).
    AppThemeId.GALAXY -> Palette(
        // Deep indigo space, nebula violet, warm gold accents.
        bg = Color(0xFF14102E), surface = Color(0xFF1E1842), card = Color(0xFF2A2158),
        accent = Color(0xFFF2C879), accent2 = Color(0xFFB79CED), onAccent = Color(0xFF2A1A08),
        text = Color(0xFFF4F0FF), muted = Color(0xFFA79BC8), isLight = false
    )
    AppThemeId.SAKURA -> Palette(
        // Blush cream, white cards, warm brown text, blossom pink.
        bg = Color(0xFFFDF3F0), surface = Color(0xFFFFFFFF), card = Color(0xFFFBE9E4),
        accent = Color(0xFFD96C85), accent2 = Color(0xFFF4C6D4), onAccent = Color(0xFF4A1F2E),
        text = Color(0xFF4A2E2A), muted = Color(0xFF7F6259), isLight = true
    )
    AppThemeId.VAPORWAVE -> Palette(
        // Deep purple night, neon pink + cyan.
        bg = Color(0xFF1B0533), surface = Color(0xFF2A0A4A), card = Color(0xFF34125C),
        accent = Color(0xFFFF2E9A), accent2 = Color(0xFF00E5FF), onAccent = Color(0xFF2A0A1E),
        text = Color(0xFFF5EFFF), muted = Color(0xFFB79CE0), isLight = false
    )
    AppThemeId.RAINY_DAY -> Palette(
        // Dusk slate window glass, warm amber lamp glow.
        bg = Color(0xFF26313D), surface = Color(0xFF313E4C), card = Color(0xFF3A4A5A),
        accent = Color(0xFFF2B25C), accent2 = Color(0xFF9FB6C9), onAccent = Color(0xFF2A1A08),
        text = Color(0xFFF2F5F8), muted = Color(0xFFA8B8C6), isLight = false
    )
    // v2.8 themes, from the owner's approved mockups (Dec 14).
    AppThemeId.COZY_CAFE -> Palette(
        // Cream walls, coffee brown text, caramel accent.
        bg = Color(0xFFF7EFE3), surface = Color(0xFFFFFAF2), card = Color(0xFFF3E4D0),
        accent = Color(0xFFB07A45), accent2 = Color(0xFFD9A05B), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFF4A3220), muted = Color(0xFF7D6249), isLight = true
    )
    AppThemeId.PIXEL_ARCADE -> Palette(
        // 8-bit navy night, neon pink + cyan, yellow highlights.
        bg = Color(0xFF0A0A2E), surface = Color(0xFF14143C), card = Color(0xFF1B1B4A),
        accent = Color(0xFFFF4FA3), accent2 = Color(0xFF2EE6E6), onAccent = Color(0xFF2A0A1E),
        text = Color(0xFFF5F5FF), muted = Color(0xFF9AA3D9), isLight = false
    )
    AppThemeId.V8_ENGINE -> Palette(
        // Charcoal + chrome, racing red accent, amber warning lights.
        bg = Color(0xFF17181C), surface = Color(0xFF212228), card = Color(0xFF2A2C33),
        accent = Color(0xFFE63B2E), accent2 = Color(0xFFF2A93B), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFFF2F3F5), muted = Color(0xFF9BA1AD), isLight = false
    )
    AppThemeId.COMMAND_CENTER -> Palette(
        // Mission-control dark slate, HUD cyan + green, amber alerts.
        bg = Color(0xFF0C1418), surface = Color(0xFF122027), card = Color(0xFF182A33),
        accent = Color(0xFF35D0F5), accent2 = Color(0xFF3DDC84), onAccent = Color(0xFF06222B),
        text = Color(0xFFE6F4F8), muted = Color(0xFF84A3B0), isLight = false
    )
    AppThemeId.AQUA -> Palette(
        // Early-2000s gel: pinstripe white-blue, candy aqua, graphite text.
        bg = Color(0xFFE8EEF4), surface = Color(0xFFF4F8FC), card = Color(0xFFDCE9F5),
        accent = Color(0xFF2E9BE6), accent2 = Color(0xFF7ED3F7), onAccent = Color(0xFF0B2A44),
        text = Color(0xFF2B3440), muted = Color(0xFF57687A), isLight = true
    )
    AppThemeId.METRO -> Palette(
        // Flat bold tiles on near-black, cyan/magenta/lime blocks.
        bg = Color(0xFF101014), surface = Color(0xFF1A1A20), card = Color(0xFF22222B),
        accent = Color(0xFF00A8E8), accent2 = Color(0xFFE83E8C), onAccent = Color(0xFF06121F),
        text = Color(0xFFFFFFFF), muted = Color(0xFF9A9AA8), isLight = false
    )
    AppThemeId.AURORA -> Palette(
        // Deep night teal, aurora green/violet ribbons, icy text.
        bg = Color(0xFF0A1622), surface = Color(0xFF10222F), card = Color(0xFF16303F),
        accent = Color(0xFF3DDC9E), accent2 = Color(0xFF9B6BFF), onAccent = Color(0xFF06231A),
        text = Color(0xFFEAF6F2), muted = Color(0xFF8FB3AD), isLight = false
    )
    AppThemeId.MOUNTAIN_RIVER -> Palette(
        // Alpine sky, pine valley greens, turquoise river accent.
        bg = Color(0xFFDFF2F7), surface = Color(0xFFFFFFFF), card = Color(0xFFE4F3EC),
        accent = Color(0xFF12A5B4), accent2 = Color(0xFF2E7D5B), onAccent = Color(0xFF04303A),
        text = Color(0xFF17352E), muted = Color(0xFF4A6A60), isLight = true
    )
    AppThemeId.ON_THE_MOON -> Palette(
        // Black sky, lunar grey, Earth blue accent.
        bg = Color(0xFF0A0A0E), surface = Color(0xFF16161D), card = Color(0xFF202028),
        accent = Color(0xFF4FA8E8), accent2 = Color(0xFFC9CDD6), onAccent = Color(0xFF06121F),
        text = Color(0xFFF2F3F7), muted = Color(0xFF9AA0AE), isLight = false
    )
    AppThemeId.MOONLIGHT -> Palette(
        // Indigo night, moon gold, lavender clouds.
        bg = Color(0xFF141733), surface = Color(0xFF1D2147), card = Color(0xFF272C59),
        accent = Color(0xFFF2D98C), accent2 = Color(0xFFB7A8E8), onAccent = Color(0xFF2A2008),
        text = Color(0xFFF5F2E8), muted = Color(0xFFA8A4C8), isLight = false
    )
    // v3.9 pals themes — palettes match Web v8 exactly. Original
    // colors/motifs/ears drawn in code; no copied art or logos.
    AppThemeId.CHIIKAWA -> Palette(
        bg = Color(0xFFFFF6EE), surface = Color(0xFFFFFDF9), card = Color(0xFFFFE9EE),
        accent = Color(0xFFE56B9A), accent2 = Color(0xFF8FD0C5), onAccent = Color(0xFF4A1F2E),
        text = Color(0xFF4A3436), muted = Color(0xFF7D6268), isLight = true
    )
    AppThemeId.HACHIWARE -> Palette(
        bg = Color(0xFFEEF4FD), surface = Color(0xFFFFFFFF), card = Color(0xFFDCEBFB),
        accent = Color(0xFF4A7FD6), accent2 = Color(0xFFF2C879), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFF26324A), muted = Color(0xFF5A6F8C), isLight = true
    )
    AppThemeId.USAGI -> Palette(
        bg = Color(0xFFFFF8E6), surface = Color(0xFFFFFDF4), card = Color(0xFFFFEFC4),
        accent = Color(0xFFE89B1C), accent2 = Color(0xFFF28B5E), onAccent = Color(0xFF4A2E08),
        text = Color(0xFF4A3A1E), muted = Color(0xFF7F6C42), isLight = true
    )
    AppThemeId.MOMONGA -> Palette(
        bg = Color(0xFFF3EEFC), surface = Color(0xFFFDFAFF), card = Color(0xFFE6DCF7),
        accent = Color(0xFF8A6FD6), accent2 = Color(0xFFF2A8C4), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFF3A2E52), muted = Color(0xFF6D6194), isLight = true
    )
    AppThemeId.CINNAMOROLL -> Palette(
        bg = Color(0xFFE8F4FD), surface = Color(0xFFFFFFFF), card = Color(0xFFD8ECFB),
        accent = Color(0xFF5AA9E6), accent2 = Color(0xFFF2C48D), onAccent = Color(0xFF0B2A44),
        text = Color(0xFF2E4256), muted = Color(0xFF4F6F88), isLight = true
    )
    // v4.0 Ghibli-inspired themes — palettes match Web v10 exactly.
    // Inspired-by colours/motifs drawn in code; no copied art or logos.
    AppThemeId.TOTORO_FOREST -> Palette(
        bg = Color(0xFF1D3A24), surface = Color(0xFF274A2E), card = Color(0xFF2F5A38),
        accent = Color(0xFF9ED67E), accent2 = Color(0xFFE8C872), onAccent = Color(0xFF14301D),
        text = Color(0xFFF2F7E8), muted = Color(0xFFB9CFA8), isLight = false
    )
    AppThemeId.SPIRITED_BATHHOUSE -> Palette(
        bg = Color(0xFF431A12), surface = Color(0xFF57241A), card = Color(0xFF6B2F1E),
        accent = Color(0xFFF2A93B), accent2 = Color(0xFFE4572E), onAccent = Color(0xFF2B1508),
        text = Color(0xFFFFF3E0), muted = Color(0xFFE8BC96), isLight = false
    )
    AppThemeId.HOWL_CASTLE -> Palette(
        bg = Color(0xFFDFE4F7), surface = Color(0xFFF4F2FB), card = Color(0xFFE6E0F5),
        accent = Color(0xFF5A6FD0), accent2 = Color(0xFFE88BB0), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFF2E3352), muted = Color(0xFF5D6288), isLight = true
    )
    AppThemeId.KIKI_DELIVERY -> Palette(
        bg = Color(0xFFFBEEDD), surface = Color(0xFFFFFAF2), card = Color(0xFFF7DFC8),
        accent = Color(0xFFC93B3B), accent2 = Color(0xFF2E6F8E), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFF4A2C22), muted = Color(0xFF85614F), isLight = true
    )
    AppThemeId.PONYO_OCEAN -> Palette(
        bg = Color(0xFF0A4D80), surface = Color(0xFF0F5F96), card = Color(0xFF14638F),
        accent = Color(0xFFFF8A5C), accent2 = Color(0xFF7DD3FC), onAccent = Color(0xFF40160A),
        text = Color(0xFFF2FBFF), muted = Color(0xFFBFE3F5), isLight = false
    )
    AppThemeId.LAPUTA_SKY -> Palette(
        bg = Color(0xFF101C30), surface = Color(0xFF182842), card = Color(0xFF21365A),
        accent = Color(0xFF64D8CB), accent2 = Color(0xFFF2D98C), onAccent = Color(0xFF06231F),
        text = Color(0xFFEAF4FF), muted = Color(0xFFA8C2DE), isLight = false
    )
    AppThemeId.MONONOKE_FOREST -> Palette(
        bg = Color(0xFFDCE8D8), surface = Color(0xFFF2F6EC), card = Color(0xFFCFE0C8),
        accent = Color(0xFF35704A), accent2 = Color(0xFF8A6D3B), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFF24382A), muted = Color(0xFF4F6B58), isLight = true
    )
    AppThemeId.ARRIETTY_GARDEN -> Palette(
        bg = Color(0xFFF7F0D4), surface = Color(0xFFFFFDF0), card = Color(0xFFEFE6BC),
        accent = Color(0xFF5C7A1E), accent2 = Color(0xFFE88BB0), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFF3D4423), muted = Color(0xFF666E45), isLight = true
    )
    AppThemeId.WHISPER_HEART -> Palette(
        bg = Color(0xFF3D2817), surface = Color(0xFF4F3520), card = Color(0xFF614228),
        accent = Color(0xFFE8A84C), accent2 = Color(0xFFC96F4A), onAccent = Color(0xFF2B1808),
        text = Color(0xFFFBEEDD), muted = Color(0xFFDCB98F), isLight = false
    )
    AppThemeId.WIND_RISES -> Palette(
        bg = Color(0xFFF7E3B8), surface = Color(0xFFFFF8E6), card = Color(0xFFF2D9A0),
        accent = Color(0xFF9A621F), accent2 = Color(0xFF5E8A6B), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFF4A3418), muted = Color(0xFF7D5F36), isLight = true
    )
}

val LocalPalette = staticCompositionLocalOf { paletteFor(AppThemeId.PASTEL_DREAM) }

@Composable
fun NavidromePlayerTheme(themeId: AppThemeId, content: @Composable () -> Unit) {
    val p = paletteFor(themeId)
    val scheme = if (p.isLight) {
        lightColorScheme(
            primary = p.accent, onPrimary = p.onAccent,
            background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text,
            surfaceVariant = p.card, onSurfaceVariant = p.muted,
            secondary = p.accent2
        )
    } else {
        darkColorScheme(
            primary = p.accent, onPrimary = p.onAccent,
            background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text,
            surfaceVariant = p.card, onSurfaceVariant = p.muted,
            secondary = p.accent2
        )
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/**
 * Display-name map by build variant: the public flavor renames the
 * character/film-inspired themes; the personal build keeps the names
 * below. Enum ids never change — only labels — so saved settings
 * survive a rename, and painters are untouched.
 */
val publicThemeNames: Map<AppThemeId, String> = mapOf(
    AppThemeId.CHIIKAWA to "Tiny Bear",
    AppThemeId.HACHIWARE to "Blue Cat Pal",
    AppThemeId.USAGI to "Bunny Pal",
    AppThemeId.MOMONGA to "Flying Squirrel",
    AppThemeId.CINNAMOROLL to "Cinnamon Pup",
    AppThemeId.TOTORO_FOREST to "Camphor Forest",
    AppThemeId.SPIRITED_BATHHOUSE to "Lantern Bathhouse",
    AppThemeId.HOWL_CASTLE to "Wandering Castle",
    AppThemeId.KIKI_DELIVERY to "Seaside Bakery",
    AppThemeId.PONYO_OCEAN to "Red Wave Ocean",
    AppThemeId.LAPUTA_SKY to "Sky Island",
    AppThemeId.MONONOKE_FOREST to "Kodama Forest",
    AppThemeId.ARRIETTY_GARDEN to "Tiny Garden",
    AppThemeId.WHISPER_HEART to "Antique Shop",
    AppThemeId.WIND_RISES to "Golden Sky Flight",
    AppThemeId.TVA to "Retro Time Monitor"
)
val publicStyleNames: Map<PlayerStyle, String> = mapOf(
    PlayerStyle.TVA_MONITOR to "Retro Time Monitor",
    PlayerStyle.TVA_TEMPAD to "Retro Handheld",
    PlayerStyle.CHIIKAWA_MEADOW to "Tiny Bear Meadow",
    PlayerStyle.HACHIWARE_STARS to "Blue Cat Stars",
    PlayerStyle.USAGI_BOUNCE to "Bunny Bounce",
    PlayerStyle.MOMONGA_GLIDE to "Flying Squirrel Glide",
    PlayerStyle.CINNAMOROLL_CAFE to "Cinnamon Pup Café",
    PlayerStyle.TOTORO_HOLLOW to "Camphor Hollow",
    PlayerStyle.BATHHOUSE_LANTERNS to "Lantern Bathhouse",
    PlayerStyle.HOWL_TURRET to "Wandering Turret",
    PlayerStyle.KIKI_BAKERY to "Seaside Bakery",
    PlayerStyle.PONYO_WAVE to "Red Wave",
    PlayerStyle.LAPUTA_ISLAND to "Sky Island",
    PlayerStyle.MONONOKE_KODAMA to "Kodama Ring",
    PlayerStyle.ARRIETTY_CLOVER to "Tiny Clover",
    PlayerStyle.WHISPER_WINDOW to "Antique Window",
    PlayerStyle.WIND_FLIGHT to "Golden Flight"
)

fun themeDisplayName(
    id: AppThemeId,
    publicVariant: Boolean = com.sillyplayer.app.data.AppConfig.publicVariant
): String =
    if (publicVariant) publicThemeNames[id] ?: personalThemeName(id)
    else personalThemeName(id)

private fun personalThemeName(id: AppThemeId): String = when (id) {
    AppThemeId.PASTEL_DREAM -> "Pastel Dream"
    AppThemeId.COTTON_CANDY -> "Cotton Candy"
    AppThemeId.MIDNIGHT -> "Midnight"
    AppThemeId.MATCHA -> "Matcha"
    AppThemeId.SUNSET -> "Sunset"
    AppThemeId.TVA -> "TVA"
    AppThemeId.OCEAN -> "Ocean"
    AppThemeId.SNOW -> "Snow"
    AppThemeId.NATURE -> "Nature"
    AppThemeId.CLOUD -> "Cloud"
    AppThemeId.FRUTIGER_AERO -> "Frutiger Aero"
    AppThemeId.GALAXY -> "Galaxy"
    AppThemeId.SAKURA -> "Sakura"
    AppThemeId.VAPORWAVE -> "Vaporwave"
    AppThemeId.RAINY_DAY -> "Rainy Day"
    AppThemeId.COZY_CAFE -> "Cozy Café"
    AppThemeId.PIXEL_ARCADE -> "Pixel Arcade"
    AppThemeId.V8_ENGINE -> "V8 Engine"
    AppThemeId.COMMAND_CENTER -> "Command Center"
    AppThemeId.AQUA -> "Aqua"
    AppThemeId.METRO -> "Metro"
    AppThemeId.AURORA -> "Aurora"
    AppThemeId.MOUNTAIN_RIVER -> "Mountain River"
    AppThemeId.ON_THE_MOON -> "On the Moon"
    AppThemeId.MOONLIGHT -> "Moonlight"
    AppThemeId.CHIIKAWA -> "Chiikawa"
    AppThemeId.HACHIWARE -> "Hachiware"
    AppThemeId.USAGI -> "Usagi"
    AppThemeId.MOMONGA -> "Momonga"
    AppThemeId.CINNAMOROLL -> "Cinnamoroll"
    AppThemeId.TOTORO_FOREST -> "Totoro Forest"
    AppThemeId.SPIRITED_BATHHOUSE -> "Spirited Bathhouse"
    AppThemeId.HOWL_CASTLE -> "Howl's Moving Castle"
    AppThemeId.KIKI_DELIVERY -> "Kiki's Delivery"
    AppThemeId.PONYO_OCEAN -> "Ponyo Ocean"
    AppThemeId.LAPUTA_SKY -> "Laputa Sky Castle"
    AppThemeId.MONONOKE_FOREST -> "Princess Mononoke Forest"
    AppThemeId.ARRIETTY_GARDEN -> "Arrietty Garden"
    AppThemeId.WHISPER_HEART -> "Whisper of the Heart"
    AppThemeId.WIND_RISES -> "The Wind Rises"
}

fun themeDescription(id: AppThemeId): String = when (id) {
    AppThemeId.PASTEL_DREAM -> "Dark charcoal with pink & lavender"
    AppThemeId.COTTON_CANDY -> "Light with soft pink & baby blue"
    AppThemeId.MIDNIGHT -> "Deep navy with electric blue accents"
    AppThemeId.MATCHA -> "Soft cream with sage green accents"
    AppThemeId.SUNSET -> "Warm brown with orange & coral accents"
    AppThemeId.TVA -> "Warm brown, burnt orange & cream"
    AppThemeId.OCEAN -> "Deep teal waves, bubbles & aqua glow"
    AppThemeId.SNOW -> "Icy blue-white, frosted glass & snowflakes"
    AppThemeId.NATURE -> "Forest green & cream with leaf motifs"
    AppThemeId.CLOUD -> "Pastel sky, fluffy clouds & a little rainbow"
    AppThemeId.FRUTIGER_AERO -> "Glossy aqua glass, droplets, fish & grass"
    AppThemeId.GALAXY -> "Indigo nebula, twinkling stars & gold"
    AppThemeId.SAKURA -> "Blush cream, blossom branches & falling petals"
    AppThemeId.VAPORWAVE -> "Neon grid, striped sun & chrome palms"
    AppThemeId.RAINY_DAY -> "Rain-streaked window, droplets & warm lamp glow"
    AppThemeId.COZY_CAFE -> "Cream & caramel, string lights & steaming coffee"
    AppThemeId.PIXEL_ARCADE -> "8-bit navy, pixel stars, hearts & grass"
    AppThemeId.V8_ENGINE -> "Charcoal & chrome, tachometer & exhaust flames"
    AppThemeId.COMMAND_CENTER -> "Mission-control HUD, radar & system monitors"
    AppThemeId.AQUA -> "Glossy gel buttons, pinstripes & brushed metal"
    AppThemeId.METRO -> "Flat bold tiles, huge type & live-tile flips"
    AppThemeId.AURORA -> "Flowing aurora ribbons & twinkling stars"
    AppThemeId.MOUNTAIN_RIVER -> "Snow-capped peaks, pine valley & turquoise river"
    AppThemeId.ON_THE_MOON -> "Black sky, cratered surface & glowing Earth"
    AppThemeId.MOONLIGHT -> "Huge full moon, drifting clouds & moon phases"
    AppThemeId.CHIIKAWA -> "Cream & blush pink, tiny ears & paw prints"
    AppThemeId.HACHIWARE -> "White & sky blue, starry cat-ear calm"
    AppThemeId.USAGI -> "Sunny cream & carrot orange, bouncy energy"
    AppThemeId.MOMONGA -> "Lavender dusk, gliding squirrel & acorns"
    AppThemeId.CINNAMOROLL -> "Sky blue & white, cinnamon swirls & clouds"
    AppThemeId.TOTORO_FOREST -> "Camphor hollow, soot sprites & god rays"
    AppThemeId.SPIRITED_BATHHOUSE -> "Lantern-lit bathhouse, steam & embers"
    AppThemeId.HOWL_CASTLE -> "Walking castle over lavender hills"
    AppThemeId.KIKI_DELIVERY -> "Coastal bakery, gulls & delivery flights"
    AppThemeId.PONYO_OCEAN -> "Curling waves, fish & a red ribbon of current"
    AppThemeId.LAPUTA_SKY -> "Floating islands over a sea of clouds"
    AppThemeId.MONONOKE_FOREST -> "Misty ancient forest & kodama spirits"
    AppThemeId.ARRIETTY_GARDEN -> "Giant clover, dewdrops & borrower props"
    AppThemeId.WHISPER_HEART -> "Antique-shop window, violin & sunset town"
    AppThemeId.WIND_RISES -> "Golden sky, biplane & paper planes"
}

/** The player style that matches a theme, or null when the theme has no
 *  dedicated style (picking it leaves the current style alone). Picking a
 *  v2.6 theme also switches to its style — that is what the mockups show —
 *  and the owner can still change the style afterwards in Settings. */
fun matchingPlayerStyle(id: AppThemeId): PlayerStyle? = when (id) {
    AppThemeId.OCEAN -> PlayerStyle.OCEAN_BUBBLE
    AppThemeId.SNOW -> PlayerStyle.SNOW_GLOBE
    AppThemeId.NATURE -> PlayerStyle.NATURE_WREATH
    AppThemeId.CLOUD -> PlayerStyle.CLOUD_REST
    AppThemeId.FRUTIGER_AERO -> PlayerStyle.FRUTIGER_AQUARIUM
    AppThemeId.GALAXY -> PlayerStyle.GALAXY_PLANET
    AppThemeId.SAKURA -> PlayerStyle.SAKURA_BLOSSOM
    AppThemeId.VAPORWAVE -> PlayerStyle.VAPORWAVE_RIDE
    AppThemeId.RAINY_DAY -> PlayerStyle.RAINY_GLASS
    AppThemeId.COZY_CAFE -> PlayerStyle.CAFE_CUP
    AppThemeId.PIXEL_ARCADE -> PlayerStyle.PIXEL_FRAME
    AppThemeId.V8_ENGINE -> PlayerStyle.V8_TACH
    AppThemeId.COMMAND_CENTER -> PlayerStyle.COMMAND_HUD
    AppThemeId.AQUA -> PlayerStyle.AQUA_GEL
    AppThemeId.METRO -> PlayerStyle.METRO_TILES
    AppThemeId.AURORA -> PlayerStyle.AURORA_ORB
    AppThemeId.MOUNTAIN_RIVER -> PlayerStyle.RIVER_FALLS
    AppThemeId.ON_THE_MOON -> PlayerStyle.EARTHRISE
    AppThemeId.MOONLIGHT -> PlayerStyle.MOON_PHASES
    AppThemeId.CHIIKAWA -> PlayerStyle.CHIIKAWA_MEADOW
    AppThemeId.HACHIWARE -> PlayerStyle.HACHIWARE_STARS
    AppThemeId.USAGI -> PlayerStyle.USAGI_BOUNCE
    AppThemeId.MOMONGA -> PlayerStyle.MOMONGA_GLIDE
    AppThemeId.CINNAMOROLL -> PlayerStyle.CINNAMOROLL_CAFE
    AppThemeId.TOTORO_FOREST -> PlayerStyle.TOTORO_HOLLOW
    AppThemeId.SPIRITED_BATHHOUSE -> PlayerStyle.BATHHOUSE_LANTERNS
    AppThemeId.HOWL_CASTLE -> PlayerStyle.HOWL_TURRET
    AppThemeId.KIKI_DELIVERY -> PlayerStyle.KIKI_BAKERY
    AppThemeId.PONYO_OCEAN -> PlayerStyle.PONYO_WAVE
    AppThemeId.LAPUTA_SKY -> PlayerStyle.LAPUTA_ISLAND
    AppThemeId.MONONOKE_FOREST -> PlayerStyle.MONONOKE_KODAMA
    AppThemeId.ARRIETTY_GARDEN -> PlayerStyle.ARRIETTY_CLOVER
    AppThemeId.WHISPER_HEART -> PlayerStyle.WHISPER_WINDOW
    AppThemeId.WIND_RISES -> PlayerStyle.WIND_FLIGHT
    else -> null
}

fun playerStyleDisplayName(
    style: PlayerStyle,
    publicVariant: Boolean = com.sillyplayer.app.data.AppConfig.publicVariant
): String =
    if (publicVariant) publicStyleNames[style] ?: personalStyleName(style)
    else personalStyleName(style)

private fun personalStyleName(style: PlayerStyle): String = when (style) {
    PlayerStyle.VINYL -> "Spinning vinyl"
    PlayerStyle.SQUARE -> "Square album art"
    PlayerStyle.TVA_MONITOR -> "TVA Monitor"
    PlayerStyle.TVA_TEMPAD -> "TVA TemPad"
    PlayerStyle.OCEAN_BUBBLE -> "Ocean bubble"
    PlayerStyle.SNOW_GLOBE -> "Snow globe"
    PlayerStyle.NATURE_WREATH -> "Nature wreath"
    PlayerStyle.CLOUD_REST -> "On a cloud"
    PlayerStyle.FRUTIGER_AQUARIUM -> "Frutiger aquarium"
    PlayerStyle.GALAXY_PLANET -> "Ringed planet"
    PlayerStyle.SAKURA_BLOSSOM -> "Blossom frame"
    PlayerStyle.VAPORWAVE_RIDE -> "Neon ride"
    PlayerStyle.RAINY_GLASS -> "Rainy glass"
    PlayerStyle.CAFE_CUP -> "Café cup"
    PlayerStyle.PIXEL_FRAME -> "Pixel frame"
    PlayerStyle.V8_TACH -> "Tachometer"
    PlayerStyle.COMMAND_HUD -> "Mission HUD"
    PlayerStyle.AQUA_GEL -> "Aqua gel"
    PlayerStyle.METRO_TILES -> "Metro tiles"
    PlayerStyle.AURORA_ORB -> "Aurora orb"
    PlayerStyle.RIVER_FALLS -> "Waterfall"
    PlayerStyle.EARTHRISE -> "Earthrise"
    PlayerStyle.MOON_PHASES -> "Moon phases"
    PlayerStyle.CHIIKAWA_MEADOW -> "Chiikawa Meadow"
    PlayerStyle.HACHIWARE_STARS -> "Hachiware Stars"
    PlayerStyle.USAGI_BOUNCE -> "Usagi Bounce"
    PlayerStyle.MOMONGA_GLIDE -> "Momonga Glide"
    PlayerStyle.CINNAMOROLL_CAFE -> "Cinnamoroll Café"
    PlayerStyle.TOTORO_HOLLOW -> "Totoro Hollow"
    PlayerStyle.BATHHOUSE_LANTERNS -> "Bathhouse Lanterns"
    PlayerStyle.HOWL_TURRET -> "Howl Turret"
    PlayerStyle.KIKI_BAKERY -> "Kiki Bakery"
    PlayerStyle.PONYO_WAVE -> "Ponyo Wave"
    PlayerStyle.LAPUTA_ISLAND -> "Laputa Island"
    PlayerStyle.MONONOKE_KODAMA -> "Mononoke Kodama"
    PlayerStyle.ARRIETTY_CLOVER -> "Arrietty Clover"
    PlayerStyle.WHISPER_WINDOW -> "Whisper Window"
    PlayerStyle.WIND_FLIGHT -> "Wind Flight"
}

fun playerStyleDescription(style: PlayerStyle): String = when (style) {
    PlayerStyle.VINYL -> "Artwork as the label of a spinning record"
    PlayerStyle.SQUARE -> "Plain square album art"
    PlayerStyle.TVA_MONITOR -> "Hanging oval screen with the ECG chart"
    PlayerStyle.TVA_TEMPAD -> "Chunky handheld device with spectrum bars"
    PlayerStyle.OCEAN_BUBBLE -> "Art in a glowing bubble ring, wavy progress"
    PlayerStyle.SNOW_GLOBE -> "Art inside a snow globe, snow falling"
    PlayerStyle.NATURE_WREATH -> "Art ringed by a leaf-and-vine wreath"
    PlayerStyle.CLOUD_REST -> "Art resting on a fluffy cloud"
    PlayerStyle.FRUTIGER_AQUARIUM -> "A living aquarium — fish swim past, rotate for the wide tank"
    PlayerStyle.GALAXY_PLANET -> "Art as a ringed planet under the stars"
    PlayerStyle.SAKURA_BLOSSOM -> "Art framed by blossom branches, petals falling"
    PlayerStyle.VAPORWAVE_RIDE -> "Neon grid highway into the city, light rushing past"
    PlayerStyle.RAINY_GLASS -> "Art behind a rain-streaked window"
    PlayerStyle.CAFE_CUP -> "Art with a steaming coffee cup & string lights"
    PlayerStyle.PIXEL_FRAME -> "Art in a chunky pixel frame, hero hopping below"
    PlayerStyle.V8_TACH -> "Art inside the RPM tachometer, needle revving"
    PlayerStyle.COMMAND_HUD -> "Art on the mission screen, radar sweeping"
    PlayerStyle.AQUA_GEL -> "Art in glossy gel with a dock & tap ripple"
    PlayerStyle.METRO_TILES -> "Art as a live tile, tiles flipping beside it"
    PlayerStyle.AURORA_ORB -> "Art in a glass orb under aurora ribbons"
    PlayerStyle.RIVER_FALLS -> "Art above a waterfall, river flowing below"
    PlayerStyle.EARTHRISE -> "Art in the glowing Earth over the lunar surface"
    PlayerStyle.MOON_PHASES -> "Art in the full moon, phases as it plays"
    PlayerStyle.CHIIKAWA_MEADOW -> "Tiny round ears & paw prints around the art"
    PlayerStyle.HACHIWARE_STARS -> "Pointy blue ears & twinkling stars around the art"
    PlayerStyle.USAGI_BOUNCE -> "Long bouncing ears & carrots around the art"
    PlayerStyle.MOMONGA_GLIDE -> "Round ears, acorns & a gliding arc around the art"
    PlayerStyle.CINNAMOROLL_CAFE -> "Floppy ears, clouds & cinnamon swirls around the art"
    PlayerStyle.TOTORO_HOLLOW -> "Art in the camphor hollow, soot sprites walk the branch"
    PlayerStyle.BATHHOUSE_LANTERNS -> "Art in a shoji window, lanterns light up as it plays"
    PlayerStyle.HOWL_TURRET -> "Art between walking turrets, hearth flames kindle"
    PlayerStyle.KIKI_BAKERY -> "Art under the bakery awning, parcel flies the route"
    PlayerStyle.PONYO_WAVE -> "Art inside the curling wave, droplet rides the crest"
    PlayerStyle.LAPUTA_ISLAND -> "Art on a floating island, crystals light in the rock"
    PlayerStyle.MONONOKE_KODAMA -> "Art in a mossy ring, kodama wake one by one"
    PlayerStyle.ARRIETTY_CLOVER -> "Art among giant clover, flowers bloom as it plays"
    PlayerStyle.WHISPER_WINDOW -> "Art in the antique-shop window, notes cross the staff"
    PlayerStyle.WIND_FLIGHT -> "Art in a porthole, plane flies the contrail arc"
}
