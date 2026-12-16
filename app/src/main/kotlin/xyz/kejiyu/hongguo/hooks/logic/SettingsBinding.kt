package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.resolveSettingsItemClass(classLoader: ClassLoader, preferred: String): Class<*>? {
    if (preferred.isBlank()) return null
    val direct = runCatching { Class.forName(preferred, false, classLoader) }.getOrNull()
    if (direct != null && hasSettingsItemShape(direct)) return direct
    return null
}

internal fun Hooks.hasSettingsItemShape(clazz: Class<*>): Boolean {
    val fields = runCatching { clazz.declaredFields.toList() }.getOrDefault(emptyList())
    val names = fields.map { it.name }
    if (SETTINGS_ITEM_FIELDS.count { it in names } >= 4) return true
    val hasSwitch = fields.any { it.type.name.contains("SwitchButton") }
    val hasText = fields.any { it.type == CharSequence::class.java }
    return hasSwitch && hasText && names.contains("e") && names.contains("f") &&
        runCatching { clazz.declaredConstructors.any { it.parameterCount == 0 } }.getOrDefault(false)
}

internal fun Hooks.resolveSettingsCallbackField(itemClass: Class<*>): Pair<String, Class<*>>? {
    for (field in runCatching { itemClass.declaredFields.toList() }.getOrDefault(emptyList())) {
        val type = field.type
        if (type.isInterface && type.interfaces.isEmpty() && type.declaredMethods.any { it.parameterCount == 3 }) {
            val method = type.declaredMethods.first { it.parameterCount == 3 }.name
            if (method in SETTINGS_CALLBACK_METHODS) return field.name to type
        }
    }
    return null
}

internal fun Hooks.injectNativeSettingsList(
    listObj: Any?,
    classLoader: ClassLoader,
    spec: NativeSettingsSpec = nativeSettingsSpec(),
): Boolean {
    val list = listObj as? MutableList<Any?> ?: return false
    try {
        for (item in list) {
            if (item == null) continue
            if (findFieldValue(item, "e")?.toString() == "模块设置") return true
        }

        val itemClass = resolveSettingsItemClass(classLoader, spec.itemClass)
            ?: list.firstOrNull { it != null && it !is String }?.javaClass?.takeIf { hasSettingsItemShape(it) }
        if (itemClass == null) {
            LogUtil.warn("原生设置项类未解析: ${spec.itemClass}")
            return false
        }
        val ctor = itemClass.declaredConstructors.firstOrNull { it.parameterCount == 0 } ?: run {
            LogUtil.warn("原生设置项无空构造: ${itemClass.name}")
            return false
        }
        ctor.isAccessible = true
        val item = ctor.newInstance()
        if (!setFieldValue(item, "e", "模块设置")) {
            LogUtil.warn("原生设置项标题字段写入失败: ${itemClass.name}")
            return false
        }
        setFieldValue(item, "f", "点击打开模块菜单")
        if (spec.style == "native-arrow") {
            setFieldValue(item, "i", true)
            setFieldValue(item, "k", true)
        }

        val callbackField = resolveSettingsCallbackField(itemClass)
        if (callbackField != null) {
            val (fieldName, callbackClass) = callbackField
            val methodName = callbackClass.declaredMethods.first { it.parameterCount == 3 }.name
            try {
                val callback = java.lang.reflect.Proxy.newProxyInstance(
                    classLoader,
                    arrayOf(callbackClass),
                    java.lang.reflect.InvocationHandler { _, method, _ ->
                        if (method.name == methodName) mainHandler.post { showPanel(gSettingsActivity ?: gCurrentActivity) }
                        null
                    },
                )
                setFieldValue(item, fieldName, callback)
                LogUtil.info("原生设置回调已注入: ${callbackClass.name}#$methodName -> $fieldName")
            } catch (e: Throwable) {
                LogUtil.warn("原生设置回调注入失败: ${e.javaClass.simpleName}: ${e.message}")
            }
        } else {
            LogUtil.warn("原生设置回调接口未找到: ${itemClass.name}")
        }

        list.add(0, item)
        LogUtil.info("原生设置数据项已注入: ${itemClass.name} / index=0 / profile=${gNames.profileId}")
        return true
    } catch (e: Throwable) {
        LogUtil.warn("原生设置数据项注入失败(${spec.itemClass}): $e")
        return false
    }
}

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
