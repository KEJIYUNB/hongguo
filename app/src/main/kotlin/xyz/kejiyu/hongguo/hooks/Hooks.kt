package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook
import xyz.kejiyu.hongguo.UpdateChecker

object Hooks {
    internal var gPrefs: SharedPreferences? = null

    @Volatile internal var gMasterOn = true
    internal var gStatusOn = false
    @Volatile internal var gLastStatusBarHidden: Boolean? = null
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
    internal var gLandscapeFlipOn = false
    @Volatile internal var gLandscapeFlipDirection = LANDSCAPE_FLIP_FOLLOW_GRAVITY
    @Volatile internal var gAutoPlayOff = false
    internal var gLandscapeWatchOn = false
    internal const val LANDSCAPE_WATCH_PREF = "guoplus_landscape_watch"
    @Volatile internal var gFilingWatermarkHideOn = false
    internal const val FILING_WATERMARK_HIDE_PREF = "hide_filing_watermark_v2"
    @Volatile internal var gCommentSearchHideOn = false
    internal const val COMMENT_SEARCH_HIDE_PREF = "hide_comment_search"
    @Volatile internal var gRelatedSearchHideOn = false
    internal const val RELATED_SEARCH_HIDE_PREF = "hide_related_search"
    internal var gPlayerOn = false
    internal var gAdOn = true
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
    internal var gBlockMiniGameOn = false
    internal const val MINI_GAME_PREF = "block_feed_minigame"
    @Volatile internal var gBlockMotionComicOn = false
    internal const val MOTION_COMIC_FEED_PREF = "block_feed_motion_comic"
    @Volatile internal var gBlockedFeedVideoTypes: Set<String> = emptySet()
    internal const val BLOCKED_FEED_VIDEO_TYPES_PREF = "blocked_feed_video_types"
    @Volatile internal var gBlockFeedTagsOn = false
    internal const val TAG_FEED_PREF = "block_feed_tags"
    @Volatile internal var gBlockedFeedTags: Set<String> = emptySet()
    internal const val BLOCKED_FEED_TAGS_PREF = "blocked_feed_tags"
    internal var gVipOn = true
    internal var gVipIconOn = true
    @Volatile internal var gMaxQualityOn = false
    internal var gHideQualityNoticeOn = false
    @Volatile internal var gLastQualityNoticeResolution = ""
    internal const val HIDE_QUALITY_NOTICE_PREF = "hide_quality_notice"

