<div align="center">
  <img src="assets/logo.png" alt="Trade Craft Tracker Logo" width="120" height="120" />
  <h1>Trade Craft Tracker</h1>
  <p><strong>100% Offline Trading Discipline &amp; Performance Journal for Android, Windows &amp; Linux</strong></p>
  <p>
    <a href="https://iaryansingh9.github.io/TradeCraftTracker/"><strong>🌐 Live Website &amp; Download Page</strong></a> •
    <a href="https://iaryansingh9.github.io/TradeCraftTracker/app.html"><strong>🚀 Launch Browser App</strong></a> •
    <a href="https://github.com/iaryansingh9/TradeCraftTracker/releases"><strong>📦 GitHub Releases</strong></a>
  </p>
  <p>No internet required • No accounts or login • No ads • No subscriptions • Native Excel (.xlsx) &amp; JSON backups</p>
</div>

---

## Features

- **100% Offline & Private** — Runs completely on-device across **Android**, **Windows**, and **Linux** (the Android APK declares zero `INTERNET` permission).
- **Customizable Trading Rules & Full-Screen Breach Alerts** — Switch between **Custom Rules** and **Manual Only** mode. Configure:
  - Max Trades / Day
  - Max Losses / Day (Stop-Loss count & buffer alerts)
  - Target Wins / Day
  - Max Daily Loss (USD) and Daily Profit Target (USD)
  - Max Stake / Trade (USD) with live stake warning
  - **Multiple Written Rules**: Type & save your own personal checklist rules (shown on the main banner and alerts)
  - **Full-Screen Breach & Overtrade Warning Overlay**: Pops up across the entire screen whenever a loss limit, win target, max trades, or stake rule is reached/breached, with customizable Hinglish/English warning headlines & messages
  - **Warn Only** vs **Strict Lock** enforcement
- **Exact Live Clock + Manual Time & Session Tagging** — Live ticking clock captures the exact timestamp when you log a trade, or toggle to **Manual** mode to backdate trades. Automatically tags each trade as `Morning`, `Afternoon`, `Evening`, or `Night`.
- **Prominent Capital Control ("Set Capital")** — Quick-tap capital presets (`$50`, `$100`, `$200`, `$500`, `$1000`) or custom starting capital with instant recalculation across KPIs and balance curves.
- **Dark Mode & Light Mode** — Instant theme switch persisted locally and synced with Android's status/navigation bars.
- **Exact P/L Math & Analytics** — 4-decimal internal P/L precision (`+(amount * payout/100)` on win, `-amount` on loss), live break-even win rate %, OTC vs Real market comparison, and interactive inline SVG balance curve.
- **Direct Excel (`.xlsx`), CSV & JSON Export** —
  - **Export Excel (`.xlsx`)**: Generates a native multi-sheet OpenXML workbook (`Trades` + `Summary` sheets) compatible with Microsoft Excel and Google Sheets.
  - **Export CSV (`.csv`)**: Spreadsheet export with Date, Time, Session, Pair, Market, Payout, Amount, Result, P/L, Balance, and Note.
  - **Save / Load Backup (`.json`)**: Full state export & restore (backward-compatible with legacy JSON backups).

---

## Screenshots

### Desktop (Windows & Linux) — Dark & Light Mode
<p float="left">
  <img src="screenshots/desktop-dark.png" width="49%" alt="Desktop Dark Mode" />
  <img src="screenshots/desktop-light.png" width="49%" alt="Desktop Light Mode" />
</p>

### Custom Rules & Full-Screen Breach Warning Overlay
<p float="left">
  <img src="screenshots/rules-modal.png" width="49%" alt="Customize Trading Rules Modal" />
  <img src="screenshots/breach-alert.png" width="49%" alt="Full-Screen Rule Breach Warning" />
</p>

