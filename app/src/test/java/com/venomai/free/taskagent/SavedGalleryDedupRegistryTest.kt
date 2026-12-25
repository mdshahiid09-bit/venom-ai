package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class SavedGalleryDedupRegistryTest {

    private class InMemoryStore : SavedGalleryStore {
        val map = mutableMapOf<String, SavedGalleryRecord>()
        override fun get(sha256: String): SavedGalleryRecord? = map[sha256]
        override fun put(record: SavedGalleryRecord) {
            map[record.sha256] = record
        }
        override fun remove(sha256: String) {
            map.remove(sha256)
        }
    }

    @Test
    fun returnsExistingRecordWhenStillPresentInGallery() {
        val store = InMemoryStore()
        val liveUris = mutableSetOf("content://media/external/images/media/42")
        val registry = SavedGalleryDedupRegistry(store) { it in liveUris }

        registry.recordSaved("abc123", "content://media/external/images/media/42", "car.png", 1000L)

        val found = registry.findExistingValidRecord("abc123")
        assertNotNull(found)
        assertEquals("content://media/external/images/media/42", found?.uriString)
        assertEquals("car.png", found?.displayName)
    }

    @Test
    fun evictsStaleRecordWhenUserDeletedFromGallery() {
        val store = InMemoryStore()
        val liveUris = mutableSetOf("content://media/external/images/media/99")
        val registry = SavedGalleryDedupRegistry(store) { it in liveUris }

        registry.recordSaved("hash_deleted", "content://media/external/images/media/99", "old.png", 1000L)
        // Simulate user deleting the image from Gallery
        liveUris.remove("content://media/external/images/media/99")

        val found = registry.findExistingValidRecord("hash_deleted")
        assertNull(found)
        assertNull(store.get("hash_deleted"))
    }

    @Test
    fun allowsFreshSaveAfterDeleteWithNewUri() {
        val store = InMemoryStore()
        val liveUris = mutableSetOf("content://media/external/images/media/1")
        val registry = SavedGalleryDedupRegistry(store) { it in liveUris }

        registry.recordSaved("same_hash", "content://media/external/images/media/1", "img.png", 100L)
        liveUris.clear()
        assertNull(registry.findExistingValidRecord("same_hash"))

        liveUris.add("content://media/external/images/media/2")
        registry.recordSaved("same_hash", "content://media/external/images/media/2", "img.png", 200L)
        val reSaved = registry.findExistingValidRecord("same_hash")
        assertEquals("content://media/external/images/media/2", reSaved?.uriString)
    }

    @Test
    fun computeFileSha256IsStableAndContentSensitive() {
        val f1 = File.createTempFile("venom_sha_1", ".bin")
        val f2 = File.createTempFile("venom_sha_2", ".bin")
        val f3 = File.createTempFile("venom_sha_3", ".bin")
        try {
            f1.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
            f2.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
            f3.writeBytes(byteArrayOf(1, 2, 3, 4, 9))

            val h1 = TaskMediaExporter.computeFileSha256(f1)
            val h2 = TaskMediaExporter.computeFileSha256(f2)
            val h3 = TaskMediaExporter.computeFileSha256(f3)

            assertEquals(64, h1.length)
            assertEquals(h1, h2)
            assertNotEquals(h1, h3)
        } finally {
            f1.delete()
            f2.delete()
            f3.delete()
        }
    }
}
