# First-account Quarta Owner bootstrap

## Intended behavior

- The reserved public username is `@quarta`.
- The existing registration scheme maps that username to the Firebase Authentication email `quarta@quarta-app.com`.
- After Firebase Authentication successfully creates that account, the app attempts one atomic Realtime Database transaction at `system/ownerUid`.
- The first successful transaction stores that account's immutable Firebase UID.
- That UID is the source of truth for **Quarta Owner**. The app must resolve Owner status from `system/ownerUid` on every login, not trust a locally edited `subscription` value.
- Owner also receives the full **Quarta Super** feature set. Admin-issued subscriptions for other users remain manual in the Owner panel.

## Why this is one-time and race-safe

The Android reference implementation uses a Realtime Database transaction. If two clients try at once, Firebase commits only one first value. The Realtime Database rule restricts writes to an authenticated account whose Auth email is exactly `quarta@quarta-app.com`, and only allows the value to be that same account's UID. An existing different UID cannot be replaced or deleted.

A client-side username check is not a security control. The Auth identity and database rule are what bind the reserved username to one permanent account.

## Android integration

Copy `android/reference/OwnerBootstrap.kt` into the Android app's auth/data layer and adjust only the package declaration.

1. Registration must call Firebase Authentication with the reserved synthetic email for `@quarta`.
2. **Do not** fall back to a locally generated `usr_...` ID if Firebase Authentication fails. Stop registration and show the real Auth error; otherwise no secure Owner claim can be made.
3. Write the normal user profile to `users/{uid}`.
4. Only when the normalized requested username is `quarta`, call `OwnerBootstrap.claimFirstOwner(...)`.
5. If it returns `true`, show Owner status in the current session. If it returns `false`, do not grant Owner.
6. On every later login, call `resolveIsOwner(...)`. If true, present the account as `subscription = owner` in the app's in-memory profile and grant the Owner + Quarta Super interface. The stored UID remains the authority.
7. Never add an Owner switch, promo-code form, or user-facing Owner activation screen.

## Realtime Database rule

`owner-bootstrap.rules.fragment.json` is a **fragment**, not a complete replacement for the app's database rules. Merge its `system.ownerUid` node into the existing root `rules` object. Do not publish it as the whole database ruleset: other paths would remain denied by default.

Important: a root-level `.write: true` rule overrides child restrictions and makes this protection ineffective. The current supplied HTML's Firebase Rules help modal tells users to publish root `.read: true` and `.write: true`; that permissive example must not be used for a protected Owner claim. A complete production ruleset must separately preserve the app's legitimate user/chat/message access while removing blanket public writes.

## Tests required before release

- First authenticated account using `quarta@quarta-app.com`: claim succeeds and stores its UID.
- Retry from that same UID: remains Owner.
- Any other Auth email: claim is denied by the database rules.
- A different UID using the reserved email after the first claim: cannot replace the stored UID.
- Client-side edits to a profile's `subscription` field do not independently grant Owner.
- If the first claim fails because rules are not published or the connection is unavailable, the app must show a clear error and must not silently grant Owner.

## Current deployment boundary

These files prepare the Android-side helper and the exact database rule. They do not publish Firebase rules to the live Firebase project. The GitHub repository currently has no Android app module, so the helper is a reference integration file until the actual Kotlin/Compose source is added.
