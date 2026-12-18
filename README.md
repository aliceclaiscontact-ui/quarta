# Quarta for Android

Kotlin + Jetpack Compose rebuild based on the supplied Quarta HTML messenger.

## Repository status

The Android app module has **not yet been added to this repository**. The current repository contains project notes and reference integration files; it is not an installable or buildable Android Studio project yet.

## First-account Quarta Owner

- Reserved username: `@quarta`.
- Its Firebase Authentication identity is `quarta@quarta-app.com`, matching the registration scheme in the supplied HTML.
- The first authenticated account can atomically claim the permanent Owner UID at `system/ownerUid`.
- Owner status is resolved from that UID on every login. Owner receives Quarta Super privileges as well.
- Other Quarta Super subscriptions and verification remain manually assigned by the Owner in the admin panel.
- No promo codes, paid Cloud Functions, or external secret manager are required for this one-time claim.

Reference files:
- `android/reference/OwnerBootstrap.kt` — Android Firebase transaction helper.
- `firebase/owner-bootstrap.rules.fragment.json` — Realtime Database rule fragment.
- `docs/OWNER_BOOTSTRAP.md` — integration sequence and release tests.

## Security notes

The rules file is a fragment to merge into the final app rules; it is not a complete ruleset. A root-level `.write: true` overrides child restrictions and defeats the Owner lock. The supplied HTML currently shows a public `.read: true` / `.write: true` example in its Firebase Rules help dialog; do not publish that example for a protected release. A complete RTDB ruleset must preserve legitimate app reads/writes while removing blanket public writes.

The existing HTML registration silently falls back to a locally generated UID when Firebase Authentication creation fails. The Android rebuild must not carry over that fallback: if Auth fails, registration must stop and show the error.

## Other implementation notes

The HTML Firebase project configuration is available in the source. The HTML does not contain Cloudinary Cloud Name/API credentials; the supplied screenshot only showed the unsigned upload preset `quartamedia`. Never embed Cloudinary API Secret or a Firebase service-account key in a client app.
