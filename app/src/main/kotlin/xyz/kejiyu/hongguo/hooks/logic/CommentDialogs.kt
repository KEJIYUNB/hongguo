package xyz.kejiyu.hongguo.hooks

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.invokeShowCommentDialog(target: Any, methodName: String, eventName: String = "show_comment_dialog"): Boolean {
    var clazz: Class<*>? = target.javaClass
    var method: java.lang.reflect.Method? = null
    while (clazz != null && method == null) {
        method = try {
            clazz.getDeclaredMethod(methodName, android.os.Bundle::class.java, String::class.java).apply { isAccessible = true }
        } catch (_: Throwable) { null }
        clazz = clazz.superclass
    }
    if (method == null) return false
    method.invoke(target, android.os.Bundle(), eventName)
    return true
}

private fun Hooks.rightControlKindOf(view: View): RightControlKind? {
    synchronized(gKnownRightControlViews) { gKnownRightControlViews[view] }?.let { return it }
    return runCatching { rightKindByKnownId(view) }.getOrNull() ?: rightStructuralKind(view)
}

private fun Hooks.isCommentControlView(view: View): Boolean {
    if (rightBindingKinds[view.javaClass] == RightControlKind.COMMENT) return true
    var owner: Class<*>? = view.javaClass
    var depth = 0
    while (owner != null && depth++ < 8) {
        if (owner.name == (if (isCnPlayerLayout()) "zh5.n" else "cg5.n")) return true
        if (owner.interfaces.any { it.name == (if (isCnPlayerLayout()) "zh5.t" else "cg5.t") }) return true
        owner = runCatching { owner!!.superclass }.getOrNull()
    }
    return false
}

internal fun Hooks.performNativeCommentControlClick(root: View, isCurrent: () -> Boolean): Boolean {
    val candidates = LinkedHashSet<View>()
    fun collect(view: View, depth: Int) {
        if (depth > 16) return
        if (rightControlKindOf(view) == RightControlKind.COMMENT || isCommentControlView(view)) {
            candidates.add(view)
            return
        }
        if (view is ViewGroup) for (index in 0 until view.childCount) collect(view.getChildAt(index), depth + 1)
    }
    collect(root, 0)
    for (view in candidates) {
        if (!isCurrent()) return false
        if (!view.isAttachedToWindow || !isInsideCurrentActivityDecor(view) || !isDescendantOf(view, root)) continue
        fun clickable(node: View, depth: Int): View? {
            if (depth > 4) return null
            if (node.isClickable || node.hasOnClickListeners()) return node
            if (node is ViewGroup) for (index in 0 until node.childCount) {
                clickable(node.getChildAt(index), depth + 1)?.let { return it }
            }
            return null
        }
        val clickTarget = clickable(view, 0) ?: continue
        try {
            val clicked = clickTarget.performClick()
            LogUtil.info("双击评论当前页控件点击 | class=${clickTarget.javaClass.name} | clicked=$clicked")
            if (clicked) return true
        } catch (error: Throwable) {
            LogUtil.warn("双击评论当前页点击失败: ${error.javaClass.simpleName}: ${error.message}")
            return false
        }
    }
    return false
}

internal fun Hooks.syncCommentDialogState(helper: Any) {
    val dialog = findFieldValue(helper, "commentDialog") as? android.app.Dialog
    if (dialog?.isShowing == true) {
        gActiveCommentDialog = java.lang.ref.WeakReference(dialog)
        if (!gCommentDialogShowing) markCommentDialogActive(true)
    } else if (gCommentDialogShowing && gActiveCommentDialog?.get()?.isShowing != true) {
        gActiveCommentDialog = null
        markCommentDialogActive(false)
    }
}

internal fun Hooks.refreshCommentDialogState() {
    if (!gCommentDialogShowing) return
    val dialog = gActiveCommentDialog?.get()
    if (dialog?.isShowing != true) {
        gActiveCommentDialog = null
        markCommentDialogActive(false)
    }
}

internal fun Hooks.findAgencyInObjectGraph(source: Any?, targetClassName: String, maxDepth: Int = 5): Any? {
    if (source == null || targetClassName.isBlank()) return null
    val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
    fun walk(value: Any?, depth: Int): Any? {
        if (value == null || depth > maxDepth || value is String || value is Number || value is Boolean || value is Enum<*>) return null
        if (!seen.add(value)) return null
        if (value.javaClass.name == targetClassName) return value
        var owner: Class<*>? = value.javaClass
        var ownerDepth = 0
        while (owner != null && owner != Any::class.java && ownerDepth++ < 8) {
            val fields = runCatching { owner.declaredFields.toList() }.getOrDefault(emptyList())
            for (field in fields) {
                if (java.lang.reflect.Modifier.isStatic(field.modifiers) || field.type.isPrimitive) continue
                if (field.type.name.startsWith("android.") || field.type.name.startsWith("java.") ||
                    field.type.name.startsWith("kotlin.") || field.type.name.startsWith("androidx.")) continue
                val child = runCatching {
                    field.isAccessible = true
                    field.get(value)
                }.getOrNull() ?: continue
                val found = walk(child, depth + 1)
                if (found != null) return found
            }
            owner = runCatching { owner!!.superclass }.getOrNull()
        }
        return null
    }
    return walk(source, 0)
}

internal fun Hooks.currentCommentHolder(): Any? {
    val pages = shortVideoHolderSnapshot().mapNotNull { (holder, _) ->
        val root = shortVideoHolderRoot(holder) ?: return@mapNotNull null
        val rect = Rect()
        if (!root.isAttachedToWindow || !root.isShown || !isInsideCurrentActivityDecor(root) ||
            root.width <= 0 || root.height <= 0 || !root.getGlobalVisibleRect(rect)) return@mapNotNull null
        CommentPage(holder, rect.width().toLong() * rect.height(), root.width.toLong() * root.height)
    }
    return CommentTargetPolicy.currentPage(pages) ?: currentShortVideoHolder()?.first
}

internal fun Hooks.commentVideoIdentity(holder: Any): CommentVideoIdentity? {
    val data = gNames.fullscreenDataField.takeIf { it.isNotBlank() }?.let { findFieldValue(holder, it) }
    return CommentTargetPolicy.identity(data) ?: CommentTargetPolicy.boundIdentity(holder)
}

internal fun Hooks.commentAgencyMatches(agency: Any, holderRoot: View, expected: CommentVideoIdentity): Boolean {
    val root = rightViewAgencyRoot(agency) ?: return false
    if (!root.isAttachedToWindow || !isInsideCurrentActivityDecor(root) || !isDescendantOf(root, holderRoot)) return false
    val component = findFieldValue(agency, gNames.rightContainerField) ?: return false
    return CommentTargetPolicy.validTarget(expected, CommentTargetPolicy.boundIdentity(agency),
        CommentTargetPolicy.boundIdentity(component))
}
