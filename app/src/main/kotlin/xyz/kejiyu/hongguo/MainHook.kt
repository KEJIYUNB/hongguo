package xyz.kejiyu.hongguo

import android.util.Log
import android.os.SystemClock
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import xyz.kejiyu.hongguo.hooks.Hooks
import xyz.kejiyu.hongguo.hooks.HostLoader
import xyz.kejiyu.hongguo.hooks.AutoClose
import xyz.kejiyu.hongguo.hooks.CloudControlUnlock
import xyz.kejiyu.hongguo.hooks.BackgroundAudioOnly
import xyz.kejiyu.hongguo.hooks.ListenModeUnlock
import xyz.kejiyu.hongguo.hooks.StartupManualPlayback
import xyz.kejiyu.hongguo.hooks.StartupHistory
import xyz.kejiyu.hongguo.hooks.StartupNavigation
import xyz.kejiyu.hongguo.hooks.CouponPopupBlock
import xyz.kejiyu.hongguo.hooks.PugcFilter

class MainHook : XposedModule() {

    companion object {
        private const val TAG = "ZongHe"
        @Volatile private var currentProcessName: String = ""
        private const val DEMO_PACKAGE = "xyz.kejiyu.hongguo"

        private val TARGET_PACKAGES = setOf(
            "com.phoenix.read",
            "com.phoenix.read.oversea.gp",
        )
    }

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        val startedAt = SystemClock.elapsedRealtime()
        currentProcessName = param.processName ?: ""
        if (currentProcessName.substringBefore(':') in TARGET_PACKAGES) {
            runCatching { HostCrashReporter.install(this, currentProcessName.substringBefore(':'), currentProcessName) }
        }
        LogUtil.init(param.processName)
        LogUtil.info("════════════════ 模块加载 ════════════════")
        LogUtil.info("阶段=onModuleLoaded | process=${param.processName ?: "(null)"} | systemServer=${param.isSystemServer}")
        LogUtil.info("框架=$frameworkName | frameworkVersion=$frameworkVersion | apiVersion=$apiVersion")
        LogUtil.info("模块版本=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) | build=${BuildConfig.DIAGNOSTIC_BUILD_ID} | targetPackages=${TARGET_PACKAGES.joinToString()}")
        LogUtil.info("模块文件=${moduleSource()}")
        LogUtil.info("日志路径=${LogUtil.getFilePath()}")
        LogUtil.info("模块加载回调耗时=${SystemClock.elapsedRealtime() - startedAt}ms")
        LogUtil.info("════════════════ 模块就绪 ════════════════")
        log(Log.INFO, TAG, "模块已加载 | 进程=${param.processName} | API=${apiVersion}")

    }

    private fun moduleSource(): String = runCatching {
        val location = MainHook::class.java.protectionDomain?.codeSource?.location
        if (location == null) return@runCatching "unknown"
        val file = java.io.File(location.toURI())
        val time = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date(file.lastModified()))
        "${file.absolutePath} | 大小=${file.length()} | 修改时间=$time"
    }.getOrElse { "unknown:${it.javaClass.simpleName}" }

    override fun onPackageLoaded(param: XposedModuleInterface.PackageLoadedParam) {
        val startedAt = SystemClock.elapsedRealtime()
        val pkg = param.packageName
        if (pkg !in TARGET_PACKAGES && pkg != DEMO_PACKAGE) return

        LogUtil.info("════════════════ 包加载事件 ════════════════")
        LogUtil.info("阶段=onPackageLoaded | package=$pkg | process=$currentProcessName | firstPackage=${param.isFirstPackage}")
        val cl = param.defaultClassLoader
        if (cl == null) {
            LogUtil.warn("包加载中止 | package=$pkg | 原因=defaultClassLoader为空")
            return
        }
        LogUtil.info("默认ClassLoader=${cl.javaClass.name} | identity=${System.identityHashCode(cl)}")

        if (pkg == DEMO_PACKAGE) {
            LogUtil.info("开始安装模块自身演示Hook")
            try { Hooks.installDemoHooks(this, cl); LogUtil.info("模块自身演示Hook安装完成") }
            catch (e: Exception) { LogUtil.error("演示 Hook 失败", e) }
        }
        if (pkg in TARGET_PACKAGES) {
            LogUtil.info("目标包已识别 | package=$pkg | 下一阶段=onPackageReady")
        }
        LogUtil.info("包加载事件处理耗时=${SystemClock.elapsedRealtime() - startedAt}ms")
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        val startedAt = SystemClock.elapsedRealtime()
        val pkg = param.packageName
        if (pkg !in TARGET_PACKAGES && pkg != DEMO_PACKAGE) return

        LogUtil.info("════════════════ 包就绪事件 ════════════════")
        LogUtil.info("阶段=onPackageReady | package=$pkg | process=$currentProcessName | mainProcess=${currentProcessName == pkg}")
        LogUtil.info("ClassLoader=${param.classLoader.javaClass.name} | identity=${System.identityHashCode(param.classLoader)}")
        LogUtil.info("AppComponentFactory=${param.appComponentFactory?.javaClass?.name ?: "(null)"}")

        if (pkg in TARGET_PACKAGES) {
            val proc = currentProcessName
            val isWebViewSandbox = proc.contains(":sandboxed_process") ||
                proc.contains(":privileged_process") ||
                proc.contains(":renderer")
            if (isWebViewSandbox) {
                LogUtil.info("业务Hook已跳过 | 原因=WebView沙箱或渲染进程 | process=$proc")
                return
            }
            HostLoader.report(param.classLoader, pkg, proc)
            if (!HostLoader.usable(param.classLoader)) {
                LogUtil.warn("业务Hook已跳过 | 原因=当前实例ClassLoader无法解析宿主业务类，疑似另一个框架实例已接管本进程 | package=$pkg | process=$proc | loader=${param.classLoader.javaClass.name}@${System.identityHashCode(param.classLoader)}")
                return
            }
            LogUtil.info("业务Hook开始安装 | package=$pkg | process=$proc | mainProcess=${proc == pkg}")
            try {
                HostCrashReporter.install(this, pkg, proc)
                Hooks.gPkg = pkg
                xyz.kejiyu.hongguo.hooks.LiquidGlassBar.install(this, param.classLoader)
                xyz.kejiyu.hongguo.hooks.LiquidGlassButtons.install(this)
                StartupNavigation.install(this, param.classLoader, pkg, proc)
                PugcFilter.install(this, param.classLoader, pkg)
                StartupManualPlayback.install(this, param.classLoader, pkg, proc)
                AutoClose.install(this, pkg, proc)
                CouponPopupBlock.install(this, param.classLoader, pkg, proc)
                StartupHistory.install(this, param.classLoader, pkg)
                CloudControlUnlock.install(this, param.classLoader, pkg, proc)
                ListenModeUnlock.install(this, param.classLoader, pkg, proc)
                BackgroundAudioOnly.install(this, param.classLoader, pkg, proc)
                Hooks.installBusinessHooks(this, param.classLoader, pkg)
                LogUtil.info("业务Hook安装已提交 | package=$pkg | 等待DEX后台解析/缓存校验 | duration=${SystemClock.elapsedRealtime() - startedAt}ms")
                LogUtil.diagDump(true)
            } catch (e: Throwable) {
                LogUtil.error("业务 Hook 安装失败", e)
            }
        }
        LogUtil.info("包就绪事件处理完成 | package=$pkg | totalDuration=${SystemClock.elapsedRealtime() - startedAt}ms")
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        LogUtil.info("system_server启动事件 | process=$currentProcessName | param=${param.javaClass.name}")
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        LogUtil.info("热重载开始 | process=$currentProcessName | param=${param.javaClass.name}")
        LogUtil.diagDump(true)
        return true
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        LogUtil.info("热重载完成 | process=$currentProcessName | oldHookHandles=${param.oldHookHandles.size}")
        LogUtil.diagDump(true)
    }
}
