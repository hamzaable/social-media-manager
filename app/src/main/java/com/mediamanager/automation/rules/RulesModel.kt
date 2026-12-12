package com.mediamanager.automation.rules

import kotlinx.serialization.Serializable

/** Screen rules for one platform app. See docs/rules-format.md. */
@Serializable
data class RulesFile(
    val platform: String,
    val rulesVersion: Int,
    val packageNames: List<String>,
    /** versionName values these rules were tested on. Information only: other versions still post. */
    val supportedAppVersions: List<String>,
    val captionMaxLength: Int = 2200,
    /** Optional activity for the share intent; null lets Android pick TikTok's share activity. */
    val shareActivity: String? = null,
    /** Elements the engine must never tap, whatever a screen says (TikTok: "Your Story"). */
    val neverTap: List<Selector> = emptyList(),
    val screens: List<Screen>,
)

@Serializable
data class Screen(
    val id: String,
    /** Which flow this screen belongs to: "handle", "switch", "post", "any" (popups) or "dryrun". */
    val flow: String = "any",
    val match: Match,
    val actions: List<Action> = emptyList(),
    /** Present on screens that must end the run (login, CAPTCHA, ban notice). */
    val stop: Stop? = null,
    /** Popups used when backing out of a dry-run ("discard post?"): always discard, never save. */
    val dryRunExit: Boolean = false,
    /** Where the account handle is shown on this screen. */
    val handle: Selector? = null,
    /** On the upload-confirmed screen: where the posting account's display name is shown. */
    val displayName: Selector? = null,
)

@Serializable
data class Match(val all: List<Selector> = emptyList(), val none: List<Selector> = emptyList())

@Serializable
data class Stop(val reason: String)

/**
 * Every field given must match. Text matching first: TikTok's view ids are scrambled and change per version.
 * Text fields may contain "{handle}": the target account's handle without "@" (switch flow).
 */
@Serializable
data class Selector(
    val text: String? = null,
    val textStartsWith: String? = null,
    val textContains: String? = null,
    val desc: String? = null,
    val descContains: String? = null,
    val hint: String? = null,
    val viewId: String? = null,
    val className: String? = null,
    val index: Int? = null,
)

@Serializable
enum class ActionType { TAP, SET_CAPTION, BACK, WAIT, DONE, NONE }

@Serializable
data class Action(
    val type: ActionType,
    val target: Selector? = null,
    val waitMs: Int? = null,
    /** True only on the Post tap: the point of no return. */
    val commit: Boolean = false,
)
