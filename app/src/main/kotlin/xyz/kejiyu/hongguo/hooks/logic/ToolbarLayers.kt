package xyz.kejiyu.hongguo.hooks

import android.os.Looper
import android.view.View
import java.lang.reflect.Method
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.videoToolbarLayerSnapshot(): List<Any> = synchronized(gVideoToolbarLayers) {
    val result = mutableListOf<Any>()
    val iterator = gVideoToolbarLayers.iterator()
    while (iterator.hasNext()) {
        val layer = iterator.next().get()
        if (layer == null) iterator.remove() else result.add(layer)
    }
    result
}

internal fun Hooks.registerToolbarBaseLayer(layer: Any?) {
    if (layer == null) return
    synchronized(gToolbarBaseLayers) {
        gToolbarBaseLayers.removeAll { it.get() == null }
        val old = gToolbarBaseLayers.firstOrNull { it.get() === layer }
        if (old != null) gToolbarBaseLayers.remove(old)
        gToolbarBaseLayers.add(java.lang.ref.WeakReference(layer))
    }
}

internal fun Hooks.toolbarBaseLayerSnapshot(): List<Any> = synchronized(gToolbarBaseLayers) {
    val out = mutableListOf<Any>()
    val it = gToolbarBaseLayers.iterator()
    while (it.hasNext()) {
        val v = it.next().get()
        if (v == null) it.remove() else out.add(v)
    }
    out
}

internal fun Hooks.setToolbarBaseVisible(visible: Boolean) {
    for (layer in toolbarBaseLayerSnapshot()) {
        try {
            var type: Class<*>? = layer.javaClass
            var method: java.lang.reflect.Method? = null
            while (type != null && method == null) {
                method = try { type.getDeclaredMethod(gNames.toolbarShowMethod, Boolean::class.java) } catch (_: Throwable) { null }
                type = type.superclass
            }
            method?.apply { isAccessible = true }?.invoke(layer, visible)
        } catch (_: Throwable) {}
    }
}

internal fun Hooks.setOneVideoToolbarVisible(layer: Any, visible: Boolean) {
    try {
        when (layer.javaClass.name) {
            "com.dragon.read.pages.video.layers.toolbarlayer.ToolbarLayerFixed" ->
                layer.javaClass.getDeclaredMethod(gNames.fixedToolbarShowMethod, Boolean::class.java).apply { isAccessible = true }.invoke(layer, visible)
            "com.dragon.read.pages.video.customizelayers.CustomizeToolbarLayer" ->
                layer.javaClass.getDeclaredMethod(gNames.customizeToolbarShowMethod, Boolean::class.java).apply { isAccessible = true }.invoke(layer, visible)
        }
    } catch (e: Throwable) {
        LogUtil.warn("set video toolbar visible=$visible failed: ${layer.javaClass.name}: $e")
    }
}

internal fun Hooks.setVideoToolbarsVisible(visible: Boolean) {
    val apply = Runnable {
        for (layer in videoToolbarLayerSnapshot()) {
            setOneVideoToolbarVisible(layer, visible)

            if (visible && layer.javaClass.name == "com.dragon.read.pages.video.customizelayers.CustomizeToolbarLayer") {
                try {
                    layer.javaClass.getDeclaredMethod(
                        gNames.customizeToolbarApplyMethod,
                        Boolean::class.java,
                        Boolean::class.java,
                        Boolean::class.java,
                    ).apply { isAccessible = true }.invoke(layer, true, false, false)
                } catch (_: Throwable) {}
            }
        }
        setToolbarBaseVisible(visible)
    }
    if (Looper.myLooper() == Looper.getMainLooper()) apply.run() else mainHandler.post(apply)
}

internal fun Hooks.detectPausedFromVideoLayers(): Boolean? {
    val current = currentShortVideoHolder()?.first?.let { shortVideoHolderRoot(it) }
    for (layer in videoToolbarLayerSnapshot().asReversed()) {
        val root = playbackValue(layer, "getRootView") as? View ?: continue
        if (!isInsideCurrentActivityDecor(root) || !root.isShown) continue
        if (current != null && !isDescendantOf(root, current) && !isDescendantOf(current, root)) continue
        val inquirer = playbackValue(layer, "getVideoStateInquirer") ?: continue
        if (playbackValue(inquirer, "isPlaying") == true) return false
        if (playbackValue(inquirer, "isPaused") == true) return true
    }
    return null
}
internal fun Hooks.updateVideoPausedFromInquirer(inquirer: Any?, reason: String, fallback: Boolean? = null): Boolean {
    val paused = if (inquirer == null) null else when {
        playbackValue(inquirer, "isPlaying") == true -> false
        playbackValue(inquirer, "isPaused") == true -> true
        else -> null
    }
    refreshVideoPauseState(reason, paused ?: fallback)
    return paused != null || fallback != null
}
