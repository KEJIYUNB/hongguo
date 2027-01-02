package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil

internal data class LegacySettingsRowPlan(
    val modelClass: Class<*>,
    val constructor: java.lang.reflect.Constructor<*>,
    val callbackClass: Class<*>,
    val callbackMethod: java.lang.reflect.Method,
)

private fun callbackMethodOf(type: Class<*>): java.lang.reflect.Method? = runCatching {
    type.declaredMethods.singleOrNull { candidate ->
        !java.lang.reflect.Modifier.isStatic(candidate.modifiers) && !candidate.isDefault &&
            candidate.returnType == Void.TYPE
    }
}.getOrNull()

internal fun Hooks.findLegacySettingsRowPlan(items: List<Any?>): LegacySettingsRowPlan? {
    val present = items.filterNotNull()
    if (present.isEmpty()) return null
    val candidates = LinkedHashSet<Class<*>>()
    for (item in present) {
        var type: Class<*>? = item.javaClass
        while (type != null && type != Any::class.java) {
            candidates.add(type)
            type = type.superclass
        }
    }
    val plans = ArrayList<LegacySettingsRowPlan>()
    for (model in candidates) {
        if (model.isInterface || !present.all { model.isInstance(it) }) continue
        val constructor = model.declaredConstructors.singleOrNull { candidate ->
            val parameters = candidate.parameterTypes
            parameters.size == 2 && parameters[0] == CharSequence::class.java && parameters[1].isInterface
        } ?: continue
        val callback = constructor.parameterTypes[1]
        val method = callbackMethodOf(callback) ?: continue
        val parameters = method.parameterTypes
        if (parameters.size != 3 || !parameters[0].isAssignableFrom(View::class.java) ||
            !parameters[1].isAssignableFrom(model) || parameters[2] != Int::class.javaPrimitiveType) continue
        plans.add(LegacySettingsRowPlan(model, constructor, callback, method))
    }
    return plans.singleOrNull()
}

internal fun Hooks.injectNativeSettingsList(
    listObj: Any?,
    classLoader: ClassLoader,
    spec: NativeSettingsSpec = nativeSettingsSpec(),
): Boolean {
    val list = listObj as? MutableList<Any?> ?: return false
    return try {
        val activity = gSettingsActivity ?: gCurrentActivity
        if (activity == null || !isLikelySettingsActivity(activity) || activity.isDestroyed || activity.isFinishing) return false
        val items = list.filterNotNull()
        val hasModuleRow = items.any { item ->
            var type: Class<*>? = item.javaClass
            var found = false
            while (type != null && type != Any::class.java && !found) {
                found = runCatching {
                    type.declaredFields.any { field ->
                        if (field.type != CharSequence::class.java || Modifier.isStatic(field.modifiers)) return@any false
                        field.isAccessible = true
                        (field.get(item) as? CharSequence)?.toString()?.trim() == "模块设置"
                    }
                }.getOrDefault(false)
                type = type.superclass
            }
            found
        }
        if (hasModuleRow) return true
        val plan = findLegacySettingsRowPlan(items) ?: return false
        val callback = java.lang.reflect.Proxy.newProxyInstance(classLoader, arrayOf(plan.callbackClass)) { _, method, _ ->
            if (method.name == plan.callbackMethod.name) {
                mainHandler.post { if (!activity.isDestroyed && !activity.isFinishing) showPanel(activity) }
            }
            when (method.name) {
                "hashCode" -> System.identityHashCode(plan)
                "equals" -> false
                "toString" -> "ModuleSettingsCallback"
                else -> null
            }
        }
        val row = plan.constructor.apply { isAccessible = true }.newInstance("模块设置", callback)
        list.add(0, row)
        LogUtil.info("设置行已按当前结构注入 | model=${plan.modelClass.name} | callback=${plan.callbackClass.name}#${plan.callbackMethod.name}")
        true
    } catch (e: Throwable) {
        LogUtil.warn("设置行注入失败: ${e.javaClass.simpleName}: ${e.message}")
        false
    }
}

