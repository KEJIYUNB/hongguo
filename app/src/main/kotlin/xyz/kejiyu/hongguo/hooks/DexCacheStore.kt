package xyz.kejiyu.hongguo.hooks

import android.content.Context
import xyz.kejiyu.hongguo.LogUtil
import org.luckypray.dexkit.DexKitCacheBridge
import org.luckypray.dexkit.annotations.DexKitExperimentalApi
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(DexKitExperimentalApi::class)
internal object DexCacheStore {
    private const val PREFS_TEXT = "kejiyu_dexkit_cache_text_v1"
    private const val PREFS_LIST = "kejiyu_dexkit_cache_list_v1"
    private val installed = AtomicBoolean(false)

    fun install(context: Context): Boolean {
        if (installed.get()) return true
        synchronized(this) {
            if (installed.get()) return true
            return try {
                DexKitCacheBridge.idleTimeoutMillis = 5_000L
                DexKitCacheBridge.cachePolicy = DexKitCacheBridge.CachePolicy(
                    true,
                    DexKitCacheBridge.CacheFailurePolicy.QUERY_ONLY,
                )
                DexKitCacheBridge.init(Impl(context.applicationContext ?: context))
                installed.set(true)
                true
            } catch (e: Throwable) {
                LogUtil.warn("DEX缓存：初始化失败 ${e.javaClass.simpleName}: ${e.message}")
                false
            }
        }
    }

    private const val SCHEMA = "s17"
    private const val CN_SCHEMA = "s23"

    fun tag(pkg: String, versionCode: Long): String =
        "hongguo:$pkg:$versionCode:${if (pkg == TargetNames.CN_PACKAGE) CN_SCHEMA else SCHEMA}"

    private class Impl(context: Context) : DexKitCacheBridge.Cache {
        private val text = context.getSharedPreferences(PREFS_TEXT, Context.MODE_PRIVATE)
        private val list = context.getSharedPreferences(PREFS_LIST, Context.MODE_PRIVATE)

        override fun getString(key: String, default: String?): String? = text.getString(key, default)

        override fun putString(key: String, value: String) {
            text.edit().putString(key, value).apply()
        }

        override fun getStringList(key: String, default: List<String>?): List<String>? {
            val raw = list.getString(key, null) ?: return default
            return if (raw.isEmpty()) emptyList() else raw.split('\u001F').filter { it.isNotBlank() }
        }

        override fun putStringList(key: String, value: List<String>) {
            list.edit().putString(key, value.joinToString("\u001F")).apply()
        }

        override fun remove(key: String) {
            text.edit().remove(key).apply()
            list.edit().remove(key).apply()
        }

        override fun getAllKeys(): Collection<String> = text.all.keys + list.all.keys

        override fun clearAll() {
            text.edit().clear().apply()
            list.edit().clear().apply()
        }
    }
}

internal object DexTargetStore {
    private const val PREFS = "kejiyu_dex_target_v20"
    private fun prefs(pkg: String) = if (pkg == TargetNames.CN_PACKAGE) "kejiyu_dex_target_cn_v27" else PREFS
    private const val SEP = "\u001F"

