package com.spillway.widget

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.AccelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedDispatcher
import com.spillway.R
import com.spillway.data.WidgetConfigStore
import com.spillway.model.AppLabelVisibility
import com.spillway.model.ToneColor
import com.spillway.model.WidgetAlignment
import com.spillway.notification.NotificationRepository
import com.spillway.notification.SpillwayNotificationService
import kotlin.math.roundToInt

/**
 * Translucent floating popup card anchored near the tapped folder icon (`sourceBounds`).
 * Reuses the exact same [WidgetRowBuilder] + [WidgetRenderer] `RemoteViews` layouts so
 * folder contents match the widget pixel-for-pixel with zero layout duplication.
 */
class FolderPopupActivity : Activity() {

    private var blurEnabled = false
    private var targetBlurRadiusPx = 0
    private var currentAnimator: ValueAnimator? = null
    private var isDismissing = false
    private var cardView: View? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT
        ) {
            dismissAnimated()
        }
        val groupId = intent.getStringExtra(EXTRA_GROUP_ID)
        val appUniqueKey = intent.getStringExtra(EXTRA_APP_UNIQUE_KEY)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID ||
            (groupId.isNullOrEmpty() && appUniqueKey.isNullOrEmpty())
        ) {
            finish()
            return
        }

        val config = WidgetConfigStore(this).load(widgetId)
        // Always show application names inside the popup, even when the widget hides them.
        val popupConfig = config.copy(appLabelVisibility = AppLabelVisibility.NO_NOTIFICATIONS)
        val notifications = if (popupConfig.isDemo) {
            DemoWidgetProvider.buildDemoNotifications(popupConfig)
        } else {
            NotificationRepository.summaries.value
        }

        val popupApps: List<com.spillway.model.AppEntry>
        val rows = if (!appUniqueKey.isNullOrEmpty()) {
            val app = config.groups.asSequence()
                .flatMap { it.apps.asSequence() }
                .firstOrNull { it.uniqueKey == appUniqueKey }
            if (app == null) {
                finish()
                return
            }
            popupApps = listOf(app)
            WidgetRowBuilder.buildAppPopupRows(popupConfig, app, notifications)
        } else {
            val group = config.groups.firstOrNull { it.id == groupId }
            if (group == null || group.apps.isEmpty()) {
                finish()
                return
            }
            popupApps = group.apps
            WidgetRowBuilder.buildFolderPopupRows(popupConfig, group, notifications)
        }

        val clearableKeys = popupApps
            .asSequence()
            .flatMap { app -> notifications[app.packageProfileKey]?.allNotifications.orEmpty().asSequence() }
            .map { it.sbnKey }
            .distinct()
            .filter { key ->
                if (key.startsWith(DemoWidgetProvider.DEMO_KEY_PREFIX)) return@filter false
                val target = NotificationRepository.getActionTarget(key)
                    ?: SpillwayNotificationService.findLiveActionTarget(key)
                target == null || target.isClearable
            }
            .toList()
        val density = resources.displayMetrics.density
        val marginPx = (12f * density).roundToInt()
        val cardPadPx = (6f * density).roundToInt()

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = true
            isFocusable = true
            setOnClickListener { dismissAnimated() }
        }

        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val maxCardWidth = (screenWidth - marginPx * 2).coerceAtMost((360f * density).roundToInt())
        val minCardWidth = (220f * density).roundToInt().coerceAtMost(maxCardWidth)
        val sourceBounds: Rect? = intent.getParcelableExtra(EXTRA_SOURCE_BOUNDS, Rect::class.java)
        val targetWidth = if (sourceBounds != null && sourceBounds.width() > 0) {
            sourceBounds.width().coerceIn(minCardWidth, maxCardWidth)
        } else {
            (screenWidth * 0.82f).roundToInt().coerceIn(minCardWidth, maxCardWidth)
        }
        val popupContentWidthDp = ((targetWidth - cardPadPx * 2) / density).toInt()

        for (row in rows) {
            val remoteViews = WidgetRenderer.buildItemRemoteViews(
                this,
                popupConfig,
                row,
                minWidthDp = popupContentWidthDp,
                useRowHorizontalPadding = true
            )
            val view = runCatching { remoteViews.apply(this, listContainer) }.getOrNull() ?: continue
            bindPopupRowClicks(view, row)
            listContainer.addView(view)
        }

        val scrollView = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(listContainer)
        }

        val cardContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        if (clearableKeys.isNotEmpty()) {
            val isLightText = popupConfig.effectiveTone == ToneColor.WHITE
            val pillFillColor = if (isLightText) Color.argb(34, 255, 255, 255) else Color.argb(22, 0, 0, 0)
            val pillStrokeColor = if (isLightText) Color.argb(56, 255, 255, 255) else Color.argb(40, 0, 0, 0)
            val pillRippleColor = if (isLightText) Color.argb(64, 255, 255, 255) else Color.argb(44, 0, 0, 0)

            val pillShape = GradientDrawable().apply {
                cornerRadius = 999f * density
                setColor(pillFillColor)
                setStroke((1f * density).roundToInt().coerceAtLeast(1), pillStrokeColor)
            }
            val pillMask = GradientDrawable().apply {
                cornerRadius = 999f * density
                setColor(Color.WHITE)
            }

            val clearButton = TextView(this).apply {
                text = getString(R.string.popup_clear_all)
                setTextColor(popupConfig.effectiveTextColorArgb)
                typeface = TextBitmapRenderer.getTypeface(this@FolderPopupActivity, popupConfig.font)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, (popupConfig.size.notifSp * 0.9f).coerceIn(11.5f, 15f))
                includeFontPadding = false
                gravity = Gravity.CENTER
                minHeight = (30f * density).roundToInt()
                val hPad = (12f * density).roundToInt()
                val vPad = (5f * density).roundToInt()
                setPadding(hPad, vPad, hPad, vPad)
                background = RippleDrawable(ColorStateList.valueOf(pillRippleColor), pillShape, pillMask)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    WidgetActionActivity.clearNotifications(applicationContext, clearableKeys)
                    dismissAnimated()
                }
            }

            val headerPadH = (popupConfig.size.rowHorizontalPaddingDp * density).roundToInt()
            val headerPadV = (4f * density).roundToInt()
            val headerRow = FrameLayout(this).apply {
                setPadding(headerPadH, headerPadV, headerPadH, (2f * density).roundToInt())
                addView(
                    clearButton,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        gravity = Gravity.CENTER_VERTICAL or
                            if (popupConfig.alignment == WidgetAlignment.RIGHT) Gravity.START else Gravity.END
                    }
                )
            }
            cardContent.addView(
                headerRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        cardContent.addView(
            scrollView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        blurEnabled = windowManager.isCrossWindowBlurEnabled
        targetBlurRadiusPx = if (blurEnabled) (24f * density).roundToInt() else 0
        if (blurEnabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        }
        // Start with 0 blur and 0 dim so they fade in smoothly with the card.
        window.attributes = window.attributes.apply {
            dimAmount = 0f
            if (blurEnabled) blurBehindRadius = 0
        }

        val cardBgColor = if (popupConfig.effectiveTone == ToneColor.WHITE) {
            Color.argb(if (blurEnabled) 180 else 220, 22, 24, 28)
        } else {
            Color.argb(if (blurEnabled) 195 else 232, 245, 245, 248)
        }
        val strokeColor = if (popupConfig.effectiveTone == ToneColor.WHITE) {
            Color.argb(46, 255, 255, 255)
        } else {
            Color.argb(38, 0, 0, 0)
        }
        val cardBackground = GradientDrawable().apply {
            cornerRadius = 20f * density
            setColor(cardBgColor)
            setStroke((1f * density).roundToInt().coerceAtLeast(1), strokeColor)
        }

        val card = FrameLayout(this).apply {
            background = cardBackground
            elevation = 12f * density
            clipToOutline = true
            setPadding(cardPadPx, cardPadPx, cardPadPx, cardPadPx)
            // Consume taps on empty card area so they don't dismiss via root click listener
            isClickable = true
            isFocusable = true
            alpha = 0f
            scaleX = START_SCALE
            scaleY = START_SCALE
            translationY = 10f * density
            addView(
                cardContent,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        cardView = card

        val cardParams = FrameLayout.LayoutParams(
            targetWidth,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        root.addView(card, cardParams)
        setContentView(root)

        card.post {
            positionCard(
                root = root,
                card = card,
                scrollView = scrollView,
                sourceBounds = sourceBounds,
                alignment = popupConfig.alignment,
                marginPx = marginPx,
                fallbackWidth = screenWidth,
                fallbackHeight = screenHeight
            )
            // Pivot horizontally toward the widget's alignment edge so the card expands from the press.
            card.pivotX = if (popupConfig.alignment == WidgetAlignment.RIGHT) card.width.toFloat() else 0f
            card.pivotY = card.height / 2f
            animateEnter(card, density)
        }
    }

    override fun finish() {
        currentAnimator?.cancel()
        currentAnimator = null
        super.finish()
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
    }

    private fun animateEnter(card: View, density: Float) {
        currentAnimator?.cancel()
        val startOffsetY = 10f * density
        currentAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ENTER_DURATION_MS
            interpolator = DecelerateInterpolator(2.2f)
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                applyTransitionProgress(card, t, startOffsetY)
            }
            start()
        }
    }

    private fun dismissAnimated() {
        if (isDismissing) return
        val card = cardView ?: run {
            finish()
            return
        }
        isDismissing = true
        currentAnimator?.cancel()
        val startOffsetY = 8f * resources.displayMetrics.density
        val startProgress = card.alpha.coerceIn(0f, 1f)
        currentAnimator = ValueAnimator.ofFloat(startProgress, 0f).apply {
            duration = EXIT_DURATION_MS
            interpolator = AccelerateInterpolator(1.6f)
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                applyTransitionProgress(card, t, startOffsetY)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    finish()
                }
            })
            start()
        }
    }

    private fun applyTransitionProgress(card: View, progress: Float, offsetY: Float) {
        val scale = START_SCALE + (1f - START_SCALE) * progress
        card.alpha = progress
        card.scaleX = scale
        card.scaleY = scale
        card.translationY = offsetY * (1f - progress)

        if (!isFinishing && !isDestroyed) {
            window.attributes = window.attributes.apply {
                dimAmount = TARGET_DIM_AMOUNT * progress
                if (blurEnabled) {
                    blurBehindRadius = (targetBlurRadiusPx * progress).roundToInt()
                }
            }
        }
    }

    private fun bindPopupRowClicks(view: View, row: WidgetRow) {
        when (row) {
            is WidgetRow.StandardAppRow -> {
                val clickTarget = view.findViewById<View>(R.id.app_row_root) ?: view
                clickTarget.setOnClickListener {
                    val bounds = Rect().also { clickTarget.getGlobalVisibleRect(it) }
                    WidgetActionActivity.launchApp(
                        activity = this,
                        packageName = row.app.packageName,
                        activityName = row.app.activityName,
                        userSerial = row.app.userSerialNumber,
                        sourceBounds = bounds
                    )
                    finish()
                }
            }

            is WidgetRow.NotificationAppRow -> {
                val launchHandler = View.OnClickListener { target ->
                    val bounds = Rect().also { target.getGlobalVisibleRect(it) }
                    WidgetActionActivity.launchApp(
                        activity = this,
                        packageName = row.app.packageName,
                        activityName = row.app.activityName,
                        userSerial = row.app.userSerialNumber,
                        sourceBounds = bounds
                    )
                    finish()
                }
                view.findViewById<View>(R.id.icon_touch_target)?.setOnClickListener(launchHandler)
                view.findViewById<View>(R.id.notif_app_label)?.setOnClickListener(launchHandler)
                for (i in WidgetRenderer.NOTIF_LINE_IDS.indices) {
                    val notif = row.notifications.getOrNull(i) ?: continue
                    val lineView = view.findViewById<View>(WidgetRenderer.NOTIF_LINE_IDS[i]) ?: continue
                    lineView.setOnClickListener {
                        val bounds = Rect().also { lineView.getGlobalVisibleRect(it) }
                        WidgetActionActivity.openNotification(
                            activity = this,
                            packageName = row.app.packageName,
                            activityName = row.app.activityName,
                            userSerial = row.app.userSerialNumber,
                            sbnKey = notif.sbnKey,
                            sourceBounds = bounds
                        )
                        finish()
                    }
                }
            }

            else -> Unit
        }
    }

    private fun positionCard(
        root: View,
        card: View,
        scrollView: View,
        sourceBounds: Rect?,
        alignment: WidgetAlignment,
        marginPx: Int,
        fallbackWidth: Int,
        fallbackHeight: Int
    ) {
        val rootWidth = root.width.takeIf { it > 0 } ?: fallbackWidth
        val rootHeight = root.height.takeIf { it > 0 } ?: fallbackHeight
        val maxHeight = (rootHeight - marginPx * 2).coerceAtLeast(1)

        if (card.height > maxHeight) {
            scrollView.layoutParams = (scrollView.layoutParams as LinearLayout.LayoutParams).apply {
                height = 0
                weight = 1f
            }
            card.layoutParams = (card.layoutParams as FrameLayout.LayoutParams).apply {
                height = maxHeight
            }
        }

        val cardWidth = card.width.coerceAtMost(rootWidth - marginPx * 2)
        val cardHeight = card.height.coerceAtMost(maxHeight)

        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)

        val lp = card.layoutParams as FrameLayout.LayoutParams
        if (sourceBounds != null && !sourceBounds.isEmpty) {
            val localLeft = sourceBounds.left - rootLoc[0]
            val localRight = sourceBounds.right - rootLoc[0]
            val localCenterY = sourceBounds.centerY() - rootLoc[1]

            val desiredX = if (alignment == WidgetAlignment.RIGHT) {
                localRight - cardWidth
            } else {
                localLeft
            }
            val desiredY = localCenterY - cardHeight / 2

            lp.leftMargin = desiredX.coerceIn(marginPx, (rootWidth - cardWidth - marginPx).coerceAtLeast(marginPx))
            lp.topMargin = desiredY.coerceIn(marginPx, (rootHeight - cardHeight - marginPx).coerceAtLeast(marginPx))
        } else {
            lp.leftMargin = ((rootWidth - cardWidth) / 2).coerceAtLeast(marginPx)
            lp.topMargin = ((rootHeight - cardHeight) / 2).coerceAtLeast(marginPx)
        }
        card.layoutParams = lp
    }

    companion object {
        const val EXTRA_GROUP_ID = "com.spillway.extra.POPUP_GROUP_ID"
        const val EXTRA_APP_UNIQUE_KEY = "com.spillway.extra.POPUP_APP_UNIQUE_KEY"
        const val EXTRA_SOURCE_BOUNDS = "com.spillway.extra.POPUP_SOURCE_BOUNDS"

        private const val START_SCALE = 0.92f
        private const val TARGET_DIM_AMOUNT = 0.18f
        private const val ENTER_DURATION_MS = 220L
        private const val EXIT_DURATION_MS = 140L
    }
}
