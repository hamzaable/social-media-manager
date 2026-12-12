# Screen rules format

Each platform has one JSON rules file. The built-in TikTok file is `app/src/main/assets/rules/tiktok.json`. A newer file can be imported in the app (Settings → TikTok screen rules → Import) without reinstalling; it is checked before it is saved.

## Top level

| Field | Meaning |
| :-- | :-- |
| `platform` | `"TIKTOK"` |
| `rulesVersion` | Increase on every change. Shown in the log for each attempt. |
| `packageNames` | App packages these rules apply to. Only these apps' windows are read. |
| `supportedAppVersions` | App versions the rules were tested on. Information only: Setup shows a warning on other versions, but posting still runs. |
| `captionMaxLength` | Platform's caption limit (TikTok: 2200). |
| `shareActivity` | Optional. Activity that receives the shared video. Leave out to let Android pick. |
| `neverTap` | Selectors the engine must never tap. TikTok: `Your Story`, which publishes a Story immediately. |
| `screens` | Known screens, below. |

## Screen

| Field | Meaning |
| :-- | :-- |
| `id` | Unique name, e.g. `tiktok.editor`. |
| `flow` | `handle` (reading the account on the profile tab), `post` (editor → posted), `any` (popups and stop screens, matched in every flow), `dryrun` (only used when backing out of a dry-run). |
| `match.all` | Every selector must find an element. |
| `match.none` | No selector may find an element. |
| `actions` | Done in order: `TAP`, `SET_CAPTION`, `BACK`, `WAIT` (`waitMs`), `DONE`, `NONE`. The one Post tap has `"commit": true`. |
| `stop` | `{ "reason": "..." }`: the run stops, the account pauses, the reason is logged. |
| `dryRunExit` | Popup answered when a dry-run backs out (always discard). |
| `handle` | Where the account handle is shown (handle flow). |
| `displayName` | Where the "Video posted!" banner shows the posting account's name. |

Exactly one screen in the current flow may match. None → the engine waits and retries a few times, then stops as "unknown screen". Two or more → stops as "ambiguous".

## Selector

All given fields must match one element: `text` (exact), `textStartsWith`, `textContains`, `desc` (exact), `descContains`, `hint` (exact), `viewId` (short `q5k` or full `pkg:id/q5k`), `className`, `index` (nth match in tree order).

**Match on visible text first.** TikTok's view ids are scrambled (`q5k`, `tr0`) and change between versions. Use an id only next to a text, never alone; the validator warns about id-only selectors. Text depends on the tablet's language, so keep the language fixed.

A `TAP` on a non-clickable element (TikTok's `Next` is a plain `TextView`) taps its nearest clickable parent, never a screen position.

## After a TikTok update

Posting keeps running after an update. Screens are matched by what they show, so most updates change nothing. If a screen changed, the run stops at the first screen the rules don't know (before the Post tap), the video gets a `FAILED` result and the account pauses.

1. Setup shows "TikTok version tested with the screen rules" as a warning. Start a **dry-run** from the Home screen. It stops at the first screen the rules don't know.
2. In **Log → the attempt**, look at the step screenshots and tap **Export tree JSON** on the failing step. The file lands in Downloads.
3. Fix or add the screen in a copy of `tiktok.json` using the exported texts. Add the new version to `supportedAppVersions` and increase `rulesVersion`.
4. **Settings → Import rules file**, then dry-run again until it reaches the Post screen and backs out cleanly.
5. Resume TikTok on the Home screen.
