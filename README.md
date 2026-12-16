# Vellora — personal hydration and wellness tracker

Vellora is an Android hydration-tracking application. It includes user profiles, daily water-intake logging, configurable hydration goals, progress/statistics views, scheduled reminders and Arabic/English resources. The project also includes a Google Generative AI SDK dependency for AI-related functionality.

## Repository contents

- `MainActivity.kt` — main app flow and screens.
- `HydrationDatabase.kt` — Room entities, DAO, database and migration.
- `ReminderWorker.kt` — periodic hydration reminder notifications.
- `AccountSecurity.kt` — account/security-related logic.
- `values-en/` and `values-ar/` — English and Arabic resources.
- Unit tests include age validation, email validation and Arabic number formatting.

## Technology stack

Kotlin, Android SDK, Room, WorkManager, Material Components, MPAndroidChart, Google Generative AI SDK

## Run locally

Open the project in Android Studio, sync Gradle and run the `app` configuration on an Android 10+ device or emulator. Hydration records and profiles are stored locally with Room. Reminder notifications require notification permission on supported Android versions. Configure the required Gemini credentials before expecting live AI responses.

## Notes

This documentation reflects the current repository contents. External service credentials, network availability and device permissions may be required for the corresponding features.

## Author

Aymen ELYAAKOUBI · [GitHub](https://github.com/Aymen-ELYAAKOUBI)
