# Alarm++

Alarm++ is a native Android alarm app built with Kotlin and Jetpack Compose. It supports both standard clock alarms and dynamic prayer-time indexed alarms, paired with offline caching, headphone-only audio routing, custom alarm sounds, and an optional wake-up pattern lock.

## Features

### Alarms & Scheduling
- **Regular & prayer-time alarms** — Schedule fixed-time alarms with a looping wheel time picker, or anchor alarms to **Fajr**, **Sunrise**, **Dhuhr**, **Asr**, **Maghrib**, or **Isha**.
- **Flexible offsets** — Set offsets from **−180 to +180 minutes** relative to the selected prayer time with quick preset chips (`−60`, `−45`, `−30`, `−15`, `0`, `+15`).
- **Exact scheduling** — Uses `AlarmManager.setAlarmClock()` to fire reliably even in Doze mode, and surfaces an inline settings shortcut if exact alarm permission is disabled on Android 12+.
- **Repeat & countdown** — Configure one-time, daily, or custom day-of-week repeats, view a live countdown card to the next active alarm, and undo deleted alarms via snackbar.
- **Per-alarm snooze & vibration** — Toggle snooze on or off per alarm with custom durations (**1–60 min**, presets: `5`, `10`, `15`, `20`), and toggle vibration individually.

### Global Prayer Times & Offline Caching
- **No silent regional default** — Prompts users on first launch to select their preferred calculation authority before creating prayer-time alarms; can be changed anytime in Settings.
- **12 calculation methods** via the [Aladhan API](https://aladhan.com/prayer-times-api):
    - Diyanet (Turkey)
    - Umm Al-Qura (Makkah)
    - Muslim World League (MWL)
    - ISNA (North America)
    - Egyptian General Authority
    - University of Islamic Sciences, Karachi
    - UOIF (France)
    - Gulf Region
    - Russia (SAM)
    - Moonsighting Committee
    - JAKIM (Malaysia)
    - KEMENAG (Indonesia)
- **Asr calculation option** — Choose between **Standard (1× shadow)** and **Later Asr (2× shadow)**.
- **Global location picker** — Choose from a searchable city list, enter any city and country manually, or use GPS coordinates.
- **Monthly offline cache** — Caches upcoming prayer times locally in Room and refreshes automatically in the background with WorkManager.

### Audio Routing & Custom Sounds
- **Headphone-only mode** — Routes alarm playback to connected wired or Bluetooth headphones via the media stream with `setPreferredDevice()` (API 28+) and applies a temporary alarm volume (**20–100%**) that is restored when the alarm stops.
- **Live disconnect fallback** — Monitors headphone removal during playback (`AudioDeviceCallback` and `ACTION_AUDIO_BECOMING_NOISY`) and falls back to **Speaker**, **Vibrate only**, or **Silent notification**.
- **Custom alarm audio** — Pick local audio files (up to **20 MB**, copied into internal app storage with automatic cleanup of unused files) or system alarm tones, with inline preview playback and one-tap reset.

### Wake-Up Pattern Lock
- **Optional dismissal lock** — Configure a 3×3 pattern (minimum 4 dots, confirmed twice on setup, automatic handling of skipped intermediate dots).
- **Enforced on alarm ring** — When enabled, hides the notification **Dismiss** action and requires drawing the matching pattern on the lock-screen ringing activity.

### Interface & Localization
- **Material 3 themes** — Supports **System**, **Light**, and **Dark** appearance modes.
- **Localization** — Includes English and Turkish resources (`values/strings.xml` and `values-tr/strings.xml`).

## Tech Stack
- **Language & UI:** Kotlin, Jetpack Compose (Material 3)
- **State & Concurrency:** ViewModel, Coroutines, StateFlow
- **Persistence & Caching:** Room (schema v5 with migrations 1→5), DataStore Preferences, `kotlinx.serialization`
- **Background Work & Alarms:** `AlarmManager`, Foreground Service (`mediaPlayback`), WorkManager
- **Prayer Times Source:** Aladhan REST API (monthly calendar fetch)
- **Minimum SDK:** Android 7.0 (API 24)

## Getting Started

1. Clone the repository:
   ```bash
   git clone [https://github.com/Albay05/alarm-plus-plus.git](https://github.com/Albay05/alarm-plus-plus.git)
   ```
2. Open the project in **Android Studio**.
3. Let Gradle sync, then build and run on an emulator or physical device running **Android 7.0 (API 24)** or newer.

## Permissions
- **Exact Alarms (`SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM`)** — Required for firing alarms at the exact scheduled minute.
- **Notifications (`POST_NOTIFICATIONS`)** — Used on Android 13+ to display ringing alarm notifications and full-screen alerts.
- **Location (`ACCESS_COARSE_LOCATION`)** — Optional; requested only when using GPS to fetch prayer times.
- **Network Access** — Used to fetch monthly prayer time calendars from the Aladhan API.
