# CallThread: Phase 0 feasibility and permission strategy

Status date: 19 December 2026. Target device: vivo X Fold5 (OriginOS, Android 15 at launch; check Settings › About phone for the current version). Everything marked *Conditional* must be confirmed on the phone with the Diagnostics screen (More › Diagnostics), which reads what the device actually exposes and shares a report with no personal data.

## Sources consulted

- Android `CallLog.Calls` reference: call types 1 to 7 (`INCOMING`, `OUTGOING`, `MISSED`, `VOICEMAIL` API 21, `REJECTED` and `BLOCKED` API 24, `ANSWERED_EXTERNALLY` API 25); optional columns `subscription_id` (phone account), `features` (video, Wi-Fi, VoLTE bits), `missed_reason` (API 31), `block_reason` (API 29), `presentation`, `last_modified` (API 24), `via_number`; reading needs `READ_CALL_LOG`.
- Android runtime permissions (AOSP): SMS and Call Log permissions are *hard-restricted* and must be allowlisted at install.
- Android 13 to 16 "restricted settings": apps installed outside an app store may need the user to tap App info › ⋮ › *Allow restricted settings* before certain permissions can be granted; reports show this applying to SMS permissions on Android 16 sideloads.
- Google Play "SMS and Call Log permissions" policy: only apps actively registered as the default Phone, SMS or Assistant handler may request Call Log permissions (narrow exceptions), and must stop using them when no longer default.
- Google Play policy 16909972 (listed in the brief).
- `InCallService` and `RoleManager.ROLE_DIALER` docs (for the deferred default-dialer path).
- Android "Sharing audio input" docs: two-sided call audio capture is not available to ordinary third-party apps.

## Decision: companion mode first (path A), default dialer deferred (path B)

| Question | Answer |
|---|---|
| Can a companion app read the call log on Arun's phone? | **Yes, for a personal APK installed by ADB**, the same way RupeeThread already reads SMS (also hard-restricted) on this phone. If Android shows no dialog, use *Allow restricted settings*. |
| Can it be published on Google Play as a companion? | **No.** Play requires the default Phone/Assistant role for Call Log access. A Play edition would need either the full dialer path or manual import only. |
| Should CallThread replace the phone app now? | **No.** A default dialer must handle emergency calls, incoming-call UI on the lock screen, dual SIM, Bluetooth, hold and waiting correctly, and switching away from vivo's dialer is likely to lose vivo's built-in call recording. Not worth the risk for Phase 1. |
| Fallback without permission | Import a CSV/JSON export (number, date, type, duration) or add calls by hand. Works with zero permissions. |

**Go:** companion mode, built in Phase 1. **No-go for now:** default dialer (Phase 3 only, after a dedicated telephony test plan).

## Feature matrix

| Feature | Status | Notes |
|---|---|---|
| Read call history (companion) | Confirmed path, verify on device | ADB install; restricted-settings toggle may be needed. Diagnostics shows row count and oldest record. |
| Incoming / outgoing / missed | Confirmed (platform) | Types 1 to 3, API 1. |
| Rejected / blocked | Conditional | Types exist since API 24, but only appear if vivo's dialer writes them. Diagnostics lists the types actually seen. |
| Voicemail, answered elsewhere | Conditional | Rare in India; shown when present. |
| Duration | Confirmed | Seconds as reported. 0 s incoming/outgoing is shown as *connection unclear*, never guessed. |
| SIM / phone account | Conditional | Account id only. Carrier names are not inferred; you can name SIMs in Settings. |
| Video flag | Conditional | `features` bit 1 when exposed. |
| Missed reason | Conditional | Raw code, API 31+, meaning varies by OEM. |
| Withheld / private numbers | Confirmed | From `presentation`; never treated as a person, never callable. |
| Old history | Limited | Only what Android still keeps. CallThread archives what it has seen from now on, so later deletions or OEM trimming do not erase your ledger. |
| Contacts: name, company, title, groups, labels | Confirmed path | `READ_CONTACTS`. Contact notes deliberately not read. Works without it (numbers only). |
| Recording import via share sheet / file picker | Confirmed (platform) | Storage Access Framework and `ACTION_SEND`. No storage permission needed. |
| Reading vivo's recording folder | Conditional | Possible only if the folder is visible in the system folder picker (typically under internal storage › Recordings). If vivo keeps recordings in private app storage, use Share from the phone app or file manager instead. Never bypassed. |
| Direct call recording by CallThread | Unsupported | No public API for two-sided call audio; accessibility and root tricks are excluded by design. |
| Default dialer mode | Not built | Phase 3, behind a separate test plan. |
| WhatsApp, Teams, Signal calls | Unsupported automatically | Not in the carrier call log; no notification or database scraping. Manual entry or file import, clearly labelled. |
| Background sync | Conditional | WorkManager hourly plus a content observer while the app runs, plus sync on every open. vivo battery management can delay background work; Diagnostics shows the battery-optimisation state. |
| On-device transcription | Not built | Phase 3, opt-in, benchmarked for Indian English, Hindi, Marathi first. |

## What Arun must verify by hand (device steps)

1. Install via ADB, open CallThread, allow Call logs. If refused without a dialog, App info › ⋮ › Allow restricted settings, then allow.
2. More › Diagnostics: note Android version, default dialer package, call-log row count, oldest date, columns, and call types seen. Tap Share to send the report (no personal data).
3. In vivo's phone app, open a recorded call and try Share › CallThread. Then in CallThread › Recordings › Choose folder, look for the recordings folder in the picker. Report which of the two works.
4. Fold and unfold with a call open; confirm the screen keeps its place.
