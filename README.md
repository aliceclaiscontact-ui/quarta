# Quarta for Android

Kotlin + Jetpack Compose client based on the supplied Quarta HTML messenger.

The complete Android Studio project is packaged in **[quarta-android.zip](quarta-android.zip)**. Extract it and open the `quarta-android` folder in Android Studio.

## Included

- Firebase Authentication + Realtime Database configuration taken from the supplied HTML project.
- Legacy-compatible ECDH P-256 / PBKDF2-SHA256 / AES-256-GCM message format.
- Per-chat Firebase listeners, offline persistence and acknowledged atomic message writes.
- Cloudinary unsigned uploads using preset `quartamedia`; configure your Cloud Name locally.
- Profile avatar/banner/video/music, Quarta Super profile options, support badges and call placeholder.
- Restrictive Realtime Database rules, migration script and Owner-only callable functions.

Read the full `quarta-android/README.md` inside the archive before deploying Firebase Rules. Back up the database and run the migration first.

**Build validation:** JSON/XML and Node syntax checks passed. A full Android Gradle build and device test were not possible in the preparation environment because Android SDK/Gradle dependencies were unavailable.

Never commit Firebase service-account credentials or Cloudinary API Secret.