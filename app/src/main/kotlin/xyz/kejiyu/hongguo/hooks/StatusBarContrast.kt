package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsetsController
import android.view.WindowManager
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object StatusBarContrastPolicy {
    fun luminance(color: Int): Double {
        fun channel(value: Int): Double {
            val s = value / 255.0
            return if (s <= 0.04045) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return channel(Color.red(color)) * 0.2126 + channel(Color.green(color)) * 0.7152 +
            channel(Color.blue(color)) * 0.0722
    }

    fun darkIcons(luminance: Double, previous: Boolean? = null): Boolean = when {
        previous == true && luminance >= 0.16 -> true
        previous == false && luminance <= 0.20 -> false
        else -> luminance > 0.179
    }

    fun sample(bitmap: Bitmap, previous: Boolean?, overlay: Int = Color.TRANSPARENT): Boolean? {
        val values = ArrayList<Double>(bitmap.width * bitmap.height)
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            val color = bitmap.getPixel(x, y)
            if (Color.alpha(color) == 255) {
                val alpha = Color.alpha(overlay)
                val blended = if (alpha == 0) color else Color.rgb(
                    (Color.red(overlay) * alpha + Color.red(color) * (255 - alpha)) / 255,
                    (Color.green(overlay) * alpha + Color.green(color) * (255 - alpha)) / 255,
                    (Color.blue(overlay) * alpha + Color.blue(color) * (255 - alpha)) / 255,
                )
                values.add(luminance(blended))
            }
        }
        if (values.isEmpty()) return null
        values.sort()
        return darkIcons(values[values.size / 2], previous)
    }
}

internal object StatusBarContrast {
    private val handler = Handler(Looper.getMainLooper())
    private var state: State? = null
    private var writing = false
    private const val LEGACY = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
    private const val MODERN = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS

    private class State(activity: Activity) {
        val owner = WeakReference(activity)
        val decor = WeakReference(activity.window.decorView)
        var nativeUi = activity.window.decorView.systemUiVisibility and LEGACY
        var nativeAppearance = if (Build.VERSION.SDK_INT >= 30)
            activity.window.decorView.windowInsetsController?.systemBarsAppearance?.and(MODERN) ?: 0 else 0
        var dark: Boolean? = null
        var loggedDark: Boolean? = null
        var sampledColor: Int? = null
        var sampledWidth = -1
        var sampledHeight = -1
        var sampledPaused = false
        var sampledMode = -1
        var revision = 0L
        var pending: Runnable? = null
        var inFlight = false
        var dirty = false
        var layout: View.OnLayoutChangeListener? = null
        var focus: ViewTreeObserver.OnWindowFocusChangeListener? = null
    }

    private fun enabled(activity: Activity): Boolean = Hooks.gMasterOn && Hooks.gStatusContrastOn && Hooks.gUiActive &&
        activity === Hooks.gCurrentActivity && activity.packageName == Hooks.gPkg && !activity.isFinishing &&
        !activity.isDestroyed && !NativeStatusBarState.creating && !Hooks.isWindowedMode(activity)

    private inline fun write(block: () -> Unit) {
        val before = writing
        writing = true
        try { block() } finally { writing = before }
    }

    @Suppress("DEPRECATION")
    private fun apply(current: State) {
        val owner = current.owner.get() ?: return
        val decor = current.decor.get() ?: return
        val dark = current.dark ?: return
        if (state !== current || !enabled(owner)) return
        if (current.loggedDark != dark) {
            current.loggedDark = dark
            val color = current.sampledColor
            val hex = if (color == null) "?" else String.format(java.util.Locale.US, "#%08X", color)
            LogUtil.info("状态栏明暗 | dark=$dark | color=$hex | activity=${owner.javaClass.simpleName}")
        }
        write {
            val ui = (decor.systemUiVisibility and LEGACY.inv()) or if (dark) LEGACY else 0
            if (ui != decor.systemUiVisibility) decor.systemUiVisibility = ui
            if (Build.VERSION.SDK_INT >= 30) decor.windowInsetsController?.let { controller ->
                val appearance = if (dark) MODERN else 0
                if (controller.systemBarsAppearance and MODERN != appearance)
                    controller.setSystemBarsAppearance(appearance, MODERN)
            }
        }
    }

