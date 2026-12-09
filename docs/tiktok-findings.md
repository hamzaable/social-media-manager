# TikTok test findings

*   **Date:** 2026-12-06 (one session, 23:21–23:34)
*   **TikTok package and version:** `com.zhiliaoapp.musically`, 48.0.4
*   **Tablet language:** English (UI texts below are English)
*   **Raw results:** `results/spike-log.txt`, `results/dumps/*.json` + `*.webp`

## 1. Share into TikTok: WORKS

*   Sharing the file from the app's private storage (FileProvider, `video/mp4`) opens TikTok with that exact video. No gallery picking needed.
*   Share activity: `com.ss.android.ugc.aweme.share.SystemShareActivity`.
*   Path seen: `SystemShareActivity` → (sometimes `MainActivity` briefly) → `com.ss.android.ugc.aweme.adaptation.saa.SAASceneWrapperActivity` = the **editor**, 1–3 s after sharing.

## 2. Caption: WORKS with "set text"

*   Caption field on the post-details screen: `EditText`, hint and text `Add description...`, id `com.zhiliaoapp.musically:id/hhq`.
*   `ACTION_SET_TEXT` returned true and the field read back exactly `Test caption #test #spike`. Paste was not needed.
*   Not checked yet: whether TikTok turns the typed hashtags into real tags once posted.

## 3. Account handle: on profile only

*   Profile tab: `@demo_first12`, `Button`, id `com.zhiliaoapp.musically:id/thd`.
*   **Not visible on the editor or post-details screens.** The handle check must happen on the profile tab right before sharing. There is no second check just before Post.
*   Correction: "Jexario profile" and "mega profile" in dumps `233138`/`232724` are video creators in the feed, not an account switcher. **The account switcher was not recorded.** It is needed before more than one TikTok account can post from this tablet.

## 4. Screens and buttons in the post flow

| Screen | How to recognise it | Button to tap |
| :-- | :-- | :-- |
| Editor | `Add sound` (id `tv_top_text`) + `Next` + `Your Story` | `Next` (id `q5k`, a non-clickable `TextView`: tap its clickable parent) |
| Post details | `Add description...` (id `hhq`) + `Post` + `Drafts` | `Post` (`Button`, id `tr0`) — the commit tap |

*   **Danger:** the editor has **`Your Story`** (id `tv_quick_publish`) right next to `Next`. Tapping it publishes as a Story at once. Rules must match `Next` by exact text and never tap by position.
*   **View ids are obfuscated** (`q5k`, `tr0`, `hhq`, `thd`) and will change with TikTok updates. Rules should match on text/hint first and use ids only as an extra check per version.
*   Location suggestions appear on post details (nearby places). Leave them untouched.

## 5. Upload confirmation: FOUND

One real post at 23:47 (test account, empty caption):

| Time | Screen | How to recognise it |
| :-- | :-- | :-- |
| 23:47:52 | Post tapped | — |
| 23:47:54 | **Uploading**: TikTok jumps to the Friends tab with a small thumbnail showing progress | `TextView` id `tvProgress`, text like `99%` |
| 23:47:57 | **Posted**: banner at the top of the feed | `TextView` id `tv_des`, text `Video posted! Everyone can view. Share:` |

*   Upload took about **5 seconds** for a 4.9 MB video on Wi-Fi. The default upload wait of 3 minutes is generous.
*   The "posted" banner also shows the posting account's name (`demo_first`, id `pxc`). The profile tab showed the handle `@demo_first12`, so the banner shows the **display name**, not the handle. The app can use it for an after-post check of which account posted, but it needs the display name stored per account.
*   Match the banner on its text starting with `Video posted!`. The rest of the sentence depends on the privacy setting ("Everyone can view").

## 6. Popups: none seen yet

*   No popups appeared in this session. Needs about a week of normal use with auto-dump on.

## 7. Wake from alarm: WORKS (with lock type None)

*   Screen off, alarm fired: `WakeActivity` started from the background (allowed because the accessibility service is on). Screen turned on within 5 s.
*   Tablet was never locked (`locked=false`), so "Lock screen dismiss ERROR" is expected: there was no lock screen to dismiss. **Swipe lock was not tested.** With lock type None this works as is.
*   Wake + share: TikTok's editor opened from the alarm path.

## 8. Stop screens: none seen

*   Login, CAPTCHA, "update required": not seen.

## 9. Account switching (recorded 2026-12-07, two accounts)

*   **Short way (used by the app):** profile tab → tap the display name with ▾ (`Button`, text = display name, id `teq`) → "Switch account" sheet → tap the account (`Button`, desc = handle without "@", e.g. `demo_second66`; the active one has a `Checkmark`) → TikTok returns to the Home feed.
*   **Long way:** ☰ (Profile menu) → Settings and privacy → scroll down → Switch account → same sheet.
*   New popups: "Review again in 2 weeks?" (No thanks / Remind me) and "Your avatar, your style" (Get started) on a new account.
*   Display names differ from handles: `@demo_first12` = "demo_first", `@demo_second66` = "demo_second".

## Dump files to keep as test fixtures

| Screen | Dump file |
| :-- | :-- |
| Profile (handle) | `20261206-233214_auto.json` |
| Editor | `20261206-233014_auto.json` |
| Post details | `20261206-233246_auto.json` |
| Uploading | `20261206-234754_auto.json` |
| Upload confirmed | `20261206-234757_auto.json` |

## Decision

*   **Go for version 1:** yes. The two hard questions (share the exact file, type the caption) both work.
*   Upload-confirmed screen captured (section 5). Only popups (about a week of auto-dump) and Swipe lock are still untested; neither blocks building.
*   **Design changes needed:** handle check moves to "profile tab just before sharing" only; rules must never tap `Your Story`; match on text, not obfuscated ids.
