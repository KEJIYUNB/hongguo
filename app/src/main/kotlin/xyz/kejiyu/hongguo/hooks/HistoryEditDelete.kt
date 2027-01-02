package xyz.kejiyu.hongguo.hooks

import android.app.Dialog
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import java.lang.ref.WeakReference
import java.lang.reflect.Proxy
import xyz.kejiyu.hongguo.LogUtil

internal object HistoryEditDelete {
    private const val CONFIRM = "com.dragon.read.widget.ConfirmDialogBuilder"
    private const val LISTENER = "com.dragon.read.widget.ConfirmDialogBuilder\$ActionListener"
    private var current: Session? = null
    private var dock: WeakReference<HistoryTrashView>? = null

    private enum class Binding(val getter: String, val flow: String, val selected: String, val delete: String) {
        CN("Qi", "F", "Y1", "L2"),
        OVERSEA("Zg", "E", "B2", "l2")
    }

    private abstract class Session(fragment: Any, content: View) {
        val owner = WeakReference(fragment)
        val page = WeakReference(content)
        abstract fun count(): Int
        abstract fun request()
    }

    private class NativeSession(fragment: Any, content: View, count: TextView, button: View) : Session(fragment, content) {
        val label = WeakReference(count)
        val action = WeakReference(button)
        private var lastText = ""
        private var lastCount = 0

        override fun count(): Int {
            val content = page.get() ?: return 0
            val title = label.get() ?: return 0
            val delete = action.get() ?: return 0
            if (!title.isShown || title.rootView !== content.rootView || delete.rootView !== content.rootView ||
                !delete.isAttachedToWindow || delete.visibility != View.VISIBLE || !delete.isEnabled ||
                !delete.isClickable || !delete.hasOnClickListeners()) return 0
            if (!lastText.contentEquals(title.text)) {
                lastText = title.text.toString()
                lastCount = digits.find(lastText)?.value?.toIntOrNull() ?: 0
            }
            return lastCount
        }

        override fun request() {
            val content = page.get() ?: return
            if (current === this && eligible(content) && count() > 0) action.get()?.performClick()
        }
    }

    private val digits = Regex("[0-9]+")

    private class ModelSession(fragment: Any, content: View, model: Any, binding: Binding) : Session(fragment, content) {
        val vm = WeakReference(model)
        private val flow = model.javaClass.getDeclaredField(binding.flow).apply { isAccessible = true }
        private val value = flow.type.getMethod("getValue").apply { isAccessible = true }
        private val stateType = state().javaClass
        private val editing = stateType.getDeclaredField("a").apply { isAccessible = true }
        private var dialog: WeakReference<Dialog>? = null
        private val keys = stateType.getDeclaredField("b").apply { isAccessible = true }
        private val busy = stateType.getDeclaredField("c").apply { isAccessible = true }
        private val selected = model.javaClass.getMethod(binding.selected).also {
            require(List::class.java.isAssignableFrom(it.returnType))
        }
        private val delete = model.javaClass.getMethod(binding.delete).also { require(it.returnType == Void.TYPE) }

        private fun state(): Any = checkNotNull(value.invoke(flow.get(checkNotNull(vm.get()))))

        override fun count(): Int {
            val edit = state()
            return if (!editing.getBoolean(edit) || busy.getBoolean(edit)) 0 else (keys.get(edit) as Set<*>).size
        }

        override fun request() {
            val model = vm.get() ?: return
            val view = page.get() ?: return
            if (current !== this || dialog?.get()?.isShowing == true || !eligible(view) || count() == 0) return
            val items = (selected.invoke(model) as Collection<*>).toList()
            if (items.isEmpty()) return
            val shown = confirm(view, model) {
                if (current === this && eligible(view) && count() > 0 && selected.invoke(model) == items) {
                    delete.invoke(model)
                }
            }
            dialog = WeakReference(shown)
        }
    }

    private fun eligible(view: View) = Hooks.gMasterOn && LiquidGlassBar.enabled && LiquidGlassBar.supported() &&
        view.isShown && Hooks.isInsideCurrentActivityDecor(view)

