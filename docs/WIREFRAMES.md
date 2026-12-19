# Key screens (wireframes)

Cover screen ≈ 390 dp wide, single pane with bottom bar. Unfolded ≈ 840 dp, navigation rail with list-detail panes. Real screenshots will replace these after the first device build.

## Home (cover)

```
┌──────────────────────────────────┐
│ CallThread               [Sync]  │
│ Synced today at 1:42 PM · 8,214  │
│ (Today)(Yesterday)(Last 7)(30d)… │  period chips, persisted
│ 42 call events in last 30 days,  │
│ 6h 20m talk across 31 connected. │  one-line, reconciles to ledger
│ 9 missed; 5 chains, 4 called back│
│┌ Needs attention ───────────────┐│
││ (3) Missed awaiting callback  › ││
││ (2) Overdue follow-ups        › ││
││ (4) Contacts to classify      › ││
│└────────────────────────────────┘│
│┌Call events┐ ┌Talk time──┐       │
││ 42  +12%  │ │ 6h 20m    │       │  every tile drills to Calls
│└───────────┘ └───────────┘       │
│┌Connected──┐ ┌Missed─────┐       │
││ 31 avg 12m│ │ 9 · 33% of│       │
│└───────────┘ └───────────┘       │
│ Direction and outcomes  …        │
│ Talk time by day  ▁▃▅▂▇▁▄ (tap)  │
│ When you talk  [7×24 heatmap]    │
│ By category  ███████ Customer 41%│
│ Top contacts (Talk|Events|Missed)│
├──────────────────────────────────┤
│ ⌂ Home  ☏ Calls  ◎ People  ? ⋯   │
└──────────────────────────────────┘
```

## Calls (unfolded, list + detail)

```
┌───┬─────────────────────────┬──────────────────────────────┐
│ ⌂ │ Calls       [Sort][Saved]│ Anaya Rao                    │
│ ☏ │ 312 events · 41h · …     │ +91 98200 ·····              │
│ ◎ │ [Search name, number…]   │ ↙ Incoming · 18 Dec, 10:00 AM│
│ ? │ (Last 30)(Missed)(Conn.)…│ [Call back][Open contact]    │
│ ⋯ │ Thu, 18 Dec 2026   9·1h2m│ [Bookmark][Note][Follow-up]  │
│   │ ↙ Anaya Rao     10:00 25m│ Details                      │
│   │ ↗ Meera Iyer    11:20  4m│  Duration 25m                │
│   │ ↙ +91 98200…    12:05  – │  Category Existing customer  │
│   │ Wed, 17 Dec 2026  …      │   Your rule: Company is …    │
│   │ …                        │  Source  Android call log ·  │
│   │                          │   row 48211 · imported …     │
│   │                          │ Callback / Notes / Recordings│
│   │                          │ History with Anaya (timeline)│
└───┴─────────────────────────┴──────────────────────────────┘
```

## Person profile (cover)

```
┌──────────────────────────────────┐
│ ← Anaya Rao            ★ VIP     │
│   Logistics Head · Northwind     │
│ [Call][Open contact][Note]       │
│ [Follow-up][Check in every 14d]  │
│ Classification: Existing customer│
│  Your rule · Company is Northwind│
│ Numbers: Mobile +91…, Work +91…  │
│ Activity (Week|Month|Quarter|All)│
│  Events 18  Talk 3h 2m  Missed 1 │
│  You initiated 44%               │
│ Cadence ▂▃▅▃▆▄▇▅▆▃▅▆ (12 months)  │
│ Unanswered · Notes · Recordings  │
│ Timeline (all numbers, unified)  │
└──────────────────────────────────┘
```

## Ask

```
┌──────────────────────────────────┐
│ Ask CallThread          [Clear]  │
│        ┌───────────────────────┐ │
│        │Who called at least 3× │ │
│        │yesterday and is still │ │
│        │awaiting a response?   │ │
│        └───────────────────────┘ │
│┌ 1 awaiting a response after 3+ ┐│
││ Period: Yesterday              ││
││ How it's counted: missed/rej…  ││
││ Coverage: 8,214 events from …  ││
││ Caller      Attempts  Last  …  ││
││ Ravi S.     3         09:20 …  ││
││ [Open 3 calls in ledger][Share]││
│└────────────────────────────────┘│
│ [Ask about your calls    ] [Ask] │
└──────────────────────────────────┘
```

## Recording player

```
┌──────────────────────────────────┐
│ ← Call with Anaya_20261218…m4a   │
│ ━━━━━━━━━●──────────────  8:12   │
│ 3:05                     -5:07   │
│   −10s        ( ❚❚ )       +10s  │
│ (0.75×)(1×)(1.25×)(1.5×)(2×)     │
│ Bookmarks          [+ Bookmark]  │
│  02:14 Pricing discussed      ✕  │
│ Linked call: Anaya · 18 Dec 10:00│
│  Linked automatically · 96%      │
│  • File-name time 1s from start  │
│  • Number in file name matches   │
│ [Confirm][Unlink]                │
└──────────────────────────────────┘
```
