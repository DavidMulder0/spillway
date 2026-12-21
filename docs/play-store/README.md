# Spillway — Google Play Store Publishing Documentation

Complete documentation for publishing **Spillway** on Google Play.

## App Snapshot

| Field | Value |
| --- | --- |
| App name | Spillway |
| Package name (`applicationId`) | `com.spillway` |
| Version | `1.0` (`versionCode = 1`) |
| Android requirement | Android 17 (`minSdk = 37`, `targetSdk = 37`) |
| Category | Personalization |
| Pricing / model | Free & open source (no ads, no in-app purchases, no accounts) |
| Network access | None (`android.permission.INTERNET` is explicitly removed via `tools:node="remove"`) |
| Developer | David Mulder |
| Contact email | `david@apriol.com` |
| Source repository | `[GITHUB_REPO_URL]` |
| Privacy policy URL | `[PRIVACY_POLICY_URL]` |

## Placeholders to Fill Before Publishing

Search this folder for `[` to confirm every placeholder is replaced:

- `[PRIVACY_POLICY_URL]` — Public HTTPS URL hosting `privacy-policy.md` (e.g., GitHub Pages).
- `[GITHUB_REPO_URL]` — Public repository URL so users can inspect the source code.
- `[WEBSITE_URL]` — Optional developer/project website for the Play Console store listing.
- `[EFFECTIVE_DATE]` — Date you publish the privacy policy (e.g., `December 20, 2026`).
- `[LICENSE_NAME]` — Open-source license chosen for the repo (e.g., `MIT License` or `GPLv3`).

## Documents in This Folder

1. **[store-listing.md](./store-listing.md)** — App title, short description, first-person full description, tags, contact details, and v1.0 release notes.
2. **[privacy-policy.md](./privacy-policy.md)** — Standalone privacy policy ready to host on GitHub Pages or your website.
3. **[data-safety-and-declarations.md](./data-safety-and-declarations.md)** — Ready-to-enter answers for Google Play Console Data Safety, App Content, Content Rating, and sensitive permission declarations.
4. **[graphics-and-assets.md](./graphics-and-assets.md)** — Required store asset specs (icon, feature graphic, screenshots) and a recommended shot list for Spillway.
5. **[launch-checklist.md](./launch-checklist.md)** — Pre-release technical checks, Play Console setup steps, and post-upload verification tailored to this codebase.
