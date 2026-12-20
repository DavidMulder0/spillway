# Spillway Architecture & Package Map

## System Overview

Spillway mirrors Niagara Launcher's core home-screen flow inside an Android 17 scrollable widget:
1. Users configure independent widget instances (`appWidgetId`), organizing launchable apps into ordered **Groups** (each optionally **Collapsible**), choosing a size tier (`XXS`–`XXL`), and selecting **White/Black text** + **Black/White drop shadow**.
2. `SpillwayNotificationService` (`NotificationListenerService`) listens to system notifications, applies strict smart filtering via `NotificationFilter`, and maintains live state in `NotificationRepository`.
3. `WidgetRowBuilder` flattens groups + live notification summaries into a deterministic list of `WidgetRow` items, which `WidgetRenderer` pushes into a transparent `ListView` via `RemoteViews.RemoteCollectionItems`.
4. All widget taps route through `PendingIntentTemplate` -> `WidgetActionActivity` (`@android:style/Theme.NoDisplay`), which executes app launches or Android 17 BAL-compliant notification deep-links.

```
SpillwayNotificationService ──► NotificationFilter ──► NotificationRepository
                                                               │
WidgetEditorScreen (Compose) ──► WidgetConfigStore ────────────┼──► WidgetRowBuilder
                                                               │          │
                                                               ▼          ▼
       LauncherApps / PendingIntent.send ◄── WidgetActionActivity ◄── WidgetRenderer (RemoteCollectionItems)
```

---

## Source Layout (`app/src/main/kotlin/com/spillway/`)

### `model/`
- `WidgetConfig.kt`:
  - `ToneColor` (`WHITE`, `BLACK`)
  - `WidgetSize` (`XXS`, `XS`, `S`, `M`, `L`, `XL`, `XXL` — `XS` is the compact `40dp`/`15.5sp` baseline; `M` is the default)
  - `AppEntry(packageName, activityName, userSerialNumber, cachedLabel)` & `PackageProfileKey`
  - `AppGroup(id, name, isCollapsible, apps)`
  - `WidgetConfig(appWidgetId, textColor, shadowColor, size, groups)`

### `data/`
- `WidgetConfigStore.kt`: Atomic write-temp-and-rename JSON persistence in `filesDir/widgets/widget_<appWidgetId>.json`. Automatically deletes orphaned files on `SpillwayWidgetReceiver.onDeleted`.
- `InstalledAppsRepository.kt`: Uses `LauncherApps.getActivityList(null, profile)` across all `UserManager.userProfiles` so main profile apps, Work Profile apps, and Xiaomi Dual Apps (`UserHandle` 999) are discovered with profile-badged icons and locale-aware `Collator` sorting.

### `notification/`
- `NotificationFilter.kt`: Pure JVM-testable filtering, whitespace/zero-width normalization, deduplication, and top-3 summarization (`AppNotificationSummary` retains `allNotifications` so optimistic click-dismissal promotes the 4th notification immediately when `>3` exist).
- `NotificationRepository.kt`: Holds `StateFlow<Map<PackageProfileKey, AppNotificationSummary>>`, live `NotificationActionTarget` intents, `2.5s` dismissal tombstones, and `pendingDismissKeys` for cold-start resilience.
- `SpillwayNotificationService.kt`: Lifecycle-managed `NotificationListenerService` with `0ms` immediate sync on `onNotificationRemoved` and `40ms` leading-edge coalescing on `onNotificationPosted`.

### `widget/`
- `WidgetRowBuilder.kt`: Pure JVM-testable flattening engine producing `PermissionWarningRow`, `EmptyConfigRow`, `StandardAppRow`, `NotificationAppRow`, and `CollapsedIconsRow` with content-aware 64-bit FNV-1a `stableId`s.
- `IconBadgeRenderer.kt`: Renders badged `LauncherApps` drawables at exact `size.iconSizeDp * density` pixel dimensions (capped at `192px` to stay well inside `RemoteViews` Binder parcel limits), cached in an in-memory `LruCache`, with a proportionally scaled corner count pill (`4`..`9+`) when `totalCount > 3`.
- `WidgetRenderer.kt`: Builds `RemoteViews.RemoteCollectionItems` (`setHasStableIds(true)`, `setViewTypeCount(4)`), applies dynamic Android 37 `RemoteViews` sizing, formats mixed bold/regular notification lines via `SpannableStringBuilder`, and attaches `PendingIntentTemplate`.
- `WidgetActionActivity.kt`: Zero-UI foreground trampoline handling `LAUNCH_APP`, `OPEN_NOTIFICATION`, `REQUEST_PERMISSION`, and `EDIT_WIDGET`.
- `SpillwayWidgetReceiver.kt`: `AppWidgetProvider` handling `onUpdate`, `onEnabled`, `onAppWidgetOptionsChanged` (re-wraps horizontal icon rows immediately on widget resize), and `onDeleted`.
- `PackageChangeReceiver.kt`: Evicts `IconBadgeRenderer` cache and refreshes widgets when packages are added, changed, replaced, or removed.

### `ui/`
- `MainActivity.kt`: Opens directly into `WidgetEditorScreen` when exactly 1 widget is placed on the home screen (with an `"All Widgets"` button to reach the dashboard), or shows the placed-widgets dashboard when `0` or `2+` widgets exist.
- `WidgetConfigActivity.kt`: Standard `APPWIDGET_CONFIGURE` & `reconfigurable` host entry point.
- `editor/WidgetEditorScreen.kt`: Compose editor featuring Xiaomi setup card, `XXS`–`XXL` size slider + pills, White/Black text & drop-shadow toggles, true-scale dual-tone wallpaper preview, and drag-and-drop group/app cards with `Sort A–Z`.
- `editor/AppPickerSheet.kt`: Full-height searchable multi-select `ModalBottomSheet` preserving existing manual order of selected apps.
- `components/DragReorderColumn.kt`: Dedicated drag-handle (`detectDragGestures`) vertical reorderable list that never conflicts with page scrolling.
- `components/AppIconImage.kt`: Off-main-thread Compose `ImageBitmap` loader backed by `IconBadgeRenderer`.
- `xiaomi/XiaomiSetupCard.kt`: `ON_RESUME`-reactive status checks and deep-links for Notification Access, Unrestricted Battery, and Xiaomi HyperOS Background Autostart.

---

## Unit Test Suite (`app/src/test/kotlin/com/spillway/`)

- `notification/NotificationFilterTest.kt`: Filtering rules, whitespace & zero-width character stripping, top-3 newest sorting + overflow count, and Xiaomi Dual Apps `userSerialNumber` isolation.
- `notification/NotificationRepositoryTest.kt`: One-by-one optimistic click dismissal, 4th-notification promotion, immediate collapse to empty, and tombstone protection against stale sync resurrection.
- `widget/WidgetRowBuilderTest.kt`: Permission warning visibility, vertical app/notification switching, width-and-size icon wrapping across `XXS`–`XXL`, partial group expansion, lone quiet app label preservation, and content-aware `stableId` invalidation.
- `data/WidgetConfigStoreTest.kt`: Multi-widget atomic persistence, deletion cleanup, and backward-compatible JSON deserialization.
