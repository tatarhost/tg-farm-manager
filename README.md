# TG FARM MANAGER

Android-first Telegram client using a GramJS-compatible TypeScript MTProto engine (Teleproto). The Android UI is Kotlin + Jetpack Compose; the MTProto engine is bundled for Android WebView and connects directly to Telegram. No project backend is required.

## Current implementation

- Replaced the native TDLib/JNI build with a JavaScript MTProto bundle built by Vite.
- Telegram API ID / API Hash login, phone code and 2FA password prompts.
- Email verification prompts supported by the login flow.
- MTProto session is encrypted with Android Keystore AES-GCM before being stored locally.
- Dialog list, message history, opening public usernames and sending text messages.
- Archive and mute actions are wired through MTProto API calls.
- Plugin ZIP import and manifest/permission validation are present; plugin code is not executed yet.

## Build

GitHub Actions now:
1. Installs Node.js 22.
2. Bundles the pinned Teleproto package for the WebView.
3. Builds the Android APK with Gradle.
4. Uploads the tg-farm-manager-debug-apk artifact.

The native TDLib source checkout, Docker Buildx and C++ compilation have been removed from the APK workflow. The new build should be substantially shorter; actual duration depends on GitHub Actions queue and dependency downloads.

## First connection

1. Create your own Telegram API ID and API Hash using Telegram's official API portal.
2. Enter API ID and API Hash in the app.
3. Enter the phone number and the verification code requested by Telegram.
4. Enter your 2FA password or email verification if Telegram asks.

The login session is encrypted using a key generated in Android Keystore. Do not share API Hash, login codes, 2FA password or session data. Do not commit credentials to GitHub.

## Automation boundaries

The app is intended for ordinary account use and personal chat organization. It does not implement mass joining, spam, reward farming, bot-task auto-completion or bypassing Telegram limits. Bot conversations remain under the user's control.

## Technology

- Android: Kotlin, Jetpack Compose, Android WebView
- Telegram protocol: MTProto through Teleproto (GramJS-compatible fork)
- JS bundle: Vite
- Session encryption: Android Keystore AES-GCM

The original GramJS repository was archived in July 2026; its maintainers point to Teleproto as the actively maintained compatible continuation.
