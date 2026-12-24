package com.spillway.widget

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.AccelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.window.OnBackInvokedDispatcher
import com.spillway.R
import com.spillway.data.WidgetConfigStore
import com.spillway.model.AppLabelVisibility
import com.spillway.model.ToneColor
import com.spillway.model.WidgetAlignment
import com.spillway.notification.NotificationRepository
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
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || groupId.isNullOrEmpty()) {
            finish()
            return
        }

        val config = WidgetConfigStore(this).load(widgetId)
        val group = config.groups.firstOrNull { it.id == groupId }
        if (group == null || group.apps.isEmpty()) {
            finish()
            return
        }

        // Always show application names inside the folder popup, even when the widget hides them.
        val popupConfig = config.copy(appLabelVisibility = AppLabelVisibility.NO_NOTIFICATIONS)

        val notifications = if (popupConfig.isDemo) {
            DemoWidgetProvider.buildDemoNotifications(popupConfig)
        } else {
            NotificationRepository.summaries.value
        }

        val rows = WidgetRowBuilder.buildFolderPopupRows(popupConfig, group, notifications)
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

        for (row in rows) {
            val remoteViews = WidgetRenderer.buildItemRemoteViews(this, popupConfig, row)
            val view = runCatching { remoteViews.apply(this, listContainer) }.getOrNull() ?: continue
            bindPopupRowClicks(view, row)
            listContainer.addView(view)
        }

        val scrollView = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(listContainer)
        }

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

        val cardBgColor = if (popupConfig.textColor == ToneColor.WHITE) {
            Color.argb(if (blurEnabled) 180 else 220, 22, 24, 28)
        } else {
            Color.argb(if (blurEnabled) 195 else 232, 245, 245, 248)
        }
        val strokeColor = if (popupConfig.textColor == ToneColor.WHITE) {
            Color.argb(46, 255, 255, 255)
        } else {
            Color.argb(38, 0, 0, 0)
        }
        val cardBackground = GradientDrawable().apply {
            cornerRadius = 20f * density
            setColor(cardBgColor)
            setStroke((1f * density).roundToInt().coerceAtLeast(1), strokeColor)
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
                scrollView,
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
        const val EXTRA_SOURCE_BOUNDS = "com.spillway.extra.POPUP_SOURCE_BOUNDS"

        private const val START_SCALE = 0.92f
        private const val TARGET_DIM_AMOUNT = 0.18f
        private const val ENTER_DURATION_MS = 220L
        private const val EXIT_DURATION_MS = 140L
    }
}
