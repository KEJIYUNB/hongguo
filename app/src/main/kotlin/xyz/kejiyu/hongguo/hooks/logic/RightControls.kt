package xyz.kejiyu.hongguo.hooks

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.rightControlEnabled(kind: RightControlKind): Boolean = when (kind) {
    RightControlKind.AUTHOR -> gRightAuthorOn
    RightControlKind.LIKE -> gRightLikeOn
    RightControlKind.COMMENT -> gRightCommentOn
    RightControlKind.FAVORITE -> gRightFavoriteOn
    RightControlKind.SHARE -> gRightShareOn
    RightControlKind.RELATED -> gRightRelatedOn
}

internal fun Hooks.anyRightControlEnabled(): Boolean {
    return gRightAuthorOn || gRightLikeOn || gRightCommentOn || gRightFavoriteOn || gRightShareOn || gRightRelatedOn
}

internal fun Hooks.rightControlHidingActive(): Boolean {
    return gMasterOn && anyRightControlEnabled() && !(pauseRestoreActive())
}

internal fun Hooks.nativeRightViewRoot(component: Any): View? {
    if (component.javaClass.name != SHORT_SERIES_RIGHT_VIEW) return null
    val field = rightViewRootFields.getOrPut(component.javaClass) {
        component.javaClass.declaredFields.filter {
            !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == FrameLayout::class.java
        }.onEach { it.isAccessible = true }
    }.singleOrNull() ?: return null
    return field.get(component) as? FrameLayout
}

internal fun Hooks.isRightContainer(v: View?): Boolean {
    if (v !is ViewGroup) return false
    if (synchronized(gKnownRightRoots) { gKnownRightRoots.containsKey(v) }) return true
    val className = try { v.javaClass.name } catch (_: Throwable) { "" }
    if (className == "com.dragon.read.component.shortvideo.impl.rightview.LimitHeightByChildrenConstraintLayout") return true
    if (className == "com.dragon.read.component.shortvideo.impl.rightview.c") return true
    return try { v.id > 0 && gRightContainerIdSet.contains(v.id) } catch (_: Throwable) { false }
}

private val nativeActionSlots = setOf("ckg", "frw", "i8k", "fid", "hga", "gdl")

internal fun Hooks.rightKindByKnownId(v: View): RightControlKind? {
    val id = viewEntryName(v)
    if (isCnPlayerLayout() && v is ViewGroup && id in nativeActionSlots) {
        val parent = v.parent as? View
        val inStack = parent?.javaClass?.name == "com.dragon.read.component.shortvideo.impl.rightview.LimitHeightByChildrenConstraintLayout" ||
            parent is LinearLayout && viewEntryName(parent) == "g8h"
        when (id) {
            "ckg" -> if (inStack) return RightControlKind.COMMENT
            "frw" -> if (inStack) return RightControlKind.LIKE
            "i8k" -> if (inStack) return RightControlKind.SHARE
            "fid" -> if (viewEntryName(parent) == "i_e") return RightControlKind.FAVORITE
            "hga", "gdl" -> if (viewEntryName(parent) == "hgb") return RightControlKind.RELATED
        }
    }
    val legacyId = if (isCnPlayerLayout()) when (id) {
        "fn4" -> "fnc"; "fls" -> "fm1"; "cgt" -> "cgs"; "cgn" -> "cgm"
        "fdb" -> "fdk"; "fc0" -> "fc9"; "i3c" -> "i25"; "i1n" -> "i0f"
        "hb6" -> "ha1"; "g9c" -> "g9h"; "hb7" -> "ha2"; "h_m" -> "h9l"; "g80" -> "g85"
        else -> id
    } else id
    return when (legacyId) {
        "fnc", "fm1", "like_btn" -> RightControlKind.LIKE
        "cgs", "cgm", "comment_btn" -> RightControlKind.COMMENT
        "fdk", "fc9", "short_series_follow_container", "layout_follow" -> RightControlKind.FAVORITE
        "i25", "i0f", "share_btn" -> RightControlKind.SHARE
        "ha1", "g9h", "ha2", "h9l", "g85", "relate_works_entrance", "more_adaptation_entrance",
        "relate_works_entrance_container" -> RightControlKind.RELATED
        else -> null
    }
}

