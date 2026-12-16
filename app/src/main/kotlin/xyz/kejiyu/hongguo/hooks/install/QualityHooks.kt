package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal fun Hooks.installQualityBusinessHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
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

    if (isCnPlayerLayout()) {
        runCatching {
            val dialog = android.app.Dialog::class.java
            module.hook(dialog.getDeclaredMethod("dismiss")).setId("cnQualityPanelDismiss")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
                    val panel = chain.thisObject as? android.app.Dialog
                    val activity = gCurrentActivity
                    fun containsQuality(view: View): Boolean {
                        if (view is TextView && view.text.toString() == "清晰度") return true
                        return view is ViewGroup && (0 until view.childCount).any { containsQuality(view.getChildAt(it)) }
                    }
                    val owner = activity?.takeIf { panel?.isShowing == true &&
                        it.javaClass.name == "com.dragon.read.component.shortvideo.impl.ShortSeriesActivity" &&
                        panel.window?.decorView?.let(::containsQuality) == true &&
                        (panel.ownerActivity === it || generateSequence(panel.context) { ctx ->
                            (ctx as? android.content.ContextWrapper)?.baseContext?.takeUnless { base -> base === ctx }
                        }.take(12).any { ctx -> ctx === it }) }
                    val result = chain.proceed()
                    if (owner != null) {
                        cnQualityPanelOwner = java.lang.ref.WeakReference(owner)
                        owner.window.decorView.post { restoreCnQualityTitle(owner) }
                    }
                    result
                })
        }.onFailure { LogUtil.warn("国版画质面板关闭事件未安装: $it") }
    }

    QualitySelection.install(module, classLoader, gNames.resolutionController, gNames.resolutionModelMethods,
        gNames.resolutionPreferenceClass, gNames.resolutionPreferenceMethod)

    if (gNames.qualityCapsule.isNotBlank()) {
        try {
            val holderClass = Class.forName(gNames.qualityCapsule, false, classLoader)
            val toastField = holderClass.getDeclaredField(gNames.qualityToastField).apply { isAccessible = true }
            val spinnerField = holderClass.getDeclaredField(gNames.qualitySpinnerField).apply { isAccessible = true }
            val textField = holderClass.getDeclaredField(gNames.qualityTextField).apply { isAccessible = true }
            fun cancelQualityToast() {
                try {
                    val toast = toastField.get(null) as? android.widget.Toast ?: return
                    toast.cancel()
                    if (toastField.get(null) === toast) {
                        toastField.set(null, null)
                        spinnerField.set(null, null)
                        textField.set(null, null)
                    }
                } catch (e: Throwable) {
                    LogUtil.warn("取消画质提示窗口失败: ${e.javaClass.simpleName}: ${e.message}")
                }
            }
            val helperClass = Class.forName(gNames.qualityHelperClass, false, classLoader)
            val createMethods = helperClass.declaredMethods.filter {
                Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                    it.parameterTypes.contentEquals(arrayOf(Integer.TYPE))
            }
            check(createMethods.size == 1) { "画质胶囊创建入口不唯一" }
            module.hook(createMethods.single()).setId("qualityNoticeLoadingBeforeCreate")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    if (!qualityNoticeBlockingEnabled()) return@Hooker chain.proceed()
                    cancelQualityToast()
                    LogUtil.incr("qualityNoticeLoadingBeforeCreateBlocked")
                    LogUtil.info("画质切换提示已在创建容器前拦截")
                    null
                })
            val finishMethod = helperClass.getDeclaredMethod(
                gNames.qualityCapsuleFinishMethod, String::class.java, String::class.java, Integer.TYPE, Integer.TYPE,
            )
            module.hook(finishMethod).setId("qualityNoticeFinishBeforeCreate")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    if (!qualityNoticeBlockingEnabled()) return@Hooker chain.proceed()
                    cancelQualityToast()
                    LogUtil.incr("qualityNoticeFinishBeforeCreateBlocked")
                    LogUtil.info("画质完成提示已在创建窗口前拦截")
                    null
                })
            val toastClass = Class.forName(gNames.qualityToast, false, classLoader)
            module.hook(toastClass.getDeclaredMethod("show")).setId("qualityNoticeWindowBeforeAttach")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    if (!qualityNoticeBlockingEnabled()) return@Hooker chain.proceed()
                    val isQualityToast = try {
                        toastField.get(null) === chain.thisObject
                    } catch (_: Throwable) { false }
                    if (!isQualityToast) return@Hooker chain.proceed()
                    cancelQualityToast()
                    LogUtil.incr("qualityNoticeWindowBeforeAttachBlocked")
                    LogUtil.info("画质胶囊窗口已在 WindowManager.addView 前拦截")
                    null
                })
            LogUtil.info("  ✓ 画质提示源头拦截 ${gNames.qualityCapsule}\$a.${gNames.qualityCapsuleFinishMethod} + ${gNames.qualityToast}.show")
        } catch (e: Throwable) {
            LogUtil.warn("国版画质胶囊窗口 Hook 未安装: $e")
        }
    } else if (pkg == TargetNames.CN_PACKAGE) {
        LogUtil.warn("画质提示源头未适配 | qualityCapsule为空 | master=$gMasterOn | maxQuality=$gMaxQualityOn | hideNotice=$gHideQualityNoticeOn")
    }

    val resolutionNoticeClasses = listOf(
        "com.dragon.read.component.shortvideo.impl.ResolutionManager",
        "com.dragon.read.component.shortvideo.saas.ShortSeriesImpl",
        "com.dragon.read.component.shortvideo.api.ShortSeriesApi__ServiceProxy",
        "com.dragon.read.component.shortvideo.api.ShortSeriesApi\$-CC",
        "com.dragon.read.component.shortvideo.api.ShortSeriesApi\$DefaultImpls",
    )
    var resolutionNoticeHookCount = 0
    val resolutionNoticeHookedClasses = mutableListOf<String>()
    for ((classIndex, className) in resolutionNoticeClasses.withIndex()) {
        try {
            val noticeClass = Class.forName(className, false, classLoader)
            val methods = noticeClass.declaredMethods.filter {
                it.name == "showDefinitionLoadingToast" ||
                    it.name == "showDefinitionFinishToast" ||
                    it.name.startsWith("showDefinitionLoadingToast\$") ||
                    it.name.startsWith("showDefinitionFinishToast\$")
            }
            methods.filter { method ->
                !java.lang.reflect.Modifier.isAbstract(method.modifiers) &&
                    !java.lang.reflect.Modifier.isNative(method.modifiers)
            }.forEachIndexed { methodIndex, method ->
                module.hook(method)
                    .setId("qualityNoticeBusiness_${classIndex}_$methodIndex")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!qualityNoticeBlockingEnabled()) return@Hooker chain.proceed()
                        val texts = try {
                            (chain.args as Array<Any?>).filterIsInstance<String>().filter { it.isNotBlank() }.joinToString(" / ")
                        } catch (_: Throwable) { "" }
                        val stage = if (method.name.contains("Loading")) "切换中" else "切换完成"
                        LogUtil.incr("qualityNoticeBusinessBlocked")
                        LogUtil.info("画质切换提示已拦截 | stage=$stage | channel=$className.${method.name} | profile=${gNames.profileId} | resolution=$gLastQualityNoticeResolution | text=$texts")
                        null
                    })
                resolutionNoticeHookCount++
            }
            if (methods.isNotEmpty()) resolutionNoticeHookedClasses.add(className)
        } catch (_: Throwable) {}
    }
    if (resolutionNoticeHookCount > 0) {
        LogUtil.info("  ✓ 画质切换两阶段业务提示拦截 | methods=$resolutionNoticeHookCount | classes=${resolutionNoticeHookedClasses.joinToString()}")
    } else {
        LogUtil.warn("  画质切换两阶段业务提示入口未找到")
    }

    if (gNames.qualityNoticeClass.isNotBlank()) {
        try {
            val noticeClass = Class.forName(gNames.qualityNoticeClass, false, classLoader)
            val viewField = noticeClass.getDeclaredField(gNames.qualityNoticeViewField).apply { isAccessible = true }
            val resolutionName = gNames.qualityNoticeResolutionMethod
            val eventName = gNames.qualityNoticeEventMethod
            for (method in noticeClass.declaredMethods.filter { it.name == resolutionName || it.name == eventName }) {
                module.hook(method).setId("qualityNoticeCurrent_${method.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!qualityNoticeBlockingEnabled()) return@Hooker chain.proceed()
                        if (method.name == eventName && chain.getArg(1) != "show_resolution_change_toast") return@Hooker chain.proceed()
                        val view = viewField.get(chain.thisObject) as? View
                        if (view != null) {
                            synchronized(gKnownQualityNoticeViews) { gKnownQualityNoticeViews[view] = true }
                            rememberViewState(view)
                            setModuleVisibility(view, View.GONE)
                        }
                        LogUtil.incr("qualityNoticeInlineBlocked")
                        null
                    })
            }
            ham(noticeClass, "f", "qualityNoticeCurrentView") { chain ->
                val result = chain.proceed()
                if (qualityNoticeBlockingEnabled()) {
                    val view = viewField.get(chain.thisObject) as? View
                    if (view != null) {
                        synchronized(gKnownQualityNoticeViews) { gKnownQualityNoticeViews[view] = true }
                        rememberViewState(view)
                        setModuleVisibility(view, View.GONE)
                    }
                }
                result
            }
        } catch (e: Throwable) {
            LogUtil.warn("当前画质提示 Hook 未命中: $e")
        }
    }

    val playTipViewClassNames = listOf(gNames.playTipView).filter { it.isNotBlank() }
    val playTipLayerShowNames = listOf("F", "z")
    val playTipLayerHideNames = listOf("L", "y")
    try {
        val playTipClass = Class.forName("com.dragon.read.pages.video.layers.playtiplayer.PlayTipLayerFixed", false, classLoader)
        for (showName in playTipLayerShowNames) {
            val showMethods = playTipClass.declaredMethods.filter {
                it.name == showName && it.parameterCount == 1 && CharSequence::class.java.isAssignableFrom(it.parameterTypes[0])
            }
            showMethods.forEachIndexed { index, showMethod ->
                module.hook(showMethod).setId("qualityNoticePlayTipLayerFixedShow_${showName}_$index").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
                    if (qualityNoticeBlockingEnabled()) {
                        val text = try { chain.getArg(0)?.toString() } catch (_: Throwable) { null }
                        LogUtil.incr("qualityNoticePlayTipLayerFixedBlocked")
                        LogUtil.info("画质切换PlayTip业务入口已拦截 | PlayTipLayerFixed.$showName | text=$text")
                        return@Hooker null
                    }
                    chain.proceed()
                })
            }
        }
    } catch (e: Throwable) {
        LogUtil.warn("  PlayTipLayerFixed 画质提示 Hook失败: $e")
    }
    for (playTipViewClassName in playTipViewClassNames) {
        try {
            val playTipViewClass = Class.forName(playTipViewClassName, false, classLoader)
            playTipViewClass.declaredConstructors.forEachIndexed { index, constructor ->
                module.hook(constructor)
                    .setId("qualityNoticePlayTipViewCtor_${playTipViewClassName.replace('.', '_')}_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        val result = chain.proceed()
                        if (qualityNoticeBlockingEnabled()) {
                            val view = chain.thisObject as? View
                            if (view != null) {
                                synchronized(gKnownQualityNoticeViews) { gKnownQualityNoticeViews[view] = true }
                                rememberViewState(view, View.VISIBLE)
                                try { view.animate().cancel() } catch (_: Throwable) {}
                                internalViewMutation { view.visibility = View.GONE }
                            }
                        }
                        result
                    })
            }
            val textField = try { playTipViewClass.getDeclaredField(gNames.playTipTextField).apply { isAccessible = true } } catch (_: Throwable) { null }
            playTipViewClass.declaredMethods.filter { it.name == gNames.playTipHideMethod && it.parameterCount == 0 && it.returnType == Void.TYPE }
                .forEachIndexed { index, method ->
                    module.hook(method).setId("qualityNoticePlayTipHide_$index").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(Hooker { chain ->
                            if (!qualityNoticeBlockingEnabled()) chain.proceed() else {
                                stopQualityNoticeView(chain.thisObject as? View, textField)
                                null
                            }
                        })
                }
            val showMethods = playTipViewClass.declaredMethods.filter {
                it.name == gNames.playTipShowMethod && it.parameterCount == 1 && CharSequence::class.java.isAssignableFrom(it.parameterTypes[0])
            }
            showMethods.forEachIndexed { index, showMethod ->
                module.hook(showMethod).setId("qualityNoticePlayTipViewShow_${playTipViewClassName.replace('.', '_')}_$index").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
                    if (qualityNoticeBlockingEnabled()) {
                        val view = chain.thisObject as? View
                        val text = try { chain.getArg(0)?.toString() } catch (_: Throwable) { null }
                        stopQualityNoticeView(view, textField)
                        try { view?.animate()?.cancel() } catch (_: Throwable) {}
                        if (view != null) internalViewMutation { view.visibility = View.GONE }
                        LogUtil.incr("qualityNoticePlayTipViewBlocked")
                        LogUtil.info("画质切换最终容器已拦截 | $playTipViewClassName.b | text=$text")
                        return@Hooker null
                    }
                    chain.proceed()
                })
            }
            if (showMethods.isEmpty()) LogUtil.warn("  $playTipViewClassName.b(CharSequence) 未找到")
        } catch (e: Throwable) {
            LogUtil.warn("  $playTipViewClassName 画质提示容器 Hook失败: $e")
        }
    }

    try {
        val toastClasses = listOf(
            "com.dragon.read.component.shortvideo.api.ShortSeriesApi",
            "com.dragon.read.component.shortvideo.impl.ResolutionManager",
            "com.dragon.read.component.shortvideo.saas.ShortSeriesImpl"
        )
        var toastHookCount = 0
        for (tc in toastClasses) {
            try {
                val clazz = Class.forName(tc, false, classLoader)
                val method = clazz.declaredMethods.firstOrNull {
                    it.name == "showDefinitionFinishToast" && it.parameterCount == 4 &&
                        !java.lang.reflect.Modifier.isAbstract(it.modifiers)
                }
                if (method != null) {
                    module.hook(method)
                        .setId("qualityToastBlock_$tc")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(Hooker { chain ->
                            val text = try { chain.getArg(0)?.toString() } catch (_: Throwable) { "?" }
                            LogUtil.info("画质Toast触发 | $tc.showDefinitionFinishToast | text=$text")
                            if (qualityNoticeBlockingEnabled()) {
                                LogUtil.incr("qualityToastBlocked")
                                LogUtil.info("画质Toast已拦截 | $tc.showDefinitionFinishToast | text=$text")
                                return@Hooker null
                            }
                            chain.proceed()
                        })
                    toastHookCount++
                }
            } catch (e: Exception) {
                LogUtil.warn("  showDefinitionFinishToast hook[$tc] 失败: $e")
            }
        }
        if (toastHookCount > 0) {
            LogUtil.info("  ✓ 画质切换Toast拦截 | hooks=$toastHookCount")
        }
    } catch (e: Throwable) {
        LogUtil.warn("  画质切换Toast Hook 失败: $e")
    }
}
