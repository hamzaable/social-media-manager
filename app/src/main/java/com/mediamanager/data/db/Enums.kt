package com.mediamanager.data.db

enum class Platform(val packageNames: List<String>, val rulesAsset: String) {
    TIKTOK(listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"), "rules/tiktok.json"),
}

/** Which folder of its bucket a video file is in. */
enum class VideoLocation { QUEUED, POSTED, FAILED }

/** Final result of one video for one account. */
enum class ResultKind { POSTED, FAILED, UNKNOWN }

/**
 * DONE = the slot ran and posted. FAILED = it ran and did not post; it does not use up one of the account's posts
 * for the day, so re-planning adds a new slot. UNKNOWN = Post was tapped without confirmation (counts as used).
 */
enum class SlotStatus {
    PLANNED, RUNNING, DONE, MISSED, SKIPPED, FAILED, UNKNOWN;

    val label: String get() = if (this == DONE) "posted" else name.lowercase()

    companion object {
        fun afterAttempt(result: AttemptResult?): SlotStatus = when (result) {
            AttemptResult.POSTED, AttemptResult.DRY_RUN_OK -> DONE
            AttemptResult.UNKNOWN -> UNKNOWN
            AttemptResult.FAILED, AttemptResult.ABORTED_BEFORE_POST -> FAILED
            null -> MISSED
        }
    }
}

enum class AttemptPhase { STARTED, POST_TAPPED, FINISHED }

enum class AttemptResult { POSTED, FAILED, UNKNOWN, ABORTED_BEFORE_POST, DRY_RUN_OK }
