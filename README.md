# Crisp Status

An Android app that prepares videos and photos on the phone before you share them to your Status,
so the messaging app has as little as possible left to compress. No watermark, no ads, no accounts,
no internet permission.

## Builds

Every push to `main` runs **Build APK** in GitHub Actions: unit tests, then a signed release APK.
The APK is attached to a GitHub Release named `Build <n>` (the newest 5 are kept) and also uploaded
as a workflow artifact.

Signing: see [signing/README.md](signing/README.md). Run the *Init signing keystore* workflow once.

## Installing on the phone

1. Open this repo's **Releases** page in the GitHub app or a signed-in browser (the repo is private).
2. Tap the newest `CrispStatus-<n>.apk` to download it, then open it.
3. The first time, allow "Install unknown apps" for the browser or GitHub app, then tap Install.
   Later builds install over the old one (same signing key).
4. If something breaks, use **Copy report** in the app and paste it to Claude.

## Project notes

The full spec is in [CLAUDE.md](CLAUDE.md). All WhatsApp-dependent numbers live in
`app/src/main/java/com/crispstatus/app/domain/StatusSpec.kt`.
