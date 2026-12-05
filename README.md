# Android Automation App

A modern, offline-first Android automation app built with Kotlin, Jetpack Compose, Room, and MapLibre Native, featuring an AI Automation Builder powered by Google Gemini.

---

## Key Features

1. **AI Automation Builder ("Create with AI")**:
   - Describe what you want in plain words: *"When I reach college, remind me to call Mom."*
   - Google Gemini parses the request into a structured, validated proposal (**WHEN → ONLY IF → THEN**).
   - Review, adjust the location on a map or pick contacts, revise with AI, and confirm before saving.
   - **Offline Execution**: Once created and saved locally, automations run 100% offline. Zero AI or network requests are made when automations trigger.

2. **Practical Notifications & Safe Calling**:
   - Notifications support interactive action buttons (e.g. *"Call Mom"*).
   - Tapping *"Call Mom"* opens the Android phone/dialer app with the contact's number pre-dialed (`Intent.ACTION_DIAL`).
   - The user confirms and places the call manually in the dialer app (no dangerous automatic calling permissions or unexpected calls).

3. **5-Step Manual Wizard**:
   - Guided creation flow:
     1. Choose When (Location, Time, Wi-Fi, Bluetooth, Battery, Phone State)
     2. Configure Details (MapLibre map with search & radius presets, exact schedules, connection states)
     3. What To Do (Sound Mode: Silent/Vibrate/Ring, Notifications with buttons, Delays)
     4. Conditions (Days of week, Time window, Charging, Wi-Fi) with strict AND evaluation
     5. Review & Save (Plain-English review card, editable name, collapsible cooldown settings)

4. **Reliability & Local Storage**:
   - SQLite/Room Database with version migration support.
   - Independent cooldowns, false-trigger prevention, and support for multiple independent automations at the same location.
   - Reboot recovery for both geofences and alarms.

---

## Local Development & Gemini API Key Setup

### 1. Configure the Gemini API Key
For local development, add your Gemini API key to the `local.properties` file in the root of the project:

```properties
GEMINI_API_KEY=your_actual_gemini_api_key_here
GEMINI_MODEL=gemini-3.8-flash
```

`local.properties` is already listed in `.gitignore` and is **never** committed to version control.

Gradle injects this key into `BuildConfig.GEMINI_API_KEY` at build time. If no key is set, the app will run normally for manual automations, and prompt you to add the key if you try to generate an automation with AI.

> [!WARNING]
> **Security Notice for Production / Distributed Apps**:  
> Any API key embedded directly in an Android client APK can be extracted by decompilation or reverse-engineering, even when injected via `local.properties` or `BuildConfig`.  
> For production distribution, route AI requests through a trusted backend server that holds the API key securely and performs user authentication and rate limiting.

### 2. Building and Running

**Run Unit Tests**:
```bash
cmd.exe /c "set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr&& gradlew.bat testDebugUnitTest"
```

**Build Debug APK**:
```bash
cmd.exe /c "set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr&& gradlew.bat assembleDebug"
```

The compiled APK will be located at:
`app/build/outputs/apk/debug/app-debug.apk`
