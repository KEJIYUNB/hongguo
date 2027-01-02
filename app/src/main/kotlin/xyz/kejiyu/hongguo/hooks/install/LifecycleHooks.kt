package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.BuildConfig
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook
import xyz.kejiyu.hongguo.UpdateChecker

internal fun Hooks.installCnSeriesBottomReserveHooks(module: MainHook) {
    if (!isCnPlayerLayout()) return
    runCatching {
        val method = View::class.java.getDeclaredMethod("setLayoutParams", ViewGroup.LayoutParams::class.java)
        module.hook(method).setId("cnSeriesBottomReserveLayoutParams")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
                val view = chain.thisObject as? View
                if (view != null && Looper.myLooper() == Looper.getMainLooper() && gInternalViewMutation.get() != true &&
                    CnSeriesBottomReserve.isTracked(view)) {
                    CnSeriesBottomReserve.onNativeLayoutParams(view, chain.getArg(0) as? ViewGroup.LayoutParams,
                        cnSeriesBottomReserveActive(),
                        preserveViewport = preserveCnSeriesViewportOnPause())
                }
                chain.proceed()
            })
        LogUtil.info("国版选集底部预留回收已安装 | 播放区域和手势区域同步，暂停恢复原生边距")
    }.onFailure { LogUtil.warn("国版选集预留回收未安装: $it") }
}