internal fun Hooks.rightKindFromSemantic(value: String): RightControlKind? {
    val text = value.lowercase(java.util.Locale.ROOT)
    return when {
        text.contains("relateworks") || text.contains("relatedworks") || text.contains("related_work") ||
            text.contains("相关作品") || text.contains("相关推荐") -> RightControlKind.RELATED
        text.contains("seriesshare") || text.contains("shareview") || text.contains("share_button") ||
            text.contains("share_layout") || text.contains("分享") || text.contains("转发") -> RightControlKind.SHARE
        text.contains("seriescomment") || text.contains("commentview") || text.contains("comment_button") ||
            text.contains("comment_layout") || text.contains("评论") -> RightControlKind.COMMENT
        text.contains("seriesfollowbutton") || text.contains("collectview") || text.contains("collectionview") ||
            text.contains("favoriteview") || text.contains("favouriteview") || text.contains("bookmark") ||
            text.contains("collect_button") || text.contains("favorite_button") || text.contains("收藏") ||
            text.contains("追剧") -> RightControlKind.FAVORITE
        text.contains("seriesdigg") || text.contains("diggview") || text.contains("likeview") ||
            text.contains("like_button") || text.contains("digg_button") || text.contains("点赞") ||
            text.contains("喜欢") -> RightControlKind.LIKE
        text.contains("avatarcompose") || text.contains("avatarview") || text.contains("pugcsubscribe") ||
            text.contains("followupdate") || text.contains("authorview") || text.contains("avatar_layout") ||
            text.contains("头像") || text.contains("关注") -> RightControlKind.AUTHOR
        else -> null
    }
}

internal fun Hooks.rightKindByClassName(clazz: Class<*>): RightControlKind? {
    rightBindingKinds[clazz]?.let { return it }
    if (rightKindClassCache.containsKey(clazz)) return rightKindClassCache[clazz]
    val name = clazz.name.lowercase(java.util.Locale.ROOT)
    val kind = when {
        name.contains("collect.ui") || name.contains(".ssbiz.collect.") -> RightControlKind.FAVORITE
        name.contains(".ssbiz.like.ui") -> RightControlKind.LIKE
        name.contains("relateworksentranceview") -> RightControlKind.RELATED
        clazz.name == "com.dragon.read.component.shortvideo.impl.rightview.PugcSubscribeView" ||
            clazz.name == "com.dragon.read.component.shortvideo.impl.rightview.SeriesFollowUpdateView" ||
            clazz.name == "com.dragon.read.compose.AvatarComposeComponent" -> RightControlKind.AUTHOR
        name.contains("seriesfollowview") -> RightControlKind.FAVORITE
        clazz.name == "com.dragon.read.component.shortvideo.impl.rightview.b" -> RightControlKind.COMMENT
        clazz.name == "com.dragon.read.component.shortvideo.impl.rightview.c" -> RightControlKind.SHARE
        clazz.name == "com.dragon.read.component.shortvideo.impl.rightview.SeriesDiggView" -> RightControlKind.LIKE
        clazz.name == "com.dragon.read.component.shortvideo.impl.rightview.SeriesCommentView" -> RightControlKind.COMMENT
        clazz.name == "com.dragon.read.component.shortvideo.impl.rightview.SeriesShareView" -> RightControlKind.SHARE
        clazz.name == "com.dragon.read.component.shortvideo.impl.rightview.SeriesFollowButton" -> RightControlKind.FAVORITE
        else -> null
    }
    rightKindClassCache[clazz] = kind
    return kind
}

