package com.mediamanager.data.storage

import java.io.File

/** Step screenshots and element trees: filesDir/logs/<attemptId>/<step>.webp and .json. */
class LogStore(private val root: File) {

    fun saveStep(attemptId: Long, index: Int, screenshotWebp: ByteArray?, treeJson: String?): Pair<String?, String?> {
        val dir = File(root, "logs/$attemptId").apply { mkdirs() }
        val shot = screenshotWebp?.let { File(dir, "$index.webp").apply { writeBytes(it) }.absolutePath }
        val tree = treeJson?.let { File(dir, "$index.json").apply { writeText(it) }.absolutePath }
        return shot to tree
    }

    fun deleteAttempts(ids: Collection<Long>) {
        ids.forEach { File(root, "logs/$it").deleteRecursively() }
    }

    /** Deletes attempt folders whose newest file is older than the cut-off. */
    fun deleteOlderThan(cutoffMillis: Long) {
        File(root, "logs").listFiles()?.forEach { dir ->
            val newest = dir.listFiles()?.maxOfOrNull { it.lastModified() } ?: dir.lastModified()
            if (newest < cutoffMillis) dir.deleteRecursively()
        }
    }
}
