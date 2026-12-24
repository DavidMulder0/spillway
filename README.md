# Spillway

A minimalist, Niagara-style app and notification list as a transparent Android home screen widget.

[![License: AGPL-3.0](https://img.shields.io/badge/License-AGPL%203.0-blue.svg)](LICENSE)
![Android 17+](https://img.shields.io/badge/Android-17%2B%20(API%2037)-3DDC84)

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1_en-US.jpeg" alt="Spillway home screen example" width="300" />
</p>

## Why (and the name)

Third-party launchers on some Android skins—especially Xiaomi HyperOS—break gesture navigation, animations, and recents switching. Spillway keeps your stock launcher intact while putting a calm, scrollable vertical list of your favorite apps and live notifications directly on top of your wallpaper.

*(And yes, the name **Spillway** is a play on Niagara — a spillway is what channels water cleanly alongside a dam or waterfall.)*

## How it works

- **Add a widget** to your home screen, sized however you like.
- **Configure it with your apps** inside Spillway's editor, organized into ordered groups.
- **Quiet apps stay tucked away** — collapsible groups pack apps without notifications into compact rows of icons.
- **Notifications pull apps out** — when an app has an active notification, it expands with up to 3 preview lines beside its icon. Tap to open the app and clear the notification at once.
- **Style it to match your wallpaper** — adjust size (`XXS`–`XXL`), alignment, text/shadow contrast, background, and icons (including icon packs, monochrome tints, and per-app renames).
- **Place as many as you want** — each widget has its own independent layout, including support for Work Profile and Dual Apps.

## Privacy

Spillway is **100% offline**:

- No `INTERNET` permission — it cannot connect to the network.
- No ads, accounts, analytics, or trackers.
- Notifications are held in memory only to render the widget; they are never written to disk or sent anywhere.

## Requirements

- **Android 17 (API 37.0)** (`minSdk = 37`, `targetSdk = 37`)
- **JDK 21** (OpenJDK 21) to build from source

## Building & Testing

```bash
# Run unit tests and assemble the debug APK
./gradlew testDebugUnitTest assembleDebug

# Install onto a connected Android 17 device
./gradlew installDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Architecture Overview

```text
SpillwayNotificationService ──► NotificationFilter ──► NotificationRepository
                                                               │
WidgetEditorScreen (Compose) ──► WidgetConfigStore ────────────┼──► WidgetRowBuilder
                                                               │          │
                                                               ▼          ▼
       LauncherApps / PendingIntent.send ◄── WidgetActionActivity ◄── WidgetRenderer (RemoteCollectionItems)
```

For contributor details, see [AGENTS.md](AGENTS.md) and the docs under [`.agents/docs/`](.agents/docs/).

## License

Spillway is licensed under the [GNU Affero General Public License v3.0](LICENSE) (AGPL-3.0).

---

*Disclaimer: Spillway is an independent, fan-inspired project and is not affiliated with, endorsed by, or connected to Niagara Launcher.*
