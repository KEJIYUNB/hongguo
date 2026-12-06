package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.Dialog
import android.view.View
import android.view.ViewGroup
import android.view.View.OnClickListener
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal class FullscreenCommentRequest private constructor(
    private val componentType: Class<*>,
    private val componentBiz: Field,
    private val componentHolder: Field,
    private val componentProvider: Field,
    private val componentButton: Field,
    private val video: Method,
    private val biz: Field,
    private val lookup: Method,
    private val helperType: Class<*>,
    private val helperOwner: Field,
    private val helperBiz: Field,
    private val showing: Method,
    private val dialogField: Field,
    private val selected: Field,
    private val activeType: Class<*>,
    private val activeRoot: Field,
    private val activeHolder: Field,
    private val activeBiz: Field,
    private val activeProvider: Field,
    private val activeButton: Field,
    private val activeView: Method,
    private val click: Method?,
    private val listener: java.lang.reflect.Constructor<*>?,
    private val dependency: Field?,
) {
    internal class Prepared(val helper: Any, val business: Any, val component: Any, val root: View,
        val button: View, val callbackGetter: Method?, val callback: Any?, val invokeCallback: Method?)

    fun prepare(holder: Any, registry: Any, provider: Any, activity: Activity): Prepared? {
        val business = biz.get(registry) ?: return null
        val helper = lookup.invoke(business, helperType) ?: return null
        if (!ownedBy(helper, registry, activity)) return null
        val component = selected.get(helper) ?: return null
        val prepared = if (activeType.isInstance(component)) {
            val root = activeRoot.get(component) as? View ?: return null
            val button = activeButton.get(component)?.let { activeView.invoke(it) as? View } ?: return null
            val getter = button.javaClass.methods.singleOrNull {
                it.name == "getOnClick" && it.parameterCount == 0 && it.returnType.isInterface
            }?.apply { isAccessible = true } ?: return null
            val invoke = getter.returnType.methods.singleOrNull {
                !Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && it.returnType == Any::class.java
            }?.apply { isAccessible = true } ?: return null
            val callback = getter.invoke(button)?.takeIf { getter.returnType.isInstance(it) } ?: return null
            Prepared(helper, business, component, root, button, getter, callback, invoke)
        } else if (componentType.isInstance(component) && component is View) {
            val button = componentButton.get(component) as? View ?: return null
            Prepared(helper, business, component, component, button, null, null, null)
        } else return null
        return prepared.takeIf { current(it, holder, registry, provider, activity) }
    }

    fun ownedBy(helper: Any, registry: Any, activity: Activity): Boolean {
        val business = biz.get(registry) ?: return false
        return helperType.isInstance(helper) && helperOwner.declaringClass.isInstance(helper) &&
            helperOwner.get(helper) === activity && helperBiz.get(helper) === business &&
            lookup.invoke(business, helperType) === helper
    }

    fun current(prepared: Prepared, holder: Any, registry: Any, provider: Any, activity: Activity): Boolean {
        val component = prepared.component
        val button = prepared.button
        val root = Hooks.shortVideoHolderRoot(holder) ?: return false
        if (!ownedBy(prepared.helper, registry, activity) || biz.get(registry) !== prepared.business ||
            selected.get(prepared.helper) !== component || !prepared.root.isAttachedToWindow ||
            !button.isAttachedToWindow || !button.isEnabled || prepared.root.rootView !== activity.window.decorView ||
            !inside(prepared.root, root) || !inside(button, prepared.root)) return false
        val expected = CommentTargetPolicy.boundIdentity(holder) ?: return false
        if (CommentTargetPolicy.identity(video.invoke(provider)) != expected) return false
        if (activeType.isInstance(component)) return activeRoot.get(component) === prepared.root &&
            activeHolder.get(component) === holder && activeBiz.get(component) === prepared.business &&
            activeProvider.get(component) === provider && CommentTargetPolicy.boundIdentity(component) == expected &&
            activeButton.get(component)?.let { activeView.invoke(it) } === button &&
            prepared.callback != null && prepared.callbackGetter?.invoke(button) === prepared.callback
        return componentType.isInstance(component) && componentBiz.get(component) === prepared.business &&
            componentHolder.get(component) === holder && componentProvider.get(component) === provider &&
            componentButton.get(component) === button && (dependency == null || dependency.get(component) != null)
    }

    fun show(prepared: Prepared) {
        if (prepared.callback != null) prepared.invokeCallback!!.invoke(prepared.callback)
        else if (click != null) click.invoke(null, prepared.component, prepared.button)
        else (listener!!.newInstance(prepared.component) as OnClickListener).onClick(prepared.button)
    }

    fun ownsListParameter(helper: Any, parameter: Any): Boolean {
        val dialog = dialogField.get(helper) as? Dialog ?: return false
        fun walk(view: View, depth: Int): Boolean {
            if (depth > 48 || view is android.view.SurfaceView || view is android.view.TextureView) return false
            val getter = view.javaClass.methods.singleOrNull {
                it.name == "getKmpVideoListParam" && it.parameterCount == 0 && it.returnType == parameter.javaClass
            }
            if (getter != null && getter.invoke(view) === parameter) return true
            return view is ViewGroup && (0 until view.childCount).any { walk(view.getChildAt(it), depth + 1) }
        }
        return dialog.window?.decorView?.let { walk(it, 0) } == true
    }

    fun isShowing(helper: Any): Boolean = showing.invoke(helper) == true

    fun isShowing(prepared: Prepared): Boolean = isShowing(prepared.helper)

    companion object {
        private const val HELPER = "com.dragon.read.component.shortvideo.impl.rightview.comment.ICommentDialogHelperApi"
        private const val IMPLEMENTATION = "com.dragon.read.component.shortvideo.impl.rightview.comment.CommentDialogHelper"

        private fun inside(view: View, root: View): Boolean {
            var current: View? = view
            repeat(64) {
                val node = current ?: return false
                if (node === root) return true
                current = node.parent as? View
            }
            return false
        }

        private fun field(type: Class<*>, name: String): Field = generateSequence(type) { it.superclass }
            .mapNotNull { owner -> runCatching { owner.getDeclaredField(name) }.getOrNull() }.first()
            .apply { require(!Modifier.isStatic(modifiers)); isAccessible = true }

        fun resolve(holder: Class<*>, registry: Class<*>, provider: Class<*>, cn: Boolean): FullscreenCommentRequest {
            val loader = holder.classLoader
            val helper = Class.forName(HELPER, false, loader)
            val implementation = Class.forName(IMPLEMENTATION, false, loader)
            val business = field(registry, "a")
            require(business.type.name == if (cn) "ft4.b" else "hk4.b")
            val lookup = business.type.getMethod(if (cn) "r" else "p", Class::class.java)
            val helperOwner = field(implementation, "activity").apply { require(type == Activity::class.java) }
            val helperBiz = field(implementation, "bizContext").apply { require(type == business.type) }
            val showing = helper.getMethod("isCommentDialogShowing").apply { require(returnType == Boolean::class.javaPrimitiveType) }
            val dialogField = field(implementation, "commentDialog").apply { require(type == Dialog::class.java) }
            val selected = field(implementation, "curRightView")
            val active = Class.forName("com.dragon.read.component.shortvideo.impl.rightview.ShortSeriesRightView", false, loader)
            require(selected.type.isAssignableFrom(active))
            val activeRoot = field(active, "c").apply { require(View::class.java.isAssignableFrom(type)) }
            val activeHolder = field(active, "e").apply { require(type.isAssignableFrom(holder)) }
            val activeBiz = field(active, "f").apply { require(type == business.type) }
            val activeProvider = field(active, "w").apply { require(type == provider) }
            val activeButton = field(active, "n").apply {
                require(type.name == "com.dragon.read.component.shortvideo.ssbiz.rightinteraction.comment.ui.a")
            }
            val activeView = activeButton.type.getMethod("asView").apply { require(View::class.java.isAssignableFrom(returnType)) }
            val component = Class.forName(if (cn) "s35.f" else "com.dragon.read.component.shortvideo.impl.fullscreen.m", false, loader)
            require(android.widget.FrameLayout::class.java.isAssignableFrom(component))
            val componentBiz = field(component, if (cn) "a" else "d").apply { require(type == business.type) }
            val componentHolder = field(component, "b").apply { require(type.isAssignableFrom(holder)) }
            val componentProvider = field(component, if (cn) "e" else "C").apply { require(type == provider) }
            val componentButton = field(component, if (cn) "d" else "B").apply { require(View::class.java.isAssignableFrom(type)) }
            val video = provider.getMethod("getVideoData").apply { require(returnType.name == CommentTargetPolicy.DATA_CLASS) }
            val click = if (cn) component.getDeclaredMethod("i", component, View::class.java).apply {
                require(Modifier.isStatic(modifiers) && returnType == Void.TYPE); isAccessible = true
            } else null
            val listener = if (cn) null else Class.forName("cu4.q2", false, loader).apply {
                require(OnClickListener::class.java.isAssignableFrom(this))
            }.getDeclaredConstructor(component).apply { isAccessible = true }
            val dependency = if (cn) null else field(component, "f").apply { require(type.name == "cu4.n1") }
            return FullscreenCommentRequest(component, componentBiz, componentHolder, componentProvider, componentButton,
                video, business, lookup, helper, helperOwner, helperBiz, showing, dialogField, selected, active,
                activeRoot, activeHolder, activeBiz, activeProvider, activeButton, activeView,
                click, listener, dependency)
        }
    }
}
