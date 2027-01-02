package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook
import xyz.kejiyu.hongguo.SmoothDialog
import java.lang.reflect.Modifier
import java.util.Locale

internal object WatchStatBoost {
    const val FACTOR_PREF = "guoplus_watch_factor"
    const val ENABLED_PREF = "watch_stat_boost_enabled"
    private const val OWNER = "com.dragon.read.component.biz.impl.record.VideoRecordImpl"
    private val options = floatArrayOf(1f, 1.5f, 2f, 3f, 4f, 5f)
    private val RATIO_FIELDS = listOf("n", "o")

    internal fun factor(value: Any?): Float {
        val parsed = when (value) {
            is Number -> value.toFloat()
            is String -> value.trim().toFloatOrNull()
            else -> null
        } ?: 1f
        return if (parsed.isFinite()) parsed.coerceIn(1f, 5f) else 1f
    }

    private fun pref(key: String): Any? = runCatching { Hooks.gPrefs?.all?.get(key) }.getOrNull()

    fun enabled(): Boolean = pref(ENABLED_PREF) == true

    fun setEnabled(value: Boolean) {
        Hooks.gPrefs?.edit()?.putBoolean(ENABLED_PREF, value)?.apply()
    }

    private fun label(option: Float): String =
        if (option == 1f) "1x，保持原始值" else String.format(Locale.US, "%.1fx", option)

