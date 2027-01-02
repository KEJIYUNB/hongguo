package xyz.kejiyu.hongguo.hooks

import android.view.MotionEvent
import org.luckypray.dexkit.DexKitCacheBridge
import org.luckypray.dexkit.annotations.DexKitExperimentalApi
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.wrap.DexMethod
import xyz.kejiyu.hongguo.LogUtil

internal enum class ProbeState { HIT, MISS, AMBIGUOUS, NATIVE }

internal data class ProbeOutcome(val key: String, val state: ProbeState, val detail: String)

internal data class TargetOverride(
    val shortHolder: String? = null,
    val holderBaseS1: String? = null,
    val shortControlsMethod: String? = null,
    val shortMaskMethod: String? = null,
    val shortStateMethod: String? = null,
    val shortConfigMethod: String? = null,
    val shortLayoutResetMethod: String? = null,
    val shortLandscapeMethod: String? = null,
    val shortMultiSpeedMethod: String? = null,
    val shortMaskField: String? = null,
    val shortNativeClearField: String? = null,
    val shortCleanManagerField: String? = null,
    val shortMultiSpeedFlagField: String? = null,
    val shortPlayerClass: String? = null,
    val homeFragmentMaskMethod: String? = null,
    val homeFragmentMaskField: String? = null,
    val resolutionController: String? = null,
    val resolutionEngineField: String? = null,
    val resolutionModelMethods: List<String>? = null,
    val resolutionApplyMethod: String? = null,
    val resolutionPreferenceClass: String? = null,
    val resolutionPreferenceMethod: String? = null,
    val doubleTapHandlers: List<String>? = null,
    val doubleTapLikeView: String? = null,
    val kmpVipModel: String? = null,
    val kmpAcctService: List<String>? = null,
    val commentPromotionStateClass: String? = null,
    val commentPromotionTextFields: List<String>? = null,
    val pauseAdEntryClass: String? = null,
    val pauseAdEntryMethod: String? = null,
    val toolbarBase: String? = null,
    val topZoneTouch: String? = null,
    val playbackState: String? = null,
    val rightViewAgency: String? = null,
    val rightViewAgencyEventMethod: String? = null,
    val rightContainerField: String? = null,
    val fixedToolbarShowMethod: String? = null,
    val customizeToolbarShowMethod: String? = null,
    val customizeToolbarApplyMethod: String? = null,
    val feedTabLayoutMethod: String? = null,
    val feedTabMaskClass: String? = null,
    val feedTabMaskMethod: String? = null,
    val seriesFragmentRefreshMethod: String? = null,
    val seriesPagerGetter: String? = null,
    val seriesHolderGetter: String? = null,
    val seriesLayoutFields: List<String>? = null,
    val progressBarAlt: String? = null,
    val oledBright: String? = null,
    val adVideoEndShowMethod: String? = null,
    val qualityCapsule: String? = null,
    val qualityCapsuleFinishMethod: String? = null,
    val qualityToast: String? = null,
    val qualityNoticeClass: String? = null,
    val qualityNoticeViewField: String? = null,
    val qualityNoticeResolutionMethod: String? = null,
    val qualityNoticeEventMethod: String? = null,
    val playTipView: String? = null,
    val speedPlayer: String? = null,
    val speedController: String? = null,
    val speedControllerSetMethod: String? = null,
    val speedControllerCacheMethod: String? = null,
    val speedControllerUiMethod: String? = null,
    val speedControllerMediaKeyMethod: String? = null,
    val speedControllerSourceField: String? = null,
    val speedControllerScopeMethod: String? = null,
    val speedControllerCommitMethod: String? = null,
    val speedLayoutClass: String? = null,
    val speedLayoutTextMethod: String? = null,
    val downloadConfigClass: String? = null,
    val danmakuEntranceClass: String? = null,
    val videoInfoHeaderClass: String? = null,
    val fullscreenEnterMethod: String? = null,
    val fullscreenDataField: String? = null,
    val fullscreenWatchClass: String? = null,
    val progressBar: String? = null,
    val toolbarShowMethod: String? = null,
    val oledApplyMethod: String? = null,
    val downloadLimitFields: List<String>? = null,
    val qualityHelperClass: String? = null,
    val qualityToastField: String? = null,
    val qualitySpinnerField: String? = null,
    val qualityTextField: String? = null,
    val playTipTextField: String? = null,
    val playTipShowMethod: String? = null,
    val playTipHideMethod: String? = null,
    val shortCleanManagerMethod: String? = null,
    val autoplayPlayer: String? = null,
    val rightBindingMethods: List<String>? = null,
    val playerSpeedMethod: String? = null,
    val playerMediaKeyMethod: String? = null,
    val resolutionPreferenceMode: String? = null,
    val adVideoEndClass: String? = null,
    val hostUiFamily: String? = null,
    val fullscreenWatchField: String? = null,
    val glassFrameClass: String? = null,
    val glassBarClass: String? = null,
    val glassTabListMethod: String? = null,
    val glassItemClass: String? = null,
    val glassTypeMethod: String? = null,
    val glassTextMethod: String? = null,
    val glassActivityClass: String? = null,
    val glassSelectedField: String? = null,
    val glassNavigateMethod: String? = null,
    val watchStatRecordModel: String? = null,
    val listenModeConfigHost: String? = null,
    val listenModeConfigGetter: String? = null,
    val listenModeEntryClass: String? = null,
    val listenModeEntryMethod: String? = null,
    val danmakuFactoryClass: String? = null,
    val danmakuFactoryMethod: String? = null,
    val missed: Set<String> = emptySet(),
)

internal fun TargetOverride.merge(base: TargetOverride): TargetOverride = TargetOverride(
    glassFrameClass = base.glassFrameClass ?: glassFrameClass,
    glassBarClass = base.glassBarClass ?: glassBarClass,
    glassTabListMethod = base.glassTabListMethod ?: glassTabListMethod,
    glassItemClass = base.glassItemClass ?: glassItemClass,
    glassTypeMethod = base.glassTypeMethod ?: glassTypeMethod,
    glassTextMethod = base.glassTextMethod ?: glassTextMethod,
    glassActivityClass = base.glassActivityClass ?: glassActivityClass,
    glassSelectedField = base.glassSelectedField ?: glassSelectedField,
    glassNavigateMethod = base.glassNavigateMethod ?: glassNavigateMethod,
    watchStatRecordModel = base.watchStatRecordModel ?: watchStatRecordModel,
    listenModeConfigHost = base.listenModeConfigHost ?: listenModeConfigHost,
    listenModeConfigGetter = base.listenModeConfigGetter ?: listenModeConfigGetter,
    listenModeEntryClass = base.listenModeEntryClass ?: listenModeEntryClass,
    listenModeEntryMethod = base.listenModeEntryMethod ?: listenModeEntryMethod,
    danmakuFactoryClass = base.danmakuFactoryClass ?: danmakuFactoryClass,
    danmakuFactoryMethod = base.danmakuFactoryMethod ?: danmakuFactoryMethod,

    shortHolder = base.shortHolder ?: shortHolder,
    holderBaseS1 = base.holderBaseS1 ?: holderBaseS1,
    shortControlsMethod = base.shortControlsMethod ?: shortControlsMethod,
    shortMaskMethod = base.shortMaskMethod ?: shortMaskMethod,
    shortStateMethod = base.shortStateMethod ?: shortStateMethod,
    shortConfigMethod = base.shortConfigMethod ?: shortConfigMethod,
    shortLayoutResetMethod = base.shortLayoutResetMethod ?: shortLayoutResetMethod,
    shortLandscapeMethod = base.shortLandscapeMethod ?: shortLandscapeMethod,
    shortMultiSpeedMethod = base.shortMultiSpeedMethod ?: shortMultiSpeedMethod,
    shortMaskField = base.shortMaskField ?: shortMaskField,
    shortNativeClearField = base.shortNativeClearField ?: shortNativeClearField,
    shortCleanManagerField = base.shortCleanManagerField ?: shortCleanManagerField,
    shortMultiSpeedFlagField = base.shortMultiSpeedFlagField ?: shortMultiSpeedFlagField,
    shortPlayerClass = base.shortPlayerClass ?: shortPlayerClass,
    homeFragmentMaskMethod = base.homeFragmentMaskMethod ?: homeFragmentMaskMethod,
    homeFragmentMaskField = base.homeFragmentMaskField ?: homeFragmentMaskField,
    resolutionController = base.resolutionController ?: resolutionController,
    resolutionEngineField = base.resolutionEngineField ?: resolutionEngineField,
    resolutionModelMethods = base.resolutionModelMethods ?: resolutionModelMethods,
    resolutionApplyMethod = base.resolutionApplyMethod ?: resolutionApplyMethod,
    resolutionPreferenceClass = base.resolutionPreferenceClass ?: resolutionPreferenceClass,
    resolutionPreferenceMethod = base.resolutionPreferenceMethod ?: resolutionPreferenceMethod,
    doubleTapHandlers = base.doubleTapHandlers ?: doubleTapHandlers,
    doubleTapLikeView = base.doubleTapLikeView ?: doubleTapLikeView,
    kmpVipModel = base.kmpVipModel ?: kmpVipModel,
    kmpAcctService = base.kmpAcctService ?: kmpAcctService,
    commentPromotionStateClass = base.commentPromotionStateClass ?: commentPromotionStateClass,
    commentPromotionTextFields = base.commentPromotionTextFields ?: commentPromotionTextFields,
    pauseAdEntryClass = base.pauseAdEntryClass ?: pauseAdEntryClass,
    pauseAdEntryMethod = base.pauseAdEntryMethod ?: pauseAdEntryMethod,
    toolbarBase = base.toolbarBase ?: toolbarBase,
    topZoneTouch = base.topZoneTouch ?: topZoneTouch,
    playbackState = base.playbackState ?: playbackState,
    rightViewAgency = base.rightViewAgency ?: rightViewAgency,
    rightViewAgencyEventMethod = base.rightViewAgencyEventMethod ?: rightViewAgencyEventMethod,
    rightContainerField = base.rightContainerField ?: rightContainerField,
    fixedToolbarShowMethod = base.fixedToolbarShowMethod ?: fixedToolbarShowMethod,
    customizeToolbarShowMethod = base.customizeToolbarShowMethod ?: customizeToolbarShowMethod,
    customizeToolbarApplyMethod = base.customizeToolbarApplyMethod ?: customizeToolbarApplyMethod,
    feedTabLayoutMethod = base.feedTabLayoutMethod ?: feedTabLayoutMethod,
    feedTabMaskClass = base.feedTabMaskClass ?: feedTabMaskClass,
    feedTabMaskMethod = base.feedTabMaskMethod ?: feedTabMaskMethod,
    seriesFragmentRefreshMethod = base.seriesFragmentRefreshMethod ?: seriesFragmentRefreshMethod,
    seriesPagerGetter = base.seriesPagerGetter ?: seriesPagerGetter,
    seriesHolderGetter = base.seriesHolderGetter ?: seriesHolderGetter,
    seriesLayoutFields = base.seriesLayoutFields ?: seriesLayoutFields,
    progressBarAlt = base.progressBarAlt ?: progressBarAlt,
    oledBright = base.oledBright ?: oledBright,
    adVideoEndShowMethod = base.adVideoEndShowMethod ?: adVideoEndShowMethod,
    qualityCapsule = base.qualityCapsule ?: qualityCapsule,
    qualityCapsuleFinishMethod = base.qualityCapsuleFinishMethod ?: qualityCapsuleFinishMethod,
    qualityToast = base.qualityToast ?: qualityToast,
    qualityNoticeClass = base.qualityNoticeClass ?: qualityNoticeClass,
    qualityNoticeViewField = base.qualityNoticeViewField ?: qualityNoticeViewField,
    qualityNoticeResolutionMethod = base.qualityNoticeResolutionMethod ?: qualityNoticeResolutionMethod,
    qualityNoticeEventMethod = base.qualityNoticeEventMethod ?: qualityNoticeEventMethod,
    playTipView = base.playTipView ?: playTipView,
    speedPlayer = base.speedPlayer ?: speedPlayer,
    speedController = base.speedController ?: speedController,
    speedControllerSetMethod = base.speedControllerSetMethod ?: speedControllerSetMethod,
    speedControllerCacheMethod = base.speedControllerCacheMethod ?: speedControllerCacheMethod,
    speedControllerUiMethod = base.speedControllerUiMethod ?: speedControllerUiMethod,
    speedControllerMediaKeyMethod = base.speedControllerMediaKeyMethod ?: speedControllerMediaKeyMethod,
    speedControllerSourceField = base.speedControllerSourceField ?: speedControllerSourceField,
    speedControllerScopeMethod = base.speedControllerScopeMethod ?: speedControllerScopeMethod,
    speedControllerCommitMethod = base.speedControllerCommitMethod ?: speedControllerCommitMethod,
    speedLayoutClass = base.speedLayoutClass ?: speedLayoutClass,
    speedLayoutTextMethod = base.speedLayoutTextMethod ?: speedLayoutTextMethod,
    downloadConfigClass = base.downloadConfigClass ?: downloadConfigClass,
    danmakuEntranceClass = base.danmakuEntranceClass ?: danmakuEntranceClass,
    videoInfoHeaderClass = base.videoInfoHeaderClass ?: videoInfoHeaderClass,
    fullscreenEnterMethod = base.fullscreenEnterMethod ?: fullscreenEnterMethod,
    fullscreenDataField = base.fullscreenDataField ?: fullscreenDataField,
    fullscreenWatchClass = base.fullscreenWatchClass ?: fullscreenWatchClass,
    progressBar = base.progressBar ?: progressBar,
    toolbarShowMethod = base.toolbarShowMethod ?: toolbarShowMethod,
    oledApplyMethod = base.oledApplyMethod ?: oledApplyMethod,
    downloadLimitFields = base.downloadLimitFields ?: downloadLimitFields,
    qualityHelperClass = base.qualityHelperClass ?: qualityHelperClass,
    qualityToastField = base.qualityToastField ?: qualityToastField,
    qualitySpinnerField = base.qualitySpinnerField ?: qualitySpinnerField,
    qualityTextField = base.qualityTextField ?: qualityTextField,
    playTipTextField = base.playTipTextField ?: playTipTextField,
    playTipShowMethod = base.playTipShowMethod ?: playTipShowMethod,
    playTipHideMethod = base.playTipHideMethod ?: playTipHideMethod,
    shortCleanManagerMethod = base.shortCleanManagerMethod ?: shortCleanManagerMethod,
    autoplayPlayer = base.autoplayPlayer ?: autoplayPlayer,
    rightBindingMethods = base.rightBindingMethods ?: rightBindingMethods,
    playerSpeedMethod = base.playerSpeedMethod ?: playerSpeedMethod,
    playerMediaKeyMethod = base.playerMediaKeyMethod ?: playerMediaKeyMethod,
    resolutionPreferenceMode = base.resolutionPreferenceMode ?: resolutionPreferenceMode,
    adVideoEndClass = base.adVideoEndClass ?: adVideoEndClass,
    hostUiFamily = base.hostUiFamily ?: hostUiFamily,
    fullscreenWatchField = base.fullscreenWatchField ?: fullscreenWatchField,
    missed = missed + base.missed,
)

