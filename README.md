# Man Utd FC

Native **Jetpack Compose** Manchester United companion app & customizable **Old Trafford frosted-glass home-screen widget suite** for the **2026–27** season — all times in **IST (`Asia/Kolkata`)**.

Installs **side-by-side** with `Barcelona 2` (`applicationId: com.manutd.tracker`, deep-link scheme `manutd://match?id=<id>`).

## Download APK
Grab the latest APK from [GitHub Releases](https://github.com/raghulgit001/man-utd-tracker/releases/tag/latest) (`man-utd-tracker.apk`).

## Features
- **3 Customizable Old Trafford Frosted-Glass Widgets** (`2×2` Season Hub, `4×2` Match Card, `4×1` Compact Bar):
  - Moody **Old Trafford night stadium graphics** blended behind adjustable translucent glass (`20%–85%` opacity + 4 tints incl. `Red Devils`)
  - **Smaller Man Utd crest** tucked cleanly in the **top-right corner** of the `2×2` Season Hub
  - **Dynamic Champions League status:** displays **`#20 · 8 pts`** during the League Phase, automatically switching to knockout stage (`PLAYOFF`, `R16`, `QF`, `SF`, etc.) once the table phase ends in `data/live_feed.json`
  - **FA Cup & EFL Cup status:** `FA Cup R3 @ Chelsea (10 Jan)` & `EFL Cup Out R3 (2–3 vs BHA)`
  - **Clickable Left→Right Scrolling News & Transfer Ticker** (`ViewFlipper` slide animation) — tapping any headline or transfer update opens its **exact source page** in your browser
  - **24-hour post-match result hold** anchored to actual `finishedAtMillis` (right now holding **Man Utd 2–0 Nottingham Forest** from 27 Dec before rolling over to **Sunderland**!)
- **Native Jetpack Compose App:** Match Center (lineups on pitch, player modal, filtered commentary, stats + momentum + xG shot map, H2H, India broadcast info, fan poll), Fixtures (+ Add to Calendar), Premier League & UCL Tables + Squad, and live **Widgets Lab**.
- **32 official transparent PNG club crests** bundled offline in `res/drawable-xxhdpi/`.

## Data Notes
- Verified snapshot as of **28 Dec 2026** (Premier League 17th, 14 pts; UCL 20th, 8 pts; Coach: **Mauricio Pochettino**).
- Player ratings, momentum wave, xG shot locations, and play-by-play text are illustrative where not published in open summaries.
- Updating `data/live_feed.json` on `main` allows refreshing fixtures/results/cup stages/news live via **Widgets → Sync Feed**.
