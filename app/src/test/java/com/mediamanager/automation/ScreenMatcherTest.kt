package com.mediamanager.automation

import com.mediamanager.TestSupport
import com.mediamanager.automation.rules.RulesValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenMatcherTest {
    private val rules = TestSupport.tiktokRules()
    private fun flow(id: String) = rules.screens.filter { it.flow == id || it.flow == "any" }

    private fun matchedId(screen: String, flow: String): String? =
        (ScreenMatcher.match(TestSupport.screen(screen), flow(flow)) as? MatchResult.Matched)?.screen?.id

    @Test fun builtInRulesAreValid() {
        val result = RulesValidator.validate(rules)
        assertTrue(result.errors.toString(), result.ok)
    }

    @Test fun postFlowScreensMatchExactlyOne() {
        assertEquals("tiktok.editor", matchedId("editor", "post"))
        assertEquals("tiktok.post_details", matchedId("post_details", "post"))
        assertEquals("tiktok.uploading", matchedId("uploading", "post"))
        assertEquals("tiktok.posted", matchedId("posted", "post"))
    }

    @Test fun handleFlowScreens() {
        assertEquals("tiktok.profile", matchedId("profile", "handle"))
        assertEquals("tiktok.main_tabs", matchedId("posted", "handle"))
    }

    @Test fun profileShowsTheHandle() {
        val sel = rules.screens.first { it.id == "tiktok.profile" }.handle!!
        assertEquals("@demo_first12", ScreenMatcher.find(TestSupport.screen("profile"), sel)?.text)
    }

    @Test fun postedBannerShowsDisplayName() {
        val sel = rules.screens.first { it.id == "tiktok.posted" }.displayName!!
        assertEquals("demo_first", ScreenMatcher.find(TestSupport.screen("posted"), sel)?.text)
    }

    @Test fun nextIsTappedThroughItsOwnClickableParentNotYourStory() {
        val snap = TestSupport.screen("editor")
        val next = ScreenMatcher.find(snap, com.mediamanager.automation.rules.Selector(text = "Next"))!!
        val target = ScreenMatcher.clickableTarget(next)
        assertNotNull(target)
        fun texts(n: ElementNode): List<String?> = listOf(n.text) + n.children.flatMap(::texts)
        assertTrue("Next's parent must not contain Your Story", "Your Story" !in texts(target!!))
    }

    @Test fun unknownScreenMatchesNothing() {
        // Profile screen is not part of the post flow.
        assertEquals(MatchResult.None, ScreenMatcher.match(TestSupport.screen("profile"), flow("post")))
    }
}
