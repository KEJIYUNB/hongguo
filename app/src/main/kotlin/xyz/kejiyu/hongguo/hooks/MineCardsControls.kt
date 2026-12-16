package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import dalvik.system.DexFile
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object MineCardsControls {
    const val ENABLED = "mine_cards_hide"
    private const val HIDE_BANNER = "mine_cards_hide_banner"
    private const val BANNER_KEY = "mine-function-banner"
    @Volatile var hideBanner = false
        private set
    const val INDIVIDUAL = "mine_cards_individual"
    const val BLOCKED = "mine_cards_blocked_v1"
    @Volatile var enabled = false
        private set
    @Volatile var individual = false
        private set
    @Volatile var hidden: Set<String> = emptySet()
        private set
    @Volatile private var items: List<MineCardChoice> = emptyList()
    @Volatile private var issue = "个人功能区自动查询尚未完成"
    private val started = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private val scopes = ArrayList<WeakReference<Any>>()
    private var getScope: Method? = null
    private var invalidateScope: Method? = null
    private var title: Field? = null
    private var signature = ""

    fun load(prefs: SharedPreferences) {
        enabled = prefs.getBoolean(ENABLED, false)
        hideBanner = prefs.getBoolean(HIDE_BANNER, false)
        individual = prefs.getBoolean(INDIVIDUAL, false)
        hidden = MineCardsPolicy.decode(prefs.getString(BLOCKED, "").orEmpty())
    }

    fun setEnabled(prefs: SharedPreferences?, value: Boolean) {
        enabled = value
        prefs?.edit()?.putBoolean(ENABLED, value)?.apply()
        refresh()
    }

    fun setHideBanner(prefs: SharedPreferences?, value: Boolean) {
        hideBanner = value
        prefs?.edit()?.putBoolean(HIDE_BANNER, value)?.apply()
        refresh()
    }

    fun setIndividual(prefs: SharedPreferences?, value: Boolean) {
        individual = value
        prefs?.edit()?.putBoolean(INDIVIDUAL, value)?.apply()
        refresh()
    }

    fun setHidden(prefs: SharedPreferences?, key: String, value: Boolean) {
        hidden = if (value) hidden + key else hidden - key
        prefs?.edit()?.putString(BLOCKED, MineCardsPolicy.encode(hidden))?.apply()
        refresh()
    }

    fun choices(): List<MineCardChoice> = items.toList()
    fun status(): String = issue

    private fun rememberScope(composer: Any?) {
        val scope = composer?.let { getScope?.invoke(it) } ?: return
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
                .onFailure { LogUtil.warn("个人功能区刷新未完成: ${it.javaClass.simpleName}") }
        } }
    }

    internal fun render(target: MineCardsTarget, incoming: Any, incomingEntry: Any): Pair<Any, Any> {
        val shape = target.shape
        val incomingRows = shape.rows.get(incoming) as? List<*> ?: return incoming to incomingEntry
        val wrapper = incomingRows as? MineCardsRenderList
        val source = wrapper?.state ?: incoming
        val entry = wrapper?.entry ?: incomingEntry
        val rows = shape.rows.get(source) as? List<*> ?: return source to entry
        val ids = ArrayList<String?>()
        val names = ArrayList<String>()
        for (node in rows) {
            when {
                shape.functionType.isInstance(node) -> {
                    val item = shape.function.get(node) ?: error("个人功能项为空")
                    val field = title?.takeIf { it.declaringClass == shape.itemType }
                        ?: MineCardsContract.titleField(shape, item)?.also { title = it }
                        ?: error("个人功能标题字段缺失或不唯一")
                    val kind = shape.id.get(item) as? Enum<*>
                    ids.add(kind?.name?.takeUnless { it.contains("unknown", true) }?.let { "type:$it" })
                    names.add(field.get(item) as? String ?: "")
                }
                shape.moreType.isInstance(node) -> {
                    ids.add((shape.key.invoke(node) as? String)?.let { "native:$it" })
                    names.add(shape.moreTitle.get(node) as? String ?: "")
                }
                else -> { ids.add(null); names.add("") }
            }
        }
        val found = MineCardsPolicy.discover(ids, names)
        check(found.size == rows.size)
        items = found.filterNotNull()
        issue = if (rows.isEmpty()) "当前功能区尚未加载，请先进入“我的”主页"
            else "已读取当前功能区 ${items.size} 个按钮，推广横幅不计入按钮名单"
        val currentSignature = items.joinToString { "${it.key}=${it.title}" }
        if (currentSignature != signature) {
            signature = currentSignature
            LogUtil.info("个人功能区动态发现 | items=$signature")
        }
        val master = Hooks.gMasterOn
        val section = enabled
        val banner = hideBanner
        if (!master || !section && !banner) return source to entry
        val whole = MineCardsPolicy.hideAll(master, section, individual)
        val visible = if (whole) emptyList() else rows.filterIndexed { index, node ->
            val isBanner = banner && node != null && !shape.functionType.isInstance(node) &&
                !shape.moreType.isInstance(node) && shape.key.declaringClass.isInstance(node) &&
                shape.key.invoke(node) == BANNER_KEY
            !isBanner && !MineCardsPolicy.blocked(master, section, individual, hidden, found[index])
        }
        if (!whole && visible.size == rows.size) return source to entry
        val rendered = MineCardsRenderList(source, entry, visible)
        val output = MineCardsContract.withRows(shape, source, rendered)
        val outputEntry = if (visible.isEmpty()) target.emptyEntry.newInstance(false, false) else entry
        return output to outputEntry
    }

    @Suppress("DEPRECATION")
    internal fun discover(context: Context, loader: ClassLoader): MineCardsTarget? {
        val names = LinkedHashSet<String>()
        val info = context.applicationInfo
        for (path in (listOf(info.sourceDir) + info.splitSourceDirs.orEmpty()).distinct()) {
            val hasDex = ZipFile(path).use { zip -> zip.entries().asSequence().any { it.name.matches(Regex("classes(\\d+)?\\.dex")) } }
            if (!hasDex) continue
            val dex = DexFile(path)
            try {
                val entries = dex.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement()
                    if (name.startsWith("com.dragon.read.kmp.mine.page.ui.") && '$' !in name) names.add(name)
                }
            } finally { dex.close() }
        }
        return names.mapNotNull { name -> runCatching {
            MineCardsContract.target(Class.forName(name, false, loader))
        }.getOrNull() }.singleOrNull()
    }

    fun install(module: MainHook, loader: ClassLoader, context: Context?) {
        if (context == null || !started.compareAndSet(false, true)) return
        Thread({
            val result = runCatching { discover(context, loader) ?: error("个人功能区绘制契约缺失或不唯一") }
            main.post {
                result.onSuccess { target -> runCatching {
                    getScope = requireNotNull(ComposeUiContract.scopeGetter(target.method.parameterTypes[target.composerIndex]))
                    invalidateScope = getScope!!.returnType.getMethod("invalidate")
                    module.hook(target.method).setId("mineCardsDynamicItems")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(XposedInterface.Hooker { chain ->
                            if (Looper.myLooper() != Looper.getMainLooper()) return@Hooker chain.proceed()
                            val args = chain.args.toTypedArray()
                            val state = args[0] ?: return@Hooker chain.proceed()
                            val entry = args[target.entryIndex] ?: return@Hooker chain.proceed()
                            val output = runCatching {
                                rememberScope(args[target.composerIndex])
                                render(target, state, entry)
                            }.onFailure { error ->
                                items = emptyList()
                                issue = "功能区读取失败，保留原生显示"
                                LogUtil.error("个人功能区动态读取", error)
                            }.getOrNull() ?: return@Hooker chain.proceed()
                            args[0] = output.first
                            args[target.entryIndex] = output.second
                            args[target.flagsIndex] = (args[target.flagsIndex] as Int) or 1
                            chain.proceed(args)
                        })
                    issue = "查询已就绪，请先进入一次“我的”主页加载功能区"
                    LogUtil.info("个人功能区自动查询命中 | method=${target.method} | item=${target.shape.itemType.name}")
                }.onFailure { error ->
                    issue = "功能区屏蔽未安装，保留原生显示"
                    LogUtil.error("个人功能区安装", error)
                } }.onFailure { error ->
                    issue = "未识别当前版本功能区，保留原生显示"
                    LogUtil.error("个人功能区自动查询", error)
                }
            }
        }, "KEJIYU-MineCardsQuery").apply { isDaemon = true; start() }
    }
}
