package com.spillway.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.spillway.R
import com.spillway.data.IconAliasStore
import com.spillway.data.IconPackFilter
import com.spillway.data.IconPackRepository
import com.spillway.data.InstalledAppsRepository
import com.spillway.model.ActionButtonMode
import com.spillway.model.AppEntry
import com.spillway.model.IconOverride
import com.spillway.model.IconShape
import com.spillway.model.IconStyle
import com.spillway.model.MonochromeTint
import com.spillway.model.SystemIconShape
import com.spillway.model.ToneColor
import com.spillway.model.WidgetSize
import com.spillway.model.toneForColorArgb
import kotlin.math.abs
import kotlin.math.roundToInt

object IconBadgeRenderer {

    private const val BASELINE_XS_ICON_DP = 40f

    // Cache rendered icon bitmaps keyed by (style, tone/night, uniqueKey, targetPixelSize)
    private val baseIconCache = object : LruCache<String, Bitmap>(128) {}

    fun clearCache() {
        synchronized(baseIconCache) {
            baseIconCache.evictAll()
        }
    }

    /**
     * Evicts only cached icon bitmaps associated with [packageName] (either as the app itself
     * or as an icon pack / per-app icon override provider).
     */
    fun clearCacheForPackage(packageName: String) {
        val appMarker = "|$packageName/"
        val packMarker = "pack:$packageName|"
        val overrideMarker = "ovr:$packageName/"
        synchronized(baseIconCache) {
            val keys = baseIconCache.snapshot().keys
            for (key in keys) {
                if (key.contains(appMarker) ||
                    key.startsWith(packMarker) ||
                    key.startsWith(overrideMarker)
                ) {
                    baseIconCache.remove(key)
                }
            }
        }
    }

    fun getAppIconBitmap(
        context: Context,
        entry: AppEntry,
        size: WidgetSize = WidgetSize.XS,
        totalNotificationCount: Int = 0,
        visibleNotificationCount: Int = totalNotificationCount,
        iconStyle: IconStyle = IconStyle.System(),
        textColor: ToneColor = ToneColor.WHITE,
        customTextColor: Int? = null,
        ignoreOverride: Boolean = false
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val densityDpi = context.resources.displayMetrics.densityDpi
        // Cap physical bitmap side to 192px so XXL widgets with many apps never exceed RemoteViews IPC parcel limits
        val sizePx = (size.iconSizeDp * density).roundToInt().coerceIn(28, 192)
        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val customColorKey = customTextColor?.toUInt()?.toString(16) ?: ""
        val styleKey = when (iconStyle) {
            is IconStyle.Monochrome -> "${iconStyle.cacheKey}:${textColor.name}:$customColorKey:${if (isNight) "D" else "L"}"
            is IconStyle.IconPack -> if (iconStyle.tintToTextColor) {
                "${iconStyle.cacheKey}:${textColor.name}:$customColorKey"
            } else {
                iconStyle.cacheKey
            }
            is IconStyle.System -> if (iconStyle.shape != SystemIconShape.DEFAULT) {
                "${iconStyle.cacheKey}:${if (isNight) "D" else "L"}"
            } else {
                iconStyle.cacheKey
            }
            else -> iconStyle.cacheKey
        }
        val effectiveOverride = if (ignoreOverride || iconStyle !is IconStyle.IconPack) null else entry.iconOverride
        val aliasVer = if (iconStyle is IconStyle.IconPack && !ignoreOverride) IconAliasStore.version() else 0L
        val overrideKey = effectiveOverride?.cacheKey ?: "noovr"
        val cacheKey = "$styleKey|$overrideKey|av$aliasVer|${entry.uniqueKey}@$sizePx"

        val baseBitmap = synchronized(baseIconCache) {
            baseIconCache.get(cacheKey)
        } ?: renderBaseIcon(
            context = context,
            entry = entry,
            sizePx = sizePx,
            densityDpi = densityDpi,
            iconStyle = iconStyle,
            textColor = textColor,
            customTextColor = customTextColor,
            isNight = isNight,
            ignoreOverride = ignoreOverride
        ).also { rendered ->
            synchronized(baseIconCache) {
                baseIconCache.put(cacheKey, rendered)
            }
        }

        if (totalNotificationCount <= visibleNotificationCount) {
            return baseBitmap
        }

        val badgeScale = (size.iconSizeDp / BASELINE_XS_ICON_DP).coerceIn(0.8f, 1.75f)
        return overlayOverflowCountBadge(baseBitmap, totalNotificationCount, density * badgeScale)
    }

