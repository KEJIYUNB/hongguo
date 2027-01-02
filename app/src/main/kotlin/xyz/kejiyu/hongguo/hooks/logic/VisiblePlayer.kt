package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Rect
import android.os.Looper
import android.view.View

internal fun Hooks.shortSeriesFragmentSnapshot(): List<Any> = synchronized(gShortSeriesFragments) {
    val result = mutableListOf<Any>()
    val iterator = gShortSeriesFragments.iterator()
    while (iterator.hasNext()) {
        val fragment = iterator.next().get()
        if (fragment == null) iterator.remove() else result.add(fragment)
    }
    result
}

internal fun Hooks.activityFromFragment(fragment: Any?): Activity? {
    if (fragment == null) return null
    return try {
        playbackValue(fragment, "getActivity") as? Activity
    } catch (_: Throwable) { null }
}

internal fun Hooks.shortVideoHolderRoot(holder: Any): View? {
    try {
        val root = playbackValue(holder, "getRootView") as? View
        if (root != null) return root
    } catch (_: Throwable) {}
    return findFieldValue(holder, "itemView") as? View
}

internal fun Hooks.isShortVideoHolderVisible(holder: Any): Boolean {
    val root = shortVideoHolderRoot(holder) ?: return false
    return try {
        if (!root.isShown || root.windowToken == null || root.width <= 0 || root.height <= 0) return false
        val visible = Rect()
        if (!root.getGlobalVisibleRect(visible)) return false
        val visibleArea = visible.width().toLong() * visible.height().toLong()
        val totalArea = root.width.toLong() * root.height.toLong()
        visibleArea * 4L >= totalArea
    } catch (_: Throwable) { false }
}

internal fun Hooks.playbackValue(target: Any, name: String): Any? {
    val methods = playbackMethods.getOrPut(target.javaClass) { java.util.HashMap() }
    val method = synchronized(methods) {
        if (!methods.containsKey(name)) methods[name] = runCatching {
            target.javaClass.getMethod(name).apply { isAccessible = true }
        }.getOrNull()
        methods[name]
    } ?: return null
    return runCatching { method.invoke(target) }.getOrNull()
}

internal fun Hooks.currentShortVideoHolder(): Pair<Any, Int>? {
    var best: Pair<Any, Int>? = null
    var bestArea = 0L
    val rect = Rect()
    for (entry in shortVideoHolderSnapshot()) {
        val view = shortVideoHolderRoot(entry.first) ?: continue
        if (!isInsideCurrentActivityDecor(view) || !view.isShown || view.width <= 0 || view.height <= 0 ||
            !view.getGlobalVisibleRect(rect)) continue
        val area = rect.width().toLong() * rect.height()
        if (area * 2L <= view.width.toLong() * view.height || area < bestArea) continue
        bestArea = area
        best = entry
    }
    return best
}

internal fun Hooks.liveHolderPaused(holder: Any): Boolean? {
    val player = holderPlayers[holder]?.get()
    if (player != null) {
        val engine = PlaybackReflectionCache.engine(player)
        val state = engine?.let { playbackValue(it, "getPlaybackState") as? Int }
        if (state == 1) return false
        if (state == 2) return true
    }
    return when {
        playbackValue(holder, "isVideoPlaying") == true -> false
        playbackValue(holder, "isVideoPaused") == true || playbackValue(holder, "isPaused") == true -> true
        else -> null
    }
}

internal fun Hooks.detectPausedFromShortVideoHolders(): Boolean? {
    val current = currentShortVideoHolder() ?: return null
    return liveHolderPaused(current.first) ?: when (current.second) { 1 -> false; 2 -> true; else -> null }
}

internal fun Hooks.onPlaybackSignal(source: Any?, paused: Boolean, reason: String, holder: Boolean = false) {
    if (Looper.myLooper() != Looper.getMainLooper()) {
        val owner = java.lang.ref.WeakReference(gCurrentActivity)
        val ref = java.lang.ref.WeakReference(source)
        val session = pauseRecovery.session
        mainHandler.post {
            val target = ref.get()
            if (owner.get() === gCurrentActivity && session == pauseRecovery.session && target != null) {
                onPlaybackSignal(target, paused, reason, holder)
            }
        }
        return
    }
    if (gVideoScrolling.keys.any { it.isAttachedToWindow }) return
    val root = when {
        source == null -> null
        holder -> shortVideoHolderRoot(source)
        source is View -> source
        source.javaClass.name == gNames.rightViewAgency -> rightViewAgencyRoot(source)
        else -> playbackValue(source, "getRootView") as? View
    }
    if (root != null && (!root.isAttachedToWindow || !isInsideCurrentActivityDecor(root))) return
    val current = currentShortVideoHolder()
    if (holder && current?.first !== source) return
    val currentRoot = current?.first?.let(::shortVideoHolderRoot)
    val ownsVisiblePage = currentRoot != null && root != null &&
        (isDescendantOf(root, currentRoot) || isDescendantOf(currentRoot, root))
    if (root != null && currentRoot != null && !ownsVisiblePage) return
    val owners = if (root == null && source != null) synchronized(holderPlayers) {
        holderPlayers.entries.filter { it.value.get() === source }.map { it.key }
    } else emptyList()
    val ownsPlayer = current != null && owners.any { it === current.first }
    if (owners.isNotEmpty() && !ownsPlayer) return
    val hasFallback = ownsVisiblePage || ownsPlayer || current == null && root?.isShown == true
    refreshVideoPauseState(reason, paused.takeIf { hasFallback }, current?.first)
    AutoClose.onVideoPlayback(paused)
}

internal fun Hooks.shouldForceShortVideoCleanMask(): Boolean {
    return false
}
