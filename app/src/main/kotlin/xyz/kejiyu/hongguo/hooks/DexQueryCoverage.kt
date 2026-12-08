package xyz.kejiyu.hongguo.hooks

import android.content.pm.ApplicationInfo
import java.io.File
import java.security.MessageDigest

internal val UNUSED_TARGET_FIELDS = setOf("shortNativeClearField", "shortMultiSpeedFlagField")

internal fun TargetOverride.values(): Map<String, Any?> = linkedMapOf(
    "shortHolder" to shortHolder?.takeIf { it.isNotBlank() },
    "holderBaseS1" to holderBaseS1?.takeIf { it.isNotBlank() },
    "shortControlsMethod" to shortControlsMethod?.takeIf { it.isNotBlank() },
    "shortMaskMethod" to shortMaskMethod?.takeIf { it.isNotBlank() },
    "shortStateMethod" to shortStateMethod?.takeIf { it.isNotBlank() },
    "shortConfigMethod" to shortConfigMethod?.takeIf { it.isNotBlank() },
    "shortLayoutResetMethod" to shortLayoutResetMethod?.takeIf { it.isNotBlank() },
    "shortLandscapeMethod" to shortLandscapeMethod?.takeIf { it.isNotBlank() },
    "shortMultiSpeedMethod" to shortMultiSpeedMethod?.takeIf { it.isNotBlank() },
    "shortMaskField" to shortMaskField?.takeIf { it.isNotBlank() },
    "shortNativeClearField" to shortNativeClearField?.takeIf { it.isNotBlank() },
    "shortCleanManagerField" to shortCleanManagerField?.takeIf { it.isNotBlank() },
    "shortMultiSpeedFlagField" to shortMultiSpeedFlagField?.takeIf { it.isNotBlank() },
    "shortPlayerClass" to shortPlayerClass?.takeIf { it.isNotBlank() },
    "homeFragmentMaskMethod" to homeFragmentMaskMethod?.takeIf { it.isNotBlank() },
    "homeFragmentMaskField" to homeFragmentMaskField?.takeIf { it.isNotBlank() },
    "resolutionController" to resolutionController?.takeIf { it.isNotBlank() },
    "resolutionEngineField" to resolutionEngineField?.takeIf { it.isNotBlank() },
    "resolutionModelMethods" to resolutionModelMethods.takeIf { !it.isNullOrEmpty() },
    "resolutionApplyMethod" to resolutionApplyMethod?.takeIf { it.isNotBlank() },
    "resolutionPreferenceClass" to resolutionPreferenceClass?.takeIf { it.isNotBlank() },
    "resolutionPreferenceMethod" to resolutionPreferenceMethod?.takeIf { it.isNotBlank() },
    "doubleTapHandlers" to doubleTapHandlers.takeIf { !it.isNullOrEmpty() },
    "doubleTapLikeView" to doubleTapLikeView?.takeIf { it.isNotBlank() },
    "kmpVipModel" to kmpVipModel?.takeIf { it.isNotBlank() },
    "kmpAcctService" to kmpAcctService.takeIf { !it.isNullOrEmpty() },
    "commentPromotionStateClass" to commentPromotionStateClass?.takeIf { it.isNotBlank() },
    "commentPromotionTextFields" to commentPromotionTextFields.takeIf { !it.isNullOrEmpty() },
    "pauseAdEntryClass" to pauseAdEntryClass?.takeIf { it.isNotBlank() },
    "pauseAdEntryMethod" to pauseAdEntryMethod?.takeIf { it.isNotBlank() },
    "toolbarBase" to toolbarBase?.takeIf { it.isNotBlank() },
    "topZoneTouch" to topZoneTouch?.takeIf { it.isNotBlank() },
    "playbackState" to playbackState?.takeIf { it.isNotBlank() },
    "rightViewAgency" to rightViewAgency?.takeIf { it.isNotBlank() },
    "rightViewAgencyEventMethod" to rightViewAgencyEventMethod?.takeIf { it.isNotBlank() },
    "rightContainerField" to rightContainerField?.takeIf { it.isNotBlank() },
    "fixedToolbarShowMethod" to fixedToolbarShowMethod?.takeIf { it.isNotBlank() },
    "customizeToolbarShowMethod" to customizeToolbarShowMethod?.takeIf { it.isNotBlank() },
    "customizeToolbarApplyMethod" to customizeToolbarApplyMethod?.takeIf { it.isNotBlank() },
    "feedTabLayoutMethod" to feedTabLayoutMethod?.takeIf { it.isNotBlank() },
    "feedTabMaskClass" to feedTabMaskClass?.takeIf { it.isNotBlank() },
    "feedTabMaskMethod" to feedTabMaskMethod?.takeIf { it.isNotBlank() },
    "seriesFragmentRefreshMethod" to seriesFragmentRefreshMethod?.takeIf { it.isNotBlank() },
    "seriesPagerGetter" to seriesPagerGetter?.takeIf { it.isNotBlank() },
    "seriesHolderGetter" to seriesHolderGetter?.takeIf { it.isNotBlank() },
    "seriesLayoutFields" to seriesLayoutFields.takeIf { !it.isNullOrEmpty() },
    "progressBarAlt" to progressBarAlt?.takeIf { it.isNotBlank() },
    "oledBright" to oledBright?.takeIf { it.isNotBlank() },
    "adVideoEndShowMethod" to adVideoEndShowMethod?.takeIf { it.isNotBlank() },
    "qualityCapsule" to qualityCapsule?.takeIf { it.isNotBlank() },
    "qualityCapsuleFinishMethod" to qualityCapsuleFinishMethod?.takeIf { it.isNotBlank() },
    "qualityToast" to qualityToast?.takeIf { it.isNotBlank() },
    "qualityNoticeClass" to qualityNoticeClass?.takeIf { it.isNotBlank() },
    "qualityNoticeViewField" to qualityNoticeViewField?.takeIf { it.isNotBlank() },
    "qualityNoticeResolutionMethod" to qualityNoticeResolutionMethod?.takeIf { it.isNotBlank() },
    "qualityNoticeEventMethod" to qualityNoticeEventMethod?.takeIf { it.isNotBlank() },
    "playTipView" to playTipView?.takeIf { it.isNotBlank() },
    "speedPlayer" to speedPlayer?.takeIf { it.isNotBlank() },
    "speedController" to speedController?.takeIf { it.isNotBlank() },
    "speedControllerSetMethod" to speedControllerSetMethod?.takeIf { it.isNotBlank() },
    "speedControllerCacheMethod" to speedControllerCacheMethod?.takeIf { it.isNotBlank() },
    "speedControllerUiMethod" to speedControllerUiMethod?.takeIf { it.isNotBlank() },
    "speedControllerMediaKeyMethod" to speedControllerMediaKeyMethod?.takeIf { it.isNotBlank() },
    "speedControllerSourceField" to speedControllerSourceField?.takeIf { it.isNotBlank() },
    "speedControllerScopeMethod" to speedControllerScopeMethod?.takeIf { it.isNotBlank() },
    "speedControllerCommitMethod" to speedControllerCommitMethod?.takeIf { it.isNotBlank() },
    "speedLayoutTextMethod" to speedLayoutTextMethod?.takeIf { it.isNotBlank() },
    "downloadConfigClass" to downloadConfigClass?.takeIf { it.isNotBlank() },
    "danmakuEntranceClass" to danmakuEntranceClass?.takeIf { it.isNotBlank() },
    "videoInfoHeaderClass" to videoInfoHeaderClass?.takeIf { it.isNotBlank() },
    "fullscreenEnterMethod" to fullscreenEnterMethod?.takeIf { it.isNotBlank() },
    "fullscreenDataField" to fullscreenDataField?.takeIf { it.isNotBlank() },
    "fullscreenWatchClass" to fullscreenWatchClass?.takeIf { it.isNotBlank() },
    "progressBar" to progressBar?.takeIf { it.isNotBlank() },
    "toolbarShowMethod" to toolbarShowMethod?.takeIf { it.isNotBlank() },
    "oledApplyMethod" to oledApplyMethod?.takeIf { it.isNotBlank() },
    "downloadLimitFields" to downloadLimitFields.takeIf { !it.isNullOrEmpty() },
    "qualityHelperClass" to qualityHelperClass?.takeIf { it.isNotBlank() },
    "qualityToastField" to qualityToastField?.takeIf { it.isNotBlank() },
    "qualitySpinnerField" to qualitySpinnerField?.takeIf { it.isNotBlank() },
    "qualityTextField" to qualityTextField?.takeIf { it.isNotBlank() },
    "playTipTextField" to playTipTextField?.takeIf { it.isNotBlank() },
    "playTipShowMethod" to playTipShowMethod?.takeIf { it.isNotBlank() },
    "playTipHideMethod" to playTipHideMethod?.takeIf { it.isNotBlank() },
    "shortCleanManagerMethod" to shortCleanManagerMethod?.takeIf { it.isNotBlank() },
    "autoplayPlayer" to autoplayPlayer?.takeIf { it.isNotBlank() },
    "rightBindingMethods" to rightBindingMethods.takeIf { !it.isNullOrEmpty() },
 )

internal fun TargetOverride.normalized(): TargetOverride {
    val missing = values().filter { (key, value) -> key !in UNUSED_TARGET_FIELDS && value == null }.keys
    return copy(missed = missing)
}

internal object DexSourceIdentity {
    fun key(info: ApplicationInfo): String {
        val files = (listOfNotNull(info.sourceDir) + info.splitSourceDirs.orEmpty()).distinct().sorted()
        val input = files.joinToString("\n") { path ->
            val file = File(path)
            "$path|${file.length()}|${file.lastModified()}"
        }
        return MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
