package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.View
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal fun Hooks.installFeedHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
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

    if (pkg == TargetNames.CN_PACKAGE || pkg == TargetNames.OVERSEA_PACKAGE) {
        try {
            val mainClazz = Class.forName("com.dragon.read.pages.main.MainFragmentActivity", false, classLoader)
            val nativeMethods = if (pkg == TargetNames.OVERSEA_PACKAGE) {
                listOf("onCreate", "B2", "N1", "f1", "j2")
            } else {
                listOf("onCreate", "onResume", "onWindowFocusChanged")
            }
            for ((index, methodName) in nativeMethods.withIndex()) {
                ham(mainClazz, methodName, "nativeBottomFrame_${pkg.hashCode()}_$index") { chain ->
                    val act = chain.thisObject as? Activity
                    val result = chain.proceed()
                    if (act != null) {
                        mainHandler.post { enforceNativeMainBottomHidden(act) }
                    }
                    result
                }
            }
            LogUtil.info("  ✓ native MainFragmentActivity BottomTabFrameLayout | pkg=$pkg")
        } catch (e: Throwable) {
            LogUtil.warn("  native BottomTabFrameLayout Hook 未命中 | pkg=$pkg: $e")
        }

        try {
            val bottomFrameClazz = Class.forName("com.dragon.read.widget.BottomTabFrameLayout", false, classLoader)
            ham(bottomFrameClazz, "setBottomTabBackground", "nativeBottomBackground_${pkg.hashCode()}") { chain ->
                val frame = chain.thisObject as? View
                val result = chain.proceed()
                if (frame != null) {
                    updateNativeNavBarRestoreColor(gCurrentActivity)
                    collapseNativeMainBottomFrame(frame)
                    applyNavigationBarPolicy(gCurrentActivity)
                }
                result
            }
            LogUtil.info("  ✓ BottomTabFrameLayout.setBottomTabBackground/windowNavColor | pkg=$pkg")
        } catch (e: Throwable) {
            LogUtil.warn("  BottomTabFrameLayout 背景 Hook 未命中 | pkg=$pkg: $e")
        }

        try {
            val maskClassName = gNames.feedTabMaskClass
            val maskMethodName = gNames.feedTabMaskMethod
            val maskIdName = if (pkg == TargetNames.OVERSEA_PACKAGE) "bottom_tab_mask" else "arv"
            if (maskClassName.isBlank() || maskMethodName.isBlank()) throw NoSuchMethodException("feedTabMask not resolved")
            val maskController = Class.forName(maskClassName, false, classLoader)
            val bind = maskController.getDeclaredMethod(maskMethodName, View::class.java)
            module.hook(bind).setId("videoFeedTabBottomMask_${pkg.hashCode()}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    val root = try { chain.getArg(0) as? View } catch (_: Throwable) { null }
                    val result = chain.proceed()
                    if (gMasterOn && gControlOn && !(pauseRestoreActive())) {
                        try {

                            val controllerMask = findFieldValue(chain.thisObject, "h") as? View
                            val byId = if (root != null) {
                                val id = root.resources.getIdentifier(maskIdName, "id", gPkg)
                                if (id != 0) root.findViewById<View>(id) else null
                            } else null
                            collapseNativeVideoFeedBottomMask(controllerMask ?: byId)
                            enforceNativeMainBottomHidden(gCurrentActivity)
                        } catch (_: Throwable) {}
                    }
                    result
                })
            LogUtil.info("  ✓ VideoFeedTabBottomMask $maskClassName.$maskMethodName | id=$maskIdName")
        } catch (e: Throwable) {
            LogUtil.warn("  VideoFeedTabBottomMask Hook 未命中 | pkg=$pkg: $e")
        }

        try {
            val feedClazz = Class.forName(
                "com.dragon.read.component.shortvideo.impl.feedtab.VideoFeedTabFragmentImpl",
                false,
                classLoader,
            )
            val layoutMethod = gNames.feedTabLayoutMethod
            if (layoutMethod.isBlank()) throw NoSuchMethodException("feedTabLayoutMethod not resolved")
            val nativeLayout = feedClazz.declaredMethods.single {
                it.name == layoutMethod && DexMethodContracts.matches("feedTabLayoutMethod", it)
            }
            module.hook(nativeLayout).setId("feedViewportBottomMargin_${pkg.hashCode()}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
                val root = try { chain.getArg(0) as? View } catch (_: Throwable) { null }
                val result = chain.proceed()
                if (gMasterOn && gControlOn && !(pauseRestoreActive())) {
                    mainHandler.post { reclaimFeedViewportBottomMargin(root) }
                }
                result
            })

            ham(feedClazz, "onConfigurationChanged", "feedViewportConfig_${pkg.hashCode()}") { chain ->
                val result = chain.proceed()
                if (gMasterOn && gControlOn && !(pauseRestoreActive())) {
                    val root = try { gCurrentActivity?.window?.decorView } catch (_: Throwable) { null }
                    for (delay in longArrayOf(0L, 24L, 90L, 180L)) {
                        mainHandler.postDelayed({
                            if (gMasterOn && gControlOn && !(pauseRestoreActive())) {
                                reclaimFeedViewportBottomMargin(root)
                                enforceKnownFeedViewportBottomMargin()
                            }
                        }, delay)
                    }
                }
                result
            }
            LogUtil.info("  ✓ VideoFeedTabFragmentImpl.$layoutMethod(View) bottomMargin=0 | pkg=$pkg")
        } catch (e: Throwable) {
            LogUtil.warn("  VideoFeedTabFragmentImpl bottomMargin Hook 未命中 | pkg=$pkg: $e")
        }


    }
}
