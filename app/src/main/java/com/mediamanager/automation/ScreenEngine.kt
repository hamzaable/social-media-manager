package com.mediamanager.automation

import com.mediamanager.automation.rules.Action
import com.mediamanager.automation.rules.ActionType
import com.mediamanager.automation.rules.RulesFile
import com.mediamanager.automation.rules.Screen
import com.mediamanager.data.db.SettingsEntity
import kotlinx.coroutines.delay

/** What the engine needs from the tablet. Implemented by AutomationService and by a fake in tests. */
interface DeviceActions {
    /** The platform app's windows only, or null when none of [packages] is on screen. */
    suspend fun snapshot(packages: List<String>): ScreenSnapshot?
    /** Clock (ms) of the last accessibility event, for "screen stopped changing". */
    fun lastEventAtMs(): Long
    fun nowMs(): Long
    suspend fun tap(node: ElementNode): Boolean
    suspend fun setText(node: ElementNode, text: String): Boolean
    suspend fun paste(node: ElementNode, text: String): Boolean
    /** Current text of the element, read fresh from the screen. */
    suspend fun readText(node: ElementNode): String?
    suspend fun back()
    fun activePackage(): String?
}

data class EngineLimits(
    val maxSteps: Int,
    val maxRunMs: Long,
    val sameScreenRepeatLimit: Int,
    val settleMs: Long,
    val settlePollMs: Long,
    val settleGiveUpMs: Long,
    val uploadWaitMs: Long,
    val dryRunMaxBackPresses: Int,
    /** How often the screen is read while waiting for the upload confirmation. No settle wait there: the feed never stops moving. */
    val uploadPollMs: Long = 300,
    /** After the Post tap: still on the Post screen this long means the tap did nothing, so the video was not posted. */
    val postTapNoEffectMs: Long = 20_000,
) {
    companion object {
        fun from(s: SettingsEntity) = EngineLimits(
            maxSteps = s.maxStepsPerRun,
            maxRunMs = s.maxRunMinutes * 60_000L,
            sameScreenRepeatLimit = s.sameScreenRepeatLimit,
            settleMs = s.screenSettleMs.toLong(),
            settlePollMs = s.settlePollMs.toLong(),
            settleGiveUpMs = s.settleGiveUpSeconds * 1000L,
            uploadWaitMs = s.uploadConfirmWaitMinutes * 60_000L,
            dryRunMaxBackPresses = s.dryRunMaxBackPresses,
            uploadPollMs = s.uploadPollMs.toLong(),
            postTapNoEffectMs = s.postTapNoEffectSeconds * 1000L,
        )
    }
}

sealed interface EngineOutcome {
    /** Upload confirmed. [displayName] is the name in the "Video posted!" banner, if found. */
    data class Done(val displayName: String?) : EngineOutcome
    data class HandleRead(val handle: String) : EngineOutcome
    /** The switch flow tapped the account and TikTok is back on its main screen. */
    data object Switched : EngineOutcome
    /** A stop screen (login, CAPTCHA, ban notice). Always before the Post tap. */
    data class Stopped(val reason: String, val screenId: String) : EngineOutcome
    /** Stopped before the Post tap. [pauseAccount] for unknown/ambiguous/stuck screens. */
    data class Aborted(val reason: String, val pauseAccount: Boolean) : EngineOutcome
    /** After the Post tap without confirmation: the video may be live. */
    data class Unknown(val reason: String) : EngineOutcome
    data object DryRunOk : EngineOutcome
}

enum class Flow(val id: String) { HANDLE("handle"), SWITCH("switch"), POST("post") }

class PostJob(val caption: String, val dryRun: Boolean)

/** Called for each step with the matched screen id (or UNKNOWN/NONE) and what was done. */
typealias StepListener = suspend (screenId: String, action: String, snapshot: ScreenSnapshot?) -> Unit