internal fun Hooks.rightStructuralKind(view: View): RightControlKind? =
    rightKindByClassName(view.javaClass) ?: rightKindByKnownId(view)
        ?: (view as? android.widget.ImageView)?.takeIf {
            val id = viewEntryName(it)
            id == "iv_pugc_follow_status" || isCnPlayerLayout() && id == CnHost.AUTHOR_STATUS
        }
            ?.let { RightControlKind.AUTHOR }
        ?: rightKindFromSemantic(view.javaClass.name + " " + viewEntryName(view))?.takeUnless { it == RightControlKind.AUTHOR }

internal fun Hooks.rightKindForView(v: View, extraType: String = ""): RightControlKind? {
    if (isRightContainer(v) || v is android.view.ViewStub) return null
    rightStructuralKind(v)?.let { return it }
    rightKindFromSemantic(extraType)?.let { return it }
    val ownText = if (v is TextView) v.text?.toString().orEmpty() else ""
    val ownDescription = v.contentDescription?.toString().orEmpty()
    return listOf(ownText, ownDescription).mapNotNull(::rightKindFromSemantic).distinct().singleOrNull()
}

internal fun Hooks.isIndependentRightControl(view: View, kind: RightControlKind): Boolean {
    if (isRightContainer(view) || view is android.view.ViewStub || isVideoRenderNode(view)) return false
    if (kind == RightControlKind.AUTHOR && rightStructuralKind(view) != kind) return false
    var visited = 0
    fun containsOther(node: View, depth: Int): Boolean {
        if (++visited > 512 || depth > 16) return true
        if (node !== view) {
            if (isRightContainer(node)) return true
            val other = rightStructuralKind(node)
            if (other != null && other != kind) return true
        }
        if (node is ViewGroup) {
            for (index in 0 until node.childCount) {
                if (containsOther(node.getChildAt(index), depth + 1)) return true
            }
        }
        return false
    }
    return !containsOther(view, 0)
}

internal fun Hooks.isDescendantOf(view: View, root: View): Boolean {
    var node: View? = view
    var depth = 0
    while (node != null && depth++ < 40) {
        if (node === root) return true
        node = node.parent as? View
    }
    return false
}

internal fun Hooks.rightActionContainer(view: View, root: View, kind: RightControlKind): View {
    if (rightStructuralKind(view) == kind) return view
    var node = view.parent as? View
    var depth = 0
    while (node != null && node !== root && depth++ < 3) {
        if (isRightContainer(node)) break
        val parentKind = rightStructuralKind(node)
        if (parentKind != null) {
            return if (parentKind == kind && isIndependentRightControl(node, kind)) node else view
        }
        node = node.parent as? View
    }
    return view
}

internal fun Hooks.registerRightControlView(view: View, root: View, kind: RightControlKind) {
    val target = rightActionContainer(view, root, kind)
    if (target === root || !isDescendantOf(target, root) || !isIndependentRightControl(target, kind)) return
    synchronized(gKnownRightControlViews) {
        val sameKind = gKnownRightControlViews.entries.filter { it.value == kind }.map { it.key }
        if (sameKind.any { isDescendantOf(target, it) }) return
        for (nested in sameKind.filter { isDescendantOf(it, target) }) gKnownRightControlViews.remove(nested)
        gKnownRightControlViews[target] = kind
    }
}

