# Chessux — Google Play Store & Production Launch Checklist (Horizon 6.2)

This guide contains every final Play Console, Cloudflare Pages, signing, and Data Safety step needed to publish **Chessux** to Google Play with live **Google Play Billing (Google Pay)** and **Grand Strategist AI**.

---

## 1. Before First Play Console Upload: Finalize Package Name & Signing

> **CRITICAL:** Google Play permanently locks an app's `applicationId` on the first upload. Decide before uploading whether to keep `com.example.chessx` or switch `applicationId` in `app/build.gradle.kts` to `com.chessux.app` (and match `GOOGLE_PLAY_PACKAGE_NAME` in Cloudflare Secrets).

### Generate Upload Keystore (Keep Offline & Backed Up — Never Commit to Git)
```powershell
keytool -genkeypair -v -keystore chessux-upload.jks `
  -keyalg RSA -keysize 2048 -validity 10000 -alias chessux-upload
```

### Build Signed Android App Bundle (`.aab`)
Enroll in **Play App Signing** in Google Play Console, configure `signingConfigs.release` via `local.properties` (never hardcoded in git), and build:
```powershell
$env:JAVA_HOME="E:\AI\Android Studio\jbr"
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:bundleRelease
```
- Output bundle: `app\build\outputs\bundle\release\app-release.aab`
- Verify 16 KB page-size alignment on debug APK:
  ```powershell
  & "E:\AI\AS\build-tools\36.0.0\zipalign.exe" -c -P 16 -v 4 "app\build\outputs\apk\debug\app-debug.apk"
  ```
  Must print **`Verification successful`**.
- Bundled Stockfish 19 binary (`lib/arm64-v8a/libstockfish.so`) is built with NDK r27c and `-Wl,-z,max-page-size=16384`.

---

## 2. Google Play Console — Subscriptions (Google Pay)

Navigate to **Play Console → Monetize → Products → Subscriptions** and create two products with exact IDs matching `Entitlements.kt` and `billingPlan.ts`:

| Product ID | Base Plan ID | Billing Period | Base Price (USD) | Regional Pricing (PPP) | Optional Free Trial |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `chessux_pro_monthly` | `monthly-base` | 1 Month | `$4.99` | Enable Play Console PPP | None (or 7-day offer) |
| `chessux_pro_yearly` | `yearly-base` | 1 Year | `$34.99` (~`$2.92/mo`, save 42%) | Enable Play Console PPP | Optional 7-day free trial |

### Configure RTDN (Real-Time Developer Notifications)
1. In Google Cloud Console, create a Pub/Sub topic `chessux-play-rtdn` and grant `google-play-developer-notifications@system.gserviceaccount.com` the **Pub/Sub Publisher** role.
2. Create a **Push Subscription** pointing to:
   ```text
   https://chessux.com/api/billing/google-play/rtdn?token=<YOUR_GOOGLE_PLAY_RTDN_TOKEN>
   ```
3. Paste the full topic path (`projects/<project-id>/topics/chessux-play-rtdn`) into **Play Console → Monetization setup → Real-time developer notifications** and click **Send test notification**.
4. Verify `webhookEvents24h` increments on `https://chessux.com/api/health`.

---

## 3. Cloudflare Pages Production Secrets (`chessux` Project)

Go to **Cloudflare Dashboard → Workers & Pages → `chessux` → Settings → Variables and Secrets (Production)** and add:

| Secret Name | Purpose | Recommended Value |
| :--- | :--- | :--- |
| `GEMINI_API_KEY` | Live Gemini coaching for `/api/coach/*` | Your Google AI Studio / Vertex API key |
| `GEMINI_MODEL` *(optional)* | Gemini model ID | `gemini-2.5-flash` (default) |
| `AI_DAILY_SPEND_CAP_MICROUSD` | Global 24h AI spend circuit breaker | `5000000` (`$5.00/day`; set `0` as emergency kill switch) |
| `GOOGLE_PLAY_PACKAGE_NAME` | Play Developer API package lookup | `com.chessux.app` (or `com.example.chessx`) |
| `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` | Service account JSON granted *View financial data & Manage orders* in Play Console | Minified JSON string |
| `GOOGLE_PLAY_RTDN_TOKEN` | Shared secret authenticating Pub/Sub RTDN pushes | 32+ char random hex string |

