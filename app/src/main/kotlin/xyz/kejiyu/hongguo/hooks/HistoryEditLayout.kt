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
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object HistoryEditLayout {
    private const val FRAGMENT = "com.dragon.read.component.biz.impl.bookshelf.minetab.BookshelfHistoryMineTabKMPFragment"
    private const val MAIN = "com.dragon.read.component.biz.impl.mine.widget.HongguoMineMainLayout"
    private const val FRAME = "com.dragon.read.widget.BottomTabFrameLayout"
    private const val CONTAINER = "com.dragon.read.compose.TreeLifecycleComposeContainer"
    private val active = WeakHashMap<Any, State>()
    private val main = Handler(Looper.getMainLooper())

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
        val bars = fields(fragment).filter { it.type.name == CONTAINER }.mapNotNull { field ->
            runCatching { field.isAccessible = true; field.get(fragment) as? View }.getOrNull()
        }.filter { view ->
            view.parent?.javaClass?.name == FRAME &&
                (view.layoutParams as? FrameLayout.LayoutParams)?.gravity?.and(Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM
        }.distinct()
        val action = bars.singleOrNull() ?: return
        if (panel.rootView !== action.rootView) return
        val previous = active[fragment]
        if (previous?.matches(panel, action) == true) {
            previous.schedule()
            return
        }
        previous?.close()
        State(fragment, panel, action).also { active[fragment] = it; it.attach() }
    }

    private class State(fragment: Any, panel: View, action: View) : ViewTreeObserver.OnGlobalLayoutListener,
        View.OnAttachStateChangeListener, Runnable {
        private val owner = WeakReference(fragment)
        private val panel = WeakReference(panel)
        private val action = WeakReference(action)
        private val observer = panel.viewTreeObserver
        private var nativeHeight = panel.layoutParams.height
        private var appliedHeight: Int? = null
        private val settledAt = SystemClock.uptimeMillis() + 360L
        private var closed = false
        private var applying = false

        fun matches(view: View, bar: View): Boolean = !closed && panel.get() === view && action.get() === bar

        fun attach() {
            observer.addOnGlobalLayoutListener(this)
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
            if (!Hooks.isInsideCurrentActivityDecor(view) || !view.isShown || !bar.isShown || !frame.isShown ||
                view.height <= 0 || parent.height <= 0 || frame.height <= 0) return
            val params = view.layoutParams ?: return
            if (appliedHeight != null && params.height != appliedHeight) {
                nativeHeight = params.height
                appliedHeight = null
            }
            val position = IntArray(2)
            parent.getLocationInWindow(position)
            val parentBottom = position[1] + parent.height - parent.paddingBottom
            frame.getLocationInWindow(position)
            val boundary = minOf(parentBottom, position[1])
            view.getLocationInWindow(position)
            val desired = boundary - position[1]
            val gap = desired - view.height
            val limit = (view.resources.displayMetrics.density * 160f).toInt()
            if (desired <= 0 || desired > view.rootView.height || gap > limit || gap < -limit ||
                appliedHeight == null && gap <= 1 || params.height == desired) return
            applying = true
            try {
                if (appliedHeight == null) nativeHeight = params.height
                appliedHeight = desired
                params.height = desired
                Hooks.internalViewMutation { view.layoutParams = params }
                view.requestLayout()
                LogUtil.info("历史管理底部留白修正 | gap=${gap}px | height=${view.height}->$desired | 不修改删除栏与数据")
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
            if (tree?.isAlive == true) tree.removeOnGlobalLayoutListener(this)
            view?.removeOnAttachStateChangeListener(this)
            val params = view?.layoutParams
            if (params != null && appliedHeight != null && params.height == appliedHeight) {
                params.height = nativeHeight
                runCatching { Hooks.internalViewMutation { view.layoutParams = params } }
            }
            owner.get()?.let { if (active[it] === this) active.remove(it) }
        }
    }

    fun stop() { active.values.toList().forEach { it.close() } }

    fun install(module: MainHook, loader: ClassLoader) {
        if (!supported()) return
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
                    val update = Runnable {
                        runCatching { if (editing == true) start(page) else if (editing == false) active[page]?.close() }
                            .onFailure { LogUtil.warn("历史管理底部间距检查跳过: $it") }
                    }
                    if (Looper.myLooper() == Looper.getMainLooper()) update.run() else main.post(update)
                    result
                })
            for (method in fragment.declaredMethods.filter { it.name in setOf("onDestroyView", "onInvisible", "onDetach") && it.parameterCount == 0 }) {
                module.hook(method).setId("historyEditGapRelease_${method.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val page = chain.thisObject
                        if (Looper.myLooper() == Looper.getMainLooper()) active[page]?.close() else main.post { active[page]?.close() }
                        chain.proceed()
                    })
            }
            LogUtil.info("历史管理底部间距保护已安装 | ${Hooks.gPkg} / ${Hooks.gTargetVersionCode} 历史编辑页 | 不修改删除行为")
        }.onFailure { LogUtil.warn("历史管理底部间距保护未安装: $it") }
    }
}