### Android Mobile — Dark, Analytics & Light Mode
<p float="left">
  <img src="screenshots/mobile-dark.png" width="31%" alt="Mobile Dark Mode" />
  <img src="screenshots/mobile-dark-analytics.png" width="31%" alt="Mobile Analytics and History" />
  <img src="screenshots/mobile-light.png" width="31%" alt="Mobile Light Mode" />
</p>

---

## Downloads & Installation

Download pre-built installers from the **[Releases page](https://github.com/iaryansingh9/TradeCraftTracker/releases)** or directly from [`dist/`](dist):

| Platform | File | How to Run |
| --- | --- | --- |
| **Android (7.0+)** | [`TradeCraftTracker-android-debug.apk`](https://github.com/iaryansingh9/TradeCraftTracker/raw/main/dist/TradeCraftTracker-android-debug.apk) | Copy APK to your phone and tap **Install** (allow "Install unknown apps" if prompted). |
| **Windows (64-bit)** | [`TradeCraftTracker-windows-amd64.exe`](https://github.com/iaryansingh9/TradeCraftTracker/raw/main/dist/TradeCraftTracker-windows-amd64.exe) | Double-click `TradeCraftTracker-windows-amd64.exe` — launches a standalone offline desktop window (saves data in `%APPDATA%\TradeCraftTracker\state.json`). |
| **Linux (64-bit)** | [`TradeCraftTracker-linux-amd64`](https://github.com/iaryansingh9/TradeCraftTracker/raw/main/dist/TradeCraftTracker-linux-amd64) | Run `chmod +x TradeCraftTracker-linux-amd64 && ./TradeCraftTracker-linux-amd64` (saves data in `~/.config/TradeCraftTracker/state.json`). |
| **Any Browser (Offline)** | [`TradeCraftTracker.html`](https://github.com/iaryansingh9/TradeCraftTracker/raw/main/desktop/TradeCraftTracker.html) | Open directly in Chrome, Edge, Firefox, or Safari on any OS. |

---

## Repository Structure

```text
TradeCraftTracker/
├── web/
│   └── index.html                     # Single-file offline responsive web app (source of truth)
├── android/                           # Native Kotlin + WebView Android Gradle project
│   └── app/src/main/
│       ├── AndroidManifest.xml        # Zero INTERNET permission
│       ├── java/com/tradecraft/tracker/MainActivity.kt
│       └── assets/index.html
├── desktop/                           # Cross-platform Go desktop launcher (Windows & Linux)
│   ├── main.go                        # Embedded UI, 127.0.0.1 offline server, atomic disk persistence
│   ├── main_test.go
│   ├── build.sh                       # Cross-compiles Windows .exe & Linux binary
│   └── TradeCraftTracker.html         # Standalone HTML copy
├── assets/
│   ├── logo.svg
│   └── logo.png
├── screenshots/                       # Verified mobile & desktop UI captures
└── dist/                              # Ready-to-run APK, Windows .exe, and Linux executable
```

---

## Building From Source

### 1. Android APK
Requirements: JDK 17+, Android SDK (API 35), Gradle 8.8+.
```bash
cp web/index.html android/app/src/main/assets/index.html
cd android
gradle assembleDebug
# Output: android/app/build/outputs/apk/debug/app-debug.apk
```

### 2. Windows & Linux Desktop Executables
Requirements: Go 1.24+.
```bash
./desktop/build.sh
# Outputs:
#   dist/TradeCraftTracker-windows-amd64.exe
#   dist/TradeCraftTracker-linux-amd64
```

---

## Author & Official Links

- **Developer / Author:** **Aryan Craft** (`@iaryansingh9`)
- **Author GitHub Profile:** https://github.com/iaryansingh9
- **Official Website:** https://iaryansingh9.github.io/TradeCraftTracker/
- **GitHub Repository:** https://github.com/iaryansingh9/TradeCraftTracker
- **Latest Releases:** https://github.com/iaryansingh9/TradeCraftTracker/releases
- **License:** MIT License

