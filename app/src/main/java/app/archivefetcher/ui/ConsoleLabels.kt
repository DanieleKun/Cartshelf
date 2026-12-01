package app.archivefetcher.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * How consoles and makers look on the shelves: the short name printed on a cartridge (the one players use, "SNES",
 * "PS2"), the console name without its maker, and one colour per maker for the cartridge label.
 */
object ConsoleLabels {
    private val byId = mapOf(
        "nintendo-nes" to "NES", "nintendo-snes" to "SNES", "nintendo-64" to "N64", "nintendo-gb" to "GB",
        "nintendo-gbc" to "GBC", "nintendo-gba" to "GBA", "nintendo-ds" to "DS", "nintendo-dsi" to "DSi",
        "nintendo-3ds" to "3DS", "nintendo-gamecube" to "GC", "nintendo-wii" to "Wii", "nintendo-wii-u" to "Wii U",
        "nintendo-virtual-boy" to "VB", "nintendo-pokemon-mini" to "PM", "nintendo-fds" to "FDS",
        "sony-ps1" to "PS1", "sony-ps2" to "PS2", "sony-psp" to "PSP", "sony-ps3" to "PS3", "sony-vita" to "Vita",
        "microsoft-xbox" to "Xbox", "microsoft-xbox360" to "360",
        "sega-sg1000" to "SG", "sega-master-system" to "SMS", "sega-mega-drive" to "MD", "sega-32x" to "32X",
        "sega-game-gear" to "GG", "sega-cd" to "MCD", "sega-saturn" to "SAT", "sega-dreamcast" to "DC",
        "atari-2600" to "2600", "atari-5200" to "5200", "atari-7800" to "7800", "atari-lynx" to "Lynx",
        "atari-jaguar" to "JAG", "atari-jaguar-cd" to "JCD",
        "nec-pc-engine" to "PCE", "nec-pc-engine-cd" to "PCE CD", "nec-pc-fx" to "PC-FX", "nec-pc-98" to "PC-98",
        "snk-neo-geo" to "NEO", "snk-neo-geo-cd" to "NGCD", "snk-neo-geo-pocket" to "NGP", "snk-neo-geo-pocket-color" to "NGPC",
        "panasonic-3do" to "3DO", "philips-cdi" to "CD-i", "bandai-pippin" to "PIP", "bandai-wonderswan" to "WS",
        "bandai-wonderswan-color" to "WSC", "fujitsu-fm-towns" to "FMT",
        "arcade-mame" to "MAME", "arcade-fbneo" to "FBN", "arcade-konami-firebeat" to "FB", "arcade-konami-m2" to "M2",
        "arcade-konami-system-573" to "573", "arcade-konami-system-gv" to "GV", "arcade-konami-e-amusement" to "eA",
        "arcade-namco-system-246" to "246", "arcade-triforce" to "TRI", "arcade-sega-chihiro" to "CHI",
        "arcade-sega-lindbergh" to "LIN", "arcade-sega-naomi" to "NAO", "arcade-sega-naomi-2" to "NAO2",
        "arcade-sega-ringedge" to "RE", "arcade-sega-ringedge-2" to "RE2",
        "pc-dos" to "DOS", "pc-redump" to "PC", "pc-doom" to "DOOM", "apple-macintosh" to "MAC",
    )

    private val makerColors = mapOf(
        "nintendo" to Color(0xFFE5687B), "sony" to Color(0xFF6C9BEF), "microsoft" to Color(0xFF52B788),
        "sega" to Color(0xFF4CC3B5), "atari" to Color(0xFFE07A5F), "nec" to Color(0xFFD4A72C),
        "snk" to Color(0xFFE39B4B), "arcade" to Color(0xFF9CC25A), "computers" to Color(0xFF8FA3C2),
    )

    /** The short name for a cartridge: the usual abbreviation for known consoles, initials for the others. */
    fun label(consoleId: String, name: String): String = byId[consoleId] ?: monogramLetters(name)

    /** "Sega - Mega Drive / Genesis" → "Mega Drive / Genesis": on a shelf the maker is already said. */
    fun shortName(name: String): String = name.substringAfter(" - ", name).trim().ifEmpty { name }

    /** The colour of a maker's labels; makers the app does not know get a stable one from their id. */
    fun colorOf(categoryId: String): Color =
        makerColors[categoryId] ?: Palette.tiles[Math.floorMod(categoryId.hashCode(), Palette.tiles.size)]

    /** A cartridge outline: square corners at the bottom, the top right one cut round like a real cartridge. */
    val cartridgeShape = RoundedCornerShape(topStart = 8.dp, topEnd = 22.dp, bottomEnd = 8.dp, bottomStart = 8.dp)
}
