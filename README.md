# MKMODZ Ultra Dialer Pro (v1.0.0)

Native Android dialer: Kotlin, Jetpack Compose (Material 3), `InCallService`, `CallScreeningService`,
`TelecomManager`, `RoleManager`, `ContactsContract`, `CallLog`, Media3 ExoPlayer, Photo Picker.

## Build the APK

Requirements: JDK 17, Android SDK (platform 34 + build-tools), internet for Gradle dependencies.

**Android Studio:** File > Open this folder, let Gradle sync, then Build > Build APK(s).

**Command line / Termux-style:**

```
# one time: create the wrapper (needs a system Gradle 8.7+), or just open in Android Studio
gradle wrapper --gradle-version 8.7
export ANDROID_HOME=/path/to/android-sdk     # or create local.properties with sdk.dir=...
./gradlew assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

Install: `adb install -r app/build/outputs/apk/debug/app-debug.apk`

## First run

1. Open **Settings > Set as default Phone app**. Custom incoming/outgoing call screens and blocking need this role
   (or at least the Call screening role on Android 10+).
2. Grant permissions when each feature asks (Contacts, Call log, Phone, Notifications).
3. Use **Studio** to pick image/video backgrounds (global or per contact), preview, then Apply.

## Where things are

| Area | File |
|---|---|
| Call framework | `call/MkInCallService.kt`, `call/CallManager.kt`, `call/InCallActivity.kt` |
| Call blocking | `call/MkScreeningService.kt`, `data/Store.kt` |
| Contacts / call log | `data/Repos.kt` |
| Persistent storage | `data/Store.kt` (private SharedPreferences + app-private files) |
| Screens | `ui/*.kt` (Dialer, Contacts, Recents, Favorites, Blocked, Studio, Settings, InCall) |
| Video backgrounds | `ui/Components.kt` (`VideoBg`, `CallBackground`) |

## Honest limitations

- Custom call screens only appear while MKMODZ is the **default Phone app**. Otherwise the phone's own call UI is used.
- Call blocking only works while MKMODZ holds the default Phone or Call screening role. Some OEMs (Xiaomi, Huawei,
  Samsung, Oppo/Vivo) restrict background services or run their own screening first; allow auto-start and
  unrestricted battery for the app if behaviour is inconsistent.
- Background blur uses `Modifier.blur`, which only renders on Android 12+ (API 31). Older versions show no blur.
- Full-screen incoming-call launch on Android 14+ depends on the OEM allowing full-screen intents for the default dialer.
- Storage uses SharedPreferences (private to the app) rather than Room/DataStore, so the screening service can read the
  block list synchronously.
- This source was written without access to an Android SDK, so it has not been compiled here.
  If Gradle reports a compile error, send me the message and I will fix it.

## v1.1 changes

- Contacts + call history are loaded when the app process starts and refreshed by content observers (tabs open instantly).
- Dialer tab: call history and saved contacts (A-Z) above a small keypad box; typing filters them live.
- Home/background picture: replace `app/src/main/res/drawable-nodpi/bg_home.png` with your own PNG (keep the same name).
- Animated call buttons (answer / decline / mute / keypad / speaker / end).

## v30 changes (call screen + smoothness)

- **Screen near the ear:** the proximity lock now belongs to the call service (call state + audio route), not to the call
  screen's pause/resume. Before, the sensor turning the display off paused the screen, which released the lock, which turned the
  display back on against the cheek (flicker, stuck black screen, End / Mute pressed by the face). The lock is released
  with "wait until the phone leaves the ear" when the call ends. New switch: Settings > During a call > Screen off near ear.
- **Accidental hang-up guard:** taps on End / Mute / Hold / Speaker / Keypad are ignored for 0.7 s after the call screen opens or the
  display wakes up. The call screen no longer re-lights the screen by itself once a call is answered.
- **Call timer:** Telecom's connect time is used only when it is sane (some phones give 0 / a future time), otherwise the moment
  the call was seen connected is used; digits are always 0-9; the clock ticks exactly on the second.
- **Contact lookup during a call** no longer runs a database query on the main thread (it froze the call screen).
- **Typing / scrolling:** Contacts and Recents search + filter run on a background thread (debounced); rows are prepared once;
  contact photos are requested at their exact size; the big background picture is decoded once for the whole app;
  the debug APK is built non-debuggable + minified like release.

## v32

- Both APKs (debug and release) are the full, un-minified build again (about 18 MB), but not debuggable, so they stay smooth.

## v33

- Call log: a blank saved name no longer hides the number in Recents / Dialer lists (blank is treated as "no name").

## v3.34

- Incoming call shows as a banner at the top (Answer / Decline) when the phone is in use; locked / screen off still opens the full call screen. Missed-call notification added.
- 16 new built-in ringtones (original tunes); ringtones you add from files or from the phone appear in "My ringtones" in Settings (Play / Remove).
- Version name 3.34, new gold-and-navy adaptive icon (with themed monochrome layer).

## v3.35 – Name Ringtone Maker (Settings)
Settings > NAME RINGTONE MAKER: type a name, pick a voice language (English / Hindi / Urdu), edit what the voice says,
choose built-in music or your own audio file, length and repeats, then Create. The phone's text-to-speech voice is mixed
over the music (music ducks while the name is spoken) and saved as a WAV in "My ringtones", selected automatically.
Needs a TTS engine + voice data for the language installed on the phone.

## v3.37 – Voice check for the Name Ringtone Maker
Pick any installed voice of the chosen language and listen to it (Listen / Stop, or just tap a voice in the list) before
creating the ringtone. New Pitch slider (higher = girl-like voice) and Speed slider (lower = slower, default 0.8).
The chosen voice, pitch and speed are used in the finished ringtone.

## v3.38 – Share the name ringtone
After creating a name ringtone, "Share (WhatsApp, other apps)" opens the phone's share sheet so the WAV file can be sent
through any app (WhatsApp, Telegram, Bluetooth, Drive...). Uses a FileProvider; the file is named after the person.
