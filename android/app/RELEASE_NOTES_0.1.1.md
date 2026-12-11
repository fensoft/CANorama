# CANorama 0.1.1

Internal version 2, package `com.fensoft.c4`. First published version with
GitHub Actions builds and in-application update checks.

- Public update checks at startup, at most once per day, and a manual button in
  Réglages → Applications (Settings → Applications, the current French UI path).
- HTTPS downloading from the CANorama repository with origin, size, SHA-256,
  package, Android version, application version, and signature verification.
- Installation through a private file shared read-only and Android installer
  confirmation; installation-source permission if required.
- Ability to defer the offered version without repeated automatic reminders.
- Building and signing in GitHub Actions, private key restricted to encrypted
  secrets, and release published after checking the complete assets.
- Capture management, upload cancellation, and camera protection from 0.1.0 retained.

The local 0.1.0 version must first be replaced manually to obtain the updater.
Release updates use the same long-term key; debug installations with another
signature cannot receive them.

The published build's SHA-256 is available in the `.apk.sha256` asset and
`update.json`. Release certificate CN=CANorama, RSA3072, SHA-256 fingerprint:

```text
18f9e8ccebcabc014d2e78d5359c7f736021afd3e85863f8296c4424054c6438
```

Physical head-unit/ESP testing remains excluded. Experimental version, mainly
PSA references, QF 7862-specific video, CAN TCP restricted to a trusted network.
See [installation](https://github.com/fensoft/CANorama/blob/v0.1.1/android/app/INSTALL.md)
and [privacy](https://github.com/fensoft/CANorama/blob/v0.1.1/android/app/PRIVACY.md),
particularly the GitHub requests independent of vehicle-data synchronization.
