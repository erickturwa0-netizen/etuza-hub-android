# ETUZA HUB Rust Engine

This crate is the first Rust media-resolution foundation for ETUZA HUB. It is separate from the existing VPN app and VPN server-profile code.

## Current milestone

- Parses public Telegram post URLs and rejects private/invite links.
- Builds the official public post embed URL.
- Parses public Telegram embed HTML for caption, video/photo/document type, thumbnail and a playable video source when one is actually present.
- Does not require Telegram user login for public web previews.
- Includes unit tests.

## Current limitation

Telegram's public web preview does not expose every attachment as a browser-playable URL. The engine deliberately returns no playable URL when Telegram does not expose one in the public HTML. In particular, documents/APK files are not yet downloadable through this preview parser. Full MTProto file access requires an authorized Telegram client session.

## Security and architecture

The agreed product goal is one ETUZA-owned Telegram session, no Telegram login for end users, and no VPS. These goals cannot safely be achieved by shipping the shared session to each APK. This milestone therefore explores Telegram's public web preview directly from each phone over the user's internet connection and does not use API_HASH or a shared session.

Do not put API_HASH or a shared session string in Android resources, BuildConfig, assets, native libraries, or remote config delivered to the app. If later MTProto access is required for documents or unsupported media, the shared session must remain on a trusted backend; that would require an always-reachable service.

## Build and test

```sh
cd rust-engine
cargo test
cargo build
```
