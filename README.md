# TikTok Manager (project: media_manager)

A personal Android app that posts your videos to your own TikTok account on a schedule. It runs on one dedicated tablet and operates the real TikTok app the way you would: it opens TikTok, checks the account, shares the video into TikTok's editor, types the caption and taps Post. No platform API, no server.

Design: `docs/designs/media_manager.md`. TikTok test results: `docs/tiktok-findings.md`. Rules format: `docs/rules-format.md`.

**Ban risk.** Automating TikTok breaks its terms of use. The app limits risk with random times, gaps between posts, a daily maximum, and by stopping and pausing at the first unexpected screen. All accounts on one tablet are linked by device; a ban on one can spread to the others.

## Build and install

Needs Android Studio (for Java and the Android SDK).

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew assembleDebug testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Installing with `adb` avoids Android blocking the accessibility permission for apps from outside the Play Store. Needs Android 14 or newer.

## Tablet setup

The app's **Setup** screen checks these and links to each setting:

1. Settings → Accessibility → **Media Manager** on.
2. Battery optimisation off for Media Manager (and the brand's "autostart" setting, if the tablet has one).
3. Exact alarms and notifications allowed.
4. Screen lock **Swipe** or **None**. A PIN, pattern or password blocks unattended posting.
5. TikTok installed, logged in, and the version listed in the screen rules (currently 48.0.4). Turn off TikTok auto-update in the Play Store.
6. Keep the tablet's language fixed. Screen rules match English text.

## Using it

1. **Buckets → New bucket**, then **Add videos**. Videos are copied into the app; tap each one to add its caption and tags.
2. **Accounts → Add TikTok account**: the handle from your profile tab (`@name`), optionally the display name shown in TikTok's "Video posted!" banner, the bucket, posts per day, active hours and minimum gap.
3. **Home → Dry-run** for the account. It does every step and backs out before Post. Check the steps in **Log**.
4. Posting then runs by itself. The end-of-day notification and **Summary** list posted, failed, unknown, missed and paused.

After a successful post a video moves to the bucket's *posted* list once every account linked to the bucket has posted it. Any attempt that started and didn't post moves it to *failed*; **Retry** there puts it back in the queue (accounts that posted it, or got "unknown", never get it again). "Unknown" means the app tapped Post but didn't see confirmation: check the profile by hand.

Every timing and limit is a setting (**⚙ Settings**).

**Several TikTok accounts:** log in to all of them in TikTok first (profile → your name ▾ → Add account). Before each post the app checks the handle on the profile tab and, if another account is active, switches with TikTok's own account switcher. After installing a new build with `adb install`, check that the accessibility service is still on.
