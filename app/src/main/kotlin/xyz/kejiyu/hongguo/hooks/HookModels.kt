package xyz.kejiyu.hongguo.hooks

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
