# Media Manager: on-device video scheduler

* **Author:** hamza saleemi
* **Date:** 2026-12-06

## Overview

A personal tool that posts short videos to the author's own TikTok, Instagram, Facebook and YouTube accounts on a schedule, without using any platform API.

The tool is an Android app installed by hand (sideloaded) on one dedicated Android tablet. The app operates the real social media apps on the tablet the way a person would: it opens them, picks the video, types the caption and tags, and taps Post. It does this through Android's accessibility service, which can read the screen and tap buttons in other apps.

Videos are grouped into **buckets** (folders on the tablet). Each account is linked to one bucket and has its own number of posts per day, for example:

* TikTok account 1: 3 videos a day from bucket 1.
* TikTok account 2: 2 videos a day from bucket 2.

Posting times are randomised so they are not the same every day. Captions and tags come from a CSV file or are typed by hand. Everything (buckets, schedule, settings, log) lives on the tablet. There is no server.

The main concern is not getting the accounts banned for automation.

**Stack:** native Android in Kotlin, with Jetpack Compose for the screens. The parts that do the real work have to be native anyway: the accessibility service, the scheduler, the database and the log. A web layer (Ionic, as in tourismapp) would be paused in the background and cannot act as an accessibility service, so it adds a bridge without benefit.

## Analysis

### Blocking problems found by the review

1. **Duplicate posts.** The first idea was that "a failed video stays in the bucket for the next slot". This causes duplicates. A run can fail *after* Post was tapped while the platform keeps uploading in the background. The next slot then posts the same video again, which is a strong spam and ban signal.
   * Treat the Post tap as the point of no return. A failure before it is **failed** (safe to retry later). A failure after it is **unknown**.
   * Unknown videos leave rotation until they are confirmed. One way to confirm: add a short random tag to the caption and look for it on the profile.
   * Track each video in a small database, identified by a hash of the file, with states: queued, in progress, posted, failed, unknown. Anything still "in progress" when the app restarts becomes unknown.

2. **Picking the right video inside each app's gallery is unreliable.** Gallery thumbnails have no readable names, and the apps sort them differently. Instead, send the exact file to the platform app through Android's normal **Share** feature, then use the accessibility service only to type the caption, check the account and tap Post. Still to test for each app: can you switch accounts during the share flow, or must you switch first?

3. **No platform flow is proven yet.** Before building the app, spend about two days per platform on a small Kotlin test that posts one video from start to finish. Agree the rule in advance: a platform that can't be automated in its test is left out of version 1.

4. **Lock screen.** An accessibility service cannot type a PIN. Unattended posting needs the tablet's screen lock set to "None" or "Swipe". Anyone who picks up the tablet can then use every logged-in account.

### Major risks

* **App updates break the flows.** Turn off auto-update for the four apps. Store the button-matching rules for each app version as data that can be changed without rebuilding. Before each run, check the installed app version and refuse to run on a version without rules. Some apps eventually force an update, so this only buys time.
* **Fumbling looks like a bot.** A script that keeps failing on a changed screen is suspicious. Add a pause switch per account and per platform. Pause automatically after the first unknown screen, or after a few failures in a row.
* **One run at a time.** Only one run can use the screen. Use a single queue with a lock that times out. Keep a minimum gap between posts on the same platform, across all accounts. Postpone if someone used the tablet recently.
* **Scheduling.** Generate each day's random times once and save them. Set the alarms again after a reboot, an app update or a time zone change. Skip missed slots instead of posting several in a burst. Use Android's exact alarms; WorkManager does not run at exact times.
* **Typing captions.** Some caption boxes that format hashtags ignore the normal "set text" action, so pasting from the clipboard is the fallback. Matching buttons by their text depends on the tablet's language, so the language must stay fixed.
* **Wrong-account posting.** Check the account name twice: after switching accounts and again just before tapping Post. On a mismatch, stop and pause that account.
* **Linked accounts.** All accounts on one tablet share a device identity. A ban on one account, including a test account, can spread to the others. App cloners and device-ID spoofing are detection signals themselves, so they don't solve this.
* **Debugging.** For every step, save a screenshot, the screen's element structure and the app version, and delete them after a set time. Show a success rate per platform.

### Setup details

* Installing the app with `adb install` from a computer avoids Android 13+ blocking accessibility permission for sideloaded apps.
* Folder access: use all-files access or the system folder picker with a saved permission. Avoid the photo/video permission, which on Android 14 can grant access to only some files.
* Battery optimisation must be off for the app. Some tablet brands need extra "autostart" settings.

### The core conflict and the Ideal Final Result

The core conflict: posting must be **unattended**, yet **every automated session is a chance to be detected** and needs the tablet unlocked and awake.

YouTube, Meta Business Suite (Instagram and Facebook) and TikTok (on some accounts) let you schedule a post inside their own apps for a future time. If the tool uses that, the app does not need to post at the exact time:

* You unlock the tablet, start a batch and stay nearby.
* The app uploads several days of videos, each with a randomised **scheduled** time set inside the platform app.
* The platforms publish them later on their own.

**Rejected by author:** the author wants the app's own scheduler to publish each post at its planned time, not the platforms' schedulers. So posting stays unattended, and the lock screen, battery and alarm problems above stay in scope. The review's original Ideal Final Result is kept below for reference only.

**Ideal Final Result (rejected):** at posting time the tablet does nothing. The lock screen, battery and alarm problems disappear, and there are far fewer automated sessions. The app becomes a batch assistant: it matches videos to captions, shares each file to the right account, fills in the details, checks the account, sets the scheduled time and logs the result. It still uses no API, runs on the device and needs no server.

