package xyz.kejiyu.hongguo.hooks

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import kotlin.math.roundToInt
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object HistoryEditLayout {
    private const val FRAGMENT = "com.dragon.read.component.biz.impl.bookshelf.minetab.BookshelfHistoryMineTabKMPFragment"
    private const val NATIVE = "com.dragon.read.component.biz.impl.bookshelf.minetab.BookshelfHistoryMineTabFragment"
    private const val MAIN = "com.dragon.read.component.biz.impl.mine.widget.HongguoMineMainLayout"
    private const val FRAME = "com.dragon.read.widget.BottomTabFrameLayout"
    private const val CONTAINER = "com.dragon.read.compose.TreeLifecycleComposeContainer"
    private const val FILTER_HEIGHT_DP = 40f
    private val active = WeakHashMap<Any, State>()
    private val editingPages = java.util.Collections.synchronizedMap(WeakHashMap<Any, Boolean>())
    private val main = Handler(Looper.getMainLooper())

    private fun glassMode() = LiquidGlassBar.enabled && LiquidGlassBar.supported()

    private fun release(page: Any, temporary: Boolean = false, animate: Boolean = false) {
        if (!temporary) editingPages.remove(page)
        active[page]?.close()
        HistoryEditDelete.hide(page, animate)
    }

    private fun resumeVisible(fragment: Any) {
        if (editingPages[fragment] != true) return
        runCatching {
            start(fragment)
        }.onFailure { LogUtil.warn("历史编辑恢复布局跳过: $it") }
    }

    private fun value(owner: Any, name: String): Any? = runCatching {
        owner.javaClass.getMethod(name).invoke(owner)
    }.getOrNull()

    private fun fields(owner: Any): List<java.lang.reflect.Field> = generateSequence(owner.javaClass as Class<*>?) { it.superclass }
        .flatMap { it.declaredFields.asSequence() }.filter { !Modifier.isStatic(it.modifiers) }.toList()

    private fun supported(): Boolean = Hooks.gPkg == "com.phoenix.read" && Hooks.gTargetVersionCode == CnHost.CODE ||
        Hooks.isOversea74332()

    private fun start(fragment: Any) {
        if (!supported() || !Hooks.gMasterOn) return
        val page = value(fragment, "getView") as? View ?: return
        val panel = generateSequence(page.parent as? View) { it.parent as? View }.firstOrNull { it.javaClass.name == MAIN } ?: return
        if (fragment.javaClass.name == NATIVE && Hooks.isOversea74332()) {
            val header = value(fragment, "vh") as? ViewGroup ?: return
            val action = value(fragment, "uh") as? ViewGroup ?: return
            if (action.parent?.javaClass?.name != FRAME || header.rootView !== page.rootView || action.rootView !== page.rootView) return
            val label = Hooks.direct(header, "tv_select_count") as? android.widget.TextView ?: return
            if (Hooks.direct(header, "tv_finish") == null) return
            val row = Hooks.direct(action, "ll_bottom") as? ViewGroup ?: return
            val delete = Hooks.direct(row, "layout_delete") ?: return
            bind(fragment, panel, action, page, header)
            HistoryEditDelete.showNative(fragment, page, label, delete)
            return
        }
        HistoryEditDelete.show(fragment)
        val bars = fields(fragment).filter { it.type.name == CONTAINER }.mapNotNull { field ->
            runCatching { field.isAccessible = true; field.get(fragment) as? View }.getOrNull()
        }.distinct()
        val headerId = if (Hooks.isOversea74332()) "multi_tab_header_container" else "gfu"
        val header = bars.singleOrNull { Hooks.viewEntryName(it.parent as? View) == headerId }?.parent as? View
        val action = bars.singleOrNull { view ->
            view.parent?.javaClass?.name == FRAME &&
                (view.layoutParams as? FrameLayout.LayoutParams)?.gravity?.and(Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM
        } ?: return
        bind(fragment, panel, action, page, header)
    }

    private fun bind(fragment: Any, panel: View, action: View, page: View, header: View?) {
        if (panel.rootView !== action.rootView) return
        val previous = active[fragment]
        if (previous?.matches(panel, action, page, header) == true) {
            previous.schedule()
            return
        }
        previous?.close()
        State(fragment, panel, action, page, header).also { active[fragment] = it; it.attach() }
    }

    private class State(fragment: Any, panel: View, action: View, page: View, header: View?) : ViewTreeObserver.OnGlobalLayoutListener,
        ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener, Runnable {
        private val owner = WeakReference(fragment)
        private val panel = WeakReference(panel)
        private val action = WeakReference(action)
        private val page = WeakReference(page)
        private val header = WeakReference(header)
        private val pagerId = if (Hooks.isOversea74332()) "mine_scroll_view_pager" else "gcg"
        private val filterRow = WeakReference(if (fragment.javaClass.name == NATIVE && page is ViewGroup)
            Hooks.direct(page, "top_action_container") else null)
        private var nativePadding = 0
        private var appliedPadding: Int? = null
        private var stoppedNestedScroll = false
        private val observer = panel.viewTreeObserver
        private var nativeHeight = panel.layoutParams.height
        private var appliedHeight: Int? = null
        private val settledAt = SystemClock.uptimeMillis() + 360L
        private var closed = false
        private var applying = false
        private val position = IntArray(2)

        fun matches(view: View, bar: View, content: View, title: View?): Boolean = !closed &&
            panel.get() === view && action.get() === bar && page.get() === content && header.get() === title

        private fun alignGrid(bottom: Int, limit: Int) {
            val content = page.get() ?: return
            val title = header.get() ?: return
            if (!content.isShown || !title.isShown || title.height <= 0 || content.rootView !== title.rootView ||
                Hooks.viewEntryName(content.parent as? View) != pagerId) return
            title.getLocationInWindow(position)
            val titleBottom = position[1] + title.height
            content.getLocationInWindow(position)
            val filter = filterRow.get()?.let { if (it.visibility == View.GONE) 0 else it.height }
                ?: (FILTER_HEIGHT_DP * content.resources.displayMetrics.density).roundToInt()
            val inset = titleBottom - position[1] - filter
            if (titleBottom >= bottom || inset > limit) return
            if (content.isNestedScrollingEnabled) {
                content.isNestedScrollingEnabled = false
                stoppedNestedScroll = true
            }
            if (content.paddingTop != appliedPadding) nativePadding = content.paddingTop
            val target = maxOf(nativePadding, inset)
            if (content.paddingTop == target) return
            appliedPadding = target
            content.setPadding(content.paddingLeft, target, content.paddingRight, content.paddingBottom)
        }

        private fun restoreGrid() {
            val content = page.get() ?: return
            if (content.paddingTop == appliedPadding) {
                content.setPadding(content.paddingLeft, nativePadding, content.paddingRight, content.paddingBottom)
            }
            appliedPadding = null
            if (stoppedNestedScroll) content.isNestedScrollingEnabled = true
            stoppedNestedScroll = false
        }

        fun attach() {
            observer.addOnGlobalLayoutListener(this)
            observer.addOnPreDrawListener(this)
            panel.get()?.addOnAttachStateChangeListener(this)
            schedule()
        }

        fun schedule() {
            if (closed) return
            main.removeCallbacks(this)
            main.postDelayed(this, (settledAt - SystemClock.uptimeMillis()).coerceAtLeast(0L))
        }

        override fun onGlobalLayout() {
            if (!closed && !applying && SystemClock.uptimeMillis() >= settledAt) applySafely()
        }

        override fun onPreDraw(): Boolean {
            if (closed || applying) return true
            if (!glassMode()) {
                restoreGrid()
                return true
            }
            val first = appliedHeight == null
            applySafely()
            return !first || appliedHeight == null || closed
        }

        private fun applySafely() {
            runCatching { update() }.onFailure {
                close()
                LogUtil.warn("历史管理底部间距恢复原生: $it")
            }
        }

        override fun run() { if (!closed) applySafely() }
        override fun onViewAttachedToWindow(view: View) { schedule() }
        override fun onViewDetachedFromWindow(view: View) { close() }

        private fun update() {
            if (closed || applying) return
            if (!supported() || !Hooks.gMasterOn) return close()
            val view = panel.get() ?: return close()
            val bar = action.get() ?: return close()
            val frame = bar.parent as? ViewGroup ?: return close()
            val parent = view.parent as? View ?: return close()
            if (frame.javaClass.name != FRAME || view.rootView !== frame.rootView || !view.isAttachedToWindow) return close()
            val glassEditing = glassMode()
            if (!glassEditing) restoreGrid()
            if (!view.isShown) return
            if (!Hooks.isInsideCurrentActivityDecor(view) || view.height <= 0 || parent.height <= 0 || frame.height <= 0) return
            if (!glassEditing && (!bar.isShown || !frame.isShown)) return
            val params = view.layoutParams ?: return
            if (appliedHeight != null && params.height != appliedHeight) {
                nativeHeight = params.height
                appliedHeight = null
            }
            parent.getLocationInWindow(position)
            val parentTop = position[1]
            val parentBottom = parentTop + parent.height - parent.paddingBottom
            val boundary = if (glassEditing) parentBottom else {
                frame.getLocationInWindow(position)
                minOf(parentBottom, position[1])
            }
            view.getLocationInWindow(position)
            val top = position[1]
            val desired = boundary - top
            if (desired <= 0) return
            val gap = desired - view.height
            val limit = (view.resources.displayMetrics.density * 160f).toInt() +
                if (glassEditing) frame.height else 0
            val overflow = if (glassEditing) (parentTop - top).coerceAtLeast(0) else 0
            if (overflow > limit || desired > view.rootView.height + overflow) return
            if (glassEditing) alignGrid(boundary, limit)
            if (params.height == desired || appliedHeight == null && gap <= 1) return
            if ((!glassEditing || appliedHeight == null) && gap !in -limit..limit) return
            applying = true
            try {
                val first = appliedHeight == null
                if (first) nativeHeight = params.height
                appliedHeight = desired
                params.height = desired
                Hooks.internalViewMutation { view.layoutParams = params }
                view.requestLayout()
                if (first || SystemClock.uptimeMillis() >= settledAt) {
                    LogUtil.info("历史管理底部留白修正 | glass=$glassEditing | top=$top | bottom=$boundary | height=${view.height}->$desired")
                }
            } finally {
                applying = false
            }
        }

        fun close() {
            if (closed) return
            closed = true
            main.removeCallbacks(this)
            val view = panel.get()
            val tree = observer.takeIf { it.isAlive } ?: view?.viewTreeObserver
            if (tree?.isAlive == true) {
                tree.removeOnGlobalLayoutListener(this)
                tree.removeOnPreDrawListener(this)
            }
            view?.removeOnAttachStateChangeListener(this)
            restoreGrid()
            val params = view?.layoutParams
            if (params != null && appliedHeight != null && params.height == appliedHeight) {
                params.height = nativeHeight
                runCatching { Hooks.internalViewMutation { view.layoutParams = params } }
            }
            owner.get()?.let { if (active[it] === this) active.remove(it) }
        }
    }

    fun stop() {
        editingPages.clear()
        active.values.toList().forEach { it.close() }
        HistoryEditDelete.hide()
    }

    private fun edited(page: Any, editing: Boolean) {
        val update = Runnable {
            if (editing && Hooks.gMasterOn) {
                editingPages[page] = true
                resumeVisible(page)
            } else release(page, animate = true)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) update.run() else main.post(update)
    }

    fun install(module: MainHook, loader: ClassLoader) {
        if (!supported()) return
        if (Hooks.isOversea74332()) runCatching {
            val fragment = Class.forName(NATIVE, false, loader)
            val enter = fragment.getDeclaredMethod("ph")
            val exit = fragment.getDeclaredMethod("qh")
            require(enter.returnType == Void.TYPE && exit.returnType == Void.TYPE &&
                fragment.getMethod("uh").returnType == View::class.java && fragment.getMethod("vh").returnType == View::class.java)
            installLifecycle(module, fragment)
            for (method in listOf(exit, enter)) {
                module.hook(method).setId("historyViewEdit_${method.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val result = chain.proceed()
                        chain.thisObject?.let { edited(it, method == enter) }
                        result
                    })
            }
            LogUtil.info("国际版原生历史编辑已接入")
        }.onFailure { LogUtil.warn("国际版原生历史编辑未安装: $it") }
        runCatching {
            val fragment = Class.forName(FRAGMENT, false, loader)
            val emitter = Class.forName(FRAGMENT + "\$observeEditState\$1\$a", false, loader)
            val owner = emitter.declaredFields.single { !Modifier.isStatic(it.modifiers) && it.type == fragment }.apply { isAccessible = true }
            val emit = emitter.declaredMethods.single { it.name == "emit" && !Modifier.isStatic(it.modifiers) &&
                it.parameterTypes.map { type -> type.name } == listOf("java.lang.Object", "kotlin.coroutines.Continuation") }
            module.hook(emit).setId("historyEditBottomGap")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val editing = chain.getArg(0) as? Boolean
                    val page = owner.get(chain.thisObject) ?: return@Hooker chain.proceed()
                    val result = chain.proceed()
                    if (editing != null) edited(page, editing)
                    result
                })
            installLifecycle(module, fragment)
            LogUtil.info("历史管理底部间距保护已安装 | ${Hooks.gPkg} / ${Hooks.gTargetVersionCode} 历史编辑页")
        }.onFailure { LogUtil.warn("历史管理底部间距保护未安装: $it") }
    }

    private fun installLifecycle(module: MainHook, fragment: Class<*>) {
        val exits = fragment.declaredMethods.filterTo(mutableListOf()) {
            it.name in setOf("onDestroyView", "onInvisible", "onDetach") && it.parameterCount == 0
        }
        if (exits.none { it.name == "onInvisible" }) {
            fragment.superclass?.declaredMethods?.singleOrNull {
                it.name == "onInvisible" && it.parameterCount == 0 && it.returnType == Void.TYPE
            }?.let { exits.add(it) }
        }
        for (method in exits) {
            module.hook(method).setId("historyEditGapRelease_${fragment.simpleName}_${method.name}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val page = chain.thisObject ?: return@Hooker chain.proceed()
                    if (!fragment.isInstance(page)) return@Hooker chain.proceed()
                    val cleanup = Runnable {
                        val temporary = method.name == "onInvisible"
                        val keepWindow = temporary && Hooks.gMasterOn && glassMode() &&
                            (value(page, "getView") as? View)?.isShown == true
                        if (!keepWindow) release(page, temporary)
                    }
                    if (Looper.myLooper() == Looper.getMainLooper()) cleanup.run() else main.post(cleanup)
                    chain.proceed()
                })
        }
        runCatching {
            val visible = fragment.getDeclaredMethod("onVisible")
            module.hook(visible).setId("historyEditVisibleResume_${fragment.simpleName}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val result = chain.proceed()
                    val page = chain.thisObject
                    if (Looper.myLooper() == Looper.getMainLooper()) resumeVisible(page) else main.post { resumeVisible(page) }
                    result
                })
        }.onFailure { LogUtil.warn("历史编辑可见恢复未安装: $it") }
    }
}
