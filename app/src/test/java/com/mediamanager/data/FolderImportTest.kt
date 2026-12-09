package com.mediamanager.data

import android.net.Uri
import com.mediamanager.data.storage.FolderImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FolderImportTest {
    @Test
    fun titlePrefixIsRemovedOnlyAtLineStart() {
        val raw = "Title: Jason chases a plane in GTA 6\r\nAn escort job. My Title: stays #GTA6\n"
        assertEquals("Jason chases a plane in GTA 6\nAn escort job. My Title: stays #GTA6", FolderImport.cleanCaption(raw))
        assertEquals("No prefix here #GTA6", FolderImport.cleanCaption("No prefix here #GTA6"))
    }

    @Test
    fun pairsByBaseNameAndSortsByLeadingNumber() {
        fun f(n: String) = n to Uri.parse("content://x/$n")
        val (videos, orphans) = FolderImport.pair(listOf(
            f("102-b.mp4"), f("10-a.mp4"), f("10-a.txt"), f("06-c.mp4"), f("06-c.txt"), f("99-only-text.txt"),
        ))
        assertEquals(listOf("06-c.mp4", "10-a.mp4", "102-b.mp4"), videos.map { it.name })
        assertEquals(Uri.parse("content://x/10-a.txt"), videos[1].captionUri)
        assertNull(videos[2].captionUri)
        assertEquals(listOf("99-only-text.txt"), orphans)
    }
}
