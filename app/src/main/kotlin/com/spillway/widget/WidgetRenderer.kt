package com.spillway.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import com.spillway.R
import com.spillway.data.InstalledAppsRepository
import com.spillway.data.WhatsNewStore
import com.spillway.data.WidgetConfigStore
import com.spillway.model.ActionButtonMode
import com.spillway.model.AppEntry
import com.spillway.model.AppLabelVisibility
import com.spillway.model.IconStyle
import com.spillway.model.PackageProfileKey
import com.spillway.model.ToneColor
import com.spillway.model.WidgetAlignment
import com.spillway.model.WidgetBackground
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetSize
import com.spillway.network.NetworkStateMonitor
import com.spillway.notification.FilteredNotification
import com.spillway.notification.NotificationRepository
import java.util.concurrent.Executors
import kotlin.math.roundToInt

object WidgetRenderer {

    private const val COLLECTION_VIEW_TYPE_COUNT = 4
    private val updateExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "spillway-widget-update").apply { isDaemon = true }
    }

    private val SLOT_CONTAINER_IDS = intArrayOf(
        R.id.slot_0,
        R.id.slot_1,
        R.id.slot_2,
        R.id.slot_3,
        R.id.slot_4,
        R.id.slot_5,
        R.id.slot_6,
        R.id.slot_7,
        R.id.slot_8,
        R.id.slot_9,
        R.id.slot_10,
        R.id.slot_11
    )

    private val SLOT_ICON_IDS = intArrayOf(
        R.id.slot_icon_0,
        R.id.slot_icon_1,
        R.id.slot_icon_2,
        R.id.slot_icon_3,
        R.id.slot_icon_4,
        R.id.slot_icon_5,
        R.id.slot_icon_6,
        R.id.slot_icon_7,
        R.id.slot_icon_8,
        R.id.slot_icon_9,
        R.id.slot_icon_10,
        R.id.slot_icon_11
    )

    internal val NOTIF_LINE_IDS = intArrayOf(
        R.id.notif_line_1,
        R.id.notif_line_2,
        R.id.notif_line_3,
        R.id.notif_line_4,
        R.id.notif_line_5,
        R.id.notif_line_6,
        R.id.notif_line_7,
        R.id.notif_line_8,
        R.id.notif_line_9,
        R.id.notif_line_10
    )

    fun getActiveWidgetIds(context: Context): IntArray {
        val manager = AppWidgetManager.getInstance(context) ?: return IntArray(0)
        return manager.getAppWidgetIds(ComponentName(context, SpillwayWidgetReceiver::class.java))
    }

    fun updateAllWidgets(context: Context) {
        val appContext = context.applicationContext
        val ids = getActiveWidgetIds(appContext)
        if (ids.isEmpty()) return
        for (id in ids) {
            updateWidget(appContext, id)
        }
    }

    /**
     * Returns the set of package names currently configured in any active widget.
     * Backed by [WidgetConfigStore]'s in-memory cache so steady-state lookups avoid disk I/O.
     */
    fun getConfiguredPackageNames(context: Context): Set<String> {
        val appContext = context.applicationContext
        val ids = getActiveWidgetIds(appContext)
        if (ids.isEmpty()) return emptySet()
        val store = WidgetConfigStore(appContext)
        val packages = HashSet<String>()
        for (id in ids) {
            val config = store.load(id)
            if (config.isDemo) continue
            for (group in config.groups) {
                for (app in group.apps) {
                    packages.add(app.packageName)
                }
            }
        }
        return packages
    }

    /**
     * Updates only the active widgets that include at least one app in [changedKeys].
     */
    fun updateWidgetsForPackages(context: Context, changedKeys: Set<PackageProfileKey>) {
        if (changedKeys.isEmpty()) return
        val appContext = context.applicationContext
        val ids = getActiveWidgetIds(appContext)
        if (ids.isEmpty()) return
        val store = WidgetConfigStore(appContext)
        for (id in ids) {
            val config = store.load(id)
            if (config.isDemo) continue
            val affectsWidget = config.groups.any { group ->
                group.apps.any { app -> app.packageProfileKey in changedKeys }
            }
            if (affectsWidget) {
                updateWidget(appContext, id)
            }
        }
    }

    /**
     * Returns true if [packageName] is used as an icon pack or per-app icon override
     * in any active widget.
     */
    fun isIconPackUsedByAnyWidget(context: Context, packageName: String): Boolean {
        val appContext = context.applicationContext
        val ids = getActiveWidgetIds(appContext)
        if (ids.isEmpty()) return false
        val store = WidgetConfigStore(appContext)
        for (id in ids) {
            val config = store.load(id)
            val style = config.iconStyle
            if (style is IconStyle.IconPack && style.packageName == packageName) return true
            if (config.actionButtonIconOverride?.packPackage == packageName) return true
            if (config.groups.any { group ->
                    group.folderIconOverride?.packPackage == packageName ||
                        group.apps.any { app -> app.iconOverride?.packPackage == packageName }
                }
            ) {
                return true
            }
        }
        return false
    }

    /**
     * Updates only the active widgets affected by a package install/update/removal
     * (either displaying the app, using it as an icon pack, or referencing it in an icon override).
     */
    fun updateWidgetsAffectedByPackage(context: Context, packageName: String) {
        val appContext = context.applicationContext
        val ids = getActiveWidgetIds(appContext)
        if (ids.isEmpty()) return
        val store = WidgetConfigStore(appContext)
        for (id in ids) {
            val config = store.load(id)
            val usesPack = (config.iconStyle as? IconStyle.IconPack)?.packageName == packageName ||
                config.actionButtonIconOverride?.packPackage == packageName
            val containsOrOverrides = config.groups.any { group ->
                group.folderIconOverride?.packPackage == packageName ||
                    group.apps.any { app ->
                        app.packageName == packageName || app.iconOverride?.packPackage == packageName
                    }
            }
            if (usesPack || containsOrOverrides) {
                updateWidget(appContext, id)
            }
        }
    }

    /**
     * Updates only the active widgets that have at least one group with a network visibility rule.
     */
    fun updateWidgetsWithNetworkRules(context: Context) {
        val appContext = context.applicationContext
        val ids = getActiveWidgetIds(appContext)
        if (ids.isEmpty()) return
        val store = WidgetConfigStore(appContext)
        for (id in ids) {
            val config = store.load(id)
            if (config.groups.any { it.hasNetworkFilter }) {
                updateWidget(appContext, id)
            }
        }
    }

    /**
     * Renders and pushes a widget update on a dedicated background thread so saving
     * icon packs or large configs never blocks the UI thread or races with Activity.finish().
     */
    fun updateWidgetAsync(context: Context, appWidgetId: Int) {
        val appContext = context.applicationContext
        updateExecutor.execute {
            updateWidget(appContext, appWidgetId)
        }
    }

    fun updateWidget(context: Context, appWidgetId: Int) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext) ?: return
        val store = WidgetConfigStore(appContext)
        val config = store.load(appWidgetId)

        val options = manager.getAppWidgetOptions(appWidgetId)
        val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val hasAccess = config.isDemo || NotificationRepository.isNotificationAccessGranted(appContext)
        val notifications = if (config.isDemo) {
            DemoWidgetProvider.buildDemoNotifications(config)
        } else {
            NotificationRepository.summaries.value
        }
        val networkCondition = NetworkStateMonitor.getCurrentCondition(appContext)
        val whatsNew = if (config.isDemo) null else WhatsNewStore.getActiveItem(appContext)

        val rows = WidgetRowBuilder.buildRows(
            config = config,
            notifications = notifications,
            hasNotificationAccess = hasAccess,
            minWidthDp = minWidthDp,
            networkCondition = networkCondition,
            whatsNew = whatsNew
        )

        val collectionBuilder = RemoteViews.RemoteCollectionItems.Builder()
            .setHasStableIds(true)
            .setViewTypeCount(COLLECTION_VIEW_TYPE_COUNT)

        for (row in rows) {
            val itemViews = buildItemRemoteViews(appContext, config, row, minWidthDp = minWidthDp)
            collectionBuilder.addItem(row.stableId, itemViews)
        }

        val rootViews = RemoteViews(appContext.packageName, R.layout.widget_root)
        val density = appContext.resources.displayMetrics.density
        val bgResId = selectBackgroundDrawable(config.background, config.effectiveTone)
        if (config.background == WidgetBackground.TRANSPARENT) {
            rootViews.setImageViewResource(R.id.widget_bg, android.R.color.transparent)
            rootViews.setViewVisibility(R.id.widget_bg, View.GONE)
        } else {
            rootViews.setImageViewResource(R.id.widget_bg, bgResId)
            rootViews.setViewVisibility(R.id.widget_bg, View.VISIBLE)
        }
        val padding = config.padding.normalized()
        rootViews.setViewPadding(
            R.id.widget_list,
            (padding.leftDp * density).roundToInt(),
            (padding.topDp * density).roundToInt(),
            (padding.rightDp * density).roundToInt(),
            (padding.bottomDp * density).roundToInt()
        )
        rootViews.setRemoteAdapter(R.id.widget_list, collectionBuilder.build())

        val templateIntent = Intent(appContext, WidgetActionActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        val pendingTemplate = PendingIntent.getActivity(
            appContext,
            appWidgetId,
            templateIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        rootViews.setPendingIntentTemplate(R.id.widget_list, pendingTemplate)

        bindActionButtonOverlay(appContext, rootViews, config, appWidgetId, density)

        manager.updateAppWidget(appWidgetId, rootViews)
    }

    private fun bindActionButtonOverlay(
        context: Context,
        rootViews: RemoteViews,
        config: WidgetConfig,
        appWidgetId: Int,
        density: Float
    ) {
        val mode = config.actionButtonMode
        if (mode == ActionButtonMode.NONE) {
            rootViews.setViewVisibility(R.id.widget_action_button_end, View.GONE)
            rootViews.setViewVisibility(R.id.widget_action_button_start, View.GONE)
            return
        }

        val isRightAligned = config.alignment == WidgetAlignment.RIGHT
        val activeContainerId = if (isRightAligned) R.id.widget_action_button_start else R.id.widget_action_button_end
        val activeIconId = if (isRightAligned) R.id.widget_action_icon_start else R.id.widget_action_icon_end
        val inactiveContainerId = if (isRightAligned) R.id.widget_action_button_end else R.id.widget_action_button_start

        rootViews.setViewVisibility(inactiveContainerId, View.GONE)
        rootViews.setViewVisibility(activeContainerId, View.VISIBLE)

        val slotDp = (config.size.iconSlotDp * 0.92f).coerceIn(36f, 64f)
        val iconDp = (config.size.iconSizeDp * 0.78f).coerceIn(26f, 48f)
        rootViews.setViewLayoutWidth(activeContainerId, slotDp, TypedValue.COMPLEX_UNIT_DIP)
        rootViews.setViewLayoutHeight(activeContainerId, slotDp, TypedValue.COMPLEX_UNIT_DIP)
        rootViews.setViewLayoutWidth(activeIconId, iconDp, TypedValue.COMPLEX_UNIT_DIP)
        rootViews.setViewLayoutHeight(activeIconId, iconDp, TypedValue.COMPLEX_UNIT_DIP)

        val padding = config.padding.normalized()
        val sideMarginDp = (if (isRightAligned) padding.leftDp else padding.rightDp).toFloat()
        val bottomMarginDp = padding.bottomDp.toFloat()
        rootViews.setViewLayoutMargin(
            activeContainerId,
            if (isRightAligned) RemoteViews.MARGIN_START else RemoteViews.MARGIN_END,
            sideMarginDp,
            TypedValue.COMPLEX_UNIT_DIP
        )
        rootViews.setViewLayoutMargin(
            activeContainerId,
            RemoteViews.MARGIN_BOTTOM,
            bottomMarginDp,
            TypedValue.COMPLEX_UNIT_DIP
        )

        val iconBitmap = IconBadgeRenderer.renderActionButtonIcon(
            context = context,
            mode = mode,
            actionIconOverride = config.actionButtonIconOverride,
            size = config.size,
            iconStyle = config.iconStyle,
            textColor = config.textColor,
            customTextColor = config.effectiveIconColorArgb
        )
        rootViews.setImageViewBitmap(activeIconId, iconBitmap)

        val launchIntent = WidgetActionActivity.openAppListIntent(
            context = context,
            appWidgetId = appWidgetId,
            startWithSearch = mode == ActionButtonMode.SEARCH
        )
        val pendingIntent = PendingIntent.getActivity(
            context,
            appWidgetId * 10 + 7,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        rootViews.setOnClickPendingIntent(activeContainerId, pendingIntent)
    }

    internal fun buildItemRemoteViews(
        context: Context,
        config: WidgetConfig,
        row: WidgetRow,
        minWidthDp: Int = 0,
        useRowHorizontalPadding: Boolean = false
    ): RemoteViews {
        val size = config.size
        val padding = config.padding.normalized()
        val alignment = config.alignment
        val hideIcons = config.iconStyle is IconStyle.None
        val useBitmapText = config.font.isBundled
        val textGapMarginEdge = if (alignment == WidgetAlignment.RIGHT) {
            RemoteViews.MARGIN_END
        } else {
            RemoteViews.MARGIN_START
        }
        val textGapDp = if (hideIcons) 0f else size.textGapDp
        val density = context.resources.displayMetrics.density
        val hPadPx = if (useRowHorizontalPadding) (size.rowHorizontalPaddingDp * density).roundToInt() else 0
        val vPadPx = (size.rowVerticalPaddingDp * density).roundToInt()
        val notifLineVPadPx = (size.notifLineVerticalPaddingDp * density).roundToInt()
        val effectiveNotifLineVPadTopPx = if (useBitmapText) {
            (notifLineVPadPx - TextBitmapRenderer.shadowPadTopPx(density, config.dropShadow)).coerceAtLeast(0)
        } else {
            notifLineVPadPx
        }
        val effectiveNotifLineVPadBottomPx = if (useBitmapText) {
            (notifLineVPadPx - TextBitmapRenderer.shadowPadBottomPx(density, config.dropShadow)).coerceAtLeast(0)
        } else {
            notifLineVPadPx
        }

        val effectiveWidgetWidthDp = (if (minWidthDp > 0) minWidthDp else 260).toFloat()
        val horizontalInsetDp = if (useRowHorizontalPadding) {
            size.rowHorizontalPaddingDp * 2f
        } else {
            (padding.leftDp + padding.rightDp).toFloat()
        }
        val maxTextWidthPx = ((effectiveWidgetWidthDp - horizontalInsetDp -
            if (hideIcons) 0f else (size.iconSlotDp + size.textGapDp)) * density)
            .roundToInt()
            .coerceAtLeast((80f * density).roundToInt())

        val customTextColor = config.customTextColorArgb
        val effectiveTextColor = config.effectiveTextColorArgb
        val iconCustomColor = config.iconColorOverrideArgb ?: customTextColor
        val effectiveTitleColor = config.effectiveTitleColorArgb
        val effectiveNotifTextColor = config.effectiveNotifTextColorArgb
        val hasCustomTitleColor = config.titleColorOverrideArgb != null || customTextColor != null
        val hasCustomNotifTextColor = config.notifTextColorOverrideArgb != null || customTextColor != null
        val effectiveTone = config.effectiveTone

        return when (row) {
            is WidgetRow.PermissionWarningRow -> {
                val labelText = context.getString(R.string.widget_permission_missing)
                val layoutId = if (useBitmapText) {
                    WidgetFontLayouts.statusBitmapLayout(alignment)
                } else {
                    WidgetFontLayouts.statusLayout(effectiveTone, config.dropShadow, alignment, config.font)
                }
                RemoteViews(context.packageName, layoutId).apply {
                    applyStatusRowSizing(size, hPadPx, vPadPx, textGapMarginEdge, useBitmapText)
                    setViewVisibility(R.id.status_icon_box, View.VISIBLE)
                    setImageViewResource(R.id.status_icon, R.drawable.ic_warning_amber)
                    setViewVisibility(R.id.status_dismiss_btn, View.GONE)
                    if (!useBitmapText) {
                        setInt(
                            R.id.status_label,
                            "setGravity",
                            if (alignment == WidgetAlignment.RIGHT) Gravity.END else Gravity.START
                        )
                    }
                    if (useBitmapText) {
                        setImageViewBitmap(
                            R.id.status_label_img,
                            TextBitmapRenderer.renderLabel(
                                context = context,
                                text = labelText,
                                font = config.font,
                                sizeSp = size.notifSp,
                                colorArgb = effectiveTextColor,
                                effectiveTone = effectiveTone,
                                dropShadow = config.dropShadow,
                                alignment = alignment,
                                maxWidthPx = maxTextWidthPx
                            )
                        )
                    } else {
                        setTextViewText(R.id.status_label, labelText)
                        if (customTextColor != null) {
                            setTextColor(R.id.status_label, customTextColor)
                        }
                    }
                    setOnClickFillInIntent(
                        R.id.status_row_root,
                        WidgetActionActivity.fillInRequestPermission()
                    )
                }
            }

            is WidgetRow.EmptyConfigRow -> {
                val labelText = context.getString(R.string.widget_empty_config)
                val layoutId = if (useBitmapText) {
                    WidgetFontLayouts.statusBitmapLayout(alignment)
                } else {
                    WidgetFontLayouts.statusLayout(effectiveTone, config.dropShadow, alignment, config.font)
                }
                RemoteViews(context.packageName, layoutId).apply {
                    applyStatusRowSizing(size, hPadPx, vPadPx, textGapMarginEdge, useBitmapText)
                    setViewVisibility(R.id.status_icon_box, View.VISIBLE)
                    setImageViewResource(R.id.status_icon, R.drawable.ic_add_apps)
                    setViewVisibility(R.id.status_dismiss_btn, View.GONE)
                    if (!useBitmapText) {
                        setInt(
                            R.id.status_label,
                            "setGravity",
                            if (alignment == WidgetAlignment.RIGHT) Gravity.END else Gravity.START
                        )
                    }
                    if (useBitmapText) {
                        setImageViewBitmap(
                            R.id.status_label_img,
                            TextBitmapRenderer.renderLabel(
                                context = context,
                                text = labelText,
                                font = config.font,
                                sizeSp = size.notifSp,
                                colorArgb = effectiveTextColor,
                                effectiveTone = effectiveTone,
                                dropShadow = config.dropShadow,
                                alignment = alignment,
                                maxWidthPx = maxTextWidthPx
                            )
                        )
                    } else {
                        setTextViewText(R.id.status_label, labelText)
                        if (customTextColor != null) {
                            setTextColor(R.id.status_label, customTextColor)
                        }
                    }
                    setOnClickFillInIntent(
                        R.id.status_row_root,
                        WidgetActionActivity.fillInEditWidget(row.appWidgetId)
                    )
                }
            }

            is WidgetRow.WhatsNewRow -> {
                val labelText = row.item.title
                val layoutId = if (useBitmapText) {
                    WidgetFontLayouts.statusBitmapLayout(alignment)
                } else {
                    WidgetFontLayouts.statusLayout(effectiveTone, config.dropShadow, alignment, config.font)
                }
                val dismissIconRes = if (effectiveTone == ToneColor.WHITE) {
                    R.drawable.ic_close_subtle
                } else {
                    R.drawable.ic_close_subtle_dark
                }
                val whatsNewMaxTextWidthPx = (
                    (effectiveWidgetWidthDp - horizontalInsetDp - 40f) * density
                ).roundToInt().coerceAtLeast((64f * density).roundToInt())
                RemoteViews(context.packageName, layoutId).apply {
                    applyStatusRowSizing(size, hPadPx, vPadPx, textGapMarginEdge, useBitmapText)
                    setViewVisibility(R.id.status_icon_box, View.GONE)
                    setViewLayoutMargin(
                        if (useBitmapText) R.id.status_label_box else R.id.status_label,
                        textGapMarginEdge,
                        0f,
                        TypedValue.COMPLEX_UNIT_DIP
                    )
                    setImageViewResource(R.id.status_dismiss_icon, dismissIconRes)
                    setViewVisibility(R.id.status_dismiss_btn, View.VISIBLE)
                    if (useBitmapText) {
                        setImageViewBitmap(
                            R.id.status_label_img,
                            TextBitmapRenderer.renderLabel(
                                context = context,
                                text = labelText,
                                font = config.font,
                                sizeSp = size.notifSp,
                                colorArgb = effectiveTextColor,
                                effectiveTone = effectiveTone,
                                dropShadow = config.dropShadow,
                                alignment = alignment,
                                maxWidthPx = whatsNewMaxTextWidthPx,
                                center = true
                            )
                        )
                    } else {
                        setInt(R.id.status_label, "setGravity", Gravity.CENTER)
                        setTextViewText(R.id.status_label, labelText)
                        if (customTextColor != null) {
                            setTextColor(R.id.status_label, customTextColor)
                        }
                    }
                    setOnClickFillInIntent(
                        R.id.status_row_root,
                        WidgetActionActivity.fillInOpenWhatsNew(
                            appWidgetId = row.appWidgetId,
                            itemId = row.item.id,
                            targetTab = row.item.destination.editorTabIndex
                        )
                    )
                    setOnClickFillInIntent(
                        R.id.status_dismiss_btn,
                        WidgetActionActivity.fillInDismissWhatsNew(row.item.id)
                    )
                }
            }

            is WidgetRow.StandardAppRow -> {
                val layoutId = if (useBitmapText) {
                    WidgetFontLayouts.appBitmapLayout(alignment)
                } else {
                    WidgetFontLayouts.appLayout(effectiveTone, config.dropShadow, alignment, config.font)
                }
                val showLabel = hideIcons || config.appLabelVisibility == AppLabelVisibility.NO_NOTIFICATIONS
                val rawLabel = if (showLabel) {
                    row.app.customLabel ?: InstalledAppsRepository.resolveCurrentLabel(context, row.app)
                } else {
                    ""
                }
                val label = if (hideIcons) {
                    formatNoIconAppLabel(rawLabel, row.totalNotificationCount, 0)
                } else {
                    rawLabel
                }
                RemoteViews(context.packageName, layoutId).apply {
                    setViewPadding(R.id.app_row_root, hPadPx, vPadPx, hPadPx, vPadPx)
                    if (hideIcons) {
                        setViewVisibility(R.id.icon_box, View.GONE)
                    } else {
                        val iconBitmap = IconBadgeRenderer.getAppIconBitmap(
                            context = context,
                            entry = row.app,
                            size = size,
                            totalNotificationCount = row.totalNotificationCount,
                            visibleNotificationCount = 0,
                            iconStyle = config.iconStyle,
                            textColor = config.textColor,
                            customTextColor = iconCustomColor
                        )
                        setViewVisibility(R.id.icon_box, View.VISIBLE)
                        setViewLayoutWidth(R.id.icon_box, size.iconSlotDp, TypedValue.COMPLEX_UNIT_DIP)
                        setViewLayoutHeight(R.id.icon_box, size.iconSlotDp, TypedValue.COMPLEX_UNIT_DIP)
                        setViewLayoutWidth(R.id.app_icon, size.iconSizeDp, TypedValue.COMPLEX_UNIT_DIP)
                        setViewLayoutHeight(R.id.app_icon, size.iconSizeDp, TypedValue.COMPLEX_UNIT_DIP)
                        setImageViewBitmap(R.id.app_icon, iconBitmap)
                    }
                    if (useBitmapText) {
                        setViewLayoutMargin(
                            R.id.app_label_box,
                            textGapMarginEdge,
                            textGapDp,
                            TypedValue.COMPLEX_UNIT_DIP
                        )
                        if (showLabel) {
                            setImageViewBitmap(
                                R.id.app_label_img,
                                TextBitmapRenderer.renderLabel(
                                    context = context,
                                    text = label,
                                    font = config.font,
                                    sizeSp = size.labelSp,
                                    colorArgb = effectiveTitleColor,
                                    effectiveTone = effectiveTone,
                                    dropShadow = config.dropShadow,
                                    alignment = alignment,
                                    maxWidthPx = maxTextWidthPx
                                )
                            )
                        }
                        setViewVisibility(R.id.app_label_box, if (showLabel) View.VISIBLE else View.INVISIBLE)
                    } else {
                        setViewLayoutMargin(
                            R.id.app_label,
                            textGapMarginEdge,
                            textGapDp,
                            TypedValue.COMPLEX_UNIT_DIP
                        )
                        setTextViewTextSize(R.id.app_label, TypedValue.COMPLEX_UNIT_SP, size.labelSp)
                        setTextViewText(R.id.app_label, label)
                        if (hasCustomTitleColor) {
                            setTextColor(R.id.app_label, effectiveTitleColor)
                        }
                        // Keep INVISIBLE (not GONE) so right-aligned rows retain layout_weight="1"
                        // and icons stay pinned to the configured edge with a full-width tap target.
                        setViewVisibility(R.id.app_label, if (showLabel) View.VISIBLE else View.INVISIBLE)
                    }
                    setOnClickFillInIntent(
                        R.id.app_row_root,
                        WidgetActionActivity.fillInAppTap(
                            appWidgetId = config.appWidgetId,
                            app = row.app,
                            hasHiddenNotifications = row.totalNotificationCount > 0,
                            badgeTapAction = config.badgeTapAction
                        )
                    )
                }
            }

            is WidgetRow.NotificationAppRow -> {
                val layoutId = if (useBitmapText) {
                    WidgetFontLayouts.notifBitmapLayout(alignment)
                } else {
                    WidgetFontLayouts.notifLayout(effectiveTone, config.dropShadow, alignment, config.font)
                }
                RemoteViews(context.packageName, layoutId).apply {
                    setViewPadding(R.id.notif_row_root, hPadPx, vPadPx, hPadPx, vPadPx)
                    if (hideIcons) {
                        val rawLabel = row.app.customLabel
                            ?: InstalledAppsRepository.resolveCurrentLabel(context, row.app)
                        val headerLabel = formatNoIconAppLabel(
                            rawLabel,
                            row.totalNotificationCount,
                            row.notifications.size
                        )
                        setViewVisibility(R.id.icon_touch_target, View.GONE)
                        setViewVisibility(R.id.notif_app_label, View.VISIBLE)
                        setViewPadding(R.id.notif_app_label, 0, 0, 0, effectiveNotifLineVPadBottomPx)
                        if (useBitmapText) {
                            setImageViewBitmap(
                                R.id.notif_app_label,
                                TextBitmapRenderer.renderLabel(
                                    context = context,
                                    text = headerLabel,
                                    font = config.font,
                                    sizeSp = size.labelSp,
                                    colorArgb = effectiveTitleColor,
                                    effectiveTone = effectiveTone,
                                    dropShadow = config.dropShadow,
                                    alignment = alignment,
                                    maxWidthPx = maxTextWidthPx
                                )
                            )
                        } else {
                            setTextViewTextSize(R.id.notif_app_label, TypedValue.COMPLEX_UNIT_SP, size.labelSp)
                            setTextViewText(R.id.notif_app_label, headerLabel)
                            if (hasCustomTitleColor) {
                                setTextColor(R.id.notif_app_label, effectiveTitleColor)
                            }
                        }
                        setOnClickFillInIntent(
                            R.id.notif_app_label,
                            WidgetActionActivity.fillInAppTap(
                                appWidgetId = config.appWidgetId,
                                app = row.app,
                                hasHiddenNotifications = row.totalNotificationCount > row.notifications.size,
                                badgeTapAction = config.badgeTapAction
                            )
                        )
                    } else {
                        val iconBitmap = IconBadgeRenderer.getAppIconBitmap(
                            context = context,
                            entry = row.app,
                            size = size,
                            totalNotificationCount = row.totalNotificationCount,
                            visibleNotificationCount = row.notifications.size,
                            iconStyle = config.iconStyle,
                            textColor = config.textColor,
                            customTextColor = iconCustomColor
                        )
                        setViewVisibility(R.id.notif_app_label, View.GONE)
                        setViewVisibility(R.id.icon_touch_target, View.VISIBLE)
                        setViewLayoutWidth(
                            R.id.icon_touch_target,
                            size.iconSlotDp,
                            TypedValue.COMPLEX_UNIT_DIP
                        )
                        setViewLayoutHeight(
                            R.id.icon_touch_target,
                            size.iconSlotDp,
                            TypedValue.COMPLEX_UNIT_DIP
                        )
                        setViewLayoutWidth(R.id.app_icon, size.iconSizeDp, TypedValue.COMPLEX_UNIT_DIP)
                        setViewLayoutHeight(R.id.app_icon, size.iconSizeDp, TypedValue.COMPLEX_UNIT_DIP)
                        setImageViewBitmap(R.id.app_icon, iconBitmap)
                        setOnClickFillInIntent(
                            R.id.icon_touch_target,
                            WidgetActionActivity.fillInAppTap(
                                appWidgetId = config.appWidgetId,
                                app = row.app,
                                hasHiddenNotifications = row.totalNotificationCount > row.notifications.size,
                                badgeTapAction = config.badgeTapAction
                            )
                        )
                    }
                    setViewLayoutMargin(
                        R.id.notif_text_column,
                        textGapMarginEdge,
                        textGapDp,
                        TypedValue.COMPLEX_UNIT_DIP
                    )

                    val notifIndentDp = if (hideIcons) size.textGapDp else 0f
                    val notifMaxWidthPx = (maxTextWidthPx - (notifIndentDp * density).roundToInt())
                        .coerceAtLeast((64f * density).roundToInt())
                    for (i in NOTIF_LINE_IDS.indices) {
                        val viewId = NOTIF_LINE_IDS[i]
                        val notif = row.notifications.getOrNull(i)
                        if (notif != null) {
                            setViewVisibility(viewId, View.VISIBLE)
                            setViewPadding(
                                viewId,
                                0,
                                effectiveNotifLineVPadTopPx,
                                0,
                                effectiveNotifLineVPadBottomPx
                            )
                            setViewLayoutMargin(
                                viewId,
                                textGapMarginEdge,
                                notifIndentDp,
                                TypedValue.COMPLEX_UNIT_DIP
                            )
                            if (useBitmapText) {
                                setImageViewBitmap(
                                    viewId,
                                    TextBitmapRenderer.renderNotification(
                                        context = context,
                                        notif = notif,
                                        font = config.font,
                                        sizeSp = size.notifSp,
                                        colorArgb = effectiveNotifTextColor,
                                        effectiveTone = effectiveTone,
                                        dropShadow = config.dropShadow,
                                        alignment = alignment,
                                        maxWidthPx = notifMaxWidthPx,
                                        titleColorArgb = effectiveTitleColor
                                    )
                                )
                            } else {
                                setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, size.notifSp)
                                setTextViewText(
                                    viewId,
                                    formatNotificationSpannable(
                                        notif = notif,
                                        titleColorArgb = effectiveTitleColor,
                                        bodyColorArgb = effectiveNotifTextColor
                                    )
                                )
                                if (hasCustomNotifTextColor) {
                                    setTextColor(viewId, effectiveNotifTextColor)
                                }
                            }
                            setOnClickFillInIntent(
                                viewId,
                                WidgetActionActivity.fillInOpenNotification(row.app, notif.sbnKey)
                            )
                        } else {
                            setViewVisibility(viewId, View.GONE)
                        }
                    }
                }
            }

            is WidgetRow.FolderAppRow -> {
                val layoutId = if (useBitmapText) {
                    WidgetFontLayouts.appBitmapLayout(alignment)
                } else {
                    WidgetFontLayouts.appLayout(effectiveTone, config.dropShadow, alignment, config.font)
                }
                val showLabel = hideIcons || config.appLabelVisibility == AppLabelVisibility.NO_NOTIFICATIONS
                val label = when {
                    !showLabel -> ""
                    hideIcons -> formatNoIconAppLabel(row.groupName, row.totalNotificationCount, 0)
                    else -> row.groupName
                }
                RemoteViews(context.packageName, layoutId).apply {
                    setViewPadding(R.id.app_row_root, hPadPx, vPadPx, hPadPx, vPadPx)
                    if (hideIcons) {
                        setViewVisibility(R.id.icon_box, View.GONE)
                    } else {
                        val iconBitmap = IconBadgeRenderer.getFolderIconBitmap(
                            context = context,
                            groupId = row.groupId,
                            folderIconOverride = row.folderIconOverride,
                            size = size,
                            totalNotificationCount = row.totalNotificationCount,
                            visibleNotificationCount = 0,
                            iconStyle = config.iconStyle,
                            textColor = config.textColor,
                            customTextColor = iconCustomColor
                        )
                        setViewVisibility(R.id.icon_box, View.VISIBLE)
                        setViewLayoutWidth(R.id.icon_box, size.iconSlotDp, TypedValue.COMPLEX_UNIT_DIP)
                        setViewLayoutHeight(R.id.icon_box, size.iconSlotDp, TypedValue.COMPLEX_UNIT_DIP)
                        setViewLayoutWidth(R.id.app_icon, size.iconSizeDp, TypedValue.COMPLEX_UNIT_DIP)
                        setViewLayoutHeight(R.id.app_icon, size.iconSizeDp, TypedValue.COMPLEX_UNIT_DIP)
                        setImageViewBitmap(R.id.app_icon, iconBitmap)
                    }
                    if (useBitmapText) {
                        setViewLayoutMargin(
                            R.id.app_label_box,
                            textGapMarginEdge,
                            textGapDp,
                            TypedValue.COMPLEX_UNIT_DIP
                        )
                        if (showLabel) {
                            setImageViewBitmap(
                                R.id.app_label_img,
                                TextBitmapRenderer.renderLabel(
                                    context = context,
                                    text = label,
                                    font = config.font,
                                    sizeSp = size.labelSp,
                                    colorArgb = effectiveTitleColor,
                                    effectiveTone = effectiveTone,
                                    dropShadow = config.dropShadow,
                                    alignment = alignment,
                                    maxWidthPx = maxTextWidthPx
                                )
                            )
                        }
                        setViewVisibility(R.id.app_label_box, if (showLabel) View.VISIBLE else View.INVISIBLE)
                    } else {
                        setViewLayoutMargin(
                            R.id.app_label,
                            textGapMarginEdge,
                            textGapDp,
                            TypedValue.COMPLEX_UNIT_DIP
                        )
                        setTextViewTextSize(R.id.app_label, TypedValue.COMPLEX_UNIT_SP, size.labelSp)
                        setTextViewText(R.id.app_label, label)
                        if (hasCustomTitleColor) {
                            setTextColor(R.id.app_label, effectiveTitleColor)
                        }
                        setViewVisibility(R.id.app_label, if (showLabel) View.VISIBLE else View.INVISIBLE)
                    }
                    setOnClickFillInIntent(
                        R.id.app_row_root,
                        WidgetActionActivity.fillInOpenFolder(row.appWidgetId, row.groupId)
                    )
                }
            }

            is WidgetRow.FolderNotificationRow -> {
                val layoutId = if (useBitmapText) {
                    WidgetFontLayouts.notifBitmapLayout(alignment)
                } else {
                    WidgetFontLayouts.notifLayout(effectiveTone, config.dropShadow, alignment, config.font)
                }
                RemoteViews(context.packageName, layoutId).apply {
                    setViewPadding(R.id.notif_row_root, hPadPx, vPadPx, hPadPx, vPadPx)
                    if (hideIcons) {
                        val headerLabel = formatNoIconAppLabel(
                            row.groupName,
                            row.totalNotificationCount,
                            row.notifications.size
                        )
                        setViewVisibility(R.id.icon_touch_target, View.GONE)
                        setViewVisibility(R.id.notif_app_label, View.VISIBLE)
                        setViewPadding(R.id.notif_app_label, 0, 0, 0, effectiveNotifLineVPadBottomPx)
                        if (useBitmapText) {
                            setImageViewBitmap(
                                R.id.notif_app_label,
                                TextBitmapRenderer.renderLabel(
                                    context = context,
                                    text = headerLabel,
                                    font = config.font,
                                    sizeSp = size.labelSp,
                                    colorArgb = effectiveTitleColor,
                                    effectiveTone = effectiveTone,
                                    dropShadow = config.dropShadow,
                                    alignment = alignment,
                                    maxWidthPx = maxTextWidthPx
                                )
                            )
                        } else {
                            setTextViewTextSize(R.id.notif_app_label, TypedValue.COMPLEX_UNIT_SP, size.labelSp)
                            setTextViewText(R.id.notif_app_label, headerLabel)
                            if (hasCustomTitleColor) {
                                setTextColor(R.id.notif_app_label, effectiveTitleColor)
                            }
                        }
                        setOnClickFillInIntent(
                            R.id.notif_app_label,
                            WidgetActionActivity.fillInOpenFolder(row.appWidgetId, row.groupId)
                        )
                    } else {
                        val iconBitmap = IconBadgeRenderer.getFolderIconBitmap(
                            context = context,
                            groupId = row.groupId,
                            folderIconOverride = row.folderIconOverride,
                            size = size,
                            totalNotificationCount = row.totalNotificationCount,
                            visibleNotificationCount = row.notifications.size,
                            iconStyle = config.iconStyle,
                            textColor = config.textColor,
                            customTextColor = iconCustomColor
                        )
                        setViewVisibility(R.id.notif_app_label, View.GONE)
                        setViewVisibility(R.id.icon_touch_target, View.VISIBLE)
                        setViewLayoutWidth(
                            R.id.icon_touch_target,
                            size.iconSlotDp,
                            TypedValue.COMPLEX_UNIT_DIP
                        )
                        setViewLayoutHeight(
                            R.id.icon_touch_target,
                            size.iconSlotDp,
                            TypedValue.COMPLEX_UNIT_DIP
                        )
                        setViewLayoutWidth(R.id.app_icon, size.iconSizeDp, TypedValue.COMPLEX_UNIT_DIP)
                        setViewLayoutHeight(R.id.app_icon, size.iconSizeDp, TypedValue.COMPLEX_UNIT_DIP)
                        setImageViewBitmap(R.id.app_icon, iconBitmap)
                        setOnClickFillInIntent(
                            R.id.icon_touch_target,
                            WidgetActionActivity.fillInOpenFolder(row.appWidgetId, row.groupId)
                        )
                    }
                    setViewLayoutMargin(
                        R.id.notif_text_column,
                        textGapMarginEdge,
                        textGapDp,
                        TypedValue.COMPLEX_UNIT_DIP
                    )

                    val notifIndentDp = if (hideIcons) size.textGapDp else 0f
                    val notifMaxWidthPx = (maxTextWidthPx - (notifIndentDp * density).roundToInt())
                        .coerceAtLeast((64f * density).roundToInt())
                    for (i in NOTIF_LINE_IDS.indices) {
                        val viewId = NOTIF_LINE_IDS[i]
                        val item = row.notifications.getOrNull(i)
                        if (item != null) {
                            setViewVisibility(viewId, View.VISIBLE)
                            setViewPadding(
                                viewId,
                                0,
                                effectiveNotifLineVPadTopPx,
                                0,
                                effectiveNotifLineVPadBottomPx
                            )
                            setViewLayoutMargin(
                                viewId,
                                textGapMarginEdge,
                                notifIndentDp,
                                TypedValue.COMPLEX_UNIT_DIP
                            )
                            if (useBitmapText) {
                                setImageViewBitmap(
                                    viewId,
                                    TextBitmapRenderer.renderNotification(
                                        context = context,
                                        notif = item.notification,
                                        font = config.font,
                                        sizeSp = size.notifSp,
                                        colorArgb = effectiveNotifTextColor,
                                        effectiveTone = effectiveTone,
                                        dropShadow = config.dropShadow,
                                        alignment = alignment,
                                        maxWidthPx = notifMaxWidthPx,
                                        titleColorArgb = effectiveTitleColor
                                    )
                                )
                            } else {
                                setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, size.notifSp)
                                setTextViewText(
                                    viewId,
                                    formatNotificationSpannable(
                                        notif = item.notification,
                                        titleColorArgb = effectiveTitleColor,
                                        bodyColorArgb = effectiveNotifTextColor
                                    )
                                )
                                if (hasCustomNotifTextColor) {
                                    setTextColor(viewId, effectiveNotifTextColor)
                                }
                            }
                            setOnClickFillInIntent(
                                viewId,
                                WidgetActionActivity.fillInOpenNotification(item.app, item.notification.sbnKey)
                            )
                        } else {
                            setViewVisibility(viewId, View.GONE)
                        }
                    }
                }
            }

            is WidgetRow.CollapsedIconsRow -> {
                val collapsedLayoutId = selectCollapsedLayout(alignment)
                RemoteViews(context.packageName, collapsedLayoutId).apply {
                    setViewPadding(R.id.collapsed_row_root, hPadPx, vPadPx, hPadPx, vPadPx)
                    for (i in SLOT_CONTAINER_IDS.indices) {
                        val slotContainerId = SLOT_CONTAINER_IDS[i]
                        val slotIconId = SLOT_ICON_IDS[i]
                        val app: AppEntry? = row.apps.getOrNull(i)
                        if (app != null) {
                            setViewVisibility(slotContainerId, View.VISIBLE)
                            setViewLayoutWidth(
                                slotContainerId,
                                size.iconSlotDp,
                                TypedValue.COMPLEX_UNIT_DIP
                            )
                            setViewLayoutHeight(
                                slotContainerId,
                                size.iconSlotDp,
                                TypedValue.COMPLEX_UNIT_DIP
                            )
                            if (i > 0) {
                                setViewLayoutMargin(
                                    slotContainerId,
                                    RemoteViews.MARGIN_START,
                                    size.collapsedGapDp,
                                    TypedValue.COMPLEX_UNIT_DIP
                                )
                            }
                            setViewLayoutWidth(
                                slotIconId,
                                size.iconSizeDp,
                                TypedValue.COMPLEX_UNIT_DIP
                            )
                            setViewLayoutHeight(
                                slotIconId,
                                size.iconSizeDp,
                                TypedValue.COMPLEX_UNIT_DIP
                            )
                            val totalCount = row.notificationCounts[app.uniqueKey] ?: 0
                            setImageViewBitmap(
                                slotIconId,
                                IconBadgeRenderer.getAppIconBitmap(
                                    context = context,
                                    entry = app,
                                    size = size,
                                    totalNotificationCount = totalCount,
                                    visibleNotificationCount = 0,
                                    iconStyle = config.iconStyle,
                                    textColor = config.textColor,
                                    customTextColor = iconCustomColor
                                )
                            )
                            setOnClickFillInIntent(
                                slotContainerId,
                                WidgetActionActivity.fillInAppTap(
                                    appWidgetId = config.appWidgetId,
                                    app = app,
                                    hasHiddenNotifications = totalCount > 0,
                                    badgeTapAction = config.badgeTapAction
                                )
                            )
                        } else {
                            setViewVisibility(slotContainerId, View.GONE)
                        }
                    }
                }
            }
        }
    }

    private fun RemoteViews.applyStatusRowSizing(
        size: WidgetSize,
        hPadPx: Int,
        vPadPx: Int,
        textGapMarginEdge: Int,
        useBitmapText: Boolean
    ) {
        setViewPadding(R.id.status_row_root, hPadPx, vPadPx, hPadPx, vPadPx)
        setViewLayoutWidth(R.id.status_icon_box, size.iconSlotDp, TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutHeight(R.id.status_icon_box, size.iconSlotDp, TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutWidth(R.id.status_icon, size.statusIconDp, TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutHeight(R.id.status_icon, size.statusIconDp, TypedValue.COMPLEX_UNIT_DIP)
        if (useBitmapText) {
            setViewLayoutMargin(
                R.id.status_label_box,
                textGapMarginEdge,
                size.textGapDp,
                TypedValue.COMPLEX_UNIT_DIP
            )
        } else {
            setViewLayoutMargin(
                R.id.status_label,
                textGapMarginEdge,
                size.textGapDp,
                TypedValue.COMPLEX_UNIT_DIP
            )
            setTextViewTextSize(R.id.status_label, TypedValue.COMPLEX_UNIT_SP, size.notifSp)
        }
    }

    internal fun formatNoIconAppLabel(
        label: String,
        totalNotificationCount: Int,
        visibleNotificationCount: Int
    ): String = if (totalNotificationCount > visibleNotificationCount) {
        "$label ($totalNotificationCount)"
    } else {
        label
    }

    internal fun formatNotificationSpannable(
        notif: FilteredNotification,
        titleColorArgb: Int? = null,
        bodyColorArgb: Int? = null
    ): CharSequence {
        val builder = SpannableStringBuilder()
        if (notif.title.isNotEmpty()) {
            builder.append(notif.title)
            builder.setSpan(
                StyleSpan(Typeface.BOLD),
                0,
                notif.title.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            if (titleColorArgb != null && titleColorArgb != bodyColorArgb) {
                builder.setSpan(
                    ForegroundColorSpan(titleColorArgb),
                    0,
                    notif.title.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            if (notif.body.isNotEmpty()) {
                builder.append("  ")
                builder.append(notif.body)
            }
        } else {
            builder.append(notif.body)
        }
        return builder
    }

    private fun selectBackgroundDrawable(background: WidgetBackground, textColor: ToneColor): Int =
        when (background) {
            WidgetBackground.TRANSPARENT -> android.R.color.transparent
            WidgetBackground.TRANSLUCENT -> if (textColor == ToneColor.WHITE) {
                R.drawable.widget_bg_translucent_dark
            } else {
                R.drawable.widget_bg_translucent_light
            }
            WidgetBackground.OPAQUE -> if (textColor == ToneColor.WHITE) {
                R.drawable.widget_bg_opaque_dark
            } else {
                R.drawable.widget_bg_opaque_light
            }
        }

    private fun selectCollapsedLayout(alignment: WidgetAlignment): Int =
        if (alignment == WidgetAlignment.RIGHT) {
            R.layout.widget_item_collapsed_row_right
        } else {
            R.layout.widget_item_collapsed_row
        }
}
