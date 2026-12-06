package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.*
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import java.io.File
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean
import org.luckypray.dexkit.DexKitBridge
import xyz.kejiyu.hongguo.BuildConfig
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook
import xyz.kejiyu.hongguo.SmoothDialog
import xyz.kejiyu.hongguo.UpdateChecker

internal fun Hooks.installUpdateBlockHooks(module: MainHook, classLoader: ClassLoader) {
    AppUpdateBlock.install(module, classLoader)
}

internal fun Hooks.installAdVipHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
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

    NativeAccountBridgeProtection.install(module, classLoader)

    try { val c = Class.forName(gNames.pauseAdEntryClass, false, classLoader)
        ham(c, gNames.pauseAdEntryMethod, "pauseAdEntry") { chain -> if (gMasterOn && gAdOn) null else chain.proceed() }
        LogUtil.info("  ✓ 暂停广告入口 ${gNames.pauseAdEntryClass}.${gNames.pauseAdEntryMethod}")
    } catch (e: Exception) {
        LogUtil.warn("  暂停广告入口 ${gNames.pauseAdEntryClass}.${gNames.pauseAdEntryMethod} 未找到: $e")
    }

    try { val c = Class.forName("com.dragon.read.ad.onestop.seriespause.impl.SeriesPauseAdImpl", false, classLoader)
        ham(c, "canShowPauseAd", "spCan") { chain -> if (gMasterOn && gAdOn) false else chain.proceed() }
        ham(c, "enablePauseAd", "spEnable") { chain -> if (gMasterOn && gAdOn) false else chain.proceed() }
        ham(c, "requestAd", "spReq") { chain -> if (gMasterOn && gAdOn) null else chain.proceed() }
        ham(c, "onPauseAdShow", "spShow") { chain -> if (gMasterOn && gAdOn) null else chain.proceed() }
        ham(c, "enableCoinBox", "spCoin") { chain -> if (gMasterOn && gAdOn) false else chain.proceed() }
        LogUtil.info("  ✓ SeriesPauseAdImpl 拦截") } catch (e: Exception) { LogUtil.warn("  SeriesPauseAdImpl 未找到: $e") }

    try { val c = Class.forName("com.dragon.read.pages.video.layers.advideoendlayer.AdVideoEndLayer", false, classLoader)
        ham(c, "handleVideoEvent", "veAd") { chain -> if (gMasterOn && gAdOn) { try { val ev = chain.getArg(0); val m = ev?.javaClass?.getMethod("getType"); if (m != null && (m.invoke(ev) as? Int) == 102) return@ham false } catch (_: Exception) {} }; chain.proceed() }
        ham(c, gNames.adVideoEndShowMethod, "veAdI") { chain -> if (gMasterOn && gAdOn) null else chain.proceed() }
        LogUtil.info("  ✓ 片尾广告层") } catch (e: Exception) { LogUtil.warn("  AdVideoEndLayer 未找到: $e") }

    try { val c = Class.forName("com.dragon.read.pages.video.layers.adiconlayer.AdIconLayer", false, classLoader)
        ham(c, "handleVideoEvent", "aiAd") { chain -> if (gMasterOn && gAdOn) false else chain.proceed() }
        LogUtil.info("  ✓ 广告图标层") } catch (e: Exception) { LogUtil.warn("  AdIconLayer 未找到: $e") }

    try { val c = Class.forName("com.dragon.read.component.biz.impl.privilege.PrivilegeManager", false, classLoader)
        ham(c, "isVip", "vipIsVip") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        ham(c, "isAnyVip", "vipAny") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        ham(c, "canReadShortStory", "vipRead") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        ham(c, "hasVipShortSeriesPrivilege", "vipSeries") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        ham(c, "b", "vipSubType") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        ham(c, "hasNoAdFollAllScene", "vipNoAd") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        ham(c, "hasNoAdForShortSeries", "vipNoAdS") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }

        try {
            val vim = Class.forName("com.dragon.read.user.model.VipInfoModel", false, classLoader)
            val vct = Class.forName("com.dragon.read.rpc.model.VipCommonSubType", false, classLoader)
            val vc = vim.getDeclaredConstructor(String::class.java, String::class.java, String::class.java, Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, vct)
            vc.isAccessible = true
            val de = vct.getEnumConstants()[0]
            val fakeModel = { vc.newInstance("2099-12-31 23:59:59", "1", "99999999", true, false, 0, true, de) }
            c.declaredMethods.filter { it.name == "getVipInfo" }.forEachIndexed { i, m -> try { module.hook(m).setId("vipGetInfo_$i").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) fakeModel() else chain.proceed() }) } catch (_: Exception) {} }
            module.hook(c.getDeclaredMethod("getAllVipInfo")).setId("vipGetAll").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) java.util.Collections.singletonList(fakeModel()) else chain.proceed() })
            LogUtil.info("  ✓ getVipInfo 模型")
        } catch (e2: Exception) { LogUtil.warn("  getVipInfo 模型 hook 失败: $e2") }
        LogUtil.info("  ✓ VIP 解锁 (PrivilegeManager)") } catch (e: Exception) { LogUtil.warn("  PrivilegeManager 未找到: $e") }
    try { val c = Class.forName("com.dragon.read.component.NsUserInfoDependImpl", false, classLoader)
        ham(c, "isVip", "nsVip") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        try {
            val vim = Class.forName("com.dragon.read.user.model.VipInfoModel", false, classLoader)
            val vct = Class.forName("com.dragon.read.rpc.model.VipCommonSubType", false, classLoader)
            val vc = vim.getDeclaredConstructor(String::class.java, String::class.java, String::class.java, Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, vct)
            vc.isAccessible = true
            val de = vct.getEnumConstants()[0]
            module.hook(c.getDeclaredMethod("getVipInfoModel")).setId("vipGetModel").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) vc.newInstance("2099-12-31 23:59:59", "1", "99999999", true, false, 0, true, de) else chain.proceed() })
            LogUtil.info("  ✓ getVipInfoModel")
        } catch (e2: Exception) { LogUtil.warn("  getVipInfoModel hook 失败: $e2") }
        LogUtil.info("  ✓ NsUserInfoDependImpl.isVip") } catch (e: Exception) { LogUtil.warn("  NsUserInfoDependImpl 未找到: $e") }
    try { val c = Class.forName("com.dragon.read.component.NsComicAdDependImpl", false, classLoader)
        ham(c, "isVipUser", "comicVip") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        LogUtil.info("  ✓ NsComicAdDependImpl.isVipUser") } catch (e: Exception) { LogUtil.warn("  NsComicAdDependImpl 未找到: $e") }

    try {
        val eCls = Class.forName(gNames.kmpVipModel, false, classLoader)
        val eCtor = eCls.getDeclaredConstructor(String::class.java, String::class.java, String::class.java, java.lang.Boolean::class.java, java.lang.Boolean::class.java, Integer::class.java, java.lang.Boolean::class.java, Integer::class.java, java.lang.Boolean::class.java, Integer::class.java, java.lang.Boolean::class.java)
        eCtor.isAccessible = true
        var kmpHooked = 0
        for (svc in gNames.kmpAcctService) {
            try {
                val c = Class.forName(svc, false, classLoader)
                module.hook(c.getDeclaredMethod("getVipInfo")).setId("kmpVipInfo_$svc").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
                    if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) { try { eCtor.newInstance("1", "2099-12-31 23:59:59", "99999999", true, true, 0, true, 0, true, 0, true) } catch (_: Exception) { chain.proceed() } } else chain.proceed()
                })
                kmpHooked++
            } catch (_: Exception) {}
        }
        LogUtil.info("  ✓ KMP getVipInfo hooked=$kmpHooked ($gNames.kmpVipModel)") } catch (e: Exception) { LogUtil.warn("  KMP vip 模型 ${gNames.kmpVipModel} 未找到: $e") }
    try { val c = Class.forName("com.dragon.read.component.biz.impl.NsVipImpl", false, classLoader)
        ham(c, "isVip", "nvVip") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        ham(c, "isSpecificVipOrHigher", "nvSpec") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        ham(c, "canShowVipCenter", "nvCenter") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        LogUtil.info("  ✓ NsVipImpl") } catch (e: Exception) { LogUtil.warn("  NsVipImpl 未找到: $e") }
}

internal fun Hooks.installBusinessHooksInternal(module: MainHook, classLoader: ClassLoader, pkg: String, resolved: TargetNames.Names? = null) {
    installBusinessSetup(module, classLoader, pkg, resolved)
    installStartupUiHooks(module)
    StatusScreenRules.install(module, classLoader)
    StatusBarContrast.install(module)
    VideoBackground.install(module, classLoader)
    FullscreenComment.install(module, classLoader)
    installUpdateBlockHooks(module, classLoader)
    installAutoPlayBlockHooks(module, classLoader)
    installFeedHooks(module, classLoader, pkg)
    installInteractionHooks(module, classLoader, pkg)
    HomeChannelControls.install(module, classLoader)
    BottomTabControls.install(module, classLoader)
    HistoryEditLayout.install(module, classLoader)
    installRightBindingFix(module, classLoader)
    installCommentCountLoading(module, classLoader)
    CommentPromotionHooks.install(module, classLoader, gNames.commentPromotionStateClass, gNames.commentPromotionTextFields)
    installQualityBusinessHooks(module, classLoader, pkg)
    installWindowBusinessHooks(module, classLoader, pkg)
    installSpeedHooks(module, classLoader, pkg)
    installPugcFilterHook(module, classLoader)
    installAutoFullscreenHooks(module, classLoader)
    installPlaybackHooks(module, classLoader, pkg)
    PreplayOverlayRecovery.install(module, classLoader, gNames.shortPlayerClass)
    installContentHooks(module, classLoader, pkg)
    installCnSeriesBottomReserveHooks(module)
    installLifecycleSettingsHooks(module, classLoader, pkg)
    installAdVipHooks(module, classLoader, pkg)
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
                    if (context != null && context.packageName == gPkg) initPrefs(context)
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
                    val creating = target && method.name == "callActivityOnCreate"
                    if (creating) NativeStatusBarState.beginCreate()
                    val result = try { chain.proceed() } finally { if (creating) NativeStatusBarState.endCreate() }
                    if (target) {
                        try {
                            NativeStatusBarState.capture(activity!!)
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
    gTargetIdSet.clear()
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
    LogUtil.info("资源兼容：hideIds=${gTargetIdSet.joinToString { "0x%08X".format(it) }} | rightIds=${gRightContainerIdSet.joinToString { "0x%08X".format(it) }} | progressIds=${gProgressIdSet.joinToString { "0x%08X".format(it) }} | pauseIds=${gPauseRestoreIdSet.joinToString { "0x%08X".format(it) }}")

}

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

    try { val c = Class.forName(gNames.shortHolder, false, classLoader); module.hook(Class.forName(gNames.holderBaseS1, false, classLoader).getDeclaredMethod(gNames.shortLandscapeMethod, Boolean::class.java)).setId("fb").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> if (!gMasterOn || !gControlOn || gAutoFullscreenOn || (gRestoreControlsOnPause && gVideoPaused)) chain.proceed() else try { if (chain.getArg(0) as? Boolean == true) { val na = (chain.args as Array<Any?>).copyOf(); na[0] = false; chain.proceed(na) } else chain.proceed() } catch (_: Exception) { chain.proceed() } }); LogUtil.info("  ✓ ${gNames.shortHolder}.${gNames.shortLandscapeMethod}") } catch (e: Exception) { LogUtil.warn("  ${gNames.shortHolder} 未找到") }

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
                HomeChannelControls.visibility(view, requested)?.let { desired ->
                    val args = chain.args.toTypedArray()
                    args[0] = desired
                    return@Hooker chain.proceed(args)
                }
                BottomTabControls.visibility(view, requested)?.let { desired ->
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
                    val args = chain.args.toTypedArray()
                    args[0] = desired
                    return@Hooker chain.proceed(args)
                }
                if (channelAlpha != null) BottomTabControls.alpha(view, channelAlpha)?.let { desired ->
                    val args = chain.args.toTypedArray()
                    args[0] = desired
                    return@Hooker chain.proceed(args)
                }
                (chain.getArg(0) as? Float)?.let { recordConditionalNativeAlpha(view, it) }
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
                    val idHit = gPkg == TargetNames.CN_PACKAGE && viewEntryName(view) == "kr9"
                    if (idHit || (!isOversea74332() && cls.contains("SingleViewPager2Container"))) {
                        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams
                        if (lp != null && lp.bottomMargin != 0) {
                            val before = lp.bottomMargin

                            if (before > gOriginalKpvBottomMarginPx) gOriginalKpvBottomMarginPx = before
                            if (!(gRestoreControlsOnPause && gVideoPaused)) {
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
                if (view != null && gMasterOn && (gControlOn || gPlayerOn) &&
                    !(gControlOn && opacityEnabled(OpacityControl.BASIC)) &&
                    !(gPlayerOn && opacityEnabled(OpacityControl.PLAYER)) &&
                    viewEntryName(view) == (if (gPkg == TargetNames.CN_PACKAGE) "arv" else "bottom_tab_mask") && view.visibility != View.GONE) {
                    rememberViewState(view)
                    setModuleVisibility(view, View.GONE)
                    view.requestLayout()
                    LogUtil.info("底部遮罩残条已 GONE(源头) | h=${view.height}px")
                    LogUtil.incr("arcResidueGone")
                }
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
                    if (isCnHomeHeightRequest()) return@Hooker r
                    if (ri > gOriginalMainBottomHeightPx) gOriginalMainBottomHeightPx = ri

                    val collapseBottom = bottomTabsHidden()
                    if (collapseBottom && !isOversea74332()) 0 else ri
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
                    if (gMasterOn && gControlOn && !(gRestoreControlsOnPause && gVideoPaused)) {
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
                if (gMasterOn && gControlOn && !(gRestoreControlsOnPause && gVideoPaused)) {
                    mainHandler.post { reclaimFeedViewportBottomMargin(root) }
                }
                result
            })

            ham(feedClazz, "onConfigurationChanged", "feedViewportConfig_${pkg.hashCode()}") { chain ->
                val result = chain.proceed()
                if (gMasterOn && gControlOn && !(gRestoreControlsOnPause && gVideoPaused)) {
                    val root = try { gCurrentActivity?.window?.decorView } catch (_: Throwable) { null }
                    for (delay in longArrayOf(0L, 24L, 90L, 180L)) {
                        mainHandler.postDelayed({
                            if (gMasterOn && gControlOn && !(gRestoreControlsOnPause && gVideoPaused)) {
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

internal enum class RightControlKind { AUTHOR, LIKE, COMMENT, FAVORITE, SHARE, RELATED }
internal data class SavedViewState(var visibility: Int, val alpha: Float)
internal data class PauseForcedState(
    val visibility: Int,
    val alpha: Float,
    val translationX: Float,
    val translationY: Float,
    val nativeVisibility: Int,
    val nativeAlpha: Float,
)
internal data class SavedBottomLayoutState(
    val width: Int,
    val height: Int,
    val paddingLeft: Int,
    val paddingTop: Int,
    val paddingRight: Int,
    val paddingBottom: Int,
    val marginLeft: Int?,
    val marginTop: Int?,
    val marginRight: Int?,
    val marginBottom: Int?,
    val bottomToTop: Int?,
    val bottomToBottom: Int?,
    val goneBottomMargin: Int?,
)
internal data class ShortVideoHolderState(
    val ref: java.lang.ref.WeakReference<Any>,
    var playbackState: Int,
    var updatedAt: Long,
)
internal data class PanelPalette(
    val page: Int,
    val surface: Int,
    val surfaceAlt: Int,
    val text: Int,
    val textSecondary: Int,
    val accent: Int,
    val accentSoft: Int,
    val divider: Int,
    val switchOffThumb: Int,
    val switchOffTrack: Int,
    val switchOnTrack: Int,
)
internal data class NativeSettingsSpec(
    val listMethods: Set<String>,
    val itemClass: String,
    val clickClass: String,
    val checkedClass: String?,
    val style: String,
    val callbackClass: String,
    val callbackMethod: String,
)

object Hooks {

    internal var gPrefs: SharedPreferences? = null

    @Volatile internal var gMasterOn = false
    internal var gStatusOn = false
    internal var gStatusPauseShowOn = false
    @Volatile internal var gStatusContrastOn = false
    internal const val STATUS_CONTRAST_PREF = "status_bar_auto_contrast"
    internal const val STATUS_PAUSE_SHOW_PREF = "status_bar_show_on_pause"
    @Volatile internal var gBlockAppUpdate = false
    internal const val BLOCK_APP_UPDATE_PREF = "block_app_update"
    internal var gControlOn = false
    internal var gRightAuthorOn = false
    internal var gRightLikeOn = false
    internal var gRightCommentOn = false
    internal var gRightFavoriteOn = false
    internal var gRightShareOn = false
    internal var gRightRelatedOn = false
    internal var gHomeTabsOn = false
    internal var gHomeMenuOn = false
    internal var gHomeSearchOn = false
    internal var gVideoInfoOn = false
    internal var gDanmakuOn = false
    internal var gFullscreenWatchHideOn = false
    internal var gAutoFullscreenOn = false
    @Volatile internal var gAutoPlayOff = false
    internal var gPlayerOn = false
    internal var gAdOn = false
    internal var gCommentPromotionOn = false
    internal var gRefreshOff = false
    internal var gTopZoneOn = false
    internal var gNavBarOff = false
    internal var gProgressOff = false
    internal var gRestoreControlsOnPause = false
    internal var gBlockPugcOn = false
    internal const val PUG_VIDEO_PREF = "block_pugc_video"
    internal var gBlockLiveOn = false
    internal const val LIVE_FEED_PREF = "block_feed_live"
    internal var gVipOn = false
    internal var gVipIconOn = false
    internal var gMaxQualityOn = false
    internal var gHideQualityNoticeOn = false
    @Volatile internal var gLastQualityNoticeResolution = ""
    internal const val HIDE_QUALITY_NOTICE_PREF = "hide_quality_notice"

    internal var gDefaultSpeedOn = false
    internal var gDefaultSpeed = 1.0f
    @Volatile internal var gManualSpeedPriority = false
    internal const val MANUAL_SPEED_PRIORITY_PREF = "manual_speed_priority"
    private val gNativeSpeedScope = object : ThreadLocal<Int>() {
        override fun initialValue(): Int = 0
    }
    private val gManualSpeedControllers = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Any, String>())
    private val gSpeedMediaMethods = java.util.concurrent.ConcurrentHashMap<Class<*>, Method>()
    internal const val DEFAULT_SPEED_PREF = "default_speed"
    internal const val DEFAULT_SPEED_VALUE_PREF = "default_speed_value"
    internal val DEFAULT_SPEED_OPTIONS = floatArrayOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 3.0f)
    internal var gDoubleTapCommentOn = false
    internal var gDoubleTapFullscreenOn = false
    internal const val DOUBLE_TAP_FULLSCREEN_PREF = "double_tap_comment_fullscreen"

    internal const val RIGHT_CONTROL_SPLIT_PREF = "right_controls_split_v1"
    internal const val RIGHT_AUTHOR_PREF = "right_author_hide"
    internal const val RIGHT_LIKE_PREF = "right_like_hide"
    internal const val RIGHT_COMMENT_PREF = "right_comment_hide"
    internal const val RIGHT_FAVORITE_PREF = "right_favorite_hide"
    internal const val RIGHT_SHARE_PREF = "right_share_hide"
    internal const val RIGHT_RELATED_PREF = "right_related_hide"
    internal const val HOME_TABS_PREF = "home_tabs_hide"
    internal const val HOME_CHANNEL_MODE_PREF = "home_channels_individual"
    internal const val HOME_CHANNEL_KEYS_PREF = "home_channels_hidden"
    internal const val HOME_CHANNEL_SHOWN_PREF = "home_channels_shown"
    internal const val HOME_CHANNEL_BLOCKED_PREF = "home_channels_blocked_v2"
    internal val gKnownBottomTabMasks = java.util.Collections.synchronizedMap(java.util.WeakHashMap<View, Boolean>())
    internal var gBottomTabsOn = false
    internal var gBottomTabsIndividual = false
    internal var gHiddenBottomTabs: Set<String> = emptySet()
    internal const val BOTTOM_TABS_HIDE_PREF = "bottom_tabs_hide"
    internal const val BOTTOM_TABS_MODE_PREF = "bottom_tabs_individual"
    internal const val BOTTOM_TABS_BLOCKED_PREF = "bottom_tabs_blocked_v1"
    internal var gHomeChannelsIndividual = false
    internal var gHiddenHomeChannels: Set<String> = emptySet()
    private var gHomeChannelSelectionReady = false
    internal const val HOME_MENU_PREF = "home_menu_hide"
    internal const val HOME_SEARCH_PREF = "home_search_hide"
    internal const val VIDEO_INFO_PREF = "video_info_hide"
    internal const val DANMAKU_PREF = "danmaku_button_hide"
    internal const val FULLSCREEN_WATCH_PREF = "fullscreen_watch_hide"
    internal const val AUTO_FULLSCREEN_PREF = "auto_landscape_fullscreen"
    internal const val AUTO_PLAY_OFF_PREF = "auto_play_off"

    internal var gOledProtectOn = false

    internal var gNotificationMenuOn = false
    @Volatile internal var gRecoverySafetyDialogShowing = false
    @Volatile internal var gRecoverySafetyWarningIgnored = false
    @Volatile internal var gRecoverySafetyStartupCheckScheduled = false
    @Volatile internal var gRecoverySafetyStartupCheckDone = false
    @Volatile internal var gRecoverySafetyStartedActivityCount = 0
    @Volatile internal var gRecoverySafetyAppBackgrounded = true
    @Volatile internal var gTargetUpdatePromptShowing = false
    @Volatile internal var gTargetUpdatePromptVersion = ""
    internal val gTargetUpdatePromptedVersions: MutableSet<String> =
        java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    internal var gDownloadLimitUnlimitOn = false
    internal const val DOWNLOAD_LIMIT_PREF = "download_limit_unlimit"
    internal const val DOWNLOAD_LIMIT_EPISODE_PREF = "download_limit_one_day_episode"
    internal const val DOWNLOAD_LIMIT_SERIES_PREF = "download_limit_one_day_series"
    internal const val DOWNLOAD_LIMIT_TOTAL_PREF = "download_limit_total_series"
    internal const val DOWNLOAD_LIMIT_AB_KEY = "video_download_limit_expansion_v711"
    internal const val DOWNLOAD_LIMIT_DEFAULT_VALUE = 99999
    internal var gDownloadOneDayEpisode = DOWNLOAD_LIMIT_DEFAULT_VALUE
    internal var gDownloadOneDaySeries = DOWNLOAD_LIMIT_DEFAULT_VALUE
    internal var gDownloadTotalSeries = DOWNLOAD_LIMIT_DEFAULT_VALUE
    @Volatile internal var gVideoPaused = false

    internal val gEngineMaxResolution = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<Any, Any>()
    )

    internal val gControllerMaxResolution = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<Any, Any>()
    )

    internal val gKnownPercentSpeedPlayers = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<Any, Boolean>()
    )
    internal val gKnownFloatSpeedPlayers = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<Any, Boolean>()
    )
    internal val gKnownSpeedControllers = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<Any, Boolean>()
    )
    internal val gKnownSpeedLayouts = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<Any, Boolean>()
    )

    internal val gRightViewAgencies = mutableListOf<java.lang.ref.WeakReference<Any>>()
    internal val gKnownRightControlViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, RightControlKind>()
    )
    internal val gKnownRightRoots = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )
    @Volatile internal var gLastRightControlRefreshAt = 0L
    @Volatile internal var gLastDoubleTapCommentAt = 0L
    @Volatile internal var gCommentDialogClosedAt = 0L
    @Volatile internal var gRightControlGesture = false
    @Volatile internal var gLastManualTapAt = 0L
    @Volatile internal var gLastManualTapX = 0f
    @Volatile internal var gLastManualTapY = 0f
    @Volatile internal var gCommentDialogShowing = false
    internal val gCommentOpenInFlight = AtomicBoolean(false)
    internal var gActiveCommentDialog: java.lang.ref.WeakReference<android.app.Dialog>? = null
    @Volatile internal var gCommentLayoutFreezeUntil = 0L

    @Volatile internal var gSuppressDoubleTapLikeUntil = 0L
    @Volatile internal var gResidualTapPauseMuteUntil = 0L

    internal val gForcedShortMaskVisibility = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Int>()
    )

    internal val gSavedViewStates = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, SavedViewState>()
    )

    internal val gPauseForcedStates = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, PauseForcedState>()
    )

    internal val gCleanMaskViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )
    internal val gKnownQualityNoticeViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )
    internal val gQualityNoticeInlineViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )
    internal val gInternalViewMutation = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    internal val gSavedTopMargins = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Int>()
    )

    internal val gSavedBottomLayoutStates = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, SavedBottomLayoutState>()
    )

    internal val gSeriesGuardedViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )

    internal val gKnownSeriesToolbars = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Int>()
    )

    internal val gSeriesKindLoggedViews: MutableSet<View> =
        java.util.Collections.newSetFromMap(java.util.WeakHashMap<View, Boolean>())

    internal val gWatchPlayerPaddingReserves = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Int>()
    )
    internal val gWatchPlayerRatioReserves = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, String>()
    )
    internal val gWatchPlayerHeightReserves = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Int>()
    )
    internal val gWatchPlayerBottomToBottomReserves = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Int>()
    )

    internal val gPlayerChainDumped: MutableSet<View> =
        java.util.Collections.newSetFromMap(java.util.WeakHashMap<View, Boolean>())

    private val WATCH_PLAYER_CLASSES = setOf(
        "com.ss.android.videoshop.mediaview.LayerHostMediaLayout",
        "com.ss.android.videoshop.mediaview.SimpleMediaView",
        "com.dragon.read.video.BaseVideoView",
        "com.dragon.read.novelvideo.SimpleVideoView"
    )

    private fun isWatchPlayerNode(v: View?): Boolean {
        if (v == null) return false
        val cls = try { v.javaClass.name } catch (_: Throwable) { return false }
        return cls in WATCH_PLAYER_CLASSES || cls == gNames.playbackState
    }

    internal val gKnownRefreshAccessoryViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )
    internal val gKnownHomeTabViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )
    internal val gKnownHomeMenuViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )
    internal val gKnownHomeSearchViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )
    internal val gKnownVideoInfoViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )
    internal val gKnownDanmakuViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )
    internal val gKnownFullscreenWatchViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )

    internal val gKnownMainBottomNavViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )

    internal val gKnownFullSeriesEntryViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )

    internal val gKnownFeedSeriesEntryViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )

    internal var gOriginalMainBottomHeightPx = 0

    internal var gOriginalKpvBottomMarginPx = 0

    @Volatile internal var gLastPauseLineDumpAt = 0L

    internal val gKnownBottomBackdropViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )

    internal val gSavedNativeNavBarColors = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<Activity, Int>()
    )

    internal val gFeedViewportNativeBottomMargins = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Int>()
    )
    internal val gKnownFeedViewportViews = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<View, Boolean>()
    )

    internal val gVideoToolbarLayers = mutableListOf<java.lang.ref.WeakReference<Any>>()
    internal val gToolbarBaseLayers = mutableListOf<java.lang.ref.WeakReference<Any>>()
    internal val gShortVideoHolders = mutableListOf<ShortVideoHolderState>()
    internal val gShortSeriesFragments =
        mutableListOf<java.lang.ref.WeakReference<Any>>()
    internal val gCnHomeFragments =
        mutableListOf<java.lang.ref.WeakReference<Any>>()
    internal var gLastVideoStateAt = 0L
    internal var gLastVideoStateReason = "init"
    @Volatile internal var gLastHeavyRestoreAt = 0L
    internal val gShortControlsUnsupported = java.util.Collections.synchronizedSet(HashSet<String>())
    internal val gCleanManagerUnsupported = java.util.Collections.synchronizedSet(HashSet<String>())
    internal var gLastWindowedMode: Boolean? = null

    internal var gReceiverRegistered = false
    internal var gCurrentActivity: Activity? = null

    internal val gTargetIdSet = mutableSetOf<Int>()
    internal val gRightContainerIdSet = mutableSetOf<Int>()
    internal val gProgressIdSet = mutableSetOf<Int>()
    internal val gPauseRestoreIdSet = mutableSetOf<Int>()
    internal val gPlayerToolbarIdSet = mutableSetOf<Int>()
    internal val hideClasses: List<String> get() = listOf(gNames.hideView1, gNames.hideView2).filter { it.isNotBlank() }
    @Volatile internal var gNames: TargetNames.Names = TargetNames.CN
    @Volatile internal var gPkg = TargetNames.CN_PACKAGE
    @Volatile internal var gTargetVersionName = "未知"
    @Volatile internal var gTargetVersionCode = -1L

    internal val mainHandler = Handler(Looper.getMainLooper())
    internal var appCtx: Context? = null
    internal var gIsNight = false
    internal var gSettingsActivity: Activity? = null
    internal val gKejiyuBtnTag = "KEJIYU_BTN_TAG"
    internal val gKejiyuSettingsWrapperTag = "KEJIYU_SETTINGS_WRAPPER_TAG"

    internal var gTopZoneTracking = false
    internal var gTopZoneActive = false
    internal var gTopZoneStartY = 0f
    internal const val TOP_ZONE_HEIGHT = 250

    internal fun refreshRuntimeContext(ctx: Context) {
        val context = ctx.applicationContext ?: ctx
        if (context.packageName != gPkg) return
        appCtx = context
        if (gTargetVersionCode >= 0L && gTargetVersionName.isNotBlank() && gTargetVersionName != "未知") return
        try {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(gPkg, 0)
            val version = info.versionName?.trim()?.substringBefore(' ')
            if (!version.isNullOrEmpty()) {
                gTargetVersionName = version
                gTargetVersionCode = info.longVersionCode
                LogUtil.info("运行上下文就绪 | target=$gPkg | version=$version | code=$gTargetVersionCode")
            }
        } catch (e: Throwable) {
            LogUtil.debug("启动版本读取暂未就绪: ${e.javaClass.simpleName}")
        }
    }

    internal fun scheduleStartupUiApply(activity: Activity) {
        if (activity.packageName != gPkg || activity.isFinishing || activity.isDestroyed) return
        initPrefs(activity.applicationContext)
        if (gCurrentActivity !== activity) stopPeriodicScan()
        gCurrentActivity = activity
        StatusScreenRules.changed()
        AutoClose.bind(activity)
        startPeriodicScan()
        refreshVideoPauseState("lifecycle-ready")
        requestUiRefresh()
        if (isCnPlayerLayout() && gMasterOn && gPlayerOn) guardUiFirstDraw(activity.window.decorView)
    }

    @Synchronized
    internal fun initPrefs(ctx: Context) {
        refreshRuntimeContext(ctx)
        if (gPrefs == null) {
            gPrefs = ctx.getSharedPreferences("kejiyu", 0)
            ControlOpacityStore.load(gPrefs!!)
            VideoBackgroundStore.load(gPrefs!!)
            AutoCloseStore.load(gPrefs!!)
            StatusScreenPolicy.load(gPrefs!!)

            gMasterOn = gPrefs!!.getBoolean("master_on", false)
            gStatusOn = gPrefs!!.getBoolean("status_bar", false)
            gStatusPauseShowOn = gPrefs!!.getBoolean(STATUS_PAUSE_SHOW_PREF, false)
            gStatusContrastOn = gPrefs!!.getBoolean(STATUS_CONTRAST_PREF, false)
            gBlockAppUpdate = gPrefs!!.getBoolean(BLOCK_APP_UPDATE_PREF, false)
            gControlOn = gPrefs!!.getBoolean("control_hide", false)
            if (!gPrefs!!.contains(RIGHT_CONTROL_SPLIT_PREF)) {
                gPrefs!!.edit()
                    .putBoolean(RIGHT_AUTHOR_PREF, gControlOn)
                    .putBoolean(RIGHT_LIKE_PREF, gControlOn)
                    .putBoolean(RIGHT_COMMENT_PREF, gControlOn)
                    .putBoolean(RIGHT_FAVORITE_PREF, gControlOn)
                    .putBoolean(RIGHT_SHARE_PREF, gControlOn)
                    .putBoolean(RIGHT_RELATED_PREF, gControlOn)
                    .putBoolean(RIGHT_CONTROL_SPLIT_PREF, true)
                    .commit()
            }
            gRightAuthorOn = gPrefs!!.getBoolean(RIGHT_AUTHOR_PREF, false)
            gRightLikeOn = gPrefs!!.getBoolean(RIGHT_LIKE_PREF, false)
            gRightCommentOn = gPrefs!!.getBoolean(RIGHT_COMMENT_PREF, false)
            gRightFavoriteOn = gPrefs!!.getBoolean(RIGHT_FAVORITE_PREF, false)
            gRightShareOn = gPrefs!!.getBoolean(RIGHT_SHARE_PREF, false)
            gRightRelatedOn = gPrefs!!.getBoolean(RIGHT_RELATED_PREF, false)
            gHomeTabsOn = gPrefs!!.getBoolean(HOME_TABS_PREF, false)
            gBottomTabsOn = gPrefs!!.getBoolean(BOTTOM_TABS_HIDE_PREF, false)
            gBottomTabsIndividual = gPrefs!!.getBoolean(BOTTOM_TABS_MODE_PREF, false)
            gHiddenBottomTabs = BottomTabPolicy.decode(gPrefs!!.getString(BOTTOM_TABS_BLOCKED_PREF, "") ?: "")
            gHomeChannelsIndividual = gPrefs!!.getBoolean(HOME_CHANNEL_MODE_PREF, false)
            gHiddenHomeChannels = HomeChannelPolicy.decode(gPrefs!!.getString(HOME_CHANNEL_BLOCKED_PREF, "").orEmpty())
            gHomeChannelSelectionReady = gPrefs!!.contains(HOME_CHANNEL_BLOCKED_PREF) ||
                !gPrefs!!.contains(HOME_CHANNEL_SHOWN_PREF) && !gPrefs!!.contains(HOME_CHANNEL_KEYS_PREF)
            gHomeMenuOn = gPrefs!!.getBoolean(HOME_MENU_PREF, false)
            gHomeSearchOn = gPrefs!!.getBoolean(HOME_SEARCH_PREF, false)
            gVideoInfoOn = gPrefs!!.getBoolean(VIDEO_INFO_PREF, false)
            if (!gPrefs!!.contains(DANMAKU_PREF)) {
                gPrefs!!.edit().putBoolean(DANMAKU_PREF, gVideoInfoOn).apply()
            }
            gDanmakuOn = gPrefs!!.getBoolean(DANMAKU_PREF, false)
            gFullscreenWatchHideOn = gPrefs!!.getBoolean(FULLSCREEN_WATCH_PREF, false)
            gAutoFullscreenOn = gPrefs!!.getBoolean(AUTO_FULLSCREEN_PREF, false)
            gAutoPlayOff = gPrefs!!.getBoolean(AUTO_PLAY_OFF_PREF, false)
            StartupHistory.enabled = gPrefs!!.getBoolean(StartupHistory.PREF, false)
            CloudControlUnlock.enabled = gPrefs!!.getBoolean(CloudControlUnlock.PREF, false)
            LogUtil.info("prefs dump | master=$gMasterOn control=$gControlOn tabs=$gHomeTabsOn menu=$gHomeMenuOn search=$gHomeSearchOn videoInfo=$gVideoInfoOn status=$gStatusOn player=$gPlayerOn ad=$gAdOn refresh=$gRefreshOff topZone=$gTopZoneOn blockPugc=$gBlockPugcOn autoPlayOff=$gAutoPlayOff blockAppUpdate=$gBlockAppUpdate")
            gPlayerOn = gPrefs!!.getBoolean("player_bar", false)
            gAdOn = gPrefs!!.getBoolean("ad_block", false)
            gCommentPromotionOn = gPrefs!!.getBoolean("comment_promotion_hide", false)
            gRefreshOff = gPrefs!!.getBoolean("pull_refresh", false)
            gTopZoneOn = gPrefs!!.getBoolean("top_zone", false)
            gNavBarOff = gPrefs!!.getBoolean("nav_bar_off", false)
            gProgressOff = gPrefs!!.getBoolean("progress_off", false)
            gRestoreControlsOnPause = gPrefs!!.getBoolean("restore_controls_pause", false)
            gBlockPugcOn = gPrefs!!.getBoolean(PUG_VIDEO_PREF, false)
            gBlockLiveOn = gPrefs!!.getBoolean(LIVE_FEED_PREF, false)
            LogUtil.info("内容过滤 | blockPugc=$gBlockPugcOn | blockLive=$gBlockLiveOn | keys=$PUG_VIDEO_PREF,$LIVE_FEED_PREF")
            gVipOn = gPrefs!!.getBoolean("vip_unlock", false)
            gVipIconOn = gPrefs!!.getBoolean("vip_icon", false)
            gMaxQualityOn = gPrefs!!.getBoolean("max_quality", false)
            gHideQualityNoticeOn = gPrefs!!.getBoolean(HIDE_QUALITY_NOTICE_PREF, false)
            gDefaultSpeedOn = gPrefs!!.getBoolean(DEFAULT_SPEED_PREF, false)
            gDefaultSpeed = normalizeDefaultSpeed(gPrefs!!.getFloat(DEFAULT_SPEED_VALUE_PREF, 1.0f))
            gManualSpeedPriority = gPrefs!!.getBoolean(MANUAL_SPEED_PRIORITY_PREF, false)
            gDoubleTapCommentOn = gPrefs!!.getBoolean("double_tap_comment", false)
            gDoubleTapFullscreenOn = gPrefs!!.getBoolean(DOUBLE_TAP_FULLSCREEN_PREF, false)
            gOledProtectOn = gPrefs!!.getBoolean("oled_protect", false)
            gNotificationMenuOn = gPrefs!!.getBoolean("notification_menu", false)
            gDownloadLimitUnlimitOn = gPrefs!!.getBoolean(DOWNLOAD_LIMIT_PREF, false)
            gDownloadOneDayEpisode = gPrefs!!.getInt(DOWNLOAD_LIMIT_EPISODE_PREF, DOWNLOAD_LIMIT_DEFAULT_VALUE)
            gDownloadOneDaySeries = gPrefs!!.getInt(DOWNLOAD_LIMIT_SERIES_PREF, DOWNLOAD_LIMIT_DEFAULT_VALUE)
            gDownloadTotalSeries = gPrefs!!.getInt(DOWNLOAD_LIMIT_TOTAL_PREF, DOWNLOAD_LIMIT_DEFAULT_VALUE)
        }
        AutoClose.bind(ctx)
    }
    internal fun opacityHideEnabled(control: OpacityControl): Boolean = when (control) {
        OpacityControl.BASIC -> gControlOn
        OpacityControl.AUTHOR -> gRightAuthorOn
        OpacityControl.LIKE -> gRightLikeOn
        OpacityControl.COMMENT -> gRightCommentOn
        OpacityControl.FAVORITE -> gRightFavoriteOn
        OpacityControl.SHARE -> gRightShareOn
        OpacityControl.RELATED -> gRightRelatedOn
        OpacityControl.HOME_TABS -> gHomeTabsOn
        OpacityControl.HOME_MENU -> gHomeMenuOn
        OpacityControl.HOME_SEARCH -> gHomeSearchOn
        OpacityControl.VIDEO_INFO -> gVideoInfoOn
        OpacityControl.DANMAKU -> gDanmakuOn
        OpacityControl.FULLSCREEN_WATCH -> gFullscreenWatchHideOn
        OpacityControl.PLAYER -> gPlayerOn
        OpacityControl.PROGRESS -> gProgressOff
    }

    internal fun opacityEnabled(control: OpacityControl): Boolean =
        ControlOpacityPolicy.transparentVisible(
            gMasterOn && opacityHideEnabled(control),
            ControlOpacityStore.isEnabled(control),
            gRestoreControlsOnPause && gVideoPaused,
        )

    internal fun opacityValue(control: OpacityControl): Float = ControlOpacityStore.alpha(control)

    internal fun opacityControlForRight(kind: RightControlKind): OpacityControl = when (kind) {
        RightControlKind.AUTHOR -> OpacityControl.AUTHOR
        RightControlKind.LIKE -> OpacityControl.LIKE
        RightControlKind.COMMENT -> OpacityControl.COMMENT
        RightControlKind.FAVORITE -> OpacityControl.FAVORITE
        RightControlKind.SHARE -> OpacityControl.SHARE
        RightControlKind.RELATED -> OpacityControl.RELATED
    }

    internal fun opacityControlForView(view: View): OpacityControl? {
        if (isVideoRenderNode(view)) return null
        if (HomeChannelControls.contains(view) || BottomTabControls.contains(view) ||
            isMainBottomNavContainer(view) || isNativeVideoFeedBottomMask(view)) return null
        synchronized(gKnownRightControlViews) { gKnownRightControlViews[view] }?.let { return opacityControlForRight(it) }
        if (synchronized(gKnownHomeTabViews) { gKnownHomeTabViews.containsKey(view) }) return OpacityControl.HOME_TABS
        if (synchronized(gKnownHomeMenuViews) { gKnownHomeMenuViews.containsKey(view) }) return OpacityControl.HOME_MENU
        if (synchronized(gKnownHomeSearchViews) { gKnownHomeSearchViews.containsKey(view) }) return OpacityControl.HOME_SEARCH
        if (synchronized(gKnownVideoInfoViews) { gKnownVideoInfoViews.containsKey(view) }) return OpacityControl.VIDEO_INFO
        if (synchronized(gKnownDanmakuViews) { gKnownDanmakuViews.containsKey(view) }) return OpacityControl.DANMAKU
        if (synchronized(gKnownFullscreenWatchViews) { gKnownFullscreenWatchViews.containsKey(view) }) return OpacityControl.FULLSCREEN_WATCH
        if (synchronized(gUiProgressTargets) { gUiProgressTargets.containsKey(view) }) return OpacityControl.PROGRESS
        if (gPlayerOn && isCnSeriesTitleContainer(view)) rememberSeriesToolbar(view, 1)
        if (synchronized(gKnownSeriesToolbars) { gKnownSeriesToolbars.containsKey(view) } || isKnownSeriesBarAny(view)) return OpacityControl.PLAYER
        if (synchronized(gSavedViewStates) { gSavedViewStates.containsKey(view) } || gUiHiddenTargets.containsKey(view)) return OpacityControl.BASIC
        return null
    }

    internal fun isNativeConditionalView(view: View): Boolean = generateSequence(view) { it.parent as? View }.take(12).any { node ->
        generateSequence<Class<*>>(node.javaClass) { it.superclass }.any { PauseRestorePolicy.nativeConditional(it.name) } ||
            synchronized(gKnownRightControlViews) { gKnownRightControlViews[node] }?.let {
                it == RightControlKind.AUTHOR || it == RightControlKind.RELATED
            } == true || node is ImageView && (viewEntryName(node) == "iv_pugc_follow_status" ||
                isCnPlayerLayout() && viewEntryName(node) == "eyv")
    }

    internal fun recordConditionalNativeVisibility(view: View, visibility: Int) {
        val saved = synchronized(gSavedViewStates) { gSavedViewStates[view] }
        val paused = synchronized(gPauseForcedStates) { gPauseForcedStates[view] }
        if (saved == null && paused == null ||
            !isNativeConditionalView(view) && opacityControlForView(view) != OpacityControl.HOME_TABS &&
            !isMainBottomNavContainer(view) && !isNativeVideoFeedBottomMask(view)) return
        if (saved != null) synchronized(gSavedViewStates) { saved.visibility = visibility }
        if (paused != null) synchronized(gPauseForcedStates) {
            gPauseForcedStates[view] = paused.copy(visibility = visibility, nativeVisibility = visibility)
        }
    }

    internal fun recordConditionalNativeAlpha(view: View, alpha: Float) {
        val saved = synchronized(gSavedViewStates) { gSavedViewStates[view] }
        val paused = synchronized(gPauseForcedStates) { gPauseForcedStates[view] }
        if (saved == null && paused == null ||
            !isNativeConditionalView(view) && opacityControlForView(view) != OpacityControl.HOME_TABS &&
            !isMainBottomNavContainer(view) && !isNativeVideoFeedBottomMask(view)) return
        if (saved != null) synchronized(gSavedViewStates) { gSavedViewStates[view] = saved.copy(alpha = alpha) }
        if (paused != null) synchronized(gPauseForcedStates) {
            gPauseForcedStates[view] = paused.copy(alpha = alpha, nativeAlpha = alpha)
        }
    }

    internal fun preserveHostVisibility(control: OpacityControl, view: View): Boolean =
        control == OpacityControl.HOME_TABS || isNativeConditionalView(view) || isOversea74332() && when (control) {
        OpacityControl.HOME_TABS, OpacityControl.HOME_MENU, OpacityControl.HOME_SEARCH, OpacityControl.VIDEO_INFO, OpacityControl.DANMAKU, OpacityControl.FULLSCREEN_WATCH -> true
        OpacityControl.PLAYER -> gKnownSeriesToolbars[view] == OVERSEA_EPISODE_STRIP || gKnownFeedSeriesEntryViews.containsKey(view)
        else -> false
    }

    internal fun applyOpacity(view: View, control: OpacityControl): Boolean {
        if (isVideoRenderNode(view) || BottomTabControls.contains(view) ||
            isMainBottomNavContainer(view) || isNativeVideoFeedBottomMask(view)) return false
        if (!opacityEnabled(control)) return false
        rememberViewState(view)
        gUiHiddenTargets.remove(view)
        val visibility = if (preserveHostVisibility(control, view)) gSavedViewStates[view]?.visibility ?: view.visibility else View.VISIBLE
        internalViewMutation {
            view.visibility = visibility
            view.alpha = opacityValue(control)
        }
        return true
    }

    internal fun clearOpacity(view: View, control: OpacityControl? = opacityControlForView(view)) {
        if (isVideoRenderNode(view)) return
        if (control == null || opacityEnabled(control)) return
        if (!gMasterOn || !opacityHideEnabled(control) || gRestoreControlsOnPause && gVideoPaused) {
            restoreView(view)
            return
        }
        val state = synchronized(gSavedViewStates) { gSavedViewStates[view] } ?: return
        internalViewMutation { view.alpha = state.alpha }
    }

    internal fun savePref(key: String, value: Boolean) {
        val editor = gPrefs?.edit()?.putBoolean(key, value) ?: return
        if (key == MANUAL_SPEED_PRIORITY_PREF || key == DEFAULT_SPEED_PREF || key == "master_on") resetManualSpeed()

        if (key == DOWNLOAD_LIMIT_PREF || key == DEFAULT_SPEED_PREF || key == "master_on") editor.commit()
        else editor.apply()
    }

    internal fun normalizeDefaultSpeed(value: Float): Float {
        if (!value.isFinite()) return 1.0f
        return DEFAULT_SPEED_OPTIONS.minByOrNull { kotlin.math.abs(it - value) } ?: 1.0f
    }

    internal fun defaultSpeedPercent(): Int = (normalizeDefaultSpeed(gDefaultSpeed) * 100f + 0.5f).toInt()

    internal fun formatSpeed(value: Float): String {
        val v = normalizeDefaultSpeed(value)
        return if (kotlin.math.abs(v - v.toInt().toFloat()) < 0.001f) "${v.toInt()}.0x"
        else ("%.2fx".format(java.util.Locale.US, v)).replace("0x", "x")
    }

    internal fun defaultSpeedSummary(): String = "当前 ${formatSpeed(gDefaultSpeed)}"

    internal fun saveDefaultSpeedValue(value: Float) {
        resetManualSpeed()
        gDefaultSpeed = normalizeDefaultSpeed(value)
        gPrefs?.edit()?.putFloat(DEFAULT_SPEED_VALUE_PREF, gDefaultSpeed)?.commit()
    }

    internal fun speedMediaKey(controller: Any): String {
        return try {
            val method = gSpeedMediaMethods.getOrPut(controller.javaClass) {
                controller.javaClass.getMethod(gNames.speedControllerMediaKeyMethod)
            }
            method.invoke(controller)?.toString().orEmpty()
        } catch (_: Throwable) { "" }
    }

    internal fun resetManualSpeed() {
        synchronized(gManualSpeedControllers) { gManualSpeedControllers.clear() }
    }

    internal fun isManualSpeedActive(): Boolean {
        if (!gManualSpeedPriority) return false
        if ((gNativeSpeedScope.get() ?: 0) > 0) return true
        val active = synchronized(gManualSpeedControllers) { gManualSpeedControllers.entries.map { it.key to it.value } }
        var found = false
        for ((controller, key) in active) {
            if (speedMediaKey(controller) != key) gManualSpeedControllers.remove(controller)
            else found = true
        }
        return found
    }

    internal fun withSpeedSource(controller: Any, source: String, action: () -> Any?): Any? {
        if (!gMasterOn || !gDefaultSpeedOn || !gManualSpeedPriority) return action()
        val manual = source == "LONG_PRESS" || source == "HORIZONTAL_DRAG" || source == "SPEED_LOCK"
        val release = source == "LONG_PRESS_RELEASE" || source == "PLAYER_RESTORE"
        if (!manual && !release) return action()
        if (manual) gManualSpeedControllers[controller] = speedMediaKey(controller)
        val previous = gNativeSpeedScope.get() ?: 0
        gNativeSpeedScope.set(previous + 1)
        return try {
            action()
        } finally {
            gNativeSpeedScope.set(previous)
            if (release) {
                gManualSpeedControllers.remove(controller)
                mainHandler.post { applySpeedToController(controller, "manual-release") }
            }
        }
    }

    internal fun defaultSpeedEnabledNow(): Boolean = gMasterOn && gDefaultSpeedOn && !isManualSpeedActive()

    internal fun weakPlayerSnapshot(map: MutableMap<Any, Boolean>): List<Any> {
        return try { synchronized(map) { map.keys.toList() } } catch (_: Throwable) { emptyList() }
    }

    internal fun findSpeedMethod(clazz: Class<*>, name: String, vararg parameterTypes: Class<*>): java.lang.reflect.Method? {
        try {
            return clazz.getMethod(name, *parameterTypes).apply { isAccessible = true }
        } catch (_: Throwable) {}

        var current: Class<*>? = clazz
        while (current != null) {
            val type = current
            try {
                return type.getDeclaredMethod(name, *parameterTypes).apply { isAccessible = true }
            } catch (_: Throwable) {}
            current = type.superclass
        }
        return null
    }

    internal fun applySpeedToPercentPlayer(player: Any, reason: String): Boolean {
        if (!defaultSpeedEnabledNow()) return false
        return try {
            val method = player.javaClass.getMethod("setPlaySpeed", Integer.TYPE)
            method.invoke(player, defaultSpeedPercent())
            LogUtil.incr("defaultSpeedImmediatePercent")
            true
        } catch (_: Throwable) {
            try {
                val method = player.javaClass.getDeclaredMethod("setPlaySpeed", Integer.TYPE).apply { isAccessible = true }
                method.invoke(player, defaultSpeedPercent())
                LogUtil.incr("defaultSpeedImmediatePercent")
                true
            } catch (e: Throwable) {
                LogUtil.debug("默认倍速 percent 应用失败[$reason]: ${e.javaClass.simpleName}: ${e.message}")
                false
            }
        }
    }

    internal fun applySpeedToFloatPlayer(player: Any, reason: String): Boolean {
        if (!defaultSpeedEnabledNow()) return false
        return try {
            val method = player.javaClass.getMethod("setSpeed", java.lang.Float.TYPE)
            method.invoke(player, gDefaultSpeed)
            LogUtil.incr("defaultSpeedImmediateFloat")
            true
        } catch (_: Throwable) {
            try {
                val method = player.javaClass.getDeclaredMethod("setSpeed", java.lang.Float.TYPE).apply { isAccessible = true }
                method.invoke(player, gDefaultSpeed)
                LogUtil.incr("defaultSpeedImmediateFloat")
                true
            } catch (e: Throwable) {
                LogUtil.debug("默认倍速 float 应用失败[$reason]: ${e.javaClass.simpleName}: ${e.message}")
                false
            }
        }
    }

    internal fun applySpeedToController(controller: Any, reason: String): Boolean {
        if (!defaultSpeedEnabledNow()) return false
        var applied = false

        val setterNames = arrayOf(gNames.speedControllerSetMethod)
        for (name in setterNames) {
            try {
                val method = findSpeedMethod(
                    controller.javaClass,
                    name,
                    Boolean::class.javaPrimitiveType!!,
                    java.lang.Float.TYPE,
                    Boolean::class.javaPrimitiveType!!,
                ) ?: continue
                method.invoke(controller, false, gDefaultSpeed, false)
                LogUtil.incr("defaultSpeedImmediateController")
                applied = true
                break
            } catch (e: Throwable) {
                LogUtil.debug("默认倍速 controller.$name 应用失败[$reason]: ${e.javaClass.simpleName}: ${e.message}")
            }
        }

        try {
            val uiMethod = findSpeedMethod(
                controller.javaClass,
                gNames.speedControllerUiMethod,
                java.lang.Float.TYPE,
                Boolean::class.javaPrimitiveType!!,
            )
            if (uiMethod != null) {
                uiMethod.invoke(controller, gDefaultSpeed, false)
                LogUtil.incr("defaultSpeedImmediateControllerUi")
                applied = true
            }
        } catch (e: Throwable) {
            LogUtil.debug("默认倍速 controller UI 同步失败[$reason]: ${e.javaClass.simpleName}: ${e.message}")
        }
        return applied
    }

    internal fun applySpeedToLayout(layout: Any, reason: String): Boolean {
        if (!defaultSpeedEnabledNow()) return false
        return try {
            val method = findSpeedMethod(layout.javaClass, gNames.speedLayoutTextMethod, java.lang.Float.TYPE) ?: return false
            method.invoke(layout, gDefaultSpeed)
            LogUtil.incr("defaultSpeedImmediateUi")
            true
        } catch (e: Throwable) {
            LogUtil.debug("默认倍速标题显示同步失败[$reason]: ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    internal fun applyDefaultSpeedNow(reason: String) {
        if (!defaultSpeedEnabledNow()) return
        val run = Runnable {
            if (!defaultSpeedEnabledNow()) return@Runnable
            var players = 0
            var controllers = 0
            var layouts = 0
            weakPlayerSnapshot(gKnownPercentSpeedPlayers).forEach { if (applySpeedToPercentPlayer(it, reason)) players++ }
            weakPlayerSnapshot(gKnownFloatSpeedPlayers).forEach { if (applySpeedToFloatPlayer(it, reason)) players++ }
            weakPlayerSnapshot(gKnownSpeedControllers).forEach { if (applySpeedToController(it, reason)) controllers++ }
            weakPlayerSnapshot(gKnownSpeedLayouts).forEach { if (applySpeedToLayout(it, reason)) layouts++ }
            LogUtil.info("默认倍速立即应用 | speed=${formatSpeed(gDefaultSpeed)} | players=$players | controllers=$controllers | layouts=$layouts | reason=$reason")
        }
        if (Looper.myLooper() == Looper.getMainLooper()) run.run() else mainHandler.post(run)
    }

    private var defaultSpeedApplyTask: Runnable? = null

    private fun cancelDefaultSpeedApply() {
        defaultSpeedApplyTask?.let { mainHandler.removeCallbacks(it) }
        defaultSpeedApplyTask = null
    }

    internal fun scheduleDefaultSpeedApply(reason: String) {
        if (!defaultSpeedEnabledNow()) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { scheduleDefaultSpeedApply(reason) }
            return
        }
        if (defaultSpeedApplyTask != null) {
            LogUtil.incr("defaultSpeedApplyCoalesced")
            return
        }
        val owner = java.lang.ref.WeakReference(gCurrentActivity)
        val delays = longArrayOf(120L, 300L, 480L)
        var attempt = 0
        val task = object : Runnable {
            override fun run() {
                if (defaultSpeedApplyTask !== this) return
                if (!defaultSpeedEnabledNow() || owner.get() !== gCurrentActivity) {
                    defaultSpeedApplyTask = null
                    return
                }
                applyDefaultSpeedNow("$reason/$attempt")
                if (attempt < delays.size) mainHandler.postDelayed(this, delays[attempt++])
                else defaultSpeedApplyTask = null
            }
        }
        defaultSpeedApplyTask = task
        mainHandler.post(task)
    }

    internal fun saveDownloadLimitValues(episode: Int, series: Int, total: Int) {
        gDownloadOneDayEpisode = episode
        gDownloadOneDaySeries = series
        gDownloadTotalSeries = total
        gPrefs?.edit()
            ?.putInt(DOWNLOAD_LIMIT_EPISODE_PREF, episode)
            ?.putInt(DOWNLOAD_LIMIT_SERIES_PREF, series)
            ?.putInt(DOWNLOAD_LIMIT_TOTAL_PREF, total)
            ?.commit()
    }

    internal fun readBooleanPrefFromDisk(key: String, defaultValue: Boolean = false): Boolean {
        try {
            val dataDir = try {
                appCtx?.applicationInfo?.dataDir
            } catch (_: Throwable) { null } ?: "/data/user/0/$gPkg"
            val file = java.io.File(dataDir, "shared_prefs/kejiyu.xml")
            if (!file.isFile) return defaultValue
            java.io.FileInputStream(file).use { input ->
                val parser = android.util.Xml.newPullParser()
                parser.setInput(input, "UTF-8")
                var event = parser.eventType
                while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                    if (event == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "boolean") {
                        if (parser.getAttributeValue(null, "name") == key) {
                            return parser.getAttributeValue(null, "value")?.toBooleanStrictOrNull() ?: defaultValue
                        }
                    }
                    event = parser.next()
                }
            }
        } catch (_: Throwable) {}
        return defaultValue
    }

    internal fun readIntPrefFromDisk(key: String, defaultValue: Int): Int {
        try {
            val dataDir = try {
                appCtx?.applicationInfo?.dataDir
            } catch (_: Throwable) { null } ?: "/data/user/0/$gPkg"
            val file = java.io.File(dataDir, "shared_prefs/kejiyu.xml")
            if (!file.isFile) return defaultValue
            java.io.FileInputStream(file).use { input ->
                val parser = android.util.Xml.newPullParser()
                parser.setInput(input, "UTF-8")
                var event = parser.eventType
                while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                    if (event == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "int") {
                        if (parser.getAttributeValue(null, "name") == key) {
                            return parser.getAttributeValue(null, "value")?.toIntOrNull() ?: defaultValue
                        }
                    }
                    event = parser.next()
                }
            }
        } catch (_: Throwable) {}
        return defaultValue
    }

    internal fun downloadUnlimitEnabledNow(): Boolean {
        val master = readBooleanPrefFromDisk("master_on", gMasterOn)
        val feature = readBooleanPrefFromDisk(DOWNLOAD_LIMIT_PREF, gDownloadLimitUnlimitOn)
        return master && feature
    }

    internal fun currentDownloadLimitValues(): Triple<Int, Int, Int> {
        fun clean(v: Int): Int = v.coerceIn(1, 999_999_999)
        val episode = clean(readIntPrefFromDisk(DOWNLOAD_LIMIT_EPISODE_PREF, gDownloadOneDayEpisode))
        val series = clean(readIntPrefFromDisk(DOWNLOAD_LIMIT_SERIES_PREF, gDownloadOneDaySeries))
        val total = clean(readIntPrefFromDisk(DOWNLOAD_LIMIT_TOTAL_PREF, gDownloadTotalSeries))
        return Triple(episode, series, total)
    }

    internal fun customDownloadLimitJson(): String {
        val (episode, series, total) = currentDownloadLimitValues()
        return "{\"one_day_max_episode_limit\":" + episode +
            ",\"one_day_max_series_limit\":" + series +
            ",\"total_max_series_limit\":" + total + "}"
    }

    internal fun overwriteDownloadLimitObject(obj: Any?): Boolean {
        if (obj == null) return false
        val (episode, series, total) = currentDownloadLimitValues()
        val fields = gNames.downloadLimitFields
        if (fields.size != 3 || fields.distinct().size != 3) return false
        val values = fields.zip(listOf(episode, series, total))
        return try {
            var changed = false
            for ((name, value) in values) {
                try {
                    val f = obj.javaClass.getDeclaredField(name)
                    if (f.type == Int::class.javaPrimitiveType) {
                        f.isAccessible = true
                        f.setInt(obj, value)
                        changed = true
                    }
                } catch (_: Throwable) {}
            }
            changed
        } catch (_: Throwable) { false }
    }
    internal fun resolveEntryId(
        entry: String,
        root: View?,
        targetSet: MutableSet<Int> = gTargetIdSet,
        logPrefix: String = "资源",
    ) {
        if (root == null) return
        try {
            val id = root.resources.getIdentifier(entry, "id", gPkg)
            if (id > 0 && targetSet.add(id)) LogUtil.info("$logPrefix $entry ID: $id")
        } catch (_: Exception) {}
    }
    internal fun resolvePauseRestoreIds(root: View?) {
        if (root == null) return
        if (gPkg == TargetNames.OVERSEA_PACKAGE) {
            resolveEntryId("right_interact_container", root, gPauseRestoreIdSet, "暂停恢复资源")
            resolveEntryId("ly_tools_bar_icon", root, gPauseRestoreIdSet, "暂停恢复资源")
        } else {
            resolveEntryId("hen", root, gPauseRestoreIdSet, "暂停恢复资源")
        }
    }
    private val gVideoRenderSafetyLogged = java.util.Collections.synchronizedMap(java.util.WeakHashMap<View, Boolean>())

    internal fun isVideoRenderNode(v: View?): Boolean {
        if (v == null) return false
        fun nameMatches(view: View): Boolean {
            if (view is android.view.TextureView || view is android.view.SurfaceView) return true
            val name = view.javaClass.name
            return name.contains("TextureContainerLayout") || name.contains("SurfaceContainerLayout") ||
                name.contains("LayerHostMediaLayout") || name.contains("VideoPatchLayout") ||
                name.contains("SimpleMediaView") || name.contains("TextureVideoView") ||
                name.contains("TTTextureView") || name.contains("TTSurfaceView") ||
                name == "android.view.TextureView" || name == "android.view.SurfaceView"
        }
        if (nameMatches(v) || v !is ViewGroup || v.childCount > 8) return nameMatches(v)
        for (i in 0 until v.childCount) {
            if (nameMatches(v.getChildAt(i))) return true
        }
        return false
    }

    internal fun blockVideoRenderHide(v: View, source: String): Boolean {
        if (!isVideoRenderNode(v)) return false
        if (gVideoRenderSafetyLogged.put(v, true) == null) {
            LogUtil.warn("已阻止国际版播放器渲染节点隐藏 | source=$source | class=${v.javaClass.name} | id=${viewEntryName(v)}")
        }
        return true
    }

    internal fun quickMatch(v: View?): Boolean {
        if (v == null || isVideoRenderNode(v) || isMainBottomNavContainer(v) || isNativeVideoFeedBottomMask(v)) return false
        LogUtil.incr("matchCall")
        try { val id = v.id; if (id > 0 && gTargetIdSet.contains(id)) { LogUtil.incr("matchHit"); return true } } catch (_: Exception) {}
        try { if (v.javaClass.name in hideClasses) { LogUtil.incr("matchHit"); return true } } catch (_: Exception) {}
        if (CatalogVisibilityPolicy.hideEntry(gMasterOn, gPlayerOn, gRestoreControlsOnPause && gVideoPaused) &&
            (isKnownFullSeriesEntry(v) || isHomeFullSeriesEntry(v)) && !inCnHomeFeed(v)) {
            LogUtil.incr("matchHit")
            return true
        }
        if (isKnownBottomBackdrop(v) || isHomeBottomBackdropMarker(v)) { LogUtil.incr("matchHit"); return true }
        return false
    }

    private const val SERIES_CORNER = 3
    internal const val OVERSEA_EPISODE_STRIP = 4

    internal fun isOverseaEpisodeStrip(view: View?): Boolean {
        if (!isOversea74332() || view !is FrameLayout || viewEntryName(view) != "bottom_container" ||
            viewEntryName(view.parent as? View) != "series_controller_content_new" || view.childCount != 1) return false
        val row = view.getChildAt(0) as? ViewGroup ?: return false
        var catalog = false
        var operations = false
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i)
            when (viewEntryName(child)) {
                "bottom_bar_container" -> catalog = child is LinearLayout
                "more_operation_view" -> operations = child is ViewGroup
            }
        }
        if (!catalog || !operations) return false
        var ancestor = view.parent as? View
        while (ancestor != null) {
            if (viewEntryName(ancestor) == "fragment_view_pager" && ancestor.javaClass.name.endsWith(".SeriesScrollViewPager")) return true
            ancestor = ancestor.parent as? View
        }
        return false
    }

    internal fun isSeriesCornerSlot(view: View?): Boolean {
        if (!isCnPlayerLayout() || view == null) return false
        val parent = view.parent as? View ?: return false
        return when (view) {
            is FrameLayout -> viewEntryName(view) == "c97" && viewEntryName(parent) == "i3y"
            is LinearLayout -> parent.javaClass.name == "com.dragon.read.component.shortvideo.ssbiz.bottom.view.BottomOperationsView" &&
                viewEntryName(view) == "apn"
            else -> false
        }
    }

    internal fun isFullscreenWatchControl(v: View?): Boolean {
        if (v == null) return false
        if (isCnPlayerLayout() && v is LinearLayout && viewEntryName(v.parent as? View) == "jte" &&
            (0 until v.childCount).any { (v.getChildAt(it) as? TextView)?.let { label ->
                viewEntryName(label) == "cz3" && label.text.toString() == "全屏观看"
            } == true }) return true
        val targetClass = gNames.fullscreenWatchClass
        if (targetClass.isBlank() || v.javaClass.name != targetClass || v !is ViewGroup) return false
        val labelId = try { v.resources.getIdentifier("desc_text", "id", gPkg) } catch (_: Throwable) { 0 }
        val iconId = try { v.resources.getIdentifier("left_icon", "id", gPkg) } catch (_: Throwable) { 0 }
        return labelId > 0 && iconId > 0 && v.findViewById<TextView>(labelId) != null &&
            v.findViewById<View>(iconId) != null
    }

    internal fun isInsideCurrentActivityDecor(v: View?): Boolean {
        if (v == null) return false
        val decor = try { gCurrentActivity?.window?.decorView } catch (_: Throwable) { null } ?: return false
        var node: View? = v
        var guard = 0
        while (node != null && guard++ < 80) {
            if (node === decor) return true
            node = node.parent as? View
        }
        return false
    }

    internal fun viewEntryName(v: View?): String {
        if (v == null) return ""
        return try {
            if (v.id > 0) v.resources.getResourceEntryName(v.id) else ""
        } catch (_: Throwable) { "" }
    }

    internal fun collectUiTexts(root: View?, maxDepth: Int = 4): List<String> {
        if (root == null) return emptyList()
        val out = ArrayList<String>(8)
        fun walk(v: View, depth: Int) {
            if (depth > maxDepth || out.size >= 24) return
            if (v is TextView) {
                val text = try { v.text?.toString()?.trim().orEmpty() } catch (_: Throwable) { "" }
                if (text.isNotEmpty()) out.add(text)
            }
            val desc = try { v.contentDescription?.toString()?.trim().orEmpty() } catch (_: Throwable) { "" }
            if (desc.isNotEmpty()) out.add(desc)
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i), depth + 1)
            }
        }
        walk(root, 0)
        return out
    }

    internal fun isInsideHomeHeader(view: View?): Boolean {
        var node = view
        var depth = 0
        while (node != null && depth++ < 10) {
            val entryName = viewEntryName(node)
            if (entryName in setOf("j0d", "j0e")) return true
            if (gPkg == TargetNames.OVERSEA_PACKAGE && entryName == "top_header_container") return true
            node = node.parent as? View
        }
        return false
    }

    internal fun isOverseaHomeHeaderContainer(view: View?): Boolean {
        return gPkg == TargetNames.OVERSEA_PACKAGE &&
            viewEntryName(view) == "top_header_container"
    }

    internal fun isOverseaHomeHeaderDirectChild(view: View?): Boolean {
        return view != null && isOverseaHomeHeaderContainer(view.parent as? View)
    }

    internal fun isOversea74332(): Boolean = gPkg == TargetNames.OVERSEA_PACKAGE && gTargetVersionCode == 74332L

    private fun hasParentPath(view: View, vararg entries: String): Boolean {
        var node = view
        for (entry in entries) {
            node = node.parent as? View ?: return false
            if (viewEntryName(node) != entry) return false
        }
        return true
    }

    private fun isOverseaHeaderAction(view: View?, entry: String): Boolean =
        view != null && viewEntryName(view) == entry && hasParentPath(view, "top_header_constraint_layout", "top_header_container")

    internal fun isOverseaHomeTopTab(view: View?): Boolean {
        if (isOversea74332()) return view is ViewGroup && isOverseaHeaderAction(view, "series_mall_tab")
        if (view !is ViewGroup || !isOverseaHomeHeaderDirectChild(view)) return false
        return HomeChannelControls.hasTabs(view)
    }

    internal fun isOverseaHomeSearchButton(view: View?): Boolean {
        if (isOversea74332()) return isOverseaHeaderAction(view, "search_tool_container") ||
            (view != null && viewEntryName(view) == "scroll_search_bar" && hasParentPath(view, "new_search_area", "top_header_container"))
        if (!isOverseaHomeHeaderDirectChild(view) || isOverseaHomeTopTab(view)) return false
        val target = view ?: return false
        val header = target.parent as? View ?: return false
        val width = if (target.width > 0) target.width else target.measuredWidth
        val height = if (target.height > 0) target.height else target.measuredHeight
        val headerWidth = if (header.width > 0) header.width else header.measuredWidth
        val density = try { target.resources.displayMetrics.density.coerceAtLeast(0.1f) } catch (_: Throwable) { return false }
        if (width <= 0 || height <= 0 || headerWidth <= 0) return false
        val location = IntArray(2)
        val headerLocation = IntArray(2)
        try {
            target.getLocationOnScreen(location)
            header.getLocationOnScreen(headerLocation)
        } catch (_: Throwable) {
            return false
        }
        val rightAligned = location[0] >= headerLocation[0] + headerWidth * 0.72f
        val compact = width / density in 20f..88f && height / density in 20f..60f
        return rightAligned && compact
    }

    internal fun isCnProfile(): Boolean = gPkg == TargetNames.CN_PACKAGE

    internal fun isCnPlayerLayout(): Boolean = isCnProfile()

    internal fun isCnHomeHeightRequest(): Boolean = isCnPlayerLayout() && Thread.currentThread().stackTrace.any {
        it.className == "com.dragon.read.component.biz.impl.bookmall.rb" && it.methodName == "ob"
    }

    private fun isCnFeedHeaderChild(view: View?, id: String): Boolean {
        if (!isCnPlayerLayout() || viewEntryName(view) != id) return false
        val parent = view?.parent as? View ?: return false
        return viewEntryName(parent) == "j93" && viewEntryName(parent.parent as? View) == "j94"
    }

    internal fun isHomeTopTab(view: View?): Boolean {
        if (view == null) return false
        if (isCnProfile()) {
            return (viewEntryName(view) == "hy7" && isInsideHomeHeader(view)) ||
                (isCnFeedHeaderChild(view, "i4t") && view.javaClass.name.endsWith(".SlidingTabLayout"))
        }
        return isOverseaHomeTopTab(view)
    }

    internal fun isHomeMenuButton(view: View?): Boolean {
        if (isOversea74332()) return isOverseaHeaderAction(view, "iv_drawer")
        return (isCnProfile() && viewEntryName(view) == "eqk" && isInsideHomeHeader(view)) ||
            isCnFeedHeaderChild(view, "ew6")
    }

    internal fun isHomeSearchButton(view: View?): Boolean {
        if (isCnProfile()) {
            val idName = viewEntryName(view)
            return ((idName == "hs2" || idName == "hny") && isInsideHomeHeader(view)) ||
                isCnFeedHeaderChild(view, "hyz")
        }
        return isOverseaHomeSearchButton(view)
    }

    private val overseaInfoSections = setOf("main_info_container", "secondary_info_container", "short_series_info_tag_list",
        "short_series_sub_info_container", "lower_hot_comment_view")

    internal fun isVideoInfoBlock(view: View?): Boolean {
        if (isOversea74332()) {
            if (view !is ViewGroup) return false
            return when (viewEntryName(view)) {
                in overseaInfoSections -> hasParentPath(view, "series_info_panel_container", "series_info_panel")
                "root_view" -> view.javaClass.name.endsWith(".infoheader.WrapWidthLinearLayout") &&
                    hasParentPath(view, "", "series_info_header_view", "info_header_container", "series_info_panel_container")
                "series_info_bottom_root" -> view.parent.let { it is View && it.javaClass.name.endsWith(".infobottom.ShortSeriesInfoBottomView") &&
                    hasParentPath(it, "info_bottom_container", "series_info_panel_container") }
                else -> false
            }
        }
        if (!isCnProfile() || view == null) return false
        if (view is FrameLayout && viewEntryName(view) == "ach") return true
        val parent = view.parent as? ViewGroup ?: return false
        if (isCnInfoRow(parent)) return !containsViewClass(view, gNames.danmakuEntranceClass, 2)
        val row = parent.parent as? ViewGroup ?: return false
        return isCnInfoRow(row) && containsViewClass(parent, gNames.danmakuEntranceClass, 2) && !isDanmakuEntrance(view)
    }

    internal fun containsViewClass(view: View?, className: String, depth: Int): Boolean {
        if (view == null || className.isBlank()) return false
        if (view.javaClass.name == className) return true
        if (depth <= 0 || view !is ViewGroup) return false
        for (index in 0 until view.childCount) {
            if (containsViewClass(view.getChildAt(index), className, depth - 1)) return true
        }
        return false
    }

    internal fun isCnInfoRow(view: ViewGroup): Boolean {
        if (view !is LinearLayout || view.parent !is FrameLayout) return false
        return containsViewClass(view, gNames.danmakuEntranceClass, 2) &&
            containsViewClass(view, gNames.videoInfoHeaderClass, 2)
    }

    internal fun isDanmakuEntrance(view: View?): Boolean {
        if (view !is ViewGroup) return false
        val name = view.javaClass.name
        if (name.isBlank() || name != gNames.danmakuEntranceClass) return false
        if (isCnProfile()) return true
        return isOversea74332() && viewEntryName(view) == "publish_danmaku_view" &&
            (hasParentPath(view, "damaku_line_container", "series_info_panel_container", "series_info_panel") ||
                hasParentPath(view, "damaku_line_container", "book_info_panel"))
    }

    internal fun applyOptionalHide(
        view: View,
        enabled: Boolean,
        tracked: MutableMap<View, Boolean>,
        counter: String,
        hiddenVisibility: Int = View.GONE,
    ) {
        if (gMasterOn && enabled && gRestoreControlsOnPause && gVideoPaused && tracked === gKnownVideoInfoViews) {
            restorePausedVideoInfoView(view)
            return
        }
        if (!gMasterOn || !enabled || (gRestoreControlsOnPause && gVideoPaused)) {
            val wasTracked = synchronized(tracked) { tracked.remove(view) != null }
            if (wasTracked) restoreView(view)
            return
        }
        synchronized(tracked) { tracked[view] = true }
        val control = when {
            tracked === gKnownHomeTabViews -> OpacityControl.HOME_TABS
            tracked === gKnownHomeMenuViews -> OpacityControl.HOME_MENU
            tracked === gKnownHomeSearchViews -> OpacityControl.HOME_SEARCH
            tracked === gKnownVideoInfoViews -> OpacityControl.VIDEO_INFO
            tracked === gKnownDanmakuViews -> OpacityControl.DANMAKU
            tracked === gKnownFullscreenWatchViews -> OpacityControl.FULLSCREEN_WATCH
            else -> null
        }
        if (control != null && applyOpacity(view, control)) return
        clearOpacity(view, control)
        val nativeVisibility = if (tracked === gKnownHomeTabViews) gSavedViewStates[view]?.visibility ?: view.visibility else View.VISIBLE
        val desired = if (tracked === gKnownHomeTabViews && nativeVisibility != View.VISIBLE) nativeVisibility else hiddenVisibility
        try {
            if (view.visibility != desired) {
                rememberViewState(view)
                setModuleVisibility(view, desired)
                view.requestLayout()
                (view.parent as? View)?.requestLayout()
                LogUtil.incr(counter)
            }
        } catch (_: Throwable) {}
    }

    internal fun restoreOptionalViews(tracked: MutableMap<View, Boolean>) {
        val views = synchronized(tracked) { tracked.keys.toList().also { tracked.clear() } }
        for (view in views) restoreView(view)
    }

    internal fun initializeHomeChannelSelection(channels: List<HomeChannel>) {
        if (gHomeChannelSelectionReady || channels.isEmpty()) return
        val prefs = gPrefs ?: return
        gHiddenHomeChannels = if (prefs.contains(HOME_CHANNEL_SHOWN_PREF)) {
            HomeChannelPolicy.migrateShown(channels,
                HomeChannelPolicy.decode(prefs.getString(HOME_CHANNEL_SHOWN_PREF, "").orEmpty()))
        } else HomeChannelPolicy.decode(prefs.getString(HOME_CHANNEL_KEYS_PREF, "").orEmpty())
        prefs.edit().putString(HOME_CHANNEL_BLOCKED_PREF, HomeChannelPolicy.encode(gHiddenHomeChannels)).apply()
        gHomeChannelSelectionReady = true
    }

    internal fun syncHomeChannelRoot(view: View) {
        HomeChannelControls.apply(view)
        applyOptionalHide(view, gHomeTabsOn, gKnownHomeTabViews, "homeTopTabHide", View.INVISIBLE)
    }

    internal fun scanTreeHomeCompact(view: View?) {
        if (view == null) return
        if (isHomeTopTab(view)) {
            syncHomeChannelRoot(view)
            return
        }
        if (isHomeMenuButton(view)) {
            applyOptionalHide(view, gHomeMenuOn, gKnownHomeMenuViews, "homeMenuHide")
            return
        }
        if (isHomeSearchButton(view)) {
            applyOptionalHide(view, gHomeSearchOn, gKnownHomeSearchViews, "homeSearchHide")
            return
        }
        if (isDanmakuEntrance(view)) {
            applyOptionalHide(view, gDanmakuOn, gKnownDanmakuViews, "danmakuHide")
            return
        }
        if (isFullscreenWatchControl(view)) {
            applyOptionalHide(view, gFullscreenWatchHideOn, gKnownFullscreenWatchViews, "fullscreenWatchHide")
            return
        }
        if (isVideoInfoBlock(view)) {
            applyOptionalHide(view, gVideoInfoOn, gKnownVideoInfoViews, "videoInfoHide")
            if (gVideoInfoOn) return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) scanTreeHomeCompact(view.getChildAt(i))
        }
    }

    internal fun rightControlEnabled(kind: RightControlKind): Boolean = when (kind) {
        RightControlKind.AUTHOR -> gRightAuthorOn
        RightControlKind.LIKE -> gRightLikeOn
        RightControlKind.COMMENT -> gRightCommentOn
        RightControlKind.FAVORITE -> gRightFavoriteOn
        RightControlKind.SHARE -> gRightShareOn
        RightControlKind.RELATED -> gRightRelatedOn
    }

    internal fun anyRightControlEnabled(): Boolean {
        return gRightAuthorOn || gRightLikeOn || gRightCommentOn || gRightFavoriteOn || gRightShareOn || gRightRelatedOn
    }

    internal fun rightControlHidingActive(): Boolean {
        return gMasterOn && anyRightControlEnabled() && !(gRestoreControlsOnPause && gVideoPaused)
    }

    internal const val SHORT_SERIES_RIGHT_VIEW = "com.dragon.read.component.shortvideo.impl.rightview.ShortSeriesRightView"
    private val rightViewRootFields = java.util.concurrent.ConcurrentHashMap<Class<*>, List<Field>>()

    internal fun nativeRightViewRoot(component: Any): View? {
        if (component.javaClass.name != SHORT_SERIES_RIGHT_VIEW) return null
        val field = rightViewRootFields.getOrPut(component.javaClass) {
            component.javaClass.declaredFields.filter {
                !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == FrameLayout::class.java
            }.onEach { it.isAccessible = true }
        }.singleOrNull() ?: return null
        return field.get(component) as? FrameLayout
    }

    internal fun isRightContainer(v: View?): Boolean {
        if (v !is ViewGroup) return false
        if (synchronized(gKnownRightRoots) { gKnownRightRoots.containsKey(v) }) return true
        val className = try { v.javaClass.name } catch (_: Throwable) { "" }
        if (className == "com.dragon.read.component.shortvideo.impl.rightview.LimitHeightByChildrenConstraintLayout") return true
        return try { v.id > 0 && gRightContainerIdSet.contains(v.id) } catch (_: Throwable) { false }
    }

    internal fun rightKindByKnownId(v: View): RightControlKind? {
        val id = viewEntryName(v)
        if (isCnPlayerLayout() && v is ViewGroup && (id == "cke" || id == "i6z") &&
            v.parent?.javaClass?.name == "com.dragon.read.component.shortvideo.impl.rightview.LimitHeightByChildrenConstraintLayout") {
            return if (id == "cke") RightControlKind.COMMENT else RightControlKind.SHARE
        }
        return when (id) {
            "fn8", "flw", "like_btn" -> RightControlKind.LIKE
            "cgr", "cgl", "comment_btn" -> RightControlKind.COMMENT
            "fdf", "fc4", "short_series_follow_container", "layout_follow" -> RightControlKind.FAVORITE
            "i1y", "i09", "share_btn" -> RightControlKind.SHARE
            "h_u", "g9c", "h_v", "h9e", "g80", "relate_works_entrance", "more_adaptation_entrance",
            "relate_works_entrance_container" -> RightControlKind.RELATED
            else -> null
        }
    }

    internal fun rightKindFromSemantic(value: String): RightControlKind? {
        val text = value.lowercase(java.util.Locale.ROOT)
        return when {
            text.contains("relateworks") || text.contains("relatedworks") || text.contains("related_work") ||
                text.contains("相关作品") || text.contains("相关推荐") -> RightControlKind.RELATED
            text.contains("seriesshare") || text.contains("shareview") || text.contains("share_button") ||
                text.contains("share_layout") || text.contains("分享") || text.contains("转发") -> RightControlKind.SHARE
            text.contains("seriescomment") || text.contains("commentview") || text.contains("comment_button") ||
                text.contains("comment_layout") || text.contains("评论") -> RightControlKind.COMMENT
            text.contains("seriesfollowbutton") || text.contains("collectview") || text.contains("collectionview") ||
                text.contains("favoriteview") || text.contains("favouriteview") || text.contains("bookmark") ||
                text.contains("collect_button") || text.contains("favorite_button") || text.contains("收藏") ||
                text.contains("追剧") -> RightControlKind.FAVORITE
            text.contains("seriesdigg") || text.contains("diggview") || text.contains("likeview") ||
                text.contains("like_button") || text.contains("digg_button") || text.contains("点赞") ||
                text.contains("喜欢") -> RightControlKind.LIKE
            text.contains("avatarcompose") || text.contains("avatarview") || text.contains("pugcsubscribe") ||
                text.contains("followupdate") || text.contains("authorview") || text.contains("avatar_layout") ||
                text.contains("头像") || text.contains("关注") -> RightControlKind.AUTHOR
            else -> null
        }
    }

    private val rightKindClassCache = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<Class<*>, RightControlKind?>(),
    )

    private fun rightKindByClassName(clazz: Class<*>): RightControlKind? {
        if (rightKindClassCache.containsKey(clazz)) return rightKindClassCache[clazz]
        val name = clazz.name.lowercase(java.util.Locale.ROOT)
        val kind = when {
            name.contains("collect.ui") || name.contains(".ssbiz.collect.") -> RightControlKind.FAVORITE
            name.contains(".ssbiz.like.ui") -> RightControlKind.LIKE
            name.contains("relateworksentranceview") -> RightControlKind.RELATED
            clazz.name == "com.dragon.read.component.shortvideo.impl.rightview.PugcSubscribeView" ||
                clazz.name == "com.dragon.read.component.shortvideo.impl.rightview.SeriesFollowUpdateView" ||
                clazz.name == "com.dragon.read.compose.AvatarComposeComponent" -> RightControlKind.AUTHOR
            name.contains("seriesfollowview") -> RightControlKind.FAVORITE
            clazz.name == "com.dragon.read.component.shortvideo.impl.rightview.b" -> RightControlKind.COMMENT
            clazz.name == "com.dragon.read.component.shortvideo.impl.rightview.c" -> RightControlKind.SHARE
            else -> null
        }
        rightKindClassCache[clazz] = kind
        return kind
    }

    internal fun rightStructuralKind(view: View): RightControlKind? =
        rightKindByKnownId(view) ?: rightKindByClassName(view.javaClass)
            ?: (view as? android.widget.ImageView)?.takeIf {
                val id = viewEntryName(it)
                id == "iv_pugc_follow_status" || isCnPlayerLayout() && id == "eyv"
            }
                ?.let { RightControlKind.AUTHOR }
            ?: rightKindFromSemantic(view.javaClass.name + " " + viewEntryName(view))?.takeUnless { it == RightControlKind.AUTHOR }

    internal fun rightKindForView(v: View, extraType: String = ""): RightControlKind? {
        if (isRightContainer(v) || v is android.view.ViewStub) return null
        rightStructuralKind(v)?.let { return it }
        rightKindFromSemantic(extraType)?.let { return it }
        val ownText = if (v is TextView) v.text?.toString().orEmpty() else ""
        val ownDescription = v.contentDescription?.toString().orEmpty()
        return listOf(ownText, ownDescription).mapNotNull(::rightKindFromSemantic).distinct().singleOrNull()
    }

    internal fun isIndependentRightControl(view: View, kind: RightControlKind): Boolean {
        if (isRightContainer(view) || view is android.view.ViewStub || isVideoRenderNode(view)) return false
        if (kind == RightControlKind.AUTHOR && rightStructuralKind(view) != kind) return false
        var visited = 0
        fun containsOther(node: View, depth: Int): Boolean {
            if (++visited > 512 || depth > 16) return true
            if (node !== view) {
                if (isRightContainer(node)) return true
                val other = rightStructuralKind(node)
                if (other != null && other != kind) return true
            }
            if (node is ViewGroup) {
                for (index in 0 until node.childCount) {
                    if (containsOther(node.getChildAt(index), depth + 1)) return true
                }
            }
            return false
        }
        return !containsOther(view, 0)
    }

    internal fun isDescendantOf(view: View, root: View): Boolean {
        var node: View? = view
        var depth = 0
        while (node != null && depth++ < 40) {
            if (node === root) return true
            node = node.parent as? View
        }
        return false
    }

    internal fun rightActionContainer(view: View, root: View, kind: RightControlKind): View {
        if (rightStructuralKind(view) == kind) return view
        var node = view.parent as? View
        var depth = 0
        while (node != null && node !== root && depth++ < 3) {
            if (isRightContainer(node)) break
            val parentKind = rightStructuralKind(node)
            if (parentKind != null) {
                return if (parentKind == kind && isIndependentRightControl(node, kind)) node else view
            }
            node = node.parent as? View
        }
        return view
    }

    internal fun registerRightControlView(view: View, root: View, kind: RightControlKind) {
        val target = rightActionContainer(view, root, kind)
        if (target === root || !isDescendantOf(target, root) || !isIndependentRightControl(target, kind)) return
        synchronized(gKnownRightControlViews) {
            val sameKind = gKnownRightControlViews.entries.filter { it.value == kind }.map { it.key }
            if (sameKind.any { isDescendantOf(target, it) }) return
            for (nested in sameKind.filter { isDescendantOf(it, target) }) gKnownRightControlViews.remove(nested)
            gKnownRightControlViews[target] = kind
        }
    }

    private val gRightViewFields = java.util.concurrent.ConcurrentHashMap<Class<*>, List<Field>>()

    internal fun discoverRightControlViews(root: View) {
        synchronized(gKnownRightRoots) { gKnownRightRoots[root] = true }
        val previous = synchronized(gKnownRightControlViews) {
            gKnownRightControlViews.keys.filter { isDescendantOf(it, root) }.also { views ->
                for (view in views) gKnownRightControlViews.remove(view)
            }
        }
        val fields = gRightViewFields.getOrPut(root.javaClass) {
            val result = ArrayList<Field>()
            var owner: Class<*>? = root.javaClass
            while (owner != null && !owner.name.startsWith("android.")) {
                result.addAll(owner.declaredFields.filter { View::class.java.isAssignableFrom(it.type) })
                owner = owner.superclass
            }
            result
        }
        run {
            for (field in fields) {
                if (java.lang.reflect.Modifier.isStatic(field.modifiers)) continue
                try {
                    field.isAccessible = true
                    val view = field.get(root) as? View ?: continue
                    if (!isDescendantOf(view, root)) continue
                    val kind = rightKindForView(view, field.type.name + " " + field.name) ?: continue
                    registerRightControlView(view, root, kind)
                } catch (_: Throwable) {}
            }
        }
        fun walk(view: View, depth: Int) {
            if (depth > 12) return
            val kind = rightKindForView(view)
            if (kind != null && view !== root) registerRightControlView(view, root, kind)
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i), depth + 1)
            }
        }
        walk(root, 0)
        for (view in previous) {
            if (!gKnownRightControlViews.containsKey(view)) {
                restoreView(view)
                gUiHiddenTargets.remove(view)
                LogUtil.incr("rightControlInvalidTargetRestored")
            }
        }
    }

    internal fun applyKnownRightControlViews(root: View? = null) {
        val entries = synchronized(gKnownRightControlViews) {
            gKnownRightControlViews.entries.map { Pair(it.key, it.value) }
        }
        for ((view, kind) in entries) {
            if (root != null && !isDescendantOf(view, root)) continue
            val control = opacityControlForRight(kind)
            if (rightControlHidingActive() && rightControlEnabled(kind)) {
                if (applyOpacity(view, control)) continue
                clearOpacity(view, control)
                try {
                    if (view.visibility != View.GONE) {
                        rememberViewState(view)
                        setModuleVisibility(view, View.GONE)
                        view.requestLayout()
                        (view.parent as? View)?.requestLayout()
                        LogUtil.incr("rightControlHide${kind.name}")
                    }
                } catch (_: Throwable) {}
            } else {
                restoreView(view)
            }
        }
    }

    internal fun applyRightControlRoot(root: View?) {
        if (root == null) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            enqueueUiRoot(root)
            return
        }
        discoverRightControlViews(root)
        applyKnownRightControlViews(root)
    }

    internal fun scanRightControlRoots(view: View?) {
        if (view == null) return
        if (view is ViewGroup && anyRightControlEnabled() && !isRightContainer(view)) {
            val kind = rightKindByClassName(view.javaClass)
            if ((kind == RightControlKind.LIKE || kind == RightControlKind.FAVORITE) &&
                isVideoEventView(view) && isIndependentRightControl(view, kind)) {
                val parent = view.parent as? View
                if (parent != null) {
                    registerRightControlView(view, parent, kind)
                    applyKnownRightControlViews(view)
                }
            }
        }
        if (isRightContainer(view)) {
            applyRightControlRoot(view)
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) scanRightControlRoots(view.getChildAt(i))
        }
    }

    internal fun refreshRightControlVisibility() {
        gLastRightControlRefreshAt = android.os.SystemClock.uptimeMillis()
        for (agency in rightViewAgencySnapshot()) applyRightControlRoot(rightViewAgencyRoot(agency))
        gCurrentActivity?.window?.decorView?.let { scanRightControlRoots(it) }
        applyKnownRightControlViews()
    }

    internal fun maintainRightControlVisibility() {
        applyKnownRightControlViews()
    }

    internal fun isRefreshText(text: String): Boolean {
        val t = text.lowercase()
        return text.contains("下拉刷新") || text.contains("刷新内容") || text.contains("松开刷新") ||
            text.contains("正在刷新") || t.contains("pull to refresh") || t.contains("release to refresh") ||
            t.contains("refreshing")
    }

    internal fun isRefreshAccessoryContainer(v: View?): Boolean {
        if (v !is ViewGroup || !isInsideCurrentActivityDecor(v)) return false
        val density = try { v.resources.displayMetrics.density.coerceAtLeast(0.1f) } catch (_: Throwable) { 1f }
        val width = if (v.width > 0) v.width else v.measuredWidth
        val height = if (v.height > 0) v.height else v.measuredHeight
        if (width <= 0 || height <= 0) return false
        val hDp = height / density
        if (hDp !in 39f..56f) return false
        val screenW = try { v.resources.displayMetrics.widthPixels } catch (_: Throwable) { width }
        if (screenW > 0 && width.toFloat() / screenW.toFloat() < 0.93f) return false

        if (collectUiTexts(v, 4).any(::isRefreshText)) return true
        val idName = viewEntryName(v)
        if (idName == "root_layout") {
            val parent = v.parent as? View
            if (collectUiTexts(parent, 3).any(::isRefreshText)) return true
        }
        return false
    }

    internal fun hideRefreshAccessory(v: View?) {
        if (v == null || !gMasterOn || !gRefreshOff) return
        try {
            synchronized(gKnownRefreshAccessoryViews) { gKnownRefreshAccessoryViews[v] = true }
            if (v.visibility != View.GONE) {
                rememberViewState(v)

                setModuleVisibility(v, View.GONE)
                v.requestLayout()
                (v.parent as? View)?.requestLayout()
                LogUtil.incr("refreshAccessoryHide")
            }
        } catch (_: Throwable) {}
    }

    internal fun scanTreeRefreshAccessory(v: View?) {
        if (v == null || !gMasterOn || !gRefreshOff) return
        if (isRefreshAccessoryContainer(v)) {
            hideRefreshAccessory(v)
            return
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeRefreshAccessory(v.getChildAt(i))
    }

    internal fun restoreRefreshAccessories() {
        val views = synchronized(gKnownRefreshAccessoryViews) {
            gKnownRefreshAccessoryViews.keys.toList().also { gKnownRefreshAccessoryViews.clear() }
        }
        for (v in views) restoreView(v)
        if (views.isNotEmpty()) LogUtil.info("restore refresh accessories: ${views.size}")
    }

    private fun inOverseaHomeFeed(v: View?): Boolean = isOversea74332() &&
        generateSequence(v) { it.parent as? View }.any { it.javaClass.name.endsWith(".SingleViewPager2Container") }

    private fun isOverseaHomeCatalog(v: View?): Boolean = v is FrameLayout && viewEntryName(v) == "bottom_relate_series_container" &&
        viewEntryName(v.parent as? View) == "series_controller_content_new" && inOverseaHomeFeed(v)

    internal fun isHomeFullSeriesEntry(v: View?): Boolean {
        if (isOversea74332()) return false
        if (gPkg !in setOf(TargetNames.CN_PACKAGE, TargetNames.OVERSEA_PACKAGE) ||
            v !is ViewGroup || !isInsideCurrentActivityDecor(v)) return false
        synchronized(gKnownFullSeriesEntryViews) {
            if (gKnownFullSeriesEntryViews.containsKey(v)) return true
        }
        if (v.javaClass.name != "android.widget.FrameLayout") return isHomeFullSeriesEntryRelaxed(v)
        if (viewEntryName(v) != "root_layout") return isHomeFullSeriesEntryRelaxed(v)

        val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return false }
        val density = dm.density.coerceAtLeast(0.1f)
        val width = if (v.width > 0) v.width else v.measuredWidth
        val height = if (v.height > 0) v.height else v.measuredHeight
        if (width <= 0 || height <= 0) return false
        val hDp = height / density
        if (hDp !in 41f..47.5f) return false
        if (width.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat() < 0.94f) return false

        val loc = IntArray(2)
        try { v.getLocationOnScreen(loc) } catch (_: Throwable) { return false }

        if (loc[1] < dm.heightPixels * 0.68f) return false

        val texts = collectUiTexts(v, 5)
        val matchedByText = texts.any { raw ->
            val text = raw.replace(" ", "")
            val lower = text.lowercase()
            text.contains("观看完整漫剧") || text.contains("观看完整短剧") ||
                text.contains("观看全集") || text.contains("完整剧集") ||
                lower.contains("watchall") || lower.contains("allepisodes") || lower.contains("fullseries") ||
                (text.contains("观看") && Regex("全\\d+集").containsMatchIn(text))
        }
        val matched = matchedByText || gPkg == TargetNames.OVERSEA_PACKAGE
        if (!matched) return false

        synchronized(gKnownFullSeriesEntryViews) { gKnownFullSeriesEntryViews[v] = true }
        LogUtil.info("home full-series entry recognized: root_layout, h=${"%.1f".format(hDp)}dp")
        return true
    }

    internal fun isHomeFullSeriesEntryRelaxed(v: View?): Boolean {
        if (v !is ViewGroup) return false
        val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return false }
        val density = dm.density.coerceAtLeast(0.1f)
        val width = if (v.width > 0) v.width else v.measuredWidth
        val height = if (v.height > 0) v.height else v.measuredHeight
        if (width <= 0 || height <= 0) return false
        val hDp = height / density
        if (hDp !in 38f..56f) return false
        if (width.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat() < 0.90f) return false
        val loc = IntArray(2)
        try { v.getLocationOnScreen(loc) } catch (_: Throwable) { return false }
        if (loc[1] < dm.heightPixels * 0.60f) return false

        val matchedByText = collectUiTexts(v, 5).any { raw ->
            val text = raw.replace(" ", "")
            text.contains("观看完整漫剧") || text.contains("观看完整短剧") ||
                text.contains("观看全集") || text.contains("完整剧集") ||
                (text.contains("观看") && Regex("全\\d+集").containsMatchIn(text))
        }
        if (!matchedByText) return false

        synchronized(gKnownFullSeriesEntryViews) { gKnownFullSeriesEntryViews[v] = true }
        LogUtil.info("home full-series entry recognized: relaxed, h=${"%.1f".format(hDp)}dp y=${loc[1]} cls=${v.javaClass.name}")
        return true
    }

    internal fun isKnownFullSeriesEntry(v: View?): Boolean = if (v == null) false else
        synchronized(gKnownFullSeriesEntryViews) { gKnownFullSeriesEntryViews.containsKey(v) }

    internal fun isFeedSeriesEntryBar(v: View?): Boolean {
        if (isOversea74332()) return gPlayerOn && isOverseaHomeCatalog(v)
        if (isCnPlayerLayout() && v is FrameLayout && viewEntryName(v) == "bottom_relate_series_container" &&
            viewEntryName(v.parent as? View) == "i3y" && inCnHomeFeed(v)) return gPlayerOn
        if (!gPlayerOn || v !is ViewGroup || !isInsideCurrentActivityDecor(v)) return false
        synchronized(gKnownFeedSeriesEntryViews) {
            if (gKnownFeedSeriesEntryViews.containsKey(v)) return true
        }
        if (v.javaClass.name != "android.widget.FrameLayout") return isFeedSeriesEntryBarRelaxed(v)
        if (viewEntryName(v) != "root_layout") return isFeedSeriesEntryBarRelaxed(v)
        val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return false }
        val density = dm.density.coerceAtLeast(0.1f)
        val width = if (v.width > 0) v.width else v.measuredWidth
        val height = if (v.height > 0) v.height else v.measuredHeight
        if (width <= 0 || height <= 0) return false
        val hDp = height / density
        if (hDp !in 41f..47.5f) return false
        if (width.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat() < 0.94f) return false
        try {
            val lp = v.layoutParams
            if (lp is ViewGroup.MarginLayoutParams && lp.bottomMargin != 0) return false
        } catch (_: Throwable) {}
        val loc = IntArray(2)
        try { v.getLocationOnScreen(loc) } catch (_: Throwable) { return false }
        if (loc[1] < dm.heightPixels * 0.68f) return false
        val hit = collectUiTexts(v, 5).any { raw ->
            val t = raw.replace(" ", "")
            t.contains("漫剧") && Regex("全\\d+集").containsMatchIn(t)
        }
        if (!hit) return false
        synchronized(gKnownFeedSeriesEntryViews) { gKnownFeedSeriesEntryViews[v] = true }
        LogUtil.info("首页追剧入口条识别(选集相关) | h=${"%.1f".format(hDp)}dp y=${loc[1]}")
        return true
    }

    internal fun isFeedSeriesEntryBarRelaxed(v: View?): Boolean {
        if (v !is ViewGroup) return false
        val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return false }
        val density = dm.density.coerceAtLeast(0.1f)
        val width = if (v.width > 0) v.width else v.measuredWidth
        val height = if (v.height > 0) v.height else v.measuredHeight
        if (width <= 0 || height <= 0) return false
        val hDp = height / density
        if (hDp !in 38f..56f) return false
        if (width.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat() < 0.90f) return false
        try {
            val lp = v.layoutParams
            if (lp is ViewGroup.MarginLayoutParams && lp.bottomMargin >= density * 20f) return false
        } catch (_: Throwable) {}
        val loc = IntArray(2)
        try { v.getLocationOnScreen(loc) } catch (_: Throwable) { return false }
        if (loc[1] < dm.heightPixels * 0.60f) return false
        val hit = collectUiTexts(v, 5).any { raw ->
            val t = raw.replace(" ", "")
            t.contains("漫剧") && Regex("全\\d+集").containsMatchIn(t)
        }
        if (!hit) return false
        synchronized(gKnownFeedSeriesEntryViews) { gKnownFeedSeriesEntryViews[v] = true }
        LogUtil.info("首页追剧入口条识别(选集相关-放宽) | h=${"%.1f".format(hDp)}dp y=${loc[1]} cls=${v.javaClass.name}")
        return true
    }

    internal fun collapseFeedSeriesEntryBar(v: View?) {
        if (v == null || !gMasterOn || !gPlayerOn) return
        try {
            synchronized(gKnownFeedSeriesEntryViews) { gKnownFeedSeriesEntryViews[v] = true }
            if (applyOpacity(v, OpacityControl.PLAYER)) return
            clearOpacity(v, OpacityControl.PLAYER)
            if (v.visibility != View.GONE) {
                rememberViewState(v)
                setModuleVisibility(v, View.GONE)
                resetSeriesEntryLift(v)
                v.requestLayout()
                (v.parent as? View)?.requestLayout()
                LogUtil.info("首页追剧入口条已折叠 | h=${v.height}px")
            }
            LogUtil.incr("feedSeriesEntryCollapse")
        } catch (e: Throwable) {
            LogUtil.warn("collapse feed series entry failed: $e")
        }
    }

    internal fun liftSeriesEntryAboveTabSlot(v: View?) {
        if (v == null || !gMasterOn || !gControlOn) return
        val liftPx = if (gOriginalMainBottomHeightPx > 0) gOriginalMainBottomHeightPx else gOriginalKpvBottomMarginPx
        if (liftPx <= 0) return
        try {
            val lp = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            if (lp.bottomMargin != liftPx) {
                lp.bottomMargin = liftPx
                v.layoutParams = lp
                v.requestLayout()
                LogUtil.info("追剧入口条垫位 | bottomMargin=${liftPx}px")
            }
        } catch (_: Throwable) {}
    }

    internal fun ensureSeriesEntryBarPlacement(v: View?) {
        if (v == null || inCnHomeFeed(v)) return
        applySeriesEntryPlacementCheck(v)
        try {
            v.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                override fun onLayoutChange(
                    view: View?, l: Int, t: Int, r: Int, b: Int,
                    ol: Int, ot: Int, orr: Int, ob: Int
                ) {
                    val target = view ?: return
                    if (!gVideoPaused || !gRestoreControlsOnPause) {
                        target.removeOnLayoutChangeListener(this)
                        return
                    }
                    if (target.visibility != View.VISIBLE) return
                    applySeriesEntryPlacementCheck(target)
                }
            })
        } catch (_: Throwable) {}
    }

    internal fun applySeriesEntryPlacementCheck(v: View?) {
        if (v == null) return
        try {
            if (v.visibility != View.VISIBLE || !gVideoPaused) return
            val dm = v.resources.displayMetrics
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            val flush = loc[1] + v.height >= dm.heightPixels - v.height / 2
            if (flush) liftSeriesEntryAboveTabSlot(v)
        } catch (_: Throwable) {}
    }

    internal fun resetSeriesEntryLift(v: View?) {
        if (v == null || isOversea74332() || inCnHomeFeed(v)) return
        try {
            val lp = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            if (lp.bottomMargin != 0) {
                lp.bottomMargin = 0
                v.layoutParams = lp
            }
        } catch (_: Throwable) {}
    }

    private val gNativePagerLayouts = java.util.Collections.synchronizedMap(java.util.WeakHashMap<View, Pair<Int, Int>>())

    internal fun rememberNativePagerLayout(view: View) {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        synchronized(gNativePagerLayouts) {
            if (!gNativePagerLayouts.containsKey(view)) gNativePagerLayouts[view] = lp.height to lp.bottomMargin
        }
    }

    internal fun restoreNativePagerLayouts() {
        val entries = synchronized(gNativePagerLayouts) {
            gNativePagerLayouts.entries.map { it.key to it.value }.also { gNativePagerLayouts.clear() }
        }
        for ((view, state) in entries) {
            val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
            lp.height = state.first
            lp.bottomMargin = state.second
            view.layoutParams = lp
            view.requestLayout()
        }
    }

    internal fun restoreFoldedBottomReserve() {
        if (isOversea74332()) return
        if (gOriginalKpvBottomMarginPx <= 0) return
        val restoreMargin = if (gOriginalMainBottomHeightPx > 0 &&
            gOriginalKpvBottomMarginPx < gOriginalMainBottomHeightPx) {
            gOriginalKpvBottomMarginPx + gOriginalMainBottomHeightPx
        } else {
            gOriginalKpvBottomMarginPx
        }
        if (restoreMargin <= 0) return
        val decor = try { gCurrentActivity?.window?.decorView } catch (_: Throwable) { null } ?: return
        var n = 0
        fun walk(v: View?) {
            if (v == null || isCnHomePager(v)) return
            val hit = try {
                (gPkg == TargetNames.CN_PACKAGE && viewEntryName(v) == "kr9") || v.javaClass.name.contains("SingleViewPager2Container")
            } catch (_: Throwable) { false }
            if (hit) {
                try {
                    val lp = v.layoutParams as? ViewGroup.MarginLayoutParams
                    if (lp != null) {
                        val parent = v.parent as? View
                        val parentHeight = parent?.height ?: 0
                        val desiredHeight = if (parentHeight > 0) {
                            (parentHeight - lp.topMargin - restoreMargin).coerceAtLeast(1)
                        } else 0
                        rememberNativePagerLayout(v)
                        val heightChanged = desiredHeight > 0 && lp.height != desiredHeight
                        val marginChanged = lp.bottomMargin != restoreMargin
                        if (marginChanged) lp.bottomMargin = restoreMargin
                        if (heightChanged) lp.height = desiredHeight
                        if (marginChanged || heightChanged) {
                            v.layoutParams = lp
                            v.requestLayout()
                            parent?.requestLayout()
                            n++
                        }
                    }
                } catch (_: Throwable) {}
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(decor)
        if (n > 0) LogUtil.info("暂停恢复原生视频底部预留 | kpv margin=${restoreMargin}px x$n")
    }

    internal fun refoldBottomReserve() {
        if (isOversea74332()) return
        if (gOriginalKpvBottomMarginPx <= 0) return
        val decor = try { gCurrentActivity?.window?.decorView } catch (_: Throwable) { null } ?: return
        var n = 0
        fun walk(v: View?) {
            if (v == null || isCnHomePager(v)) return
            val hit = try {
                (gPkg == TargetNames.CN_PACKAGE && viewEntryName(v) == "kr9") || v.javaClass.name.contains("SingleViewPager2Container")
            } catch (_: Throwable) { false }
            if (hit) {
                try {
                    val lp = v.layoutParams as? ViewGroup.MarginLayoutParams
                    if (lp != null) {
                        val parent = v.parent as? View
                        val parentHeight = parent?.height ?: 0
                        val desiredHeight = if (parentHeight > 0) {
                            (parentHeight - lp.topMargin).coerceAtLeast(1)
                        } else 0
                        rememberNativePagerLayout(v)
                        val marginChanged = lp.bottomMargin != 0
                        val heightChanged = desiredHeight > 0 && lp.height != desiredHeight
                        if (marginChanged) lp.bottomMargin = 0
                        if (heightChanged) lp.height = desiredHeight
                        if (marginChanged || heightChanged) {
                            v.layoutParams = lp
                            v.requestLayout()
                            parent?.requestLayout()
                            n++
                        }
                    }
                } catch (_: Throwable) {}
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(decor)
        if (n > 0) LogUtil.info("恢复播放折回底部预留 | x$n")
    }

    internal fun scanTreeFeedSeriesEntryBar(v: View?) {

        if (v == null || !gMasterOn || !gPlayerOn || (gRestoreControlsOnPause && gVideoPaused)) return
        if (isFeedSeriesEntryBar(v)) { collapseFeedSeriesEntryBar(v); return }
        if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeFeedSeriesEntryBar(v.getChildAt(i))
    }

    internal fun restoreFeedSeriesEntryBars(lift: Boolean = false) {
        val views = synchronized(gKnownFeedSeriesEntryViews) {
            gKnownFeedSeriesEntryViews.keys.toList().also { gKnownFeedSeriesEntryViews.clear() }
        }
        for (v in views) {

            if (!isOversea74332()) { if (lift) ensureSeriesEntryBarPlacement(v) else resetSeriesEntryLift(v) }
            restoreView(v)
        }
        if (views.isNotEmpty()) LogUtil.info("restore feed series entry bars: ${views.size} lift=$lift")
    }

    internal fun isKnownSeriesBarAny(v: View?): Boolean = if (v == null) false else
        synchronized(gKnownFeedSeriesEntryViews) { gKnownFeedSeriesEntryViews.containsKey(v) } ||
        synchronized(gKnownFullSeriesEntryViews) { gKnownFullSeriesEntryViews.containsKey(v) }

    internal fun rehideKnownSeriesBars() {
        if (isOversea74332() || !CatalogVisibilityPolicy.hideEntry(gMasterOn, gPlayerOn,
                gRestoreControlsOnPause && gVideoPaused)) return
        val bars = mutableListOf<View>()
        synchronized(gKnownFeedSeriesEntryViews) { bars.addAll(gKnownFeedSeriesEntryViews.keys) }
        synchronized(gKnownFullSeriesEntryViews) { bars.addAll(gKnownFullSeriesEntryViews.keys) }
        var n = 0
        for (v in bars) {
            if (!gPlayerOn && inCnHomeFeed(v)) continue
            try {
                if (applyOpacity(v, OpacityControl.PLAYER)) continue
                clearOpacity(v, OpacityControl.PLAYER)
                if (v.visibility != View.GONE) {
                    rememberViewState(v, View.VISIBLE)
                    setModuleVisibility(v, View.GONE)
                    resetSeriesEntryLift(v)
                    n++
                }
            } catch (_: Throwable) {}
        }
        if (n > 0) LogUtil.info("恢复播放：系列入口条立即折回 x$n")
    }

    internal fun restoreKnownSeriesBarsForPause() {
        val bars = mutableListOf<View>()
        synchronized(gKnownFeedSeriesEntryViews) { bars.addAll(gKnownFeedSeriesEntryViews.keys) }
        synchronized(gKnownFullSeriesEntryViews) { bars.addAll(gKnownFullSeriesEntryViews.keys) }
        for (v in bars) {
            resetSeriesEntryLift(v)
            restoreView(v)
        }
        if (bars.isNotEmpty()) LogUtil.info("暂停还原系列入口条 x${bars.size}")
    }

    internal fun dumpSeriesEntryAncestry() {
        try {
            val decor = gCurrentActivity?.window?.decorView ?: return
            val dm = try { decor.resources.displayMetrics } catch (_: Throwable) { return }
            var target: View? = null
            fun walk(v: View?) {
                if (v == null || target != null) return
                val w = if (v.width > 0) v.width else v.measuredWidth
                val h = if (v.height > 0) v.height else v.measuredHeight
                if (w > 0 && h > 0) {
                    val density = dm.density.coerceAtLeast(0.1f)
                    val hDp = h / density
                    val loc = IntArray(2)
                    try { v.getLocationOnScreen(loc) } catch (_: Throwable) {}
                    if (hDp in 30f..60f && w.toFloat() / dm.widthPixels.coerceAtLeast(1) >= 0.9f &&
                        loc[1] + h >= dm.heightPixels * 0.85f) { target = v; return }
                }
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(decor)
            val bar = target
            if (bar == null) { LogUtil.info("入口条dump: 暂停页未找到贴底全宽条(30-60dp)"); return }
            LogUtil.info("════ 入口条祖先链 dump 开始 ════")
            var node: View? = bar
            var depth = 0
            while (node != null && depth < 24) {
                val v = node
                val idName = try { viewEntryName(v) } catch (_: Throwable) { "?" }
                val loc = IntArray(2)
                try { v.getLocationOnScreen(loc) } catch (_: Throwable) {}
                val lpDesc = try {
                    val lp = v.layoutParams
                    when {
                        lp == null -> "lp=null"
                        lp is ViewGroup.MarginLayoutParams -> {
                            val base = "lp=${lp.javaClass.simpleName} mL=${lp.leftMargin} mT=${lp.topMargin} mR=${lp.rightMargin} mB=${lp.bottomMargin}"
                            if (lp is android.widget.FrameLayout.LayoutParams) "$base grav=${lp.gravity}" else base
                        }
                        else -> "lp=${lp.javaClass.name}"
                    }
                } catch (_: Throwable) { "lp=?" }
                LogUtil.info("[d$depth] ${v.javaClass.name} id=$idName ${v.width}x${v.height} y=${loc[1]} vis=${v.visibility} $lpDesc")
                node = v.parent as? View
                depth++
            }
            val barTexts = try { collectUiTexts(bar, 4) } catch (_: Throwable) { emptyList<String>() }
            LogUtil.info("bar texts=$barTexts pad=${bar.paddingLeft},${bar.paddingTop},${bar.paddingRight},${bar.paddingBottom}")
            LogUtil.info("════ 入口条祖先链 dump 结束 ════")
        } catch (t: Throwable) {
            LogUtil.warn("dump ancestry failed: $t")
        }
    }

    internal fun isHomeBottomBackdropMarker(v: View?): Boolean {
        if (gPkg !in setOf(TargetNames.CN_PACKAGE, TargetNames.OVERSEA_PACKAGE) ||
            v == null || !isInsideCurrentActivityDecor(v)) return false
        val markerName = viewEntryName(v)
        val markerMatched = markerName == if (gPkg == TargetNames.CN_PACKAGE) "arv" else "bottom_tab_mask"
        if (!markerMatched) return false
        val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return false }
        val density = dm.density.coerceAtLeast(0.1f)
        val width = if (v.width > 0) v.width else v.measuredWidth
        val height = if (v.height > 0) v.height else v.measuredHeight
        if (width <= 0 || height <= 0) return false
        val hDp = height / density
        if (hDp !in 50f..61f) return false
        if (width.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat() < 0.94f) return false
        val loc = IntArray(2)
        try { v.getLocationOnScreen(loc) } catch (_: Throwable) { return false }
        return loc[1] + height >= dm.heightPixels * 0.94f
    }

    internal fun isKnownBottomBackdrop(v: View?): Boolean = if (v == null) false else
        synchronized(gKnownBottomBackdropViews) { gKnownBottomBackdropViews.containsKey(v) }

    internal fun isNativeMainBottomFrame(v: View?): Boolean =
        v is ViewGroup && v.javaClass.name == "com.dragon.read.widget.BottomTabFrameLayout"

    internal fun isNativeVideoFeedBottomMask(v: View?): Boolean {
        if (gPkg !in setOf(TargetNames.CN_PACKAGE, TargetNames.OVERSEA_PACKAGE) || v == null) return false
        return try {
            val idName = viewEntryName(v)
            (idName == if (gPkg == TargetNames.CN_PACKAGE) "arv" else "bottom_tab_mask") ||
                (isCnPlayerLayout() && idName == "asm" && v.javaClass == View::class.java &&
                    v.parent?.javaClass?.name == "com.dragon.read.component.biz.impl.bookmall.widge.PageEdgeOverTouchLayout")
        } catch (_: Throwable) { false }
    }

    internal fun rememberNativeNavBarColor(act: Activity?) {
        if (act == null) return
        try {
            synchronized(gSavedNativeNavBarColors) {
                if (!gSavedNativeNavBarColors.containsKey(act)) {
                    gSavedNativeNavBarColors[act] = act.window.navigationBarColor
                }
            }
        } catch (_: Throwable) {}
    }

    internal fun updateNativeNavBarRestoreColor(act: Activity?) {
        if (act == null) return
        try { synchronized(gSavedNativeNavBarColors) { gSavedNativeNavBarColors[act] = act.window.navigationBarColor } }
        catch (_: Throwable) {}
    }

    internal fun restoreNativeBottomWindowColor(act: Activity?) {
        if (act == null || gMasterOn && gNavBarOff) return
        try {
            synchronized(gSavedNativeNavBarColors) { gSavedNativeNavBarColors.remove(act) }?.let {
                act.window.navigationBarColor = it
            }
            applyNavigationBarPolicy(act)
        } catch (_: Throwable) {}
    }

    private data class HomeReserve(val native: Int, val pager: Int, val inset: Int, val gap: Int)
    private val homeTabReserves = java.util.WeakHashMap<View, HomeReserve?>()
    private data class HomeControlInset(var owner: java.lang.ref.WeakReference<View>, var base: Int, var applied: Int = 0,
        var guideBase: Int? = null, var guideApplied: Int? = null, var slotBase: Int? = null, var slotApplied: Int? = null)
    private val homeControlInsets = java.util.WeakHashMap<View, HomeControlInset>()
    private val homeControlDetach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) { forgetHomeControl(v) }
    }

    private fun applyHomeControlInset(layer: View, state: HomeControlInset, inset: Int) {
        val lp = layer.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (lp.bottomMargin != state.base + state.applied) state.base = lp.bottomMargin
        val wanted = state.base + inset
        state.applied = inset
        if (lp.bottomMargin != wanted) {
            lp.bottomMargin = wanted
            layer.layoutParams = lp
        }
    }

    private fun direct(layer: ViewGroup, name: String): View? {
        for (i in 0 until layer.childCount) layer.getChildAt(i).let { if (viewEntryName(it) == name) return it }
        return null
    }

    private fun applyCnHomeGap(layer: ViewGroup, state: HomeControlInset, gap: Int) {
        if (gap == 0 && state.slotApplied == null) return
        val guide = direct(layer, "bottom_guide_line") ?: return
        val slot = direct(layer, "i12") ?: return
        val bar = direct(layer, "i97")
        val guideLp = guide.layoutParams ?: return
        val slotLp = slot.layoutParams ?: return
        val end = reflectIntField(guideLp, "guideEnd") ?: return
        val baseEnd = state.guideBase?.takeIf { end == state.guideApplied } ?: end
        val baseHeight = state.slotBase?.takeIf { slotLp.height == state.slotApplied } ?: slotLp.height
        val active = gap > 0 && baseEnd >= 0 && baseHeight >= 0 && bar != null && bar.isShown && bar.height > 0 &&
            direct(layer, "bottom_relate_series_container")?.isShown == true &&
            reflectIntField(bar.layoutParams, "bottomToBottom") == slot.id &&
            reflectIntField(slotLp, "topToTop") == guide.id
        val desiredEnd = if (active) baseEnd + gap else baseEnd
        val desiredHeight = if (active && bar != null) {
            val dot = bar.findViewById<View>(bar.resources.getIdentifier("f7w", "id", gPkg))
            var center = bar.height / 2f
            if (dot != null && dot.isShown && dot.height > 0) {
                var y = dot.height / 2f
                var node: View? = dot
                while (node != null && node !== bar) { y += node.y; node = node.parent as? View }
                if (node === bar && y in 0f..bar.height.toFloat()) center = y
            }
            kotlin.math.round(bar.height - center + (gap + baseEnd) / 2f).toInt()
        } else baseHeight
        state.guideBase = if (active) baseEnd else null
        state.slotBase = if (active) baseHeight else null
        state.guideApplied = if (active) desiredEnd else null
        state.slotApplied = if (active) desiredHeight else null
        if (end != desiredEnd && setReflectIntField(guideLp, "guideEnd", desiredEnd)) guide.layoutParams = guideLp
        if (slotLp.height != desiredHeight) { slotLp.height = desiredHeight; slot.layoutParams = slotLp }
    }

    private fun cnPlayingGap(pager: View, tab: View?, native: Int): Int {
        if (!isCnPlayerLayout() || !gMasterOn || gVideoPaused || opacityEnabled(OpacityControl.BASIC) || native <= 0 ||
            tab == null || !tab.isShown || viewEntryName(tab) != "apk" || tab.rootView !== pager.rootView) return 0
        val parent = pager.parent as? ViewGroup ?: return 0
        if (tab.height == 0 || parent.height == 0) return 0
        val xy = IntArray(2)
        parent.getLocationInWindow(xy)
        val bottom = xy[1] + parent.height - parent.paddingBottom
        tab.getLocationInWindow(xy)
        val gap = xy[1] - (bottom - native)
        if (gap !in 1..native) return 0
        return if (homeControlInsets.any { (layer, state) ->
            state.owner.get() === pager && layer is ViewGroup &&
                direct(layer, "bottom_relate_series_container")?.let { it.isShown && it.getGlobalVisibleRect(Rect()) } == true &&
                direct(layer, "i97")?.let { it.isShown && it.height > 0 } == true
        }) gap else 0
    }

    internal fun syncCnHomeVisibility(v: View) {
        if (!isCnPlayerLayout() || Looper.myLooper() != Looper.getMainLooper() || homeTabReserves.isEmpty()) return
        if (isNativeMainBottomFrame(v)) updateHomeTabReserves(v)
        else homeControlInsets[v.parent as? View]?.let { state ->
            if (viewEntryName(v) == "bottom_relate_series_container" || viewEntryName(v) == "i97") state.owner.get()?.let { syncHomeTabReserve(it) }
        }
    }

    private val cnGapLayout = View.OnLayoutChangeListener { layer, _, _, _, _, _, _, _, _ ->
        val state = homeControlInsets[layer] ?: return@OnLayoutChangeListener
        val pager = state.owner.get() ?: return@OnLayoutChangeListener
        syncHomeTabReserve(pager)
        if (layer is ViewGroup) applyCnHomeGap(layer, state, homeTabReserves[pager]?.gap ?: 0)
    }

    private fun forgetHomeControl(layer: View) {
        val state = homeControlInsets.remove(layer) ?: return
        if (isCnPlayerLayout() && layer is ViewGroup) {
            layer.removeOnLayoutChangeListener(cnGapLayout)
            applyCnHomeGap(layer, state, 0)
        }
        applyHomeControlInset(layer, state, 0)
        layer.removeOnAttachStateChangeListener(homeControlDetach)
    }

    private fun syncHomeControlLayer(layer: View) {
        if (layer !is ViewGroup || layer.id <= 0) return
        when {
            isCnPlayerLayout() -> if (viewEntryName(layer) != "i3y" || layer.javaClass.name != "androidx.constraintlayout.widget.ConstraintLayout") return
            isOversea74332() -> {
                val id = viewEntryName(layer)
                if (id != "series_controller_content_new" && id != "series_controller_content") return
            }
            else -> return
        }
        val holder = layer.parent as? FrameLayout ?: return
        if (!holder.javaClass.name.endsWith(".ExpandSeekBarDragFrameLayout")) return
        val pager = generateSequence(holder.parent as? View) { it.parent as? View }.firstOrNull(::isAdaptedHomePager) ?: return
        val lp = layer.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.height != ViewGroup.LayoutParams.MATCH_PARENT) return
        val state = homeControlInsets.getOrPut(layer) {
            if (isCnPlayerLayout()) layer.addOnLayoutChangeListener(cnGapLayout)
            layer.addOnAttachStateChangeListener(homeControlDetach)
            HomeControlInset(java.lang.ref.WeakReference(pager), lp.bottomMargin)
        }
        if (state.owner.get() !== pager) state.owner = java.lang.ref.WeakReference(pager)
        if (isCnPlayerLayout()) syncHomeTabReserve(pager)
        applyHomeControlInset(layer, state, homeTabReserves[pager]?.inset ?: 0)
        if (isCnPlayerLayout()) applyCnHomeGap(layer, state, homeTabReserves[pager]?.gap ?: 0)
    }

    private fun isCnHomePager(view: View?): Boolean = isCnPlayerLayout() && view is FrameLayout &&
        view.javaClass.name == "com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container" &&
        viewEntryName(view) == "l0m" && viewEntryName(view.parent as? View) == "jbd" &&
        view.parent?.javaClass?.name == "com.dragon.read.component.shortvideo.impl.view.ContainerTouchListenView"

    private fun inCnHomeFeed(view: View?): Boolean = isCnPlayerLayout() &&
        generateSequence(view) { it.parent as? View }.any(::isCnHomePager)

    internal fun isAdaptedHomePager(view: View?): Boolean = isCnHomePager(view) || isOverseaHomePager(view)

    private val homePagerDetach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) {
            applyHomeTabReserve(v, false, null)
            homeTabReserves.remove(v)
            v.removeOnAttachStateChangeListener(this)
        }
    }

    private fun isOverseaHomePager(view: View?): Boolean = isOversea74332() && view is FrameLayout &&
        view.javaClass.name == "com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container" &&
        viewEntryName(view) == "view_pager_container" && viewEntryName(view.parent as? View) == "touch_listen_view"

    private fun shouldReleaseHomeTabReserve(tab: View?): Boolean {
        if (tab == null || !gMasterOn || !gBottomTabsOn || !isInsideCurrentActivityDecor(tab) ||
            currentShortVideoHolder() == null) return false
        val native = gSavedViewStates[tab]?.visibility ?: gPauseForcedStates[tab]?.nativeVisibility ?: tab.visibility
        return native != View.GONE && (!isCnPlayerLayout() || viewEntryName(tab) == "apk")
    }

    internal fun syncHomeTabReserve(view: View, hostMargin: Int? = null) {
        val tab = findNativeMainBottomFrame(gCurrentActivity)?.takeIf { it.rootView === view.rootView }
        if (isCnPlayerLayout() && view.layoutParams is ViewGroup.MarginLayoutParams && !homeTabReserves.containsKey(view)) {
            view.addOnAttachStateChangeListener(homePagerDetach)
        }
        applyHomeTabReserve(view, shouldReleaseHomeTabReserve(tab), hostMargin, tab)
    }

    private fun applyHomeTabReserve(view: View, release: Boolean, hostMargin: Int?, tab: View? = null) {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val old = homeTabReserves[view]
        val native = hostMargin ?: old?.takeIf { lp.bottomMargin == it.pager }?.native ?: lp.bottomMargin
        val gap = if (release) 0 else cnPlayingGap(view, tab, native)
        val next = when {
            release && (native >= 0 || isCnPlayerLayout()) -> HomeReserve(native, 0, native, 0)
            gap > 0 -> HomeReserve(native, native, 0, gap)
            else -> null
        }
        homeTabReserves[view] = next
        if (old != next) for ((layer, state) in homeControlInsets.entries.toList()) {
            if (state.owner.get() !== view) continue
            applyHomeControlInset(layer, state, next?.inset ?: 0)
            if (isCnPlayerLayout() && layer is ViewGroup) applyCnHomeGap(layer, state, next?.gap ?: 0)
        }
        val wanted = next?.pager ?: native
        if (lp.bottomMargin != wanted) { lp.bottomMargin = wanted; view.layoutParams = lp }
    }

    internal fun updateHomeTabReserves(tab: View?) {
        if ((!isOversea74332() && !isCnPlayerLayout()) || homeTabReserves.isEmpty()) return
        val release = shouldReleaseHomeTabReserve(tab)
        for (pager in homeTabReserves.keys.toList()) {
            if (isCnPlayerLayout() && tab != null && pager.rootView !== tab.rootView) continue
            applyHomeTabReserve(pager, release && pager.rootView === tab?.rootView, null, tab)
        }
    }

    internal fun collapseNativeMainBottomFrame(v: View?) {
        if (v == null || !isNativeMainBottomFrame(v) || !isInsideCurrentActivityDecor(v)) return
        if (!bottomTabsHidden()) {
            restoreView(v)
            updateHomeTabReserves(v)
            return
        }
        try {
            synchronized(gKnownMainBottomNavViews) { gKnownMainBottomNavViews[v] = true }
            gUiHiddenTargets[v] = View.GONE
            if (v.visibility != View.GONE) {
                rememberViewState(v)
                val oldHeight = if (v.height > 0) v.height else v.measuredHeight
                setModuleVisibility(v, View.GONE)
                LogUtil.info("底部原生栏已折叠 | pkg=$gPkg | id=${viewEntryName(v)} | h=${oldHeight}px")
                v.requestLayout()
                (v.parent as? View)?.requestLayout()
            }
            rememberNativeNavBarColor(gCurrentActivity)
            applyNavigationBarPolicy(gCurrentActivity)
            updateHomeTabReserves(v)
            LogUtil.incr("nativeBottomFrameCollapse")
        } catch (e: Throwable) {
            LogUtil.warn("collapse native BottomTabFrameLayout failed: $e")
        }
    }

    internal fun collapseNativeVideoFeedBottomMask(v: View?) {
        if (v == null || !isNativeVideoFeedBottomMask(v)) return
        if (!bottomTabsHidden()) {
            restoreView(v)
            return
        }
        try {
            synchronized(gKnownBottomBackdropViews) { gKnownBottomBackdropViews[v] = true }
            gUiHiddenTargets[v] = View.GONE
            if (v.visibility != View.GONE) {
                rememberViewState(v)
                val oldHeight = if (v.height > 0) v.height else v.measuredHeight
                setModuleVisibility(v, View.GONE)
                LogUtil.info("短视频底部 mask 已折叠 | pkg=$gPkg | id=${viewEntryName(v)} | h=${oldHeight}px")
                v.requestLayout()
                (v.parent as? View)?.requestLayout()
            }
            LogUtil.incr("nativeVideoFeedBottomMaskCollapse")
        } catch (e: Throwable) {
            LogUtil.warn("collapse VideoFeedTabBottomMask failed: $e")
        }
    }

    internal fun isWatchBottomReserveView(v: View?): Boolean {
        if (v == null || v.javaClass.name != "android.view.View") return false
        if (viewEntryName(v) != (if (gPkg == TargetNames.CN_PACKAGE) "arv" else "bottom_tab_mask")) return false
        val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return false }
        val density = dm.density.coerceAtLeast(0.1f)
        val width = if (v.width > 0) v.width else v.measuredWidth
        val height = if (v.height > 0) v.height else v.measuredHeight
        if (width <= 0 || height <= 0) return false
        if (width.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat() < 0.9f) return false
        val hDp = height / density
        if (hDp !in 2f..80f) return false
        val loc = IntArray(2)
        return try {
            v.getLocationOnScreen(loc)
            loc[1] + height >= dm.heightPixels * 0.85f
        } catch (_: Throwable) { false }
    }

    internal fun collapseWatchBottomReserve(v: View?) {
        if (v == null || !gMasterOn || (!gControlOn && !gPlayerOn) ||
            (gRestoreControlsOnPause && gVideoPaused)) return
        if (!isWatchBottomReserveView(v)) return
        try {
            synchronized(gKnownBottomBackdropViews) { gKnownBottomBackdropViews[v] = true }
            val control = if (gPlayerOn && ControlOpacityStore.isEnabled(OpacityControl.PLAYER)) OpacityControl.PLAYER else OpacityControl.BASIC
            if (applyOpacity(v, control)) return
            clearOpacity(v, control)
            gUiHiddenTargets[v] = View.GONE
            if (v.visibility != View.GONE) {
                rememberViewState(v)
                val oldHeight = if (v.height > 0) v.height else v.measuredHeight
                setModuleVisibility(v, View.GONE)
                LogUtil.info("联播页底部预留位已折叠 | id=arc | h=${oldHeight}px")
                v.requestLayout()
                (v.parent as? View)?.requestLayout()
            }
            LogUtil.incr("watchBottomReserveCollapse")
        } catch (e: Throwable) {
            LogUtil.warn("collapse watch bottom reserve failed: $e")
        }
    }

    internal fun findNativeMainBottomFrame(act: Activity?): View? {
        if (act == null || gPkg !in setOf(TargetNames.CN_PACKAGE, TargetNames.OVERSEA_PACKAGE)) return null
        val fieldCandidates = when (gPkg) {
            TargetNames.CN_PACKAGE -> listOf("I", "H", "G")
            TargetNames.OVERSEA_PACKAGE -> listOf("G", "H")
            else -> emptyList()
        }
        for (fieldName in fieldCandidates) {
            try {
                val byField = findFieldValue(act, fieldName) as? View
                if (isNativeMainBottomFrame(byField)) return byField
            } catch (_: Throwable) {}
        }
        val idCandidates = when (gPkg) {
            TargetNames.CN_PACKAGE -> if (isCnPlayerLayout()) listOf("apk") else listOf("ap5", "bottom_bar_layout")
            TargetNames.OVERSEA_PACKAGE -> listOf("bottom_bar_layout")
            else -> emptyList()
        }
        for (entry in idCandidates) {
            try {
                val id = act.resources.getIdentifier(entry, "id", gPkg)
                if (id != 0) {
                    val byId = act.findViewById<View>(id)
                    if (isNativeMainBottomFrame(byId)) return byId
                }
            } catch (_: Throwable) {}
        }
        fun walk(v: View?): View? {
            if (v == null) return null
            if (isNativeMainBottomFrame(v)) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) {
                val hit = walk(v.getChildAt(i))
                if (hit != null) return hit
            }
            return null
        }
        return try { walk(act.window?.decorView) } catch (_: Throwable) { null }
    }

    internal fun enforceNativeMainBottomHidden(act: Activity?) {
        if (act == null || act !== gCurrentActivity || act.isFinishing || act.isDestroyed) return
        collapseNativeMainBottomFrame(findNativeMainBottomFrame(act))
    }

    internal fun findFeedViewport(root: View?): View? {
        if (root == null) return null
        try {
            if (root.javaClass.name == "androidx.viewpager2.widget.ViewPager2") return root
            val idName = viewEntryName(root)

            if (idName == "kkk" || idName == "kij" || idName == "view_pager_container") return root
        } catch (_: Throwable) {}
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val hit = findFeedViewport(root.getChildAt(i))
                if (hit != null) return hit
            }
        }
        return null
    }

    internal fun reclaimFeedViewportBottomMargin(root: View?) {
        if (isOversea74332() || !gMasterOn || !gControlOn || (gRestoreControlsOnPause && gVideoPaused)) return
        val pager = findFeedViewport(root) ?: return
        if (inCnHomeFeed(pager)) return
        try {
            synchronized(gKnownFeedViewportViews) { gKnownFeedViewportViews[pager] = true }
            val lp = pager.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            val nativeBottom = lp.bottomMargin
            if (nativeBottom > 0) {

                synchronized(gFeedViewportNativeBottomMargins) {
                    gFeedViewportNativeBottomMargins[pager] = nativeBottom
                }
                lp.bottomMargin = 0
                pager.layoutParams = lp
                pager.requestLayout()
                (pager.parent as? View)?.requestLayout()
                LogUtil.info("首页视频底部占位已回收 | pkg=$gPkg | id=${viewEntryName(pager)} | ${nativeBottom}px -> 0")
                LogUtil.incr("feedViewportBottomMarginReclaim")
            }
        } catch (e: Throwable) {
            LogUtil.warn("reclaim feed viewport bottom margin failed: $e")
        }
    }

    internal fun enforceKnownFeedViewportBottomMargin() {
        if (!gMasterOn || !gControlOn || (gRestoreControlsOnPause && gVideoPaused)) return
        val views = synchronized(gKnownFeedViewportViews) { gKnownFeedViewportViews.keys.toList() }
        for (pager in views) reclaimFeedViewportBottomMargin(pager)
    }

    internal fun reclaimWatchPlayerBottomMargin(v: View?) {
        if (v == null || !gMasterOn || !gPlayerOn || (gRestoreControlsOnPause && gVideoPaused)) return
        if (isCommentLayoutFrozen()) return
        if (!isWatchPlayerNode(v)) return
        var node = v.parent as? View
        var hops = 0
        while (node != null && hops++ < 10) {
            if (node.id == android.R.id.content || node === gCurrentActivity?.window?.decorView) break
            val lp = try { node.layoutParams as? ViewGroup.MarginLayoutParams } catch (_: Throwable) { null }
            if (lp != null && lp.bottomMargin > 40) {
                try {
                    synchronized(gFeedViewportNativeBottomMargins) {
                        if (!gFeedViewportNativeBottomMargins.containsKey(node)) {
                            gFeedViewportNativeBottomMargins[node] = lp.bottomMargin
                        }
                    }
                    val reclaimed = lp.bottomMargin
                    lp.bottomMargin = 0
                    node.layoutParams = lp
                    node.requestLayout()
                    (node.parent as? View)?.requestLayout()
                    LogUtil.info("联播页播放器底边距已回收 | ${node.javaClass.name} id=${viewEntryName(node)} | ${reclaimed}px -> 0")
                    LogUtil.incr("watchPlayerMarginReclaim")
                } catch (_: Throwable) {}
            }

            val pb = try { node.paddingBottom } catch (_: Throwable) { 0 }
            if (pb > 100) {
                try {
                    synchronized(gWatchPlayerPaddingReserves) {
                        if (!gWatchPlayerPaddingReserves.containsKey(node)) {
                            gWatchPlayerPaddingReserves[node] = pb
                        }
                    }
                    val reclaimed = pb
                    node.setPadding(node.paddingLeft, node.paddingTop, node.paddingRight, 0)
                    node.requestLayout()
                    LogUtil.info("联播页播放器底部padding已回收 | ${node.javaClass.name} id=${viewEntryName(node)} | ${reclaimed}px -> 0")
                    LogUtil.incr("watchPlayerPaddingReclaim")
                } catch (_: Throwable) {}
            }
            node = node.parent as? View
        }
    }

    internal fun unlockWatchGuidelines(v: View?) {
        if (v == null || !gMasterOn || !gPlayerOn || (gRestoreControlsOnPause && gVideoPaused)) return
        if (isCommentLayoutFrozen()) return
        if (!isWatchPlayerNode(v)) return
        var root = v.parent as? View
        var hops = 0
        while (root != null && hops++ < 10) {
            if (root.javaClass.name == "androidx.constraintlayout.widget.ConstraintLayout") break
            root = root.parent as? View
        }
        if (root !is ViewGroup) return
        for (i in 0 until root.childCount) {
            val c = root.getChildAt(i)
            if (c.javaClass.name != "androidx.constraintlayout.widget.Guideline") continue
            try {
                val glp = c.layoutParams
                val orient = try { glp.javaClass.getField("orient").getInt(glp) } catch (_: Throwable) {
                    try { glp.javaClass.getField("mOrientation").getInt(glp) } catch (_: Throwable) { 0 }
                }
                if (orient != 0) continue
                val pct = try { glp.javaClass.getField("guidelinePercent").getFloat(glp) } catch (_: Throwable) { 1f }
                if (pct < 0.98f) {
                    glp.javaClass.getField("guidelinePercent").setFloat(glp, 1f)
                    c.layoutParams = glp
                    c.requestLayout()
                    LogUtil.info("联播页 docker 横向 Guideline 已推满 | id=${viewEntryName(c)} | ${"%.2f".format(pct)} -> 1.0")
                    LogUtil.incr("watchGuidelineUnlock")
                }
            } catch (_: Throwable) {}
        }
    }

    internal fun dumpWatchPlayerChain(v: View) {
        if (!synchronized(gPlayerChainDumped) { gPlayerChainDumped.add(v) }) return
        try {
            val sb = StringBuilder("联播页播放器祖先链 | self=").append(v.javaClass.name)
            var node = v.parent as? View
            var hops = 0
            while (node != null && hops < 10) {
                val lp = node.layoutParams
                val lpCls = lp?.javaClass?.name ?: "null"
                var ratio = ""
                if (lpCls == "androidx.constraintlayout.widget.ConstraintLayout.LayoutParams") {
                    ratio = try { lp.javaClass.getField("dimensionRatio").get(lp) as? String ?: "" } catch (_: Throwable) { "?" }
                }
                sb.append("\n  [").append(hops).append("] ").append(node.javaClass.name)
                    .append(" id=").append(viewEntryName(node))
                    .append(" ").append(node.width).append("x").append(node.height)
                    .append(" lp=").append(lpCls.substringAfterLast('.'))
                    .append(" mB=").append((lp as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0)
                    .append(" padB=").append(node.paddingBottom)
                    .append(" ratio=").append(ratio)
                node = node.parent as? View
                hops++
            }
            LogUtil.info(sb.toString())
        } catch (_: Throwable) {}
    }

    // 沉浸式播放宿主判定：只有联播页这类沉浸式播放页才允许把播放器容器拉满高。

    // 拉满后 16:9 画面在超高容器里居中悬空，容器上半段变成大片空白，故跳过。
    // 阈值取屏高 4%（≈111px@2784）：状态栏底（≈95px）以内视为沉浸，顶栏（208px）排除。
    internal fun isImmersivePlayerHost(v: View?): Boolean {
        if (v == null) return false
        try {
            // 未布局时 top 不可信（可能为 0），保守跳过，等下一轮周期扫描（500ms）再判
            if (v.width <= 0 && v.measuredWidth <= 0) return false
            val dm = v.resources.displayMetrics
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            val limit = (dm.heightPixels * 0.04f).toInt()
            val top = loc[1]
            if (top in 0..limit) return true
            val actName = try { gCurrentActivity?.javaClass?.name ?: "?" } catch (_: Throwable) { "?" }
            LogUtil.info("联播页满高跳过 | 播放器顶距=${top}px > 阈值=${limit}px | cls=${v.javaClass.name} id=${viewEntryName(v)} | act=$actName")
            LogUtil.incr("watchPlayerRatioSkipNonImmersive")
            return false
        } catch (_: Throwable) {
            return false
        }
    }

    internal fun isCommentLayoutFrozen(): Boolean {
        if (gCommentDialogShowing) return true
        return android.os.SystemClock.uptimeMillis() < gCommentLayoutFreezeUntil
    }

    internal fun markCommentDialogActive(active: Boolean) {
        gCommentDialogShowing = active
        if (active) {
            gCommentDialogClosedAt = 0L
            gCommentLayoutFreezeUntil = Long.MAX_VALUE
            gResidualTapPauseMuteUntil = maxOf(
                gResidualTapPauseMuteUntil,
                android.os.SystemClock.uptimeMillis() + 1600L,
            )
            restoreWatchPlayerForComment()
            LogUtil.info("评论弹层布局冻结：已恢复联播页播放器比例")
        } else {
            val now = android.os.SystemClock.uptimeMillis()
            gLastManualTapAt = 0L
            gLastManualTapX = 0f
            gLastManualTapY = 0f
            gRightControlGesture = false
            gCommentDialogClosedAt = now
            gCommentLayoutFreezeUntil = now + 480L
            gResidualTapPauseMuteUntil = maxOf(gResidualTapPauseMuteUntil, now + 700L)
            LogUtil.info("评论弹层关闭：延迟恢复满高")
        }
    }

    internal fun restoreWatchPlayerForComment() {
        internalViewMutation { CnSeriesBottomReserve.restore() }
        val ratios = synchronized(gWatchPlayerRatioReserves) {
            gWatchPlayerRatioReserves.entries.map { it.key to it.value }
        }
        for ((node, ratio) in ratios) {
            try {
                val lp = node.layoutParams ?: continue
                try { lp.javaClass.getField("dimensionRatio").set(lp, ratio) } catch (_: Throwable) {}
                synchronized(gWatchPlayerHeightReserves) {
                    gWatchPlayerHeightReserves[node]?.let { lp.height = it }
                }
                synchronized(gWatchPlayerBottomToBottomReserves) {
                    gWatchPlayerBottomToBottomReserves[node]?.let { value ->
                        try { lp.javaClass.getField("bottomToBottom").setInt(lp, value) } catch (_: Throwable) {}
                    }
                }
                node.layoutParams = lp
                node.requestLayout()
                (node.parent as? View)?.requestLayout()
            } catch (_: Throwable) {}
        }
        val margins = synchronized(gFeedViewportNativeBottomMargins) {
            gFeedViewportNativeBottomMargins.entries.map { it.key to it.value }
        }
        for ((pager, bottom) in margins) {
            try {
                val lp = pager.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
                if (lp.bottomMargin != bottom) {
                    lp.bottomMargin = bottom
                    pager.layoutParams = lp
                    pager.requestLayout()
                    (pager.parent as? View)?.requestLayout()
                }
            } catch (_: Throwable) {}
        }
        val paddings = synchronized(gWatchPlayerPaddingReserves) {
            gWatchPlayerPaddingReserves.entries.map { it.key to it.value }
        }
        for ((node, pb) in paddings) {
            try {
                if (node.paddingBottom != pb) {
                    node.setPadding(node.paddingLeft, node.paddingTop, node.paddingRight, pb)
                    node.requestLayout()
                }
            } catch (_: Throwable) {}
        }
    }

    internal fun unlockWatchPlayerRatio(v: View?) {
        if (v == null || !gMasterOn || !gPlayerOn || (gRestoreControlsOnPause && gVideoPaused)) return
        if (isCommentLayoutFrozen()) return
        if (!isWatchPlayerNode(v)) return
        dumpWatchPlayerChain(v)
        var node = v.parent as? View
        var hops = 0
        while (node != null && hops++ < 10) {
            val lp = node.layoutParams
            if (lp != null && lp.javaClass.name == "androidx.constraintlayout.widget.ConstraintLayout.LayoutParams") {
                try {
                    val ratioField = lp.javaClass.getField("dimensionRatio")
                    val oldRatio = ratioField.get(lp) as? String ?: ""
                    if (oldRatio.isNotBlank()) {
                        val vw = if (v.width > 0) v.width else v.measuredWidth
                        val vh = if (v.height > 0) v.height else v.measuredHeight
                        var landscape = (vw > 0 && vh > 0 && vw > vh) || oldRatio.contains("16:9")
                        try {
                            val tagged = v.findViewWithTag<View>("VIDEO_VIEW_TAG")
                            if (tagged != null) {
                                val tw = if (tagged.width > 0) tagged.width else tagged.measuredWidth
                                val th = if (tagged.height > 0) tagged.height else tagged.measuredHeight
                                if (tw > 0 && th > 0 && tw > th) landscape = true
                            }
                        } catch (_: Throwable) {}
                        if (landscape) {
                            LogUtil.info("联播页满高跳过横屏视频 | ${v.javaClass.name} ${vw}x${vh}")
                            return
                        }
                        synchronized(gWatchPlayerRatioReserves) {
                            if (!gWatchPlayerRatioReserves.containsKey(node)) {
                                gWatchPlayerRatioReserves[node] = oldRatio
                                gWatchPlayerHeightReserves[node] = lp.height
                                try {
                                    gWatchPlayerBottomToBottomReserves[node] =
                                        lp.javaClass.getField("bottomToBottom").getInt(lp)
                                } catch (_: Throwable) {}
                            }
                        }
                        ratioField.set(lp, "")
                        node.layoutParams = lp
                        node.requestLayout()
                        (node.parent as? View)?.requestLayout()
                        LogUtil.info("联播页播放器比例约束已解锁 | ${node.javaClass.name} id=${viewEntryName(node)} | ratio=$oldRatio -> 满高")
                        LogUtil.incr("watchPlayerRatioUnlock")
                        val player = v
                        mainHandler.post {
                            val h = if (player.height > 0) player.height else player.measuredHeight
                            val w = if (player.width > 0) player.width else player.measuredWidth
                            if (w < 80 || h < 80) {
                                restoreWatchPlayerForComment()
                                LogUtil.info("满高导致播放器塌缩，已回滚 | ${w}x${h}")
                            }
                        }
                    }
                } catch (_: Throwable) {}
                return
            }
            node = node.parent as? View
        }
    }

    internal fun restoreFeedViewportBottomMargins(clear: Boolean = true) {
        val entries = synchronized(gFeedViewportNativeBottomMargins) {
            gFeedViewportNativeBottomMargins.entries.map { it.key to it.value }.also {
                if (clear) gFeedViewportNativeBottomMargins.clear()
            }
        }
        for ((pager, bottom) in entries) {
            try {
                val lp = pager.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
                if (lp.bottomMargin != bottom) {
                    lp.bottomMargin = bottom
                    pager.layoutParams = lp
                    pager.requestLayout()
                    (pager.parent as? View)?.requestLayout()
                }
            } catch (_: Throwable) {}
        }
        if (clear) synchronized(gKnownFeedViewportViews) { gKnownFeedViewportViews.clear() }
        if (entries.isNotEmpty()) LogUtil.info("首页视频底部占位已恢复 | count=${entries.size}")
    }

    internal fun reflectIntField(obj: Any?, name: String): Int? {
        if (obj == null) return null
        var c: Class<*>? = obj.javaClass
        while (c != null) {
            try {
                val f = c.getDeclaredField(name)
                f.isAccessible = true
                return f.getInt(obj)
            } catch (_: Throwable) {}
            c = c.superclass
        }
        return null
    }

    internal fun setReflectIntField(obj: Any?, name: String, value: Int): Boolean {
        if (obj == null) return false
        var c: Class<*>? = obj.javaClass
        while (c != null) {
            try {
                val f = c.getDeclaredField(name)
                f.isAccessible = true
                f.setInt(obj, value)
                return true
            } catch (_: Throwable) {}
            c = c.superclass
        }
        return false
    }

    internal fun rememberBottomLayoutState(v: View) {
        synchronized(gSavedBottomLayoutStates) {
            if (gSavedBottomLayoutStates.containsKey(v)) return
            val lp = v.layoutParams
            val mlp = lp as? ViewGroup.MarginLayoutParams
            gSavedBottomLayoutStates[v] = SavedBottomLayoutState(
                width = lp?.width ?: ViewGroup.LayoutParams.WRAP_CONTENT,
                height = lp?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT,
                paddingLeft = v.paddingLeft,
                paddingTop = v.paddingTop,
                paddingRight = v.paddingRight,
                paddingBottom = v.paddingBottom,
                marginLeft = mlp?.leftMargin,
                marginTop = mlp?.topMargin,
                marginRight = mlp?.rightMargin,
                marginBottom = mlp?.bottomMargin,
                bottomToTop = reflectIntField(lp, "bottomToTop"),
                bottomToBottom = reflectIntField(lp, "bottomToBottom"),
                goneBottomMargin = reflectIntField(lp, "goneBottomMargin"),
            )
        }
    }

    internal fun restoreBottomLayoutReclaim() {
        if (!preserveCnSeriesViewportOnPause()) {
            internalViewMutation { CnSeriesBottomReserve.restore() }
        }
        val entries = synchronized(gSavedBottomLayoutStates) {
            val copy = gSavedBottomLayoutStates.entries.map { it.key to it.value }
            gSavedBottomLayoutStates.clear()
            copy
        }
        for ((v, st) in entries) {
            try {
                val lp = v.layoutParams
                if (lp != null) {
                    lp.width = st.width
                    lp.height = st.height
                    val mlp = lp as? ViewGroup.MarginLayoutParams
                    if (mlp != null && st.marginLeft != null && st.marginTop != null &&
                        st.marginRight != null && st.marginBottom != null) {
                        mlp.setMargins(st.marginLeft, st.marginTop, st.marginRight, st.marginBottom)
                    }
                    st.bottomToTop?.let { setReflectIntField(lp, "bottomToTop", it) }
                    st.bottomToBottom?.let { setReflectIntField(lp, "bottomToBottom", it) }
                    st.goneBottomMargin?.let { setReflectIntField(lp, "goneBottomMargin", it) }
                    v.layoutParams = lp
                }
                v.setPadding(st.paddingLeft, st.paddingTop, st.paddingRight, st.paddingBottom)
                v.requestLayout()
                (v.parent as? View)?.requestLayout()
            } catch (_: Throwable) {}
        }
        if (entries.isNotEmpty()) LogUtil.info("restore bottom layout reclaim: ${entries.size}")
    }

    internal fun isNear(value: Int, target: Int, tolerance: Int): Boolean =
        kotlin.math.abs(value - target) <= tolerance

    internal fun collapseHomeBottomBackdrop(marker: View?) {
        if (marker == null || !bottomTabsHidden()) return

        if (isNativeVideoFeedBottomMask(marker) || isHomeBottomBackdropMarker(marker) || isKnownBottomBackdrop(marker)) {
            collapseNativeVideoFeedBottomMask(marker)
            enforceNativeMainBottomHidden(gCurrentActivity)
        }
    }

    internal val mainBottomNavLabels = setOf("首页", "剧场", "商城", "赚钱", "我的")

    internal fun isMainBottomNavContainer(v: View?): Boolean {
        if (v !is ViewGroup || !isInsideCurrentActivityDecor(v)) return false
        val name = v.javaClass.name
        if (name != "com.dragon.read.widget.BottomTabFrameLayout" &&
            name != "com.dragon.read.widget.BottomTabScaleLayout" &&
            name != "com.dragon.read.widget.BottomTabBarLayout") return false
        synchronized(gKnownMainBottomNavViews) { gKnownMainBottomNavViews[v] = true }
        return true
    }

    internal fun bottomTabsHidden(): Boolean {
        if (!BottomTabPolicy.hideWhole(gMasterOn, gBottomTabsOn, gRestoreControlsOnPause, gVideoPaused)) return false
        if (gCurrentActivity?.javaClass?.name == "com.dragon.read.pages.main.MainFragmentActivity" &&
            currentShortVideoHolder() == null) return false
        return true
    }

    internal fun scanTreeBottomTabs(view: View?) {
        if (view == null || isModulePanelView(view)) return
        if (isMainBottomNavContainer(view) && !isInsideCurrentActivityDecor(view)) return
        if (gMasterOn && gBottomTabsOn) {
            if (isAdaptedHomePager(view)) syncHomeTabReserve(view) else syncHomeControlLayer(view)
        }
        BottomTabControls.apply(view)
        if (isNativeMainBottomFrame(view)) collapseNativeMainBottomFrame(view)
        else if (isMainBottomNavContainer(view) && !bottomTabsHidden()) restoreView(view)
        if (isNativeVideoFeedBottomMask(view)) {
            applyOptionalHide(view, gBottomTabsOn, gKnownBottomTabMasks, "bottomTabMaskHide")
            if (!bottomTabsHidden()) restoreView(view)
        }
        if (view is ViewGroup) for (index in 0 until view.childCount) scanTreeBottomTabs(view.getChildAt(index))
    }

    internal fun isKnownMainBottomNav(v: View?): Boolean = if (v == null) false else
        synchronized(gKnownMainBottomNavViews) { gKnownMainBottomNavViews.containsKey(v) }

    internal fun shouldCollapseControl(v: View?): Boolean {
        if (v == null) return false
        val idName = viewEntryName(v)

        if (idName == "iu1" || idName == "is7") return true
        if (isKnownFullSeriesEntry(v) || isHomeFullSeriesEntry(v)) return true
        if (isNativeMainBottomFrame(v) || isNativeVideoFeedBottomMask(v)) return true
        if (isKnownBottomBackdrop(v) || isHomeBottomBackdropMarker(v)) return true
        return isMainBottomNavContainer(v)
    }

    internal fun isCnSeriesTitleContainer(view: View?): Boolean {
        if (!isCnPlayerLayout() || view !is FrameLayout || viewEntryName(view) != "j4t" ||
            viewEntryName(view.parent as? View) != "root_view") return false
        return (0 until view.childCount).any { index ->
            var type: Class<*>? = view.getChildAt(index).javaClass
            while (type != null && type != View::class.java) {
                if (type.name == "com.dragon.read.component.seriessdk.ui.titlebar.CommonTitleBar") return@any true
                type = type.superclass
            }
            false
        }
    }

    internal fun seriesToolbarKind(v: View?): Int {
        if (v == null) return 0
        synchronized(gKnownSeriesToolbars) { gKnownSeriesToolbars[v] }?.let { return it }
        if (isCnSeriesTitleContainer(v)) return 1
        if (isOverseaEpisodeStrip(v)) return OVERSEA_EPISODE_STRIP
        if (isOversea74332() && v is ViewGroup && v.id <= 0 && inOverseaHomeFeed(v)) return 0
        if (isSeriesCornerSlot(v)) return SERIES_CORNER
        if (gNames.seriesToolbarProfile == "none" || v !is ViewGroup) return 0
        val isCurrentCn = gNames.seriesToolbarProfile == "cn73732"
        if (isCurrentCn) {

            val cls = v.javaClass.name
            if (cls != "androidx.constraintlayout.widget.ConstraintLayout" &&
                cls != "android.widget.FrameLayout") return 0
        } else {
            if (v.javaClass.name != "androidx.constraintlayout.widget.ConstraintLayout") return 0
        }

        if (!isInsideCurrentActivityDecor(v)) return 0
        if (!isCurrentCn) { try { if (v.id > 0) return 0 } catch (_: Throwable) {} }
        if (v.paddingLeft != 0 || v.paddingTop != 0 || v.paddingRight != 0 || v.paddingBottom != 0) return 0
        try {
            val lp = v.layoutParams
            if (lp is ViewGroup.MarginLayoutParams &&
                (lp.leftMargin != 0 || lp.topMargin != 0 || lp.rightMargin != 0 || lp.bottomMargin != 0)) return 0
        } catch (_: Throwable) {}

        val density = try { v.resources.displayMetrics.density.coerceAtLeast(0.1f) } catch (_: Throwable) { 1f }
        val width = if (v.width > 0) v.width else v.measuredWidth
        val height = if (v.height > 0) v.height else v.measuredHeight
        if (width <= 0 || height <= 0) return 0
        val widthDp = width / density
        val heightDp = height / density
        val parentWidth = ((v.parent as? View)?.width ?: 0).takeIf { it > 0 }
            ?: try { v.resources.displayMetrics.widthPixels } catch (_: Throwable) { width }
        val widthRatio = if (parentWidth > 0) width.toFloat() / parentWidth.toFloat() else 1f
        val totalInsetDp = if (parentWidth >= width) (parentWidth - width) / density else 0f

        when (gNames.seriesToolbarProfile) {
            "oversea73732" -> {
                val isTop = v.childCount == 9 && heightDp in 40f..48f &&
                    (widthDp >= 400f || widthRatio >= 0.97f)
                if (isTop) return 1
                val isBottom = v.childCount == 3 && heightDp in 36f..44f &&
                    (widthDp in 378f..408f || totalInsetDp in 24f..42f)
                if (isBottom) return 2
            }
            "cn73732" -> {

                val screenH = try { v.resources.displayMetrics.heightPixels } catch (_: Throwable) { 0 }
                if (screenH <= 0) return 0
                if (height > screenH * 0.16f) return 0
                val loc = IntArray(2)
                try { v.getLocationOnScreen(loc) } catch (_: Throwable) { return 0 }

                val cheapTop = heightDp in 26f..54f &&
                    (widthDp >= 300f || widthRatio >= 0.85f) &&
                    loc[1] + height <= screenH * 0.25f && v.childCount in 2..6
                val cheapBottom = heightDp in 26f..54f &&
                    (widthDp >= 280f || widthRatio >= 0.78f || totalInsetDp in 12f..80f) &&
                    loc[1] + height >= screenH * 0.72f && v.childCount in 1..8
                val noId = try { v.id <= 0 } catch (_: Throwable) { true }
                val structuralBottom = noId &&
                    v.javaClass.name == "androidx.constraintlayout.widget.ConstraintLayout" &&
                    heightDp in 36f..44f &&
                    (widthDp in 380f..410f || totalInsetDp in 20f..48f || widthRatio >= 0.90f) &&
                    loc[1] + height >= screenH * 0.72f
                if (!cheapTop && !cheapBottom && !structuralBottom) return 0

                val texts = collectUiTexts(v, 4)

                if (cheapTop && texts.any { it == "倍速" || CN_EPISODE_TITLE_REGEX.containsMatchIn(it) }) {
                    if (synchronized(gSeriesKindLoggedViews) { gSeriesKindLoggedViews.add(v) }) {
                        LogUtil.info("cn73732 选集顶栏识别 | class=${v.javaClass.name} w=${"%.1f".format(widthDp)}dp h=${"%.1f".format(heightDp)}dp y=${loc[1]} children=${v.childCount}")
                    }
                    return 1
                }

                if (structuralBottom || (cheapBottom && texts.any {

                        it.contains("合集") || it.contains("选集") || it.contains("观看完整") ||
                            it.contains("观看全集") || Regex("更新至\\d+集").containsMatchIn(it)
                    })) {
                    if (synchronized(gSeriesKindLoggedViews) { gSeriesKindLoggedViews.add(v) }) {
                        LogUtil.info("cn73732 选集底栏识别 | class=${v.javaClass.name} w=${"%.1f".format(widthDp)}dp h=${"%.1f".format(heightDp)}dp inset=${"%.1f".format(totalInsetDp)}dp children=${v.childCount}")
                    }
                    return 2
                }
                if (cheapBottom && synchronized(gSeriesKindLoggedViews) { gSeriesKindLoggedViews.add(v) }) {

                    LogUtil.info("cn73732 底栏候选未命中锚点(不隐藏) | texts=$texts")
                }
            }
        }
        return 0
    }

    internal fun rememberSeriesToolbar(v: View?, kind: Int) {
        if (v == null || kind == 0) return
        synchronized(gKnownSeriesToolbars) { gKnownSeriesToolbars[v] = kind }
    }

    private val CN_EPISODE_TITLE_REGEX = Regex("""第\d+集""")

    internal fun resolveSeriesToolbarTarget(v: View, kind: Int): View {
        if (isCnSeriesTitleContainer(v) || synchronized(gKnownSeriesToolbars) { gKnownSeriesToolbars.containsKey(v) }) return v
        if (kind == OVERSEA_EPISODE_STRIP || kind == SERIES_CORNER || gNames.seriesToolbarProfile != "cn73732" || kind == 0) return v
        val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return v }
        val screenH = dm.heightPixels
        if (screenH <= 0) return v
        val density = dm.density.coerceAtLeast(0.1f)
        var cur: View = v
        var step = 0
        while (step++ < 3) {
            val p = cur.parent as? ViewGroup ?: break
            val cls = p.javaClass.name
            if (cls != "androidx.constraintlayout.widget.ConstraintLayout" &&
                cls != "android.widget.FrameLayout" && cls != "android.widget.LinearLayout") break
            if (p.childCount !in 1..4) break
            val ph = if (p.height > 0) p.height else p.measuredHeight
            val ch = if (cur.height > 0) cur.height else cur.measuredHeight
            if (ph <= 0 || ch <= 0 || ph.toFloat() > ch * 2.2f) break
            if (ph / density > 60f) break
            if (p.paddingLeft != 0 || p.paddingTop != 0 || p.paddingRight != 0 || p.paddingBottom != 0) break
            val ploc = IntArray(2)
            try { p.getLocationOnScreen(ploc) } catch (_: Throwable) { break }
            val inBand = if (kind == 2) (ploc[1] + ph >= screenH * 0.78f)
                         else (ploc[1] + ph <= screenH * 0.30f)
            if (!inBand) break
            cur = p
        }
        return cur
    }

    internal fun knownSeriesToolbarSnapshot(): List<Pair<View, Int>> = synchronized(gKnownSeriesToolbars) {
        gKnownSeriesToolbars.entries.mapNotNull { (view, kind) ->
            if (view.windowToken != null || view.isAttachedToWindow) Pair(view, kind) else null
        }
    }

    internal fun hideSeriesToolbarView(v: View?) {
        if (v == null || !gMasterOn || !gPlayerOn || (gRestoreControlsOnPause && gVideoPaused)) return
        var kind = seriesToolbarKind(v)
        if (kind == 0) {

            val idHit = try { v.id > 0 && gPlayerToolbarIdSet.contains(v.id) } catch (_: Throwable) { false }
            val classHit = v.javaClass.name == "com.dragon.read.component.shortvideo.impl.catalogview.c"
            if (!idHit && !classHit) return
            kind = 2
        }
        val target = resolveSeriesToolbarTarget(v, kind)
        rememberSeriesToolbar(target, kind)
        if (applyOpacity(target, OpacityControl.PLAYER)) return
        clearOpacity(target, OpacityControl.PLAYER)
        try {
            if (target.visibility == View.VISIBLE) {
                rememberViewState(target)

                setModuleVisibility(target, if (kind == 1) View.INVISIBLE else View.GONE)
                LogUtil.incr(if (kind == 1) "seriesTopHide" else "seriesBottomHide")
            }
        } catch (_: Throwable) {}
    }

    internal fun cnSeriesBottomReserveActive(): Boolean = isCnPlayerLayout() && gMasterOn && (gPlayerOn || gControlOn) &&
        !(gRestoreControlsOnPause && gVideoPaused) &&
        !opacityEnabled(if (gPlayerOn) OpacityControl.PLAYER else OpacityControl.BASIC) && !isCommentLayoutFrozen()

    internal fun preserveCnSeriesViewportOnPause(): Boolean = isCnPlayerLayout() && gMasterOn &&
        gRestoreControlsOnPause && gVideoPaused && (gPlayerOn || gControlOn) && !isCommentLayoutFrozen() &&
        !ControlOpacityStore.isEnabled(if (gPlayerOn) OpacityControl.PLAYER else OpacityControl.BASIC)

    internal fun syncCnSeriesBottomReserve(view: View?) {
        if (view !is ViewGroup || !CnSeriesBottomReserve.isRoot(view) || !isCnPlayerLayout() ||
            Looper.myLooper() != Looper.getMainLooper()) return
        internalViewMutation {
            CnSeriesBottomReserve.sync(view, cnSeriesBottomReserveActive(), ::syncCnSeriesBottomReserve,
                preserveViewport = preserveCnSeriesViewportOnPause())
        }
    }

    internal fun scanTreePlayer(v: View?) {
        if (v == null || !gMasterOn || !gPlayerOn || (gRestoreControlsOnPause && gVideoPaused)) return
        if (isWatchBottomReserveView(v)) { collapseWatchBottomReserve(v); return }
        if (isWatchPlayerNode(v) && !inOverseaHomeFeed(v) && !inCnHomeFeed(v) && isImmersivePlayerHost(v) && !isCommentLayoutFrozen()) {
            reclaimWatchPlayerBottomMargin(v)
            unlockWatchPlayerRatio(v)
            unlockWatchGuidelines(v)
        }
        if (seriesToolbarKind(v) != 0) { hideSeriesToolbarView(v); return }
        if (v is ViewGroup) for (i in 0 until v.childCount) scanTreePlayer(v.getChildAt(i))
        syncCnSeriesBottomReserve(v)
    }

    internal fun scanTreePlayerRestore(v: View?) {
        if (v == null) return
        if (v is ViewGroup && CnSeriesBottomReserve.isRoot(v) && !cnSeriesBottomReserveActive()) {
            if (preserveCnSeriesViewportOnPause()) syncCnSeriesBottomReserve(v)
            else internalViewMutation { CnSeriesBottomReserve.restore(v) }
        }
        val knownKind = synchronized(gKnownSeriesToolbars) { gKnownSeriesToolbars[v] ?: 0 }
        val kind = if (knownKind != 0) knownKind else seriesToolbarKind(v)
        if (kind != 0) {
            val target = resolveSeriesToolbarTarget(v, kind)
            rememberSeriesToolbar(target, kind)
            restoreView(target)
            return
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) scanTreePlayerRestore(v.getChildAt(i))
        syncCnSeriesBottomReserve(v)
    }
    internal inline fun <T> internalViewMutation(block: () -> T): T {
        val old = gInternalViewMutation.get() == true
        gInternalViewMutation.set(true)
        return try { block() } finally { gInternalViewMutation.set(old) }
    }

    internal fun rememberViewState(v: View, desiredVisibility: Int? = null) {
        if (isVideoRenderNode(v)) return
        synchronized(gSavedViewStates) {
            val old = gSavedViewStates[v]
            if (old == null) {
                gSavedViewStates[v] = SavedViewState(desiredVisibility ?: v.visibility, v.alpha)
            } else if (desiredVisibility != null) {

                old.visibility = desiredVisibility
            }
        }
    }

    private val rightBindingRecovery = RightBindingRecovery()
    private val nativeContentLoad = NativeContentLoadScope()
    private val rightBindingKinds = java.util.concurrent.ConcurrentHashMap<Class<*>, RightControlKind>()

    internal fun recordRightNativeVisibility(view: View, visibility: Int) {
        rightBindingRecovery.requestedVisibility(view, visibility)
        nativeContentLoad.requested(view, visibility)
    }

    internal fun allowRightNativeBind(view: View): Boolean {
        val bindingRoot = rightBindingRecovery.bindingRoot() as? View
        val loadingRoot = nativeContentLoad.root() as? View
        return bindingRoot?.let { isDescendantOf(view, it) } == true ||
            loadingRoot?.let { isDescendantOf(view, it) } == true
    }

    internal fun installRightBindingFix(module: MainHook, loader: ClassLoader) {
        if (!isCnProfile()) return
        for (encoded in gNames.rightBindingMethods) runCatching {
            val parts = encoded.split('|')
            require(parts.size == 4)
            val kind = RightControlKind.valueOf(parts[0])
            val name = parts[1]
            val type = Class.forName(name, false, loader)
            val method = type.declaredMethods.single { it.name == parts[2] && it.returnType == Void.TYPE &&
                it.parameterTypes.singleOrNull()?.name == parts[3] }.apply { isAccessible = true }
            rightBindingKinds[type] = kind
            module.hook(method).setId("rightCaptionBind_${kind.name}_${name.hashCode()}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val view = chain.thisObject as? View ?: return@Hooker chain.proceed()
                    if (!isCnPlayerLayout() || rightBindingRecovery.bindingRoot() === view ||
                        Looper.myLooper() != Looper.getMainLooper()) return@Hooker chain.proceed()
                    val value = chain.getArg(0) ?: return@Hooker chain.proceed()
                    synchronized(gKnownRightControlViews) { gKnownRightControlViews[view] = kind }
                    val saved = synchronized(gSavedViewStates) { gSavedViewStates[view] }
                    val nativeVisibility = rightBindingRecovery.visibility(view) ?: saved?.visibility
                        ?: synchronized(gPauseForcedStates) { gPauseForcedStates[view]?.nativeVisibility } ?: view.visibility
                    try {
                        rightBindingRecovery.bind(view, method, value, nativeVisibility) {
                            internalViewMutation {
                                view.visibility = nativeVisibility
                                if (saved != null) view.alpha = saved.alpha
                            }
                            chain.proceed()
                        }
                    } finally {
                        if (gMasterOn && rightControlEnabled(kind)) {
                            rememberViewState(view, rightBindingRecovery.visibility(view) ?: nativeVisibility)
                            if (nativeContentLoad.root() === view) {
                                LogUtil.incr("commentCountBindingDeferredHide")
                            } else if (rightControlHidingActive()) {
                                if (!applyOpacity(view, opacityControlForRight(kind))) setModuleVisibility(view, View.GONE)
                            } else if (gRestoreControlsOnPause && gVideoPaused) {
                                forceOnePauseRestoreView(view)
                            } else restoreView(view)
                        }
                    }
                })
            type.declaredMethods.singleOrNull { it.name == "release" && it.parameterCount == 0 }?.let { release ->
                module.hook(release).setId("rightCaptionRelease_${kind.name}_${name.hashCode()}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        chain.thisObject?.let { rightBindingRecovery.forget(it) }
                        chain.proceed()
                    })
            }
        }.onFailure { LogUtil.error("右侧文字绑定未安装 | $encoded", it) }
    }

    internal fun installCommentCountLoading(module: MainHook, loader: ClassLoader) {
        runCatching {
            val api = "com.dragon.read.component.shortvideo.ssbiz.rightinteraction.comment.ui.a"
            val right = Class.forName(SHORT_SERIES_RIGHT_VIEW, false, loader)
            val types = right.declaredFields.map { it.type }.flatMap { parent ->
                runCatching { parent.declaredFields.map { it.type } }.getOrDefault(emptyList())
            }.distinct().filter { type -> type.declaredFields.any { it.type.name == api } &&
                type.declaredMethods.any { it.parameterCount == 0 && it.returnType.name == CommentTargetPolicy.DATA_CLASS } }
            val type = types.single()
            val method = type.declaredMethods.single { it.name == (if (gPkg == TargetNames.OVERSEA_PACKAGE) "o" else "p") &&
                it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE)) }
            val field = type.declaredFields.single { it.type.name == api }.apply { isAccessible = true }
            module.hook(method).setId("commentCountNativeLoad")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    if (!gMasterOn || !gRightCommentOn || Looper.myLooper() != Looper.getMainLooper()) return@Hooker chain.proceed()
                    val handle = field.get(chain.thisObject) ?: return@Hooker chain.proceed()
                    val view = handle.javaClass.getMethod("asView").apply { isAccessible = true }.invoke(handle) as? View
                        ?: return@Hooker chain.proceed()
                    if (nativeContentLoad.root() === view) return@Hooker chain.proceed()
                    val saved = synchronized(gSavedViewStates) { gSavedViewStates[view] }
                    val native = rightBindingRecovery.visibility(view) ?: saved?.visibility ?: return@Hooker chain.proceed()
                    if (native != View.VISIBLE || view.visibility == View.VISIBLE || saved == null) return@Hooker chain.proceed()
                    nativeContentLoad.run(view, native, {
                        internalViewMutation { view.visibility = native }
                        LogUtil.incr("commentCountHiddenLoadAllowed")
                        chain.proceed()
                    }, { visibility ->
                        rememberViewState(view, visibility)
                        if (visibility != View.VISIBLE) internalViewMutation { view.visibility = visibility }
                        else if (rightControlHidingActive() && gRightCommentOn) {
                            if (!applyOpacity(view, OpacityControl.COMMENT)) setModuleVisibility(view, View.GONE)
                        } else internalViewMutation { view.visibility = visibility }
                    })
                })
            LogUtil.info("评论数量原生加载保护已安装 | ${type.name}.${method.name} | 仅同步加载期间还原原生可见性")
        }.onFailure { LogUtil.error("评论数量原生加载保护安装失败", it) }
    }

    private fun restorePausedControlAncestors(view: View) {
        val holder = currentShortVideoHolder()?.first ?: return
        val root = shortVideoHolderRoot(holder) ?: return
        if (!isDescendantOf(view, root)) return
        var parent = view.parent as? View
        repeat(8) {
            val current = parent ?: return
            if (current === root || isNativeConditionalView(current) || isVideoRenderNode(current)) return
            forceOnePauseRestoreView(current)
            current.requestLayout()
            parent = current.parent as? View
        }
    }

    private fun restorePausedRightBindings(repair: Boolean = false) {
        if (!gUiActive || !gMasterOn || !gRestoreControlsOnPause || !gVideoPaused || !isCnPlayerLayout()) return
        val views = rightBindingRecovery.views().filterIsInstance<View>()
        var rebound = 0
        for (view in views) {
            val kind = rightBindingKinds[view.javaClass] ?: rightKindByClassName(view.javaClass) ?: continue
            if (!rightControlEnabled(kind) || !shouldShowPausedSeriesAction(view)) continue
            try {
                restorePausedControlAncestors(view)
                if (rightBindingRecovery.replay(view, pauseRecovery.revision, repair) { method, value ->
                    method.invoke(view, value)
                }) {
                    rebound++
                    LogUtil.incr("pauseRightNativeRebind")
                }
                forceOnePauseRestoreView(view)
                view.requestLayout()
                view.invalidate()
                (view.parent as? View)?.requestLayout()
            } catch (error: Throwable) {
                LogUtil.error("暂停右侧重新绑定失败 | class=${view.javaClass.name}", error)
            }
        }
        if (rebound > 0) LogUtil.info("暂停右侧原生数据已重绑 | count=$rebound | revision=${pauseRecovery.revision}")
    }

    private val gUiHiddenTargets = java.util.Collections.synchronizedMap(java.util.WeakHashMap<View, Int>())

    internal fun cachedUiVisibility(view: View): Int? {
        if (!gMasterOn || isVideoRenderNode(view)) return null
        if (isMainBottomNavContainer(view) || isNativeVideoFeedBottomMask(view)) return if (bottomTabsHidden()) View.GONE else null
        if (qualityNoticeBlockingEnabled() && isKnownQualityNoticeView(view)) return View.GONE
        if (gRestoreControlsOnPause && gVideoPaused) return null
        val right = synchronized(gKnownRightControlViews) { gKnownRightControlViews[view] }
        if (right != null) return if (rightControlEnabled(right)) View.GONE else null
        if (gKnownHomeTabViews.containsKey(view)) return if (gHomeTabsOn) View.INVISIBLE else null
        if (gKnownHomeMenuViews.containsKey(view)) return if (gHomeMenuOn) View.GONE else null
        if (gKnownHomeSearchViews.containsKey(view)) return if (gHomeSearchOn) View.GONE else null
        if (gKnownVideoInfoViews.containsKey(view)) return if (gVideoInfoOn) View.GONE else null
        if (gKnownDanmakuViews.containsKey(view)) return if (gDanmakuOn) View.GONE else null
        if (gKnownFullscreenWatchViews.containsKey(view)) return if (gFullscreenWatchHideOn) View.GONE else null
        if (gKnownRefreshAccessoryViews.containsKey(view)) return if (gRefreshOff) View.GONE else null
        if (gUiProgressTargets.containsKey(view)) return if (gProgressOff) View.GONE else null
        if (gPlayerOn && isCnSeriesTitleContainer(view)) rememberSeriesToolbar(view, 1)
        if (gKnownSeriesToolbars.containsKey(view) || isKnownSeriesBarAny(view)) {
            val hidden = if (gKnownSeriesToolbars[view] == 1) View.INVISIBLE else View.GONE
            return if (gPlayerOn) gUiHiddenTargets[view] ?: hidden else null
        }
        return if (gControlOn) gUiHiddenTargets[view] else null
    }

    internal fun setModuleVisibility(v: View, visibility: Int) {
        if (isVideoRenderNode(v)) return
        if ((isMainBottomNavContainer(v) || isNativeVideoFeedBottomMask(v)) && !bottomTabsHidden()) return
        if (BottomTabControls.contains(v)) {
            if (BottomTabControls.blocked(v)) internalViewMutation { v.visibility = View.GONE }
            return
        }
        if (visibility != View.VISIBLE && blockVideoRenderHide(v, "setModuleVisibility")) return
        val restoreInfo = gMasterOn && gRestoreControlsOnPause && gVideoPaused && gVideoInfoOn &&
            !isNativeConditionalView(v) && isVideoInfoBlock(v)
        val desired = if (restoreInfo) View.VISIBLE else visibility
        val control = opacityControlForView(v)
        if (desired != View.VISIBLE && control != null && applyOpacity(v, control)) return
        clearOpacity(v, control)
        if (desired != View.VISIBLE) gUiHiddenTargets[v] = desired
        else gUiHiddenTargets.remove(v)
        if (v.visibility != desired) internalViewMutation { v.visibility = desired }
    }

    internal fun blindView(v: View?) {
        if (v == null || !gMasterOn || !gControlOn || (gRestoreControlsOnPause && gVideoPaused) ||
            isVideoRenderNode(v) || BottomTabControls.contains(v) || isMainBottomNavContainer(v) ||
            isNativeVideoFeedBottomMask(v)) return
        try {
            val collapse = shouldCollapseControl(v)
            val desired = if (collapse) View.GONE else View.INVISIBLE
            if (applyOpacity(v, OpacityControl.BASIC)) return
            clearOpacity(v, OpacityControl.BASIC)
            gUiHiddenTargets[v] = desired
            rememberViewState(v)
            val changed = v.visibility != desired
            if (changed) setModuleVisibility(v, desired)
            if (collapse && changed) {
                v.requestLayout()
                (v.parent as? View)?.requestLayout()
                LogUtil.incr("collapseControl")
            }
            LogUtil.incr("blindOK")
        } catch (_: Exception) {}
    }

    internal fun recordInterceptedRightHide(view: View, hidden: Int) {
        if (hidden == View.GONE && gKnownRightControlViews.containsKey(view)) gUiHiddenTargets[view] = hidden
    }

    internal fun shouldShowPausedSeriesAction(view: View): Boolean {
        if (!gMasterOn || !gRestoreControlsOnPause || !gVideoPaused || !isCnPlayerLayout() ||
            Looper.myLooper() != Looper.getMainLooper() || !isInsideCurrentActivityDecor(view)) return false
        if (isNativeConditionalView(view)) return false
        val kind = gKnownRightControlViews[view] ?: rightBindingKinds[view.javaClass]
            ?: rightKindByClassName(view.javaClass) ?: return false
        if (kind == RightControlKind.AUTHOR || kind == RightControlKind.RELATED || !rightControlEnabled(kind)) return false
        if (rightBindingRecovery.visibility(view)?.let { it != View.VISIBLE } == true) return false
        val tracked = rightBindingRecovery.visibility(view) == View.VISIBLE || gUiHiddenTargets.containsKey(view) ||
            synchronized(gSavedViewStates) { gSavedViewStates.containsKey(view) } ||
            synchronized(gPauseForcedStates) { gPauseForcedStates.containsKey(view) }
        if (!tracked) return false
        fun visiblePage(page: View): Boolean {
            if (page.width <= 0 || page.height <= 0) return false
            val rect = Rect()
            return page.getGlobalVisibleRect(rect) && rect.width().toLong() * rect.height() * 2L >
                page.width.toLong() * page.height
        }
        var page: View? = view
        while (page != null) {
            val parent = page.parent as? View ?: break
            if ((parent.parent as? View)?.javaClass?.name == "androidx.viewpager2.widget.ViewPager2") {
                return visiblePage(page)
            }
            page = parent
        }
        return shortVideoHolderSnapshot().any { (holder, _) ->
            val root = shortVideoHolderRoot(holder)
            root != null && isDescendantOf(view, root) && visiblePage(root)
        }
    }

    internal fun keepPauseRestored(view: View): Boolean {
        if (!gUiActive || !gMasterOn || !gRestoreControlsOnPause || !gVideoPaused ||
            Looper.myLooper() != Looper.getMainLooper() || !isInsideCurrentActivityDecor(view)) return false
        if (qualityNoticeBlockingEnabled() && isKnownQualityNoticeView(view)) return false
        val control = opacityControlForView(view) ?: return false
        if (!opacityHideEnabled(control) || preserveHostVisibility(control, view)) return false
        if (gKnownRightControlViews.containsKey(view)) return shouldShowPausedSeriesAction(view)
        val visibility = gSavedViewStates[view]?.visibility ?: gPauseForcedStates[view]?.nativeVisibility
        if (visibility != View.VISIBLE) return false
        var page: View? = view
        while (page != null) {
            val parent = page.parent as? View ?: break
            if ((parent.parent as? View)?.javaClass?.name == "androidx.viewpager2.widget.ViewPager2") {
                val rect = Rect()
                return page.getGlobalVisibleRect(rect) && rect.width().toLong() * rect.height() * 2L >
                    page.width.toLong() * page.height
            }
            page = parent
        }
        return true
    }

    internal fun restoreView(v: View?) {
        if (v == null || isVideoRenderNode(v) || BottomTabControls.contains(v)) return
        if (bottomTabsHidden() && (isMainBottomNavContainer(v) || isNativeVideoFeedBottomMask(v))) return
        if (keepPauseRestored(v) || shouldShowPausedSeriesAction(v)) {
            forceOnePauseRestoreView(v)
            return
        }
        if (qualityNoticeBlockingEnabled() && isKnownQualityNoticeView(v)) return
        val saved = synchronized(gSavedViewStates) { gSavedViewStates.remove(v) }
        val paused = synchronized(gPauseForcedStates) { gPauseForcedStates.remove(v) }
        gUiHiddenTargets.remove(v)
        val visibility = saved?.visibility ?: paused?.nativeVisibility ?: return
        val alpha = saved?.alpha ?: paused?.nativeAlpha ?: return
        try {
            internalViewMutation {
                v.alpha = alpha
                v.visibility = visibility
            }
        } catch (_: Exception) {}
        try { v.requestLayout() } catch (_: Exception) {}
        try { (v.parent as? View)?.requestLayout() } catch (_: Exception) {}
    }

    internal fun restoreAllSavedViewsForPause() {
        val views = synchronized(gSavedViewStates) { gSavedViewStates.keys.toList() }
            .filter { it.isAttachedToWindow && isInsideCurrentActivityDecor(it) }
        for (view in views) forceOnePauseRestoreView(view)
        if (views.isNotEmpty()) LogUtil.info("暂停按记录恢复模块控件: ${views.size}")
    }

    internal fun restoreAllSavedViews() {
        restorePauseForcedViews(restoreHidden = false)
        restoreFeedViewportBottomMargins(clear = true)
        restoreBottomLayoutReclaim()
        gUiHiddenTargets.clear()
        val entries = synchronized(gSavedViewStates) {
            val copy = gSavedViewStates.entries.map { Pair(it.key, SavedViewState(it.value.visibility, it.value.alpha)) }
            gSavedViewStates.clear()
            copy
        }
        for ((v, state) in entries) {
            if (isVideoRenderNode(v)) continue
            if (qualityNoticeBlockingEnabled() && isKnownQualityNoticeView(v)) {
                setModuleVisibility(v, View.GONE)
                continue
            }
            if (bottomTabsHidden() && (isMainBottomNavContainer(v) || isNativeVideoFeedBottomMask(v))) {
                rememberViewState(v, state.visibility)
                setModuleVisibility(v, View.GONE)
                continue
            }

            if (gMasterOn && gFullscreenWatchHideOn &&
                synchronized(gKnownFullscreenWatchViews) { gKnownFullscreenWatchViews.containsKey(v) } &&
                !(gRestoreControlsOnPause && gVideoPaused)) {
                rememberViewState(v, state.visibility)
                if (!applyOpacity(v, OpacityControl.FULLSCREEN_WATCH)) setModuleVisibility(v, View.GONE)
                continue
            }
            if (gMasterOn && gPlayerOn && !(gRestoreControlsOnPause && gVideoPaused) &&
                !opacityEnabled(OpacityControl.PLAYER) && isKnownSeriesBarAny(v)) {
                rememberViewState(v, state.visibility)
                setModuleVisibility(v, View.GONE)
                continue
            }
            try {
                internalViewMutation {
                    v.alpha = state.alpha
                    v.visibility = state.visibility
                }
                v.requestLayout()
                (v.parent as? View)?.requestLayout()
            } catch (_: Throwable) {}
        }
        val masks = synchronized(gForcedShortMaskVisibility) {
            gForcedShortMaskVisibility.entries.map { it.key to it.value }.also { gForcedShortMaskVisibility.clear() }
        }
        for ((view, visibility) in masks) if (!isVideoRenderNode(view)) internalViewMutation { view.visibility = visibility }
        synchronized(gCleanMaskViews) { gCleanMaskViews.clear() }
        if (entries.isNotEmpty()) LogUtil.info("restore saved views: ${entries.size}")
    }

    internal fun forceRestoreBottomChrome(reason: String = "toggle") {
        forceRestoreBottomNavTree()
        updateHomeTabReserves(findNativeMainBottomFrame(gCurrentActivity))
        val masks = synchronized(gKnownBottomBackdropViews) { gKnownBottomBackdropViews.keys.toList() }
        for (view in masks) {
            if (gMasterOn && gRestoreControlsOnPause && gVideoPaused) forceOnePauseRestoreView(view)
            else restoreView(view)
        }
        restoreFeedViewportBottomMargins(clear = true)
        restoreBottomLayoutReclaim()
        LogUtil.info("底部布局按原生状态恢复 | reason=$reason")
    }

    internal fun forceRestoreBottomNavTree() {
        val known = synchronized(gKnownMainBottomNavViews) { gKnownMainBottomNavViews.keys.toList() }
        val targets = LinkedHashSet<View>()
        for (view in known) {
            if (isMainBottomNavContainer(view)) targets.add(view)
            else synchronized(gKnownMainBottomNavViews) { gKnownMainBottomNavViews.remove(view) }
        }
        findNativeMainBottomFrame(gCurrentActivity)?.let { targets.add(it) }
        for (view in targets) {
            if (gMasterOn && gRestoreControlsOnPause && gVideoPaused) forceOnePauseRestoreView(view)
            else restoreView(view)
        }
    }

    internal fun forceOnePauseRestoreView(v: View?) {
        if (v == null || v is android.view.ViewStub || HomeChannelControls.contains(v) || BottomTabControls.contains(v) || isVideoRenderNode(v)) return
        if (qualityNoticeBlockingEnabled() && isKnownQualityNoticeView(v)) return
        val saved = synchronized(gSavedViewStates) { gSavedViewStates[v] }
        val maskVisibility = synchronized(gForcedShortMaskVisibility) { gForcedShortMaskVisibility[v] }
        val paused = synchronized(gPauseForcedStates) { gPauseForcedStates[v] }
        val nativeVisibility = saved?.visibility ?: paused?.nativeVisibility ?: maskVisibility ?: return
        val visibility = PauseRestorePolicy.targetVisibility(saved?.visibility, paused?.nativeVisibility,
            maskVisibility, shouldShowPausedSeriesAction(v)) ?: return
        val alpha = saved?.alpha ?: paused?.nativeAlpha ?: v.alpha
        if (v.visibility == visibility && v.alpha == alpha) return
        try {
            synchronized(gPauseForcedStates) {
                if (!gPauseForcedStates.containsKey(v)) {
                    gPauseForcedStates[v] = PauseForcedState(
                        v.visibility, v.alpha, v.translationX, PauseTopInsets.nativeTranslationY(v), nativeVisibility, alpha,
                    )
                }
            }
            internalViewMutation {
                v.visibility = visibility
                v.alpha = alpha
            }
            v.requestLayout()
        } catch (_: Throwable) {}
    }

    internal fun scanTreePauseRestore(v: View?) {
        if (v == null) return
        try {
            if (v.id > 0 && gPauseRestoreIdSet.contains(v.id)) {
                forceOnePauseRestoreView(v)
            }
        } catch (_: Throwable) {}
        if (v is ViewGroup) for (i in 0 until v.childCount) scanTreePauseRestore(v.getChildAt(i))
    }

    internal fun forcePauseEpisodeSelector(root: View?) {
        if (root == null || (isOversea74332() && isOverseaHomeCatalog(root))) return
        if (isOverseaEpisodeStrip(root)) {
            forceOnePauseRestoreView(root)
            return
        }
        if (root is TextView) {
            val text = try { root.text?.toString()?.trim().orEmpty() } catch (_: Throwable) { "" }
            val hit = text.contains("选集") || text.equals("Episodes", true) || text.startsWith("Episode", true)
            if (hit) {
                forceOnePauseRestoreView(root)

                var node: View? = root.parent as? View
                var depth = 0
                var candidate: View? = null
                while (node != null && depth++ < 4) {
                    if (node is ViewGroup && node.width > 0 && node.height > 0) {
                        val density = try { node.resources.displayMetrics.density.coerceAtLeast(0.1f) } catch (_: Throwable) { 1f }
                        val h = node.height / density
                        if (h in 30f..64f) { candidate = node; break }
                    }
                    node = node.parent as? View
                }
                if (candidate != null) {
                    forceOnePauseRestoreView(candidate)
                    rememberSeriesToolbar(candidate, 2)
                }
            }
        }
        if (root is ViewGroup) for (i in 0 until root.childCount) forcePauseEpisodeSelector(root.getChildAt(i))
    }

    private fun isPauseOverlayView(v: View): Boolean {
        val name = try { v.javaClass.name.lowercase(java.util.Locale.ROOT) } catch (_: Throwable) { "" }
        return name.contains("mask") || name.contains("cover") || name.contains("shade") ||
            name.contains("backdrop") || name.contains("advert") || name.contains(".ad.") ||
            name.contains("blacklayer") || name.contains("videocontainer") || name.contains("surfacecontainer")
    }

    private fun forcePauseShowOne(current: View) {
        if (isVideoRenderNode(current) || isModulePanelView(current) || !current.isAttachedToWindow) return
        if (isPauseOverlayView(current) || qualityNoticeBlockingEnabled() && isKnownQualityNoticeView(current)) return
        val visibility = current.visibility
        val alpha = current.alpha
        forceOnePauseRestoreView(current)
        if (current.visibility != visibility || current.alpha != alpha) {
            LogUtil.incr("pauseRecordedRestore")
            LogUtil.info("暂停按原生记录还原 | id=${viewEntryName(current)} | class=${current.javaClass.name} | from=$visibility/$alpha | to=${current.visibility}/${current.alpha}")
        }
    }

    internal fun forcePauseShowView(v: View?, maxUp: Int = 0) {
        if (v == null || v is android.view.ViewStub) return
        if (!gMasterOn || !gRestoreControlsOnPause || !gVideoPaused) return
        if (Looper.myLooper() != Looper.getMainLooper() || !isInsideCurrentActivityDecor(v)) return
        val holderRoot = currentShortVideoHolder()?.first?.let(::shortVideoHolderRoot)
        val decor = try { gCurrentActivity?.window?.decorView } catch (_: Throwable) { null }
        var node: View? = v
        var depth = 0
        while (node != null && depth <= maxUp) {
            val current = node
            if (current === decor) break
            forcePauseShowOne(current)
            if (holderRoot != null && current === holderRoot) break
            node = current.parent as? View
            depth++
        }
    }

    @Volatile private var gLastPauseChainLogAt = 0L

    internal fun logPauseRightChain(agency: Any) {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - gLastPauseChainLogAt < 800L) return
        gLastPauseChainLogAt = now
        val root = rightViewAgencyRoot(agency)
        if (root == null) {
            LogUtil.info("暂停右侧链 | root=null | agency=${agency.javaClass.name}")
            return
        }
        if (!isInsideCurrentActivityDecor(root)) {
            LogUtil.info("暂停右侧链 | root 不在当前窗口 | w=${root.width} h=${root.height} shown=${root.isShown} attached=${root.isAttachedToWindow}")
            return
        }
        val chain = StringBuilder()
        var node: View? = root
        var depth = 0
        while (node != null && depth++ < 10) {
            val current = node
            chain.append(" <- ").append(viewEntryName(current)).append(':').append(current.javaClass.simpleName)
                .append('(').append(current.visibility).append('/').append(current.alpha)
                .append('/').append(current.width).append('x').append(current.height).append(')')
            if (current === gCurrentActivity?.window?.decorView) break
            node = current.parent as? View
        }
        LogUtil.info("暂停右侧链 |$chain")
    }

    internal fun forcePauseRightAgencyTree(agency: Any) {
        val rightRoot = rightViewAgencyRoot(agency) ?: return
        if (!isInsideCurrentActivityDecor(rightRoot)) return
        logPauseRightChain(agency)
        forceOnePauseRestoreView(rightRoot)
        scanTreePauseRestore(rightRoot)
        forcePauseShowView(rightRoot, 1)
    }

    internal fun startPauseWatchdog() {
        LogUtil.info("事件驱动界面模式已启用：无常驻布局扫描与暂停恢复轮询")
    }

    internal fun restorePausedVideoInfoView(view: View) {
        if (!gMasterOn || !gRestoreControlsOnPause || !gVideoPaused || !gVideoInfoOn) return
        synchronized(gKnownVideoInfoViews) { gKnownVideoInfoViews[view] = true }
        val visibility = view.visibility
        val alpha = view.alpha
        forcePauseShowView(view, 2)
        forceOnePauseRestoreView(view)
        if (view.visibility != visibility || view.alpha != alpha) {
            view.requestLayout()
            view.invalidate()
            (view.parent as? View)?.requestLayout()
            LogUtil.incr("pauseVideoInfoRestored")
            LogUtil.info("暂停恢复作品信息 | id=${viewEntryName(view)}")
        }
    }

    internal fun restorePausedVideoInfo() {
        if (!gMasterOn || !gRestoreControlsOnPause || !gVideoPaused || !gVideoInfoOn) return
        fun walk(view: View) {
            if (isVideoInfoBlock(view)) {
                val tracked = synchronized(gKnownVideoInfoViews) { gKnownVideoInfoViews.containsKey(view) } ||
                    synchronized(gSavedViewStates) { gSavedViewStates.containsKey(view) }
                if (tracked) restorePausedVideoInfoView(view)
                return
            }
            if (view is ViewGroup) for (index in 0 until view.childCount) walk(view.getChildAt(index))
        }
        gCurrentActivity?.window?.decorView?.let { walk(it) }
    }

    internal var cnQualityPanelOwner: java.lang.ref.WeakReference<Activity>? = null

    internal fun restoreCnQualityTitle(act: Activity?) {
        if (!isCnPlayerLayout() || act == null || cnQualityPanelOwner?.get() !== act || act !== gCurrentActivity ||
            !gMasterOn || !gPlayerOn || !gRestoreControlsOnPause || !gVideoPaused || !act.hasWindowFocus() ||
            act.isFinishing || act.isDestroyed || act.isInPictureInPictureMode || isCommentLayoutFrozen()) return
        val id = act.resources.getIdentifier("j4t", "id", gPkg)
        val title = if (id != 0) act.findViewById<View>(id) as? FrameLayout else null
        if (title == null || viewEntryName(title.parent as? View) != "root_view" ||
            (0 until title.childCount).none { title.getChildAt(it).javaClass.name == "wd5.b" } ||
            (title.parent as? View)?.isShown != true || title.visibility == View.VISIBLE && title.alpha == 1f) return
        val saved = gSavedViewStates[title]
        synchronized(gPauseForcedStates) {
            if (!gPauseForcedStates.containsKey(title)) gPauseForcedStates[title] = PauseForcedState(
                title.visibility, title.alpha, title.translationX, PauseTopInsets.nativeTranslationY(title),
                saved?.visibility ?: title.visibility, saved?.alpha ?: title.alpha)
        }
        title.animate().cancel()
        internalViewMutation { title.visibility = View.VISIBLE; title.alpha = 1f }
    }

    @Volatile private var gPauseRestoreStamp = 0L

    internal fun forcePauseRestoreControls(force: Boolean = false) {
        if (!gMasterOn || !gRestoreControlsOnPause || !gVideoPaused) return
        val stampNow = android.os.SystemClock.uptimeMillis()
        if (!force && stampNow - gPauseRestoreStamp < 700L) return
        gPauseRestoreStamp = stampNow
        restorePausedVideoInfo()
        refreshRightControlVisibility()

        val knownRightViews = synchronized(gKnownRightControlViews) { gKnownRightControlViews.keys.toList() }
        for (view in knownRightViews) {
            if (rightBindingRecovery.visibility(view)?.let { it != View.VISIBLE } == true) continue
            if (isInsideCurrentActivityDecor(view)) forcePauseShowView(view, 0)
        }
        val knownRightRoots = synchronized(gKnownRightRoots) { gKnownRightRoots.keys.toList() }
        for (root in knownRightRoots) {
            if (isInsideCurrentActivityDecor(root)) forcePauseShowView(root, 1)
        }

        if (gPlayerOn) {
            for ((toolbar, _) in knownSeriesToolbarSnapshot()) {
                if (isInsideCurrentActivityDecor(toolbar)) forceOnePauseRestoreView(toolbar)
            }
            val decor = try { gCurrentActivity?.window?.decorView } catch (_: Throwable) { null }
            forcePauseEpisodeSelector(decor)
        }

        if (gControlOn || gBottomTabsOn || anyRightControlEnabled()) {
            for (root in collectAllWindows()) scanTreePauseRestore(root)

            for (agency in rightViewAgencySnapshot()) {
                try {
                    forcePauseRightAgencyTree(agency)
                } catch (_: Throwable) {}
            }
        }
        restoreCnQualityTitle(gCurrentActivity)
        for (root in knownRightRoots) {
            if (isInsideCurrentActivityDecor(root)) forcePauseShowView(root, 1)
        }
        restorePausedRightBindings(repair = force)
        HomeChannelControls.refresh()
        BottomTabControls.refresh()
    }

    internal fun restorePauseForcedViews(
        restoreHidden: Boolean = gMasterOn && gRestoreControlsOnPause && !gVideoPaused,
    ) {
        val entries = synchronized(gPauseForcedStates) {
            val copy = gPauseForcedStates.entries.map { Pair(it.key, it.value) }
            gPauseForcedStates.clear()
            copy
        }
        for ((v, state) in entries) {
            if (isVideoRenderNode(v)) continue
            try {
                val saved = synchronized(gSavedViewStates) { gSavedViewStates[v] }
                if (!restoreHidden) gUiHiddenTargets.remove(v)
                internalViewMutation {
                    val rehide = restoreHidden && (!isMainBottomNavContainer(v) ||
                        isInsideCurrentActivityDecor(v) && bottomTabsHidden())
                    v.visibility = if (rehide) state.visibility else saved?.visibility ?: state.nativeVisibility
                    v.alpha = if (rehide) state.alpha else saved?.alpha ?: state.nativeAlpha
                    v.translationX = state.translationX
                    v.translationY = state.translationY
                }
                v.requestLayout()
            } catch (_: Throwable) {}
        }
        if (entries.isNotEmpty()) LogUtil.info("暂停临时状态处理 | count=${entries.size} | restoreHidden=$restoreHidden")
    }

    internal fun isRedGuoAd(v: View?): Boolean {
        if (v == null) return false
        try { if (v is TextView && (v.text?.toString() ?: "").contains("红果")) return true } catch (_: Exception) {}
        if (v is ViewGroup) for (i in 0 until v.childCount) if (isRedGuoAd(v.getChildAt(i))) return true
        return false
    }
    internal fun scanTreeQuick(v: View?) {
        if (v == null || !gMasterOn || !gControlOn || (gRestoreControlsOnPause && gVideoPaused)) return
        LogUtil.incr("scanTree")
        if (isAdaptedHomePager(v)) syncHomeTabReserve(v) else syncHomeControlLayer(v)

        if (isRightContainer(v)) { applyRightControlRoot(v); return }

        if (isMainBottomNavContainer(v) || isNativeVideoFeedBottomMask(v)) { scanTreeBottomTabs(v); return }
        if (isWatchBottomReserveView(v)) { collapseWatchBottomReserve(v); return }
        if (isHomeBottomBackdropMarker(v)) { collapseHomeBottomBackdrop(v); return }
        if (isKnownBottomBackdrop(v)) { blindView(v); return }

        if (isMainBottomNavContainer(v)) { blindView(v); return }
        if (quickMatch(v)) { blindView(v); return }
        if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeQuick(v.getChildAt(i))
        syncCnSeriesBottomReserve(v)
    }
    internal fun forceShowAllWindowViews() {
        val targets = LinkedHashSet<View>()
        synchronized(gSavedViewStates) { targets.addAll(gSavedViewStates.keys) }
        synchronized(gForcedShortMaskVisibility) { targets.addAll(gForcedShortMaskVisibility.keys) }
        for (view in targets) forceOnePauseRestoreView(view)
    }

    internal fun restoreAllControls(force: Boolean = false) {
        mainHandler.post {
            if (!gMasterOn || !gRestoreControlsOnPause || !gVideoPaused || !gUiActive) return@post
            val now = android.os.SystemClock.uptimeMillis()

            if (!force && now - gLastHeavyRestoreAt < 800L) return@post
            gLastHeavyRestoreAt = now
            if (gVideoPaused) {
                restoreAllSavedViewsForPause()
                forceShowAllWindowViews()
            } else restoreAllSavedViews()
            restoreRefreshAccessories()
            restoreFeedViewportBottomMargins(clear = false)
            restoreBottomLayoutReclaim()
            restoreShortVideoNativeControls()
            val roots = collectAllWindows()
            for (root in roots) {
                scanTreeRestore(root)
                scanTreePlayerRestore(root)
                scanTreeProgressRestore(root)
            }
            forceRestoreBottomChrome("pause-all-controls")
            forceRestoreBottomNavTree()
            if (gRestoreControlsOnPause && gVideoPaused) {
                forcePauseRestoreControls()
            }
            LogUtil.info("暂停恢复全部模块隐藏控件完成")
        }
    }

    internal val holderPlayers = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Any, java.lang.ref.WeakReference<Any>>())

    internal fun registerShortVideoHolder(holder: Any?, playbackState: Int? = null, player: Any? = null) {
        if (holder == null) return
        if (player != null && player !is Number && player !is Boolean && player !is String) {
            holderPlayers[holder] = java.lang.ref.WeakReference(player)
        }
        val now = android.os.SystemClock.uptimeMillis()
        synchronized(gShortVideoHolders) {
            gShortVideoHolders.removeAll { it.ref.get() == null }
            val old = gShortVideoHolders.firstOrNull { it.ref.get() === holder }
            if (old != null) {
                gShortVideoHolders.remove(old)
                if (playbackState != null) old.playbackState = playbackState
                old.updatedAt = now
                gShortVideoHolders.add(old)
            } else {
                gShortVideoHolders.add(
                    ShortVideoHolderState(
                        java.lang.ref.WeakReference(holder),
                        playbackState ?: 0,
                        now,
                    )
                )
            }
        }
        StartupPlaybackBlock.schedule()
        PreplayOverlayRecovery.schedule()
    }

    internal fun shortVideoHolderSnapshot(): List<Pair<Any, Int>> = synchronized(gShortVideoHolders) {
        val result = mutableListOf<Pair<Any, Int>>()
        val iterator = gShortVideoHolders.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            val holder = item.ref.get()
            if (holder == null) iterator.remove() else result.add(Pair(holder, item.playbackState))
        }
        result
    }

    internal fun findFieldValue(instance: Any, fieldName: String): Any? {
        var clazz: Class<*>? = instance.javaClass
        while (clazz != null) {
            try {
                return clazz.getDeclaredField(fieldName).apply { isAccessible = true }.get(instance)
            } catch (_: Throwable) {}
            clazz = clazz.superclass
        }
        return null
    }

    internal fun registerRightViewAgency(agency: Any?) {
        if (agency == null) return
        synchronized(gRightViewAgencies) {
            val it = gRightViewAgencies.iterator()
            while (it.hasNext()) {
                val current = it.next().get()
                if (current == null || current === agency) it.remove()
            }
            gRightViewAgencies.add(java.lang.ref.WeakReference(agency))
        }
        val root = rightViewAgencyRoot(agency)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (root != null) {
                applyRightControlRoot(root)
                guardUiFirstDraw(root)
            }
        } else enqueueUiRoot(root)
    }

    internal fun rememberRightViewAgency(agency: Any?) {
        if (agency == null) return
        val added = synchronized(gRightViewAgencies) {
            if (gRightViewAgencies.any { it.get() === agency }) return
            gRightViewAgencies.removeAll { it.get() == null }
            gRightViewAgencies.add(java.lang.ref.WeakReference(agency))
            true
        }
        if (added) LogUtil.info("评论 Agency 实例捕获 | class=${agency.javaClass.name}")
    }

    internal fun rightViewAgencySnapshot(): List<Any> = synchronized(gRightViewAgencies) {
        val result = mutableListOf<Any>()
        val it = gRightViewAgencies.iterator()
        while (it.hasNext()) {
            val agency = it.next().get()
            if (agency == null) it.remove() else result.add(agency)
        }
        result
    }

    internal fun rightViewAgencyRoot(agency: Any): View? = runCatching {
        val configured = gNames.rightContainerField.takeIf { it.isNotBlank() } ?: return@runCatching null
        val component = findFieldValue(agency, configured) ?: return@runCatching null
        nativeRightViewRoot(component)
    }.getOrNull()

    internal fun isRightViewAgencyVisible(agency: Any): Boolean {
        val rightView = rightViewAgencyRoot(agency) ?: return false
        return try {
            rightView.windowToken != null && rightView.width > 0 && rightView.height > 0
        } catch (_: Throwable) { false }
    }

    internal fun isAgencyInCurrentActivityWindow(agency: Any): Boolean {
        val rightView = rightViewAgencyRoot(agency) ?: return false
        val currentToken = try { gCurrentActivity?.window?.decorView?.windowToken } catch (_: Throwable) { null }

        return try {
            if (currentToken == null) {
                rightView.windowToken != null && rightView.isAttachedToWindow
            } else {
                rightView.windowToken === currentToken && rightView.isAttachedToWindow
            }
        } catch (_: Throwable) { false }
    }

    internal fun invokeShowCommentDialog(target: Any, methodName: String, eventName: String = "show_comment_dialog"): Boolean {
        var clazz: Class<*>? = target.javaClass
        var method: java.lang.reflect.Method? = null
        while (clazz != null && method == null) {
            method = try {
                clazz.getDeclaredMethod(methodName, android.os.Bundle::class.java, String::class.java).apply { isAccessible = true }
            } catch (_: Throwable) { null }
            clazz = clazz.superclass
        }
        if (method == null) return false
        method.invoke(target, android.os.Bundle(), eventName)
        return true
    }

    private fun rightControlKindOf(view: View): RightControlKind? {
        synchronized(gKnownRightControlViews) { gKnownRightControlViews[view] }?.let { return it }
        return runCatching { rightKindByKnownId(view) }.getOrNull()
    }

    private fun isCommentControlView(view: View): Boolean {
        var owner: Class<*>? = view.javaClass
        var depth = 0
        while (owner != null && depth++ < 8) {
            if (owner.name == "cg5.n") return true
            if (owner.interfaces.any { it.name == "cg5.t" }) return true
            owner = runCatching { owner!!.superclass }.getOrNull()
        }
        return false
    }

    private fun performNativeCommentControlClick(root: View, isCurrent: () -> Boolean): Boolean {
        val candidates = LinkedHashSet<View>()
        fun collect(view: View, depth: Int) {
            if (depth > 16) return
            if (rightControlKindOf(view) == RightControlKind.COMMENT || isCommentControlView(view)) {
                candidates.add(view)
                return
            }
            if (view is ViewGroup) for (index in 0 until view.childCount) collect(view.getChildAt(index), depth + 1)
        }
        collect(root, 0)
        for (view in candidates) {
            if (!isCurrent()) return false
            if (!view.isAttachedToWindow || !isInsideCurrentActivityDecor(view) || !isDescendantOf(view, root)) continue
            if (!view.isClickable && !view.hasOnClickListeners()) continue
            try {
                val clicked = view.performClick()
                LogUtil.info("双击评论当前页控件点击 | class=${view.javaClass.name} | clicked=$clicked")
                if (clicked) return true
            } catch (error: Throwable) {
                LogUtil.warn("双击评论当前页点击失败: ${error.javaClass.simpleName}: ${error.message}")
                return false
            }
        }
        return false
    }

    internal fun syncCommentDialogState(helper: Any) {
        val dialog = findFieldValue(helper, "commentDialog") as? android.app.Dialog
        if (dialog?.isShowing == true) {
            gActiveCommentDialog = java.lang.ref.WeakReference(dialog)
            if (!gCommentDialogShowing) markCommentDialogActive(true)
        } else if (gCommentDialogShowing && gActiveCommentDialog?.get()?.isShowing != true) {
            gActiveCommentDialog = null
            markCommentDialogActive(false)
        }
    }

    internal fun refreshCommentDialogState() {
        if (!gCommentDialogShowing) return
        val dialog = gActiveCommentDialog?.get()
        if (dialog?.isShowing != true) {
            gActiveCommentDialog = null
            markCommentDialogActive(false)
        }
    }

    private fun findAgencyInObjectGraph(source: Any?, targetClassName: String, maxDepth: Int = 5): Any? {
        if (source == null || targetClassName.isBlank()) return null
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
        fun walk(value: Any?, depth: Int): Any? {
            if (value == null || depth > maxDepth || value is String || value is Number || value is Boolean || value is Enum<*>) return null
            if (!seen.add(value)) return null
            if (value.javaClass.name == targetClassName) return value
            var owner: Class<*>? = value.javaClass
            var ownerDepth = 0
            while (owner != null && owner != Any::class.java && ownerDepth++ < 8) {
                val fields = runCatching { owner.declaredFields.toList() }.getOrDefault(emptyList())
                for (field in fields) {
                    if (java.lang.reflect.Modifier.isStatic(field.modifiers) || field.type.isPrimitive) continue
                    if (field.type.name.startsWith("android.") || field.type.name.startsWith("java.") ||
                        field.type.name.startsWith("kotlin.") || field.type.name.startsWith("androidx.")) continue
                    val child = runCatching {
                        field.isAccessible = true
                        field.get(value)
                    }.getOrNull() ?: continue
                    val found = walk(child, depth + 1)
                    if (found != null) return found
                }
                owner = runCatching { owner!!.superclass }.getOrNull()
            }
            return null
        }
        return walk(source, 0)
    }

    internal fun currentCommentHolder(): Any? {
        val pages = shortVideoHolderSnapshot().mapNotNull { (holder, _) ->
            val root = shortVideoHolderRoot(holder) ?: return@mapNotNull null
            val rect = Rect()
            if (!root.isAttachedToWindow || !root.isShown || !isInsideCurrentActivityDecor(root) ||
                root.width <= 0 || root.height <= 0 || !root.getGlobalVisibleRect(rect)) return@mapNotNull null
            CommentPage(holder, rect.width().toLong() * rect.height(), root.width.toLong() * root.height)
        }
        return CommentTargetPolicy.currentPage(pages)
    }

    internal fun commentVideoIdentity(holder: Any): CommentVideoIdentity? {
        val data = gNames.fullscreenDataField.takeIf { it.isNotBlank() }?.let { findFieldValue(holder, it) }
        return CommentTargetPolicy.identity(data) ?: CommentTargetPolicy.boundIdentity(holder)
    }

    private fun commentAgencyMatches(agency: Any, holderRoot: View, expected: CommentVideoIdentity): Boolean {
        val root = rightViewAgencyRoot(agency) ?: return false
        if (!root.isAttachedToWindow || !isInsideCurrentActivityDecor(root) || !isDescendantOf(root, holderRoot)) return false
        val component = findFieldValue(agency, gNames.rightContainerField) ?: return false
        return CommentTargetPolicy.validTarget(expected, CommentTargetPolicy.boundIdentity(agency),
            CommentTargetPolicy.boundIdentity(component))
    }

    internal fun isRightControlTouch(event: MotionEvent): Boolean {
        val activity = gCurrentActivity ?: return false
        val rect = Rect()
        val offset = IntArray(2)
        activity.window.decorView.rootView.getLocationOnScreen(offset)
        fun hit(view: View): Boolean {
            if (!isInsideCurrentActivityDecor(view) || !view.isShown || view.width <= 0 || view.height <= 0) return false
            if (!view.getGlobalVisibleRect(rect)) return false
            rect.offset(offset[0], offset[1])
            return rect.contains(event.rawX.toInt(), event.rawY.toInt())
        }
        val controls = synchronized(gKnownRightControlViews) { gKnownRightControlViews.keys.toList() }
        if (controls.any { it.alpha > 0f && hit(it) }) return true
        fun hitRightAction(view: View, root: View): Boolean {
            var child = view
            while (child !== root) {
                if ((child.isClickable || child.hasOnClickListeners()) && hit(child)) return true
                child = child.parent as? View ?: break
            }
            return false
        }
        fun walk(view: View, rightRoot: View?, depth: Int): Boolean {
            if (depth > 32 || !view.isShown || view.alpha <= 0f) return false
            val root = rightRoot ?: view.takeIf(::isRightContainer)
            val hitView = hit(view)
            if (root != null && rightKindForView(view) != null && (hitView || hitRightAction(view, root))) return true
            if (!hitView) return false
            if (isSeriesCornerSlot(view)) return true
            if (view is ViewGroup) {
                for (index in view.childCount - 1 downTo 0) {
                    if (walk(view.getChildAt(index), root, depth + 1)) return true
                }
            }
            return root != null && view !== root && view !is ViewGroup && (view.isClickable || view.hasOnClickListeners())
        }
        return walk(activity.window.decorView, null, 0)
    }

    private var gPlaybackControlTouchOwner: java.lang.ref.WeakReference<Activity>? = null
    private val gPlaybackControlTouches = LinkedHashMap<Long, Boolean>()

    internal fun playbackControlGuardEnabled(): Boolean = gMasterOn &&
        (gControlOn || gPlayerOn || gVideoInfoOn || anyRightControlEnabled() || gDoubleTapCommentOn || gRestoreControlsOnPause)

    internal fun recordPlaybackControlTouch(activity: Activity, event: MotionEvent) {
        if (!playbackControlGuardEnabled() || event.actionMasked != MotionEvent.ACTION_DOWN) return
        if (gPlaybackControlTouchOwner?.get() !== activity) {
            gPlaybackControlTouchOwner = java.lang.ref.WeakReference(activity)
            gPlaybackControlTouches.clear()
        }
        if (event.downTime in gPlaybackControlTouches) return
        val rightControl = isRightControlTouch(event)
        gPlaybackControlTouches[event.downTime] = rightControl
        while (gPlaybackControlTouches.size > 12) gPlaybackControlTouches.remove(gPlaybackControlTouches.keys.first())
        if (rightControl) LogUtil.incr("playbackControlTouchTracked")
    }

    internal fun isPlaybackControlGesture(event: MotionEvent): Boolean {
        if (!playbackControlGuardEnabled() || Looper.myLooper() != Looper.getMainLooper()) return false
        val activity = gCurrentActivity ?: return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) recordPlaybackControlTouch(activity, event)
        return gPlaybackControlTouchOwner?.get() === activity && gPlaybackControlTouches[event.downTime] == true
    }

    internal fun isCommentDialogCloseGraceActive(): Boolean {
        val closedAt = gCommentDialogClosedAt
        return closedAt > 0L && android.os.SystemClock.uptimeMillis() - closedAt in 0L..1200L
    }

    internal fun doubleTapCommentEnabledForCurrentPage(): Boolean = gMasterOn && gDoubleTapCommentOn &&
        (!FullscreenComment.isFullscreenActivity(gCurrentActivity) || gDoubleTapFullscreenOn && FullscreenComment.available())

    internal fun suppressConfirmedDoubleTapLike(): Boolean =
        doubleTapCommentEnabledForCurrentPage() &&
            ((!gRightControlGesture && android.os.SystemClock.uptimeMillis() < gSuppressDoubleTapLikeUntil) ||
                isCommentDialogCloseGraceActive())

    internal fun isResidualDoubleTapSingleTapPause(): Boolean {
        if (!doubleTapCommentEnabledForCurrentPage()) return false
        if (android.os.SystemClock.uptimeMillis() >= gResidualTapPauseMuteUntil) return false
        return runCatching {
            Throwable().stackTrace.any { it.methodName == "onSingleTapConfirmed" }
        }.getOrDefault(false)
    }

    internal fun openCurrentCommentFromDoubleTap(): Boolean {
        if (!doubleTapCommentEnabledForCurrentPage() || gRightControlGesture) return false
        if (FullscreenComment.isFullscreenActivity(gCurrentActivity)) return FullscreenComment.open()
        refreshCommentDialogState()
        if (gCommentDialogShowing) return false
        val activity = gCurrentActivity ?: return false
        val holder = currentCommentHolder() ?: return false
        val holderRoot = shortVideoHolderRoot(holder) ?: return false
        val identity = commentVideoIdentity(holder) ?: return false
        if (gVideoScrolling.keys.any { it.isAttachedToWindow }) return false
        fun current(): Boolean = activity === gCurrentActivity && gMasterOn && gDoubleTapCommentOn &&
            currentCommentHolder() === holder && commentVideoIdentity(holder)?.let { identity.matches(it) } == true &&
            !gVideoScrolling.keys.any { it.isAttachedToWindow }
        val now = android.os.SystemClock.uptimeMillis()
        if (gLastDoubleTapCommentAt > 0L && now - gLastDoubleTapCommentAt <= 350L &&
            gCommentDialogClosedAt < gLastDoubleTapCommentAt
        ) return true
        if (!gCommentOpenInFlight.compareAndSet(false, true)) return true
        fun accepted(target: String): Boolean {
            gLastDoubleTapCommentAt = now
            gSuppressDoubleTapLikeUntil = maxOf(gSuppressDoubleTapLikeUntil, now + 1500L)
            gCommentLayoutFreezeUntil = maxOf(gCommentLayoutFreezeUntil, now + 1200L)
            gResidualTapPauseMuteUntil = maxOf(gResidualTapPauseMuteUntil, now + 1600L)
            LogUtil.incr("doubleTapCommentRequestAccepted")
            LogUtil.info("双击评论请求已提交 | target=$target | event=show_comment_dialog")
            mainHandler.postDelayed({
                if (!gCommentDialogShowing && gLastDoubleTapCommentAt == now && gCommentDialogClosedAt < now) {
                    LogUtil.warn("评论请求后未观察到弹层显示，需检查目标视频是否支持评论")
                }
            }, 1500L)
            return true
        }
        try {
            findAgencyInObjectGraph(holder, gNames.rightViewAgency)?.let { rememberRightViewAgency(it) }
            val agencies = rightViewAgencySnapshot().filter { commentAgencyMatches(it, holderRoot, identity) }
            if (agencies.size != 1 || !current()) {
                LogUtil.warn("双击评论目标未就绪，拒绝使用其他视频入口 | holder=${holder.javaClass.name} | vid=${identity.vid} | matches=${agencies.size}")
                return false
            }
            val agency = agencies.single()
            fun targetCurrent(): Boolean = current() && commentAgencyMatches(agency, holderRoot, identity)
            if (!targetCurrent()) return false
            try {
                if (invokeShowCommentDialog(agency, gNames.rightViewAgencyEventMethod, "show_comment_dialog")) {
                    return accepted("${agency.javaClass.name}.${gNames.rightViewAgencyEventMethod}|vid=${identity.vid}|series=${identity.seriesId}")
                }
            } catch (error: Throwable) {
                LogUtil.error("双击评论当前视频入口执行失败 | vid=${identity.vid}", error)
                return false
            }
            val root = rightViewAgencyRoot(agency) ?: return false
            if (performNativeCommentControlClick(root, ::targetCurrent)) return accepted("current-page-control|vid=${identity.vid}")
            LogUtil.warn("双击评论无当前视频入口 | holder=${holder.javaClass.name} | vid=${identity.vid}")
            return false
        } finally {
            gCommentOpenInFlight.set(false)
        }
    }

    internal fun registerShortSeriesFragment(fragment: Any?) {
        if (fragment == null) return
        synchronized(gShortSeriesFragments) {
            gShortSeriesFragments.removeAll { it.get() == null }
            val old = gShortSeriesFragments.firstOrNull { it.get() === fragment }
            if (old != null) gShortSeriesFragments.remove(old)
            gShortSeriesFragments.add(java.lang.ref.WeakReference(fragment))
        }
    }

    internal fun shortSeriesFragmentSnapshot(): List<Any> = synchronized(gShortSeriesFragments) {
        val result = mutableListOf<Any>()
        val iterator = gShortSeriesFragments.iterator()
        while (iterator.hasNext()) {
            val fragment = iterator.next().get()
            if (fragment == null) iterator.remove() else result.add(fragment)
        }
        result
    }

    internal fun activityFromFragment(fragment: Any?): Activity? {
        if (fragment == null) return null
        return try {
            fragment.javaClass.getMethod("getActivity").invoke(fragment) as? Activity
        } catch (_: Throwable) { null }
    }

    internal fun shortVideoHolderRoot(holder: Any): View? {
        try {
            val root = playbackValue(holder, "getRootView") as? View
            if (root != null) return root
        } catch (_: Throwable) {}
        return findFieldValue(holder, "itemView") as? View
    }

    internal fun isShortVideoHolderVisible(holder: Any): Boolean {
        val root = shortVideoHolderRoot(holder) ?: return false
        return try {
            if (!root.isShown || root.windowToken == null || root.width <= 0 || root.height <= 0) return false
            val visible = Rect()
            if (!root.getGlobalVisibleRect(visible)) return false
            val visibleArea = visible.width().toLong() * visible.height().toLong()
            val totalArea = root.width.toLong() * root.height.toLong()
            visibleArea * 4L >= totalArea
        } catch (_: Throwable) { false }
    }

    private val playbackMethods = java.util.concurrent.ConcurrentHashMap<Class<*>, MutableMap<String, java.lang.reflect.Method?>>()

    private fun playbackValue(target: Any, name: String): Any? {
        val methods = playbackMethods.getOrPut(target.javaClass) { java.util.HashMap() }
        val method = synchronized(methods) {
            if (!methods.containsKey(name)) methods[name] = runCatching {
                target.javaClass.getMethod(name).apply { isAccessible = true }
            }.getOrNull()
            methods[name]
        } ?: return null
        return runCatching { method.invoke(target) }.getOrNull()
    }

    internal fun currentShortVideoHolder(): Pair<Any, Int>? {
        var best: Pair<Any, Int>? = null
        var bestArea = 0L
        val rect = Rect()
        for (entry in shortVideoHolderSnapshot()) {
            val view = shortVideoHolderRoot(entry.first) ?: continue
            if (!isInsideCurrentActivityDecor(view) || !view.isShown || view.width <= 0 || view.height <= 0 ||
                !view.getGlobalVisibleRect(rect)) continue
            val area = rect.width().toLong() * rect.height()
            if (area * 2L <= view.width.toLong() * view.height || area < bestArea) continue
            bestArea = area
            best = entry
        }
        return best
    }

    private fun liveHolderPaused(holder: Any): Boolean? {
        val player = holderPlayers[holder]?.get()
        if (player != null) {
            val engine = playbackValue(player, "getTTVideoEngine")
            val state = engine?.let { playbackValue(it, "getPlaybackState") as? Int }
            if (state == 1) return false
            if (state == 2) return true
        }
        return when {
            playbackValue(holder, "isVideoPlaying") == true -> false
            playbackValue(holder, "isVideoPaused") == true || playbackValue(holder, "isPaused") == true -> true
            else -> null
        }
    }

    internal fun detectPausedFromShortVideoHolders(): Boolean? {
        val current = currentShortVideoHolder() ?: return null
        return liveHolderPaused(current.first) ?: when (current.second) { 1 -> false; 2 -> true; else -> null }
    }

    internal fun onPlaybackSignal(source: Any?, paused: Boolean, reason: String, holder: Boolean = false) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            val owner = java.lang.ref.WeakReference(gCurrentActivity)
            val ref = java.lang.ref.WeakReference(source)
            val session = pauseRecovery.session
            mainHandler.post {
                val target = ref.get()
                if (owner.get() === gCurrentActivity && session == pauseRecovery.session && target != null) {
                    onPlaybackSignal(target, paused, reason, holder)
                }
            }
            return
        }
        val root = when {
            source == null -> null
            holder -> shortVideoHolderRoot(source)
            source is View -> source
            source.javaClass.name == gNames.rightViewAgency -> rightViewAgencyRoot(source)
            else -> playbackValue(source, "getRootView") as? View
        }
        if (root != null && (!root.isAttachedToWindow || !isInsideCurrentActivityDecor(root))) return
        val current = currentShortVideoHolder()
        if (holder && current?.first !== source) return
        val currentRoot = current?.first?.let(::shortVideoHolderRoot)
        val ownsVisiblePage = currentRoot != null && root != null &&
            (isDescendantOf(root, currentRoot) || isDescendantOf(currentRoot, root))
        if (root != null && currentRoot != null && !ownsVisiblePage) return
        val owners = if (root == null && source != null) synchronized(holderPlayers) {
            holderPlayers.entries.filter { it.value.get() === source }.map { it.key }
        } else emptyList()
        val ownsPlayer = current != null && owners.any { it === current.first }
        if (owners.isNotEmpty() && !ownsPlayer) return
        val hasFallback = ownsVisiblePage || ownsPlayer || current == null && root?.isShown == true
        refreshVideoPauseState(reason, paused.takeIf { hasFallback })
    }

    internal fun shouldForceShortVideoCleanMask(): Boolean {
        return false
    }

    internal fun rememberAndForceShortVideoMaskInvisible(holder: Any) {
        try {
            val mask = findFieldValue(holder, gNames.shortMaskField) as? View ?: return
            if (mask.visibility != View.VISIBLE) return
            synchronized(gForcedShortMaskVisibility) {
                if (!gForcedShortMaskVisibility.containsKey(mask)) {
                    gForcedShortMaskVisibility[mask] = mask.visibility
                }
            }
            rememberViewState(mask)
            synchronized(gCleanMaskViews) { gCleanMaskViews[mask] = true }
            setModuleVisibility(mask, View.INVISIBLE)
            LogUtil.incr("shortMaskDirectFallback")
        } catch (e: Throwable) {
            LogUtil.warn("force short-video mask invisible failed: ${holder.javaClass.name}: $e")
        }
    }

    internal fun restoreForcedShortVideoMask(holder: Any) {
        try {
            val mask = findFieldValue(holder, gNames.shortMaskField) as? View ?: return
            if (isVideoRenderNode(mask)) return
            val original = synchronized(gForcedShortMaskVisibility) {
                gForcedShortMaskVisibility.remove(mask)
            } ?: return

            synchronized(gCleanMaskViews) { gCleanMaskViews.remove(mask) }
            val saved = synchronized(gSavedViewStates) { gSavedViewStates[mask] }
            if (saved != null) restoreView(mask) else internalViewMutation { mask.visibility = original }
            LogUtil.incr("shortMaskDirectRestore")
        } catch (e: Throwable) {
            LogUtil.warn("restore short-video mask failed: ${holder.javaClass.name}: $e")
        }
    }

    internal fun setOneShortVideoMaskClear(holder: Any, clear: Boolean) {
        try {

            if (clear) rememberAndForceShortVideoMaskInvisible(holder)
            else restoreForcedShortVideoMask(holder)
        } catch (e: Throwable) {
            LogUtil.warn("set short-video mask clear=$clear failed: ${holder.javaClass.name}: $e")
        }
    }

    internal fun syncShortVideoMasks() {
        val holders = shortVideoHolderSnapshot().asReversed()
        if (shouldForceShortVideoCleanMask()) {
            var handledVisibleHolder = false
            for ((holder, _) in holders) {
                if (!isShortVideoHolderVisible(holder)) continue
                setOneShortVideoMaskClear(holder, true)
                handledVisibleHolder = true
            }

            if (!handledVisibleHolder) holders.firstOrNull()?.first?.let {
                setOneShortVideoMaskClear(it, true)
            }
            return
        }

        for ((holder, _) in holders) restoreForcedShortVideoMask(holder)
    }

    internal fun registerCnHomeFragment(fragment: Any?) {
        if (fragment == null || gPkg != "com.phoenix.read") return
        synchronized(gCnHomeFragments) {
            gCnHomeFragments.removeAll { it.get() == null }
            val old = gCnHomeFragments.firstOrNull { it.get() === fragment }
            if (old != null) gCnHomeFragments.remove(old)
            gCnHomeFragments.add(java.lang.ref.WeakReference(fragment))
        }
    }

    internal fun cnHomeFragmentSnapshot(): List<Any> = synchronized(gCnHomeFragments) {
        val result = mutableListOf<Any>()
        val it = gCnHomeFragments.iterator()
        while (it.hasNext()) {
            val item = it.next().get()
            if (item == null) it.remove() else result.add(item)
        }
        result
    }

    internal fun forceCnHomeFragmentMaskInvisible(fragment: Any) {
        if (gPkg != "com.phoenix.read" || !shouldForceShortVideoCleanMask()) return
        try {
            val fieldName = gNames.homeFragmentMaskField
            if (fieldName.isBlank()) return
            val mask = findFieldValue(fragment, fieldName) as? View ?: return
            if (mask.visibility != View.VISIBLE) return
            rememberViewState(mask)
            synchronized(gCleanMaskViews) { gCleanMaskViews[mask] = true }
            setModuleVisibility(mask, View.INVISIBLE)
            LogUtil.incr("homeFragmentMaskHide")
        } catch (e: Throwable) {
            LogUtil.warn("home fragment mask hide failed: $e")
        }
    }

    internal fun syncCnHomeFragmentMasks() {
        if (gPkg != "com.phoenix.read" || !shouldForceShortVideoCleanMask()) return
        for (fragment in cnHomeFragmentSnapshot().asReversed()) {
            forceCnHomeFragmentMaskInvisible(fragment)
        }
    }

    internal fun setOneShortVideoControlsVisible(holder: Any, visible: Boolean) {
        if (!visible || (isOversea74332() && inOverseaHomeFeed(shortVideoHolderRoot(holder)))) return
        val holderKey = holder.javaClass.name + "#" + gNames.shortCleanManagerField
        val managerKey = holder.javaClass.name + "#cleanManager"
        val controlsKey = holder.javaClass.name + "#" + gNames.shortControlsMethod
        var managerHandled = false
        val managerKnownBad = gNames.shortCleanManagerField.isBlank() || synchronized(gCleanManagerUnsupported) { gCleanManagerUnsupported.contains(managerKey) }
        if (!managerKnownBad) {
            try {
                val cleanScreenManager = findFieldValue(holder, gNames.shortCleanManagerField)
                if (cleanScreenManager != null && cleanScreenManager.javaClass != java.lang.Integer::class.java) {
                    val method = cleanScreenManager.javaClass.declaredMethods.firstOrNull {
                        it.name == gNames.shortCleanManagerMethod && it.parameterCount == 1 && it.parameterTypes[0] == java.lang.Boolean.TYPE
                    }
                    if (method != null) {
                        method.isAccessible = true
                        method.invoke(cleanScreenManager, false)
                        managerHandled = true
                    } else {
                        synchronized(gCleanManagerUnsupported) { gCleanManagerUnsupported.add(managerKey) }
                        LogUtil.warn("清屏管理器方法不可用，已熔断: ${cleanScreenManager.javaClass.name}")
                    }
                } else if (cleanScreenManager != null) {
                    synchronized(gCleanManagerUnsupported) { gCleanManagerUnsupported.add(managerKey) }
                    LogUtil.warn("清屏管理器字段类型异常(${cleanScreenManager.javaClass.name})，已熔断")
                }
            } catch (e: Throwable) {
                synchronized(gCleanManagerUnsupported) { gCleanManagerUnsupported.add(managerKey) }
                LogUtil.warn("exit short-video clean screen failed: $e")
            }
        }

        val controlsKnownBad = synchronized(gShortControlsUnsupported) { gShortControlsUnsupported.contains(controlsKey) }
        if (!controlsKnownBad) {
            try {
                val m = holder.javaClass.methods.firstOrNull {
                    it.name == gNames.shortControlsMethod && it.parameterCount == 2 &&
                        it.parameterTypes[0] == java.lang.Boolean.TYPE && it.parameterTypes[1] == java.lang.Boolean.TYPE
                }
                if (m != null) {
                    m.isAccessible = true
                    m.invoke(holder, false, true)
                } else {
                    synchronized(gShortControlsUnsupported) { gShortControlsUnsupported.add(controlsKey) }
                    if (!managerHandled) {
                        LogUtil.warn("清屏方法缺失，已熔断: ${holderKey}")
                    }
                }
            } catch (e: Throwable) {
                synchronized(gShortControlsUnsupported) { gShortControlsUnsupported.add(controlsKey) }
                if (!managerHandled) {
                    LogUtil.warn("show short-video controls failed: ${holder.javaClass.name}: $e")
                }
            }
        }
    }

    internal fun restoreShortVideoNativeControls() {
        val holders = listOfNotNull(currentShortVideoHolder())
        for ((holder, _) in holders) {
            if (!isShortVideoHolderVisible(holder) || !isInsideCurrentActivityDecor(shortVideoHolderRoot(holder))) continue
            setOneShortVideoControlsVisible(holder, true)
            restoreForcedShortVideoMask(holder)
            shortVideoHolderRoot(holder)?.requestLayout()
        }
    }

    internal fun registerVideoToolbarLayer(layer: Any?) {
        if (layer == null) return
        var added = false
        synchronized(gVideoToolbarLayers) {
            gVideoToolbarLayers.removeAll { it.get() == null }
            val old = gVideoToolbarLayers.firstOrNull { it.get() === layer }
            if (old != null) {

                gVideoToolbarLayers.remove(old)
            } else {
                added = true
            }
            gVideoToolbarLayers.add(java.lang.ref.WeakReference(layer))
        }
        if (added) LogUtil.info("video layer registered: ${layer.javaClass.name}")
        if (added && gMasterOn && gRestoreControlsOnPause && gVideoPaused) {
            mainHandler.post { setOneVideoToolbarVisible(layer, true) }
        }
    }
    internal fun videoToolbarLayerSnapshot(): List<Any> = synchronized(gVideoToolbarLayers) {
        val result = mutableListOf<Any>()
        val iterator = gVideoToolbarLayers.iterator()
        while (iterator.hasNext()) {
            val layer = iterator.next().get()
            if (layer == null) iterator.remove() else result.add(layer)
        }
        result
    }

    internal fun registerToolbarBaseLayer(layer: Any?) {
        if (layer == null) return
        synchronized(gToolbarBaseLayers) {
            gToolbarBaseLayers.removeAll { it.get() == null }
            val old = gToolbarBaseLayers.firstOrNull { it.get() === layer }
            if (old != null) gToolbarBaseLayers.remove(old)
            gToolbarBaseLayers.add(java.lang.ref.WeakReference(layer))
        }
    }

    internal fun toolbarBaseLayerSnapshot(): List<Any> = synchronized(gToolbarBaseLayers) {
        val out = mutableListOf<Any>()
        val it = gToolbarBaseLayers.iterator()
        while (it.hasNext()) {
            val v = it.next().get()
            if (v == null) it.remove() else out.add(v)
        }
        out
    }

    internal fun setToolbarBaseVisible(visible: Boolean) {
        for (layer in toolbarBaseLayerSnapshot()) {
            try {
                var type: Class<*>? = layer.javaClass
                var method: java.lang.reflect.Method? = null
                while (type != null && method == null) {
                    method = try { type.getDeclaredMethod(gNames.toolbarShowMethod, Boolean::class.java) } catch (_: Throwable) { null }
                    type = type.superclass
                }
                method?.apply { isAccessible = true }?.invoke(layer, visible)
            } catch (_: Throwable) {}
        }
    }

    internal fun setOneVideoToolbarVisible(layer: Any, visible: Boolean) {
        try {
            when (layer.javaClass.name) {
                "com.dragon.read.pages.video.layers.toolbarlayer.ToolbarLayerFixed" ->
                    layer.javaClass.getDeclaredMethod(gNames.fixedToolbarShowMethod, Boolean::class.java).apply { isAccessible = true }.invoke(layer, visible)
                "com.dragon.read.pages.video.customizelayers.CustomizeToolbarLayer" ->
                    layer.javaClass.getDeclaredMethod(gNames.customizeToolbarShowMethod, Boolean::class.java).apply { isAccessible = true }.invoke(layer, visible)
            }
        } catch (e: Throwable) {
            LogUtil.warn("set video toolbar visible=$visible failed: ${layer.javaClass.name}: $e")
        }
    }

    internal fun setVideoToolbarsVisible(visible: Boolean) {
        val apply = Runnable {
            for (layer in videoToolbarLayerSnapshot()) {
                setOneVideoToolbarVisible(layer, visible)

                if (visible && layer.javaClass.name == "com.dragon.read.pages.video.customizelayers.CustomizeToolbarLayer") {
                    try {
                        layer.javaClass.getDeclaredMethod(
                            gNames.customizeToolbarApplyMethod,
                            Boolean::class.java,
                            Boolean::class.java,
                            Boolean::class.java,
                        ).apply { isAccessible = true }.invoke(layer, true, false, false)
                    } catch (_: Throwable) {}
                }
            }
            setToolbarBaseVisible(visible)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) apply.run() else mainHandler.post(apply)
    }

    internal fun detectPausedFromVideoLayers(): Boolean? {
        val current = currentShortVideoHolder()?.first?.let { shortVideoHolderRoot(it) }
        for (layer in videoToolbarLayerSnapshot().asReversed()) {
            val root = playbackValue(layer, "getRootView") as? View ?: continue
            if (!isInsideCurrentActivityDecor(root) || !root.isShown) continue
            if (current != null && !isDescendantOf(root, current) && !isDescendantOf(current, root)) continue
            val inquirer = playbackValue(layer, "getVideoStateInquirer") ?: continue
            if (playbackValue(inquirer, "isPlaying") == true) return false
            if (playbackValue(inquirer, "isPaused") == true) return true
        }
        return null
    }
    internal fun updateVideoPausedFromInquirer(inquirer: Any?, reason: String, fallback: Boolean? = null): Boolean {
        val paused = if (inquirer == null) null else when {
            playbackValue(inquirer, "isPlaying") == true -> false
            playbackValue(inquirer, "isPaused") == true -> true
            else -> null
        }
        refreshVideoPauseState(reason, paused ?: fallback)
        return paused != null || fallback != null
    }

    private val pauseRecovery = PlaybackRecoveryState()
    private var videoStateRefresh: Runnable? = null
    private var videoStateFallback: Boolean? = null
    private var videoStateFallbackHolder: java.lang.ref.WeakReference<Any>? = null
    private var pauseUiRetry: Runnable? = null

    @Volatile private var gNativeSpeedHold = false
    private var nativeSpeedHoldUntil = 0L
    private var nativeSpeedRelease: Runnable? = null
    private val speedUiRecovery = SpeedUiRecovery<View>()

    internal fun nativeSpeedHoldActive(): Boolean {
        if (!gNativeSpeedHold) return false
        if (android.os.SystemClock.uptimeMillis() >= nativeSpeedHoldUntil) {
            gNativeSpeedHold = false
            return false
        }
        return true
    }

    private fun clearNativeSpeedHold() {
        nativeSpeedRelease?.let { mainHandler.removeCallbacks(it) }
        nativeSpeedRelease = null
        gNativeSpeedHold = false
        nativeSpeedHoldUntil = 0L
        speedUiRecovery.clear()
    }

    private fun rememberNativeSpeedUi() {
        val holder = currentShortVideoHolder()?.first ?: return
        val identity = commentVideoIdentity(holder) ?: return
        val root = shortVideoHolderRoot(holder) ?: return
        if (!speedUiRecovery.begin(holder, identity)) return
        val targets = LinkedHashSet<View>()
        synchronized(gKnownVideoInfoViews) { targets.addAll(gKnownVideoInfoViews.keys) }
        synchronized(gKnownRightControlViews) { targets.addAll(gKnownRightControlViews.keys) }
        synchronized(gKnownRightRoots) { targets.addAll(gKnownRightRoots.keys) }
        for (view in targets) {
            if (!view.isAttachedToWindow || !isDescendantOf(view, root) || isNativeConditionalView(view)) continue
            var node: View? = view
            repeat(8) {
                val current = node ?: return@repeat
                if (current === root || isVideoRenderNode(current) || isNativeConditionalView(current)) {
                    node = null
                    return@repeat
                }
                val saved = synchronized(gSavedViewStates) { gSavedViewStates[current] }
                val paused = synchronized(gPauseForcedStates) { gPauseForcedStates[current] }
                speedUiRecovery.remember(current, saved?.visibility ?: paused?.nativeVisibility ?: current.visibility,
                    saved?.alpha ?: paused?.nativeAlpha ?: current.alpha)
                node = current.parent as? View
            }
        }
    }

    private fun restoreNativeSpeedUi(): Int {
        val holder = currentShortVideoHolder()?.first ?: return 0
        val identity = commentVideoIdentity(holder) ?: return 0
        val root = shortVideoHolderRoot(holder) ?: return 0
        var restored = 0
        for ((view, state) in speedUiRecovery.snapshot(holder, identity)) {
            if (!view.isAttachedToWindow || !isDescendantOf(view, root) || isNativeConditionalView(view) ||
                state.visibility != View.VISIBLE || state.alpha <= 0f) continue
            if (view.visibility == state.visibility && view.alpha == state.alpha) continue
            internalViewMutation { view.visibility = state.visibility; view.alpha = state.alpha }
            view.requestLayout()
            view.invalidate()
            restored++
        }
        return restored
    }

    internal fun onNativeSpeedSource(source: String, before: Boolean = false) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            val owner = java.lang.ref.WeakReference(gCurrentActivity)
            mainHandler.post { if (owner.get() === gCurrentActivity) onNativeSpeedSource(source, before) }
            return
        }
        val manual = source == "LONG_PRESS" || source == "HORIZONTAL_DRAG" || source == "SPEED_LOCK"
        val release = source == "LONG_PRESS_RELEASE" || source == "PLAYER_RESTORE" || source == "SPEED_LOCK"
        if (!manual && !release) return
        if (!gMasterOn || !gUiActive) {
            clearNativeSpeedHold()
            return
        }
        if (manual && before) {
            nativeSpeedRelease?.let { mainHandler.removeCallbacks(it) }
            nativeSpeedRelease = null
            rememberNativeSpeedUi()
            gNativeSpeedHold = true
            nativeSpeedHoldUntil = android.os.SystemClock.uptimeMillis() + 8000L
            return
        }
        if (!release) return
        nativeSpeedRelease?.let { mainHandler.removeCallbacks(it) }
        val owner = java.lang.ref.WeakReference(gCurrentActivity)
        val holder = java.lang.ref.WeakReference(currentShortVideoHolder()?.first)
        val identity = holder.get()?.let(::commentVideoIdentity)
        val session = pauseRecovery.session
        val generation = speedUiRecovery.generation
        var attempt = 0
        val task = object : Runnable {
            override fun run() {
                if (nativeSpeedRelease !== this) return
                val current = holder.get()
                if (!gMasterOn || !gUiActive || owner.get() !== gCurrentActivity || session != pauseRecovery.session ||
                    current == null || currentShortVideoHolder()?.first !== current || identity == null ||
                    commentVideoIdentity(current) != identity || generation != speedUiRecovery.generation) {
                    clearNativeSpeedHold()
                    return
                }
                gNativeSpeedHold = false
                nativeSpeedHoldUntil = 0L
                val paused = detectPausedFromShortVideoHolders() ?: detectPausedFromVideoLayers()
                if (paused != null) setVideoPaused(paused, "native-speed:$source/settled")
                recomputeUiAfterNativeSpeed(source)
                if (++attempt < 2) mainHandler.postDelayed(this, 450L) else {
                    nativeSpeedRelease = null
                    speedUiRecovery.clear()
                }
            }
        }
        nativeSpeedRelease = task
        mainHandler.postDelayed(task, 350L)
        LogUtil.info("原生长按倍速结束 | source=$source | paused=$gVideoPaused")
    }

    internal fun recomputeUiAfterNativeSpeed(source: String) {
        if (!gMasterOn || !gUiActive || Looper.myLooper() != Looper.getMainLooper()) return
        if (gVideoScrolling.keys.any { it.isAttachedToWindow }) return
        val tracked = synchronized(gSavedViewStates) { gSavedViewStates.size }
        val restored = restoreNativeSpeedUi()
        if (gRestoreControlsOnPause && gVideoPaused) {
            pauseRecovery.invalidate()
            setVideoPaused(true, "native-speed:$source/repair")
        } else performFullUiRefresh()
        LogUtil.info("长按倍速后界面重算完成 | source=$source | paused=$gVideoPaused | tracked=$tracked | layers=$restored | retained=true")
    }

    internal fun onPlaybackHolderRebound(holder: Any) {
        PreplayOverlayRecovery.onHolderRebound(holder)
        if (videoStateFallbackHolder?.get() === holder) cancelVideoStateRefresh()
        if (speedUiRecovery.owns(holder)) clearNativeSpeedHold()
    }

    private fun cancelVideoStateRefresh() {
        videoStateRefresh?.let { mainHandler.removeCallbacks(it) }
        videoStateRefresh = null
        videoStateFallback = null
        videoStateFallbackHolder = null
    }

    internal fun refreshVideoPauseState(reason: String, fallback: Boolean? = null) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            val owner = java.lang.ref.WeakReference(gCurrentActivity)
            val session = pauseRecovery.session
            mainHandler.post {
                if (owner.get() === gCurrentActivity && session == pauseRecovery.session) refreshVideoPauseState(reason, fallback)
            }
            return
        }
        if (!gUiActive) {
            if (fallback != null) setVideoPaused(fallback, "$reason/inactive")
            return
        }
        if (fallback != null) {
            videoStateFallback = fallback
            videoStateFallbackHolder = currentShortVideoHolder()?.first?.let { java.lang.ref.WeakReference(it) }
        }
        videoStateRefresh?.let { mainHandler.removeCallbacks(it) }
        val owner = java.lang.ref.WeakReference(gCurrentActivity)
        var attempt = 0
        val task = object : Runnable {
            override fun run() {
                if (videoStateRefresh !== this || !gUiActive || owner.get() !== gCurrentActivity) return
                val current = currentShortVideoHolder()
                val live = current?.let { liveHolderPaused(it.first) } ?: detectPausedFromVideoLayers()
                val hint = videoStateFallback?.takeIf {
                    val target = videoStateFallbackHolder
                    if (target == null) current == null else target.get()?.let { it === current?.first } == true
                }
                val detected = live ?: hint ?: current?.second?.let { when (it) { 1 -> false; 2 -> true; else -> null } }
                setVideoPaused(detected ?: gVideoPaused, "$reason/reconcile-$attempt")
                if (videoStateRefresh !== this) return
                if (++attempt < 3) mainHandler.postDelayed(this, if (attempt == 1) 160L else 320L)
                else cancelVideoStateRefresh()
            }
        }
        videoStateRefresh = task
        mainHandler.postDelayed(task, 60L)
    }

    internal fun restoreNativeSeriesProgressLayout() {
        if (gMasterOn && !gVideoPaused) return
        for ((holder, _) in listOfNotNull(currentShortVideoHolder())) {
            try {
                val root = shortVideoHolderRoot(holder) ?: continue
                scanTreeProgressRestore(root)
                root.requestLayout()
                (root.parent as? View)?.requestLayout()
                LogUtil.incr("nativeProgressLayoutRestore")
                LogUtil.info("原生视频进度条布局恢复 | root=${root.javaClass.name}")
            } catch (_: Throwable) {}
        }
    }

    private fun cancelPendingPause() {
        gPauseRevision++
        gPauseCandidate?.let { mainHandler.removeCallbacks(it) }
        gPauseCandidate = null
    }

    internal fun setVideoPaused(paused: Boolean, reason: String = "callback") {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            val owner = java.lang.ref.WeakReference(gCurrentActivity)
            val session = pauseRecovery.session
            mainHandler.post {
                if (owner.get() === gCurrentActivity && session == pauseRecovery.session) setVideoPaused(paused, reason)
            }
            return
        }
        if (!paused) {
            cancelPendingPause()
            commitVideoPaused(false, reason)
            return
        }
        if (!gUiActive) {
            cancelPendingPause()
            commitVideoPaused(true, reason)
            return
        }
        if (gVideoPaused) {
            commitVideoPaused(true, reason)
            return
        }
        val scrolling = gVideoScrolling.keys.any { it.isAttachedToWindow }
        val now = android.os.SystemClock.uptimeMillis()
        if (scrolling) {
            cancelPendingPause()
            return
        }
        val remaining = gVideoTransitionUntil - now
        if (remaining <= 0L) {
            cancelPendingPause()
            commitVideoPaused(true, reason)
            return
        }
        if (gPauseCandidate != null) return
        val revision = ++gPauseRevision
        val owner = java.lang.ref.WeakReference(gCurrentActivity)
        val candidateHolder = java.lang.ref.WeakReference(currentShortVideoHolder()?.first)
        val task = Runnable {
            gPauseCandidate = null
            if (revision != gPauseRevision || !gUiActive || owner.get() !== gCurrentActivity) return@Runnable
            if (gVideoScrolling.keys.any { it.isAttachedToWindow }) return@Runnable
            val current = currentShortVideoHolder()?.first
            if (current !== candidateHolder.get()) return@Runnable
            val actual = current?.let(::liveHolderPaused) ?: detectPausedFromVideoLayers()
            setVideoPaused(actual ?: true, "$reason/settled")
        }
        gPauseCandidate = task
        mainHandler.postDelayed(task, remaining.coerceAtLeast(16L))
    }

    private fun commitVideoPaused(paused: Boolean, reason: String) {
        val changed = gVideoPaused != paused
        gVideoPaused = paused
        gLastVideoStateAt = android.os.SystemClock.uptimeMillis()
        gLastVideoStateReason = reason
        if (gUiActive && gMasterOn && gStatusOn && gStatusPauseShowOn) applyStatusBarPolicy(gCurrentActivity)
        if (gUiActive && gStatusContrastOn) StatusBarContrast.refresh()
        PauseTopInsets.refresh()
        if (!gUiActive || !gMasterOn || !gRestoreControlsOnPause) {
            pauseRecovery.invalidate()
            return
        }
        if (!pauseRecovery.needsApply(paused)) return
        pauseUiRetry?.let { mainHandler.removeCallbacks(it) }
        pauseUiRetry = null
        pauseRecovery.markApplied(paused)
        LogUtil.info("视频界面同步 | paused=$paused | changed=$changed | reason=$reason")
        if (isCnPlayerLayout() && homeTabReserves.isNotEmpty()) updateHomeTabReserves(findNativeMainBottomFrame(gCurrentActivity))
        if (paused) {
            restoreAllSavedViewsForPause()
            restoreShortVideoNativeControls()
            setVideoToolbarsVisible(true)
            restoreKnownSeriesBarsForPause()
            forcePauseRestoreControls(force = true)
            restoreNativeBottomWindowColor(gCurrentActivity)
            forceRestoreBottomChrome("pause-restore")
            restoreFoldedBottomReserve()
            val revision = pauseRecovery.revision
            val owner = java.lang.ref.WeakReference(gCurrentActivity)
            val holder = java.lang.ref.WeakReference(currentShortVideoHolder()?.first)
            var retry = 0
            val task = object : Runnable {
                override fun run() {
                    pauseUiRetry = null
                    if (!pauseRecovery.isCurrent(revision, true) || !gUiActive || !gMasterOn ||
                        !gRestoreControlsOnPause || !gVideoPaused || owner.get() !== gCurrentActivity ||
                        holder.get() !== currentShortVideoHolder()?.first) return
                    restoreShortVideoNativeControls()
                    restoreAllSavedViewsForPause()
                    restoreKnownSeriesBarsForPause()
                    forcePauseRestoreControls(force = true)
                    restoreFoldedBottomReserve()
                    nudgePauseProgressLine()
                    PlaybackRecoveryState.retryDelay(++retry)?.let {
                        pauseUiRetry = this
                        mainHandler.postDelayed(this, it)
                    }
                }
            }
            pauseUiRetry = task
            mainHandler.postDelayed(task, PlaybackRecoveryState.retryDelay(0)!!)
        } else {
            restorePauseForcedViews()
            if (gPlayerOn) setVideoToolbarsVisible(false)
            refoldBottomReserve()
            rehideKnownSeriesBars()
            requestUiRefresh()
        }
    }
    internal fun scanTreeRestore(v: View?) {
        if (v == null) return
        if (gMasterOn && !gVideoPaused && isCnPlayerLayout()) syncHomeControlLayer(v)
        if ((quickMatch(v) || isKnownMainBottomNav(v) || isKnownFullSeriesEntry(v) || isKnownBottomBackdrop(v)) && !isRedGuoAd(v)) {
            if (gRestoreControlsOnPause && gVideoPaused) forceOnePauseRestoreView(v) else restoreView(v)
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeRestore(v.getChildAt(i))
    }

    internal fun isProgressBar(v: View?): Boolean {
        if (v == null) return false
        try { val id = v.id; if (id > 0 && gProgressIdSet.contains(id)) return true } catch (_: Exception) {}
        try {
            val primary = gNames.progressBar
            val alternate = gNames.progressBarAlt
            var type: Class<*>? = v.javaClass
            while (type != null && type != View::class.java) {
                if (type.name == primary || (alternate.isNotEmpty() && type.name == alternate)) return true
                type = type.superclass
            }
        } catch (_: Exception) {}
        return false
    }
    private val gUiProgressTargets = java.util.Collections.synchronizedMap(java.util.WeakHashMap<View, Boolean>())

    internal fun scanTreeProgress(v: View?) {
        if (v == null || !gMasterOn || !gProgressOff || (gRestoreControlsOnPause && gVideoPaused)) return
        if (isProgressBar(v)) {
            gUiProgressTargets[v] = true
            if (applyOpacity(v, OpacityControl.PROGRESS)) return
            clearOpacity(v, OpacityControl.PROGRESS)
            try {
                if (v.visibility == View.VISIBLE) {
                    rememberViewState(v)
                    setModuleVisibility(v, View.GONE)
                    LogUtil.incr("progressHide")
                }
            } catch (_: Exception) {}
            return
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeProgress(v.getChildAt(i))
    }
    internal fun scanTreeProgressRestore(v: View?) {
        if (v == null) return
        if (isProgressBar(v)) restoreView(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeProgressRestore(v.getChildAt(i))
    }

    internal fun nudgePauseProgressLine() {
        if (!gMasterOn || !gRestoreControlsOnPause || !gVideoPaused) return
        val views = synchronized(gUiProgressTargets) { gUiProgressTargets.keys.toList() }
        for (view in views) if (isInsideCurrentActivityDecor(view)) forceOnePauseRestoreView(view)
    }

    internal fun dumpPauseBottomLineCandidates() {
        try {
            val now = android.os.SystemClock.uptimeMillis()
            if (now - gLastPauseLineDumpAt < 3000L) return
            gLastPauseLineDumpAt = now
            val decor = gCurrentActivity?.window?.decorView ?: return
            val dm = decor.resources.displayMetrics
            val density = dm.density.coerceAtLeast(0.1f)
            var found = 0
            fun walk(v: View?) {
                if (v == null || found >= 8) return
                try {
                    val w = if (v.width > 0) v.width else v.measuredWidth
                    val h = if (v.height > 0) v.height else v.measuredHeight
                    if (w > 0 && h > 0) {
                        val hDp = h / density
                        val loc = IntArray(2)
                        v.getLocationOnScreen(loc)
                        val inBottomBand = loc[1] + h >= dm.heightPixels * 0.72f
                        val wide = w >= dm.widthPixels * 0.85f
                        val thin = hDp in 0.5f..20f
                        val known = isKnownSeriesBarAny(v) || isKnownMainBottomNav(v) ||
                            synchronized(gKnownBottomBackdropViews) { gKnownBottomBackdropViews.containsKey(v) }
                        if (inBottomBand && wide && thin && !known) {
                            found++
                            val parentDesc = try {
                                var p = v.parent as? View
                                var d = 0
                                val sb = StringBuilder()
                                while (p != null && d < 4) {
                                    sb.append(" <- ").append(p.javaClass.name).append("(").append(viewEntryName(p)).append(")")
                                    p = p.parent as? View
                                    d++
                                }
                                sb.toString()
                            } catch (_: Throwable) { "" }
                            LogUtil.info("进度线dump | vis=${v.visibility} cls=${v.javaClass.name} id=${viewEntryName(v)} ${w}x${h}(${hDp}dp) y=${loc[1]}$parentDesc")
                        }
                    }
                } catch (_: Throwable) {}
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(decor)

            var hinted = 0
            fun walkHint(v: View?) {
                if (v == null || hinted >= 8) return
                try {
                    val idName = viewEntryName(v)
                    val cls = v.javaClass.name
                    val low = (idName + " " + cls.substringAfterLast('.')).lowercase()
                    if (low.contains("seek") || low.contains("progress") || low.contains("slider")) {
                        hinted++
                        val lpDesc = try {
                            val lp = v.layoutParams
                            if (lp is ViewGroup.MarginLayoutParams) " m[${lp.leftMargin},${lp.topMargin},${lp.rightMargin},${lp.bottomMargin}]" else ""
                        } catch (_: Throwable) { "" }
                        val parentDesc = try {
                            var p = v.parent as? View
                            var d = 0
                            val sb = StringBuilder()
                            while (p != null && d < 4) {
                                sb.append(" <- ").append(p.javaClass.name).append("(").append(viewEntryName(p)).append(")")
                                p = p.parent as? View
                                d++
                            }
                            sb.toString()
                        } catch (_: Throwable) { "" }
                        LogUtil.info("进度线dump-名字 | vis=${v.visibility} cls=$cls id=$idName ${v.width}x${v.height}$lpDesc$parentDesc")
                    }
                } catch (_: Throwable) {}
                if (v is ViewGroup) for (i in 0 until v.childCount) walkHint(v.getChildAt(i))
            }
            walkHint(decor)
            if (found == 0 && hinted == 0) LogUtil.info("进度线dump: 暂停底带未发现全宽细条候选")
        } catch (_: Throwable) {}
    }

    internal fun collectAllWindows(): MutableList<View> {
        val roots = mutableListOf<View>()
        try {
            val wmgClass = Class.forName("android.view.WindowManagerGlobal")
            val instance = wmgClass.getMethod("getInstance").invoke(null)
            val mViewsField = wmgClass.getDeclaredField("mViews")
            mViewsField.isAccessible = true
            val mViews = mViewsField.get(instance) as? ArrayList<View>
            if (mViews != null) roots.addAll(mViews)
        } catch (_: Throwable) {

        }
        try {
            val decor = gCurrentActivity?.window?.decorView
            if (decor != null && roots.none { it === decor }) roots.add(decor)
        } catch (_: Throwable) {}
        return roots
    }
    internal fun scanAllWindows() { requestUiRefresh() }

    private fun performFullUiRefresh() {
        if (gUiApplying.get() == true) return
        gUiApplying.set(true)
        try {
            val activity = gCurrentActivity ?: return
            initPrefs(activity.applicationContext)
            VideoBackground.refresh(activity.window.decorView)
            if (!uiFeaturesEnabled() && gSavedViewStates.isEmpty()) return
            val decor = activity.window.decorView
            resolveUiResources(decor)
            LogUtil.incr("uiFullRefresh")
            val allRoots = listOf(decor)
            for (root in allRoots) {
                if (gMasterOn && gControlOn && !(gRestoreControlsOnPause && gVideoPaused)) scanTreeQuick(root)
                else scanTreeRestore(root)

                if (gMasterOn && (gHomeTabsOn || gHomeChannelsIndividual || gHomeMenuOn || gHomeSearchOn || gVideoInfoOn || gDanmakuOn || gFullscreenWatchHideOn) &&
                    !(gRestoreControlsOnPause && gVideoPaused)) {
                    scanTreeHomeCompact(root)
                }

                if (root === decor) {
                    if (gMasterOn && gPlayerOn && !(gRestoreControlsOnPause && gVideoPaused)) scanTreePlayer(root)
                    else scanTreePlayerRestore(root)
                }
            }
            if (gMasterOn && gProgressOff && !(gRestoreControlsOnPause && gVideoPaused)) for (root in allRoots) scanTreeProgress(root)
            else for (root in allRoots) scanTreeProgressRestore(root)
            if (gMasterOn && gRefreshOff) for (root in allRoots) scanTreeRefreshAccessory(root)
            else if (!gRefreshOff) restoreRefreshAccessories()
            if (gMasterOn && gPlayerOn && !(gRestoreControlsOnPause && gVideoPaused)) for (root in allRoots) scanTreeFeedSeriesEntryBar(root)
            else restoreFeedSeriesEntryBars(false)
            for (root in allRoots) scanTreeBottomTabs(root)
            syncShortVideoMasks()
            syncCnHomeFragmentMasks()
            refreshRightControlVisibility()
            reapplyOpacityTargets()
            restorePausedVideoInfo()
            if (gMasterOn && gControlOn && !(gRestoreControlsOnPause && gVideoPaused)) {
                enforceKnownFeedViewportBottomMargin()
            }
        } catch (e: Exception) {
            LogUtil.warn("界面事件应用失败: ${e.javaClass.simpleName}")
        } finally {
            gUiApplying.set(false)
        }
    }

    private val gUiPendingRoots = java.util.WeakHashMap<View, Boolean>()
    private val gUiVideoRoots = java.util.WeakHashMap<View, Boolean>()
    private var gUiResourcesReady = false
    private val gUiDrawGuards = java.util.WeakHashMap<View, Runnable>()
    private val gUiApplying = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }
    private var gUiFullRefresh = false
    private var gUiScheduled = false
    internal var gUiActive = false
    private var gUiFrameRoot: java.lang.ref.WeakReference<View>? = null
    private var gUiOwner: java.lang.ref.WeakReference<Activity>? = null
    private var gUiFocusObserver: android.view.ViewTreeObserver? = null
    private var gUiFocusListener: android.view.ViewTreeObserver.OnWindowFocusChangeListener? = null
    private val gVideoScrolling = java.util.WeakHashMap<View, Boolean>()
    private var gVideoTransitionUntil = 0L
    private var gPauseCandidate: Runnable? = null
    private var gPauseRevision = 0L
    private val gUiFrameTask = Runnable { drainUiRefresh() }

    private fun resolveUiResources(root: View) {
        if (gUiResourcesReady) return
        gNames.hideIdNames.forEach { resolveEntryId(it, root) }
        gNames.rightContainerIdNames.forEach { resolveEntryId(it, root, gRightContainerIdSet, "右侧互动资源") }
        gNames.progressIdNames.forEach { resolveEntryId(it, root, gProgressIdSet, "进度条资源") }
        resolvePauseRestoreIds(root)
        gUiResourcesReady = true
    }

    internal fun uiFeaturesEnabled(): Boolean = gMasterOn && (
        gControlOn || gPlayerOn || gProgressOff || gHomeTabsOn || gHomeChannelsIndividual || gBottomTabsOn ||
            gBottomTabsIndividual || gHomeMenuOn ||
            gHomeSearchOn || gVideoInfoOn || gDanmakuOn || gFullscreenWatchHideOn || gRefreshOff || anyRightControlEnabled() ||
            qualityNoticeBlockingEnabled() || OpacityControl.entries.any(::opacityEnabled)
        )

    private fun isModulePanelView(view: View): Boolean {
        var node: View? = view
        repeat(24) {
            val current = node ?: return false
            if (current.tag == "KEJIYU_PANEL_ROOT" || current.tag == gKejiyuBtnTag) return true
            node = current.parent as? View
        }
        return false
    }

    internal fun isVideoEventView(view: View?): Boolean {
        var node = view
        repeat(14) {
            val current = node ?: return false
            if (gUiVideoRoots.containsKey(current)) return true
            val name = current.javaClass.name
            if (name.startsWith("com.dragon.read.component.shortvideo.") ||
                name == "com.dragon.read.widget.BottomTabFrameLayout") return true
            node = current.parent as? View
        }
        return false
    }

    internal fun enqueueUiRoot(view: View?) {
        if (view == null || !uiFeaturesEnabled() || gInternalViewMutation.get() == true) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            val weak = java.lang.ref.WeakReference(view)
            mainHandler.post { enqueueUiRoot(weak.get()) }
            return
        }
        if (isModulePanelView(view)) return
        var target: View = view
        var ancestor: View? = view
        repeat(14) {
            val current = ancestor ?: return@repeat
            if (isRightContainer(current)) target = current
            ancestor = current.parent as? View
        }
        if (gUiPendingRoots.keys.none { it === target || isDescendantOf(target, it) }) {
            val covered = gUiPendingRoots.keys.filter { isDescendantOf(it, target) }
            for (child in covered) gUiPendingRoots.remove(child)
            if (gUiPendingRoots.size < 24) gUiPendingRoots[target] = true
            else gUiFullRefresh = true
        }
        scheduleUiFrame()
    }

    internal fun requestUiRefresh() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { requestUiRefresh() }
            return
        }
        gUiFullRefresh = true
        scheduleUiFrame()
    }

    private fun scheduleUiFrame() {
        if (!gUiActive || gUiScheduled || gUiApplying.get() == true) return
        val activity = gCurrentActivity ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        val decor = activity.window.decorView
        gUiScheduled = true
        gUiFrameRoot = java.lang.ref.WeakReference(decor)
        decor.postOnAnimation(gUiFrameTask)
    }

    private fun drainUiRefresh() {
        gUiScheduled = false
        gUiFrameRoot = null
        if (!gUiActive) return
        val activity = gCurrentActivity ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        val full = gUiFullRefresh
        gUiFullRefresh = false
        val roots = gUiPendingRoots.keys.toList()
        gUiPendingRoots.clear()
        val started = android.os.SystemClock.elapsedRealtimeNanos()
        if (full) {
            performFullUiRefresh()
        } else {
            for (view in roots) {
                if (view.isAttachedToWindow && isInsideCurrentActivityDecor(view) &&
                    roots.none { it !== view && isDescendantOf(view, it) }) applyUiSubtree(view)
            }
        }
        LogUtil.incr("uiEventBatch")
        if (android.os.SystemClock.elapsedRealtimeNanos() - started > 8000000L) LogUtil.incr("uiEventBatchOver8ms")
        if (gUiFullRefresh || gUiPendingRoots.isNotEmpty()) scheduleUiFrame()
    }

    internal fun applyUiSubtree(root: View) {
        if (!uiFeaturesEnabled() || isModulePanelView(root) || gUiApplying.get() == true) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            enqueueUiRoot(root)
            return
        }
        gUiApplying.set(true)
        try {
            if (!gUiResourcesReady) resolveUiResources(root)
            if (VideoBackgroundStore.enabled) VideoBackground.refresh(root)
            val restoring = gRestoreControlsOnPause && gVideoPaused
            if (gBottomTabsOn || gBottomTabsIndividual) scanTreeBottomTabs(root)
            if (gHomeTabsOn || gHomeChannelsIndividual || gHomeMenuOn || gHomeSearchOn || gVideoInfoOn || gDanmakuOn || gFullscreenWatchHideOn) scanTreeHomeCompact(root)
            if (!restoring) {
                if (gControlOn) scanTreeQuick(root)
                if (gPlayerOn) {
                    scanTreePlayer(root)
                    scanTreeFeedSeriesEntryBar(root)
                }
                if (gProgressOff) scanTreeProgress(root)
                if (gRefreshOff) scanTreeRefreshAccessory(root)
            }
            scanRightControlRoots(root)
            reapplyOpacityTargets()
            LogUtil.incr("uiSubtreeApply")
        } finally {
            gUiApplying.set(false)
        }
    }

    internal fun guardUiFirstDraw(view: View?) {
        if (view !is ViewGroup || !uiFeaturesEnabled() || gUiApplying.get() == true ||
            gInternalViewMutation.get() == true || isModulePanelView(view) ||
            Looper.myLooper() != Looper.getMainLooper() || !view.isAttachedToWindow ||
            gUiDrawGuards.containsKey(view)) return
        if (gUiDrawGuards.keys.any { isDescendantOf(view, it) }) return
        val nested = gUiDrawGuards.keys.filter { isDescendantOf(it, view) }
        for (child in nested) gUiDrawGuards[child]?.run()
        if (gUiDrawGuards.size >= 8) return
        val owner = java.lang.ref.WeakReference(view)
        val observer = view.viewTreeObserver
        val listener = object : android.view.ViewTreeObserver.OnPreDrawListener {
            var finished = false
            var cleanup: Runnable? = null
            fun finish(apply: Boolean) {
                if (finished) return
                finished = true
                val target = owner.get()
                val currentObserver = if (observer.isAlive) observer else target?.viewTreeObserver
                if (currentObserver?.isAlive == true) currentObserver.removeOnPreDrawListener(this)
                cleanup?.let { mainHandler.removeCallbacks(it) }
                if (target != null) {
                    gUiDrawGuards.remove(target)
                    if (apply && gUiActive && target.isAttachedToWindow && isInsideCurrentActivityDecor(target)) {
                        val covered = gUiPendingRoots.keys.filter { isDescendantOf(it, target) }
                        for (root in covered) gUiPendingRoots.remove(root)
                        applyUiSubtree(target)
                        if (gUiPendingRoots.isNotEmpty()) scheduleUiFrame()
                    }
                }
            }
            override fun onPreDraw(): Boolean {
                finish(true)
                return true
            }
        }
        val cleanup = Runnable { listener.finish(false) }
        listener.cleanup = cleanup
        gUiDrawGuards[view] = cleanup
        observer.addOnPreDrawListener(listener)
        mainHandler.postDelayed(cleanup, 500L)
    }

    internal fun onVideoViewBound(view: View?) {
        if (view == null || Looper.myLooper() != Looper.getMainLooper()) return
        gUiVideoRoots[view] = true
        if (gMasterOn && isCnPlayerLayout() && view is FrameLayout && view.javaClass.name.endsWith(".ExpandSeekBarDragFrameLayout")) {
            direct(view, "i3y")?.let(::syncHomeControlLayer)
        }
        applyUiSubtree(view)
        if (view.isAttachedToWindow) guardUiFirstDraw(view)
        else enqueueUiRoot(view)
    }

    internal fun onVideoScroll(view: View, state: Int) {
        if (!isVideoEventView(view)) return
        var parent = view.parent as? View
        var pagerFound = false
        repeat(6) {
            val current = parent ?: return@repeat
            val name = current.javaClass.name
            if (name == "androidx.viewpager2.widget.ViewPager2" || name.contains("SingleViewPager2Container")) pagerFound = true
            parent = current.parent as? View
        }
        if (!pagerFound) return
        if (state != 0) {
            resetManualSpeed()
            gVideoScrolling[view] = true
            gVideoTransitionUntil = android.os.SystemClock.uptimeMillis() + 300L
            clearNativeSpeedHold()
            cancelVideoStateRefresh()
            cancelPendingPause()
            if (gVideoPaused) commitVideoPaused(false, "video-scroll")
        } else {
            gVideoScrolling.remove(view)
            gVideoTransitionUntil = android.os.SystemClock.uptimeMillis() + 240L
            enqueueUiRoot(view.parent as? View ?: view)
            guardUiFirstDraw(view)
            refreshVideoPauseState("video-scroll-idle")
            PreplayOverlayRecovery.schedule()
        }
    }

    internal fun startPeriodicScan() {
        val activity = gCurrentActivity ?: return
        if (gUiActive && gUiOwner?.get() === activity) return
        val changed = gUiOwner?.get() !== activity
        if (changed) {
            stopPeriodicScan()
            gUiOwner = java.lang.ref.WeakReference(activity)
        }
        gUiActive = true
        pauseRecovery.start()
        val decor = activity.window?.decorView
        val owner = java.lang.ref.WeakReference(activity)
        if (decor != null) {
            val observer = decor.viewTreeObserver
            val listener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { focused ->
                if (focused && gUiActive && gCurrentActivity === owner.get()) {
                    pauseRecovery.invalidate()
                    refreshVideoPauseState("window-focus")
                    PreplayOverlayRecovery.schedule()
                    StartupPlaybackBlock.schedule()
                }
            }
            gUiFocusObserver = observer
            gUiFocusListener = listener
            observer.addOnWindowFocusChangeListener(listener)
        }
        val observed = currentShortVideoHolder()?.let { liveHolderPaused(it.first) } ?: detectPausedFromVideoLayers()
        commitVideoPaused(observed ?: (!changed && gVideoPaused), "ui-session-start")
        StatusBarContrast.refresh(activity, invalidate = true)
        refreshVideoPauseState("ui-session-start")
        PreplayOverlayRecovery.schedule()
        StartupPlaybackBlock.schedule()
        requestUiRefresh()
        if (changed) {
            val owner = java.lang.ref.WeakReference(activity)
            mainHandler.postDelayed({
                if (gUiActive && gCurrentActivity === owner.get()) requestUiRefresh()
            }, 350L)
        }
    }

    internal fun stopPeriodicScan() {
        PauseTopInsets.stop()
        StatusBarContrast.stop()
        StartupPlaybackBlock.onUiStopped()
        PreplayOverlayRecovery.onUiStopped()
        VideoBackground.restore()
        updateHomeTabReserves(null)
        for (layer in homeControlInsets.keys.toList()) forgetHomeControl(layer)
        if (isCnPlayerLayout()) for (pager in homeTabReserves.keys.toList()) pager.removeOnAttachStateChangeListener(homePagerDetach)
        homeTabReserves.clear()
        resetManualSpeed()
        val observer = gUiFocusObserver?.takeIf { it.isAlive } ?: gUiOwner?.get()?.window?.decorView?.viewTreeObserver
        gUiFocusListener?.let { if (observer?.isAlive == true) observer.removeOnWindowFocusChangeListener(it) }
        gUiFocusObserver = null
        gUiFocusListener = null
        gUiActive = false
        pauseRecovery.stop()
        clearNativeSpeedHold()
        cancelDefaultSpeedApply()
        cancelVideoStateRefresh()
        pauseUiRetry?.let { mainHandler.removeCallbacks(it) }
        pauseUiRetry = null
        gUiFrameRoot?.get()?.removeCallbacks(gUiFrameTask)
        mainHandler.removeCallbacks(gUiFrameTask)
        gUiFrameRoot = null
        gUiScheduled = false
        gUiFullRefresh = false
        gUiPendingRoots.clear()
        val guards = gUiDrawGuards.values.toList()
        for (guard in guards) guard.run()
        gUiDrawGuards.clear()
        gVideoScrolling.clear()
        gPlaybackControlTouches.clear()
        gPlaybackControlTouchOwner = null
        cancelPendingPause()
    }

    internal fun reapplyOpacityTargets() {
        fun applyViews(control: OpacityControl, views: Collection<View>) {
            for (view in views) if (opacityEnabled(control)) applyOpacity(view, control) else clearOpacity(view, control)
        }
        applyViews(OpacityControl.HOME_TABS, synchronized(gKnownHomeTabViews) { gKnownHomeTabViews.keys.toList() })
        applyViews(OpacityControl.HOME_MENU, synchronized(gKnownHomeMenuViews) { gKnownHomeMenuViews.keys.toList() })
        applyViews(OpacityControl.HOME_SEARCH, synchronized(gKnownHomeSearchViews) { gKnownHomeSearchViews.keys.toList() })
        applyViews(OpacityControl.VIDEO_INFO, synchronized(gKnownVideoInfoViews) { gKnownVideoInfoViews.keys.toList() })
        applyViews(OpacityControl.DANMAKU, synchronized(gKnownDanmakuViews) { gKnownDanmakuViews.keys.toList() })
        applyViews(OpacityControl.FULLSCREEN_WATCH, synchronized(gKnownFullscreenWatchViews) { gKnownFullscreenWatchViews.keys.toList() })
        applyViews(OpacityControl.PROGRESS, synchronized(gUiProgressTargets) { gUiProgressTargets.keys.toList() })
        val series = mutableSetOf<View>()
        synchronized(gKnownFeedSeriesEntryViews) { series.addAll(gKnownFeedSeriesEntryViews.keys) }
        synchronized(gKnownFullSeriesEntryViews) { series.addAll(gKnownFullSeriesEntryViews.keys) }
        synchronized(gKnownSeriesToolbars) { series.addAll(gKnownSeriesToolbars.keys) }
        applyViews(OpacityControl.PLAYER, series)
        val right = synchronized(gKnownRightControlViews) { gKnownRightControlViews.entries.map { it.key to it.value } }
        for ((view, kind) in right) {
            val control = opacityControlForRight(kind)
            if (opacityEnabled(control)) applyOpacity(view, control) else clearOpacity(view, control)
        }
        val basic = synchronized(gSavedViewStates) { gSavedViewStates.keys.toList() }.filter {
            opacityControlForView(it) == OpacityControl.BASIC
        }
        applyViews(OpacityControl.BASIC, basic)
        HomeChannelControls.refresh()
        BottomTabControls.refresh()
    }

    internal fun applyToCurrent() {
        VideoBackground.refresh()
        StatusBarContrast.refresh(invalidate = true)
        AutoFullscreen.refresh()
        reapplyOpacityTargets()
        requestUiRefresh()
    }

    internal fun isWindowedMode(act: Activity?): Boolean {
        if (act == null) return false
        try {
            if (Build.VERSION.SDK_INT >= 24 && act.isInMultiWindowMode) return true
            if (Build.VERSION.SDK_INT >= 26 && act.isInPictureInPictureMode) return true

            if (Build.VERSION.SDK_INT >= 30) {
                val current = act.windowManager.currentWindowMetrics.bounds
                val maximum = act.windowManager.maximumWindowMetrics.bounds
                if (maximum.width() > 0 && maximum.height() > 0) {
                    val widthReduced = current.width().toLong() * 100L < maximum.width().toLong() * 88L
                    val heightReduced = current.height().toLong() * 100L < maximum.height().toLong() * 88L
                    if (widthReduced || heightReduced) return true
                }
            }
        } catch (_: Throwable) {}
        return false
    }

    internal fun isFullscreenPlaybackActivity(act: Activity?, landscapeOnly: Boolean = false): Boolean {
        if (act == null || act.packageName != gPkg || isWindowedMode(act)) return false
        val knownPlayback = FullscreenStatusPolicy.knownPlaybackActivity(act.javaClass.name)
        if (knownPlayback && !landscapeOnly) return true
        val decor = runCatching { act.window.decorView }.getOrNull() ?: return false
        val bounds = android.graphics.Rect()
        val visible = decor.getGlobalVisibleRect(bounds)
        val landscape = act.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ||
            decor.width > 0 && decor.height > 0 && decor.width > decor.height
        if (!visible || !landscape) return false
        return knownPlayback || shortVideoHolderSnapshot().any { (holder, _) ->
            isShortVideoHolderVisible(holder) && isInsideCurrentActivityDecor(shortVideoHolderRoot(holder))
        } || gNames.structuralFullscreenWatch && findFeedViewport(decor) != null
    }

    internal fun shouldShowStatusBarOnPause(act: Activity?): Boolean {
        if (act == null || act !== gCurrentActivity || NativeStatusBarState.creating) return false
        return FullscreenStatusPolicy.shouldShowOnPause(
            gMasterOn, gStatusOn, gStatusPauseShowOn, gVideoPaused,
            isFullscreenPlaybackActivity(act) || currentShortVideoHolder() != null,
            isWindowedMode(act),
        )
    }

    internal fun shouldHideStatusBar(act: Activity? = gCurrentActivity): Boolean {
        if (!gMasterOn || NativeStatusBarState.creating || StatusScreenRules.keepVisible(act) || shouldShowStatusBarOnPause(act)) return false
        val fullscreen = isFullscreenPlaybackActivity(act)
        val domestic = isCnProfile()
        return FullscreenStatusPolicy.shouldHide(
            gMasterOn,
            gStatusOn,
            isWindowedMode(act),
            fullscreen,
            fullscreen && (!domestic || isFullscreenPlaybackActivity(act, landscapeOnly = true)),
            domestic,
        )
    }

    internal fun applyStatusBarPolicy(act: Activity?) {
        if (act == null || NativeStatusBarState.creating) return
        NativeStatusBarState.capture(act)
        if (shouldHideStatusBar(act)) applyCleanTop(act) else showStatusBar(act)
        PauseTopInsets.refresh(act)
        StatusBarContrast.refresh(act)
    }

    internal fun updateSeriesMallTopMargin(act: Activity, statusHidden: Boolean) {
        try {

            val topBarId = act.resources.getIdentifier("is7", "id", gPkg)
            if (topBarId == 0) return
            val topBar = act.findViewById<View>(topBarId) ?: return
            val params = topBar.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            if (statusHidden) {
                synchronized(gSavedTopMargins) {
                    if (!gSavedTopMargins.containsKey(topBar)) gSavedTopMargins[topBar] = params.topMargin
                }
                if (params.topMargin != 0) {
                    params.topMargin = 0
                    topBar.layoutParams = params
                    topBar.requestLayout()
                }
            } else {
                val original = synchronized(gSavedTopMargins) { gSavedTopMargins.remove(topBar) } ?: return
                if (params.topMargin != original) {
                    params.topMargin = original
                    topBar.layoutParams = params
                    topBar.requestLayout()
                }
            }
        } catch (_: Exception) {}
    }

    internal fun refreshOneShortVideoHolder(
        holder: Any,
        configuration: android.content.res.Configuration,
    ) {
        try {
            holder.javaClass.getMethod(gNames.shortConfigMethod, android.content.res.Configuration::class.java)
                .invoke(holder, configuration)
        } catch (_: Throwable) {}
        shortVideoHolderRoot(holder)?.requestLayout()
    }

    internal fun refreshShortVideoWindowLayout(act: Activity) {
        if (act !== gCurrentActivity || act.isFinishing || act.isDestroyed) return
        val configuration = act.resources.configuration
        val holders = LinkedHashSet<Any>()

        for (fragment in shortSeriesFragmentSnapshot().asReversed()) {
            if (activityFromFragment(fragment) !== act) continue
            for (fieldName in gNames.seriesLayoutFields) {
                val view = findFieldValue(fragment, fieldName) as? View ?: continue
                try { view.requestLayout() } catch (_: Throwable) {}
            }
            try {
                val pager = fragment.javaClass.getMethod(gNames.seriesPagerGetter).invoke(fragment) ?: continue
                val holder = pager.javaClass.getMethod(gNames.seriesHolderGetter).invoke(pager) ?: continue
                registerShortVideoHolder(holder)
                holders.add(holder)
            } catch (_: Throwable) {}
        }

        for ((holder, _) in shortVideoHolderSnapshot().asReversed()) {
            if (!isShortVideoHolderVisible(holder) || !isInsideCurrentActivityDecor(shortVideoHolderRoot(holder))) continue
            holders.add(holder)
        }
        for (holder in holders) refreshOneShortVideoHolder(holder, configuration)
    }

    internal fun applyWindowedTop(act: Activity) {
        try {
            val window = act.window ?: return
            val decor = window.decorView

            fun applyOnce() {

                window.clearFlags(
                    WindowManager.LayoutParams.FLAG_FULLSCREEN or
                        WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                )
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                if (Build.VERSION.SDK_INT >= 28) {
                    val attrs = window.attributes
                    attrs.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                    window.attributes = attrs
                }

                if (Build.VERSION.SDK_INT >= 30) {

                    @Suppress("DEPRECATION")
                    decor.systemUiVisibility = decor.systemUiVisibility and
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN.inv() and
                        View.SYSTEM_UI_FLAG_FULLSCREEN.inv() and
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY.inv()
                    applyNavigationBarPolicy(act)
                    window.statusBarColor = Color.TRANSPARENT
                    decor.windowInsetsController?.apply {
                        setSystemBarsAppearance(
                            0,
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                                if (Build.VERSION.SDK_INT >= 35) transparentCaptionBarAppearance() else 0,
                        )
                        var topTypes = WindowInsets.Type.statusBars() or WindowInsets.Type.captionBar()
                        if (Build.VERSION.SDK_INT >= 34) {
                            topTypes = topTypes or WindowInsets.Type.systemOverlays()
                        }
                        hide(topTypes)
                        systemBarsBehavior =
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    }
                } else {

                    @Suppress("DEPRECATION")
                    decor.systemUiVisibility = decor.systemUiVisibility or
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    window.statusBarColor = Color.BLACK
                }
                decor.requestApplyInsets()
                updateSeriesMallTopMargin(act, true)
            }

            applyOnce()

            for (delay in longArrayOf(120L, 360L)) mainHandler.postDelayed({
                if (!act.isFinishing && isWindowedMode(act) && shouldHideStatusBar(act)) {
                    applyOnce()
                    refreshShortVideoWindowLayout(act)
                }
            }, delay)
        } catch (e: Throwable) {
            LogUtil.warn("apply windowed mode failed: $e")
        }
    }

    internal fun reapplyAfterWindowModeChange(
        act: Activity?,
        reason: String,
        refreshLayout: Boolean = true,
    ) {
        if (act == null || !gMasterOn) return
        for (delay in longArrayOf(0L, 180L)) mainHandler.postDelayed({
            if (act !== gCurrentActivity || act.isFinishing || act.isDestroyed) return@postDelayed
            val windowed = isWindowedMode(act)
            if (gLastWindowedMode != windowed) {
                gLastWindowedMode = windowed
                LogUtil.info("window mode -> ${if (windowed) "windowed" else "fullscreen"}, reason=$reason")
            }
            applyStatusBarPolicy(act)
            applyNavigationBarPolicy(act)
            if (refreshLayout) refreshShortVideoWindowLayout(act)
        }, delay)
    }

    internal fun reapplySeriesPageState(
        owner: Any?,
        reason: String,
        refreshLayout: Boolean = true,
    ) {
        val act = owner as? Activity ?: activityFromFragment(owner) ?: return
        reapplyAfterWindowModeChange(act, reason, refreshLayout)
        mainHandler.postDelayed({
            if (act !== gCurrentActivity || act.isFinishing || act.isDestroyed) return@postDelayed
            if (gRestoreControlsOnPause) {
                refreshVideoPauseState("series-window:$reason")
            }
            scanAllWindows()
        }, 80L)
    }

    internal fun applyCleanTop(act: Activity?) {
        if (act == null || NativeStatusBarState.creating || !shouldHideStatusBar(act)) return
        NativeStatusBarState.capture(act)
        if (isWindowedMode(act)) {
            applyWindowedTop(act)
            return
        }
        try {
            val window = act.window ?: return
            val decor = window.decorView

            if (Build.VERSION.SDK_INT >= 30) {
                applyNavigationBarPolicy(act)
            }
            if (Build.VERSION.SDK_INT >= 28) {
                val attrs = window.attributes
                attrs.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                window.attributes = attrs
            }

            window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
            if (Build.VERSION.SDK_INT >= 29) {
                runCatching { window.isStatusBarContrastEnforced = false }
            }
            window.addFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN or
                    WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
            )
            window.statusBarColor = Color.TRANSPARENT

            if (Build.VERSION.SDK_INT >= 30) {
                decor.windowInsetsController?.apply {
                    setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)
                    var topTypes = WindowInsets.Type.statusBars() or WindowInsets.Type.captionBar()
                    if (Build.VERSION.SDK_INT >= 34) topTypes = topTypes or WindowInsets.Type.systemOverlays()
                    hide(topTypes)
                    systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }

            @Suppress("DEPRECATION")
            decor.systemUiVisibility = decor.systemUiVisibility or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            decor.requestApplyInsets()
            updateSeriesMallTopMargin(act, true)
        } catch (_: Exception) {}
    }
    internal fun showStatusBar(act: Activity?) {
        if (act == null || NativeStatusBarState.creating) return
        try {
            NativeStatusBarState.capture(act)
            applyNavigationBarPolicy(act)
            val keepVisible = StatusScreenRules.keepVisible(act)
            val paused = shouldShowStatusBarOnPause(act)
            NativeStatusBarState.restore(act, forceVisible = keepVisible || paused,
                transparentOverlay = paused && !keepVisible && isFullscreenPlaybackActivity(act, landscapeOnly = true))
            updateSeriesMallTopMargin(act, false)
            StatusBarContrast.refresh(act)
        } catch (error: Exception) {
            LogUtil.warn("原生顶部状态恢复失败: ${error.javaClass.simpleName}: ${error.message}")
        }
    }

    internal fun applyNavigationBarPolicy(act: Activity?) {
        if (act == null || NativeStatusBarState.creating) return
        val hidden = NavigationBarPolicy.shouldHide(gMasterOn, gNavBarOff, isWindowedMode(act),
            isFullscreenPlaybackActivity(act, landscapeOnly = true))
        try {
            NavigationBarLayout.apply(act, hidden)
        } catch (error: Throwable) {
            LogUtil.error("系统导航栏策略应用失败 | activity=${act.javaClass.name} | hidden=$hidden", error)
        }
    }

    internal fun qualityNoticeBlockingEnabled(): Boolean {
        return gMasterOn && gMaxQualityOn && gHideQualityNoticeOn
    }

    internal fun isKnownQualityNoticeView(view: View?): Boolean {
        if (view == null) return false
        return synchronized(gKnownQualityNoticeViews) { gKnownQualityNoticeViews.containsKey(view) } ||
            synchronized(gQualityNoticeInlineViews) { gQualityNoticeInlineViews.containsKey(view) }
    }

    internal fun stopQualityNoticeView(view: View?, textField: java.lang.reflect.Field? = null) {
        if (view == null) return
        try {
            view.javaClass.declaredFields.filter { android.animation.Animator::class.java.isAssignableFrom(it.type) }.forEach { field ->
                try {
                    field.isAccessible = true
                    (field.get(view) as? android.animation.Animator)?.cancel()
                } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
        synchronized(gKnownQualityNoticeViews) { gKnownQualityNoticeViews[view] = true }
        rememberViewState(view)
        setModuleVisibility(view, View.GONE)
        try {
            val textView = textField?.get(view) as? View
            if (textView != null) {
                synchronized(gKnownQualityNoticeViews) { gKnownQualityNoticeViews[textView] = true }
                rememberViewState(textView)
                setModuleVisibility(textView, View.GONE)
            }
        } catch (_: Throwable) {}
    }

    internal fun beginAutomaticQualitySwitch(resolution: Any?, source: String) {
        if (!qualityNoticeBlockingEnabled()) return
        gLastQualityNoticeResolution = try { resolution?.toString() ?: "unknown" } catch (_: Throwable) { "unknown" }
        LogUtil.info("自动最高画质切换开始 | profile=${gNames.profileId} | source=$source | resolution=$gLastQualityNoticeResolution")
    }

    internal fun markAutomaticQualitySwitchSuccess(resolution: Any?, source: String) {
        beginAutomaticQualitySwitch(resolution, source)
        LogUtil.info("自动最高画质切换成功 | profile=${gNames.profileId} | source=$source | resolution=$gLastQualityNoticeResolution")
    }

    internal fun resolutionRank(resolution: Any?): Int {
        if (resolution == null) return Int.MIN_VALUE
        val enumName = try { (resolution as? Enum<*>)?.name ?: "" } catch (_: Throwable) { "" }
        val text = try { (enumName + " " + resolution.toString()).lowercase() } catch (_: Throwable) { enumName.lowercase() }
        if ("auto" in text || "undefine" in text) return Int.MIN_VALUE

        return when {
            "eightk" in text || "8k" in text -> 8000
            "fourk" in text || "4k" in text || "2160" in text -> 4000
            "twok" in text || "2k" in text || "1440" in text -> 2000
            "extremelyhighplus" in text || "1080p+" in text -> 1081
            "extremelyhigh" in text || "1080" in text -> 1080
            "superhigh" in text || "720" in text -> 720
            "h_high" in text || "540" in text -> 540

            enumName.equals("High", true) || " 480p" in " $text" -> 480
            "l_standard" in text || "240" in text -> 240
            "standard" in text || "360" in text -> 360
            else -> {

                try {
                    val m = resolution.javaClass.methods.firstOrNull { it.name == "getIndex" && it.parameterCount == 0 }
                    ((m?.invoke(resolution) as? Number)?.toInt() ?: 0) - 10000
                } catch (_: Throwable) { -10000 }
            }
        }
    }

    internal fun findHighestResolution(model: Any?): Any? {
        if (model == null) return null
        return try {
            val getter = model.javaClass.methods.firstOrNull {
                it.name == "getSupportResolutions" && it.parameterCount == 0
            } ?: return null
            val array = getter.invoke(model) ?: return null
            val count = java.lang.reflect.Array.getLength(array)
            var best: Any? = null
            var bestRank = Int.MIN_VALUE
            for (i in 0 until count) {
                val r = java.lang.reflect.Array.get(array, i) ?: continue
                val rank = resolutionRank(r)
                if (rank > bestRank) {
                    bestRank = rank
                    best = r
                }
            }
            best
        } catch (e: Throwable) {
            LogUtil.warn("最高画质：读取支持清晰度失败: $e")
            null
        }
    }

    internal fun rememberAndApplyHighestResolution(engine: Any?, model: Any?) {
        if (engine == null || model == null) return
        val highest = findHighestResolution(model) ?: return
        try {
            gEngineMaxResolution[engine] = highest
            LogUtil.info("最高画质：检测到 ${highest} rank=${resolutionRank(highest)}")
        } catch (_: Throwable) {}
        if (!gMasterOn || !gMaxQualityOn) return
        try {
            val method = engine.javaClass.methods.firstOrNull {
                it.name == "configResolution" && it.parameterCount == 1 &&
                    it.parameterTypes[0].isInstance(highest)
            } ?: return
            beginAutomaticQualitySwitch(highest, "engine-configResolution")
            method.invoke(engine, highest)
            LogUtil.incr("maxQualityApply")
            markAutomaticQualitySwitchSuccess(highest, "engine-configResolution")
        } catch (e: Throwable) {
            LogUtil.warn("最高画质：应用失败: $e")
        }
    }

    internal fun applyHighestViaController(controller: Any?, highest: Any?): Boolean {
        if (controller == null || highest == null || gNames.resolutionApplyMethod.isBlank()) return false
        return try {
            var clazz: Class<*>? = controller.javaClass
            var target: java.lang.reflect.Method? = null
            while (clazz != null && target == null) {
                target = clazz.declaredMethods.firstOrNull {
                    it.name == gNames.resolutionApplyMethod && it.parameterCount == 1 &&
                        it.parameterTypes[0].isInstance(highest)
                }?.apply { isAccessible = true }
                clazz = clazz.superclass
            }
            if (target == null) return false
            beginAutomaticQualitySwitch(highest, "controller-${gNames.resolutionApplyMethod}")
            target.invoke(controller, highest)
            LogUtil.info("最高画质：原生控制器 ${gNames.resolutionApplyMethod}($highest)")
            LogUtil.incr("maxQualityNativeApply")
            markAutomaticQualitySwitchSuccess(highest, "controller-${gNames.resolutionApplyMethod}")
            true
        } catch (e: Throwable) {
            LogUtil.warn("最高画质：原生控制器应用失败: $e")
            false
        }
    }

    internal fun applyHighestToKnownEngines() {
        if (!gMasterOn || !gMaxQualityOn) return

        val controllers = try {
            synchronized(gControllerMaxResolution) { gControllerMaxResolution.entries.map { it.key to it.value } }
        } catch (_: Throwable) { emptyList() }
        for ((controller, highest) in controllers) applyHighestViaController(controller, highest)

        val engines = try {
            synchronized(gEngineMaxResolution) { gEngineMaxResolution.entries.map { it.key to it.value } }
        } catch (_: Throwable) { emptyList() }
        for ((engine, highest) in engines) {
            try {
                val method = engine.javaClass.methods.firstOrNull {
                    it.name == "configResolution" && it.parameterCount == 1 &&
                        it.parameterTypes[0].isInstance(highest)
                } ?: continue
                beginAutomaticQualitySwitch(highest, "known-engine-configResolution")
                method.invoke(engine, highest)
                LogUtil.incr("maxQualityApply")
                markAutomaticQualitySwitchSuccess(highest, "known-engine-configResolution")
            } catch (_: Throwable) {}
        }
    }

    internal fun recoverySafetyRiskActive(): Boolean {
        val hiddenRightControls = listOf(
            gRightAuthorOn,
            gRightLikeOn,
            gRightCommentOn,
            gRightFavoriteOn,
            gRightShareOn,
            gRightRelatedOn,
        ).count { it }
        val bottomChoices = BottomTabControls.choices()
        val allBottomBlocked = gBottomTabsIndividual && bottomChoices.isNotEmpty() &&
            bottomChoices.all { it.key in gHiddenBottomTabs }
        val controlsHidden = gControlOn || gPlayerOn || gBottomTabsOn || allBottomBlocked || hiddenRightControls >= 4
        return gMasterOn && controlsHidden && !gRestoreControlsOnPause && !gNotificationMenuOn
    }

    internal fun onRecoverySafetyActivityStarted(act: Activity?) {
        val wasBackgrounded = gRecoverySafetyAppBackgrounded
        gRecoverySafetyStartedActivityCount++
        gRecoverySafetyAppBackgrounded = false
        if (wasBackgrounded) {
            gRecoverySafetyWarningIgnored = false
            gRecoverySafetyStartupCheckDone = false
            gRecoverySafetyStartupCheckScheduled = false
        }
        scheduleRecoverySafetyStartupCheck(act)
    }

    internal fun onRecoverySafetyActivityStopped() {
        gRecoverySafetyStartedActivityCount = (gRecoverySafetyStartedActivityCount - 1).coerceAtLeast(0)
        if (gRecoverySafetyStartedActivityCount != 0) return
        mainHandler.postDelayed({
            if (gRecoverySafetyStartedActivityCount == 0) gRecoverySafetyAppBackgrounded = true
        }, 800L)
    }

    internal fun scheduleRecoverySafetyStartupCheck(act: Activity?) {
        if (gRecoverySafetyStartupCheckDone || gRecoverySafetyStartupCheckScheduled || act == null) return
        gRecoverySafetyStartupCheckScheduled = true
        mainHandler.postDelayed({
            gRecoverySafetyStartupCheckScheduled = false
            if (gRecoverySafetyStartupCheckDone) return@postDelayed
            val current = gCurrentActivity ?: act
            if (current.isFinishing || (Build.VERSION.SDK_INT >= 17 && current.isDestroyed)) return@postDelayed
            gRecoverySafetyStartupCheckDone = true
            showRecoverySafetyWarning(current)
        }, 1200L)
    }

    internal fun showRecoverySafetyWarning(act: Activity?) {
        if (DexBootstrap.scanPromptPending()) return
        if (!recoverySafetyRiskActive() || gRecoverySafetyDialogShowing || gRecoverySafetyWarningIgnored ||
            act == null || act.isFinishing || (Build.VERSION.SDK_INT >= 17 && act.isDestroyed)) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { showRecoverySafetyWarning(act) }
            return
        }
        gRecoverySafetyDialogShowing = true
        try {
            val p = panelPalette(act)
            val dialog = SmoothDialog(act)
            var enablingRecovery = false
            val root = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(act, 22f), dp(act, 22f), dp(act, 22f), dp(act, 18f))
                background = roundedBg(act, p.page, 26f, p.divider, 1f)
            }
            root.addView(TextView(act).apply {
                text = "安全提醒"
                textSize = 20f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(p.text)
                includeFontPadding = false
            })
            root.addView(TextView(act).apply {
                text = "你没有开启可以恢复控件的功能，会导致无法切换界面。"
                textSize = 14f
                setTextColor(p.textSecondary)
                includeFontPadding = false
                setLineSpacing(0f, 1.12f)
                setPadding(0, dp(act, 10f), 0, dp(act, 20f))
            })
            val buttons = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val ignore = TextView(act).apply {
                text = "朕不听"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(p.text)
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                background = roundedBg(act, p.surfaceAlt, 15f)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    gRecoverySafetyWarningIgnored = true
                    dialog.dismiss()
                }
            }
            val enable = TextView(act).apply {
                text = "开启"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                background = roundedBg(act, p.accent, 15f)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    enablingRecovery = true
                    dialog.dismissAfter {
                        gRecoverySafetyWarningIgnored = false
                        gRestoreControlsOnPause = true
                        savePref("restore_controls_pause", true)
                        refreshVideoPauseState("safety-warning-enabled", gVideoPaused)
                        applyToCurrent()
                        LogUtil.info("保底提醒：已自动开启暂停恢复控件")
                    }
                }
            }
            buttons.addView(ignore, LinearLayout.LayoutParams(0, dp(act, 48f), 1f).apply {
                marginEnd = dp(act, 6f)
            })
            buttons.addView(enable, LinearLayout.LayoutParams(0, dp(act, 48f), 1f).apply {
                marginStart = dp(act, 6f)
            })
            root.addView(buttons, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
            dialog.setContentView(root)
            dialog.setCanceledOnTouchOutside(true)
            dialog.setOnDismissListener {
                gRecoverySafetyDialogShowing = false
                if (!enablingRecovery && recoverySafetyRiskActive()) gRecoverySafetyWarningIgnored = true
            }
            dialog.configureWindow(widthFraction = 0.86f, dimAmount = 0.56f)
            dialog.show()
        } catch (e: Throwable) {
            gRecoverySafetyDialogShowing = false
            LogUtil.error("保底提醒", e)
        }
    }

    internal fun notificationMenuTitle(packageName: String): String =
        if (packageName == TargetNames.OVERSEA_PACKAGE) "国际版菜单" else "国版菜单"

    internal fun createNotification(ctx: Context) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!gNotificationMenuOn) {
                nm.cancel(9999)
                return
            }
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("lspilot_toggle", notificationMenuTitle(ctx.packageName), NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null) })
            val flag = if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE else PendingIntent.FLAG_UPDATE_CURRENT
            fun pi(code: Int, action: String) = PendingIntent.getBroadcast(ctx, code, Intent(action).apply { setPackage(gPkg); addFlags(Intent.FLAG_RECEIVER_FOREGROUND) }, flag)
            val n = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(ctx, "lspilot_toggle") else @Suppress("DEPRECATION") android.app.Notification.Builder(ctx)
            n.setContentTitle(notificationMenuTitle(ctx.packageName)); n.setContentText(if (gMasterOn) "已启用" else "已停用"); n.setSmallIcon(android.R.drawable.ic_menu_view); n.setOngoing(true)
            n.setContentIntent(pi(9999, "$gPkg.LSPilot.TOGGLE"))
            n.addAction(android.R.drawable.ic_menu_view, if (gMasterOn) "隐藏" else "显示", pi(10001, "$gPkg.LSPilot.TOGGLE"))
            n.addAction(android.R.drawable.ic_menu_edit, "面板", pi(10002, "$gPkg.LSPilot.OPEN_PANEL"))
            n.addAction(android.R.drawable.ic_menu_close_clear_cancel, "重启", pi(10003, "$gPkg.LSPilot.RESTART"))
            nm.notify(9999, n.build())
        } catch (e: Exception) { LogUtil.error("通知", e) }
    }
    internal fun ensureReceiver(ctx: Context) {
        if (gReceiverRegistered) return
        try {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    try { when (intent.action) { "$gPkg.LSPilot.TOGGLE" -> doToggle(ctx); "$gPkg.LSPilot.OPEN_PANEL" -> openPanel(); "$gPkg.LSPilot.RESTART" -> restartApp(ctx) } } catch (e: Exception) { LogUtil.error("receiver", e) }
                }
            }
            val filter = IntentFilter("$gPkg.LSPilot.TOGGLE").apply { addAction("$gPkg.LSPilot.OPEN_PANEL"); addAction("$gPkg.LSPilot.RESTART") }
            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else ctx.registerReceiver(receiver, filter)
            gReceiverRegistered = true
        } catch (e: Exception) { LogUtil.error("receiver", e) }
    }
    @Volatile internal var gMasterRestorePending = false
    private var gMasterRestoreApplying = false
    private var gMasterSwitchRevision = 0L

    internal fun restoreMasterDisabledUi(activity: Activity, reason: String) {
        if (gMasterOn || gMasterRestoreApplying || activity.isFinishing || activity.isDestroyed || activity !== gCurrentActivity) return
        gMasterRestoreApplying = true
        try {
            PauseTopInsets.stop()
            HistoryEditLayout.stop()
            StatusScreenRules.stopWatching()
            showStatusBar(activity)
            restoreNativeBottomWindowColor(activity)
            restoreWatchPlayerForComment()
            restoreShortVideoNativeControls()
            restoreAllSavedViews()
            restoreRefreshAccessories()
            restoreFeedSeriesEntryBars(false)
            restoreKnownSeriesBarsForPause()
            setVideoToolbarsVisible(true)
            val decor = activity.window.decorView
            scanTreeRestore(decor)
            scanTreePlayerRestore(decor)
            scanTreeProgressRestore(decor)
            refreshRightControlVisibility()
            forceRestoreBottomChrome(reason)
            forceRestoreBottomNavTree()
            refreshShortVideoWindowLayout(activity)
            restoreNativePagerLayouts()
            restoreNativeSeriesProgressLayout()
            showStatusBar(activity)
            applyNavigationBarPolicy(activity)
            decor.requestLayout()
            decor.requestApplyInsets()
            gMasterRestorePending = !activity.hasWindowFocus()
            LogUtil.info("总开关关闭：原生界面恢复 | reason=$reason | focus=${activity.hasWindowFocus()}")
        } catch (error: Throwable) {
            gMasterRestorePending = true
            LogUtil.error("总开关关闭恢复失败", error)
        } finally {
            gMasterRestoreApplying = false
        }
    }

    internal fun setMasterEnabled(enabled: Boolean, ctx: Context?, reason: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { setMasterEnabled(enabled, ctx, reason) }
            return
        }
        gMasterOn = enabled
        AutoClose.refresh()
        VideoBackground.refresh()
        StartupPlaybackBlock.refreshAudio()
        AutoFullscreen.refresh()
        savePref("master_on", enabled)
        val revision = ++gMasterSwitchRevision
        gMasterRestorePending = !enabled
        cancelPendingPause()
        if (!enabled) clearNativeSpeedHold()
        val activity = gCurrentActivity
        if (!enabled && activity != null) {
            restoreMasterDisabledUi(activity, reason)
            val owner = java.lang.ref.WeakReference(activity)
            for (delay in longArrayOf(80L, 240L, 480L)) mainHandler.postDelayed({
                val current = owner.get()
                if (!gMasterOn && revision == gMasterSwitchRevision && current != null && current === gCurrentActivity) {
                    restoreMasterDisabledUi(current, "$reason/settled")
                }
            }, delay)
        } else if (enabled) {
            val paused = detectPausedFromShortVideoHolders() ?: detectPausedFromVideoLayers()
            if (paused != null) setVideoPaused(paused, "master-enabled")
            if (gRestoreControlsOnPause && gVideoPaused) restoreAllControls(force = true)
            activity?.let {
                applyStatusBarPolicy(it)
                applyNavigationBarPolicy(it)
            }
            if (gDefaultSpeedOn) scheduleDefaultSpeedApply("master-enabled")
        }
        val notificationContext = ctx?.applicationContext ?: appCtx ?: activity?.applicationContext
        if (notificationContext != null) createNotification(notificationContext)
        applyToCurrent()
        LogUtil.info("总开关 → $enabled | source=$reason")
    }

    internal fun doToggle(ctx: Context) {
        setMasterEnabled(!gMasterOn, ctx, "notification")
    }
    internal fun restartApp(ctx: Context) { try { val i = ctx.packageManager.getLaunchIntentForPackage(gPkg); if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK); ctx.startActivity(i) }; mainHandler.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 1000) } catch (_: Exception) {} }

    internal fun safeRgb(r: Int, g: Int, b: Int): Int = Color.rgb(r, g, b)
    internal fun transparentCaptionBarAppearance(): Int = try {
        WindowInsetsController::class.java.getField("APPEARANCE_TRANSPARENT_CAPTION_BAR_BACKGROUND").getInt(null)
    } catch (_: Throwable) {
        0
    }

    internal fun safeArgb(a: Int, r: Int, g: Int, b: Int): Int = Color.argb(a, r, g, b)
    internal fun dp(ctx: Context, value: Float): Int = (value * ctx.resources.displayMetrics.density + 0.5f).toInt()

    internal fun panelPalette(ctx: Context): PanelPalette {
        val night = ((ctx.resources.configuration.uiMode and 0x30) == 0x20)
        gIsNight = night
        return if (night) {
            PanelPalette(
                page = safeRgb(15, 17, 20),
                surface = safeRgb(25, 28, 32),
                surfaceAlt = safeRgb(35, 39, 45),
                text = safeRgb(245, 247, 250),
                textSecondary = safeRgb(167, 175, 186),
                accent = safeRgb(255, 107, 74),
                accentSoft = safeRgb(52, 35, 31),
                divider = safeArgb(30, 255, 255, 255),
                switchOffThumb = safeRgb(210, 214, 220),
                switchOffTrack = safeRgb(84, 90, 99),
                switchOnTrack = safeRgb(151, 72, 55),
            )
        } else {
            PanelPalette(
                page = safeRgb(246, 247, 249),
                surface = safeRgb(255, 255, 255),
                surfaceAlt = safeRgb(241, 243, 246),
                text = safeRgb(23, 25, 28),
                textSecondary = safeRgb(91, 99, 111),
                accent = safeRgb(255, 90, 60),
                accentSoft = safeRgb(255, 237, 232),
                divider = safeArgb(20, 0, 0, 0),
                switchOffThumb = safeRgb(247, 247, 248),
                switchOffTrack = safeRgb(194, 199, 206),
                switchOnTrack = safeRgb(255, 168, 150),
            )
        }
    }

    internal fun roundedBg(ctx: Context, color: Int, radiusDp: Float, strokeColor: Int? = null, strokeDp: Float = 0f): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(ctx, radiusDp).toFloat()
            if (strokeColor != null && strokeDp > 0f) setStroke(dp(ctx, strokeDp), strokeColor)
        }
    }

    internal fun styleSwitch(sw: Switch, p: PanelPalette) {
        try {
            val states = arrayOf(
                intArrayOf(android.R.attr.state_checked),
                intArrayOf(-android.R.attr.state_checked),
            )
            sw.thumbTintList = ColorStateList(states, intArrayOf(p.accent, p.switchOffThumb))
            sw.trackTintList = ColorStateList(states, intArrayOf(p.switchOnTrack, p.switchOffTrack))
        } catch (_: Throwable) {

        }
    }

    internal fun makePanelRow(
        ctx: Context,
        title: String,
        description: String,
        checked: Boolean,
        p: PanelPalette,
        emphasis: Boolean = false,
        hasSubmenu: Boolean = false,
    ): Pair<LinearLayout, Switch> {
        return PanelUi.row(ctx, title, description, checked, p, emphasis, hasSubmenu)
    }

    internal fun showOpacityEditor(act: Activity, p: PanelPalette, control: OpacityControl, onSaved: () -> Unit) {
        try {
            val dialog = SmoothDialog(act)
            val channelsEditor = control == OpacityControl.HOME_TABS
            val sheet = PanelSheet(act, p, if (channelsEditor) "首页频道" else "${control.label}透明度",
                if (channelsEditor) "开启即屏蔽 · 已屏蔽频道暂停也不恢复" else "独立设置当前控件，不影响其他隐藏项")
            val body = sheet.content
            if (channelsEditor) {
                scanTreeHomeCompact(act.window.decorView)
                val (individualRow, individualSwitch) = makePanelRow(act, "逐个屏蔽频道", "关闭后不再应用下方的屏蔽名单",
                    gHomeChannelsIndividual, p)
                body.addView(individualRow)
                val choices = HomeChannelControls.choices()
                val channelGroup = PanelSection(act, "屏蔽名单", p, true)
                body.addView(channelGroup, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(act, 12f) })
                val channelRows = ArrayList<Pair<LinearLayout, Switch>>()
                if (choices.isEmpty()) channelGroup.addSetting(PanelUi.text(act,
                    "尚未发现频道。请先返回首页加载，再打开本菜单。", 12f, p.textSecondary).apply {
                    setPadding(dp(act, 8f), dp(act, 12f), dp(act, 8f), dp(act, 12f))
                }) else for (channel in choices) {
                    val (row, toggle) = makePanelRow(act, channel.title, "", channel.key in gHiddenHomeChannels, p)
                    toggle.setOnCheckedChangeListener { _, hidden ->
                        gHiddenHomeChannels = if (hidden) gHiddenHomeChannels + channel.key else gHiddenHomeChannels - channel.key
                        gHomeChannelSelectionReady = true
                        gPrefs?.edit()?.putString(HOME_CHANNEL_BLOCKED_PREF, HomeChannelPolicy.encode(gHiddenHomeChannels))?.apply()
                        channelGroup.refreshSummary()
                        scanTreeHomeCompact(act.window.decorView)
                        applyToCurrent()
                    }
                    row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
                    channelGroup.addSetting(row, toggle)
                    channelRows.add(row to toggle)
                }
                fun refreshChannels() {
                    channelRows.forEach { (row, toggle) ->
                        row.isEnabled = individualSwitch.isChecked
                        row.alpha = if (individualSwitch.isChecked) 1f else 0.45f
                        toggle.isEnabled = individualSwitch.isChecked
                    }
                }
                individualSwitch.setOnCheckedChangeListener { _, enabled ->
                    gHomeChannelsIndividual = enabled
                    savePref(HOME_CHANNEL_MODE_PREF, enabled)
                    refreshChannels()
                    scanTreeHomeCompact(act.window.decorView)
                    applyToCurrent()
                }
                individualRow.setOnClickListener { individualSwitch.isChecked = !individualSwitch.isChecked }
                refreshChannels()
                body.addView(PanelUi.text(act, "播放时整栏按隐藏开关处理；开启暂停恢复后显示未勾选频道，已勾选频道仍隐藏。",
                    12f, p.textSecondary).apply {
                    setPadding(dp(act, 4f), dp(act, 12f), dp(act, 4f), dp(act, 4f))
                })
            }
            val opacityGroup = PanelSection(act, if (channelsEditor) "频道栏透明度" else "透明显示", p, !channelsEditor)
            body.addView(opacityGroup, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { if (channelsEditor) topMargin = dp(act, 16f) })
            val (modeRow, modeSwitch) = makePanelRow(act, "透明显示",
                if (channelsEditor) "仅调整整条频道栏，已屏蔽的频道不会出现" else "保留可点击区域，使用下方设置的透明度",
                ControlOpacityStore.isEnabled(control), p)
            opacityGroup.addSetting(modeRow, modeSwitch)
            val sliderCard = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBg(act, p.surfaceAlt, 14f)
                setPadding(dp(act, 14f), dp(act, 12f), dp(act, 14f), dp(act, 12f))
            }
            val value = PanelUi.text(act, "", 13f, p.text, true)
            sliderCard.addView(value)
            val slider = SeekBar(act).apply {
                max = 100
                progress = ControlOpacityStore.percentage(control)
                minimumHeight = dp(act, 48f)
                progressTintList = ColorStateList.valueOf(p.accent)
                thumbTintList = ColorStateList.valueOf(p.accent)
                contentDescription = "${control.label}透明度"
            }
            sliderCard.addView(slider, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
            opacityGroup.addSetting(sliderCard)
            fun refreshEditor() {
                slider.isEnabled = modeSwitch.isChecked
                sliderCard.alpha = if (modeSwitch.isChecked) 1f else 0.45f
                value.text = "不透明度  ${slider.progress}%"
                opacityGroup.refreshSummary()
            }
            slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        ControlOpacityStore.setPercentage(gPrefs, control, progress)
                        value.text = "不透明度  $progress%"
                        applyToCurrent()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
            modeSwitch.setOnCheckedChangeListener { _, enabled ->
                ControlOpacityStore.setEnabled(gPrefs, control, enabled)
                refreshEditor()
                applyToCurrent()
            }
            modeRow.setOnClickListener { modeSwitch.isChecked = !modeSwitch.isChecked }
            sheet.setAction { dialog.dismissAfter(onSaved) }
            refreshEditor()
            dialog.setContentView(sheet)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.90f, heightFraction = if (channelsEditor) 0.82f else 0.62f, dimAmount = 0.66f)
            dialog.show()
        } catch (e: Throwable) {
            LogUtil.error("透明度设置", e)
        }
    }

    internal fun showStatusBarEditor(act: Activity, p: PanelPalette) {
        try {
            val dialog = SmoothDialog(act)
            val sheet = PanelSheet(act, p, "隐藏状态栏", "暂停行为与按界面例外 · 开启即保留")
            val body = sheet.content
            val group = PanelSection(act, "暂停行为", p, true)
            body.addView(group, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
            val (pauseRow, pauseSwitch) = makePanelRow(
                act,
                "暂停时显示状态栏",
                "开启后，播放时继续隐藏，暂停视频时显示状态栏",
                gStatusPauseShowOn,
                p,
            )
            group.addSetting(pauseRow, pauseSwitch)
            pauseSwitch.setOnCheckedChangeListener { _, enabled ->
                gStatusPauseShowOn = enabled
                savePref(STATUS_PAUSE_SHOW_PREF, enabled)
                refreshVideoPauseState("status-pause-switch")
                applyStatusBarPolicy(act)
                group.refreshSummary()
            }
            pauseRow.setOnClickListener { pauseSwitch.isChecked = !pauseSwitch.isChecked }
            body.addView(PanelUi.text(act, "仅在“隐藏状态栏”开启、当前页面存在可见视频时生效；分屏和小窗不强制显示。", 12f, p.textSecondary).apply {
                setPadding(dp(act, 4f), dp(act, 14f), dp(act, 4f), dp(act, 4f))
            })
            StatusScreenEditor.populate(act, sheet, p)
            sheet.setAction { dialog.dismiss() }
            dialog.setContentView(sheet)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.84f, dimAmount = 0.66f)
            dialog.show()
        } catch (e: Throwable) {
            LogUtil.error("状态栏扩展设置", e)
        }
    }

    internal fun showDefaultSpeedEditor(act: Activity, p: PanelPalette, onSelected: (Float) -> Unit) {
        try {
            val dialog = SmoothDialog(act)
            val root = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(act, 18f), dp(act, 18f), dp(act, 18f), dp(act, 16f))
                background = roundedBg(act, p.page, 26f, p.divider, 1f)
            }
            root.addView(TextView(act).apply {
                text = "默认倍速"
                textSize = 20f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(p.text)
                includeFontPadding = false
            })
            root.addView(TextView(act).apply {
                text = "选择后立即生效，并记住为以后播放的默认速度"
                textSize = 11.5f
                setTextColor(p.textSecondary)
                includeFontPadding = false
                setPadding(0, dp(act, 6f), 0, dp(act, 10f))
            })

            DEFAULT_SPEED_OPTIONS.forEach { speed ->
                val selected = kotlin.math.abs(speed - gDefaultSpeed) < 0.001f
                val row = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(act, 15f), dp(act, 12f), dp(act, 15f), dp(act, 12f))
                    background = roundedBg(act, if (selected) p.accentSoft else p.surfaceAlt, 16f)
                    minimumHeight = dp(act, 50f)
                }
                row.addView(TextView(act).apply {
                    text = formatSpeed(speed)
                    textSize = 15f
                    setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (selected) p.accent else p.text)
                    includeFontPadding = false
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(TextView(act).apply {
                    text = if (selected) "✓" else ""
                    textSize = 18f
                    setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                    setTextColor(p.accent)
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                }, LinearLayout.LayoutParams(dp(act, 30f), ViewGroup.LayoutParams.WRAP_CONTENT))
                row.setOnClickListener {
                    saveDefaultSpeedValue(speed)

                    if (!gDefaultSpeedOn) {
                        gDefaultSpeedOn = true
                        savePref(DEFAULT_SPEED_PREF, true)
                    }
                    onSelected(speed)
                    dialog.dismissAfter {
                        scheduleDefaultSpeedApply("menu-select")
                        Toast.makeText(act, "默认倍速已设为 ${formatSpeed(speed)}", Toast.LENGTH_SHORT).show()
                    }
                }
                root.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(act, 7f)
                })
            }

            val (manualRow, manualSwitch) = makePanelRow(
                act, "长按手势优先", "长按边缘加速时跟随红果原生手势，不强制固定默认倍速；松手后恢复默认速度。",
                gManualSpeedPriority, p,
            )
            manualSwitch.setOnCheckedChangeListener { _, enabled ->
                gManualSpeedPriority = enabled
                savePref(MANUAL_SPEED_PRIORITY_PREF, enabled)
                if (!enabled) scheduleDefaultSpeedApply("manual-priority-off")
            }
            manualRow.setOnClickListener { manualSwitch.isChecked = !manualSwitch.isChecked }
            root.addView(manualRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(act, 14f) })
            val scroll = ScrollView(act).apply {
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                background = roundedBg(act, p.page, 26f, p.divider, 1f)
                addView(root)
            }
            root.background = null
            dialog.setContentView(scroll)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.82f, heightFraction = 0.84f, dimAmount = 0.60f)
            dialog.show()
        } catch (e: Throwable) {
            LogUtil.error("默认倍速编辑", e)
        }
    }

    internal fun downloadLimitSummary(): String {
        val (episode, series, total) = currentDownloadLimitValues()
        return "单日集数 $episode  ·  单日剧数 $series  ·  总缓存 $total"
    }

    internal fun showDownloadLimitEditor(act: Activity, p: PanelPalette, onSaved: () -> Unit) {
        try {
            val (episodeNow, seriesNow, totalNow) = currentDownloadLimitValues()
            val dialog = SmoothDialog(act)

            val root = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(act, 18f), dp(act, 18f), dp(act, 18f), dp(act, 16f))
                background = roundedBg(act, p.page, 26f, p.divider, 1f)
            }
            root.addView(TextView(act).apply {
                text = "自定义下载限制"
                textSize = 20f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(p.text)
                includeFontPadding = false
            })
            root.addView(TextView(act).apply {
                text = "默认 99999。测试时可以改成 2、3 等小数值。"
                textSize = 11.5f
                setTextColor(p.textSecondary)
                includeFontPadding = false
                setPadding(0, dp(act, 6f), 0, dp(act, 12f))
            })

            fun field(label: String, value: Int): EditText {
                root.addView(TextView(act).apply {
                    text = label
                    textSize = 12f
                    setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                    setTextColor(p.textSecondary)
                    includeFontPadding = false
                    setPadding(dp(act, 2f), dp(act, 7f), 0, dp(act, 5f))
                })
                return EditText(act).apply {
                    setText(value.toString())
                    textSize = 15f
                    setTextColor(p.text)
                    setHintTextColor(p.textSecondary)
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER
                    setSingleLine(true)
                    setSelectAllOnFocus(true)
                    setPadding(dp(act, 13f), 0, dp(act, 13f), 0)
                    background = roundedBg(act, p.surfaceAlt, 12f, p.divider, 1f)
                    root.addView(this, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(act, 48f),
                    ))
                }
            }

            val episodeField = field("单日最大下载集数", episodeNow)
            val seriesField = field("单日最大下载剧数", seriesNow)
            val totalField = field("总缓存剧数上限", totalNow)

            root.addView(TextView(act).apply {
                text = "修改数值后需要强停红果并重新打开，确保主进程和 :downloader 的缓存配置全部刷新。"
                textSize = 10.8f
                setTextColor(p.accent)
                includeFontPadding = false
                setPadding(dp(act, 2f), dp(act, 12f), dp(act, 2f), dp(act, 4f))
            })

            val buttons = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(act, 12f), 0, 0)
            }
            val cancel = TextView(act).apply {
                text = "取消"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(p.text)
                background = roundedBg(act, p.surfaceAlt, 12f)
                setOnClickListener { dialog.dismiss() }
            }
            val save = TextView(act).apply {
                text = "保存"
                textSize = 14f
                gravity = Gravity.CENTER
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = roundedBg(act, p.accent, 12f)
                setOnClickListener {
                    val episode = episodeField.text?.toString()?.trim()?.toIntOrNull()
                    val series = seriesField.text?.toString()?.trim()?.toIntOrNull()
                    val total = totalField.text?.toString()?.trim()?.toIntOrNull()
                    if (episode == null || series == null || total == null ||
                        episode !in 1..999_999_999 || series !in 1..999_999_999 || total !in 1..999_999_999
                    ) {
                        Toast.makeText(act, "请输入 1 ~ 999999999 的整数", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    saveDownloadLimitValues(episode, series, total)
                    LogUtil.info("download limit custom values saved: episode=$episode series=$series total=$total")
                    onSaved()
                    dialog.dismissAfter {
                        Toast.makeText(act, "已保存，需要强停红果后重新打开生效", Toast.LENGTH_LONG).show()
                    }
                }
            }
            buttons.addView(cancel, LinearLayout.LayoutParams(0, dp(act, 44f), 1f).apply { rightMargin = dp(act, 6f) })
            buttons.addView(save, LinearLayout.LayoutParams(0, dp(act, 44f), 1f).apply { leftMargin = dp(act, 6f) })
            root.addView(buttons)

            dialog.setContentView(root)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(
                widthFraction = 0.86f,
                dimAmount = 0.60f,
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            )
            dialog.show()
        } catch (e: Throwable) {
            LogUtil.error("下载限制编辑", e)
        }
    }

    internal fun targetCompatLabel(ctx: Context): String {
        try {
            @Suppress("DEPRECATION")
            val pi = ctx.packageManager.getPackageInfo(gPkg, 0)
            val version = pi.versionName?.trim()?.substringBefore(' ') ?: gTargetVersionName
            @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
            gTargetVersionName = version
            gTargetVersionCode = code
            val state = if (TargetNames.isSupported(gPkg, version)) "已适配" else "兼容表未列出"
            return "$version  ·  versionCode $code  ·  $state\n${gNames.profileId}"
        } catch (_: Throwable) {
            return "$gTargetVersionName  ·  versionCode $gTargetVersionCode\n${gNames.profileId}"
        }
    }

    internal fun showPanel(ctx: Context?) {
        val act: Activity = (ctx as? Activity) ?: gCurrentActivity ?: return
        try {
            initPrefs(act.applicationContext)
            AutoClose.bind(act)
            val p = panelPalette(act)
            val dialog = SmoothDialog(act)
            val sheet = PanelSheet(act, p, "KEJIYU", "红果综合模块 · ${BuildConfig.VERSION_NAME} · 设置即时生效")
            sheet.tag = "KEJIYU_PANEL_ROOT"
            val content = sheet.content
            val compatibility = PanelSection(act, "版本与兼容信息", p, emptySummary = "查看宿主版本与当前适配配置")
            compatibility.addSetting(PanelUi.text(act, targetCompatLabel(act), 12f, p.textSecondary).apply {
                setPadding(dp(act, 8f), dp(act, 8f), dp(act, 8f), dp(act, 12f))
            })
            content.addView(compatibility)
            var section: PanelSection? = null
            fun addSection(title: String) {
                section = PanelSection(act, title, p, title == "核心")
                content.addView(section, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(act, 12f) })
            }

            fun addSwitch(
                title: String,
                description: String,
                getter: () -> Boolean,
                setter: (Boolean) -> Unit,
                saveKey: String,
                emphasis: Boolean = false,
                onRowAction: (() -> Unit)? = null,
            ): Pair<LinearLayout, Switch> {
                val (row, sw) = makePanelRow(act, title, description, getter(), p, emphasis, onRowAction != null)
                val owner = section
                sw.setOnCheckedChangeListener { _, v ->
                    setter(v)
                    if (saveKey != "master_on") {
                        savePref(saveKey, v)
                        if (saveKey != "ad_block") applyToCurrent()
                    }
                    owner?.refreshSummary()
                }
                row.setOnClickListener {
                    if (onRowAction != null) onRowAction() else sw.isChecked = !sw.isChecked
                }
                owner?.addSetting(row, sw)
                return row to sw
            }

            fun opacitySummary(control: OpacityControl): String =
                (if (control == OpacityControl.HOME_TABS && gHomeChannelsIndividual) "逐项模式 · " else "") +
                    if (ControlOpacityStore.isEnabled(control)) "透明显示 ${ControlOpacityStore.percentage(control)}%" else "透明显示关闭"

            fun addHideSwitch(
                title: String,
                description: String,
                getter: () -> Boolean,
                setter: (Boolean) -> Unit,
                saveKey: String,
                control: OpacityControl,
                onDisabled: (() -> Unit)? = null,
                onChanged: ((Boolean) -> Unit)? = null,
            ) {
                lateinit var row: LinearLayout
                lateinit var sw: Switch
                val pair = addSwitch(
                    title,
                    "$description · ${opacitySummary(control)}",
                    getter,
                    { enabled ->
                        setter(enabled)
                        if (!enabled) onDisabled?.invoke()
                        onChanged?.invoke(enabled)
                    },
                    saveKey,
                    onRowAction = {
                        showOpacityEditor(act, p, control) {
                            try {
                                val labels = row.getChildAt(0) as? ViewGroup
                                (labels?.getChildAt(1) as? TextView)?.text = "$description · ${opacitySummary(control)}"
                            } catch (_: Throwable) {}
                        }
                    },
                )
                row = pair.first
                sw = pair.second
            }

            addSection("核心")
            addSwitch("模块总开关", "所有功能的总控制；关闭后恢复模块修改的界面", { gMasterOn }, {
                setMasterEnabled(it, act.applicationContext, "panel")
            }, "master_on", true)

            addSection("界面精简")
            lateinit var backgroundRow: LinearLayout
            fun backgroundDescription(): String = "视频上下及四周留白改为纯色 · " +
                String.format(java.util.Locale.US, "#%06X", VideoBackgroundStore.color and 0xffffff)
            backgroundRow = addSwitch("视频留白纯色背景", backgroundDescription(), { VideoBackgroundStore.enabled }, {
                VideoBackgroundStore.setEnabled(gPrefs, it)
                VideoBackground.refresh(act.window.decorView)
            }, VideoBackgroundStore.ENABLED, onRowAction = {
                VideoBackgroundEditor.show(act, p) {
                    val labels = backgroundRow.getChildAt(0) as? ViewGroup
                    (labels?.getChildAt(1) as? TextView)?.text = backgroundDescription()
                }
            }).first
            addSwitch("隐藏状态栏", "点此设置暂停显示和剧场／我的／设置等界面例外", { gStatusOn }, { hidden ->
                gStatusOn = hidden
                applyStatusBarPolicy(act)
            }, "status_bar", onRowAction = { showStatusBarEditor(act, p) })
            addHideSwitch("隐藏基础控件", "隐藏视频基础控件和作品信息；底部 Tab 栏与右侧互动分别独立控制", { gControlOn }, {
                gControlOn = it
            }, "control_hide", OpacityControl.BASIC, onDisabled = {
                restoreAllSavedViews()
                restoreShortVideoNativeControls()
                restoreNativeBottomWindowColor(gCurrentActivity)
                refreshRightControlVisibility()
                forceRestoreBottomChrome("control-off")
                mainHandler.postDelayed({ restoreShortVideoNativeControls(); scanAllWindows() }, 120L)
                mainHandler.postDelayed({ forceRestoreBottomChrome("control-off-late") }, 200L)
            })
            addSection("右侧互动控件")
            addHideSwitch("隐藏头像与关注", "只隐藏作者头像、关注和订阅入口", { gRightAuthorOn }, { gRightAuthorOn = it }, RIGHT_AUTHOR_PREF, OpacityControl.AUTHOR)
            addHideSwitch("隐藏点赞", "只隐藏点赞图标和点赞数量", { gRightLikeOn }, { gRightLikeOn = it }, RIGHT_LIKE_PREF, OpacityControl.LIKE)
            addHideSwitch("隐藏评论", "只隐藏评论入口，不影响双击打开评论区", { gRightCommentOn }, { gRightCommentOn = it }, RIGHT_COMMENT_PREF, OpacityControl.COMMENT)
            addHideSwitch("隐藏收藏", "只隐藏收藏、追剧或加入书架入口", { gRightFavoriteOn }, { gRightFavoriteOn = it }, RIGHT_FAVORITE_PREF, OpacityControl.FAVORITE)
            addHideSwitch("隐藏分享", "只隐藏分享和转发入口", { gRightShareOn }, { gRightShareOn = it }, RIGHT_SHARE_PREF, OpacityControl.SHARE)
            addHideSwitch("隐藏相关作品", "只隐藏视频页的相关作品和推荐入口", { gRightRelatedOn }, { gRightRelatedOn = it }, RIGHT_RELATED_PREF, OpacityControl.RELATED)
            addSection("首页与作品信息")
            addHideSwitch("隐藏首页频道", "播放时隐藏整栏；暂停恢复未勾选频道，逐项勾选的频道始终隐藏", { gHomeTabsOn }, { gHomeTabsOn = it }, HOME_TABS_PREF, OpacityControl.HOME_TABS, onDisabled = { restoreOptionalViews(gKnownHomeTabViews) })
            addSwitch("隐藏底部 Tab 栏", "播放时隐藏整栏；暂停恢复未勾选入口，点此设置逐项屏蔽",
                { gBottomTabsOn }, { enabled ->
                    gBottomTabsOn = enabled
                    if (!enabled) forceRestoreBottomChrome("bottom-tabs-off")
                }, BOTTOM_TABS_HIDE_PREF, onRowAction = { BottomTabEditor.show(act, p) })
            addHideSwitch("隐藏首页左侧菜单", "隐藏首页左上角三横杠菜单入口", { gHomeMenuOn }, { gHomeMenuOn = it }, HOME_MENU_PREF, OpacityControl.HOME_MENU, onDisabled = { restoreOptionalViews(gKnownHomeMenuViews) })
            addHideSwitch("隐藏首页搜索", "隐藏首页右上角搜索入口和搜索栏", { gHomeSearchOn }, { gHomeSearchOn = it }, HOME_SEARCH_PREF, OpacityControl.HOME_SEARCH, onDisabled = { restoreOptionalViews(gKnownHomeSearchViews) })
            addHideSwitch("隐藏作品介绍", "隐藏标题、标签、简介、热评和作者声明，弹幕按钮单独控制", { gVideoInfoOn }, { gVideoInfoOn = it }, VIDEO_INFO_PREF, OpacityControl.VIDEO_INFO, onDisabled = { restoreOptionalViews(gKnownVideoInfoViews) })
            addHideSwitch("隐藏弹幕按钮", "单独隐藏作品介绍旁的发弹幕入口", { gDanmakuOn }, { gDanmakuOn = it }, DANMAKU_PREF, OpacityControl.DANMAKU, onDisabled = { restoreOptionalViews(gKnownDanmakuViews) })
            addHideSwitch("隐藏全屏观看入口", "单独隐藏视频页的全屏观看按钮，不受基础控件和选集开关影响", { gFullscreenWatchHideOn }, { gFullscreenWatchHideOn = it }, FULLSCREEN_WATCH_PREF, OpacityControl.FULLSCREEN_WATCH, onDisabled = { restoreOptionalViews(gKnownFullscreenWatchViews) })
            addHideSwitch("选集相关功能", if (isOversea74332()) "隐藏首页观看完整短剧入口，以及连续播放页底部选集和操作栏" else "隐藏选集栏及国版视频右下角的清屏入口", { gPlayerOn }, { gPlayerOn = it }, "player_bar", OpacityControl.PLAYER,
                onDisabled = { setVideoToolbarsVisible(true); restoreFeedSeriesEntryBars(gControlOn) },
                onChanged = { enabled ->
                    if (enabled && !(gRestoreControlsOnPause && gVideoPaused)) setVideoToolbarsVisible(false)
                    if (enabled) mainHandler.post { scanAllWindows() }
                })
            addHideSwitch("隐藏视频进度条", "隐藏首页和连续播放页的进度线、独立圆点及进度条容器", { gProgressOff }, { gProgressOff = it }, "progress_off", OpacityControl.PROGRESS,
                onDisabled = { for (root in collectAllWindows()) scanTreeProgressRestore(root) })
            addSwitch("隐藏底部小白条", "隐藏系统手势导航提示条", { gNavBarOff }, { gNavBarOff = it }, "nav_bar_off")
            addSwitch("暂停后恢复所有控件", "暂停时恢复播放控件及未屏蔽的顶／底栏入口；逐项勾选的入口不恢复", { gRestoreControlsOnPause }, {
                gRestoreControlsOnPause = it
                if (it) refreshVideoPauseState("switch-enabled", gVideoPaused)
                else mainHandler.post { scanAllWindows() }
            }, "restore_controls_pause")
            addSwitch("屏蔽个人上传视频", "从新加载的信息流中移除个人上传视频（PUGC），已有缓存需重启或重新加载", { gBlockPugcOn }, {
                gBlockPugcOn = it
                mainHandler.post { scanAllWindows() }
            }, PUG_VIDEO_PREF)
            addSwitch("屏蔽信息流直播推荐", "只移除刷视频时插入的直播卡片，不处理头像直播标记；已有缓存需重启或重新加载", { gBlockLiveOn }, {
                gBlockLiveOn = it
            }, LIVE_FEED_PREF)

            addSection("播放与手势")
            addSwitch("横屏自动全屏", "遵循系统自动旋转：横放进入原生全屏，竖起退出；仅支持可横屏视频", { gAutoFullscreenOn }, { gAutoFullscreenOn = it }, AUTO_FULLSCREEN_PREF)
            addSwitch("打开后不自动播放", "冷启动保持暂停；点击此行设置暂停不入最近观看扩展；开启后重启生效", { gAutoPlayOff }, { enabled ->
                gAutoPlayOff = enabled
                StartupPlaybackBlock.arm()
            }, AUTO_PLAY_OFF_PREF, onRowAction = { StartupPlaybackEditor.show(act, p) })
            if (gNames.resolutionController.isNotBlank() && gNames.resolutionModelMethods.isNotEmpty()) {
                addSwitch("默认最高画质", "播放时自动选择当前视频支持的最高画质", { gMaxQualityOn }, {
                    gMaxQualityOn = it
                    if (it) mainHandler.post { applyHighestToKnownEngines() }
                }, "max_quality")
                addSwitch("隐藏画质切换提示", "隐藏切换中与切换完成两段提示", { gHideQualityNoticeOn }, {
                    gHideQualityNoticeOn = it
                }, HIDE_QUALITY_NOTICE_PREF)
                }
            lateinit var defaultSpeedRow: LinearLayout
            lateinit var defaultSpeedSwitch: Switch
            val defaultSpeedPair = addSwitch(
                "默认倍速",
                defaultSpeedSummary(),
                { gDefaultSpeedOn },
                { enabled ->
                    gDefaultSpeedOn = enabled
                    if (enabled) scheduleDefaultSpeedApply("switch-enabled")
                },
                DEFAULT_SPEED_PREF,
                onRowAction = {
                    showDefaultSpeedEditor(act, p) { _ ->
                        try {
                            val labels = defaultSpeedRow.getChildAt(0) as? ViewGroup
                            (labels?.getChildAt(1) as? TextView)?.text = defaultSpeedSummary()
                            if (!defaultSpeedSwitch.isChecked) defaultSpeedSwitch.isChecked = true
                        } catch (_: Throwable) {}
                    }
                },
            )
            defaultSpeedRow = defaultSpeedPair.first
            defaultSpeedSwitch = defaultSpeedPair.second
            addSwitch("双击打开评论区", "替换双击点赞；点此展开全屏播放扩展", { gDoubleTapCommentOn },
                { gDoubleTapCommentOn = it }, "double_tap_comment", onRowAction = { DoubleTapCommentEditor.show(act, p) })
            addSwitch("禁用下拉刷新", "禁用下拉手势，并折叠下拉刷新提示区域", { gRefreshOff }, {
                gRefreshOff = it
                if (!it) restoreRefreshAccessories() else mainHandler.post { scanAllWindows() }
            }, "pull_refresh")
            addSwitch("顶部区域拦截下滑", "拦截屏幕顶部区域向下滑动手势", { gTopZoneOn }, { gTopZoneOn = it }, "top_zone")

            addSection("内容与账号")
            addSwitch("屏蔽评论区活动广告", "屏蔽评论顶部活动／奖励推广栏；开关后重启红果生效，不影响正常评论", { gCommentPromotionOn }, { gCommentPromotionOn = it }, "comment_promotion_hide")
            addSwitch("屏蔽软件更新", "不显示红果自身的版本更新检查和更新弹窗", { gBlockAppUpdate }, { gBlockAppUpdate = it }, BLOCK_APP_UPDATE_PREF)
            addSwitch("拦截广告 / 挂件", "拦截已适配的广告层、金宝箱和悬浮挂件", { gAdOn }, { gAdOn = it }, "ad_block")
            addSwitch("解锁 VIP", "启用已适配的 VIP 状态 Hook", { gVipOn }, { gVipOn = it }, "vip_unlock")
            addSwitch("显示 VIP 图标", "控制 VIP 图标相关显示逻辑", { gVipIconOn }, { gVipIconOn = it }, "vip_icon")

            addSection("实验性功能")
            addSwitch("解除云控", "强制启用国版评论和弹幕客户端开关；弹幕仍可手动关闭。切换后重启，服务端拒绝无法绕过", { CloudControlUnlock.enabled }, {
                CloudControlUnlock.enabled = it
                Toast.makeText(act, "解除云控设置已保存，请强行停止并重新打开红果；仅适配国版 7.4.7.67", Toast.LENGTH_LONG).show()
            }, CloudControlUnlock.PREF)
            fun addAutoClose(timed: Boolean) {
                lateinit var row: LinearLayout
                fun description(): String = "${AutoCloseStore.minutes(timed)} 分钟 · ${AutoClose.status(timed)} · 点击设置时间"
                row = addSwitch(if (timed) "定时关闭软件" else "无触控自动关闭软件", description(),
                    { if (timed) AutoCloseStore.timedEnabled else AutoCloseStore.idleEnabled },
                    {
                        AutoClose.bind(act)
                        AutoCloseStore.setEnabled(gPrefs, timed, it)
                        val labels = row.getChildAt(0) as? ViewGroup
                        (labels?.getChildAt(1) as? TextView)?.text = description()
                        Toast.makeText(act, AutoClose.status(timed), Toast.LENGTH_SHORT).show()
                    },
                    if (timed) AutoCloseStore.TIMED_ENABLED else AutoCloseStore.IDLE_ENABLED,
                    onRowAction = {
                        AutoCloseEditor.show(act, p, timed) {
                            val labels = row.getChildAt(0) as? ViewGroup
                            (labels?.getChildAt(1) as? TextView)?.text = description()
                        }
                    }).first
            }
            addAutoClose(true)
            addAutoClose(false)
            run {
                val owner = section
                val (row, toggle) = CrashTest.row(act, p) { owner?.refreshSummary() }
                owner?.addSetting(row, toggle)
            }
            addSwitch("状态栏自动明暗", "按顶部背景切换黑白图标，修正暂停时看不清；不改变状态栏显隐", { gStatusContrastOn }, {
                gStatusContrastOn = it
                StatusBarContrast.refresh(act, invalidate = true)
            }, STATUS_CONTRAST_PREF)
            addSwitch("OLED 亮度拦截", "实验功能：仅在需要时手动开启", { gOledProtectOn }, { gOledProtectOn = it }, "oled_protect")
            addSwitch("通知栏快捷菜单", "在通知栏显示模块开关、面板和重启快捷操作。没有效果 记得打开红果的通知权限", { gNotificationMenuOn }, {
                gNotificationMenuOn = it
                createNotification(act.applicationContext)
            }, "notification_menu")
            addSwitch(
                "自定义下载数量限制",
                downloadLimitSummary(),
                { gDownloadLimitUnlimitOn },
                {
                    gDownloadLimitUnlimitOn = it
                    if (it) Toast.makeText(act, "已开启。为确保下载进程读取新配置，请强停红果后重新打开", Toast.LENGTH_LONG).show()
                },
                DOWNLOAD_LIMIT_PREF,
                onRowAction = { showDownloadLimitEditor(act, p) {  } },
            )

            run {
                val (row, sw) = makePanelRow(
                    act,
                    "重新查询适配",
                    "清空适配表并重新探测目标类，随后自动重启红果",
                    false,
                    p,
                    hasSubmenu = true,
                )
                sw.visibility = View.GONE
                row.setOnClickListener {
                    DexTargetStore.clear(act.applicationContext, gPkg)
                    Toast.makeText(act, "适配表已清空，正在重启红果重新查询", Toast.LENGTH_LONG).show()
                    mainHandler.postDelayed({
                        DexRestart.request(act, onReady = { }, onFailure = { err ->
                            Toast.makeText(act, "$err\n请手动强停红果后重新打开", Toast.LENGTH_LONG).show()
                        })
                    }, 320L)
                }
                content.addView(row, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(act, 7f) })
            }

            content.addView(PanelUi.text(act, "免费模块 · 请勿倒卖", 11f, p.textSecondary).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(act, 20f), 0, dp(act, 4f))
            })
            sheet.setAction { dialog.dismiss() }
            dialog.setContentView(sheet)
            dialog.setCanceledOnTouchOutside(true)
            dialog.setOnDismissListener { mainHandler.post { showRecoverySafetyWarning(act) } }
            dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.86f, dimAmount = 0.66f)
            dialog.show()
            LogUtil.info("模块面板已显示 | owner=${act.javaClass.simpleName}")
        } catch (e: Exception) {
            LogUtil.error("面板", e)
        }
    }
    internal fun openPanel() { mainHandler.post { showPanel(gCurrentActivity) } }

    internal fun handleTopZoneEvent(ev: android.view.MotionEvent?): Boolean {
        if (ev == null) return false
        try {
            when (ev.actionMasked) { 0 -> { val y = ev.rawY; if (y in 0f..TOP_ZONE_HEIGHT.toFloat()) { gTopZoneTracking = true; gTopZoneStartY = y; gTopZoneActive = false } else { gTopZoneTracking = false; gTopZoneActive = false }; return false } }
            if (gTopZoneTracking) { if (!gTopZoneActive && ev.actionMasked == 2) { if (ev.rawY - gTopZoneStartY > 60) gTopZoneActive = true }; if (gTopZoneActive) { if (ev.actionMasked == 1 || ev.actionMasked == 3) { gTopZoneTracking = false; gTopZoneActive = false }; return true }; if (ev.actionMasked == 1 || ev.actionMasked == 3) gTopZoneTracking = false }
        } catch (_: Exception) {}
        return false
    }

    internal fun findNativeSettingsContainer(root: View?): ViewGroup? {
        if (root !is ViewGroup) return null
        var best: ViewGroup? = null
        var bestScore = Int.MIN_VALUE
        fun walk(group: ViewGroup, depth: Int) {
            if (depth > 9) return
            val name = group.javaClass.name
            val isRecycler = name.contains("RecyclerView") || name.contains("ListView")
            val isVerticalLinear = group is LinearLayout && group.orientation == LinearLayout.VERTICAL
            if (!isRecycler && isVerticalLinear && group.childCount in 2..40) {
                var textCount = 0
                var clickableCount = 0
                for (i in 0 until group.childCount) {
                    val child = group.getChildAt(i)
                    if (child is TextView) textCount++
                    if (child.isClickable) clickableCount++
                    if (child is ViewGroup) {
                        for (j in 0 until child.childCount) if (child.getChildAt(j) is TextView) { textCount++; break }
                    }
                }
                val widthOk = group.width <= 0 || group.width >= actWidthPx(group.context) * 0.72f
                val score = textCount * 3 + clickableCount * 2 + group.childCount - depth * 2 + if (widthOk) 8 else 0
                if (textCount >= 2 && score > bestScore) {
                    best = group
                    bestScore = score
                }
            }
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child is ViewGroup && !child.javaClass.name.contains("RecyclerView")) walk(child, depth + 1)
            }
        }
        walk(root, 0)
        return best
    }

    internal fun actWidthPx(ctx: Context): Int = try {
        ctx.resources.displayMetrics.widthPixels
    } catch (_: Throwable) { 1080 }

    internal fun setFieldValue(instance: Any, fieldName: String, value: Any?): Boolean {
        var clazz: Class<*>? = instance.javaClass
        while (clazz != null) {
            try {
                clazz.getDeclaredField(fieldName).apply { isAccessible = true }.set(instance, value)
                return true
            } catch (_: Throwable) {}
            clazz = clazz.superclass
        }
        return false
    }

    internal fun callNoArgMethod(instance: Any, methodName: String): Any? {
        var clazz: Class<*>? = instance.javaClass
        while (clazz != null) {
            try {
                val method = clazz.declaredMethods.firstOrNull { it.name == methodName && it.parameterCount == 0 }
                if (method != null) {
                    method.isAccessible = true
                    return method.invoke(instance)
                }
            } catch (_: Throwable) {}
            clazz = clazz.superclass
        }
        return null
    }

    private val nativeSettingsOwners = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Activity, Boolean>())

    internal fun markRootEntry(activity: Activity, ready: Boolean) {
        val previous = if (ready) nativeSettingsOwners.put(activity, true) else nativeSettingsOwners.remove(activity)
        if (ready && previous == true) return
        mainHandler.post {
            if (activity.isDestroyed || activity.isFinishing || ready != nativeSettingsOwners.containsKey(activity)) return@post
            val wrapper = activity.window.decorView.findViewWithTag<LinearLayout>(gKejiyuSettingsWrapperTag)
            if (wrapper != null && wrapper.findViewWithTag<View>(gKejiyuBtnTag) != null) {
                for (i in 1 until wrapper.childCount) wrapper.getChildAt(i).visibility = if (ready) View.GONE else View.VISIBLE
            } else if (!ready) injectSettingsButton(activity)
            if (ready) LogUtil.info("原生设置首页入口已加入 Compose 列表")
        }
    }

    internal fun installRootSettingsEntry(module: MainHook, loader: ClassLoader) {
        runCatching { SettingsRowDiscovery.install(module, loader) }
            .onFailure { LogUtil.warn("未识别设置首页列表接口，使用备用入口: ${it.javaClass.simpleName}") }
    }

    internal fun nativeSettingsSpec(): NativeSettingsSpec {
        if (gPkg != TargetNames.CN_PACKAGE && gPkg != TargetNames.OVERSEA_PACKAGE) {
            throw IllegalStateException("Unsupported settings package: $gPkg")
        }
        return NativeSettingsSpec(
            listMethods = emptySet(),
            itemClass = "",
            clickClass = "",
            checkedClass = null,
            style = "native-arrow",
            callbackClass = "",
            callbackMethod = "",
        )
    }

    private val SETTINGS_ITEM_FIELDS = listOf("e", "f", "i", "k", "n")
    private val SETTINGS_CALLBACK_METHODS = listOf("b", "a")

    internal fun resolveSettingsItemClass(classLoader: ClassLoader, preferred: String): Class<*>? {
        if (preferred.isBlank()) return null
        val direct = runCatching { Class.forName(preferred, false, classLoader) }.getOrNull()
        if (direct != null && hasSettingsItemShape(direct)) return direct
        return null
    }

    internal fun hasSettingsItemShape(clazz: Class<*>): Boolean {
        val fields = runCatching { clazz.declaredFields.toList() }.getOrDefault(emptyList())
        val names = fields.map { it.name }
        if (SETTINGS_ITEM_FIELDS.count { it in names } >= 4) return true
        val hasSwitch = fields.any { it.type.name.contains("SwitchButton") }
        val hasText = fields.any { it.type == CharSequence::class.java }
        return hasSwitch && hasText && names.contains("e") && names.contains("f") &&
            runCatching { clazz.declaredConstructors.any { it.parameterCount == 0 } }.getOrDefault(false)
    }

    internal fun resolveSettingsCallbackField(itemClass: Class<*>): Pair<String, Class<*>>? {
        for (field in runCatching { itemClass.declaredFields.toList() }.getOrDefault(emptyList())) {
            val type = field.type
            if (type.isInterface && type.interfaces.isEmpty() && type.declaredMethods.any { it.parameterCount == 3 }) {
                val method = type.declaredMethods.first { it.parameterCount == 3 }.name
                if (method in SETTINGS_CALLBACK_METHODS) return field.name to type
            }
        }
        return null
    }

    internal fun injectNativeSettingsList(
        listObj: Any?,
        classLoader: ClassLoader,
        spec: NativeSettingsSpec = nativeSettingsSpec(),
    ): Boolean {
        val list = listObj as? MutableList<Any?> ?: return false
        try {
            for (item in list) {
                if (item == null) continue
                if (findFieldValue(item, "e")?.toString() == "模块设置") return true
            }

            val itemClass = resolveSettingsItemClass(classLoader, spec.itemClass)
                ?: list.firstOrNull { it != null && it !is String }?.javaClass?.takeIf { hasSettingsItemShape(it) }
            if (itemClass == null) {
                LogUtil.warn("原生设置项类未解析: ${spec.itemClass}")
                return false
            }
            val ctor = itemClass.declaredConstructors.firstOrNull { it.parameterCount == 0 } ?: run {
                LogUtil.warn("原生设置项无空构造: ${itemClass.name}")
                return false
            }
            ctor.isAccessible = true
            val item = ctor.newInstance()
            if (!setFieldValue(item, "e", "模块设置")) {
                LogUtil.warn("原生设置项标题字段写入失败: ${itemClass.name}")
                return false
            }
            setFieldValue(item, "f", "点击打开模块菜单")
            if (spec.style == "native-arrow") {
                setFieldValue(item, "i", true)
                setFieldValue(item, "k", true)
            }

            val callbackField = resolveSettingsCallbackField(itemClass)
            if (callbackField != null) {
                val (fieldName, callbackClass) = callbackField
                val methodName = callbackClass.declaredMethods.first { it.parameterCount == 3 }.name
                try {
                    val callback = java.lang.reflect.Proxy.newProxyInstance(
                        classLoader,
                        arrayOf(callbackClass),
                        java.lang.reflect.InvocationHandler { _, method, _ ->
                            if (method.name == methodName) mainHandler.post { showPanel(gSettingsActivity ?: gCurrentActivity) }
                            null
                        },
                    )
                    setFieldValue(item, fieldName, callback)
                    LogUtil.info("原生设置回调已注入: ${callbackClass.name}#$methodName -> $fieldName")
                } catch (e: Throwable) {
                    LogUtil.warn("原生设置回调注入失败: ${e.javaClass.simpleName}: ${e.message}")
                }
            } else {
                LogUtil.warn("原生设置回调接口未找到: ${itemClass.name}")
            }

            list.add(0, item)
            LogUtil.info("原生设置数据项已注入: ${itemClass.name} / index=0 / profile=${gNames.profileId}")
            return true
        } catch (e: Throwable) {
            LogUtil.warn("原生设置数据项注入失败(${spec.itemClass}): $e")
            return false
        }
    }

    internal fun isBrightnessAction(item: Any): Boolean {
        val text = runCatching { item.toString() }.getOrNull() ?: return false
        return text.startsWith("ApplyBrightnessAction")
    }

    internal fun boundSettingsTitle(clickHost: Any): String? {
        return try {
            val holder = findFieldValue(clickHost, "a") ?: return null
            val data = callNoArgMethod(holder, "getBoundData") ?: return null
            findFieldValue(data, "e")?.toString()
        } catch (_: Throwable) { null }
    }

    internal fun nearestSettingsTextColor(root: View?, fallback: Int): Int {
        if (root == null) return fallback
        if (root is TextView) {
            val text = try { root.text?.toString().orEmpty() } catch (_: Throwable) { "" }
            if (text.isNotBlank() && root.textSize > 12f) return try { root.currentTextColor } catch (_: Throwable) { fallback }
        }
        if (root is ViewGroup) for (i in 0 until root.childCount) {
            val c = nearestSettingsTextColor(root.getChildAt(i), fallback)
            if (c != fallback) return c
        }
        return fallback
    }

    internal fun makeNativeSettingsEntry(act: Activity): View {
        val bg = Color.rgb(46, 43, 48)
        val label = Color.rgb(249, 240, 233)
        val accent = Color.rgb(255, 178, 145)
        return LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(act, 18f), 0, dp(act, 16f), 0)
            minimumHeight = dp(act, 56f)
            tag = gKejiyuBtnTag
            isClickable = true
            isFocusable = true
            contentDescription = "模块设置"
            if (act.packageName == TargetNames.OVERSEA_PACKAGE) setBackgroundColor(bg) else background = roundedBg(act, bg, 16f)
            val attr = android.util.TypedValue()
            if (act.theme.resolveAttribute(android.R.attr.selectableItemBackground, attr, true) && attr.resourceId != 0) {
                foreground = act.getDrawable(attr.resourceId)
            }
            addView(TextView(act).apply {
                text = "模块设置"
                textSize = 15f
                setTextColor(label)
                includeFontPadding = false
                gravity = Gravity.CENTER_VERTICAL
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            addView(TextView(act).apply {
                text = "›"
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                textSize = 22f
                setTextColor(accent)
                includeFontPadding = false
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(dp(act, 30f), ViewGroup.LayoutParams.MATCH_PARENT))
            setOnClickListener { showPanel(act) }
        }
    }

    internal fun containsKejiyuEntry(root: View?): Boolean {
        if (root == null) return false
        if (root.tag == gKejiyuBtnTag) return true
        if (root is TextView) {
            val text = try { root.text?.toString()?.trim().orEmpty() } catch (_: Throwable) { "" }
            if (text == "模块设置" || text == "KEJIYU 模块设置") return true
        }
        if (root is ViewGroup) for (i in 0 until root.childCount) if (containsKejiyuEntry(root.getChildAt(i))) return true
        return false
    }

    internal fun isLikelySettingsActivity(act: Activity?): Boolean {
        if (act == null) return false
        val name = try { act.javaClass.name } catch (_: Throwable) { return false }
        if (name == "com.dragon.read.component.biz.impl.mine.settings.SettingsActivity" ||
            name == "com.dragon.read.component.biz.impl.mine.settings.KmpSettingsActivity") return true
        val lower = name.lowercase()
        return lower.startsWith("com.dragon.read") && lower.contains(".mine.") &&
            (lower.endsWith("settingsactivity") || lower.endsWith("settingactivity"))
    }

    internal fun installSettingsFooterFallback(act: Activity, content: ViewGroup): Boolean {
        if (containsKejiyuEntry(content)) return true
        if (content.childCount <= 0) return false
        try {

            val oldChildren = ArrayList<Pair<View, ViewGroup.LayoutParams?>>(content.childCount)
            for (i in 0 until content.childCount) {
                val child = content.getChildAt(i)
                oldChildren.add(child to child.layoutParams)
            }
            content.removeAllViews()

            val wrapper = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                tag = gKejiyuSettingsWrapperTag
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val stage = FrameLayout(act)
            wrapper.addView(stage, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
            for ((child, oldLp) in oldChildren) {
                val lp = if (oldLp is FrameLayout.LayoutParams) oldLp else FrameLayout.LayoutParams(
                    oldLp?.width ?: ViewGroup.LayoutParams.MATCH_PARENT,
                    oldLp?.height ?: ViewGroup.LayoutParams.MATCH_PARENT,
                )
                stage.addView(child, lp)
            }

            val entry = makeNativeSettingsEntry(act)

            val flush = act.packageName == TargetNames.OVERSEA_PACKAGE
            if (!flush) {
                val divider = View(act).apply { setBackgroundColor(panelPalette(act).divider) }
                wrapper.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 1f)))
            }
            wrapper.addView(entry, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 52f)
            ).apply { if (!flush) setMargins(dp(act, 12f), dp(act, 6f), dp(act, 12f), dp(act, 6f)) })
            content.addView(wrapper, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            LogUtil.info("设置页入口已使用固定布局 footer 兜底: children=${oldChildren.size}")
            return true
        } catch (e: Throwable) {
            LogUtil.error("设置页 footer 兜底", e)
            return false
        }
    }

    internal fun injectSettingsButton(act: Activity, allowFallback: Boolean = true) {
        try {
            if (act.isFinishing || act.isDestroyed || !isLikelySettingsActivity(act) || nativeSettingsOwners.containsKey(act)) return
            val content = act.findViewById<ViewGroup>(android.R.id.content) ?: return
            if (containsKejiyuEntry(content)) return
            if (allowFallback && installSettingsFooterFallback(act, content)) {
                LogUtil.info("设置页入口已通过 footer 兜底注入")
                return
            }
            LogUtil.incr("settingsNativeEntryAwaitBind")
        } catch (e: Exception) { LogUtil.error("设置页入口", e) }
    }

    internal fun scheduleSettingsEntryInjection(act: Activity?) {
        if (!isLikelySettingsActivity(act)) return
        val a = act ?: return
        gSettingsActivity = a

        val attempts = arrayOf(
            150L to false,
            550L to false,
            1400L to false,
            2800L to true,
            4600L to true,
        )
        for ((delay, allowFallback) in attempts) {
            mainHandler.postDelayed({
                if (!a.isFinishing && isLikelySettingsActivity(a)) injectSettingsButton(a, allowFallback)
            }, delay)
        }
    }

    internal fun pollUpdatePrompt(a: Activity, attempt: Int) {
        if (a.isFinishing || attempt > 10) return
        mainHandler.postDelayed({
            if (!a.isFinishing) pollUpdatePrompt(a, attempt + 1)
        }, 1000)
    }

    internal fun showTargetUpdatePrompt(act: Activity, latest: String) {
        if (DexBootstrap.scanPromptPending()) return
        if (act.isFinishing || act.isDestroyed || latest.isBlank()) return
        if (!gTargetUpdatePromptedVersions.add(latest)) return
        if (gTargetUpdatePromptShowing && gTargetUpdatePromptVersion == latest) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { showTargetUpdatePrompt(act, latest) }
            return
        }
        gTargetUpdatePromptShowing = true
        gTargetUpdatePromptVersion = latest
        try {
            val p = panelPalette(act)
            val dialog = SmoothDialog(act)
            val root = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(act, 22f), dp(act, 22f), dp(act, 22f), dp(act, 18f))
                background = roundedBg(act, p.page, 26f, p.divider, 1f)
            }
            root.addView(TextView(act).apply {
                text = "检测到新版本"
                textSize = 20f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(p.text)
                includeFontPadding = false
            })
            root.addView(TextView(act).apply {
                text = "是否更新"
                textSize = 14f
                setTextColor(p.textSecondary)
                includeFontPadding = false
                setLineSpacing(0f, 1.12f)
                setPadding(0, dp(act, 10f), 0, dp(act, 20f))
            })
            val buttons = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val ignore = TextView(act).apply {
                text = "忽略此版本"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(p.text)
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                background = roundedBg(act, p.surfaceAlt, 15f)
                isClickable = true
                isFocusable = true
            }
            val update = TextView(act).apply {
                text = "更新"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                background = roundedBg(act, p.accent, 15f)
                isClickable = true
                isFocusable = true
            }
            buttons.addView(ignore, LinearLayout.LayoutParams(0, dp(act, 48f), 1f).apply { marginEnd = dp(act, 6f) })
            buttons.addView(update, LinearLayout.LayoutParams(0, dp(act, 48f), 1f).apply { marginStart = dp(act, 6f) })
            root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            ignore.setOnClickListener {
                dialog.dismissAfter { showTargetUpdateIgnoreConfirm(act, latest) }
            }
            update.setOnClickListener {
                dialog.dismissAfter {
                    gTargetUpdatePromptShowing = false
                    UpdateChecker.openUrl(act, UpdateChecker.REPO_URL + "/releases")
                }
            }
            dialog.setContentView(root)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.86f, dimAmount = 0.56f)
            dialog.show()
        } catch (e: Throwable) {
            gTargetUpdatePromptShowing = false
            gTargetUpdatePromptVersion = ""
            LogUtil.error("目标更新弹窗", e)
        }
    }

    internal fun showTargetUpdateIgnoreConfirm(act: Activity, latest: String) {
        if (act.isFinishing || act.isDestroyed) return
        try {
            val p = panelPalette(act)
            val dialog = SmoothDialog(act)
            val root = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(act, 22f), dp(act, 22f), dp(act, 22f), dp(act, 18f))
                background = roundedBg(act, p.page, 26f, p.divider, 1f)
            }
            root.addView(TextView(act).apply {
                text = "确认忽略此版本"
                textSize = 20f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(p.text)
                includeFontPadding = false
            })
            root.addView(TextView(act).apply {
                text = "确认忽略 $latest 吗？确认后，在检测到比 $latest 更高的版本之前不会再次提示。"
                textSize = 14f
                setTextColor(p.textSecondary)
                includeFontPadding = false
                setLineSpacing(0f, 1.12f)
                setPadding(0, dp(act, 10f), 0, dp(act, 20f))
            })
            val buttons = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val cancel = TextView(act).apply {
                text = "再看看"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(p.text)
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                background = roundedBg(act, p.surfaceAlt, 15f)
                isClickable = true
                isFocusable = true
            }
            val confirm = TextView(act).apply {
                text = "确认忽略"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                background = roundedBg(act, p.accent, 15f)
                isClickable = true
                isFocusable = true
            }
            buttons.addView(cancel, LinearLayout.LayoutParams(0, dp(act, 48f), 1f).apply { marginEnd = dp(act, 6f) })
            buttons.addView(confirm, LinearLayout.LayoutParams(0, dp(act, 48f), 1f).apply { marginStart = dp(act, 6f) })
            root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            cancel.setOnClickListener { dialog.dismiss() }
            confirm.setOnClickListener {
                dialog.dismissAfter {
                    gTargetUpdatePromptShowing = false
                    UpdateChecker.ignoreTargetVersion(act, gPkg, latest)
                }
            }
            dialog.setContentView(root)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.86f, dimAmount = 0.56f)
            dialog.show()
        } catch (e: Throwable) {
            gTargetUpdatePromptShowing = false
            gTargetUpdatePromptVersion = ""
            LogUtil.error("忽略目标更新确认弹窗", e)
        }
    }

    fun showUpdateDialogIfAvailable() {
        val a = gCurrentActivity ?: return
        if (a.isFinishing) return
        mainHandler.post { UpdateChecker.showUpdateDialogIfNeeded(a) }
    }

    internal fun detectTargetPackageVersion(pkg: String): Pair<String?, Long> {
        try {
            val app = try {
                Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Context
            } catch (_: Throwable) {
                try { Class.forName("android.app.AppGlobals").getDeclaredMethod("getInitialApplication").invoke(null) as? Context } catch (_: Throwable) { null }
            }
            if (app != null) {
                @Suppress("DEPRECATION")
                val pi = app.packageManager.getPackageInfo(pkg, 0)
                @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
                return pi.versionName to code
            }
        } catch (e: Throwable) {
            LogUtil.warn("读取目标版本失败，改用类指纹: $e")
        }
        return null to -1L
    }

    fun installBusinessHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
        DexBootstrap.start(module, classLoader, pkg)
    }

    fun installDemoHooks(module: MainHook, classLoader: ClassLoader) {
        LogUtil.info("demo")
        try { val c = Class.forName("xyz.kejiyu.hongguo.MainActivity", false, classLoader); module.hook(c.getMethod("onCreate", android.os.Bundle::class.java)).setPriority(XposedInterface.PRIORITY_DEFAULT).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).setId("dm").intercept(Hooker { chain -> chain.proceed() }); LogUtil.info("demo ok") } catch (e: Exception) { LogUtil.error("demo", e) }
    }
}

internal fun Hooks.installInteractionHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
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
        val dialogClass = Class.forName("android.app.Dialog", false, classLoader)
        ham(dialogClass, "dismiss", "commentUiDialogDismiss") { chain ->
            val cls = try { chain.thisObject.javaClass.name } catch (_: Throwable) { "" }
            val result = chain.proceed()
            if (gCommentDialogShowing && (gActiveCommentDialog?.get() === chain.thisObject ||
                    cls.contains("community.impl") || cls.contains("VideoComment") || cls.contains("Comment"))) {
                gActiveCommentDialog = null
                markCommentDialogActive(false)
            }
            result
        }
        LogUtil.info("  ✓ 评论弹层 dismiss 监听")
    } catch (e: Throwable) {
        LogUtil.warn("  评论弹层 dismiss 监听失败: $e")
    }

    try {
        val helperClass = Class.forName("com.dragon.read.component.shortvideo.impl.rightview.comment.CommentDialogHelper", false, classLoader)
        ham(helperClass, "onShowCommentDialog", "commentDialogShow") { chain ->
            val result = chain.proceed()
            syncCommentDialogState(chain.thisObject)
            result
        }
        ham(helperClass, "onDialogShow", "commentDialogActuallyShown") { chain ->
            val result = chain.proceed()
            syncCommentDialogState(chain.thisObject)
            val helper = java.lang.ref.WeakReference(chain.thisObject)
            mainHandler.post { helper.get()?.let { syncCommentDialogState(it) } }
            result
        }
        ham(helperClass, "doShowCommentDialog", "commentDialogDisplayFinished") { chain ->
            val result = chain.proceed()
            syncCommentDialogState(chain.thisObject)
            result
        }
        ham(helperClass, "hideCommentDialog", "commentDialogHide") { chain ->
            val result = chain.proceed()
            syncCommentDialogState(chain.thisObject)
            val helper = java.lang.ref.WeakReference(chain.thisObject)
            mainHandler.postDelayed({ helper.get()?.let { syncCommentDialogState(it) } }, 80L)
            result
        }
        ham(helperClass, "releaseCurDialog", "commentDialogRelease") { chain ->
            val result = chain.proceed()
            val active = gActiveCommentDialog?.get()
            if (gCommentDialogShowing && active?.isShowing != true) {
                gActiveCommentDialog = null
                markCommentDialogActive(false)
            }
            result
        }
        LogUtil.info("  ✓ 评论弹层布局冻结 CommentDialogHelper")
    } catch (e: Throwable) {
        LogUtil.warn("  评论弹层布局冻结 Hook 失败: $e")
    }

    try {
        val holderBase = Class.forName(gNames.holderBaseS1, false, classLoader)
        ham(holderBase, gNames.shortMultiSpeedMethod, "blockHolderEnterMultipleSpeed") { chain ->
            if (gMasterOn && gDoubleTapCommentOn) {
                val now = android.os.SystemClock.uptimeMillis()
                if (gCommentDialogShowing || now - gLastDoubleTapCommentAt <= 1200L) {
                    LogUtil.incr("doubleTapHolderEnterMultipleSpeedBlocked")
                    LogUtil.info("拦截联播倍速 ${gNames.holderBaseS1}.${gNames.shortMultiSpeedMethod}")
                    return@ham null
                }
            }
            chain.proceed()
        }
        LogUtil.info("  ✓ 联播倍速 ${gNames.holderBaseS1}.${gNames.shortMultiSpeedMethod}")
    } catch (e: Throwable) {
        LogUtil.warn("  联播倍速 ${gNames.holderBaseS1}.${gNames.shortMultiSpeedMethod} Hook 失败: $e")
    }

    try {
        val agencyClass = Class.forName(gNames.rightViewAgency, false, classLoader)
        hac(agencyClass, "rightViewAgencyCtor") { chain ->
            val result = chain.proceed()
            registerRightViewAgency(chain.thisObject)
            result
        }

        ham(agencyClass, gNames.rightViewAgencyEventMethod, "rightViewAgencyEvent") { chain ->
            val result = chain.proceed()
            registerRightViewAgency(chain.thisObject)
            result
        }
        LogUtil.info("  ✓ 评论区 Agency ${gNames.rightViewAgency}.${gNames.rightViewAgencyEventMethod}")
    } catch (e: Throwable) {
        LogUtil.warn("  评论区 Agency Hook 失败: $e")
    }

    try {
        val rightViewClass = Class.forName(SHORT_SERIES_RIGHT_VIEW, false, classLoader)
        hac(rightViewClass, "rightViewCtor") { chain ->
            val result = chain.proceed()
            val root = nativeRightViewRoot(chain.thisObject)
            if (root != null) gKnownRightRoots[root] = true
            enqueueUiRoot(root)
            result
        }
        ham(rightViewClass, "onAttachedToWindow", "rightViewAttached") { chain ->
            val result = chain.proceed()
            enqueueUiRoot(nativeRightViewRoot(chain.thisObject))
            result
        }
        LogUtil.info("  ✓ 右侧互动视图追踪")
    } catch (e: Throwable) {
        LogUtil.warn("  右侧互动视图追踪 Hook 失败: $e")
    }

    val doubleTapHookCount = intArrayOf(0)
    val doubleTapHookedMethods = mutableSetOf<String>()
    val relayGestureType = ProfileInspector.load(if (pkg == TargetNames.CN_PACKAGE) "rb5.h" else "i25.h", classLoader)
        ?.takeIf { type -> type.declaredConstructors.any { ctor ->
            ctor.parameterTypes.singleOrNull()?.name == "com.dragon.read.component.shortvideo.impl.shortserieslayer.speed.VideoGestureDetectLayout"
        } && android.view.GestureDetector.SimpleOnGestureListener::class.java.isAssignableFrom(type) }
    val controlGestureTypes = runCatching {
        val adapter = Class.forName(gNames.speedController, false, classLoader)
        val listeners = ProfileInspector.fields(adapter).map { it.type }.filter { type ->
            android.view.GestureDetector.SimpleOnGestureListener::class.java.isAssignableFrom(type) &&
                type.declaredMethods.any { it.name == "onDoubleTap" } &&
                type.declaredMethods.any { it.name == "onSingleTapConfirmed" }
        }
        (listeners + gNames.doubleTapHandlers.mapNotNull { ProfileInspector.load(it, classLoader) }).distinct()
    }.onFailure { LogUtil.warn("按钮视频手势隔离定位失败: $it") }.getOrDefault(emptyList()) + listOfNotNull(relayGestureType)
    for ((typeIndex, type) in controlGestureTypes.withIndex()) {
        for ((methodIndex, method) in ProfileInspector.allMethods(type).filter {
            it.declaringClass.name.startsWith("android.").not() &&
                it.name in setOf("onSingleTapConfirmed", "onDoubleTap", "onLongPress") &&
                it.parameterTypes.contentEquals(arrayOf(MotionEvent::class.java)) &&
                it.returnType in setOf(Void.TYPE, Boolean::class.javaPrimitiveType)
        }.withIndex()) runCatching {
            module.hook(method).setId("playbackControlGesture_${typeIndex}_$methodIndex")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
                    val event = chain.getArg(0) as? MotionEvent
                    if (event != null && isPlaybackControlGesture(event)) {
                        LogUtil.incr("playbackControlCallbackBlocked")
                        if (method.returnType == Void.TYPE) null else true
                    } else {
                        if (method.name == "onLongPress" && gMasterOn) onNativeSpeedSource("LONG_PRESS", before = true)
                        chain.proceed()
                    }
                })
        }.onFailure { LogUtil.warn("按钮视频手势隔离未安装 | ${type.name}.${method.name}: $it") }
    }
    if (controlGestureTypes.isNotEmpty()) LogUtil.info("按钮视频手势隔离已安装 | listeners=${controlGestureTypes.joinToString { it.name }}")

    if (pkg == TargetNames.OVERSEA_PACKAGE) {
        try {
            val agencyClass = Class.forName(gNames.rightViewAgency, false, classLoader)
            agencyClass.declaredMethods.filter {
                it.parameterCount == 0 && it.returnType == Void.TYPE && !java.lang.reflect.Modifier.isStatic(it.modifiers)
            }.forEachIndexed { index, method ->
                module.hook(method).setId("overseaDoubleTapDiggFinal_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!suppressConfirmedDoubleTapLike()) return@Hooker chain.proceed()
                        LogUtil.incr("doubleTapLikeBlocked")
                        null
                    })
                LogUtil.info("  ✓ 国际版双击最终点赞 ${gNames.rightViewAgency}")
            }
        } catch (e: Throwable) {
            LogUtil.warn("  国际版双击最终点赞 Hook 失败: $e")
        }
    }

    var fullTapTarget: FullscreenComment.Target? = null

    fun installDoubleTapHandler(handlerName: String): Boolean {
        return try {
            val doubleTapClass = Class.forName(handlerName, false, classLoader)
            val methods = buildList {
                var owner: Class<*>? = doubleTapClass
                while (owner != null && owner != Any::class.java && !owner.name.startsWith("android.")) {
                    addAll(owner.declaredMethods.filter {
                        it.name == "onDoubleTap" && it.parameterTypes.contentEquals(arrayOf(MotionEvent::class.java)) &&
                            it.returnType == Boolean::class.javaPrimitiveType
                    })
                    owner = owner.superclass
                }
            }.distinctBy { it.declaringClass.name + "#" + it.name + it.parameterTypes.joinToString(",") { type -> type.name } }
            if (methods.isEmpty()) {
                LogUtil.warn("  双击处理器 $handlerName 未找到 onDoubleTap 方法 | declared=${doubleTapClass.declaredMethods.count { it.name == "onDoubleTap" }} | superclass=${doubleTapClass.superclass?.name}")
            }
            for (method in methods) {
                val key = method.declaringClass.name + "#" + method.name + method.parameterTypes.joinToString(",") { it.name }
                val firstInstall = synchronized(doubleTapHookedMethods) {
                    doubleTapHookedMethods.add(key)
                }
                if (!firstInstall) continue
                module.hook(method).setId("doubleTapComment_${method.declaringClass.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!doubleTapCommentEnabledForCurrentPage() || !doubleTapClass.isInstance(chain.thisObject)) return@Hooker chain.proceed()
                        refreshCommentDialogState()
                        val event = chain.getArg(0) as? MotionEvent ?: return@Hooker chain.proceed()
                        if (gRightControlGesture || isRightControlTouch(event) ||
                            gCommentDialogShowing && !isCommentDialogCloseGraceActive()
                        ) return@Hooker chain.proceed()
                        if (FullscreenComment.isFullscreenActivity(gCurrentActivity) && FullscreenComment.nativeGestureBlocked())
                            return@Hooker chain.proceed()
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - gLastDoubleTapCommentAt <= 350L) {
                            LogUtil.incr("doubleTapDuplicateConsumed")
                            LogUtil.incr("doubleTapLikeBlocked")
                            return@Hooker true
                        }
                        if (FullscreenComment.isFullscreenActivity(gCurrentActivity)) {
                            if (!FullscreenComment.isCurrent(fullTapTarget)) return@Hooker true
                        }
                        val opened = openCurrentCommentFromDoubleTap()
                        LogUtil.incr(if (opened) "doubleTapOpenCommentOK" else "doubleTapOpenCommentNoAgency")
                        LogUtil.info("双击评论回调命中 | class=${method.declaringClass.name} | opened=$opened")
                        if (opened) {
                            gSuppressDoubleTapLikeUntil = maxOf(gSuppressDoubleTapLikeUntil, now + 1500L)
                            LogUtil.incr("doubleTapLikeBlocked")
                            true
                        } else {
                            LogUtil.incr("doubleTapLikeBlocked")
                            true
                        }
                    })
                doubleTapHookCount[0]++
                LogUtil.info("  ✓ 双击评论 ${method.declaringClass.name}.onDoubleTap")
            }
            val longPressMethods = buildList {
                var owner: Class<*>? = doubleTapClass
                while (owner != null && owner != Any::class.java && !owner.name.startsWith("android.")) {
                    addAll(owner.declaredMethods.filter {
                        it.name == "onLongPress" && it.parameterCount == 1
                    })
                    owner = owner.superclass
                }
            }.distinctBy { it.declaringClass.name + "#" + it.name + it.parameterTypes.joinToString(",") { type -> type.name } }
            for (method in longPressMethods) {
                val key = method.declaringClass.name + "#" + method.name + method.parameterTypes.joinToString(",") { it.name }
                val firstInstall = synchronized(doubleTapHookedMethods) {
                    doubleTapHookedMethods.add(key)
                }
                if (!firstInstall) continue
                module.hook(method).setId("doubleTapCommentLongPress_${method.declaringClass.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!doubleTapCommentEnabledForCurrentPage() || gRightControlGesture || !doubleTapClass.isInstance(chain.thisObject)) return@Hooker chain.proceed()
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - gLastDoubleTapCommentAt <= 800L) {
                            LogUtil.incr("doubleTapLongPressBlocked")
                            LogUtil.info("拦截长按倍速 | class=${method.declaringClass.name}")
                            return@Hooker null
                        }
                        chain.proceed()
                    })
                LogUtil.info("  ✓ 双击后拦截长按倍速 ${method.declaringClass.name}.onLongPress")
            }
            val singleTapMethods = buildList {
                var owner: Class<*>? = doubleTapClass
                while (owner != null && owner != Any::class.java && !owner.name.startsWith("android.")) {
                    addAll(owner.declaredMethods.filter {
                        it.name == "onSingleTapConfirmed" &&
                            it.parameterTypes.contentEquals(arrayOf(MotionEvent::class.java)) &&
                            it.returnType == Boolean::class.javaPrimitiveType
                    })
                    owner = owner.superclass
                }
            }.distinctBy { it.declaringClass.name + "#" + it.name + it.parameterTypes.joinToString(",") { type -> type.name } }
            for (method in singleTapMethods) {
                val key = method.declaringClass.name + "#" + method.name + method.parameterTypes.joinToString(",") { type -> type.name }
                val firstInstall = synchronized(doubleTapHookedMethods) {
                    doubleTapHookedMethods.add(key)
                }
                if (!firstInstall) continue
                module.hook(method).setId("doubleTapSingleTapBlock_${method.declaringClass.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!doubleTapCommentEnabledForCurrentPage() || !doubleTapClass.isInstance(chain.thisObject)) return@Hooker chain.proceed()
                        if (gLastDoubleTapCommentAt > 0L &&
                            android.os.SystemClock.uptimeMillis() - gLastDoubleTapCommentAt <= 800L
                        ) {
                            LogUtil.incr("singleTapBlockedAfterDoubleTap")
                            LogUtil.info("拦截双击退化的单击 | class=${method.declaringClass.name}")
                            return@Hooker true
                        }
                        chain.proceed()
                    })
                LogUtil.info("  ✓ 拦截双击退化的单击 ${method.declaringClass.name}.onSingleTapConfirmed")
            }
            methods.isNotEmpty()
        } catch (e: Throwable) {
            LogUtil.warn("  双击处理器 $handlerName Hook 失败: $e")
            false
        }
    }

    val doubleTapHandlers = (gNames.doubleTapHandlers + gNames.doubleTapLikeView)
        .filter { it.isNotBlank() }
        .distinct()
    for (handlerName in doubleTapHandlers) installDoubleTapHandler(handlerName)

    if (pkg == TargetNames.CN_PACKAGE && gNames.holderBaseS1.isNotBlank()) {
        try {
            val holderBaseClass = Class.forName(gNames.holderBaseS1, false, classLoader)
            val holderDoubleTapMethods = holderBaseClass.declaredMethods.filter {
                it.name == "E4" && it.parameterTypes.contentEquals(arrayOf(MotionEvent::class.java)) &&
                    it.returnType == Void.TYPE
            }
            for (method in holderDoubleTapMethods) {
                val key = method.declaringClass.name + "#" + method.name + method.parameterTypes.joinToString(",") { it.name }
                val firstInstall = synchronized(doubleTapHookedMethods) {
                    doubleTapHookedMethods.add(key)
                }
                if (!firstInstall) continue
                module.hook(method).setId("cnHolderDoubleTapComment")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!doubleTapCommentEnabledForCurrentPage() || gRightControlGesture || gCommentDialogShowing) {
                            return@Hooker chain.proceed()
                        }
                        val event = chain.getArg(0) as? MotionEvent ?: return@Hooker chain.proceed()
                        if (isRightControlTouch(event)) return@Hooker chain.proceed()
                        val opened = openCurrentCommentFromDoubleTap()
                        LogUtil.incr(if (opened) "cnHolderDoubleTapOpenCommentOK" else "cnHolderDoubleTapOpenCommentFail")
                        LogUtil.info("国版视频 Holder 双击评论 | class=${method.declaringClass.name} | opened=$opened")
                        if (opened) null else chain.proceed()
                    })
                doubleTapHookCount[0]++
                LogUtil.info("  ✓ 国版视频 Holder 双击评论 ${method.declaringClass.name}.E4")
            }
        } catch (e: Throwable) {
            LogUtil.warn("  国版视频 Holder 双击评论 Hook 失败: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    val retryDelays = longArrayOf(500L, 1500L, 3000L, 6000L, 10000L)
    for (delay in retryDelays) {
        mainHandler.postDelayed({
            if (gMasterOn && gDoubleTapCommentOn && doubleTapHookedMethods.isEmpty()) {
                for (handlerName in doubleTapHandlers) installDoubleTapHandler(handlerName)
            }
        }, delay)
    }
    if (doubleTapHookCount[0] == 0) LogUtil.warn("  双击评论：初始安装未命中，将等待分包类加载后重试")

    try {
        val activityClass = Class.forName("android.app.Activity", false, classLoader)
        val dispatchMethod = activityClass.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
        var downTime = 0L
        var downX = 0f
        var downY = 0f
        var tapCandidate = false
        var consumedDown = -1L
        var collectingDown = -1L
        var pendingFullscreenTarget: FullscreenComment.Target? = null
        val detectors = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<android.view.GestureDetector, Boolean>())
        val detectorTouch = android.view.GestureDetector::class.java.getDeclaredMethod("onTouchEvent", MotionEvent::class.java)
        runCatching {
            module.hook(detectorTouch).setId("commentFirstTapDetector")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    if (Looper.myLooper() == Looper.getMainLooper()) {
                        val ev = chain.getArg(0) as? MotionEvent
                        val detector = chain.thisObject as? android.view.GestureDetector
                        if (detector != null && ev != null && playbackControlGuardEnabled()) {
                            val listener = findFieldValue(detector, "mListener")
                            val doubleTapListener = findFieldValue(detector, "mDoubleTapListener")
                            if (controlGestureTypes.any { it.isInstance(listener) || it.isInstance(doubleTapListener) } &&
                                isPlaybackControlGesture(ev)) {
                                if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                                    val cancel = MotionEvent.obtain(ev)
                                    try {
                                        cancel.action = MotionEvent.ACTION_CANCEL
                                        val args = chain.args.toTypedArray()
                                        args[0] = cancel
                                        chain.proceed(args)
                                    } finally { cancel.recycle() }
                                }
                                LogUtil.incr("playbackControlDetectorBlocked")
                                return@Hooker false
                            }
                        }
                        if (collectingDown >= 0L && detector != null && ev?.actionMasked == MotionEvent.ACTION_UP &&
                            ev.downTime == collectingDown) detectors.add(detector)
                    }
                    chain.proceed()
                })
        }.onFailure { LogUtil.warn("双击评论：无法跟踪延迟单击 ${it.javaClass.simpleName}") }
        var tapOwner: java.lang.ref.WeakReference<Activity>? = null
        module.hook(dispatchMethod)
            .setId("globalDoubleTapComment")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val event = chain.getArg(0) as? MotionEvent ?: return@Hooker chain.proceed()
                if (!gMasterOn || !gDoubleTapCommentOn && !playbackControlGuardEnabled()) return@Hooker chain.proceed()
                val activity = chain.thisObject as? Activity ?: return@Hooker chain.proceed()
                if (activity !== gCurrentActivity || activity.packageName != gPkg) return@Hooker chain.proceed()
                if (event.actionMasked != MotionEvent.ACTION_DOWN && consumedDown == event.downTime) {
                    if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                        consumedDown = -1L
                        val pending = pendingFullscreenTarget
                        pendingFullscreenTarget = null
                        if (event.actionMasked == MotionEvent.ACTION_UP && pending != null &&
                            event.eventTime - event.downTime in 0L..android.view.ViewConfiguration.getLongPressTimeout().toLong())
                            FullscreenComment.postOpen(pending)
                    } else if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE &&
                        ((event.rawX - downX) * (event.rawX - downX) + (event.rawY - downY) * (event.rawY - downY) >
                            android.view.ViewConfiguration.get(activity).scaledTouchSlop.toFloat().let { it * it })) {
                        pendingFullscreenTarget = null
                    }
                    return@Hooker true
                }
                if (!activity.hasWindowFocus()) return@Hooker chain.proceed()
                recordPlaybackControlTouch(activity, event)
                if (!doubleTapCommentEnabledForCurrentPage() || FullscreenComment.nativeGestureBlocked()) {
                    gLastManualTapAt = 0L
                    tapCandidate = false
                    consumedDown = -1L
                    pendingFullscreenTarget = null
                    fullTapTarget = null
                    detectors.clear()
                    return@Hooker chain.proceed()
                }
                val config = android.view.ViewConfiguration.get(activity)
                refreshCommentDialogState()
                if (tapOwner?.get() !== activity) {
                    tapOwner = java.lang.ref.WeakReference(activity)
                    fullTapTarget = null
                    gLastManualTapAt = 0L
                    gRightControlGesture = false
                    tapCandidate = false
                    consumedDown = -1L
                    pendingFullscreenTarget = null
                    detectors.clear()
                }
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    val rightControl = isRightControlTouch(event)
                    val elapsed = event.eventTime - gLastManualTapAt
                    val dx = event.rawX - gLastManualTapX
                    val dy = event.rawY - gLastManualTapY
                    val slop = config.scaledDoubleTapSlop.toFloat()
                    val timeout = android.view.ViewConfiguration.getDoubleTapTimeout().toLong()
                    val nearFirstTap = gLastManualTapAt > 0L && elapsed in 1L..timeout && dx * dx + dy * dy <= slop * slop
                    val inVideoPage = nearFirstTap && !rightControl && if (FullscreenComment.isFullscreenActivity(activity))
                        FullscreenComment.isCurrent(fullTapTarget) else (currentCommentHolder() != null ||
                        rightViewAgencySnapshot().any { isAgencyInCurrentActivityWindow(it) && isRightViewAgencyVisible(it) })
                    val isDoubleTap = inVideoPage && event.pointerCount == 1
                    val dialogBlocked = gCommentDialogShowing && !isCommentDialogCloseGraceActive()
                    if (isDoubleTap && !dialogBlocked) {
                        gRightControlGesture = false
                        gLastManualTapAt = 0L
                        tapCandidate = false
                        consumedDown = event.downTime
                        val cancel = MotionEvent.obtain(event)
                        try {
                            cancel.action = MotionEvent.ACTION_CANCEL
                            for (detector in detectors) runCatching { detector.onTouchEvent(cancel) }
                        } finally {
                            cancel.recycle()
                            detectors.clear()
                        }
                        downX = event.rawX
                        downY = event.rawY
                        pendingFullscreenTarget = if (FullscreenComment.isFullscreenActivity(activity)) fullTapTarget else null
                        if (pendingFullscreenTarget != null) {
                            LogUtil.incr("globalDoubleTapCommentPendingUp")
                            LogUtil.info("全屏双击手势已接管 | 等待第二次抬手后请求当前评论列表 | opened=pending")
                        } else {
                            val opened = openCurrentCommentFromDoubleTap()
                            LogUtil.incr(if (opened) "globalDoubleTapOpenCommentOK" else "globalDoubleTapOpenCommentFail")
                            LogUtil.info("视频双击手势预拦截 | package=$gPkg | hooks=${doubleTapHookCount[0]} | opened=$opened")
                        }
                        return@Hooker true
                    } else if (!rightControl && gLastManualTapAt > 0L && elapsed in 40L..900L &&
                        dx * dx + dy * dy <= slop * slop
                    ) {
                        LogUtil.info(
                            "双击候选被拒 | rightControl=$rightControl | inVideoPage=$inVideoPage | " +
                                "dialogShowing=$gCommentDialogShowing | closeGrace=${isCommentDialogCloseGraceActive()} | elapsed=$elapsed",
                        )
                    }
                    consumedDown = -1L
                    pendingFullscreenTarget = null
                    detectors.clear()
                    gRightControlGesture = rightControl
                    if (gRightControlGesture) {
                        gLastManualTapAt = 0L
                        gSuppressDoubleTapLikeUntil = 0L
                    }
                    downTime = event.downTime
                    downX = event.rawX
                    downY = event.rawY
                    tapCandidate = !gRightControlGesture && event.pointerCount == 1
                } else if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    val slop = config.scaledTouchSlop.toFloat()
                    if (dx * dx + dy * dy > slop * slop) {
                        tapCandidate = false
                        fullTapTarget = null
                        gLastManualTapAt = 0L
                    }
                } else if (event.actionMasked == MotionEvent.ACTION_CANCEL || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                    tapCandidate = false
                    fullTapTarget = null
                    gLastManualTapAt = 0L
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val duration = event.eventTime - downTime
                    val validTap = tapCandidate && event.pointerCount == 1 &&
                        duration in 0L..android.view.ViewConfiguration.getLongPressTimeout().toLong()
                    tapCandidate = false
                    if (!validTap || isRightControlTouch(event)) {
                        gLastManualTapAt = 0L
                        return@Hooker chain.proceed()
                    }
                    fullTapTarget = if (FullscreenComment.isFullscreenActivity(activity)) FullscreenComment.snapshot() else null
                    gLastManualTapAt = event.eventTime
                    gLastManualTapX = event.rawX
                    gLastManualTapY = event.rawY
                    collectingDown = event.downTime
                    try {
                        return@Hooker chain.proceed()
                    } finally {
                        collectingDown = -1L
                    }
                }
                chain.proceed()
            })
        LogUtil.info("  ✓ 双击评论手势隔离：右侧控件点击保持原生行为")
    } catch (e: Throwable) {
        LogUtil.warn("  双击评论手势隔离安装失败: $e")
    }

    if (gNames.doubleTapLikeView.isNotBlank()) {
        try {
            val likeViewClass = Class.forName(gNames.doubleTapLikeView, false, classLoader)
            val pairAction = QueryCandidateContracts.pairAction(likeViewClass)
                ?: error("双击动画 Pair 入口不唯一")
            listOf(pairAction).forEachIndexed { index, method ->
                module.hook(method).setId("doubleTapDiggBlock_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!suppressConfirmedDoubleTapLike()) return@Hooker chain.proceed()
                        LogUtil.incr("doubleTapDiggActionBlocked")
                        null
                    })
            }
            likeViewClass.declaredMethods.filter {
                it.name == "onDoubleTap" && it.parameterTypes.contentEquals(arrayOf(MotionEvent::class.java)) &&
                    it.returnType == Boolean::class.javaPrimitiveType
            }.forEachIndexed { index, method ->
                val key = method.declaringClass.name + "#" + method.name + method.parameterTypes.joinToString(",") { it.name }
                val firstInstall = synchronized(doubleTapHookedMethods) {
                    doubleTapHookedMethods.add(key)
                }
                if (!firstInstall) return@forEachIndexed
                module.hook(method).setId("doubleTapLikeViewOnDoubleTap_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!doubleTapCommentEnabledForCurrentPage()) return@Hooker chain.proceed()
                        refreshCommentDialogState()
                        val event = chain.getArg(0) as? MotionEvent ?: return@Hooker chain.proceed()
                        if (gRightControlGesture || isRightControlTouch(event) ||
                            gCommentDialogShowing && !isCommentDialogCloseGraceActive()
                        ) return@Hooker chain.proceed()
                        if (FullscreenComment.isFullscreenActivity(gCurrentActivity) && FullscreenComment.nativeGestureBlocked())
                            return@Hooker chain.proceed()
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - gLastDoubleTapCommentAt <= 350L) {
                            LogUtil.incr("doubleTapDuplicateConsumed")
                            LogUtil.incr("doubleTapLikeBlocked")
                            return@Hooker true
                        }
                        if (FullscreenComment.isFullscreenActivity(gCurrentActivity)) {
                            if (!FullscreenComment.isCurrent(fullTapTarget)) return@Hooker true
                        }
                        val opened = openCurrentCommentFromDoubleTap()
                        LogUtil.incr(if (opened) "doubleTapOpenCommentOK" else "doubleTapOpenCommentNoAgency")
                        LogUtil.info("双击评论回调命中 | class=${method.declaringClass.name} | opened=$opened")
                        if (opened) {
                            gSuppressDoubleTapLikeUntil = maxOf(gSuppressDoubleTapLikeUntil, now + 1500L)
                            LogUtil.incr("doubleTapLikeBlocked")
                            true
                        } else {
                            LogUtil.incr("doubleTapLikeBlocked")
                            true
                        }
                    })
                doubleTapHookCount[0]++
                LogUtil.info("  ✓ 双击评论 ${method.declaringClass.name}.onDoubleTap")
            }
            LogUtil.info("  ✓ 已确认双击后的点赞动作抑制 ${gNames.doubleTapLikeView}.${pairAction.name}(Pair)")
        } catch (e: Throwable) {
            LogUtil.warn("  双击点赞动作兜底安装失败: $e")
        }
    }

    if (gNames.doubleTapHolderLikeMethod.isNotBlank()) {
        val holderLikeClasses = linkedSetOf(gNames.shortHolder, gNames.holderBaseS1).filter { it.isNotBlank() }
        for (holderClassName in holderLikeClasses) {
            try {
                val holderClass = Class.forName(holderClassName, false, classLoader)
                holderClass.declaredMethods.filter {
                    it.name == gNames.doubleTapHolderLikeMethod &&
                        it.parameterCount == 0 && it.returnType == Void.TYPE
                }.forEachIndexed { index, method ->
                    module.hook(method).setId("doubleTapHolderLikeBlock_$index")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(Hooker { chain ->
                            if (!suppressConfirmedDoubleTapLike()) return@Hooker chain.proceed()
                            LogUtil.incr("doubleTapHolderLikeBlocked")
                            null
                        })
                }
                LogUtil.info("  ✓ 双击最终点赞兜底 $holderClassName.${gNames.doubleTapHolderLikeMethod}()")
            } catch (e: Throwable) {
                LogUtil.warn("  双击最终点赞兜底安装失败($holderClassName): $e")
            }
        }
    }

    installDoubleTapLikeEffectBlock(module, classLoader, pkg)
}

internal fun Hooks.installDoubleTapLikeEffectBlock(module: MainHook, classLoader: ClassLoader, pkg: String) {
    fun likeWindowActive(): Boolean = suppressConfirmedDoubleTapLike()

    if (gNames.doubleTapLikeView.isNotBlank()) try {
        val diggView = Class.forName(gNames.doubleTapLikeView, false, classLoader)
        val action = QueryCandidateContracts.pairAction(diggView) ?: error("双击动画 Pair 入口不唯一")
        module.hook(action).setId("seriesDiggPairEffectBlock")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                if (likeWindowActive()) {
                    LogUtil.incr("doubleTapDiggEffectBlocked")
                    null
                } else chain.proceed()
            })
        LogUtil.info("  ✓ 双击点赞特效拦截 ${diggView.name}.${action.name}")
    } catch (e: Throwable) {
        LogUtil.warn("  双击点赞特效拦截安装失败: $e")
    }

    try {
        val lottieView = Class.forName("com.airbnb.lottie.LottieAnimationView", false, classLoader)
        var hookCount = 0
        for (method in lottieView.declaredMethods) {
            if (method.name != "playAnimation" && method.name != "resumeAnimation") continue
            try {
                module.hook(method).setId("likeEffectLottieBlock_$hookCount")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (likeWindowActive()) {
                            val host = try { chain.thisObject?.javaClass?.name } catch (_: Throwable) { "?" }
                            LogUtil.incr("doubleTapLottieBlocked")
                            LogUtil.info("拦截双击点赞动画 | lottie=${method.name} | host=$host")
                            return@Hooker null
                        }
                        chain.proceed()
                    })
                hookCount++
            } catch (_: Throwable) {}
        }
        if (hookCount > 0) LogUtil.info("  ✓ 双击点赞动画拦截 ${lottieView.name} | hooks=$hookCount")
    } catch (e: Throwable) {
        LogUtil.warn("  双击点赞动画拦截安装失败: $e")
    }
}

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
            if (gCurrentActivity === a) stopPeriodicScan()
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
            val result = chain.proceed()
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

internal fun Hooks.installPugcFilterHook(module: MainHook, classLoader: ClassLoader) {
    PugcFilter.install(module, classLoader, gPkg)
}

internal fun Hooks.installAutoPlayBlockHooks(module: MainHook, classLoader: ClassLoader) {
    StartupPlaybackBlock.install(module, classLoader, gNames.shortPlayerClass)
}

internal fun Hooks.installPlaybackHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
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

    fun hookPlaybackState(className: String, hookId: String) {
        try {
            val c = Class.forName(className, false, classLoader)
            ham(c, "onPlaybackStateChanged", hookId) { chain ->
                val result = chain.proceed()
                try {
                    val state = chain.args.firstOrNull { it is Int } as? Int
                    when (state) {
                        1 -> {
                            onPlaybackSignal(chain.thisObject, false, "$className#state=1")
                            scheduleDefaultSpeedApply("$className#state=1")
                        }
                        2 -> onPlaybackSignal(chain.thisObject, true, "$className#state=2")
                        else -> {
                            val inquirer = chain.args.firstOrNull { arg ->
                                arg?.javaClass?.name?.endsWith(".VideoStateInquirer") == true
                            }
                            updateVideoPausedFromInquirer(inquirer, "$className#inquirer", null)
                        }
                    }
                } catch (e: Throwable) { LogUtil.warn("playback state parse failed: $className: $e") }
                result
            }
            LogUtil.info("  ✓ playback detector: $className")
        } catch (e: Throwable) { LogUtil.warn("  playback detector missing: $className: $e") }
    }

    hookPlaybackState("com.ss.android.videoshop.controller.VideoController", "vcState")
    hookPlaybackState(gNames.playbackState, "nsState")

    fun hookVideoPlayListener(className: String, hookId: String) {
        try {
            val c = Class.forName(className, false, classLoader)
            val captureAgency = className == gNames.rightViewAgency
            ham(c, "onVideoPause", "${hookId}Pause") { chain ->
                if (captureAgency) rememberRightViewAgency(chain.thisObject)
                val result = chain.proceed()
                onPlaybackSignal(chain.thisObject, true, "${className}#onVideoPause")
                if (captureAgency && gRestoreControlsOnPause && gVideoPaused) {
                    val agency = chain.thisObject
                    if (agency != null) enqueueUiRoot(rightViewAgencyRoot(agency))
                }
                result
            }
            ham(c, "onVideoPlay", "${hookId}Play") { chain ->
                if (captureAgency) rememberRightViewAgency(chain.thisObject)
                val result = chain.proceed()
                onPlaybackSignal(chain.thisObject, false, "${className}#onVideoPlay")
                scheduleDefaultSpeedApply("${className}#onVideoPlay")
                result
            }
            ham(c, "onPlaybackStateChanged", "${hookId}State") { chain ->
                if (captureAgency) rememberRightViewAgency(chain.thisObject)
                val result = chain.proceed()
                val state = chain.args.firstOrNull { it is Int } as? Int
                when (state) {
                    1 -> {
                        onPlaybackSignal(chain.thisObject, false, "${className}#state=1")
                        scheduleDefaultSpeedApply("${className}#state=1")
                    }
                    2 -> onPlaybackSignal(chain.thisObject, true, "${className}#state=2")
                }
                result
            }
            LogUtil.info("  ✓ video listener detector: $className")
        } catch (e: Throwable) {
            LogUtil.warn("  video listener detector missing: $className: $e")
        }
    }

    hookVideoPlayListener("com.ss.android.videoshop.mediaview.VideoPatchLayout", "videoPatch")
    hookVideoPlayListener("com.ss.android.videoshop.context.VideoContext", "videoContext")
    hookVideoPlayListener(gNames.rightViewAgency, "rightAgency")
    hookVideoPlayListener("com.dragon.read.component.shortvideo.impl.inject.view.FullScreenViewInjectAgency", "fullScreenAgency")

    val shortVideoHolderClasses = listOf(gNames.holderBaseS1)
    var shortPlaybackHookCount = 0
    shortVideoHolderClasses.forEachIndexed { classIndex, className ->
        try {
            val c = Class.forName(className, false, classLoader)
            ham(c, gNames.shortStateMethod, "shortState_${classIndex}") { chain ->
                val result = chain.proceed()
                try {
                    val holder = chain.thisObject
                    val state = chain.args.firstOrNull { it is Int } as? Int
                    registerShortVideoHolder(holder, state, chain.args.firstOrNull())
                    if (state == 1 || state == 2) {
                        LogUtil.info("播放状态回调命中 | class=$className | method=${gNames.shortStateMethod} | state=$state | visible=${isShortVideoHolderVisible(holder)}")
                        onPlaybackSignal(chain.thisObject, state == 2, "$className#${gNames.shortStateMethod}=$state", holder = true)
                        if (state == 1) scheduleDefaultSpeedApply("$className#${gNames.shortStateMethod}=1")
                    }
                } catch (e: Throwable) {
                    LogUtil.warn("short-video playback parse failed: $className: $e")
                }
                result
            }
            shortPlaybackHookCount++
        } catch (_: Throwable) {}
    }

    try {
        val holderCls = Class.forName(gNames.shortHolder, false, classLoader)
        holderCls.declaredMethods.filter { m ->
            m.name == gNames.shortStateMethod && m.parameterCount == 2 &&
                m.parameterTypes[1] == Integer.TYPE
        }.forEachIndexed { index, method ->
            module.hook(method).setId("shortStateD0_$index")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    val result = chain.proceed()
                    val state = try { chain.getArg(1) as? Int } catch (_: Throwable) { null }
                    registerShortVideoHolder(chain.thisObject, state, chain.args.firstOrNull())
                    if (state == 1) {
                        onPlaybackSignal(chain.thisObject, false, "SingleVideoHolder#${method.name}=1", holder = true)
                        scheduleDefaultSpeedApply("SingleVideoHolder#${method.name}=1")
                    } else if (state == 2) {
                        onPlaybackSignal(chain.thisObject, true, "SingleVideoHolder#${method.name}=2", holder = true)
                    }
                    result
                })
            LogUtil.info("  ✓ SingleVideoHolder 播放状态适配: ${method.name}")
        }
    } catch (e: Throwable) {
        LogUtil.warn("  SingleVideoHolder 状态回调 Hook 未命中: $e")
    }
    try {
        val c = Class.forName(gNames.shortHolder, false, classLoader)
        hac(c, "shortHolderCtor") { chain ->
            val result = chain.proceed()
            registerShortVideoHolder(chain.thisObject)
            result
        }
        val holderBase = Class.forName(gNames.holderBaseS1, false, classLoader)
        val bindOwner = if (holderBase.declaredMethods.any { it.name == "onBind" && it.parameterCount == 2 }) holderBase else c
        ham(bindOwner, "onBind", "shortHolderBind") { chain ->
            if (Looper.myLooper() == Looper.getMainLooper()) onPlaybackHolderRebound(chain.thisObject)
            holderPlayers.remove(chain.thisObject)
            registerShortVideoHolder(chain.thisObject, 0)
            val result = chain.proceed()
            refreshVideoPauseState("short-holder-bind")
            result
        }

        try {
            val nativeClean = ProfileInspector.allMethods(c).single { it.name == gNames.shortControlsMethod &&
                it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE, java.lang.Boolean.TYPE)) }
            module.hook(nativeClean)
                .setId("shortNativeClean")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    if (!shouldForceShortVideoCleanMask()) return@Hooker chain.proceed()
                    try {
                        val requested = chain.getArg(0) as? Boolean
                        if (requested == false) {
                            val args = (chain.args as Array<Any?>).copyOf()
                            args[0] = true
                            LogUtil.incr("shortNativeCleanForce")
                            return@Hooker chain.proceed(args)
                        }
                    } catch (_: Throwable) {}
                    chain.proceed()
                })
            LogUtil.info("  ✓ native clean-screen ${gNames.shortHolder}.${gNames.shortControlsMethod}")
        } catch (e: Throwable) {
            LogUtil.warn("  native clean-screen hook missing: $e")
        }

        module.hook(Class.forName(gNames.holderBaseS1, false, classLoader).getDeclaredMethod(gNames.shortMaskMethod, Boolean::class.java))
            .setId("shortMask")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val result = chain.proceed()
                if (shouldForceShortVideoCleanMask()) rememberAndForceShortVideoMaskInvisible(chain.thisObject)
                result
            })
    } catch (_: Throwable) {}



    if (gPkg == "com.phoenix.read") {
        try {
            val homeFragment = Class.forName(
                "com.dragon.read.component.shortvideo.impl.v2.SeriesBookMallTabFragment",
                false,
                classLoader,
            )
            hac(homeFragment, "cnHomeFragmentCtor") { chain ->
                val result = chain.proceed()
                registerCnHomeFragment(chain.thisObject)
                result
            }
            val homeMaskMethod = gNames.homeFragmentMaskMethod
            if (homeMaskMethod.isBlank()) throw NoSuchMethodException("homeFragmentMaskMethod blank")
            module.hook(homeFragment.getDeclaredMethod(homeMaskMethod, Boolean::class.java))
                .setId("cnHomeMask")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    registerCnHomeFragment(chain.thisObject)

                    val result = if (shouldForceShortVideoCleanMask()) {
                        try {
                            val requested = chain.getArg(0) as? Boolean
                            if (requested == false) {
                                val args = (chain.args as Array<Any?>).copyOf()
                                args[0] = true
                                LogUtil.incr("homeNativeCleanForce")
                                chain.proceed(args)
                            } else chain.proceed()
                        } catch (_: Throwable) { chain.proceed() }
                    } else chain.proceed()
                    forceCnHomeFragmentMaskInvisible(chain.thisObject)
                    result
                })
            LogUtil.info("  ✓ CN home fragment mask ${gNames.homeFragmentMaskMethod}/${gNames.homeFragmentMaskField}")
        } catch (e: Throwable) {
            LogUtil.warn("  CN home fragment mask missing: $e")
        }
    }

    LogUtil.info("  ✓ short-video playback detectors: $shortPlaybackHookCount")

    try {
        val c = Class.forName("com.ss.android.videoshop.mediaview.LayerHostMediaLayout", false, classLoader)
        ham(c, "execCommand", "videoCmd") { chain ->
            var command: Int? = null
            try {
                val cmd = chain.getArg(0)
                if (cmd != null) command = cmd.javaClass.getMethod("getCommand").invoke(cmd) as? Int
            } catch (_: Throwable) {}
            val result = chain.proceed()
            when (command) {
                208 -> onPlaybackSignal(chain.thisObject, true, "command=208")
                207, 214 -> onPlaybackSignal(chain.thisObject, false, "command=$command")
            }
            result
        }
        ham(c, "onVideoPause", "videoPauseDirect") { chain ->
            val result = chain.proceed()
            onPlaybackSignal(chain.thisObject, true, "LayerHostMediaLayout#onVideoPause")
            result
        }
        ham(c, "onVideoPlay", "videoPlayDirect") { chain ->
            val result = chain.proceed()
            onPlaybackSignal(chain.thisObject, false, "LayerHostMediaLayout#onVideoPlay")
            scheduleDefaultSpeedApply("LayerHostMediaLayout#onVideoPlay")
            result
        }
        ham(c, "onPlaybackStateChanged", "videoPlaybackState") { chain ->
            val result = chain.proceed()
            val state = chain.args.firstOrNull { it is Int } as? Int
            when (state) {
                1 -> onPlaybackSignal(chain.thisObject, false, "LayerHostMediaLayout#state=1")
                2 -> onPlaybackSignal(chain.thisObject, true, "LayerHostMediaLayout#state=2")
                else -> {
                    val inquirer = chain.args.firstOrNull { arg ->
                        arg?.javaClass?.name?.endsWith(".VideoStateInquirer") == true
                    }
                    updateVideoPausedFromInquirer(inquirer, "LayerHostMediaLayout#inquirer", null)
                }
            }
            result
        }
        LogUtil.info("  ✓ video command detector")
    } catch (e: Throwable) { LogUtil.warn("  video command detector missing: $e") }

    fun hookToolbarLayer(className: String, hookId: String) {
        try {
            val c = Class.forName(className, false, classLoader)
            hac(c, hookId) { chain ->
                val result = chain.proceed()
                registerVideoToolbarLayer(chain.thisObject)
                refreshVideoPauseState("layer-created:$className")
                result
            }
            LogUtil.info("  ✓ toolbar layer tracker: $className")
        } catch (e: Throwable) { LogUtil.warn("  toolbar layer tracker missing: $className: $e") }
    }
    hookToolbarLayer("com.dragon.read.pages.video.layers.toolbarlayer.ToolbarLayerFixed", "fixedLayer")
    hookToolbarLayer("com.dragon.read.pages.video.customizelayers.CustomizeToolbarLayer", "customLayer")

    fun trackLayerFromCall(chain: XposedInterface.Chain) {
        try { registerVideoToolbarLayer(chain.thisObject) } catch (_: Throwable) {}
    }

    try { val c = Class.forName("com.dragon.read.pages.video.layers.toolbarlayer.ToolbarLayerFixed", false, classLoader)
        ham(c, gNames.fixedToolbarShowMethod, "pb") { chain -> trackLayerFromCall(chain); if (!gMasterOn || !gPlayerOn || (gRestoreControlsOnPause && gVideoPaused)) chain.proceed() else try { if (chain.getArg(0) as? Boolean == true) { LogUtil.incr("btmBlock"); null } else chain.proceed() } catch (_: Exception) { chain.proceed() } }
        LogUtil.info("  ✓ playerBtm") } catch (e: Exception) { LogUtil.warn("  ToolbarLayerFixed 未找到") }

    try { val c = Class.forName("com.dragon.read.pages.video.customizelayers.CustomizeToolbarLayer", false, classLoader)
        ham(c, gNames.customizeToolbarShowMethod, "pt") { chain -> trackLayerFromCall(chain); if (!gMasterOn || !gPlayerOn || (gRestoreControlsOnPause && gVideoPaused)) chain.proceed() else try { if (chain.getArg(0) as? Boolean == true) { LogUtil.incr("topBlock"); null } else chain.proceed() } catch (_: Exception) { chain.proceed() } }
        LogUtil.info("  ✓ playerTop") } catch (e: Exception) { LogUtil.warn("  CustomizeToolbarLayer 未找到") }

    try { val c = Class.forName("com.dragon.read.pages.video.customizelayers.CustomizeToolbarLayer", false, classLoader)
        module.hook(c.getDeclaredMethod(gNames.customizeToolbarApplyMethod, Boolean::class.java, Boolean::class.java, Boolean::class.java)).setId("ctS").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> trackLayerFromCall(chain); if (!gMasterOn || !gPlayerOn || (gRestoreControlsOnPause && gVideoPaused)) chain.proceed() else try { if (chain.getArg(0) as? Boolean == true) { LogUtil.incr("topBlock"); null } else chain.proceed() } catch (_: Exception) { chain.proceed() } })
        LogUtil.info("  ✓ CustomizeToolbarLayer.${gNames.customizeToolbarApplyMethod}") } catch (e: Exception) { LogUtil.warn("  CustomizeToolbarLayer.${gNames.customizeToolbarApplyMethod} 未找到") }

    try { val c = Class.forName(gNames.toolbarBase, false, classLoader)
        hac(c, "toolbarBaseCtor") { chain -> val r = chain.proceed(); registerToolbarBaseLayer(chain.thisObject); r }
        module.hook(c.getDeclaredMethod(gNames.toolbarShowMethod, Boolean::class.java)).setId("gt7c").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
            registerToolbarBaseLayer(chain.thisObject)
            if (!gMasterOn || !gPlayerOn || (gRestoreControlsOnPause && gVideoPaused)) chain.proceed() else try { if (chain.getArg(0) as? Boolean == true) { LogUtil.incr("toolbarBlock"); null } else chain.proceed() } catch (_: Exception) { chain.proceed() }
        })
        LogUtil.info("  ✓ ${gNames.toolbarBase}.${gNames.toolbarShowMethod}") } catch (e: Exception) { LogUtil.warn("  ${gNames.toolbarBase} 未找到") }

    try {
        var parent = Class.forName(gNames.holderBaseS1, false, classLoader).superclass
        var parentIndex = 0
        while (parent != null && parent != Any::class.java) {
            val parentClass = parent
            parentClass.declaredMethods
                .filter { it.name == gNames.shortStateMethod }
                .forEachIndexed { methodIndex, method ->
                    try {
                        module.hook(method)
                            .setId("shortStateParent_${parentIndex}_$methodIndex")
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(Hooker { chain ->
                                val result = chain.proceed()
                                try {
                                    val state = chain.args.firstOrNull { it is Int } as? Int
                                    if (state == 1 || state == 2) {
                                        registerShortVideoHolder(chain.thisObject, state, chain.args.firstOrNull())
                                        onPlaybackSignal(chain.thisObject, state == 2, "${parentClass.name}#${gNames.shortStateMethod}=$state", holder = true)
                                        if (state == 1) scheduleDefaultSpeedApply("${parentClass.name}#${gNames.shortStateMethod}=1")
                                    }
                                } catch (_: Throwable) {}
                                result
                            })
                    } catch (_: Throwable) {}
                }
            parentClass.declaredMethods
                .filter {
                    it.name == "D2" &&
                        it.parameterTypes.size == 2 &&
                        it.parameterTypes[0] == String::class.java &&
                        it.parameterTypes[1] == java.lang.Boolean.TYPE
                }
                .forEachIndexed { methodIndex, method ->
                    try {
                        module.hook(method)
                            .setId("shortPauseMarker_${parentIndex}_$methodIndex")
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(Hooker { chain ->
                                val result = chain.proceed()
                                try {
                                    if (chain.args.firstOrNull() == "pause") {
                                        LogUtil.info("短视频暂停标记命中 | class=${parentClass.name} | method=D2")
                                        onPlaybackSignal(chain.thisObject, true, "${parentClass.name}#D2=pause")
                                    }
                                } catch (_: Throwable) {}
                                result
                            })
                    } catch (_: Throwable) {}
                }
            parent = parentClass.superclass
            parentIndex++
        }
    } catch (e: Throwable) {
        LogUtil.warn("  short-video parent detector missing: $e")
    }

    if (gNames.shortPlayerClass.isNotBlank()) {
        try {
            val playerClass = Class.forName(gNames.shortPlayerClass, false, classLoader)
            ham(playerClass, "pause", "shortPlayerPause") { chain ->
                if (isResidualDoubleTapSingleTapPause()) {
                    LogUtil.incr("doubleTapResidualSingleTapPauseBlocked")
                    LogUtil.info("拦截双击评论后的原生单击暂停 | class=${playerClass.name}")
                    return@ham null
                }
                val result = chain.proceed()
                try {
                    LogUtil.info("短视频播放器暂停命中 | class=${playerClass.name}")
                    if (doubleTapCommentEnabledForCurrentPage() &&
                        android.os.SystemClock.uptimeMillis() - gLastDoubleTapCommentAt <= 2000L
                    ) {
                        val frames = Throwable().stackTrace
                            .filter { it.className != Thread::class.java.name && !it.className.startsWith("de.robv") }
                            .take(10)
                            .joinToString(" <- ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
                        LogUtil.warn("双击后暂停调用栈 | $frames")
                    }
                    onPlaybackSignal(chain.thisObject, true, "${playerClass.name}#pause")
                } catch (_: Throwable) {}
                result
            }
            ham(playerClass, "resume", "shortPlayerResume") { chain ->
                val result = chain.proceed()
                try {
                    LogUtil.info("短视频播放器恢复命中 | class=${playerClass.name}")
                    onPlaybackSignal(chain.thisObject, false, "${playerClass.name}#resume")
                    scheduleDefaultSpeedApply("${playerClass.name}#resume")
                } catch (_: Throwable) {}
                result
            }
            ham(playerClass, "onPlaybackStateChanged", "shortPlayerState") { chain ->
                val result = chain.proceed()
                try {
                    when (val state = chain.args.firstOrNull { it is Int } as? Int) {
                        1 -> {
                            LogUtil.info("短视频播放器状态命中 | class=${playerClass.name} | state=1")
                            onPlaybackSignal(chain.thisObject, false, "${playerClass.name}#state=1")
                            scheduleDefaultSpeedApply("${playerClass.name}#state=1")
                        }
                        2 -> {
                            LogUtil.info("短视频播放器状态命中 | class=${playerClass.name} | state=2")
                            onPlaybackSignal(chain.thisObject, true, "${playerClass.name}#state=2")
                        }
                    }
                } catch (_: Throwable) {}
                result
            }
            LogUtil.info("  ✓ short-video player detector: ${playerClass.name}")
        } catch (e: Throwable) {
            LogUtil.warn("  short-video player detector missing: ${gNames.shortPlayerClass}: $e")
        }
    }
}

internal object ProfileInspector {
    fun criticalProblems(names: TargetNames.Names, loader: ClassLoader): List<String> {
        val problems = ArrayList<String>()
        val holder = load(names.shortHolder, loader)
        val base = load(names.holderBaseS1, loader)
        if (holder == null || base == null || !base.isAssignableFrom(holder)) problems += "holder"
        val controls = base?.let(::allMethods).orEmpty().any { m ->
            m.name == names.shortControlsMethod && m.returnType == Void.TYPE &&
                m.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE, java.lang.Boolean.TYPE))
        }
        if (!controls) problems += "shortControlsMethod"
        val controller = load(names.resolutionController, loader)
        val engine = controller?.let(::fields).orEmpty().any {
            it.name == names.resolutionEngineField && it.type.name == "com.ss.ttvideoengine.TTVideoEngine"
        }
        if (!engine) problems += "resolutionEngineField"
        val modelEntries = controller?.let(::declaredMethods).orEmpty().filter { m ->
            m.name in names.resolutionModelMethods && m.returnType == Void.TYPE &&
                m.parameterTypes.singleOrNull()?.name == "com.ss.ttvideoengine.model.VideoModel"
        }
        if (modelEntries.isEmpty() || names.resolutionModelMethods.any { name -> modelEntries.none { it.name == name } }) {
            problems += "resolutionModelMethods"
        }
        if (names.resolutionApplyMethod.isNotBlank() && controller?.let(::declaredMethods).orEmpty().none { m ->
            m.name == names.resolutionApplyMethod && m.returnType == Void.TYPE &&
                m.parameterTypes.singleOrNull()?.name == "com.ss.ttvideoengine.Resolution"
        }) problems += "resolutionApplyMethod"
        if (names.packageName == TargetNames.CN_PACKAGE) {
            val capsule = load(names.qualityCapsule, loader)
            val toast = load(names.qualityToast, loader)
            val capsuleFields = capsule?.declaredFields.orEmpty().filter { Modifier.isStatic(it.modifiers) }
            if (capsule == null || toast == null || !Toast::class.java.isAssignableFrom(toast) ||
                capsuleFields.none { it.name == names.qualityToastField && it.type == toast } ||
                capsuleFields.none { it.name == names.qualitySpinnerField && it.type == View::class.java } ||
                capsuleFields.none { it.name == names.qualityTextField && it.type == TextView::class.java }
            ) problems += "qualityCapsule"
            val helper = load(names.qualityHelperClass, loader)
            if (helper?.let(::declaredMethods).orEmpty().none {
                it.name == names.qualityCapsuleFinishMethod && Modifier.isStatic(it.modifiers) &&
                    it.returnType == Void.TYPE && it.parameterTypes.contentEquals(
                        arrayOf(String::class.java, String::class.java, Integer.TYPE, Integer.TYPE),
                    )
            }) problems += "qualityCapsuleFinishMethod"
            if (helper?.let(::declaredMethods).orEmpty().count {
                Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                    it.parameterTypes.contentEquals(arrayOf(Integer.TYPE))
            } != 1) problems += "qualityCapsuleCreateMethod"
            if (toast?.let(::declaredMethods).orEmpty().none {
                it.name == "show" && it.parameterCount == 0 && it.returnType == Void.TYPE
            }) problems += "qualityToast"
        }
        return problems
    }

    fun score(names: TargetNames.Names, classLoader: ClassLoader): Int {
        var score = 0
        val holder = load(names.shortHolder, classLoader)
        if (holder != null) {
            score += 24
            if (hasMethod(holder, names.shortControlsMethod, booleanArrayOf(true, true))) score += 10
            if (hasMethod(holder, names.shortMaskMethod, booleanArrayOf(true))) score += 7
            if (holder.declaredMethods.any { it.name == names.shortConfigMethod }) score += 3
            if (holder.declaredMethods.any { it.name == names.shortLayoutResetMethod }) score += 3
            if (holder.declaredMethods.any { it.name == names.shortLandscapeMethod }) score += 3
            if (fieldExists(holder, names.shortMaskField)) score += 3
        }
        val base = load(names.holderBaseS1, classLoader)
        if (base != null) {
            score += 8
            if (base.declaredMethods.any { it.name == names.shortStateMethod }) score += 5
        }
        val controller = load(names.speedController, classLoader)
        if (controller != null) {
            score += 6
            if (hasMethod(controller, names.speedControllerSetMethod, booleanArrayOf(true, false, true))) score += 4
            if (controller.declaredMethods.any { it.name == names.speedControllerCacheMethod }) score += 3
        }
        val resolution = load(names.resolutionController, classLoader)
        if (resolution != null) {
            score += 10
            if (fields(resolution).any { it.name == names.resolutionEngineField &&
                it.type.name == "com.ss.ttvideoengine.TTVideoEngine" }) score += 4
            if (names.resolutionApplyMethod.isNotBlank() && resolution.declaredMethods.any { it.name == names.resolutionApplyMethod }) score += 4
            if (names.resolutionModelMethods.any { name -> resolution.declaredMethods.any {
                it.name == name && it.returnType == Void.TYPE &&
                    it.parameterTypes.singleOrNull()?.name == "com.ss.ttvideoengine.model.VideoModel"
            } }) score += 4
        }
        if (names.doubleTapHandlers.any { load(it, classLoader) != null }) score += 4
        if (load(names.rightViewAgency, classLoader) != null) score += 3
        if (load(names.toolbarBase, classLoader) != null) score += 3
        if (load(names.topZoneTouch, classLoader) != null) score += 2
        if (load(names.playbackState, classLoader) != null) score += 2
        return score.coerceAtMost(100)
    }

    fun load(name: String?, classLoader: ClassLoader): Class<*>? {
        if (name.isNullOrBlank()) return null
        return runCatching { Class.forName(name, false, classLoader) }.getOrNull()
    }

    fun declaredMethods(clazz: Class<*>): List<Method> {
        return runCatching { clazz.declaredMethods.toList() }.getOrDefault(emptyList())
    }

    fun allMethods(clazz: Class<*>): List<Method> {
        val out = LinkedHashMap<String, Method>()
        var current: Class<*>? = clazz
        repeat(5) {
            val c = current ?: return@repeat
            declaredMethods(c).forEach { m -> out.putIfAbsent(signature(m), m) }
            current = c.superclass
        }
        return out.values.toList()
    }

    fun fields(clazz: Class<*>): List<Field> {
        val out = ArrayList<Field>()
        var current: Class<*>? = clazz
        repeat(4) {
            val c = current ?: return@repeat
            runCatching { out += c.declaredFields }.getOrNull()
            current = c.superclass
        }
        return out
    }

    fun boolBoolMethods(clazz: Class<*>): List<Method> {
        return declaredMethods(clazz).filter {
            it.returnType == Void.TYPE && it.parameterTypes.size >= 2 &&
                it.parameterTypes[0] == Boolean::class.javaPrimitiveType &&
                it.parameterTypes[1] == Boolean::class.javaPrimitiveType
        }
    }

    fun boolMethods(clazz: Class<*>): List<Method> {
        return declaredMethods(clazz).filter {
            it.returnType == Void.TYPE && it.parameterTypes.size >= 1 &&
                it.parameterTypes[0] == Boolean::class.javaPrimitiveType
        }
    }

    fun methodNameSet(clazz: Class<*>?): Set<String> {
        if (clazz == null) return emptySet()
        return declaredMethods(clazz).map { it.name }.toHashSet()
    }

    fun motionBooleanMethods(clazz: Class<*>): List<Method> {
        return declaredMethods(clazz).filter {
            it.returnType == Boolean::class.javaPrimitiveType && it.parameterTypes.size == 1 && it.parameterTypes[0] == MotionEvent::class.java
        }
    }

    fun viewFieldCount(clazz: Class<*>): Int {
        return fields(clazz).count { field -> runCatching { View::class.java.isAssignableFrom(field.type) }.getOrDefault(false) }
    }

    fun likelyEngineField(clazz: Class<*>, preferred: String): String? {
        if (fieldExists(clazz, preferred)) return preferred
        return fields(clazz).firstOrNull {
            val n = it.type.name
            n.contains("TTVideoEngine", true) || n.contains("VideoEngine", true)
        }?.name
    }

    fun namedOrUnique(methods: List<Method>, preferred: String): String? {
        methods.firstOrNull { it.name == preferred }?.let { return it.name }
        return methods.map { it.name }.distinct().singleOrNull()
    }

    fun fieldExists(clazz: Class<*>, name: String): Boolean {
        if (name.isBlank()) return false
        return fields(clazz).any { it.name == name }
    }

    fun hasMethod(clazz: Class<*>, name: String, signature: BooleanArray): Boolean {
        if (name.isBlank()) return false
        return declaredMethods(clazz).any { m ->
            if (m.name != name || m.returnType != Void.TYPE || m.parameterTypes.size < signature.size) return@any false
            signature.indices.all { m.parameterTypes[it] == Boolean::class.javaPrimitiveType }
        }
    }

    fun classAffinity(candidate: Class<*>, oldName: String): Int {
        var score = 0
        val oldSimple = oldName.substringAfterLast('.')
        if (candidate.simpleName == oldSimple) score += 7
        val oldPkg = oldName.substringBeforeLast('.', "")
        val newPkg = candidate.name.substringBeforeLast('.', "")
        if (oldPkg.isNotBlank() && newPkg.isNotBlank()) {
            if (oldPkg == newPkg) score += 15
            val oldTail = oldPkg.substringAfterLast('.')
            val newTail = newPkg.substringAfterLast('.')
            if (oldTail.length == newTail.length) score += 2
            if (oldTail.takeLastWhile { it.isDigit() } == newTail.takeLastWhile { it.isDigit() }) score += 1
        }
        return score
    }

    fun isConcrete(clazz: Class<*>): Boolean {
        val m = clazz.modifiers
        return !clazz.isInterface && !Modifier.isAbstract(m) && !clazz.isAnnotation && !clazz.isEnum
    }

    private fun signature(method: Method): String {
        return method.name + method.parameterTypes.joinToString(prefix = "(", postfix = ")") { it.name }
    }
}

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

    if (gNames.resolutionController.isNotBlank()) {
        try {
            val controllerClass = Class.forName(gNames.resolutionController, false, classLoader)
            val engineField = ProfileInspector.fields(controllerClass).single {
                it.name == gNames.resolutionEngineField && it.type.name == "com.ss.ttvideoengine.TTVideoEngine"
            }.apply { isAccessible = true }
            check(gNames.resolutionModelMethods.isNotEmpty()) { "VideoModel入口未定位" }
            for ((methodIndex, methodName) in gNames.resolutionModelMethods.withIndex()) {
                ham(controllerClass, methodName, "maxQualityModel_${methodIndex}") { chain ->
                    val controller = chain.thisObject
                    val model = try { chain.getArg(0) } catch (_: Throwable) { null }
                    val highest = findHighestResolution(model)

                    if (gNames.resolutionApplyMethod.isBlank()) {

                        try {
                            val engineBefore = if (controller != null) engineField.get(controller) else null
                            if (engineBefore != null && highest != null) gEngineMaxResolution[engineBefore] = highest
                        } catch (_: Throwable) {}
                    } else if (controller != null && highest != null) {
                        gControllerMaxResolution[controller] = highest
                    }

                    val result = chain.proceed()
                    try {
                        if (highest != null) {
                            LogUtil.info("最高画质：检测到 $highest rank=${resolutionRank(highest)}")
                            if (gNames.resolutionApplyMethod.isNotBlank()) {

                                if (gMasterOn && gMaxQualityOn) applyHighestViaController(controller, highest)
                            } else {
                                val engine = if (controller != null) engineField.get(controller) else null
                                rememberAndApplyHighestResolution(engine, model)
                            }
                        }
                    } catch (e: Throwable) {
                        LogUtil.warn("最高画质：应用失败: $e")
                    }
                    result
                }
            }

            if (gNames.resolutionApplyMethod.isBlank()) {
                val engineClass = Class.forName("com.ss.ttvideoengine.TTVideoEngine", false, classLoader)
                ham(engineClass, "configResolution", "maxQualityConfig") { chain ->
                    if (!gMasterOn || !gMaxQualityOn) return@ham chain.proceed()
                    val engine = chain.thisObject
                    val highest = try { gEngineMaxResolution[engine] } catch (_: Throwable) { null }
                    if (highest == null) return@ham chain.proceed()
                    try {
                        val requested = chain.getArg(0)
                        if (requested !== highest) {
                            val args = (chain.args as Array<Any?>).copyOf()
                            args[0] = highest
                            LogUtil.info("最高画质：拦截 $requested -> $highest")
                            LogUtil.incr("maxQualityOverride")
                            beginAutomaticQualitySwitch(highest, "engine-override")
                            val result = chain.proceed(args)
                            markAutomaticQualitySwitchSuccess(highest, "engine-override")
                            return@ham result
                        }
                    } catch (_: Throwable) {}
                    chain.proceed()
                }
                LogUtil.info("  ✓ 默认最高画质 ${gNames.resolutionController} + TTVideoEngine")
            } else {
                LogUtil.info("  ✓ 默认最高画质 ${gNames.resolutionController}.${gNames.resolutionApplyMethod}（原生切画质链）")
            }
        } catch (e: Throwable) {
            LogUtil.warn("  默认最高画质 Hook 失败: $e")
        }
    }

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
                    val result = withSpeedSource(chain.thisObject, source) { chain.proceed() }
                    if (reportsUi && source in setOf("LONG_PRESS_RELEASE", "PLAYER_RESTORE", "SPEED_LOCK")) onNativeSpeedSource(source)
                    result
                })
        }
        LogUtil.info("  ✓ 原生长按倍速来源跟踪 | $pkg | hooks=${sourceHooks.size}")
    } catch (e: Throwable) {
        LogUtil.warn("原生长按倍速来源监听不可用: $e")
    }

    try {
        val isOversea = gPkg == TargetNames.OVERSEA_PACKAGE
        val percentPlayerClassName = gNames.speedPlayer.ifBlank { throw ClassNotFoundException("speedPlayer not resolved") }
        val controllerClassName = gNames.speedController
        val controllerSetMethod = gNames.speedControllerSetMethod
        val controllerCacheMethod = gNames.speedControllerCacheMethod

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
        val setPlaySpeed = playerClass.getDeclaredMethod("setPlaySpeed", Integer.TYPE)
        module.hook(setPlaySpeed).setId("defaultSpeedPercentPlayer")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                try { gKnownPercentSpeedPlayers[chain.thisObject] = true } catch (_: Throwable) {}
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
                    gKnownPercentSpeedPlayers[chain.thisObject] = true
                    if (defaultSpeedEnabledNow()) {
                        applySpeedToPercentPlayer(chain.thisObject, "player-$methodName")
                    }
                } catch (_: Throwable) {}
                result
            }
        }

    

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

        LogUtil.info("  ✓ 默认倍速 | profile=${gNames.profileId} | player=$percentPlayerClassName.setPlaySpeed | controller=$controllerClassName.$controllerSetMethod/$controllerCacheMethod | autoplay=setSpeed")
    } catch (e: Throwable) {
        LogUtil.warn("  默认倍速 Hook 失败 | profile=${gNames.profileId}: $e")
    }

    try {
        val speedLayoutClass = Class.forName(
            "com.dragon.read.component.seriessdk.ui.titlebar.VideoSpeedLayout",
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
}

object TargetNames {

    const val CN_PACKAGE = "com.phoenix.read"
    const val OVERSEA_PACKAGE = "com.phoenix.read.oversea.gp"
    val SUPPORTED_CN_VERSIONS = listOf("7.4.7.67")
    val SUPPORTED_OVERSEA_VERSIONS = listOf("7.4.3.32")

    data class Names(
        val profileId: String,
        val packageName: String,
        val versionName: String,

        val structuralFullscreenWatch: Boolean = false,
        val fullscreenWatchClass: String = "",

        val seriesToolbarProfile: String = "none",

        val shortHolder: String,
        val holderBaseS1: String,
        val shortStateMethod: String,
        val shortMaskMethod: String,
        val shortControlsMethod: String,
        val shortConfigMethod: String,
        val shortLayoutResetMethod: String,
        val shortLandscapeMethod: String,
        val shortMultiSpeedMethod: String = "",
        val shortMaskField: String,
        val shortNativeClearField: String,
        val shortCleanManagerField: String,
        val shortMultiSpeedFlagField: String = "",
        val shortPlayerClass: String = "",

        val homeFragmentMaskMethod: String,
        val homeFragmentMaskField: String,
        val seriesFragmentRefreshMethod: String,
        val seriesPagerGetter: String,
        val seriesHolderGetter: String,
        val seriesLayoutFields: List<String>,
        val fixedToolbarShowMethod: String,
        val customizeToolbarShowMethod: String,
        val customizeToolbarApplyMethod: String,
        val toolbarBase: String,

        val progressBar: String,

        val progressBarAlt: String = "",
        val hideView1: String,
        val hideView2: String,

        val oledBright: String,

        val topZoneTouch: String,
        val playbackState: String,
        val adVideoEndShowMethod: String,

        val commentPromotionStateClass: String,
        val commentPromotionTextFields: List<String>,
        val pauseAdEntryClass: String,
        val pauseAdEntryMethod: String,

        val resolutionController: String,
        val resolutionModelMethods: List<String>,
        val resolutionEngineField: String,

        val resolutionApplyMethod: String = "",

        val doubleTapHandlers: List<String>,
        val rightViewAgency: String,
        val rightViewAgencyEventMethod: String,
        val rightContainerField: String = "",

        val feedTabLayoutMethod: String = "",
        val feedTabMaskClass: String = "",
        val feedTabMaskMethod: String = "",

        val qualityCapsule: String = "",
        val qualityCapsuleFinishMethod: String = "",
        val qualityToast: String = "",
        val qualityNoticeClass: String = "",
        val qualityNoticeViewField: String = "",
        val qualityNoticeResolutionMethod: String = "",
        val qualityNoticeEventMethod: String = "",
        val playTipView: String = "",

        val speedPlayer: String = "",
        val speedController: String = "",
        val speedControllerSetMethod: String = "",
        val speedControllerCacheMethod: String = "",
        val speedControllerUiMethod: String = "",
        val speedControllerMediaKeyMethod: String = "",
        val speedControllerSourceField: String = "",
        val speedControllerScopeMethod: String = "",
        val speedControllerCommitMethod: String = "",
        val speedLayoutTextMethod: String = "",

        val downloadConfigClass: String = "",
        val danmakuEntranceClass: String = "",
        val videoInfoHeaderClass: String = "",
        val fullscreenEnterMethod: String = "",
        val fullscreenDataField: String = "",
        val toolbarShowMethod: String = "",
        val oledApplyMethod: String = "",
        val downloadLimitFields: List<String> = emptyList(),
        val qualityHelperClass: String = "",
        val qualityToastField: String = "",
        val qualitySpinnerField: String = "",
        val qualityTextField: String = "",
        val playTipTextField: String = "",
        val playTipShowMethod: String = "",
        val playTipHideMethod: String = "",
        val shortCleanManagerMethod: String = "",
        val autoplayPlayer: String = "",
        val rightBindingMethods: List<String> = emptyList(),

        val kmpAcctService: List<String>,
        val kmpVipModel: String,

        val hideIdNames: List<String>,
        val rightContainerIdNames: List<String> = emptyList(),
        val progressIdNames: List<String>,

        val staticHideIds: List<Int> = emptyList(),
        val staticRightContainerIds: List<Int> = emptyList(),
        val staticProgressIds: List<Int> = emptyList(),
        val staticPlayerToolbarIds: List<Int> = emptyList(),

        val pauseRestoreIds: List<Int> = emptyList(),

        val doubleTapLikeView: String = "",

        val doubleTapHolderLikeMethod: String = "",
    )

    internal val CN = Names(
        profileId = "CN-7.4.7.67",
        packageName = CN_PACKAGE,
        versionName = "7.4.7.67",
        structuralFullscreenWatch = true,
        seriesToolbarProfile = "cn73732",
        shortHolder = "com.dragon.read.component.shortvideo.impl.v2.view.holder.SingleVideoHolder",
        holderBaseS1 = "",
        shortStateMethod = "",
        shortMaskMethod = "",
        shortControlsMethod = "",
        shortConfigMethod = "",
        shortLayoutResetMethod = "",
        shortLandscapeMethod = "",
        shortMultiSpeedMethod = "",
        shortMaskField = "",
        shortNativeClearField = "",
        shortCleanManagerField = "",
        shortMultiSpeedFlagField = "",
        shortPlayerClass = "",
        homeFragmentMaskMethod = "",
        homeFragmentMaskField = "",
        seriesFragmentRefreshMethod = "",
        seriesPagerGetter = "",
        seriesHolderGetter = "",
        seriesLayoutFields = emptyList(),
        fixedToolbarShowMethod = "",
        customizeToolbarShowMethod = "",
        customizeToolbarApplyMethod = "",
        toolbarBase = "",
        danmakuEntranceClass = "com.dragon.read.component.shortvideo.danmaku.PublishDanmakuEntranceView",
        videoInfoHeaderClass = "com.dragon.read.component.shortvideo.impl.infoheader.ShortSeriesInfoHeaderView",
        progressBar = "com.dragon.read.component.seriessdk.ui.progressbarlayer.SSSeekBarFixed",
        progressBarAlt = "",
        hideView1 = "",
        hideView2 = "",
        oledBright = "",
        topZoneTouch = "",
        playbackState = "com.ss.android.videoshop.mediaview.LayerHostMediaLayout",
        adVideoEndShowMethod = "",
        commentPromotionStateClass = "",
        commentPromotionTextFields = emptyList(),
        pauseAdEntryClass = "",
        pauseAdEntryMethod = "",
        resolutionController = "",
        resolutionModelMethods = emptyList(),
        resolutionEngineField = "",
        resolutionApplyMethod = "",
        doubleTapHandlers = emptyList(),
        rightViewAgency = "",
        rightViewAgencyEventMethod = "",
        rightContainerField = "",
        feedTabLayoutMethod = "",
        feedTabMaskClass = "",
        feedTabMaskMethod = "",
        qualityCapsule = "",
        qualityCapsuleFinishMethod = "",
        qualityToast = "",
        qualityNoticeClass = "",
        qualityNoticeViewField = "",
        qualityNoticeResolutionMethod = "",
        qualityNoticeEventMethod = "",
        playTipView = "",
        speedPlayer = "",
        speedController = "com.dragon.read.component.shortvideo.impl.v2.view.adapter.a",
        speedControllerSetMethod = "",
        speedControllerCacheMethod = "",
        speedControllerUiMethod = "",
        speedControllerMediaKeyMethod = "",
        speedControllerSourceField = "",
        speedControllerScopeMethod = "",
        speedControllerCommitMethod = "",
        speedLayoutTextMethod = "",
        downloadConfigClass = "",
        kmpAcctService = emptyList(),
        kmpVipModel = "",
        hideIdNames = listOf("book_container"),
        rightContainerIdNames = listOf("hlg"),
        progressIdNames = listOf("hli", "hsi"),
        doubleTapLikeView = "",
        doubleTapHolderLikeMethod = "",
    )

    internal val OVERSEA = Names(
        profileId = "OVERSEA-7.4.3.32",
        packageName = OVERSEA_PACKAGE,
        versionName = "7.4.3.32",
        structuralFullscreenWatch = true,
        seriesToolbarProfile = "oversea73732",
        shortHolder = "com.dragon.read.component.shortvideo.impl.v2.view.holder.SingleVideoHolder",
        holderBaseS1 = "",
        shortStateMethod = "",
        shortMaskMethod = "",
        shortControlsMethod = "",
        shortConfigMethod = "",
        shortLayoutResetMethod = "",
        shortLandscapeMethod = "",
        shortMultiSpeedMethod = "",
        shortMaskField = "",
        shortNativeClearField = "",
        shortCleanManagerField = "",
        shortMultiSpeedFlagField = "",
        shortPlayerClass = "",
        homeFragmentMaskMethod = "",
        homeFragmentMaskField = "",
        seriesFragmentRefreshMethod = "",
        seriesPagerGetter = "",
        seriesHolderGetter = "",
        seriesLayoutFields = emptyList(),
        fixedToolbarShowMethod = "",
        customizeToolbarShowMethod = "",
        customizeToolbarApplyMethod = "",
        toolbarBase = "",
        danmakuEntranceClass = "com.dragon.read.component.shortvideo.danmaku.PublishDanmakuEntranceView",
        progressBar = "",
        progressBarAlt = "",
        hideView1 = "",
        hideView2 = "",
        oledBright = "",
        topZoneTouch = "",
        playbackState = "com.ss.android.videoshop.mediaview.LayerHostMediaLayout",
        adVideoEndShowMethod = "",
        commentPromotionStateClass = "",
        commentPromotionTextFields = emptyList(),
        pauseAdEntryClass = "",
        pauseAdEntryMethod = "",
        resolutionController = "",
        resolutionModelMethods = emptyList(),
        resolutionEngineField = "",
        resolutionApplyMethod = "",
        doubleTapHandlers = emptyList(),
        rightViewAgency = "",
        rightViewAgencyEventMethod = "",
        rightContainerField = "",
        feedTabLayoutMethod = "",
        feedTabMaskClass = "",
        feedTabMaskMethod = "",
        qualityCapsule = "",
        qualityCapsuleFinishMethod = "",
        qualityToast = "",
        qualityNoticeClass = "",
        qualityNoticeViewField = "",
        qualityNoticeResolutionMethod = "",
        qualityNoticeEventMethod = "",
        playTipView = "",
        speedPlayer = "",
        speedController = "com.dragon.read.component.shortvideo.impl.v2.view.adapter.a",
        speedControllerSetMethod = "",
        speedControllerCacheMethod = "",
        speedControllerUiMethod = "",
        speedControllerMediaKeyMethod = "",
        speedControllerSourceField = "",
        speedControllerScopeMethod = "",
        speedControllerCommitMethod = "",
        speedLayoutTextMethod = "",
        downloadConfigClass = "",
        kmpAcctService = emptyList(),
        kmpVipModel = "",
        hideIdNames = emptyList(),
        rightContainerIdNames = emptyList(),
        progressIdNames = emptyList(),
        doubleTapLikeView = "",
        doubleTapHolderLikeMethod = "",
    )

    internal fun applyOverride(base: Names, o: TargetOverride, detectedVersion: String): Names {
        fun pick(v: String?, fallback: String): String = v?.takeIf { it.isNotBlank() } ?: fallback
        fun pickMiss(key: String, v: String?, fallback: String): String =
            if (!v.isNullOrBlank()) v else if (key in o.missed) "" else fallback
        return base.copy(
            profileId = "AUTO-${if (base.packageName == CN_PACKAGE) "CN" else "OVERSEA"}-$detectedVersion",
            versionName = detectedVersion,
            shortHolder = pick(o.shortHolder, base.shortHolder),
            holderBaseS1 = pickMiss("holderBaseS1", o.holderBaseS1, base.holderBaseS1),
            shortControlsMethod = pickMiss("shortControlsMethod", o.shortControlsMethod, base.shortControlsMethod),
            shortMaskMethod = pickMiss("shortMaskMethod", o.shortMaskMethod, base.shortMaskMethod),
            shortStateMethod = pickMiss("shortStateMethod", o.shortStateMethod, base.shortStateMethod),
            shortConfigMethod = pickMiss("shortConfigMethod", o.shortConfigMethod, base.shortConfigMethod),
            shortLayoutResetMethod = pickMiss("shortLayoutResetMethod", o.shortLayoutResetMethod, base.shortLayoutResetMethod),
            shortLandscapeMethod = pickMiss("shortLandscapeMethod", o.shortLandscapeMethod, base.shortLandscapeMethod),
            shortMultiSpeedMethod = pickMiss("shortMultiSpeedMethod", o.shortMultiSpeedMethod, base.shortMultiSpeedMethod),
            shortMaskField = pickMiss("shortMaskField", o.shortMaskField, base.shortMaskField),
            shortNativeClearField = pickMiss("shortNativeClearField", o.shortNativeClearField, base.shortNativeClearField),
            shortMultiSpeedFlagField = pickMiss("shortMultiSpeedFlagField", o.shortMultiSpeedFlagField, base.shortMultiSpeedFlagField),
            shortPlayerClass = pickMiss("shortPlayerClass", o.shortPlayerClass, base.shortPlayerClass),
            homeFragmentMaskMethod = pickMiss("homeFragmentMaskMethod", o.homeFragmentMaskMethod, base.homeFragmentMaskMethod),
            homeFragmentMaskField = pickMiss("homeFragmentMaskField", o.homeFragmentMaskField, base.homeFragmentMaskField),
            resolutionController = pickMiss("resolutionController", o.resolutionController, base.resolutionController),
            resolutionEngineField = pickMiss("resolutionEngineField", o.resolutionEngineField, base.resolutionEngineField),
            resolutionModelMethods = o.resolutionModelMethods ?: base.resolutionModelMethods,
            resolutionApplyMethod = pickMiss("resolutionApplyMethod", o.resolutionApplyMethod, base.resolutionApplyMethod),
            doubleTapHandlers = o.doubleTapHandlers ?: base.doubleTapHandlers,
            doubleTapLikeView = pickMiss("doubleTapLikeView", o.doubleTapLikeView, base.doubleTapLikeView),
            kmpVipModel = pickMiss("kmpVipModel", o.kmpVipModel, base.kmpVipModel),
            kmpAcctService = o.kmpAcctService ?: base.kmpAcctService,
            commentPromotionStateClass = pickMiss("commentPromotionStateClass", o.commentPromotionStateClass, base.commentPromotionStateClass),
            commentPromotionTextFields = o.commentPromotionTextFields.orEmpty(),
            pauseAdEntryClass = pickMiss("pauseAdEntryClass", o.pauseAdEntryClass, base.pauseAdEntryClass),
            pauseAdEntryMethod = pickMiss("pauseAdEntryMethod", o.pauseAdEntryMethod, base.pauseAdEntryMethod),
            rightViewAgencyEventMethod = pickMiss("rightViewAgencyEventMethod", o.rightViewAgencyEventMethod, base.rightViewAgencyEventMethod),
            shortCleanManagerField = pickMiss("shortCleanManagerField", o.shortCleanManagerField, base.shortCleanManagerField),
            toolbarBase = pickMiss("toolbarBase", o.toolbarBase, base.toolbarBase),
            fixedToolbarShowMethod = pickMiss("fixedToolbarShowMethod", o.fixedToolbarShowMethod, base.fixedToolbarShowMethod),
            customizeToolbarShowMethod = pickMiss("customizeToolbarShowMethod", o.customizeToolbarShowMethod, base.customizeToolbarShowMethod),
            customizeToolbarApplyMethod = pickMiss("customizeToolbarApplyMethod", o.customizeToolbarApplyMethod, base.customizeToolbarApplyMethod),
            topZoneTouch = pickMiss("topZoneTouch", o.topZoneTouch, base.topZoneTouch),
            playbackState = pickMiss("playbackState", o.playbackState, base.playbackState),
            rightViewAgency = pickMiss("rightViewAgency", o.rightViewAgency, base.rightViewAgency),
            rightContainerField = pickMiss("rightContainerField", o.rightContainerField, base.rightContainerField),
            feedTabLayoutMethod = pickMiss("feedTabLayoutMethod", o.feedTabLayoutMethod, base.feedTabLayoutMethod),
            feedTabMaskClass = pickMiss("feedTabMaskClass", o.feedTabMaskClass, base.feedTabMaskClass),
            feedTabMaskMethod = pickMiss("feedTabMaskMethod", o.feedTabMaskMethod, base.feedTabMaskMethod),
            seriesFragmentRefreshMethod = pickMiss("seriesFragmentRefreshMethod", o.seriesFragmentRefreshMethod, base.seriesFragmentRefreshMethod),
            seriesPagerGetter = pickMiss("seriesPagerGetter", o.seriesPagerGetter, base.seriesPagerGetter),
            seriesHolderGetter = pickMiss("seriesHolderGetter", o.seriesHolderGetter, base.seriesHolderGetter),
            seriesLayoutFields = o.seriesLayoutFields ?: base.seriesLayoutFields,
            progressBarAlt = pickMiss("progressBarAlt", o.progressBarAlt, base.progressBarAlt),
            oledBright = pickMiss("oledBright", o.oledBright, base.oledBright),
            adVideoEndShowMethod = pickMiss("adVideoEndShowMethod", o.adVideoEndShowMethod, base.adVideoEndShowMethod),
            qualityCapsule = pickMiss("qualityCapsule", o.qualityCapsule, base.qualityCapsule),
            qualityCapsuleFinishMethod = pickMiss("qualityCapsuleFinishMethod", o.qualityCapsuleFinishMethod, base.qualityCapsuleFinishMethod),
            qualityToast = pickMiss("qualityToast", o.qualityToast, base.qualityToast),
            qualityNoticeClass = pickMiss("qualityNoticeClass", o.qualityNoticeClass, base.qualityNoticeClass),
            qualityNoticeViewField = pickMiss("qualityNoticeViewField", o.qualityNoticeViewField, base.qualityNoticeViewField),
            qualityNoticeResolutionMethod = pickMiss("qualityNoticeResolutionMethod", o.qualityNoticeResolutionMethod, base.qualityNoticeResolutionMethod),
            qualityNoticeEventMethod = pickMiss("qualityNoticeEventMethod", o.qualityNoticeEventMethod, base.qualityNoticeEventMethod),
            playTipView = pickMiss("playTipView", o.playTipView, base.playTipView),
            speedPlayer = pickMiss("speedPlayer", o.speedPlayer, base.speedPlayer),
            speedController = pickMiss("speedController", o.speedController, base.speedController),
            speedControllerSetMethod = pickMiss("speedControllerSetMethod", o.speedControllerSetMethod, base.speedControllerSetMethod),
            speedControllerCacheMethod = pickMiss("speedControllerCacheMethod", o.speedControllerCacheMethod, base.speedControllerCacheMethod),
            speedControllerUiMethod = pickMiss("speedControllerUiMethod", o.speedControllerUiMethod, base.speedControllerUiMethod),
            speedControllerMediaKeyMethod = pickMiss("speedControllerMediaKeyMethod", o.speedControllerMediaKeyMethod, base.speedControllerMediaKeyMethod),
            speedControllerSourceField = pickMiss("speedControllerSourceField", o.speedControllerSourceField, base.speedControllerSourceField),
            speedControllerScopeMethod = pickMiss("speedControllerScopeMethod", o.speedControllerScopeMethod, base.speedControllerScopeMethod),
            speedControllerCommitMethod = pickMiss("speedControllerCommitMethod", o.speedControllerCommitMethod, base.speedControllerCommitMethod),
            speedLayoutTextMethod = pickMiss("speedLayoutTextMethod", o.speedLayoutTextMethod, base.speedLayoutTextMethod),
            downloadConfigClass = pickMiss("downloadConfigClass", o.downloadConfigClass, base.downloadConfigClass),
            danmakuEntranceClass = pick(o.danmakuEntranceClass, base.danmakuEntranceClass.takeIf { detectedVersion == base.versionName }.orEmpty()),
            videoInfoHeaderClass = pick(o.videoInfoHeaderClass, base.videoInfoHeaderClass.takeIf { detectedVersion == base.versionName }.orEmpty()),
            fullscreenEnterMethod = o.fullscreenEnterMethod.orEmpty(),
            fullscreenDataField = o.fullscreenDataField.orEmpty(),
            fullscreenWatchClass = o.fullscreenWatchClass.orEmpty(),
            toolbarShowMethod = o.toolbarShowMethod.orEmpty(),
            oledApplyMethod = o.oledApplyMethod.orEmpty(),
            downloadLimitFields = o.downloadLimitFields.orEmpty(),
            qualityHelperClass = o.qualityHelperClass.orEmpty(),
            qualityToastField = o.qualityToastField.orEmpty(),
            qualitySpinnerField = o.qualitySpinnerField.orEmpty(),
            qualityTextField = o.qualityTextField.orEmpty(),
            playTipTextField = o.playTipTextField.orEmpty(),
            playTipShowMethod = o.playTipShowMethod.orEmpty(),
            playTipHideMethod = o.playTipHideMethod.orEmpty(),
            shortCleanManagerMethod = o.shortCleanManagerMethod.orEmpty(),
            autoplayPlayer = o.autoplayPlayer.orEmpty(),
            rightBindingMethods = o.rightBindingMethods.orEmpty(),
            progressBar = o.progressBar.orEmpty(),
        )
    }

    fun namesFor(pkg: String, versionName: String?, classLoader: ClassLoader? = null): Names {
        val profile = when (pkg) {
            CN_PACKAGE -> CN
            OVERSEA_PACKAGE -> OVERSEA
            else -> throw IllegalArgumentException("Unsupported package: $pkg")
        }
        val version = versionName?.trim()?.substringBefore(' ')
        if (!version.isNullOrEmpty() && version != profile.versionName) {
            LogUtil.warn("当前仅维护 ${profile.profileId}，检测到 $version；非目标版本功能未验证")
        }
        return profile
    }

    fun isSupported(pkg: String, versionName: String?): Boolean {
        val v = versionName?.trim()?.substringBefore(' ') ?: return false
        return when (pkg) {
            CN_PACKAGE -> v in SUPPORTED_CN_VERSIONS
            OVERSEA_PACKAGE -> v in SUPPORTED_OVERSEA_VERSIONS
            else -> false
        }
    }
}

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
