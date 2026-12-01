package app.archivefetcher.addon

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddonSourcesTest {
    private fun manifest(vararg types: String) = AddonManifest(
        spec = 1, id = "a", name = "A", version = "1",
        categories = listOf(
            ManifestCategory("c", "C", listOf(ManifestConsole("x", "X", types.map { ManifestCollection("t", ManifestSource(type = it)) }))),
        ),
    )

    @Test
    fun `an addon with an Internet Archive collection is recognised`() {
        assertTrue(manifest("http-directory", "archive.org-item").usesInternetArchive)
    }

    @Test
    fun `an addon with only other sources is not`() {
        assertFalse(manifest("http-directory", "file-list", "files").usesInternetArchive)
        assertFalse(manifest().usesInternetArchive)
    }
}
