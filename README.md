# ETUZA HUB Android

Android client for the ETUZA HUB module inside the ETUZA TUNNEL PLUS admin system. The app opens directly to Home; an access code is requested only when a user tries to play or download content.

## Build and releases

The GitHub Actions workflow at `.github/workflows/release.yml` builds one signed universal APK on pushes to `main`, uploads it as a workflow artifact, and publishes a GitHub Release. It also supports manual runs from Actions.

The universal APK supports:
- ARMv7 / ARM32 (`armeabi-v7a`)
- ARM64 (`arm64-v8a`)
- x86_64 (`x86_64`)

ARMv7 and ARM32 refer to the same 32-bit ARM ABI; they are not separate APK targets. The app is currently Java-only and contains no native CPU-specific libraries, so Android can run the same APK on all listed CPU architectures. ABI-specific APK splitting is explicitly disabled, and the release workflow checks native-library ABI coverage if native libraries are introduced later.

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

## Android compatibility

Minimum Android version is Android 6.0 (API 23). The release is one universal APK, not separate ARM-only builds.


## Movie requests, in-app inbox and admin replies

- The Home screen has an **Omba Movie** action. Requests are sent to the ETUZA HUB website backend and appear in **Admin → Movie Requests**.
- Admins can reply from the website; the app checks for replies while open and also schedules a WorkManager background check (Android's minimum periodic interval is 15 minutes).
- The app displays Android notifications for new replies and stores them in the in-app bell inbox with an unread badge. Android 13 and newer require notification permission.
- Profile includes **Check Update** and **Our Releases**.
