# Widget Layout, Partial Collapse & XXS–XXL Sizing

## 1. Visual Grid & Alignment Axis

Every row in the widget shares a strict left vertical icon axis so vertical app rows, expanded notification blocks, and collapsed horizontal icon rows line up pixel-for-pixel:

- **Outer row padding**: `paddingStart = rowHorizontalPaddingDp`, `paddingEnd = rowHorizontalPaddingDp`, `paddingTop = rowVerticalPaddingDp`, `paddingBottom = rowVerticalPaddingDp`.
- **Primary left icon slot**: `iconSlotDp × iconSlotDp` `FrameLayout` containing a centered `iconSizeDp × iconSizeDp` `ImageView`.
- **Text column offset**: `marginStart = textGapDp` on both `app_label` (in `StandardAppRow`) and `notif_text_column` (in `NotificationAppRow`), so app labels and stacked notification titles always start on the exact same vertical x-coordinate.
- **Notification vertical centering**: In `widget_item_notif_*.xml`, both `icon_touch_target` and `notif_text_column` use `android:layout_gravity="center_vertical"`. Unused lines (`notif_line_2`..`notif_line_10`) are set to `View.GONE`, automatically centering the app icon beside 1–10 single-line notifications.
- **Invisible groups**: Groups have no headers, no dividers, and zero extra vertical margin/padding between adjacent groups.

---

## 2. Partial Collapsible Group Rules (`WidgetRowBuilder.kt`)

For each `AppGroup` in `config.groups`:

1. **Non-collapsible (`isCollapsible = false`)**:
   - Every app renders vertically in configured order as either `StandardAppRow` (`0` notifications) or `NotificationAppRow` (`1+` notifications).
2. **Collapsible (`isCollapsible = true`)**:
   - Partition `group.apps` into `notifyingApps` (`>= 1` filtered notifications) and `quietApps` (`0` filtered notifications), preserving user order within each partition.
   - Render every app in `notifyingApps` first as a full `NotificationAppRow`.
   - Render `quietApps`:
     - **If `quietApps.size == 1`**: Render as a `StandardAppRow` (`[App Icon] [App Label]`). A single app already occupies a full vertical row, so collapsing it alone into an icon-only row saves zero height and makes the label look missing.
     - **If `quietApps.size >= 2`**: Chunk by `iconsPerRow` into left-aligned `CollapsedIconsRow` items (`widget_item_collapsed_row.xml`, supporting up to `MAX_COLLAPSED_SLOTS_PER_ROW = 12` horizontal slots).

### Horizontal Wrapping Formula
Given `minWidthDp` from `AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH` (fallback `260dp` if `0`):
```
contentWidth = max(iconSlotDp, minWidthDp - 2 * rowHorizontalPaddingDp)
iconsPerRow  = clamp(1 + floor((contentWidth - iconSlotDp) / (iconSlotDp + collapsedGapDp)), 1, 12)
```
`SpillwayWidgetReceiver.onAppWidgetOptionsChanged` triggers `WidgetRenderer.updateWidget` immediately when the user resizes the widget on the home screen.

---

## 3. `XXS`–`XXL` Sizing Scale (`WidgetSize`)

`XS` preserves the original compact baseline metrics; `M` is the default for new widgets. All sizing is applied dynamically via Android 37 `RemoteViews` layout setters (`setViewLayoutWidth`, `setViewLayoutHeight`, `setViewLayoutMargin`, `setViewPadding`, `setTextViewTextSize`):

| Tier | `iconSizeDp` | `iconSlotDp` | `collapsedGapDp` | `textGapDp` | `rowHPadDp` | `rowVPadDp` | `labelSp` | `notifSp` | `notifLineVPadDp` | `statusIconDp` |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **XXS** | 32 | 36 | 6 | 10 | 6 | 3 | 13.5 | 12.0 | 1.5 | 22 |
| **XS** | 40 | 44 | 8 | 12 | 8 | 4 | 15.5 | 13.5 | 2.0 | 26 |
| **S** | 46 | 50 | 9 | 13 | 8 | 5 | 17.5 | 15.0 | 2.5 | 30 |
| **M** *(default)* | 52 | 56 | 10 | 14 | 10 | 6 | 19.5 | 16.5 | 3.0 | 34 |
| **L** | 58 | 62 | 11 | 16 | 10 | 7 | 22.0 | 18.5 | 3.5 | 38 |
| **XL** | 66 | 70 | 12 | 18 | 12 | 8 | 24.5 | 20.5 | 4.0 | 42 |
| **XXL** | 74 | 78 | 14 | 20 | 12 | 10 | 27.5 | 23.0 | 4.5 | 48 |

