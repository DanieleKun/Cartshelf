package app.archivefetcher.data

/**
 * What a list shows for a file named the No-Intro / Redump way: the game's title on its own, and apart from it the
 * tags that tell its versions apart. "Sonic the Hedgehog 2 (Europe) (Rev 1).zip" reads "Sonic the Hedgehog 2", with
 * "Rev 1" next to the region the list already shows.
 */
object GameTitles {
    private val tag = Regex("""\s*[(\[]([^)\]]*)[)\]]""")
    private val spaces = Regex("""\s+""")
    private val languageCode = Regex("""[A-Z][a-z](-[A-Za-z]+)?""")

    /** The title without extension and without any bracketed tag; the plain name when nothing would be left. */
    fun displayTitle(fileName: String): String {
        val stem = RomNaming.stemOf(fileName)
        return tag.replace(stem, "").replace(spaces, " ").trim().ifEmpty { stem }
    }

    /** The bracketed tags that are not a region, a language list or a disc number, in the order they appear. */
    fun extraTags(fileName: String): List<String> =
        tag.findAll(RomNaming.stemOf(fileName))
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() && !isRegion(it) && !isLanguages(it) && !MultiDisc.hasDiscTag("x ($it)") }
            .toList()

    private fun isRegion(value: String) = RomNaming.regionsOf("x ($value)").isNotEmpty()

    private fun isLanguages(value: String) = value.split(',', '+').all { languageCode.matches(it.trim()) }
}
