package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Bundle
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object AdSlotBlock {
    private const val PREFIX = "ad_slot_"
    const val SPLASH = "splash"
    const val LANDING = "landing"
    const val IMMERSIVE = "immersive"
    const val FEED_DRAW = "feed_draw"
    const val GAME_LIVE = "game_live"
    const val BANNER = "banner"
    const val REWARD = "reward"

    fun pref(key: String): String = PREFIX + key

    fun value(key: String): Boolean = Hooks.gPrefs?.getBoolean(pref(key), true) ?: true

    fun active(key: String): Boolean = Hooks.gMasterOn && value(key)

    private fun blockActivity(module: MainHook, loader: ClassLoader, className: String, key: String, log: MutableList<String>) {
        runCatching {
            val owner = Class.forName(className, false, loader)
            val create = owner.declaredMethods.firstOrNull {
                it.name == "onCreate" && it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(Bundle::class.java)) &&
                    !Modifier.isStatic(it.modifiers)
            } ?: return@runCatching
            module.hook(create).setId("adSlot_${key}_${owner.simpleName}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    if (!active(key)) return@Hooker chain.proceed()
                    val result = chain.proceed()
                    runCatching { (chain.thisObject as? Activity)?.finish() }
                    result
                })
            log.add(owner.simpleName)
        }.onFailure { LogUtil.warn("广告页拦截未接入 $className: ${it.javaClass.simpleName}") }
    }

    private fun hookReplace(module: MainHook, loader: ClassLoader, className: String, methodName: String,
        key: String, paramCount: Int, value: Any?, log: MutableList<String>) {
        runCatching {
            val owner = Class.forName(className, false, loader)
            val method = owner.declaredMethods.firstOrNull {
                it.name == methodName && it.parameterCount == paramCount && !Modifier.isStatic(it.modifiers)
            } ?: return@runCatching
            module.hook(method).setId("adSlot_${key}_${methodName}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    if (active(key)) value else chain.proceed()
                })
            log.add("${owner.simpleName}.$methodName")
        }.onFailure { LogUtil.warn("广告方法拦截未接入 $className.$methodName: ${it.javaClass.simpleName}") }
    }

    fun install(module: MainHook, loader: ClassLoader) {
        val installed = ArrayList<String>()
        listOf(
            "com.dragon.read.ad.openingscreenad.OpeningScreenADActivity",
            "com.dragon.read.ad.openingscreenad.brand.BrandOriginSplashAdLine",
        ).forEach { blockActivity(module, loader, it, SPLASH, installed) }
        listOf(
            "com.dragon.read.ad.dark.ui.AdLandingActivity",
            "com.dragon.read.ad.dark.ui.NewAdLandingActivity",
            "com.dragon.read.ad.dark.ui.AdSubmitDialogActivity",
            "com.dragon.read.ad.dark.ui.NewAdSubmitDialogActivity",
            "com.dragon.read.ad.dark.download.webmanager.AdDownloadManagerActivity",
            "com.dragon.read.ad.exciting.video.AdBrowserActivity",
            "com.dragon.read.pages.splash.ad.NormalAdLandingActivity",
        ).forEach { blockActivity(module, loader, it, LANDING, installed) }
        listOf(
            "com.dragon.read.ad.immersive.ImmersiveActivity",
            "com.dragon.read.ad.immersive.ImmersiveNaActivity",
            "com.dragon.read.ad.immersive.ImmersiveWebActivity",
        ).forEach { blockActivity(module, loader, it, IMMERSIVE, installed) }
        hookReplace(module, loader, "com.dragon.read.ad.feeddraw.FeedDrawAdManager", "isEmpty", FEED_DRAW, 0, true, installed)
        hookReplace(module, loader, "com.dragon.read.ad.feeddraw.FeedDrawAdManager", "getAd", FEED_DRAW, 0, null, installed)
        hookReplace(module, loader, "com.dragon.read.ad.gamelive.WindmillServiceImpl", "isWindMillEnable", GAME_LIVE, 1, false, installed)
        hookReplace(module, loader, "com.dragon.read.ad.gamelive.WindmillServiceImpl", "useNewWindMill", GAME_LIVE, 0, false, installed)
        hookReplace(module, loader, "com.dragon.read.ad.gamelive.WindmillServiceImpl", "requestGetWindmillData", GAME_LIVE, 8, null, installed)
        hookReplace(module, loader, "com.dragon.read.ad.banner.ShortSeriesBannerController", "n", BANNER, 1, null, installed)
        hookReplace(module, loader, "com.dragon.read.ad.banner.ShortSeriesBannerController", "o", BANNER, 1, null, installed)
        hookReplace(module, loader, "com.dragon.read.ad.exciting.video.ExcitingAdServiceImpl", "openCreative", LANDING, 3, null, installed)
        hookReplace(module, loader, "com.dragon.read.ad.exciting.video.ExcitingAdServiceImpl", "openWebUrl", LANDING, 5, null, installed)
        LogUtil.info("广告位拦截已接入 | count=${installed.size} | ${installed.joinToString()}")
    }
}
