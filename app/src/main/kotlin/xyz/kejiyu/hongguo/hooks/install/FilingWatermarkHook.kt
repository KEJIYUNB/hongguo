package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewParent
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

/**
 * 匹配播放页上的备案号 / 许可证水印：备字、审字系列，各类许可证名称，ICP 备案，
 * 以及通用的「（2024）第123号」格式。
 */
private val FILING_WATERMARK = Regex(
    "备字|审字|发行许可证|备案号|播映许可证|节目制作经营许可证|网络文化经营许可证|" +
        "信息网络传播视听节目许可证|ICP备|[（(]\\s*[0-9０-９]{4}\\s*[）)]\\s*第\\s*[0-9０-９]+\\s*号"
)

/** 模块设置面板自己的开关标题/说明，避免把「隐藏备案号水印」这类文案当成宿主水印。 */
private val ACTION_TEXT_PREFIX = Regex("^(隐藏|显示|屏蔽|移除|关闭|开启|恢复)")

private const val MODULE_PANEL_TAG = "KEJIYU_PANEL_ROOT"

private fun isModulePanelView(view: View?): Boolean {
    var current: View? = view
    while (current != null) {
        if (current.tag == MODULE_PANEL_TAG) return true
        val parent: ViewParent? = current.parent
        current = parent as? View
    }
    return false
}

/**
 * 备案号等水印是宿主通过 `TextView.setText` 写入的，直接在入口把文本置空，
 * 不摘 View，避免影响宿主自己的布局和回收逻辑。
 */
internal fun Hooks.installFilingWatermarkHook(module: MainHook, classLoader: ClassLoader) {
    try {
        val textView = Class.forName("android.widget.TextView", false, classLoader)
        val handler = Hooker { chain ->
            if (!gMasterOn) return@Hooker chain.proceed()
            val view = chain.thisObject as? View
            val text = chain.getArg(0) as? CharSequence
            if (text == null || text.isEmpty() || isModulePanelView(view)) return@Hooker chain.proceed()
            if (ACTION_TEXT_PREFIX.containsMatchIn(text)) return@Hooker chain.proceed()

            val stripFiling = gFilingWatermarkHideOn && text.length in 1..120 &&
                FILING_WATERMARK.containsMatchIn(text)
            if (stripFiling) {
                LogUtil.incr("filingWatermarkStripped")
                return@Hooker chain.proceed(chain.args.toTypedArray().also { it[0] = "" })
            }
            chain.proceed()
        }

        val single = textView.declaredMethods.firstOrNull {
            it.name == "setText" && it.parameterCount == 1 &&
                it.parameterTypes[0] == CharSequence::class.java
        } ?: textView.getMethod("setText", CharSequence::class.java)
        module.hook(single)
            .setId("filingWatermarkStrip")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(handler)

        // 宿主大量使用 `setText(CharSequence, BufferType)`（Spannable 场景），
        // 只挂单参重载会漏掉这类写入。
        textView.declaredMethods.firstOrNull {
            it.name == "setText" && it.parameterCount == 2 &&
                it.parameterTypes[0] == CharSequence::class.java
        }?.let { twoArg ->
            try {
                module.hook(twoArg)
                    .setId("filingWatermarkStrip2")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(handler)
                LogUtil.info("  ✓ 水印剥离 setText 双参重载")
            } catch (e: Throwable) {
                LogUtil.warn("  水印剥离 setText 双参重载未安装: ${e.javaClass.simpleName}")
            }
        }
        LogUtil.info("  ✓ 备案号水印文本剥离")
    } catch (e: Throwable) {
        LogUtil.warn("备案号水印拦截未安装: ${e.javaClass.simpleName}: ${e.message}")
    }
}
