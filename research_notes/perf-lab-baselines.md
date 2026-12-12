# Wupp 2.0 Performance Lab Baselines (A1.5)

Adjusted for a single-phone workflow:
1. **Your reference phone** — fill in model, Android version, RAM, and refresh rate below; compare every PR before/after on that same phone.
2. **CI emulator** (`pixel6Api34` Gradle Managed Device) — tracks relative regressions (> 20% slowdown) automatically via `.github/workflows/perf-nightly.yml`.
3. **Budget-phone diagnostics** — collected from real user Diagnostics reports (A1.8: per-screen jank, top 5 slow DB queries, dropped bridge events, Java + native/bitmap heap).

## Reference Devices

| Slot | Device | Android | RAM | Refresh | Notes |
|---|---|---|---|---|---|
| Primary phone | *(fill in)* | — | — | — | Primary before/after reference |
| CI emulator | Pixel 6 (`aosp-atd`) | API 34 | 4 GB | 60 Hz | Relative regression guard only |
| Budget user log | *(from user diagnostics)* | Android 12+ | 4 GB | 60 Hz | Real-world budget check |

## Part A1 Targets

| Metric | Target |
|---|---|
| Frame budget | 16.7 ms (60 Hz), 11.1 ms (90 Hz), 8.3 ms (120 Hz) |
| Cold start to usable list | < 1.2 s budget phone, < 600 ms flagship |
| Open cached chat, first content | < 100 ms |
| Warm reopen | < 75 ms |
| Pending bubble after Send | < 50 ms |
| Local search first results | < 150 ms |
| Scroll jank (missed frames) | < 1% |
| Position jumps on open / image load / new message | 0 |
| Lost critical events in stress replay | 0 |
| Heap during 1M-message stress | < 60% of max heap |

## Journey Measurements

| # | Journey | Primary Phone (Baseline) | Primary Phone (Current) | CI Emulator (Baseline) | CI Emulator (Current) |
|---|---|---|---|---|---|
| 1 | Cold start → chat list usable | — | — | — | — |
| 2 | Warm start | — | — | — | — |
| 3 | Scroll chat list 3 screens fast | — | — | — | — |
| 4 | Open chat (cached) | — | — | — | — |
| 5 | Open chat with 300 unread | — | — | — | — |
| 6 | Scroll up 500 mixed messages | — | — | — | — |
| 7 | Send 10 texts fast | — | — | — | — |
| 8 | Receive burst of 200 messages in open chat | — | — | — | — |
| 9 | 10,000-message history sync with chat open | — | — | — | — |
| 10 | Keyboard ↔ emoji ↔ sticker ↔ keyboard | — | — | — | — |
| 11 | Back gesture chat → home | — | — | — | — |
| 12 | Open photo, zoom, swipe away | — | — | — | — |
| 13 | Play 3 voice notes in a row while scrolling | — | — | — | — |
| 14 | Open status, tap through 10 | — | — | — | — |
