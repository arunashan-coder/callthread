# CallThread

**Every call has a story. Know whom you spoke to, when, for how long, why, and what needs your attention next.**

A private, local-first Android companion to your phone app. It reads the call log (read-only), resolves names from your contacts, and turns raw call history into a ledger you can search, classify, review and question. Sister app to RupeeThread, built the same way.

- **Home**: period-based cockpit (today to financial year), every number taps through to the calls behind it; attention list for missed calls awaiting callback, overdue follow-ups, VIPs past their check-in, items to review.
- **Calls**: searchable, filterable ledger grouped by date or contact, saved filters, masked CSV export, full source lineage per call.
- **People and Organisations**: one profile per person across all their numbers, cadence, direction balance, notes, follow-ups, recordings, contact history.
- **Ask**: local questions such as "Who called at least three times yesterday and is still awaiting a response?" Figures come from the same code as the dashboard; assumptions and definitions are shown.
- **Follow-ups**: missed-call chains with inferred, manual or dismissed resolution; tasks, snooze, private reminders.
- **Recordings**: import what your phone app already recorded (share sheet, picker or folder), automatic matching only for strong matches, review queue for the rest, player with speed, bookmarks and resume.
- **Smart Review and rules**: correct once, make a rule, preview who changes, apply to all history, undo.
- **Privacy**: no internet permission, SQLCipher-encrypted database, app lock, hidden in recents, encrypted backups you control.

## Status

| Part | State |
|---|---|
| `:core` engine | Built and tested: 48 JUnit tests pass (run locally on JVM, 19 Dec 2026). |
| `:app` Android app | Complete source for Phase 1 plus recording import/playback. **Not yet compiled**: the build machine used could not reach Google's Maven repository. The GitHub Actions workflow builds the APK; first CI run may surface compile fixes. |
| Physical device | **Not tested yet.** See `docs/DEVICE_TEST_PLAN.md`. |

## Build

Requirements: JDK 17, Android SDK (compileSdk 36), internet access to Google Maven and Maven Central.

```bash
./gradlew :core:test                 # engine tests
./gradlew :app:testDebugUnitTest     # libphonenumber normaliser tests
./gradlew :app:assembleDebug         # app/build/outputs/apk/debug/app-debug.apk
```

Or push to a private GitHub repository: `.github/workflows/android.yml` runs the tests, builds the debug APK, checks that the APK has no `INTERNET` permission, and uploads it as an artifact. A signed release build runs when the secrets `CALLTHREAD_KEYSTORE_BASE64` and `CALLTHREAD_KEYSTORE_PASSWORD` exist (key alias `callthread`). Never commit keystores; `.gitignore` excludes them.

## Install on the vivo X Fold5

See `docs/INSTALL.md` (ADB install, permissions including *Allow restricted settings*, recording import, backup and restore, troubleshooting).

## Documents

- `docs/FEASIBILITY.md`: Phase 0 findings, feature matrix, companion vs default-dialer decision
- `docs/ARCHITECTURE.md`: modules, schema, sync/dedup, performance, dependencies
- `docs/WIREFRAMES.md`: key screens on cover and unfolded displays
- `docs/INSTALL.md`: setup, permissions, recordings, backup, troubleshooting, limitations
- `docs/DEVICE_TEST_PLAN.md`: manual tests to run on the phone
- `docs/TEST_RESULTS.md`: what has and has not been verified
- `RELEASE_NOTES.md`
- `docs/sample-call-history.csv`: fictional file for testing manual import

All sample and demo data is fictional and labelled; demo mode never mixes with real data.
