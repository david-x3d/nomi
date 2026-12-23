package com.nomi.app.integration.photos

import java.io.File
import java.util.UUID

/**
 * Meal photos in Nomi's private storage, where no other app, gallery or cloud backup sees them.
 *
 * What arrives here was re-encoded by MealImagePreprocessor, so it carries no location, device or
 * time. Names are random for the same reason.
 */
class MealPhotoStore(private val directory: File) {
    fun save(bytes: ByteArray): String {
        require(bytes.isNotEmpty()) { "The photo is empty" }
        check(directory.isDirectory || directory.mkdirs()) { "Nomi couldn't store that photo." }
        val name = "${UUID.randomUUID()}.jpg"
        val partial = File(directory, "$name.part")
        try {
            partial.writeBytes(bytes)
            check(partial.renameTo(File(directory, name))) { "Nomi couldn't store that photo." }
        } finally {
            partial.delete()
        }
        return name
    }

    /** Null when the photo was deleted; its foods stay logged without it. */
    fun read(name: String): ByteArray? = file(name)?.takeIf(File::isFile)?.readBytes()

    fun file(name: String): File? = name.takeIf(FILE_NAME::matches)?.let { File(directory, it) }

    fun delete(names: Collection<String>) = names.forEach { file(it)?.delete() }

    fun sizeOf(names: Collection<String>): Long = names.sumOf { file(it)?.length() ?: 0L }

    /** Removes files nothing refers to any more, such as a draft that died with the process. */
    fun sweep(keep: Set<String>, untouchedSince: Long) {
        directory.listFiles().orEmpty()
            .filter { it.name !in keep && it.lastModified() < untouchedSince }
            .forEach(File::delete)
    }

    private companion object {
        val FILE_NAME = Regex("[0-9a-f-]{36}\\.jpg")
    }
}