> **Zero-Error Spend Protection:** If global 24h AI spend in D1 `ai_usage_ledger` reaches `AI_DAILY_SPEND_CAP_MICROUSD`, `/api/coach/*` trips its circuit breaker and automatically serves deterministic Stockfish-grounded responses at `$0` cost — users never see an error page.

---

## 4. Production Health & Observability Endpoint

Check live backend status anytime (zero PII / zero secrets exposed):
- **URL:** `https://chessux.com/api/health`
- **Monitors:**
  - `d1.connected` & `d1.latencyMs`
  - `ai.dailySpendMicroUsd`, `ai.dailyCapMicroUsd`, `ai.utilizationPct`, `ai.circuitOpen` (`ok` / `warning` >= 80% / `tripped` >= 100%)
  - `billing.playVerifyConfigured`, `billing.rtdnConfigured`, `billing.webhookEvents24h`

---

## 5. Google Play Console — Data Safety & Legal URLs

All 3 mandatory Google Play URLs are already live and verified on `https://chessux.com`:
- **Privacy Policy URL:** `https://chessux.com/privacy`
- **Terms of Service URL:** `https://chessux.com/terms`
- **Account & Data Deletion URL:** `https://chessux.com/delete-account` (backed by authenticated `DELETE /api/account` wiping all 12 D1 tables + local storage)

### Data Safety Form Answers
- **Does your app collect or share user data?** **Yes** (only when user signs in with Google or uses Cloud Sync / AI Coach).
- **Is all user data encrypted in transit?** **Yes** (HTTPS/TLS everywhere).
- **Do you provide a way for users to request that their data is deleted?** **Yes** → `https://chessux.com/delete-account`.
- **Data types collected (App functionality & Account management only — NEVER sold, NEVER shared with ad brokers):**
  - *Personal info:* Name, Email address, User IDs (Google OAuth `sub`) — Optional sign-in.
  - *App activity:* Chess puzzle history, Sprint scores, Training Plans, Chess DNA snapshots, AI Coach prompts (non-personal board FENs).
  - *Financial info:* Purchase history (Google Play subscription status & hashed purchase token; card/Google Pay details stay 100% inside Google Play).
- **Local-only processing:** Stockfish 19 game analysis and ONNX Screenshot-to-FEN scanning run 100% on-device; chessboard screenshots are never uploaded.

---

## 6. Store Listing & Screenshot Shot List

- **App Name:** `Chessux — Chess Review & Tactics`
- **Short Description (<= 80 chars):** `Stockfish 19 game review, free unlimited Puzzle Sprint & AI Chess Coach.`
- **Screenshot Set (capture on 1080×2400 Android phone + 7"/10" tablet):**
  1. **Game Review (Dark Obsidian/Brass):** Move classification (`Brave !!`), Eval bar, and locked-height Commander Coach bubble.
  2. **Free Unlimited Puzzle Sprint:** 3-Min Blitz timer, live streak, 3-strike HUD.
  3. **Strategic Fingerprint (Chess DNA):** 8-axis radar + top 3 leaks.
  4. **Adaptive 7-Day Training Plan:** Daily time blocks + FSRS mistake cards.
  5. **Grand Strategist AI Coach:** Stockfish-grounded plan with clickable verified SAN move chips.
  6. **Light Parchment (`03c`) & Frosted Glass (`06`) Themes:** Showcase instant theme switching & zero clutter.

---

## 7. Automated Regression Commands

### Web (`e:\CHESSX\web`)
```powershell
npx tsc -b
npm run lint
npm test
$env:VITE_BASE_PATH="/"; npm run build
npm run check:bundle
npm run test:e2e
```

### Android (`e:\CHESSX`)
```powershell
$env:JAVA_HOME="E:\AI\Android Studio\jbr"
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:bundleRelease
```
