package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.MainHook
import android.graphics.drawable.Drawable
import android.widget.ImageView
import android.widget.TextView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import java.util.Collections
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil

internal object LiquidGlassBar {
    const val PREF = "liquid_glass_bar"
    private val FRAME_CLASS get() = Hooks.gNames.glassFrameClass
    private val BAR_CLASS get() = Hooks.gNames.glassBarClass
    private const val GLASS_TAG = "KEJIYU_LIQUID_GLASS_BAR"

    private const val FLOAT_SIDE_DP = 16f
    private const val FLOAT_BOTTOM_DP = 12f
    private const val FLOAT_HEIGHT_DP = 56f
    private const val FLOAT_MAX_WIDTH_DP = 312f

    @Volatile internal var enabled = false

    private val active = Collections.synchronizedMap(WeakHashMap<View, FrameState>())
    private val main = Handler(Looper.getMainLooper())
    private var lastLogAt = 0L
    private val backdropMasks = WeakHashMap<View, Int>()
    private val startupHidden = Collections.newSetFromMap(WeakHashMap<View, Boolean>())

    internal fun isBackdropMask(view: View): Boolean {
        if (view.javaClass != View::class.java) return false
        if (view.parent?.javaClass?.name !=
            "com.dragon.read.component.biz.impl.bookmall.widge.PageEdgeOverTouchLayout") return false
        val id = Hooks.viewEntryName(view)
        return if (Hooks.isOversea74332()) id == "bottom_tab_mask" else id == "aso" || id == "arx"
    }

    internal fun syncBackdropMasks(root: View) {
        if (!enabled || !supported()) return
        hideMasks(root)
    }

    private fun hideMasks(root: View) {
        fun visit(view: View) {
            if (isBackdropMask(view)) {
                if (!backdropMasks.containsKey(view)) backdropMasks[view] = view.visibility
                if (view.visibility != View.INVISIBLE) view.visibility = View.INVISIBLE
            }
            if (view is ViewGroup) for (index in 0 until view.childCount) visit(view.getChildAt(index))
        }
        visit(root)
    }

    private var lastMaskScan = 0L
    private var lastPreHideLog = 0L

    private fun glassPrefOnEarly(view: View): Boolean = runCatching {
        val context = view.context
        context.getSharedPreferences("kejiyu", Context.MODE_PRIVATE).getBoolean(PREF, false) &&
            context.packageManager.getPackageInfo(TargetNames.CN_PACKAGE, 0).longVersionCode == CnHost.CODE
    }.getOrDefault(false)

    internal fun preHideMasks(view: View?) {
        if (!Hooks.gMasterOn) return
        if (view !is ViewGroup || view.javaClass.name != "com.dragon.read.widget.BottomTabFrameLayout") return
        if (!(enabled && supported()) && !glassPrefOnEarly(view)) return
        val now = SystemClock.uptimeMillis()
        if (now - lastMaskScan < 100L) return
        lastMaskScan = now
        hideMasks(view.rootView)
        if (now - lastPreHideLog > 2000L) {
            lastPreHideLog = now
            LogUtil.info("液态玻璃底栏 | 预隐藏黑色遮罩 | namesReady=${navigationReady()} | enabled=$enabled | masks=${backdropMasks.size}")
        }
    }


    private var speedHidden = false
    private var speedOwner = java.lang.ref.WeakReference<Activity>(null)

    internal fun onSpeedSource(source: String, before: Boolean = false) {
        if (source in setOf("LONG_PRESS", "HORIZONTAL_DRAG", "SPEED_LOCK") && before) {
            speedOwner = java.lang.ref.WeakReference(Hooks.gCurrentActivity)
            speedHidden = true
        } else if (source in setOf("LONG_PRESS_RELEASE", "PLAYER_RESTORE", "SPEED_LOCK") && !before) {
            speedHidden = false
        } else return
        syncSpeedVisibility()
    }

    internal fun speedChromeHidden(): Boolean = speedHidden && speedOwner.get() != null &&
        speedOwner.get() === Hooks.gCurrentActivity

    private fun syncSpeedVisibility() {
        val states = synchronized(active) { active.values.toList() }
        for (state in states) {
            if (retainingDock(state.glass.rootView)) continue
            val want = if (speedChromeHidden() || tabsHiddenByModule()) View.INVISIBLE else View.VISIBLE
            if (state.glass.visibility != want) {
                state.glass.visibility = want
                state.glass.rootView.postInvalidateOnAnimation()
            }
        }
    }

    private class FrameState(
        val frame: ViewGroup,
        val glass: LiquidGlassView,
        val bar: View,
        val container: FrameLayout?,
    ) {
        val pageMargins = WeakHashMap<View, Int>()
        val pagePadding = WeakHashMap<View, Int>()
        var lastPaddingScan = Long.MIN_VALUE
        val placement = LiquidGlassPlacement()
        val anchor = IntArray(2)
        val position = IntArray(2)
        var anchorWidth = 0
        var anchorHeight = 0
        var clipChildren: Boolean = true
        var containerClipChildren: Boolean = true
        var containerClipPadding: Boolean = true
        var layoutListener: View.OnLayoutChangeListener? = null
        var attachListener: View.OnAttachStateChangeListener? = null
        val saved = ArrayList<Pair<View, Drawable?>>()
        var frameBackground: Drawable? = null
        var frameBackgroundAlpha: Int = -1
        var framePaint: Paint? = null
        var framePaintAlpha: Int = -1
        val hidden = ArrayList<Pair<View, Int>>()
        var navigation: java.lang.reflect.Method? = null
        var navigationResolved = false
    }

