package com.mediamanager.data

import com.mediamanager.TestSupport
import com.mediamanager.automation.CaptionBuilder
import com.mediamanager.automation.rules.RulesValidator
import com.mediamanager.data.db.AccountEntity
import com.mediamanager.data.db.AccountVideoResultEntity
import com.mediamanager.data.db.BucketEntity
import com.mediamanager.data.db.ResultKind
import com.mediamanager.data.db.VideoEntity
import com.mediamanager.data.db.VideoLocation
import com.mediamanager.data.storage.VideoStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VideoDaoTest {
    @Test
    fun upcomingForAccountFollowsPostingOrderAndSkipsDoneVideos() = runBlocking {
        val db = TestSupport.memoryDb()
        val b = db.bucketDao().insert(BucketEntity(name = "b", createdAt = Instant.EPOCH))
        val a = db.accountDao().insert(AccountEntity(expectedHandle = "@a", bucketId = b))
        val ids = listOf(3, 1, 2).map { o ->
            db.videoDao().insert(VideoEntity(bucketId = b, fileName = "$o.mp4", contentHash = "h$o", addedAt = Instant.EPOCH, sortOrder = o))
        }
        db.resultDao().insert(AccountVideoResultEntity(a, ids[1], ResultKind.POSTED, 0, Instant.EPOCH))
        assertEquals(listOf("2.mp4", "3.mp4"), db.videoDao().upcomingForAccount(a, b, 5).map { it.fileName })
        assertEquals(listOf("2.mp4"), db.videoDao().upcomingForAccount(a, b, 1).map { it.fileName })
    }

    @Test
    fun nextForAccountSkipsOnlyThatAccountsResults() = runBlocking {
        val db = TestSupport.memoryDb()
        val b = db.bucketDao().insert(BucketEntity(name = "b", createdAt = Instant.EPOCH))
        val a1 = db.accountDao().insert(AccountEntity(expectedHandle = "@a", bucketId = b))
        val a2 = db.accountDao().insert(AccountEntity(expectedHandle = "@b", bucketId = b))
        val v1 = db.videoDao().insert(VideoEntity(bucketId = b, fileName = "1.mp4", contentHash = "h1", addedAt = Instant.ofEpochSecond(1)))
        val v2 = db.videoDao().insert(VideoEntity(bucketId = b, fileName = "2.mp4", contentHash = "h2", addedAt = Instant.ofEpochSecond(2)))
        db.resultDao().insert(AccountVideoResultEntity(a1, v1, ResultKind.POSTED, 0, Instant.EPOCH))
        assertEquals(v2, db.videoDao().nextForAccount(a1, b)?.id)
        assertEquals(v1, db.videoDao().nextForAccount(a2, b)?.id)
        assertEquals(1, db.videoDao().countAvailableForAccount(a1, b))
    }

    @Test
    fun postingFollowsTheDraggedOrder() = runBlocking {
        val db = TestSupport.memoryDb()
        val b = db.bucketDao().insert(BucketEntity(name = "b", createdAt = Instant.EPOCH))
        val a = db.accountDao().insert(AccountEntity(expectedHandle = "@a", bucketId = b))
        val older = db.videoDao().insert(VideoEntity(bucketId = b, fileName = "1.mp4", contentHash = "h1", addedAt = Instant.ofEpochSecond(1), sortOrder = 1))
        val newer = db.videoDao().insert(VideoEntity(bucketId = b, fileName = "2.mp4", contentHash = "h2", addedAt = Instant.ofEpochSecond(2), sortOrder = 0))
        assertEquals(newer, db.videoDao().nextForAccount(a, b)?.id)
        db.videoDao().updateAll(listOf(db.videoDao().get(older)!!.copy(sortOrder = 0), db.videoDao().get(newer)!!.copy(sortOrder = 1)))
        assertEquals(older, db.videoDao().nextForAccount(a, b)?.id)
    }

    @Test(expected = Exception::class)
    fun secondResultForSameAccountAndVideoFails() = runBlocking {
        val db = TestSupport.memoryDb()
        val b = db.bucketDao().insert(BucketEntity(name = "b", createdAt = Instant.EPOCH))
        val a = db.accountDao().insert(AccountEntity(expectedHandle = "@a", bucketId = b))
        val v = db.videoDao().insert(VideoEntity(bucketId = b, fileName = "1.mp4", contentHash = "h", addedAt = Instant.EPOCH))
        db.resultDao().insert(AccountVideoResultEntity(a, v, ResultKind.FAILED, 0, Instant.EPOCH))
        db.resultDao().insert(AccountVideoResultEntity(a, v, ResultKind.POSTED, 1, Instant.EPOCH))
    }
}

class VideoStoreTest {
    @Test
    fun importHashesAndLeavesNoPartFile() {
        val root = Files.createTempDirectory("vs").toFile()
        val store = VideoStore(root)
        val f = store.importStream(7, "hello".byteInputStream(), "mp4")
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", f.contentHash)
        val queued = File(root, "buckets/7/queued")
        assertEquals(listOf(f.fileName), queued.list()!!.toList())
    }

    @Test
    fun moveRenamesIntoTheRightFolder() {
        val root = Files.createTempDirectory("vs").toFile()
        val store = VideoStore(root)
        val f = store.importStream(1, "x".byteInputStream(), "mp4")
        val v = VideoEntity(id = 1, bucketId = 1, fileName = f.fileName, contentHash = f.contentHash, addedAt = Instant.EPOCH)
        assertTrue(store.moveTo(v, VideoLocation.FAILED))
        assertTrue(File(root, "buckets/1/failed/${f.fileName}").exists())
        assertFalse(File(root, "buckets/1/queued/${f.fileName}").exists())
        assertEquals(VideoLocation.FAILED, store.actualLocation(v))
    }
}

class SmallPartsTest {
    @Test
    fun captionTagsArePrefixedAndJoined() {
        assertEquals("Hello\n\n#a #b", CaptionBuilder.tiktok("Hello", listOf("a", "#b", " ")))
        assertEquals("#x", CaptionBuilder.tiktok("", listOf("x")))
    }

    @Test
    fun validatorRejectsBrokenRules() {
        val good = TestSupport.tiktokRules()
        assertTrue(RulesValidator.validate(good).ok)
        val twoCommits = good.copy(screens = good.screens + good.screens.first { it.id == "tiktok.post_details" }.copy(id = "copy", flow = "post"))
        val r = RulesValidator.validate(twoCommits)
        assertFalse(r.ok)
        assertTrue(r.errors.any { it.contains("commit") })
        val noDone = good.copy(screens = good.screens.filter { it.id != "tiktok.posted" })
        assertTrue(RulesValidator.validate(noDone).errors.any { it.contains("DONE") })
        val dup = good.copy(screens = good.screens + good.screens.first())
        assertTrue(RulesValidator.validate(dup).errors.any { it.contains("duplicate") })
    }

    @Test
    fun timeParsing() {
        assertEquals(9 * 60 + 5, SettingsSpec.parseTime("09:05"))
        assertNull(SettingsSpec.parseTime("25:00"))
        assertEquals("23:00", SettingsSpec.formatTime(23 * 60))
    }
}
