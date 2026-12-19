# Installing and using CallThread on the vivo X Fold5

Supported: Android 8.0 (API 26) to Android 16 (API 36). Built for the vivo X Fold5; works on other Android phones, with OEM differences noted in Diagnostics.

## 1. Get the APK

From the GitHub Actions run of your private repository: Actions › latest *Build CallThread APK* › Artifacts › `CallThread-apk-N` (unzip; use `CallThread-N.apk` if signed, otherwise `CallThread-N-debug.apk`). Debug and release builds have different package names (`com.callthread.app.debug` and `com.callthread.app`) and can live side by side.

## 2. Install with ADB (same method as RupeeThread)

Play Protect may block installing from a file manager. On the phone: Settings › About phone › tap *Software version* 7 times › back › System › Developer options › *USB debugging* on. On the laptop:

```bash
adb devices                       # accept the prompt on the phone
adb install -r CallThread-N-debug.apk
```

`-r` updates in place and keeps your data, as long as the same signing key is used. Switching from debug to release (or changing key) needs uninstalling first, which deletes CallThread's data: make an encrypted backup before.

## 3. First run and permissions

1. Open CallThread. Nothing is requested until you choose it.
2. *Allow call history access*. If no dialog appears or it is refused at once: Settings › Apps › CallThread › ⋮ (top right) › **Allow restricted settings** › confirm › Permissions › Call logs › Allow. Then return and tap again.
3. *Allow contacts access* (optional but recommended).
4. Enter your organisation name (e.g. Softlink) so colleagues are suggested as Internal.
5. Choose how far back to import, then *Build my ledger*.
6. Optional: Settings › Apps › CallThread › Battery › *Unrestricted* (or vivo's *Allow background activity*) so hourly background sync is not delayed. Without it, CallThread still syncs every time you open it.

CallThread does not become your phone app and asks for no dialer role. Your vivo phone app, its call recording, and your call log are unchanged.

## 4. Importing existing call recordings

CallThread organises recordings your phone app already made; it does not record calls.

- **Share** (most reliable): in vivo's phone app or File Manager, open a recording (or select several) › Share › *Add to CallThread recordings*. Shared files are copied into CallThread's private storage because shared access is temporary.
- **Pick files**: More › Recordings › *Add files*.
- **Folder**: More › Recordings › *Choose folder* and pick the folder where vivo saves call recordings, if the picker shows it (often Internal storage › Recordings, possibly a *Call* subfolder). Then *Rescan* any time. If the folder is not visible, vivo is keeping it private; use Share instead.

Matching: a file is linked automatically only when its name has a timestamp within the tolerance (Settings, default 2 min), the number or name in the file name agrees, and no other call is close. Everything else waits in Smart Review with its reasons. *Remove from CallThread* never deletes the original; *Delete original file* asks twice.

## 5. Daily use

- Home shows the selected period (persisted). Tap any number to see the calls behind it.
- Calls: search and combine filters; Saved › save a filter or export the shown calls (numbers masked by default).
- Follow-ups: callbacks awaiting, tasks, reminders (opt-in; lock-screen text is private).
- Smart Review: classify uncertain contacts, create rules, match recordings, resolve possible duplicates. Undo is always available.
- Ask: type a question or tap an example.

## 6. Backup and restore

More › Backup and restore › passphrase (10+ characters) › choose a location (e.g. Google Drive folder or USB). The file is encrypted before it leaves CallThread; the backup is read back and verified. Restore on any phone with the same passphrase: it replaces CallThread's data in one step. Audio files are not inside the backup; keep them in their original folder or back them up separately. The passphrase cannot be recovered.

## 7. Troubleshooting

| Symptom | Fix |
|---|---|
| Permission refused without a dialog | *Allow restricted settings* (section 3). |
| Ledger empty after allowing | More › Diagnostics: check row count. If 0, Android exposes no history to apps on this build; import a CSV export instead. |
| New calls appear late | Open the app (it syncs on open), or set battery to Unrestricted. |
| "Permission revoked" banner | You or Android removed access. Reading stopped; your ledger is kept. Re-allow in Data sources. |
| Recording shows *missing* | The original moved or access was revoked. Re-share it, or choose the folder again. |
| Locked out (no screen lock set) | On the lock screen tap *No screen lock on this phone?* to turn the app lock off. |

## 8. Known limitations

- Only history Android still keeps can be imported; deleted calls cannot be recovered. CallThread archives what it has seen from now on.
- Rejected/blocked, SIM, video and missed-reason fields appear only if vivo's dialer writes them.
- WhatsApp/Teams/Signal calls are not in the call log; add them by file or by hand.
- No default-dialer mode, no transcription, no waveform, CSV-only export in this version.
- First build has not yet been compiled or run on a device (see TEST_RESULTS.md).
