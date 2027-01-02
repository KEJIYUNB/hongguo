package xyz.kejiyu.hongguo.hooks

import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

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
    AdSlotBlock.install(module, classLoader)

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

    try {
        val c = Class.forName(gNames.adVideoEndClass, false, classLoader)
        val show = c.getDeclaredMethod(gNames.adVideoEndShowMethod)
        require(show.returnType == Void.TYPE)
        module.hook(show).setId("veAdI")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                if (gMasterOn && gAdOn) { LogUtil.incr("adVideoEndBlocked"); null } else chain.proceed()
            })
        LogUtil.info("片尾广告展示入口已安装 | ${c.name}.${show.name}")
    } catch (e: Exception) { LogUtil.warn("片尾广告展示入口未安装: $e") }

    try { val c = Class.forName("com.dragon.read.pages.video.layers.adiconlayer.AdIconLayer", false, classLoader)
        ham(c, "handleVideoEvent", "aiAd") { chain -> if (gMasterOn && gAdOn) false else chain.proceed() }
        LogUtil.info("  ✓ 广告图标层") } catch (e: Exception) { LogUtil.warn("  AdIconLayer 未找到: $e") }

    try { val c = Class.forName("com.dragon.read.component.biz.impl.privilege.PrivilegeManager", false, classLoader)
        ham(c, "isVip", "vipIsVip") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        ham(c, "isAnyVip", "vipAny") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        ham(c, "canReadShortStory", "vipRead") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        ham(c, "hasVipShortSeriesPrivilege", "vipSeries") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        c.declaredMethods.filter { it.name == "b" && it.returnType == java.lang.Boolean.TYPE }.forEachIndexed { i, m ->
            try {
                module.hook(m).setId("vipSubType_$i").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() })
            } catch (_: Exception) {}
        }
        ham(c, "hasNoAdFollAllScene", "vipNoAd") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }
        ham(c, "hasNoAdForShortSeries", "vipNoAdS") { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) true else chain.proceed() }

        try {
            val vim = Class.forName("com.dragon.read.user.model.VipInfoModel", false, classLoader)
            val vct = Class.forName("com.dragon.read.rpc.model.VipCommonSubType", false, classLoader)
            val vc = vim.getDeclaredConstructor(String::class.java, String::class.java, String::class.java, Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, vct)
            vc.isAccessible = true
            val de = vct.getEnumConstants()[0]
            val fakeModel = { vc.newInstance("4102444799", "1", "99999999", true, false, 0, true, de) }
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
            module.hook(c.getDeclaredMethod("getVipInfoModel")).setId("vipGetModel").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) vc.newInstance("4102444799", "1", "99999999", true, false, 0, true, de) else chain.proceed() })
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
                val m = c.getDeclaredMethod("getVipInfo")
                if (m.returnType != eCls || java.lang.reflect.Modifier.isAbstract(m.modifiers)) continue
                module.hook(m).setId("kmpVipInfo_$svc").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
                    if (NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)) { try { eCtor.newInstance("1", "4102444799", "99999999", true, true, 0, true, 0, true, 0, true) } catch (_: Exception) { chain.proceed() } } else chain.proceed()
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
