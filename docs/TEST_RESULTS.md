# Test results

Honest status as of 19 Dec 2026. Nothing below is claimed beyond what was actually run.

| Suite | Where | Result |
|---|---|---|
| `:core` JUnit (48 tests: normalisation, dedup and idempotent re-import, provider type semantics, zero-duration ambiguity, dashboard reconciliation and drill-down equality, unified multi-number history, shared-number non-merge, work/after hours, periods incl. FY and time zones, callback chains, classifier precedence and preview, Ask answers vs direct queries for the brief's examples, recording matching, CSV import/export incl. formula-injection guard, backup encrypt/decrypt/tamper, 100k-event scale) | Local JVM, Kotlin 2.0.21 compiler bundled with Gradle 8.14.3, JUnit 4.13.2 | **48 passed, 0 failed** |
| `:app` unit tests (libphonenumber normaliser, 6 tests) | GitHub Actions run 2 | **6 passed** |
| `:core` tests on CI | GitHub Actions run 2 | **48 passed** |
| `:app` compile and debug APK | GitHub Actions run 2 | **Built**; APK permission check passed (no INTERNET) |
| Emulator UI tests | Not written yet | Skipped |
| Physical vivo X Fold5 | Not run | Skipped: see DEVICE_TEST_PLAN.md |

Scale test output: 100,000 events with 20,000 people: dashboard + per-contact stats + callback chains in about 700 ms on the JVM (2 cores).