internal val TARGET_FIELDS = listOf(
    "glassFrameClass",
    "glassBarClass",
    "glassTabListMethod",
    "glassItemClass",
    "glassTypeMethod",
    "glassTextMethod",
    "glassActivityClass",
    "glassSelectedField",
    "glassNavigateMethod",

    "fullscreenWatchField",
    "hostUiFamily",
    "adVideoEndClass",
    "resolutionPreferenceMode",
    "playerMediaKeyMethod",
    "playerSpeedMethod",
    "shortHolder",
    "holderBaseS1",
    "shortControlsMethod",
    "shortMaskMethod",
    "shortStateMethod",
    "shortConfigMethod",
    "shortLayoutResetMethod",
    "shortLandscapeMethod",
    "shortMultiSpeedMethod",
    "shortMaskField",
    "shortNativeClearField",
    "shortCleanManagerField",
    "shortMultiSpeedFlagField",
    "shortPlayerClass",
    "homeFragmentMaskMethod",
    "homeFragmentMaskField",
    "resolutionController",
    "resolutionEngineField",
    "resolutionModelMethods",
    "resolutionApplyMethod",
    "resolutionPreferenceClass",
    "resolutionPreferenceMethod",
    "doubleTapHandlers",
    "doubleTapLikeView",
    "kmpVipModel",
    "kmpAcctService",
    "commentPromotionStateClass",
    "commentPromotionTextFields",
    "pauseAdEntryClass",
    "pauseAdEntryMethod",
    "toolbarBase",
    "topZoneTouch",
    "playbackState",
    "rightViewAgency",
    "rightViewAgencyEventMethod",
    "rightContainerField",
    "fixedToolbarShowMethod",
    "customizeToolbarShowMethod",
    "customizeToolbarApplyMethod",
    "feedTabLayoutMethod",
    "feedTabMaskClass",
    "feedTabMaskMethod",
    "seriesFragmentRefreshMethod",
    "seriesPagerGetter",
    "seriesHolderGetter",
    "seriesLayoutFields",
    "progressBarAlt",
    "oledBright",
    "adVideoEndShowMethod",
    "qualityCapsule",
    "qualityCapsuleFinishMethod",
    "qualityToast",
    "qualityNoticeClass",
    "qualityNoticeViewField",
    "qualityNoticeResolutionMethod",
    "qualityNoticeEventMethod",
    "playTipView",
    "speedPlayer",
    "speedController",
    "speedControllerSetMethod",
    "speedControllerCacheMethod",
    "speedControllerUiMethod",
    "speedControllerMediaKeyMethod",
    "speedControllerSourceField",
    "speedControllerScopeMethod",
    "speedControllerCommitMethod",
    "speedLayoutClass",
    "speedLayoutTextMethod",
    "downloadConfigClass",
    "danmakuEntranceClass",
    "videoInfoHeaderClass",
    "fullscreenEnterMethod",
    "fullscreenDataField",
    "fullscreenWatchClass",
    "progressBar",
    "toolbarShowMethod",
    "oledApplyMethod",
    "downloadLimitFields",
    "qualityHelperClass",
    "qualityToastField",
    "qualitySpinnerField",
    "qualityTextField",
    "playTipTextField",
    "playTipShowMethod",
    "playTipHideMethod",
    "shortCleanManagerMethod",
    "autoplayPlayer",
    "rightBindingMethods",
    "watchStatRecordModel",
    "listenModeConfigHost",
    "listenModeConfigGetter",
    "listenModeEntryClass",
    "listenModeEntryMethod",
    "danmakuFactoryClass",
    "danmakuFactoryMethod",
)

internal val TARGET_LIST_FIELDS = setOf(
    "commentPromotionTextFields",
    "resolutionModelMethods",
    "doubleTapHandlers",
    "kmpAcctService",
    "seriesLayoutFields",
    "downloadLimitFields",
    "rightBindingMethods",
)

internal val KEY_TO_FIELD = mapOf(
    "glassFrameClass" to "glassFrameClass",
    "glassBarClass" to "glassBarClass",
    "glassTabListMethod" to "glassTabListMethod",
    "glassItemClass" to "glassItemClass",
    "glassTypeMethod" to "glassTypeMethod",
    "glassTextMethod" to "glassTextMethod",
    "glassActivityClass" to "glassActivityClass",
    "glassSelectedField" to "glassSelectedField",
    "glassNavigateMethod" to "glassNavigateMethod",

    "fullscreenWatchField" to "fullscreenWatchField",
    "hostUiFamily" to "hostUiFamily",
    "adVideoEndClass" to "adVideoEndClass",
    "resolutionPreferenceMode" to "resolutionPreferenceMode",
    "playerMediaKeyMethod" to "playerMediaKeyMethod",
    "playerSpeedMethod" to "playerSpeedMethod",
    "holder" to "shortHolder",
    "holderBase" to "holderBaseS1",
    "shortControlsMethod" to "shortControlsMethod",
    "shortMaskMethod" to "shortMaskMethod",
    "shortStateMethod" to "shortStateMethod",
    "shortConfigMethod" to "shortConfigMethod",
    "shortLayoutResetMethod" to "shortLayoutResetMethod",
    "shortLandscapeMethod" to "shortLandscapeMethod",
    "shortMultiSpeedMethod" to "shortMultiSpeedMethod",
    "shortMaskField" to "shortMaskField",
    "shortPlayerClass" to "shortPlayerClass",
    "homeFragmentMaskMethod" to "homeFragmentMaskMethod",
    "homeFragmentMaskField" to "homeFragmentMaskField",
    "resolutionController" to "resolutionController",
    "resolutionEngineField" to "resolutionEngineField",
    "resolutionApplyMethod" to "resolutionApplyMethod",
    "resolutionPreferenceClass" to "resolutionPreferenceClass",
    "resolutionPreferenceMethod" to "resolutionPreferenceMethod",
    "doubleTapHandlers" to "doubleTapHandlers",
    "doubleTapLikeView" to "doubleTapLikeView",
    "kmpVipModel" to "kmpVipModel",
    "kmpAcctService" to "kmpAcctService",
    "commentPromotionStateClass" to "commentPromotionStateClass",
    "commentPromotionTextFields" to "commentPromotionTextFields",
    "pauseAdEntryClass" to "pauseAdEntryClass",
    "pauseAdEntryMethod" to "pauseAdEntryMethod",
    "toolbarBase" to "toolbarBase",
    "fixedToolbarShowMethod" to "fixedToolbarShowMethod",
    "customizeToolbarShowMethod" to "customizeToolbarShowMethod",
    "customizeToolbarApplyMethod" to "customizeToolbarApplyMethod",
    "topZoneTouch" to "topZoneTouch",
    "playbackState" to "playbackState",
    "rightViewAgency" to "rightViewAgency",
    "rightViewAgencyEventMethod" to "rightViewAgencyEventMethod",
    "feedTabLayoutMethod" to "feedTabLayoutMethod",
    "feedTabMaskClass" to "feedTabMaskClass",
    "feedTabMaskMethod" to "feedTabMaskMethod",
    "seriesFragmentRefreshMethod" to "seriesFragmentRefreshMethod",
    "seriesPagerGetter" to "seriesPagerGetter",
    "seriesHolderGetter" to "seriesHolderGetter",
    "seriesLayoutFields" to "seriesLayoutFields",
    "progressBarAlt" to "progressBarAlt",
    "oledBright" to "oledBright",
    "adVideoEndShowMethod" to "adVideoEndShowMethod",
    "qualityCapsule" to "qualityCapsule",
    "qualityCapsuleFinishMethod" to "qualityCapsuleFinishMethod",
    "qualityToast" to "qualityToast",
    "qualityNoticeClass" to "qualityNoticeClass",
    "qualityNoticeRes" to "qualityNoticeResolutionMethod",
    "qualityNoticeEvent" to "qualityNoticeEventMethod",
    "playTipView" to "playTipView",
    "speedPlayer" to "speedPlayer",
    "speedController" to "speedController",
    "speedControllerSetMethod" to "speedControllerSetMethod",
    "speedControllerCacheMethod" to "speedControllerCacheMethod",
    "speedControllerUiMethod" to "speedControllerUiMethod",
    "speedControllerMediaKeyMethod" to "speedControllerMediaKeyMethod",
    "speedControllerScopeMethod" to "speedControllerScopeMethod",
    "speedControllerCommitMethod" to "speedControllerCommitMethod",
    "speedLayoutClass" to "speedLayoutClass",
    "speedLayoutTextMethod" to "speedLayoutTextMethod",
    "downloadConfigClass" to "downloadConfigClass",
    "danmakuEntranceClass" to "danmakuEntranceClass",
    "videoInfoHeaderClass" to "videoInfoHeaderClass",
    "fullscreenEnterMethod" to "fullscreenEnterMethod",
    "shortNativeClearField" to "shortNativeClearField",
    "shortCleanManagerField" to "shortCleanManagerField",
    "shortMultiSpeedFlagField" to "shortMultiSpeedFlagField",
    "resolutionModelMethods" to "resolutionModelMethods",
    "rightContainerField" to "rightContainerField",
    "qualityNoticeViewField" to "qualityNoticeViewField",
    "speedControllerSourceField" to "speedControllerSourceField",
    "fullscreenDataField" to "fullscreenDataField",
    "fullscreenWatchClass" to "fullscreenWatchClass",
    "progressBar" to "progressBar",
    "toolbarShowMethod" to "toolbarShowMethod",
    "oledApplyMethod" to "oledApplyMethod",
    "downloadLimitFields" to "downloadLimitFields",
    "qualityHelperClass" to "qualityHelperClass",
    "qualityToastField" to "qualityToastField",
    "qualitySpinnerField" to "qualitySpinnerField",
    "qualityTextField" to "qualityTextField",
    "playTipTextField" to "playTipTextField",
    "playTipShowMethod" to "playTipShowMethod",
    "playTipHideMethod" to "playTipHideMethod",
    "shortCleanManagerMethod" to "shortCleanManagerMethod",
    "autoplayPlayer" to "autoplayPlayer",
    "rightBindingMethods" to "rightBindingMethods",
    "watchStatRecordModel" to "watchStatRecordModel",
    "listenModeConfigHost" to "listenModeConfigHost",
    "listenModeConfigGetter" to "listenModeConfigGetter",
    "listenModeEntryClass" to "listenModeEntryClass",
    "listenModeEntryMethod" to "listenModeEntryMethod",
    "danmakuFactoryClass" to "danmakuFactoryClass",
    "danmakuFactoryMethod" to "danmakuFactoryMethod",
)

private const val WATCH_STAT_OWNER = "com.dragon.read.component.biz.impl.record.VideoRecordImpl"
private const val LISTEN_CONFIG = "com.dragon.read.component.shortvideo.config.VideoListenModeConfig"
private const val LISTEN_VIDEO = "com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData"
private const val LISTEN_DETAIL = "com.dragon.read.component.shortvideo.data.saas.video.SaasVideoDetailModel"
private const val LISTEN_PACKAGE = "com.dragon.read.component.shortvideo.impl.listenmode."
private const val DANMAKU_MESSAGE = "com.dragon.community.kmp_video_danmaku.publish.k"

