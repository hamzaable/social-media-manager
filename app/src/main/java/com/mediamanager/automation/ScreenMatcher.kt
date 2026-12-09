package com.mediamanager.automation

import com.mediamanager.automation.rules.Screen
import com.mediamanager.automation.rules.Selector

sealed interface MatchResult {
    data class Matched(val screen: Screen) : MatchResult
    data object None : MatchResult
    data class Ambiguous(val ids: List<String>) : MatchResult
}

object ScreenMatcher {

    fun match(snapshot: ScreenSnapshot, screens: List<Screen>): MatchResult {
        val hits = screens.filter { screenMatches(snapshot, it) }
        return when (hits.size) {
            0 -> MatchResult.None
            1 -> MatchResult.Matched(hits.single())
            else -> MatchResult.Ambiguous(hits.map { it.id })
        }
    }

    fun screenMatches(snapshot: ScreenSnapshot, screen: Screen): Boolean =
        screen.match.all.all { find(snapshot, it) != null } && screen.match.none.none { find(snapshot, it) != null }

    fun find(snapshot: ScreenSnapshot, selector: Selector): ElementNode? {
        val hits = snapshot.all.filter { matches(it, selector) }
        return if (selector.index != null) hits.getOrNull(selector.index) else hits.firstOrNull()
    }

    fun matches(n: ElementNode, s: Selector): Boolean {
        if (s.text != null && n.text != s.text) return false
        if (s.textStartsWith != null && n.text?.startsWith(s.textStartsWith, ignoreCase = true) != true) return false
        if (s.textContains != null && n.text?.contains(s.textContains, ignoreCase = true) != true) return false
        if (s.desc != null && n.desc != s.desc) return false
        if (s.descContains != null && n.desc?.contains(s.descContains, ignoreCase = true) != true) return false
        if (s.hint != null && n.hint != s.hint) return false
        if (s.className != null && n.className != s.className) return false
        if (s.viewId != null && !viewIdMatches(n.viewId, s.viewId)) return false
        return true
    }

    /** "q5k" matches "com.zhiliaoapp.musically:id/q5k"; a full id must match exactly. */
    private fun viewIdMatches(actual: String?, wanted: String): Boolean =
        actual != null && (actual == wanted || actual.endsWith(":id/$wanted"))

    /** The element itself if clickable, otherwise its nearest clickable ancestor. */
    fun clickableTarget(n: ElementNode): ElementNode? = generateSequence(n) { it.parent }.firstOrNull { it.clickable }
}