internal fun Hooks.installLifecycleSettingsHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
    fun ham(clazz: Class<*>, methodName: String, hookId: String, block: (XposedInterface.Chain) -> Any?) {
        clazz.declaredMethods.filter { it.name == methodName }.forEachIndexed { i, m ->
            try {
                module.hook(m).setId("${hookId}_$i").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> block(chain) })
            } catch (_: Exception) {}
        }
    }
    fun hac(clazz: Class<*>, hookId: String, block: (XposedInterface.Chain) -> Any?) {
        clazz.declaredConstructors.forEachIndexed { i, c ->
            try {
                module.hook(c).setId("${hookId}_$i").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> block(chain) })
            } catch (_: Exception) {}
        }
    }

    try {
        val c = Class.forName("android.app.Activity", false, classLoader)
        module.hook(c.getDeclaredMethod("onCreate", android.os.Bundle::class.java)).setId("oc").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
            LogUtil.incr("onCreate")
            val a = chain.thisObject as? Activity

            try {
                if (a != null) {

                    if (gCurrentActivity !== a) stopPeriodicScan()
                    gCurrentActivity = a
                    initPrefs(a.applicationContext)
                    appCtx = a.applicationContext
                    ensureReceiver(a.applicationContext)
                }
            } catch (_: Exception) {}
            val result = chain.proceed()
            try {
                if (a != null) {
                    applyStatusBarPolicy(a)
                    applyNavigationBarPolicy(a)
                    createNotification(a)
                }
            } catch (_: Exception) {}
            result
        })
        LogUtil.info("  ✓ onCreate")
        module.hook(c.getDeclaredMethod("onStart")).setId("ost").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
            val a = chain.thisObject as? Activity
            val result = chain.proceed()
            onRecoverySafetyActivityStarted(a)
            result
        })
        LogUtil.info("  ✓ onStart")
        module.hook(c.getDeclaredMethod("onResume")).setId("or").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
            LogUtil.incr("onResume")
            val a = chain.thisObject as? Activity
            if (gCurrentActivity !== a) stopPeriodicScan()
            gCurrentActivity = a
            gAppForeground = true
            runCatching { BackgroundAudioOnly.onForeground() }
            StatusScreenRules.changed()

            scheduleSettingsEntryInjection(a)

            try {
                if (a != null) {
                    if (a.packageName == TargetNames.CN_PACKAGE || a.packageName == TargetNames.OVERSEA_PACKAGE) {
                        val moduleVersion = BuildConfig.VERSION_NAME
                        UpdateChecker.checkTargetUpdate(a, a.packageName, moduleVersion) { latest ->
                            if (!latest.isNullOrBlank()) {
                                mainHandler.postDelayed({
                                    if (gCurrentActivity === a && !a.isFinishing && !a.isDestroyed) {
                                        showTargetUpdatePrompt(a, latest)
                                    }
                                }, 350L)
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
            try {
                if (a != null) {
                    initPrefs(a.applicationContext)
                    appCtx = a.applicationContext
                    ensureReceiver(a.applicationContext)
                }
            } catch (_: Exception) {}
            val result = chain.proceed()
            try {
                if (a != null) {
                    applyStatusBarPolicy(a)
                    applyNavigationBarPolicy(a)
                    createNotification(a)
                }
            } catch (_: Exception) {}
            mainHandler.postDelayed({
                if (a != null && gCurrentActivity === a && !a.isFinishing && !a.isDestroyed) {
                    scanAllWindows()
                    applyStatusBarPolicy(a)
                    applyNavigationBarPolicy(a)
                }
            }, 400)
            startPeriodicScan()
            LogUtil.diagDump()
            result
        })
        LogUtil.info("  ✓ onResume")
        module.hook(c.getDeclaredMethod("onPause")).setId("op").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
            val a = chain.thisObject as? Activity
            if (gCurrentActivity === a) {
                if (gAppForeground) {
                    gAppForeground = false
                    LogUtil.info("窗口失焦前停用暂停恢复 | activity=${a?.javaClass?.simpleName} | videoPaused=$gVideoPaused")
                }
                stopPeriodicScan(pausing = a)
            }
            val result = chain.proceed()
            mainHandler.postDelayed({
                try {

                    if (a != null && a.hasWindowFocus() && !a.isFinishing) refreshVideoPauseState("activity-onPause")
                } catch (_: Throwable) {}
            }, 120L)
            result
        })
        LogUtil.info("  ✓ onPause")
        module.hook(c.getDeclaredMethod("onStop")).setId("osp").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
            val a = chain.thisObject as? Activity
            val result = chain.proceed()
            if (a != null && gCurrentActivity === a) {
                gAppForeground = false
                runCatching { BackgroundAudioOnly.onBackground() }
                if (!keepPausedViewport(a)) {
                    runCatching { performFullUiRefresh() }
                    runCatching { requestUiRefresh() }
                }
                LogUtil.info("应用进入后台 | activity=${a.javaClass.simpleName} | videoPaused=$gVideoPaused")
            }
            onRecoverySafetyActivityStopped()
            result
        })
        LogUtil.info("  ✓ onStop")
    } catch (e: Exception) { LogUtil.error("lifecycle", e) }

    if (pkg == TargetNames.CN_PACKAGE || pkg == TargetNames.OVERSEA_PACKAGE) {
        installRootSettingsEntry(module, classLoader)
        runCatching { SidebarSettingsEntry.install(module, classLoader) }
            .onFailure { LogUtil.warn("首页侧栏模块设置入口未安装: ${it.javaClass.simpleName}") }
    }
    val settingsSpec = nativeSettingsSpec()
    var nativeSettingsListHookCount = 0
    for ((classIndex, settingsClassName) in listOf(
        "com.dragon.read.component.biz.impl.mine.settings.SettingsActivity",
        "com.dragon.read.component.biz.impl.mine.settings.KmpSettingsActivity",
    ).withIndex()) {
        try {
            val settingsClass = Class.forName(settingsClassName, false, classLoader)
            settingsClass.declaredMethods
                .filter {
                    java.util.List::class.java.isAssignableFrom(it.returnType) &&
                        it.parameterCount <= 2 &&
                        !java.lang.reflect.Modifier.isStatic(it.modifiers) &&
                        (settingsSpec.listMethods.isEmpty() || it.name in settingsSpec.listMethods)
                }
                .forEachIndexed { methodIndex, method ->
                    module.hook(method)
                        .setId("nativeSettingsList_${classIndex}_$methodIndex")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(Hooker { chain ->
                            val result = chain.proceed()
                            injectNativeSettingsList(result, classLoader, settingsSpec)
                            result
                        })
                    nativeSettingsListHookCount++
                    LogUtil.info("  ✓ native settings list $settingsClassName.${method.name}/${method.parameterCount} -> ${settingsSpec.itemClass}")
                }
        } catch (_: Throwable) {}
    }

    if (settingsSpec.clickClass.isNotBlank()) try {
        val clickClass = Class.forName(settingsSpec.clickClass, false, classLoader)
        clickClass.declaredMethods.filter { it.name == "onClick" }.forEachIndexed { index, method ->
            module.hook(method)
                .setId("nativeSettingsClick_$index")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    val host = chain.thisObject
                    if (host != null && boundSettingsTitle(host) == "模块设置") {
                        LogUtil.info("点击原生模块设置项 | ${settingsSpec.clickClass}")
                        mainHandler.post { showPanel(gSettingsActivity ?: gCurrentActivity) }
                        null
                    } else chain.proceed()
                })
        }
        LogUtil.info("  ✓ native settings click ${settingsSpec.clickClass}")
    } catch (e: Throwable) {
        LogUtil.warn("  ${settingsSpec.clickClass} 设置点击 Hook 失败: $e")
    }

    settingsSpec.checkedClass?.let { checkedClassName ->
        try {
            val checkedClass = Class.forName(checkedClassName, false, classLoader)
            checkedClass.declaredMethods.filter { it.name == "onCheckedChanged" }.forEachIndexed { index, method ->
                module.hook(method)
                    .setId("nativeSettingsChecked_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        val host = chain.thisObject
                        if (host != null && boundSettingsTitle(host) == "模块设置") {
                            val checked = try { chain.getArg(1) as? Boolean } catch (_: Throwable) { null }
                            if (checked != null) {
                                setMasterEnabled(checked, appCtx, "native-settings")
                                LogUtil.info("原生设置项同步模块总开关 -> $checked")
                            }
                        }
                        chain.proceed()
                    })
            }
            LogUtil.info("  ✓ native settings checked $checkedClassName")
        } catch (e: Throwable) {
            LogUtil.warn("  $checkedClassName 设置开关 Hook 失败: $e")
        }
    }

    if (nativeSettingsListHookCount == 0) {
        LogUtil.warn("  原生设置列表 Hook 未找到 | profile=${gNames.profileId} | methods=${settingsSpec.listMethods}")
    }

    var settingsHookCount = 0
    for ((index, settingsClassName) in listOf(
        "com.dragon.read.component.biz.impl.mine.settings.SettingsActivity",
        "com.dragon.read.component.biz.impl.mine.settings.KmpSettingsActivity",
    ).withIndex()) {
        try {
            val c = Class.forName(settingsClassName, false, classLoader)
            module.hook(c.getDeclaredMethod("onCreate", android.os.Bundle::class.java))
                .setId("st$index")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    val a = chain.thisObject as? Activity
                    gSettingsActivity = a
                    val r = chain.proceed()
                    if (a != null) scheduleSettingsEntryInjection(a)
                    r
                })
            settingsHookCount++
            LogUtil.info("  ✓ settings $settingsClassName")
        } catch (_: Throwable) {}
    }
    if (settingsHookCount == 0) LogUtil.warn("  设置页 Activity 未找到")

    try {
        val hClass = Class.forName(gNames.oledBright, false, classLoader)
        module.hook(hClass.getDeclaredMethod(gNames.oledApplyMethod, java.util.List::class.java)).setId("oled").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
            if (!gMasterOn || !gOledProtectOn) return@Hooker chain.proceed()
            try {
                val list = chain.getArg(0) as? java.util.List<*>
                if (list != null && list.isNotEmpty()) {
                    val filtered = list.filter { it == null || !isBrightnessAction(it) }
                    if (filtered.size < list.size) {
                        LogUtil.incr("oledBrightBlock")
                        val na = (chain.args as Array<Any?>).copyOf()
                        na[0] = java.util.ArrayList(filtered)
                        return@Hooker chain.proceed(na)
                    }
                }
            } catch (_: Exception) {}
            chain.proceed()
        })
        LogUtil.info("  ✓ OLED 亮度拦截 ${hClass.name}.a(List)")
    } catch (e: Exception) { LogUtil.warn("  ${gNames.oledBright} OLED 未找到: $e") }
}
