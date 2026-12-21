# App Icon & Asset Workflow

Reference for updating Spillway's adaptive launcher icon and processing image assets in this repository.

---

## Icon Resource Structure

| Resource | Details |
| :--- | :--- |
| `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` | Adaptive icon referencing `@drawable/ic_launcher_background`, `@drawable/ic_launcher_foreground`, and `@drawable/ic_launcher_mono`. |
| `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml` | Same adaptive icon layers as `ic_launcher.xml`. |
| `app/src/main/res/drawable/ic_launcher_background.png` | `1024×1024` full-bleed opaque PNG gradient background layer (converted from `2000×2000` source JPG). Gives true parallax with no black corners. |
| `app/src/main/res/drawable/ic_launcher_foreground.xml` | `<inset android:inset="5%">` wrapping `ic_launcher_foreground_art` (scales artwork to `90%` so it fits comfortably inside the `66dp` safe zone with parallax margin). |
| `app/src/main/res/drawable/ic_launcher_foreground_art.png` | `1024×1024` 8-bit RGBA PNG containing only the transparent-background spillway slide artwork (centered at `(0.5, 0.5)`). |
| `app/src/main/res/drawable/ic_launcher_mono.xml` | `<inset android:inset="18%">` wrapping `ic_launcher_mono_art`. |
| `app/src/main/res/drawable/ic_launcher_mono_art.png` | `432×432` 8-bit RGBA PNG monochrome silhouette of the spillway slide (no background bars). |
| `app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher{,_round}.webp` | Legacy template Android Studio icons (`48`–`192px`). Unused on API 37 because `mipmap-anydpi-v26` takes precedence. |

> Never keep two drawables with the same base name and different extensions (e.g. `.xml` and `.png`) in `res/drawable/` — Android resource merging forbids duplicate resource names.

---

## Adaptive Icon Framing & Safe Zone

- On Android's `108dp × 108dp` adaptive icon canvas:
  - Visible masked viewport: **`72dp × 72dp`** (`36dp` radius).
  - Strict safe zone circle: **`66dp × 66dp`** (`33dp` radius).
- Raw `ic_launcher_foreground_art.png` measurements (at `2000×2000` source scale):
  - Opaque bounds: `x=[496, 1502], y=[476, 1522]` (`1007×1047px`, `50.4% × 52.4%`, or **`54.4dp × 56.5dp`**).
  - Center: `(999, 999)` — dead-centered on `(1000, 1000)`.
  - Diagonal max radius: **`34.6dp`** (`640.7px` at `(1494, 1408)`), which exceeds the `33dp` safe zone by `1.6dp` and can clip slightly during circular masking or parallax.
- With `<inset android:inset="5%">` in `ic_launcher_foreground.xml` (`0.90×` scale):
  - Effective bounds: **`49.0dp × 50.9dp`**.
  - Effective diagonal max radius: **`31.1dp`** (`1.9dp` margin inside the `33dp` safe zone, `4.9dp` inside the `36dp` viewport edge).

---

## Local Asset Tooling (macOS)

- **Resizing / converting images**: Use built-in `sips` (preserves alpha channel and produces clean resampling):
  ```bash
  sips -s format png -z 1024 1024 bg.jpg --out app/src/main/res/drawable/ic_launcher_background.png
  sips -z 1024 1024 fg.png --out app/src/main/res/drawable/ic_launcher_foreground_art.png
  ```
- **Available / unavailable image tools**:
  - Available: `sips`, `cwebp`, `file`, `python3` (stdlib only).
  - Not installed: ImageMagick (`magick`/`convert`), `ffmpeg`, Python Pillow (`PIL`).
- **Inspecting PNG pixels without Pillow**: Use Python stdlib `struct` + `zlib` to decode `IHDR`/`IDAT` scanlines directly. Avoid `swift -e` inside the sandbox — it fails trying to write the clang `ModuleCache` under `/var/folders/...`.
- **Gradle in sandbox**: `./gradlew` requires access to `~/.gradle/wrapper/dists/` for wrapper lock files and will fail with `Operation not permitted` in standard sandbox mode.