---

## 4. Text & Drop-Shadow XML Themes (`res/values/styles.xml`)

Because `RemoteViews` does not expose a runtime `setShadowLayer` setter on `TextView`, drop shadows are defined in 4 static XML style pairs for each row family (`widget_item_app_*`, `widget_item_notif_*`, `widget_item_status_*`):
- `white_black`: White text (`#FFFFFFFF`) + dark drop shadow (`#D9000000`, `radius=3.5`, `dy=1`)
- `white_white`: White text (`#FFFFFFFF`) + light glow shadow (`#B3FFFFFF`, `radius=3.5`, `dy=1`)
- `black_white`: Near-black text (`#FF111111`) + bright drop shadow (`#E6FFFFFF`, `radius=3.5`, `dy=1`)
- `black_black`: Near-black text (`#FF111111`) + soft dark shadow (`#73000000`, `radius=3.0`, `dy=1`)

Within any single widget instance, its `(textColor, shadowColor)` pair is constant, so at most 4 distinct layout resource IDs ever appear in its `RemoteCollectionItems` (`COLLECTION_VIEW_TYPE_COUNT = 4`). Keeping `setViewTypeCount(4)` constant prevents `ListView` adapter resets when notifications appear or clear.

---

## 5. Custom & System Fonts (`WidgetFont`)

Android `RemoteViews` has no runtime `setTypeface()` or `setFontFamily()` setter, and launcher processes such as Xiaomi HyperOS (`com.miui.home`) ignore cross-process XML `android:fontFamily="@font/..."` references. Spillway uses a hybrid strategy across **5 system fonts** (`Default`, `Serif`, `Monospace`, `Sans Condensed`, `Sans Light`) and **8 bundled Google Fonts** (`Syne`, `Syne Mono`, `Syne Tactile`, `Inter`, `VT323`, `Cormorant SC`, `Fraunces`, `Fredoka`):
- **System fonts (`!isBundled`)**: Rendered natively as `TextView` via `generateWidgetFontLayouts` (`app/build/generated/res/widgetFonts/`) and R8-safe `WidgetFontLayouts`.
- **Bundled Google Fonts (`isBundled`)**: Rasterized inside Spillway's own process by `TextBitmapRenderer` (`StaticLayout` + `TextPaint` + `LruCache`) into tight `ARGB_8888` bitmaps inside the 6 `widget_item_{app,notif,status}_bitmap[_right].xml` layouts, preserving real bold/regular spans, drop shadows, custom colors, and `ellipsize="end"` truncation on every launcher.
- **Bundled TTFs & `<font-family>` XMLs**: Committed in `app/src/main/res/font/` (with OFL licenses in `docs/font-licenses/`) so builds and F-Droid remain 100% offline. Refresh via `./gradlew fetchFonts`.
- **`COLLECTION_VIEW_TYPE_COUNT = 4` unchanged**: Each widget instance uses a single font at a time.

---

## 6. `RemoteCollectionItems` `stableId` Rule

Android's `RemoteCollectionItemsAdapter` and OEM launchers (including Xiaomi `com.miui.home`) aggressively cache child views keyed by `itemId` when `setHasStableIds(true)` is enabled.
- **Unchanged rows** must produce the same 64-bit positive `stableId` so scroll offset stays anchored.
- **Mutated rows** MUST produce a new `stableId`! Always include:
  - `CollapsedIconsRow`: `groupId`, `chunkIndex`, `config.size`, and `chunk.joinToString(",") { it.uniqueKey }`.
  - `NotificationAppRow`: `groupId`, `appIndex`, `app.uniqueKey`, `styleKey`, `totalCount`, and visible `(sbnKey, title, body)` tuples.
  - `StandardAppRow`: `groupId`, `appIndex`, `app.uniqueKey`, and `styleKey`.
