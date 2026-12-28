# Privacy and security

## Privacy model

- **No accounts, no tracking, no analytics, no ads.** Nothing is uploaded
  automatically — ever.
- Location is processed **on-device only** (platform `LocationManager`;
  no Google Play Services dependency).
- The only outbound connections are: downloading region packs and updates
  (HTTPS), the optional Photon online-search fallback (can be disabled in
  Settings; offline search always works), and user-submitted OSM notes.
- Personal data (favorites, history, saved routes, statistics) lives in a
  local Room database and can be wiped in **Settings → Delete personal
  data**.

## Update security

- All downloads use HTTPS.
- Region packs are SHA-256-verified before install; packs that carry an RSA
  signature are verified against the public key bundled in the APK
  (`assets/update_public_key.pem`) — never a network-fetched key.
- Failed packs never replace a working region: installation is an atomic
  directory swap with rollback.
- Software updates are downloaded and checksum-verified in the background,
  but installation always goes through Android's system installer dialog.

## Permissions (minimal)

Location (navigation), notifications (foreground-service/update notices),
network state + internet (downloads), foreground-service-location, and
install-packages (only for the user-confirmed direct-update flow).

## No secrets in the repo

No API keys are hardcoded. Release signing material lives outside the repo
(`keystore.properties`, git-ignored; use CI secrets).
