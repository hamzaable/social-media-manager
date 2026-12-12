# Media Manager: on-device video scheduler

*   **Author:** hamza saleemi
*   **Status:** Approved
*   **Date:** 2026-12-06

--------------------------------------------------------------------------------

## Overview

Media Manager is a personal Android app that posts short videos to the author's own social media accounts on a schedule. It runs on one dedicated Android tablet and operates the real TikTok, Instagram, Facebook and YouTube apps the way a person would. It opens the app, hands it the video, types the caption and tags, checks that the right account is active, and taps Post. It does this through Android's accessibility service, which lets one app read the screen of another app and tap its buttons.

No platform API and no server are used. Everything lives on the tablet: the videos, their captions, the schedule, the settings and the log.

The first version supports TikTok only. The other three platforms are added one at a time once TikTok has posted without problems for a set period.

## The Problem

The author has many short videos (for example 50) and several accounts on each platform. Posting them by hand every day, several times a day, across accounts, takes time and is easy to forget or get wrong.

The usual tools for this use the platforms' official APIs. The author does not want to use APIs. The alternative is to automate the platform apps directly on a real device. That brings its own problems:

*   **Ban risk.** Automating the apps breaks the platforms' terms of use. TikTok and Instagram look for automated behaviour, such as posting at the same exact times or repeated failed attempts. They can reduce an account's reach without telling the owner, or ban the account.
*   **Fragile screens.** The apps change their screens often and show random popups, so the automation breaks often.
*   **Unattended running.** Posts must go out at random times while nobody is watching. That needs a tablet that wakes itself up and isn't stopped by Android's battery saving.

**Proposed solution:** a native Kotlin app with an accessibility service and its own scheduler. Each account is linked to one bucket of videos, posts a set number of times per day at random times inside its active hours, and keeps a minimum gap between posts. The app records every result and never posts a video twice to the same account. When something unexpected happens, it stops and pauses that account instead of trying again, and lists the problem in an end-of-day summary.

## Goals

**Version 1 (TikTok):**

*   **Posts on schedule without the author.** One TikTok account, fed by one bucket, posts the configured number of videos per day at random times within its active hours, with no manual step.
*   **Never posts the same video twice to the same account.**
    *   Target: zero duplicate posts. A run that fails after Post was tapped counts as "unknown" and is never retried.
*   **Never posts to the wrong account.** TikTok shows the account handle only on the profile tab, not in the post flow (TikTok test, 2026-12-06). So the app reads the handle on the profile tab right before sharing the video, with nothing in between that could switch accounts. On a mismatch it stops. After posting, it also checks the display name in TikTok's "Video posted!" banner; a mismatch there cannot undo the post, but it pauses the platform and alerts the author.
    *   Target: zero wrong-account posts.
*   **Stops instead of fumbling.** On a CAPTCHA, a logout or any screen it doesn't recognise, the app does not post. It pauses that account for the rest of the day and records the reason.
*   **Can be tested without publishing.** A dry-run runs every step on the real account (share, caption, handle checks) and backs out instead of tapping Post. It is used to check new screen rules after a TikTok update.
*   **Shows the author what happened.**
    *   Every attempt is logged with its result, its reason, a screenshot, the screen's element structure and the TikTok app version.
    *   An end-of-day summary lists posted videos, failures and paused accounts.
*   **Videos are added in the app.** The author adds a video to a bucket on the tablet and types its title, caption and tags.
*   **Files are moved by result.** After every account linked to a bucket has a final result for a video, the file moves to the bucket's `posted/` folder (all succeeded) or `failed/` folder (any failed).

**After version 1:**

*   Several accounts per platform, with automatic account switching inside the platform app.
*   One bucket feeding several accounts and platforms. Results are tracked per account.
*   Instagram, Facebook and YouTube, each added only after its own end-to-end test succeeds.
*   CSV import of video details, matched to files by file name.

## Non-Goals

*   **Official platform APIs.** The author decided not to use them.
*   **A server, web dashboard or remote management.** Everything is managed on the tablet.
*   **iOS or iPhone support.** iOS does not allow one app to control another.
*   **Using the platforms' own scheduled-post feature.** The app's own scheduler decides when to post.
*   **Retrying failed posts.** Failures are logged and the file goes to `failed/`.
*   **Hiding the automation from detection.** The app will not use device-ID spoofing, app cloners or fake device data. Those are detection signals themselves and add more ban risk than they remove. The design limits risk by behaving modestly: random times, gaps between posts, a daily maximum, and stopping on the first unexpected screen.
*   **Unlocking a PIN-protected tablet.** Android does not allow it. The tablet uses a Swipe or None lock.
*   **Other users or clients.** The app is only for the author's own accounts.
*   **Video editing.** No trimming, music, filters or effects. Videos are posted as they are.
*   **Play Store distribution.** The app is installed with `adb install`.

## Open Questions

*   **Empty bucket:** What happens when a bucket runs out of videos? Proposed: skip the slot and list it in the end-of-day summary.
*   **Invalid video:** What happens when TikTok rejects a video's length or format? Proposed: mark it failed for that account, move it to `failed/`, and list it in the summary.
*   **Rule for dropping a platform:** When is a platform left out because its flow cannot be automated reliably? Proposed: if it cannot post end to end within a two-day test.
*   **Text fields per platform:** How the title, caption and tags map to each platform's fields. For example, YouTube has a title and a description, while TikTok has one caption. What happens when text is over a length limit?
*   **App updates:** How auto-updates of the platform apps are pinned, and how new button rules are tested after an update.

## Critical User Journeys (CUJs)

### CUJ 1: First-time setup

*   **Given**: A dedicated Android tablet with TikTok installed and logged in to the author's account. The Media Manager APK is installed with `adb install`.
*   **When**: The author opens Media Manager for the first time.
*   **Then**:
    *   A setup checklist shows each requirement with a button that opens the matching Android settings page:
        *   accessibility service on
        *   battery optimisation off for the app
        *   exact alarm permission granted
        *   notifications allowed
        *   screen lock set to Swipe or None
        *   TikTok auto-update off (manual check, the app cannot read this)
        *   tablet language fixed
    *   Posting stays disabled until every check the app can verify is green.

### CUJ 2: Add videos to a bucket

*   **Given**: A bucket "TikTok main" exists.
*   **When**: The author taps "Add videos", picks one or more videos with Android's photo picker, and types a title, caption and tags for each.
*   **Then**:
    *   Each video is copied into the app's private storage under that bucket.
    *   Each video is saved in the database with its details and a hash of its contents, and shows as "queued".
    *   The original file in the gallery is not touched.

### CUJ 3: Set up an account schedule

*   **Given**: The bucket has queued videos.
*   **When**: The author adds the TikTok account (expected handle, for example `@myhandle`), links it to the bucket, and sets 3 posts per day, active hours 09:00–22:00 and a minimum gap of 90 minutes.
*   **Then**:
    *   The app plans 3 random times for today within the remaining active hours, at least 90 minutes apart.
    *   The plan is shown on the home screen with the next planned post.

### CUJ 4: Unattended post succeeds

*   **Given**: The tablet is idle with the screen off and locked (Swipe lock). A slot is planned for 14:37.
*   **When**: The alarm fires at 14:37.
*   **Then**:
    *   The app wakes the screen and opens TikTok.
    *   It checks the active account handle and hands TikTok the oldest queued video through Android's Share feature.
    *   It types the caption and tags, reads them back, checks the handle again, and taps Post.
    *   It waits for TikTok to confirm the upload, and records the post as posted, with a screenshot of each step.
    *   Once every account linked to the bucket has posted the video, the file moves to `posted/`.
    *   The screen turns off again.

### CUJ 5: Something unexpected happens

*   **Given**: A slot fires while TikTok shows a CAPTCHA, a login screen or a screen the app has no rule for.
*   **When**: The app reads the screen and cannot match it to a known screen, or matches it to a "stop" screen.
*   **Then**:
    *   The app does not post. It presses Back until it leaves TikTok, and pauses the account until the end of the day.
    *   It records the reason with a screenshot. The video picked for this slot counts as failed for this account. Once every account linked to the bucket has a result for it, it moves to `failed/`.

### CUJ 6: End-of-day review

*   **Given**: The day's active hours are over.
*   **When**: The end-of-day notification appears and the author opens it.
*   **Then**:
    *   The summary shows, per account: posted, failed (with reason), unknown, missed and skipped slots, paused accounts, and buckets that are running low.
    *   The author can resume a paused account, and open any attempt to see its step screenshots.

## Technical Plan (Architecture)

### Building blocks

The app is one native Android app written in Kotlin. It has no server and no network calls of its own. Its parts:

```text
 ┌─────────────────────────── Media Manager app (Kotlin) ───────────────────────────┐
 │                                                                                   │
 │  Compose UI ──reads/writes──▶  Room database  ◀──reads/writes── Scheduler         │
 │  (setup, buckets, videos,      (buckets, videos,                (daily planner,   │
 │   accounts, plan, log,          accounts, slots,                 alarms, boot &   │
 │   summary, kill switch)         attempts, step logs)             time-change      │
 │        │                              ▲                          receivers)       │
 │        │ photo picker                 │                               │ alarm     │
 │        ▼                              │                               ▼           │
 │  Private storage  ◀────move file──── Posting runner (foreground service)          │
 │  buckets/<id>/                        │  - run lock (one post at a time)          │
 │    queued/  posted/  failed/          │  - wakes screen                           │
 │  logs/<attempt>/                      │  - picks video, shares it to TikTok       │
 │                                       ▼                                           │
 │                         Screen engine  ◀── screen rules (JSON per platform        │
 │                         (in the accessibility service)   and app version)         │
 └───────────────────────────────────────┬───────────────────────────────────────────┘
                                         │ reads screen, taps, types, takes screenshots
                                         ▼
                                 TikTok app (and later Instagram, Facebook, YouTube)
```