internal fun Hooks.discoverRightControlViews(root: View) {
    synchronized(gKnownRightRoots) { gKnownRightRoots[root] = true }
    val previous = synchronized(gKnownRightControlViews) {
        gKnownRightControlViews.keys.filter { isDescendantOf(it, root) }.also { views ->
            for (view in views) gKnownRightControlViews.remove(view)
        }
    }
    val fields = gRightViewFields.getOrPut(root.javaClass) {
        val result = ArrayList<Field>()
        var owner: Class<*>? = root.javaClass
        while (owner != null && !owner.name.startsWith("android.")) {
            result.addAll(owner.declaredFields.filter { View::class.java.isAssignableFrom(it.type) })
            owner = owner.superclass
        }
        result
    }
    run {
        for (field in fields) {
            if (java.lang.reflect.Modifier.isStatic(field.modifiers)) continue
            try {
                field.isAccessible = true
                val view = field.get(root) as? View ?: continue
                if (!isDescendantOf(view, root)) continue
                val legacyAuthor = root.javaClass.name == "com.dragon.read.component.shortvideo.impl.rightview.c" &&
                    view.javaClass.name == "com.facebook.drawee.view.SimpleDraweeView"
                val kind = if (legacyAuthor) RightControlKind.AUTHOR else rightKindForView(view, field.type.name + " " + field.name) ?: continue
                registerRightControlView(view, root, kind)
            } catch (_: Throwable) {}
        }
    }
    fun walk(view: View, depth: Int) {
        if (depth > 12) return
        val kind = rightKindForView(view)
        if (kind != null && view !== root) registerRightControlView(view, root, kind)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) walk(view.getChildAt(i), depth + 1)
        }
    }
    walk(root, 0)
    for (view in previous) {
        if (!gKnownRightControlViews.containsKey(view)) {
            restoreView(view)
            gUiHiddenTargets.remove(view)
            LogUtil.incr("rightControlInvalidTargetRestored")
        }
    }
}

internal fun Hooks.applyKnownRightControlViews(root: View? = null) {
    val entries = synchronized(gKnownRightControlViews) {
        gKnownRightControlViews.entries.map { Pair(it.key, it.value) }
    }
    for ((view, kind) in entries) {
        if (root != null && !isDescendantOf(view, root)) continue
        val control = opacityControlForRight(kind)
        if (rightControlHidingActive() && rightControlEnabled(kind)) {
            if (applyOpacity(view, control)) continue
            clearOpacity(view, control)
            try {
                if (view.visibility != View.GONE) {
                    rememberViewState(view)
                    setModuleVisibility(view, View.GONE)
                    view.requestLayout()
                    (view.parent as? View)?.requestLayout()
                    LogUtil.incr("rightControlHide${kind.name}")
                }
            } catch (_: Throwable) {}
        } else {
            restoreView(view)
        }
    }
}

internal fun Hooks.applyRightControlRoot(root: View?) {
    if (root == null) return
    if (Looper.myLooper() != Looper.getMainLooper()) {
        enqueueUiRoot(root)
        return
    }
    discoverRightControlViews(root)
    applyKnownRightControlViews(root)
}

internal fun Hooks.scanRightControlRoots(view: View?) {
    if (view == null) return
    if (view !is ViewGroup) return
    val container = isRightContainer(view)
    if (!container && anyRightControlEnabled()) {
        val kind = rightKindByClassName(view.javaClass)
        if ((kind == RightControlKind.LIKE || kind == RightControlKind.FAVORITE) &&
            isVideoEventView(view) && isIndependentRightControl(view, kind)) {
            val parent = view.parent as? View
            if (parent != null) {
                registerRightControlView(view, parent, kind)
                applyKnownRightControlViews(view)
            }
        }
    }
    if (container) {
        applyRightControlRoot(view)
        return
    }
    for (i in 0 until view.childCount) scanRightControlRoots(view.getChildAt(i))
}

internal fun Hooks.refreshRightControlVisibility() {
    gLastRightControlRefreshAt = android.os.SystemClock.uptimeMillis()
    for (agency in rightViewAgencySnapshot()) applyRightControlRoot(rightViewAgencyRoot(agency))
    gCurrentActivity?.window?.decorView?.let { scanRightControlRoots(it) }
    applyKnownRightControlViews()
}

internal fun Hooks.maintainRightControlVisibility() {
    applyKnownRightControlViews()
}
