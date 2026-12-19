# CallThread architecture

## Modules

- **`:core`** (pure Kotlin/JVM, no Android): the vocabulary and every calculation. Number normalisation, provider call-type semantics, idempotent dedup decisions, periods (including the Indian April to March financial year), dashboard analytics, callback matching, evidence-based classification and rules, Ask CallThread parser and engine, recording-to-call matching, CSV import/export, encrypted backup container. 48 JUnit tests including a 100,000-event scale test.
- **`:app`** (Android, Kotlin, Jetpack Compose, Material 3): Room + SQLCipher storage, call-log and contacts readers, WorkManager jobs, Media3 playback, UI.

Keeping the numbers in `:core` means the dashboard, the ledger, reports and Ask all run the same code over the same rows, so every figure reconciles and is unit-tested on a laptop or CI without a phone.

## Data flow

```
CallLog.Calls ──┐                     ┌─> people / person_phones / organisations (derived, rules + your choices)
CSV / JSON ─────┼─> Dedup.decide ─> call_events (raw, lineage) ──┐
Manual entry ───┘                                                │  one JOIN query
Contacts ──────> ContactsReader ─> people (+ snapshots) ─────────┤
Recordings ────> SAF / share ─> recordings ─> RecordingMatcher ─> recording_links
                                                                 v
                                     List<CallFact>  (Repository.facts, StateFlow)
                                                                 v
                     FactFilter ─> Analytics / Callbacks / AskEngine ─> Compose UI (every number drills to rows)
```

## Storage and schema (Room v1, exported to `app/schemas/`)

Encrypted with SQLCipher; the 32-byte passphrase is wrapped by an AES-GCM key in Android Keystore and stored in no-backup storage. Android cloud backup and device transfer are excluded (`data_extraction_rules.xml`, `allowBackup=false`).

| Table | Purpose |
|---|---|
| `call_events` | Raw event as reported: source, native row id, original number, identity key, number kind, extension, presentation, start, duration, provider type, outcome, phone account, features, missed/block reason, cached name, import batch, import time, *missing-from-source* marker, demo flag. Unique `sourceKey`, indexed fingerprint, identity, time. |
| `person_phones` | Number → person link, origin CONTACT or MANUAL. Shared numbers stay unlinked and go to review. |
| `people` | Person profile: contact id/lookup key, name, company, title, contact groups, labels, organisation, manual category, effective category with source, confidence and reasons, VIP, check-in cadence, tags, contact-deleted flag. |
| `contact_snapshots` | Name/company/title history, so renames never rewrite the past. |
| `organisations` | Normalised company names from contacts. |
| `classification_rules`, `audit_log` | Versioned rules and an audit trail that powers undo. |
| `recordings`, `recording_links`, `recording_bookmarks` | Imported audio (URI or private copy, SHA-256, measured length), links with status AUTO/CONFIRMED/CANDIDATE/REJECTED and reasons, bookmarks, resume position. |
| `call_notes`, `call_flags`, `follow_ups`, `callback_decisions` | Your work: notes, bookmarks, tasks/reminders, decisions on missed-call chains. |
| `import_batches`, `review_items`, `sync_state`, `saved_filters` | Lineage, Smart Review queue, checkpoints, saved ledger filters. |
| `transcripts`, `transcript_segments`, `action_items` | Created now for Phase 3 so enabling it later needs no destructive migration. |

Rules: raw values are never overwritten by derived ones; manual choices live in their own columns and always win; destructive migration fallback is never enabled.

## Sync and dedup

1. Read rows with `_ID` greater than the highest imported id (and after the chosen start date).
2. For each row: normalise, map type to outcome, build `calllog:<id>` key and an exact fingerprint (identity, start second, outcome, duration).
3. `Dedup.decide`: same source row or identical fingerprint is a duplicate; a *similar* event from another source within 90 s is inserted and flagged for review, never merged.
4. Rows modified since the last checkpoint refresh duration/type; rows that vanished from the system log are marked missing and kept.
5. Contacts resolution, classification, and recording matching run after each sync.

Triggers: app open, content observer while the app is alive, hourly WorkManager job, manual Sync.

## Performance

The ledger is mapped into an in-memory list of compact `CallFact` objects and filtered/aggregated on a background dispatcher. On the JVM test runner, 100,000 events plus 20,000 people compute dashboard, per-contact stats and callback chains in about 0.7 s on two cores. Lists are lazy. If on-device profiling on the Fold5 shows lag at very large sizes, aggregates can move to indexed SQL without changing `:core`'s interfaces.

## Concurrency, failure and recovery

- One `Mutex` serialises sync; inserts are idempotent so an interrupted sync simply resumes.
- The lock state lives only in memory: a new process always starts locked; folding does not relock; screen-off does.
- UI state (tab, navigation stack, filters, selections, Ask history) lives in the `ViewModel`, so rotation and fold/unfold keep your place.
- Encrypted backup: AES-256-GCM, PBKDF2-HMAC-SHA256 (310,000 iterations), header authenticated; written then read back and verified. Restore replaces data in a single transaction after decryption succeeds; restored call-log rows are detached from the old phone's row ids.

## Dependencies

Pinned in `gradle/libs.versions.toml`; the same toolchain RupeeThread already builds with on CI (AGP 8.13.2, Kotlin 2.1.0, KSP, Compose BOM 2024.12.01, Room 2.6.1, SQLCipher 4.6.1, WorkManager 2.10, Biometric 1.1). Added: Media3 ExoPlayer 1.5.1 (playback, audio focus, noisy-audio handling) and libphonenumber 8.13.52 (number parsing). Manual dependency injection (`AppGraph`) instead of Hilt: one small graph shared by UI, workers and the share-sheet entry point, with fewer moving parts. No network library, no analytics, no WebView; the merged manifest removes `INTERNET`, and CI fails the build if it ever appears.

## Navigation and adaptive layout

Home | Calls | People | Ask | More. Cover screen (< 700 dp): bottom bar, single pane. Unfolded: navigation rail and list-detail panes for Calls, People and Recordings. Dashboard tiles, chart bars, breakdown rows and Ask answers all drill into the Calls ledger with the exact filter that produced the number.
