# Quarta for Android

Native Android rebuild of Quarta using Kotlin, Jetpack Compose and Material 3.

## Current state

This is an early development build, not yet a production messenger. The repository now contains a buildable Android app foundation and working first-pass account, profile, chat and group/channel flows.

Implemented:
- Firebase email/password registration and login using the existing Quarta username mapping.
- Up to five separate Firebase account sessions on one device.
- Account switching, logout of one/all accounts, and per-device private-key storage with Android Keystore.
- Quarta Owner claim for the reserved `@quarta` account (pending a complete restrictive RTDB ruleset).
- Profile screen based on the HTML layout: hero banner, overlapping avatar, subscription/Owner badge, name, username, bio, emoji status, expiring custom status and personal-channel slot.
- Profile edits for name, biography, profile banner color, emoji status, timed status and personal channel.
- Light, dark and system theme modes; ten color palettes; four per-chat wallpapers.
- Realtime chat list, Favorites, user search, saved contacts and direct conversations.
- Encrypted direct messages and private groups using ECDH P-256, AES-GCM and password-protected identity keys.
- Encrypted group-key versioning: membership changes create a new key version while preserving previous versions for existing history.
- Group member list, owner/admin role controls, invitations, member removal and leave-group flow.
- Public channels with unique `@username`, channel search, subscriptions, member list and admin-only publishing/edit/delete.
- Message replies (message ID only), edits, deletes, read receipts, typing indicators and emoji reactions.
- Cache-only cleanup that does not delete chat history, settings or account data.
- Spring-based page transitions, message entry and tab selection.

## Security model

- Direct chats and private groups use end-to-end encryption.
- Public channel publications are intentionally public text, not E2EE; a public broadcast is readable by visitors.
- New group members receive the current key version. They do not automatically gain access to messages sent before joining.
- Removing a member or leaving rotates the group key for future messages. Historical messages retain their former key versions.
- The Firebase Google API key in the client is a public Firebase project identifier, not a service-account/Admin SDK secret. Restrict it to the required APIs; enforce access with RTDB rules and App Check.
- The Owner rules file is only a fragment. Never publish blanket root-level public reads or writes.

## Not implemented yet

- Phone/SMS verification and phone-based login.
- Multiple public `@username` aliases or multiple phone numbers on one UID.
- Cross-device session inventory and remote session termination.
- Avatar, profile banner photo/video, attachments, voice messages, media upload and notification delivery.
- Complete production RTDB rules and end-to-end Firebase integration tests.
- Full channel admin-management and history/privacy controls.

Firebase Storage is intentionally not included: using the default Cloud Storage bucket requires a billing-linked Blaze project for new usage after the 2026 policy change. No paid dependency is silently enabled.

See [docs/ANDROID_IMPLEMENTATION.md](docs/ANDROID_IMPLEMENTATION.md) for implementation boundaries and build instructions.

## Owner account

- Reserved username: `@quarta`.
- Firebase Auth identity: `quarta@quarta-app.com`.
- The first authenticated account can atomically claim `system/ownerUid`.
- Owner status is resolved from that UID, not a local subscription field.

Reference files:
- `android/reference/OwnerBootstrap.kt`
- `firebase/owner-bootstrap.rules.fragment.json`
- `docs/OWNER_BOOTSTRAP.md`
