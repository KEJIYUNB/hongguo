package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Rect
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.isRightControlTouch(event: MotionEvent): Boolean {
    val activity = gCurrentActivity ?: return false
    val rect = Rect()
    val offset = IntArray(2)
    activity.window.decorView.rootView.getLocationOnScreen(offset)
    fun hit(view: View): Boolean {
        if (view.width <= 0 || view.height <= 0 || !view.isShown || !isInsideCurrentActivityDecor(view)) return false
        if (!view.getGlobalVisibleRect(rect)) return false
        rect.offset(offset[0], offset[1])
        return rect.contains(event.rawX.toInt(), event.rawY.toInt())
    }
    val controls = synchronized(gKnownRightControlViews) { gKnownRightControlViews.keys.toList() }
    if (controls.any { it.alpha > 0f && hit(it) }) return true
    fun hitRightAction(view: View, root: View): Boolean {
        var child = view
        while (child !== root) {
            if ((child.isClickable || child.hasOnClickListeners()) && hit(child)) return true
            child = child.parent as? View ?: break
        }
        return false
    }
    fun walk(view: View, rightRoot: View?, depth: Int): Boolean {
        if (depth > 32 || !view.isShown || view.alpha <= 0f) return false
        val root = rightRoot ?: view.takeIf(::isRightContainer)
        val hitView = hit(view)
        if (root != null && rightKindForView(view) != null && (hitView || hitRightAction(view, root))) return true
        if (!hitView) return false
        if (isSeriesCornerSlot(view)) return true
        if (view is ViewGroup) {
            for (index in view.childCount - 1 downTo 0) {
                if (walk(view.getChildAt(index), root, depth + 1)) return true
            }
        }
        return root != null && view !== root && view !is ViewGroup && (view.isClickable || view.hasOnClickListeners())
    }
    return walk(activity.window.decorView, null, 0)
}

internal fun Hooks.playbackControlGuardEnabled(): Boolean = gMasterOn &&
    (gControlOn || gPlayerOn || gVideoInfoOn || anyRightControlEnabled() || gDoubleTapCommentOn || gRestoreControlsOnPause)

internal fun Hooks.recordPlaybackControlTouch(activity: Activity, event: MotionEvent) {
    if (!playbackControlGuardEnabled() || event.actionMasked != MotionEvent.ACTION_DOWN) return
    if (gPlaybackControlTouchOwner?.get() !== activity) {
        gPlaybackControlTouchOwner = java.lang.ref.WeakReference(activity)
        gPlaybackControlTouches.clear()
    }
    if (event.downTime in gPlaybackControlTouches) return
    val rightControl = isRightControlTouch(event)
    gPlaybackControlTouches[event.downTime] = rightControl
    while (gPlaybackControlTouches.size > 12) gPlaybackControlTouches.remove(gPlaybackControlTouches.keys.first())
    if (rightControl) LogUtil.incr("playbackControlTouchTracked")
}

internal fun Hooks.isPlaybackControlGesture(event: MotionEvent): Boolean {
    if (!playbackControlGuardEnabled() || Looper.myLooper() != Looper.getMainLooper()) return false
    val activity = gCurrentActivity ?: return false
    if (event.actionMasked == MotionEvent.ACTION_DOWN) recordPlaybackControlTouch(activity, event)
    return gPlaybackControlTouchOwner?.get() === activity && gPlaybackControlTouches[event.downTime] == true
}

internal fun Hooks.isCommentDialogCloseGraceActive(): Boolean {
    val closedAt = gCommentDialogClosedAt
    return closedAt > 0L && android.os.SystemClock.uptimeMillis() - closedAt in 0L..1200L
}

internal fun Hooks.doubleTapCommentEnabledForCurrentPage(): Boolean =
    !PlayerLayoutEditor.blocksPlaybackGestures() && gMasterOn && gDoubleTapCommentOn &&
    (!FullscreenComment.isFullscreenActivity(gCurrentActivity) || gDoubleTapFullscreenOn && FullscreenComment.available())

internal fun Hooks.suppressConfirmedDoubleTapLike(): Boolean =
    doubleTapCommentEnabledForCurrentPage() &&
        ((!gRightControlGesture && android.os.SystemClock.uptimeMillis() < gSuppressDoubleTapLikeUntil) ||
            isCommentDialogCloseGraceActive())

internal fun Hooks.isResidualDoubleTapSingleTapPause(): Boolean {
    if (!doubleTapCommentEnabledForCurrentPage()) return false
    if (android.os.SystemClock.uptimeMillis() >= gResidualTapPauseMuteUntil) return false
    return runCatching {
        Throwable().stackTrace.any { it.methodName == "onSingleTapConfirmed" }
    }.getOrDefault(false)
}

