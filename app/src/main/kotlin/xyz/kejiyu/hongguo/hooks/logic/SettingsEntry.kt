package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal fun Hooks.handleTopZoneEvent(ev: android.view.MotionEvent?): Boolean {
    if (ev == null) return false
    try {
        when (ev.actionMasked) { 0 -> { val y = ev.rawY; if (y in 0f..TOP_ZONE_HEIGHT.toFloat()) { gTopZoneTracking = true; gTopZoneStartY = y; gTopZoneActive = false } else { gTopZoneTracking = false; gTopZoneActive = false }; return false } }
        if (gTopZoneTracking) { if (!gTopZoneActive && ev.actionMasked == 2) { if (ev.rawY - gTopZoneStartY > 60) gTopZoneActive = true }; if (gTopZoneActive) { if (ev.actionMasked == 1 || ev.actionMasked == 3) { gTopZoneTracking = false; gTopZoneActive = false }; return true }; if (ev.actionMasked == 1 || ev.actionMasked == 3) gTopZoneTracking = false }
    } catch (_: Exception) {}
    return false
}

internal fun Hooks.findNativeSettingsContainer(root: View?): ViewGroup? {
    if (root !is ViewGroup) return null
    var best: ViewGroup? = null
    var bestScore = Int.MIN_VALUE
    fun walk(group: ViewGroup, depth: Int) {
        if (depth > 9) return
        val name = group.javaClass.name
        val isRecycler = name.contains("RecyclerView") || name.contains("ListView")
        val isVerticalLinear = group is LinearLayout && group.orientation == LinearLayout.VERTICAL
        if (!isRecycler && isVerticalLinear && group.childCount in 2..40) {
            var textCount = 0
            var clickableCount = 0
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child is TextView) textCount++
                if (child.isClickable) clickableCount++
                if (child is ViewGroup) {
                    for (j in 0 until child.childCount) if (child.getChildAt(j) is TextView) { textCount++; break }
                }
            }
            val widthOk = group.width <= 0 || group.width >= actWidthPx(group.context) * 0.72f
            val score = textCount * 3 + clickableCount * 2 + group.childCount - depth * 2 + if (widthOk) 8 else 0
            if (textCount >= 2 && score > bestScore) {
                best = group
                bestScore = score
            }
        }
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is ViewGroup && !child.javaClass.name.contains("RecyclerView")) walk(child, depth + 1)
        }
    }
    walk(root, 0)
    return best
}

internal fun Hooks.actWidthPx(ctx: Context): Int = try {
    ctx.resources.displayMetrics.widthPixels
} catch (_: Throwable) { 1080 }

internal fun Hooks.setFieldValue(instance: Any, fieldName: String, value: Any?): Boolean {
    var clazz: Class<*>? = instance.javaClass
    while (clazz != null) {
        try {
            clazz.getDeclaredField(fieldName).apply { isAccessible = true }.set(instance, value)
            return true
        } catch (_: Throwable) {}
        clazz = clazz.superclass
    }
    return false
}

internal fun Hooks.callNoArgMethod(instance: Any, methodName: String): Any? {
    var clazz: Class<*>? = instance.javaClass
    while (clazz != null) {
        try {
            val method = clazz.declaredMethods.firstOrNull { it.name == methodName && it.parameterCount == 0 }
            if (method != null) {
                method.isAccessible = true
                return method.invoke(instance)
            }
        } catch (_: Throwable) {}
        clazz = clazz.superclass
    }
    return null
}

internal fun Hooks.markRootEntry(activity: Activity, ready: Boolean) {
    val previous = if (ready) nativeSettingsOwners.put(activity, true) else nativeSettingsOwners.remove(activity)
    if (ready && previous == true) return
    mainHandler.post {
        if (activity.isDestroyed || activity.isFinishing || ready != nativeSettingsOwners.containsKey(activity)) return@post
        val wrapper = activity.window.decorView.findViewWithTag<LinearLayout>(gKejiyuSettingsWrapperTag)
        if (wrapper != null && wrapper.findViewWithTag<View>(gKejiyuBtnTag) != null) {
            for (i in 1 until wrapper.childCount) wrapper.getChildAt(i).visibility = if (ready) View.GONE else View.VISIBLE
        } else if (!ready) injectSettingsButton(activity)
        if (ready) LogUtil.info("原生设置首页入口已加入 Compose 列表")
    }
}

internal fun Hooks.installRootSettingsEntry(module: MainHook, loader: ClassLoader) {
    runCatching { SettingsRowDiscovery.install(module, loader) }
        .onFailure { LogUtil.warn("未识别设置首页列表接口，使用备用入口: ${it.javaClass.simpleName}") }
}

internal fun Hooks.nativeSettingsSpec(): NativeSettingsSpec {
    if (gPkg != TargetNames.CN_PACKAGE && gPkg != TargetNames.OVERSEA_PACKAGE) {
        throw IllegalStateException("Unsupported settings package: $gPkg")
    }
    return NativeSettingsSpec(
        listMethods = emptySet(),
        itemClass = "",
        clickClass = "",
        checkedClass = null,
        style = "native-arrow",
        callbackClass = "",
        callbackMethod = "",
    )
}
