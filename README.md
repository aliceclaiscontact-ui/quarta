# Quarta for Android

Kotlin + Jetpack Compose rebuild based on the supplied Quarta HTML messenger.

> **Repository status:** this repository currently contains the project landing page only. The Android Studio source project is attached separately as `quarta-android.zip` in the accompanying ChatGPT response; it has not been committed here yet.

## Android client scope

- Firebase Authentication and Realtime Database using the project configuration from the supplied HTML.
- Legacy-compatible ECDH P-256 / SHA-256 / PBKDF2 (120,000 iterations) / AES-256-GCM message crypto.
- Per-chat RTDB listeners, atomic acknowledged message writes, local persistence, and visible write failures.
- Cloudinary unsigned media uploads with preset `quartamedia`; set `cloudinaryCloudName` locally.
- Profile media, registration date, music tracks, Quarta Super options, profile badges, and the not-yet-implemented call placeholder.
- Strict RTDB rules, dry-run migration script, and owner-only callable functions.

## Important setup notes

The HTML does not contain Cloudinary configuration. The supplied Cloudinary screenshot shows the unsigned preset `quartamedia`, but not the Cloud Name. Obtain the Cloud Name from Cloudinary Dashboard → Overview. Never embed the Cloudinary API Secret or a Firebase service-account key in the Android app.

Before deploying the stricter Realtime Database rules, back up the database and run `scripts/migrate-rtdb.js` first. Existing HTML chats need `participantUids` and `userChats` indexes. Do not enable public `.read: true` / `.write: true` rules.

## Build validation

Static JSON, XML and Node syntax checks passed. A full Android Gradle build and device test have not been completed because the preparation environment did not have the Android SDK or downloaded Gradle dependencies.

See the attached Android project README for setup, migration, Cloudinary and security instructions.