## Goals vs. Non-Goals

* **In-Scope Goals (version 1):**
  * One platform (the first one whose test succeeds), one account, one bucket.
  * Upload through Share, typed caption, account-name check before Post.
  * One daily slot with a random offset.
  * Video states stored in a database, including unknown.
  * Step log with screenshots and app version.
  * Auto-pause and a manual stop switch.
  * A dry-run mode that stops just before tapping Post.
* **Out-of-Scope Non-Goals (version 1):**
  * All four platforms.
  * Any number of accounts and automatic account switching.
  * CSV import: use a `.txt` file with the same name next to each video, or typed captions.
  * Detailed randomisation rules.
  * Retries and catching up missed slots.
  * "Teach mode" (tap a new button once to record it).
  * Backup and export: add soon after version 1.
  * Server, remote management, other users.

## Alternatives Weighed

* **Official platform APIs:** rejected by author: does not want to use APIs.
* **iPhone as the posting device:** rejected by author: an Android device is available. iOS does not allow one app to control another, so it would need a Mac running Appium all the time.
* **A computer controlling the device over ADB/Appium:** rejected by author in favour of a control app on the device itself. Trade-off accepted: harder debugging, and more Android restrictions on accessibility apps.
* **Server backend (Symfony/core2 as in tourismapp):** rejected by author: buckets and schedules are managed on the tablet itself.
* **Retrying failed posts:** rejected by author: failures are only logged. The review adds: a failure after Post was tapped must be "unknown", not retried.
* **Platforms' own scheduling (supervised batch uploads with a future publish time):** rejected by author: the author wants the app's own scheduling. Trade-off accepted: more automated sessions (more chances to be detected), a tablet with no secure lock, and dependence on exact alarms and battery settings.
* **Still open: semi-automatic first.** At the planned time, a notification opens the platform app with the video already shared and the caption on the clipboard; you tap Post. This is about a weekend of work, avoids the accessibility service and wrong-account posts, and stays as a fallback.
* **Ionic React + Capacitor screens (tourismapp stack):** rejected: all the hard parts are Kotlin and the screens are only settings, video entry and a log, so one native language and build is simpler. The author left this choice to the reviewer. Only the FileProvider setup idea from tourismapp is still relevant.

## Key Decisions & Staging for Next Steps

**Decided:**

* Android tablet, a dedicated device, latest Android.
* A control app on the device using an accessibility service. No computer at run time, no API, no server.
* Buckets and schedules are managed on the tablet. Captions come from a CSV or are typed.
* A variable number of accounts per platform, each with its own bucket and posts per day, at randomised times.
* Result handling: log success or failure only.
* The app's own scheduler posts at the planned time, unattended. The platforms' schedulers are not used.
* The screen turns off and locks between posts. The app wakes it for each post. This only works with a "None" or "Swipe" lock type. With a PIN, pattern or password, Android does not let an app get past the lock screen.
* The tablet uses a "Swipe" or "None" lock (no PIN). The author accepts this.
* One bucket can feed several accounts and platforms. "Posted" is tracked per account in the database. A video is moved to the bucket's `posted/` folder only after **every** account linked to that bucket has posted it. Each post (success, failure or unknown) is logged.
* First platform for version 1: **TikTok**.
* **Random posting times:** set per account. Rules: active hours (for example 09:00–22:00), minimum gap between posts, and a daily maximum. The app picks random times within these rules once per day and saves them. A global minimum gap across all accounts on the same platform also applies.
* **Adding videos:** mainly by hand in the app: pick a video and enter its title, caption and tags. CSV import is an optional extra and can come after version 1.
* **CAPTCHA or logged out:** do not post. Pause that account for the rest of the day and show it in an end-of-day summary for the author to fix. (Updated during drafting: the video picked for that attempt counts as failed, like every other attempt that started and did not post.)
* **Failures:** a failed video goes to the bucket's `failed/` folder (see open question 3 for how this works with shared buckets).
* **Screens:** native Android with Kotlin and Jetpack Compose (recommended). All the hard parts (accessibility service, scheduler, database, log) are Kotlin anyway. One language and one build avoids the Capacitor bridge, and Compose is Google's standard Android UI toolkit. Ionic from tourismapp is not used.

**Open questions to settle before `/egm-draft`:**

1. (Settled: own scheduling, unattended.)
2. (Settled: TikTok first.) Still open: the rule for dropping a platform that can't be automated.
3. (Settled: moved to `posted/` once every linked account has posted it; failures go to `failed/`.) Proposed rule for shared buckets, waiting for the author to confirm: each account's result is stored separately. The file stays in the bucket until every linked account has a final result. Then it moves to `posted/` if all succeeded, or to `failed/` if any failed. The log shows which account failed and why. An "unknown" result (failure after the Post tap) counts as failed, so the video is never posted twice.
4. (Settled: yes, tracked per account.)
5. How to confirm success on each platform, and how an "unknown" result gets resolved.
6. (Settled: active hours, minimum gap and daily maximum, per account.)
7. Text fields per platform: YouTube title and description versus TikTok caption, where tags go, and what happens over length limits.
8. (Settled for CAPTCHA and logout: skip and pause the account for the day, show in the end-of-day summary.) Still open: empty bucket and invalid video (length or format).
9. (Settled: videos are added by hand in the app first. CSV import comes later, matched by file name.)
10. App and system updates: pinning versions, and how new button rules get tested.
11. (Settled: Kotlin + Jetpack Compose.)
12. (Settled: Swipe/None lock, no PIN.)
