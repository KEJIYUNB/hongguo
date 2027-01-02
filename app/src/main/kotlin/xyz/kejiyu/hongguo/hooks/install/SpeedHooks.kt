package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal fun Hooks.installSpeedHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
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
        val c = Class.forName("com.bytedance.ies.uikit.statusbar.StatusBarUtils", false, classLoader)
        module.hook(c.getDeclaredMethod("getStatusBarHeight", Context::class.java))
            .setId("uikitStatusHeight")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                if (shouldHideStatusBar(chain.args.firstOrNull { it is Activity } as? Activity)) 0 else chain.proceed()
            })
        LogUtil.info("  ✓ UIKit StatusBarUtils")
    } catch (e: Exception) { LogUtil.warn("  UIKit StatusBarUtils 未找到: $e") }

    try {
        val controllerClass = Class.forName(gNames.speedController, false, classLoader)
        val sourceClass = Class.forName("com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource", false, classLoader)
        val scopeName = gNames.speedControllerScopeMethod
        val commitName = gNames.speedControllerCommitMethod
        val sourceHooks = controllerClass.declaredMethods.filter {
            (it.name == scopeName && DexMethodContracts.matches("speedControllerScopeMethod", it)) ||
                (it.name == commitName && DexMethodContracts.matches("speedControllerCommitMethod", it))
        }
        val hasScopeHook = sourceHooks.any { it.name == scopeName }
        for (method in sourceHooks) {
            val reportsUi = method.name == scopeName || !hasScopeHook
            module.hook(method).setId("manualSpeedSource_${method.name}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    val source = (chain.args.firstOrNull { sourceClass.isInstance(it) } as? Enum<*>)?.name.orEmpty()
                    if (reportsUi && source in setOf("LONG_PRESS", "HORIZONTAL_DRAG", "SPEED_LOCK")) onNativeSpeedSource(source, before = true)
                    if (source == "LONG_PRESS_RELEASE" || source == "PLAYER_RESTORE") clearLongPressSpeedUi()
                    val fixedPercent = longPressSpeedOverride(source)
                    val hostPercent = chain.args.firstOrNull() as? Int
                    val result = if (fixedPercent != null && hostPercent != null) {
                        recordLongPressSpeedOverride(hostPercent, fixedPercent)
                        val args = chain.args.toTypedArray()
                        args[0] = fixedPercent
                        LogUtil.incr("longPressSpeedOverride")
                        withSpeedSource(chain.thisObject, source) { chain.proceed(args) }
                    } else {
                        withSpeedSource(chain.thisObject, source) { chain.proceed() }
                    }
                    if (reportsUi && source in setOf("LONG_PRESS_RELEASE", "PLAYER_RESTORE", "SPEED_LOCK")) onNativeSpeedSource(source)
                    result
                })
        }
        LogUtil.info("  ✓ 原生长按倍速来源跟踪 | $pkg | hooks=${sourceHooks.size}")
    } catch (e: Throwable) {
        LogUtil.warn("原生长按倍速来源监听不可用: $e")
    }

    try {
        val percentPlayerClassName = gNames.speedPlayer.ifBlank { throw ClassNotFoundException("speedPlayer not resolved") }
        val playerClass = Class.forName(percentPlayerClassName, false, classLoader)
        hac(playerClass, "defaultSpeedPlayerCtor") { chain ->
            val result = chain.proceed()
            try {
                gKnownPercentSpeedPlayers[chain.thisObject] = true
                if (defaultSpeedEnabledNow()) {
                    val player = chain.thisObject
                    mainHandler.postDelayed({ applySpeedToPercentPlayer(player, "player-ctor") }, 120L)
                }
            } catch (_: Throwable) {}
            result
        }
        val setPlaySpeed = playerClass.getDeclaredMethod(gNames.playerSpeedMethod.ifBlank { "setPlaySpeed" }, Integer.TYPE)
        module.hook(setPlaySpeed).setId("defaultSpeedPercentPlayer")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                try { gKnownPercentSpeedPlayers[chain.thisObject] = true } catch (_: Throwable) {}
                if (gNames.playerSpeedMethod.isNotBlank() && gNames.playerSpeedMethod != "setPlaySpeed" &&
                    gMasterOn && gDefaultSpeedOn && gManualSpeedPriority) {
                    NativeSpeedPolicy.observe(chain.thisObject, nativePlayerMediaKey(chain.thisObject), true)
                    return@Hooker chain.proceed()
                }
                if (!defaultSpeedEnabledNow()) return@Hooker chain.proceed()
                val wanted = defaultSpeedPercent()
                val requested = try { chain.getArg(0) as? Int } catch (_: Throwable) { null }
                if (requested == wanted) return@Hooker chain.proceed()
                val args = chain.args.toTypedArray()
                args[0] = wanted
                LogUtil.incr("defaultSpeedPercentForce")
                chain.proceed(args)
            })

        listOf("onPrepared", "onRenderStart", "resume").forEach { methodName ->
            ham(playerClass, methodName, "defaultSpeedPlayerLifecycle_$methodName") { chain ->
                val result = chain.proceed()
                try {
                    if (methodName == "onPrepared") NativeSpeedPolicy.clear(chain.thisObject)
                    gKnownPercentSpeedPlayers[chain.thisObject] = true
                    if (defaultSpeedEnabledNow()) {
                        applySpeedToPercentPlayer(chain.thisObject, "player-$methodName")
                    }
                } catch (_: Throwable) {}
                result
            }
        }

        LogUtil.info("原生播放器倍速入口已安装 | $percentPlayerClassName.${setPlaySpeed.name}")
    } catch (e: Throwable) {
        LogUtil.warn("原生播放器倍速入口未安装: $e")
    }

    try {
        val controllerClassName = gNames.speedController
        val controllerSetMethod = gNames.speedControllerSetMethod
        val controllerCacheMethod = gNames.speedControllerCacheMethod
        val controllerClass = Class.forName(controllerClassName, false, classLoader)
        hac(controllerClass, "defaultSpeedControllerCtor") { chain ->
            val result = chain.proceed()
            try {
                val controller = chain.thisObject
                gKnownSpeedControllers[controller] = true
                if (defaultSpeedEnabledNow()) {
                    mainHandler.post { applySpeedToController(controller, "controller-ctor/0") }
                    mainHandler.postDelayed({ applySpeedToController(controller, "controller-ctor/180") }, 180L)
                }
            } catch (_: Throwable) {}
            result
        }
        val controllerSetter = controllerClass.getDeclaredMethod(
            controllerSetMethod,
            Boolean::class.javaPrimitiveType,
            java.lang.Float.TYPE,
            Boolean::class.javaPrimitiveType,
        )
        module.hook(controllerSetter).setId("defaultSpeedControllerSet")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val source = findFieldValue(chain.thisObject, gNames.speedControllerSourceField) as? Enum<*>
                val native = gManualSpeedPriority && source?.name in setOf("LONG_PRESS", "LONG_PRESS_RELEASE", "HORIZONTAL_DRAG", "SPEED_LOCK", "PLAYER_RESTORE")
                if (native || !defaultSpeedEnabledNow()) return@Hooker chain.proceed()
                val args = chain.args.toTypedArray()
                args[1] = gDefaultSpeed
                LogUtil.incr("defaultSpeedControllerForce")
                chain.proceed(args)
            })
        val cacheGetter = controllerClass.getDeclaredMethod(controllerCacheMethod, String::class.java)
        module.hook(cacheGetter).setId("defaultSpeedCacheGetter")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                if (gMasterOn && gDefaultSpeedOn) gDefaultSpeed else chain.proceed()
            })
        val currentGetter = controllerClass.getDeclaredMethod("getCurrentPlaySpeed")
        module.hook(currentGetter).setId("defaultSpeedCurrentGetter")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                if (defaultSpeedEnabledNow()) defaultSpeedPercent() else chain.proceed()
            })
        try {
            val uiSpeedSetter = controllerClass.getDeclaredMethod(
                gNames.speedControllerUiMethod,
                java.lang.Float.TYPE,
                Boolean::class.javaPrimitiveType,
            )
            module.hook(uiSpeedSetter).setId("longPressSpeedUi")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    val shown = longPressSpeedUiValue(chain.getArg(0) as? Float)
                    if (shown == null) return@Hooker chain.proceed()
                    val args = chain.args.toTypedArray()
                    args[0] = shown
                    LogUtil.incr("longPressSpeedUiSync")
                    chain.proceed(args)
                })
            LogUtil.info("  ✓ 长按倍速显示同步")
        } catch (e: Throwable) {
            LogUtil.warn("长按倍速显示同步未安装: $e")
        }

        LogUtil.info("倍速控制器入口已安装 | $controllerClassName.$controllerSetMethod")
    } catch (e: Throwable) {
        LogUtil.warn("倍速控制器入口未安装: $e")
    }

    try {
        val autoplayClass = Class.forName(gNames.autoplayPlayer, false, classLoader)
        hac(autoplayClass, "defaultSpeedAutoplayCtor") { chain ->
            val result = chain.proceed()
            try {
                gKnownFloatSpeedPlayers[chain.thisObject] = true
                if (defaultSpeedEnabledNow()) {
                    val player = chain.thisObject
                    mainHandler.postDelayed({ applySpeedToFloatPlayer(player, "autoplay-ctor") }, 120L)
                }
            } catch (_: Throwable) {}
            result
        }
        val autoSetSpeed = autoplayClass.getDeclaredMethod("setSpeed", java.lang.Float.TYPE)
        module.hook(autoSetSpeed).setId("defaultSpeedFloatPlayer")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                try { gKnownFloatSpeedPlayers[chain.thisObject] = true } catch (_: Throwable) {}
                if (!defaultSpeedEnabledNow()) return@Hooker chain.proceed()
                val requested = try { chain.getArg(0) as? Float } catch (_: Throwable) { null }
                if (requested != null && kotlin.math.abs(requested - gDefaultSpeed) < 0.001f) return@Hooker chain.proceed()
                val args = chain.args.toTypedArray()
                args[0] = gDefaultSpeed
                LogUtil.incr("defaultSpeedFloatForce")
                chain.proceed(args)
            })

        LogUtil.info("自动播放浮点倍速入口已安装 | ${autoplayClass.name}.setSpeed")
    } catch (e: Throwable) {
        LogUtil.warn("  默认倍速 Hook 失败 | profile=${gNames.profileId}: $e")
    }

    try {
        val speedLayoutClass = Class.forName(
            gNames.speedLayoutClass.ifBlank { throw ClassNotFoundException("speedLayoutClass not resolved") },
            false,
            classLoader,
        )
        hac(speedLayoutClass, "defaultSpeedLayoutCtor") { chain ->
            val result = chain.proceed()
            try {
                val layout = chain.thisObject
                gKnownSpeedLayouts[layout] = true
                if (defaultSpeedEnabledNow()) mainHandler.post { applySpeedToLayout(layout, "layout-ctor") }
            } catch (_: Throwable) {}
            result
        }

        try {
            val initLayout = speedLayoutClass.declaredMethods.singleOrNull { it.name == "initView" && it.parameterCount == 0 }
            if (initLayout != null) module.hook(initLayout).setId("defaultSpeedLayoutInit")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    val result = chain.proceed()
                    try {
                        val layout = chain.thisObject
                        gKnownSpeedLayouts[layout] = true
                        if (defaultSpeedEnabledNow()) mainHandler.post { applySpeedToLayout(layout, "layout-init") }
                    } catch (_: Throwable) {}
                    result
                })
        } catch (e: Throwable) {
            LogUtil.warn("  默认倍速标题初始化 Hook 未命中: $e")
        }

        val updateText = speedLayoutClass.getDeclaredMethod(gNames.speedLayoutTextMethod, java.lang.Float.TYPE)
        module.hook(updateText).setId("defaultSpeedLayoutText")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                try { gKnownSpeedLayouts[chain.thisObject] = true } catch (_: Throwable) {}
                if (!defaultSpeedEnabledNow()) return@Hooker chain.proceed()
                val requested = try { chain.getArg(0) as? Float } catch (_: Throwable) { null }
                if (requested != null && kotlin.math.abs(requested - gDefaultSpeed) < 0.001f) {
                    return@Hooker chain.proceed()
                }
                val args = chain.args.toTypedArray()
                args[0] = gDefaultSpeed
                LogUtil.incr("defaultSpeedLayoutTextForce")
                chain.proceed(args)
            })
        LogUtil.info("  ✓ 默认倍速标题显示同步")
    } catch (e: Throwable) {
        LogUtil.warn("  默认倍速标题显示 Hook 未命中: $e")
    }

    try {
        val tipsClass = Class.forName("com.dragon.read.component.seriessdk.ui.speed.SpeedTipsView", false, classLoader)
        val updateTips = tipsClass.getDeclaredMethod("T1", java.lang.Float.TYPE)
        val applyTips = tipsClass.getDeclaredMethod("a", java.lang.Float.TYPE, java.lang.Boolean::class.java)
        val abClass = Class.forName(
            "com.dragon.read.component.shortvideo.api.config.ssconfig.ShortVideoPlaySpeedOptABValue\$a",
            false,
            classLoader,
        )
        val horizonSlide = abClass.getMethod("b")
        module.hook(updateTips).setId("longPressSpeedTips")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                if (!longPressSpeedSelected()) return@Hooker chain.proceed()
                val speed = chain.getArg(0) as? Float ?: return@Hooker chain.proceed()
                if (speed == 1.0f) return@Hooker chain.proceed()
                val hostHandles = try { horizonSlide.invoke(null) as? Boolean ?: false } catch (_: Throwable) { false }
                if (hostHandles) return@Hooker chain.proceed()
                applyTips.invoke(chain.thisObject, speed, null)
                LogUtil.incr("longPressSpeedTipsSync")
                null
            })
        LogUtil.info("  ✓ 长按倍速底部提示跟随实际速度")
    } catch (e: Throwable) {
        LogUtil.warn("长按倍速底部提示 Hook 未命中: $e")
    }
}