*   **Compose UI.** Screens for setup, buckets and videos, accounts and schedules, today's plan, the log, the end-of-day summary, and a global stop switch. The UI never posts anything itself. It only changes data in the database and shows it.
*   **Room database.** The single record of what exists and what happened (see the data model below). File folders follow the database, not the other way round.
*   **Private storage.** Videos live in the app's own storage, which needs no storage permission. Videos come in through Android's photo picker, which also needs no permission, and are copied into `buckets/<bucketId>/queued/`. They are shared to TikTok through a `FileProvider` content link with a one-time read permission. Log screenshots live in `logs/<attemptId>/` and are deleted after 14 days. Uninstalling the app deletes all of it.
*   **Scheduler.**
    *   A daily planner creates the day's posting times (slots) for each account and stores them.
    *   Only the next slot has an Android exact alarm set (`setExactAndAllowWhileIdle`), so a single alarm is ever pending.
    *   The plan is rebuilt for the rest of the day after a reboot, an app update, or a time or time-zone change.
*   **Posting runner.** A foreground service (type `specialUse`) that runs one posting attempt from start to end. A run lock with a time limit makes sure only one attempt uses the screen at a time.
*   **Screen engine.** Lives inside the app's accessibility service. It reads the current screen of TikTok, matches it against the screen rules, and performs that screen's action. Details below.
*   **Screen rules.** One JSON file per platform. It lists the app versions it was tested on and describes each known screen. A default file ships inside the app. The author can import a newer file from the tablet's storage without reinstalling the app.

### Data model (Room)

*   **Bucket**: `id`, `name`, `createdAt`.
*   **Video**: `id`, `bucketId`, `fileName`, `contentHash` (SHA-256), `title`, `caption`, `tags` (list), `addedAt`, `location` (`QUEUED` | `POSTED` | `FAILED`). The location says which folder the file is in.
*   **Account**: `id`, `platform` (`TIKTOK` for v1), `expectedHandle`, `expectedDisplayName` (shown in TikTok's "Video posted!" banner, e.g. `demo_first` for handle `@demo_first12`), `bucketId`, `postsPerDay`, `activeFrom`, `activeTo`, `minGapMinutes`, `pausedUntil`, `pauseReason`, `enabled`.
*   **AccountVideoResult**: `accountId`, `videoId`, `result` (`POSTED` | `FAILED` | `UNKNOWN`), `attemptId`, `at`. One row per account and video once that account has a final result. This makes "never post twice to the same account" a database rule: the app never picks a video that already has a row for this account.
*   **Slot**: `id`, `accountId`, `date`, `plannedAt`, `status` (`PLANNED` | `RUNNING` | `DONE` | `MISSED` | `SKIPPED`), `skipReason`.
*   **Attempt**: `id`, `slotId` (empty for a dry-run), `accountId`, `videoId`, `dryRun`, `startedAt`, `endedAt`, `phase` (`STARTED` | `POST_TAPPED` | `FINISHED`), `result` (`POSTED` | `FAILED` | `UNKNOWN` | `ABORTED_BEFORE_POST` | `DRY_RUN_OK`), `reason`, `appVersion`, `rulesVersion`.
*   **StepLog**: `attemptId`, `index`, `at`, `screenId` (or `UNKNOWN`), `action`, `screenshotPath`, `treePath`.
*   **PlatformState**: `platform`, `minGapAcrossAccountsMinutes`, `pausedUntil`, `pauseReason`.
*   **Settings**: one row holding the global stop switch and every setting in the table below.

### Settings (every number the app uses)

Every timing, limit and threshold is a setting the author can change on the Settings screen. The values below are only the starting values. Each setting has an allowed range, so it can't be set to a value that breaks the app (for example 0 steps). A "Reset to defaults" button restores the values below. Per-account values (posts per day, active hours, gap between posts) are set on each account and are not listed here.

| Group | Setting | Default | Allowed range | What it controls |
| :-- | :-- | :-- | :-- | :-- |
| Planning | `dailyPlanTime` | 00:05 | any time | When the next day's posting times are planned. |
| Planning | `acrossAccountGapMinutes` (per platform) | 20 | 0–240 | Minimum gap between posts of different accounts on the same platform. |
| Planning | `planRetries` | 50 | 1–500 | How many times the planner re-picks a time that clashes with another account. |
| Planning | `postsPerDayWarnAbove` | 10 | 1–100 | Show a warning on an account above this many posts per day. |
| Planning | `minGapWarnBelowMinutes` | 30 | 0–240 | Show a warning on an account with a smaller gap than this. |
| Running | `lateStartLimitMinutes` | 15 | 1–120 | An alarm later than this skips the post as missed. |
| Running | `tabletInUseWaitMinutes` | 10 | 0–60 | How long to wait if the screen is on when a post is due. |
| Running | `tabletInUseRecheckMinutes` | 2 | 1–10 | How often to check again while waiting. |
| Running | `runLockMinutes` | 10 | 2–60 | When a stuck run's lock and wake lock expire. |
| Running | `unlockTimeoutSeconds` | 5 | 1–30 | How long to wait for the lock screen to go away. |
| Running | `uploadConfirmWaitMinutes` | 3 | 1–30 | How long to wait for TikTok to confirm the upload before the result is "unknown". |
| Screen engine | `maxStepsPerRun` | 40 | 5–200 | Most screens one post may go through. |
| Screen engine | `maxRunMinutes` | 5 | 1–30 | Longest one post may take before it stops (time after the Post tap is covered by the upload wait). |
| Screen engine | `sameScreenRepeatLimit` | 3 | 2–20 | Stop when the same screen appears this many times in a row. |
| Screen engine | `screenSettleMs` | 700 | 100–5000 | How long the screen must stay unchanged before it is read. |
| Screen engine | `settlePollMs` | 100 | 50–1000 | How often the engine checks whether the screen has settled. |
| Screen engine | `settleGiveUpSeconds` | 5 | 1–30 | Read the screen anyway after this long, even if it keeps changing. |
| Screen engine | `dryRunMaxBackPresses` | 6 | 1–20 | Most Back presses when a dry-run backs out. |
| Pausing | `pauseEndsAt` | 00:00 | any time | When an automatic pause ends (next occurrence of this time). |
| Pausing | `platformPauseAfterUnknowns` | 2 | 1–20 | Pause the whole platform after this many "unknown" results in a row. |
| Summary | `summaryTime` | 23:00 | any time | When the end-of-day summary notification appears. |
| Summary | `lowBucketWarnDays` | 3 | 0–30 | Warn when an account has fewer than this many days of videos left. |
| Logs | `logRetentionDays` | 14 | 1–365 | How long step screenshots and screen dumps are kept. |
| Logs | `screenshotQuality` | 70 | 10–100 | Screenshot compression (lower = smaller files). |

The caption length limit (2,200 characters for TikTok) is TikTok's rule, not a preference, so it lives in the platform's rules file as `captionMaxLength`. It can still be changed without rebuilding the app, by importing an updated rules file.


### Planning the day's posting times

The planner runs:

*   each day at `dailyPlanTime` (default 00:05),
*   when an account's schedule changes,
*   after a reboot, app update, or time or time-zone change.

It only ever plans times that are still in the future.

For each enabled, unpaused account:

1.  Count how many queued videos this account can still post: videos in its bucket with no `AccountVideoResult` row for this account. Plan `min(postsPerDay, that count)` slots. If the count is zero, record one `SKIPPED` slot with reason "bucket empty", so it shows in the summary.
2.  Pick that many random times inside the remaining active hours, with at least `minGapMinutes` between them:
    *   Shrink the window by the total gap needed.
    *   Pick random points in the shrunk window and sort them.
    *   Add back one gap per earlier point.
    *   This gives evenly random times that always respect the gap.
3.  If the times don't fit (the window is too short for that many posts with that gap), plan as many as fit and show a warning on the account.
4.  **Across accounts on the same platform:** if a new time is closer than `acrossAccountGapMinutes` (default 20) to another account's time on that platform, pick again, up to `planRetries` times (default 50). If it still doesn't fit, drop the slot and log a warning.

All slots are saved. Then the alarm is set for the earliest `PLANNED` slot.

### Running one slot

When the alarm fires:

1.  **Checks:**
    *   **Late start:** if the alarm is later than the late-start limit (Settings, default 15 minutes), mark the slot `MISSED` and stop. A late post is not made up later.
    *   **Stop switch or pause:** if the global stop switch is on, or the account or platform is paused, mark the slot `SKIPPED` and stop.
    *   **Tablet in use:** if the screen is already on, treat the tablet as in use. Wait and check again every `tabletInUseRecheckMinutes` (default 2), up to the tablet-in-use wait (Settings, default 10 minutes). After that, mark the slot `SKIPPED` with reason "tablet in use". (The accessibility service is limited to the platform apps, so it cannot see touches elsewhere. "Screen on" is the signal the app can actually read.)
    *   **Run lock:** take the run lock, which expires after `runLockMinutes` (default 10).
    *   **App version:** read TikTok's installed version and store it on the attempt. A version the screen rules don't list is a Setup warning only, never a reason to skip: screen matching by content plus the unknown-screen stop already protect the post. (Changed 2026-12-12: the exact-version block skipped posts after every TikTok auto-update.)
2.  **Pick the video:** the oldest queued video in the account's bucket with no result row for this account.
3.  **Save the attempt** as `STARTED` before touching the screen.
4.  **Wake the screen:**
    *   Start a full-screen helper activity that turns the screen on and asks Android to dismiss the lock screen (`setTurnScreenOn`, `setShowWhenLocked`, `requestDismissKeyguard`).
    *   With a Swipe or None lock this unlocks the tablet. If the lock screen is still showing after `unlockTimeoutSeconds` (default 5), end the attempt as `ABORTED_BEFORE_POST` with reason "screen locked with PIN".
5.  **Check the account:** open TikTok to its profile tab and read the handle with the screen engine. If it doesn't match the expected handle, abort before posting and pause the account.
6.  **Hand over the video:** send TikTok the video with Android's Share feature (`ACTION_SEND`, type `video/*`, TikTok's package name, the `FileProvider` link). TikTok opens its own editor with that exact file, so the app never has to pick the video in TikTok's gallery.
7.  **Run the screen engine** with the post-flow goal and the video's caption and tags (see below).
8.  **Record the result** as described under "Point of no return".
9.  **Move the file** if every account linked to the bucket now has a result row for this video:
    *   all `POSTED` → move it to `posted/`
    *   any `FAILED` or `UNKNOWN` → move it to `failed/`
    *   then update `Video.location`
