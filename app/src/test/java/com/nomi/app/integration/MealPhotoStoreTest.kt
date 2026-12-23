package com.nomi.app.integration

import com.nomi.app.integration.photos.MealPhotoStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MealPhotoStoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `photos are stored, measured, deleted and swept`() {
        val store = MealPhotoStore(folder.root.resolve("photos"))
        val kept = store.save(byteArrayOf(1, 2, 3))
        val orphan = store.save(byteArrayOf(4))
        val gone = store.save(byteArrayOf(5, 6))
        assertArrayEquals(byteArrayOf(1, 2, 3), store.read(kept))
        assertEquals(6, store.sizeOf(listOf(kept, orphan, gone)))
        store.delete(listOf(gone))
        assertNull(store.read(gone))
        store.sweep(setOf(kept), untouchedSince = 0)
        assertEquals("a fresh file is left alone", 1, store.read(orphan)?.size)
        store.sweep(setOf(kept), untouchedSince = Long.MAX_VALUE)
        assertNull(store.read(orphan))
        assertEquals(3, store.read(kept)?.size)
    }

    @Test
    fun `a name can never leave the photo folder`() {
        folder.newFile("secret.jpg").writeBytes(byteArrayOf(9))
        val store = MealPhotoStore(folder.root.resolve("photos"))
        assertNull(store.read("../secret.jpg"))
        store.delete(listOf("../secret.jpg"))
        assertEquals(1, folder.root.resolve("secret.jpg").length())
    }
}
