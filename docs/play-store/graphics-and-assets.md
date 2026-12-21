# Google Play Store Graphics & Asset Specifications — Spillway

## Required Visual Assets

| Asset | Dimensions | Format | Max Size | Notes |
| --- | --- | --- | --- | --- |
| **App icon** | `512 × 512 px` | 32-bit PNG (with alpha or opaque) | 1 MB | Full square — Google Play applies the rounded mask automatically. Export from your adaptive icon art (`ic_launcher_foreground_art.png` + `ic_launcher_background.png`). |
| **Feature graphic** | `1024 × 500 px` | JPEG or 24-bit PNG (no alpha) | 15 MB | Keep key text/logo centered inside the safe zone (avoid the outer ~10% edges). |
| **Phone screenshots** | 2 to 8 images, `9:16` or `16:9`, min side ≥ 320 px, max side ≤ 3840 px | JPEG or 24-bit PNG (no alpha) | 8 MB each | Recommended: `1080 × 1920 px` or native phone resolution (`1080 × 2400 px` / `1220 × 2712 px` portrait). |

*(Optional: Tablet / Chromebook screenshots only if you want tablet featuring; Spillway is primarily a phone home-screen widget.)*

---

## Recommended Phone Screenshot Sequence (6 Shots)

Capture clean screenshots using a minimal wallpaper (no personal emails, real contacts, or private messages visible—use sample/test notifications).

1. **Hero — Minimalist Home Screen**
   - Full home screen showing Spillway transparently layered over a calm dark wallpaper with white text, subtle drop shadow, favorite apps, and 1–2 collapsed icon rows.
   - Suggested caption: *"Your favorite apps & notifications, right on your stock home screen"*

2. **Live Inline Notifications & Partial Collapse**
   - Same list with 2 apps popped out showing 1–3 single-line notification previews (one with the `4+` count badge) while quiet apps stay neatly grouped in compact horizontal rows.
   - Suggested caption: *"Quiet apps stay compact. Active apps pop out with live previews."*

3. **Right-Aligned & Light Wallpaper Mode**
   - Widget aligned to the right with black text (or translucent/opaque background) over a bright wallpaper.
   - Suggested caption: *"Left or right aligned. Any wallpaper, light or dark."*

4. **Icon Packs & Monochrome Styling**
   - Showcase the same widget using a clean monochrome icon style (Material You or matching text) or a popular third-party icon pack.
   - Suggested caption: *"System icons, icon packs, or Material You monochrome"*

5. **Widget Editor — Groups & Reordering**
   - In-app Compose editor showing drag-and-drop groups, collapsible toggles, and the XXS–XXL size slider.
   - Suggested caption: *"Invisible groups. Drag-and-drop order. XXS to XXL sizing."*

6. **Privacy & Setup (Trust Builder)**
   - In-app Privacy Statement / About sheet or HyperOS setup card highlighting 100% offline / no `INTERNET` permission.
   - Suggested caption: *"100% offline. No internet permission. No data collected."*

---

## Feature Graphic Direction (`1024 × 500 px`)

- Dark gradient background echoing `ic_launcher_background.png` so the icon and store page feel cohesive.
- Left side: Spillway icon + wordmark `"Spillway"` + concise tagline: *"Minimalist app & notification widget"*.
- Right side: Angled or clean straight phone cutout showing the transparent widget over a moody wallpaper.
- Avoid referencing "Niagara" or "Xiaomi" logos/trademarks in the graphic itself.

---

## Quick Privacy Check Before Uploading Screenshots

- Blur or replace any real names, message bodies, phone numbers, email addresses, or notification senders.
- Hide sensitive status bar icons if undesired (Demo Mode works well on Android).
