package com.mediamanager.automation

import com.mediamanager.TestSupport
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Failures seen on the tablet on 2026-12-09 (attempts 8 and 9). */
class PostTapTest {
    private val rules = TestSupport.tiktokRules()
    private val uploading = TestSupport.screen("uploading")
    private val posted = TestSupport.screen("posted")
    private val profile = TestSupport.screen("profile")

    /** Recorded on the tablet: the Post screen before typing the caption (106 elements, Post = element 104)… */
    private fun beforeCaption() = device("device_post_details_before_caption")
    /** …and after: TikTok added location suggestions (129 elements; element 104 is now the "More options" label). */
    private fun afterCaption() = device("device_post_details_after_caption")

    private fun device(name: String) =
        ScreenSnapshot.fromJson(Json.parseToJsonElement(TestSupport.resource("screens/tiktok/$name.json")))

    private val limits = EngineLimits(
        maxSteps = 40, maxRunMs = 300_000, sameScreenRepeatLimit = 3, settleMs = 700, settlePollMs = 100,
        settleGiveUpMs = 5_000, uploadWaitMs = 180_000, dryRunMaxBackPresses = 6, postTapNoEffectMs = 20_000,
    )

    @Test
    fun postIsFoundAgainAfterTheCaptionChangesTheScreen() = runTest {
        val after = afterCaption()
        val caption = after.all.first { it.editable }.text!!
        var snapshots = 0
        var since: Long? = null
        val device = FakeDevice(this, beforeCaption(),
            onTap = { node -> if (node.text == "Post") current = uploading },
            onSnapshot = {
                snapshots++
                if (snapshots == 2) current = after // the snapshot taken just before the Post tap
                if (current === uploading) {
                    val t = since ?: nowMs().also { since = it }
                    if (nowMs() - t >= 5_000) current = posted
                }
            },
        )
        val outcome = ScreenEngine(device, rules, limits).post(PostJob(caption, dryRun = false)) {}
        assertEquals(EngineOutcome.Done("demo_first"), outcome)
        assertEquals("tap:Post", device.events.last())
    }

    @Test
    fun postTapWithNoEffectIsReportedAsNotPosted() = runTest {
        val screen = beforeCaption()
        val device = FakeDevice(this, screen) // Post does nothing: TikTok stays on the Post screen
        val outcome = ScreenEngine(device, rules, limits).post(PostJob("Hi", dryRun = false)) {}
        assertEquals(EngineOutcome.Aborted("Post tap had no effect: still on tiktok.post_details", pauseAccount = true), outcome)
        assertTrue("stops long before the 3-minute upload wait", device.nowMs() < 60_000)
        assertTrue("tries to back out", device.backPresses > 0)
    }

    @Test
    fun leftoverPostScreenIsClearedBeforeTheRun() = runTest {
        val device = FakeDevice(this, afterCaption(), onSnapshot = { if (backPresses > 0) current = profile })
        assertNull(ScreenEngine(device, rules, limits).clearLeftovers())
        assertEquals(1, device.backPresses)
    }

    @Test
    fun nothingToClearOnANormalScreen() = runTest {
        val device = FakeDevice(this, profile)
        assertNull(ScreenEngine(device, rules, limits).clearLeftovers())
        assertEquals(0, device.backPresses)
    }

    @Test
    fun leftoverThatWillNotCloseStopsTheRun() = runTest {
        val device = FakeDevice(this, afterCaption())
        val outcome = ScreenEngine(device, rules, limits).clearLeftovers()
        assertEquals(EngineOutcome.Aborted("could not leave tiktok.post_details left by an earlier run", pauseAccount = true), outcome)
    }
}
