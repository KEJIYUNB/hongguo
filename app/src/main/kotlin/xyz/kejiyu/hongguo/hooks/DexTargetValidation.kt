package xyz.kejiyu.hongguo.hooks

import android.view.View
import java.lang.reflect.Modifier

internal object DexTargetValidation {
    fun problems(o: TargetOverride, loader: ClassLoader): List<String> {
        val failures = LinkedHashSet<String>()
        fun load(key: String, name: String?): Class<*>? {
            if (name.isNullOrBlank()) return null
            return ProfileInspector.load(name, loader).also { if (it == null) failures += key }
        }
        fun method(key: String, type: Class<*>?, name: String?, params: List<String>? = null, result: String? = null) {
            if (name.isNullOrBlank()) return
            val candidates = type?.let(ProfileInspector::allMethods).orEmpty().filter {
                it.name == name && !Modifier.isAbstract(it.modifiers) &&
                    (params == null || it.parameterTypes.map { p -> p.name } == params) && (result == null || it.returnType.name == result)
            }
            if (candidates.isEmpty()) failures += key
        }
        fun contract(key: String, type: Class<*>?, name: String?) {
            if (name.isNullOrBlank()) return
            if (type?.let(ProfileInspector::allMethods).orEmpty().none {
                it.name == name && DexMethodContracts.matches(key, it)
            }) failures += key
        }
        fun field(key: String, owner: Class<*>?, name: String?, expected: String? = null): Class<*>? {
            if (name.isNullOrBlank()) return null
            val nearest = owner?.let(ProfileInspector::fields).orEmpty().firstOrNull { it.name == name }
            val found = nearest?.takeIf { expected == null || it.type.name == expected }
            if (found == null) failures += key
            return found?.type
        }
        val featureNames = TargetNames.applyOverride(TargetNames.CN, o, "query-validation")
        val glassFields = listOf(o.glassFrameClass, o.glassBarClass, o.glassTabListMethod, o.glassItemClass,
            o.glassTypeMethod, o.glassTextMethod, o.glassActivityClass, o.glassSelectedField, o.glassNavigateMethod)
        if (glassFields.any { !it.isNullOrBlank() } && !NewFeatureContracts.validGlass(listOf(featureNames.glassFrameClass,featureNames.glassBarClass,featureNames.glassTabListMethod,featureNames.glassItemClass,featureNames.glassTypeMethod,featureNames.glassTextMethod,featureNames.glassActivityClass,featureNames.glassSelectedField,featureNames.glassNavigateMethod), loader))
            failures += "glassNavigationContract"
        val holder = load("shortHolder", o.shortHolder)
        val base = load("holderBaseS1", o.holderBaseS1)
        if (holder != null && base != null && !base.isAssignableFrom(holder)) failures += "holderBaseS1"
        val holderMethods = linkedMapOf(
            "shortControlsMethod" to (o.shortControlsMethod to listOf("boolean", "boolean")),
            "shortMaskMethod" to (o.shortMaskMethod to listOf("boolean")),
            "shortConfigMethod" to (o.shortConfigMethod to listOf("android.content.res.Configuration")),
            "shortLayoutResetMethod" to (o.shortLayoutResetMethod to emptyList()),
            "shortLandscapeMethod" to (o.shortLandscapeMethod to listOf("boolean")),
            "shortMultiSpeedMethod" to (o.shortMultiSpeedMethod to emptyList()),
        )
        for ((key, value) in holderMethods) method(key, holder, value.first, value.second, "void")
        if (!o.shortStateMethod.isNullOrBlank() && holder?.let(ProfileInspector::allMethods).orEmpty().none {
                AdaptiveUiContracts.matchesState(it, o.shortStateMethod)
            }) failures += "shortStateMethod"
        field("shortMaskField", holder, o.shortMaskField)?.let { if (!View::class.java.isAssignableFrom(it)) failures += "shortMaskField" }
        val clean = field("shortCleanManagerField", holder, o.shortCleanManagerField)
        if (!o.shortCleanManagerMethod.isNullOrBlank() && (clean == null ||
                AdaptiveUiContracts.clearMethod(clean, o.shortCleanManagerMethod) == null)) failures += "shortCleanManagerMethod"
        field("fullscreenWatchField", holder, o.fullscreenWatchField, "android.widget.TextView")
        if (o.hostUiFamily != null && o.hostUiFamily !in setOf("native_views", "unknown")) failures += "hostUiFamily"
        if (o.hostUiFamily == "native_views") {
            val panel = ProfileInspector.load(o.videoInfoHeaderClass.orEmpty(), loader)
            val fragment = ProfileInspector.load("com.dragon.read.component.shortvideo.impl.v2.ShortSeriesSingleFragment", loader)
            if (panel == null || holder == null || !View::class.java.isAssignableFrom(panel) ||
                ProfileInspector.fields(holder).none { it.type == panel } ||
                panel.declaredConstructors.none { it.parameterTypes.map { p -> p.name } == listOf("android.content.Context", "int") } ||
                fragment?.declaredMethods.orEmpty().none { it.returnType.name == "android.app.Dialog" &&
                    it.parameterTypes.map { p -> p.name } == listOf("android.content.Context", "com.dragon.read.component.shortvideo.api.model.CommentLaunchArgs") })
                failures += "hostUiFamily"
        }
        field("fullscreenDataField", holder, o.fullscreenDataField, AutoFullscreenContract.DATA_CLASS)
        val likeView = load("doubleTapLikeView", o.doubleTapLikeView)
        if (likeView != null && QueryCandidateContracts.pairAction(likeView) == null) failures += "doubleTapLikeView"
        val fullscreenWatch = load("fullscreenWatchClass", o.fullscreenWatchClass)
        if (fullscreenWatch != null && (!android.widget.LinearLayout::class.java.isAssignableFrom(fullscreenWatch) ||
                fullscreenWatch.declaredConstructors.none {
                    it.parameterTypes.map { parameter -> parameter.name } == listOf("android.content.Context")
                })) failures += "fullscreenWatchClass"
        val adapter = load("speedController", o.speedController)
        method("speedControllerSetMethod", adapter, o.speedControllerSetMethod, listOf("boolean", "float", "boolean"), "void")
        method("speedControllerCacheMethod", adapter, o.speedControllerCacheMethod, listOf("java.lang.String"), "float")
        method("speedControllerUiMethod", adapter, o.speedControllerUiMethod, listOf("float", "boolean"), "void")
        method("speedControllerMediaKeyMethod", adapter, o.speedControllerMediaKeyMethod, emptyList(), "java.lang.String")
        contract("speedControllerScopeMethod", adapter, o.speedControllerScopeMethod)
        contract("speedControllerCommitMethod", adapter, o.speedControllerCommitMethod)
        field("speedControllerSourceField", adapter, o.speedControllerSourceField, "com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource")
        method("fullscreenEnterMethod", adapter, o.fullscreenEnterMethod, listOf(AutoFullscreenContract.DATA_CLASS, "java.lang.String", "int"), "void")
        val resolution = load("resolutionController", o.resolutionController)
        field("resolutionEngineField", resolution, o.resolutionEngineField, "com.ss.ttvideoengine.TTVideoEngine")
        o.resolutionModelMethods.orEmpty().forEach { method("resolutionModelMethods", resolution, it, listOf("com.ss.ttvideoengine.model.VideoModel"), "void") }
        method("resolutionApplyMethod", resolution, o.resolutionApplyMethod, listOf("com.ss.ttvideoengine.Resolution"), "void")
        val preference = load("resolutionPreferenceClass", o.resolutionPreferenceClass)
        method("resolutionPreferenceMethod", preference, o.resolutionPreferenceMethod,
            listOf("java.lang.String"), "com.ss.ttvideoengine.Resolution")
        if (!o.resolutionPreferenceMethod.isNullOrBlank() && preference != null &&
            preference.declaredMethods.none { it.name == o.resolutionPreferenceMethod &&
                AdaptiveUiContracts.preference(it, o.resolutionPreferenceMode.orEmpty()) }) failures += "resolutionPreferenceMethod"
        val player = load("shortPlayerClass", o.shortPlayerClass)
        method("playerSpeedMethod", player, o.playerSpeedMethod, listOf("int"), "void")
        method("playerMediaKeyMethod", player, o.playerMediaKeyMethod, emptyList(), "java.lang.String")
        val home = ProfileInspector.load("com.dragon.read.component.shortvideo.impl.v2.SeriesBookMallTabFragment", loader)
        method("homeFragmentMaskMethod", home, o.homeFragmentMaskMethod, listOf("boolean"), "void")
        field("homeFragmentMaskField", home, o.homeFragmentMaskField)
        val feed = ProfileInspector.load("com.dragon.read.component.shortvideo.impl.feedtab.VideoFeedTabFragmentImpl", loader)
        contract("feedTabLayoutMethod", feed, o.feedTabLayoutMethod)
        val feedMask = load("feedTabMaskClass", o.feedTabMaskClass)
        method("feedTabMaskMethod", feedMask, o.feedTabMaskMethod, listOf("android.view.View"), "void")
        val fixed = ProfileInspector.load("com.dragon.read.pages.video.layers.toolbarlayer.ToolbarLayerFixed", loader)
        method("fixedToolbarShowMethod", fixed, o.fixedToolbarShowMethod, listOf("boolean"), "void")
        val custom = ProfileInspector.load("com.dragon.read.pages.video.customizelayers.CustomizeToolbarLayer", loader)
        method("customizeToolbarShowMethod", custom, o.customizeToolbarShowMethod, listOf("boolean"), "void")
        method("customizeToolbarApplyMethod", custom, o.customizeToolbarApplyMethod, listOf("boolean", "boolean", "boolean"), "void")
        val toolbar = load("toolbarBase", o.toolbarBase)
        method("toolbarShowMethod", toolbar, o.toolbarShowMethod, listOf("boolean"), "void")
        val right = load("rightViewAgency", o.rightViewAgency)
        method("rightViewAgencyEventMethod", right, o.rightViewAgencyEventMethod, listOf("android.os.Bundle", "java.lang.String"), "void")
        field("rightContainerField", right, o.rightContainerField)
        val commentState = load("commentPromotionStateClass", o.commentPromotionStateClass)
        if (commentState != null && CommentPromotionContract.constructor(commentState) == null) failures += "commentPromotionStateClass"
        if (!o.commentPromotionTextFields.isNullOrEmpty()) {
            val model = commentState?.let(CommentPromotionContract::model)
            val resolved = model?.let(CommentPromotionContract::textFields)?.map { it.name }
            if (resolved == null || resolved != o.commentPromotionTextFields) failures += "commentPromotionTextFields"
        }
        val pauseAd = load("pauseAdEntryClass", o.pauseAdEntryClass)
        method("pauseAdEntryMethod", pauseAd, o.pauseAdEntryMethod, result = "void")
        val oled = load("oledBright", o.oledBright)
        method("oledApplyMethod", oled, o.oledApplyMethod, listOf("java.util.List"), "void")
        val adEnd = load("adVideoEndClass", o.adVideoEndClass) ?: ProfileInspector.load("com.dragon.read.pages.video.layers.advideoendlayer.AdVideoEndLayer", loader)
        method("adVideoEndShowMethod", adEnd, o.adVideoEndShowMethod, emptyList(), "void")
        val series = ProfileInspector.load("com.dragon.read.component.shortvideo.impl.v2.ShortSeriesSingleFragment", loader)
        method("seriesFragmentRefreshMethod", series, o.seriesFragmentRefreshMethod, listOf("boolean", "boolean"), "void")
        method("seriesPagerGetter", series, o.seriesPagerGetter, emptyList())
        method("seriesHolderGetter", adapter, o.seriesHolderGetter, emptyList())
        o.seriesLayoutFields.orEmpty().forEach { field("seriesLayoutFields", series, it) }
        val capsule = load("qualityCapsule", o.qualityCapsule)
        val helper = load("qualityHelperClass", o.qualityHelperClass)
        field("qualityToastField", capsule, o.qualityToastField)
        field("qualitySpinnerField", capsule, o.qualitySpinnerField, "android.view.View")
        field("qualityTextField", capsule, o.qualityTextField, "android.widget.TextView")
        if (!o.qualityCapsuleFinishMethod.isNullOrBlank()) {
            val finish = helper?.let { AdaptiveUiContracts.qualityFinish(it, o.qualityCapsuleFinishMethod) }
            if (finish == null) failures += "qualityCapsuleFinishMethod"
            if (helper == null || AdaptiveUiContracts.qualityCreate(helper, finish) == null)
                failures += "qualityCapsuleCreateMethod"
        }
        val notice = load("qualityNoticeClass", o.qualityNoticeClass)
        field("qualityNoticeViewField", notice, o.qualityNoticeViewField)
        if (notice != null && !o.qualityNoticeViewField.isNullOrBlank() &&
            QueryCandidateContracts.qualityTextField(notice) {
                android.widget.TextView::class.java.isAssignableFrom(it)
            }?.name != o.qualityNoticeViewField) failures += "qualityNoticeViewField"
        method("qualityNoticeResolutionMethod", notice, o.qualityNoticeResolutionMethod, listOf("com.ss.ttvideoengine.Resolution", "com.ss.ttvideoengine.Resolution"), "void")
        method("qualityNoticeEventMethod", notice, o.qualityNoticeEventMethod, listOf("android.os.Bundle", "java.lang.String"), "void")
        val tip = load("playTipView", o.playTipView)
        field("playTipTextField", tip, o.playTipTextField)
        method("playTipShowMethod", tip, o.playTipShowMethod, listOf("java.lang.CharSequence"), "void")
        method("playTipHideMethod", tip, o.playTipHideMethod, emptyList(), "void")
        val speedLayout = load("speedLayoutClass", o.speedLayoutClass)
        method("speedLayoutTextMethod", speedLayout, o.speedLayoutTextMethod, listOf("float"), "void")
        val download = load("downloadConfigClass", o.downloadConfigClass)
        if (!o.downloadLimitFields.isNullOrEmpty()) {
            if (o.downloadLimitFields.size != 3 || o.downloadLimitFields.distinct().size != 3) failures += "downloadLimitFields"
            o.downloadLimitFields.forEach { name ->
                if (download?.declaredFields?.singleOrNull {
                    it.name == name && it.type == Integer.TYPE && !Modifier.isStatic(it.modifiers)
                } == null) failures += "downloadLimitFields"
            }
        }
        for ((key, name) in listOf("shortPlayerClass" to o.shortPlayerClass, "speedPlayer" to o.speedPlayer,
            "progressBar" to o.progressBar, "progressBarAlt" to o.progressBarAlt, "topZoneTouch" to o.topZoneTouch,
            "playbackState" to o.playbackState, "doubleTapLikeView" to o.doubleTapLikeView, "kmpVipModel" to o.kmpVipModel,
            "danmakuEntranceClass" to o.danmakuEntranceClass, "videoInfoHeaderClass" to o.videoInfoHeaderClass, "qualityToast" to o.qualityToast)) load(key, name)
        o.doubleTapHandlers.orEmpty().forEach { name ->
            method("doubleTapHandlers", load("doubleTapHandlers", name), "onDoubleTap", listOf("android.view.MotionEvent"), "boolean")
        }
        o.kmpAcctService.orEmpty().forEach { load("kmpAcctService", it) }
        val autoplay = load("autoplayPlayer", o.autoplayPlayer)
        method("autoplayPlayer", autoplay, o.autoplayPlayer?.let { "setSpeed" }, listOf("float"), "void")
        o.rightBindingMethods.orEmpty().forEach { encoded ->
            val parts = encoded.split('|')
            if (parts.size != 4) failures += "rightBindingMethods" else
                method("rightBindingMethods", load("rightBindingMethods", parts[1]), parts[2], listOf(parts[3]), "void")
        }
        if (!o.watchStatRecordModel.isNullOrBlank()) {
            val model = ProfileInspector.load(o.watchStatRecordModel, loader)
            val owner = ProfileInspector.load("com.dragon.read.component.biz.impl.record.VideoRecordImpl", loader)
            if (model == null || !ProfileInspector.validRecordModel(model) || owner == null ||
                ProfileInspector.declaredMethods(owner).none { ProfileInspector.uploadRecordModel(it) == model }) {
                failures += "watchStatRecordModel"
            }
        }
        if (!o.listenModeConfigHost.isNullOrBlank() || !o.listenModeConfigGetter.isNullOrBlank()) {
            val config = ProfileInspector.load("com.dragon.read.component.shortvideo.config.VideoListenModeConfig", loader)
            val host = load("listenModeConfigHost", o.listenModeConfigHost)
            val ok = config != null && host != null && !o.listenModeConfigGetter.isNullOrBlank() &&
                ProfileInspector.declaredMethods(host).any {
                    it.name == o.listenModeConfigGetter &&
                        it.parameterCount == 0 && it.returnType == config
                }
            if (!ok) failures += "listenModeConfigGetter"
        }
        if (!o.listenModeEntryClass.isNullOrBlank() || !o.listenModeEntryMethod.isNullOrBlank()) {
            val video = ProfileInspector.load("com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData", loader)
            val detail = ProfileInspector.load("com.dragon.read.component.shortvideo.data.saas.video.SaasVideoDetailModel", loader)
            val entry = load("listenModeEntryClass", o.listenModeEntryClass)
            val ok = video != null && detail != null && entry != null && !o.listenModeEntryMethod.isNullOrBlank() &&
                ProfileInspector.declaredMethods(entry).any {
                    Modifier.isStatic(it.modifiers) && it.name == o.listenModeEntryMethod &&
                        it.returnType == Boolean::class.javaPrimitiveType &&
                        it.parameterTypes.contentEquals(arrayOf(video, detail))
                }
            if (!ok) failures += "listenModeEntryMethod"
        }
        if (!o.danmakuFactoryClass.isNullOrBlank() || !o.danmakuFactoryMethod.isNullOrBlank()) {
            val factory = load("danmakuFactoryClass", o.danmakuFactoryClass)
            val ok = factory != null && !o.danmakuFactoryMethod.isNullOrBlank() &&
                ProfileInspector.declaredMethods(factory).any {
                    Modifier.isStatic(it.modifiers) && it.name == o.danmakuFactoryMethod &&
                        it.parameterCount == 0 &&
                        it.returnType.name == "com.dragon.community.kmp_video_danmaku.publish.k"
                }
            if (!ok) failures += "danmakuFactoryMethod"
        }
        return failures.toList()
    }
}
