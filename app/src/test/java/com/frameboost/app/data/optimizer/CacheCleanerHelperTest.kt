package com.frameboost.app.data.optimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Pure JVM JUnit4 tests for [CacheCleanerHelper] verifying recursive cache
 * cleanup, exact byte/KB accounting, directory deduplication, and preservation
 * of `exports/` CSV FileProvider subdirectories.
 */
class CacheCleanerHelperTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `deletes nested cache files and folders while preserving exports directory`() {
        val cacheRoot = tempFolder.newFolder("app_cache")
        val topLevelFile = File(cacheRoot, "temp_image.bin").apply {
            writeBytes(ByteArray(2048) { 1 })
        }
        val nestedDir = File(cacheRoot, "shaders/level1")
        assertTrue(nestedDir.mkdirs())
        val nestedFile = File(nestedDir, "shader_cache.dat").apply {
            writeBytes(ByteArray(1024) { 2 })
        }
        val emptyDir = File(cacheRoot, "empty_temp").apply {
            assertTrue(mkdirs())
        }

        val exportsDir = File(cacheRoot, CacheCleanerHelper.PRESERVED_EXPORTS_DIR_NAME)
        val exportsNestedDir = File(exportsDir, "archive")
        assertTrue(exportsNestedDir.mkdirs())
        val exportCsv = File(exportsDir, "session_report.csv").apply {
            writeText("id,game,avg_fps\n1,Test,60.0\n")
        }
        val nestedExportCsv = File(exportsNestedDir, "old_report.csv").apply {
            writeBytes(ByteArray(256) { 3 })
        }

        val freedBytes = CacheCleanerHelper.clearCacheDirectoriesBytes(listOf(cacheRoot))
        val freedKb = CacheCleanerHelper.bytesToKilobytes(freedBytes)

        assertEquals(3072L, freedBytes)
        assertEquals(3L, freedKb)
        assertTrue(cacheRoot.exists())
        assertFalse(topLevelFile.exists())
        assertFalse(nestedFile.exists())
        assertFalse(File(cacheRoot, "shaders").exists())
        assertFalse(emptyDir.exists())

        assertTrue(exportsDir.exists())
        assertTrue(exportCsv.exists())
        assertEquals("id,game,avg_fps\n1,Test,60.0\n", exportCsv.readText())
        assertTrue(nestedExportCsv.exists())
        assertEquals(256L, nestedExportCsv.length())
    }

    @Test
    fun `aggregates freed bytes across multiple cache dirs before converting to KB`() {
        val internalCache = tempFolder.newFolder("internal_cache")
        val externalCache = tempFolder.newFolder("external_cache")

        File(internalCache, "part1.tmp").writeBytes(ByteArray(600))
        File(externalCache, "part2.tmp").writeBytes(ByteArray(600))
        val externalExports = File(externalCache, CacheCleanerHelper.PRESERVED_EXPORTS_DIR_NAME).apply {
            assertTrue(mkdirs())
        }
        val preservedFile = File(externalExports, "share.csv").apply {
            writeBytes(ByteArray(500))
        }

        val freedBytes = CacheCleanerHelper.clearCacheDirectoriesBytes(
            listOf(internalCache, externalCache),
        )
        val freedKb = CacheCleanerHelper.bytesToKilobytes(freedBytes)

        assertEquals(1200L, freedBytes)
        assertEquals(1L, freedKb)
        assertFalse(File(internalCache, "part1.tmp").exists())
        assertFalse(File(externalCache, "part2.tmp").exists())
        assertTrue(preservedFile.exists())
        assertEquals(500L, preservedFile.length())
    }

    @Test
    fun `handles null missing and non-directory targets safely`() {
        val missingDir = File(tempFolder.root, "does_not_exist")
        val regularFile = tempFolder.newFile("not_a_directory.txt").apply {
            writeBytes(ByteArray(512))
        }

        val freedBytes = CacheCleanerHelper.clearCacheDirectoriesBytes(
            listOf(null, missingDir, regularFile),
        )

        assertEquals(0L, freedBytes)
        assertEquals(0L, CacheCleanerHelper.bytesToKilobytes(freedBytes))
        assertTrue(regularFile.exists())
    }

    @Test
    fun `deduplicates identical directory references passed more than once`() {
        val cacheDir = tempFolder.newFolder("dedup_cache")
        File(cacheDir, "cached.dat").writeBytes(ByteArray(2048))

        val freedBytes = CacheCleanerHelper.clearCacheDirectoriesBytes(
            listOf(cacheDir, File(cacheDir.absolutePath)),
        )

        assertEquals(2048L, freedBytes)
        assertEquals(2L, CacheCleanerHelper.bytesToKilobytes(freedBytes))
        assertFalse(File(cacheDir, "cached.dat").exists())
    }

    @Test
    fun `deletes regular file named exports while preserving exports subdirectory`() {
        val cacheDir = tempFolder.newFolder("file_named_exports")
        val strayFile = File(cacheDir, CacheCleanerHelper.PRESERVED_EXPORTS_DIR_NAME).apply {
            writeBytes(ByteArray(1024))
        }

        val freedBytes = CacheCleanerHelper.clearCacheDirectoriesBytes(listOf(cacheDir))

        assertEquals(1024L, freedBytes)
        assertFalse(strayFile.exists())
    }
}
