package xyz.kejiyu.hongguo.hooks

import android.os.Looper
import android.view.View
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.registerShortVideoHolder(holder: Any?, playbackState: Int? = null, player: Any? = null) {
    if (holder == null) return
    if (player != null && player !is Number && player !is Boolean && player !is String) {
        holderPlayers[holder] = java.lang.ref.WeakReference(player)
        if (player.javaClass.name == gNames.speedPlayer) gKnownPercentSpeedPlayers[player] = true
    }
    val now = android.os.SystemClock.uptimeMillis()
    synchronized(gShortVideoHolders) {
        gShortVideoHolders.removeAll { it.ref.get() == null }
        val old = gShortVideoHolders.firstOrNull { it.ref.get() === holder }
        if (old != null) {
            gShortVideoHolders.remove(old)
            if (playbackState != null) old.playbackState = playbackState
            old.updatedAt = now
            gShortVideoHolders.add(old)
        } else {
            gShortVideoHolders.add(
                ShortVideoHolderState(
                    java.lang.ref.WeakReference(holder),
                    playbackState ?: 0,
                    now,
                )
            )
        }
    }
    StartupPlaybackBlock.schedule()
    PreplayOverlayRecovery.schedule()
}

internal fun Hooks.shortVideoHolderSnapshot(): List<Pair<Any, Int>> = synchronized(gShortVideoHolders) {
    val result = mutableListOf<Pair<Any, Int>>()
    val iterator = gShortVideoHolders.iterator()
    while (iterator.hasNext()) {
        val item = iterator.next()
        val holder = item.ref.get()
        if (holder == null) iterator.remove() else result.add(Pair(holder, item.playbackState))
    }
    result
}

private val holderFields = java.util.concurrent.ConcurrentHashMap<Class<*>, java.util.concurrent.ConcurrentHashMap<String, java.lang.reflect.Field>>()

internal fun Hooks.findFieldValue(instance: Any, fieldName: String): Any? {
    val fields = holderFields.computeIfAbsent(instance.javaClass) { java.util.concurrent.ConcurrentHashMap() }
    fields[fieldName]?.let { field ->
        try { return field.get(instance) } catch (_: Throwable) { fields.remove(fieldName, field) }
    }
    var clazz: Class<*>? = instance.javaClass
    while (clazz != null) {
        try {
            val field = clazz.getDeclaredField(fieldName).apply { isAccessible = true }
            val value = field.get(instance)
            fields[fieldName] = field
            return value
        } catch (_: Throwable) {}
        clazz = clazz.superclass
    }
    return null
}

internal fun Hooks.registerRightViewAgency(agency: Any?) {
    if (agency == null) return
    synchronized(gRightViewAgencies) {
        val it = gRightViewAgencies.iterator()
        while (it.hasNext()) {
            val current = it.next().get()
            if (current == null || current === agency) it.remove()
        }
        gRightViewAgencies.add(java.lang.ref.WeakReference(agency))
    }
    val root = rightViewAgencyRoot(agency)
    if (Looper.myLooper() == Looper.getMainLooper()) {
        if (root != null) {
            applyRightControlRoot(root)
            guardUiFirstDraw(root)
        }
    } else enqueueUiRoot(root)
}

internal fun Hooks.rememberRightViewAgency(agency: Any?) {
    if (agency == null) return
    val added = synchronized(gRightViewAgencies) {
        if (gRightViewAgencies.any { it.get() === agency }) return
        gRightViewAgencies.removeAll { it.get() == null }
        gRightViewAgencies.add(java.lang.ref.WeakReference(agency))
        true
    }
    if (added) LogUtil.info("评论 Agency 实例捕获 | class=${agency.javaClass.name}")
}

internal fun Hooks.rightViewAgencySnapshot(): List<Any> = synchronized(gRightViewAgencies) {
    val result = mutableListOf<Any>()
    val it = gRightViewAgencies.iterator()
    while (it.hasNext()) {
        val agency = it.next().get()
        if (agency == null) it.remove() else result.add(agency)
    }
    result
}

internal fun Hooks.rightViewAgencyRoot(agency: Any): View? = runCatching {
    val configured = gNames.rightContainerField.takeIf { it.isNotBlank() } ?: return@runCatching null
    val component = findFieldValue(agency, configured) ?: return@runCatching null
    nativeRightViewRoot(component)
}.getOrNull()

internal fun Hooks.isRightViewAgencyVisible(agency: Any): Boolean {
    val rightView = rightViewAgencyRoot(agency) ?: return false
    return try {
        rightView.windowToken != null && rightView.width > 0 && rightView.height > 0
    } catch (_: Throwable) { false }
}

internal fun Hooks.isAgencyInCurrentActivityWindow(agency: Any): Boolean {
    val rightView = rightViewAgencyRoot(agency) ?: return false
    val currentToken = try { gCurrentActivity?.window?.decorView?.windowToken } catch (_: Throwable) { null }

    return try {
        if (currentToken == null) {
            rightView.windowToken != null && rightView.isAttachedToWindow
        } else {
            rightView.windowToken === currentToken && rightView.isAttachedToWindow
        }
    } catch (_: Throwable) { false }
}
