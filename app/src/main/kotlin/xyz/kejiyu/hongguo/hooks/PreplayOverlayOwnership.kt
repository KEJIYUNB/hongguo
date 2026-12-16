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

    private fun isPreviewCover(view: View): Boolean =
        view.javaClass == View::class.java && view.tag == "prePlayVideoCoverView"

    fun hasPreview(container: FrameLayout, includeCover: Boolean): Boolean =
        (0 until container.childCount).any { index ->
            val child = container.getChildAt(index)
            isRenderer(child) || includeCover && isPreviewCover(child)
        }

    fun removeTransferred(container: FrameLayout, activeRenderer: View, activePage: View, includeCover: Boolean = false): Int {
        if (!isRenderer(activeRenderer) || !majorityVisible(activeRenderer) || !majorityVisible(activePage) ||
            !container.isAttachedToWindow || !container.isShown || container.rootView !== activePage.rootView ||
            !contains(activePage, activeRenderer) || contains(container, activeRenderer) ||
            contains(activePage, container) || contains(container, activePage)) return 0
        val parent = container.parent as? ViewGroup ?: return 0
        if (!contains(parent, activePage)) return 0
        val children = (0 until container.childCount).map { container.getChildAt(it) }
        val renderers = children.filter(::isRenderer)
        val covers = if (includeCover) children.filter(::isPreviewCover) else emptyList()
        if (renderers.size > 1 || covers.size > 1) return 0
        val stale = renderers + covers
        if (stale.isEmpty() || stale.any { it === activeRenderer || it.parent !== container }) return 0
        for (child in stale) {
            if (child.parent === container) container.removeView(child)
        }
        if (includeCover && container.background is android.graphics.drawable.ColorDrawable &&
            (0 until container.childCount).all { container.getChildAt(it).tag == "prePlayVideoSearchIconView" }) {
            container.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
        return stale.size
    }
}
