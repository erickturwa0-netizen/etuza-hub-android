# ETUZA HUB Android

Android client for the ETUZA HUB module inside the ETUZA TUNNEL PLUS admin system. The app opens directly to Home; an access code is requested only when a user tries to play or download content.

## Build and releases

The GitHub Actions workflow at `.github/workflows/release.yml` builds a signed APK on pushes to `main`, uploads it as a workflow artifact, and publishes a GitHub Release when a version tag such as `v1.0.0` is pushed. It also supports manual runs from Actions.

Required repository Actions secrets:

- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

Never commit the keystore, passwords, or local.properties. Keep a secure backup of the exact signing keystore for all future app updates.

## Backend

The app uses the Supabase Edge Function:

`https://vfdiuratrukfsubwldaq.supabase.co/functions/v1/hub-api`

- `GET /catalog` returns published metadata only (title, description, type, cover image). It does not expose media URLs.
- `POST /verify` checks the access code, content ID and device ID. Only after a successful check does it return a short-lived media URL and remaining access time.

Access codes are stored as SHA-256 hashes. After the first successful entry, the backend issues a random device-bound token; the Android app encrypts it with Android Keystore (AES-GCM) and reuses it without asking for the code on every play/download. The backend enforces code redemption deadline, duration, device limit, revocation, and a per-device failed-attempt limit. Reusing the device token does not reset the expiry. Media uploaded to the private `hub-media` bucket is returned using a short-lived signed URL.

## Admin integration

The existing ETUZA TUNNEL PLUS admin website has a separate **ETUZA HUB** section. It uses separate tables and storage buckets from VPN data:

- `hub_content`
- `hub_access_codes`
- `hub_device_access`
- `hub-covers` (public cover images; admin-only upload)
- `hub-media` (private uploaded media; admin-only upload)

The app and admin panel share the same Supabase project and admin sign-in, but HUB data is namespaced and separate from VPN tables. The backend API returns only the public catalogue until a code is verified.

## Supported content

For Telegram posts, the admin imports only the public post link and metadata (title, caption, MIME/type, and optional cover URL). The video, photo, or document itself stays on Telegram; the Telegram import endpoint does not download it or upload it to Supabase Storage. After access-code verification, the Android app displays Telegram's official post embed in a WebView. The WebView requests the post/media directly from Telegram using the user's phone connection, not through a media proxy hosted by ETUZA HUB. Telegram's official post embed supports public groups and channels; private-channel posts are not supported by this public embed flow. A post's embedded controls determine whether Telegram exposes inline playback or a file-opening/download action.

Optional admin cover images may be stored in the public `hub-covers` bucket. The existing manual-upload feature for non-Telegram content can still use private `hub-media` storage. Telegram API credentials and the Telegram session stay server-side and are never included in the APK.

## Video playback and large files

The Android player uses AndroidX Media3 (ExoPlayer) with HTTP byte-range requests, buffering, seeking and retry handling. The Telegram stream endpoint serves media in bounded chunks and supports files up to 5 GiB without buffering the entire video in server memory or uploading Telegram media to Supabase. Supported containers include common MP4, MOV, MKV, WebM, MPEG-TS and other formats recognized by Media3 extractors; actual codec playback still depends on the decoders available on the user's Android device. No app can guarantee every codec on every phone. HLS and DASH playback modules are included.

## Android compatibility

The app is native Java with no native CPU-specific libraries, so the APK is not restricted to ARMv7 or ARM64 by an NDK ABI split. Minimum Android version is Android 6.0 (API 23).
