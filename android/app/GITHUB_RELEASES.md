# Building and publishing on GitHub

The target repository is `fensoft/CANorama`. The private key must never appear in
Git files, history, or release assets.

## Initial secret configuration

Three repository Actions secrets are used:

- `ANDROID_KEYSTORE_BASE64`: the base64-encoded PKCS12 keystore;
- `ANDROID_KEYSTORE_PASSWORD`: its password;
- `ANDROID_KEY_ALIAS`: the signing alias.

The following script uses the local key already managed by CANorama and passes the
values to the official CLI through stdin, without values in arguments or temporary files:

```powershell
gh auth login --hostname github.com --git-protocol https --web --scopes repo,workflow
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/configure-github-signing.ps1
```

`-GhPath` selects a portable installation. The script is restricted to this
project's repository. Afterwards it checks only secret names, never their contents.
GitHub encrypts stored secrets; the signing job receives them temporarily to
produce APKs. Do not replace them with ordinary GitHub variables or provide them
to workflows from an unapproved pull request.

The local copy and its off-PC backup remain useful for preserving the signing
identity and rebuilding without depending on GitHub.

## Publishing a version

1. Increase `versionCode` and `versionName` in the manifest, then write
   `android/app/RELEASE_NOTES_<version>.md`.
   Use full GitHub links to documents in these notes: the release page does not
   resolve relative links from the Android directory.
2. Run the appropriate checks, review the sources, and verify that no secret or
   user file is staged.
3. Create the commit and push `main`. Wait for hosted validation, which checks
   contracts and builds the application without a release key or publication.
4. After validation, create and push the `v<versionName>` tag on that commit.
   The [workflow](../../.github/workflows/release.yml) revalidates the version
   contract, updater, and metadata, then builds without a release key.
5. After validation, a separate job rebuilds with the temporary keystore,
   verifies the expected certificate, and prepares the APK, SHA-256, and `update.json`.
6. The release remains a draft while the three assets are uploaded. It becomes
   public and “latest” only after they have been checked.

Publications are serialized globally so that an older tag cannot finish after a
newer one and move “latest” backwards. An already published release is not
overwritten: prepare a new version. An interrupted draft can be resumed.
A manual run on a branch only validates. To publish, it must select the tag
matching the manifest.

## Update contract

The application reads `releases/latest/download/update.json`. This file contains
the version, internal code, package, minimum Android version, APK URL, size, and
SHA-256 derived from the actual signed bytes. URLs remain within this repository's
releases; HTTPS redirects are restricted to authorized GitHub asset hosts.

The APK signature must also match the installed application's signature.
Changing a JSON file or checksum alone therefore cannot install an application
signed with another key. Android retains its own validation and installation confirmation.
