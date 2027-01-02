package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.res.Configuration
import android.os.Build
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowManager
import java.lang.ref.WeakReference
import java.util.WeakHashMap

internal object PauseTopInsets {
    private class State(var native: Float, var offset: Float = 0f)
    private val saved = WeakHashMap<View, State>()
    private var owner = WeakReference<Activity>(null)
    private var root = WeakReference<View>(null)
    private var observer: ViewTreeObserver? = null
    private var applying = false
    private val layout = ViewTreeObserver.OnGlobalLayoutListener { reconcile() }

    private fun supported(): Boolean = Hooks.gPkg == "com.phoenix.read" &&
        (Hooks.gTargetVersionCode == CnHost.CODE || Hooks.gTargetVersionCode == 63599L) ||
        Hooks.gPkg == "com.phoenix.read.oversea.gp" && Hooks.gTargetVersionCode == 74332L

    private fun eligible(activity: Activity): Boolean = supported() && Hooks.gMasterOn && Hooks.gUiActive &&
        Hooks.gVideoPaused && activity === Hooks.gCurrentActivity && !NativeStatusBarState.creating &&
        !activity.isFinishing && !activity.isDestroyed && !Hooks.isWindowedMode(activity) &&
        activity.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE &&
        (FullscreenStatusPolicy.knownPlaybackActivity(activity.javaClass.name) || Hooks.currentShortVideoHolder() != null)

    private fun statusTop(activity: Activity, decor: View): Int {
        val insets = decor.rootWindowInsets
        if (Build.VERSION.SDK_INT >= 30 && insets != null) {
            if (!insets.isVisible(WindowInsets.Type.statusBars())) return 0
            return insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
        }
        if (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN != 0 ||
            decor.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0) return 0
        val cutout = if (Build.VERSION.SDK_INT >= 28) insets?.displayCutout?.safeInsetTop ?: 0 else 0
        val id = activity.resources.getIdentifier("status_bar_height", "dimen", "android")
        return maxOf(insets?.systemWindowInsetTop ?: 0, cutout,
            if (id != 0) activity.resources.getDimensionPixelSize(id) else 0)
    }

    private fun title(view: View): Boolean = generateSequence(view.javaClass as Class<*>?) { it.superclass }
        .any { it.name == "com.dragon.read.component.seriessdk.ui.titlebar.CommonTitleBar" }

    private fun targets(decor: View): Set<View> {
        val result = LinkedHashSet<View>()
        fun visit(view: View) {
            if (view !== decor && (!view.isShown || view.width <= 0 || view.height <= 0)) return
            val entry = Hooks.viewEntryName(view)
            if (view is ViewGroup && (
                    entry == CnHost.HEADER && Hooks.gPkg == "com.phoenix.read" && Hooks.gTargetVersionCode != 63599L ||
                    entry == "im" && Hooks.gPkg == "com.phoenix.read" && Hooks.gTargetVersionCode == 63599L ||
                    entry == "top_header_container" && Hooks.gPkg == "com.phoenix.read.oversea.gp")) {
                result.add(view)
                return
            }
            if (title(view)) {
                val parent = view.parent as? ViewGroup
                result.add(if (parent is android.widget.FrameLayout && parent !== decor &&
                    parent.childCount <= 3 && (parent.height - view.height).let { it >= 0 &&
                        it <= view.resources.displayMetrics.density * 8f }) parent else view)
                return
            }
            if (view is ViewGroup) for (index in 0 until view.childCount) visit(view.getChildAt(index))
        }
        visit(decor)
        return result
    }

    fun nativeTranslationY(view: View): Float {
        val state = saved[view] ?: return view.translationY
        return if (kotlin.math.abs(view.translationY - state.native - state.offset) < 0.5f) state.native else view.translationY
    }

    private fun restore(view: View) {
        val state = saved.remove(view) ?: return
        if (kotlin.math.abs(view.translationY - state.native - state.offset) < 0.5f) view.translationY = state.native
    }

    private fun retained(activity: Activity?): Boolean = !Hooks.gAppForeground && activity != null &&
        activity === owner.get() && activity === Hooks.gCurrentActivity && Hooks.gMasterOn && supported() &&
        !activity.isFinishing && !activity.isDestroyed && !activity.isChangingConfigurations &&
        root.get() === activity.window.decorView

    private fun reconcile() {
        if (applying || retained(owner.get())) return
        val activity = owner.get() ?: return stop()
        val decor = root.get() ?: return stop()
        if (!eligible(activity)) return stop()
        applying = true
        try {
            val inset = statusTop(activity, decor)
            val active = if (inset > 0) targets(decor) else emptySet()
            saved.keys.toList().filter { it !in active }.forEach(::restore)
            val origin = IntArray(2)
            decor.getLocationOnScreen(origin)
            for (view in active) {
                val state = saved.getOrPut(view) { State(view.translationY) }
                if (kotlin.math.abs(view.translationY - state.native - state.offset) >= 0.5f) {
                    state.native = view.translationY
                    state.offset = 0f
                }
                val position = IntArray(2)
                view.getLocationOnScreen(position)
                val baseTop = position[1] - state.offset
                state.offset = (origin[1] + inset - baseTop).coerceAtLeast(0f)
                val desired = state.native + state.offset
                if (kotlin.math.abs(view.translationY - desired) >= 0.5f) view.translationY = desired
            }
        } finally {
            applying = false
        }
    }

    fun refresh(activity: Activity? = Hooks.gCurrentActivity) {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        if (retained(activity)) return
        if (activity == null || !eligible(activity)) {
            stop()
            return
        }
        val decor = activity.window.decorView
        if (owner.get() !== activity || root.get() !== decor) {
            stop()
            owner = WeakReference(activity)
            root = WeakReference(decor)
            observer = decor.viewTreeObserver.also { it.addOnGlobalLayoutListener(layout) }
        }
        reconcile()
    }

    fun stop(pausing: Activity? = null) {
        if (retained(pausing)) return
        val tree = observer?.takeIf { it.isAlive } ?: root.get()?.viewTreeObserver
        if (tree?.isAlive == true) tree.removeOnGlobalLayoutListener(layout)
        observer = null
        saved.keys.toList().forEach(::restore)
        owner.clear()
        root.clear()
    }
}
