package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.BuildConfig
import xyz.kejiyu.hongguo.UpdateChecker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal object DexBootstrap {
    private val main = Handler(Looper.getMainLooper())
    private val sessions = ConcurrentHashMap<String, Session>()
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "KEJIYU-DexResolver").apply { isDaemon = true }
    }

    fun start(module: MainHook, loader: ClassLoader, pkg: String) {
        val process = Application.getProcessName()
        val key = "$pkg|$process"
        val session = Session(module, loader, pkg)
        if (sessions.putIfAbsent(key, session) != null) {
            LogUtil.info("DEX启动：跳过重复安装请求 | $key")
            return
        }
        Hooks.gPkg = pkg
        Hooks.gNames = TargetNames.namesFor(pkg, null, loader)
        session.observe()
        val current = runCatching {
            Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Context
        }.getOrNull()
        if (current != null) session.accept(current)
        main.postDelayed({ session.install(null, "Context等待超时，使用固定配置") }, 6000L)
        LogUtil.info("DEX启动：入口已接通 | package=$pkg | process=$process")
    }

    fun scanPromptPending(): Boolean = sessions.values.any { it.promptPending() }

    private class Session(val module: MainHook, val loader: ClassLoader, val pkg: String) {
        private val started = AtomicBoolean(false)
        private val installed = AtomicBoolean(false)
        private val observers = java.util.concurrent.CopyOnWriteArrayList<XposedInterface.HookHandle>()
        private val ui = DexScanDialog {
            if (installed.get()) releaseObservers()
            main.postDelayed({ checkUpdateIfReady() }, 450L)
        }
        private val progress = DexScanProgress { snapshot -> main.post { ui.render(snapshot) } }

        fun promptPending(): Boolean = ui.pending

        private fun releaseObservers() {
            for (handle in observers) runCatching { handle.unhook() }
            observers.clear()
        }

        private fun checkUpdateIfReady() {
            val act = Hooks.gCurrentActivity ?: return
            if (ui.pending || act.packageName != pkg || act.isFinishing || act.isDestroyed) return
            UpdateChecker.checkTargetUpdate(act.applicationContext, pkg, BuildConfig.VERSION_NAME) { latest ->
                val current = Hooks.gCurrentActivity
                if (!ui.pending && latest != null && current != null && current.packageName == pkg &&
                    !current.isFinishing && !current.isDestroyed && current.hasWindowFocus()) {
                    Hooks.showTargetUpdatePrompt(current, latest)
                }
            }
        }

        fun observe() {
            try {
                val method = Application::class.java.getDeclaredMethod("attach", Context::class.java)
                observers += module.hook(method).setId("dexBootstrapAttach_$pkg")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val result = chain.proceed()
                        ((chain.thisObject as? Application) ?: (chain.getArg(0) as? Context))?.let { accept(it) }
                        result
                    })
            } catch (e: Throwable) {
                LogUtil.warn("DEX启动：attach监听失败 ${e.javaClass.simpleName}: ${e.message}")
            }
            for (method in Instrumentation::class.java.declaredMethods.filter {
                it.name in setOf("callApplicationOnCreate", "callActivityOnCreate", "callActivityOnResume", "callActivityOnPause", "callActivityOnDestroy") && it.parameterCount > 0
            }) {
                try {
                    observers += module.hook(method).setId("dexBootstrap_${method.name}_${method.parameterCount}_$pkg")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(XposedInterface.Hooker { chain ->
                            val result = chain.proceed()
                            val context = chain.getArg(0) as? Context
                            if (context?.packageName == pkg) {
                                if (context is Activity && method.name == "callActivityOnResume") {
                                    Hooks.gCurrentActivity = context
                                    ui.onResume(context)
                                }
                                if (context is Activity && method.name in setOf("callActivityOnPause", "callActivityOnDestroy")) {
                                    ui.onPause(context, method.name == "callActivityOnDestroy")
                                } else {
                                    accept(context)
                                }
                            }
                            result
                        })
                } catch (e: Throwable) {
                    LogUtil.warn("DEX启动：生命周期监听失败 ${method.name}: ${e.message}")
                }
            }
        }

        fun accept(context: Context) {
            if (context.packageName != pkg || installed.get() || !started.compareAndSet(false, true)) return
            val app = context.applicationContext ?: context
            progress.begin("正在准备后台适配任务")
            main.postDelayed({
                val snapshot = progress.snapshot
                if (!installed.get() && !snapshot.terminal) {
                    LogUtil.warn("DEX启动：查询超过20秒仍未返回，隐藏等待弹窗但保留后台查询与结果提示 | phase=${snapshot.phase} | stage=${snapshot.title} | completed=${snapshot.completed}/${snapshot.total}")
                    ui.hideForBackground()
                }
            }, 20000L)
            worker.execute {
                runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
                val begin = SystemClock.elapsedRealtime()
                val base = TargetNames.namesFor(pkg, null, loader)
                val resolved = try {
                    val info = app.packageManager.getPackageInfo(pkg, 0)
                    val version = info.versionName.orEmpty().trim().substringBefore(' ')
                    DexAutoResolver.resolve(app, pkg, version, info.longVersionCode, loader, base, module.moduleApplicationInfo, progress)
                } catch (e: Throwable) {
                    progress.fail("${e.javaClass.simpleName}: ${e.message}")
                    LogUtil.error("DEX启动：后台解析异常，回退固定配置", e)
                    base
                }
                LogUtil.info("DEX启动：解析返回 | profile=${resolved.profileId} | duration=${SystemClock.elapsedRealtime() - begin}ms")
                Hooks.gNames = resolved
                LogUtil.info("DEX启动：名称提前发布 | profile=${resolved.profileId} | glassFrame=${resolved.glassFrameClass} | glassTab=${resolved.glassTabListMethod}")
                main.post {
                    ui.render(progress.snapshot)
                    install(resolved, "后台解析完成")
                }
            }
        }

        fun install(names: TargetNames.Names?, reason: String) {
            if (Looper.myLooper() != Looper.getMainLooper()) {
                main.post { install(names, reason) }
                return
            }
            if (names == null && reason.startsWith("Context") && started.get()) return
            if (!installed.compareAndSet(false, true)) {
                if (names != null) LogUtil.info("DEX启动：当前进程已安装，不重复挂钩；扫描缓存留待下次启动")
                return
            }
            try {
                val profile = names ?: TargetNames.namesFor(pkg, null, loader)
                LogUtil.info("DEX启动：开始安装业务Hook | profile=${profile.profileId} | reason=$reason")
                Hooks.installBusinessHooksInternal(module, loader, pkg, profile)
                val act = Hooks.gCurrentActivity
                if (act != null && act.packageName == pkg && !act.isFinishing && !act.isDestroyed) {
                    Hooks.initPrefs(act.applicationContext)
                    Hooks.ensureReceiver(act.applicationContext)
                    Hooks.createNotification(act.applicationContext)
                    Hooks.scheduleSettingsEntryInjection(act)
                    Hooks.scheduleStartupUiApply(act)
                }
                LogUtil.info("DEX启动：业务Hook安装完成 | profile=${profile.profileId}")
                if (!ui.pending) checkUpdateIfReady()
            } catch (e: Throwable) {
                LogUtil.error("DEX启动：业务Hook安装失败，不重复安装避免叠加", e)
            } finally {
                if (!ui.pending) releaseObservers()
            }
        }
    }
}
