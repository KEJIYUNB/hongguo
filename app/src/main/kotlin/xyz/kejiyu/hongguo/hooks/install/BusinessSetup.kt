package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.Application
import android.content.Context
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal fun Hooks.installBusinessHooksInternal(module: MainHook, classLoader: ClassLoader, pkg: String, resolved: TargetNames.Names? = null) {
    installBusinessSetup(module, classLoader, pkg, resolved)
    OfficialIdentity.install(module)
    DanmakuLimit.install(module, classLoader, pkg)
    installStartupUiHooks(module)
    StatusScreenRules.install(module, classLoader)
    StatusBarContrast.install(module)
    VideoBackground.install(module, classLoader)
    FullscreenComment.install(module, classLoader)
    installUpdateBlockHooks(module, classLoader)
    installAutoPlayBlockHooks(module, classLoader)
    installFeedHooks(module, classLoader, pkg)
    installInteractionHooks(module, classLoader, pkg)
    ShareVideoEntry.install(module, classLoader)
    CatalogDiagnostics.install(module, classLoader)
    WatchStatBoost.install(module, classLoader)
    HomeChannelControls.install(module, classLoader)
    BottomTabControls.install(module, classLoader)
    MineSidebarControls.install(module, classLoader, appCtx)
    HomeMenuControls.install(module, classLoader)
    MineCardsControls.install(module, classLoader, appCtx)
    MineBannerHide.install(module, classLoader)
    HistoryEditLayout.install(module, classLoader)
    installRightBindingFix(module, classLoader)
    installCommentCountLoading(module, classLoader)
    if (gNames.hostUiFamily != "native_views")
        CommentPromotionHooks.install(module, classLoader, gNames.commentPromotionStateClass, gNames.commentPromotionTextFields)
    else LogUtil.info("当前使用原生 Dialog 评论，不安装 KMP 评论状态 Hook")
    installQualityBusinessHooks(module, classLoader, pkg)
    installWindowBusinessHooks(module, classLoader, pkg)
    installSpeedHooks(module, classLoader, pkg)
    installPugcFilterHook(module, classLoader)
    installAutoFullscreenHooks(module, classLoader)
    installPlaybackHooks(module, classLoader, pkg)
    installWatchTimeHooks(module, classLoader)
    installFilingWatermarkHook(module, classLoader)
    installCommentSearchHook(module, classLoader)
    PreplayOverlayRecovery.install(module, classLoader, gNames.shortPlayerClass)
    installContentHooks(module, classLoader, pkg)
    installCnSeriesBottomReserveHooks(module)
    installLifecycleSettingsHooks(module, classLoader, pkg)
    installAdVipHooks(module, classLoader, pkg)
    NetDiag.install(module, classLoader)
    LogUtil.info("installBusinessHooks done")
    LogUtil.diagDump(true)
}

internal fun Hooks.installStartupUiHooks(module: MainHook) {
    try {
        val attach = Application::class.java.getDeclaredMethod("attach", Context::class.java)
        module.hook(attach).setId("startupApplicationAttach")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val result = chain.proceed()
                try {
                    val context = chain.getArg(0) as? Context
                    if (context != null && context.packageName == gPkg) {
                        initPrefs(context)
                        OfficialIdentity.onContextReady(context)
                    }
                } catch (e: Throwable) {
                    LogUtil.warn("Application 初始化重试: ${e.javaClass.simpleName}")
                }
                result
            })
    } catch (e: Throwable) {
        LogUtil.warn("Application 启动监听未安装: $e")
    }
    val instrumentation = android.app.Instrumentation::class.java
    for (method in instrumentation.declaredMethods.filter {
        it.name in setOf("callActivityOnCreate", "callActivityOnResume") &&
            it.parameterTypes.firstOrNull() == Activity::class.java
    }) {
        try {
            module.hook(method).setId("startupLifecycle_${method.name}_${method.parameterCount}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    val activity = chain.getArg(0) as? Activity
                    val target = activity != null && activity.packageName == gPkg
                    if (target) {
                        try { initPrefs(activity!!.applicationContext) } catch (_: Throwable) {}
                    }
                    if (target && method.name == "callActivityOnResume") {
                        try { OfficialIdentity.onActivityResumed(activity!!) } catch (_: Throwable) {}
                    }
                    val creating = target && method.name == "callActivityOnCreate"
                    if (creating) NativeStatusBarState.beginCreate()
                    val result = try { chain.proceed() } finally { if (creating) NativeStatusBarState.endCreate() }
                    if (target) {
                        try {
                            if (!gMasterOn && gMasterRestorePending) restoreMasterDisabledUi(activity, "lifecycle-ready")
                            scheduleStartupUiApply(activity)
                        } catch (e: Throwable) {
                            LogUtil.warn("首屏界面重试未启动: $e")
                        }
                    }
                    result
                })
        } catch (e: Throwable) {
            LogUtil.warn("启动生命周期监听未安装: ${method.name}: $e")
        }
    }
}

