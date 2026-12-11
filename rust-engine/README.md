# ETUZA HUB Rust Engine

This crate is the first Rust foundation for ETUZA HUB. It is separate from the existing VPN app and VPN server-profile code.

## Current milestone

- Parses public Telegram post URLs (`t.me/<username>/<message_id>`).
- Supports Telegram public web-preview URLs (`t.me/s/<username>/<message_id>`).
- Rejects invite links and private `/c/` links.
- Includes unit tests for the URL parser.
- Builds as an Rust library and shared-library target (`cdylib`) for a later Android NDK/JNI integration.

## Not implemented yet

- Telegram MTProto connection and session loading.
- Fetching post metadata/media.
- Chunked media downloads and Media3 playback integration.
- Android JNI bridge and APK packaging.

The crate contains no API credentials or Telegram session data.

## Build and test

```sh
cd rust-engine
cargo test
cargo build
```

## Architecture/security decision before MTProto

ETUZA wants a single admin-owned Telegram session, no Telegram login for end users, and no VPS: each Android phone should connect to Telegram over its own internet connection. Those goals conflict with keeping a shared user session secret. A direct-to-Telegram phone client must possess an authorization key; shipping the same session to every APK makes the ETUZA Telegram account extractable and lets every app installation act as that account.

Do not put API_HASH or a shared session string in Android resources, BuildConfig, assets, native libraries, or remote config delivered to the app. Obfuscation is not secure storage. Before adding MTProto, choose one safe model:

1. A server-side Telegram session (requires a continuously reachable backend that talks to Telegram; video bytes can still be delivered to each user's phone over their own internet connection), or
2. Per-user Telegram authorization (not the current no-login requirement).

The admin panel may store API_ID/API_HASH as encrypted server-side settings, but API_HASH and the session must never be returned to the Android client.
