package xyz.kejiyu.hongguo.hooks

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicInteger
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object MineBannerHide {
    const val PREF = "mine_big_banner_hide"
    private const val BANNER = "com.dragon.read.kmp.mine.page.ui.KmpMineLargeBannerKt"
    private const val STATE = "qc6.c"
    private const val ITEM_BANNER = "com.dragon.read.kmp.mine.page.ui.KmpMineBannerItemKt"
    @Volatile var enabled = false
        private set
    private val main = Handler(Looper.getMainLooper())
    private val scopes = ArrayList<WeakReference<Any>>()
    private var getScope: Method? = null
    private var invalidateScope: Method? = null
    private val hits = AtomicInteger(0)

    fun load(prefs: SharedPreferences) {
        enabled = prefs.getBoolean(PREF, false)
    }

    fun setEnabled(prefs: SharedPreferences?, value: Boolean) {
        enabled = value
        prefs?.edit()?.putBoolean(PREF, value)?.apply()
        refresh()
    }

    fun refresh() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { refresh() }
            return
        }
        scopes.removeAll { it.get() == null }
        scopes.toList().forEach { reference -> reference.get()?.let { scope ->
            runCatching { invalidateScope?.invoke(scope) }
                .onFailure { LogUtil.warn("我的页大横幅刷新未完成: ${it.javaClass.simpleName}") }
        } }
    }

    private fun rememberScope(composer: Any?) {
        val scope = composer?.let { getScope?.invoke(it) } ?: return
        scopes.removeAll { it.get() == null }
        if (scopes.none { it.get() === scope }) {
            if (scopes.size >= 16) scopes.removeAt(0)
            scopes.add(WeakReference(scope))
        }
    }

    private fun hidden(state: Any): Any? {
        val type = state.javaClass
        val fields = type.declaredFields
        val listField = fields.firstOrNull { it.name == "b" } ?: return null
        val visibleField = fields.firstOrNull { it.name == "c" } ?: return null
        val codeField = fields.firstOrNull { it.name == "a" } ?: return null
        listField.isAccessible = true
        visibleField.isAccessible = true
        codeField.isAccessible = true
        if (!visibleField.getBoolean(state)) return null
        val constructor = type.getDeclaredConstructor(Short::class.javaPrimitiveType,
            List::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        return constructor.newInstance(codeField.getShort(state),
            listField.get(state) as? List<*> ?: emptyList<Any>(), false)
    }

    fun install(module: MainHook, loader: ClassLoader) {
        val large = runCatching { installLargeBanner(module, loader) }
            .onFailure { LogUtil.warn("我的页大横幅隐藏未安装: ${it.javaClass.simpleName}") }
            .isSuccess
        if (large) return
        runCatching { installBannerItem(module, loader) }
            .onFailure { LogUtil.warn("我的页横幅隐藏未安装: ${it.javaClass.simpleName}") }
    }

    private fun installLargeBanner(module: MainHook, loader: ClassLoader) {
        val banner = Class.forName(BANNER, false, loader)
        val state = Class.forName(STATE, false, loader)
        val method = banner.declaredMethods.singleOrNull { member ->
            Modifier.isStatic(member.modifiers) && member.returnType == Void.TYPE && member.parameterCount == 9 &&
                member.parameterTypes[0] == state &&
                member.parameterTypes[1].name == "kotlinx.coroutines.flow.StateFlow" &&
                member.parameterTypes[7] == Int::class.javaPrimitiveType && member.parameterTypes[8] == Int::class.javaPrimitiveType
        } ?: error("我的页大横幅入口缺失或不唯一")
        val composer = method.parameterTypes[6]
        getScope = ComposeUiContract.scopeGetter(composer)
        invalidateScope = getScope?.returnType?.getMethod("invalidate")
        module.hook(method).setId("mineBigBannerHide")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                rememberScope(chain.args.getOrNull(6))
                if (!Hooks.gMasterOn || !enabled) return@Hooker chain.proceed()
                val source = chain.args.getOrNull(0) ?: return@Hooker chain.proceed()
                val replaced = runCatching { hidden(source) }.getOrNull() ?: return@Hooker chain.proceed()
                val args = chain.args.toTypedArray()
                args[0] = replaced
                chain.proceed(args)
            })
        LogUtil.info("我的页大横幅隐藏已安装 | ${banner.name}.${method.name}")
    }

    private fun installBannerItem(module: MainHook, loader: ClassLoader) {
        val banner = Class.forName(ITEM_BANNER, false, loader)
        val method = banner.declaredMethods.singleOrNull { member ->
            Modifier.isStatic(member.modifiers) && member.returnType == Void.TYPE && member.parameterCount == 10 &&
                member.parameterTypes[0] == List::class.java &&
                member.parameterTypes[2] == Float::class.javaPrimitiveType &&
                member.parameterTypes[3] == Boolean::class.javaPrimitiveType &&
                member.parameterTypes[8] == Int::class.javaPrimitiveType &&
                member.parameterTypes[9] == Int::class.javaPrimitiveType &&
                ComposeUiContract.scopeGetter(member.parameterTypes[7]) != null
        } ?: error("我的页横幅入口缺失或不唯一")
        getScope = ComposeUiContract.scopeGetter(method.parameterTypes[7])
        invalidateScope = getScope?.returnType?.getMethod("invalidate")
        module.hook(method).setId("mineBannerItemHide")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                rememberScope(chain.args.getOrNull(7))
                val items = chain.args.getOrNull(0) as? List<*>
                if (hits.getAndIncrement() < 3) {
                    LogUtil.info("我的页横幅入口 | master=${Hooks.gMasterOn} | enabled=$enabled | size=${items?.size}")
                }
                if (!Hooks.gMasterOn || !enabled) return@Hooker chain.proceed()
                val args = chain.args.toTypedArray()
                args[0] = emptyList<Any>()
                args[8] = (args[8] as Int) or 1
                chain.proceed(args)
            })
        LogUtil.info("我的页横幅隐藏已安装 | ${banner.name}.${method.name}")
    }
}