    fun showEditor(activity: Activity, p: PanelPalette) {
        try {
            val current = factor(pref(FACTOR_PREF))
            val dialog = SmoothDialog(activity)
            val pad = Hooks.dp(activity, 18f)
            val root = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, pad, pad, Hooks.dp(activity, 16f))
                background = Hooks.roundedBg(activity, p.page, 26f, p.divider, 1f)
            }
            root.addView(TextView(activity).apply {
                text = "观看时长倍率"
                textSize = 20f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(p.text)
                includeFontPadding = false
            })
            root.addView(TextView(activity).apply {
                text = "仅国版：只改上传副本的累计播放时长，不改播放速度；服务端记账未验证"
                textSize = 11.5f
                setTextColor(p.textSecondary)
                includeFontPadding = false
                setPadding(0, Hooks.dp(activity, 6f), 0, Hooks.dp(activity, 10f))
            })
            options.forEach { option ->
                val selected = kotlin.math.abs(option - current) < 0.001f
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(Hooks.dp(activity, 15f), Hooks.dp(activity, 12f), Hooks.dp(activity, 15f), Hooks.dp(activity, 12f))
                    background = Hooks.roundedBg(activity, if (selected) p.accentSoft else p.surfaceAlt, 16f)
                    minimumHeight = Hooks.dp(activity, 50f)
                }
                row.addView(TextView(activity).apply {
                    text = label(option)
                    textSize = 15f
                    setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (selected) p.accent else p.text)
                    includeFontPadding = false
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(TextView(activity).apply {
                    text = if (selected) "✓" else ""
                    textSize = 18f
                    setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                    setTextColor(p.accent)
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                }, LinearLayout.LayoutParams(Hooks.dp(activity, 30f), ViewGroup.LayoutParams.WRAP_CONTENT))
                row.setOnClickListener {
                    Hooks.gPrefs?.edit()?.putFloat(FACTOR_PREF, option)?.apply()
                    dialog.dismiss()
                }
                root.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Hooks.dp(activity, 7f)
                })
            }
            root.addView(TextView(activity).apply {
                text = "关闭"
                textSize = 14f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(p.accent)
                gravity = Gravity.CENTER
                includeFontPadding = false
                minimumHeight = Hooks.dp(activity, 44f)
                setOnClickListener { dialog.dismiss() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Hooks.dp(activity, 12f)
            })
            val scroll = ScrollView(activity).apply {
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                addView(root)
            }
            dialog.setContentView(scroll)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.82f, heightFraction = 0.84f, dimAmount = 0.60f)
            dialog.show()
        } catch (error: Throwable) {
            LogUtil.error("观看时长倍率编辑", error)
        }
    }

    internal fun copyRecord(item: Any?, multiplier: Float, model: Class<*>): Any? {
        if (item == null || item.javaClass != model || multiplier <= 1f) return null
        return runCatching {
            val field = model.getDeclaredField("q").apply { isAccessible = true }
            if (field.type != String::class.java) return null
            val ratio = factor(multiplier)
            val value = scaledFieldValue((field.get(item) as? String)?.toLongOrNull(), ratio) ?: return null
            val copy = model.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            var type: Class<*>? = model
            while (type != null && type != Any::class.java) {
                for (member in type.declaredFields) {
                    if (Modifier.isStatic(member.modifiers)) continue
                    member.isAccessible = true
                    member.set(copy, member.get(item))
                }
                type = type.superclass
            }
            field.set(copy, value.toString())
            for (name in RATIO_FIELDS) {
                val member = runCatching { model.getDeclaredField(name) }.getOrNull() ?: continue
                if (member.type != String::class.java) continue
                member.isAccessible = true
                val scaled = scaledFieldValue((member.get(item) as? String)?.toLongOrNull(), ratio) ?: continue
                member.set(copy, scaled.toString())
            }
            copy
        }.getOrNull()
    }

    private fun scaledFieldValue(value: Long?, ratio: Float): Long? {
        if (value == null || value <= 0L) return null
        val scaled = value.toDouble() * ratio.toDouble()
        if (scaled >= Long.MAX_VALUE.toDouble()) return null
        val rounded = Math.round(scaled)
        return if (rounded == value) null else rounded
    }

    internal fun replace(items: List<*>, multiplier: Float, model: Class<*>): List<Any?>? {
        var changed = false
        val result = items.map { item ->
            val copy = copyRecord(item, multiplier, model)
            if (copy != null) changed = true
            copy ?: item
        }
        return result.takeIf { changed }
    }

    internal fun dispatch(chain: XposedInterface.Chain, model: Class<*>, multiplier: Float): Any? {
        val args = runCatching {
            val items = chain.getArg(0) as? List<*> ?: return@runCatching null
            val replacements = replace(items, multiplier, model) ?: return@runCatching null
            chain.args.toTypedArray().also { it[0] = replacements }
        }.getOrNull()
        return if (args == null) chain.proceed() else chain.proceed(args)
    }

    fun install(module: MainHook, loader: ClassLoader) {
        if (Hooks.gPkg != TargetNames.CN_PACKAGE) return
        val modelName = Hooks.gNames.watchStatRecordModel
        if (modelName.isBlank()) {
            LogUtil.warn("观看时长倍率未适配：记录模型未自动查询到，保持原始上报")
            return
        }
        try {
            val owner = Class.forName(OWNER, false, loader)
            val model = Class.forName(modelName, false, loader)
            require(ProfileInspector.validRecordModel(model)) { "记录模型字段不匹配: $modelName" }
            val method = owner.declaredMethods.firstOrNull {
                it.name == "doUploadVideoRecord" &&
                    it.parameterTypes.contentEquals(arrayOf(List::class.java)) &&
                    ProfileInspector.uploadRecordModel(it)?.name == modelName
            } ?: owner.declaredMethods.firstOrNull { ProfileInspector.uploadRecordModel(it)?.name == modelName }
                ?: error("doUploadVideoRecord 未找到")
            module.hook(method).setId("watchStatBoostCopy")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    if (!Hooks.gMasterOn || !enabled()) chain.proceed()
                    else dispatch(chain, model, factor(pref(FACTOR_PREF)))
                })
            LogUtil.info("观看时长倍率 Hook 已注册，默认关闭；服务端记账未验证")
        } catch (error: Throwable) {
            LogUtil.warn("观看时长倍率不支持当前模型，保持原始上报: $error")
        }
    }
}
