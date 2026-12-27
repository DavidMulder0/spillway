package com.spillway.widget

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import androidx.core.content.res.ResourcesCompat
import com.spillway.R
import com.spillway.data.AppIndexSections
import com.spillway.data.AppLaunchHistoryStore
import com.spillway.data.AppSearchEngine
import com.spillway.data.DefaultHiddenPackages
import com.spillway.data.HiddenAppsState
import com.spillway.data.HiddenAppsStore
import com.spillway.data.IconPackRepository
import com.spillway.data.InstalledAppInfo
import com.spillway.data.InstalledAppsRepository
import com.spillway.data.WidgetConfigStore
import com.spillway.model.AppGroup
import com.spillway.model.IconStyle
import com.spillway.model.TempDuration
import com.spillway.model.ToneColor
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetFont
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Full-bleed translucent blurred Niagara-style vertical App List overlay with:
 * - Top smart-fuzzy search field (vertically centered, focused automatically in Search mode)
 * - Right-edge A-Z fast-scroll rail flush against the screen edge with floating preview bubble & haptics
 * - Global `Hidden (N)` expandable row (shown both when browsing and when search matches hidden apps)
 * - Custom-styled frosted long-press menu: Hide/Unhide, App info, Add to widget (zero new permissions)
 */
class AppListActivity : Activity() {

    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val iconMemoryCache = ConcurrentHashMap<String, Bitmap>()

    private var widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var config: WidgetConfig
    private lateinit var hiddenStore: HiddenAppsStore
    private lateinit var historyStore: AppLaunchHistoryStore

    private var allSearchableApps: List<AppSearchEngine.Item<InstalledAppInfo>> = emptyList()
    private var hiddenState: HiddenAppsState = HiddenAppsState()
    private var autoHiddenKeys: Set<String> = emptySet()
    private var hiddenExpanded: Boolean = false
    private var hiddenSearchExpanded: Boolean = false
    private var currentQuery: String = ""

    private var rows: List<Row> = emptyList()
    private var sectionOffsets: Map<Char, Int> = emptyMap()

    private var targetOverlayColor = Color.rgb(18, 19, 22)
    private var currentAnimator: ValueAnimator? = null
    private var isDismissing = false

    private lateinit var rootFrame: FrameLayout
    private lateinit var contentContainer: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var clearSearchButton: TextView
    private lateinit var listView: ListView
    private lateinit var emptyView: TextView
    private lateinit var indexRail: AlphabetIndexRail
    private lateinit var letterBubble: TextView
    private lateinit var adapter: AppListAdapter
    private var resolvedTypeface: Typeface = Typeface.DEFAULT

    // Active custom frosted context menu overlay (null when closed)
    private var activeMenuOverlay: View? = null

    private sealed class Row {
        data class AppRow(
            val item: AppSearchEngine.Item<InstalledAppInfo>,
            val isHidden: Boolean
        ) : Row()

        data class HiddenToggleRow(
            val count: Int,
            val expanded: Boolean,
            val isSearchMatch: Boolean
        ) : Row()

        data class SectionHeaderRow(
            val letter: Char,
            val isFirst: Boolean
        ) : Row()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        super.onCreate(savedInstanceState)

        widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        val startWithSearch = intent.getBooleanExtra(EXTRA_START_WITH_SEARCH, false)

        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT
        ) {
            if (activeMenuOverlay != null) {
                dismissContextMenu()
            } else {
                dismissAnimated()
            }
        }

