package com.mediamanager.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/** A video in a picked folder, with the text of its same-name .txt caption file (null if there is none). */
data class FolderVideo(val name: String, val uri: Uri, val captionUri: Uri?)

object FolderImport {
    private val videoExt = setOf("mp4", "mov", "m4v", "webm", "3gp", "mkv")
    private val titlePrefix = Regex("""(?im)^[ \t]*title:[ \t]*""")
    private val leadingNumber = Regex("""^(\d+)""")

    /** Removes "Title:" at the start of any line and trims the text. */
    fun cleanCaption(text: String): String = text.replace("\r\n", "\n").replace(titlePrefix, "").trim()

    /** Order by the file's leading number (6 before 10 before 102), then by name. */
    fun sortKey(name: String): Pair<Long, String> =
        (leadingNumber.find(name)?.value?.toLongOrNull() ?: Long.MAX_VALUE) to name.lowercase()

    /** Pairs videos with captions by base name. Returns videos sorted, plus caption files with no video. */
    fun pair(files: List<Pair<String, Uri>>): Pair<List<FolderVideo>, List<String>> {
        fun base(n: String) = n.substringBeforeLast('.').lowercase()
        fun ext(n: String) = n.substringAfterLast('.', "").lowercase()
        val captions = files.filter { ext(it.first) == "txt" }.associateBy { base(it.first) }
        val videos = files.filter { ext(it.first) in videoExt }
            .map { (n, u) -> FolderVideo(n, u, captions[base(n)]?.second) }
            .sortedWith(compareBy({ sortKey(it.name).first }, { sortKey(it.name).second }))
        val videoBases = videos.map { base(it.name) }.toSet()
        val orphanCaptions = captions.filterKeys { it !in videoBases }.values.map { it.first }.sorted()
        return videos to orphanCaptions
    }

    /** Lists the files directly inside a folder picked with OpenDocumentTree. */
    fun list(context: Context, tree: Uri): List<Pair<String, Uri>> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val out = mutableListOf<Pair<String, Uri>>()
        context.contentResolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                if (name.startsWith(".")) continue
                out += name to DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
            }
        }
        return out
    }

    fun readCaption(context: Context, uri: Uri): String =
        context.contentResolver.openInputStream(uri)?.use { cleanCaption(it.readBytes().toString(Charsets.UTF_8)) }.orEmpty()
}
