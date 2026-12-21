# Notifications, BAL Deep-Links & Xiaomi HyperOS

## 1. Strict Smart Notification Filter (`NotificationFilter.kt`)

A `StatusBarNotification` only counts toward expanding an app if it passes all 5 checks:
1. **Not a Group Summary**: `(flags and Notification.FLAG_GROUP_SUMMARY) == 0` (eliminates duplicate `"3 new messages"` container rows from WhatsApp/Gmail/Photos).
2. **Not Ongoing or Foreground Service**: `!sbn.isOngoing`, `(flags and FLAG_ONGOING_EVENT) == 0`, and `(flags and FLAG_FOREGROUND_SERVICE) == 0`.
3. **Not Media Playback Controls**: `category != Notification.CATEGORY_TRANSPORT` and `!extras.containsKey(Notification.EXTRA_MEDIA_SESSION)`.
4. **Not Silent / Ambient**: `ranking.importance > NotificationManager.IMPORTANCE_MIN` and `!ranking.isAmbient`.
5. **Has Visible Text**:
   - Extracts `CharSequence` (`getCharSequence`, never `getString`, because apps pass `Spanned` titles/bodies) from `EXTRA_CONVERSATION_TITLE` + `EXTRA_TITLE` / `EXTRA_TITLE_BIG` and `EXTRA_TEXT` / `EXTRA_BIG_TEXT` / `EXTRA_SUMMARY_TEXT`.
   - Collapses multiline whitespace and strips zero-width / format / control characters (`\u200B`, `\uFEFF`, `CharCategory.FORMAT`, `CharCategory.CONTROL`). Rejects notifications where both normalized `title` and `body` are empty.

Valid notifications per `PackageProfileKey(packageName, userSerialNumber)` are sorted by `postTime` descending, deduplicated by `(title, body)`, and summarized with `topNotifications` (max 10; per-app display limit configurable `0..10`, default `3`) and `totalCount`.

---

## 2. Zero-Latency (`0ms`) Click Dismissal & Xiaomi HyperOS Freezer Mitigation

Xiaomi HyperOS (Android 17) uses aggressive cached-app `cgroup` freezing ("PowerKeeper") and pauses `com.miui.home` immediately when a target app opens from a widget tap. Waiting on a trailing debounce coroutine or waiting for the target app (e.g., Google Photos) to mark a notification read in the background causes multi-second widget collapse delays.

Spillway eliminates this delay via a three-part pipeline:
1. **Synchronous Optimistic Dismissal in `WidgetActionActivity`**:
   - When the user taps a notification row (`OPEN_NOTIFICATION`), `WidgetActionActivity` runs with **foreground Activity priority** while `com.miui.home` is still visible.
   - If the notification is clearable (`sbn.isClearable`), it **synchronously**:
     1. Calls `NotificationRepository.removeNotificationOptimistically(sbnKey)` (which immediately promotes the next overflow notification if `>10` existed, or drops the app to `0` notifications and records a `2,500ms` tombstone so an in-flight background sync cannot resurrect it).
     2. Calls `WidgetRenderer.updateAllWidgets(applicationContext)` on the tap frame (`0ms`).
     3. Calls `SpillwayNotificationService.dismissNotificationSafely(sbnKey)` (cancelling both `sbnKey` and any identical-text duplicate SBNs from the same package/profile, or queueing `enqueuePendingDismiss` + `requestRebind` if the service was cold-killed).
2. **Zero-Delay Removal Sync in `SpillwayNotificationService`**:
   - `onNotificationRemoved` runs `performSync` immediately with **no `delay(...)`**, ensuring shade swipe-dismissals also update widgets before background throttling can intervene.
   - `onNotificationPosted` / `onNotificationRankingUpdate` execute immediately on the leading edge (`0ms`) and only coalesce follow-up bursts arriving within `40ms`.
3. **Android 17 Background Activity Launch (BAL) Compliance**:
   - `WidgetRenderer` binds an explicit `PendingIntentTemplate` (`FLAG_UPDATE_CURRENT or FLAG_MUTABLE`) to `WidgetActionActivity`.
   - When sending a third-party notification's `contentIntent`, `WidgetActionActivity` attaches:
     ```kotlin
     ActivityOptions.makeBasic().apply {
         setPendingIntentBackgroundActivityStartMode(
             ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
         )
     }.toBundle()
     ```
     If `contentIntent` is absent or `CanceledException` is thrown, it falls back gracefully to `LauncherApps.startMainActivity`.

---

## 3. Xiaomi Dual Apps & Work Profile Support

Xiaomi "Dual Apps" (cloned apps on user profile `999`) and Android Work Profiles / Private Space post notifications under distinct `UserHandle`s.
- Both `InstalledAppsRepository` and `SpillwayNotificationService` resolve `UserManager.getSerialNumberForUser(userHandle)` and key apps/notifications by `(packageName, userSerialNumber)`.
- Cloned apps display a `"Clone/Work"` badge in `AppPickerSheet`, render their system-badged icon via `LauncherActivityInfo.getBadgedIcon`, and never cross-contaminate notifications with the primary app instance.

---

## 4. Xiaomi HyperOS Permissions & Google Play Protect Notes

- **In-Widget Self-Healing Warning**: `WidgetRowBuilder` prepends `PermissionWarningRow` *only* when `NotificationManager.isNotificationListenerAccessGranted(...)` returns `false`.
- **HyperOS Background Checklist (`XiaomiSetupCard.kt`)**:
  1. **Notification Access** (`Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS` with `:settings:fragment_args_key` highlighting `SpillwayNotificationService`).
  2. **Battery: Unrestricted** (`Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`).
  3. **Xiaomi Background Autostart** (`miui.intent.action.OP_AUTO_START` / `com.miui.securitycenter` `AutoStartManagementActivity`, falling back to `ACTION_APPLICATION_DETAILS_SETTINGS`).
- **Google Play Protect on Local Builds**:
  - Android 15–17 Play Protect Fraud Protection flags unpublished local debug APKs that declare `BIND_NOTIFICATION_LISTENER_SERVICE`. If Play Protect shows *"App blocked to protect your device"* without an *"Install anyway"* link under *More details*, temporarily **Pause** *Scan apps with Play Protect* in Google Play Store → Profile → Play Protect → Settings gear, install via `./gradlew installDebug`, and grant Notification Access.