    /**
     * Renders a folder icon bitmap, resolving in priority order:
     * 1. Explicit [folderIconOverride] from any icon pack
     * 2. Auto-discovered folder drawable from the widget's active [IconStyle.IconPack]
     * 3. Built-in [R.drawable.ic_folder_default] vector tinted to match text/monochrome style
     */
    fun getFolderIconBitmap(
        context: Context,
        groupId: String,
        folderIconOverride: IconOverride?,
        size: WidgetSize = WidgetSize.XS,
        totalNotificationCount: Int = 0,
        visibleNotificationCount: Int = totalNotificationCount,
        iconStyle: IconStyle = IconStyle.System(),
        textColor: ToneColor = ToneColor.WHITE,
        customTextColor: Int? = null,
        ignoreOverride: Boolean = false
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val densityDpi = context.resources.displayMetrics.densityDpi
        val sizePx = (size.iconSizeDp * density).roundToInt().coerceIn(28, 192)
        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val customColorKey = customTextColor?.toUInt()?.toString(16) ?: ""
        val styleKey = when (iconStyle) {
            is IconStyle.Monochrome -> "${iconStyle.cacheKey}:${textColor.name}:$customColorKey:${if (isNight) "D" else "L"}"
            is IconStyle.IconPack -> if (iconStyle.tintToTextColor) {
                "${iconStyle.cacheKey}:${textColor.name}:$customColorKey"
            } else {
                iconStyle.cacheKey
            }
            is IconStyle.System -> "${iconStyle.cacheKey}:${textColor.name}:$customColorKey"
            else -> iconStyle.cacheKey
        }
        val effectiveOverride = if (ignoreOverride || iconStyle !is IconStyle.IconPack) null else folderIconOverride
        val overrideKey = effectiveOverride?.cacheKey ?: "noovr"
        val cacheKey = "$styleKey|$overrideKey|folder:$groupId@$sizePx"

        val baseBitmap = synchronized(baseIconCache) {
            baseIconCache.get(cacheKey)
        } ?: renderBaseFolderIcon(
            context = context,
            folderIconOverride = effectiveOverride,
            sizePx = sizePx,
            densityDpi = densityDpi,
            iconStyle = iconStyle,
            textColor = textColor,
            customTextColor = customTextColor,
            isNight = isNight
        ).also { rendered ->
            synchronized(baseIconCache) {
                baseIconCache.put(cacheKey, rendered)
            }
        }

        if (totalNotificationCount <= visibleNotificationCount) {
            return baseBitmap
        }

        val badgeScale = (size.iconSizeDp / BASELINE_XS_ICON_DP).coerceIn(0.8f, 1.75f)
        return overlayOverflowCountBadge(baseBitmap, totalNotificationCount, density * badgeScale)
    }

    private fun renderBaseFolderIcon(
        context: Context,
        folderIconOverride: IconOverride?,
        sizePx: Int,
        densityDpi: Int,
        iconStyle: IconStyle,
        textColor: ToneColor,
        customTextColor: Int?,
        isNight: Boolean
    ): Bitmap {
        if (iconStyle is IconStyle.IconPack) {
            // 1. Same-pack override always wins over pack auto-detection
            if (folderIconOverride != null && folderIconOverride.packPackage == iconStyle.packageName) {
                val d = IconPackRepository.loadDrawableByName(
                    context,
                    folderIconOverride.packPackage,
                    folderIconOverride.drawableName,
                    densityDpi
                )
                if (d != null) {
                    return tintIfNeeded(drawDrawableToBitmap(d, sizePx), iconStyle.tintToTextColor, textColor, customTextColor)
                }
            }

            // 2. Pack's auto-detected folder icon
            val packFolder = IconPackRepository.loadDefaultFolderDrawable(
                context = context,
                packPackage = iconStyle.packageName,
                densityDpi = densityDpi
            )
            if (packFolder != null) {
                return tintIfNeeded(drawDrawableToBitmap(packFolder, sizePx), iconStyle.tintToTextColor, textColor, customTextColor)
            }
        }

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val (fgColor, bgColor, shape) = when (iconStyle) {
            is IconStyle.Monochrome -> {
                val (fg, bg) = resolveMonochromeColors(context, iconStyle.tint, textColor, customTextColor, isNight)
                Triple(fg, bg, iconStyle.shape)
            }
            else -> {
                val fg = customTextColor ?: if (textColor == ToneColor.WHITE) Color.WHITE else Color.rgb(17, 17, 17)
                Triple(fg, Color.TRANSPARENT, IconShape.GLYPH_ONLY)
            }
        }

        if (shape != IconShape.GLYPH_ONLY) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
            val inset = sizePx * 0.02f
            val bounds = RectF(inset, inset, sizePx - inset, sizePx - inset)
            canvas.drawPath(buildShapePath(shape, bounds), bgPaint)
        }

