package dev.silksong.launcher

import android.content.Context
import java.io.File

/**
 * Hollow Knight's own save layout, shared by Steam Cloud sync and the local
 * save-transfer screen.
 *
 * The Dual Souls runtime is a normal Hollow Knight Unity build, so its
 * persistentDataPath is the same external files directory we see here. It
 * keeps `userN.dat`, a version-suffixed twin `userN_<gameVersion>.dat` and a
 * global `shared.dat`; the game may load either the twin or the base file for
 * a slot. Backups (`*.bak*`) are deliberately left out of cloud and transfer.
 */
object HkSaves {
    const val GAME_VERSION = "1.5.12620"
    const val SLOTS = 4
    const val SHARED = "shared.dat"

    private val basePattern = Regex("""user[1-4]\.dat""")
    private val versionedPattern = Regex("""user[1-4]_${Regex.escape(GAME_VERSION)}\.dat""")
    private val slotPattern = Regex("""user([1-4])(?:_${Regex.escape(GAME_VERSION)})?\.dat""")

    /** The directory Unity reports as Application.persistentDataPath. */
    fun dir(context: Context): File = context.getExternalFilesDir(null) ?: context.filesDir

    fun isBase(name: String): Boolean = basePattern.matches(name)

    fun isVersioned(name: String): Boolean = versionedPattern.matches(name)

    /** Files that make up a save slot for the current Hollow Knight version. */
    fun isCloudFile(name: String): Boolean = isBase(name) || isVersioned(name)

    /** Files exported/imported by the local save-transfer feature. */
    fun isTransferFile(name: String): Boolean = isCloudFile(name) || name == SHARED

    fun slotOf(name: String): Int? = slotPattern.matchEntire(name)?.groupValues?.get(1)?.toIntOrNull()

    fun cloudFiles(dir: File): List<File> = files(dir, ::isCloudFile)

    fun transferFiles(dir: File): List<File> = files(dir, ::isTransferFile)

    private fun files(dir: File, allow: (String) -> Boolean): List<File> {
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && allow(it.name) }
            ?.sortedBy { it.name }
            .orEmpty()
    }

    /**
     * Hollow Knight looks for the version-suffixed twin; a base file without
     * its twin (or the reverse, e.g. a cloud file from another client) can make
     * the slot look empty or old. Fill in only the missing half of a pair,
     * keeping the existing half as the source of truth.
     */
    fun ensureVersionPairs(dir: File): Int {
        var created = 0
        for (slot in 1..SLOTS) {
            val base = File(dir, "user$slot.dat")
            val twin = File(dir, "user${slot}_${GAME_VERSION}.dat")
            val baseExists = base.isFile
            val twinExists = twin.isFile
            when {
                baseExists && !twinExists -> {
                    twin.writeBytes(base.readBytes())
                    twin.setLastModified(base.lastModified())
                    created++
                }
                twinExists && !baseExists -> {
                    base.writeBytes(twin.readBytes())
                    base.setLastModified(twin.lastModified())
                    created++
                }
            }
        }
        return created
    }
}
