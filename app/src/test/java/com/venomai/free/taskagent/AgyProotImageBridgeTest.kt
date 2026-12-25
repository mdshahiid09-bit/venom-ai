package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class AgyProotImageBridgeTest {

    @Test
    fun mapVirtualPathToHost_resolvesProotRootPathOntoHostRootfs() {
        val rootfs = createTempDirectory("proot_rootfs_test").toFile()
        try {
            val brainImg = File(rootfs, "root/.gemini/antigravity-cli/brain/conv-123/car_sports.jpg")
            brainImg.parentFile?.mkdirs()
            brainImg.writeBytes(ByteArray(2048) { 1 })

            val resolved = AgyProotImageBridge.mapVirtualPathToHost(
                "/root/.gemini/antigravity-cli/brain/conv-123/car_sports.jpg",
                rootfs
            )
            assertTrue(resolved.exists())
            assertEquals(brainImg.absolutePath, resolved.absolutePath)
        } finally {
            rootfs.deleteRecursively()
        }
    }

    @Test
    fun findNewImagesSinceTurn_isolatesByConversationIdAndTimestamp() {
        val root = createTempDirectory("brain_snap_test").toFile()
        try {
            val oldFile = File(root, "conv-old/old.png").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(2048) { 2 })
            }
            val before = AgyProotImageBridge.snapshotImageDirs(listOf(root))
            val turnStartMs = System.currentTimeMillis()

            val convA = File(root, "conv-A/car_a.jpg").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(4096) { 3 })
                setLastModified(turnStartMs + 50L)
            }
            val convB = File(root, "conv-B/car_b.jpg").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(4096) { 4 })
                setLastModified(turnStartMs + 100L)
            }

            val foundA = AgyProotImageBridge.findNewImagesSinceTurn(before, listOf(root), turnStartMs, "conv-A")
            assertEquals(listOf(convA.absolutePath), foundA.map { it.absolutePath })

            val foundB = AgyProotImageBridge.findNewImagesSinceTurn(before, listOf(root), turnStartMs, "conv-B")
            assertEquals(listOf(convB.absolutePath), foundB.map { it.absolutePath })
            assertTrue(oldFile.absolutePath !in foundA.map { it.absolutePath })
        } finally {
            root.deleteRecursively()
        }
    }
}
