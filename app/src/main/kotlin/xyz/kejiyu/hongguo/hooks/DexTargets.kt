package xyz.kejiyu.hongguo.hooks

import android.view.MotionEvent
import org.luckypray.dexkit.DexKitCacheBridge
import org.luckypray.dexkit.annotations.DexKitExperimentalApi
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.query.matchers.MethodMatcher
import xyz.kejiyu.hongguo.LogUtil

internal enum class ProbeState { HIT, MISS, AMBIGUOUS }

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
    val doubleTapHandlers: List<String>? = null,
    val doubleTapLikeView: String? = null,
    val kmpVipModel: String? = null,
    val kmpAcctService: List<String>? = null,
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
    val speedLayoutTextMethod: String? = null,
    val downloadConfigClass: String? = null,
    val missed: Set<String> = emptySet(),
)

internal fun TargetOverride.merge(base: TargetOverride): TargetOverride = TargetOverride(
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
    doubleTapHandlers = base.doubleTapHandlers ?: doubleTapHandlers,
    doubleTapLikeView = base.doubleTapLikeView ?: doubleTapLikeView,
    kmpVipModel = base.kmpVipModel ?: kmpVipModel,
    kmpAcctService = base.kmpAcctService ?: kmpAcctService,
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
    speedLayoutTextMethod = base.speedLayoutTextMethod ?: speedLayoutTextMethod,
    downloadConfigClass = base.downloadConfigClass ?: downloadConfigClass,
    missed = missed + base.missed,
)

internal val TARGET_FIELDS = listOf(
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
    "doubleTapHandlers",
    "doubleTapLikeView",
    "kmpVipModel",
    "kmpAcctService",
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
    "speedLayoutTextMethod",
    "downloadConfigClass",
)

internal val TARGET_LIST_FIELDS = setOf(
    "resolutionModelMethods",
    "doubleTapHandlers",
    "kmpAcctService",
    "seriesLayoutFields",
)

internal val KEY_TO_FIELD = mapOf(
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
    "doubleTapHandlers" to "doubleTapHandlers",
    "doubleTapLikeView" to "doubleTapLikeView",
    "kmpVipModel" to "kmpVipModel",
    "kmpAcctService" to "kmpAcctService",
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
    "speedLayoutTextMethod" to "speedLayoutTextMethod",
    "downloadConfigClass" to "downloadConfigClass",
)

