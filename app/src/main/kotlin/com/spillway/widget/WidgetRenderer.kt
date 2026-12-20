package com.spillway.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.spillway.R
import com.spillway.data.InstalledAppsRepository
import com.spillway.data.WidgetConfigStore
import com.spillway.model.AppEntry
import com.spillway.model.ToneColor
import com.spillway.model.WidgetBackground
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetSize
import com.spillway.notification.FilteredNotification
import com.spillway.notification.NotificationRepository
import kotlin.math.roundToInt

object WidgetRenderer {

    private const val COLLECTION_VIEW_TYPE_COUNT = 4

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

    private val NOTIF_LINE_IDS = intArrayOf(
        R.id.notif_line_1,
        R.id.notif_line_2,
        R.id.notif_line_3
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

    fun updateWidget(context: Context, appWidgetId: Int) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext) ?: return
        val store = WidgetConfigStore(appContext)
        val config = store.load(appWidgetId)

        val options = manager.getAppWidgetOptions(appWidgetId)
        val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val hasAccess = NotificationRepository.isNotificationAccessGranted(appContext)
        val notifications = NotificationRepository.summaries.value

        val rows = WidgetRowBuilder.buildRows(
            config = config,
            notifications = notifications,
            hasNotificationAccess = hasAccess,
            minWidthDp = minWidthDp
        )

        val collectionBuilder = RemoteViews.RemoteCollectionItems.Builder()
            .setHasStableIds(true)
            .setViewTypeCount(COLLECTION_VIEW_TYPE_COUNT)

        for (row in rows) {
            val itemViews = buildItemRemoteViews(appContext, config, row)
            collectionBuilder.addItem(row.stableId, itemViews)
        }

        val rootViews = RemoteViews(appContext.packageName, R.layout.widget_root)
        val bgResId = selectBackgroundDrawable(config.background, config.textColor)
        rootViews.setInt(R.id.widget_root, "setBackgroundResource", bgResId)
        val rootPadPx = if (config.background == WidgetBackground.TRANSPARENT) {
            0
        } else {
            (4f * appContext.resources.displayMetrics.density).roundToInt()
        }
        rootViews.setViewPadding(R.id.widget_root, rootPadPx, rootPadPx, rootPadPx, rootPadPx)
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