    fun load(context: Context, pkg: String, versionCode: Long): TargetOverride? {
        val p = context.getSharedPreferences(prefs(pkg), Context.MODE_PRIVATE)
        if (p.getLong("version=$pkg", -1L) != versionCode) return null
        if (!p.getBoolean("complete", false)) return null
        if (p.getString("newFeatureQuerySchema", "") != "3") return null
        if (p.getString("sourceIdentity", null) != DexSourceIdentity.key(context.applicationInfo)) return null
        fun s(k: String): String? = p.getString(k, null)?.takeIf { it.isNotBlank() }
        fun l(k: String): List<String>? = p.getString(k, null)?.takeIf { it.isNotBlank() }?.split(SEP)
        if (pkg == TargetNames.CN_PACKAGE && versionCode == CnHost.CODE ||
            pkg == TargetNames.OVERSEA_PACKAGE && versionCode == 74332L) {
            val required = listOf("glassFrameClass", "glassBarClass", "glassTabListMethod", "glassItemClass",
                "glassTypeMethod", "glassTextMethod", "glassActivityClass", "glassSelectedField", "glassNavigateMethod")
            val missing = required.filter { s(it) == null }
            if (missing.isNotEmpty()) {
                LogUtil.warn("DEX适配表缺少玻璃导航契约，重新查询 | missing=$missing")
                return null
            }
        }
        if (pkg == TargetNames.OVERSEA_PACKAGE && versionCode == 74332L && l("rightBindingMethods").isNullOrEmpty()) {
            LogUtil.warn("DEX适配表缺少国际版互动文字绑定，重新查询")
            return null
        }
        return runCatching {
            TargetOverride(
            shortHolder = s("shortHolder"),
            holderBaseS1 = s("holderBaseS1"),
            shortControlsMethod = s("shortControlsMethod"),
            shortMaskMethod = s("shortMaskMethod"),
            shortStateMethod = s("shortStateMethod"),
            shortConfigMethod = s("shortConfigMethod"),
            shortLayoutResetMethod = s("shortLayoutResetMethod"),
            shortLandscapeMethod = s("shortLandscapeMethod"),
            shortMultiSpeedMethod = s("shortMultiSpeedMethod"),
            shortMaskField = s("shortMaskField"),
            shortNativeClearField = s("shortNativeClearField"),
            shortCleanManagerField = s("shortCleanManagerField"),
            shortMultiSpeedFlagField = s("shortMultiSpeedFlagField"),
            shortPlayerClass = s("shortPlayerClass"),
            homeFragmentMaskMethod = s("homeFragmentMaskMethod"),
            homeFragmentMaskField = s("homeFragmentMaskField"),
            resolutionController = s("resolutionController"),
            resolutionEngineField = s("resolutionEngineField"),
            resolutionModelMethods = l("resolutionModelMethods"),
            resolutionApplyMethod = s("resolutionApplyMethod"),
            resolutionPreferenceClass = s("resolutionPreferenceClass"),
            resolutionPreferenceMethod = s("resolutionPreferenceMethod"),
            doubleTapHandlers = l("doubleTapHandlers"),
            doubleTapLikeView = s("doubleTapLikeView"),
            kmpVipModel = s("kmpVipModel"),
            kmpAcctService = l("kmpAcctService"),
            commentPromotionStateClass = s("commentPromotionStateClass"),
            commentPromotionTextFields = l("commentPromotionTextFields"),
            pauseAdEntryClass = s("pauseAdEntryClass"),
            pauseAdEntryMethod = s("pauseAdEntryMethod"),
            toolbarBase = s("toolbarBase"),
            topZoneTouch = s("topZoneTouch"),
            playbackState = s("playbackState"),
            rightViewAgency = s("rightViewAgency"),
            rightViewAgencyEventMethod = s("rightViewAgencyEventMethod"),
            rightContainerField = s("rightContainerField"),
            fixedToolbarShowMethod = s("fixedToolbarShowMethod"),
            customizeToolbarShowMethod = s("customizeToolbarShowMethod"),
            customizeToolbarApplyMethod = s("customizeToolbarApplyMethod"),
            feedTabLayoutMethod = s("feedTabLayoutMethod"),
            feedTabMaskClass = s("feedTabMaskClass"),
            feedTabMaskMethod = s("feedTabMaskMethod"),
            seriesFragmentRefreshMethod = s("seriesFragmentRefreshMethod"),
            seriesPagerGetter = s("seriesPagerGetter"),
            seriesHolderGetter = s("seriesHolderGetter"),
            seriesLayoutFields = l("seriesLayoutFields"),
            progressBarAlt = s("progressBarAlt"),
            oledBright = s("oledBright"),
            adVideoEndShowMethod = s("adVideoEndShowMethod"),
            qualityCapsule = s("qualityCapsule"),
            qualityCapsuleFinishMethod = s("qualityCapsuleFinishMethod"),
            qualityToast = s("qualityToast"),
            qualityNoticeClass = s("qualityNoticeClass"),
            qualityNoticeViewField = s("qualityNoticeViewField"),
            qualityNoticeResolutionMethod = s("qualityNoticeResolutionMethod"),
            qualityNoticeEventMethod = s("qualityNoticeEventMethod"),
            playTipView = s("playTipView"),
            speedPlayer = s("speedPlayer"),
            speedController = s("speedController"),
            speedControllerSetMethod = s("speedControllerSetMethod"),
            speedControllerCacheMethod = s("speedControllerCacheMethod"),
            speedControllerUiMethod = s("speedControllerUiMethod"),
            speedControllerMediaKeyMethod = s("speedControllerMediaKeyMethod"),
            speedControllerSourceField = s("speedControllerSourceField"),
            speedControllerScopeMethod = s("speedControllerScopeMethod"),
            speedControllerCommitMethod = s("speedControllerCommitMethod"),
            speedLayoutClass = s("speedLayoutClass"),
            speedLayoutTextMethod = s("speedLayoutTextMethod"),
            downloadConfigClass = s("downloadConfigClass"),
            danmakuEntranceClass = s("danmakuEntranceClass"),
            videoInfoHeaderClass = s("videoInfoHeaderClass"),
            fullscreenEnterMethod = s("fullscreenEnterMethod"),
            fullscreenDataField = s("fullscreenDataField"),
            fullscreenWatchClass = s("fullscreenWatchClass"),
            progressBar = s("progressBar"),
            toolbarShowMethod = s("toolbarShowMethod"),
            oledApplyMethod = s("oledApplyMethod"),
            downloadLimitFields = l("downloadLimitFields"),
            qualityHelperClass = s("qualityHelperClass"),
            qualityToastField = s("qualityToastField"),
            qualitySpinnerField = s("qualitySpinnerField"),
            qualityTextField = s("qualityTextField"),
            playTipTextField = s("playTipTextField"),
            playTipShowMethod = s("playTipShowMethod"),
            playTipHideMethod = s("playTipHideMethod"),
            shortCleanManagerMethod = s("shortCleanManagerMethod"),
            autoplayPlayer = s("autoplayPlayer"),
            rightBindingMethods = l("rightBindingMethods"),
            playerSpeedMethod = s("playerSpeedMethod"),
            playerMediaKeyMethod = s("playerMediaKeyMethod"),
            resolutionPreferenceMode = s("resolutionPreferenceMode"),
            adVideoEndClass = s("adVideoEndClass"),
            hostUiFamily = s("hostUiFamily"),
            glassFrameClass = s("glassFrameClass"),
            glassBarClass = s("glassBarClass"),
            glassTabListMethod = s("glassTabListMethod"),
            glassItemClass = s("glassItemClass"),
            glassTypeMethod = s("glassTypeMethod"),
            glassTextMethod = s("glassTextMethod"),
            glassActivityClass = s("glassActivityClass"),
            glassSelectedField = s("glassSelectedField"),
            glassNavigateMethod = s("glassNavigateMethod"),
            watchStatRecordModel = s("watchStatRecordModel"),
            listenModeConfigHost = s("listenModeConfigHost"),
            listenModeConfigGetter = s("listenModeConfigGetter"),
            listenModeEntryClass = s("listenModeEntryClass"),
            listenModeEntryMethod = s("listenModeEntryMethod"),
            danmakuFactoryClass = s("danmakuFactoryClass"),
            danmakuFactoryMethod = s("danmakuFactoryMethod"),

            fullscreenWatchField = s("fullscreenWatchField"),
            missed = l("missed").orEmpty().toSet(),
            )
        }.getOrNull()
    }