@OptIn(DexKitExperimentalApi::class)
internal class DexTargetProbes(
    private val bridge: DexKitCacheBridge.RecyclableBridge,
    private val classLoader: ClassLoader,
    private val appTag: String,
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
        }.onFailure {
            LogUtil.warn("DEX查询失败 | $key | ${it.javaClass.simpleName}: ${it.message}")
        }
        return out.toList()
    }

    private fun methods(key: String, build: org.luckypray.dexkit.query.FindMethod.() -> Unit) =
        runCatching {
            val scoped = bridge.getMethodsOrEmpty(keyOf("$key:scoped")) { q ->
                q.searchPackages("com.dragon.read")
                build(q)
            }
            val global = bridge.getMethodsOrEmpty(keyOf("$key:global")) { q -> build(q) }
            (scoped + global).distinctBy { it.methodSign }
        }.onFailure {
            LogUtil.warn("DEX查询失败 | $key | ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(emptyList())

    private val outcomes = ArrayList<ProbeOutcome>()
    private var holderClass: Class<*>? = null
    private var holderBaseClass: Class<*>? = null
    private var adapterClass: Class<*>? = null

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
        step("定位 OLED 亮度") { probeOled() }
        step("定位画质提示") { probeQuality() }
        step("定位复合进度条") { probeProgressBar() }
        step("定位倍速标题") { probeSpeedLayout() }
        step("定位下载配置") { probeDownload() }
        step("定位选集片段") { probeSeriesFragment() }
        step("定位顶部手势区") { probeTopZoneTouch() }
        step("定位播放状态源") { probePlaybackState() }
        return acc
    }

    private fun probeHolder(): TargetOverride {
        val direct = runCatching {
            bridge.getClassesOrEmpty(keyOf("holder.classes")) {
                searchPackages("com.dragon.read")
                matcher { className("SingleVideoHolder", StringMatchType.Contains, false) }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList())
        val names = direct.map { it.className }
        val loaded = boot(names).filter { ProfileInspector.isConcrete(it) }
            .filter { it.superclass != null && it.superclass != Any::class.java }
            .maxByOrNull { ProfileInspector.fields(it).size }
        if (loaded == null) {
            record("holder", ProbeState.MISS, "结构候选=${names.size}")
            return TargetOverride()
        }
        holderClass = loaded
        record("holder", ProbeState.HIT, loaded.name)
        val parent = runCatching { loaded.superclass }.getOrNull()?.takeIf { it != Any::class.java }
        if (parent == null) {
            record("holderBase", ProbeState.MISS, "无父类")
            return TargetOverride(shortHolder = loaded.name)
        }
        holderBaseClass = parent
        record("holderBase", ProbeState.HIT, parent.name)
        return TargetOverride(shortHolder = loaded.name, holderBaseS1 = parent.name)
    }

    private fun probeHolderBaseMethods(): TargetOverride {
        val base = holderBaseClass ?: return TargetOverride()
        var out = TargetOverride()
        val slots = DexStructuralResolver.resolve(bridge, classLoader, holderClass?.name, base.name)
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
            (anchored.ifEmpty { maskCandidates }).maxByOrNull { name ->
                val m = declaredMethods(base).firstOrNull { it.name == name } ?: return@maxByOrNull -1
                maskViewFields(m).size
            }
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
        maskFieldCache.getOrPut("${method.declaringClass.name}.${method.name}") {
            var found: List<String> = emptyList()
            runCatching {
                bridge.withBridge { dex ->
                    val query = org.luckypray.dexkit.query.FindMethod().apply {
                        matcher(org.luckypray.dexkit.query.matchers.MethodMatcher().apply {
                            declaredClass(method.declaringClass.name, StringMatchType.Equals, false)
                            name(method.name, StringMatchType.Equals, false)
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
        val method = declaredMethods(owner).firstOrNull { it.name == methodName } ?: return null
        val names = maskViewFields(method).distinct()
        if (names.size == 1) return names.first()
        if (names.size > 1) {
            val ranked = names.mapNotNull { name -> owner.declaredFields.firstOrNull { it.name == name } }
                .sortedByDescending { if (java.lang.reflect.Modifier.isFinal(it.modifiers)) 0 else 1 }
            if (ranked.isNotEmpty()) return ranked.first().name
        }
        return pickText(methodName, owner)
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

    private val calleeCache = HashMap<String, Set<String>>()
    private val stringCache = HashMap<String, Set<String>>()

    private fun methodsCallingIn(owner: Class<*>, calleeName: String): Set<String> =
        calleeCache.getOrPut("${owner.name}#$calleeName") {
            runCatching {
                bridge.getMethodsOrEmpty(keyOf("call:${owner.name}:$calleeName")) {
                    matcher {
                        declaredClass(owner.name, StringMatchType.Equals, false)
                        addInvoke(MethodMatcher().apply { name(calleeName, StringMatchType.Equals, false) })
                    }
                }.map { it.name }.toSet()
            }.getOrElse { emptySet() }
        }

    private fun methodsUsingIn(owner: Class<*>, value: String): Set<String> =
        stringCache.getOrPut("${owner.name}#$value") {
            runCatching {
                bridge.getMethodsOrEmpty(keyOf("str:${owner.name}:$value")) {
                    matcher {
                        declaredClass(owner.name, StringMatchType.Equals, false)
                        usingStrings(listOf(value), StringMatchType.Contains, false)
                    }
                }.map { it.name }.toSet()
            }.getOrElse { emptySet() }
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

    private fun usesCalleeOf(method: java.lang.reflect.Method, typeInName: String): Boolean {
        var hit = false
        runCatching {
            bridge.withBridge { dex ->
                hit = dex.findMethod(org.luckypray.dexkit.query.FindMethod().apply {
                    matcher(org.luckypray.dexkit.query.matchers.MethodMatcher().apply {
                        declaredClass(method.declaringClass.name, StringMatchType.Equals, false)
                        name(method.name, StringMatchType.Equals, false)
                        addUsingField(org.luckypray.dexkit.query.matchers.FieldMatcher().apply {
                            declaredClass(method.declaringClass.name, StringMatchType.Equals, false)
                            type(typeInName, StringMatchType.Contains, false)
                        }, org.luckypray.dexkit.query.enums.UsingType.Any)
                    })
                }).isNotEmpty()
            }
        }
        return hit
    }

    private fun callsCallee(method: java.lang.reflect.Method, calleeName: String): Boolean =
        method.name in methodsCallingIn(method.declaringClass, calleeName)

    private fun usesString(method: java.lang.reflect.Method, value: String): Boolean =
        method.name in methodsUsingIn(method.declaringClass, value)

    private fun pickRunner(owner: Class<*>, key: String, candidates: () -> List<String>): String? {
        val names = runCatching(candidates).onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList()).distinct()
        if (names.size == 1) return names.first()
        if (names.isEmpty()) return null
        LogUtil.warn("结构槽位：$key 候选不唯一 $names")
        return null
    }

    private fun probePlayer(): TargetOverride {
        val hit = runCatching {
            bridge.getClassesOrEmpty(keyOf("player.classes")) {
                matcher {
                    fields {
                        add(org.luckypray.dexkit.query.matchers.FieldMatcher().apply {
                            type("com.ss.ttvideoengine.TTVideoEngine")
                        })
                    }
                    methods {
                        add(MethodMatcher().apply { name("setPlaySpeed", StringMatchType.Equals, false) })
                    }
                }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList()).map { it.className }
        val loaded = boot(hit).filter { ProfileInspector.isConcrete(it) }
        val best = loaded.maxByOrNull { ProfileInspector.fields(it).size }
        if (best == null) {
            record("shortPlayerClass", ProbeState.MISS, "候选=${hit.size}")
            return TargetOverride()
        }
        record("shortPlayerClass", ProbeState.HIT, best.name)
        return TargetOverride(shortPlayerClass = best.name, speedPlayer = best.name)
    }

    private fun probeSpeedController(): TargetOverride {
        val classNames = runCatching {
            bridge.getClassesOrEmpty(keyOf("speedController.classes")) {
                searchPackages("com.dragon.read")
                matcher {
                    className("v2.view.adapter.a", StringMatchType.Contains, false)
                }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList()).map { it.className }
        val loaded = boot(classNames).firstOrNull { c ->
            ProfileInspector.fields(c).any { it.type.name == "com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource" }
        }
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
            val preferred = set.firstOrNull { name ->
                val m = methods.firstOrNull { it.name == name && it.parameterTypes.size == 3 } ?: return@firstOrNull false
                usesCalleeOf(m, "PlaybackSpeedChangeSource")
            }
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
        val sourceField = ProfileInspector.fields(loaded).firstOrNull {
            it.type.name == "com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource"
        }?.name
        out = if (sourceField != null) {
            record("speedControllerSourceField", ProbeState.HIT, sourceField)
            out.copy(speedControllerSourceField = sourceField)
        } else {
            record("speedControllerSourceField", ProbeState.MISS, "无 source 字段")
            out
        }
        val sourceType = runCatching {
            Class.forName("com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource", false, classLoader)
        }.getOrNull()
        if (sourceType != null) {
            val scope = methods.filter {
                it.parameterCount == 2 && it.parameterTypes[0] == sourceType
            }.map { it.name }.distinct()
            val scopePicked = if (scope.size == 1) scope.first() else scope.firstOrNull { name ->
                val m = methods.first { it.name == name }
                !ProfileInspector.declaredMethods(loaded).any { it.name == name && it.parameterTypes[0] == Integer.TYPE }
            }
            out = if (scopePicked != null) {
                val state = if (scope.size > 1) ProbeState.AMBIGUOUS else ProbeState.HIT
                record("speedControllerScopeMethod", state, if (scope.size > 1) "$scopePicked | 候选=$scope" else scopePicked)
                out.copy(speedControllerScopeMethod = scopePicked)
            } else {
                record("speedControllerScopeMethod", ProbeState.MISS, "候选=$scope")
                out
            }
            val commit = methods.filter {
                it.parameterCount == 2 && it.parameterTypes[1] == sourceType && it.parameterTypes[0] == Integer.TYPE
            }.map { it.name }.distinct()
            out = if (commit.size == 1) {
                record("speedControllerCommitMethod", ProbeState.HIT, commit.first())
                out.copy(speedControllerCommitMethod = commit.first())
            } else {
                record("speedControllerCommitMethod", ProbeState.MISS, "候选=$commit")
                out
            }
        }
        return out
    }

    private fun probeResolution(): TargetOverride {
        val classes = runCatching {
            bridge.getClassesOrEmpty(keyOf("resolution.classes")) {
                matcher {
                    methods {
                        add(MethodMatcher().apply { name("setPlaySpeed") })
                    }
                }
            }
        }.onFailure { LogUtil.warn("DEX查询异常 | ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList()).map { it.className }
        val engineName = "com.ss.ttvideoengine.TTVideoEngine"
        val modelName = "com.ss.ttvideoengine.model.VideoModel"
        val resolutionName = "com.ss.ttvideoengine.Resolution"
        val candidates = boot(classes).filter { c ->
            ProfileInspector.isConcrete(c) && ProfileInspector.fields(c).any { it.type.name == engineName } &&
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
        record("resolutionController", ProbeState.HIT, best.name)
        record("resolutionEngineField", if (engine != null) ProbeState.HIT else ProbeState.AMBIGUOUS,
            engine?.name ?: "候选=${engineFields.map { it.name }}")
        record("resolutionModelMethods", ProbeState.HIT, models.joinToString { it.name })
        record("resolutionApplyMethod", if (apply != null) ProbeState.HIT else ProbeState.MISS,
            apply?.name ?: "候选=${applyMethods.map { it.name }}，使用引擎配置入口")
        return TargetOverride(
            resolutionController = best.name,
            resolutionEngineField = engine?.name,
            resolutionModelMethods = models.map { it.name }.distinct(),
            resolutionApplyMethod = apply?.name,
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
        val method = ProfileInspector.allMethods(loaded).filter { m ->
            m.returnType == Void.TYPE && m.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE)) &&
                callsCallee(m, "setVisibility")
        }.map { it.name }.distinct()
        var out = TargetOverride()
        val picked = if (method.size == 1) method.first() else {
            val anchored = method.filter { name ->
                usesStringDirect(loaded, name, "changeMaskViewBg")
            }
            (anchored.ifEmpty { method }).maxByOrNull { name ->
                val m = declaredMethods(loaded).firstOrNull { it.name == name } ?: return@maxByOrNull -1
                maskViewFields(m).size
            }
        }
        out = if (picked != null) {
            val state = ProbeState.HIT
            record("homeFragmentMaskMethod", state, "${loaded.name}.$picked")
            out.copy(homeFragmentMaskMethod = picked)
        } else {
            record("homeFragmentMaskMethod", ProbeState.MISS, "候选=$method")
            out
        }
        val field = method.firstOrNull()?.let { name ->
            val target = declaredMethods(loaded).firstOrNull { it.name == name }
            if (target == null) null else runCatching {
                val views = ProfileInspector.fields(loaded).filter {
                    android.view.View::class.java.isAssignableFrom(it.type) && it.type != android.widget.TextView::class.java
                }
                val touched = fieldNamesUsedBy(target)
                val hits = views.filter { it.name in touched }
                if (hits.size == 1) hits.first().name else null
            }.getOrNull()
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
                it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(android.view.View::class.java)) &&
                    it.declaringClass == loaded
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
                    it.name == "a" && it.returnType == Void.TYPE &&
                        it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE))
                } &&
                ProfileInspector.fields(c).any { it.type.name == "com.ss.android.videoshop.layer.widget.SSSeekBar" }
        }
        out = if (baseLoaded.size == 1) {
            record("toolbarBase", ProbeState.HIT, baseLoaded.first().name)
            out.copy(toolbarBase = baseLoaded.first().name)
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
                        paramTypes(kotlin.Pair::class.java)
                    })
                }
            }
        }
        val like = boot(likeCandidates).filter { ProfileInspector.isConcrete(it) }.singleOrNull()?.name
        record(
            "doubleTapHandlers",
            ProbeState.HIT,
            selected.joinToString(),
        )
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
            kmpAcctService = services.ifEmpty { null },
        )
    }

    private fun probePauseAd(): TargetOverride {
        var out = TargetOverride()
        val impl = runCatching {
            Class.forName("com.dragon.read.ad.onestop.seriespause.impl.SeriesPauseAdImpl", false, classLoader)
        }.getOrNull()
        if (impl == null) {
            record("pauseAdEntryClass", ProbeState.MISS, "SeriesPauseAdImpl 不存在")
        } else {
            val entry = ProfileInspector.declaredMethods(impl).firstOrNull {
                it.name == "hidePauseAd" && it.returnType == Void.TYPE && it.parameterCount == 0
            }?.name ?: ProfileInspector.declaredMethods(impl).firstOrNull {
                it.returnType == Void.TYPE && it.parameterCount == 0 && !java.lang.reflect.Modifier.isStatic(it.modifiers)
            }?.name
            if (entry == null) {
                record("pauseAdEntryClass", ProbeState.MISS, "SeriesPauseAdImpl 无入口")
            } else {
                record("pauseAdEntryClass", ProbeState.HIT, "${impl.name}.$entry")
                out = out.copy(pauseAdEntryClass = impl.name, pauseAdEntryMethod = entry)
            }
        }
        return out
    }

    private fun probeOled(): TargetOverride {
        val hits = classes("oled.bright") {
            matcher {
                methods {
                    add(MethodMatcher().apply {
                        name("a", StringMatchType.Equals, false)
                        paramTypes(java.util.List::class.java)
                        returnType("void")
                        usingStrings(listOf("screen_brightness"), StringMatchType.Contains, false)
                    })
                }
            }
        }
        val loaded = boot(hits).filter { c ->
            c.declaredFields.size == 3 && c.declaredConstructors.any { it.parameterTypes.size == 3 }
        }
        var out = TargetOverride()
        out = if (loaded.size == 1) {
            record("oledBright", ProbeState.HIT, loaded.first().name)
            out.copy(oledBright = loaded.first().name)
        } else {
            record("oledBright", ProbeState.MISS, "候选=${loaded.map { it.name }}")
            out
        }
        return out
    }

    private fun probeQuality(): TargetOverride {
        val capsule = methods("quality.capsule") {
            matcher {
                returnType("void")
                paramTypes(String::class.java, String::class.java, Integer.TYPE, Integer.TYPE)
            }
        }.map { it.className }.distinct()
        val capsuleLoaded = boot(capsule).mapNotNull { inner -> inner.enclosingClass }.distinct().filter { c ->
            c.declaredFields.size == 5 &&
                ProfileInspector.fields(c).any { it.type == android.widget.TextView::class.java } &&
                ProfileInspector.fields(c).any { it.type == android.view.View::class.java }
        }
        var out = TargetOverride()
        out = if (capsuleLoaded.size == 1) {
            val cls = capsuleLoaded.first()
            record("qualityCapsule", ProbeState.HIT, cls.name)
            out.copy(qualityCapsule = cls.name)
        } else {
            record("qualityCapsule", ProbeState.MISS, "候选=${capsuleLoaded.map { it.name }}")
            out
        }
        val finish = out.qualityCapsule?.let { name ->
            val cls = ProfileInspector.load(name, classLoader) ?: return@let null
            val inner = ProfileInspector.load(name.removeSuffix(";") + "\$a;", classLoader)
                ?: ProfileInspector.load(cls.name + "\$a", classLoader)
            val target = inner ?: return@let null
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
        val toast = classes("quality.toast") {
            matcher {
                methods {
                    add(MethodMatcher().apply {
                        name("setDuration", StringMatchType.Equals, false)
                        paramTypes(Integer.TYPE)
                        returnType("void")
                    })
                }
            }
        }
        val capsuleOwner = out.qualityCapsule?.let { ProfileInspector.load(it, classLoader) }
        val fromCapsule = capsuleOwner?.declaredFields
            ?.firstOrNull { it.name == "b" && android.widget.Toast::class.java.isAssignableFrom(it.type) }?.type?.name
        val toastLoaded = boot(toast).filter { c ->
            android.widget.Toast::class.java.isAssignableFrom(c.superclass ?: Any::class.java) &&
                ProfileInspector.declaredMethods(c).any { it.name == "cancel" } &&
                ProfileInspector.declaredMethods(c).any { it.name == "show" } &&
                (fromCapsule == null || c.name == fromCapsule)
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
        }.sortedBy { ProfileInspector.declaredMethods(it).size }
        out = if (noticeLoaded.isNotEmpty()) {
            val cls = noticeLoaded.first()
            val viewField = ProfileInspector.fields(cls).firstOrNull {
                android.view.View::class.java.isAssignableFrom(it.type)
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
            out.copy(
                qualityNoticeClass = cls.name,
                qualityNoticeViewField = viewField,
                qualityNoticeResolutionMethod = resMethod.singleOrNull(),
                qualityNoticeEventMethod = eventMethod.singleOrNull(),
            )
        } else {
            record("qualityNoticeClass", ProbeState.MISS, "候选=${noticeLoaded.map { it.name }}")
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
            val methods = ProfileInspector.declaredMethods(c)
            android.widget.FrameLayout::class.java.isAssignableFrom(c.superclass ?: Any::class.java) &&
                c.declaredFields.size == 3 &&
                c.declaredFields.count { it.type == android.animation.Animator::class.java } == 2 &&
                c.declaredFields.any { it.type == android.widget.TextView::class.java } &&
                methods.any { it.name == "a" && it.parameterCount == 0 && it.returnType == Void.TYPE } &&
                methods.any {
                    it.parameterCount == 1 && CharSequence::class.java.isAssignableFrom(it.parameterTypes[0])
                }
        }
        out = if (playTipLoaded.size == 1) {
            record("playTipView", ProbeState.HIT, playTipLoaded.first().name)
            out.copy(playTipView = playTipLoaded.first().name)
        } else {
            record("playTipView", ProbeState.MISS, "候选=${playTipLoaded.map { it.name }}")
            out
        }
        val adEnd = out.adVideoEndShowMethod ?: run {
            val cls = runCatching {
                Class.forName("com.dragon.read.pages.video.layers.advideoendlayer.AdVideoEndLayer", false, classLoader)
            }.getOrNull()
            if (cls == null) null else declaredMethods(cls).filter { m ->
                m.returnType == Void.TYPE && m.parameterCount == 0 && callsCallee(m, "execCommand")
            }.map { it.name }.distinct().singleOrNull()
        }
        out = if (adEnd != null) {
            record("adVideoEndShowMethod", ProbeState.HIT, adEnd)
            out.copy(adVideoEndShowMethod = adEnd)
        } else {
            record("adVideoEndShowMethod", ProbeState.MISS, "未定位")
            out
        }
        return out
    }

    private fun probeProgressBar(): TargetOverride {
        val hits = classes("progressAlt.classes") {
            matcher {
                methods {
                    add(MethodMatcher().apply { name("getSeekBarLoadingLottieView", StringMatchType.Equals, false) })
                }
            }
        }
        val loaded = boot(hits).filter { ProfileInspector.isConcrete(it) }
        return if (loaded.size == 1) {
            record("progressBarAlt", ProbeState.HIT, loaded.first().name)
            TargetOverride(progressBarAlt = loaded.first().name)
        } else {
            record("progressBarAlt", ProbeState.MISS, "候选=${loaded.map { it.name }}")
            TargetOverride()
        }
    }

    private fun probeSpeedLayout(): TargetOverride {
        val loaded = runCatching {
            Class.forName("com.dragon.read.component.seriessdk.ui.titlebar.VideoSpeedLayout", false, classLoader)
        }.getOrNull()
        if (loaded == null) {
            record("speedLayoutTextMethod", ProbeState.MISS, "VideoSpeedLayout 不存在")
            return TargetOverride()
        }
        val hit = declaredMethods(loaded).filter {
            it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(java.lang.Float.TYPE)) &&
                callsCallee(it, "getSpeedTextView")
        }.map { it.name }.distinct()
        return if (hit.size == 1) {
            record("speedLayoutTextMethod", ProbeState.HIT, hit.first())
            TargetOverride(speedLayoutTextMethod = hit.first())
        } else {
            record("speedLayoutTextMethod", ProbeState.MISS, "候选=$hit")
            TargetOverride()
        }
    }

    private fun probeDownload(): TargetOverride {
        val anchor = methods("download.anchor") {
            matcher {
                usingStrings(listOf("video_download_limit_expansion"), StringMatchType.Contains, false)
            }
        }.map { it.className }.distinct()
        val hits = anchor.mapNotNull { name ->
            var current = ProfileInspector.load(name, classLoader)
            while (current != null && current.enclosingClass != null) current = current.enclosingClass
            current?.name
        }.distinct()
        val loaded = boot(hits).filter { c ->
            val hasCompanion = c.declaredFields.any { it.type.name == c.name + "\$b" }
            val intCount = c.declaredFields.count { it.type == Integer.TYPE }
            val hasCtor = c.declaredConstructors.any { ctor ->
                ctor.parameterTypes.contentEquals(arrayOf(Integer.TYPE, Integer.TYPE, Integer.TYPE, Integer.TYPE))
            }
            val companionHasSerializer = runCatching {
                Class.forName(c.name + "\$b", false, classLoader).declaredMethods.any { it.name == "serializer" }
            }.getOrDefault(false)
            hasCompanion && intCount == 3 && hasCtor && c.declaredFields.size == 4 && companionHasSerializer
        }
        return if (loaded.size == 1) {
            record("downloadConfigClass", ProbeState.HIT, loaded.first().name)
            TargetOverride(downloadConfigClass = loaded.first().name)
        } else {
            record("downloadConfigClass", ProbeState.MISS, "候选=${loaded.map { it.name }}")
            TargetOverride()
        }
    }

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
        val refresh = ProfileInspector.allMethods(loaded).filter { m ->
            m.returnType == Void.TYPE && m.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE, java.lang.Boolean.TYPE)) &&
                callsCallee(m, "setSystemUiVisibility")
        }.map { it.name }.distinct()
        out = if (refresh.size == 1) {
            record("seriesFragmentRefreshMethod", ProbeState.HIT, "${loaded.name}.${refresh.first()}")
            out.copy(seriesFragmentRefreshMethod = refresh.first())
        } else {
            record("seriesFragmentRefreshMethod", ProbeState.MISS, "候选=$refresh")
            out
        }
        val pager = ProfileInspector.allMethods(loaded).filter { m ->
            m.parameterCount == 0 && m.returnType.name == "com.dragon.read.component.shortvideo.impl.v2.view.adapter.a"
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
        val event = pool.firstOrNull { c -> inferAgencyEvent(c) != null }
        if (event == null) {
            record("rightViewAgency", ProbeState.MISS, "候选 ${candidates.size} 个无 (Bundle,String)->void")
            return out
        }
        val method = inferAgencyEvent(event)!!
        val field = ProfileInspector.fields(event).firstOrNull { it.type.name == rightViewType }?.name
        record("rightViewAgency", ProbeState.HIT, "${event.name}.$method | rightViewField=$field")
        out = out.copy(rightViewAgency = event.name, rightViewAgencyEventMethod = method, rightContainerField = field)
        return out
    }

    private fun inferAgencyEvent(clazz: Class<*>): String? =
        ProfileInspector.declaredMethods(clazz).filter {
            !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                it.parameterTypes.contentEquals(arrayOf(android.os.Bundle::class.java, String::class.java))
        }.map { it.name }.distinct().singleOrNull()
}

@OptIn(DexKitExperimentalApi::class)
internal object DexAutoProbe {
    const val PROBE_SLOTS = 20

    data class Result(val override: TargetOverride, val hits: Int, val total: Int)

    fun run(
        context: android.content.Context,
        pkg: String,
        versionCode: Long,
        classLoader: ClassLoader,
        apkPaths: List<String>,
        onStage: (String, String) -> Unit = { _, _ -> },
        onStep: () -> Unit = {},
    ): Result {
        if (!DexCacheStore.install(context)) return Result(TargetOverride(), 0, 0)
        if (!DexNative.ensure(context, context.applicationInfo)) {
            LogUtil.warn("DEX探测：native 加载失败，跳过全部自动查询")
            return Result(TargetOverride(), 0, 0)
        }
        val appTag = DexCacheStore.tag(pkg, versionCode)
        val started = android.os.SystemClock.elapsedRealtime()
        var acc = TargetOverride()
        var hits = 0
        var done = 0
        onStage("正在读取目标 APK", "")
        for (path in apkPaths) {
            val before = android.os.SystemClock.elapsedRealtime()
            val outcome = runCatching {
                DexKitCacheBridge.create(appTag, path).use { bridge ->
                    bridge.withBridge { runCatching { it.initFullCache() } }
                    val probes = DexTargetProbes(bridge, classLoader, appTag, onStage, onStep)
                    val result = probes.probe()
                    for (o in probes.results()) {
                        LogUtil.info("DEX探测结果 | ${o.key} | ${o.state} | ${o.detail}")
                    }
                    val missedKeys = probes.results().filter { it.state != ProbeState.HIT }
                        .map { KEY_TO_FIELD[it.key] ?: it.key }.toSet()
                    result.copy(missed = missedKeys) to probes.results().count { it.state == ProbeState.HIT }
                }
            }.getOrElse {
                LogUtil.warn("DEX探测：单APK失败 ${java.io.File(path).name} | ${it.javaClass.simpleName}: ${it.message}")
                TargetOverride() to 0
            }
            acc = acc.merge(outcome.first)
            hits += outcome.second
            done += PROBE_SLOTS
            LogUtil.info("DEX探测：APK完成 ${java.io.File(path).name} | ${android.os.SystemClock.elapsedRealtime() - before}ms")
            if (android.os.SystemClock.elapsedRealtime() - started > 45000L) {
                LogUtil.warn("DEX探测：总预算用尽，停止后续APK")
                break
            }
        }
        LogUtil.info("DEX探测：全部结束 | tag=$appTag | 命中=$hits | ${android.os.SystemClock.elapsedRealtime() - started}ms")
        return Result(acc, hits, done)
    }
}