internal fun Hooks.openCurrentCommentFromDoubleTap(): Boolean {
    if (!doubleTapCommentEnabledForCurrentPage() || gRightControlGesture) return false
    if (FullscreenComment.isFullscreenActivity(gCurrentActivity)) return FullscreenComment.open()
    refreshCommentDialogState()
    if (gCommentDialogShowing) return false
    val activity = gCurrentActivity ?: return false
    val holder = currentCommentHolder() ?: return false
    val holderRoot = shortVideoHolderRoot(holder) ?: return false
    val identity = commentVideoIdentity(holder) ?: return false
    if (gVideoScrolling.keys.any { it.isAttachedToWindow }) return false
    fun current(): Boolean = !PlayerLayoutEditor.blocksPlaybackGestures() &&
        activity === gCurrentActivity && gMasterOn && gDoubleTapCommentOn &&
        currentCommentHolder() === holder && commentVideoIdentity(holder)?.let { identity.matches(it) } == true &&
        !gVideoScrolling.keys.any { it.isAttachedToWindow }
    val now = android.os.SystemClock.uptimeMillis()
    if (gLastDoubleTapCommentAt > 0L && now - gLastDoubleTapCommentAt <= 350L &&
        gCommentDialogClosedAt < gLastDoubleTapCommentAt
    ) return true
    if (!gCommentOpenInFlight.compareAndSet(false, true)) return true
    fun accepted(target: String): Boolean {
        gLastDoubleTapCommentAt = now
        gSuppressDoubleTapLikeUntil = maxOf(gSuppressDoubleTapLikeUntil, now + 1500L)
        gCommentLayoutFreezeUntil = maxOf(gCommentLayoutFreezeUntil, now + 1200L)
        gResidualTapPauseMuteUntil = maxOf(gResidualTapPauseMuteUntil, now + 1600L)
        LogUtil.incr("doubleTapCommentRequestAccepted")
        LogUtil.info("双击评论请求已提交 | target=$target | event=show_comment_dialog")
        mainHandler.postDelayed({
            if (!gCommentDialogShowing && gLastDoubleTapCommentAt == now && gCommentDialogClosedAt < now) {
                LogUtil.warn("评论请求后未观察到弹层显示，需检查目标视频是否支持评论")
            }
        }, 1500L)
        return true
    }
    try {
        findAgencyInObjectGraph(holder, gNames.rightViewAgency)?.let { rememberRightViewAgency(it) }
        val agencies = rightViewAgencySnapshot().filter { commentAgencyMatches(it, holderRoot, identity) }
        if ((agencies.size != 1 || !current()) && agencies.isEmpty() && current()) {
            if (performNativeCommentControlClick(holderRoot, ::current)) {
                return accepted("current-page-control|vid=${identity.vid}")
            }
        }
        if (agencies.size != 1 || !current()) {
            LogUtil.warn("双击评论目标未就绪，拒绝使用其他视频入口 | holder=${holder.javaClass.name} | vid=${identity.vid} | matches=${agencies.size}")
            return false
        }
        val agency = agencies.single()
        fun targetCurrent(): Boolean = current() && commentAgencyMatches(agency, holderRoot, identity)
        if (!targetCurrent()) return false
        try {
            if (invokeShowCommentDialog(agency, gNames.rightViewAgencyEventMethod, "show_comment_dialog")) {
                return accepted("${agency.javaClass.name}.${gNames.rightViewAgencyEventMethod}|vid=${identity.vid}|series=${identity.seriesId}")
            }
        } catch (error: Throwable) {
            LogUtil.error("双击评论当前视频入口执行失败 | vid=${identity.vid}", error)
            return false
        }
        val root = rightViewAgencyRoot(agency) ?: return false
        if (performNativeCommentControlClick(root, ::targetCurrent)) return accepted("current-page-control|vid=${identity.vid}")
        LogUtil.warn("双击评论无当前视频入口 | holder=${holder.javaClass.name} | vid=${identity.vid}")
        return false
    } finally {
        gCommentOpenInFlight.set(false)
    }
}

internal fun Hooks.registerShortSeriesFragment(fragment: Any?) {
    if (fragment == null) return
    synchronized(gShortSeriesFragments) {
        gShortSeriesFragments.removeAll { it.get() == null }
        val old = gShortSeriesFragments.firstOrNull { it.get() === fragment }
        if (old != null) gShortSeriesFragments.remove(old)
        gShortSeriesFragments.add(java.lang.ref.WeakReference(fragment))
    }
}
