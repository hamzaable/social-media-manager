package com.mediamanager.data.storage

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.mediamanager.data.db.VideoEntity
import com.mediamanager.data.db.VideoLocation
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

data class ImportedFile(val fileName: String, val contentHash: String)

/** Videos live in filesDir/buckets/<bucketId>/{queued,posted,failed}/. */
class VideoStore(private val root: File, private val context: Context? = null) {

    constructor(context: Context) : this(context.filesDir, context)

    private fun folder(bucketId: Long, location: VideoLocation) =
        File(root, "buckets/$bucketId/${location.name.lowercase()}").apply { mkdirs() }

    fun file(video: VideoEntity): File = File(folder(video.bucketId, video.location), video.fileName)

    /** Copies from the photo picker, hashing while copying. Writes a .part file first and renames on success. */
    fun importVideo(bucketId: Long, sourceUri: Uri): ImportedFile {
        val ctx = requireNotNull(context)
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(ctx.contentResolver.getType(sourceUri)) ?: "mp4"
        val input = requireNotNull(ctx.contentResolver.openInputStream(sourceUri)) { "Cannot open $sourceUri" }
        return importStream(bucketId, input, ext)
    }

    fun importStream(bucketId: Long, input: InputStream, extension: String): ImportedFile {
        val name = "${UUID.randomUUID()}.$extension"
        val dir = folder(bucketId, VideoLocation.QUEUED)
        val part = File(dir, "$name.part")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            input.use { inp ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }
            check(part.renameTo(File(dir, name))) { "Rename failed for $name" }
        } finally {
            part.delete()
        }
        return ImportedFile(name, digest.digest().joinToString("") { "%02x".format(it) })
    }

    /** Same file system, so the rename is all-or-nothing. Returns false if the file is missing. */
    fun moveTo(video: VideoEntity, target: VideoLocation): Boolean {
        if (video.location == target) return true
        val from = file(video)
        if (!from.exists()) return File(folder(video.bucketId, target), video.fileName).exists()
        return from.renameTo(File(folder(video.bucketId, target), video.fileName))
    }

    /** Where the file actually is, or null if it is in no folder. */
    fun actualLocation(video: VideoEntity): VideoLocation? =
        VideoLocation.entries.firstOrNull { File(folder(video.bucketId, it), video.fileName).exists() }

    fun shareUri(video: VideoEntity): Uri {
        val ctx = requireNotNull(context)
        return FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file(video))
    }

    /** Removes the bucket's queued, posted and failed folders with every file in them. */
    fun deleteBucketFolder(bucketId: Long) {
        File(root, "buckets/$bucketId").deleteRecursively()
    }

    fun delete(video: VideoEntity) {
        file(video).delete()
    }
}
