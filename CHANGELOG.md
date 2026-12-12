# Changelog

## 1.20.2 — clear version label, signing-key migration guide
- **Version label:** one format everywhere. The top bar and Start show "1.20.2"; Settings, Update and bug reports show "1.20.2 (build N · code M)". Build N is the GitHub run and matches the release tag; code M = N + 100 is Android's version code. (1.20.1's top bar showed only "build 113", which looked inconsistent with version code 213.)
- **Signing-key change guide:** when an update is genuine (SHA-256 matches the release) but signed with a different key, FoldDesk shows "needs a one-time reinstall" and a 4-step guide instead of a download error: save a backup (shows when it was saved), save the verified APK to Download, open App info to uninstall (enabled only after steps 1–2), then install and restore. Applies to installs of 1.20.1 or later; 1.20.0 and older can't be changed retroactively.

## 1.20.1 — secure release
- **Release signing:** public releases are signed only with a private key from GitHub Actions secrets; the public shared key is used for debug builds only. Without the secrets, CI publishes nothing. One-time uninstall needed when coming from 1.20.0 or older (backup → uninstall → install → restore).
- **Quality gate:** lint errors now fail the build (`abortOnError = true`); a release is published only after unit tests and lint pass and the APK is verified (signed with the private key, not debuggable, no blocked permissions).
- **Release evidence:** each release includes the APK's SHA-256 (`.sha256` file and notes) and the signing-certificate SHA-256. Test results and the lint report are published with each CI run.
- **Updater:** checks the downloaded APK against the release's SHA-256; explains clearly when an update uses a new signing key.
- **OneDrive:** sign-in tokens are stored only in encrypted storage. If the phone's encrypted storage fails, FoldDesk refuses to save the sign-in and explains why (it used to fall back to unencrypted storage). Tokens left unencrypted by older versions are moved into encrypted storage, or deleted if that isn't possible.
- **CI split (security):** a read-only `verify` job (tests, lintDebug, debug build) runs for pull requests and never references signing secrets; a separate `release` job runs only on `main` (push or manual run on main), in the protected `release` environment, adds `lintRelease`, and is the only place the signing secrets are used and releases are created.
- **Labels:** stale "v1.2" labels removed from the README, workflow, artifacts and the sample document.

## 1.20.0
- **Report bug** (Start menu, desktop long-press menu, Settings): screenshot + version, phone, fold state, open windows, recent messages and FoldDesk's own warnings/errors, shared through Android's Share menu.
- **Crash reports:** crashes are saved and offered for sending at the next start.
- **Update:** checks GitHub releases, downloads, verifies package/version/signing key and opens Android's installer.

## 1.19.x and older
See the GitHub release history and the commit log.