10. **Clean up:** press Home, release the run lock and the screen, set the alarm for the next slot.

### Screen engine (screen recognition)

The engine runs a loop inside the accessibility service:

```text
loop (at most maxStepsPerRun steps, at most maxRunMinutes):
    wait until the screen has stopped changing (no window-content events for screenSettleMs)
    read the screen's element tree from the platform app's window
    find the ONE known screen whose description matches
        - none match          → stop, reason "unknown screen"
        - more than one match → stop, reason "ambiguous screen"
    if this screen has been seen sameScreenRepeatLimit times in a row → stop, reason "stuck on <screen>"
    save step log (screen id, screenshot, element tree)
    do the screen's action:
        tap <element> | type caption | paste caption | press back | wait
        | done (goal reached) | stop (reason)
```

Each screen in the rules file has:

*   `id`, for example `tiktok.editor`, `tiktok.post_details`, `tiktok.popup.rate_us`.
*   `match`: elements that must be present (`all`) and elements that must not be present (`none`). Elements are found by text, content description, hint or Android view id, with exact, "starts with" or "contains" matching. **Rules match on visible text first.** The TikTok test showed TikTok's view ids are scrambled (`q5k`, `tr0`, `hhq`) and change between versions, so an id is only ever an extra condition next to a text, never the only one. Two screens must not both match the same screen. A rule check at import time warns when two descriptions are too close.
*   `action`: what to do on that screen.
*   `stop`: marks screens that must end the run, such as CAPTCHA, login and "account banned" notices. Each carries the reason to record.
*   `commit`: marks the one action that publishes (tapping Post). See below.

Popups are ordinary screens whose action closes them, so they can appear at any point in the flow.

**Dry-run.** Started by hand from the Home screen for one account, a dry-run follows the same path as a real slot, with these differences:

*   It needs no slot and ignores active hours.
*   When the engine reaches the `commit` action, it runs all the pre-commit checks and then backs out instead of tapping. It presses Back until TikTok is closed, and handles TikTok's "discard post?" or "save draft?" popups with rules marked for dry-run: always discard, never save.
*   The attempt is logged with result `DRY_RUN_OK`, or `ABORTED_BEFORE_POST` with its reason.
*   It writes no result row, moves no file, and never pauses the account. A dry-run failure only shows in the log.

**Typing the caption.** The engine first tries Android's standard "set text" action on the caption field. It then reads the field back. If the text doesn't match (some caption fields that format hashtags ignore "set text"), it clears the field, puts the text on the clipboard and pastes it. If the read-back still doesn't match, it stops before posting.

**Never-tap list.** The rules file has a `neverTap` list of elements the engine must never tap, whatever a screen's action says. For TikTok this holds `Your Story`, which sits right next to `Next` in the editor and publishes a Story at once. If a tap target matches the list, the engine stops before tapping.

**Tapping text that isn't a button.** Some labels are plain text inside a clickable container (TikTok's `Next` is a non-clickable `TextView`). The engine taps the nearest clickable ancestor of the matched element, never a screen position.

**Text matching depends on language.** The rules match on visible text in one language, so the tablet's language must stay fixed. The setup checklist records the language. If the language changes, the app pauses posting.

### Point of no return

Tapping Post is the point after which a video may be live even if the app sees an error.

*   **Before tapping Post**, the engine checks that the caption field still contains exactly the expected text. If not, it stops with result `ABORTED_BEFORE_POST`. (The handle cannot be checked here: TikTok does not show it in the post flow. It was checked on the profile tab just before sharing.)
*   It saves `phase = POST_TAPPED` to the database **before** it taps.
*   After the tap it waits up to the upload confirmation wait (Settings, default 3 minutes) for a screen marked as "upload confirmed" in the rules.
    *   Seen → result `POSTED`. TikTok's banner reads "Video posted! …" and shows the account's display name. If the display name doesn't match `expectedDisplayName`, the result stays `POSTED` (the post is live), the attempt is flagged `wrongAccount`, and the platform is paused with a "Problems" notification.
    *   Not seen, for any reason (crash, timeout, unknown screen) → result `UNKNOWN`.
*   If the app restarts and finds an attempt in `POST_TAPPED` with no result, it sets that attempt to `UNKNOWN`.
*   `UNKNOWN` counts as failed when deciding where the file goes, and the video is never offered to that account again. That keeps duplicate posts at zero, at the cost of sometimes counting a live post as failed. The author sees `UNKNOWN` attempts in the summary and can check the profile by hand.
*   A run that stops **before** the Post tap writes a `FAILED` result row, whatever the reason (captcha, logout, handle mismatch, PIN lock, unknown screen, caption mismatch). Rule decided by the author: every attempt that started and did not post is a failure, and the video goes to `failed/` once every linked account has a result. Slots skipped before a video is picked (stop switch, pause, tablet in use, missed alarm, empty bucket) touch no video.
*   Accepted cost: a TikTok update or a logout sends good videos to `failed/`, and the author moves them back by hand. Stops that pause the account (stop screen, unknown screen, stuck, handle mismatch) cost at most one video per account per day. A caption mismatch or wake failure does not pause the account, so it can cost one video per slot until fixed.

### Pausing and the end-of-day summary

*   **Pausing the account for the rest of the day:**
    *   any stop screen (CAPTCHA, login, ban notice);
    *   an unknown or ambiguous screen;
    *   being stuck on one screen;
    *   a handle mismatch.
*   **Pausing the platform for the rest of the day:**
    *   `platformPauseAfterUnknowns` (default 2) `UNKNOWN` results in a row on that platform;