internal data class KmpSettingsRowPlan(
    val rowClass: Class<*>,
    val constructor: java.lang.reflect.Constructor<*>,
    val clickMethod: java.lang.reflect.Method,
)

internal fun Hooks.findKmpSettingsRowPlan(items: List<Any?>): KmpSettingsRowPlan? {
    val plans = LinkedHashSet<KmpSettingsRowPlan>()
    for (item in items.filterNotNull()) {
        var type: Class<*>? = item.javaClass
        while (type != null && type != Any::class.java) {
            val constructor = runCatching { type.declaredConstructors.singleOrNull { candidate ->
                val parameters = candidate.parameterTypes
                parameters.size == 11 &&
                    (0..5).all { parameters[it] == String::class.java } &&
                    parameters[6] == Boolean::class.javaPrimitiveType &&
                    parameters[7] == Int::class.javaPrimitiveType &&
                    parameters[8] == Boolean::class.javaPrimitiveType &&
                    parameters[9] == Boolean::class.javaPrimitiveType &&
                    parameters[10] == Int::class.javaPrimitiveType
            } }.getOrNull()
            if (constructor != null) {
                val clickMethod = type.declaredMethods.singleOrNull { method ->
                    !Modifier.isStatic(method.modifiers) && method.returnType == Void.TYPE && method.parameterCount == 1 &&
                        callbackMethodOf(method.parameterTypes[0])?.parameterCount == 1
                }
                if (clickMethod != null) plans.add(KmpSettingsRowPlan(type, constructor, clickMethod))
            }
            type = type.superclass
        }
    }
    return plans.singleOrNull()
}

internal fun Hooks.newKmpModuleRow(plan: KmpSettingsRowPlan): Any = plan.constructor.apply { isAccessible = true }.newInstance(
    "kejiyu.module.settings", "module_settings", "mine", "模块设置", null, "点击打开模块设置",
    true, 3, true, false, 0,
)
internal fun Hooks.isBrightnessAction(item: Any): Boolean {
    val text = runCatching { item.toString() }.getOrNull() ?: return false
    return text.startsWith("ApplyBrightnessAction")
}

internal fun Hooks.boundSettingsTitle(clickHost: Any): String? {
    return try {
        val holder = findFieldValue(clickHost, "a") ?: return null
        val data = callNoArgMethod(holder, "getBoundData") ?: return null
        findFieldValue(data, "e")?.toString()
    } catch (_: Throwable) { null }
}

internal fun Hooks.nearestSettingsTextColor(root: View?, fallback: Int): Int {
    if (root == null) return fallback
    if (root is TextView) {
        val text = try { root.text?.toString().orEmpty() } catch (_: Throwable) { "" }
        if (text.isNotBlank() && root.textSize > 12f) return try { root.currentTextColor } catch (_: Throwable) { fallback }
    }
    if (root is ViewGroup) for (i in 0 until root.childCount) {
        val c = nearestSettingsTextColor(root.getChildAt(i), fallback)
        if (c != fallback) return c
    }
    return fallback
}

