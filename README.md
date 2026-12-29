# Mini

A Siri-like voice assistant for Android. Say **"Hey Mini"** or tap the mic.

Developed by **Garood**.

## Features
- "Hey Mini" wake word, checked on the phone (Vosk)
- Runs in the background with a small status bar: blue (listening), orange (thinking), green (speaking)
- Calls contacts, opens apps, searches Google, Amazon and YouTube
- Tells the time and date, turns the torch on or off
- Answers general questions with Gemini

## Example commands
| Say | Result |
|---|---|
| "Call Amit" | Calls the contact |
| "Open YouTube" | Opens the app |
| "Search shoes on Amazon" | Opens the search results |
| "What's the time" / "What's the date" | Speaks it |
| "Torch on" / "Torch off" | Controls the flashlight |
| "When is Holi?" | Asks Gemini |

## Build the APK
1. Push this repository to GitHub. The project lives in the `mini/` folder.
2. The workflow `.github/workflows/build.yml` runs on every push.
3. Open **Actions**, pick the latest run and download **Mini-apk**.

## Install
1. Unzip the download and open `app-debug.apk` on an Android 8.0+ phone.
2. Allow installs from this source.
3. If the install fails over an older version, uninstall it first.

## Set up
1. Allow the microphone, contacts, phone and notification permissions.
2. Open **Gemini key settings**, paste a key from [Google AI Studio](https://aistudio.google.com/) and save it.
3. Turn on **Listen for "Hey Mini"** and allow "Display over other apps".

## Privacy
- Wake word detection happens on the phone.
- Commands are handled by the phone's speech service, which may send audio online.
- General questions are sent to Google Gemini.
- The API key is stored unencrypted in the app's private storage. Never commit it to the repository.

## Limitations
- The microphone stays on while "Hey Mini" is enabled, which uses more battery.
- It may not work on the lock screen or on phones that stop background apps.
- Turn "Hey Mini" on again after a restart.
- Alarm, DND, Bluetooth, Wi-Fi and hotspot commands are not built yet.