    internal fun retainingDock(root: View): Boolean {
        if (Hooks.gAppForeground || !enabled || !Hooks.gMasterOn || !supported()) return false
        val activity = Hooks.gCurrentActivity ?: return false
        if (activity.isDestroyed || activity.isFinishing || activity.isChangingConfigurations ||
            activity.window?.decorView !== root) return false
        return synchronized(active) { active.values.any { state ->
            state.container != null && state.glass.parent === state.container && state.glass.rootView === root &&
                state.glass.isAttachedToWindow && state.glass.visibility == View.VISIBLE && state.glass.alpha > 0f
        } }
    }

    internal fun seriesDockBounds(root: View): android.graphics.Rect? {
        if (speedChromeHidden()) return null
        val state = synchronized(active) { active.values.firstOrNull {
            it.glass.rootView === root && it.glass.isShown && it.glass.alpha > 0f && it.container != null
        } } ?: return null
        val location = IntArray(2)
        root.getLocationInWindow(location)
        val density = root.resources.displayMetrics.density
        val size = (48f * density).toInt()
        val right = location[0] + root.width - (16f * density).toInt() - dockShift(root.width, density)
        val panelBottom = location[1] + root.height - insetsBottom(state) - (FLOAT_BOTTOM_DP * density).toInt()
        val top = panelBottom - ((FLOAT_HEIGHT_DP + 48f) * 0.5f * density).toInt()
        return android.graphics.Rect(right - size, top, right, top + size)
    }

    internal fun dockShift(width: Int, density: Float): Int = minOf((12f * density).toInt(),
        (width - (92f * density).toInt() - navigationWidth(width, density)).coerceAtLeast(0))

    internal fun navigationWidth(width: Int, density: Float): Int =
        (width * 0.62f).toInt().coerceIn((216f * density).toInt(), (FLOAT_MAX_WIDTH_DP * density).toInt())
            .coerceAtMost((width - (108f * density).toInt()).coerceAtLeast(1))

    internal fun prepareFrame(glass: LiquidGlassView) {
        syncSpeedVisibility()
        val state = synchronized(active) { active.values.firstOrNull { it.glass === glass } } ?: return
        if ((Hooks.isOversea74332() || !Hooks.gAppForeground) && state.frame.visibility == View.VISIBLE && suppressesNativeDraw(state.frame)) {
            takeOverNative(state.frame, state)
        }
        if (retainingDock(glass.rootView)) {
            if (state.anchorWidth == glass.rootView.width && state.anchorHeight == glass.rootView.height && state.anchorWidth > 0) {
                glass.getLocationInWindow(state.position)
                val dx = state.anchor[0] - state.position[0]
                val dy = state.anchor[1] - state.position[1]
                if (dx != 0) glass.translationX += dx
                if (dy != 0) glass.translationY += dy
            }
            return
        }
        syncMainPageMargins(state)
        layout(state)
        if (glass.visibility != View.VISIBLE && !PlayerLayoutEditor.isOpen) {
            if (Hooks.homeControlInsets.isNotEmpty()) refreshReserve(discover = false)
            return
        }
        val container = state.container ?: run { glass.alpha = 1f; return }
        val root = glass.rootView
        val lp = glass.layoutParams ?: return
        if (root.height <= 0 || glass.width != lp.width || glass.height != lp.height) {
            glass.postInvalidateOnAnimation()
            return
        }
        val rootLocation = IntArray(2)
        val parentLocation = IntArray(2)
        root.getLocationInWindow(rootLocation)
        container.getLocationInWindow(parentLocation)
        val density = glass.resources.displayMetrics.density
        val safeBottom = rootLocation[1] + root.height - insetsBottom(state)
        val contentWidth = glass.width - 2 * glass.layoutOverflowPx
        val navRight = rootLocation[0] + root.width - (76f * density).toInt() - dockShift(root.width, density)
        val center = navRight - contentWidth / 2f
        glass.translationX = center - parentLocation[0] - glass.left - glass.width / 2f
        val top = safeBottom - ((FLOAT_BOTTOM_DP + FLOAT_HEIGHT_DP) * density).toInt() - glass.layoutOverflowPx
        val target = (top - parentLocation[1] - glass.top).toFloat()
        if (glass.translationY != target) glass.translationY = target
        val signature = listOf(root.width, root.height, safeBottom, parentLocation[0],
            parentLocation[1], glass.width, glass.height)
        PlayerLayoutEditor.applyView(glass)
        if (state.placement.ready(signature, root.rootWindowInsets != null)) {
            if (glass.alpha != 1f) glass.alpha = 1f
        } else glass.postInvalidateOnAnimation()
        if (Hooks.gAppForeground && glass.alpha > 0f && glass.isShown) {
            glass.getLocationInWindow(state.anchor)
            state.anchorWidth = root.width
            state.anchorHeight = root.height
        }
        if (!PlayerLayoutEditor.isOpen && Hooks.homeControlInsets.isNotEmpty()) refreshReserve(discover = false)
    }

    internal fun controlInset(layer: View, owner: View, native: Int): Int {
        if (!reclaimsReserve(owner)) return native
        if (!Hooks.gAppForeground && retainingDock(layer.rootView)) {
            Hooks.homeControlInsets[layer]?.takeIf { it.owner.get() === owner }?.let { return it.applied }
        }
        if (tabsHiddenByModule()) return native
        val state = synchronized(active) { active.values.firstOrNull {
            it.glass.rootView === layer.rootView && it.container != null
        } } ?: return native
        val root = layer.rootView
        if (root.height <= 0 || owner.height <= 0) return native
        val rootLocation = IntArray(2)
        val viewportLocation = IntArray(2)
        root.getLocationInWindow(rootLocation)
        owner.getLocationInWindow(viewportLocation)
        val density = layer.resources.displayMetrics.density
        val panelTop = rootLocation[1] + root.height - insetsBottom(state) -
            ((FLOAT_BOTTOM_DP + FLOAT_HEIGHT_DP) * density).toInt()
        val base = Hooks.homeControlInsets[layer]?.base ?: 0
        return clearanceInset(viewportLocation[1] + owner.height - owner.paddingBottom, base, panelTop,
            (16f * density).toInt(), native)
    }

