# Release notes

## 0.1 (Phase 1 MVP, unverified build), 19 Dec 2026

First complete source drop.

- Companion mode: read-only call-log import with incremental, idempotent sync, archive of rows Android later deletes, sync on open, observer and hourly background job.
- Contacts resolution (name, company, title, groups, labels), contact history, shared-number protection.
- Encrypted ledger (SQLCipher, Keystore-wrapped key), app lock, FLAG_SECURE, no INTERNET permission.
- Home dashboard with drill-downs, outcomes and denominators, trends, heatmap, work vs after-hours, categories, organisations, SIMs, top contacts, transparent pattern hints, coverage line.
- Calls ledger with search, combinable filters, sort, grouping, saved filters, masked CSV export, call detail with lineage and actions.
- People, person profiles across numbers, organisations, VIP and check-in cadence.
- Categories (hierarchical), evidence-based suggestions, Smart Review, rules with preview, audit and undo.
- Follow-ups: missed-call chains with configurable callback window, tasks, snooze, private reminders, weekly digest (opt-in).
- Ask CallThread: local typed queries for the brief's example questions, with assumptions, definitions and coverage.
- Recordings: share/picker/folder import, SHA-256 duplicate detection, matching with confidence and review, Media3 player with speed, bookmarks, resume.
- Reports: week to financial year, comparisons, masked export, shareable summary without numbers.
- Encrypted backup and restore; separate wipes for ledger and recordings; fictional demo mode.
- Diagnostics screen with a live feature matrix.

Known gaps: not yet compiled or device-tested; no default-dialer mode; no transcription; no waveform (progress slider instead); no XLSX/PDF export (CSV only); recordings are not included in backups.