class ScreenEngine(
    private val device: DeviceActions,
    private val rules: RulesFile,
    private val limits: EngineLimits,
    private val onStep: StepListener = { _, _, _ -> },
) {
    private class Abort(val outcome: EngineOutcome) : Exception()

    private fun screensFor(flow: Flow) = rules.screens.filter { it.flow == flow.id || it.flow == "any" }

    /** Values for "{name}" placeholders in selectors, e.g. "handle" → the target account's handle without "@". */
    private var vars: Map<String, String> = emptyMap()

    /** Opens nothing itself: the caller has already brought the profile tab or the app to the front. */
    suspend fun readHandle(): EngineOutcome = runLoop(Flow.HANDLE, job = null)

    /** From the profile tab: opens TikTok's account switcher and taps [handle]. Ends with Switched on TikTok's main screen. */
    suspend fun switchAccount(handle: String): EngineOutcome {
        vars = mapOf("handle" to handle.trim().removePrefix("@"))
        return try {
            runLoop(Flow.SWITCH, job = null)
        } finally {
            vars = emptyMap()
        }
    }

    /** Runs the post flow from TikTok's editor, after the video was shared. [onBeforeCommit] runs just before the Post tap. */
    suspend fun post(job: PostJob, onBeforeCommit: suspend () -> Unit): EngineOutcome =
        runLoop(Flow.POST, job, onBeforeCommit)

    /**
     * An earlier run can leave TikTok on its editor or Post screen, and TikTok reopens there.
     * Backs out of it (answering "Discard"). Null when there was nothing to clear or it was cleared.
     */
    suspend fun clearLeftovers(): EngineOutcome? {
        waitSettle()
        val snap = device.snapshot(rules.packageNames) ?: return null
        val leftover = editingScreen(snap) ?: return null
        onStep(leftover.id, "leftover from an earlier run: back out", snap)
        return if (backOut("clean up") { it == null || !isEditing(it) }) null
        else EngineOutcome.Aborted("could not leave ${leftover.id} left by an earlier run", pauseAccount = true)
    }

    /** The post-flow screen that edits a video (editor, Post screen) if one is showing; not uploading or posted. */
    private fun editingScreen(snap: ScreenSnapshot): Screen? = rules.screens.firstOrNull { s ->
        s.flow == Flow.POST.id && s.stop == null && s.actions.none { it.type == ActionType.DONE || it.type == ActionType.WAIT } &&
            ScreenMatcher.screenMatches(snap, s)
    }

    private fun isEditing(snap: ScreenSnapshot): Boolean = editingScreen(snap) != null

    private suspend fun runLoop(flow: Flow, job: PostJob?, onBeforeCommit: suspend () -> Unit = {}): EngineOutcome {
        val screens = screensFor(flow)
        val start = device.nowMs()
        var steps = 0
        var lastId: String? = null
        var repeats = 0
        try {
            while (true) {
                if (steps >= limits.maxSteps) return EngineOutcome.Aborted("too many steps ($steps)", pauseAccount = true)
                if (device.nowMs() - start > limits.maxRunMs) return EngineOutcome.Aborted("took longer than allowed", pauseAccount = true)
                steps++
                waitSettle()
                val snap = device.snapshot(rules.packageNames)
                if (snap == null) {
                    onStep("NONE", "app not in front", null)
                    repeats = if (lastId == "NONE") repeats + 1 else 1
                    lastId = "NONE"
                    if (repeats >= limits.sameScreenRepeatLimit) return EngineOutcome.Aborted("platform app not in front", pauseAccount = false)
                    delay(1000)
                    continue
                }
                val screen = when (val m = ScreenMatcher.match(snap, screens)) {
                    is MatchResult.Matched -> m.screen
                    MatchResult.None -> {
                        // Loading screens are briefly unknown: retry up to the repeat limit before stopping.
                        repeats = if (lastId == "UNKNOWN") repeats + 1 else 1
                        lastId = "UNKNOWN"
                        if (repeats >= limits.sameScreenRepeatLimit) {
                            onStep("UNKNOWN", "stop", snap)
                            return EngineOutcome.Aborted("unknown screen", pauseAccount = true)
                        }
                        onStep("UNKNOWN", "wait", snap)
                        delay(1000)
                        continue
                    }
                    is MatchResult.Ambiguous -> {
                        onStep("AMBIGUOUS", "stop: ${m.ids}", snap)
                        return EngineOutcome.Aborted("ambiguous screen: ${m.ids.joinToString()}", pauseAccount = true)
                    }
                }
                val onlyWaits = screen.actions.isNotEmpty() && screen.actions.all { it.type == ActionType.WAIT }
                repeats = if (screen.id == lastId) repeats + 1 else 1
                lastId = screen.id
                if (!onlyWaits && repeats >= limits.sameScreenRepeatLimit) {
                    onStep(screen.id, "stop: stuck", snap)
                    return EngineOutcome.Aborted("stuck on ${screen.id}", pauseAccount = true)
                }
                screen.stop?.let {
                    onStep(screen.id, "stop: ${it.reason}", snap)
                    return EngineOutcome.Stopped(it.reason, screen.id)
                }
                onStep(screen.id, screen.actions.joinToString { describe(it) }.ifEmpty { "none" }, snap)
                for (action in screen.actions) {
                    val result = perform(flow, screen, action, snap, job, onBeforeCommit)
                    if (result != null) return result
                }
            }
        } catch (a: Abort) {
            return a.outcome
        }
    }

    /** Returns an outcome to end the loop, or null to continue. */
    private suspend fun perform(
        flow: Flow,
        screen: Screen,
        action: Action,
        snap: ScreenSnapshot,
        job: PostJob?,
        onBeforeCommit: suspend () -> Unit,
    ): EngineOutcome? {
        when (action.type) {
            ActionType.TAP -> {
                if (action.commit) {
                    if (job == null) return EngineOutcome.Aborted("commit outside post flow", pauseAccount = true)
                    // Typing the caption can change the screen (TikTok adds location suggestions), and every snapshot
                    // renumbers the elements: find Post again in a fresh snapshot, never reuse the one from before the caption.
                    val fresh = verifyCaptionBeforeCommit(screen, job)
                    val node = targetFor(action, fresh, screen)
                    if (job.dryRun) return exitDryRun()
                    onBeforeCommit()
                    if (!device.tap(node)) {
                        onStep(screen.id, "Post tap refused", fresh)
                        backOut("clean up") { it == null || !isEditing(it) }
                        return EngineOutcome.Aborted("Post tap refused on ${screen.id}", pauseAccount = true)
                    }
                    return awaitUploadConfirmed(screen)
                }
                device.tap(targetFor(action, snap, screen))
            }
            ActionType.SET_CAPTION -> {
                if (job == null) return EngineOutcome.Aborted("caption outside post flow", pauseAccount = true)
                setCaption(requireField(action, snap, screen), job.caption)
            }
            ActionType.BACK -> device.back()
            ActionType.WAIT -> delay((action.waitMs ?: 1000).toLong())
            ActionType.DONE -> return when (flow) {
                Flow.HANDLE -> {
                    val sel = screen.handle ?: return EngineOutcome.Aborted("screen ${screen.id} has no handle rule", pauseAccount = true)
                    val node = ScreenMatcher.find(snap, sel) ?: return EngineOutcome.Aborted("handle not found on ${screen.id}", pauseAccount = true)
                    EngineOutcome.HandleRead(node.text ?: node.desc ?: "")
                }
                Flow.SWITCH -> EngineOutcome.Switched
                Flow.POST -> EngineOutcome.Done(readDisplayName(screen, snap))
            }
            ActionType.NONE -> Unit
        }
        return null
    }

    /** Resolves a TAP target to the nearest clickable ancestor and enforces the never-tap list. */
    private fun targetFor(action: Action, snap: ScreenSnapshot, screen: Screen): ElementNode {
        val raw = action.target ?: throw Abort(EngineOutcome.Aborted("tap without target on ${screen.id}", pauseAccount = true))
        val sel = resolve(raw)
        val found = ScreenMatcher.find(snap, sel) ?: throw Abort(
            EngineOutcome.Aborted(
                if (sel != raw) "${vars["handle"] ?: "target"} is not in the app's account list" else "tap target missing on ${screen.id}",
                pauseAccount = true,
            )
        )
        val target = ScreenMatcher.clickableTarget(found)
            ?: throw Abort(EngineOutcome.Aborted("nothing clickable for target on ${screen.id}", pauseAccount = true))
        if (isNeverTap(found) || isNeverTap(target)) {
            throw Abort(EngineOutcome.Aborted("never-tap element on ${screen.id}", pauseAccount = true))
        }
        return target
    }

    /** Replaces "{name}" placeholders in a selector's text fields with [vars]. */
    private fun resolve(s: com.mediamanager.automation.rules.Selector): com.mediamanager.automation.rules.Selector {
        if (vars.isEmpty()) return s
        fun r(v: String?) = v?.let { vars.entries.fold(it) { acc, (k, value) -> acc.replace("{$k}", value) } }
        return s.copy(text = r(s.text), textStartsWith = r(s.textStartsWith), textContains = r(s.textContains),
            desc = r(s.desc), descContains = r(s.descContains), hint = r(s.hint))
    }

    /** The target or any element inside it matches a never-tap selector. */
    private fun isNeverTap(node: ElementNode): Boolean {
        fun walk(n: ElementNode): Boolean = rules.neverTap.any { ScreenMatcher.matches(n, it) } || n.children.any(::walk)
        return walk(node)
    }

    private fun requireField(action: Action, snap: ScreenSnapshot, screen: Screen): ElementNode {
        val sel = action.target ?: throw Abort(EngineOutcome.Aborted("caption without target on ${screen.id}", pauseAccount = true))
        return ScreenMatcher.find(snap, sel)
            ?: throw Abort(EngineOutcome.Aborted("caption field missing on ${screen.id}", pauseAccount = true))
    }

    private suspend fun setCaption(field: ElementNode, caption: String) {
        device.setText(field, caption)
        delay(limits.settleMs)
        if (device.readText(field)?.trim() == caption.trim()) return
        device.setText(field, "")
        device.paste(field, caption)
        delay(limits.settleMs)
        val read = device.readText(field)
        if (read?.trim() != caption.trim()) {
            throw Abort(EngineOutcome.Aborted("caption mismatch: field shows '${read.orEmpty().take(80)}'", pauseAccount = false))
        }
    }

    /** Takes a fresh snapshot of the commit screen; its caption field must still hold exactly the caption. */
    private suspend fun verifyCaptionBeforeCommit(screen: Screen, job: PostJob): ScreenSnapshot {
        val fresh = device.snapshot(rules.packageNames)
            ?: throw Abort(EngineOutcome.Aborted("app left the screen before Post", pauseAccount = false))
        val captionAction = screen.actions.firstOrNull { it.type == ActionType.SET_CAPTION } ?: return fresh
        val field = requireField(captionAction, fresh, screen)
        val text = device.readText(field)
        if (text?.trim() != job.caption.trim()) {
            throw Abort(EngineOutcome.Aborted("caption changed before Post: '${text.orEmpty().take(80)}'", pauseAccount = false))
        }
        return fresh
    }

    private suspend fun awaitUploadConfirmed(commitScreen: Screen): EngineOutcome {
        val screens = screensFor(Flow.POST)
        val deadline = device.nowMs() + limits.uploadWaitMs
        var stillOnCommitSince: Long? = null
        while (device.nowMs() < deadline) {
            // No settle wait: a playing video keeps the screen changing, and the "Video posted!" banner shows only briefly.
            val snap = device.snapshot(rules.packageNames)
            if (snap != null && ScreenMatcher.screenMatches(snap, commitScreen)) {
                // TikTok leaves the Post screen as soon as Post is tapped. Still here = the tap did nothing.
                val since = stillOnCommitSince ?: device.nowMs().also { stillOnCommitSince = it }
                if (device.nowMs() - since >= limits.postTapNoEffectMs) {
                    onStep(commitScreen.id, "Post tap had no effect", snap)
                    backOut("clean up") { it == null || !isEditing(it) }
                    return EngineOutcome.Aborted("Post tap had no effect: still on ${commitScreen.id}", pauseAccount = true)
                }
            } else {
                stillOnCommitSince = null
            }
            if (snap != null) {
                val done = screens.firstOrNull { s ->
                    s.actions.any { it.type == ActionType.DONE } && ScreenMatcher.screenMatches(snap, s)
                }
                if (done != null) {
                    onStep(done.id, "upload confirmed", snap)
                    return EngineOutcome.Done(readDisplayName(done, snap))
                }
                val popup = screens.firstOrNull { s ->
                    s.flow == "any" && s.stop == null && ScreenMatcher.screenMatches(snap, s)
                }
                if (popup != null) {
                    onStep(popup.id, "close popup while uploading", snap)
                    runCatching { popup.actions.filter { it.type == ActionType.TAP && !it.commit }.forEach { device.tap(targetFor(it, snap, popup)) } }
                }
            }
            delay(limits.uploadPollMs)
        }
        onStep("UNKNOWN", "no upload confirmation", null)
        return EngineOutcome.Unknown("no upload confirmation within ${limits.uploadWaitMs / 60_000} min")
    }

    private fun readDisplayName(screen: Screen, snap: ScreenSnapshot): String? =
        screen.displayName?.let { ScreenMatcher.find(snap, it) }?.let { it.text ?: it.desc }

    /** Backs out of TikTok without posting. */
    private suspend fun exitDryRun(): EngineOutcome =
        if (backOut("dry-run") { it == null }) EngineOutcome.DryRunOk
        else EngineOutcome.Aborted("dry-run could not leave the app", pauseAccount = false)

    /**
     * Presses Back until [done] holds for the current screen (null = the app is no longer in front).
     * "Discard" popups are answered with their (discard) action. Never throws: a missing target just presses Back.
     */
    private suspend fun backOut(label: String, done: (ScreenSnapshot?) -> Boolean): Boolean {
        val exitScreens = rules.screens.filter { it.dryRunExit }
        repeat(limits.dryRunMaxBackPresses) {
            val snap = if (device.activePackage() in rules.packageNames) device.snapshot(rules.packageNames) else null
            if (done(snap)) return true
            if (snap == null) return false
            val exit = exitScreens.firstOrNull { ScreenMatcher.screenMatches(snap, it) }
            val tapped = exit != null && runCatching {
                onStep(exit.id, "$label: discard", snap)
                exit.actions.filter { it.type == ActionType.TAP }.forEach { device.tap(targetFor(it, snap, exit)) }
            }.isSuccess
            if (!tapped) {
                onStep(label.uppercase().replace(Regex("[ -]"), "_"), "back", snap)
                device.back()
            }
            delay(limits.settleMs)
        }
        val snap = if (device.activePackage() in rules.packageNames) device.snapshot(rules.packageNames) else null
        return done(snap)
    }

    private suspend fun waitSettle() {
        val giveUp = device.nowMs() + limits.settleGiveUpMs
        while (device.nowMs() < giveUp) {
            if (device.nowMs() - device.lastEventAtMs() >= limits.settleMs) return
            delay(limits.settlePollMs)
        }
    }

    private fun describe(a: Action): String = buildString {
        append(a.type.name)
        a.target?.let { t -> append(" ").append(listOfNotNull(t.text, t.textStartsWith, t.desc, t.hint, t.viewId).firstOrNull() ?: "?") }
        if (a.commit) append(" (commit)")
    }
}
