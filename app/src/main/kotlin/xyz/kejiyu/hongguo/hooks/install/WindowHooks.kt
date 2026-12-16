package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal fun Hooks.installWindowBusinessHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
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
        module.hook(c.getDeclaredMethod("onWindowFocusChanged", Boolean::class.java))
            .setId("wf")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val focused = chain.getArg(0) as? Boolean == true
                val result = chain.proceed()
                if (focused) {
                    val a = chain.thisObject as? Activity
                    try {
                        if (a != null && cnQualityPanelOwner?.get() === a) restoreCnQualityTitle(a)
                        if (a != null && a === gCurrentActivity && isCnPlayerLayout() && gMasterOn && gPlayerOn) {
                            guardUiFirstDraw(a.window.decorView)
                            requestUiRefresh()
                            refreshVideoPauseState("series-title-window-focus")
                        }
                        if (a != null && !gMasterOn && gMasterRestorePending) restoreMasterDisabledUi(a, "window-focus")
                        applyStatusBarPolicy(a)
                        applyNavigationBarPolicy(a)
                    } catch (_: Exception) {}
                }
                result
            })
        LogUtil.info("  ✓ winFocus")
    } catch (e: Exception) { LogUtil.error("wf", e) }

    try {
        val c = Class.forName("android.app.Activity", false, classLoader)
        ham(c, "onMultiWindowModeChanged", "multiWindow") { chain ->
            val result = chain.proceed()
            reapplyAfterWindowModeChange(chain.thisObject as? Activity, "multi-window")
            result
        }
        ham(c, "onPictureInPictureModeChanged", "pictureInPicture") { chain ->
            val result = chain.proceed()
            reapplyAfterWindowModeChange(chain.thisObject as? Activity, "picture-in-picture")
            result
        }
        ham(c, "onConfigurationChanged", "windowConfiguration") { chain ->
            val result = chain.proceed()
            reapplyAfterWindowModeChange(chain.thisObject as? Activity, "configuration")
            result
        }
        LogUtil.info("  ✓ window mode callbacks")
    } catch (e: Throwable) { LogUtil.warn("  window mode callbacks missing: $e") }

    val seriesActivityClasses = listOf(
        "com.dragon.read.component.shortvideo.impl.ShortSeriesActivity",
        "com.dragon.read.component.shortvideo.impl.seriesdetail.ShortSeriesDetailActivity",
        "com.dragon.read.component.shortvideo.impl.albumdetail.VideoAlbumDetailActivity",
    )
    for ((classIndex, className) in seriesActivityClasses.withIndex()) {
        try {
            val c = Class.forName(className, false, classLoader)
            for (methodName in listOf(
                "onCreate",
                "onResume",
                "onConfigurationChanged",
                "onMultiWindowModeChanged",
                "onPictureInPictureModeChanged",
                "onWindowFocusChanged",
            )) {
                ham(c, methodName, "seriesWindow_${classIndex}_$methodName") { chain ->
                    val result = chain.proceed()

                    val shouldRefreshLayout = methodName == "onConfigurationChanged" ||
                        methodName == "onMultiWindowModeChanged" ||
                        methodName == "onPictureInPictureModeChanged"
                    reapplySeriesPageState(
                        chain.thisObject,
                        "$className#$methodName",
                        refreshLayout = shouldRefreshLayout,
                    )
                    result
                }
            }
            LogUtil.info("  ✓ series window tracker: $className")
        } catch (e: Throwable) {
            LogUtil.warn("  series window tracker missing: $className: $e")
        }
    }

    try {
        val className =
            "com.dragon.read.component.shortvideo.impl.v2.ShortSeriesSingleFragment"
        val c = Class.forName(className, false, classLoader)
        hac(c, "seriesFragmentCtor") { chain ->
            val result = chain.proceed()
            registerShortSeriesFragment(chain.thisObject)
            result
        }
        for (methodName in listOf(
            "onCreateContent",
            "onResume",
            "onConfigurationChanged",
            gNames.seriesFragmentRefreshMethod,
        )) {
            ham(c, methodName, "seriesFragment_$methodName") { chain ->
                val result = chain.proceed()
                registerShortSeriesFragment(chain.thisObject)
                reapplySeriesPageState(
                    chain.thisObject,
                    "$className#$methodName",
                    refreshLayout = methodName == "onConfigurationChanged",
                )
                result
            }
        }
        LogUtil.info("  ✓ series fragment window tracker")
    } catch (e: Throwable) {
        LogUtil.warn("  series fragment window tracker missing: $e")
    }

    try {
        val c = Class.forName("com.dragon.read.base.ui.util.StatusBarUtil", false, classLoader)
        ham(c, "clearFullScreenFlag", "sbC") { chain ->
            val result = chain.proceed()
            if (shouldHideStatusBar(chain.getArg(0) as? Activity)) {
                val a = chain.getArg(0) as? Activity
                mainHandler.post { applyCleanTop(a) }
            }
            result
        }
        ham(c, "hideStatusBar", "sbH") { chain ->
            val activity = StatusScreenRules.owner(chain.args) ?: chain.args.firstOrNull { it is Activity } as? Activity
            if (StatusScreenRules.keepVisible(activity) || shouldShowStatusBarOnPause(activity)) {
                val result = chain.proceed()
                applyStatusBarPolicy(activity)
                result
            } else if (!shouldHideStatusBar(activity)) {
                chain.proceed()
            } else try {
                if (chain.args.size >= 2 && chain.getArg(1) is Boolean && !(chain.getArg(1) as Boolean)) {
                    val args = (chain.args as Array<Any?>).copyOf()
                    args[1] = true
                    chain.proceed(args)
                } else chain.proceed()
            } catch (_: Exception) { chain.proceed() }
        }

        ham(c, "hideSystemBar", "statusScreenSystemBar") { chain ->
            val activity = StatusScreenRules.owner(chain.args)
            val result = chain.proceed()
            if (StatusScreenRules.keepVisible(activity)) applyStatusBarPolicy(activity)
            result
        }
        ham(c, "getStatusHeight", "sbHeight") { chain ->
            if (shouldHideStatusBar()) 0 else chain.proceed()
        }
        LogUtil.info("  ✓ StatusBarUtil")
    } catch (e: Exception) { LogUtil.warn("  StatusBarUtil 未找到") }
}
