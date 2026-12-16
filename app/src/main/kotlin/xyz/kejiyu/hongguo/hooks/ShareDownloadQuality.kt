package xyz.kejiyu.hongguo.hooks

import android.app.Dialog
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object ShareDownloadQuality {
    private const val CATALOG = "com.dragon.read.component.shortvideo.impl.moredialog.download."
    private const val SERVICE = "com.dragon.read.component.download.impl.video."
    private val grades = listOf("L_Standard", "Standard", "High", "H_High", "SuperHigh", "ExtremelyHigh", "ExtremelyHighPlus", "TwoK", "FourK", "EightK")
    private val labels = listOf("240P", "360P", "480P", "540P", "720P", "1080P", "1080P+", "2K", "4K", "8K")
    internal fun rank(name: String) = grades.indexOf(name)
    internal fun label(name: String) = labels.getOrNull(rank(name))
    private class Preference(val adapter: WeakReference<Any>, val series: String, val grade: Enum<*>) {
        val until = SystemClock.elapsedRealtime() + 180000L
        var dialog: WeakReference<Dialog>? = null
    }
    private val launching = ThreadLocal<Preference>()
    private var pending: Preference? = null
    var ready = false
        private set

    fun launch(adapter: Any, series: String, grade: Enum<*>?, open: () -> Unit) {
        pending = null
        if (grade == null || !ready) return open()
        val request = Preference(WeakReference(adapter), series, grade)
        launching.set(request)
        try {
            open()
            if (request.dialog?.get()?.isShowing == true) pending = request
            else Hooks.gCurrentActivity?.let { Toast.makeText(it, "本次选集使用红果默认画质", Toast.LENGTH_SHORT).show() }
        } finally { launching.remove() }
    }

    private fun get(owner: Any, field: String) = owner.javaClass.getField(field).get(owner)

    internal fun eligible(current: String, requested: String, available: Collection<String>): Boolean =
        rank(requested) >= 0 && rank(requested) <= rank(current) && requested in available

    private fun replace(task: Any, grade: Enum<*>): Any {
        val original = get(task, "b") as? Enum<*> ?: return task
        if (original === grade || grade.declaringJavaClass != original.declaringJavaClass) return task
        val variant = get(task, "a") ?: return task
        val model = get(variant, "a") ?: return task
        if (model.javaClass.name != "com.ss.ttvideoengine.model.VideoModel") return task
        val available = model.javaClass.getMethod("getSupportResolutions").invoke(model) as? Array<*> ?: return task
        if (!eligible(original.name, grade.name, available.filterIsInstance<Enum<*>>().map { it.name })) return task
        val info = model.javaClass.getMethod("getVideoInfoList").invoke(model) as? List<*> ?: return task
        if (info.none { it != null && it.javaClass.getMethod("getResolution").invoke(it) === grade }) return task
        val metadata = get(task, "c")
        val full = task.javaClass.constructors.singleOrNull { it.parameterTypes.contentEquals(arrayOf(variant.javaClass,grade.declaringJavaClass,Map::class.java)) }
        if (full != null && metadata is Map<*,*>) return full.newInstance(variant,grade,metadata)
        if (metadata != null && (metadata !is Map<*,*> || metadata.isNotEmpty())) return task
        return task.javaClass.getConstructor(variant.javaClass,grade.declaringJavaClass).newInstance(variant,grade)
    }

    private fun changedArgs(chain: XposedInterface.Chain, cn: Boolean): Array<Any?>? {
        val choice = pending ?: return null
        val dialog = choice.dialog?.get()
        if (dialog == null || !dialog.isShowing || SystemClock.elapsedRealtime() > choice.until || !Hooks.gMasterOn) {
            pending = null
            return null
        }
        val bound = choice.adapter.get() ?: return null
        val host = dialog.javaClass.declaredFields.singleOrNull { it.type.name == if (cn) "mw4.g" else "cm4.d" } ?: return null
        if (host.apply { isAccessible = true }.get(dialog) !== bound) return null
        val detail = chain.getArg(2) ?: return null
        val data = get(detail,"videoData") ?: return null
        val series = (get(data,"seriesIdStr") as? String)?.takeIf { it.isNotBlank() } ?: get(data,"seriesId").toString()
        if (series != choice.series) return null
        val config = get(data,"downloadConfig")
        if (config != null && get(config,"canDownload") != true) return null
        val tasks = chain.getArg(3) as? List<*> ?: return null
        val type = if (cn) "nu4.d" else "ok4.c"
        if (tasks.isEmpty() || tasks.any { it?.javaClass?.name != type }) return null
        pending = null
        val selected = tasks.map { replace(requireNotNull(it), choice.grade) }
        val retained = selected.count { get(it,"b") !== choice.grade }
        if (retained > 0) Toast.makeText(dialog.context, "$retained 集保留红果原生画质", Toast.LENGTH_SHORT).show()
        if (tasks.indices.all { tasks[it] === selected[it] }) return null
        val args = chain.args.toTypedArray()
        args[3] = selected
        return args
    }

    fun install(module: MainHook, loader: ClassLoader, cn: Boolean) {
        runCatching {
            val catalog = Class.forName(CATALOG + "a", false, loader)
            val show = catalog.getMethod("show")
            check(show.declaringClass.name.startsWith("com.dragon.read."))
            val service = Class.forName(SERVICE + if (cn) "NativeVideoDownloadServiceImpl" else "VideoDownloadServiceImpl", false, loader)
            val method = service.declaredMethods.single { m ->
                val p = m.parameterTypes
                m.name == "checkBeforeDownload" && m.returnType == Void.TYPE && !Modifier.isStatic(m.modifiers) &&
                    p.size == 6 && p[0] == Context::class.java && p[1] == String::class.java && p[2].simpleName == "SaaSVideoDetailData" && p[3] == List::class.java
            }
            module.hook(show).setId("seriesCatalogWindow").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val result = chain.proceed()
                    val dialog = chain.thisObject as? Dialog
                    if (dialog != null && (dialog.javaClass.name == CATALOG + "a" || dialog.javaClass.name == CATALOG + "kmp.c")) {
                        pending = null
                        launching.get()?.dialog = WeakReference(dialog)
                    }
                    result
                })
            module.hook(method).setId("seriesCatalogQuality").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val args = if (Looper.myLooper() == Looper.getMainLooper() && pending != null) runCatching { changedArgs(chain, cn) }
                        .onFailure { LogUtil.warn("原生下载保留默认画质: ${it.javaClass.simpleName}") }.getOrNull() else null
                    if (args == null) chain.proceed() else chain.proceed(args)
                })
            ready = true
        }.onFailure { LogUtil.warn("原生选集未提供可确认的画质选择路径: ${it.javaClass.simpleName}") }
    }
}
