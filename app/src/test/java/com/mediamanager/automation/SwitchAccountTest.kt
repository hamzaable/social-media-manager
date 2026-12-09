package com.mediamanager.automation

import com.mediamanager.TestSupport
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Recorded 2026-12-07 on TikTok 48.0.4 with two accounts: @demo_first12 (display demo_first) and @demo_second66. */
class SwitchAccountTest {
    private val rules = TestSupport.tiktokRules()
    private val firstProfile = TestSupport.screen("profile")
    private val timesProfile = TestSupport.screen("profile_times")
    private val sheet = TestSupport.screen("switch_sheet")
    private val feed = TestSupport.screen("feed")
    private val limits = EngineLimits(40, 300_000, 3, 700, 100, 5_000, 180_000, 6)

    private fun matched(screen: String, flow: String): String? =
        (ScreenMatcher.match(TestSupport.screen(screen), rules.screens.filter { it.flow == flow || it.flow == "any" }) as? MatchResult.Matched)?.screen?.id

    @Test fun switchScreensMatch() {
        assertEquals("tiktok.switch.profile", matched("profile", "switch"))
        assertEquals("tiktok.switch.profile", matched("profile_times", "switch"))
        assertEquals("tiktok.switch.sheet", matched("switch_sheet", "switch"))
        assertEquals("tiktok.switch.done", matched("feed", "switch"))
        assertEquals("tiktok.main_tabs", matched("feed", "handle"))
        assertEquals("tiktok.profile", matched("profile_times", "handle"))
    }

    @Test fun popupsMatchInEveryFlow() {
        for (flow in listOf("handle", "switch", "post")) {
            assertEquals("tiktok.popup.review_again", matched("popup_review", flow))
            assertEquals("tiktok.popup.avatar_intro", matched("popup_avatar", flow))
        }
    }

    @Test fun switchesToTheOtherAccountAndReadsItsHandle() = runTest {
        val device = FakeDevice(this, firstProfile, onTap = { node ->
            when {
                node.viewId?.endsWith(":id/teq") == true -> current = sheet
                node.desc == "demo_second66" -> current = feed
                node.desc == "Profile" -> current = timesProfile
            }
        })
        val engine = ScreenEngine(device, rules, limits)
        assertEquals(EngineOutcome.HandleRead("@demo_first12"), engine.readHandle())
        assertEquals(EngineOutcome.Switched, engine.switchAccount("@demo_second66"))
        assertEquals(EngineOutcome.HandleRead("@demo_second66"), engine.readHandle())
        assertTrue(device.events.none { it.contains("Add account") })
    }

    @Test fun accountNotInTheListStops() = runTest {
        val device = FakeDevice(this, firstProfile, onTap = { node ->
            if (node.viewId?.endsWith(":id/teq") == true) current = sheet
        })
        val outcome = ScreenEngine(device, rules, limits).switchAccount("@someoneelse")
        assertEquals(EngineOutcome.Aborted("someoneelse is not in the app's account list", pauseAccount = true), outcome)
    }
}
