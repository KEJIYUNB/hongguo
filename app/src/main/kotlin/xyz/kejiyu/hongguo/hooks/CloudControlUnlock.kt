package xyz.kejiyu.hongguo.hooks

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object CloudControlUnlock {
    const val PREF = "experimental_unlock_cloud_control"
    private const val PACKAGE = "com.phoenix.read"
    private const val VERSION = CnHost.CODE
    private const val PUBLISH = "u57.i"
    private const val DANMAKU = "com.dragon.read.video.danmaku.i"
    private const val SERVICE = "com.dragon.read.component.biz.impl.community.service."
    private val installed = ConcurrentHashMap.newKeySet<String>()
    private val videoKinds = setOf("ShortSeriesPlay", "MotionComic", "PUGC", "TelePlay", "Movie")
    @Volatile var enabled = false

    internal fun active(): Boolean {
        if (Hooks.gPkg != PACKAGE) return false
        if (Hooks.gPrefs == null) {
            val context = runCatching {
                Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Context
            }.getOrNull() ?: return false
            if (context.packageName != PACKAGE) return false
            Hooks.initPrefs(context)
        }
        return Hooks.gMasterOn && enabled && Hooks.gTargetVersionCode == VERSION
    }

    private fun predicate(owner: Class<*>, name: String, static: Boolean, vararg args: Class<*>): Method =
        owner.getDeclaredMethod(name, *args).apply {
            require(returnType == Boolean::class.javaPrimitiveType && Modifier.isStatic(modifiers) == static)
            isAccessible = true
        }

    fun install(module: MainHook, loader: ClassLoader, pkg: String, process: String) {
        if (pkg != PACKAGE || process != pkg || Application.getProcessName() != process) return
        val key = "$pkg@${System.identityHashCode(loader)}"
        if (!installed.add(key)) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        val ready = AtomicBoolean(false)
        try {
            val comment = Class.forName(SERVICE + "r0", false, loader)
            val publish = Class.forName(PUBLISH, false, loader)
            val danmaku = Class.forName(DANMAKU, false, loader)
            val service = Class.forName(SERVICE + "o1", false, loader)
            val content = Class.forName("seriessdk.com.dragon.read.saas.rpc.model.VideoContentType", false, loader)
            require(content.isEnum && requireNotNull(content.enumConstants).map { (it as Enum<*>).name }.containsAll(videoKinds))
            val preferences = danmaku.getDeclaredField("b").apply { isAccessible = true }
            require(Modifier.isStatic(preferences.modifiers) && preferences.type == SharedPreferences::class.java)
            val allow = listOf(predicate(comment, "d", false), predicate(comment, "t", false),
                predicate(danmaku, "a", true, String::class.java), predicate(danmaku, "k", true))
            val block = listOf(predicate(publish, "c0", false), predicate(publish, "h0", false))
            val user = predicate(danmaku, "j", true)
            val series = predicate(service, "P", false, String::class.java, content, java.lang.Integer::class.java)
            for (method in allow + block + listOf(user, series)) {
                handles += module.hook(method).setId("cloudUnlock_${method.declaringClass.name}_${method.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        if (!ready.get() || !active()) chain.proceed()
                        else when (method) {
                            user -> {
                                val prefs = runCatching { preferences.get(null) as? SharedPreferences }.getOrNull()
                                if (prefs == null || prefs.contains("key_enable_danmaku_by_user")) chain.proceed() else true
                            }
                            series -> {
                                val id = chain.getArg(0) as? String
                                val kind = chain.getArg(1) as? Enum<*>
                                if (id.isNullOrBlank() || kind?.name !in videoKinds) chain.proceed() else true
                            }
                            in block -> false
                            else -> true
                        }
                    })
            }
            ready.set(true)
            LogUtil.info("解除云控已安装 | package=$pkg | target=$VERSION | gates=${handles.size} | 默认关闭，本开关单独控制")
        } catch (error: Throwable) {
            ready.set(false)
            handles.forEach { runCatching { it.unhook() } }
            installed.remove(key)
            LogUtil.warn("解除云控未安装，保留原生行为 | ${error.javaClass.simpleName}: ${error.message}")
        }
    }
}