    @Suppress("DEPRECATION")
    fun stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) { handler.post { stop() }; return }
        val current = state ?: return
        state = null
        current.revision++
        current.pending?.let(handler::removeCallbacks)
        current.decor.get()?.let { decor ->
            current.layout?.let(decor::removeOnLayoutChangeListener)
            current.focus?.let { if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnWindowFocusChangeListener(it) }
            write {
                decor.systemUiVisibility = (decor.systemUiVisibility and LEGACY.inv()) or current.nativeUi
                if (Build.VERSION.SDK_INT >= 30)
                    decor.windowInsetsController?.setSystemBarsAppearance(current.nativeAppearance, MODERN)
            }
        }
    }

    fun refresh(activity: Activity? = Hooks.gCurrentActivity, invalidate: Boolean = false) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            val owner = WeakReference(activity)
            handler.post { refresh(owner.get(), invalidate) }
            return
        }
        if (activity == null || !enabled(activity)) {
            if (activity == null || state?.owner?.get() === activity) stop()
            return
        }
        if (state?.owner?.get() !== activity) {
            stop()
            val current = State(activity)
            state = current
            val decor = activity.window.decorView
            current.layout = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
                if (l != ol || t != ot || r != or || b != ob) refresh(current.owner.get(), true)
            }.also(decor::addOnLayoutChangeListener)
            current.focus = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
                if (focused) refresh(current.owner.get(), true)
            }.also(decor.viewTreeObserver::addOnWindowFocusChangeListener)
        }
        val current = state ?: return
        val decor = activity.window.decorView
        val color = activity.window.statusBarColor
        val paused = Hooks.gVideoPaused
        val mode = activity.resources.configuration.uiMode
        if (invalidate || color != current.sampledColor || decor.width != current.sampledWidth ||
            decor.height != current.sampledHeight || paused != current.sampledPaused || mode != current.sampledMode) {
            current.sampledColor = color
            current.sampledWidth = decor.width
            current.sampledHeight = decor.height
            current.sampledPaused = paused
            current.sampledMode = mode
            request(current)
        }
        apply(current)
    }

    private fun request(current: State) {
        current.revision++
        current.dirty = true
        if (current.pending != null || current.inFlight) return
        val task = Runnable {
            current.pending = null
            if (state !== current) return@Runnable
            val activity = current.owner.get() ?: return@Runnable
            if (!enabled(activity)) { stop(); return@Runnable }
            current.dirty = false
            val color = activity.window.statusBarColor
            if (Color.alpha(color) == 255) {
                current.dark = StatusBarContrastPolicy.darkIcons(StatusBarContrastPolicy.luminance(color), current.dark)
                apply(current)
                return@Runnable
            }
            val decor = current.decor.get() ?: return@Runnable
            if (decor.width <= 0 || decor.height <= 0 || !decor.isAttachedToWindow ||
                activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) return@Runnable
            val inset = if (Build.VERSION.SDK_INT >= 30)
                decor.rootWindowInsets?.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars())?.top ?: 0
                else @Suppress("DEPRECATION") (decor.rootWindowInsets?.stableInsetTop ?: 0)
            val height = inset.coerceAtLeast((24 * decor.resources.displayMetrics.density).toInt()).coerceAtMost(decor.height)
            val bitmap = Bitmap.createBitmap(48, 4, Bitmap.Config.ARGB_8888)
            val revision = current.revision
            current.inFlight = true
            try {
                PixelCopy.request(activity.window, Rect(0, 0, decor.width, height), bitmap, { result ->
                    current.inFlight = false
                    try {
                        if (state === current && revision == current.revision && enabled(activity) && result == PixelCopy.SUCCESS) {
                            current.dark = StatusBarContrastPolicy.sample(bitmap, current.dark, color)
                            apply(current)
                        }
                    } finally { bitmap.recycle() }
                    if (state === current && current.dirty) request(current)
                }, handler)
            } catch (error: Exception) {
                current.inFlight = false
                bitmap.recycle()
                LogUtil.debug("状态栏取色暂不可用: ${error.javaClass.simpleName}")
            }
        }
        current.pending = task
        handler.postDelayed(task, 64L)
    }

    internal fun legacyRequest(view: View, value: Int): Int {
        val current = state ?: return value
        val owner = current.owner.get() ?: return value
        if (writing || Looper.myLooper() != Looper.getMainLooper() || current.decor.get() !== view || !enabled(owner)) return value
        val native = value and LEGACY
        val changed = native != current.nativeUi
        current.nativeUi = native
        if (Build.VERSION.SDK_INT >= 30) current.nativeAppearance = if (native != 0) MODERN else 0
        if (changed) request(current)
        return current.dark?.let { (value and LEGACY.inv()) or if (it) LEGACY else 0 } ?: value
    }

    internal fun appearanceRequest(controller: Any?, appearance: Int, mask: Int): Int {
        val current = state ?: return appearance
        val owner = current.owner.get() ?: return appearance
        if (writing || Looper.myLooper() != Looper.getMainLooper() || Build.VERSION.SDK_INT < 30 || mask and MODERN == 0 ||
            current.decor.get()?.windowInsetsController !== controller || !enabled(owner)) return appearance
        val native = appearance and MODERN
        val changed = native != current.nativeAppearance
        current.nativeAppearance = native
        current.nativeUi = if (native != 0) LEGACY else 0
        if (changed) request(current)
        return current.dark?.let { (appearance and MODERN.inv()) or if (it) MODERN else 0 } ?: appearance
    }

    fun install(module: MainHook) {
        runCatching {
            val method = View::class.java.getDeclaredMethod("setSystemUiVisibility", Integer.TYPE)
            module.hook(method).setId("adaptiveStatusLegacy").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val view = chain.thisObject as? View ?: return@Hooker chain.proceed()
                    if (state == null || writing || Looper.myLooper() != Looper.getMainLooper()) return@Hooker chain.proceed()
                    val requested = chain.getArg(0) as Int
                    val adjusted = legacyRequest(view, requested)
                    if (adjusted == requested) return@Hooker chain.proceed()
                    val args = chain.args.toTypedArray()
                    args[0] = adjusted
                    write { chain.proceed(args) }
                })
        }.onFailure { LogUtil.error("状态栏明暗旧接口监听未安装", it) }
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            val method = Class.forName("android.view.InsetsController").getDeclaredMethod("setSystemBarsAppearance", Integer.TYPE, Integer.TYPE)
            module.hook(method).setId("adaptiveStatusAppearance").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    if (state == null || writing || Looper.myLooper() != Looper.getMainLooper()) return@Hooker chain.proceed()
                    val requested = chain.getArg(0) as Int
                    val adjusted = appearanceRequest(chain.thisObject, requested, chain.getArg(1) as Int)
                    if (adjusted == requested) return@Hooker chain.proceed()
                    val args = chain.args.toTypedArray()
                    args[0] = adjusted
                    write { chain.proceed(args) }
                })
        }.onFailure { LogUtil.error("状态栏明暗新接口监听未安装", it) }
        runCatching {
            val method = Class.forName("com.android.internal.policy.PhoneWindow").getDeclaredMethod("setStatusBarColor", Integer.TYPE)
            module.hook(method).setId("adaptiveStatusColor").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val window = state?.owner?.get()?.window
                    val before = window?.statusBarColor
                    val result = chain.proceed()
                    if (!writing && window != null && window === chain.thisObject && before != window.statusBarColor)
                        refresh(invalidate = true)
                    result
                })
        }.onFailure { LogUtil.error("状态栏背景变化监听未安装", it) }
    }
}