    fun partialProblems(context: Context, pkg: String, versionCode: Long): List<String> {
        val p = context.getSharedPreferences(prefs(pkg), Context.MODE_PRIVATE)
        if (p.getLong("version=$pkg", -1L) != versionCode) return emptyList()
        if (!p.getBoolean("complete", false)) return emptyList()
        if (p.getString("sourceIdentity", null) != DexSourceIdentity.key(context.applicationInfo)) return emptyList()
        return p.getString("partialProblems", null)?.takeIf { it.isNotBlank() }?.split(SEP).orEmpty()
    }

    fun clear(context: Context, pkg: String) {
        context.getSharedPreferences(prefs(pkg), Context.MODE_PRIVATE).edit().clear().commit()
        runCatching { DexKitCacheBridge.clearAllCache() }
            .onFailure { LogUtil.warn("DexKit 缓存清空失败 ${it.javaClass.simpleName}: ${it.message}") }
        LogUtil.info("适配表已清空 | pkg=$pkg")
    }

    fun save(context: Context, pkg: String, versionCode: Long, o: TargetOverride, partialProblems: List<String> = emptyList()) {
        val e = context.getSharedPreferences(prefs(pkg), Context.MODE_PRIVATE).edit().clear()
        e.putLong("version=$pkg", versionCode)
        e.putString("newFeatureQuerySchema", "3")
        e.putString("sourceIdentity", DexSourceIdentity.key(context.applicationInfo))
        fun put(k: String, v: String?) { if (!v.isNullOrBlank()) e.putString(k, v) }
        fun putList(k: String, v: List<String>?) {
            val items = v.orEmpty().filter { it.isNotBlank() }
            if (items.isNotEmpty()) e.putString(k, items.joinToString(SEP))
        }
        put("shortHolder", o.shortHolder)
        put("holderBaseS1", o.holderBaseS1)
        put("shortControlsMethod", o.shortControlsMethod)
        put("shortMaskMethod", o.shortMaskMethod)
        put("shortStateMethod", o.shortStateMethod)
        put("shortConfigMethod", o.shortConfigMethod)
        put("shortLayoutResetMethod", o.shortLayoutResetMethod)
        put("shortLandscapeMethod", o.shortLandscapeMethod)
        put("shortMultiSpeedMethod", o.shortMultiSpeedMethod)
        put("shortMaskField", o.shortMaskField)
        put("shortNativeClearField", o.shortNativeClearField)
        put("shortCleanManagerField", o.shortCleanManagerField)
        put("shortMultiSpeedFlagField", o.shortMultiSpeedFlagField)
        put("shortPlayerClass", o.shortPlayerClass)
        put("homeFragmentMaskMethod", o.homeFragmentMaskMethod)
        put("homeFragmentMaskField", o.homeFragmentMaskField)
        put("resolutionController", o.resolutionController)
        put("resolutionEngineField", o.resolutionEngineField)
        putList("resolutionModelMethods", o.resolutionModelMethods)
        put("resolutionApplyMethod", o.resolutionApplyMethod)
        put("resolutionPreferenceClass", o.resolutionPreferenceClass)
        put("resolutionPreferenceMethod", o.resolutionPreferenceMethod)
        putList("doubleTapHandlers", o.doubleTapHandlers)
        put("doubleTapLikeView", o.doubleTapLikeView)
        put("kmpVipModel", o.kmpVipModel)
        putList("kmpAcctService", o.kmpAcctService)
        put("commentPromotionStateClass", o.commentPromotionStateClass)
        putList("commentPromotionTextFields", o.commentPromotionTextFields)
        put("pauseAdEntryClass", o.pauseAdEntryClass)
        put("pauseAdEntryMethod", o.pauseAdEntryMethod)
        put("toolbarBase", o.toolbarBase)
        put("topZoneTouch", o.topZoneTouch)
        put("playbackState", o.playbackState)
        put("rightViewAgency", o.rightViewAgency)
        put("rightViewAgencyEventMethod", o.rightViewAgencyEventMethod)
        put("rightContainerField", o.rightContainerField)
        put("fixedToolbarShowMethod", o.fixedToolbarShowMethod)
        put("customizeToolbarShowMethod", o.customizeToolbarShowMethod)
        put("customizeToolbarApplyMethod", o.customizeToolbarApplyMethod)
        put("feedTabLayoutMethod", o.feedTabLayoutMethod)
        put("feedTabMaskClass", o.feedTabMaskClass)
        put("feedTabMaskMethod", o.feedTabMaskMethod)
        put("seriesFragmentRefreshMethod", o.seriesFragmentRefreshMethod)
        put("seriesPagerGetter", o.seriesPagerGetter)
        put("seriesHolderGetter", o.seriesHolderGetter)
        putList("seriesLayoutFields", o.seriesLayoutFields)
        put("progressBarAlt", o.progressBarAlt)
        put("oledBright", o.oledBright)
        put("adVideoEndShowMethod", o.adVideoEndShowMethod)
        put("qualityCapsule", o.qualityCapsule)
        put("qualityCapsuleFinishMethod", o.qualityCapsuleFinishMethod)
        put("qualityToast", o.qualityToast)
        put("qualityNoticeClass", o.qualityNoticeClass)
        put("qualityNoticeViewField", o.qualityNoticeViewField)
        put("qualityNoticeResolutionMethod", o.qualityNoticeResolutionMethod)
        put("qualityNoticeEventMethod", o.qualityNoticeEventMethod)
        put("playTipView", o.playTipView)
        put("speedPlayer", o.speedPlayer)
        put("speedController", o.speedController)
        put("speedControllerSetMethod", o.speedControllerSetMethod)
        put("speedControllerCacheMethod", o.speedControllerCacheMethod)
        put("speedControllerUiMethod", o.speedControllerUiMethod)
        put("speedControllerMediaKeyMethod", o.speedControllerMediaKeyMethod)
        put("speedControllerSourceField", o.speedControllerSourceField)
        put("speedControllerScopeMethod", o.speedControllerScopeMethod)
        put("speedControllerCommitMethod", o.speedControllerCommitMethod)
        put("speedLayoutClass", o.speedLayoutClass)
        put("speedLayoutTextMethod", o.speedLayoutTextMethod)
        put("downloadConfigClass", o.downloadConfigClass)
        put("danmakuEntranceClass", o.danmakuEntranceClass)
        put("videoInfoHeaderClass", o.videoInfoHeaderClass)
        put("fullscreenEnterMethod", o.fullscreenEnterMethod)
        put("fullscreenDataField", o.fullscreenDataField)
        put("fullscreenWatchClass", o.fullscreenWatchClass)
        put("progressBar", o.progressBar)
        put("toolbarShowMethod", o.toolbarShowMethod)
        put("oledApplyMethod", o.oledApplyMethod)
        putList("downloadLimitFields", o.downloadLimitFields)
        put("qualityHelperClass", o.qualityHelperClass)
        put("qualityToastField", o.qualityToastField)
        put("qualitySpinnerField", o.qualitySpinnerField)
        put("qualityTextField", o.qualityTextField)
        put("playTipTextField", o.playTipTextField)
        put("playTipShowMethod", o.playTipShowMethod)
        put("playTipHideMethod", o.playTipHideMethod)
        put("shortCleanManagerMethod", o.shortCleanManagerMethod)
        put("autoplayPlayer", o.autoplayPlayer)
        putList("rightBindingMethods", o.rightBindingMethods)
        put("playerSpeedMethod", o.playerSpeedMethod)
        put("playerMediaKeyMethod", o.playerMediaKeyMethod)
        put("resolutionPreferenceMode", o.resolutionPreferenceMode)
        put("adVideoEndClass", o.adVideoEndClass)
        put("hostUiFamily", o.hostUiFamily)
        put("glassFrameClass", o.glassFrameClass)
        put("glassBarClass", o.glassBarClass)
        put("glassTabListMethod", o.glassTabListMethod)
        put("glassItemClass", o.glassItemClass)
        put("glassTypeMethod", o.glassTypeMethod)
        put("glassTextMethod", o.glassTextMethod)
        put("glassActivityClass", o.glassActivityClass)
        put("glassSelectedField", o.glassSelectedField)
        put("glassNavigateMethod", o.glassNavigateMethod)
        put("watchStatRecordModel", o.watchStatRecordModel)
        put("listenModeConfigHost", o.listenModeConfigHost)
        put("listenModeConfigGetter", o.listenModeConfigGetter)
        put("listenModeEntryClass", o.listenModeEntryClass)
        put("listenModeEntryMethod", o.listenModeEntryMethod)
        put("danmakuFactoryClass", o.danmakuFactoryClass)
        put("danmakuFactoryMethod", o.danmakuFactoryMethod)

        put("fullscreenWatchField", o.fullscreenWatchField)
        putList("missed", o.missed.toList())
        putList("partialProblems", partialProblems)
        e.putBoolean("complete", true)
        check(e.commit()) { "DEX适配表提交失败" }
        val ok = true
        val back = runCatching { load(context, pkg, versionCode) }.getOrNull()
        LogUtil.info(
            "DEX适配表写回自检 | commit=$ok | " +
                "holder=${back?.shortHolder} | base=${back?.holderBaseS1} | controls=${back?.shortControlsMethod} | " +
                "mask=${back?.shortMaskMethod} | state=${back?.shortStateMethod} | toolbar=${back?.toolbarBase} | " +
                "toolbarShow=${back?.fixedToolbarShowMethod} | capsule=${back?.qualityCapsule} | toast=${back?.qualityToast} | " +
                "playTip=${back?.playTipView} | likeView=${back?.doubleTapLikeView} | player=${back?.speedPlayer} | " +
                "download=${back?.downloadConfigClass} | danmaku=${back?.danmakuEntranceClass} | fullscreen=${back?.fullscreenEnterMethod}/${back?.fullscreenDataField}",
        )
    }
}
