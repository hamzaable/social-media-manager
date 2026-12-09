package com.mediamanager.automation

import com.mediamanager.TestSupport
import com.mediamanager.automation.rules.RulesFile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenEngineTest {
    private val rules = TestSupport.tiktokRules()
    private val editor = TestSupport.screen("editor")
    private val details = TestSupport.screen("post_details")
    private val uploading = TestSupport.screen("uploading")
    private val posted = TestSupport.screen("posted")
    private val profile = TestSupport.screen("profile")
    private val tabs = TestSupport.screen("posted")

    private val limits = EngineLimits(
        maxSteps = 40, maxRunMs = 300_000, sameScreenRepeatLimit = 3, settleMs = 700, settlePollMs = 100,
        settleGiveUpMs = 5_000, uploadWaitMs = 180_000, dryRunMaxBackPresses = 6,
    )

    /** editor → Next → post details → Post → uploading → posted. */
    private fun postFlowTap(): FakeDevice.(ElementNode) -> Unit = { node ->
        when (firstText(node)) {
            "Next" -> current = details
            "Post" -> current = uploading
        }
    }

    /** Like TikTok: "uploading" turns into "posted" 5 seconds after the Post tap. */
    private fun uploadsIn5s(): FakeDevice.() -> Unit {
        var since: Long? = null
        return {
            if (current === uploading) {
                val t = since ?: nowMs().also { since = it }
                if (nowMs() - t >= 5_000) current = posted
            }
        }
    }

    @Test
    fun normalPathPostsAndReadsDisplayName() = runTest {
        var commits = 0
        lateinit var device: FakeDevice
        device = FakeDevice(this, editor, onTap = postFlowTap(), onSnapshot = uploadsIn5s())
        val engine = ScreenEngine(device, rules, limits)
        val outcome = engine.post(PostJob("Hello #test", dryRun = false)) {
            commits++
            assertTrue("commit before Post tap", device.events.none { it == "tap:Post" })
        }
        assertEquals(EngineOutcome.Done("demo_first"), outcome)
        assertEquals(1, commits)
        assertTrue(device.events.contains("tap:Next"))
        assertTrue(device.events.contains("tap:Post"))
        assertFalse(device.events.any { it.contains("Your Story") })
    }


    @Test
    fun briefBannerIsNotMissed() = runTest {
        // Recorded 2026-12-07: the banner showed for a few seconds over a playing feed (screen never settles).
        var since: Long? = null
        val device = FakeDevice(this, editor, onTap = postFlowTap(), onSnapshot = {
            if (current === uploading || current === posted) {
                alwaysChanging = true
                val t = since ?: nowMs().also { since = it }
                current = if (nowMs() - t in 3_000..5_000) posted else uploading
            }
        })
        val outcome = ScreenEngine(device, rules, limits).post(PostJob("Hi", dryRun = false)) {}
        assertEquals(EngineOutcome.Done("demo_first"), outcome)
    }

    @Test
    fun missingConfirmationIsUnknown() = runTest {
        val device = FakeDevice(this, editor, onTap = postFlowTap())
        val outcome = ScreenEngine(device, rules, limits).post(PostJob("Hi", dryRun = false)) {}
        assertTrue(outcome is EngineOutcome.Unknown)
    }

    @Test
    fun ignoredSetTextFallsBackToPaste() = runTest {
        val device = FakeDevice(this, editor, ignoreSetText = true, onTap = postFlowTap(), onSnapshot = uploadsIn5s())
        val engine = ScreenEngine(device, rules, limits)
        assertEquals(EngineOutcome.Done("demo_first"), engine.post(PostJob("Hi", dryRun = false)) {})
    }

    @Test
    fun captionMismatchStopsBeforePost() = runTest {
        var committed = false
        val device = FakeDevice(this, editor, ignoreSetText = true, pasteResult = { it + " extra" }, onTap = postFlowTap())
        val outcome = ScreenEngine(device, rules, limits).post(PostJob("Hi", dryRun = false)) { committed = true }
        assertTrue(outcome is EngineOutcome.Aborted)
        assertFalse(committed)
        assertFalse(device.events.contains("tap:Post"))
    }

    @Test
    fun unknownScreenStopsAfterRetriesWithoutCommit() = runTest {
        val device = FakeDevice(this, profile) // profile is not part of the post flow
        var committed = false
        val outcome = ScreenEngine(device, rules, limits).post(PostJob("Hi", dryRun = false)) { committed = true }
        assertEquals(EngineOutcome.Aborted("unknown screen", pauseAccount = true), outcome)
        assertFalse(committed)
    }

    @Test
    fun sameScreenRepeatedStops() = runTest {
        // Tapping Next does nothing: the editor stays.
        val device = FakeDevice(this, editor)
        val outcome = ScreenEngine(device, rules, limits).post(PostJob("Hi", dryRun = false)) {}
        assertEquals(EngineOutcome.Aborted("stuck on tiktok.editor", pauseAccount = true), outcome)
    }

    @Test
    fun limitsComeFromSettingsNotCode() = runTest {
        val device = FakeDevice(this, editor)
        val outcome = ScreenEngine(device, rules, limits.copy(sameScreenRepeatLimit = 5)).post(PostJob("Hi", dryRun = false)) {}
        assertEquals(EngineOutcome.Aborted("stuck on tiktok.editor", pauseAccount = true), outcome)
        assertEquals(4, device.taps.size) // 5th sighting stops before tapping
    }

    @Test
    fun popupMidFlowIsClosed() = runTest {
        val withPopup: RulesFile = rules.copy(screens = rules.screens + TestSupport.rules(
            """{"platform":"TIKTOK","rulesVersion":1,"packageNames":[],"supportedAppVersions":[],"screens":[
               {"id":"popup.drafts","flow":"any","match":{"all":[{"text":"Drafts"}],"none":[{"text":"Post"}]},
                "actions":[{"type":"BACK"}]}]}"""
        ).screens)
        // A screen with "Drafts" but no "Post" = our synthetic popup; BACK returns to post details.
        val popupScreen = TestSupport.screen("post_details").let { snap ->
            ScreenSnapshot.fromJson(kotlinx.serialization.json.Json.parseToJsonElement(snap.toJson().replace("\"Post\"", "\"Later\"")))
        }
        var shown = false
        lateinit var device: FakeDevice
        device = FakeDevice(this, editor, onTap = { node ->
            when (firstText(node)) {
                "Next" -> current = if (!shown) popupScreen.also { shown = true } else details
                "Post" -> current = posted
            }
        })
        val engine = ScreenEngine(device, withPopup, limits) { id, action, _ ->
            if (id == "popup.drafts") device.current = details
        }
        val outcome = engine.post(PostJob("Hi", dryRun = false)) {}
        assertEquals(EngineOutcome.Done("demo_first"), outcome)
        assertTrue(device.events.contains("back"))
    }

    @Test
    fun neverTapStopsBeforeTappingYourStory() = runTest {
        val bad = rules.copy(screens = rules.screens.map {
            if (it.id == "tiktok.editor") it.copy(actions = listOf(com.mediamanager.automation.rules.Action(
                com.mediamanager.automation.rules.ActionType.TAP, com.mediamanager.automation.rules.Selector(text = "Your Story"))))
            else it
        })
        val device = FakeDevice(this, editor)
        val outcome = ScreenEngine(device, bad, limits).post(PostJob("Hi", dryRun = false)) {}
        assertEquals(EngineOutcome.Aborted("never-tap element on tiktok.editor", pauseAccount = true), outcome)
        assertTrue(device.taps.isEmpty())
    }

    @Test
    fun dryRunNeverTapsPostAndBacksOut() = runTest {
        var committed = false
        lateinit var device: FakeDevice
        device = FakeDevice(this, editor, onTap = postFlowTap())
        val engine = ScreenEngine(device, rules, limits) { id, action, _ ->
            if (action == "back" && device.backPresses >= 1) device.foreground = "com.mediamanager"
        }
        val outcome = engine.post(PostJob("Hi", dryRun = true)) { committed = true }
        assertEquals(EngineOutcome.DryRunOk, outcome)
        assertFalse(committed)
        assertFalse(device.events.contains("tap:Post"))
    }

    @Test
    fun handleFlowGoesToProfileAndReadsHandle() = runTest {
        val device = FakeDevice(this, tabs, onTap = { node -> if (node.desc == "Profile") current = profile })
        assertEquals(EngineOutcome.HandleRead("@demo_first12"), ScreenEngine(device, rules, limits).readHandle())
    }
}
