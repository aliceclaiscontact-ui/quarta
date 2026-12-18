# Quarta Android — implementation status

Kotlin + Jetpack Compose Android implementation based on the supplied Quarta HTML messenger.

## Implemented in the current native build

### Accounts and identity
- Firebase email/password registration and sign-in using the existing `username@quarta-app.com` mapping.
- Up to five named FirebaseApp instances for independent saved account sessions on one device.
- Account switching, sign-out of one or all local accounts.
- Passwords are not stored. The identity private key is protected by a password-derived AES-GCM envelope and an Android Keystore-backed local vault.
- The first `@quarta` account can atomically claim `system/ownerUid`.

### Profile and appearance
- Profile layout follows the original HTML: colored hero, overlapping avatar, subscription/Owner badge, display name, username, biography, emoji status, custom status and personal-channel slot.
- Edit name, surname, biography, banner color, emoji status, expiring custom status and selected personal channel.
- Persistent Light/Dark/System modes, ten palette options and four chat wallpapers.
- Quarta+ gates remain on selected profile colors, emoji status and premium palettes.

### Chats and security
- Realtime chat list, Favorites, user search, saved contacts and direct chat creation.
- Direct and private group message content is encrypted using P-256 ECDH, SHA-256 context derivation and AES-256-GCM.
- Private group keys are wrapped for each participant. Adding/removing/leaving rotates the current key version; historical versions are retained for messages sent before membership changes.
- Group owners can add/remove members and set/remove admin roles.
- Message reply links store only the target message ID, not a cleartext reply preview.
- Edit/delete controls, read receipts, typing indicators and six emoji reactions.
- Local cache cleaner deletes only app cache directories.

### Public channels
- Channel creation with a unique 3–15 character `@username`.
- Search by channel handle/title, public channel preview and subscribe/unsubscribe.
- Owner/admin-only publishing, editing and deleting.
- Public channel posts are stored as public text, not E2EE. This is deliberate: public broadcasts are readable by visitors and must not be represented as private messages.

### UI and motion
- Material 3 Expressive-inspired rounded layout with consistent outlined Material icons.
- Spring-based selected tab feedback, page slide/fade and message entrance transitions.
- Separate Chat, Contacts, Search, Profile and Settings tabs.

## Explicitly not complete yet

- Phone Auth/SMS verification, phone-based login or multiple phone numbers.
- Multiple public usernames/aliases attached to the same UID. Current account model supports up to five separate accounts, each with its own primary username.
- Cross-device session inventory and remote termination. The Sessions area currently shows local-device session state only.
- Profile image/avatar upload, video avatar, banner image upload, media/voice attachments, message file transfer and push notification delivery.
- Full channel admin role editor and all legacy HTML profile/channel surfaces.
- Complete production Realtime Database rules and emulator/security tests. The Owner rules file is still a fragment and must be merged into a restrictive complete ruleset before a public test.
- Full compatibility tests against existing legacy HTML accounts/channels. In particular, old channel posts that depend on the legacy room-secret format are not decoded as new public channel posts.

## Build configuration

Open the repository root in Android Studio. Use JDK 17 and Android SDK 35. The GitHub Actions workflow builds `app-debug.apk` and uploads it as the `quarta-debug-apk` artifact.

## Firebase and billing notes

- The Firebase client API key copied from the original HTML is a public project identifier, not a service-account or Admin SDK credential. Apply API restrictions, RTDB rules and App Check.
- Do not add root-level `.read: true` or `.write: true` rules.
- Firebase Storage is intentionally not configured. New Cloud Storage default-bucket use requires a billing-linked Blaze plan under Firebase's 2026 policy. The current app does not silently enable paid Firebase services.

## Icons and animation

- Material Icons Outlined are used consistently. The HTML's Phosphor set remains a reference for a later icon refinement.
- Spring motion is used for tab selection, page transitions, message entrance and interactive selection; animations are kept short to avoid slowing navigation.
