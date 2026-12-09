package com.mediamanager.data

import com.mediamanager.data.db.SettingsEntity

/** One editable number on the Settings screen, with its allowed range. Times are minutes since midnight. */
data class SettingSpec(
    val key: String,
    val group: String,
    val label: String,
    val range: IntRange,
    val isTime: Boolean = false,
    val unit: String = "",
    val get: (SettingsEntity) -> Int,
    val set: (SettingsEntity, Int) -> SettingsEntity,
)

object SettingsSpec {
    private val DAY = 0..(24 * 60 - 1)

    val all: List<SettingSpec> = listOf(
        SettingSpec("dailyPlanTime", "Planning", "Plan next day at", DAY, isTime = true, get = { it.dailyPlanTimeMinute }, set = { s, v -> s.copy(dailyPlanTimeMinute = v) }),
        SettingSpec("planRetries", "Planning", "Re-picks when accounts clash", 1..500, get = { it.planRetries }, set = { s, v -> s.copy(planRetries = v) }),
        SettingSpec("postsPerDayWarnAbove", "Planning", "Warn above posts per day", 1..100, get = { it.postsPerDayWarnAbove }, set = { s, v -> s.copy(postsPerDayWarnAbove = v) }),
        SettingSpec("minGapWarnBelowMinutes", "Planning", "Warn below gap", 0..240, unit = "min", get = { it.minGapWarnBelowMinutes }, set = { s, v -> s.copy(minGapWarnBelowMinutes = v) }),
        SettingSpec("lateStartLimitMinutes", "Running", "Skip post if alarm is later than", 1..120, unit = "min", get = { it.lateStartLimitMinutes }, set = { s, v -> s.copy(lateStartLimitMinutes = v) }),
        SettingSpec("tabletInUseWaitMinutes", "Running", "Wait while tablet is in use", 0..60, unit = "min", get = { it.tabletInUseWaitMinutes }, set = { s, v -> s.copy(tabletInUseWaitMinutes = v) }),
        SettingSpec("tabletInUseRecheckMinutes", "Running", "Re-check every", 1..10, unit = "min", get = { it.tabletInUseRecheckMinutes }, set = { s, v -> s.copy(tabletInUseRecheckMinutes = v) }),
        SettingSpec("runLockMinutes", "Running", "Stuck run expires after", 2..60, unit = "min", get = { it.runLockMinutes }, set = { s, v -> s.copy(runLockMinutes = v) }),
        SettingSpec("unlockTimeoutSeconds", "Running", "Wait for lock screen to clear", 1..30, unit = "s", get = { it.unlockTimeoutSeconds }, set = { s, v -> s.copy(unlockTimeoutSeconds = v) }),
        SettingSpec("uploadConfirmWaitMinutes", "Running", "Wait for upload confirmation", 1..30, unit = "min", get = { it.uploadConfirmWaitMinutes }, set = { s, v -> s.copy(uploadConfirmWaitMinutes = v) }),
        SettingSpec("uploadPollMs", "Running", "Check for upload confirmation every", 100..2000, unit = "ms", get = { it.uploadPollMs }, set = { s, v -> s.copy(uploadPollMs = v) }),
        SettingSpec("postTapNoEffectSeconds", "Running", "Post tap failed if still on Post screen after", 5..120, unit = "s", get = { it.postTapNoEffectSeconds }, set = { s, v -> s.copy(postTapNoEffectSeconds = v) }),
        SettingSpec("maxStepsPerRun", "Screen engine", "Max screens per post", 5..200, get = { it.maxStepsPerRun }, set = { s, v -> s.copy(maxStepsPerRun = v) }),
        SettingSpec("maxRunMinutes", "Screen engine", "Max time per post (before Post tap)", 1..30, unit = "min", get = { it.maxRunMinutes }, set = { s, v -> s.copy(maxRunMinutes = v) }),
        SettingSpec("sameScreenRepeatLimit", "Screen engine", "Stop when same screen repeats", 2..20, unit = "times", get = { it.sameScreenRepeatLimit }, set = { s, v -> s.copy(sameScreenRepeatLimit = v) }),
        SettingSpec("screenSettleMs", "Screen engine", "Screen must be still for", 100..5000, unit = "ms", get = { it.screenSettleMs }, set = { s, v -> s.copy(screenSettleMs = v) }),
        SettingSpec("settlePollMs", "Screen engine", "Check stillness every", 50..1000, unit = "ms", get = { it.settlePollMs }, set = { s, v -> s.copy(settlePollMs = v) }),
        SettingSpec("settleGiveUpSeconds", "Screen engine", "Read screen anyway after", 1..30, unit = "s", get = { it.settleGiveUpSeconds }, set = { s, v -> s.copy(settleGiveUpSeconds = v) }),
        SettingSpec("dryRunMaxBackPresses", "Screen engine", "Dry-run max Back presses", 1..20, get = { it.dryRunMaxBackPresses }, set = { s, v -> s.copy(dryRunMaxBackPresses = v) }),
        SettingSpec("pauseEndsAt", "Pausing", "Automatic pauses end at", DAY, isTime = true, get = { it.pauseEndsAtMinute }, set = { s, v -> s.copy(pauseEndsAtMinute = v) }),
        SettingSpec("platformPauseAfterUnknowns", "Pausing", "Pause platform after unknown results in a row", 1..20, get = { it.platformPauseAfterUnknowns }, set = { s, v -> s.copy(platformPauseAfterUnknowns = v) }),
        SettingSpec("summaryTime", "Summary", "End-of-day summary at", DAY, isTime = true, get = { it.summaryTimeMinute }, set = { s, v -> s.copy(summaryTimeMinute = v) }),
        SettingSpec("lowBucketWarnDays", "Summary", "Warn when fewer days of videos left", 0..30, unit = "days", get = { it.lowBucketWarnDays }, set = { s, v -> s.copy(lowBucketWarnDays = v) }),
        SettingSpec("logRetentionDays", "Logs", "Keep screenshots for", 1..365, unit = "days", get = { it.logRetentionDays }, set = { s, v -> s.copy(logRetentionDays = v) }),
        SettingSpec("screenshotQuality", "Logs", "Screenshot quality", 10..100, get = { it.screenshotQuality }, set = { s, v -> s.copy(screenshotQuality = v) }),
    )

    fun formatTime(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

    fun parseTime(text: String): Int? {
        val parts = text.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return if (h in 0..23 && m in 0..59) h * 60 + m else null
    }
}