        manager.updateAppWidget(appWidgetId, rootViews)
    }

    private fun buildItemRemoteViews(
        context: Context,
        config: WidgetConfig,
        row: WidgetRow
    ): RemoteViews {
        val size = config.size
        val density = context.resources.displayMetrics.density
        val hPadPx = (size.rowHorizontalPaddingDp * density).roundToInt()
        val vPadPx = (size.rowVerticalPaddingDp * density).roundToInt()
        val notifLineVPadPx = (size.notifLineVerticalPaddingDp * density).roundToInt()

        return when (row) {
            is WidgetRow.PermissionWarningRow -> {
                val layoutId = selectStatusLayout(config.textColor, config.dropShadow)
                RemoteViews(context.packageName, layoutId).apply {
                    applyStatusRowSizing(size, hPadPx, vPadPx)
                    setImageViewResource(R.id.status_icon, R.drawable.ic_warning_amber)
                    setTextViewText(R.id.status_label, context.getString(R.string.widget_permission_missing))
                    setOnClickFillInIntent(
                        R.id.status_row_root,
                        WidgetActionActivity.fillInRequestPermission()
                    )
                }
            }

            is WidgetRow.EmptyConfigRow -> {
                val layoutId = selectStatusLayout(config.textColor, config.dropShadow)
                RemoteViews(context.packageName, layoutId).apply {
                    applyStatusRowSizing(size, hPadPx, vPadPx)
                    setImageViewResource(R.id.status_icon, R.drawable.ic_add_apps)
                    setTextViewText(R.id.status_label, context.getString(R.string.widget_empty_config))
                    setOnClickFillInIntent(
                        R.id.status_row_root,
                        WidgetActionActivity.fillInEditWidget(row.appWidgetId)
                    )
                }
            }

            is WidgetRow.StandardAppRow -> {
                val layoutId = selectAppLayout(config.textColor, config.dropShadow)
                val iconBitmap = IconBadgeRenderer.getAppIconBitmap(
                    context = context,
                    entry = row.app,
                    size = size,
                    iconStyle = config.iconStyle,
                    textColor = config.textColor
                )
                val label = row.app.customLabel ?: InstalledAppsRepository.resolveCurrentLabel(context, row.app)
                RemoteViews(context.packageName, layoutId).apply {
                    setViewPadding(R.id.app_row_root, hPadPx, vPadPx, hPadPx, vPadPx)
                    setViewLayoutWidth(R.id.icon_box, size.iconSlotDp, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutHeight(R.id.icon_box, size.iconSlotDp, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutWidth(R.id.app_icon, size.iconSizeDp, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutHeight(R.id.app_icon, size.iconSizeDp, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutMargin(
                        R.id.app_label,
                        RemoteViews.MARGIN_START,
                        size.textGapDp,
                        TypedValue.COMPLEX_UNIT_DIP
                    )
                    setTextViewTextSize(R.id.app_label, TypedValue.COMPLEX_UNIT_SP, size.labelSp)

                    setImageViewBitmap(R.id.app_icon, iconBitmap)
                    setTextViewText(R.id.app_label, label)
                    setOnClickFillInIntent(
                        R.id.app_row_root,
                        WidgetActionActivity.fillInLaunchApp(row.app)
                    )
                }
            }

            is WidgetRow.NotificationAppRow -> {
                val layoutId = selectNotifLayout(config.textColor, config.dropShadow)
                val iconBitmap = IconBadgeRenderer.getAppIconBitmap(
                    context = context,
                    entry = row.app,
                    size = size,
                    totalNotificationCount = row.totalNotificationCount,
                    iconStyle = config.iconStyle,
                    textColor = config.textColor
                )
                RemoteViews(context.packageName, layoutId).apply {
                    setViewPadding(R.id.notif_row_root, hPadPx, vPadPx, hPadPx, vPadPx)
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
                    setViewLayoutMargin(
                        R.id.notif_text_column,
                        RemoteViews.MARGIN_START,
                        size.textGapDp,
                        TypedValue.COMPLEX_UNIT_DIP
                    )

                    setImageViewBitmap(R.id.app_icon, iconBitmap)
                    setOnClickFillInIntent(
                        R.id.icon_touch_target,
                        WidgetActionActivity.fillInLaunchApp(row.app)
                    )

                    for (i in NOTIF_LINE_IDS.indices) {
                        val viewId = NOTIF_LINE_IDS[i]
                        val notif = row.notifications.getOrNull(i)
                        if (notif != null) {
                            setViewVisibility(viewId, View.VISIBLE)
                            setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, size.notifSp)
                            setViewPadding(viewId, 0, notifLineVPadPx, 0, notifLineVPadPx)
                            setTextViewText(viewId, formatNotificationSpannable(notif))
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

            is WidgetRow.CollapsedIconsRow -> {
                RemoteViews(context.packageName, R.layout.widget_item_collapsed_row).apply {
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
                            setImageViewBitmap(
                                slotIconId,
                                IconBadgeRenderer.getAppIconBitmap(
                                    context = context,
                                    entry = app,
                                    size = size,
                                    iconStyle = config.iconStyle,
                                    textColor = config.textColor
                                )
                            )
                            setOnClickFillInIntent(
                                slotContainerId,
                                WidgetActionActivity.fillInLaunchApp(app)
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
        vPadPx: Int
    ) {
        setViewPadding(R.id.status_row_root, hPadPx, vPadPx, hPadPx, vPadPx)
        setViewLayoutWidth(R.id.status_icon_box, size.iconSlotDp, TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutHeight(R.id.status_icon_box, size.iconSlotDp, TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutWidth(R.id.status_icon, size.statusIconDp, TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutHeight(R.id.status_icon, size.statusIconDp, TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutMargin(
            R.id.status_label,
            RemoteViews.MARGIN_START,
            size.textGapDp,
            TypedValue.COMPLEX_UNIT_DIP
        )
        setTextViewTextSize(R.id.status_label, TypedValue.COMPLEX_UNIT_SP, size.notifSp)
    }

    internal fun formatNotificationSpannable(notif: FilteredNotification): CharSequence {
        val builder = SpannableStringBuilder()
        if (notif.title.isNotEmpty()) {
            builder.append(notif.title)
            builder.setSpan(
                StyleSpan(Typeface.BOLD),
                0,
                notif.title.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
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

    private fun selectAppLayout(textColor: ToneColor, dropShadow: Boolean): Int =
        when (textColor) {
            ToneColor.WHITE -> if (dropShadow) {
                R.layout.widget_item_app_white_black
            } else {
                R.layout.widget_item_app_white_noshadow
            }
            ToneColor.BLACK -> if (dropShadow) {
                R.layout.widget_item_app_black_white
            } else {
                R.layout.widget_item_app_black_noshadow
            }
        }

    private fun selectNotifLayout(textColor: ToneColor, dropShadow: Boolean): Int =
        when (textColor) {
            ToneColor.WHITE -> if (dropShadow) {
                R.layout.widget_item_notif_white_black
            } else {
                R.layout.widget_item_notif_white_noshadow
            }
            ToneColor.BLACK -> if (dropShadow) {
                R.layout.widget_item_notif_black_white
            } else {
                R.layout.widget_item_notif_black_noshadow
            }
        }

    private fun selectStatusLayout(textColor: ToneColor, dropShadow: Boolean): Int =
        when (textColor) {
            ToneColor.WHITE -> if (dropShadow) {
                R.layout.widget_item_status_white_black
            } else {
                R.layout.widget_item_status_white_noshadow
            }
            ToneColor.BLACK -> if (dropShadow) {
                R.layout.widget_item_status_black_white
            } else {
                R.layout.widget_item_status_black_noshadow
            }
        }
}