        val vector = runCatching {
            context.resources.getDrawable(R.drawable.ic_folder_default, context.theme)?.mutate()
        }.getOrNull()
        if (vector != null) {
            vector.colorFilter = PorterDuffColorFilter(fgColor, PorterDuff.Mode.SRC_IN)
            val glyphScale = if (shape == IconShape.GLYPH_ONLY) 0.90f else 0.56f
            val glyphSize = (sizePx * glyphScale).roundToInt()
            val offset = (sizePx - glyphSize) / 2
            vector.setBounds(offset, offset, offset + glyphSize, offset + glyphSize)
            vector.draw(canvas)
        }
        return bitmap
    }

    fun renderAdaptiveShortcutBitmap(
        context: Context,
        mode: ActionButtonMode,
        actionIconOverride: IconOverride?,
        iconStyle: IconStyle = IconStyle.System(),
        textColor: ToneColor = ToneColor.WHITE,
        customTextColor: Int? = null
    ): Bitmap {
        val canvasPx = 216
        val bitmap = Bitmap.createBitmap(canvasPx, canvasPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Contrast-aware adaptive icon background so HyperOS never wraps a white glyph in a white plate.
        val isLightForeground = customTextColor?.let { toneForColorArgb(it) == ToneColor.WHITE }
            ?: (textColor == ToneColor.WHITE)
        val bgColor = if (isLightForeground) Color.rgb(30, 32, 38) else Color.rgb(242, 243, 247)
        canvas.drawColor(bgColor)

        val fg = renderActionButtonIcon(
            context = context,
            mode = mode,
            actionIconOverride = actionIconOverride,
            size = WidgetSize.XXL,
            iconStyle = iconStyle,
            textColor = textColor,
            customTextColor = customTextColor
        )
        // Adaptive icon safe zone is ~66/108 (~61%); draw at 46% for balanced visual breathing room.
        val drawSize = (canvasPx * 0.46f).roundToInt()
        val offset = (canvasPx - drawSize) / 2
        val dest = RectF(
            offset.toFloat(),
            offset.toFloat(),
            (offset + drawSize).toFloat(),
            (offset + drawSize).toFloat()
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(fg, null, dest, paint)
        return bitmap
    }

    fun renderActionButtonIcon(
        context: Context,
        mode: ActionButtonMode,
        actionIconOverride: IconOverride?,
        size: WidgetSize,
        iconStyle: IconStyle = IconStyle.System(),
        textColor: ToneColor = ToneColor.WHITE,
        customTextColor: Int? = null
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val densityDpi = context.resources.displayMetrics.densityDpi
        val targetPx = (size.iconSizeDp * density * 0.78f).roundToInt().coerceIn(32, 192)
        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val customColorKey = customTextColor?.toUInt()?.toString(16) ?: ""
        val styleKey = when (iconStyle) {
            is IconStyle.Monochrome -> "${iconStyle.cacheKey}:${textColor.name}:$customColorKey:${if (isNight) "D" else "L"}"
            is IconStyle.IconPack -> if (iconStyle.tintToTextColor) {
                "${iconStyle.cacheKey}:${textColor.name}:$customColorKey"
            } else {
                iconStyle.cacheKey
            }
            is IconStyle.System -> "${iconStyle.cacheKey}:${textColor.name}:$customColorKey"
            else -> iconStyle.cacheKey
        }
        val effectiveOverride = actionIconOverride?.takeIf {
            iconStyle is IconStyle.IconPack && it.packPackage == iconStyle.packageName
        }
        val overrideKey = effectiveOverride?.cacheKey ?: ""
        val cacheKey = "$styleKey|$overrideKey|action:${mode.name}@$targetPx"

        return synchronized(baseIconCache) {
            baseIconCache.get(cacheKey)
        } ?: renderBaseActionButtonIcon(
            context = context,
            mode = mode,
            actionIconOverride = effectiveOverride,
            sizePx = targetPx,
            densityDpi = densityDpi,
            iconStyle = iconStyle,
            textColor = textColor,
            customTextColor = customTextColor,
            isNight = isNight
        ).also { rendered ->
            synchronized(baseIconCache) {
                baseIconCache.put(cacheKey, rendered)
            }
        }
    }

    private fun renderBaseActionButtonIcon(
        context: Context,
        mode: ActionButtonMode,
        actionIconOverride: IconOverride?,
        sizePx: Int,
        densityDpi: Int,
        iconStyle: IconStyle,
        textColor: ToneColor,
        customTextColor: Int?,
        isNight: Boolean
    ): Bitmap {
        if (iconStyle is IconStyle.IconPack) {
            // 1. Same-pack manual override wins over pack auto-detection
            if (actionIconOverride != null && actionIconOverride.packPackage == iconStyle.packageName) {
                val d = IconPackRepository.loadDrawableByName(
                    context,
                    actionIconOverride.packPackage,
                    actionIconOverride.drawableName,
                    densityDpi
                )
                if (d != null) {
                    return tintIfNeeded(drawDrawableToBitmap(d, sizePx), iconStyle.tintToTextColor, textColor, customTextColor)
                }
            }

            // 2. Pack's auto-detected search/apps icon
            val packIcon = IconPackRepository.loadDefaultActionDrawable(
                context = context,
                packPackage = iconStyle.packageName,
                mode = mode,
                densityDpi = densityDpi
            )
            if (packIcon != null) {
                return tintIfNeeded(drawDrawableToBitmap(packIcon, sizePx), iconStyle.tintToTextColor, textColor, customTextColor)
            }
        }

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val (fgColor, bgColor, shape) = when (iconStyle) {
            is IconStyle.Monochrome -> {
                val (fg, bg) = resolveMonochromeColors(context, iconStyle.tint, textColor, customTextColor, isNight)
                Triple(fg, bg, iconStyle.shape)
            }
            else -> {
                val fg = customTextColor ?: if (textColor == ToneColor.WHITE) Color.WHITE else Color.rgb(17, 17, 17)
                Triple(fg, Color.TRANSPARENT, IconShape.GLYPH_ONLY)
            }
        }

        if (shape != IconShape.GLYPH_ONLY) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
            val inset = sizePx * 0.02f
            val bounds = RectF(inset, inset, sizePx - inset, sizePx - inset)
            canvas.drawPath(buildShapePath(shape, bounds), bgPaint)
        }

        val vectorRes = when (mode) {
            ActionButtonMode.SEARCH -> R.drawable.ic_action_search
            ActionButtonMode.APPS, ActionButtonMode.NONE -> R.drawable.ic_action_apps
        }
        val vector = runCatching {
            context.resources.getDrawable(vectorRes, context.theme)?.mutate()
        }.getOrNull()
        if (vector != null) {
            vector.colorFilter = PorterDuffColorFilter(fgColor, PorterDuff.Mode.SRC_IN)
            val glyphScale = if (shape == IconShape.GLYPH_ONLY) 0.88f else 0.54f
            val glyphSize = (sizePx * glyphScale).roundToInt()
            val offset = (sizePx - glyphSize) / 2
            vector.setBounds(offset, offset, offset + glyphSize, offset + glyphSize)
            vector.draw(canvas)
        }
        return bitmap
    }

    private fun drawDrawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }

    private fun tintIfNeeded(
        raw: Bitmap,
        tintToTextColor: Boolean,
        textColor: ToneColor,
        customTextColor: Int?
    ): Bitmap {
        if (!tintToTextColor) return raw
        val targetColor = customTextColor
            ?: if (textColor == ToneColor.WHITE) Color.WHITE else Color.rgb(17, 17, 17)
        return applySmartHueShift(raw, targetColor)
    }

    private fun renderBaseIcon(
        context: Context,
        entry: AppEntry,
        sizePx: Int,
        densityDpi: Int,
        iconStyle: IconStyle,
        textColor: ToneColor,
        customTextColor: Int?,
        isNight: Boolean,
        ignoreOverride: Boolean = false
    ): Bitmap {
        return when (iconStyle) {
            is IconStyle.System -> renderSystemIcon(
                context = context,
                entry = entry,
                shape = iconStyle.shape,
                isNight = isNight,
                sizePx = sizePx,
                densityDpi = densityDpi
            )
            is IconStyle.None -> renderSystemIcon(
                context = context,
                entry = entry,
                shape = SystemIconShape.DEFAULT,
                isNight = isNight,
                sizePx = sizePx,
                densityDpi = densityDpi
            )
            is IconStyle.IconPack -> renderIconPackIcon(
                context = context,
                entry = entry,
                packPackage = iconStyle.packageName,
                tintToTextColor = iconStyle.tintToTextColor,
                textColor = textColor,
                customTextColor = customTextColor,
                sizePx = sizePx,
                densityDpi = densityDpi,
                ignoreOverride = ignoreOverride
            )
            is IconStyle.Monochrome -> renderMonochromeIcon(
                context = context,
                entry = entry,
                tint = iconStyle.tint,
                shape = iconStyle.shape,
                textColor = textColor,
                customTextColor = customTextColor,
                isNight = isNight,
                sizePx = sizePx,
                densityDpi = densityDpi
            )
        }
    }

    private fun renderSystemIcon(
        context: Context,
        entry: AppEntry,
        shape: SystemIconShape,
        isNight: Boolean,
        sizePx: Int,
        densityDpi: Int
    ): Bitmap {
        val drawable = InstalledAppsRepository.loadBadgedIconDrawable(
            context = context,
            entry = entry,
            densityDpi = densityDpi
        )
        if (shape == SystemIconShape.DEFAULT || drawable == null) {
            return drawOrFallback(drawable, entry, sizePx)
        }

        val targetShape = when (shape) {
            SystemIconShape.CIRCLE -> IconShape.CIRCLE
            SystemIconShape.SQUIRCLE -> IconShape.SQUIRCLE
            SystemIconShape.ROUNDED_SQUARE -> IconShape.ROUNDED_SQUARE
            SystemIconShape.TEARDROP -> IconShape.TEARDROP
            SystemIconShape.HEXAGON -> IconShape.HEXAGON
            SystemIconShape.TRIANGLE -> IconShape.TRIANGLE
            SystemIconShape.CLOUD -> IconShape.CLOUD
            SystemIconShape.DEFAULT -> IconShape.GLYPH_ONLY
        }

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val inset = sizePx * 0.02f
        val bounds = RectF(inset, inset, sizePx - inset, sizePx - inset)
        val clipPath = buildShapePath(targetShape, bounds)

        val adaptive = drawable as? AdaptiveIconDrawable
        if (adaptive != null) {
            canvas.save()
            canvas.clipPath(clipPath)
            // AdaptiveIconDrawable layers are 108dp with a 72dp safe viewport (1.5x scale).
            val bgLayerSize = (sizePx * 1.44f).roundToInt()
            val bgOffset = (sizePx - bgLayerSize) / 2
            adaptive.background?.let { bg ->
                bg.setBounds(bgOffset, bgOffset, bgOffset + bgLayerSize, bgOffset + bgLayerSize)
                bg.draw(canvas)
            }
            adaptive.foreground?.let { fg ->
                // For a right-pointing triangle, scale the foreground down slightly and nudge
                // it left toward the triangle's visual center so it stays clear of the edges.
                val isTriangle = targetShape == IconShape.TRIANGLE
                val fgScale = if (isTriangle) 0.80f else 1.44f
                val fgLayerSize = (sizePx * fgScale).roundToInt()
                val fgOffsetX = (sizePx - fgLayerSize) / 2 - if (isTriangle) (sizePx * 0.14f).roundToInt() else 0
                val fgOffsetY = (sizePx - fgLayerSize) / 2
                fg.setBounds(fgOffsetX, fgOffsetY, fgOffsetX + fgLayerSize, fgOffsetY + fgLayerSize)
                fg.draw(canvas)
            }
            canvas.restore()
        } else {
            // Non-adaptive legacy icon: place centered inside a neutral shaped container
            // so all icons maintain a uniform silhouette.
            val containerColor = if (isNight) {
                Color.rgb(42, 46, 54)
            } else {
                Color.rgb(240, 242, 246)
            }
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = containerColor }
            canvas.drawPath(clipPath, bgPaint)

            canvas.save()
            canvas.clipPath(clipPath)
            val isTriangle = targetShape == IconShape.TRIANGLE
            val iconScale = if (isTriangle) 0.44f else 0.68f
            val iconSize = (sizePx * iconScale).roundToInt()
            val offsetX = (sizePx - iconSize) / 2 - if (isTriangle) (sizePx * 0.14f).roundToInt() else 0
            val offsetY = (sizePx - iconSize) / 2
            drawable.setBounds(offsetX, offsetY, offsetX + iconSize, offsetY + iconSize)
            drawable.draw(canvas)
            canvas.restore()
        }

        return bitmap
    }

    private fun renderIconPackIcon(
        context: Context,
        entry: AppEntry,
        packPackage: String,
        tintToTextColor: Boolean,
        textColor: ToneColor,
        customTextColor: Int?,
        sizePx: Int,
        densityDpi: Int,
        ignoreOverride: Boolean = false
    ): Bitmap {
        val rawBitmap = run {
            val ovr = if (ignoreOverride) null else entry.iconOverride

            // 1. Same-pack override always wins over that pack's appfilter.xml
            if (ovr != null && ovr.packPackage == packPackage) {
                val d = IconPackRepository.loadDrawableByName(context, ovr.packPackage, ovr.drawableName, densityDpi)
                if (d != null) {
                    return@run drawOrFallback(applyProfileBadgeIfNeeded(context, entry, d), entry, sizePx)
                }
            }

            // 2. Active pack's appfilter.xml match
            val themedDrawable = IconPackRepository.loadDrawableForApp(
                context = context,
                packPackage = packPackage,
                entry = entry,
                densityDpi = densityDpi
            )
            if (themedDrawable != null) {
                val badged = applyProfileBadgeIfNeeded(context, entry, themedDrawable)
                return@run drawOrFallback(badged, entry, sizePx)
            }

            if (!ignoreOverride) {
                // 3. Auto-match fallback inside the active pack using saved drawable names
                val candidates = buildList {
                    if (ovr != null) add(ovr.drawableName)
                    addAll(IconAliasStore(context).getRecordedDrawables(IconAliasStore.appKey(entry.packageName)))
                }
                val aliasDrawable = IconPackRepository.loadBestMatchingDrawable(
                    context = context,
                    packPackage = packPackage,
                    candidateNames = candidates,
                    densityDpi = densityDpi
                )
                if (aliasDrawable != null) {
                    val badged = applyProfileBadgeIfNeeded(context, entry, aliasDrawable)
                    return@run drawOrFallback(badged, entry, sizePx)
                }
            }

            // Unthemed app fallback: apply pack mask (iconback / iconmask / iconupon) when available
            val filter = IconPackRepository.getPackFilter(context, packPackage)
            val systemDrawable = InstalledAppsRepository.loadBadgedIconDrawable(
                context = context,
                entry = entry,
                densityDpi = densityDpi
            )
            if (systemDrawable != null && filter != null && filter.hasMaskingAssets) {
                val masked = applyIconPackMask(context, packPackage, entry, filter, systemDrawable, sizePx, densityDpi)
                if (masked != null) return@run masked
            }

            drawOrFallback(systemDrawable, entry, sizePx)
        }

        if (!tintToTextColor) return rawBitmap
        val targetColor = customTextColor
            ?: if (textColor == ToneColor.WHITE) Color.WHITE else Color.rgb(17, 17, 17)
        return applySmartHueShift(rawBitmap, targetColor)
    }

    /**
     * Shifts an icon bitmap toward [targetColor] in a luminance- and saturation-aware way:
     * - Low-saturation (grayscale / black & white) pixels are cleanly colorized toward
     *   [targetColor] while keeping alpha and internal shading contrast.
     * - Full-color pixels keep their identity while shifting hue along the shortest circular
     *   arc toward [targetColor]'s hue (when chromatic), or subtly nudging brightness/saturation
     *   when [targetColor] is pure white/black.
     */
    private fun applySmartHueShift(source: Bitmap, targetColor: Int): Bitmap {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        val targetHsv = FloatArray(3)
        Color.colorToHSV(targetColor, targetHsv)
        val targetHue = targetHsv[0]
        val targetSat = targetHsv[1]
        val targetVal = targetHsv[2]
        val targetIsChromatic = targetSat > 0.08f
        val targetR = Color.red(targetColor)
        val targetG = Color.green(targetColor)
        val targetB = Color.blue(targetColor)

        val hsv = FloatArray(3)
        for (i in pixels.indices) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            if (a == 0) continue

            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            Color.RGBToHSV(r, g, b, hsv)
            val s = hsv[1]
            val v = hsv[2]

            // 1.0 for pure grayscale pixels, smoothly fading to 0.0 by saturation >= 0.45.
            val grayWeight = (1f - (s / 0.45f)).coerceIn(0f, 1f)

            val outR: Int
            val outG: Int
            val outB: Int
            if (targetIsChromatic) {
                // Chromatic target: shift hue along shortest arc on [0, 360)
                val hueDelta = shortestHueDelta(hsv[0], targetHue)
                val shiftedHue = (hsv[0] + hueDelta * 0.6f + 360f) % 360f
                val shiftedSat = (s + (targetSat - s) * 0.35f).coerceIn(0f, 1f)
                val shiftedColor = Color.HSVToColor(a, floatArrayOf(shiftedHue, shiftedSat, v))

                // Colorize grayscale pixels directly toward target while keeping shading contrast
                val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                val toneMix = 0.25f + 0.75f * lum
                val grayR = (targetR * toneMix).roundToInt().coerceIn(0, 255)
                val grayG = (targetG * toneMix).roundToInt().coerceIn(0, 255)
                val grayB = (targetB * toneMix).roundToInt().coerceIn(0, 255)

                outR = (Color.red(shiftedColor) * (1f - grayWeight) + grayR * grayWeight).roundToInt().coerceIn(0, 255)
                outG = (Color.green(shiftedColor) * (1f - grayWeight) + grayG * grayWeight).roundToInt().coerceIn(0, 255)
                outB = (Color.blue(shiftedColor) * (1f - grayWeight) + grayB * grayWeight).roundToInt().coerceIn(0, 255)
            } else {
                // Achromatic target (white or black text):
                // Lift grayscale icons toward white or darken them toward black; gently tone colors.
                val strength = 0.82f * grayWeight + 0.18f
                val toneTarget = if (targetVal >= 0.5f) 255f else 0f
                outR = (r + (toneTarget - r) * strength).roundToInt().coerceIn(0, 255)
                outG = (g + (toneTarget - g) * strength).roundToInt().coerceIn(0, 255)
                outB = (b + (toneTarget - b) * strength).roundToInt().coerceIn(0, 255)
            }

            pixels[i] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
        }

        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, width, 0, 0, width, height)
        if (out !== source) source.recycle()
        return out
    }

    private fun shortestHueDelta(fromHue: Float, toHue: Float): Float {
        var delta = (toHue - fromHue) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return delta
    }

    private fun applyIconPackMask(
        context: Context,
        packPackage: String,
        entry: AppEntry,
        filter: IconPackFilter,
        systemDrawable: Drawable,
        sizePx: Int,
        densityDpi: Int
    ): Bitmap? {
        val packResources = runCatching {
            context.packageManager.getResourcesForApplication(packPackage)
        }.getOrNull() ?: return null

        val result = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)

        // 1. Optional background from iconback (deterministic choice per app)
        if (filter.iconBacks.isNotEmpty()) {
            val idx = abs(entry.uniqueKey.hashCode()) % filter.iconBacks.size
            val backDrawable = IconPackRepository.loadPackDrawable(
                packResources, packPackage, filter.iconBacks[idx], densityDpi
            )
            if (backDrawable != null) {
                backDrawable.setBounds(0, 0, sizePx, sizePx)
                backDrawable.draw(canvas)
            }
        }

        // 2. Render scaled system icon into a temporary layer
        val iconLayer = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val iconCanvas = Canvas(iconLayer)
        val scaledSize = (sizePx * filter.iconScale).roundToInt().coerceIn(sizePx / 3, sizePx)
        val offset = (sizePx - scaledSize) / 2
        systemDrawable.setBounds(offset, offset, offset + scaledSize, offset + scaledSize)
        systemDrawable.draw(iconCanvas)

        // 3. Apply iconmask (cuts out pixels where mask is opaque, standard ADW/Nova convention)
        val maskName = filter.iconMask
        if (maskName != null) {
            val maskDrawable = IconPackRepository.loadPackDrawable(
                packResources, packPackage, maskName, densityDpi
            )
            if (maskDrawable != null) {
                val maskBitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val maskCanvas = Canvas(maskBitmap)
                maskDrawable.setBounds(0, 0, sizePx, sizePx)
                maskDrawable.draw(maskCanvas)

                val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                }
                iconCanvas.drawBitmap(maskBitmap, 0f, 0f, maskPaint)
                maskBitmap.recycle()
            }
        }

        canvas.drawBitmap(iconLayer, 0f, 0f, null)
        iconLayer.recycle()

        // 4. Optional overlay from iconupon
        val uponName = filter.iconUpon
        if (uponName != null) {
            val uponDrawable = IconPackRepository.loadPackDrawable(
                packResources, packPackage, uponName, densityDpi
            )
            if (uponDrawable != null) {
                uponDrawable.setBounds(0, 0, sizePx, sizePx)
                uponDrawable.draw(canvas)
            }
        }

        return result
    }

    private fun renderMonochromeIcon(
        context: Context,
        entry: AppEntry,
        tint: MonochromeTint,
        shape: IconShape,
        textColor: ToneColor,
        customTextColor: Int?,
        isNight: Boolean,
        sizePx: Int,
        densityDpi: Int
    ): Bitmap {
        val (fgColor, bgColor) = resolveMonochromeColors(context, tint, textColor, customTextColor, isNight)
        val baseDrawable = InstalledAppsRepository.loadBadgedIconDrawable(
            context = context,
            entry = entry,
            densityDpi = densityDpi
        )

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Draw optional shaped background container
        if (shape != IconShape.GLYPH_ONLY) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
            val inset = sizePx * 0.02f
            val bounds = RectF(inset, inset, sizePx - inset, sizePx - inset)
            canvas.drawPath(buildShapePath(shape, bounds), bgPaint)
        }

        if (baseDrawable == null) {
            val letter = entry.cachedLabel.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fgColor
                textSize = sizePx * 0.45f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            val yPos = sizePx / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(letter, sizePx / 2f, yPos, textPaint)
            return bitmap
        }

        // Prefer native AdaptiveIconDrawable.monochrome layer (API 33+, guaranteed on minSdk 37)
        val monochromeLayer = (baseDrawable as? AdaptiveIconDrawable)?.monochrome
        if (monochromeLayer != null) {
            val mutated = monochromeLayer.mutate()
            mutated.colorFilter = PorterDuffColorFilter(fgColor, PorterDuff.Mode.SRC_IN)
            val glyphScale = when {
                shape == IconShape.GLYPH_ONLY -> 1.05f
                shape == IconShape.TRIANGLE -> 0.58f
                else -> 0.92f
            }
            val glyphSize = (sizePx * glyphScale).roundToInt()
            val offsetX = (sizePx - glyphSize) / 2 - if (shape == IconShape.TRIANGLE) (sizePx * 0.14f).roundToInt() else 0
            val offsetY = (sizePx - glyphSize) / 2
            mutated.setBounds(offsetX, offsetY, offsetX + glyphSize, offsetY + glyphSize)
            mutated.draw(canvas)
        } else {
            // Auto-theming fallback for apps without a native monochrome layer:
            // render foreground (if adaptive) or full icon, desaturate, and tint.
            val sourceDrawable = (baseDrawable as? AdaptiveIconDrawable)?.foreground ?: baseDrawable
            val isAdaptiveForeground = baseDrawable is AdaptiveIconDrawable
            val iconScale = when {
                shape == IconShape.GLYPH_ONLY && isAdaptiveForeground -> 1.1f
                shape == IconShape.GLYPH_ONLY -> 0.90f
                isAdaptiveForeground -> 0.85f
                else -> 0.68f
            }
            val drawSize = (sizePx * iconScale).roundToInt()
            val offset = (sizePx - drawSize) / 2

            val layer = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val layerCanvas = Canvas(layer)
            sourceDrawable.setBounds(offset, offset, offset + drawSize, offset + drawSize)
            sourceDrawable.draw(layerCanvas)

            val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            if (isAdaptiveForeground) {
                // Transparent foreground silhouette: tint cleanly via SRC_IN
                tintPaint.colorFilter = PorterDuffColorFilter(fgColor, PorterDuff.Mode.SRC_IN)
            } else {
                // Opaque/full legacy icon: desaturate + subtle blend toward foreground hue
                val matrix = ColorMatrix().apply { setSaturation(0f) }
                tintPaint.colorFilter = ColorMatrixColorFilter(matrix)
            }

            if (shape != IconShape.GLYPH_ONLY) {
                val inset = sizePx * 0.04f
                val clipBounds = RectF(inset, inset, sizePx - inset, sizePx - inset)
                canvas.save()
                canvas.clipPath(buildShapePath(shape, clipBounds))
                canvas.drawBitmap(layer, 0f, 0f, tintPaint)
                canvas.restore()
            } else {
                canvas.drawBitmap(layer, 0f, 0f, tintPaint)
            }
            layer.recycle()
        }

        // Preserve Work Profile / Xiaomi Dual Apps badge on monochrome icons
        if (entry.userSerialNumber != 0L) {
            val wrapped = BitmapDrawable(context.resources, bitmap)
            val badged = applyProfileBadgeIfNeeded(context, entry, wrapped)
            if (badged !== wrapped) {
                val badgedBitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val badgedCanvas = Canvas(badgedBitmap)
                badged.setBounds(0, 0, sizePx, sizePx)
                badged.draw(badgedCanvas)
                bitmap.recycle()
                return badgedBitmap
            }
        }

        return bitmap
    }

    private fun resolveMonochromeColors(
        context: Context,
        tint: MonochromeTint,
        textColor: ToneColor,
        customTextColor: Int?,
        isNight: Boolean
    ): Pair<Int, Int> {
        return when (tint) {
            MonochromeTint.MATCH_TEXT -> {
                if (customTextColor != null) {
                    val bg = Color.argb(
                        56,
                        Color.red(customTextColor),
                        Color.green(customTextColor),
                        Color.blue(customTextColor)
                    )
                    customTextColor to bg
                } else if (textColor == ToneColor.WHITE) {
                    Color.WHITE to Color.argb(56, 255, 255, 255)
                } else {
                    Color.BLACK to Color.argb(46, 0, 0, 0)
                }
            }

            MonochromeTint.MATERIAL_YOU -> {
                val fgRes = if (isNight) {
                    android.R.color.system_accent1_100
                } else {
                    android.R.color.system_accent1_700
                }
                val bgRes = if (isNight) {
                    android.R.color.system_neutral1_800
                } else {
                    android.R.color.system_accent1_100
                }
                val fg = runCatching { context.getColor(fgRes) }
                    .getOrDefault(if (isNight) Color.WHITE else Color.BLACK)
                val bg = runCatching { context.getColor(bgRes) }
                    .getOrDefault(if (isNight) Color.DKGRAY else Color.LTGRAY)
                fg to bg
            }
        }
    }

    private fun buildShapePath(shape: IconShape, bounds: RectF): Path {
        val path = Path()
        when (shape) {
            IconShape.CIRCLE -> {
                path.addOval(bounds, Path.Direction.CW)
            }

            IconShape.ROUNDED_SQUARE -> {
                val r = bounds.width() * 0.28f
                path.addRoundRect(bounds, r, r, Path.Direction.CW)
            }

            IconShape.SQUIRCLE -> {
                val r = bounds.width() * 0.42f
                path.addRoundRect(bounds, r, r, Path.Direction.CW)
            }

            IconShape.TEARDROP -> {
                val rBig = bounds.width() * 0.50f
                val rTip = bounds.width() * 0.14f
                val radii = floatArrayOf(
                    rBig, rBig, // top-left
                    rBig, rBig, // top-right
                    rTip, rTip, // bottom-right
                    rBig, rBig  // bottom-left
                )
                path.addRoundRect(bounds, radii, Path.Direction.CW)
            }

            IconShape.HEXAGON -> {
                val cx = bounds.centerX()
                val cy = bounds.centerY()
                val radius = bounds.width() * 0.49f
                val points = Array(6) { i ->
                    val angle = Math.toRadians((60 * i - 90).toDouble())
                    Pair(
                        cx + (radius * kotlin.math.cos(angle)).toFloat(),
                        cy + (radius * kotlin.math.sin(angle)).toFloat()
                    )
                }
                addRoundedPolygon(path, points, cornerRatio = 0.22f)
            }

            IconShape.TRIANGLE -> {
                val cy = bounds.centerY()
                val left = bounds.left + bounds.width() * 0.04f
                val right = bounds.right - bounds.width() * 0.02f
                val top = bounds.top + bounds.height() * 0.02f
                val bottom = bounds.bottom - bounds.height() * 0.02f
                val points = arrayOf(
                    Pair(left, top),
                    Pair(right, cy),
                    Pair(left, bottom)
                )
                addRoundedPolygon(path, points, cornerRatio = 0.24f)
            }

            IconShape.CLOUD -> {
                val cx = bounds.centerX()
                val cy = bounds.centerY()
                val baseRadius = bounds.width() * 0.44f
                val lobeAmp = bounds.width() * 0.048f
                val lobes = 9
                val steps = 108
                for (i in 0 until steps) {
                    val angle = (2.0 * Math.PI * i) / steps
                    val r = baseRadius + lobeAmp * kotlin.math.abs(kotlin.math.sin(lobes * angle * 0.5)).toFloat()
                    val x = cx + (r * kotlin.math.cos(angle)).toFloat()
                    val y = cy + (r * kotlin.math.sin(angle)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }

            IconShape.GLYPH_ONLY -> {
                path.addRect(bounds, Path.Direction.CW)
            }
        }
        return path
    }

    private fun addRoundedPolygon(
        path: Path,
        points: Array<Pair<Float, Float>>,
        cornerRatio: Float
    ) {
        val count = points.size
        for (i in 0 until count) {
            val prev = points[(i - 1 + count) % count]
            val curr = points[i]
            val next = points[(i + 1) % count]

            val startX = curr.first + (prev.first - curr.first) * cornerRatio
            val startY = curr.second + (prev.second - curr.second) * cornerRatio
            val endX = curr.first + (next.first - curr.first) * cornerRatio
            val endY = curr.second + (next.second - curr.second) * cornerRatio

            if (i == 0) {
                path.moveTo(startX, startY)
            } else {
                path.lineTo(startX, startY)
            }
            path.quadTo(curr.first, curr.second, endX, endY)
        }
        path.close()
    }

    private fun applyProfileBadgeIfNeeded(
        context: Context,
        entry: AppEntry,
        drawable: Drawable
    ): Drawable {
        if (entry.userSerialNumber == 0L) return drawable
        val userHandle = InstalledAppsRepository.resolveUserHandle(context, entry.userSerialNumber)
        return runCatching {
            context.packageManager.getUserBadgedIcon(drawable, userHandle)
        }.getOrDefault(drawable)
    }

    private fun drawOrFallback(drawable: Drawable?, entry: AppEntry, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (drawable != null) {
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(210, 66, 66, 66)
            }
            val radius = sizePx / 2f
            canvas.drawCircle(radius, radius, radius * 0.9f, bgPaint)

            val letter = entry.cachedLabel.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = sizePx * 0.45f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            val yPos = radius - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(letter, radius, yPos, textPaint)
        }
        return bitmap
    }

    private fun overlayOverflowCountBadge(
        base: Bitmap,
        totalCount: Int,
        scaledDensity: Float
    ): Bitmap {
        val result = base.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val label = if (totalCount > 9) "9+" else totalCount.toString()

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 9.5f * scaledDensity
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        val badgeHeight = 15f * scaledDensity
        val textWidth = textPaint.measureText(label)
        val badgeWidth = (textWidth + 7.5f * scaledDensity).coerceAtLeast(badgeHeight)

        val right = result.width.toFloat()
        val bottom = result.height.toFloat()
        val rect = RectF(
            right - badgeWidth,
            bottom - badgeHeight,
            right,
            bottom
        )

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 0, 0, 0)
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(33, 33, 33)
        }

        val cornerRadius = badgeHeight / 2f
        val inset = (1f * scaledDensity).coerceAtLeast(1f)
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, borderPaint)
        val innerRect = RectF(
            rect.left + inset,
            rect.top + inset,
            rect.right - inset,
            rect.bottom - inset
        )
        canvas.drawRoundRect(
            innerRect,
            (badgeHeight - 2 * inset) / 2f,
            (badgeHeight - 2 * inset) / 2f,
            fillPaint
        )

        val textY = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(label, rect.centerX(), textY, textPaint)
        return result
    }
}
