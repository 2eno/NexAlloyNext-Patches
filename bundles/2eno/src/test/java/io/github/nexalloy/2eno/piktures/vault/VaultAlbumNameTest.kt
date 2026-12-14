package io.github.nexalloy.`2eno`.piktures.vault

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VaultAlbumNameTest {
    /** What the app stores as the name of a new album: the file name without extension. */
    private fun storedName(argument: String): String {
        val slash = argument.lastIndexOf('/')
        if (slash == argument.length - 1) return ""
        val dot = argument.lastIndexOf('.').takeIf { it > slash } ?: argument.length
        return argument.substring(slash + 1, dot)
    }

    @Test
    fun foldersGetTheirOwnAlbum() {
        assertEquals("Urlaub 2024", VaultAlbumName.of(0, "Urlaub 2024"))
        assertEquals("Camera", VaultAlbumName.of(21, " Camera "))
        assertEquals("AC-DC", VaultAlbumName.of(0, "AC/DC"))
    }

    @Test
    fun albumsThatAreNoFolderKeepTheSecretBox() {
        listOf(16, 100, 130, 140, 160, 170, 180).forEach { assertNull(VaultAlbumName.of(it, "All photos")) }
        assertNull(VaultAlbumName.of(0, " "))
        assertNull(VaultAlbumName.of(0, null))
    }

    @Test
    fun theAppStoresTheWholeName() {
        listOf("Urlaub", "Urlaub 2024.05", "v1.2.3", ".hidden", "Ende.", "AC-DC").forEach {
            assertEquals(it, storedName(VaultAlbumName.creationArgument(it)))
        }
    }

    @Test
    fun findsAlbumsIgnoringCase() {
        assertTrue(VaultAlbumName.matches("urlaub ", "Urlaub"))
        assertFalse(VaultAlbumName.matches("Urlaub 2", "Urlaub"))
        assertFalse(VaultAlbumName.matches(null, "Urlaub"))
    }
}