internal fun Hooks.makeNativeSettingsEntry(act: Activity): View {
    val bg = Color.rgb(46, 43, 48)
    val label = Color.rgb(249, 240, 233)
    val accent = Color.rgb(255, 178, 145)
    return LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(dp(act, 18f), 0, dp(act, 16f), 0)
        minimumHeight = dp(act, 56f)
        tag = gKejiyuBtnTag
        isClickable = true
        isFocusable = true
        contentDescription = "模块设置"
        if (act.packageName == TargetNames.OVERSEA_PACKAGE) setBackgroundColor(bg) else background = roundedBg(act, bg, 16f)
        val attr = android.util.TypedValue()
        if (act.theme.resolveAttribute(android.R.attr.selectableItemBackground, attr, true) && attr.resourceId != 0) {
            foreground = act.getDrawable(attr.resourceId)
        }
        addView(TextView(act).apply {
            text = "模块设置"
            textSize = 15f
            setTextColor(label)
            includeFontPadding = false
            gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        addView(TextView(act).apply {
            text = "›"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            textSize = 22f
            setTextColor(accent)
            includeFontPadding = false
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(dp(act, 30f), ViewGroup.LayoutParams.MATCH_PARENT))
        setOnClickListener { showPanel(act) }
    }
}

internal fun Hooks.containsKejiyuEntry(root: View?): Boolean {
    if (root == null) return false
    if (root.tag == gKejiyuBtnTag) return true
    if (root is TextView) {
        val text = try { root.text?.toString()?.trim().orEmpty() } catch (_: Throwable) { "" }
        if (text == "模块设置" || text == "KEJIYU 模块设置") return true
    }
    if (root is ViewGroup) for (i in 0 until root.childCount) if (containsKejiyuEntry(root.getChildAt(i))) return true
    return false
}

internal fun Hooks.isLikelySettingsActivity(act: Activity?): Boolean {
    if (act == null) return false
    val name = try { act.javaClass.name } catch (_: Throwable) { return false }
    if (name == "com.dragon.read.component.biz.impl.mine.settings.SettingsActivity" ||
        name == "com.dragon.read.component.biz.impl.mine.settings.KmpSettingsActivity") return true
    val lower = name.lowercase()
    return lower.startsWith("com.dragon.read") && lower.contains(".mine.") &&
        (lower.endsWith("settingsactivity") || lower.endsWith("settingactivity"))
}

internal fun Hooks.installSettingsFooterFallback(act: Activity, content: ViewGroup): Boolean {
    if (containsKejiyuEntry(content)) return true
    if (content.childCount <= 0) return false
    try {

        val oldChildren = ArrayList<Pair<View, ViewGroup.LayoutParams?>>(content.childCount)
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            oldChildren.add(child to child.layoutParams)
        }
        content.removeAllViews()

        val wrapper = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            tag = gKejiyuSettingsWrapperTag
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val stage = FrameLayout(act)
        wrapper.addView(stage, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        for ((child, oldLp) in oldChildren) {
            val lp = if (oldLp is FrameLayout.LayoutParams) oldLp else FrameLayout.LayoutParams(
                oldLp?.width ?: ViewGroup.LayoutParams.MATCH_PARENT,
                oldLp?.height ?: ViewGroup.LayoutParams.MATCH_PARENT,
            )
            stage.addView(child, lp)
        }

        val entry = makeNativeSettingsEntry(act)

        val flush = act.packageName == TargetNames.OVERSEA_PACKAGE
        if (!flush) {
            val divider = View(act).apply { setBackgroundColor(panelPalette(act).divider) }
            wrapper.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 1f)))
        }
        wrapper.addView(entry, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 52f)
        ).apply { if (!flush) setMargins(dp(act, 12f), dp(act, 6f), dp(act, 12f), dp(act, 6f)) })
        content.addView(wrapper, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        LogUtil.info("设置页入口已使用固定布局 footer 兜底: children=${oldChildren.size}")
        return true
    } catch (e: Throwable) {
        LogUtil.error("设置页 footer 兜底", e)
        return false
    }
}

internal fun Hooks.injectSettingsButton(act: Activity, allowFallback: Boolean = true) {
    try {
        if (act.isFinishing || act.isDestroyed || !isLikelySettingsActivity(act) || nativeSettingsOwners.containsKey(act)) return
        val content = act.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (containsKejiyuEntry(content)) return
        if (allowFallback && installSettingsFooterFallback(act, content)) {
            LogUtil.info("设置页入口已通过 footer 兜底注入")
            return
        }
        LogUtil.incr("settingsNativeEntryAwaitBind")
    } catch (e: Exception) { LogUtil.error("设置页入口", e) }
}

internal fun Hooks.scheduleSettingsEntryInjection(act: Activity?) {
    if (!isLikelySettingsActivity(act)) return
    val a = act ?: return
    gSettingsActivity = a

    val attempts = arrayOf(
        150L to false,
        550L to false,
        1400L to false,
        2800L to true,
        4600L to true,
    )
    for ((delay, allowFallback) in attempts) {
        mainHandler.postDelayed({
            if (!a.isFinishing && isLikelySettingsActivity(a)) injectSettingsButton(a, allowFallback)
        }, delay)
    }
}
