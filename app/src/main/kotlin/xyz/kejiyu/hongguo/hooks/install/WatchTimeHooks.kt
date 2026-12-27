package xyz.kejiyu.hongguo.hooks

import android.content.res.Configuration
import android.os.SystemClock
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

private const val SHORT_VIDEO_CLASS = "com.dragon.read.component.shortvideo.impl.NsShortVideoImpl"
private const val WATCH_TICK_MILLIS = 1_000L

private var watchTicker: Runnable? = null

private fun Hooks.isLandscapeNow(): Boolean {
    return try {
        val act = gCurrentActivity ?: return false
        act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            isFullscreenPlaybackActivity(act, landscapeOnly = true)
    } catch (_: Throwable) {
        false
    }
}

/**
 * 横屏观看时每秒钟采样一次。只靠 `stopCurrentJumpVideoCounting()` 的话，宿主在横屏
 * 播放过程中不会回调，时长要等退出播放页才一次性补上；这里让累计值实时跟上。
 */
private fun Hooks.installWatchTimeTicker() {
    if (watchTicker != null) return
    val ticker = object : Runnable {
        override fun run() {
            try {
                val playing = gMasterOn && gLandscapeWatchOn && gUiActive && gAppForeground &&
                    !gVideoPaused && isLandscapeNow() && currentShortVideoHolder() != null
                WatchTime.sample(SystemClock.elapsedRealtime(), playing)
            } catch (_: Throwable) {
                // 任何一次采样失败都不能让主线程 ticker 停掉。
            }
            mainHandler.postDelayed(this, WATCH_TICK_MILLIS)
        }
    }
    watchTicker = ticker
    mainHandler.postDelayed(ticker, WATCH_TICK_MILLIS)
}

/**
 * 横屏记时：宿主在横屏时调用 `stopCurrentJumpVideoCounting()` 冻结计时会话，
 * `tryGetJumpVideoRetainTime(vid)` 返回已看时长。这里在返回时补上横屏期间实际流逝的时间。
 */
internal fun Hooks.installLandscapeWatchHooks(module: MainHook, classLoader: ClassLoader) {
    val shortVideoClass = try {
        Class.forName(SHORT_VIDEO_CLASS, false, classLoader)
    } catch (e: Throwable) {
        LogUtil.warn("横屏记时：$SHORT_VIDEO_CLASS 未找到: ${e.javaClass.simpleName}")
        return
    }

    shortVideoClass.declaredMethods.firstOrNull {
        it.name == "stopCurrentJumpVideoCounting" && it.parameterCount == 0
    }?.let { method ->
        try {
            module.hook(method).setId("landscapeWatchStop")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    try {
                        if (gMasterOn && gLandscapeWatchOn) {
                            WatchTime.sample(SystemClock.elapsedRealtime(), isLandscapeNow())
                        }
                    } catch (_: Throwable) {
                    }
                    chain.proceed()
                })
            LogUtil.info("  ✓ 横屏记时 stopCurrentJumpVideoCounting")
        } catch (e: Throwable) {
            LogUtil.warn("  横屏记时 stopCurrentJumpVideoCounting 未就绪: ${e.javaClass.simpleName}: ${e.message}")
        }
    } ?: LogUtil.warn("横屏记时：缺少 stopCurrentJumpVideoCounting()")

    shortVideoClass.declaredMethods.firstOrNull {
        it.name == "tryGetJumpVideoRetainTime" && it.parameterCount == 1
    }?.let { method ->
        try {
            module.hook(method).setId("landscapeWatchRetain")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    val original = chain.proceed()
                    if (!gMasterOn || !gLandscapeWatchOn) return@Hooker original
                    try {
                        WatchTime.sample(SystemClock.elapsedRealtime(), isLandscapeNow())
                        val retain = (original as? Number)?.toLong()
                        val augmented = WatchTime.augment(retain)
                        if (augmented != null && augmented != retain) {
                            LogUtil.incr("landscapeAugment")
                            augmented
                        } else {
                            original
                        }
                    } catch (_: Throwable) {
                        original
                    }
                })
            LogUtil.info("  ✓ 横屏记时 tryGetJumpVideoRetainTime")
        } catch (e: Throwable) {
            LogUtil.warn("  横屏记时 tryGetJumpVideoRetainTime 未就绪: ${e.javaClass.simpleName}: ${e.message}")
        }
    } ?: LogUtil.warn("横屏记时：缺少 tryGetJumpVideoRetainTime(String)")
}

internal fun Hooks.installWatchTimeHooks(module: MainHook, classLoader: ClassLoader) {
    installWatchTimeTicker()
    installLandscapeWatchHooks(module, classLoader)
}