@OptIn(DexKitExperimentalApi::class)
internal class DexTargetProbes(
    private val bridge: DexKitCacheBridge.RecyclableBridge,
    private val classLoader: ClassLoader,
    private val appTag: String,
    private val context: android.content.Context,
    private val onStage: (String, String) -> Unit = { _, _ -> },
    private val onStep: () -> Unit = {},
) {
    private fun classes(key: String, build: org.luckypray.dexkit.query.FindClass.() -> Unit): List<String> {
        val out = LinkedHashSet<String>()
        runCatching {
            bridge.getClassesOrEmpty(keyOf("$key:scoped")) { q ->
                q.searchPackages("com.dragon.read")
                build(q)
            }.forEach { out.add(it.className) }
        }
        runCatching {
            bridge.getClassesOrEmpty(keyOf("$key:global")) { q -> build(q) }
                .forEach { out.add(it.className) }
        }.recoverCatching { error ->
            LogUtil.warn("DEX类缓存查询异常，改为直接查询 | $key | ${error.javaClass.simpleName}")
            bridge.withBridge { dex ->
                dex.findClass(org.luckypray.dexkit.query.FindClass().apply { build(this) }).forEach { out.add(it.name) }
            }
        }.onFailure {
            LogUtil.warn("DEX查询失败 | $key | ${it.javaClass.simpleName}: ${it.message}")
        }
        return out.toList()
    }

    private fun methods(key: String, build: org.luckypray.dexkit.query.FindMethod.() -> Unit): List<DexMethod> {
        val out = LinkedHashMap<String, DexMethod>()
        for (scoped in listOf(true, false)) {
            val scope = if (scoped) "scoped" else "global"
            val hits = runCatching {
                bridge.getMethodsOrEmpty(keyOf("$key:$scope")) { q ->
                    if (scoped) q.searchPackages("com.dragon.read")
                    build(q)
                }
            }.recoverCatching { error ->
                LogUtil.warn("DEX缓存查询异常，改为直接查询 | $key:$scope | ${error.javaClass.simpleName}: ${error.message}")
                var fresh = emptyList<DexMethod>()
                bridge.withBridge { dex ->
                    fresh = dex.findMethod(org.luckypray.dexkit.query.FindMethod().apply {
                        if (scoped) searchPackages("com.dragon.read")
                        build(this)
                    }).map { it.toDexMethod() }
                }
                fresh
            }.onFailure {
                LogUtil.error("DEX查询失败 | $key:$scope", it)
            }.getOrDefault(emptyList())
            for (hit in hits) out["${hit.className}->${hit.name}${hit.methodSign}"] = hit
        }
        return out.values.toList()
    }

    private val outcomes = ArrayList<ProbeOutcome>()
    private var holderClass: Class<*>? = null
    private var holderBaseClass: Class<*>? = null
    private var adapterClass: Class<*>? = null
    private var playerClass: Class<*>? = null
    private var nativeInfoClass: Class<*>? = null
    private var nativeViewFamily = false

    fun results(): List<ProbeOutcome> = outcomes.toList()

    private fun keyOf(name: String) = "$appTag:$name"

    private fun record(key: String, state: ProbeState, detail: String) {
        outcomes += ProbeOutcome(key, state, detail)
        onStep()
        val line = "DEX探测：$key | $detail"
        when (state) {
            ProbeState.HIT -> LogUtil.info("命中 | $line")
            ProbeState.MISS -> LogUtil.warn("未命中 | $line")
            ProbeState.AMBIGUOUS -> LogUtil.warn("不唯一 | $line")
            ProbeState.NATIVE -> LogUtil.info("原生路径 | $line")
        }
    }

    private fun mainClass(names: List<String>): Class<*>? =
        boot(names).filter { ProfileInspector.isConcrete(it) && !it.simpleName.contains('$') }
            .maxByOrNull { ProfileInspector.fields(it).size }

    private fun boot(dexClassNames: List<String>): List<Class<*>> =
        dexClassNames.mapNotNull { name -> runCatching { Class.forName(name, false, classLoader) }.getOrNull() }

    fun probe(): TargetOverride {
        var acc = TargetOverride()
        fun step(title: String, block: () -> TargetOverride) {
            onStage(title, "")
            try {
                acc = acc.merge(block())
            } catch (e: Throwable) {
                LogUtil.warn("DEX探测：$title 异常 | ${e.javaClass.simpleName}: ${e.message}")
            }
        }
        step("定位视频 Holder") { probeHolder() }
        step("解析 Holder 结构槽位") { probeHolderBaseMethods() }
        step("定位播放器") { probePlayer() }
        step("定位倍速控制器") { probeSpeedController() }
        step("定位画质控制器") { probeResolution() }
        step("定位首页片段") { probeHomeFragment() }
        step("定位信息流片段") { probeFeedTab() }
        step("定位播放器工具栏") { probeToolbar() }
        step("定位双击处理器") { probeDoubleTap() }
        step("定位右侧互动区") { probeRightAgency() }
        step("定位 VIP 模型") { probeKmpVip() }
        step("定位暂停广告") { probePauseAd() }
        step("定位评论活动栏") { probeCommentPromotion() }
        step("定位 OLED 亮度") { probeOled() }
        step("定位画质提示") { probeQuality() }
        step("定位复合进度条") { probeProgressBar() }
        step("定位倍速标题") { probeSpeedLayout() }
        step("定位下载配置") { probeDownload() }
        step("定位选集片段") { probeSeriesFragment() }
        step("定位顶部手势区") { probeTopZoneTouch() }
        step("定位播放状态源") { probePlaybackState() }
        step("定位弹幕及作品信息控件") { probeInfoControls() }
        step("定位原生横屏全屏入口") { probeFullscreen() }
        step("定位全屏观看按钮") { probeFullscreenWatch() }
        step("定位清屏管理器") { probeCleanManager() }
        step("定位自动播放及右侧文字绑定") { probeRemainingControls() }
        step("定位玻璃底栏与导航契约") { probeGlassNavigation() }
        step("定位观看时长记录模型") { probeWatchStat() }
        step("定位后台听剧配置与入口") { probeListenMode() }
        step("定位弹幕消息工厂") { probeDanmakuPublish() }
        return acc
    }

    private fun probeGlassNavigation(): TargetOverride {
        val frameNames = classes("glass-frame") { matcher { className("com.dragon.read.widget.BottomTabFrameLayout", StringMatchType.Equals) } }
        val barNames = classes("glass-bar") { matcher { className("com.dragon.read.widget.BottomTabBarLayout", StringMatchType.Equals) } }
        val frames = boot(frameNames).filter { android.widget.FrameLayout::class.java.isAssignableFrom(it) }
        val bars = boot(barNames).filter { android.view.ViewGroup::class.java.isAssignableFrom(it) && NewFeatureContracts.listGetter(it) != null }
        val frame = frames.singleOrNull()
        val bar = bars.singleOrNull()
        fun hit(key: String, value: String?, count: Int = 0) {
            record(key, if (value != null) ProbeState.HIT else if (count > 1) ProbeState.AMBIGUOUS else ProbeState.MISS,
                value ?: "候选=$count")
        }
        hit("glassFrameClass", frame?.name, frames.size)
        hit("glassBarClass", bar?.name, bars.size)
        val list = bar?.let(NewFeatureContracts::listGetter)
        val item = list?.let { NewFeatureContracts.element(it.genericReturnType) }
        val type = item?.let(NewFeatureContracts::typeGetter)
        val text = item?.let(NewFeatureContracts::textGetter)
        val activities = boot(classes("glass-main-activity") { matcher {
            className("com.dragon.read.pages.main.MainFragmentActivity", StringMatchType.Equals)
        } }).filter { android.app.Activity::class.java.isAssignableFrom(it) }
        val activity = activities.singleOrNull()
        val navs = if (activity != null && type != null) NewFeatureContracts.navigation(activity, type.returnType) else emptyList()
        val nav = navs.singleOrNull()
        val fields = if (nav != null && type != null) {
            val used = readFieldNames(nav)
            activity!!.declaredFields.filter { it.type == type.returnType && it.name in used }
        } else emptyList()
        val selected = fields.singleOrNull()
        hit("glassTabListMethod", list?.name)
        hit("glassItemClass", item?.name)
        hit("glassTypeMethod", type?.name)
        hit("glassTextMethod", text?.name)
        hit("glassActivityClass", activity?.name, activities.size)
        hit("glassNavigateMethod", nav?.name, navs.size)
        hit("glassSelectedField", selected?.name, fields.size)
        return TargetOverride(glassFrameClass = frame?.name, glassBarClass = bar?.name,
            glassTabListMethod = list?.name, glassItemClass = item?.name, glassTypeMethod = type?.name,
            glassTextMethod = text?.name, glassActivityClass = activity?.name,
            glassNavigateMethod = nav?.name, glassSelectedField = selected?.name)
    }

    private fun probeHolder(): TargetOverride {
        val names = classes("holder.identity") {
            matcher { usingStrings(listOf("SingleVideoHolder"), StringMatchType.Equals, false) }
        } + classes("holder.residual") {
            matcher { className("SingleVideoHolder", StringMatchType.Contains, false) }
        }
        val candidates = boot(names.distinct()).flatMap { type ->
            listOfNotNull(type, runCatching { type.enclosingMethod?.declaringClass }.getOrNull(),
                runCatching { type.enclosingClass }.getOrNull())
        }.distinct().filter { type ->
            ProfileInspector.isConcrete(type) && android.view.View::class.java.let { view ->
                ProfileInspector.fields(type).any { view.isAssignableFrom(it.type) }
            } && AdaptiveUiContracts.stateMethod(type) != null &&
                generateSequence(type.superclass) { it.superclass }.any { it.name == "com.dragon.read.recyler.AbsRecyclerViewHolder" }
        }
        val loaded = candidates.singleOrNull()
        if (loaded == null) {
            record("holder", if (candidates.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
                "语义及继承候选=${candidates.map { it.name }}")
            return TargetOverride()
        }
        holderClass = loaded
        val parent = loaded.superclass
        holderBaseClass = parent
        record("holder", ProbeState.HIT, "${loaded.name} | 字符串/EnclosingMethod及播放器状态接口验证")
        record("holderBase", ProbeState.HIT, parent.name)
        val panels = boot(classes("nativeInfo.panel") {
            matcher { usingStrings(listOf("ShortSeriesInfoPanel"), StringMatchType.Equals, false) }
        }).filter { type -> android.widget.FrameLayout::class.java.isAssignableFrom(type) &&
            ProfileInspector.fields(loaded).any { it.type == type } && type.declaredConstructors.any {
                it.parameterTypes.contentEquals(arrayOf(android.content.Context::class.java, Integer.TYPE))
            } }
        val fragment = ProfileInspector.load("com.dragon.read.component.shortvideo.impl.v2.ShortSeriesSingleFragment", classLoader)
        val dialogs = fragment?.let(::declaredMethods).orEmpty().filter {
            it.returnType == android.app.Dialog::class.java && it.parameterTypes.map { p -> p.name } == listOf(
                "android.content.Context", "com.dragon.read.component.shortvideo.api.model.CommentLaunchArgs")
        }
        nativeInfoClass = panels.singleOrNull()
        nativeViewFamily = nativeInfoClass != null && dialogs.size == 1
        val family = if (nativeViewFamily) "native_views" else "unknown"
        record("hostUiFamily", ProbeState.HIT, "$family | panel=${nativeInfoClass?.name} | nativeCommentDialogs=${dialogs.size}")
        return TargetOverride(shortHolder = loaded.name, holderBaseS1 = parent.name,
            hostUiFamily = family, videoInfoHeaderClass = nativeInfoClass?.name)

    }

    private fun probeHolderBaseMethods(): TargetOverride {
        val base = holderBaseClass ?: return TargetOverride()
        var out = TargetOverride()
        val slots = DexStructuralResolver.resolve(bridge, classLoader, holderClass?.name, base.name, appTag)
        out = if (slots.controlsMethod != null) {
            record("shortControlsMethod", ProbeState.HIT, slots.controlsMethod)
            out.copy(shortControlsMethod = slots.controlsMethod)
        } else {
            record("shortControlsMethod", ProbeState.MISS, "结构槽位未定位")
            out
        }
        val maskCandidates = declaredMethods(base).filter { m ->
            m.returnType == Void.TYPE && m.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE)) &&
                callsCallee(m, "setVisibility")
        }.filter { maskViewFields(it).isNotEmpty() }.map { it.name }.distinct()
        val maskPicked = if (maskCandidates.size == 1) {
            maskCandidates.first()
        } else if (maskCandidates.isNotEmpty()) {
            val anchored = maskCandidates.filter { name ->
                usesStringDirect(base, name, "changeMaskViewBg")
            }
            anchored.singleOrNull() ?: slots.maskMethod?.takeIf { it in maskCandidates }
        } else {
            slots.maskMethod
        }
        out = if (maskPicked != null) {
            val state = ProbeState.HIT
            record("shortMaskMethod", state, if (maskCandidates.size > 1) "$maskPicked | 候选=$maskCandidates" else maskPicked)
            out.copy(shortMaskMethod = maskPicked)
        } else {
            record("shortMaskMethod", ProbeState.MISS, "结构槽位未定位")
            out
        }
        out = if (slots.stateMethod != null) {
            record("shortStateMethod", ProbeState.HIT, slots.stateMethod)
            out.copy(shortStateMethod = slots.stateMethod)
        } else {
            record("shortStateMethod", ProbeState.MISS, "结构槽位未定位")
            out
        }
        val config = pickRunner(base, "shortConfigMethod") {
            declaredMethods(base).filter { m ->
                m.returnType == Void.TYPE && m.parameterTypes.contentEquals(
                    arrayOf(android.content.res.Configuration::class.java),
                )
            }.map { it.name }.distinct()
        }
        out = if (config != null) {
            record("shortConfigMethod", ProbeState.HIT, config)
            out.copy(shortConfigMethod = config)
        } else {
            record("shortConfigMethod", ProbeState.MISS, "无 (Configuration)V")
            out
        }
        val reset = pickRunner(base, "shortLayoutResetMethod") {
            declaredMethods(base).filter { m ->
                m.returnType == Void.TYPE && m.parameterCount == 0 && callsCallee(m, "setRadius")
            }.map { it.name }.distinct()
        }
        out = if (reset != null) {
            record("shortLayoutResetMethod", ProbeState.HIT, reset)
            out.copy(shortLayoutResetMethod = reset)
        } else {
            record("shortLayoutResetMethod", ProbeState.MISS, "无调用 setRadius 的 ()V")
            out
        }
        val landscape = pickRunner(base, "shortLandscapeMethod") {
            declaredMethods(base).filter { m ->
                m.returnType == Void.TYPE && m.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE)) &&
                    usesString(m, "key_is_reader_cot_outter_mode")
            }.map { it.name }.distinct()
        }
        out = if (landscape != null) {
            record("shortLandscapeMethod", ProbeState.HIT, landscape)
            out.copy(shortLandscapeMethod = landscape)
        } else {
            record("shortLandscapeMethod", ProbeState.MISS, "无 carrier 反转方法")
            out
        }
        val multi = pickRunner(base, "shortMultiSpeedMethod") {
            declaredMethods(base).filter { m ->
                m.returnType == Void.TYPE && m.parameterCount == 0 && usesString(m, "enterMultipleSpeed")
            }.map { it.name }.distinct()
        } ?: methods("multiSpeed.anchor") {
            matcher {
                declaredClass(base.name, StringMatchType.Equals, false)
                returnType("void")
                paramTypes()
                usingStrings(listOf("enterMultipleSpeed"), StringMatchType.Contains, false)
            }
        }.map { it.name }.distinct().singleOrNull()
        out = if (multi != null) {
            record("shortMultiSpeedMethod", ProbeState.HIT, multi)
            out.copy(shortMultiSpeedMethod = multi)
        } else {
            record("shortMultiSpeedMethod", ProbeState.MISS, "无 enterMultipleSpeed 方法")
            out
        }
        val maskField = pickMaskField(out.shortMaskMethod, base)
        out = if (maskField != null) {
            record("shortMaskField", ProbeState.HIT, maskField)
            out.copy(shortMaskField = maskField)
        } else {
            record("shortMaskField", ProbeState.MISS, "遮罩方法未读 View 字段")
            out
        }
        if (slots.notes.isNotBlank()) LogUtil.info("结构槽位 | ${slots.notes}")
        return out
    }

    private fun pickText(methodName: String?, owner: Class<*>): String? {
        if (methodName.isNullOrBlank()) return null
        val method = declaredMethods(owner).firstOrNull { it.name == methodName } ?: return null
        val views = ProfileInspector.fields(owner).filter {
            android.view.View::class.java.isAssignableFrom(it.type) && it.type != android.widget.TextView::class.java
        }
        if (views.isEmpty()) return null
        val touched = fieldNamesUsedBy(method)
        val hit = views.filter { it.name in touched }
        if (hit.size == 1) return hit.first().name
        if (hit.size > 1) {
            val scored = hit.map { field ->
                field to (if (!java.lang.reflect.Modifier.isFinal(field.modifiers)) 10 else 0) + (if (field.type == android.view.View::class.java) 5 else 0)
            }.sortedByDescending { it.second }
            if (scored.size == 1 || scored[0].second > scored[1].second) return scored[0].first.name
        }
        return null
    }

    private val maskFieldCache = HashMap<String, List<String>>()

    private val typeUseCache = HashMap<java.lang.reflect.Method, Set<String>>()

    private fun methodTypeNames(method: java.lang.reflect.Method): Set<String> =
        typeUseCache.getOrPut(method) {
            var found: Set<String> = emptySet()
            runCatching {
                bridge.withBridge { dex ->
                    found = dex.findMethod(org.luckypray.dexkit.query.FindMethod().apply {
                        matcher(org.luckypray.dexkit.query.matchers.MethodMatcher().apply {
                            declaredClass(method.declaringClass.name, StringMatchType.Equals, false)
                            name(method.name, StringMatchType.Equals, false)
                            paramTypes(*method.parameterTypes)
                            returnType(method.returnType)
                        })
                    }).firstOrNull()?.usingFields
                        ?.map { it.field.typeName }
                        ?.toSet()
                        .orEmpty()
                }
            }
            found
        }

    private fun maskViewFields(method: java.lang.reflect.Method): List<String> =
        maskFieldCache.getOrPut(method.toGenericString()) {
            var found: List<String> = emptyList()
            runCatching {
                bridge.withBridge { dex ->
                    val query = org.luckypray.dexkit.query.FindMethod().apply {
                        matcher(org.luckypray.dexkit.query.matchers.MethodMatcher().apply {
                            declaredClass(method.declaringClass.name, StringMatchType.Equals, false)
                            name(method.name, StringMatchType.Equals, false)
                            paramTypes(*method.parameterTypes)
                            returnType(method.returnType)
                        })
                    }
                    found = dex.findMethod(query).firstOrNull()?.usingFields
                        ?.filter { it.field.typeName == "android.view.View" }
                        ?.map { it.field.fieldName }
                        .orEmpty()
                }
            }
            found
        }

    private fun pickMaskField(methodName: String?, owner: Class<*>): String? {
        if (methodName.isNullOrBlank()) return null
        val method = declaredMethods(owner).singleOrNull { it.name == methodName && it.returnType == Void.TYPE &&
            it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE)) } ?: return null
        val names = maskViewFields(method).distinct()
        if (names.size == 1) return names.first()
        if (names.size > 1) {
            val mutable = names.mapNotNull { name -> owner.declaredFields.firstOrNull { it.name == name } }
                .filter { !java.lang.reflect.Modifier.isFinal(it.modifiers) }
            mutable.singleOrNull()?.let { return it.name }
        }
        return pickText(methodName, owner)
    }

    private fun readFieldNames(method: java.lang.reflect.Method): Set<String> {
        var result = emptySet<String>()
        bridge.withBridge { dex ->
            val query = org.luckypray.dexkit.query.FindMethod().apply { matcher {
                declaredClass(method.declaringClass.name, StringMatchType.Equals)
                name(method.name, StringMatchType.Equals)
                paramTypes(*method.parameterTypes)
                returnType(method.returnType)
            } }
            result = dex.findMethod(query).singleOrNull()?.usingFields.orEmpty()
                .filter { it.usingType.isRead() && it.field.declaredClassName == method.declaringClass.name }
                .map { it.field.fieldName }.toSet()
        }
        return result
    }

    private val fieldUseCache = HashMap<java.lang.reflect.Method, Set<String>>()

    private fun fieldNamesUsedBy(method: java.lang.reflect.Method): Set<String> =
        fieldUseCache.getOrPut(method) {
            var found: Set<String> = emptySet()
            runCatching {
                bridge.withBridge { dex ->
                    val query = org.luckypray.dexkit.query.FindMethod().apply {
                        matcher(org.luckypray.dexkit.query.matchers.MethodMatcher().apply {
                            declaredClass(method.declaringClass.name, StringMatchType.Equals, false)
                            name(method.name, StringMatchType.Equals, false)
                            paramTypes(*method.parameterTypes)
                            returnType(method.returnType)
                        })
                    }
                    val hit = dex.findMethod(query).firstOrNull()
                    found = hit?.usingFields?.mapNotNull { it.field.fieldName }?.toSet().orEmpty()
                }
            }
            found
        }

    private fun declaredMethods(clazz: Class<*>): List<java.lang.reflect.Method> =
        runCatching { clazz.declaredMethods.toList() }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList())

    private val calleeCache = HashMap<String, Boolean>()
    private val stringCache = HashMap<String, Boolean>()

    private fun methodsCallingIn(method: java.lang.reflect.Method, calleeName: String): Boolean =
        calleeCache.getOrPut("${method.toGenericString()}#$calleeName") {
            val hits = bridge.getMethodsOrEmpty(keyOf("call:${method.toGenericString()}:$calleeName")) {
                matcher {
                    declaredClass(method.declaringClass.name, StringMatchType.Equals, false)
                    name(method.name, StringMatchType.Equals, false)
                    paramTypes(*method.parameterTypes)
                    returnType(method.returnType)
                    addInvoke(MethodMatcher().apply { name(calleeName, StringMatchType.Equals, false) })
                }
            }
            hits.isNotEmpty()
        }

    private fun methodsUsingIn(method: java.lang.reflect.Method, value: String): Boolean =
        stringCache.getOrPut("${method.toGenericString()}#$value") {
            val hits = bridge.getMethodsOrEmpty(keyOf("str:${method.toGenericString()}:$value")) {
                matcher {
                    declaredClass(method.declaringClass.name, StringMatchType.Equals, false)
                    name(method.name, StringMatchType.Equals, false)
                    paramTypes(*method.parameterTypes)
                    returnType(method.returnType)
                    usingStrings(listOf(value), StringMatchType.Contains, false)
                }
            }
            hits.isNotEmpty()
        }

    private fun usesStringDirect(owner: Class<*>, methodName: String, value: String): Boolean = runCatching {
        bridge.getMethodsOrEmpty(keyOf("strd:${owner.name}.$methodName:$value")) {
            matcher {
                declaredClass(owner.name, StringMatchType.Equals, false)
                name(methodName, StringMatchType.Equals, false)
                usingStrings(listOf(value), StringMatchType.Contains, false)
            }
        }.isNotEmpty()
    }.getOrDefault(false)

    private fun appliesPlaybackSpeed(method: java.lang.reflect.Method): Boolean {
        var hit = false
        runCatching {
            bridge.withBridge { dex ->
                hit = dex.findMethod(org.luckypray.dexkit.query.FindMethod().apply {
                    matcher(org.luckypray.dexkit.query.matchers.MethodMatcher().apply {
                        declaredClass(method.declaringClass.name, StringMatchType.Equals, false)
                        name(method.name, StringMatchType.Equals, false)
                        paramTypes(*method.parameterTypes)
                        returnType(method.returnType)
                        addInvoke(MethodMatcher().apply {
                            paramTypes("float", "boolean", "boolean", DexMethodContracts.SOURCE_CLASS)
                            returnType("void")
                        })
                    })
                }).isNotEmpty()
            }
        }
        return hit
    }

    private fun callsCallee(method: java.lang.reflect.Method, calleeName: String): Boolean =
        runCatching { methodsCallingIn(method, calleeName) }.getOrDefault(false)

    private fun usesString(method: java.lang.reflect.Method, value: String): Boolean =
        runCatching { methodsUsingIn(method, value) }.getOrDefault(false)

    private fun pickRunner(owner: Class<*>, key: String, candidates: () -> List<String>): String? {
        val names = runCatching(candidates).onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList()).distinct()
        if (names.size == 1) return names.first()
        if (names.isEmpty()) return null
        LogUtil.warn("结构槽位：$key 候选不唯一 $names")
        return null
    }

    private fun probePlayer(): TargetOverride {
        val speeds = methods("player.speed.semantic") {
            matcher {
                paramTypes(Integer.TYPE)
                returnType("void")
                usingStrings(listOf("setPlaySpeed speed="), StringMatchType.Contains, false)
            }
        }
        val named = methods("player.speed.named") {
            matcher { name("setPlaySpeed", StringMatchType.Equals, false); paramTypes(Integer.TYPE); returnType("void") }
        }
        val stateInterface = holderClass?.let(AdaptiveUiContracts::stateMethod)?.parameterTypes?.first()
        val candidates = (speeds + named).mapNotNull { hit ->
            val owner = ProfileInspector.load(hit.className, classLoader) ?: return@mapNotNull null
            if (!ProfileInspector.isConcrete(owner) || !AdaptiveUiContracts.isVideoEngine(owner) ||
                stateInterface?.isAssignableFrom(owner) != true) return@mapNotNull null
            declaredMethods(owner).singleOrNull { it.name == hit.name && it.returnType == Void.TYPE &&
                !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.parameterTypes.contentEquals(arrayOf(Integer.TYPE)) }
        }.distinct()
        val speed = candidates.singleOrNull()
        if (speed == null) {
            record("shortPlayerClass", if (candidates.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
                "与 Holder 状态接口同源候选=${candidates.map { it.toGenericString() }}")
            return TargetOverride()
        }
        val owner = speed.declaringClass
        playerClass = owner
        val key = stateInterface?.methods?.filter { it.parameterCount == 0 && it.returnType == String::class.java }
            ?.singleOrNull()?.let { slot -> declaredMethods(owner).singleOrNull {
                it.name == slot.name && it.parameterCount == 0 && it.returnType == String::class.java
            } }
        record("shortPlayerClass", ProbeState.HIT, owner.name)
        record("playerSpeedMethod", ProbeState.HIT, speed.toGenericString())
        record("playerMediaKeyMethod", if (key != null) ProbeState.HIT else ProbeState.MISS, key?.name ?: "无唯一媒体键读取入口")
        return TargetOverride(shortPlayerClass = owner.name, speedPlayer = owner.name,
            playerSpeedMethod = speed.name, playerMediaKeyMethod = key?.name)
    }

    private fun probeSpeedController(): TargetOverride {
        val classNames = runCatching {
            bridge.getClassesOrEmpty(keyOf("speedController.classes")) {
                searchPackages("com.dragon.read")
                matcher {
                    className("v2.view.adapter.", StringMatchType.Contains, false)
                }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList()).map { it.className }
        val loaded = QueryCandidateContracts.speedController(boot(classNames))
        if (loaded == null) {
            record("speedController", ProbeState.MISS, "候选=${classNames.size}")
            return TargetOverride()
        }
        adapterClass = loaded
        record("speedController", ProbeState.HIT, loaded.name)
        var out = TargetOverride(speedController = loaded.name)
        val methods = declaredMethods(loaded)
        val set = methods.filter {
            it.returnType == Void.TYPE && it.parameterTypes.contentEquals(
                arrayOf(java.lang.Boolean.TYPE, java.lang.Float.TYPE, java.lang.Boolean.TYPE),
            )
        }.map { it.name }.distinct()
        out = if (set.size == 1) {
            record("speedControllerSetMethod", ProbeState.HIT, set.first())
            out.copy(speedControllerSetMethod = set.first())
        } else if (set.isNotEmpty()) {
            val preferred = set.filter { name ->
                val m = methods.firstOrNull { it.name == name && it.parameterTypes.size == 3 } ?: return@filter false
                appliesPlaybackSpeed(m)
            }.singleOrNull()
            if (preferred != null) {
                record("speedControllerSetMethod", ProbeState.HIT, "$preferred | 候选=$set")
                out.copy(speedControllerSetMethod = preferred)
            } else {
                record("speedControllerSetMethod", ProbeState.MISS, "候选=$set")
                out
            }
        } else {
            record("speedControllerSetMethod", ProbeState.MISS, "候选=$set")
            out
        }
        val cache = methods.filter {
            it.parameterTypes.contentEquals(arrayOf(String::class.java)) && it.returnType == java.lang.Float.TYPE
        }.map { it.name }.distinct()
        out = if (cache.size == 1) {
            record("speedControllerCacheMethod", ProbeState.HIT, cache.first())
            out.copy(speedControllerCacheMethod = cache.first())
        } else {
            record("speedControllerCacheMethod", ProbeState.MISS, "候选=$cache")
            out
        }
        val ui = methods.filter {
            it.returnType == Void.TYPE && it.parameterTypes.contentEquals(
                arrayOf(java.lang.Float.TYPE, java.lang.Boolean.TYPE),
            )
        }.map { it.name }.distinct()
        out = if (ui.size == 1) {
            record("speedControllerUiMethod", ProbeState.HIT, ui.first())
            out.copy(speedControllerUiMethod = ui.first())
        } else {
            record("speedControllerUiMethod", ProbeState.MISS, "候选=$ui")
            out
        }
        val media = methods.filter { m ->
            m.parameterCount == 0 && m.returnType == String::class.java && runCatching {
                bridge.getMethodsOrEmpty(keyOf("mediaKey:${m.name}")) {
                    matcher {
                        declaredClass(loaded.name, StringMatchType.Equals, false)
                        name(m.name, StringMatchType.Equals, false)
                        addInvoke(MethodMatcher().apply {
                            declaredClass(loaded.name, StringMatchType.Equals, false)
                            paramTypes(Integer.TYPE)
                            returnType(String::class.java)
                        })
                    }
                }.isNotEmpty()
            }.getOrDefault(false)
        }.map { it.name }.distinct()
        out = if (media.size == 1) {
            record("speedControllerMediaKeyMethod", ProbeState.HIT, media.first())
            out.copy(speedControllerMediaKeyMethod = media.first())
        } else {
            record("speedControllerMediaKeyMethod", ProbeState.MISS, "候选=$media")
            out
        }
        val sourceField = ProfileInspector.fields(loaded).filter {
            it.type.name == "com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource"
        }.singleOrNull()?.name
        out = if (sourceField != null) {
            record("speedControllerSourceField", ProbeState.HIT, sourceField)
            out.copy(speedControllerSourceField = sourceField)
        } else {
            record("speedControllerSourceField", ProbeState.MISS, "无 source 字段")
            out
        }
        val scope = methods.filter { DexMethodContracts.matches("speedControllerScopeMethod", it) }
            .map { it.name }.distinct()
        val scopePicked = scope.singleOrNull()
        if (scopePicked != null) {
            record("speedControllerScopeMethod", ProbeState.HIT, scopePicked)
            out = out.copy(speedControllerScopeMethod = scopePicked)
        } else {
            record("speedControllerScopeMethod", if (scope.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS, "候选=$scope")
        }
        val commit = methods.filter { DexMethodContracts.matches("speedControllerCommitMethod", it) }
            .map { it.name }.distinct()
        val commitPicked = commit.singleOrNull()
        if (commitPicked != null) {
            record("speedControllerCommitMethod", ProbeState.HIT, commitPicked)
            out = out.copy(speedControllerCommitMethod = commitPicked)
        } else {
            record("speedControllerCommitMethod", if (commit.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS, "候选=$commit")
        }
        return out
    }

    private fun probeResolution(): TargetOverride {
        val classes = methods("resolution.model.config") {
            matcher {
                paramTypes("com.ss.ttvideoengine.model.VideoModel")
                returnType("void")
                addInvoke(MethodMatcher().apply { name("configResolution", StringMatchType.Equals, false) })
            }
        }.map { it.className }.distinct()
        val engineName = "com.ss.ttvideoengine.TTVideoEngine"
        val modelName = "com.ss.ttvideoengine.model.VideoModel"
        val resolutionName = "com.ss.ttvideoengine.Resolution"
        val candidates = boot(classes).filter { c ->
            ProfileInspector.isConcrete(c) && (playerClass == null || c == playerClass) &&
                ProfileInspector.fields(c).any { it.type.name == engineName } &&
                declaredMethods(c).any { m -> m.returnType == Void.TYPE &&
                    m.parameterTypes.singleOrNull()?.name == modelName }
        }
        val ranked = candidates.map { c ->
            val modelMethods = declaredMethods(c).filter { m ->
                m.returnType == Void.TYPE && m.parameterTypes.singleOrNull()?.name == modelName &&
                    (callsCallee(m, "configResolution") || callsCallee(m, "getSupportResolutions"))
            }
            c to modelMethods
        }.filter { it.second.isNotEmpty() }
        if (ranked.size != 1) {
            record("resolutionController", if (ranked.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
                "有效候选=${ranked.map { it.first.name }}")
            return TargetOverride()
        }
        val (best, models) = ranked.single()
        val engineFields = ProfileInspector.fields(best).filter { it.type.name == engineName }
        val usedFields = models.flatMap { fieldNamesUsedBy(it) }.toSet()
        val engine = engineFields.filter { it.name in usedFields }.singleOrNull() ?: engineFields.singleOrNull()
        val applyMethods = declaredMethods(best).filter { m ->
            m.returnType == Void.TYPE && m.parameterTypes.singleOrNull()?.name == resolutionName &&
                callsCallee(m, "configResolution")
        }
        val apply = applyMethods.singleOrNull()
        fun invokes(method: java.lang.reflect.Method): List<java.lang.reflect.Method> {
            var found = emptyList<java.lang.reflect.Method>()
            bridge.withBridge { dex ->
                val query = org.luckypray.dexkit.query.FindMethod().apply {
                    matcher(MethodMatcher().apply {
                        declaredClass(method.declaringClass.name, StringMatchType.Equals, false)
                        name(method.name, StringMatchType.Equals, false)
                        paramTypes(*method.parameterTypes)
                        returnType(method.returnType)
                    })
                }
                found = dex.findMethod(query).singleOrNull()?.invokes.orEmpty().mapNotNull {
                    runCatching { it.getMethodInstance(classLoader) }.getOrNull()
                }
            }
            return found
        }
        val selectors = models.flatMap(::invokes).filter { method ->
            method.returnType.name == resolutionName && (
                method.parameterTypes.map { it.name } == listOf(modelName, "[L$resolutionName;", "java.lang.String", "int") ||
                method.parameterTypes.map { it.name } == listOf("[L$resolutionName;", "java.lang.String")
            )
        }.distinct()
        val preference = selectors.flatMap(::invokes).distinct().filter { method ->
            method.returnType.name == resolutionName && method.parameterTypes.contentEquals(arrayOf(String::class.java)) &&
                usesString(method, "definition_cache") &&
                !java.lang.reflect.Modifier.isAbstract(method.modifiers)
        }.singleOrNull()
        val mode = preference?.let { if (java.lang.reflect.Modifier.isStatic(it.modifiers)) "static" else "instance" }
        record("resolutionPreferenceMode", if (mode != null) ProbeState.HIT else ProbeState.MISS, mode ?: "偏好调用类型未确认")
        record("resolutionPreferenceClass", if (preference != null) ProbeState.HIT else ProbeState.MISS,
            preference?.declaringClass?.name ?: "原生画质偏好读取入口未唯一定位，不主动切画质")
        record("resolutionPreferenceMethod", if (preference != null) ProbeState.HIT else ProbeState.MISS,
            preference?.name ?: "原生画质偏好读取入口未唯一定位")
        record("resolutionController", ProbeState.HIT, best.name)
        record("resolutionEngineField", if (engine != null) ProbeState.HIT else ProbeState.AMBIGUOUS,
            engine?.name ?: "候选=${engineFields.map { it.name }}")
        record("resolutionModelMethods", ProbeState.HIT, models.joinToString { it.name })
        record("resolutionApplyMethod", if (apply != null) ProbeState.HIT else ProbeState.MISS,
            apply?.name ?: "候选=${applyMethods.map { it.name }}，只用原生偏好读取入口，不主动调用引擎配置")
        return TargetOverride(
            resolutionController = best.name,
            resolutionEngineField = engine?.name,
            resolutionModelMethods = models.map { it.name }.distinct(),
            resolutionApplyMethod = apply?.name,
            resolutionPreferenceClass = preference?.declaringClass?.name,
            resolutionPreferenceMethod = preference?.name,
            resolutionPreferenceMode = mode,
        )
    }

    private fun probeHomeFragment(): TargetOverride {
        val classNames = runCatching {
            bridge.getClassesOrEmpty(keyOf("homeFragment.classes")) {
                searchPackages("com.dragon.read")
                matcher { className("SeriesBookMallTabFragment", StringMatchType.Contains, false) }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList()).map { it.className }
        val loaded = mainClass(classNames)
        if (loaded == null) {
            record("homeFragmentMaskMethod", ProbeState.MISS, "候选=${classNames.size}")
            return TargetOverride()
        }
        val target = QueryCandidateContracts.homeMaskMethod(
            ProfileInspector.allMethods(loaded),
            { usesStringDirect(it.declaringClass, it.name, "changeMaskViewBg") },
            { callsCallee(it, "setVisibility") },
        )
        var out = if (target != null) {
            record("homeFragmentMaskMethod", ProbeState.HIT, "${target.declaringClass.name}.${target.name}")
            TargetOverride(homeFragmentMaskMethod = target.name)
        } else {
            record("homeFragmentMaskMethod", ProbeState.MISS, "遮罩入口缺失或不唯一，不猜测其他布尔方法")
            TargetOverride()
        }
        val field = target?.let { method ->
            QueryCandidateContracts.homeMaskField(loaded, fieldNamesUsedBy(method)) {
                android.view.View::class.java.isAssignableFrom(it) && it != android.widget.TextView::class.java
            }?.name
        }
        out = if (field != null) {
            record("homeFragmentMaskField", ProbeState.HIT, field)
            out.copy(homeFragmentMaskField = field)
        } else {
            record("homeFragmentMaskField", ProbeState.MISS, "遮罩字段未定位")
            out
        }
        return out
    }

    private fun probeFeedTab(): TargetOverride {
        val classNames = runCatching {
            bridge.getClassesOrEmpty(keyOf("feedTab.classes")) {
                searchPackages("com.dragon.read")
                matcher { className("VideoFeedTabFragmentImpl", StringMatchType.Contains, false) }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList()).map { it.className }
        val loaded = mainClass(classNames)
        var out = TargetOverride()
        if (loaded != null) {
            val layout = ProfileInspector.allMethods(loaded).filter {
                DexMethodContracts.matches("feedTabLayoutMethod", it) && it.declaringClass == loaded
            }.map { it.name }.distinct()
            out = if (layout.size == 1) {
                record("feedTabLayoutMethod", ProbeState.HIT, layout.first())
                out.copy(feedTabLayoutMethod = layout.first())
            } else {
                record("feedTabLayoutMethod", ProbeState.MISS, "候选=$layout")
                out
            }
        } else {
            record("feedTabLayoutMethod", ProbeState.MISS, "VideoFeedTabFragmentImpl 不存在")
        }
        val maskNames = methods("feedTabMask.methods") {
            matcher {
                returnType("void")
                paramTypes(android.view.View::class.java)
                addInvoke(MethodMatcher().apply {
                    name("calcScaleSize", StringMatchType.Equals, false)
                })
            }
        }.map { it.className }.distinct()
        val maskClasses = boot(maskNames).filter { c ->
            declaredMethods(c).any { m ->
                m.returnType == Void.TYPE && m.parameterTypes.contentEquals(arrayOf(android.view.View::class.java)) &&
                    callsCallee(m, "calcScaleSize") && callsCallee(m, "getMainBottomHeight")
            }
        }
        out = if (maskClasses.size == 1) {
            val cls = maskClasses.first()
            val method = declaredMethods(cls).first {
                it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(android.view.View::class.java)) &&
                    callsCallee(it, "calcScaleSize") && callsCallee(it, "getMainBottomHeight")
            }
            record("feedTabMaskClass", ProbeState.HIT, "${cls.name}.${method.name}")
            out.copy(feedTabMaskClass = cls.name, feedTabMaskMethod = method.name)
        } else {
            record("feedTabMaskClass", ProbeState.MISS, "候选=${maskClasses.size}")
            out
        }
        return out
    }

    private fun probeToolbar(): TargetOverride {
        val fixed = runCatching {
            Class.forName("com.dragon.read.pages.video.layers.toolbarlayer.ToolbarLayerFixed", false, classLoader)
        }.getOrNull()
        val customize = runCatching {
            Class.forName("com.dragon.read.pages.video.customizelayers.CustomizeToolbarLayer", false, classLoader)
        }.getOrNull()
        var out = TargetOverride()
        out = if (fixed != null) {
            val show = declaredMethods(fixed).filter {
                it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE))
            }.map { it.name }.distinct()
            if (show.size == 1) {
                record("fixedToolbarShowMethod", ProbeState.HIT, "${fixed.name}.${show.first()}")
                out.copy(fixedToolbarShowMethod = show.first())
            } else {
                record("fixedToolbarShowMethod", ProbeState.MISS, "候选=$show")
                out
            }
        } else {
            record("fixedToolbarShowMethod", ProbeState.MISS, "ToolbarLayerFixed 不存在")
            out
        }
        out = if (customize != null) {
            val show = declaredMethods(customize).filter {
                it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE))
            }.map { it.name }.distinct()
            val apply = declaredMethods(customize).filter {
                it.returnType == Void.TYPE && it.parameterTypes.contentEquals(
                    arrayOf(java.lang.Boolean.TYPE, java.lang.Boolean.TYPE, java.lang.Boolean.TYPE),
                )
            }.map { it.name }.distinct()
            var step = out
            if (show.size == 1) {
                record("customizeToolbarShowMethod", ProbeState.HIT, "${customize.name}.${show.first()}")
                step = step.copy(customizeToolbarShowMethod = show.first())
            } else {
                record("customizeToolbarShowMethod", ProbeState.MISS, "候选=$show")
            }
            if (apply.size == 1) {
                record("customizeToolbarApplyMethod", ProbeState.HIT, "${customize.name}.${apply.first()}")
                step = step.copy(customizeToolbarApplyMethod = apply.first())
            } else {
                record("customizeToolbarApplyMethod", ProbeState.MISS, "候选=$apply")
            }
            step
        } else {
            record("customizeToolbarShowMethod", ProbeState.MISS, "CustomizeToolbarLayer 不存在")
            out
        }
        val base = classes("toolbarBase.classes") {
            matcher {
                methods {
                    add(MethodMatcher().apply { name("getShowAnimator", StringMatchType.Equals, false) })
                }
            }
        }
        val baseLoaded = boot(base).filter { c ->
            android.widget.RelativeLayout::class.java.isAssignableFrom(c.superclass ?: Any::class.java) &&
                ProfileInspector.declaredMethods(c).any {
                    it.returnType == Void.TYPE && !java.lang.reflect.Modifier.isStatic(it.modifiers) &&
                        it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE))
                } &&
                ProfileInspector.fields(c).any { it.type.name == "com.ss.android.videoshop.layer.widget.SSSeekBar" }
        }
        out = if (baseLoaded.size == 1) {
            record("toolbarBase", ProbeState.HIT, baseLoaded.first().name)
            val owner = baseLoaded.single()
            val show = declaredMethods(owner).filter { it.returnType == Void.TYPE &&
                !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE)) }
            val showHelpers = declaredMethods(owner).filter { callsCallee(it, "getShowAnimator") }.map { it.name }.toSet()
            val method = show.singleOrNull() ?: show.filter { candidate ->
                showHelpers.any { helper -> callsCallee(candidate, helper) }
            }.singleOrNull()
            record("toolbarShowMethod", if (method != null) ProbeState.HIT else ProbeState.AMBIGUOUS, "候选=${show.map { it.name }}")
            out.copy(toolbarBase = owner.name, toolbarShowMethod = method?.name)
        } else {
            record("toolbarBase", ProbeState.MISS, "候选=${baseLoaded.map { it.name }}")
            out
        }
        return out
    }

    private fun probeDoubleTap(): TargetOverride {
        val methods = runCatching {
            bridge.getMethodsOrEmpty(keyOf("doubleTap.methods")) {
                matcher {
                    name("onDoubleTap")
                    returnType("boolean")
                    paramTypes(MotionEvent::class.java)
                }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList())
        val classes = boot(methods.map { it.className }.distinct()).distinctBy { it.name }
        val holder = holderClass
        val scored = classes.map { c ->
            var score = 0
            if (c.name.startsWith("com.dragon.read.component.shortvideo.")) score += 30
            if (c.name.contains("shortvideo", true)) score += 20
            if (c.name.contains("fullscreen", true)) score += 12
            val declared = ProfileInspector.declaredMethods(c)
            if (declared.any { it.parameterCount == 1 && it.parameterTypes[0].name == "kotlin.Pair" }) score += 15
            if (ProfileInspector.motionBooleanMethods(c).size >= 2) score += 12
            if (holder != null && ProfileInspector.fields(c).any { it.type == holder || it.type == holder.superclass }) score += 25
            c to score
        }.filter { it.second >= 30 }.sortedByDescending { it.second }
        if (scored.isEmpty()) {
            record("doubleTapHandlers", ProbeState.MISS, "候选 ${classes.size} 个均无播放器结构特征")
            return TargetOverride()
        }
        val selected = scored.take(6).map { it.first.name }
        val likeCandidates = classes("doubleTap.likeView") {
            matcher {
                superClass("android.widget.FrameLayout")
                methods {
                    add(MethodMatcher().apply {
                        name("onDoubleTap")
                        returnType("boolean")
                        paramTypes(MotionEvent::class.java)
                    })
                    add(MethodMatcher().apply {
                        returnType("void")
                        paramTypes("kotlin.Pair")
                    })
                }
            }
        }
        val like = boot(likeCandidates).filter {
            ProfileInspector.isConcrete(it) && android.widget.FrameLayout::class.java.isAssignableFrom(it) &&
                QueryCandidateContracts.pairAction(it) != null && declaredMethods(it).any { method ->
                    method.name == "onDoubleTap" && method.returnType == java.lang.Boolean.TYPE &&
                        method.parameterTypes.contentEquals(arrayOf(MotionEvent::class.java))
                }
        }.distinctBy { it.name }.singleOrNull()?.name
        record("doubleTapHandlers", ProbeState.HIT, selected.joinToString())
        record("doubleTapLikeView", if (like != null) ProbeState.HIT else ProbeState.MISS, like ?: "点赞动画容器未定位")
        return TargetOverride(doubleTapHandlers = selected, doubleTapLikeView = like)
    }

    private fun probeKmpVip(): TargetOverride {
        val serviceMethods = runCatching {
            bridge.getMethodsOrEmpty(keyOf("kmp.acctService")) {
                matcher {
                    name("getVipInfo")
                    paramTypes()
                }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList())
        val services = serviceMethods.map { it.className }.distinct()
        val modelTypes = serviceMethods.mapNotNull { it.returnTypeName }
            .distinct()
            .filter { it != "void" && it != "java.lang.Object" }
        val model = modelTypes.mapNotNull { typeName ->
            val clazz = runCatching { Class.forName(typeName, false, classLoader) }.getOrNull()
            if (clazz == null) null
            else clazz.takeIf { c ->
                c.declaredConstructors.any { ctor ->
                    ctor.parameterTypes.size >= 6 &&
                        ctor.parameterTypes.count { it == java.lang.String::class.java } >= 2 &&
                        ctor.parameterTypes.any { it == java.lang.Boolean::class.java }
                }
            }
        }.firstOrNull()
        if (services.isEmpty()) record("kmpAcctService", ProbeState.MISS, "无 getVipInfo() 实现")
        else record("kmpAcctService", if (services.size > 8) ProbeState.AMBIGUOUS else ProbeState.HIT, services.joinToString())
        if (model == null) record("kmpVipModel", ProbeState.MISS, "返回类型 ${modelTypes.joinToString()} 均无可用数据构造")
        else record("kmpVipModel", ProbeState.HIT, model.name)
        return TargetOverride(
            kmpVipModel = model?.name,
            kmpAcctService = services.takeIf { it.size in 1..8 },
        )
    }

    private fun probeCommentPromotion(): TargetOverride {
        if (nativeViewFamily) {
            record("commentPromotionStateClass", ProbeState.NATIVE, "当前调用原生 Dialog 评论，不安装 KMP 状态构造 Hook")
            return TargetOverride()
        }
        val candidates = boot(classes("commentPromotionState") {
            matcher { usingStrings(listOf("SeriesCommentListState(pageLoadStatus="), StringMatchType.Contains, false) }
        }).filter { CommentPromotionContract.constructor(it) != null }.distinctBy { it.name }
        val state = candidates.singleOrNull()
        if (state == null) {
            record("commentPromotionStateClass", if (candidates.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS, "状态候选=${candidates.size}")
            return TargetOverride()
        }
        val model = CommentPromotionContract.model(state) ?: return TargetOverride()
        val fields = CommentPromotionContract.textFields(model)
        record("commentPromotionStateClass", ProbeState.HIT, state.name)
        record("commentPromotionTextFields", if (fields == null) ProbeState.MISS else ProbeState.HIT,
            fields?.joinToString { it.name } ?: "活动模型序列化字段未验证")
        return TargetOverride(commentPromotionStateClass = state.name, commentPromotionTextFields = fields?.map { it.name })
    }

    private fun probePauseAd(): TargetOverride {
        var out = TargetOverride()
        val impl = runCatching {
            Class.forName("com.dragon.read.ad.onestop.seriespause.impl.SeriesPauseAdImpl", false, classLoader)
        }.getOrNull()
        if (impl == null) {
            record("pauseAdEntryClass", ProbeState.MISS, "SeriesPauseAdImpl 不存在")
        } else {
            val entry = ProfileInspector.declaredMethods(impl).filter {
                it.name == "onPauseAdShow" && it.returnType == Void.TYPE && it.parameterCount == 2 &&
                    !java.lang.reflect.Modifier.isStatic(it.modifiers)
            }.singleOrNull()?.name
            if (entry == null) {
                record("pauseAdEntryClass", ProbeState.MISS, "SeriesPauseAdImpl 无唯一展示入口，不拦截 hidePauseAd")
            } else {
                record("pauseAdEntryClass", ProbeState.HIT, "${impl.name}.$entry")
                out = out.copy(pauseAdEntryClass = impl.name, pauseAdEntryMethod = entry)
            }
        }
        return out
    }

    private fun probeOled(): TargetOverride {
        val hits = methods("oled.apply") {
            matcher {
                paramTypes(java.util.List::class.java)
                returnType("void")
                usingStrings(listOf("screen_brightness"), StringMatchType.Equals, false)
            }
        }.mapNotNull { hit ->
            val type = ProfileInspector.load(hit.className, classLoader) ?: return@mapNotNull null
            val method = declaredMethods(type).singleOrNull {
                it.name == hit.name && it.parameterTypes.contentEquals(arrayOf(java.util.List::class.java)) &&
                    it.returnType == Void.TYPE && !java.lang.reflect.Modifier.isStatic(it.modifiers)
            }
            method?.takeIf { type.declaredFields.size == 3 && type.declaredConstructors.any { ctor -> ctor.parameterCount == 3 } }
        }.distinctBy { it.toGenericString() }
        val method = hits.singleOrNull()
        record("oledBright", if (method != null) ProbeState.HIT else if (hits.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS, "候选=$hits")
        record("oledApplyMethod", if (method != null) ProbeState.HIT else ProbeState.MISS, method?.name ?: "亮度动作入口未定位")
        return TargetOverride(oledBright = method?.declaringClass?.name, oledApplyMethod = method?.name)
    }

    private fun probeQuality(): TargetOverride {
        val capsule = methods("quality.capsule") {
            matcher {
                returnType("void")
                paramTypes(String::class.java, String::class.java, Integer.TYPE, Integer.TYPE)
                usingStrings(listOf("showDefinitionFinishToast"), StringMatchType.Equals, false)
            }
        }.map { it.className }.distinct()
        val capsuleLoaded = boot(capsule).mapNotNull { inner ->
            inner.enclosingClass ?: inner.name.substringBeforeLast('$', "").takeIf { it.isNotBlank() }
                ?.let { ProfileInspector.load(it, classLoader) }
        }.distinct().filter { c ->
            val fields = c.declaredFields.filter { java.lang.reflect.Modifier.isStatic(it.modifiers) }
            fields.count { android.widget.Toast::class.java.isAssignableFrom(it.type) } == 1 &&
                fields.count { it.type == android.view.View::class.java } == 1 &&
                fields.count { it.type == android.widget.TextView::class.java } == 1
        }
        var out = TargetOverride()
        out = if (capsuleLoaded.size == 1) {
            val cls = capsuleLoaded.first()
            record("qualityCapsule", ProbeState.HIT, cls.name)
            val fields = cls.declaredFields.filter { java.lang.reflect.Modifier.isStatic(it.modifiers) }
            record("qualityToastField", ProbeState.HIT, fields.single { android.widget.Toast::class.java.isAssignableFrom(it.type) }.name)
            record("qualitySpinnerField", ProbeState.HIT, fields.single { it.type == android.view.View::class.java }.name)
            record("qualityTextField", ProbeState.HIT, fields.single { it.type == android.widget.TextView::class.java }.name)
            out.copy(qualityCapsule = cls.name,
                qualityToastField = fields.single { android.widget.Toast::class.java.isAssignableFrom(it.type) }.name,
                qualitySpinnerField = fields.single { it.type == android.view.View::class.java }.name,
                qualityTextField = fields.single { it.type == android.widget.TextView::class.java }.name)
        } else {
            record("qualityCapsule", ProbeState.MISS, "候选=${capsuleLoaded.map { it.name }}")
            out
        }
        val finish = out.qualityCapsule?.let { name ->
            val cls = ProfileInspector.load(name, classLoader) ?: return@let null
            val helpers = capsule.mapNotNull { ProfileInspector.load(it, classLoader) }.filter { it.enclosingClass == cls }
            val target = helpers.singleOrNull() ?: return@let null
            out = out.copy(qualityHelperClass = target.name)
            record("qualityHelperClass", ProbeState.HIT, target.name)
            val hits = declaredMethods(target).filter { m ->
                m.returnType == Void.TYPE && m.parameterTypes.contentEquals(
                    arrayOf(String::class.java, String::class.java, Integer.TYPE, Integer.TYPE),
                ) && usesString(m, "showDefinitionFinishToast")
            }.map { it.name }.distinct()
            if (hits.size == 1) hits.first() else null
        }
        out = if (finish != null) {
            record("qualityCapsuleFinishMethod", ProbeState.HIT, finish)
            out.copy(qualityCapsuleFinishMethod = finish)
        } else {
            record("qualityCapsuleFinishMethod", ProbeState.MISS, "完成提示方法未定位")
            out
        }
        val capsuleOwner = out.qualityCapsule?.let { ProfileInspector.load(it, classLoader) }
        val toastLoaded = capsuleOwner?.declaredFields.orEmpty().filter {
            it.name == out.qualityToastField && java.lang.reflect.Modifier.isStatic(it.modifiers) &&
                android.widget.Toast::class.java.isAssignableFrom(it.type)
        }.map { it.type }.distinct().filter { c ->
            ProfileInspector.declaredMethods(c).any {
                it.name == "cancel" && it.returnType == Void.TYPE && it.parameterCount == 0
            } && ProfileInspector.declaredMethods(c).any {
                it.name == "show" && it.returnType == Void.TYPE && it.parameterCount == 0
            } && ProfileInspector.declaredMethods(c).any {
                it.name == "setDuration" && it.returnType == Void.TYPE &&
                    it.parameterTypes.contentEquals(arrayOf(Integer.TYPE))
            }
        }
        out = if (toastLoaded.size == 1) {
            record("qualityToast", ProbeState.HIT, toastLoaded.first().name)
            out.copy(qualityToast = toastLoaded.first().name)
        } else {
            record("qualityToast", ProbeState.MISS, "候选=${toastLoaded.map { it.name }}")
            out
        }
        val notice = runCatching {
            bridge.getClassesOrEmpty(keyOf("quality.notice")) {
                matcher {
                    methods {
                        add(MethodMatcher().apply {
                            paramTypes(
                                "com.ss.ttvideoengine.Resolution",
                                "com.ss.ttvideoengine.Resolution",
                            )
                            returnType("void")
                        })
                        add(MethodMatcher().apply { returnType("com.dragon.read.component.shortvideo.api.docker.viewmamanager.BizArea") })
                    }
                }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList()).map { it.className }
        val noticeLoaded = boot(notice).filter { c ->
            !android.view.View::class.java.isAssignableFrom(c) &&
                ProfileInspector.declaredMethods(c).any {
                    it.returnType == Void.TYPE && it.parameterTypes.contentEquals(
                        arrayOf(android.os.Bundle::class.java, String::class.java),
                    )
                } &&
                ProfileInspector.declaredMethods(c).any {
                    it.returnType == Void.TYPE && it.parameterTypes.size == 2 &&
                        it.parameterTypes.all { p -> p.name == "com.ss.ttvideoengine.Resolution" }
                } &&
                ProfileInspector.fields(c).any { android.view.View::class.java.isAssignableFrom(it.type) }
        }.filter { c ->
            QueryCandidateContracts.qualityTextField(c) { android.widget.TextView::class.java.isAssignableFrom(it) } != null &&
                declaredMethods(c).any { method ->
                    method.returnType == Void.TYPE && method.parameterTypes.map { it.name } ==
                        listOf("com.ss.ttvideoengine.Resolution", "com.ss.ttvideoengine.Resolution") &&
                        callsCallee(method, "showDefinitionFinishToast")
                }
        }.distinctBy { it.name }
        out = if (noticeLoaded.size == 1) {
            val cls = noticeLoaded.single()
            val viewField = QueryCandidateContracts.qualityTextField(cls) {
                android.widget.TextView::class.java.isAssignableFrom(it)
            }?.name
            val resMethod = ProfileInspector.declaredMethods(cls).filter {
                it.returnType == Void.TYPE && it.parameterTypes.size == 2 &&
                    it.parameterTypes.all { p -> p.name == "com.ss.ttvideoengine.Resolution" }
            }.map { it.name }.distinct()
            val eventMethod = ProfileInspector.declaredMethods(cls).filter {
                it.returnType == Void.TYPE && it.parameterTypes.contentEquals(
                    arrayOf(android.os.Bundle::class.java, String::class.java),
                )
            }.map { it.name }.distinct()
            record("qualityNoticeClass", ProbeState.HIT, "${cls.name} | viewField=$viewField")
            record("qualityNoticeViewField", if (viewField != null) ProbeState.HIT else ProbeState.MISS, viewField ?: "无 View 字段")
            out.copy(
                qualityNoticeClass = cls.name,
                qualityNoticeViewField = viewField,
                qualityNoticeResolutionMethod = resMethod.singleOrNull(),
                qualityNoticeEventMethod = eventMethod.singleOrNull(),
            )
        } else {
            record("qualityNoticeClass", ProbeState.MISS, "候选=${noticeLoaded.map { it.name }}")
            record("qualityNoticeViewField", ProbeState.MISS, "缺少画质提示类")
            out
        }
        out = if (out.qualityNoticeResolutionMethod != null) {
            record("qualityNoticeRes", ProbeState.HIT, out.qualityNoticeResolutionMethod)
            out
        } else {
            record("qualityNoticeRes", ProbeState.MISS, "无 (Resolution,Resolution)V")
            out.copy(qualityNoticeResolutionMethod = "")
        }
        out = if (out.qualityNoticeEventMethod != null) {
            record("qualityNoticeEvent", ProbeState.HIT, out.qualityNoticeEventMethod)
            out
        } else {
            record("qualityNoticeEvent", ProbeState.MISS, "无 (Bundle,String)V")
            out.copy(qualityNoticeEventMethod = "")
        }
        val playTip = classes("quality.playTip") {
            matcher {
                methods {
                    add(MethodMatcher().apply {
                        paramTypes(android.content.Context::class.java)
                        returnType("void")
                    })
                    add(MethodMatcher().apply { name("getShowAnimator", StringMatchType.Equals, false) })
                }
            }
        }
        val playTipLoaded = boot(playTip).filter { c ->
            android.widget.FrameLayout::class.java.isAssignableFrom(c) &&
                c.declaredFields.count { android.animation.Animator::class.java.isAssignableFrom(it.type) } == 2 &&
                c.declaredFields.count { android.widget.TextView::class.java.isAssignableFrom(it.type) } == 1 &&
                declaredMethods(c).any { it.parameterCount == 0 && it.returnType == Void.TYPE && callsCallee(it, "getDismissAnimator") } &&
                declaredMethods(c).count { it.returnType == Void.TYPE &&
                    it.parameterTypes.contentEquals(arrayOf(CharSequence::class.java)) } == 1
        }
        out = if (playTipLoaded.size == 1) {
            record("playTipView", ProbeState.HIT, playTipLoaded.first().name)
            val type = playTipLoaded.single()
            val text = type.declaredFields.single { android.widget.TextView::class.java.isAssignableFrom(it.type) }
            val show = declaredMethods(type).single { it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(CharSequence::class.java)) }
            val hide = declaredMethods(type).filter { it.parameterCount == 0 && it.returnType == Void.TYPE && callsCallee(it, "getDismissAnimator") }.singleOrNull()
            record("playTipTextField", ProbeState.HIT, text.name)
            record("playTipShowMethod", ProbeState.HIT, show.name)
            record("playTipHideMethod", if (hide != null) ProbeState.HIT else ProbeState.AMBIGUOUS, hide?.name ?: "隐藏入口不唯一")
            out.copy(playTipView = type.name, playTipTextField = text.name, playTipShowMethod = show.name, playTipHideMethod = hide?.name)
        } else {
            record("playTipView", ProbeState.MISS, "候选=${playTipLoaded.map { it.name }}")
            out
        }
        val adEntries = methods("adEnd.show.semantic") {
            matcher {
                paramTypes(); returnType("void")
                usingStrings(listOf("show ad video end view"), StringMatchType.Contains, false)
            }
        }.mapNotNull { hit ->
            val owner = ProfileInspector.load(hit.className, classLoader) ?: return@mapNotNull null
            if (!ProfileInspector.isConcrete(owner) || declaredMethods(owner).none {
                    it.name == "handleVideoEvent" && it.parameterCount == 1 && it.returnType == java.lang.Boolean.TYPE
                }) return@mapNotNull null
            declaredMethods(owner).singleOrNull { it.name == hit.name && it.parameterCount == 0 && it.returnType == Void.TYPE }
        }.distinct()
        val adViews = classes("adEnd.view") {
            matcher {
                methods {
                    add(MethodMatcher().apply { name("getShowAnimator", StringMatchType.Equals, false); paramTypes() })
                    add(MethodMatcher().apply { name("getDismissAnimator", StringMatchType.Equals, false); paramTypes() })
                }
            }
        }.let(::boot).filter { type ->
            ProfileInspector.isConcrete(type) && android.widget.FrameLayout::class.java.isAssignableFrom(type) &&
                type.declaredFields.count { android.animation.Animator::class.java.isAssignableFrom(it.type) } == 2 &&
                type.declaredFields.count { android.widget.TextView::class.java.isAssignableFrom(it.type) } == 2 &&
                type.declaredFields.any { it.type.name.contains("AdModel") } &&
                declaredMethods(type).any {
                    it.name == "getShowAnimator" && it.parameterCount == 0 &&
                        it.returnType.name == "android.animation.Animator"
                } &&
                declaredMethods(type).any {
                    it.name == "getDismissAnimator" && it.parameterCount == 0 &&
                        it.returnType.name == "android.animation.Animator"
                }
        }
        val adByView = adViews.mapNotNull { type ->
            val show = declaredMethods(type).singleOrNull {
                it.parameterCount == 0 && it.returnType == Void.TYPE && callsCallee(it, "getShowAnimator")
            } ?: return@mapNotNull null
            type to show
        }
        val ad = adEntries.singleOrNull()?.let { it.declaringClass to it } ?: adByView.singleOrNull()
        record("adVideoEndClass", if (ad != null) ProbeState.HIT else ProbeState.MISS,
            ad?.first?.name ?: "片尾广告语义候选=${adEntries.size} 视图候选=${adViews.map { it.name }}")
        record("adVideoEndShowMethod", if (ad != null) ProbeState.HIT else ProbeState.MISS, ad?.second?.name ?: "未定位")
        out = out.copy(adVideoEndClass = ad?.first?.name, adVideoEndShowMethod = ad?.second?.name)

        return out
    }

    private fun probeRemainingControls(): TargetOverride {
        val autoplay = classes("autoplay.player") {
            searchPackages("com.dragon.read.component.shortvideo.impl.autoplay")
            matcher {
                methods {
                    add(MethodMatcher().apply { name("setSpeed"); paramTypes(java.lang.Float.TYPE); returnType("void") })
                    add(MethodMatcher().apply { name("getTTVideoEngine"); paramTypes(); returnType("com.ss.ttvideoengine.TTVideoEngine") })
                }
            }
        }.let(::boot).filter { ProfileInspector.isConcrete(it) && android.view.View::class.java.isAssignableFrom(it) }
        val auto = autoplay.singleOrNull()
        record("autoplayPlayer", if (auto != null) ProbeState.HIT else if (autoplay.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
            "候选=${autoplay.map { it.name }}")
        val widgets = classes("rightCaption.widgets") {
            matcher {
                methods {
                    add(MethodMatcher().apply { name("getOnClick"); paramTypes() })
                    add(MethodMatcher().apply { name("getView"); paramTypes(); returnType(android.view.View::class.java) })
                    add(MethodMatcher().apply { name("release"); paramTypes(); returnType("void") })
                }
            }
        }.let(::boot).filter { android.view.View::class.java.isAssignableFrom(it) && ProfileInspector.isConcrete(it) }
        val cn = appTag.contains(":${TargetNames.CN_PACKAGE}:")
        val oversea = appTag.contains(":${TargetNames.OVERSEA_PACKAGE}:74332:")
        val shareRenderer = if (oversea) classes("rightCaption.shareRenderer") {
            matcher { usingStrings(listOf("ssbiz.share.ui.KmpSeriesShareViewRenderer.Content"), StringMatchType.Contains, false) }
        }.let(::boot).filter { it in widgets && NewFeatureContracts.rightBinding(it) != null }.singleOrNull() else null
        fun bindingShape(method: java.lang.reflect.Method): Boolean {
            val arg = method.parameterTypes.singleOrNull() ?: return false
            return method.returnType == Void.TYPE && !java.lang.reflect.Modifier.isStatic(method.modifiers) &&
                arg.isInterface && declaredMethods(arg).isEmpty() && !arg.name.startsWith("android.") &&
                !arg.name.startsWith("java.") && !arg.name.startsWith("kotlin.")
        }
        val bindingTypes = widgets.flatMap { if (oversea) listOfNotNull(NewFeatureContracts.rightBinding(it)) else declaredMethods(it) }
            .filter { bindingShape(it) && callsCallee(it, "setVisibility") }
            .map { it.parameterTypes.single() }.distinct()
        val bindingType = bindingTypes.singleOrNull()
        val entries = widgets.mapNotNull { type ->
            val all = declaredMethods(type)
            val role = NewFeatureContracts.rightRole(type, shareRenderer) ?: return@mapNotNull null
            val bind = if (oversea) NewFeatureContracts.rightBinding(type)?.takeIf {
                it.parameterTypes.single() == bindingType
            } else all.filter { bindingShape(it) && it.parameterTypes.single() == bindingType }.singleOrNull()
            if (bind == null) return@mapNotNull null
            role to "$role|${type.name}|${bind.name}|${bind.parameterTypes.single().name}"
        }.distinct()
        val roles = entries.map { it.first }.toSet()
        val complete = roles == setOf("LIKE", "FAVORITE", "COMMENT", "SHARE")
        val bindings = entries.map { it.second }.sorted()
        val enabled = cn || oversea
        record("rightBindingMethods", if (enabled && complete) ProbeState.HIT else if (!enabled || entries.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
            "绑定=$bindings | bindingType=${bindingType?.name}")
        return TargetOverride(autoplayPlayer = auto?.name, rightBindingMethods = bindings.takeIf { enabled && complete })
    }

    private fun probeCleanManager(): TargetOverride {
        val holder = holderClass ?: return TargetOverride()
        val toggles = methods("cleanManager.toggle") {
            matcher { usingStrings(listOf("clear_screen_on", "clear_screen_off"), StringMatchType.Equals, false) }
        }
        val candidates = ProfileInspector.fields(holder).filter { field ->
            !java.lang.reflect.Modifier.isStatic(field.modifiers) && !field.type.isPrimitive &&
                ProfileInspector.fields(field.type).any { java.util.Set::class.java.isAssignableFrom(it.type) } &&
                AdaptiveUiContracts.clearMethod(field.type) != null
        }.filter { field -> toggles.any { hit ->
            val owner = ProfileInspector.load(hit.className, classLoader) ?: return@any false
            owner.isAssignableFrom(holder) && declaredMethods(owner).filter { it.name == hit.name }.any {
                field.name in fieldNamesUsedBy(it)
            }
        } }
        val field = candidates.singleOrNull()
        val method = field?.type?.let { AdaptiveUiContracts.clearMethod(it) }
        record("shortCleanManagerField", if (field != null) ProbeState.HIT else ProbeState.MISS,
            "当前Holder清屏服务候选=${candidates.map { it.name }}")
        record("shortCleanManagerMethod", if (method != null) ProbeState.HIT else ProbeState.MISS,
            method?.toGenericString() ?: "当前清屏服务没有唯一的已知调用签名")
        return TargetOverride(shortCleanManagerField = field?.name, shortCleanManagerMethod = method?.name)
    }

    private fun probeFullscreen(): TargetOverride {
        val candidates = methods("fullscreenEnter.strings") {
            matcher {
                usingStrings(listOf("transformToLand scrollState:"), StringMatchType.Equals, false)
            }
        }.mapNotNull { dex ->
            val owner = ProfileInspector.load(dex.className, classLoader) ?: return@mapNotNull null
            declaredMethods(owner).singleOrNull {
                it.name == dex.name && AutoFullscreenContract.isEnterMethod(it)
            }
        }.distinctBy { it.toGenericString() }
        val exact = candidates.filter { it.declaringClass == adapterClass }
        val inherited = candidates.filter { method ->
            adapterClass?.let { method.declaringClass.isAssignableFrom(it) } == true
        }
        val entry = (if (exact.isNotEmpty()) exact else inherited).singleOrNull()
        record("fullscreenEnterMethod", if (entry != null) ProbeState.HIT else if (candidates.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
            "候选=${candidates.map { it.toGenericString() }}")
        val holder = holderClass
        val dataFields = holder?.let(ProfileInspector::fields).orEmpty().filter {
            !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type.name == AutoFullscreenContract.DATA_CLASS
        }
        val chain = holder?.let { h -> generateSequence(h) { it.superclass }.takeWhile { it != Any::class.java }.toList() }
            .orEmpty()
        val data = if (dataFields.size <= 1) dataFields.singleOrNull() else dataFields.maxByOrNull { field ->
            chain.indexOf(field.declaringClass)
        }
        record("fullscreenDataField", if (data != null) ProbeState.HIT else if (dataFields.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
            "候选=${dataFields.map { it.name }}")
        return TargetOverride(
            fullscreenEnterMethod = entry?.name,
            fullscreenDataField = data?.name,
        )
    }

    private fun probeInfoControls(): TargetOverride {
        fun findView(key: String, simpleName: String): String? {
            val hits = classes("$key.classes") {
                matcher { className(simpleName, StringMatchType.Contains, false) }
            }
            val loaded = boot(hits).filter {
                ProfileInspector.isConcrete(it) && android.view.ViewGroup::class.java.isAssignableFrom(it) &&
                    it.simpleName == simpleName
            }
            if (loaded.size == 1) {
                record(key, ProbeState.HIT, loaded.first().name)
                return loaded.first().name
            }
            record(key, if (loaded.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS, "候选=${loaded.map { it.name }}")
            return null
        }
        val danmakuCandidates = classes("danmakuEntranceClass.strings") {
            matcher {
                usingStrings(listOf("updateDanmakuEntranceState, off state", "click_danmu_button"), StringMatchType.Equals, false)
            }
        }
        val danmakuViews = boot(danmakuCandidates).filter {
            ProfileInspector.isConcrete(it) && android.view.ViewGroup::class.java.isAssignableFrom(it)
        }
        val danmaku = if (danmakuViews.size == 1) {
            danmakuViews.single().name.also {
                record("danmakuEntranceClass", ProbeState.HIT, "字符串及视图结构命中=$it")
            }
        } else {
            findView("danmakuEntranceClass", "PublishDanmakuEntranceView")
        }
        return TargetOverride(
            danmakuEntranceClass = danmaku,
            videoInfoHeaderClass = nativeInfoClass?.name?.also {
                record("videoInfoHeaderClass", ProbeState.HIT, "$it | Holder自有原生作品面板")
            } ?: findView("videoInfoHeaderClass", "ShortSeriesInfoHeaderView"),
        )
    }

    private fun probeFullscreenWatch(): TargetOverride {
        if (nativeViewFamily) {
            val base = holderBaseClass ?: return TargetOverride()
            val fieldNames = methods("fullscreenWatch.nativeText") {
                matcher {
                    declaredClass(base.name, StringMatchType.Equals, false)
                    returnType("void"); paramTypes()
                    usingStrings(listOf("全屏观看"), StringMatchType.Equals, false)
                }
            }.flatMap { hit -> declaredMethods(base).filter {
                it.name == hit.name && it.parameterCount == 0 && it.returnType == Void.TYPE
            }.flatMap { fieldNamesUsedBy(it) } }.distinct()
            val field = base.declaredFields.filter { it.name in fieldNames &&
                !java.lang.reflect.Modifier.isStatic(it.modifiers) && android.widget.TextView::class.java.isAssignableFrom(it.type)
            }.singleOrNull()
            record("fullscreenWatchField", if (field != null) ProbeState.HIT else ProbeState.MISS,
                field?.let { "${base.name}.${it.name} | 当前Holder自行创建的全屏文字入口" } ?: "原生全屏入口字段不唯一")
            return TargetOverride(fullscreenWatchField = field?.name)
        }
        if (appTag.startsWith("hongguo:com.phoenix.read:${CnHost.CODE}:")) {
            record("fullscreenWatchClass", ProbeState.NATIVE, "当前国版使用原生全屏文字及父容器识别，不查询国际版独立按钮布局")
            return TargetOverride()
        }
        val layoutIds = listOf("full_screen_action_button", "full_screen_action_button_v2", "full_screen_action_button_v3")
            .map { context.resources.getIdentifier(it, "layout", context.packageName) }
            .filter { it != 0 }
            .distinct()
        val ownersByLayout = layoutIds.map { layoutId ->
            methods("fullscreenWatch.layout.$layoutId") {
                matcher {
                    name("<init>", StringMatchType.Equals, false)
                    paramTypes(android.content.Context::class.java)
                    returnType("void")
                    usingNumbers(layoutId)
                }
            }.mapNotNull { dex ->
                val owner = ProfileInspector.load(dex.className, classLoader) ?: return@mapNotNull null
                if (!android.widget.LinearLayout::class.java.isAssignableFrom(owner)) return@mapNotNull null
                if (owner.declaredConstructors.none {
                        it.parameterTypes.map { parameter -> parameter.name } == listOf("android.content.Context")
                    }) return@mapNotNull null
                owner.name
            }.toSet()
        }
        val candidates = ownersByLayout.drop(1).fold(ownersByLayout.firstOrNull().orEmpty()) { current, next -> current intersect next }
        val target = candidates.singleOrNull()
        record("fullscreenWatchClass", if (target != null) ProbeState.HIT else if (candidates.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
            "layouts=$layoutIds | owners=$ownersByLayout | candidates=$candidates")
        return TargetOverride(fullscreenWatchClass = target)
    }

    private fun probeProgressBar(): TargetOverride {
        val candidates = classes("progress.primary") {
            matcher { className("SSSeekBarFixed", StringMatchType.Contains, false) }
        }.let(::boot).filter {
            ProfileInspector.isConcrete(it) && android.view.View::class.java.isAssignableFrom(it) &&
                it.simpleName == "SSSeekBarFixed"
        }
        val preferred = candidates.filter { it.name.startsWith("com.dragon.read.component.seriessdk.ui.progressbarlayer.") }
        val fieldTypes = holderClass?.let(ProfileInspector::fields).orEmpty().map { it.type }
        val composites = fieldTypes.filter { type ->
            android.view.ViewGroup::class.java.isAssignableFrom(type) && type.methods.any {
                it.name == "getSeekBar" && it.parameterCount == 0 && android.view.View::class.java.isAssignableFrom(it.returnType)
            } && type.methods.any { it.name == "getThumbView" && it.parameterCount == 0 } &&
                type.methods.any { it.name == "getLottieView" && it.parameterCount == 0 }
        }.distinct()
        val seekBars = composites.flatMap { type ->
            type.methods.filter { it.name == "getSeekBar" && it.parameterCount == 0 }.map { it.returnType }
        }
        val main = preferred.singleOrNull() ?: AdaptiveUiContracts.progressBase(candidates, fieldTypes + seekBars)
        record("progressBar", if (main != null) ProbeState.HIT else if (candidates.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
            "选中=${main?.name} | 候选=${candidates.map { it.name }} | holderFields=${seekBars.map { it.name }}")
        val hits = classes("progressAlt.classes") {
            matcher {
                methods { add(MethodMatcher().apply { name("getSeekBarLoadingLottieView", StringMatchType.Equals, false) }) }
            }
        }
        val native = boot(hits).filter { ProfileInspector.isConcrete(it) && android.view.ViewGroup::class.java.isAssignableFrom(it) }
        val alternate = native.singleOrNull() ?: composites.singleOrNull()
        record("progressBarAlt", if (alternate != null) ProbeState.HIT else if ((native + composites).isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
            "候选=${(native + composites).map { it.name }}")
        return TargetOverride(progressBar = main?.name, progressBarAlt = alternate?.name)
    }

    private fun probeSpeedLayout(): TargetOverride {
        val candidates = methods("speedLayout.text") {
            matcher {
                returnType("void")
                paramTypes(java.lang.Float.TYPE)
                addInvoke(MethodMatcher().apply { name("getSpeedTextView", StringMatchType.Equals, false) })
            }
        }.mapNotNull { hit ->
            val owner = ProfileInspector.load(hit.className, classLoader) ?: return@mapNotNull null
            if (!android.view.View::class.java.isAssignableFrom(owner)) return@mapNotNull null
            if (declaredMethods(owner).none { it.name == "getSpeedTextView" && it.parameterCount == 0 &&
                    android.widget.TextView::class.java.isAssignableFrom(it.returnType) }) return@mapNotNull null
            declaredMethods(owner).singleOrNull { it.name == hit.name && it.returnType == Void.TYPE &&
                it.parameterTypes.contentEquals(arrayOf(java.lang.Float.TYPE)) }
        }.distinct()
        val selected = candidates.singleOrNull()
        record("speedLayoutClass", if (selected != null) ProbeState.HIT else if (candidates.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
            "候选=${candidates.map { it.toGenericString() }}")
        record("speedLayoutTextMethod", if (selected != null) ProbeState.HIT else ProbeState.MISS,
            selected?.name ?: "倍速标题更新入口缺失或不唯一")
        return TargetOverride(speedLayoutClass = selected?.declaringClass?.name, speedLayoutTextMethod = selected?.name)
    }

    private fun probeDownload(): TargetOverride {
        val anchor = methods("download.anchor") {
            matcher {
                usingStrings(listOf("video_download_limit_expansion"), StringMatchType.Contains, false)
            }
        }.map { it.className }.distinct()
        val serialized = methods("download.schema") {
            matcher {
                usingStrings(DownloadLimitSchema.keys, StringMatchType.Equals, false)
            }
        }.map { it.className }.distinct()
        val hits = (anchor + serialized).mapNotNull { name ->
            var current = ProfileInspector.load(name, classLoader)
            while (current != null && current.enclosingClass != null) current = current.enclosingClass
            current?.name
        }.distinct()
        val loaded = boot(hits).filter { c ->
            val companions = c.declaredFields.filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type.enclosingClass == c &&
                declaredMethods(it.type).any { method -> method.name == "serializer" && method.parameterCount == 0 } }
            val hasCompanion = companions.size == 1
            val intCount = c.declaredFields.count { it.type == Integer.TYPE }
            val hasCtor = c.declaredConstructors.any { ctor ->
                val params = ctor.parameterTypes.toList()
                params == listOf(Integer.TYPE, Integer.TYPE, Integer.TYPE, Integer.TYPE) ||
                    params == listOf(Integer.TYPE, Integer.TYPE, Integer.TYPE, Integer.TYPE, java.lang.Integer::class.java, java.lang.Integer::class.java)
            }
            val companionHasSerializer = companions.size == 1
            val instanceFields = c.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }
            val additional = instanceFields.filter { it.type != Integer.TYPE }
            hasCompanion && intCount == 3 && hasCtor && companionHasSerializer &&
                (additional.isEmpty() || additional.size == 2 && additional.all { it.type == java.lang.Integer::class.java })
        }
        val cls = loaded.singleOrNull()
        record("downloadConfigClass", if (cls != null) ProbeState.HIT else if (loaded.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
            "候选=${loaded.map { it.name }}")
        val fields = cls?.let { owner ->
            runCatching {
                val companionField = owner.declaredFields.single { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type.enclosingClass == owner &&
                    it.type.declaredMethods.any { method -> method.name == "serializer" && method.parameterCount == 0 } }.apply { isAccessible = true }
                val companion = companionField.get(null) ?: return@runCatching null
                val serializer = companion.javaClass.getMethod("serializer").invoke(companion) ?: return@runCatching null
                DownloadLimitSchema.resolve(owner, serializer)
            }.onFailure { LogUtil.warn("下载字段序列化校验失败 | ${it.javaClass.simpleName}: ${it.message}") }.getOrNull()
        }
        record("downloadLimitFields", if (fields != null) ProbeState.HIT else ProbeState.MISS, fields?.joinToString() ?: "序列化字段映射未验证，不修改下载对象")
        return TargetOverride(downloadConfigClass = cls?.name, downloadLimitFields = fields)
    }

    private fun adapterFieldsRead(method: java.lang.reflect.Method, adapter: Class<*>): Boolean = runCatching {
        var result = false
        bridge.withBridge { dex ->
            result = dex.findMethod(org.luckypray.dexkit.query.FindMethod().apply {
                matcher(MethodMatcher().apply {
                    declaredClass(method.declaringClass.name, StringMatchType.Equals, false)
                    name(method.name, StringMatchType.Equals, false)
                    paramTypes(*method.parameterTypes)
                    returnType(method.returnType)
                })
            }).singleOrNull()?.usingFields?.any { use ->
                ProfileInspector.load(use.field.typeName, classLoader)?.let { adapter.isAssignableFrom(it) } == true
            } == true
        }
        result
    }.getOrDefault(false)

    private fun callsAdapterConstructor(method: java.lang.reflect.Method, adapter: Class<*>): Boolean = runCatching {
        var result = true
        bridge.withBridge { dex ->
            val candidate = dex.findMethod(org.luckypray.dexkit.query.FindMethod().apply {
                matcher(MethodMatcher().apply {
                    declaredClass(method.declaringClass.name, StringMatchType.Equals, false)
                    name(method.name, StringMatchType.Equals, false)
                    paramTypes(*method.parameterTypes)
                    returnType(method.returnType)
                })
            }).singleOrNull()
            result = candidate == null || candidate.invokes.any { call ->
                call.isConstructor && ProfileInspector.load(call.className, classLoader)?.let {
                    adapter.isAssignableFrom(it)
                } == true
            }
        }
        result
    }.getOrDefault(true)

    private fun probeSeriesFragment(): TargetOverride {
        val classNames = runCatching {
            bridge.getClassesOrEmpty(keyOf("seriesFragment.classes")) {
                searchPackages("com.dragon.read")
                matcher { className("ShortSeriesSingleFragment", StringMatchType.Contains, false) }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList()).map { it.className }
        val loaded = mainClass(classNames)
        if (loaded == null) {
            record("seriesFragmentRefreshMethod", ProbeState.MISS, "候选=${classNames.size}")
            return TargetOverride()
        }
        var out = TargetOverride()
        val refresh = QueryCandidateContracts.seriesRefreshMethod(loaded, declaredMethods(loaded),
            { usesString(it, "changeMaskViewBg") }, { callsCallee(it, "setVisibility") },
            { callsCallee(it, "setSystemUiVisibility") })
        out = if (refresh != null) {
            record("seriesFragmentRefreshMethod", ProbeState.HIT, "${loaded.name}.${refresh.name}")
            out.copy(seriesFragmentRefreshMethod = refresh.name)
        } else {
            record("seriesFragmentRefreshMethod", ProbeState.MISS, "未找到唯一的双布尔遮罩刷新方法")
            out
        }
        val pager = ProfileInspector.allMethods(loaded).filter { method ->
            val adapter = adapterClass ?: return@filter false
            if (method.parameterCount != 0 || !adapter.isAssignableFrom(method.returnType)) return@filter false
            val fields = adapterFieldsRead(method, adapter)
            QueryCandidateContracts.directGetter(method, adapter, fields, callsAdapterConstructor(method, adapter))
        }.map { it.name }.distinct()
        out = if (pager.size == 1) {
            record("seriesPagerGetter", ProbeState.HIT, pager.first())
            out.copy(seriesPagerGetter = pager.first())
        } else {
            record("seriesPagerGetter", ProbeState.MISS, "候选=$pager")
            out
        }
        val holder = adapterClass?.let { adapter ->
            declaredMethods(adapter).filter { m ->
                m.parameterCount == 0 && m.returnType.name == "com.dragon.read.recyler.AbsRecyclerViewHolder"
            }.map { it.name }.distinct()
        }.orEmpty()
        out = if (holder.size == 1) {
            record("seriesHolderGetter", ProbeState.HIT, holder.first())
            out.copy(seriesHolderGetter = holder.first())
        } else {
            record("seriesHolderGetter", ProbeState.MISS, "候选=$holder")
            out
        }
        val layoutFields = loaded.declaredFields.filter {
            android.view.View::class.java.isAssignableFrom(it.type) && !it.type.isInterface && it.type != android.view.View::class.java
        }.map { it.name }
        out = if (layoutFields.isNotEmpty()) {
            record("seriesLayoutFields", ProbeState.HIT, layoutFields.joinToString())
            out.copy(seriesLayoutFields = layoutFields)
        } else {
            record("seriesLayoutFields", ProbeState.MISS, "无 View 字段")
            out
        }
        return out
    }

    private fun probeTopZoneTouch(): TargetOverride {
        val methods = runCatching {
            bridge.getMethodsOrEmpty(keyOf("topZone.methods")) {
                matcher {
                    name("onTouchEvent")
                    returnType("boolean")
                    paramTypes(MotionEvent::class.java)
                }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList())
        val classes = boot(methods.map { it.className }.distinct()).distinctBy { it.name }
            .filter { android.view.View::class.java.isAssignableFrom(it) }
        val scored = classes.map { c ->
            var score = 0
            val fields = ProfileInspector.fields(c)
            if (c.name.startsWith("com.dragon.read.")) score += 20
            if (fields.any { it.type == android.view.ScaleGestureDetector::class.java }) score += 30
            if (fields.any { it.type == android.view.GestureDetector::class.java }) score += 25
            if (fields.any { it.type.name == "androidx.core.view.GestureDetectorCompat" }) score += 30
            if (c.name.contains("shortvideo", true)) score += 15
            c to score
        }.filter { it.second >= 40 }.sortedByDescending { it.second }
        val best = scored.firstOrNull()
        if (best == null) {
            record("topZoneTouch", ProbeState.MISS, "候选 ${classes.size} 个无手势字段")
            return TargetOverride()
        }
        val second = scored.getOrNull(1)
        val unique = second == null || best.second - second.second >= 10
        record("topZoneTouch", if (unique) ProbeState.HIT else ProbeState.AMBIGUOUS, "${best.first.name}(${best.second})")
        return if (unique) TargetOverride(topZoneTouch = best.first.name) else TargetOverride()
    }

    private fun probePlaybackState(): TargetOverride {
        val methods = runCatching {
            bridge.getMethodsOrEmpty(keyOf("playback.methods")) {
                matcher {
                    name("onPlaybackStateChanged")
                }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList())
        val classes = boot(methods.map { it.className }.distinct()).distinctBy { it.name }
        val scored = classes.map { c ->
            var score = 0
            if (c.name == "com.ss.android.videoshop.mediaview.LayerHostMediaLayout") score += 100
            if (c.name.contains("shortvideo", true)) score += 20
            var parent: Class<*>? = c.superclass
            repeat(5) {
                val p = parent ?: return@repeat
                if (p.name == "com.ss.ttvideoengine.VideoEngineSimpleCallback") score += 40
                parent = p.superclass
            }
            c to score
        }.filter { it.second >= 40 }.sortedByDescending { it.second }
        val best = scored.firstOrNull()
        if (best == null) {
            record("playbackState", ProbeState.MISS, "候选 ${classes.size} 个无引擎回调父类")
            return TargetOverride()
        }
        record("playbackState", ProbeState.HIT, "${best.first.name}(${best.second})")
        return TargetOverride(playbackState = best.first.name)
    }

    private fun probeRightAgency(): TargetOverride {
        val candidates = runCatching {
            bridge.getClassesOrEmpty(keyOf("agency.classes")) {
                matcher {
                    methods {
                        add(MethodMatcher().apply {
                            paramTypes(android.os.Bundle::class.java, String::class.java)
                            returnType("void")
                        })
                    }
                }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList()).map { it.className }.distinct()
        val excluded = listOf("Questionnaire", "FullScreenView", "Guide", "Ad", "Pendant", "Banner")
        val loaded = boot(candidates).filter { c -> excluded.none { c.simpleName.contains(it, true) } }
        val rightViewType = "com.dragon.read.component.shortvideo.impl.rightview.ShortSeriesRightView"
        val withRightView = loaded.filter { c ->
            ProfileInspector.fields(c).any { it.type.name == rightViewType }
        }
        val pool = withRightView.ifEmpty { loaded }
        var out = TargetOverride()
        val event = pool.filter { c -> inferAgencyEvent(c) != null && ProfileInspector.fields(c).count { it.type.name == rightViewType } == 1 }.singleOrNull()
        if (event == null) {
            record("rightViewAgency", if (pool.size > 1) ProbeState.AMBIGUOUS else ProbeState.MISS, "候选 ${pool.map { it.name }} 未得到唯一右侧互动类")
            record("rightViewAgencyEventMethod", ProbeState.MISS, "缺少右侧互动类")
            record("rightContainerField", ProbeState.MISS, "缺少右侧互动类")
            return out
        }
        val method = inferAgencyEvent(event)!!
        val field = ProfileInspector.fields(event).singleOrNull { it.type.name == rightViewType }?.name
        record("rightViewAgency", ProbeState.HIT, "${event.name}.$method | rightViewField=$field")
        record("rightViewAgencyEventMethod", ProbeState.HIT, method)
        record("rightContainerField", if (field != null) ProbeState.HIT else ProbeState.MISS, field ?: "无右侧互动容器字段")
        out = out.copy(rightViewAgency = event.name, rightViewAgencyEventMethod = method, rightContainerField = field)
        return out
    }

    private fun inferAgencyEvent(clazz: Class<*>): String? =
        ProfileInspector.declaredMethods(clazz).filter {
            !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                it.parameterTypes.contentEquals(arrayOf(android.os.Bundle::class.java, String::class.java))
        }.map { it.name }.distinct().singleOrNull()

    private fun probeWatchStat(): TargetOverride {
        val owner = ProfileInspector.load(WATCH_STAT_OWNER, classLoader)
        if (owner == null) {
            record("watchStatRecordModel", ProbeState.MISS, "VideoRecordImpl 不存在")
            return TargetOverride()
        }
        val methods = ProfileInspector.declaredMethods(owner).mapNotNull { method ->
            val model = ProfileInspector.uploadRecordModel(method) ?: return@mapNotNull null
            method to model
        }
        val preferred = methods.filter { it.first.name == "doUploadVideoRecord" }.ifEmpty { methods }
        val candidates = preferred.distinctBy { it.second.name }
        val model = candidates.singleOrNull()?.second
        record("watchStatRecordModel", when {
            model != null -> ProbeState.HIT
            candidates.isEmpty() -> ProbeState.MISS
            else -> ProbeState.AMBIGUOUS
        }, model?.let { "${it.name} <- ${preferred.first { pair -> pair.second == it }.first.name}" } ?: "候选=${candidates.size}")
        return TargetOverride(watchStatRecordModel = model?.name)
    }

    private fun probeListenMode(): TargetOverride {
        val config = ProfileInspector.load(LISTEN_CONFIG, classLoader)
        val getters = config?.let { type ->
            type.declaredFields
                .filter {
                    java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type != type &&
                        it.type.enclosingClass == type && !it.type.isPrimitive && !it.type.isArray
                }
                .map { it.type }.distinct()
                .flatMap { host ->
                    ProfileInspector.declaredMethods(host).filter { method ->
                        method.parameterCount == 0 && method.returnType == type
                    }
                }
        }.orEmpty().distinctBy { it.declaringClass.name + "#" + it.name }
        val getter = getters.singleOrNull()
        record("listenModeConfigHost",
            if (getter != null) ProbeState.HIT else if (getters.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
            getter?.declaringClass?.name ?: "VideoListenModeConfig 伴生访问器未定位 | 候选=${getters.size}")
        record("listenModeConfigGetter", if (getter != null) ProbeState.HIT else ProbeState.MISS,
            getter?.name ?: "VideoListenModeConfig 访问器方法未定位")

        val video = ProfileInspector.load(LISTEN_VIDEO, classLoader)
        val detail = ProfileInspector.load(LISTEN_DETAIL, classLoader)
        val entries = if (video == null || detail == null) emptyList() else methods("listenmode.entry") {
            matcher {
                paramTypes(LISTEN_VIDEO, LISTEN_DETAIL)
                returnType("boolean")
            }
        }.mapNotNull { hit ->
            val owner = ProfileInspector.load(hit.className, classLoader) ?: return@mapNotNull null
            if (!owner.name.startsWith(LISTEN_PACKAGE)) return@mapNotNull null
            ProfileInspector.declaredMethods(owner).singleOrNull { method ->
                java.lang.reflect.Modifier.isStatic(method.modifiers) && method.name == hit.name &&
                    method.returnType == Boolean::class.javaPrimitiveType &&
                    method.parameterTypes.contentEquals(arrayOf(video, detail))
            }
        }.distinctBy { it.declaringClass.name + "#" + it.name }
        val entry = entries.singleOrNull()
        record("listenModeEntryClass",
            if (entry != null) ProbeState.HIT else if (entries.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
            entry?.declaringClass?.name ?: "listenmode 入口未定位 | 候选=${entries.size}")
        record("listenModeEntryMethod", if (entry != null) ProbeState.HIT else ProbeState.MISS,
            entry?.name ?: "listenmode 入口方法未定位")
        return TargetOverride(
            listenModeConfigHost = getter?.declaringClass?.name,
            listenModeConfigGetter = getter?.name,
            listenModeEntryClass = entry?.declaringClass?.name,
            listenModeEntryMethod = entry?.name,
        )
    }

    private fun probeDanmakuPublish(): TargetOverride {
        val hits = methods("danmaku.factory") {
            matcher {
                paramTypes()
                returnType(DANMAKU_MESSAGE)
            }
        }.mapNotNull { hit ->
            val owner = ProfileInspector.load(hit.className, classLoader) ?: return@mapNotNull null
            ProfileInspector.declaredMethods(owner).singleOrNull { method ->
                java.lang.reflect.Modifier.isStatic(method.modifiers) && method.name == hit.name &&
                    method.parameterCount == 0 && method.returnType.name == DANMAKU_MESSAGE
            }
        }.distinctBy { it.declaringClass.name + "#" + it.name }
        val factory = hits.singleOrNull()
        record("danmakuFactoryClass",
            if (factory != null) ProbeState.HIT else if (hits.isEmpty()) ProbeState.MISS else ProbeState.AMBIGUOUS,
            factory?.declaringClass?.name ?: "弹幕消息工厂未定位 | 候选=${hits.size}")
        record("danmakuFactoryMethod", if (factory != null) ProbeState.HIT else ProbeState.MISS,
            factory?.name ?: "弹幕消息工厂方法未定位")
        return TargetOverride(
            danmakuFactoryClass = factory?.declaringClass?.name,
            danmakuFactoryMethod = factory?.name,
        )
    }
}

@OptIn(DexKitExperimentalApi::class)
internal object DexAutoProbe {
    const val PROBE_SLOTS = 30

    data class Result(val override: TargetOverride, val hits: Int, val total: Int)

    fun run(
        context: android.content.Context,
        pkg: String,
        versionCode: Long,
        classLoader: ClassLoader,
        apkPaths: List<String>,
        moduleInfo: android.content.pm.ApplicationInfo,
        onStage: (String, String) -> Unit = { _, _ -> },
        onStep: () -> Unit = {},
    ): Result {
        if (!DexCacheStore.install(context)) return Result(TargetOverride(), 0, 0)
        if (!DexNative.ensure(context, moduleInfo)) {
            LogUtil.warn("DEX探测：native 加载失败，跳过全部自动查询")
            return Result(TargetOverride(), 0, 0)
        }
        val appTag = "${DexCacheStore.tag(pkg, versionCode)}:${DexSourceIdentity.key(context.applicationInfo)}"
        val started = android.os.SystemClock.elapsedRealtime()
        onStage("正在读取目标 APK", "${apkPaths.size} 个代码包")
        return runCatching {
            val recyclable = if (apkPaths.size == 1) DexKitCacheBridge.create(appTag, apkPaths.single())
                else DexKitCacheBridge.create(appTag, classLoader)
            recyclable.use { bridge ->
                bridge.withBridge { runCatching { it.initFullCache() } }
                val probes = DexTargetProbes(bridge, classLoader, appTag, context, onStage, onStep)
                val result = probes.probe().normalized()
                for (outcome in probes.results()) {
                    LogUtil.info("DEX探测结果 | ${outcome.key} | ${outcome.state} | ${outcome.detail}")
                }
                val values = result.values()
                val hits = values.count { (key, value) -> key !in UNUSED_TARGET_FIELDS && value != null }
                LogUtil.info("DEX探测：全部结束 | tag=$appTag | 字段命中=$hits | 未命中=${result.missed.sorted()} | ${android.os.SystemClock.elapsedRealtime() - started}ms")
                Result(result, hits, PROBE_SLOTS)
            }
        }.getOrElse {
            LogUtil.warn("DEX探测：代码包查询失败 | ${it.javaClass.simpleName}: ${it.message}")
            Result(TargetOverride().normalized(), 0, 0)
        }
    }
}
