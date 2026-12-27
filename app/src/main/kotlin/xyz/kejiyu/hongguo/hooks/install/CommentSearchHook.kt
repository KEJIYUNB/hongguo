package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewParent
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

/**
 * 「大家都在搜」那一行由 Compose 绘制，文本不是 TextView，按文案匹配打不中。
 *
 * `com.dragon.community.kmp_video_comment.views.TopSearchViewKt.d(...)` 是
 * `TopSearchView` 的 composable：不调 `chain.proceed()` 就等于这个 composable
 * 不产生任何节点，Compose 不会为它布局，那一行直接不存在。
 *
 * 参数类型在不同客户端版本里会跟着混淆名变化（例如 7.3.9.32 的 v6/t/Composer 在
 * 7.5.1.64 变成 q8/y/androidx.compose.runtime.l），所以按结构识别：
 * 4 个参数、最后一个是 Int、第三个来自 androidx.compose.runtime、前两个来自评论区包。
 */
private const val COMMENT_SEARCH_VIEW_CLASS = "com.dragon.community.kmp_video_comment.views.TopSearchViewKt"
private const val COMMENT_PACKAGE_PREFIX = "com.dragon.community.kmp_video_comment."
private val COMMENT_SEARCH_TEXT = Regex("^大家都在搜")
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
 * 部分客户端版本会走 TextView 写「大家都在搜：xxx」，Compose Hook 之外再补一层文本兜底。
 */
private fun Hooks.installCommentSearchTextHook(module: MainHook, classLoader: ClassLoader) {
    try {
        val textView = Class.forName("android.widget.TextView", false, classLoader)
        val handler = Hooker { chain ->
            if (!gMasterOn || !gCommentSearchHideOn) return@Hooker chain.proceed()
            val view = chain.thisObject as? View
            val text = chain.getArg(0) as? CharSequence
            if (text == null || text.isEmpty() || isModulePanelView(view)) return@Hooker chain.proceed()
            if (COMMENT_SEARCH_TEXT.containsMatchIn(text)) {
                LogUtil.incr("commentSearchTextStripped")
                return@Hooker chain.proceed(chain.args.toTypedArray().also { it[0] = "" })
            }
            chain.proceed()
        }
        val single = textView.declaredMethods.firstOrNull {
            it.name == "setText" && it.parameterCount == 1 &&
                it.parameterTypes[0] == CharSequence::class.java
        } ?: textView.getMethod("setText", CharSequence::class.java)
        module.hook(single)
            .setId("commentSearchText")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(handler)
        textView.declaredMethods.firstOrNull {
            it.name == "setText" && it.parameterCount == 2 &&
                it.parameterTypes[0] == CharSequence::class.java
        }?.let { twoArg ->
            try {
                module.hook(twoArg)
                    .setId("commentSearchText2")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(handler)
            } catch (_: Throwable) {
            }
        }
    } catch (e: Throwable) {
        LogUtil.warn("大家都在搜：TextView 兜底安装失败: ${e.javaClass.simpleName}")
    }
}

internal fun Hooks.installCommentSearchHook(module: MainHook, classLoader: ClassLoader) {
    installCommentSearchTextHook(module, classLoader)
    try {
        val cls = Class.forName(COMMENT_SEARCH_VIEW_CLASS, false, classLoader)
        val candidates = cls.declaredMethods.filter { method ->
            method.name == "d" && method.parameterCount == 4 &&
                method.parameterTypes[3] == Integer.TYPE &&
                method.parameterTypes[2].name.startsWith("androidx.compose.runtime.") &&
                method.parameterTypes[0].name.startsWith(COMMENT_PACKAGE_PREFIX) &&
                method.parameterTypes[1].name.startsWith(COMMENT_PACKAGE_PREFIX)
        }
        val method = candidates.firstOrNull()
        if (method == null) {
            LogUtil.warn("大家都在搜：$COMMENT_SEARCH_VIEW_CLASS.d 未解析")
            return
        }
        module.hook(method)
            .setId("commentSearchRow")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                if (gMasterOn && gCommentSearchHideOn) {
                    LogUtil.incr("commentSearchSuppressed")
                    null
                } else {
                    chain.proceed()
                }
            })
        LogUtil.info("  ✓ 评论区「大家都在搜」Compose 行抑制")
    } catch (e: Throwable) {
        LogUtil.warn("大家都在搜 Hook 失败: ${e.javaClass.simpleName}: ${e.message}")
    }
}
