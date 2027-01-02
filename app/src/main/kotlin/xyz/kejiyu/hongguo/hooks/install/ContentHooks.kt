package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal fun Hooks.installContentHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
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

    if (gNames.progressBarAlt.isNotBlank()) {
        try {
            val progressRootClass = Class.forName(gNames.progressBarAlt, false, classLoader)
            hac(progressRootClass, "progressCompositeCtor") { chain ->
                val result = chain.proceed()
                val root = chain.thisObject as? View
                if (root != null) {
                    if (Looper.myLooper() == Looper.getMainLooper()) scanTreeProgress(root)
                    else mainHandler.post { scanTreeProgress(root) }
                }
                result
            }
            LogUtil.info("复合进度条已适配 | class=${gNames.progressBarAlt} | 轨道与独立滑块一起隐藏")
        } catch (e: Throwable) {
            LogUtil.warn("复合进度条 Hook 未安装: $e")
        }
    }

    try {
        val mgrClass = Class.forName("com.dragon.read.base.ssconfig.SsConfigMgr", false, classLoader)
        ham(mgrClass, "getABValueJson", "downloadLimitAB") { chain ->
            try {
                val key = chain.getArg(0)?.toString()
                if (key == DOWNLOAD_LIMIT_AB_KEY && downloadUnlimitEnabledNow()) {
                    val json = customDownloadLimitJson()
                    LogUtil.incr("downloadLimitABOverride")
                    LogUtil.info("download limit override: SsConfigMgr.getABValueJson -> $json profile=${gNames.profileId}")
                    return@ham json
                }
            } catch (e: Throwable) {
                LogUtil.warn("download limit AB override failed: ${e.javaClass.simpleName}: ${e.message}")
            }
            chain.proceed()
        }
        LogUtil.info("  ✓ 下载数量限制 AB Hook SsConfigMgr.getABValueJson")
    } catch (e: Throwable) {
        LogUtil.warn("  下载数量限制 AB Hook 失败: $e")
    }

    if (pkg == TargetNames.OVERSEA_PACKAGE) try {
        val svcClass = Class.forName(gNames.downloadConfigClass, false, classLoader)
        for ((index, method) in svcClass.declaredMethods.filter { it.name == "A7" && it.parameterCount >= 1 }.withIndex()) {
            module.hook(method).setId("downloadLimitOversea_$index")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    if (chain.getArg(0)?.toString() == DOWNLOAD_LIMIT_AB_KEY && downloadUnlimitEnabledNow()) {
                        customDownloadLimitJson()
                    } else chain.proceed()
                })
        }
    } catch (_: Throwable) {}

    try {
        val downloadConfigClass = gNames.downloadConfigClass
        if (downloadConfigClass.isBlank()) throw ClassNotFoundException("downloadConfigClass not resolved")
        val configClass = Class.forName(downloadConfigClass, false, classLoader)
        hac(configClass, "downloadLimitConfigCtor") { chain ->
            val result = chain.proceed()
            if (downloadUnlimitEnabledNow() && overwriteDownloadLimitObject(chain.thisObject)) {
                LogUtil.incr("downloadLimitObjectOverride")
                LogUtil.info("download limit override: $downloadConfigClass fields=${gNames.downloadLimitFields} values=${currentDownloadLimitValues()}")
            }
            result
        }
        try {
            val serializerClass = configClass.declaredClasses.single { type ->
                type.methods.any { it.name == "deserialize" && it.parameterTypes.singleOrNull()?.name == "kotlinx.serialization.encoding.Decoder" }
            }
            ham(serializerClass, "deserialize", "downloadLimitDeserialize") { chain ->
                val result = chain.proceed()
                if (downloadUnlimitEnabledNow() && overwriteDownloadLimitObject(result)) {
                    LogUtil.incr("downloadLimitDeserializeOverride")
                    LogUtil.info("download limit override: ${downloadConfigClass}.deserialize fields=${gNames.downloadLimitFields} values=${currentDownloadLimitValues()}")
                }
                result
            }
        } catch (_: Throwable) {}
        LogUtil.info("  ✓ 下载数量限制对象 Hook $downloadConfigClass")
    } catch (_: Throwable) {}

    try { val c = Class.forName("com.dragon.read.component.biz.impl.BsGoldBoxServiceImpl", false, classLoader); ham(c, "tryAttach", "gb") { chain -> if (gMasterOn && gAdOn) null else chain.proceed() }; LogUtil.info("  ✓ goldBox") } catch (e: Exception) { LogUtil.warn("  BsGoldBoxServiceImpl 未找到") }
    try { val c = Class.forName("com.bytedance.ug.sdk.novel.pendant.PlanPendantServiceImpl", false, classLoader); ham(c, "triggerEvent", "pd") { chain -> if (gMasterOn && gAdOn) null else chain.proceed() }; LogUtil.info("  ✓ pendant") } catch (e: Exception) { LogUtil.warn("  PlanPendantServiceImpl 未找到") }

    try { var rc: Class<*>? = null; try { rc = Class.forName("com.dragon.read.component.biz.impl.bookmall.holder.video.VideoRedPacketHolder", false, classLoader) } catch (_: Exception) {}; if (rc != null) { hac(rc, "rp") { chain -> if (!gMasterOn || !gAdOn) chain.proceed() else { val r = chain.proceed(); try { val iv = chain.thisObject.javaClass.getField("itemView").get(chain.thisObject) as? View; iv?.visibility = View.GONE; iv?.layoutParams = ViewGroup.LayoutParams(0, 0) } catch (_: Exception) {}; r } }; LogUtil.info("  ✓ redPack") } } catch (e: Exception) { LogUtil.warn("redPack: $e") }

    try { val c = Class.forName(gNames.shortHolder, false, classLoader); module.hook(Class.forName(gNames.holderBaseS1, false, classLoader).getDeclaredMethod(gNames.shortLandscapeMethod, Boolean::class.java)).setId("fb").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> if (!gMasterOn || !gControlOn || gAutoFullscreenOn || gLandscapeFlipOn || (pauseRestoreActive())) chain.proceed() else try { if (chain.getArg(0) as? Boolean == true) { val na = (chain.args as Array<Any?>).copyOf(); na[0] = false; chain.proceed(na) } else chain.proceed() } catch (_: Exception) { chain.proceed() } }); LogUtil.info("  ✓ ${gNames.shortHolder}.${gNames.shortLandscapeMethod}") } catch (e: Exception) { LogUtil.warn("  ${gNames.shortHolder} 未找到") }

    try {
        val c = Class.forName("android.view.LayoutInflater", false, classLoader)
        ham(c, "inflate", "inf") { chain ->
            val result = chain.proceed()
            if (result is ViewGroup && uiFeaturesEnabled()) enqueueUiRoot(result)
            result
        }
        LogUtil.info("  ✓ inflate 事件合并")
    } catch (e: Exception) { LogUtil.error("inflate", e) }

    try {
        val visibility = View::class.java.getDeclaredMethod("setVisibility", Int::class.javaPrimitiveType)
        module.hook(visibility).setId("sv")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val view = chain.thisObject as? View ?: return@Hooker chain.proceed()
                if (gInternalViewMutation.get() == true) {
                    val result = chain.proceed()
                    syncCnHomeVisibility(view)
                    return@Hooker result
                }
                val requested = chain.getArg(0) as? Int ?: return@Hooker chain.proceed()
                if (requested == View.VISIBLE && LiquidGlassBar.blockOverseaReshow(view)) {
                    val args = chain.args.toTypedArray()
                    args[0] = View.INVISIBLE
                    return@Hooker chain.proceed(args)
                }
                HomeChannelControls.visibility(view, requested)?.let { desired ->
                    if (desired == requested) return@Hooker chain.proceed()
                    val args = chain.args.toTypedArray()
                    args[0] = desired
                    return@Hooker chain.proceed(args)
                }
                BottomTabControls.visibility(view, requested)?.let { desired ->
                    if (desired == requested) return@Hooker chain.proceed()
                    val args = chain.args.toTypedArray()
                    args[0] = desired
                    return@Hooker chain.proceed(args)
                }
                recordConditionalNativeVisibility(view, requested)
                if (allowRightNativeBind(view)) {
                    recordRightNativeVisibility(view, requested)
                    return@Hooker chain.proceed()
                }
                if (!gMasterOn) {
                    val result = chain.proceed()
                    syncCnHomeVisibility(view)
                    return@Hooker result
                }
                val opacity = opacityControlForView(view)
                val result = if (opacity != null && opacityEnabled(opacity)) {
                    if (!nativeSpeedHoldActive() || isNativeConditionalView(view)) rememberViewState(view, requested)
                    val args = chain.args.toTypedArray()
                    args[0] = if (preserveHostVisibility(opacity, view)) requested else View.VISIBLE
                    val result = chain.proceed(args)
                    internalViewMutation { view.alpha = opacityValue(opacity) }
                    LogUtil.incr("uiOpacityVisibilityIntercept")
                    result
                } else {
                    if (requested != View.VISIBLE && keepPauseRestored(view)) {
                        val args = chain.args.toTypedArray()
                        args[0] = View.VISIBLE
                        val result = chain.proceed(args)
                        syncCnHomeVisibility(view)
                        return@Hooker result
                    }
                    if (!nativeSpeedHoldActive()) synchronized(gSavedViewStates) { gSavedViewStates[view]?.visibility = requested }
                    if (requested != View.VISIBLE && shouldShowPausedSeriesAction(view)) {
                        val args = chain.args.toTypedArray()
                        args[0] = View.VISIBLE
                        return@Hooker chain.proceed(args)
                    }
                    val hidden = if (requested == View.VISIBLE) cachedUiVisibility(view) else null
                    if (hidden != null) {
                        rememberViewState(view, requested)
                        recordInterceptedRightHide(view, hidden)
                        val args = chain.args.toTypedArray()
                        args[0] = hidden
                        LogUtil.incr("uiVisibilityIntercept")
                        chain.proceed(args)
                    } else chain.proceed()
                }
                syncCnHomeVisibility(view)
                result
            })
        LogUtil.info("  ✓ setVisibility 仅缓存目标拦截")
    } catch (e: Throwable) { LogUtil.error("setVis", e) }

    try {
        val alphaMethod = View::class.java.getDeclaredMethod("setAlpha", java.lang.Float.TYPE)
        module.hook(alphaMethod).setId("opacityAlpha")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                if (gInternalViewMutation.get() == true) return@Hooker chain.proceed()
                val view = chain.thisObject as? View ?: return@Hooker chain.proceed()
                val channelAlpha = chain.getArg(0) as? Float
                if (channelAlpha != null) HomeChannelControls.alpha(view, channelAlpha)?.let { desired ->
                    if (desired == channelAlpha) return@Hooker chain.proceed()
                    val args = chain.args.toTypedArray()
                    args[0] = desired
                    return@Hooker chain.proceed(args)
                }
                if (channelAlpha != null) BottomTabControls.alpha(view, channelAlpha)?.let { desired ->
                    if (desired == channelAlpha) return@Hooker chain.proceed()
                    val args = chain.args.toTypedArray()
                    args[0] = desired
                    return@Hooker chain.proceed(args)
                }
                if (channelAlpha != null) recordConditionalNativeAlpha(view, channelAlpha)
                if (!gMasterOn || allowRightNativeBind(view)) return@Hooker chain.proceed()
                val control = opacityControlForView(view) ?: return@Hooker chain.proceed()
                if (!opacityEnabled(control)) {
                    if (!keepPauseRestored(view)) return@Hooker chain.proceed()
                    val nativeAlpha = gSavedViewStates[view]?.alpha ?: gPauseForcedStates[view]?.nativeAlpha
                        ?: return@Hooker chain.proceed()
                    val requested = chain.getArg(0) as? Float ?: return@Hooker chain.proceed()
                    if (requested >= nativeAlpha) return@Hooker chain.proceed()
                    val args = chain.args.toTypedArray()
                    args[0] = nativeAlpha
                    return@Hooker chain.proceed(args)
                }
                val args = chain.args.toTypedArray()
                args[0] = opacityValue(control)
                LogUtil.incr("uiOpacityAlphaIntercept")
                chain.proceed(args)
            })
        LogUtil.info("  ✓ setAlpha 透明控件拦截")
    } catch (e: Throwable) { LogUtil.error("setAlpha", e) }

    try {
        val method = ViewGroup::class.java.getDeclaredMethod(
            "addView", View::class.java, Int::class.javaPrimitiveType, ViewGroup.LayoutParams::class.java,
        )
        module.hook(method).setId("uiLocalChildAdded")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val result = chain.proceed()
                if (uiFeaturesEnabled() && Looper.myLooper() == Looper.getMainLooper()) {
                    markStartupTreeDirty()
                    val parent = chain.thisObject as? View
                    val child = chain.getArg(0) as? View
                    if (gPlayerOn && isSeriesCornerSlot(parent)) {
                        hideSeriesToolbarView(parent)
                    } else if (gPlayerOn && isSeriesCornerSlot(child)) {
                        hideSeriesToolbarView(child)
                    } else if (child != null && isVideoEventView(parent)) {
                        val strip = if (gPlayerOn && isOversea74332() &&
                            (viewEntryName(child) == "bottom_bar_container" || viewEntryName(child) == "more_operation_view"))
                            (parent?.parent as? View)?.takeIf { isOverseaEpisodeStrip(it) } else null
                        val root = strip ?: child
                        enqueueUiRoot(root)
                        guardUiFirstDraw(root)
                    }
                }
                result
            })
        LogUtil.info("  ✓ 视频局部 addView 事件")
    } catch (e: Throwable) { LogUtil.warn("局部创建事件 Hook 失败: $e") }

    try {
        val adapter = Class.forName("androidx.recyclerview.widget.RecyclerView\$Adapter", false, classLoader)
        val holder = Class.forName("androidx.recyclerview.widget.RecyclerView\$ViewHolder", false, classLoader)
        val itemView = holder.getField("itemView")
        val bind = adapter.getDeclaredMethod("bindViewHolder", holder, Int::class.javaPrimitiveType)
        module.hook(bind).setId("uiVideoHolderBound")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val result = chain.proceed()
                val instance = chain.getArg(0)
                if (instance?.javaClass?.name == gNames.shortHolder) registerShortVideoHolder(instance)
                val root = instance?.let { itemView.get(it) as? View }
                if (root != null && (chain.thisObject.javaClass.name.startsWith("com.dragon.read.component.shortvideo.") ||
                        instance.javaClass.name.startsWith("com.dragon.read.component.shortvideo.") ||
                        instance.javaClass.name == gNames.shortHolder || isVideoEventView(root))) onVideoViewBound(root)
                result
            })
        LogUtil.info("  ✓ 视频 Holder 绑定后同步隐藏")
    } catch (e: Throwable) { LogUtil.warn("视频绑定事件 Hook 失败: $e") }

    try {
        val recycler = Class.forName("androidx.recyclerview.widget.RecyclerView", false, classLoader)
        module.hook(recycler.getDeclaredMethod("setScrollState", Int::class.javaPrimitiveType))
            .setId("uiVideoScrollState")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val view = chain.thisObject as? View
                val state = chain.getArg(0) as? Int
                if (view != null && state != null) onVideoScroll(view, state)
                chain.proceed()
            })
        module.hook(recycler.getDeclaredMethod("dispatchChildAttached", View::class.java))
            .setId("uiVideoHolderAttached")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val result = chain.proceed()
                val view = chain.thisObject as? View
                if (isVideoEventView(view)) onVideoViewBound(chain.getArg(0) as? View)
                result
            })
        LogUtil.info("  ✓ 视频滑动/附着事件")
    } catch (e: Throwable) { LogUtil.warn("视频滑动事件 Hook 失败: $e") }

    val refreshLayouts = linkedMapOf("androidx.swiperefreshlayout.widget.SwipeRefreshLayout" to (pkg == TargetNames.CN_PACKAGE))
    if (pkg == TargetNames.CN_PACKAGE) {
        refreshLayouts["com.dragon.read.component.shortvideo.impl.feedtab.PullToRefreshDetectLayout"] = false
    }
    for ((className, nested) in refreshLayouts) {
        try {
            val type = Class.forName(className, false, classLoader)
            val methods = PullRefreshPolicy.methods(type, includeTouch = pkg == TargetNames.CN_PACKAGE, includeNested = nested)
            for (method in methods) {
                module.hook(method).setId("pullRefresh_${className}_${method.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
                        if (PullRefreshPolicy.blocks(gMasterOn, gRefreshOff)) {
                            LogUtil.incr("pullRefreshBlocked_${type.simpleName}_${method.name}")
                            false
                        } else chain.proceed()
                    })
            }
            LogUtil.info("  ✓ 下拉刷新入口 $className | methods=${methods.joinToString { it.name }}")
        } catch (error: Exception) {
            LogUtil.warn("  下拉刷新入口未安装 $className: ${error.javaClass.simpleName}: ${error.message}")
        }
    }

    if (gNames.topZoneTouch.isNotBlank()) try { val c = Class.forName(gNames.topZoneTouch, false, classLoader); module.hook(c.getDeclaredMethod("onTouchEvent", android.view.MotionEvent::class.java)).setId("tz1").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> if (gMasterOn && gTopZoneOn && handleTopZoneEvent(chain.getArg(0) as? android.view.MotionEvent)) true else chain.proceed() }); LogUtil.info("  ✓ ${gNames.topZoneTouch}") } catch (e: Exception) { LogUtil.warn("  ${gNames.topZoneTouch} 未找到") }
    try { val c = Class.forName("android.app.Activity", false, classLoader); module.hook(c.getDeclaredMethod("dispatchTouchEvent", android.view.MotionEvent::class.java)).setId("tz2").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> if (gMasterOn && gTopZoneOn && handleTopZoneEvent(chain.getArg(0) as? android.view.MotionEvent)) true else chain.proceed() }); LogUtil.info("  ✓ dispatchTouch") } catch (e: Exception) { LogUtil.error("tz2", e) }

    try {
        val uiUtils = Class.forName("com.bytedance.common.utility.UIUtils", false, classLoader)
        ham(uiUtils, "updateLayoutMargin", "uMargin") { chain ->
            val result = chain.proceed()
            try {
                val view = chain.getArg(0) as? View
                val mainThread = Looper.myLooper() == Looper.getMainLooper()
                if (isAdaptedHomePager(view) && (mainThread || isCnPlayerLayout())) {
                    if (mainThread) {
                        val bottom = chain.getArg(4) as? Int
                        syncHomeTabReserve(view!!, bottom?.takeIf { if (isCnPlayerLayout()) it != -3 else it >= 0 })
                    }
                    return@ham result
                }
                if (view != null && gMasterOn && (gControlOn || gPlayerOn) &&
                    !(gControlOn && opacityEnabled(OpacityControl.BASIC)) &&
                    !(gPlayerOn && opacityEnabled(OpacityControl.PLAYER))) {
                    val cls = view.javaClass.name
                    val idHit = gPkg == TargetNames.CN_PACKAGE && viewEntryName(view) == CnHost.PAGER
                    if (idHit || (!isOversea74332() && cls.contains("SingleViewPager2Container"))) {
                        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams
                        if (lp != null && lp.bottomMargin != 0) {
                            val before = lp.bottomMargin

                            if (before > gOriginalKpvBottomMarginPx) gOriginalKpvBottomMarginPx = before
                            if (!(pauseRestoreActive())) {
                                rememberNativePagerLayout(view)
                                lp.bottomMargin = 0
                                view.layoutParams = lp
                                view.requestLayout()
                                LogUtil.info("底部预留 margin 已清零(源头) | id=${viewEntryName(view)} cls=$cls | $before -> 0")
                            }
                            LogUtil.incr("kpvMarginReclaim")
                        }
                    }
                }
            } catch (_: Throwable) {}
            result
        }
        LogUtil.info("  ✓ updateLayoutMargin(底部预留源头拦截)")

        ham(uiUtils, "updateLayout", "uLayout") { chain ->
            val result = chain.proceed()
            try {
                val view = chain.getArg(0) as? View
                if (view != null && isNativeVideoFeedBottomMask(view)) collapseNativeVideoFeedBottomMask(view)
            } catch (_: Throwable) {}
            result
        }
        LogUtil.info("  ✓ updateLayout(底部遮罩残条源头拦截)")
    } catch (e: Exception) { LogUtil.warn("  UIUtils hook 未找到: $e") }

    try {
        val depend = Class.forName("com.dragon.read.component.NsCommonDependImpl", false, classLoader)
        val methods = depend.declaredMethods.filter { it.name == "getMainBottomHeight" }
        var hooked = 0
        for (m in methods) {
            try {
                module.hook(m).setId("mainBH_$hooked").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
                    val r = chain.proceed()

                    val ri = (r as? Int) ?: 0
                    if (ri > gOriginalMainBottomHeightPx) gOriginalMainBottomHeightPx = ri
                    if (!gMasterOn || !gBottomTabsOn || isOversea74332() || isCnLegacy63599() || pauseRestoreActive()) return@Hooker ri
                    if (!bottomTabsHidden() || isCnHomeHeightRequest()) r else 0
                })
                hooked++
            } catch (_: Exception) {}
        }
        if (hooked > 0) LogUtil.info("  ✓ getMainBottomHeight 仅跟随独立底部 Tab 整栏开关，共 $hooked 处")
    } catch (e: Exception) { LogUtil.warn("  NsCommonDependImpl hook 失败: $e") }
}

internal fun Hooks.installDemoHooksInternal(module: MainHook, classLoader: ClassLoader) {
    LogUtil.info("demo")
    try { val c = Class.forName("xyz.kejiyu.hongguo.MainActivity", false, classLoader); module.hook(c.getMethod("onCreate", android.os.Bundle::class.java)).setPriority(XposedInterface.PRIORITY_DEFAULT).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).setId("dm").intercept(Hooker { chain -> chain.proceed() }); LogUtil.info("demo ok") } catch (e: Exception) { LogUtil.error("demo", e) }
}
