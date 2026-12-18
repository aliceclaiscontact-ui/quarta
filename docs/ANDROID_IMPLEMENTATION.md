# Quarta Android — first native foundation

This commit adds the first Android Studio project and native Jetpack Compose screens.

## Implemented in this milestone

- Kotlin + Jetpack Compose + Material 3 project structure.
- Quarta's dark violet visual language with rounded expressive surfaces.
- Bottom navigation: Chats, Contacts, Search, Profile, Settings.
- Profile display based on the supplied HTML: colored hero banner, overlapping avatar, subscription/Owner badge, name, username, biography, status and personal-channel slot.
- Firebase email/password registration and sign-in using the existing Quarta username-to-email mapping.
- One named FirebaseApp per username, allowing up to five separately retained account sessions on one device.
- Account list, account switching and sign-out of one or all local accounts. Passwords are not stored by the app.
- Profile name, surname and biography edits are written to Realtime Database.
- Cache size calculation and cache-only cleanup. The operation does not delete app data or conversations.
- Spring-based selection feedback and short animated page fades.

## Not yet complete — do not advertise as ready

- The HTML has one primary username per account. Several accounts (each with its own username) are supported; multiple simultaneous public usernames for one UID are not.
- The first pass does not migrate Firebase Authentication's email identity when a username changes. The UI therefore does not expose username renaming yet.
- Phone numbers are not part of the old public profile schema. Phone Auth/SMS linking and phone-based login are not implemented; the UI does not save unverified numbers.
- Only the current local account session is shown. Cross-device session inventory and remote termination require RTDB session records, restrictive rules and a listener on every client.
- Chats, messages, groups/channels, media upload, wallpapers, full privacy controls, profile banners/photo editing and all chat interactions are not wired yet. Their screens will be implemented in later milestones.
- The Owner bootstrap is not production-ready until the rule fragment is merged into a restrictive complete RTDB ruleset. Never publish blanket root-level public reads/writes.

## Build

Open the repository root in Android Studio. Use JDK 17 and Android SDK 35. Gradle plugin and library versions are pinned in the Gradle files. The Firebase client configuration is carried over from the supplied HTML; validate Android Firebase Auth and Realtime Database access against the actual project rules before real user registration.

## Icons and motion

- Outlined Material icons are used consistently in the native foundation. The existing HTML uses Phosphor icons and remains the visual reference for a later native icon pass.
- Compose spring specs are used for tab selection; view changes use short fade transitions. Keep future navigation transitions responsive and preserve screen state.