*   Pauses end at `pauseEndsAt` (default midnight) unless the author resumes earlier from the summary. "Rest of the day" in this document means until `pauseEndsAt`.
*   At `summaryTime` (default 23:00), the app posts a notification. Its summary screen lists, per account: posted, failed with reason, unknown, missed, skipped, paused, and queued videos left (with a warning under `lowBucketWarnDays` days' worth, default 3).

### Reliability on the tablet

*   **Exact alarms:** the app declares `USE_EXACT_ALARM`. Google Play limits this permission, which doesn't matter for a sideloaded app.
*   **Battery:** the setup checklist asks for battery optimisation to be off. It links to the brand's "autostart" setting where one is known.
*   **Re-planning:** a boot receiver, a package-replaced receiver and receivers for time and time-zone changes re-plan the day.
*   **Missed slots:** the app records each slot it missed, so a battery saver stopping the app shows up as missed slots instead of going unnoticed.
*   **Installation:** `adb install` avoids Android 13+ blocking accessibility permission for sideloaded apps.

### What the TikTok test must answer first

Before the app is built, a two-day test in a throwaway Kotlin project must show:

*   Sharing a video file to TikTok opens its editor with that file.
*   The caption field accepts "set text", or at least paste, and can be read back.
*   Where the active handle is visible, both on the profile tab and, ideally, on the final post screen.
*   Which screen or message confirms that the upload finished.
*   Which popups appear in a week of normal use.
*   Whether the screen comes on and the Swipe lock goes away when started from an alarm.

If sharing to TikTok or typing the caption cannot be made to work, version 1 stops there and the design is revisited.

**Result (2026-12-06, TikTok 48.0.4, see `docs/tiktok-findings.md`):** go. Sharing opens TikTok's editor with the exact file; "set text" works on the caption field and reads back exactly; the handle is visible only on the profile tab; "Video posted!" confirms the upload after about 5 seconds; the alarm wakes the screen and opens TikTok (tested with lock type None; Swipe not tested). Popups still need a week of observation.

## Alternatives Considered

### Alternative A: Official platform APIs

*   **What it is:** Post through the YouTube Data API, the Meta Graph API (Instagram Reels, Facebook) and TikTok's Content Posting API.
*   **Pros:**
    *   Supported by the platforms, so no terms-of-use risk from automation.
    *   No device, screen rules or UI breakage.
*   **Cons:**
    *   Each platform needs its own developer app, review and tokens.
    *   Quotas apply: about 6 YouTube uploads a day on the default quota.
    *   TikTok requires an audit before posts can be public.
*   **Reason for Rejection:** Rejected by author: the author does not want to use APIs.

### Alternative B: iPhone as the posting device

*   **What it is:** A Mac runs Appium with Apple's XCUITest driver and controls an iPhone over USB or Wi-Fi.
*   **Pros:** Uses the device the author already carries.
*   **Cons:**
    *   iOS does not let an app control other apps, so a Mac must stay on and connected.
    *   The iPhone must stay unlocked.
    *   The control app needs re-signing every 7 days (free developer account) or a $99/year account.
    *   Videos must be put into Photos by a separate companion app.
*   **Reason for Rejection:** Rejected by author: an Android device is available, and Android lets an on-device app do all of this.

### Alternative C: A computer controlling the tablet over ADB

*   **What it is:** A laptop or Mac runs uiautomator2 or Appium and drives the tablet over USB or Wi-Fi debugging.
*   **Pros:**
    *   Easier to build and debug, with live screenshots and screen dumps on the computer.
    *   Fewer Android restrictions than an accessibility service.
*   **Cons:**
    *   A computer must be on at every posting time.
    *   USB debugging stays switched on, which apps can detect.
*   **Reason for Rejection:** Rejected by author: the tablet must post on its own, with no computer needed at run time.

### Alternative D: Ionic React + Capacitor (tourismapp stack) for the screens

*   **What it is:** Build the screens in Ionic React. Wrap the Kotlin accessibility service and scheduler in a custom Capacitor plugin.
*   **Pros:** The author already knows the stack and could reuse patterns from tourismapp.
*   **Cons:**
    *   All the difficult parts must be Kotlin anyway: the accessibility service, scheduler, database and runner.
    *   The web layer is paused in the background, so it cannot drive posting.
    *   It adds a second language, a JavaScript-to-Kotlin bridge and two build systems for a UI that is only forms, lists and a log.
*   **Reason for Rejection:** Rejected by author: the author left the choice to the design. Native Kotlin with Jetpack Compose was chosen as Google's standard toolkit, and it keeps everything in one language and one build.

### Alternative E: A server backend (as with tourismapp's core2)

*   **What it is:** A server stores buckets and schedules and sends jobs to the tablet.
*   **Pros:** Buckets could be managed from a laptop or the author's main phone, and data would survive a tablet reset.
*   **Cons:** A server to host, secure and keep running. The tablet needs network sync and has to cope with being offline.
*   **Reason for Rejection:** Rejected by author: buckets and schedules are managed on the tablet itself.

### Alternative F: Let the platforms publish (native scheduled posts)

*   **What it is:** YouTube, Meta Business Suite (Instagram and Facebook) and TikTok (on some accounts) let a post be uploaded now with a later publish time. In a supervised batch, the app would upload several days of videos, each with a random publish time, and the platforms would publish them.
*   **Pros:**
    *   No unattended runs, so far fewer automated sessions, the tablet can keep a PIN, and no alarm or battery issues.
    *   The review rated this the lowest-risk design.
*   **Cons:**
    *   The author has to be present for each batch.
    *   Each platform limits how far ahead posts can be scheduled.
    *   The feature is not available on every TikTok account.
*   **Reason for Rejection:** Rejected by author: the author wants the app's own scheduler to decide and carry out each post.

### Alternative G: Semi-automatic posting first

*   **What it is:** At the planned time, a notification opens TikTok with the video already shared and the caption on the clipboard, and the author taps Post.
*   **Pros:**
    *   About a weekend of work.
    *   No accessibility service, so no wrong-account posts and no screen rules to maintain.
    *   The lowest ban risk of the on-device options.
*   **Cons:** Needs the author at every posting time, which defeats the purpose.
*   **Reason for Rejection:** Rejected by author: the author requires fully unattended posting. This remains a fallback if the TikTok test (see Technical Plan) fails.

### Alternative H: Retrying failed posts

*   **What it is:** A failed video stays in the bucket and is tried again at the next slot.
*   **Pros:** Fewer videos end up in `failed/`.
*   **Cons:**
    *   A failure after Post was tapped may already be live, so a retry creates a duplicate post, which is a strong spam signal.
    *   Repeated failing runs also look like a bot.
*   **Reason for Rejection:** Rejected by author: every attempt that started and did not post is logged, and its video moves to `failed/`, including stops before the Post tap and stops caused by captcha or logout. Retrying only stops before the tap was also considered and rejected by the author.

### Alternative I: Fixed step list or step list plus popup check (screen engine)

*   **What it is:**
    *   A fixed sequence of steps per platform, each waiting for its element with a time limit.
    *   Or the same, plus a check that closes known popups before each step.
*   **Pros:** Less code and fewer rules than screen recognition. Easy to read.
*   **Cons:**
    *   A fixed list fails on any popup.
    *   The popup check still fails on popups that appear in the middle of a step, and on screens that change layout.
*   **Reason for Rejection:** Rejected by author: screen recognition was chosen. It identifies each screen and acts on it, so popups and screens can come in any order, and it stops quickly on anything unknown. The cost is more rules to write and keep exact.

### Alternative J: Shared folder or picked folder for buckets

*   **What it is:**
    *   Buckets as normal folders, using the "All files access" permission.
    *   Or a folder chosen with Android's system folder picker.
*   **Pros:**
    *   Videos can be copied in over USB or with a file manager, and `posted/` and `failed/` are visible outside the app.
    *   They survive an app uninstall.
*   **Cons:**
    *   All-files access gives the app access to every file on the tablet.
    *   The folder picker is slower, may move files by copy-then-delete, and can lose its permission.
    *   Renaming folders by hand breaks buckets in both.
*   **Reason for Rejection:** Rejected by author: the app's private storage was chosen. It needs no permission and nothing outside the app can change the files. The cost: videos are added only through the app's photo picker, and uninstalling the app deletes all buckets.

### Alternative K: Device-ID spoofing, app cloners or separate Android users per account

*   **What it is:** Hide the link between accounts on one tablet:
    *   by faking device identifiers,
    *   by running cloned copies of TikTok,
    *   by giving each account its own Android user or work profile.
*   **Pros:** Could lower the chance that a ban on one account spreads to the others.
*   **Cons:**
    *   Spoofing and cloners are detection signals themselves.
    *   Separate users still share hardware identifiers, and an accessibility service only sees the active user.
    *   All of these add setup and failure points.
*   **Reason for Rejection:** Rejected by design: the review found they add more ban risk than they remove. The author accepts that accounts on one tablet are linked, and uses each app's built-in account switcher.

--------------------------------------------------------------------------------

## Non-Functional Requirements

*   **Security & privacy:**
    *   The tablet has no PIN, so anyone holding it can open every logged-in account. The tablet should stay in a private place.
    *   The app stores no passwords. It relies on the platform apps staying logged in.
    *   The accessibility service is limited to the platform apps' package names, so it cannot read other apps.
    *   Screenshots in the log can show account details. They stay in private storage and are deleted after 14 days.
*   **Ban risk:**
    *   Behaviour limits are always on, but their values are chosen by the author in the app: random times, a gap per account, a gap across accounts on the same platform, a daily maximum, no catching up missed slots, no retries after the Post tap, and stopping and pausing on the first unexpected screen.
    *   Linked accounts on one device remain an accepted risk.
*   **Storage:**
    *   Videos are copied into the app, so each one uses space twice until the author deletes the gallery original.
    *   Logs are about 0.5–2 MB per step screenshot, about 10–20 steps per attempt. At 15 attempts a day and 14 days' retention, that is roughly 1–8 GB.
    *   Retention can be lowered in Settings.
*   **Rollout & rollback:**
    *   Install and update with `adb install -r`. Room migrations keep data across updates; destructive migrations are not allowed.
    *   Uninstalling deletes all videos and history. Backup is a future improvement.

### Future Improvements

*   **Instagram, Facebook, YouTube:** a rules file per platform, each after its own two-day test.
*   **Several accounts per platform:** account switching screens in the rules file, plus the handle check after switching.
*   **CSV import:** match rows to videos by file name.
*   **Backup and export:** the database and videos to a zip file on shared storage.
*   **Teach mode:** the author taps a new button once and the app records its rule.
*   **Checking "unknown" posts automatically:** add a short random tag to each caption, and later look for it on the profile to turn `UNKNOWN` into `POSTED`.

--------------------------------------------------------------------------------

## Detailed Implementation Plan

### Fixed technical choices

| Choice | Value | Why |
| :-- | :-- | :-- |
| Application id / package | `com.mediamanager` | Private app; any unique id works. |
| Language / UI | Kotlin 2.x, Jetpack Compose (Material 3) | Decided in the Technical Plan. |
| `minSdk` | 34 (Android 14) | Changed from 30 during implementation; see Implementation notes. |
| `targetSdk` / `compileSdk` | 36 | Latest stable SDK at time of writing. Raise it when a newer one is stable. |
| Build | Gradle Kotlin DSL, version catalog `gradle/libs.versions.toml` | Android default. |
| Database | Room with KSP | Android standard for local SQL. |
| JSON | `kotlinx.serialization` | Rules files and element-tree dumps. |
| Dependency wiring | One hand-written `AppContainer`, no DI library | The app is small; this avoids Hilt's setup. |
| Background work | `AlarmManager` exact alarms and a foreground service; no WorkManager | WorkManager does not run at exact times. |
| Tests | JUnit 4, `kotlinx-coroutines-test`, Robolectric (Room and file tests on the JVM) | Run without a device. |
| Release build | Debug-signed APK, minify off | Sideloaded personal app; avoids ProGuard rules for Room and serialization. |

### Phase 0: TikTok test (throwaway project, outside the app)

#### 1. `spike-tiktok/` (Create)

*   **Type / scope:** Separate minimal Android project, deleted after the test. It is not part of the app build.
*   **Proposed changes:**
    *   `settings.gradle.kts`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/spike_accessibility.xml`.
    *   `SpikeActivity.kt`, with buttons that:
        *   share a bundled test video to TikTok;
        *   wake the screen and dismiss the lock screen after a 60-second delay, to test the alarm path;
        *   dump the current TikTok element tree to a JSON file.
    *   `SpikeAccessibilityService.kt`: dumps trees on demand, tries "set text" and then paste on a field whose text, description or view id is typed into the activity, reads the field back, and takes a screenshot.
    *   Element-tree dumps are copied into `app/src/test/resources/screens/tiktok/` of the real app as test fixtures.

#### 2. `spike-tiktok/FINDINGS.md` (Create)

*   **Type / scope:** Notes kept after the spike project is deleted. Move it to `docs/tiktok-findings.md` in the app.
*   **Proposed changes:** Answers to each question in "What the TikTok test must answer first":
    *   the TikTok package name and version tested;
    *   the element text, descriptions and view ids for each screen;
    *   popups seen;
    *   the upload-confirmed signal;
    *   where the handle is shown.

    It ends with a go or no-go for version 1.

### Phase 1: The app

#### 3. `settings.gradle.kts` (Create)

*   **Type / scope:** Gradle settings.
*   **Proposed changes:** Project name `MediaManager`, the single module `:app`, and the `google()` and `mavenCentral()` repositories.

#### 4. `build.gradle.kts` (Create)

*   **Type / scope:** Root build file.
*   **Proposed changes:** Declares the Android application, Kotlin Android, Kotlin Compose, Kotlin serialization and KSP plugins with `apply false`.

#### 5. `gradle/libs.versions.toml` (Create)

*   **Type / scope:** Version catalog.
*   **Proposed changes:** Versions and coordinates for:
    *   AGP, Kotlin, KSP;
    *   Compose BOM, Material 3, `activity-compose`, `navigation-compose`, `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose`;
    *   Room (`runtime`, `ktx`, `compiler`, `testing`);
    *   `kotlinx-serialization-json`, `kotlinx-coroutines-android`;
    *   test libraries: JUnit 4, `kotlinx-coroutines-test`, Robolectric, `androidx.test:core`.

    Use the latest stable versions at the time of implementation.

#### 6. `gradle.properties` (Create)

*   **Type / scope:** Gradle flags.
*   **Proposed changes:** `android.useAndroidX=true`, `kotlin.code.style=official`, and a JVM heap of 4 GB.

#### 7. `.gitignore` (Create)

*   **Type / scope:** Git ignore.
*   **Proposed changes:** Ignores `build/`, `.gradle/`, `local.properties`, `.idea/`, `*.apk` and `spike-tiktok/`.

#### 8. `app/build.gradle.kts` (Create)

*   **Type / scope:** App module build.
*   **Proposed changes:**
    *   The SDK levels and application id from the table above, `versionCode` and `versionName`.
    *   Compose enabled, Java and Kotlin target 17.
    *   Room schema export to `app/schemas/`.
    *   Robolectric enabled with `testOptions.unitTests.isIncludeAndroidResources = true`.
    *   The dependencies from the version catalog.

#### 9. `app/schemas/` (Create, generated)

*   **Type / scope:** Room schema JSON, committed.
*   **Proposed changes:** Generated by Room on build. It is used to write and test migrations in later versions.

#### 10. `app/src/main/AndroidManifest.xml` (Create)

*   **Type / scope:** Manifest.
*   **Proposed changes:**
    *   **Permissions:** `USE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
    *   **`<queries>`:** the TikTok package names (`com.zhiliaoapp.musically`, `com.ss.android.ugc.trill`), so the app can see TikTok's version and send it files.
    *   **Components:**
        *   `MainActivity`.
        *   `WakeActivity`: excluded from recents, `showWhenLocked`, `turnScreenOn`, translucent theme.
        *   `PostingService`: `foregroundServiceType="specialUse"` with a `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` explaining that it posts scheduled videos.
        *   `AutomationService`: `BIND_ACCESSIBILITY_SERVICE` permission, meta-data pointing to `accessibility_service_config`.
        *   `SlotAlarmReceiver`, `DailyAlarmReceiver`, `RescheduleReceiver` (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED`).
        *   A `FileProvider` with authority `com.mediamanager.files`, using `file_paths`.

#### 11. `app/src/main/res/xml/accessibility_service_config.xml` (Create)

*   **Type / scope:** Accessibility service settings.
*   **Proposed changes:**
    *   `packageNames`: the TikTok package names only.
    *   `accessibilityEventTypes`: `typeWindowStateChanged|typeWindowContentChanged`.
    *   `accessibilityFlags`: `flagReportViewIds|flagRetrieveInteractiveWindows|flagIncludeNotImportantViews`.
    *   `canRetrieveWindowContent="true"`, `canTakeScreenshot="true"`, `notificationTimeout="100"`.
    *   A `description` string explaining what the service does.

#### 12. `app/src/main/res/xml/file_paths.xml` (Create)

*   **Type / scope:** FileProvider paths.
*   **Proposed changes:** One `<files-path name="buckets" path="buckets/"/>` entry, so only bucket videos can be shared.

#### 13. `app/src/main/res/values/strings.xml` and `themes.xml` (Create)

*   **Type / scope:** Resources.
*   **Proposed changes:**
    *   **Strings:** the app name, the accessibility service description, the notification channel names ("Posting", "Daily summary", "Problems"), and the setup checklist labels.
    *   **Themes:** the base Material 3 theme, plus a translucent no-UI theme for `WakeActivity`.

#### 14. `app/src/main/assets/rules/tiktok.json` (Create)

*   **Type / scope:** Default screen rules for TikTok.
*   **Proposed changes:** Written from `FINDINGS.md`, in the format of file 28. It contains:
    *   the supported versions;
    *   screens for: home/feed, profile (handle element), editor, post details (caption field, Post button with `commit: true`), uploading, upload confirmed (`done`);
    *   popups seen in the test, each with a close action;
    *   stop screens: login, CAPTCHA, "account suspended", "update required";
    *   dry-run exit screens: "discard post?" and "save draft?" popups, with an action that always picks discard.

#### 15. `app/src/main/java/com/mediamanager/MediaManagerApp.kt` (Create)

*   **Type / scope:** `Application` class.
*   **Proposed changes:**
    *   Creates `AppContainer` and the three notification channels.
    *   Runs `StartupRecovery` once on process start.

#### 16. `.../AppContainer.kt` (Create)

*   **Type / scope:** Dependency holder.
*   **Proposed changes:** Lazily builds and holds:
    *   `AppDatabase`, `VideoStore`, `LogStore`;
    *   `RulesRepository`, `DayPlanner`, `AlarmScheduler`;
    *   `PostingRunner`, `ResultRecorder`, `SummaryBuilder`, `SetupChecks`, `Clock` (a `java.time.Clock`, replaced in tests).

#### 17. `.../data/db/Enums.kt` (Create)

*   **Type / scope:** Kotlin enums.
*   **Proposed changes:**
    *   `Platform { TIKTOK }`, carrying its package names and the rules asset path.
    *   `VideoLocation { QUEUED, POSTED, FAILED }`.
    *   `ResultKind { POSTED, FAILED, UNKNOWN }`.
    *   `SlotStatus { PLANNED, RUNNING, DONE, MISSED, SKIPPED }`.
    *   `AttemptPhase { STARTED, POST_TAPPED, FINISHED }`.
    *   `AttemptResult { POSTED, FAILED, UNKNOWN, ABORTED_BEFORE_POST, DRY_RUN_OK }`.

#### 18. `.../data/db/Entities.kt` (Create)

*   **Type / scope:** Room entities.
*   **Proposed changes:** One entity per table in the Technical Plan data model, with the same fields. Keys and indexes:
    *   **`AccountVideoResult`:** primary key (`accountId`, `videoId`). This is the database rule that stops a second post of the same video to the same account.
    *   **`Video`:** unique index on (`bucketId`, `contentHash`), so the same file can't be added to one bucket twice.
    *   **`Slot`:** index on (`status`, `plannedAt`).
    *   **`Attempt`:** index on `phase`.
    *   **Foreign keys:** `Video.bucketId` → `Bucket`, `Account.bucketId` → `Bucket`, `Slot.accountId` → `Account`, `Attempt.slotId` → `Slot`, `StepLog.attemptId` → `Attempt`, with `onDelete = CASCADE` on `StepLog` only.
    *   **Deleting:** buckets and accounts with history can't be deleted. They are disabled instead, which keeps the history.

#### 19. `.../data/db/Converters.kt` (Create)

*   **Type / scope:** Room type converters.
*   **Proposed changes:**
    *   `Instant` ↔ epoch millis, `LocalDate` ↔ ISO string, `LocalTime` ↔ minutes since midnight.
    *   `List<String>` (tags) ↔ JSON string.
    *   Enums ↔ name.

#### 20. `.../data/db/AppDatabase.kt` (Create)

*   **Type / scope:** Room database.
*   **Proposed changes:**
    *   Version 1 with all entities and converters, and `exportSchema = true`.
    *   A single DAO accessor per DAO file below.
    *   On create, it inserts a `PlatformState` row for TikTok (gap 20 minutes) and a `Settings` row:
        *   stop switch off
        *   every setting at its default from the Settings table in the Technical Plan

#### 21. `.../data/db/dao/BucketDao.kt`, `VideoDao.kt`, `AccountDao.kt`, `ResultDao.kt`, `SlotDao.kt`, `AttemptDao.kt`, `StepLogDao.kt`, `PlatformStateDao.kt`, `SettingsDao.kt` (Create)

*   **Type / scope:** Room DAOs.
*   **Proposed changes:** Insert, update and observe (`Flow`) queries for each table, plus these specific queries:
    *   `VideoDao.nextForAccount(accountId, bucketId)`: oldest `QUEUED` video in the bucket with no `AccountVideoResult` row for the account (`NOT EXISTS` subquery), ordered by `addedAt`.
    *   `VideoDao.countAvailableForAccount(accountId, bucketId)`: same filter, `COUNT`.
    *   `AccountDao.accountsForBucket(bucketId)`: enabled accounts linked to a bucket.
    *   `ResultDao.resultsForVideo(videoId)`.
    *   `SlotDao.nextPlanned(now)`, `SlotDao.forDate(date)`, `SlotDao.deleteFuturePlanned(accountId, now)`.
    *   `AttemptDao.unfinishedPostTapped()`, `AttemptDao.unfinishedStarted()`.
    *   `StepLogDao.olderThan(instant)`.

#### 22. `.../data/storage/VideoStore.kt` (Create)

*   **Type / scope:** File handling for videos.
*   **Proposed changes:**
    *   `importVideo(bucketId, sourceUri): ImportedFile`: copies from the photo-picker link into `filesDir/buckets/<bucketId>/queued/<uuid>.<ext>`, working out the SHA-256 hash while copying. It writes to a `.part` file first, then renames it.
    *   `moveTo(video, VideoLocation)`: renames the file into `posted/` or `failed/` inside the same bucket folder. This is the same file system, so the rename is all-or-nothing.
    *   `shareUri(video): Uri`: the FileProvider link.
    *   `delete(video)`: for removing a video that hasn't been posted yet.

#### 23. `.../data/storage/LogStore.kt` (Create)

*   **Type / scope:** Log files.
*   **Proposed changes:**
    *   `saveStep(attemptId, index, bitmap, treeJson)`: writes `filesDir/logs/<attemptId>/<index>.webp` (lossy, quality from `screenshotQuality`) and `<index>.json`.
    *   `deleteOlderThan(days)`: called by the daily planner.

#### 24. `.../schedule/RandomTimes.kt` (Create)

*   **Type / scope:** Pure Kotlin function, no Android dependencies.
*   **Proposed changes:** `pickTimes(window: start..end, count, minGap, random): List<LocalTime>`, using the "shrink window, pick, sort, add back gaps" method from the Technical Plan. It returns as many times as fit if `count` doesn't fit.

#### 25. `.../schedule/DayPlanner.kt` (Create)

*   **Type / scope:** Planning logic.
*   **Proposed changes:**
    *   `planDay(date, now)`: for each enabled, unpaused account, deletes its future `PLANNED` slots, counts the videos still available, and calls `pickTimes` over `max(now, activeFrom)..activeTo`.
    *   It applies the across-account gap per platform with up to `planRetries` re-picks, then inserts the slots. An empty bucket produces a `SKIPPED` slot with reason "bucket empty".
    *   It writes a warning on the account when fewer slots fit than `postsPerDay`.
    *   At the end it calls `AlarmScheduler.armNext()` and `LogStore.deleteOlderThan`.

#### 26. `.../schedule/AlarmScheduler.kt` (Create)

*   **Type / scope:** `AlarmManager` wrapper.
*   **Proposed changes:**
    *   `armNext()`: an exact alarm (`setExactAndAllowWhileIdle`) for the earliest `PLANNED` slot, using one fixed request code, so setting it again replaces the previous alarm.
    *   `armDaily()`: an alarm at `dailyPlanTime` to run the planner.
    *   `armSummary()`: an alarm at the summary time.
    *   It checks `canScheduleExactAlarms()`. If that returns false, it posts a "Problems" notification.

#### 27. `.../schedule/SlotAlarmReceiver.kt`, `DailyAlarmReceiver.kt`, `RescheduleReceiver.kt` (Create)

*   **Type / scope:** Broadcast receivers.
*   **Proposed changes:**
    *   **Slot alarm:** starts `PostingService` with the slot id.
    *   **Daily alarm:** at `dailyPlanTime` it clears expired pauses, runs `DayPlanner.planDay(today)` and sets the next daily alarm. At the summary time it calls `SummaryNotifier`.
    *   **Reschedule:** runs `planDay(today, now)` and sets all alarms again.
    *   All three use `goAsync()` with a coroutine.

#### 28. `.../automation/rules/RulesModel.kt` (Create)

*   **Type / scope:** `@Serializable` data classes for the rules format.
*   **Proposed changes (schema):**

    ```text
    RulesFile {
      platform: "TIKTOK", rulesVersion: Int,
      packageNames: [String], supportedAppVersions: [String],   // exact versionName list
      shareActivity: String?,              // optional, set only if the test shows it is needed
      screens: [Screen]
    }
    Screen {
      id: String,
      match: { all: [Selector], none: [Selector] },
      action: Action,
      stop: { reason: String }?,           // stop screens
      commit: Boolean = false,             // true only on the Post action
      dryRunExit: Boolean = false,         // "discard post?" popups used when backing out of a dry-run
      handle: Selector?,                   // where to read the account handle on this screen
      displayName: Selector?               // where the "Video posted!" banner shows the account's display name
    }
    // top level also has: neverTap: [Selector], captionMaxLength: Int
    Selector { text: String?, textStartsWith: String?, textContains: String?, desc: String?, descContains: String?,
               hint: String?, viewId: String?, className: String?, index: Int? }   // all given fields must match
    Action { type: TAP | SET_CAPTION | BACK | WAIT | DONE | NONE, target: Selector?, waitMs: Int? }
    ```

#### 29. `.../automation/rules/RulesRepository.kt` and `RulesValidator.kt` (Create)

*   **Type / scope:** Loading and checking rules.
*   **Proposed changes:**
    *   **Loading:** reads `filesDir/rules/<platform>.json` if present, otherwise the asset copy.
    *   **Importing:** `import(uri)` validates, then saves to `filesDir/rules/`.
    *   **`isTested(platform, installedVersion)`:** checks the version against `supportedAppVersions` (information only).
    *   **The validator rejects:**
        *   duplicate ids;
        *   more than one `commit` screen;
        *   no `DONE` screen;
        *   a `SET_CAPTION` or `TAP` action without a target.
    *   **The validator warns:** when two screens' `all` lists are identical or one is a subset of the other with an empty `none`.

#### 30. `.../automation/AutomationService.kt` (Create)

*   **Type / scope:** `AccessibilityService`.
*   **Proposed changes:**
    *   Keeps a static reference to the running instance (`AutomationService.instance`), so other parts of the app can check that it's on.
    *   Records the time of the last window event, used for "screen stopped changing".
    *   Exposes suspend functions: `snapshot(): ScreenSnapshot?` (from `rootInActiveWindow`), `click(node)`, `setText(node, text)`, `paste(node, text)` (clipboard, then `ACTION_PASTE`), `back()`, `home()`, `screenshot(): Bitmap?` (`takeScreenshot` on the default display).
    *   Does nothing on its own. Only the engine calls it.

#### 31. `.../automation/ScreenSnapshot.kt` (Create)

*   **Type / scope:** Plain data copy of the element tree.
*   **Proposed changes:** `ElementNode(text, desc, viewId, className, bounds, clickable, editable, children)`, built from `AccessibilityNodeInfo`. It is serialisable to JSON for the logs and test fixtures. It keeps a map back to the live nodes for actions, used only on the device.

#### 32. `.../automation/ScreenMatcher.kt` (Create)

*   **Type / scope:** Pure Kotlin, testable with JSON fixtures.
*   **Proposed changes:**
    *   `match(snapshot, rules): MatchResult` returns one of `Matched(screen)`, `None` or `Ambiguous(ids)`.
    *   A screen matches when every `all` selector finds at least one node and no `none` selector finds a node.
    *   `find(snapshot, selector): ElementNode?`: when `index` is given it picks the `index`-th match in tree order, otherwise the first.

#### 33. `.../automation/ScreenEngine.kt` (Create)

*   **Type / scope:** The loop from the Technical Plan.
*   **Proposed changes:**
    *   **Signature:** `run(job: PostJob, rules, device: DeviceActions, onStep, onBeforeCommit): EngineOutcome`.
        *   `PostJob` holds the caption text, the expected handle and the attempt id.
        *   `DeviceActions` is an interface implemented by `AutomationService` and by a fake in tests.
    *   **Outcomes:** `Done`, `Stopped(reason, screenId)`, `Unknown(reason)` after commit, `Aborted(reason)` before commit.
    *   **Limits:** read from Settings at the start of each run: `maxStepsPerRun`, `maxRunMinutes`, `sameScreenRepeatLimit`, `screenSettleMs` (polling every `settlePollMs`, giving up after `settleGiveUpSeconds`).
    *   **`SET_CAPTION`:**
        *   set text, then read back;
        *   if the text differs: clear, paste, read back;
        *   if it still differs → `Aborted("caption mismatch")`.
    *   **Before a `commit` action:**
        *   check the caption field text again;
        *   call `onBeforeCommit()`, which saves `POST_TAPPED`, then tap.
    *   **After the commit:** wait up to the upload confirmation wait from Settings for a `DONE` screen, otherwise return `Unknown`. On `DONE`, read the screen's `displayName` element and return it with the outcome.
    *   **Taps:** resolve the target to its nearest clickable ancestor; refuse and stop with `Aborted("never-tap: …")` if the target or that ancestor matches `neverTap`.
    *   **Dry-run (`job.dryRun = true`):** at the `commit` action, run the pre-commit checks, then do not call `onBeforeCommit` and do not tap. Press Back repeatedly (at most `dryRunMaxBackPresses` times), matching each screen: a screen with `dryRunExit: true` runs its action (discard). Stop once TikTok is no longer the foreground app. Outcome: `DryRunOk`, or `Aborted(reason)`.

#### 34. `.../automation/CaptionBuilder.kt` (Create)

*   **Type / scope:** Pure function.
*   **Proposed changes:** For TikTok:
    *   The text is `caption`, then a blank line, then the tags, each prefixed with `#` (if it doesn't already have one) and separated by spaces.
    *   `title` is not used on TikTok; it is stored for YouTube later.
    *   Maximum length from the rules file's `captionMaxLength` (2,200 for TikTok): `VideoEditScreen` blocks saving above this when the bucket feeds a TikTok account, and the runner aborts before posting if it is ever exceeded.

#### 35. `.../posting/PostingService.kt` (Create)

*   **Type / scope:** Foreground service.
*   **Proposed changes:**
    *   Starts in the foreground with a "Posting…" notification.
    *   Runs `PostingRunner.runSlot(slotId)` in a coroutine, then stops itself.
    *   Holds a partial wake lock during the run, with a timeout of `runLockMinutes`.

#### 36. `.../posting/RunLock.kt` (Create)

*   **Type / scope:** Run lock.
*   **Proposed changes:**
    *   A `Mutex`, plus a database-backed "lock held until" timestamp in `Settings`, so a crashed run doesn't block forever.
    *   The lock is taken only if it is free or has expired. Expiry is `runLockMinutes`.

#### 37. `.../posting/PostingRunner.kt` (Create)

*   **Type / scope:** One slot from start to end, following steps 1–10 of "Running one slot".
*   **Proposed changes:**
    *   **Preconditions:** checks the account handle via the profile screen, using the rules screen with `handle`.
    *   **Sharing:** sends the video with `ShareLauncher`.
    *   **Engine:** calls `ScreenEngine`, passing `LogStore.saveStep` as `onStep`.
    *   **Results:** hands the outcome to `ResultRecorder`.
    *   **Cleanup:** always goes home, releases the lock and calls `AlarmScheduler.armNext()` in a `finally` block.
    *   **Dry-run entry:** `runDryRun(accountId)` skips the slot, active-hours and late-start checks, but keeps every other check (stop switch, run lock, app version, wake, handle). It never calls `ResultRecorder` for result rows or file moves; it only saves the attempt as `DRY_RUN_OK` or `ABORTED_BEFORE_POST`.
    *   **Setup gaps:** if `AutomationService.instance` is null, or any check in `SetupChecks` that the app can verify fails, it marks the slot `SKIPPED` with the reason and posts a "Problems" notification.

#### 38. `.../posting/WakeActivity.kt` (Create)

*   **Type / scope:** Activity with no visible UI.
*   **Proposed changes:**
    *   Calls `setShowWhenLocked(true)`, `setTurnScreenOn(true)` and `KeyguardManager.requestDismissKeyguard`.
    *   Reports success or failure through a `CompletableDeferred` held by the runner, then finishes.
    *   It counts as a failure if `KeyguardManager.isKeyguardLocked` is still true after `unlockTimeoutSeconds`.

#### 39. `.../posting/ShareLauncher.kt` (Create)

*   **Type / scope:** Intent builder.
*   **Proposed changes:**
    *   Builds an `ACTION_SEND` intent: type `video/*`, `EXTRA_STREAM` = the FileProvider link, `FLAG_GRANT_READ_URI_PERMISSION` and `FLAG_ACTIVITY_NEW_TASK`, sent to whichever TikTok package is installed.
    *   If the test shows TikTok needs a specific activity, that activity name is added to the rules file as `shareActivity`, which is optional.

#### 40. `.../posting/ResultRecorder.kt` (Create)

*   **Type / scope:** Turns engine outcomes into database changes.
*   **Proposed changes:**
    *   **Mapping outcomes to results:**
        *   `Done` → attempt `POSTED` and a `POSTED` result row.
        *   `Unknown` → attempt `UNKNOWN` and an `UNKNOWN` result row.
        *   `Aborted` or `Stopped` before commit → attempt `ABORTED_BEFORE_POST` and a `FAILED` result row with the reason. Dry-runs never write a result row.
    *   **Pause rules (`PauseRules`):**
        *   pause the account until `pauseEndsAt` on a stop screen, an unknown or ambiguous screen, being stuck, or a handle mismatch;
        *   pause the platform until `pauseEndsAt` after `platformPauseAfterUnknowns` `UNKNOWN` results in a row.
    *   **Moving the file:** after any new result row, if every enabled account linked to the bucket has a row for the video, call `VideoStore.moveTo`: `POSTED` if all rows are `POSTED`, otherwise `FAILED`. Then update `Video.location`.
    *   **Atomicity:** each of these database updates runs in one Room transaction, and the file move runs after the transaction commits.

#### 41. `.../posting/StartupRecovery.kt` (Create)

*   **Type / scope:** Runs on app start.
*   **Proposed changes:**
    *   **Unfinished attempts:**
        *   `POST_TAPPED` with no result → `UNKNOWN`, through `ResultRecorder`;
        *   `STARTED` with no result (not a dry-run) → `ABORTED_BEFORE_POST` with reason "app restarted", plus a `FAILED` result row.
    *   **Slots:** `RUNNING` slots → `DONE` if their attempt finished, otherwise `MISSED`.
    *   **Files:** if a `Video.location` doesn't match where the file is, the file is moved to match the database.
    *   **Alarms:** sets all alarms again.

#### 42. `.../setup/SetupChecks.kt` (Create)

*   **Type / scope:** Device readiness checks.
*   **Proposed changes:** Each check returns a status and an intent that opens the matching settings page.
    *   **Accessibility service on:** `AutomationService.instance != null`, or the enabled-services setting includes this service.
    *   **Battery optimisation off:** `PowerManager.isIgnoringBatteryOptimizations`.
    *   **Exact alarms:** `AlarmManager.canScheduleExactAlarms`.
    *   **Notifications:** granted.
    *   **No secure lock:** `KeyguardManager.isDeviceSecure == false`.
    *   **TikTok installed:** and its version is supported.
    *   **Language unchanged:** the language matches the one saved at setup.
    *   **Manual items with a "done" tick:** TikTok auto-update off, the brand's autostart setting.

#### 43. `.../summary/SummaryBuilder.kt` and `SummaryNotifier.kt` (Create)

*   **Type / scope:** End-of-day summary.
*   **Proposed changes:**
    *   **Builder:** groups today's slots and attempts per account into posted, failed (with reason), unknown, missed, skipped (with reason) and paused. It warns when queued videos available for an account are fewer than `lowBucketWarnDays` × `postsPerDay`.
    *   **Notifier:** posts a notification with the totals that opens `SummaryScreen`. Problems found during the day (pauses, setup failures) post right away on the "Problems" channel.

#### 44. `.../ui/MainActivity.kt`, `ui/AppNav.kt`, `ui/theme/Theme.kt` (Create)

*   **Type / scope:** Compose entry point, navigation, theme.
*   **Proposed changes:**
    *   **Start screen:** `SetupScreen` until every check the app can verify passes, then `HomeScreen`.
    *   **Navigation:** a bottom bar with Home, Buckets, Accounts and Log. Settings opens from the top bar.
    *   **Deep link:** a notification deep link to Summary.

#### 45. `.../ui/screens/` (Create)

*   **Type / scope:** Compose screens. Each file holds its screen and its `ViewModel`, which reads from DAOs through `AppContainer`.
*   **Proposed changes:**
    *   **`SetupScreen.kt`:** the checklist from `SetupChecks`, rechecked on resume.
    *   **`HomeScreen.kt`:**
        *   the global stop switch;
        *   the next planned post;
        *   today's slots per account with their status;
        *   paused accounts with a Resume button;
        *   a "Run next slot now" button for testing, which still respects every check;
        *   a "Dry-run" button per account, which runs `PostingRunner.runDryRun` and opens the attempt in the log when it ends.
    *   **`BucketsScreen.kt`:** the list with queued, posted and failed counts, and create/rename.
    *   **`BucketDetailScreen.kt`:**
        *   tabs for queued, posted and failed;
        *   "Add videos" opens the system photo picker (`PickMultipleVisualMedia`, video only), then each picked video opens `VideoEditScreen`;
        *   per account, a list of which videos it has already posted.
    *   **`VideoEditScreen.kt`:**
        *   a thumbnail, and title, caption and tags fields;
        *   a character count against the TikTok limit;
        *   delete (only while no result rows exist).
    *   **`AccountsScreen.kt` and `AccountEditScreen.kt`:**
        *   platform (TikTok only), expected handle, linked bucket, posts per day (any number from 1; warning above `postsPerDayWarnAbove`);
        *   active from/to, minimum gap (any number of minutes from 1; warning below `minGapWarnBelowMinutes`, because close posts look automated);
        *   enabled;
        *   a warning when the plan cannot fit.
    *   **`LogScreen.kt` and `AttemptDetailScreen.kt`:** attempts newest first, each with its result and reason. The detail screen shows each step's screenshot and screen id, and offers "Export tree JSON" to shared Downloads, for writing new rules.
    *   **`SummaryScreen.kt`:** the output of `SummaryBuilder` for a chosen day.
    *   **`SettingsScreen.kt`:**
        *   import a rules file (system file picker) and show the active rules version and supported TikTok versions;
        *   log retention days, the summary time;
        *   every setting from the Settings table, grouped as in the table, each with its allowed range enforced on input;
        *   "Reset to defaults".

#### 46. `docs/rules-format.md` (Create)

*   **Type / scope:** Documentation.
*   **Proposed changes:**
    *   The rules schema from file 28, with a TikTok example.
    *   How to update rules after a TikTok update: export the tree JSON from a failed attempt, add or fix the screen, add the new version to `supportedAppVersions`, import, and use "Run next slot now" to check.

#### 47. `docs/tiktok-findings.md` (Create)

*   **Type / scope:** Documentation.
*   **Proposed changes:** `spike-tiktok/FINDINGS.md`, moved here.

#### 48. `README.md` (Create)

*   **Type / scope:** Project readme.
*   **Proposed changes:**
    *   What the app does and its ban risk.
    *   Build and install (`./gradlew assembleDebug`, `adb install -r`).
    *   Tablet setup steps: lock type, accessibility, battery, the brand's autostart setting, TikTok auto-update off, fixed language.
    *   How to add videos and accounts.
    *   Links to the two docs.

#### 49. Tests under `app/src/test/java/com/mediamanager/` (Create)

*   **Type / scope:** JVM unit tests, run with Robolectric where Android classes are needed.
*   **Proposed changes:**
    *   **`RandomTimesTest`:**
        *   every result respects the gap and window over 10,000 seeded runs;
        *   a count that can't fit returns fewer times;
        *   a zero-length window returns none.
    *   **`DayPlannerTest`:**
        *   only future times are planned;
        *   an empty bucket gives a `SKIPPED` slot;
        *   the across-account gap is respected for two TikTok accounts;
        *   re-planning replaces future `PLANNED` slots only.
    *   **`ScreenMatcherTest`:** fixtures from `app/src/test/resources/screens/tiktok/*.json` each match exactly one screen in `tiktok.json`, and a modified fixture gives `None`.
    *   **`ScreenEngineTest`:** uses a fake `DeviceActions` that plays back a sequence of fixtures.
        *   **Normal path:** gives `Done`.
        *   **Popups:** a popup in the middle of the flow is closed and the run continues.
        *   **Stops:** an unknown screen gives `Aborted` and no commit; the same screen `sameScreenRepeatLimit` times in a row gives a stop. Engine tests run with small custom settings to check that every limit is read from Settings, not fixed.
        *   **Caption:** a "set text" that is ignored falls back to paste; a caption mismatch stops before the commit.
        *   **Handle:** a handle mismatch stops before the commit.
        *   **After the commit:** a missing `DONE` screen gives `Unknown`, and `onBeforeCommit` is called exactly once, before the tap.
        *   **Dry-run:** the commit target is never tapped, `onBeforeCommit` is never called, a "discard post?" fixture is answered with discard, and the outcome is `DryRunOk`.
    *   **`ResultRecorderTest`:** uses an in-memory Room database and a temporary files folder.
        *   **File moves:** a single account `POSTED` → `posted/`; two accounts, one `POSTED` and one `UNKNOWN` → `failed/` only after both have results.
        *   **Failed row:** an abort before the commit writes a `FAILED` row and, with a single linked account, moves the file to `failed/`. A dry-run writes no row.
        *   **Pauses:** pause rules work as listed.
    *   **`StartupRecoveryTest`:** `POST_TAPPED` → `UNKNOWN`, `STARTED` → aborted, `RUNNING` slots resolved.
    *   **`VideoDaoTest`:** `nextForAccount` skips videos with a result row for that account but returns them for another account on the same bucket.
    *   **`RulesValidatorTest`:** each rejection and warning case.
    *   **`CaptionBuilderTest`:** tag prefixing and length limit.
    *   **`VideoStoreTest`:** import computes the hash and leaves no `.part` file on success; a move renames into the right folder.

#### 50. `app/src/test/resources/screens/tiktok/*.json` (Create)

*   **Type / scope:** Test fixtures.
*   **Proposed changes:** Element-tree dumps captured in the test (file 1), one per known screen and popup, plus one deliberately unknown screen.

### Verification Plan

*   **Build:** `./gradlew assembleDebug` succeeds with no warnings treated as errors.
*   **Unit tests:** `./gradlew testDebugUnitTest` passes all tests in file 49.
*   **Static analysis:** `./gradlew lintDebug` has no errors.
*   **Test coverage:** 80%+ line coverage for `schedule/`, `automation/ScreenMatcher`, `automation/ScreenEngine`, `posting/ResultRecorder` and `posting/StartupRecovery`. UI is not measured.
*   **Manual checks on the tablet (in order):**
    1.  Setup checklist all green. Changing the lock to PIN turns it red, and posting is skipped with the reason.
    2.  "Dry-run" on the real account reaches the Post screen, backs out, and leaves no draft and no post on the profile.
    3.  "Run next slot now" with a test account posts one video. Its steps and screenshots appear in the log, and the file moves to `posted/`.
    4.  Turn off Wi-Fi after Post is tapped. The result is `UNKNOWN`, the file goes to `failed/`, and the video is not offered again.
    5.  Force-stop the app during a run. On restart the attempt is resolved by `StartupRecovery`.
    6.  Reboot the tablet. The alarms come back and the remaining slots run.
    7.  Log out of TikTok. The next slot stops on the login screen and the account is paused, and the summary shows it.
*   **Before adding Instagram:** run TikTok for about two weeks and check the end-of-day summaries. Move on when posts go out reliably with no duplicates and no wrong-account posts. This is a judgement by the author, not an app setting.

--------------------------------------------------------------------------------

## Implementation notes (2026-12-07)

Version 1 was built from this design. Where the code differs:

*   **Minimum Android 14 (API 34), not 11.** The tablet runs Android 16. Android 14 is the first version with every API the app uses (exact-alarm check, special-use foreground service type) without version branches.
*   **Rules schema:** a screen has `flow` (`handle`, `post`, `any`, `dryrun`) and an ordered `actions` list; `commit` sits on the Post action, not on the screen. Top level adds `neverTap` and `captionMaxLength`. Documented in `docs/rules-format.md`.
*   **Unknown screens are retried** up to `sameScreenRepeatLimit` times, one second apart, before the run stops. TikTok shows brief loading screens no rule matches.
*   **Manual runs** ("Run next post now", dry-run) skip the late-start and tablet-in-use checks. The author is holding the tablet, so "screen on" would always skip them.
*   **Retry on failed videos:** you can't open the app's private folders, so the Failed tab has a Retry button. It deletes only `FAILED` result rows and moves the file back to the queue. Accounts with `POSTED` or `UNKNOWN` rows never get the video again.
*   **No ViewModels:** screens read Room flows directly and write on the app's coroutine scope. Data lives in Room, so a ViewModel layer added nothing.
*   **Screen wake lock** is held by the runner for the whole attempt, so the tablet's screen timeout can't switch the screen off mid-post.
*   **Library versions:** AGP 8.13.0, Gradle 9.2.1 (needed for Android Studio's Java 25), Kotlin 2.2.20, Room 2.8.3, Compose BOM 2025.11.00.
*   **Lock after scheduled posts** (added 2026-12-07, database version 2): when a scheduled post ends, whatever the result, the app turns the screen off and locks it (`GLOBAL_ACTION_LOCK_SCREEN`). On/off switch `lockAfterScheduledPost` in Settings, default on. Manual runs and dry-runs leave the screen on.
*   **Time settings use a clock picker**, not a text field (account active hours; plan, pause-end and summary times).
*   **App name and icon:** shown as **TikTok Manager** (renamed 2026-12-07; the package stays `com.mediamanager` so data and the accessibility permission carry over). Icon: a vertical short-video frame with a play button and a clock badge on dark grey, with a themed (monochrome) variant and a matching notification icon. Original artwork, not TikTok's logo.
*   **Account switching** (added 2026-12-07, rules v2, recorded with two accounts): if the profile tab shows another handle, the runner runs a `switch` flow. It taps the display name with the ▾ on the profile tab (button id `teq`, the one id-only selector: its text is the account's display name), then taps the target in TikTok's "Switch account" sheet (`desc = {handle}`, a placeholder filled at run time with the handle without "@"), and waits for TikTok's main screen. Then it reads the handle again and only continues on a match. An account missing from the sheet stops the run and pauses that account.
*   **New popups:** "Review again in 2 weeks?" → No thanks; "Your avatar, your style" (new accounts) → Back.
*   **Upload confirmation bug fixed** (found on the first real post, 2026-12-07 02:18): the post went live, but the engine waited for the screen to settle before each check. The feed keeps playing, so each check took about 6 s and the few-second "Video posted!" banner was missed; the result was UNKNOWN. After the Post tap the engine now reads the screen with no settle wait, every `uploadPollMs` (new setting, default 300 ms, database version 3). A test reproduces the miss with the old logic.
*   **Changes 2026-12-07 (author's request):**
    *   Dry-run buttons removed from the app (the author confirmed posting works). The engine keeps its tested dry-run path, unused.
    *   **Posting order:** videos have a `sortOrder` (database version 4). In a bucket's Queued tab the author drags rows by the ☰ handle; the top video posts first. New videos go to the end; a Retried video goes to the end.
    *   **Rename and delete buckets.** Delete removes the bucket, all its videos (queued, posted, failed), their files and their result rows; attempts stay in the log. It is blocked while an account is linked to the bucket. This replaces the original "buckets with history are disabled, not deleted".
    *   **Clear log:** deletes all finished attempts, their steps and screenshots. Running attempts, results and videos are kept. Past days' summaries become empty.
*   **Tests:** 48 JVM tests (42 at first build) (engine against the recorded TikTok screens, matcher, planner, recorder and file moves, recovery, storage, validator). Lint has no errors.

--------------------------------------------------------------------------------

*Drafted with EGM*
