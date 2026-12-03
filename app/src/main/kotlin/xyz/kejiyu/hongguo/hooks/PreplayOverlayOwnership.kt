package xyz.kejiyu.hongguo.hooks

import android.graphics.Rect
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object PreplayOverlayOwnership {
    fun isRenderer(view: View): Boolean = view is SurfaceView || view is TextureView

    fun contains(root: View, child: View): Boolean = generateSequence(child) { it.parent as? View }.any { it === root }

    fun majorityVisible(view: View): Boolean {
        if (!view.isAttachedToWindow || !view.isShown || view.alpha <= 0f || view.width <= 0 || view.height <= 0) return false
        val rect = Rect()
        return view.getGlobalVisibleRect(rect) && rect.width().toLong() * rect.height() * 2L > view.width.toLong() * view.height
    }

    fun startMethod(type: Class<*>): Method? = type.methods.filter {
        val p = it.parameterTypes
        !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) && it.returnType == Void.TYPE &&
            p.size == 6 && p[0].name == "android.app.Activity" && p[1] == FrameLayout::class.java &&
            p[2] == View::class.java && p[3] == Integer.TYPE && !p[4].isPrimitive && !p[5].isPrimitive
    }.singleOrNull()

    fun removeTransferred(container: FrameLayout, activeRenderer: View, activePage: View): Int {
        if (!isRenderer(activeRenderer) || !majorityVisible(activeRenderer) || !majorityVisible(activePage) ||
            !container.isAttachedToWindow || !container.isShown || container.rootView !== activePage.rootView ||
            !contains(activePage, activeRenderer) || contains(container, activeRenderer) ||
            contains(activePage, container) || contains(container, activePage)) return 0
        val parent = container.parent as? ViewGroup ?: return 0
        if (!contains(parent, activePage)) return 0
        val renderers = (0 until container.childCount).map { container.getChildAt(it) }.filter(::isRenderer)
        if (renderers.size != 1) return 0
        val stale = renderers.single()
        if (stale === activeRenderer || stale.parent !== container) return 0
        container.removeView(stale)
        return 1
    }
}
