package com.mediamanager.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate

@Entity(tableName = "bucket")
data class BucketEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Instant,
    val enabled: Boolean = true,
)

@Entity(
    tableName = "video",
    foreignKeys = [ForeignKey(entity = BucketEntity::class, parentColumns = ["id"], childColumns = ["bucketId"])],
    indices = [Index(value = ["bucketId", "contentHash"], unique = true)],
)
data class VideoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bucketId: Long,
    val fileName: String,
    val contentHash: String,
    val title: String = "",
    val caption: String = "",
    val tags: List<String> = emptyList(),
    val addedAt: Instant,
    val location: VideoLocation = VideoLocation.QUEUED,
    /** Posting order inside the bucket (lower first), set by dragging in the app. Added in database version 4. */
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,
)

@Entity(
    tableName = "account",
    foreignKeys = [ForeignKey(entity = BucketEntity::class, parentColumns = ["id"], childColumns = ["bucketId"])],
    indices = [Index("bucketId")],
)
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val platform: Platform = Platform.TIKTOK,
    /** Handle on the profile tab, e.g. "@demo_first12". Checked before every share. */
    val expectedHandle: String,
    /** Name in TikTok's "Video posted!" banner, e.g. "demo_first". Checked after every post. Blank = not checked. */
    val expectedDisplayName: String = "",
    val bucketId: Long,
    val postsPerDay: Int = 3,
    /** Minutes since midnight. */
    val activeFromMinute: Int = 9 * 60,
    val activeToMinute: Int = 22 * 60,
    val minGapMinutes: Int = 90,
    val pausedUntil: Instant? = null,
    val pauseReason: String? = null,
    val enabled: Boolean = true,
    /** Set by the planner when the day's posts didn't all fit. */
    val planWarning: String? = null,
)

@Entity(tableName = "account_video_result", primaryKeys = ["accountId", "videoId"], indices = [Index("videoId")])
data class AccountVideoResultEntity(
    val accountId: Long,
    val videoId: Long,
    val result: ResultKind,
    val attemptId: Long,
    val at: Instant,
)

@Entity(
    tableName = "slot",
    foreignKeys = [ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["accountId"])],
    indices = [Index("accountId"), Index(value = ["status", "plannedAt"])],
)
data class SlotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val date: LocalDate,
    val plannedAt: Instant,
    val status: SlotStatus = SlotStatus.PLANNED,
    val skipReason: String? = null,
)

@Entity(
    tableName = "attempt",
    foreignKeys = [ForeignKey(entity = SlotEntity::class, parentColumns = ["id"], childColumns = ["slotId"])],
    indices = [Index("slotId"), Index("phase"), Index("accountId")],
)
data class AttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Null for a dry-run. */
    val slotId: Long?,
    val accountId: Long,
    val videoId: Long,
    val dryRun: Boolean = false,
    val startedAt: Instant,
    val endedAt: Instant? = null,
    val phase: AttemptPhase = AttemptPhase.STARTED,
    val result: AttemptResult? = null,
    val reason: String? = null,
    val appVersion: String? = null,
    val rulesVersion: Int? = null,
    /** "Video posted!" banner showed a different display name. */
    val wrongAccount: Boolean = false,
)

@Entity(
    tableName = "step_log",
    foreignKeys = [ForeignKey(
        entity = AttemptEntity::class,
        parentColumns = ["id"],
        childColumns = ["attemptId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("attemptId"), Index("at")],
)
data class StepLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val attemptId: Long,
    val stepIndex: Int,
    val at: Instant,
    val screenId: String,
    val action: String,
    val screenshotPath: String? = null,
    val treePath: String? = null,
)

@Entity(tableName = "platform_state")
data class PlatformStateEntity(
    @PrimaryKey val platform: Platform,
    val acrossAccountGapMinutes: Int = 20,
    val pausedUntil: Instant? = null,
    val pauseReason: String? = null,
)

/** Single row (id = 1). Defaults are the starting values from the design's Settings table. */
@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 1,
    val stopSwitch: Boolean = false,
    val runLockHeldUntil: Instant? = null,
    /** Tablet language saved at setup; posting pauses if it changes. */
    val setupLanguage: String? = null,
    val confirmedAutoUpdateOff: Boolean = false,
    val confirmedAutostart: Boolean = false,
    /** Lock the screen when a scheduled post ends. Added in database version 2. */
    @ColumnInfo(defaultValue = "1") val lockAfterScheduledPost: Boolean = true,
    // Planning
    val dailyPlanTimeMinute: Int = 5,
    val planRetries: Int = 50,
    val postsPerDayWarnAbove: Int = 10,
    val minGapWarnBelowMinutes: Int = 30,
    // Running
    val lateStartLimitMinutes: Int = 15,
    val tabletInUseWaitMinutes: Int = 10,
    val tabletInUseRecheckMinutes: Int = 2,
    val runLockMinutes: Int = 10,
    val unlockTimeoutSeconds: Int = 5,
    val uploadConfirmWaitMinutes: Int = 3,
    /** Added in database version 3. */
    @ColumnInfo(defaultValue = "300") val uploadPollMs: Int = 300,
    /** Still on the Post screen this long after tapping Post = the tap did nothing. Added in database version 5. */
    @ColumnInfo(defaultValue = "20") val postTapNoEffectSeconds: Int = 20,
    // Screen engine
    val maxStepsPerRun: Int = 40,
    val maxRunMinutes: Int = 5,
    val sameScreenRepeatLimit: Int = 3,
    val screenSettleMs: Int = 700,
    val settlePollMs: Int = 100,
    val settleGiveUpSeconds: Int = 5,
    val dryRunMaxBackPresses: Int = 6,
    // Pausing
    val pauseEndsAtMinute: Int = 0,
    val platformPauseAfterUnknowns: Int = 2,
    // Summary
    val summaryTimeMinute: Int = 23 * 60,
    val lowBucketWarnDays: Int = 3,
    // Logs
    val logRetentionDays: Int = 14,
    val screenshotQuality: Int = 70,
)
