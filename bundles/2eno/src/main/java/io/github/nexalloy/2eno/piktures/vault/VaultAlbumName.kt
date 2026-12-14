package io.github.nexalloy.`2eno`.piktures.vault

/** The name of the Secret Space album that the photos of an album are moved to. */
internal object VaultAlbumName {
    /**
     * Albums that are no folder: all photos (100), favorites (130), QR codes (140), trash (160), 170 and the folder
     * tree (180), and the Secret box (16). Photos moved from them keep going to the Secret box.
     */
    private val notFolderTypes = setOf(16, 100, 130, 140, 160, 170, 180)

    /** The Secret Space album name for photos from an album of [type] named [name], or null for the Secret box. */
    fun of(type: Int, name: String?): String? {
        if (type in notFolderTypes) return null
        return name?.replace('/', '-')?.trim()?.takeIf { it.isNotEmpty() }
    }

    /**
     * The app stores a new album under the file name of its name: what follows the last `/`, without what follows
     * the last `.`. A final `.` keeps names with dots whole.
     */
    fun creationArgument(name: String) = if ('.' in name) "$name." else name

    fun matches(storedName: String?, name: String) = storedName?.trim().equals(name, ignoreCase = true)
}