        val store = WidgetConfigStore(this)
        config = if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            store.load(widgetId)
        } else {
            WidgetConfig(appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID)
        }
        hiddenStore = HiddenAppsStore(this)
        historyStore = AppLaunchHistoryStore(this)
        resolvedTypeface = resolveWidgetTypeface(config.font)

        val density = resources.displayMetrics.density
        val isDarkTone = config.effectiveTone == ToneColor.WHITE
        val primaryTextColor = config.effectiveTitleColorArgb
        val secondaryTextColor = withAlpha(primaryTextColor, 0.62f)
        val rippleColor = if (isDarkTone) Color.argb(46, 255, 255, 255) else Color.argb(32, 0, 0, 0)
        targetOverlayColor = if (isDarkTone) Color.rgb(18, 19, 22) else Color.rgb(245, 246, 248)
        val borderColor = if (isDarkTone) Color.argb(54, 255, 255, 255) else Color.argb(34, 0, 0, 0)
        val searchBgColor = if (isDarkTone) Color.argb(44, 255, 255, 255) else Color.argb(20, 0, 0, 0)
        val bubbleBgColor = if (isDarkTone) Color.argb(220, 34, 36, 42) else Color.argb(235, 255, 255, 255)

        // Full-bleed opaque root — goes all the way to every screen edge with no border or outer margin.
        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(targetOverlayColor)
            isClickable = true
            isFocusable = true
        }

        val edgePadH = (16f * density).roundToInt()
        val railTouchWidthPx = (34f * density).roundToInt()

        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            alpha = 0f
            translationY = 22f * density
            scaleX = START_SCALE
            scaleY = START_SCALE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Respect system bars + IME insets inside the full-bleed backdrop.
        rootFrame.setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            val ime = insets.getInsets(WindowInsets.Type.ime())
            val bottomInset = maxOf(bars.bottom, ime.bottom)
            contentContainer.setPadding(bars.left, bars.top + (10f * density).roundToInt(), bars.right, bottomInset)
            insets
        }

        // Top search bar
        val searchBarHeight = (46f * density).roundToInt()
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 15f * density
                setColor(searchBgColor)
            }
            setPadding((14f * density).roundToInt(), 0, (6f * density).roundToInt(), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                searchBarHeight
            ).apply {
                marginStart = edgePadH
                marginEnd = edgePadH
                bottomMargin = (8f * density).roundToInt()
            }
        }

        val searchIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_action_search)
            setColorFilter(secondaryTextColor)
            val sz = (19f * density).roundToInt()
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginEnd = (10f * density).roundToInt()
            }
        }
        searchRow.addView(searchIcon)

        searchInput = EditText(this).apply {
            hint = "Search apps…"
            setHintTextColor(secondaryTextColor)
            setTextColor(primaryTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = resolvedTypeface
            background = null
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
            setPadding(0, 0, 0, 0)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.MATCH_PARENT,
                1f
            ).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) {
                    val firstApp = rows.firstOrNull { it is Row.AppRow } as? Row.AppRow
                    if (firstApp != null) {
                        launchAppItem(firstApp.item.value, null)
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val next = s?.toString().orEmpty()
                    if (next.trim() != currentQuery.trim()) {
                        hiddenSearchExpanded = false
                    }
                    currentQuery = next
                    clearSearchButton.visibility = if (currentQuery.isNotEmpty()) View.VISIBLE else View.GONE
                    rebuildRows()
                }
            })
        }
        searchRow.addView(searchInput)

        clearSearchButton = TextView(this).apply {
            text = "✕"
            setTextColor(secondaryTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            includeFontPadding = false
            visibility = View.GONE
            val sz = (36f * density).roundToInt()
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
            background = RippleDrawable(
                ColorStateList.valueOf(rippleColor),
                null,
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.WHITE)
                }
            )
            setOnClickListener {
                searchInput.text?.clear()
            }
        }
        searchRow.addView(clearSearchButton)
        contentContainer.addView(searchRow)

        // List area containing ListView + Empty message + right-edge A-Z rail + letter bubble
        val listFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        adapter = AppListAdapter(
            primaryTextColor = primaryTextColor,
            secondaryTextColor = secondaryTextColor,
            rippleColor = rippleColor,
            rowPadH = edgePadH
        )
        listView = ListView(this).apply {
            divider = null
            dividerHeight = 0
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            setPadding(0, (2f * density).roundToInt(), railTouchWidthPx, (16f * density).roundToInt())
            clipToPadding = false
            adapter = this@AppListActivity.adapter
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {
                    if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) {
                        searchInput.clearFocus()
                        searchInput.windowInsetsController?.hide(WindowInsets.Type.ime())
                    }
                }

                override fun onScroll(
                    view: AbsListView?,
                    firstVisibleItem: Int,
                    visibleItemCount: Int,
                    totalItemCount: Int
                ) = Unit
            })
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        listFrame.addView(listView)

        emptyView = TextView(this).apply {
            text = "No matching apps"
            setTextColor(secondaryTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = resolvedTypeface
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        listFrame.addView(emptyView)

        contentContainer.addView(listFrame)
        rootFrame.addView(contentContainer)

        // Position the A-Z rail in a comfortable mid-right thumb zone directly on rootFrame
        // so it never stretches to the hard-to-reach top edge and stays fixed whether or not
        // the soft keyboard is visible.
        val screenHeightPx = resources.displayMetrics.heightPixels
        val minRailHeightPx = (300f * density).roundToInt()
        val maxRailHeightPx = (460f * density).roundToInt()
        val railHeightPx = (screenHeightPx * 0.44f).roundToInt().coerceIn(minRailHeightPx, maxRailHeightPx)
        val railTopMarginPx = (screenHeightPx * 0.24f).roundToInt()
            .coerceAtMost((screenHeightPx - railHeightPx - (48f * density).roundToInt()).coerceAtLeast(0))

        letterBubble = TextView(this).apply {
            setTextColor(primaryTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create(resolvedTypeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            includeFontPadding = false
            elevation = 10f * density
            alpha = 0f
            visibility = View.GONE
            val sz = (60f * density).roundToInt()
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bubbleBgColor)
                setStroke((1f * density).roundToInt().coerceAtLeast(1), borderColor)
            }
            layoutParams = FrameLayout.LayoutParams(sz, sz).apply {
                gravity = Gravity.END or Gravity.TOP
                topMargin = railTopMarginPx + (railHeightPx - sz) / 2
                marginEnd = railTouchWidthPx + (18f * density).roundToInt()
            }
        }
        rootFrame.addView(letterBubble)

        indexRail = AlphabetIndexRail(
            context = this,
            activeColor = primaryTextColor,
            inactiveColor = withAlpha(primaryTextColor, 0.30f),
            typeface = resolvedTypeface,
            onLetterSelected = { letter, isNewLetter, touchX, touchY ->
                if (isNewLetter) {
                    indexRail.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                showLetterBubble(letter, touchX, touchY, railTopMarginPx, railHeightPx, railTouchWidthPx)
                val targetIndex = AppIndexSections.resolveTargetIndex(letter, sectionOffsets)
                if (targetIndex != null) {
                    listView.setSelection(targetIndex)
                }
            },
            onScrubEnded = {
                hideLetterBubble()
            }
        ).apply {
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                railTouchWidthPx,
                railHeightPx
            ).apply {
                gravity = Gravity.END or Gravity.TOP
                topMargin = railTopMarginPx
            }
            // Exclude the right-edge alphabet rail from system back-gesture interception so
            // dragging straight along the edge of the screen smoothly scrubs the alphabet.
            addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                if (v.width > 0 && v.height > 0) {
                    v.systemGestureExclusionRects = listOf(Rect(0, 0, v.width, v.height))
                }
            }
        }
        rootFrame.addView(indexRail)

        window.decorView.setBackgroundColor(targetOverlayColor)
        setContentView(rootFrame)

        // Start enter animation cleanly right before the first drawn frame so there is no snap/flash.
        rootFrame.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                rootFrame.viewTreeObserver.removeOnPreDrawListener(this)
                animateEnter(density)
                if (startWithSearch) {
                    mainHandler.postDelayed({
                        if (!isFinishing && !isDestroyed) {
                            searchInput.requestFocus()
                            searchInput.windowInsetsController?.show(WindowInsets.Type.ime())
                        }
                    }, 80L)
                }
                return true
            }
        })

        loadApps()
    }

    override fun onDestroy() {
        activityScope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        currentAnimator?.cancel()
        currentAnimator = null
        super.onDestroy()
    }

    override fun finish() {
        currentAnimator?.cancel()
        currentAnimator = null
        super.finish()
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
    }

    private fun loadApps() {
        activityScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val installed = InstalledAppsRepository.loadLaunchableApps(this@AppListActivity)
                val iconPackPackages = runCatching {
                    IconPackRepository.loadInstalledIconPacks(this@AppListActivity)
                        .mapTo(HashSet()) { it.packageName }
                }.getOrDefault(emptySet())
                val defaultHiddenPackages = DefaultHiddenPackages.load(this@AppListActivity)
                val widgetCustomLabels = config.groups
                    .asSequence()
                    .flatMap { it.apps.asSequence() }
                    .mapNotNull { entry ->
                        entry.customLabel?.takeIf { it.isNotBlank() }?.let { entry.uniqueKey to it }
                    }
                    .toMap()
                val history = historyStore.load()
                val state = hiddenStore.loadState()

                val autoHidden = HashSet<String>()
                val mapped = installed.map { info ->
                    if (info.isSuspended ||
                        info.entry.packageName in iconPackPackages ||
                        info.entry.packageName in defaultHiddenPackages
                    ) {
                        autoHidden.add(info.entry.uniqueKey)
                    }
                    val stats = history[info.entry.uniqueKey]
                    val customLabel = widgetCustomLabels[info.entry.uniqueKey]
                    AppSearchEngine.Item(
                        value = info,
                        displayLabel = customLabel ?: info.entry.cachedLabel,
                        originalLabel = info.entry.cachedLabel,
                        packageName = info.entry.packageName,
                        categoryKeywords = AppSearchEngine.categoryKeywordsFor(info.category),
                        launchCount = stats?.count ?: 0,
                        lastLaunchedMs = stats?.lastLaunchedMs ?: 0L
                    )
                }
                Triple(mapped, state, autoHidden)
            }

            allSearchableApps = loaded.first
            hiddenState = loaded.second
            autoHiddenKeys = loaded.third
            rebuildRows()
        }
    }

    private fun isItemEffectivelyHidden(item: AppSearchEngine.Item<InstalledAppInfo>): Boolean {
        val key = item.value.entry.uniqueKey
        return hiddenState.isEffectivelyHidden(key, key in autoHiddenKeys)
    }

    private fun rebuildRows() {
        val isSearching = currentQuery.trim().isNotEmpty()
        val built = ArrayList<Row>()

        val visibleItems = allSearchableApps.filter { !isItemEffectivelyHidden(it) }
        val hiddenItems = allSearchableApps.filter { isItemEffectivelyHidden(it) }

        if (isSearching) {
            val matchedVisible = AppSearchEngine.filterAndSort(visibleItems, currentQuery)
            val matchedHidden = AppSearchEngine.filterAndSort(hiddenItems, currentQuery)

            for (item in matchedVisible) {
                built += Row.AppRow(item = item, isHidden = false)
            }
            if (matchedHidden.isNotEmpty()) {
                built += Row.HiddenToggleRow(
                    count = matchedHidden.size,
                    expanded = hiddenSearchExpanded,
                    isSearchMatch = true
                )
                if (hiddenSearchExpanded) {
                    for (item in matchedHidden) {
                        built += Row.AppRow(item = item, isHidden = true)
                    }
                }
            }
            sectionOffsets = emptyMap()
            indexRail.visibility = View.GONE
            letterBubble.visibility = View.GONE
        } else {
            val sortedVisible = AppSearchEngine.filterAndSort(visibleItems, "")
            val offsets = LinkedHashMap<Char, Int>()
            var lastBucket: Char? = null
            for (item in sortedVisible) {
                val bucket = AppIndexSections.bucketFor(item.displayLabel)
                if (bucket != lastBucket) {
                    offsets.putIfAbsent(bucket, built.size)
                    built += Row.SectionHeaderRow(
                        letter = bucket,
                        isFirst = lastBucket == null
                    )
                    lastBucket = bucket
                }
                built += Row.AppRow(item = item, isHidden = false)
            }
            sectionOffsets = offsets
            indexRail.setAvailableLetters(sectionOffsets.keys)
            indexRail.visibility = if (sortedVisible.size >= 8) View.VISIBLE else View.INVISIBLE

            if (hiddenItems.isNotEmpty()) {
                built += Row.HiddenToggleRow(
                    count = hiddenItems.size,
                    expanded = hiddenExpanded,
                    isSearchMatch = false
                )
                if (hiddenExpanded) {
                    val sortedHidden = AppSearchEngine.filterAndSort(hiddenItems, "")
                    for (item in sortedHidden) {
                        built += Row.AppRow(item = item, isHidden = true)
                    }
                }
            }
        }

        rows = built
        adapter.notifyDataSetChanged()
        emptyView.visibility = if (built.isEmpty() && allSearchableApps.isNotEmpty()) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    private fun showLetterBubble(
        letter: Char,
        touchX: Float,
        touchY: Float,
        railTopMarginPx: Int,
        railHeightPx: Int,
        railTouchWidthPx: Int
    ) {
        val density = resources.displayMetrics.density
        letterBubble.text = letter.toString()
        val bubbleWidth = letterBubble.layoutParams.width.takeIf { it > 0 }
            ?: (60f * density).roundToInt()
        val bubbleHeight = letterBubble.layoutParams.height.takeIf { it > 0 }
            ?: (60f * density).roundToInt()

        // Vertical position tracks the finger directly along the rail.
        val clampedTouchY = touchY.coerceIn(0f, railHeightPx.toFloat())
        val minTop = (railTopMarginPx - bubbleHeight / 3f).coerceAtLeast(0f)
        val maxTop = (rootFrame.height - bubbleHeight).coerceAtLeast(0).toFloat()
        val targetY = (railTopMarginPx + clampedTouchY - bubbleHeight / 2f).coerceIn(minTop, maxTop)
        letterBubble.y = targetY

        // Horizontal position nudges left/right gently as the finger drifts off the rail.
        val baseMarginEnd = railTouchWidthPx + (18f * density).roundToInt()
        val baseX = (rootFrame.width - baseMarginEnd - bubbleWidth).toFloat()
        val driftLeft = (railTouchWidthPx - touchX).coerceIn(0f, 80f * density)
        val minX = (16f * density)
        val maxX = (rootFrame.width - railTouchWidthPx - bubbleWidth - 8f * density).coerceAtLeast(minX)
        letterBubble.x = (baseX - driftLeft * 0.65f).coerceIn(minX, maxX)

        if (letterBubble.visibility != View.VISIBLE) {
            letterBubble.visibility = View.VISIBLE
            letterBubble.animate().cancel()
            letterBubble.animate().alpha(1f).setDuration(80L).start()
        } else {
            letterBubble.alpha = 1f
        }
    }

    private fun hideLetterBubble() {
        letterBubble.animate().cancel()
        letterBubble.animate()
            .alpha(0f)
            .setDuration(180L)
            .withEndAction { letterBubble.visibility = View.GONE }
            .start()
    }

    private fun launchAppItem(info: InstalledAppInfo, anchor: View?) {
        val bounds = anchor?.let { view -> Rect().also { view.getGlobalVisibleRect(it) } }
        val entry = info.entry
        activityScope.launch(Dispatchers.IO) {
            historyStore.recordLaunch(entry.uniqueKey)
        }
        WidgetActionActivity.launchApp(
            activity = this,
            packageName = entry.packageName,
            activityName = entry.activityName,
            userSerial = entry.userSerialNumber,
            sourceBounds = bounds
        )
        finish()
    }

    private fun openAppInfo(info: InstalledAppInfo, anchor: View?) {
        val launcherApps = getSystemService(LauncherApps::class.java) ?: return
        val bounds = anchor?.let { view -> Rect().also { view.getGlobalVisibleRect(it) } }
        val opts = ActivityOptions.makeBasic().toBundle()
        val component = ComponentName(info.entry.packageName, info.entry.activityName)
        runCatching {
            launcherApps.startAppDetailsActivity(component, info.userHandle, bounds, opts)
        }
        finish()
    }

    /**
     * Custom frosted floating context menu matching Spillway's theme, font, and tone.
     */
    private fun showAppContextMenu(
        item: AppSearchEngine.Item<InstalledAppInfo>,
        isHidden: Boolean,
        anchor: View
    ) {
        dismissContextMenu(immediate = true)
        val info = item.value
        val actions = buildList {
            add(MenuAction(label = if (isHidden) "Unhide" else "Hide") {
                if (isHidden) {
                    hiddenState = hiddenStore.unhide(info.entry.uniqueKey)
                    if (allSearchableApps.none { isItemEffectivelyHidden(it) }) {
                        hiddenExpanded = false
                        hiddenSearchExpanded = false
                    }
                } else {
                    hiddenState = hiddenStore.hide(info.entry.uniqueKey)
                }
                rebuildRows()
            })
            add(MenuAction(label = "App info") {
                openAppInfo(info, anchor)
            })
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                val nowMs = System.currentTimeMillis()
                val latest = WidgetConfigStore(this@AppListActivity).load(widgetId)
                config = latest
                val isAlreadyActiveInWidget = latest.groups.any { group ->
                    group.apps.any { it.uniqueKey == info.entry.uniqueKey && it.isActiveAt(nowMs) }
                }
                if (!isAlreadyActiveInWidget) {
                    add(MenuAction(label = "Add to widget") {
                        promptAddToWidget(info, expiresAtEpochMs = null)
                    })
                    add(MenuAction(label = "Add to widget for…") {
                        promptTempDuration(info)
                    })
                }
            }
        }

        showStyledActionSheet(
            title = item.displayLabel,
            subtitle = if (info.isSecondaryProfile) "Work / Secondary profile" else null,
            iconBitmap = iconMemoryCache[info.entry.uniqueKey],
            actions = actions
        )
    }

    private fun promptTempDuration(info: InstalledAppInfo) {
        val nowMs = System.currentTimeMillis()
        val actions = TempDuration.entries.map { duration ->
            MenuAction(label = duration.displayLabel) {
                promptAddToWidget(info, expiresAtEpochMs = nowMs + duration.durationMs)
            }
        }
        showStyledActionSheet(
            title = "Add for duration",
            subtitle = info.entry.cachedLabel,
            iconBitmap = iconMemoryCache[info.entry.uniqueKey],
            actions = actions
        )
    }

    private fun promptAddToWidget(info: InstalledAppInfo, expiresAtEpochMs: Long?) {
        val store = WidgetConfigStore(this)
        val latest = store.load(widgetId)
        val groups = latest.groups
        val nowMs = System.currentTimeMillis()
        val isTemporary = expiresAtEpochMs != null

        // Check if this app previously lived in a group as a soft-expired entry.
        val previousGroup = groups.firstOrNull { group ->
            group.apps.any { it.uniqueKey == info.entry.uniqueKey && it.isExpiredAt(nowMs) }
        }

        val actions = buildList {
            if (previousGroup != null) {
                add(MenuAction(label = "${previousGroup.name} (previous)") {
                    upsertAppInGroup(store, latest, previousGroup.id, info, expiresAtEpochMs)
                })
            }

            if (isTemporary) {
                val existingTempGroup = groups.firstOrNull {
                    it.name.equals(AppGroup.TEMPORARY_GROUP_NAME, ignoreCase = true)
                }
                if (existingTempGroup != null && existingTempGroup.id != previousGroup?.id) {
                    add(MenuAction(label = existingTempGroup.name) {
                        upsertAppInGroup(store, latest, existingTempGroup.id, info, expiresAtEpochMs)
                    })
                } else if (existingTempGroup == null) {
                    add(MenuAction(label = "${AppGroup.TEMPORARY_GROUP_NAME} (new group)") {
                        createTemporaryGroupAndAdd(store, latest, info, expiresAtEpochMs)
                    })
                }
            }

            for (group in groups) {
                if (group.id == previousGroup?.id) continue
                if (isTemporary && group.name.equals(AppGroup.TEMPORARY_GROUP_NAME, ignoreCase = true)) continue
                add(MenuAction(label = group.name) {
                    upsertAppInGroup(store, latest, group.id, info, expiresAtEpochMs)
                })
            }

            if (groups.isEmpty() && !isTemporary) {
                add(MenuAction(label = "Apps (new group)") {
                    val newGroup = AppGroup(name = "Apps", apps = listOf(info.entry))
                    val updated = latest.copy(groups = listOf(newGroup))
                    store.save(updated)
                    config = updated
                    WidgetRenderer.updateWidgetAsync(this@AppListActivity, widgetId)
                    Toast.makeText(this@AppListActivity, "Added to widget", Toast.LENGTH_SHORT).show()
                })
            }
        }

        if (actions.size == 1) {
            actions[0].onClick()
            return
        }

        showStyledActionSheet(
            title = if (isTemporary) "Choose group" else "Add to group",
            subtitle = info.entry.cachedLabel,
            iconBitmap = iconMemoryCache[info.entry.uniqueKey],
            actions = actions
        )
    }

    private fun createTemporaryGroupAndAdd(
        store: WidgetConfigStore,
        latest: WidgetConfig,
        info: InstalledAppInfo,
        expiresAtEpochMs: Long
    ) {
        val newEntry = info.entry.copy(expiresAtEpochMs = expiresAtEpochMs)
        val newGroup = AppGroup(name = AppGroup.TEMPORARY_GROUP_NAME, apps = listOf(newEntry))
        val updated = latest.copy(groups = latest.groups + newGroup)
        store.save(updated)
        config = updated
        WidgetRenderer.updateWidgetAsync(this, widgetId)
        Toast.makeText(this, "Added to ${AppGroup.TEMPORARY_GROUP_NAME}", Toast.LENGTH_SHORT).show()
    }

    private fun upsertAppInGroup(
        store: WidgetConfigStore,
        latest: WidgetConfig,
        groupId: String,
        info: InstalledAppInfo,
        expiresAtEpochMs: Long?
    ) {
        val targetGroup = latest.groups.firstOrNull { it.id == groupId } ?: return
        val existingIdx = targetGroup.apps.indexOfFirst { it.uniqueKey == info.entry.uniqueKey }
        val updatedGroups = latest.groups.map { group ->
            if (group.id == groupId) {
                if (existingIdx >= 0) {
                    // Reactivate soft-expired entry in-place, preserving order and customizations.
                    group.copy(apps = group.apps.mapIndexed { idx, entry ->
                        if (idx == existingIdx) {
                            entry.copy(expiresAtEpochMs = expiresAtEpochMs)
                        } else {
                            entry
                        }
                    })
                } else {
                    group.copy(apps = group.apps + info.entry.copy(expiresAtEpochMs = expiresAtEpochMs))
                }
            } else {
                // Ensure we don't leave a stale expired duplicate in another group.
                group.copy(apps = group.apps.filterNot { it.uniqueKey == info.entry.uniqueKey })
            }
        }
        val updated = latest.copy(groups = updatedGroups)
        store.save(updated)
        config = updated
        WidgetRenderer.updateWidgetAsync(this, widgetId)
        val message = if (existingIdx >= 0) {
            "Reactivated in ${targetGroup.name}"
        } else {
            "Added to ${targetGroup.name}"
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private data class MenuAction(
        val label: String,
        val onClick: () -> Unit
    )

    private fun showStyledActionSheet(
        title: String,
        subtitle: String?,
        iconBitmap: Bitmap?,
        actions: List<MenuAction>
    ) {
        val density = resources.displayMetrics.density
        val isDarkTone = config.effectiveTone == ToneColor.WHITE
        val primaryTextColor = config.effectiveTitleColorArgb
        val secondaryTextColor = withAlpha(primaryTextColor, 0.60f)
        val scrimColor = if (isDarkTone) Color.argb(110, 0, 0, 0) else Color.argb(80, 0, 0, 0)
        val sheetBg = if (isDarkTone) Color.argb(242, 30, 32, 38) else Color.argb(246, 252, 252, 254)
        val sheetBorder = if (isDarkTone) Color.argb(56, 255, 255, 255) else Color.argb(30, 0, 0, 0)
        val dividerColor = if (isDarkTone) Color.argb(34, 255, 255, 255) else Color.argb(22, 0, 0, 0)
        val rippleColor = if (isDarkTone) Color.argb(46, 255, 255, 255) else Color.argb(28, 0, 0, 0)

        val overlay = FrameLayout(this).apply {
            setBackgroundColor(scrimColor)
            alpha = 0f
            isClickable = true
            isFocusable = true
            setOnClickListener { dismissContextMenu() }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            elevation = 16f * density
            background = GradientDrawable().apply {
                cornerRadius = 22f * density
                setColor(sheetBg)
                setStroke((1f * density).roundToInt().coerceAtLeast(1), sheetBorder)
            }
            scaleX = 0.92f
            scaleY = 0.92f
            alpha = 0f
            val padV = (10f * density).roundToInt()
            setPadding(0, padV, 0, padV)
            val widthPx = (resources.displayMetrics.widthPixels - (56f * density).roundToInt())
                .coerceAtMost((320f * density).roundToInt())
            layoutParams = FrameLayout.LayoutParams(
                widthPx,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        // Header row with app icon + title (+ optional subtitle)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                (18f * density).roundToInt(),
                (8f * density).roundToInt(),
                (18f * density).roundToInt(),
                (12f * density).roundToInt()
            )
        }
        if (iconBitmap != null) {
            val iconSz = (34f * density).roundToInt()
            header.addView(ImageView(this).apply {
                setImageBitmap(iconBitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(iconSz, iconSz).apply {
                    marginEnd = (12f * density).roundToInt()
                }
            })
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = title
            setTextColor(primaryTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            typeface = Typeface.create(resolvedTypeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (!subtitle.isNullOrBlank()) {
            titleCol.addView(TextView(this).apply {
                text = subtitle
                setTextColor(secondaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = resolvedTypeface
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
        }
        header.addView(titleCol)
        sheet.addView(header)

        // Subtle divider
        sheet.addView(View(this).apply {
            setBackgroundColor(dividerColor)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (1f * density).roundToInt().coerceAtLeast(1)
            ).apply {
                bottomMargin = (4f * density).roundToInt()
            }
        })

        for (action in actions) {
            val row = TextView(this).apply {
                text = action.label
                setTextColor(primaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = resolvedTypeface
                gravity = Gravity.CENTER_VERTICAL
                includeFontPadding = false
                minimumHeight = (48f * density).roundToInt()
                setPadding(
                    (20f * density).roundToInt(),
                    (12f * density).roundToInt(),
                    (20f * density).roundToInt(),
                    (12f * density).roundToInt()
                )
                background = RippleDrawable(
                    ColorStateList.valueOf(rippleColor),
                    null,
                    GradientDrawable().apply {
                        cornerRadius = 12f * density
                        setColor(Color.WHITE)
                    }
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = (6f * density).roundToInt()
                    marginEnd = (6f * density).roundToInt()
                }
                setOnClickListener {
                    dismissContextMenu(immediate = true)
                    action.onClick()
                }
            }
            sheet.addView(row)
        }

        overlay.addView(sheet)
        rootFrame.addView(overlay)
        activeMenuOverlay = overlay

        overlay.animate().alpha(1f).setDuration(140L).start()
        sheet.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator(2.2f))
            .start()
    }

    private fun dismissContextMenu(immediate: Boolean = false) {
        val overlay = activeMenuOverlay ?: return
        activeMenuOverlay = null
        if (immediate) {
            rootFrame.removeView(overlay)
            return
        }
        val sheet = (overlay as? ViewGroup)?.getChildAt(0)
        overlay.animate().alpha(0f).setDuration(110L).withEndAction {
            rootFrame.removeView(overlay)
        }.start()
        sheet?.animate()
            ?.alpha(0f)
            ?.scaleX(0.94f)
            ?.scaleY(0.94f)
            ?.setDuration(110L)
            ?.setInterpolator(AccelerateInterpolator(1.5f))
            ?.start()
    }

    private fun resolveWidgetTypeface(font: WidgetFont): Typeface {
        val fontRes = when (font) {
            WidgetFont.SYNE -> R.font.syne_regular
            WidgetFont.SYNE_MONO -> R.font.syne_mono_regular
            WidgetFont.SYNE_TACTILE -> R.font.syne_tactile_regular
            WidgetFont.INTER -> R.font.inter_regular
            WidgetFont.VT323 -> R.font.vt323_regular
            WidgetFont.CORMORANT_SC -> R.font.cormorant_sc_regular
            WidgetFont.FRAUNCES -> R.font.fraunces_regular
            WidgetFont.FREDOKA -> R.font.fredoka_regular
            else -> 0
        }
        if (fontRes != 0) {
            runCatching { ResourcesCompat.getFont(this, fontRes) }.getOrNull()?.let { return it }
        }
        return when (font) {
            WidgetFont.SERIF -> Typeface.SERIF
            WidgetFont.MONOSPACE -> Typeface.MONOSPACE
            WidgetFont.SANS_CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            WidgetFont.SANS_LIGHT -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            else -> Typeface.DEFAULT
        }
    }

    private fun animateEnter(density: Float) {
        currentAnimator?.cancel()
        val startOffsetY = 24f * density
        currentAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ENTER_DURATION_MS
            interpolator = DecelerateInterpolator(2.4f)
            addUpdateListener { anim ->
                applyTransitionProgress(anim.animatedValue as Float, startOffsetY)
            }
            start()
        }
    }

    private fun dismissAnimated() {
        if (isDismissing) return
        isDismissing = true
        currentAnimator?.cancel()
        val startOffsetY = 16f * resources.displayMetrics.density
        val startProgress = contentContainer.alpha.coerceIn(0f, 1f)
        currentAnimator = ValueAnimator.ofFloat(startProgress, 0f).apply {
            duration = EXIT_DURATION_MS
            interpolator = AccelerateInterpolator(1.6f)
            addUpdateListener { anim ->
                applyTransitionProgress(anim.animatedValue as Float, startOffsetY)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    finish()
                }
            })
            start()
        }
    }

    private fun applyTransitionProgress(progress: Float, offsetY: Float) {
        val scale = START_SCALE + (1f - START_SCALE) * progress
        contentContainer.alpha = progress
        contentContainer.scaleX = scale
        contentContainer.scaleY = scale
        contentContainer.translationY = offsetY * (1f - progress)
        if (::indexRail.isInitialized) {
            indexRail.alpha = progress
        }
    }

    private fun withAlpha(color: Int, alphaFraction: Float): Int {
        val a = (255 * alphaFraction.coerceIn(0f, 1f)).roundToInt()
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    private inner class AppListAdapter(
        private val primaryTextColor: Int,
        private val secondaryTextColor: Int,
        private val rippleColor: Int,
        private val rowPadH: Int
    ) : BaseAdapter() {

        private val density = resources.displayMetrics.density
        private val iconDp = config.size.iconSizeDp.coerceIn(32f, 44f)
        private val iconPx = (iconDp * density).roundToInt()
        private val rowPadV = (7f * density).roundToInt()
        private val textGap = (14f * density).roundToInt()
        private val showIcons = config.iconStyle !is IconStyle.None

        override fun getCount(): Int = rows.size

        override fun getItem(position: Int): Row = rows[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getViewTypeCount(): Int = 3

        override fun getItemViewType(position: Int): Int = when (rows[position]) {
            is Row.AppRow -> 0
            is Row.HiddenToggleRow -> 1
            is Row.SectionHeaderRow -> 2
        }

        override fun isEnabled(position: Int): Boolean = rows[position] !is Row.SectionHeaderRow

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            return when (val row = rows[position]) {
                is Row.AppRow -> bindAppRow(row, position, convertView)
                is Row.HiddenToggleRow -> bindHiddenToggleRow(row, convertView)
                is Row.SectionHeaderRow -> bindSectionHeaderRow(row, convertView)
            }
        }

        private fun bindSectionHeaderRow(row: Row.SectionHeaderRow, convertView: View?): View {
            val tv = (convertView as? TextView) ?: TextView(this@AppListActivity).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create(resolvedTypeface, Typeface.BOLD)
                includeFontPadding = false
                isClickable = false
                isFocusable = false
            }
            val topPad = if (row.isFirst) (6f * density).roundToInt() else (18f * density).roundToInt()
            val bottomPad = (4f * density).roundToInt()
            tv.setPadding(rowPadH + (2f * density).roundToInt(), topPad, (8f * density).roundToInt(), bottomPad)
            tv.text = row.letter.toString()
            tv.setTextColor(withAlpha(primaryTextColor, 0.55f))
            return tv
        }

        private fun bindAppRow(row: Row.AppRow, position: Int, convertView: View?): View {
            val holder: AppViewHolder
            val view: LinearLayout
            val isQuickLaunchTarget = currentQuery.trim().isNotEmpty() && position == 0 && !row.isHidden
            if (convertView is LinearLayout && convertView.tag is AppViewHolder) {
                view = convertView
                holder = convertView.tag as AppViewHolder
            } else {
                view = LinearLayout(this@AppListActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(rowPadH, rowPadV, (12f * density).roundToInt(), rowPadV)
                }
                val iconView = ImageView(this@AppListActivity).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    visibility = if (showIcons) View.VISIBLE else View.GONE
                    layoutParams = LinearLayout.LayoutParams(iconPx, iconPx).apply {
                        marginEnd = textGap
                    }
                }
                val labelView = TextView(this@AppListActivity).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
                    typeface = resolvedTypeface
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val enterHintView = TextView(this@AppListActivity).apply {
                    text = "↵"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    typeface = resolvedTypeface
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    visibility = View.GONE
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginStart = (10f * density).roundToInt()
                    }
                }
                view.addView(iconView)
                view.addView(labelView)
                view.addView(enterHintView)
                holder = AppViewHolder(iconView, labelView, enterHintView)
                view.tag = holder
            }

            val highlightTint = if (isQuickLaunchTarget) {
                withAlpha(primaryTextColor, 0.10f)
            } else {
                Color.TRANSPARENT
            }
            view.background = RippleDrawable(
                ColorStateList.valueOf(rippleColor),
                if (isQuickLaunchTarget) {
                    GradientDrawable().apply {
                        cornerRadius = 12f * density
                        setColor(highlightTint)
                    }
                } else {
                    null
                },
                GradientDrawable().apply {
                    cornerRadius = 12f * density
                    setColor(Color.WHITE)
                }
            )
            holder.enterHintView.setTextColor(secondaryTextColor)
            holder.enterHintView.visibility = if (isQuickLaunchTarget) View.VISIBLE else View.GONE

            val entry = row.item.value.entry
            holder.boundKey = entry.uniqueKey
            holder.labelView.text = row.item.displayLabel
            holder.labelView.setTextColor(if (row.isHidden) secondaryTextColor else primaryTextColor)
            holder.iconView.alpha = if (row.isHidden) 0.55f else 1f

            if (showIcons) {
                val cached = iconMemoryCache[entry.uniqueKey]
                if (cached != null) {
                    holder.iconView.setImageBitmap(cached)
                } else {
                    holder.iconView.setImageDrawable(null)
                    val targetKey = entry.uniqueKey
                    activityScope.launch {
                        val bmp = withContext(Dispatchers.IO) {
                            runCatching {
                                IconBadgeRenderer.getAppIconBitmap(
                                    context = this@AppListActivity,
                                    entry = entry,
                                    size = config.size,
                                    totalNotificationCount = 0,
                                    visibleNotificationCount = 0,
                                    iconStyle = config.iconStyle,
                                    textColor = config.textColor,
                                    customTextColor = config.effectiveIconColorArgb
                                )
                            }.getOrNull()
                        }
                        if (bmp != null) {
                            iconMemoryCache[targetKey] = bmp
                            if (holder.boundKey == targetKey) {
                                holder.iconView.setImageBitmap(bmp)
                            }
                        }
                    }
                }
            }

            view.setOnClickListener { launchAppItem(row.item.value, view) }
            view.setOnLongClickListener {
                showAppContextMenu(row.item, row.isHidden, view)
                true
            }
            return view
        }

        private fun bindHiddenToggleRow(row: Row.HiddenToggleRow, convertView: View?): View {
            val tv = (convertView as? TextView) ?: TextView(this@AppListActivity).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = resolvedTypeface
                gravity = Gravity.CENTER_VERTICAL
                includeFontPadding = false
                setPadding(rowPadH, (14f * density).roundToInt(), (8f * density).roundToInt(), (10f * density).roundToInt())
                background = RippleDrawable(
                    ColorStateList.valueOf(rippleColor),
                    null,
                    GradientDrawable().apply {
                        cornerRadius = 10f * density
                        setColor(Color.WHITE)
                    }
                )
            }
            val arrow = if (row.expanded) "▾" else "▸"
            tv.text = "$arrow  Hidden (${row.count})"
            tv.setTextColor(secondaryTextColor)
            tv.setOnClickListener {
                if (row.isSearchMatch) {
                    hiddenSearchExpanded = !hiddenSearchExpanded
                } else {
                    hiddenExpanded = !hiddenExpanded
                }
                rebuildRows()
            }
            return tv
        }
    }

    private class AppViewHolder(
        val iconView: ImageView,
        val labelView: TextView,
        val enterHintView: TextView,
        var boundKey: String = ""
    )

    /**
     * Right-edge `#`, `A`–`Z` fast-scroll rail flush against the screen edge.
     * Supports tap and vertical drag scrubbing with nearest-letter fallback.
     */
    private class AlphabetIndexRail(
        context: Context,
        private val activeColor: Int,
        private val inactiveColor: Int,
        typeface: Typeface,
        private val onLetterSelected: (letter: Char, isNewLetter: Boolean, touchX: Float, touchY: Float) -> Unit,
        private val onScrubEnded: () -> Unit
    ) : View(context) {

        private val letters = AppIndexSections.LETTERS
        private var availableLetters: Set<Char> = emptySet()
        private var selectedLetter: Char? = null
        private val letterCenterOffsetFromRight = 13f * resources.displayMetrics.density

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                10.5f,
                resources.displayMetrics
            )
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
        }

        fun setAvailableLetters(available: Set<Char>) {
            availableLetters = available
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val count = letters.size
            if (count == 0 || height <= 0) return

            val step = height.toFloat() / count
            val centerX = (width - letterCenterOffsetFromRight).coerceAtLeast(width / 2f)
            val fm = paint.fontMetrics
            val textOffset = -(fm.ascent + fm.descent) / 2f

            for (i in 0 until count) {
                val letter = letters[i]
                val isSelected = letter == selectedLetter
                paint.color = when {
                    isSelected -> activeColor
                    letter in availableLetters -> activeColor
                    else -> inactiveColor
                }
                paint.alpha = when {
                    isSelected -> 255
                    letter in availableLetters -> 195
                    else -> 80
                }
                val centerY = step * i + step / 2f + textOffset
                canvas.drawText(letter.toString(), centerX, centerY, paint)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (height <= 0) return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    val idx = ((event.y / height) * letters.size)
                        .toInt()
                        .coerceIn(0, letters.size - 1)
                    val letter = letters[idx]
                    val isNew = letter != selectedLetter
                    selectedLetter = letter
                    invalidate()
                    onLetterSelected(letter, isNew, event.x, event.y)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    selectedLetter = null
                    invalidate()
                    onScrubEnded()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    companion object {
        const val EXTRA_START_WITH_SEARCH = "com.spillway.extra.APP_LIST_START_WITH_SEARCH"

        private const val START_SCALE = 0.96f
        private const val ENTER_DURATION_MS = 220L
        private const val EXIT_DURATION_MS = 140L
    }
}
