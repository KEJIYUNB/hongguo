package xyz.kejiyu.hongguo.hooks

import android.os.Looper
import java.lang.reflect.Method
import xyz.kejiyu.hongguo.LogUtil

internal const val SPEED_MIN = 0.1f
internal const val SPEED_MAX = 100f

internal fun roundSpeedValue(value: Float): Float {
    if (!value.isFinite() || value <= 0f) return 0f
    return (kotlin.math.round(value.toDouble() * 100.0) / 100.0).toFloat()
}

internal fun Hooks.normalizeDefaultSpeed(value: Float): Float {
    if (!value.isFinite() || value <= 0f) return 1.0f
    return roundSpeedValue(value.coerceIn(SPEED_MIN, SPEED_MAX))
}

internal fun Hooks.defaultSpeedPercent(): Int = (normalizeDefaultSpeed(gDefaultSpeed) * 100f + 0.5f).toInt()

internal fun formatSpeedValue(value: Float): String {
    if (!value.isFinite() || value <= 0f) return "1.0x"
    val v = roundSpeedValue(value.coerceIn(SPEED_MIN, SPEED_MAX))
    return if (kotlin.math.abs(v - v.toInt().toFloat()) < 0.001f) "${v.toInt()}.0x"
    else ("%.2fx".format(java.util.Locale.US, v)).replace("0x", "x")
}

internal fun Hooks.formatSpeed(value: Float): String = formatSpeedValue(normalizeDefaultSpeed(value))

internal fun parseSpeedInput(text: String?): Float? {
    val raw = text?.trim()?.trimEnd('x', 'X')?.trim()?.replace(',', '.') ?: return null
    val value = raw.toFloatOrNull() ?: return null
    if (!value.isFinite() || value < SPEED_MIN || value > SPEED_MAX) return null
    return roundSpeedValue(value)
}

internal fun Hooks.defaultSpeedSummary(): String = "当前 ${formatSpeed(gDefaultSpeed)}"

internal fun Hooks.saveDefaultSpeedValue(value: Float) {
    resetManualSpeed()
    gDefaultSpeed = normalizeDefaultSpeed(value)
    gPrefs?.edit()?.putFloat(DEFAULT_SPEED_VALUE_PREF, gDefaultSpeed)?.commit()
}

internal fun Hooks.speedMediaKey(controller: Any): String {
    return try {
        val method = gSpeedMediaMethods.getOrPut(controller.javaClass) {
            controller.javaClass.getMethod(gNames.speedControllerMediaKeyMethod)
        }
        method.invoke(controller)?.toString().orEmpty()
    } catch (_: Throwable) { "" }
}

internal fun Hooks.resetManualSpeed() {
    NativeSpeedPolicy.reset()
    clearLongPressSpeedUi()
    synchronized(gManualSpeedControllers) { gManualSpeedControllers.clear() }
}

internal fun Hooks.isManualSpeedActive(): Boolean {
    if (!gManualSpeedPriority && normalizeLongPressSpeed(gLongPressSpeed) <= 0f) return false
    val player = currentShortVideoHolder()?.first?.let { holderPlayers[it]?.get() }
    if (player != null && NativeSpeedPolicy.active(player, nativePlayerMediaKey(player))) return true
    if ((gNativeSpeedScope.get() ?: 0) > 0) return true
    val active = synchronized(gManualSpeedControllers) { gManualSpeedControllers.entries.map { it.key to it.value } }
    var found = false
    for ((controller, key) in active) {
        if (speedMediaKey(controller) != key) gManualSpeedControllers.remove(controller)
        else found = true
    }
    return found
}

internal fun Hooks.withSpeedSource(controller: Any, source: String, action: () -> Any?): Any? {
    if (!gMasterOn || !gDefaultSpeedOn || !speedGestureTracked(source)) return action()
    val manual = source == "LONG_PRESS" || source == "HORIZONTAL_DRAG" || source == "SPEED_LOCK"
    val release = source == "LONG_PRESS_RELEASE" || source == "PLAYER_RESTORE"
    if (!manual && !release) return action()
    if (manual) gManualSpeedControllers[controller] = speedMediaKey(controller)
    val previous = gNativeSpeedScope.get() ?: 0
    gNativeSpeedScope.set(previous + 1)
    return try {
        action()
    } finally {
        gNativeSpeedScope.set(previous)
        if (release) {
            gManualSpeedControllers.remove(controller)
            mainHandler.post { applySpeedToController(controller, "manual-release") }
        }
    }
}

