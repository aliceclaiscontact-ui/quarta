# Quarta for Android

Native Android rebuild of the Quarta messenger using Kotlin, Jetpack Compose and Material 3.

## Current status

The repository now contains an initial Android Studio project and the first Compose foundation. This is an early development build, not yet a complete production messenger.

Implemented foundations:
- Sign-in / registration through the existing Quarta Firebase username mapping.
- Up to five named Firebase account sessions on one device.
- Account switcher and sign-out controls.
- Profile screen based on the supplied HTML profile layout.
- Profile name, surname and biography editing.
- Settings shell and cache-only cleanup.
- Expressive rounded UI, outlined icons and spring-based selection animations.

Not implemented yet: chat synchronization and message UI, groups/channels, media, phone-number verification, multiple aliases per user, cross-device session management, full theme/wallpaper editor and production Firebase rules.

See docs/ANDROID_IMPLEMENTATION.md for exact boundaries and build notes.

## Owner account

- Reserved username: @quarta.
- Firebase Auth identity: quarta@quarta-app.com.
- The first authenticated account can atomically claim system/ownerUid.
- Owner status must be read from this UID, not from a local subscription field.
- The owner bootstrap rules are a fragment only. Do not publish public root reads/writes.

Reference files:
- android/reference/OwnerBootstrap.kt
- firebase/owner-bootstrap.rules.fragment.json
- docs/OWNER_BOOTSTRAP.md
