# Privacy Policy for Spillway

**Effective date:** `[EFFECTIVE_DATE]`
**App:** Spillway (`com.spillway`)
**Developer:** David Mulder
**Contact:** `david@apriol.com`
**Source code:** `[GITHUB_REPO_URL]`

---

## Summary

Spillway is designed to work **100% offline** on your device. It does not collect, transmit, sell, or share any personal data, usage metrics, or device identifiers. There are no accounts, ads, analytics, trackers, or crash-reporting services.

In fact, the Android `INTERNET` permission is not requested and is **explicitly removed** from the app manifest (`tools:node="remove"`), so Spillway cannot access the network.

---

## Information Spillway Accesses On Your Device

All access happens strictly locally on your device solely to provide the home screen widget:

### 1. Notifications (`BIND_NOTIFICATION_LISTENER_SERVICE`)
- If you grant Notification Access, Spillway reads active notifications solely to display compact previews inside your home screen widget and to open or dismiss them when you tap a row.
- Notification content is held **temporarily in memory only**. It is **never saved to disk** and **never transmitted off your device**.
- You can revoke Notification Access at any time in Android Settings → Notifications → Notification access.

### 2. Installed Apps and Icon Packs (`<queries>`)
- Spillway queries launchable apps across your available user profiles (such as your main profile, Work Profile, or Dual Apps) so you can choose which apps appear in your widget, launch them when tapped, and keep labels/icons up to date.
- Spillway also queries installed third-party icon packs (ADW, Nova, Apex, GO, Atom, and Lawnchair themes) so you can optionally customize your widget icons.
- On Xiaomi devices, Spillway declares package visibility for `com.miui.securitycenter` and `com.miui.powerkeeper` solely to open the relevant Autostart and Battery settings screens when you tap a setup shortcut.
- This list of installed apps and icon packs is never sent off your device.

### 3. Local Widget Configuration
- Your widget settings (selected apps, group order, collapsibility, custom labels, icon style/overrides, size, alignment, colors, and background) are stored solely in Spillway's private local app storage on your device (`filesDir/widgets/`).
- Deleting a widget removes its local configuration file. Uninstalling Spillway deletes all local app data.

### 4. Battery Optimization Exemption (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`)
- Optionally, Spillway offers a shortcut to request unrestricted battery usage so aggressive OEM background limits do not interrupt live notification updates for your widget. This permission does not access any personal data.

---

## Android Backup

Spillway currently declares `android:allowBackup="true"` in its manifest, which allows Android's standard OS-level backup/device-transfer mechanism to include private local widget configuration files according to your device's system backup settings. Spillway itself has no servers and never receives or views any backup data. You can manage or disable Android backup at any time in your device settings.

*(Note for publisher: Before launch, review `app/src/main/res/xml/backup_rules.xml` and `app/src/main/res/xml/data_extraction_rules.xml` to decide whether you want to keep cloud backup enabled for widget configs or explicitly exclude files. If you set `android:allowBackup="false"`, update this section accordingly.)*

---

## Data Sharing, Third Parties, and External Processing

- **No data collection:** Spillway collects no personal or non-personal data.
- **No data sharing:** Nothing is shared with the developer, advertisers, analytics providers, or any other third party.
- **No external processing:** No servers or cloud services are used. All app logic runs locally on your device.

---

## Open Source Verification

Spillway is free and open source under `[LICENSE_NAME]`. Anyone can review the source code and Android manifest at `[GITHUB_REPO_URL]` to verify that the app contains no networking code, analytics SDKs, or hidden data collection.

---

## Children's Privacy

Spillway does not knowingly collect any personal information from anyone, including children under the age of 13. Because the app operates completely offline with no data collection, no personal information is gathered from any user.

---

## Changes to This Policy

If Spillway's functionality or data handling ever changes in a future update, this privacy policy will be updated and the effective date above will change accordingly.

---

## Contact

If you have questions about this privacy policy or Spillway, contact:

- **David Mulder**
- **Email:** `david@apriol.com`
