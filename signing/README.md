# Release signing

> **WARNING: the release keystore and its password are committed to this repository.**
> This is only acceptable because the repository is **private** and the app is only sideloaded
> onto the owner's own phone. Never make this repository public and never publish this key.
> Anyone who has these two files can sign an APK that installs as an update over this app.

## How it works

- `release.keystore` and `keystore.properties` are created once by the **Init signing keystore**
  workflow (Actions tab → *Init signing keystore* → *Run workflow*). It does nothing if they
  already exist, and when it creates them it starts a new APK build.
- `app/build.gradle.kts` reads `keystore.properties` and signs the release APK with this key, so
  each new build installs over the previous one.
- If `keystore.properties` is missing, the build falls back to the debug key and logs a warning.
  Debug-signed APKs from CI use a different key on every run, so they don't install over each
  other: uninstall the old app first.
