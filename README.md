# ETUZA HUB Android

Android client for ETUZA HUB. The app opens directly to Home; an access code is requested only when a user tries to play or download content.

## Build

The GitHub Actions workflow in `.github/workflows/release.yml` builds a signed APK when a version tag such as `v1.0.0` is pushed. It also supports manual runs from the Actions tab.

Required repository Actions secrets:

- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

Never commit the keystore, passwords, or local.properties.

## Backend integration contract

The current admin website/backend must implement these HUB-only routes. These routes are intentionally namespaced under `/api/hub` so HUB records remain separate from ETUZA TUNNEL PLUS VPN records.

### GET /api/hub/content

Returns public catalogue metadata (no access code required):

```json
{
  "items": [
    {
      "id": "content-id",
      "title": "Movie or file title",
      "description": "Description",
      "type": "movie",
      "streamUrl": "https://authorized-stream-url",
      "downloadUrl": "https://authorized-download-url"
    }
  ]
}
```

### POST /api/hub/access/verify

Request:

```json
{
  "code": "USER-CODE",
  "contentId": "content-id",
  "deviceId": "app-generated-device-id"
}
```

Successful response:

```json
{
  "valid": true,
  "remainingText": "29 days"
}
```

Rejected requests should return HTTP 4xx and/or `{"valid":false,"message":"..."}`.

The backend must enforce expiry, revocation, device limits, and access duration. Do not rely on client-side checks for authorization. Stream and download URLs must only be issued for content the admin is authorized to distribute. For Telegram-hosted video that needs seeking, the backend may need an authenticated HTTP Range streaming proxy.

## Current integration status

This repository contains the first Android client scaffold and release workflow. The HUB API routes above still need to be implemented in the existing admin backend before live catalogue, access-code validation, and real playback/download can work. The app must not be released as production-ready until those routes are connected and tested.