    internal fun clearanceInset(parentBottom: Int, baseMargin: Int, panelTop: Int,
                                gap: Int, native: Int): Int =
        maxOf(native, parentBottom - baseMargin - panelTop + gap, 0)

    internal fun ownsPageProgress(view: View?): Boolean = enabled && supported() && navigationReady() &&
        generateSequence(view) { it.parent as? View }.any { Hooks.isCnHomePager(it) || Hooks.isOverseaHomePager(it) }

    fun reclaimsReserve(view: View?): Boolean =
        enabled && supported() && navigationReady() && view != null && (Hooks.isCnHomePager(view) || Hooks.isOverseaHomePager(view))

    fun refreshReserve(discover: Boolean = true) {
        val activity = Hooks.gCurrentActivity ?: return
        val decor = try { activity.window?.decorView } catch (_: Throwable) { null } ?: return
        val targets = LinkedHashSet<View>()
        try { targets.addAll(Hooks.homeTabReserves.keys.toList()) } catch (_: Throwable) {}
        fun walk(v: View?) {
            if (v == null) return
            if (enabled && supported() && (Hooks.isCnHomePager(v) || Hooks.isOverseaHomePager(v))) targets.add(v)
            if (v is ViewGroup) for (index in 0 until v.childCount) walk(v.getChildAt(index))
        }
        if (discover) try { walk(decor) } catch (_: Throwable) {}
        for (pager in targets) {
            try { Hooks.syncHomeTabReserve(pager, null) } catch (_: Throwable) {}
        }
    }

    internal fun supported(): Boolean =
        Hooks.gPkg == TargetNames.CN_PACKAGE && Hooks.gTargetVersionCode == CnHost.CODE ||
            Hooks.isOversea74332()

    private fun navigationReady(): Boolean = with(Hooks.gNames) {
        glassFrameClass.isNotBlank() && glassBarClass.isNotBlank() && glassTabListMethod.isNotBlank() &&
            glassItemClass.isNotBlank() && glassTypeMethod.isNotBlank() && glassTextMethod.isNotBlank() &&
            glassActivityClass.isNotBlank() && glassSelectedField.isNotBlank() && glassNavigateMethod.isNotBlank()
    }

    fun sync(view: View?) {
        if (!enabled || !supported() || !Hooks.gMasterOn) {
            restoreAll()
            return
        }
        if (!navigationReady()) {
            val now = SystemClock.uptimeMillis()
            if (now - lastLogAt > 2000L) {
                lastLogAt = now
                val missing = with(Hooks.gNames) {
                    listOf("glassFrameClass" to glassFrameClass, "glassBarClass" to glassBarClass,
                        "glassTabListMethod" to glassTabListMethod, "glassItemClass" to glassItemClass,
                        "glassTypeMethod" to glassTypeMethod, "glassTextMethod" to glassTextMethod,
                        "glassActivityClass" to glassActivityClass, "glassSelectedField" to glassSelectedField,
                        "glassNavigateMethod" to glassNavigateMethod).filter { it.second.isBlank() }.map { it.first }
                }
                LogUtil.warn("液态玻璃底栏未挂载 | 导航契约缺失=$missing")
            }
            if (active.isNotEmpty()) restoreAll()
            return
        }
        if (view == null || view !is ViewGroup) return
        if (view.javaClass.name != FRAME_CLASS) return
        if (!Hooks.isInsideCurrentActivityDecor(view)) {
            val now = SystemClock.uptimeMillis()
            if (now - lastLogAt > 2000L) {
                lastLogAt = now
                LogUtil.warn("液态玻璃底栏延后接管 | reason=不是当前Activity的视图 | current=${Hooks.gCurrentActivity?.javaClass?.simpleName} | frame=${view.javaClass.simpleName}")
            }
            return
        }
        val frame = view
        syncBackdropMasks(frame.rootView)
        val existing = active[frame]
        if (existing != null) {
            if (existing.glass.parent === (existing.container ?: frame)) {
                syncMainPageMargins(existing)
                clearPathBackgrounds(existing)
                takeOverNative(frame, existing)
                layout(existing)
                return
            }
            release(frame)
        }
        attach(frame)
    }

    fun install(module: MainHook, loader: ClassLoader) {
        if (Hooks.gPkg != TargetNames.CN_PACKAGE && Hooks.gPkg != TargetNames.OVERSEA_PACKAGE) return
        LiquidVideoBackdrop.install(module)
        val frameType = runCatching { Class.forName("com.dragon.read.widget.BottomTabFrameLayout", false, loader) }.getOrNull()
        if (frameType == null) {
            LogUtil.warn("液态玻璃底栏未安装 | 未找到 BottomTabFrameLayout")
            return
        }
        if (installDeclaredDraw(module, frameType)) return
        if (Hooks.gPkg == TargetNames.OVERSEA_PACKAGE) installFirstFrame(module, frameType)
        installRefreshEntry(module, frameType)
    }

