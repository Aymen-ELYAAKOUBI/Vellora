# AquaPulse

AquaPulse is an offline-first Android hydration tracker built for the OFPPT Android Components (M205) project brief. It helps adults record water intake, set daily goals, review weekly trends, and establish a personal reminder routine.

## Features

- Three-step introduction and local account registration/sign-in. Registration validates an adult date of birth and stores a salted password hash on the device; sign-in persists across app launches until the user signs out. There is no server or online authentication.
- Daily hydration log with quick-add and custom amounts, a weekly bar chart, and goal progress/history.
- Optional WorkManager reminders, scheduled approximately every two hours and gated by notification permission.
- Hydration tips with Android share and a link to public health information.
- French, English, and Arabic resources; the app follows the device language.
- Room persistence for the profile, water entries, and goal history.
- R8 optimization for release builds, with project-specific keep rules in `app/src/main/keepRules/`.

## Build and run

Open the project in Android Studio and run the `app` configuration, or build it from the project root:

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

The project requires Android SDK 37 and supports Android 10 (API 29) and later. The MPAndroidChart dependency is resolved from JitPack.

## Project brief

The original assignment PDF is included at [`docs/Projet N 2 _ Composant.pdf`](docs/Projet%20N%202%20_%20Composant.pdf). It is copied unchanged from the supplied source file.