internal fun Hooks.defaultSpeedEnabledNow(): Boolean = gMasterOn && gDefaultSpeedOn && !isManualSpeedActive()

internal fun Hooks.weakPlayerSnapshot(map: MutableMap<Any, Boolean>): List<Any> {
    return try { synchronized(map) { map.keys.toList() } } catch (_: Throwable) { emptyList() }
}

internal fun Hooks.findSpeedMethod(clazz: Class<*>, name: String, vararg parameterTypes: Class<*>): java.lang.reflect.Method? {
    val key = SpeedLookup(clazz, name, parameterTypes.asList())
    speedMethods[key]?.let { return it }
    try {
        return clazz.getMethod(name, *parameterTypes).apply { isAccessible = true; speedMethods[key] = this }
    } catch (_: Throwable) {}

    var current: Class<*>? = clazz
    while (current != null) {
        val type = current
        try {
            return type.getDeclaredMethod(name, *parameterTypes).apply { isAccessible = true; speedMethods[key] = this }
        } catch (_: Throwable) {}
        current = type.superclass
    }
    return null
}

private data class SpeedLookup(val owner: Class<*>, val name: String, val parameters: List<Class<*>>)
private val speedMethods = java.util.concurrent.ConcurrentHashMap<SpeedLookup, java.lang.reflect.Method>()

internal fun Hooks.nativePlayerMediaKey(player: Any): String {
    if (gNames.playerMediaKeyMethod.isBlank()) return ""
    return runCatching { findSpeedMethod(player.javaClass, gNames.playerMediaKeyMethod)?.invoke(player) as? String }.getOrNull().orEmpty()
}

internal fun Hooks.applySpeedToPercentPlayer(player: Any, reason: String): Boolean {
    if (!defaultSpeedEnabledNow() || gManualSpeedPriority && NativeSpeedPolicy.active(player, nativePlayerMediaKey(player))) return false
    val name = gNames.playerSpeedMethod.ifBlank { "setPlaySpeed" }
    val method = findSpeedMethod(player.javaClass, name, Integer.TYPE) ?: return false
    return try {
        NativeSpeedPolicy.apply { method.invoke(player, defaultSpeedPercent()) }
        LogUtil.incr("defaultSpeedImmediatePercent")
        true
    } catch (e: Throwable) {
        LogUtil.debug("默认倍速 percent 应用失败[$reason]: ${e.javaClass.simpleName}: ${e.message}")
        false
    }
}

