# Manual device test plan (vivo X Fold5)

Mark each: Pass / Fail / Skipped, with notes. Use real data only on your own phone; do not share screenshots that show other people's numbers.

## A. Install, permissions, revocation
1. ADB install debug APK; app opens to onboarding; no permission prompt before tapping a button.
2. Allow Call logs (use Allow restricted settings if needed). Record whether the dialog appeared.
3. Deny Contacts first, continue: ledger shows numbers only; then allow in Data sources: names appear after sync.
4. Revoke Call logs in Android settings while the app is in background; reopen: banner says reading stopped; existing ledger still visible; no crash.
5. Reboot phone; open app: locked; unlock with fingerprint; data intact.

## B. Sync correctness
6. Diagnostics row count vs vivo call history count for a recent day: equal for that day.
7. Make an outgoing call to a known contact (talk ≥ 10 s): appears within seconds with correct duration.
8. Place an outgoing call and cancel before answer: shows 0 s, *connection unclear*, not counted in talk time.
9. Receive a call and reject it: shows Rejected if vivo writes type 5, otherwise as reported (note which).
10. Receive and miss a call twice from one number, then call back and talk: Follow-ups shows one chain of 2 attempts, resolved (inferred), linked to the callback.
11. Delete one call from vivo's call history: after sync CallThread keeps it, marked *no longer in system log*.
12. Two calls to the same number one minute apart: two separate rows.
13. Same contact with two numbers: one person, both numbers' calls in one timeline.
14. Dual SIM: calls show different accounts; name them in Settings; labels apply.
15. Private/withheld caller (if possible): shown as Private number; no Call back button.

## C. Dashboard, ledger, Ask reconciliation
16. Home Talk time for Today equals the sum of connected durations in Calls filtered to Today.
17. Tap Missed tile: list count equals tile number.
18. Ask "How many times did I speak to <name> this month, and for how long?" equals person profile This month figures.
19. Ask "Who called at least three times yesterday and is still awaiting a response?" agrees with Follow-ups.
20. Custom date range: chosen dates inclusive.

## D. Classification and review
21. Set Organisation = Softlink in Settings: Softlink contacts become Internal.
22. Create rule Company contains "X" → Customer: preview lists the people; save; categories change; Undo restores.
23. Manually set a person's category, then add a conflicting rule: manual choice unchanged.

## E. Recordings
24. Share one vivo recording to CallThread: imported; if the file name has number/time, linked automatically; else in Smart Review.
25. Share the same file again: reported as duplicate.
26. Choose recordings folder (if visible): rescan imports new files only.
27. Play: no audio starts until Play; speed 1.5×; bookmark; leave and return: resumes position; unplug headphones: playback pauses.
28. Remove from CallThread: original file still in vivo's folder.

## F. Fold, display, accessibility
29. Cover screen: bottom bar; all controls reachable one-handed.
30. Unfold with Calls open: list and detail side by side; selection kept; fold back: same screen.
31. Rotate on Home: period and scroll kept.
32. Dark and light themes; largest font size; TalkBack reads tiles and chart summaries.
33. Recents: content hidden (FLAG_SECURE on).

## G. Backup, export, wipe
34. Create backup; restore with wrong passphrase: refused, nothing changed; restore with right one: identical counts.
35. Export filtered calls: CSV opens in Sheets; numbers masked; notes absent unless ticked.
36. Wipe recordings: originals untouched. Wipe ledger: re-sync imports again.
37. Demo mode on: only "(demo)" data; off: only real data.

## H. Background and battery
38. Leave phone idle 3+ hours with battery optimisation on: note whether background sync ran (Data sources › last sync).
39. Repeat with Unrestricted battery.
