# Sense Launcher

**Sense Launcher** is a privacy-first, intelligent Android launcher built with **Kotlin, Jetpack Compose, Material 3, Room, and DataStore**. It learns your routines entirely on-device—no cloud, no tracking, no analytics—and surfaces the right apps before you go looking for them.

## Key Features

### 🧠 On-Device Learning Engine (`PredictionEngine`)
Every launch is scored across multiple local signals:
- **Time-of-day affinity** (circular 24-hour Gaussian kernel so 11 PM and 12 AM stay close)
- **Day-of-week & weekend patterns**
- **Sequence learning** (bigram Markov model: learns what you usually open *after* a given app, e.g., *Spotify → Maps*)
- **Hardware context** (headphones connected, charging state, Wi-Fi vs cellular)
- **Exponential recency decay** (configurable 14-day half-life so new habits take over naturally while long-term routines persist)
- **Implicit feedback loop** (boosts apps you tap from suggestions; gently dials back ignored ones)
- **Day-1 Bootstrapping** (optional `UsageStatsManager` import of the last 21 days so predictions feel smart immediately)

### ✨ Explainable & Transparent
- Long-press any app to see **why** Sense suggested it with a confidence score and human-readable reasons (e.g., *"Often opened after Spotify"*, *"Frequently used around 8 PM"*, *"Headphones connected"*).
- Dedicated **Insights & Settings** screen shows total launches tracked, peak hour, top learned sequences, learning toggles, hidden apps, and a one-tap **Reset All Learned Data** button.

### 🔍 Smart Search & Drawer
- Fuzzy, prefix, word-prefix, and acronym matching (e.g., `gm` matches *Google Maps*)
- Search results are **re-ranked by your learned usage probability**
- Built-in inline **math evaluator** (`24*7` → `= 168`) and web search fallback
- Auto-detected category filter chips (*Social, Media, Work, Finance, Shopping, Tools, Games*)
- Swipe up from the Home screen to open the App Drawer

### 🎨 Clean Wallpaper-Aware UI
- Transparent dark glassmorphic cards that let your system wallpaper shine through
- Edge-to-edge layout with live context pills (*Audio ready*, *Charging*, *Wi-Fi*)
- Customizable Favorites Dock (auto-populated with your top learned apps until you pin your own)

## Project Structure

```
SenseLauncher/
├── app/src/main/java/com/senselauncher/
│   ├── MainActivity.kt                  # Edge-to-edge host + transitions
│   ├── SenseLauncherApp.kt              # App container / manual DI
│   ├── data/
│   │   ├── apps/                        # AppRepository, AppInfo, PackageChangeReceiver
│   │   ├── db/                          # Room Entities, UsageDao, SenseDatabase
│   │   └── prefs/                       # DataStore UserPreferencesRepository
│   ├── intelligence/
│   │   ├── ContextSignalProvider.kt     # Battery, network, audio output signals
│   │   ├── PredictionEngine.kt          # Multi-signal ranking + explainability
│   │   ├── SmartSearch.kt               # Acronym/fuzzy search + math evaluator
│   │   ├── UsageStatsBootstrapper.kt    # Optional 21-day UsageStatsManager import
│   │   └── UsageTracker.kt              # Local event, transition & feedback recorder
│   └── ui/
│       ├── LauncherViewModel.kt         # Reactive state orchestration
│       ├── components/                  # AppIconView, AppContextSheet
│       ├── screens/                     # HomeScreen, AppDrawerScreen, InsightsScreen
│       └── theme/                       # Material 3 dark glass theme
└── app/src/test/java/com/senselauncher/
    └── PredictionEngineTest.kt          # Unit tests for scoring & SmartSearch
```

## How to Build & Install

### Option 1: Android Studio (Recommended)
1. Open `C:\Users\HGGH\.gemini\antigravity\scratch\SenseLauncher` in **Android Studio** (Ladybug or newer).
2. Let Gradle sync (downloads AGP, Kotlin, Compose, Room, DataStore).
3. Connect your Android device (Android 8.0 / API 26+) with USB debugging enabled.
4. Click **Run** (`Shift+F10`).

### Option 2: Command Line (after installing Android CLI / SDK + JDK 17)
```powershell
gradle testDebugUnitTest
gradle assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

### First Launch Setup
1. Open **Insights** (top-right chart icon on the Home screen).
2. Tap **Default Home Launcher** and select **Sense Launcher**.
3. (Optional) Tap **Usage Access History** to import your last 21 days of app launches locally for instant Day-1 predictions.
