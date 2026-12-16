package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import dalvik.system.DexFile
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object MineSidebarControls {
    const val ENABLED = "mine_sidebar_individual"
    const val BLOCKED = "mine_sidebar_blocked_v1"
    @Volatile var enabled = false
        private set
    @Volatile var hidden: Set<String> = emptySet()
        private set
    @Volatile private var items: List<MineSidebarItem> = emptyList()
    @Volatile private var issue = "侧栏自动查询尚未完成"
    private val started = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private val scopes = ArrayList<WeakReference<Any>>()
    private var getScope: Method? = null
    private var invalidateScope: Method? = null
    private var lastSignature = ""

    fun load(prefs: SharedPreferences) {
        enabled = prefs.getBoolean(ENABLED, false)
        hidden = MineSidebarPolicy.decode(prefs.getString(BLOCKED, "").orEmpty())
    }

    fun setEnabled(prefs: SharedPreferences?, value: Boolean) {
        enabled = value
        prefs?.edit()?.putBoolean(ENABLED, value)?.apply()
        refresh()
    }

    fun setHidden(prefs: SharedPreferences?, key: String, value: Boolean) {
        hidden = if (value) hidden + key else hidden - key
        prefs?.edit()?.putString(BLOCKED, MineSidebarPolicy.encode(hidden))?.apply()
        refresh()
    }

    fun choices(): List<MineSidebarItem> = items.toList()
    fun status(): String = issue

    private fun rememberScope(composer: Any?) {
        if (composer == null) return
        val scope = getScope?.invoke(composer) ?: return
        scopes.removeAll { it.get() == null }
        if (scopes.none { it.get() === scope }) {
            if (scopes.size >= 16) scopes.removeAt(0)
            scopes.add(WeakReference(scope))
        }
    }

    fun refresh() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { refresh() }
            return
        }
        scopes.removeAll { it.get() == null }
        scopes.toList().forEach { reference -> reference.get()?.let { scope ->
            runCatching { invalidateScope?.invoke(scope) }
                .onFailure { LogUtil.warn("我的侧栏刷新未完成: ${it.javaClass.simpleName}") }
        } }
    }

    internal fun render(target: MineSidebarTarget, input: List<*>): List<*> {
        val source = if (input is MineSidebarRenderList) input.source else input
        if (source.any { it == null || !target.shape.type.isInstance(it) }) {
            items = emptyList()
            issue = "侧栏列表结构发生变化，已保留原生入口"
            return source
        }
        val shape = target.shape
        val found = MineSidebarPolicy.discover(source.map { shape.id.get(it) as? Int },
            source.map { shape.title.get(it) as? String ?: "" }, source.map { shape.route.get(it) as? String ?: "" })
        if (found.size != source.size) return source
        items = found.filterNotNull()
        issue = if (source.isEmpty()) "当前侧栏尚未加载入口，请展开侧栏后再打开本菜单"
            else if (found.any { it == null }) "部分入口标识不唯一，已保留原生显示；其余入口可独立屏蔽"
            else "已自动读取当前侧栏 ${items.size} 个入口"
        val signature = items.joinToString { "${it.key}=${it.title}" }
        if (signature != lastSignature) {
            lastSignature = signature
            LogUtil.info("我的侧栏动态发现 | items=$signature")
        }
        val visible = source.filterIndexed { index, _ ->
            !MineSidebarPolicy.blocked(Hooks.gMasterOn, enabled, hidden, found[index])
        }
        return if (visible.size == source.size) source else MineSidebarRenderList(source, visible)
    }

    @Suppress("DEPRECATION")
    internal fun discover(context: Context, loader: ClassLoader): MineSidebarTarget? {
        val names = LinkedHashSet<String>()
        val info = context.applicationInfo
        for (path in (listOf(info.sourceDir) + info.splitSourceDirs.orEmpty()).distinct()) {
            val hasDex = ZipFile(path).use { zip ->
                zip.entries().asSequence().any { it.name.matches(Regex("classes(\\d+)?\\.dex")) }
            }
            if (!hasDex) continue
            val dex = DexFile(path)
            try {
                val entries = dex.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement()
                    if (name.startsWith("com.dragon.read.kmp.mine.sidebar.") && '$' !in name) names.add(name)
                }
            } finally { dex.close() }
        }
        return names.mapNotNull { name -> runCatching {
            MineSidebarContract.target(Class.forName(name, false, loader))
        }.getOrNull() }.singleOrNull()
    }

    fun install(module: MainHook, loader: ClassLoader, context: Context?) {
        if (context == null || !started.compareAndSet(false, true)) return
        Thread({
            val result = runCatching { discover(context, loader) ?: error("侧栏绘制列表契约缺失或不唯一") }
            main.post {
                result.onSuccess { target ->
                    runCatching {
                        val composer = target.method.parameterTypes[target.composerIndex]
                        getScope = requireNotNull(ComposeUiContract.scopeGetter(composer))
                        invalidateScope = getScope!!.returnType.getMethod("invalidate")
                        module.hook(target.method).setId("mineSidebarDynamicItems")
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(XposedInterface.Hooker { chain ->
                                if (Looper.myLooper() != Looper.getMainLooper()) return@Hooker chain.proceed()
                                val args = chain.args.toTypedArray()
                                val source = args[target.listIndex] as? List<*> ?: return@Hooker chain.proceed()
                                val output = runCatching {
                                    rememberScope(args[target.composerIndex])
                                    render(target, source)
                                }.onFailure { error ->
                                    items = emptyList()
                                    issue = "侧栏读取失败，已保留原生入口"
                                    LogUtil.error("我的侧栏动态读取", error)
                                }.getOrNull() ?: return@Hooker chain.proceed()
                                args[target.listIndex] = output
                                args[target.flagsIndex] = (args[target.flagsIndex] as Int) or 1
                                chain.proceed(args)
                            })
                        issue = "自动查询已就绪。请展开一次“我的”页面侧栏，再打开本菜单"
                        LogUtil.info("我的侧栏自动查询命中 | method=${target.method} | model=${target.shape.type.name}")
                    }.onFailure { error ->
                        issue = "侧栏屏蔽未安装，保留原生显示"
                        LogUtil.error("我的侧栏安装", error)
                    }
                }.onFailure { error ->
                    issue = "未找到当前版本侧栏结构，保留原生显示"
                    LogUtil.error("我的侧栏自动查询", error)
                }
            }
        }, "KEJIYU-MineSidebarQuery").apply { isDaemon = true; start() }
    }
}
