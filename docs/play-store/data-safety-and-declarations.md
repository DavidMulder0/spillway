# Google Play Console — Data Safety & Policy Declarations

Use this guide when filling out **Policy and programs → App content** in Google Play Console for `com.spillway`.

---

## 1. Privacy Policy

- **Privacy policy URL:** `[PRIVACY_POLICY_URL]` *(host `privacy-policy.md` as a public HTTPS page, e.g., via GitHub Pages)*

---

## 2. Data Safety Form

Because Spillway removes `android.permission.INTERNET` (`tools:node="remove"`), has zero analytics/crash-reporting/ads SDKs, and holds notifications only in RAM:

| Question | Answer |
| --- | --- |
| Does your app collect or share any of the required user data types? | **No** |
| Are all user data encrypted in transit? | **N/A** (no data leaves the device) |
| Do you provide a way for users to request that their data be deleted? | **N/A** (no data is collected; uninstalling clears local config) |

> **Important reminder:** If you ever add crash reporting, analytics, networking, or Google Play Billing in a future release, you must update both the Data Safety form and `privacy-policy.md` before publishing that update.

---

## 3. App Access

| Question | Answer |
| --- | --- |
| Is all or some functionality in your app restricted (login, paywall, etc.)? | **All functionality is available without special access** |

Reviewer note (optional, helpful for clarity):
> Spillway is a home screen widget that works completely offline with no accounts or logins. To test live notifications, add the Spillway widget to the home screen and grant optional Notification Access when prompted.

---

## 4. Ads

| Question | Answer |
| --- | --- |
| Does your app contain ads? | **No, my app does not contain ads** |

---

## 5. Content Rating (IARC)

Choose **All Other App Types** (or **Utility, Productivity, Communication, or Other**) and answer honestly:

- Violence / fear / sexuality / profanity / controlled substances / gambling: **No** to all
- User-generated content / social interaction / sharing user location: **No**
- Allows digital purchases: **No**
- Displays third-party web content: **No**

Expected rating: **Everyone (ESRB) / PEGI 3 / USK 0**.

---

## 6. Target Audience and Content

- **Target age groups:** **18 and over** (recommended to avoid extra Families Policy obligations unless you specifically want to target children; the app is a general home-screen customization utility).
- **Could your store listing unintentionally appeal to children?** **No**

---

## 7. Other Standard App Content Declarations

| Declaration | Answer |
| --- | --- |
| News app | **No** |
| COVID-19 contact tracing / status app | **No** |
| Government app | **No** |
| Financial features | **None** |
| Health apps | **None** |
| Advertising ID | **No** (not declared or used) |

---

## 8. Permissions & Policy Notes

Spillway's manifest declares or uses the following sensitive capabilities. Keep these explanations ready in case Play Console requests a declaration or during app review:

### `android.permission.INTERNET`
- **Status:** Explicitly **removed** via `<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />`.
- **Reviewer benefit:** Proves Spillway cannot transmit data off the device.

### `android.permission.QUERY_ALL_PACKAGES`
- **Status:** **NOT requested.**
- **What we use instead:** Scoped `<queries>` declarations in `AndroidManifest.xml`:
  - `android.intent.action.MAIN` + `android.intent.category.LAUNCHER` (discover launchable apps for widget groups)
  - Theme intents for third-party icon packs (`org.adw.launcher.THEMES`, `com.novalauncher.THEME`, `com.anddoes.launcher.THEME`, `com.gau.go.launcherex.theme`, `com.dlto.atom.launcher.THEME`, `com.teslacoilsw.launcher.THEME`)
  - `com.miui.securitycenter` and `com.miui.powerkeeper` (Xiaomi HyperOS setup shortcuts)
- **Result:** No Broad Package Visibility declaration required.

### `android.permission.BIND_NOTIFICATION_LISTENER_SERVICE` (`SpillwayNotificationService`)
- **Purpose:** Core functionality — mirrors active notifications inline beside each app inside the home screen widget and lets users tap to open or dismiss them.
- **Data handling:** Held in memory only, never persisted to disk, never transmitted off-device.

### `android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`
- **Why it is requested:** Live home screen widgets that listen to notifications need background responsiveness so notifications appear and dismiss promptly without aggressive OS killing (especially on Xiaomi HyperOS).
- **Play Store policy tip:** Google Play strictly reviews `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` under its [Acceptable Use Policy](https://support.google.com/googleplay/android-developer/answer/10467955). If Play Console asks you to justify it, emphasize that:
  - It is **only requested via an explicit user tap** on the setup card (never forced automatically on launch).
  - The app still works if the user declines, though live widget notification updates may be delayed by OEM battery restrictions.
  - Core value of the app is real-time notification mirroring on the home screen widget.
- **Backup plan if rejected during review:** Switch the button to open the general battery optimization settings screen (`Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`) and remove `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` from the manifest.