internal fun Hooks.applySpeedToFloatPlayer(player: Any, reason: String): Boolean {
    if (!defaultSpeedEnabledNow()) return false
    return try {
        val method = player.javaClass.getMethod("setSpeed", java.lang.Float.TYPE)
        method.invoke(player, gDefaultSpeed)
        LogUtil.incr("defaultSpeedImmediateFloat")
        true
    } catch (_: Throwable) {
        try {
            val method = player.javaClass.getDeclaredMethod("setSpeed", java.lang.Float.TYPE).apply { isAccessible = true }
            method.invoke(player, gDefaultSpeed)
            LogUtil.incr("defaultSpeedImmediateFloat")
            true
        } catch (e: Throwable) {
            LogUtil.debug("默认倍速 float 应用失败[$reason]: ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }
}

internal fun Hooks.applySpeedToController(controller: Any, reason: String): Boolean {
    if (!defaultSpeedEnabledNow()) return false
    var applied = false

    val setterNames = arrayOf(gNames.speedControllerSetMethod)
    for (name in setterNames) {
        try {
            val method = findSpeedMethod(
                controller.javaClass,
                name,
                Boolean::class.javaPrimitiveType!!,
                java.lang.Float.TYPE,
                Boolean::class.javaPrimitiveType!!,
            ) ?: continue
            method.invoke(controller, false, gDefaultSpeed, false)
            LogUtil.incr("defaultSpeedImmediateController")
            applied = true
            break
        } catch (e: Throwable) {
            LogUtil.debug("默认倍速 controller.$name 应用失败[$reason]: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    try {
        val uiMethod = findSpeedMethod(
            controller.javaClass,
            gNames.speedControllerUiMethod,
            java.lang.Float.TYPE,
            Boolean::class.javaPrimitiveType!!,
        )
        if (uiMethod != null) {
            uiMethod.invoke(controller, gDefaultSpeed, false)
            LogUtil.incr("defaultSpeedImmediateControllerUi")
            applied = true
        }
    } catch (e: Throwable) {
        LogUtil.debug("默认倍速 controller UI 同步失败[$reason]: ${e.javaClass.simpleName}: ${e.message}")
    }
    return applied
}

internal fun Hooks.applySpeedToLayout(layout: Any, reason: String): Boolean {
    if (!defaultSpeedEnabledNow()) return false
    return try {
        val method = findSpeedMethod(layout.javaClass, gNames.speedLayoutTextMethod, java.lang.Float.TYPE) ?: return false
        method.invoke(layout, gDefaultSpeed)
        LogUtil.incr("defaultSpeedImmediateUi")
        true
    } catch (e: Throwable) {
        LogUtil.debug("默认倍速标题显示同步失败[$reason]: ${e.javaClass.simpleName}: ${e.message}")
        false
    }
}

internal fun Hooks.applyDefaultSpeedNow(reason: String) {
    if (!defaultSpeedEnabledNow()) return
    val run = Runnable {
        if (!defaultSpeedEnabledNow()) return@Runnable
        var players = 0
        var controllers = 0
        var layouts = 0
        weakPlayerSnapshot(gKnownPercentSpeedPlayers).forEach { if (applySpeedToPercentPlayer(it, reason)) players++ }
        weakPlayerSnapshot(gKnownFloatSpeedPlayers).forEach { if (applySpeedToFloatPlayer(it, reason)) players++ }
        weakPlayerSnapshot(gKnownSpeedControllers).forEach { if (applySpeedToController(it, reason)) controllers++ }
        weakPlayerSnapshot(gKnownSpeedLayouts).forEach { if (applySpeedToLayout(it, reason)) layouts++ }
        LogUtil.info("默认倍速立即应用 | speed=${formatSpeed(gDefaultSpeed)} | players=$players | controllers=$controllers | layouts=$layouts | reason=$reason")
    }
    if (Looper.myLooper() == Looper.getMainLooper()) run.run() else mainHandler.post(run)
}

internal fun Hooks.cancelDefaultSpeedApply() {
    defaultSpeedApplyTask?.let { mainHandler.removeCallbacks(it) }
    defaultSpeedApplyTask = null
}

internal fun Hooks.scheduleDefaultSpeedApply(reason: String) {
    if (!defaultSpeedEnabledNow()) return
    if (Looper.myLooper() != Looper.getMainLooper()) {
        mainHandler.post { scheduleDefaultSpeedApply(reason) }
        return
    }
    if (defaultSpeedApplyTask != null) {
        LogUtil.incr("defaultSpeedApplyCoalesced")
        return
    }
    val owner = java.lang.ref.WeakReference(gCurrentActivity)
    val delays = longArrayOf(120L, 300L, 480L)
    var attempt = 0
    val task = object : Runnable {
        override fun run() {
            if (defaultSpeedApplyTask !== this) return
            if (!defaultSpeedEnabledNow() || owner.get() !== gCurrentActivity) {
                defaultSpeedApplyTask = null
                return
            }
            applyDefaultSpeedNow("$reason/$attempt")
            if (attempt < delays.size) mainHandler.postDelayed(this, delays[attempt++])
            else defaultSpeedApplyTask = null
        }
    }
    defaultSpeedApplyTask = task
    mainHandler.post(task)
}
