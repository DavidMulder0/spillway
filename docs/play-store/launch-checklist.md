# Spillway — Google Play Release & Launch Checklist

A practical checklist grounded in Spillway's current codebase (`app/build.gradle.kts`, `AndroidManifest.xml`, and `res/`).

---

## 1. Repository & Legal Prep

- [ ] Choose and add an open-source `LICENSE` file at the repository root.
- [ ] Replace `[LICENSE_NAME]`, `[GITHUB_REPO_URL]`, `[PRIVACY_POLICY_URL]`, `[WEBSITE_URL]`, and `[EFFECTIVE_DATE]` in `docs/play-store/`.
- [ ] Host `docs/play-store/privacy-policy.md` at a public HTTPS URL (e.g., GitHub Pages or a dedicated site). Confirm it loads without login.

---

## 2. Codebase & Release Build Prep

- [ ] **Review backup rules:** `app/src/main/res/xml/backup_rules.xml` and `data_extraction_rules.xml` are still Android Studio sample templates while `android:allowBackup="true"` is set in `AndroidManifest.xml`. Either configure explicit include/exclude rules for `filesDir/widgets/` or set `android:allowBackup="false"` and update `privacy-policy.md` to match.
- [ ] **Configure release signing:** Currently `app/build.gradle.kts` has no `signingConfigs` block for `release`. Create an upload keystore (never commit it to Git) and configure signing locally or via Gradle properties/env vars. Enable **Google Play App Signing** when creating the app in Play Console.
- [ ] **Decide on R8 minification:** `release` currently has `isMinifyEnabled = false`. Keep `false` for a super-low-risk v1.0, or enable R8 + `isShrinkResources = true` **and** add keep rules for `kotlinx.serialization` models in `proguard-rules.pro` and test thoroughly on-device before uploading.
- [ ] **Verify `versionCode` and `versionName`:** Currently `versionCode = 1`, `versionName = "1.0"`. Bump `versionCode` for every upload to Play Console.
- [ ] **Verify `INTERNET` removal in merged manifest:** Inspect the merged release manifest (or run `aapt2 dump permissions`) to confirm `android.permission.INTERNET` is NOT present.
- [ ] **Run unit tests and build the App Bundle (`.aab`):**
  ```bash
  ./gradlew testDebugUnitTest bundleRelease
  ```
  Output: `app/build/outputs/bundle/release/app-release.aab`
- [ ] **Test the release build on a real Android 17 device:** Confirm widget placement, reconfiguration, live notifications, instant tap dismissal, Work Profile / Dual Apps icons, and HyperOS setup shortcuts. *(Note: `build_timestamp.xml` updates on each build — that's fine for release, just double-check the footer looks right.)*

---

## 3. Google Play Console Setup

- [ ] Create app: **Spillway**, default language **English**, **App**, **Free**.
- [ ] Upload **App Icon** (`512×512`), **Feature Graphic** (`1024×500`), and **2–8 Phone Screenshots** (see [graphics-and-assets.md](./graphics-and-assets.md)).
- [ ] Paste Title, Short Description, Full Description, Category, Tags, and Contact Details from [store-listing.md](./store-listing.md).
- [ ] Complete **App content** declarations using [data-safety-and-declarations.md](./data-safety-and-declarations.md):
  - Privacy Policy URL
  - Data Safety (No data collected/shared)
  - App Access (No restrictions)
  - Ads (No ads)
  - Content Rating (IARC)
  - Target Audience (18+)
  - News / Government / Financial / Health / Advertising ID (No / None)
- [ ] Note on `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`: be ready with the rationale in [data-safety-and-declarations.md](./data-safety-and-declarations.md) if Play Console asks during review.
- [ ] Upload `app-release.aab` to **Internal testing** first, install from Google Play on your phone, and verify everything works cleanly.
- [ ] *(If using a personal Google Play Developer account created after Nov 2023)* Complete the required **Closed testing** phase (12+ opted-in testers for 14 continuous days) before applying for Production access.
- [ ] Promote to **Production** with the v1.0 release notes from [store-listing.md](./store-listing.md).

---

## 4. Known Store / OS Notes to Keep in Mind

- **Android 17 (`minSdk = 37`)**: Only devices running Android 17+ will see Spillway as compatible on Google Play. Expect a small compatible device pool initially until Android 17 rolls out broadly.
- **Play Protect / Sideloading**: Publishing through Google Play avoids Play Protect warnings that users sometimes hit when sideloading debug APKs on HyperOS.
- **Niagara Launcher trademark**: Keep the non-affiliation disclaimer at the bottom of the full description and avoid using Niagara's logo or branding in screenshots or graphics.
