# Google Play Store Checklist — Man Utd FC (`com.manutd.tracker`)

This repo is already configured for **Android 16 (API 36)** (`compileSdk = 36`, `targetSdk = 36`), which Google Play requires for all new apps and updates submitted after **31 August 2026**.

---

## 1. Create Your Upload Keystore (on your own computer — never commit it!)
Run this once locally:
```bash
keytool -genkeypair -v \
  -keystore upload-key.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias upload
```
Back up `upload-key.jks` + passwords safely (Google Play App Signing holds the final app key; this is your upload key).

Base64-encode it (copy the single-line output):
- **macOS / Linux:** `base64 -w 0 upload-key.jks` (macOS: `base64 -i upload-key.jks | tr -d '\n'`)
- **Windows PowerShell:** `[Convert]::ToBase64String([IO.File]::ReadAllBytes("upload-key.jks"))`

## 2. Add 4 GitHub Actions Secrets
Open **GitHub repo → Settings → Secrets and variables → Actions → New repository secret**:
- `PLAY_KEYSTORE_BASE64` — single-line base64 of `upload-key.jks`
- `PLAY_KEYSTORE_PASSWORD` — keystore password
- `PLAY_KEY_ALIAS` — `upload` (or whatever alias you chose)
- `PLAY_KEY_PASSWORD` — key password

## 3. Build Your Signed `.aab`
1. Go to **GitHub repo → Actions → `Build Signed Play Store AAB` → Run workflow**.
2. Download the **`man-utd-tracker-play-aab`** artifact (`man-utd-tracker-release.aab`).
3. Upload `man-utd-tracker-release.aab` in **Google Play Console**.
*(Remember to increment `versionCode` in `app/build.gradle.kts` before every new Play upload!)*

## 4. Play Console Setup & Policy Checklist
- [ ] **Developer account:** One-time \$25 fee; verify identity.
- [ ] **Play App Signing:** Leave enabled (default/mandatory for new apps).
- [ ] **14-day closed test (personal accounts created after 13 Nov 2023):** Recruit **12+ opted-in testers** continuously for **14 consecutive days** on a Closed Testing track before applying for Production access.
- [ ] **Privacy Policy URL:** Public HTTPS page stating no personal data is collected/shared (optional network call only fetches public JSON feed & GitHub release metadata).
- [ ] **Data Safety form:** Declare **No data collected / No data shared** (verify no analytics SDKs added).
- [ ] **Content Rating (IARC):** Complete questionnaire (Everyone / Utility & Sports).
- [ ] **Store Listing Graphics:**
  - App icon: `512 × 512` PNG
  - Feature graphic: `1024 × 500` PNG/JPG
  - Phone screenshots: at least 2 (include Match Center, Fixtures, and home-screen widgets!)
- [ ] **Permissions check:** Uses only `INTERNET` and `RECEIVE_BOOT_COMPLETED` (no sensitive permissions or exact alarms!).
- [ ] **Important Trademark / IP Warning:** Official club names (`Manchester United`, rival names) and trademarked club crests (`crest_*.png`) are frequently rejected on Google Play under the **Impersonation / Intellectual Property** policy unless you hold a license. Consider replacing official crests with original minimalist geometric badges and clearly stating **"Unofficial fan-made app — not affiliated with Manchester United FC"** in the app title and description.