    private fun installFirstFrame(module: MainHook, frameType: Class<*>) {
        runCatching {
            val init = frameType.getDeclaredConstructor(Context::class.java, android.util.AttributeSet::class.java)
            module.hook(init).setId("liquidGlassOverseaFirstFrame")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val result = chain.proceed()
                    val frame = chain.thisObject as? ViewGroup ?: return@Hooker result
                    frame.addOnAttachStateChangeListener(FirstFrame(frame))
                    result
                })
        }.onFailure { LogUtil.warn("国际版底栏首帧监听安装失败: $it") }
    }

    private class FirstFrame(private val frame: ViewGroup) : View.OnAttachStateChangeListener,
        ViewTreeObserver.OnPreDrawListener, Runnable {
        private var tree: ViewTreeObserver? = null
        private var waitingForPrefs = false

        override fun onViewAttachedToWindow(v: View) {
            if (Hooks.viewEntryName(frame) != "bottom_bar_layout" || frame.parent !is FrameLayout) return
            val wanted = runCatching {
                val context = frame.context
                val version = Hooks.gTargetVersionCode.takeIf { it > 0 } ?:
                    context.packageManager.getPackageInfo(TargetNames.OVERSEA_PACKAGE, 0).longVersionCode
                version == 74332L && (enabled || context.getSharedPreferences("kejiyu", Context.MODE_PRIVATE).getBoolean(PREF, false))
            }.getOrDefault(false)
            if (!wanted || !Hooks.gMasterOn) return
            waitingForPrefs = !enabled
            tree = frame.viewTreeObserver.also { it.addOnPreDrawListener(this) }
            main.postDelayed(this, 4000L)
        }

        override fun onPreDraw(): Boolean {
            if (tree == null) return true
            if (enabled) waitingForPrefs = false
            if (!Hooks.gMasterOn || (!enabled && !waitingForPrefs) ||
                (Hooks.gTargetVersionCode > 0 && !Hooks.isOversea74332())) {
                run()
                return true
            }
            if (enabled && supported() && navigationReady() && Hooks.isInsideCurrentActivityDecor(frame)) {
                if (!suppressesNativeDraw(frame)) sync(frame)
                if (suppressesNativeDraw(frame)) {
                    if (frame.visibility == View.VISIBLE) active[frame]?.let { takeOverNative(frame, it) }
                    run()
                    return true
                }
            }
            if (frame.visibility == View.VISIBLE) {
                startupHidden.add(frame)
                Hooks.internalViewMutation { frame.visibility = View.INVISIBLE }
            }
            return true
        }

        override fun onViewDetachedFromWindow(v: View) = run()

        override fun run() {
            main.removeCallbacks(this)
            tree?.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
            tree = null
            if (startupHidden.remove(frame) && frame.visibility == View.INVISIBLE) {
                Hooks.internalViewMutation { frame.visibility = View.VISIBLE }
            }
        }
    }

    private fun installDeclaredDraw(module: MainHook, frameType: Class<*>): Boolean {
        val dispatch = runCatching { frameType.getDeclaredMethod("dispatchDraw", Canvas::class.java) }.getOrNull() ?: return false
        val draw = runCatching { frameType.getDeclaredMethod("draw", Canvas::class.java) }.getOrNull() ?: return false
        val installed = runCatching {
            module.hook(dispatch).setId("liquidGlassFrameDispatchDraw")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val frame = chain.thisObject as? ViewGroup
                    if (frame != null) preHideMasks(frame)
                    if (frame != null && suppressesStartupDraw(frame)) return@Hooker null
                    if (frame != null && enabled && supported() && navigationReady()) {
                        sync(frame)
                        if (suppressesNativeDraw(frame)) return@Hooker null
                    }
                    chain.proceed()
                })
            module.hook(draw).setId("liquidGlassFirstDraw")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val frame = chain.thisObject as? ViewGroup
                    if (frame != null) preHideMasks(frame)
                    if (frame != null && suppressesStartupDraw(frame)) return@Hooker null
                    if (frame != null && frame.javaClass.name == FRAME_CLASS && FRAME_CLASS.isNotEmpty() && enabled && supported()) {
                        sync(frame)
                        if (suppressesNativeDraw(frame)) return@Hooker null
                    }
                    chain.proceed()
                })
        }
        installed.onFailure { LogUtil.warn("液态玻璃首帧接管 Hook 失败: $it") }
        return installed.isSuccess
    }

    private fun installRefreshEntry(module: MainHook, frameType: Class<*>) {
        val entries: List<Pair<String, Array<Class<*>>>> = listOf(
            "setBottomTabBackground" to arrayOf(Int::class.javaPrimitiveType!!),
            "setBackground" to arrayOf(Drawable::class.java),
            "setBackgroundLocked" to arrayOf(Boolean::class.javaPrimitiveType!!),
        )
        var hooked = 0
        for ((name, parameters) in entries) {
            val method = runCatching { frameType.getDeclaredMethod(name, *parameters) }.getOrNull() ?: continue
            val done = runCatching {
                module.hook(method).setId("liquidGlassFrameRefresh_$name")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val frame = chain.thisObject as? ViewGroup
                        val result = chain.proceed()
                        if (frame != null && enabled && supported() && navigationReady()) sync(frame)
                        result
                    })
            }
            done.onFailure { LogUtil.warn("液态玻璃刷新入口 Hook 失败 | $name | $it") }
            if (done.isSuccess) hooked++
        }
        if (hooked > 0) LogUtil.info("液态玻璃底栏 | frame 无声明绘制方法，改用刷新入口 hooked=$hooked | frame=${frameType.name}")
        else LogUtil.warn("液态玻璃底栏 | frame 无声明绘制方法也没有可用刷新入口 | frame=${frameType.name}")
    }

    internal fun suppressesStartupDraw(frame: View): Boolean {
        if (frame.javaClass.name != "com.dragon.read.widget.BottomTabFrameLayout" ||
            Hooks.gPkg != TargetNames.CN_PACKAGE || (enabled && supported() && navigationReady())) return false
        return runCatching {
            val context = frame.context
            context.getSharedPreferences("kejiyu", Context.MODE_PRIVATE).getBoolean(PREF, false) &&
                context.packageManager.getPackageInfo(TargetNames.CN_PACKAGE, 0).longVersionCode == CnHost.CODE
        }.getOrDefault(false)
    }

    internal fun suppressesNativeDraw(frame: View): Boolean {
        val state = active[frame] ?: return false
        return Hooks.gMasterOn && enabled && supported() && state.container != null && state.glass.parent === state.container
    }

    internal fun blockOverseaReshow(view: View): Boolean = Hooks.isOversea74332() && Hooks.gMasterOn &&
        view is ViewGroup && view.javaClass.name == "com.dragon.read.widget.BottomTabFrameLayout" &&
        (view in startupHidden || suppressesNativeDraw(view) && !tabsHiddenByModule())

    private fun findTabBar(frame: ViewGroup): View? {
        var found: View? = null
        fun walk(v: ViewGroup, depth: Int) {
            if (found != null || depth > 6) return
            for (index in 0 until v.childCount) {
                if (found != null) return
                val child = v.getChildAt(index)
                val name = child.javaClass.name
                if (name == BAR_CLASS) {
                    found = child
                    return
                }
                if (child is ViewGroup) walk(child, depth + 1)
            }
        }
        walk(frame, 0)
        return found
    }

    private fun attach(frame: ViewGroup) {
        xyz.kejiyu.hongguo.HostCrashDiagnostics.event("glass-bar-attach")
        try {
            val bar = findTabBar(frame) ?: run {
                val now = SystemClock.uptimeMillis()
                if (now - lastLogAt > 2000L) {
                    lastLogAt = now
                    LogUtil.warn("液态玻璃底栏未找到 BottomTabBarLayout | frame=${frame.childCount}")
                }
                return
            }
            clearStale()
            val container = frame.parent as? FrameLayout
            val glass = LiquidGlassView(frame.context)
            glass.tag = GLASS_TAG
            glass.alpha = 0f
            val state = FrameState(frame, glass, bar, container)
            clearPathBackgrounds(state)
            state.clipChildren = frame.getClipChildren()
            if (container != null) {
                state.containerClipChildren = container.clipChildren
                state.containerClipPadding = container.clipToPadding
                container.clipChildren = false
                container.clipToPadding = false
            }
            frame.setClipChildren(false)
            if (container != null) {
                val lp = FrameLayout.LayoutParams(0, 0)
                lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                container.addView(glass, lp)
            } else {
                frame.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
            }
            active[frame] = state
            syncMainPageMargins(state)

            val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                layout(state)
            }
            state.layoutListener = listener
            frame.addOnLayoutChangeListener(listener)
            bar.addOnLayoutChangeListener(listener)
            container?.addOnLayoutChangeListener(listener)
            val attach = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    main.post {
                        if (frame.isAttachedToWindow) {
                            layout(state)
                            glass.invalidate()
                        }
                    }
                }

                override fun onViewDetachedFromWindow(v: View) {
                    release(frame)
                }
            }
            state.attachListener = attach
            frame.addOnAttachStateChangeListener(attach)
            glass.onTabClick = { index -> switchTab(frame, state, index) }
            takeOverNative(frame, state)
            layout(state)
            glass.invalidate()
            val now = SystemClock.uptimeMillis()
            if (now - lastLogAt > 500L) {
                lastLogAt = now
                LogUtil.info("液态玻璃底栏已接入 | frame=${frame.javaClass.simpleName} | bar=${bar.javaClass.simpleName} | tabs=${glass.tabs().size} | hidden=${state.hidden.size} | savedBg=${state.saved.size}")
            }
            LogUtil.incr("liquidGlassAttach")
        } catch (error: Throwable) {
            LogUtil.warn("液态玻璃底栏接入失败: $error")
        }
    }

    private fun activityOf(context: Context?): Activity? {
        var current = context
        var guard = 0
        while (current != null && guard++ < 8) {
            if (current is Activity) return current
            current = (current as? android.content.ContextWrapper)?.baseContext ?: return null
        }
        return null
    }

    private fun tabsHiddenByModule(): Boolean = try {
        Hooks.bottomTabsHidden()
    } catch (_: Throwable) {
        false
    }

    private fun takeOverNative(frame: ViewGroup, state: FrameState) {
        if (state.container != null) {
            if (tabsHiddenByModule() && !retainingDock(frame.rootView)) return
            if (state.hidden.none { it.first === frame }) {
                val original = if (startupHidden.remove(frame) && frame.visibility == View.INVISIBLE) View.VISIBLE else frame.visibility
                state.hidden.add(frame to original)
            }
            if (frame.visibility != View.INVISIBLE) Hooks.internalViewMutation { frame.visibility = View.INVISIBLE }
            return
        }
        for (index in 0 until frame.childCount) {
            val child = frame.getChildAt(index)
            if (child === state.glass) continue
            if (state.hidden.none { it.first === child }) {
                state.hidden.add(child to child.visibility)
            }
            if (child.visibility != View.INVISIBLE) child.visibility = View.INVISIBLE
        }
    }

    private fun restoreNative(state: FrameState) {
        for ((view, visibility) in state.hidden) {
            try {
                view.visibility = visibility
            } catch (_: Throwable) {}
        }
        state.hidden.clear()
    }

    internal fun readTabs(bar: View, previous: List<LiquidGlassTab> = emptyList()): List<LiquidGlassTab> {
        val buttons = try {
            bar.javaClass.getMethod(Hooks.gNames.glassTabListMethod).invoke(bar) as? List<*>
        } catch (_: Throwable) {
            null
        } ?: return emptyList()
        val itemClass = runCatching {
            Class.forName(Hooks.gNames.glassItemClass, false, bar.javaClass.classLoader)
        }.getOrNull() ?: return emptyList()
        val result = ArrayList<LiquidGlassTab>()
        for (button in buttons) {
            if (button == null || !itemClass.isInstance(button)) continue
            val cls = button.javaClass
            val methods = cls.methods.filter { it.parameterCount == 0 }
            val type = runCatching {
                val getter = methods.singleOrNull { it.name == Hooks.gNames.glassTypeMethod && it.returnType.isEnum }
                getter?.apply { isAccessible = true }?.invoke(button)
            }.getOrNull()
            val buttonView = runCatching {
                cls.getMethod("getView").apply { isAccessible = true }.invoke(button) as? View
            }.getOrNull()
            if (buttonView != null && (buttonView.visibility != View.VISIBLE || buttonView.alpha <= 0f)) continue
            var title = runCatching {
                val view = cls.getMethod(Hooks.gNames.glassTextMethod).apply { isAccessible = true }.invoke(button) as? TextView
                view?.text?.toString()?.trim().orEmpty()
            }.getOrNull().orEmpty()
            if (title.isEmpty() && bar is ViewGroup) {
                title = BottomTabControls.buttonTitle(bar, button, methods)
            }
            if (title.isEmpty()) continue
            val icon = previous.firstOrNull { it.type === type && it.title == title }?.icon ?: readIcon(button, buttonView)
            result.add(LiquidGlassTab(type, title, icon))
        }
        val unique = result.distinctBy { tab ->
            (tab.type as? Enum<*>)?.name?.takeUnless { it.contains("Unknown", true) }
                ?.let { "type:$it" } ?: "title:${tab.title}"
        }
        val identities = BottomTabPolicy.discover(unique.map { it.title }, unique.map {
            (it.type as? Enum<*>)?.name?.takeUnless { name -> name.contains("Unknown", true) }
        })
        return unique.filterIndexed { index, _ ->
            val tab = identities[index]
            tab == null || !BottomTabPolicy.blocked(Hooks.gMasterOn, Hooks.gBottomTabsIndividual,
                Hooks.gHiddenBottomTabs, tab)
        }
    }

    internal fun readIcon(button: Any, buttonView: View?): Drawable? {
        fun copy(drawable: Drawable): Drawable? {
            val current = drawable.current ?: drawable
            current.constantState?.newDrawable(buttonView?.resources)?.mutate()?.let { return it }
            return runCatching {
                val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                val bounds = android.graphics.Rect(current.bounds)
                try {
                    current.setBounds(0, 0, 96, 96)
                    current.draw(Canvas(bitmap))
                } finally {
                    current.bounds = bounds
                }
                BitmapDrawable(buttonView?.resources, bitmap)
            }.getOrNull()
        }
        val candidates = ArrayList<ImageView>()
        val methods = button.javaClass.methods.filter { it.parameterCount == 0 &&
            ImageView::class.java.isAssignableFrom(it.returnType) }
        for (method in methods) {
            val image = runCatching { method.apply { isAccessible = true }.invoke(button) as? ImageView }.getOrNull()
            if (image != null) candidates.add(image)
        }
        fun visit(view: View?) {
            if (view is ImageView && view !in candidates) candidates.add(view)
            if (view is ViewGroup) for (index in 0 until view.childCount) visit(view.getChildAt(index))
        }
        visit(buttonView)
        if (candidates.none { it.drawable != null }) {
            for (owner in generateSequence<Class<*>>(button.javaClass) { it.superclass }.takeWhile { it != Any::class.java }) {
                for (field in owner.declaredFields.filter { ImageView::class.java.isAssignableFrom(it.type) }) {
                    val image = runCatching { field.isAccessible = true; field.get(button) as? ImageView }.getOrNull()
                    if (image != null && image !in candidates) candidates.add(image)
                }
            }
        }
        return candidates.firstNotNullOfOrNull { image -> image.drawable?.let(::copy) }
    }

    private fun readSelected(activity: Activity?, tabs: List<LiquidGlassTab>): Int {
        if (activity == null || tabs.isEmpty() || generateSequence<Class<*>>(activity.javaClass) { it.superclass }
            .none { it.name == Hooks.gNames.glassActivityClass }) return 0
        val current = runCatching {
            generateSequence<Class<*>>(activity.javaClass) { it.superclass }
                .mapNotNull { type ->
                    runCatching { type.getDeclaredField(Hooks.gNames.glassSelectedField).apply { isAccessible = true }.get(activity) }.getOrNull()
                }
                .firstOrNull()
        }.getOrNull() ?: return 0
        val index = tabs.indexOfFirst { it.type != null && it.type === current }
        return if (index >= 0) index else 0
    }

    private fun refreshTabs(state: FrameState) {
        val old = state.glass.tabs()
        val fresh = readTabs(state.bar, old)
        val changed = fresh.size != old.size || fresh.indices.any { fresh[it].title != old[it].title || fresh[it].type !== old[it].type }
        val activity = activityOf(state.frame.context)
        if (changed) {
            state.glass.setTabs(fresh, readSelected(activity, fresh))
            LogUtil.info("液态玻璃底栏 Tab 列表更新 | count=${fresh.size} | " + fresh.joinToString("、") { it.title })
        } else if (old.isNotEmpty()) {
            for (index in fresh.indices) {
                if (old[index].icon == null && fresh[index].icon != null) {
                    state.glass.updateIcon(index, fresh[index].icon)
                }
            }
            val index = readSelected(activity, old)
            if (index != state.glass.selectedIndex()) state.glass.select(index)
        }
    }

    private fun navigationOf(activity: Activity, state: FrameState): java.lang.reflect.Method? {
        if (state.navigationResolved) return state.navigation
        state.navigationResolved = true
        val found = runCatching {
            generateSequence<Class<*>>(activity.javaClass) { it.superclass }.flatMap { it.declaredMethods.asSequence() }
                .firstOrNull { method ->
                    method.name == Hooks.gNames.glassNavigateMethod && method in
                        NewFeatureContracts.navigation(activity.javaClass, state.glass.tabs().firstNotNullOfOrNull { it.type?.javaClass } ?: return null)
                }
        }.getOrNull()
        if (found != null) runCatching { found.isAccessible = true }
        state.navigation = found
        return found
    }

    private fun switchTab(frame: ViewGroup, state: FrameState, index: Int) {
        try {
            val activity = activityOf(frame.context) ?: return
            val tab = state.glass.tabs().getOrNull(index) ?: return
            val type = tab.type ?: return
            val method = navigationOf(activity, state) ?: return
            val args: Array<Any?> = if (method.parameterCount <= 5) arrayOf(type, false, false, "", false)
                else arrayOf(type, false, false, "", false, false)
            method.invoke(activity, *args)
            state.glass.select(index)
            LogUtil.info("液态玻璃底栏切换 | index=$index | tab=${tab.title}")
            LogUtil.incr("liquidGlassSwitch")
        } catch (error: Throwable) {
            LogUtil.warn("液态玻璃底栏切换失败: $error")
        }
    }

    private fun syncMainPageMargins(state: FrameState) {
        val root = state.frame.rootView
        if (!Hooks.isInsideCurrentActivityDecor(state.frame)) return
        val oversea = Hooks.isOversea74332()
        val pageId = if (oversea) "fragment_frame" else "dxn"
        var branch: View? = state.container ?: return
        var pages: ViewGroup? = null
        while (branch != null && pages == null) {
            val group = branch as? ViewGroup
            if (group != null && (!oversea || Hooks.viewEntryName(group) == "root_layout")) {
                for (index in 0 until group.childCount) {
                    val child = group.getChildAt(index)
                    if (child is ViewGroup && Hooks.viewEntryName(child) == pageId) {
                        pages = child
                        break
                    }
                }
            }
            branch = branch.parent as? View
        }
        val content = pages ?: return
        val height = state.frame.height.takeIf { it > 0 } ?: return
        val tolerance = (2f * root.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        fun reclaimPadding(view: View, depth: Int) {
            if (depth > 5) return
            if (Hooks.viewEntryName(view) == "fwk") {
                val padding = view.paddingBottom
                if (padding > 0 && kotlin.math.abs(padding - height) <= tolerance) {
                    state.pagePadding[view] = padding
                    view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, 0)
                }
            }
            if (view is ViewGroup) for (index in 0 until view.childCount) reclaimPadding(view.getChildAt(index), depth + 1)
        }
        val now = SystemClock.uptimeMillis()
        if (!oversea && (state.lastPaddingScan == Long.MIN_VALUE || now - state.lastPaddingScan >= 500L)) {
            state.lastPaddingScan = now
            reclaimPadding(content, 0)
        }
        for ((view, padding) in state.pagePadding.entries.toList()) {
            if (view.paddingBottom == padding) view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, 0)
        }
        fun apply(view: View) {
            val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT || lp.height != ViewGroup.LayoutParams.MATCH_PARENT) return
            val previous = state.pageMargins[view]
            val margin = lp.bottomMargin
            if (previous == null && (margin <= 0 || kotlin.math.abs(margin - height) > tolerance)) return
            if (previous != null && margin != 0 && kotlin.math.abs(margin - height) > tolerance) {
                state.pageMargins.remove(view)
                return
            }
            if (margin != 0) state.pageMargins[view] = margin
            if (margin != 0) {
                lp.bottomMargin = 0
                view.layoutParams = lp
            }
        }
        for (index in 0 until content.childCount) {
            val page = content.getChildAt(index)
            apply(page)
            if (page is ViewGroup) for (child in 0 until page.childCount) apply(page.getChildAt(child))
        }
    }

    private fun clearPathBackgrounds(state: FrameState) {
        var node: View? = state.bar
        while (node != null) {
            if (node === state.frame) break
            val background = node.background
            if (background != null) {
                state.saved.add(node to background)
                node.background = null
            }
            node = node.parent as? View
        }
        neutralizeFrameBackground(state)
    }

    private fun neutralizeFrameBackground(state: FrameState) {
        val frame = state.frame
        val background = try { frame.background } catch (_: Throwable) { null }
        if (background != null) {
            if (state.frameBackground !== background) {
                state.frameBackground = background
                state.frameBackgroundAlpha = background.alpha
            }
            try {
                if (background.alpha != 0) background.mutate().alpha = 0
            } catch (_: Throwable) {}
        }
        val paint = state.framePaint ?: framePaint(frame)
        if (paint != null) {
            state.framePaint = paint
            if (state.framePaintAlpha < 0) state.framePaintAlpha = paint.alpha
            try {
                if (paint.alpha != 0) paint.alpha = 0
            } catch (_: Throwable) {}
        }
    }

    private fun framePaint(frame: View): Paint? = try {
        val field = generateSequence<Class<*>>(frame.javaClass) { it.superclass }.flatMap { it.declaredFields.asSequence() }
            .filter { it.type == Paint::class.java }.single()
        field.isAccessible = true
        field.get(frame) as? Paint
    } catch (_: Throwable) {
        null
    }

    private fun insetsBottom(state: FrameState): Int = try {
        val insets = state.glass.rootWindowInsets
        if (Build.VERSION.SDK_INT >= 30) {
            insets?.getInsets(android.view.WindowInsets.Type.systemBars())?.bottom ?: 0
        } else {
            insets?.systemWindowInsetBottom ?: 0
        }
    } catch (_: Throwable) {
        0
    }

    private fun layout(state: FrameState) {
        if (retainingDock(state.glass.rootView)) return
        refreshTabs(state)
        val glass = state.glass
        val container = state.container
        if (container != null) {
            val want = if (tabsHiddenByModule() || speedChromeHidden()) View.INVISIBLE else View.VISIBLE
            if (glass.visibility != want) glass.visibility = want
            val current = glass.layoutParams as? FrameLayout.LayoutParams ?: return
            val width = container.width
            if (width <= 0) return
            val density = glass.resources.displayMetrics.density
            val side = (FLOAT_SIDE_DP * density).toInt()
            val overflow = glass.layoutOverflowPx
            val height = (FLOAT_HEIGHT_DP * density).toInt() + 2 * overflow
            val targetWidth = navigationWidth(width, density) + 2 * overflow
            val glassLocation = IntArray(2)
            val decorLocation = IntArray(2)
            container.getLocationInWindow(glassLocation)
            val decor = container.rootView
            decor.getLocationInWindow(decorLocation)
            val coveredInset = (decorLocation[1] + decor.height - glassLocation[1] - container.height).coerceAtLeast(0)
            val bottom = (insetsBottom(state) - coveredInset).coerceAtLeast(0) +
                (FLOAT_BOTTOM_DP * density).toInt() - overflow
            val targetGravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            if (current.width != targetWidth || current.height != height ||
                current.bottomMargin != bottom || current.gravity != targetGravity) {
                current.width = targetWidth
                current.height = height
                current.bottomMargin = bottom
                current.gravity = targetGravity
                glass.layoutParams = current
            }
            return
        }
        val frame = state.frame
        val bar = state.bar
        if (!frame.isAttachedToWindow || !bar.isAttachedToWindow) return
        if (bar.width <= 0 || bar.height <= 0) return
        val frameLocation = IntArray(2)
        val barLocation = IntArray(2)
        frame.getLocationInWindow(frameLocation)
        bar.getLocationInWindow(barLocation)
        val left = barLocation[0] - frameLocation[0]
        val top = barLocation[1] - frameLocation[1]
        val lp = glass.layoutParams ?: return
        if (lp.width != bar.width || lp.height != bar.height) {
            lp.width = bar.width
            lp.height = bar.height
            glass.layoutParams = lp
        }
        val offsetX = (left - glass.left).toFloat()
        val offsetY = (top - glass.top).toFloat()
        if (glass.translationX != offsetX) glass.translationX = offsetX
        if (glass.translationY != offsetY) glass.translationY = offsetY
    }

    private fun clearStale() {
        val keys = synchronized(active) { active.keys.toList() }
        for (frame in keys) {
            if (!frame.isAttachedToWindow) release(frame)
        }
    }

    fun restoreAll() {
        if (active.isNotEmpty()) xyz.kejiyu.hongguo.HostCrashDiagnostics.event("glass-bar-restore")
        speedHidden = false
        speedOwner.clear()
        for ((view, visibility) in backdropMasks.entries.toList()) view.visibility = visibility
        backdropMasks.clear()
        val keys = synchronized(active) { active.keys.toList() }
        for (frame in keys) release(frame)
    }

    private fun release(frame: View) {
        val state = active.remove(frame) ?: return
        try {
            state.glass.release()
            (state.glass.parent as? ViewGroup)?.removeView(state.glass)
            state.layoutListener?.let {
                frame.removeOnLayoutChangeListener(it)
                state.bar.removeOnLayoutChangeListener(it)
                state.container?.removeOnLayoutChangeListener(it)
            }
            state.attachListener?.let { frame.removeOnAttachStateChangeListener(it) }
            (frame as? ViewGroup)?.setClipChildren(state.clipChildren)
            state.container?.let {
                it.clipChildren = state.containerClipChildren
                it.clipToPadding = state.containerClipPadding
            }
            for ((view, margin) in state.pageMargins.entries.toList()) {
                val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
                if (lp.bottomMargin == 0) {
                    lp.bottomMargin = margin
                    view.layoutParams = lp
                }
            }
            state.pageMargins.clear()
            for ((view, padding) in state.pagePadding.entries.toList()) {
                if (view.paddingBottom == 0) view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, padding)
            }
            state.pagePadding.clear()
            restoreNative(state)
            for ((view, background) in state.saved) view.background = background
            state.frameBackground?.let { if (state.frameBackgroundAlpha >= 0) it.alpha = state.frameBackgroundAlpha }
            state.framePaint?.let { if (state.framePaintAlpha >= 0) it.alpha = state.framePaintAlpha }
            frame.requestLayout()
            LogUtil.info("液态玻璃底栏已还原 | background=${state.saved.size}")
            LogUtil.incr("liquidGlassRelease")
        } catch (error: Throwable) {
            LogUtil.warn("液态玻璃底栏还原失败: $error")
        }
    }
}

internal class LiquidGlassTab(val type: Any?, val title: String, var icon: Drawable?)


internal class LiquidGlassPlacement {
    private var signature: List<Int>? = null
    private var stableFrames = 0
    private var shown = false

    fun ready(next: List<Int>, insetsReady: Boolean): Boolean {
        if (shown) return true
        if (!insetsReady) {
            stableFrames = 0
            signature = null
            return false
        }
        stableFrames = if (signature == next) stableFrames + 1 else 1
        signature = next
        shown = stableFrames >= 2
        return shown
    }
}