internal fun Hooks.installBusinessSetup(module: MainHook, classLoader: ClassLoader, pkg: String, resolved: TargetNames.Names? = null) {
    LogUtil.info("── installBusinessHooks ── pkg=$pkg")
    gUiResourcesReady = false
    gTargetIdSet.clear()
    gAlwaysHideIdSet.clear()
    gRightContainerIdSet.clear()
    gProgressIdSet.clear()
    gPauseRestoreIdSet.clear()
    gPlayerToolbarIdSet.clear()
    gPkg = pkg

    startPauseWatchdog()
    try {
        val processCtx = try {
            Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Context
        } catch (_: Throwable) {
            try { Class.forName("android.app.AppGlobals").getDeclaredMethod("getInitialApplication").invoke(null) as? Context } catch (_: Throwable) { null }
        }
        if (processCtx != null) {
            appCtx = processCtx.applicationContext
            initPrefs(processCtx.applicationContext)
        } else {
            LogUtil.warn("processCtx为空，暂停看门狗已启动但偏好设置走磁盘直读兜底")
        }
    } catch (e: Throwable) {
        LogUtil.warn("下载进程设置初始化失败，将使用磁盘直读兜底: ${e.javaClass.simpleName}: ${e.message}")
    }
    val detected = detectTargetPackageVersion(pkg)
    if (!detected.first.isNullOrBlank()) {
        gTargetVersionName = detected.first!!.trim().substringBefore(' ')
        gTargetVersionCode = detected.second
    }
    gNames = resolved ?: TargetNames.namesFor(pkg, gTargetVersionName.takeUnless { it == "未知" }, classLoader)

    gNames.staticHideIds.forEach { gTargetIdSet.add(it) }
    gNames.staticRightContainerIds.forEach { gRightContainerIdSet.add(it) }
    gNames.staticProgressIds.forEach { gProgressIdSet.add(it) }
    gNames.pauseRestoreIds.forEach { gPauseRestoreIdSet.add(it) }
    gNames.staticPlayerToolbarIds.forEach { gPlayerToolbarIdSet.add(it) }
    LogUtil.info("目标兼容配置=${gNames.profileId} | detectedVersion=${gTargetVersionName}(${gTargetVersionCode}) | shortHolder=${gNames.shortHolder} | holderBaseS1=${gNames.holderBaseS1} | toolbarBase=${gNames.toolbarBase} | kmpVipModel=${gNames.kmpVipModel}")
    LogUtil.info("资源兼容：hideIds=${gTargetIdSet.joinToString { "0x%08X".format(it) }} | alwaysIds=${gAlwaysHideIdSet.joinToString { "0x%08X".format(it) }} | rightIds=${gRightContainerIdSet.joinToString { "0x%08X".format(it) }} | progressIds=${gProgressIdSet.joinToString { "0x%08X".format(it) }} | pauseIds=${gPauseRestoreIdSet.joinToString { "0x%08X".format(it) }}")

}
