package com.frameboost.app.data.optimizer

import java.io.File

/**
 * Pure JVM file-system helper that recursively cleans FrameBoost's own cache
 * directories while preserving protected subdirectories (such as `exports/`
 * used by the CSV `FileProvider`).
 */
internal object CacheCleanerHelper {

    const val PRESERVED_EXPORTS_DIR_NAME: String = "exports"
    const val BYTES_PER_KB: Long = 1024L

    /**
     * Deletes eligible contents inside each directory in [directories] without
     * deleting the root cache directories themselves or any top-level subdirectory
     * named in [preservedSubdirNames].
     *
     * @return Exact number of file bytes successfully deleted.
     */
    fun clearCacheDirectoriesBytes(
        directories: Iterable<File?>,
        preservedSubdirNames: Set<String> = setOf(PRESERVED_EXPORTS_DIR_NAME),
    ): Long {
        val visited = HashSet<File>()
        var totalBytesFreed = 0L

        for (dir in directories) {
            if (dir == null || !dir.exists() || !dir.isDirectory) continue
            val canonicalOrAbsolute = try {
                dir.canonicalFile
            } catch (_: Exception) {
                dir.absoluteFile
            }
            if (!visited.add(canonicalOrAbsolute)) continue

            totalBytesFreed += clearSingleCacheDirectoryBytes(
                rootDir = dir,
                preservedSubdirNames = preservedSubdirNames,
            )
        }
        return totalBytesFreed
    }

    /**
     * Converts freed byte counts into whole kilobytes (`bytes / 1024L`), clamped at zero.
     */
    fun bytesToKilobytes(bytes: Long): Long = bytes.coerceAtLeast(0L) / BYTES_PER_KB

    private fun clearSingleCacheDirectoryBytes(
        rootDir: File,
        preservedSubdirNames: Set<String>,
    ): Long {
        val children = rootDir.listFiles() ?: return 0L
        var bytesFreed = 0L
        for (child in children) {
            if (child.isDirectory && child.name in preservedSubdirNames) {
                continue
            }
            bytesFreed += deleteRecursivelyMeasuringBytes(child)
        }
        return bytesFreed
    }

    private fun deleteRecursivelyMeasuringBytes(target: File): Long {
        if (!target.exists()) return 0L
        if (target.isDirectory) {
            var dirBytesFreed = 0L
            val children = target.listFiles()
            if (children != null) {
                for (child in children) {
                    dirBytesFreed += deleteRecursivelyMeasuringBytes(child)
                }
            }
            target.delete()
            return dirBytesFreed
        }

        val fileSizeBytes = target.length().coerceAtLeast(0L)
        return if (target.delete()) fileSizeBytes else 0L
    }
}
