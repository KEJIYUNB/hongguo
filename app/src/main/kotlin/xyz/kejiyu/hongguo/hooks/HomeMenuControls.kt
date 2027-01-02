package xyz.kejiyu.hongguo.hooks

import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object HomeMenuControls {
    const val ENABLED = "home_menu_individual"
    const val BLOCKED = "home_menu_blocked_v1"
    const val WHOLE = "home_menu_hide_whole"
    private const val MANAGER = "com.dragon.read.leftslidepage.SidebarDataManager"

    @Volatile var enabled = false
        private set
    @Volatile var hideWhole = false
        private set
    @Volatile var hidden: Set<String> = emptySet()
        private set

    private val main = Handler(Looper.getMainLooper())
    private val updating = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }
    private val watched = Collections.synchronizedMap(IdentityHashMap<Any, Watched>())
    private val hookedSetters = Collections.synchronizedSet(mutableSetOf<Method>())
    private val choices = LinkedHashMap<String, String>()
    private val drawers = ArrayList<WeakReference<Any>>()
    private val scopes = ArrayList<WeakReference<Any>>()
    private val aiFlag = ThreadLocal<Boolean>()
    private var getScope: Method? = null
    private var invalidateScope: Method? = null
    @Volatile private var userInfoKey = HomeMenuPolicy.sectionKey("a", "")
    @Volatile private var issue = "自动查询尚未就绪，请先打开一次首页左侧菜单"

    private class Watched(val fieldName: String, val setter: Method) {
        @Volatile var incoming: Any? = null
    }

    fun load(prefs: SharedPreferences) {
        enabled = prefs.getBoolean(ENABLED, false)
        hideWhole = prefs.getBoolean(WHOLE, false)
        hidden = HomeMenuPolicy.decode(prefs.getString(BLOCKED, "").orEmpty())
    }

    fun setEnabled(prefs: SharedPreferences?, value: Boolean) {
        enabled = value
        prefs?.edit()?.putBoolean(ENABLED, value)?.apply()
        refresh()
    }

    fun setHideWhole(prefs: SharedPreferences?, value: Boolean) {
        hideWhole = value
        prefs?.edit()?.putBoolean(WHOLE, value)?.apply()
        refresh()
        applyDrawerState()
    }

    fun setHidden(prefs: SharedPreferences?, key: String, value: Boolean) {
        hidden = if (value) hidden + key else hidden - key
        prefs?.edit()?.putString(BLOCKED, HomeMenuPolicy.encode(hidden))?.apply()
        refresh()
    }

    fun choices(): List<HomeMenuItem> = synchronized(choices) {
        choices.map { HomeMenuItem(it.key, it.value) }
    }

    fun status(): String = issue

    fun refresh() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { refresh() }
            return
        }
        applyDrawerState()
        invalidateScopes()
        val snapshot = ArrayList<Pair<Any, Watched>>()
        synchronized(watched) { watched.entries.forEach { snapshot.add(it.key to it.value) } }
        snapshot.forEach { (state, item) ->
            runCatching { reapply(state, item) }
                .onFailure { LogUtil.warn("首页侧栏内容刷新失败: ${it.javaClass.simpleName}") }
        }
    }

    internal fun install(module: MainHook, loader: ClassLoader) {
        runCatching { installFragmentHooks(module, loader) }
            .onFailure { LogUtil.warn("首页侧栏内容过滤未安装: ${it.javaClass.simpleName}") }
        runCatching { installDrawerHooks(module, loader) }
            .onFailure { LogUtil.warn("首页侧栏抽屉拦截未安装: ${it.javaClass.simpleName}") }
        runCatching { installUserInfoHooks(module, loader) }
            .onFailure { LogUtil.warn("首页侧栏用户信息隐藏未安装: ${it.javaClass.simpleName}") }
    }

    internal fun process(fieldName: String, value: Any): Any {
        val master = Hooks.gMasterOn
        val perItem = master && enabled
        val whole = master && hideWhole
        if (HomeMenuContract.isUserInfo(value)) {
            val key = HomeMenuPolicy.sectionKey(fieldName, "")
            userInfoKey = key
            remember(key, "用户信息（头像昵称）")
            return value
        }
        val shape = HomeMenuContract.shapeOf(value) ?: return value
        val key = HomeMenuPolicy.sectionKey(fieldName, shape.title)
        remember(key, shape.title.ifBlank { "区块 $fieldName" })
        if (!shape.hasList) return value
        val items = shape.items()
        for (item in items) if (item != null) rememberRow(item)
        if (shape.bottomIndex >= 0) remember(HomeMenuPolicy.GAME_BOTTOM, "游戏中心底部条（玩游戏赚金币）")
        val blockedAll = whole || (perItem && key in hidden)
        val visible = when {
            blockedAll -> emptyList()
            !perItem -> items
            else -> items.filterNot { item -> isRowBlocked(item) }
        }
        val clearExtra = perItem && HomeMenuPolicy.GAME_BOTTOM in hidden
        if (visible.size == items.size && !clearExtra) return value
        return shape.replace(visible, clearExtra)
    }

    private fun remember(key: String, title: String) {
        synchronized(choices) { if (!choices.containsKey(key)) choices[key] = title }
    }

    private fun rememberRow(item: Any) {
        if (HomeMenuContract.enumName(item) == null) return
        val title = HomeMenuContract.itemTitle(item)
        if (title.isEmpty()) return
        val key = HomeMenuPolicy.rowKey(title) ?: return
        remember(key, "$title · 常用功能")
    }

    private fun isRowBlocked(item: Any?): Boolean {
        if (item == null) return false
        if (HomeMenuContract.enumName(item) == null) return false
        val key = HomeMenuPolicy.rowKey(HomeMenuContract.itemTitle(item)) ?: return false
        return key in hidden
    }

    private fun installFragmentHooks(module: MainHook, loader: ClassLoader) {
        val fragments = listOf(
            "com.dragon.read.component.biz.impl.bookmall.videotab.leftslidepage.VideoFeedTabLeftSlideKmpFragment",
            "com.dragon.read.component.biz.impl.bookmall.videotab.leftslidepage.VideoFeedTabLeftSlideFragment",
        )
        var count = 0
        fragments.forEachIndexed { index, name ->
            val fragment = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: return@forEachIndexed
            val create = fragment.declaredMethods.singleOrNull { method ->
                method.name == "onCreateContent" && View::class.java.isAssignableFrom(method.returnType) &&
                    method.parameterTypes.contentEquals(arrayOf(LayoutInflater::class.java, ViewGroup::class.java, Bundle::class.java))
            } ?: return@forEachIndexed
            module.hook(create).setId("homeMenuFragment_${index}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val result = chain.proceed()
                    if (result is View) attachWhenReady(module, chain.thisObject, result)
                    result
                })
            count++
        }
        if (count > 0) LogUtil.info("首页左侧菜单内容过滤已安装 | fragment=$count")
    }

    private fun attachWhenReady(module: MainHook, fragment: Any, root: View) {
        val page = WeakReference(fragment)
        val delays = longArrayOf(120L, 480L, 1200L)
        fun attempt(index: Int) {
            val current = page.get() ?: return
            if (index > 0 && !root.isAttachedToWindow) return
            val bound = runCatching { bindStates(module, current) }.getOrDefault(false)
            if (!bound && index < delays.size) main.postDelayed({ attempt(index + 1) }, delays[index])
        }
        attempt(0)
    }

    private fun bindStates(module: MainHook, fragment: Any): Boolean {
        val owner = findOwner(fragment) ?: return false
        var bound = false
        for (field in owner.javaClass.declaredFields) {
            if (Modifier.isStatic(field.modifiers) || !HomeMenuContract.isMutableState(field.type)) continue
            field.isAccessible = true
            val state = field.get(owner) ?: continue
            val item = synchronized(watched) { watched[state] }
            val existing = if (item != null) item else {
                val setter = findSetter(state) ?: continue
                val created = Watched(field.name, setter)
                watched[state] = created
                hookSetter(module, setter)
                created
            }
            bound = true
            runCatching { reapply(state, existing) }
        }
        if (bound) issue = "已自动读取当前菜单 ${choices().size} 项"
        return bound
    }

    private fun findOwner(fragment: Any): Any? {
        val holders = ArrayList<Any>()
        for (field in fragment.javaClass.declaredFields) {
            if (Modifier.isStatic(field.modifiers) || field.type.isPrimitive) continue
            field.isAccessible = true
            val value = field.get(fragment) ?: continue
            holders.add(value)
            if (field.type.name == MANAGER) {
                for (inner in value.javaClass.declaredFields) {
                    if (Modifier.isStatic(inner.modifiers) || inner.type.isPrimitive) continue
                    inner.isAccessible = true
                    inner.get(value)?.let { holders.add(it) }
                }
            }
        }
        return holders.firstOrNull { candidate ->
            candidate.javaClass.declaredFields.count { field ->
                !Modifier.isStatic(field.modifiers) && HomeMenuContract.isMutableState(field.type)
            } >= 6
        }
    }

    private fun findSetter(state: Any): Method? = state.javaClass.methods.firstOrNull { method ->
        method.name == "setValue" && !Modifier.isAbstract(method.modifiers) && method.returnType == Void.TYPE &&
            method.parameterTypes.contentEquals(arrayOf(Any::class.java))
    }?.apply { isAccessible = true }

    private fun hookSetter(module: MainHook, setter: Method) {
        synchronized(hookedSetters) {
            if (!hookedSetters.add(setter)) return
            module.hook(setter).setId("homeMenuState_${setter.declaringClass.name.hashCode()}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    if (updating.get() == true) return@Hooker chain.proceed()
                    val item = watched[chain.thisObject] ?: return@Hooker chain.proceed()
                    val incoming = chain.getArg(0) ?: return@Hooker chain.proceed()
                    item.incoming = incoming
                    val replacement = runCatching { process(item.fieldName, incoming) }
                        .onFailure { LogUtil.warn("首页侧栏内容过滤失败: ${it.javaClass.simpleName}") }
                        .getOrDefault(incoming)
                    if (replacement === incoming) return@Hooker chain.proceed()
                    val args = chain.args.toTypedArray()
                    args[0] = replacement
                    chain.proceed(args)
                })
        }
    }

    private fun reapply(state: Any, item: Watched) {
        val value = item.incoming ?: readStateValue(state) ?: return
        val replacement = process(item.fieldName, value)
        if (replacement === value) return
        updating.set(true)
        try {
            item.setter.invoke(state, replacement)
        } finally {
            updating.set(false)
        }
    }

    private fun readStateValue(state: Any): Any? = runCatching {
        state.javaClass.methods.firstOrNull { it.name == "getValue" && it.parameterCount == 0 }?.invoke(state)
    }.getOrNull()

    private fun installDrawerHooks(module: MainHook, loader: ClassLoader) {
        val drawer = runCatching { Class.forName("androidx.drawerlayout.widget.DrawerLayout", false, loader) }
            .getOrNull() ?: return
        var index = 0
        for (method in drawer.declaredMethods) {
            val id = "homeMenuDrawer_${index++}"
            when {
                method.name == "openDrawer" -> module.hook(method).setId(id)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        if (Hooks.gMasterOn && hideWhole) null else chain.proceed()
                    })
                method.name == "setDrawerLockMode" &&
                    method.parameterTypes.firstOrNull() == Int::class.javaPrimitiveType -> module.hook(method).setId(id)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        rememberDrawer(chain.thisObject)
                        if (Hooks.gMasterOn && hideWhole && chain.getArg(0) != 1) {
                            val args = chain.args.toTypedArray()
                            args[0] = 1
                            return@Hooker chain.proceed(args)
                        }
                        chain.proceed()
                    })
                method.name == "onAttachedToWindow" -> module.hook(method).setId(id)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val result = chain.proceed()
                        rememberDrawer(chain.thisObject)
                        applyDrawerState()
                        result
                    })
            }
        }
    }

    private fun rememberDrawer(drawer: Any?) {
        if (drawer == null) return
        drawers.removeAll { it.get() == null }
        if (drawers.none { it.get() === drawer }) {
            if (drawers.size >= 8) drawers.removeAt(0)
            drawers.add(WeakReference(drawer))
        }
    }

    private fun userInfoHidden(): Boolean =
        Hooks.gMasterOn && (hideWhole || (enabled && userInfoKey in hidden))

    private fun rememberScope(composer: Any?) {
        if (composer == null) return
        val scope = runCatching { getScope?.invoke(composer) }.getOrNull() ?: return
        scopes.removeAll { it.get() == null }
        if (scopes.none { it.get() === scope }) {
            if (scopes.size >= 16) scopes.removeAt(0)
            scopes.add(WeakReference(scope))
        }
    }

    private fun invalidateScopes() {
        scopes.removeAll { it.get() == null }
        scopes.toList().forEach { reference ->
            val scope = reference.get() ?: return@forEach
            runCatching { invalidateScope?.invoke(scope) }
                .onFailure { LogUtil.warn("首页侧栏用户信息刷新未完成: ${it.javaClass.simpleName}") }
        }
    }

    private fun installUserInfoHooks(module: MainHook, loader: ClassLoader) {
        val page = runCatching { Class.forName("com.dragon.read.leftslidepage.VideoFeedTabLeftSlidePageKt", false, loader) }
            .getOrNull() ?: return
        val outer = page.declaredMethods.singleOrNull { method ->
            Modifier.isStatic(method.modifiers) && method.returnType == Void.TYPE && method.parameterTypes.size == 6 &&
                method.parameterTypes[0] == Int::class.javaPrimitiveType &&
                ComposeUiContract.scopeGetter(method.parameterTypes[1]) != null &&
                List::class.java.isAssignableFrom(method.parameterTypes[2]) &&
                method.parameterTypes[3].name == "kotlin.jvm.functions.Function2" &&
                method.parameterTypes[4].name == "kotlin.jvm.functions.Function2" &&
                method.parameterTypes[5] == Boolean::class.javaPrimitiveType
        } ?: return
        val inner = page.declaredMethods.singleOrNull { method ->
            Modifier.isStatic(method.modifiers) && method.returnType == Void.TYPE && method.parameterTypes.size == 5 &&
                method.parameterTypes[0] == Boolean::class.javaPrimitiveType &&
                List::class.java.isAssignableFrom(method.parameterTypes[1]) &&
                method.parameterTypes[2].name == "kotlin.jvm.functions.Function2" &&
                ComposeUiContract.scopeGetter(method.parameterTypes[3]) != null &&
                method.parameterTypes[4] == Int::class.javaPrimitiveType
        } ?: return
        getScope = ComposeUiContract.scopeGetter(outer.parameterTypes[1])
        invalidateScope = runCatching { getScope?.returnType?.getMethod("invalidate") }.getOrNull()
        module.hook(outer).setId("homeMenuUserInfoGate")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                rememberScope(chain.getArg(1))
                if (!userInfoHidden()) return@Hooker chain.proceed()
                val original = chain.getArg(5) as? Boolean ?: return@Hooker chain.proceed()
                val args = chain.args.toTypedArray()
                args[3] = null
                args[5] = true
                aiFlag.set(original)
                try {
                    chain.proceed(args)
                } finally {
                    aiFlag.remove()
                }
            })
        module.hook(inner).setId("homeMenuUserInfoAiFlag")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                val original = aiFlag.get() ?: return@Hooker chain.proceed()
                val args = chain.args.toTypedArray()
                args[0] = original
                chain.proceed(args)
            })
        LogUtil.info("首页侧栏用户信息隐藏已安装 | ${page.name}")
    }

    private fun applyDrawerState() {
        val lock = Hooks.gMasterOn && hideWhole
        drawers.removeAll { it.get() == null }
        drawers.toList().forEach { reference ->
            val drawer = reference.get() ?: return@forEach
            runCatching {
                val lockMethod = drawer.javaClass.methods.firstOrNull {
                    it.name == "setDrawerLockMode" && it.parameterCount == 1 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType
                } ?: return@forEach
                lockMethod.invoke(drawer, if (lock) 1 else 0)
                if (lock) drawer.javaClass.methods.firstOrNull { it.name == "closeDrawers" && it.parameterCount == 0 }
                    ?.invoke(drawer)
            }.onFailure { LogUtil.warn("首页侧栏抽屉锁未完成: ${it.javaClass.simpleName}") }
        }
    }
}