    internal var gDefaultSpeedOn = false
    internal var gDefaultSpeed = 1.0f
    @Volatile internal var gManualSpeedPriority = false
    internal const val MANUAL_SPEED_PRIORITY_PREF = "manual_speed_priority"
    @Volatile internal var gLongPressSpeed = 0f
    internal const val LONG_PRESS_SPEED_PREF = "long_press_speed"
    @Volatile internal var gLongPressHostSpeed = 0f
    @Volatile internal var gLongPressSpeedUntil = 0L
    internal val gNativeSpeedScope = object : ThreadLocal<Int>() {
        override fun initialValue(): Int = 0
    }
    internal val gManualSpeedControllers = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Any, String>())
    internal val gSpeedMediaMethods = java.util.concurrent.ConcurrentHashMap<Class<*>, Method>()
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
    internal var gHomeChannelSelectionReady = false
    internal const val HOME_MENU_PREF = "home_menu_hide"
    internal const val HOME_SEARCH_PREF = "home_search_hide"
    internal const val VIDEO_INFO_PREF = "video_info_hide"
    internal const val DANMAKU_PREF = "danmaku_button_hide"
    internal const val FULLSCREEN_WATCH_PREF = "fullscreen_watch_hide"
    internal const val AUTO_FULLSCREEN_PREF = "auto_landscape_fullscreen"
    internal const val LANDSCAPE_FLIP_PREF = "landscape_flip"
    internal const val LANDSCAPE_FLIP_DIRECTION_PREF = "landscape_flip_direction"
    internal const val LANDSCAPE_FLIP_FOLLOW_GRAVITY = -1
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
    @Volatile internal var gStartupGraceUntil = 0L
    internal var gStartupGraceOwner: java.lang.ref.WeakReference<android.app.Activity>? = null
    @Volatile internal var gAppForeground = true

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

    internal val gSeriesHideLoggedViews: MutableSet<View> =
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

    internal val WATCH_PLAYER_CLASSES = setOf(
        "com.ss.android.videoshop.mediaview.LayerHostMediaLayout",
        "com.ss.android.videoshop.mediaview.SimpleMediaView",
        "com.dragon.read.video.BaseVideoView",
        "com.dragon.read.novelvideo.SimpleVideoView"
    )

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
    internal val gAlwaysHideIdSet = mutableSetOf<Int>()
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

    @Synchronized
    internal fun initPrefs(ctx: Context) {
        refreshRuntimeContext(ctx)
        if (gPrefs == null) {
            gPrefs = ctx.getSharedPreferences("kejiyu", 0)
            ControlOpacityStore.load(gPrefs!!)
            VideoBackgroundStore.load(gPrefs!!)
            SeriesBottomFillStore.load(gPrefs!!)
            AutoCloseStore.load(gPrefs!!)
            StatusScreenPolicy.load(gPrefs!!)
            WebDavBackupStore.load(gPrefs!!)
            WebDavAutoBackup.install(ctx)

            gMasterOn = true
            OfficialIdentity.enabled = gPrefs!!.getBoolean(OfficialIdentity.PREF, true)
            StartupDestinationStore.load(gPrefs!!)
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
            MineSidebarControls.load(gPrefs!!)
            HomeMenuControls.load(gPrefs!!)
            MineCardsControls.load(gPrefs!!)
            MineBannerHide.load(gPrefs!!)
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
            DanmakuLimit.enabled = gPrefs!!.getBoolean(DanmakuLimit.PREF, true)
            gFullscreenWatchHideOn = gPrefs!!.getBoolean(FULLSCREEN_WATCH_PREF, false)
            gAutoFullscreenOn = gPrefs!!.getBoolean(AUTO_FULLSCREEN_PREF, false)
            gLandscapeFlipOn = gPrefs!!.getBoolean(LANDSCAPE_FLIP_PREF, false)
            gLandscapeFlipDirection = gPrefs!!.getInt(LANDSCAPE_FLIP_DIRECTION_PREF, LANDSCAPE_FLIP_FOLLOW_GRAVITY)
            gAutoPlayOff = gPrefs!!.getBoolean(AUTO_PLAY_OFF_PREF, false)
            gLandscapeWatchOn = gPrefs!!.getBoolean(LANDSCAPE_WATCH_PREF, false)
            gFilingWatermarkHideOn = gPrefs!!.getBoolean(FILING_WATERMARK_HIDE_PREF, false)
            gCommentSearchHideOn = gPrefs!!.getBoolean(COMMENT_SEARCH_HIDE_PREF, false)
            gRelatedSearchHideOn = gPrefs!!.getBoolean(RELATED_SEARCH_HIDE_PREF, false)
            StartupHistory.enabled = gPrefs!!.getBoolean(StartupHistory.PREF, false)
            CloudControlUnlock.enabled = gPrefs!!.getBoolean(CloudControlUnlock.PREF, false)
            ListenModeUnlock.enabled = gPrefs!!.getBoolean(ListenModeUnlock.PREF, false)
            BackgroundAudioOnly.enabled = gPrefs!!.getBoolean(BackgroundAudioOnly.PREF, false)
            LogUtil.info("后台只播音频偏好 | enabled=${BackgroundAudioOnly.enabled} | key=${BackgroundAudioOnly.PREF}")
            LiquidGlassBar.enabled = gPrefs!!.getBoolean(LiquidGlassBar.PREF, false)
            gPlayerOn = gPrefs!!.getBoolean("player_bar", false)
            gAdOn = gPrefs!!.getBoolean("ad_block", true)
            gCommentPromotionOn = gPrefs!!.getBoolean("comment_promotion_hide", false)
            gRefreshOff = gPrefs!!.getBoolean("pull_refresh", false)
            gTopZoneOn = gPrefs!!.getBoolean("top_zone", false)
            gNavBarOff = gPrefs!!.getBoolean("nav_bar_off", false)
            gProgressOff = gPrefs!!.getBoolean("progress_off", false)
            ProgressPin.enabled = gPrefs!!.getBoolean(ProgressPin.PREF, false)
            gRestoreControlsOnPause = gPrefs!!.getBoolean("restore_controls_pause", false)
            gBlockPugcOn = gPrefs!!.getBoolean(PUG_VIDEO_PREF, false)
            gBlockLiveOn = gPrefs!!.getBoolean(LIVE_FEED_PREF, false)
            gBlockMiniGameOn = gPrefs!!.getBoolean(MINI_GAME_PREF, false)
            gBlockMotionComicOn = gPrefs!!.getBoolean(MOTION_COMIC_FEED_PREF, false)
            gBlockedFeedVideoTypes = if (gPrefs!!.contains(BLOCKED_FEED_VIDEO_TYPES_PREF)) {
                FeedVideoTypePolicy.decode(gPrefs!!.getString(BLOCKED_FEED_VIDEO_TYPES_PREF, ""))
            } else {
                val migrated = if (gBlockMotionComicOn) FeedVideoTypePolicy.DEFAULT_BLOCKED else emptySet()
                gPrefs!!.edit().putString(BLOCKED_FEED_VIDEO_TYPES_PREF, FeedVideoTypePolicy.encode(migrated)).apply()
                migrated
            }
            gBlockFeedTagsOn = gPrefs!!.getBoolean(TAG_FEED_PREF, false)
            gBlockedFeedTags = FeedTagPolicy.decode(gPrefs!!.getString(BLOCKED_FEED_TAGS_PREF, ""))
            LogUtil.info("内容过滤 | blockPugc=$gBlockPugcOn | blockLive=$gBlockLiveOn | blockMiniGame=$gBlockMiniGameOn | typeFilter=$gBlockMotionComicOn | types=${gBlockedFeedVideoTypes.sorted()} | tags=$gBlockFeedTagsOn | tagCount=${gBlockedFeedTags.size}")
            gVipOn = gPrefs!!.getBoolean("vip_unlock", true)
            gVipIconOn = gPrefs!!.getBoolean("vip_icon", true)
            gMaxQualityOn = gPrefs!!.getBoolean("max_quality", false)
            gHideQualityNoticeOn = gPrefs!!.getBoolean(HIDE_QUALITY_NOTICE_PREF, false)
            gDefaultSpeedOn = gPrefs!!.getBoolean(DEFAULT_SPEED_PREF, false)
            gDefaultSpeed = normalizeDefaultSpeed(gPrefs!!.getFloat(DEFAULT_SPEED_VALUE_PREF, 1.0f))
            gManualSpeedPriority = gPrefs!!.getBoolean(MANUAL_SPEED_PRIORITY_PREF, false)
            gLongPressSpeed = normalizeLongPressSpeed(gPrefs!!.getFloat(LONG_PRESS_SPEED_PREF, 0f))
            gLongPressSpeedUntil = 0L
            gDoubleTapCommentOn = gPrefs!!.getBoolean("double_tap_comment", false)
            gDoubleTapFullscreenOn = gPrefs!!.getBoolean(DOUBLE_TAP_FULLSCREEN_PREF, false)
            gOledProtectOn = gPrefs!!.getBoolean("oled_protect", false)
            gNotificationMenuOn = gPrefs!!.getBoolean("notification_menu", false)
            gDownloadLimitUnlimitOn = gPrefs!!.getBoolean(DOWNLOAD_LIMIT_PREF, false)
            gDownloadOneDayEpisode = gPrefs!!.getInt(DOWNLOAD_LIMIT_EPISODE_PREF, DOWNLOAD_LIMIT_DEFAULT_VALUE)
            gDownloadOneDaySeries = gPrefs!!.getInt(DOWNLOAD_LIMIT_SERIES_PREF, DOWNLOAD_LIMIT_DEFAULT_VALUE)
            gDownloadTotalSeries = gPrefs!!.getInt(DOWNLOAD_LIMIT_TOTAL_PREF, DOWNLOAD_LIMIT_DEFAULT_VALUE)
            LogUtil.info("prefs dump | master=$gMasterOn control=$gControlOn tabs=$gHomeTabsOn menu=$gHomeMenuOn search=$gHomeSearchOn videoInfo=$gVideoInfoOn status=$gStatusOn player=$gPlayerOn ad=$gAdOn refresh=$gRefreshOff topZone=$gTopZoneOn blockPugc=$gBlockPugcOn autoPlayOff=$gAutoPlayOff blockAppUpdate=$gBlockAppUpdate restorePause=$gRestoreControlsOnPause solidBg=${VideoBackgroundStore.enabled}/${String.format(java.util.Locale.US, "#%06X", VideoBackgroundStore.color and 0xffffff)} navBarOff=$gNavBarOff progressOff=$gProgressOff contrast=$gStatusContrastOn seriesFill=${SeriesBottomFillStore.enabled} bannerHide=${MineBannerHide.enabled}")
        }
        AutoClose.bind(ctx)
        WebDavAutoBackup.refresh()
    }

    internal var defaultSpeedApplyTask: Runnable? = null

    internal val gVideoRenderSafetyLogged = java.util.Collections.synchronizedMap(java.util.WeakHashMap<View, Boolean>())

    internal const val SERIES_CORNER = 3
    internal const val OVERSEA_EPISODE_STRIP = 4

    internal val overseaInfoSections = setOf("main_info_container", "secondary_info_container", "short_series_info_tag_list",
        "short_series_sub_info_container", "lower_hot_comment_view")

    internal const val SHORT_SERIES_RIGHT_VIEW = "com.dragon.read.component.shortvideo.impl.rightview.ShortSeriesRightView"
    internal val rightViewRootFields = java.util.concurrent.ConcurrentHashMap<Class<*>, List<Field>>()

    internal val rightKindClassCache = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<Class<*>, RightControlKind?>(),
    )

    internal val gRightViewFields = java.util.concurrent.ConcurrentHashMap<Class<*>, List<Field>>()

    internal val gNativePagerLayouts = java.util.Collections.synchronizedMap(java.util.WeakHashMap<View, Pair<Int, Int>>())

    internal data class HomeReserve(val native: Int, val pager: Int, val inset: Int, val gap: Int)
    internal val homeTabReserves = java.util.WeakHashMap<View, HomeReserve?>()
    internal data class HomeControlInset(var owner: java.lang.ref.WeakReference<View>, var base: Int, var applied: Int = 0,
        var guideBase: Int? = null, var guideApplied: Int? = null, var slotBase: Int? = null, var slotApplied: Int? = null)
    internal val homeControlInsets = java.util.WeakHashMap<View, HomeControlInset>()
    internal val homeControlDetach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) { forgetHomeControl(v) }
    }

    internal val cnGapLayout = View.OnLayoutChangeListener { layer, _, _, _, _, _, _, _, _ ->
        val state = homeControlInsets[layer] ?: return@OnLayoutChangeListener
        val pager = state.owner.get() ?: return@OnLayoutChangeListener
        syncHomeTabReserve(pager)
        if (layer is ViewGroup) applyCnHomeGap(layer, state, homeTabReserves[pager]?.gap ?: 0)
    }

    internal val homePagerDetach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) {
            applyHomeTabReserve(v, false, null)
            homeTabReserves.remove(v)
            v.removeOnAttachStateChangeListener(this)
        }
    }

    internal val mainBottomNavLabels = setOf("首页", "剧场", "商城", "赚钱", "我的")

    internal val CN_EPISODE_TITLE_REGEX = Regex("""第\d+集""")

    internal val rightBindingRecovery = RightBindingRecovery()

    internal fun pauseRestoreActive(): Boolean = gRestoreControlsOnPause && gVideoPaused && gAppForeground
    internal val nativeContentLoad = NativeContentLoadScope()
    internal val rightBindingKinds = java.util.concurrent.ConcurrentHashMap<Class<*>, RightControlKind>()

    internal val gUiHiddenTargets = java.util.Collections.synchronizedMap(java.util.WeakHashMap<View, Int>())

    @Volatile internal var gLastPauseChainLogAt = 0L

    internal var cnQualityPanelOwner: java.lang.ref.WeakReference<Activity>? = null

    @Volatile internal var gPauseRestoreStamp = 0L

    internal val holderPlayers = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Any, java.lang.ref.WeakReference<Any>>())

    internal var gPlaybackControlTouchOwner: java.lang.ref.WeakReference<Activity>? = null
    internal val gPlaybackControlTouches = LinkedHashMap<Long, Boolean>()

    internal val playbackMethods = java.util.concurrent.ConcurrentHashMap<Class<*>, MutableMap<String, java.lang.reflect.Method?>>()

    internal val pauseRecovery = PlaybackRecoveryState()
    internal var videoStateRefresh: Runnable? = null
    internal var videoStateFallback: Boolean? = null
    internal var videoStateFallbackHolder: java.lang.ref.WeakReference<Any>? = null
    internal var pauseUiRetry: Runnable? = null

    @Volatile internal var gNativeSpeedHold = false
    internal var nativeSpeedHoldUntil = 0L
    internal var nativeSpeedRelease: Runnable? = null
    internal val speedUiRecovery = SpeedUiRecovery<View>()

    internal val gUiProgressTargets = java.util.Collections.synchronizedMap(java.util.WeakHashMap<View, Boolean>())

    internal val gUiPendingRoots = UiRefreshQueue<View> { view, root -> isDescendantOf(view, root) }
    internal val gUiVideoRoots = java.util.WeakHashMap<View, Boolean>()
    internal var gUiResourcesReady = false
    internal val gUiDrawGuards = java.util.WeakHashMap<View, Runnable>()
    internal val gUiApplying = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }
    internal var gUiFullRefresh = false
    internal var gUiScheduled = false
    internal var gUiActive = false
    internal var gUiFrameRoot: java.lang.ref.WeakReference<View>? = null
    internal var gUiOwner: java.lang.ref.WeakReference<Activity>? = null
    internal var gUiFocusObserver: android.view.ViewTreeObserver? = null
    internal var gUiFocusListener: android.view.ViewTreeObserver.OnWindowFocusChangeListener? = null
    internal val gVideoScrolling = java.util.WeakHashMap<View, Boolean>()
    internal var gVideoTransitionUntil = 0L
    internal var gPauseCandidate: Runnable? = null
    internal var gPauseRevision = 0L
    internal val gUiFrameTask = Runnable { drainUiRefresh() }
    @Volatile internal var gStartupTreeDirty = false
    @Volatile internal var gStartupDrawUntil = 0L
    internal var gStartupDrawHost: java.lang.ref.WeakReference<View>? = null
    internal var gStartupDrawListener: android.view.ViewTreeObserver.OnPreDrawListener? = null

    @Volatile internal var gMasterRestorePending = false
    internal var gMasterRestoreApplying = false
    internal var gMasterSwitchRevision = 0L

    internal val nativeSettingsOwners = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Activity, Boolean>())

    internal val SETTINGS_ITEM_FIELDS = listOf("e", "f", "i", "k", "n")
    internal val SETTINGS_CALLBACK_METHODS = listOf("b", "a")

    fun showUpdateDialogIfAvailable() {
        val a = gCurrentActivity ?: return
        if (a.isFinishing) return
        mainHandler.post { UpdateChecker.showUpdateDialogIfNeeded(a) }
    }

    fun installBusinessHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
        DexBootstrap.start(module, classLoader, pkg)
    }

    fun installDemoHooks(module: MainHook, classLoader: ClassLoader) {
        LogUtil.info("demo")
        try { val c = Class.forName("xyz.kejiyu.hongguo.MainActivity", false, classLoader); module.hook(c.getMethod("onCreate", android.os.Bundle::class.java)).setPriority(XposedInterface.PRIORITY_DEFAULT).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).setId("dm").intercept(Hooker { chain -> chain.proceed() }); LogUtil.info("demo ok") } catch (e: Exception) { LogUtil.error("demo", e) }
    }
}
