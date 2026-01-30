package com.smb.sync.sync

import com.smb.sync.data.local.FileMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for SyncPlanner.
 * 
 * Tests all sync modes and conflict resolution scenarios.
 */
class SyncPlannerTest {

    // Helper to create FileMeta
    private fun file(path: String, size: Long = 100, mtime: Long = 1000) =
        FileMeta(path, size, mtime, isDirectory = false)

    private fun dir(path: String) =
        FileMeta(path, 0, 0, isDirectory = true)

    // ==================== ONE_WAY_STRICT Tests ====================

    @Test
    fun `ONE_WAY - file missing on remote - should copy to remote`() {
        val phoneMap = mapOf("file.txt" to file("file.txt"))
        val remoteMap = emptyMap<String, FileMeta>()

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.ONE_WAY_STRICT)

        val copyDecisions = decisions.filterIsInstance<Decision.CopyToRemote>()
        assertEquals(1, copyDecisions.size)
        assertEquals("file.txt", copyDecisions[0].file.relativePath)
    }

    @Test
    fun `ONE_WAY - file exists on remote - should skip (never overwrite)`() {
        val phoneFile = file("file.txt", size = 200, mtime = 2000)
        val remoteFile = file("file.txt", size = 100, mtime = 1000)
        val phoneMap = mapOf("file.txt" to phoneFile)
        val remoteMap = mapOf("file.txt" to remoteFile)

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.ONE_WAY_STRICT)

        val skipDecisions = decisions.filterIsInstance<Decision.Skip>()
        assertTrue(skipDecisions.any { it.path == "file.txt" })
        assertTrue(decisions.none { it is Decision.OverwriteRemote })
    }

    @Test
    fun `ONE_WAY - file only on remote - should skip`() {
        val phoneMap = emptyMap<String, FileMeta>()
        val remoteMap = mapOf("remote-only.txt" to file("remote-only.txt"))

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.ONE_WAY_STRICT)

        val skipDecisions = decisions.filterIsInstance<Decision.Skip>()
        assertTrue(skipDecisions.any { it.path == "remote-only.txt" })
        assertTrue(decisions.none { it is Decision.CopyToLocal })
    }

    // ==================== MIRROR_ADDITIVE Tests ====================

    @Test
    fun `MIRROR - file missing on remote - should copy to remote`() {
        val phoneMap = mapOf("photo.jpg" to file("photo.jpg"))
        val remoteMap = emptyMap<String, FileMeta>()

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.MIRROR_ADDITIVE)

        val copyDecisions = decisions.filterIsInstance<Decision.CopyToRemote>()
        assertEquals(1, copyDecisions.size)
        assertEquals("photo.jpg", copyDecisions[0].file.relativePath)
    }

    @Test
    fun `MIRROR - phone newer - should overwrite remote`() {
        val phoneFile = file("file.txt", size = 100, mtime = 5000) // Newer
        val remoteFile = file("file.txt", size = 100, mtime = 1000) // Older
        val phoneMap = mapOf("file.txt" to phoneFile)
        val remoteMap = mapOf("file.txt" to remoteFile)

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.MIRROR_ADDITIVE)

        val overwriteDecisions = decisions.filterIsInstance<Decision.OverwriteRemote>()
        assertEquals(1, overwriteDecisions.size)
        assertEquals("file.txt", overwriteDecisions[0].file.relativePath)
    }

    @Test
    fun `MIRROR - remote newer - should skip (mirror only overwrites when phone wins)`() {
        val phoneFile = file("file.txt", size = 100, mtime = 1000) // Older
        val remoteFile = file("file.txt", size = 100, mtime = 5000) // Newer
        val phoneMap = mapOf("file.txt" to phoneFile)
        val remoteMap = mapOf("file.txt" to remoteFile)

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.MIRROR_ADDITIVE)

        val skipDecisions = decisions.filterIsInstance<Decision.Skip>()
        assertTrue(skipDecisions.any { it.path == "file.txt" })
        assertTrue(decisions.none { it is Decision.OverwriteRemote })
        assertTrue(decisions.none { it is Decision.OverwriteLocal })
    }

    @Test
    fun `MIRROR - file only on remote - should skip`() {
        val phoneMap = emptyMap<String, FileMeta>()
        val remoteMap = mapOf("remote-file.txt" to file("remote-file.txt"))

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.MIRROR_ADDITIVE)

        val skipDecisions = decisions.filterIsInstance<Decision.Skip>()
        assertTrue(skipDecisions.any { it.path == "remote-file.txt" })
        assertTrue(decisions.none { it is Decision.CopyToLocal })
    }

    // ==================== BIDIRECTIONAL Tests ====================

    @Test
    fun `BIDIRECTIONAL - file missing on remote - should copy to remote`() {
        val phoneMap = mapOf("local.txt" to file("local.txt"))
        val remoteMap = emptyMap<String, FileMeta>()

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.BIDIRECTIONAL)

        val copyDecisions = decisions.filterIsInstance<Decision.CopyToRemote>()
        assertEquals(1, copyDecisions.size)
        assertEquals("local.txt", copyDecisions[0].file.relativePath)
    }

    @Test
    fun `BIDIRECTIONAL - file missing on phone - should copy to local`() {
        val phoneMap = emptyMap<String, FileMeta>()
        val remoteMap = mapOf("remote.txt" to file("remote.txt"))

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.BIDIRECTIONAL)

        val copyDecisions = decisions.filterIsInstance<Decision.CopyToLocal>()
        assertEquals(1, copyDecisions.size)
        assertEquals("remote.txt", copyDecisions[0].file.relativePath)
    }

    @Test
    fun `BIDIRECTIONAL - phone newer - should overwrite remote`() {
        val phoneFile = file("sync.txt", size = 100, mtime = 5000) // Newer
        val remoteFile = file("sync.txt", size = 100, mtime = 1000) // Older
        val phoneMap = mapOf("sync.txt" to phoneFile)
        val remoteMap = mapOf("sync.txt" to remoteFile)

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.BIDIRECTIONAL)

        val overwriteDecisions = decisions.filterIsInstance<Decision.OverwriteRemote>()
        assertEquals(1, overwriteDecisions.size)
        assertEquals("sync.txt", overwriteDecisions[0].file.relativePath)
    }

    @Test
    fun `BIDIRECTIONAL - remote newer - should overwrite local`() {
        val phoneFile = file("sync.txt", size = 100, mtime = 1000) // Older
        val remoteFile = file("sync.txt", size = 100, mtime = 5000) // Newer
        val phoneMap = mapOf("sync.txt" to phoneFile)
        val remoteMap = mapOf("sync.txt" to remoteFile)

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.BIDIRECTIONAL)

        val overwriteDecisions = decisions.filterIsInstance<Decision.OverwriteLocal>()
        assertEquals(1, overwriteDecisions.size)
        assertEquals("sync.txt", overwriteDecisions[0].file.relativePath)
    }

    // ==================== Conflict Resolution Tests ====================

    @Test
    fun `same mtime, phone larger - phone should win`() {
        val phoneFile = file("data.bin", size = 500, mtime = 1000)
        val remoteFile = file("data.bin", size = 100, mtime = 1000)
        val phoneMap = mapOf("data.bin" to phoneFile)
        val remoteMap = mapOf("data.bin" to remoteFile)

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.BIDIRECTIONAL)

        val overwriteDecisions = decisions.filterIsInstance<Decision.OverwriteRemote>()
        assertEquals(1, overwriteDecisions.size)
    }

    @Test
    fun `same mtime, remote larger - remote should win`() {
        val phoneFile = file("data.bin", size = 100, mtime = 1000)
        val remoteFile = file("data.bin", size = 500, mtime = 1000)
        val phoneMap = mapOf("data.bin" to phoneFile)
        val remoteMap = mapOf("data.bin" to remoteFile)

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.BIDIRECTIONAL)

        val overwriteDecisions = decisions.filterIsInstance<Decision.OverwriteLocal>()
        assertEquals(1, overwriteDecisions.size)
    }

    @Test
    fun `identical files - should skip`() {
        val phoneFile = file("same.txt", size = 100, mtime = 1000)
        val remoteFile = file("same.txt", size = 100, mtime = 1000)
        val phoneMap = mapOf("same.txt" to phoneFile)
        val remoteMap = mapOf("same.txt" to remoteFile)

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.BIDIRECTIONAL)

        val skipDecisions = decisions.filterIsInstance<Decision.Skip>()
        assertTrue(skipDecisions.any { it.path == "same.txt" && it.reason.contains("identical") })
        assertTrue(decisions.none { it is Decision.OverwriteRemote || it is Decision.OverwriteLocal })
    }

    // ==================== Directory Tests ====================

    @Test
    fun `directory missing on remote - should create mkdir`() {
        val phoneMap = mapOf("photos" to dir("photos"))
        val remoteMap = emptyMap<String, FileMeta>()

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.ONE_WAY_STRICT)

        val mkdirDecisions = decisions.filterIsInstance<Decision.MkdirRemote>()
        assertTrue(mkdirDecisions.any { it.path == "photos" })
    }

    @Test
    fun `directory missing on phone (bidirectional) - should create mkdir local`() {
        val phoneMap = emptyMap<String, FileMeta>()
        val remoteMap = mapOf("backups" to dir("backups"))

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.BIDIRECTIONAL)

        val mkdirDecisions = decisions.filterIsInstance<Decision.MkdirLocal>()
        assertTrue(mkdirDecisions.any { it.path == "backups" })
    }

    @Test
    fun `directories exist on both - should skip`() {
        val phoneMap = mapOf("shared" to dir("shared"))
        val remoteMap = mapOf("shared" to dir("shared"))

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.BIDIRECTIONAL)

        val skipDecisions = decisions.filterIsInstance<Decision.Skip>()
        assertTrue(skipDecisions.any { it.path == "shared" })
    }

    // ==================== Type Mismatch Tests ====================

    @Test
    fun `type mismatch file vs directory - should skip with warning`() {
        val phoneFile = file("conflict")
        val remoteDir = dir("conflict")
        val phoneMap = mapOf("conflict" to phoneFile)
        val remoteMap = mapOf("conflict" to remoteDir)

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.BIDIRECTIONAL)

        val skipDecisions = decisions.filterIsInstance<Decision.Skip>()
        assertTrue(skipDecisions.any { 
            it.path == "conflict" && it.reason.contains("type mismatch") 
        })
    }

    // ==================== Complex Scenario Tests ====================

    @Test
    fun `mixed scenario - multiple files and directories`() {
        val phoneMap = mapOf(
            "photos" to dir("photos"),
            "photos/2024" to dir("photos/2024"),
            "photos/2024/img1.jpg" to file("photos/2024/img1.jpg", size = 1000, mtime = 5000),
            "photos/2024/img2.jpg" to file("photos/2024/img2.jpg", size = 2000, mtime = 3000),
            "local-only.txt" to file("local-only.txt")
        )
        
        val remoteMap = mapOf(
            "photos" to dir("photos"),
            "photos/2024" to dir("photos/2024"),
            "photos/2024/img1.jpg" to file("photos/2024/img1.jpg", size = 1000, mtime = 1000), // older
            "remote-only.txt" to file("remote-only.txt")
        )

        val decisions = SyncPlanner.planSync(phoneMap, remoteMap, SyncMode.BIDIRECTIONAL)

        // img1.jpg: phone newer -> overwrite remote
        assertTrue(decisions.any { 
            it is Decision.OverwriteRemote && it.file.relativePath == "photos/2024/img1.jpg" 
        })
        
        // img2.jpg: only on phone -> copy to remote
        assertTrue(decisions.any { 
            it is Decision.CopyToRemote && it.file.relativePath == "photos/2024/img2.jpg" 
        })
        
        // local-only.txt: only on phone -> copy to remote
        assertTrue(decisions.any { 
            it is Decision.CopyToRemote && it.file.relativePath == "local-only.txt" 
        })
        
        // remote-only.txt: only on remote (bidirectional) -> copy to local
        assertTrue(decisions.any { 
            it is Decision.CopyToLocal && it.file.relativePath == "remote-only.txt" 
        })
        
        // Directories that exist on both -> skip
        assertTrue(decisions.any { 
            it is Decision.Skip && it.path == "photos" 
        })
    }

    // ==================== Stats Tests ====================

    @Test
    fun `calculateStats returns correct counts`() {
        val decisions = listOf(
            Decision.CopyToRemote(file("a.txt", size = 100)),
            Decision.CopyToRemote(file("b.txt", size = 200)),
            Decision.CopyToLocal(file("c.txt", size = 150)),
            Decision.OverwriteRemote(file("d.txt", size = 50), "newer"),
            Decision.MkdirRemote("dir1"),
            Decision.Skip("e.txt", "identical")
        )

        val stats = SyncPlanner.calculateStats(decisions)

        assertEquals(2, stats.filesToCopyToRemote)
        assertEquals(1, stats.filesToCopyToLocal)
        assertEquals(1, stats.filesToOverwriteRemote)
        assertEquals(0, stats.filesToOverwriteLocal)
        assertEquals(1, stats.dirsToCreate)
        assertEquals(1, stats.skipped)
        assertEquals(500L, stats.totalBytes) // 100 + 200 + 150 + 50
        assertEquals(4, stats.totalFiles)
    }
}