    fun showNative(owner: Any, page: View, label: TextView, button: View) {
        val previous = current as? NativeSession
        if (previous?.owner?.get() === owner && previous.page.get() === page &&
            previous.label.get() === label && previous.action.get() === button) return
        hide()
        current = NativeSession(owner, page, label, button)
        page.invalidate()
    }

    fun show(owner: Any) {
        if (!Hooks.gMasterOn || !LiquidGlassBar.supported()) return
        runCatching {
            val view = owner.javaClass.getMethod("getView").invoke(owner) as? View ?: return
            val binding = if (Hooks.isOversea74332()) Binding.OVERSEA else Binding.CN
            val model = owner.javaClass.getMethod(binding.getter).invoke(owner) ?: return
            val previous = current as? ModelSession
            if (previous?.owner?.get() === owner && previous.page.get() === view && previous.vm.get() === model) return
            hide()
            current = ModelSession(owner, view, model, binding)
            view.invalidate()
        }.onFailure { LogUtil.warn("历史选择状态绑定失败: $it") }
    }

    fun hide(owner: Any? = null, animate: Boolean = false) {
        if (owner != null && current?.owner?.get() !== owner) return
        current = null
        val button = dock?.get() ?: return
        if (animate && button.isShown) button.present(0) else button.dispose()
    }

    fun detach(glass: LiquidGlassView) {
        dock?.get()?.takeIf { it.glass === glass }?.dispose()
    }

    fun sync(glass: LiquidGlassView) {
        val session = current ?: return
        val page = session.page.get() ?: return hide()
        if (!page.isAttachedToWindow) return hide()
        if (glass.rootView !== page.rootView) return
        val parent = glass.parent as? FrameLayout ?: return
        val previous = dock?.get()
        if (previous != null && previous.glass !== glass) previous.dispose()
        if (!eligible(page) || !glass.isShown || glass.alpha <= 0f || glass.tabs().isEmpty() ||
            glass.width <= 2 * glass.layoutOverflowPx || PlayerLayoutEditor.isOpen) {
            detach(glass)
            return
        }
        runCatching {
            val count = session.count()
            var button = dock?.get()?.takeIf { it.parent === parent && it.glass === glass }
            if (button == null) {
                if (count == 0) return
                button = HistoryTrashView(glass) {
                    runCatching { session.request() }.onFailure { LogUtil.warn("历史删除确认失败: $it") }
                }
                dock = WeakReference(button)
                parent.addView(button, FrameLayout.LayoutParams(button.side, button.side))
            }
            button.present(count)
        }.onFailure {
            hide()
            LogUtil.warn("历史玻璃删除按钮已停止: $it")
        }
    }

    private fun confirm(view: View, vm: Any, onConfirm: () -> Unit): Dialog {
        val context = view.context
        val classLoader = vm.javaClass.classLoader
        val builderClass = Class.forName(CONFIRM, false, classLoader)
        val builder = builderClass.getConstructor(Context::class.java).newInstance(context)
        builderClass.getMethod("setTitle", String::class.java).invoke(builder, "确定删除浏览历史吗？")
        builderClass.getMethod("setConfirmText", String::class.java).invoke(builder, "确认")
        builderClass.getMethod("setNegativeText", String::class.java).invoke(builder, "取消")
        builderClass.getMethod("setCancelable", Boolean::class.javaPrimitiveType).invoke(builder, false)
        builderClass.getMethod("setCancelOutside", Boolean::class.javaPrimitiveType).invoke(builder, false)
        val listenerClass = Class.forName(LISTENER, false, classLoader)
        var handled = false
        val listener = Proxy.newProxyInstance(classLoader, arrayOf(listenerClass)) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.firstOrNull()
                "toString" -> "HistoryDeleteConfirmation"
                else -> {
                    if (!handled && method.name == "onConfirm") {
                        handled = true
                        runCatching { onConfirm() }.onFailure { LogUtil.warn("历史删除确认未完成: $it") }
                    }
                    if (method.name == "onNegative") handled = true
                    null
                }
            }
        }
        builderClass.getMethod("setActionListener", listenerClass).invoke(builder, listener)
        return builderClass.getMethod("show").invoke(builder) as Dialog
    }
}
