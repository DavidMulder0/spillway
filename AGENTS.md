# Spillway — Agent Guidelines

Spillway is an **Android 17 (`minSdk = 37`, `targetSdk = 37`, `compileSdk = 37.0`)** home screen widget targeting **Xiaomi HyperOS**. It replicates Niagara Launcher's minimalist, scrollable, 100% transparent app-and-notification list inside an Android `AppWidget`.

---

## Quick Commands

- **Run unit tests & assemble fast APK (default build required after each change ready for testing — link it in the reply)**:
  ```bash
  ./gradlew testDebugUnitTest assembleFast
  ```
  *(Output APK: `app/build/outputs/apk/fast/app-fast.apk`)*
- **Assemble release APK (for actual releases only, not routine testing)**:
  ```bash
  ./gradlew assembleRelease
  ```
  *(Output APK: `app/build/outputs/apk/release/app-release.apk`)*
- **Build types**:
  - `fast` *(default for development/testing — do not use `assembleDebug`)*: initialized from `release` (same `applicationId`, release signing key, and `isDebuggable = false`, so it updates the live app on device in place without losing data/widgets and runs at release-like speed), but disables R8 minification/optimization and resource shrinking (`isMinifyEnabled = false`, `isShrinkResources = false`) for much faster rebuilds.
  - `release`: full R8 optimization (`proguard-android-optimize.txt`), minification, and resource shrinking. Slow on Compose + Material 3; use only for final release builds.
  - `debug`: `debuggable = true` with debug signing and `debugImplementation` tooling; won't install over a release-signed app without uninstalling.
- **Install onto a connected Xiaomi / Android 17 device**:
  ```bash
  ./gradlew installFast
  ```
- **Local Toolchain**:
  - OpenJDK 21: `/opt/homebrew/opt/openjdk@21` — configure via `JAVA_HOME` or `~/.gradle/gradle.properties`. **Never** commit `org.gradle.java.home` or other machine-specific paths to the repo's `gradle.properties` (breaks Linux/CI/F-Droid builds).
  - Android SDK: `~/Library/Android/sdk` (`platforms/android-37.0`, `build-tools/37.0.0`, `platform-tools`)
  - Android CLI: `~/.local/bin/android`

---

## Core Architectural Invariants (Do Not Break)

1. **Android 17 Only (`API 37.0`)**: Do not add legacy compatibility shims for Android 16 or older. Use modern API 37 `RemoteViews.RemoteCollectionItems` (`setRemoteAdapter(viewId, RemoteCollectionItems)`) — never the deprecated `RemoteViewsService` / `RemoteViewsFactory`.
2. **Native XML `RemoteViews` (Not Jetpack Glance)**: Native `TextView` XML styles are intentionally used instead of Glance so we get real drop shadows (`android:shadowRadius`, `android:shadowColor`), single-`TextView` mixed bold-title + regular-body `SpannableStringBuilder` truncation (`ellipsize="end"`), and dynamic sizing (`setViewLayoutWidth` / `Height` / `Margin` / `Padding`, `setTextViewTextSize`).
3. **Purely Invisible Groups**: Groups exist only for ordering and collapsibility in the config editor. Never render group headers, dividers, or extra inter-group vertical spacing in the widget unless explicitly requested.
4. **Partial Collapsible Group Expansion**:
   - Apps with active filtered notifications pull out into vertical `NotificationAppRow` items (up to 3 newest single-line rows beside a vertically centered app icon, plus a corner count badge when `>3` notifications exist).
   - If **`2+`** quiet apps remain in a collapsible group, pack them horizontally side-by-side into left-aligned `CollapsedIconsRow` chunks wrapped to widget width.
   - If **`1`** quiet app remains in a collapsible group, render it as a `StandardAppRow` (`[App Icon] [App Label]`) — never leave a single orphan icon on its own row without a label.
5. **Content-Aware `stableId`s**: Because `RemoteCollectionItems` uses `setHasStableIds(true)`, every `WidgetRow.stableId` in `WidgetRowBuilder` **must** incorporate the row's content & style fingerprint (apps in chunk, notification keys/text/count, `WidgetSize`, and text/shadow `ToneColor`) so Android/HyperOS `ListView` rebinds changed rows immediately instead of recycling stale cached views.
6. **Zero-Latency Click Dismissal on Xiaomi HyperOS**:
   - Clicking a notification row routes through `WidgetActionActivity` (`Theme.NoDisplay`), which **synchronously** removes the notification optimistically from `NotificationRepository` (with a short tombstone), updates all widgets (`0ms`), cancels the `StatusBarNotification`, and fires `contentIntent` with `ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS` *before* the target app takes the foreground and HyperOS freezes background coroutines.

---

## Detailed Documentation (`.agents/docs/`)

Read the relevant reference doc in `.agents/docs/` before modifying widget rendering, sizing, notification filtering, or HyperOS behavior:

- [Architecture & Package Map](.agents/docs/architecture.md) — End-to-end component responsibilities, data persistence, and package layout.
- [Widget Layout, Partial Collapse & XXS–XXL Sizing](.agents/docs/widget-layout-and-sizing.md) — Horizontal grid math, `XXS`–`XXL` sizing metrics, themed XML layouts, icon bitmap caching, and `stableId` rules.
- [Notifications, BAL Deep-Links & Xiaomi HyperOS](.agents/docs/notifications-and-xiaomi-hyperos.md) — Strict smart filtering rules, `0ms` optimistic dismissal + tombstones, Dual Apps/Work Profile isolation, and HyperOS / Play Protect quirks.
- [App Icon & Asset Workflow](.agents/docs/app-icon-and-assets.md) — Adaptive icon layers, framing/viewport opacity checks, gradient background colors, legacy webp status, and macOS asset tooling quirks.
