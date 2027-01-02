package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.refreshRuntimeContext(ctx: Context) {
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

internal fun Hooks.scheduleStartupUiApply(activity: Activity) {
    if (activity.packageName != gPkg || activity.isFinishing || activity.isDestroyed) return
    initPrefs(activity.applicationContext)
    if (gCurrentActivity !== activity) stopPeriodicScan()
    gCurrentActivity = activity
    StatusScreenRules.changed()
    AutoClose.bind(activity)
    startPeriodicScan()
    refreshVideoPauseState("lifecycle-ready")
    requestUiRefresh()
    armStartupDrawGuard(activity.window.decorView, 4000L)
    if (isCnLegacy63599()) {
        for (delay in longArrayOf(250L, 700L, 1500L, 3000L, 6000L)) {
            mainHandler.postDelayed({
                if (gCurrentActivity === activity && !activity.isFinishing && !activity.isDestroyed && gMasterOn) requestUiRefresh()
            }, delay)
        }
    }
    if (isCnPlayerLayout() && gMasterOn && gPlayerOn) guardUiFirstDraw(activity.window.decorView)
}

internal fun Hooks.saveBlockedFeedTags(tags: Collection<String>) {
    gBlockedFeedTags = FeedTagPolicy.distinctTags(tags)
    gPrefs?.edit()?.putString(BLOCKED_FEED_TAGS_PREF, FeedTagPolicy.encode(gBlockedFeedTags))?.apply()
}

internal fun Hooks.saveBlockedFeedVideoTypes(types: Collection<String>) {
    gBlockedFeedVideoTypes = FeedVideoTypePolicy.normalizeBlocked(types)
    gPrefs?.edit()?.putString(BLOCKED_FEED_VIDEO_TYPES_PREF, FeedVideoTypePolicy.encode(gBlockedFeedVideoTypes))?.apply()
}

internal fun Hooks.savePref(key: String, value: Boolean) {
    val editor = gPrefs?.edit()?.putBoolean(key, value) ?: return
    if (key == MANUAL_SPEED_PRIORITY_PREF || key == DEFAULT_SPEED_PREF || key == "master_on") resetManualSpeed()

    if (key == DOWNLOAD_LIMIT_PREF || key == DEFAULT_SPEED_PREF || key == "master_on" ||
        key == BackgroundAudioOnly.PREF) editor.commit()
    else editor.apply()
}
