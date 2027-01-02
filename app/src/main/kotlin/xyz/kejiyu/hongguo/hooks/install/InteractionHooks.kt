package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Looper
import android.view.MotionEvent
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal fun Hooks.installInteractionHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
    fun ham(clazz: Class<*>, methodName: String, hookId: String, block: (XposedInterface.Chain) -> Any?) {
        clazz.declaredMethods.filter { it.name == methodName }.forEachIndexed { i, m ->
            try {
                module.hook(m).setId("${hookId}_$i").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> block(chain) })
            } catch (_: Exception) {}
        }
    }
    fun hac(clazz: Class<*>, hookId: String, block: (XposedInterface.Chain) -> Any?) {
        clazz.declaredConstructors.forEachIndexed { i, c ->
            try {
                module.hook(c).setId("${hookId}_$i").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> block(chain) })
            } catch (_: Exception) {}
        }
    }

    try {
        val dialogClass = Class.forName("android.app.Dialog", false, classLoader)
        ham(dialogClass, "dismiss", "commentUiDialogDismiss") { chain ->
            val cls = try { chain.thisObject.javaClass.name } catch (_: Throwable) { "" }
            val result = chain.proceed()
            if (gCommentDialogShowing && (gActiveCommentDialog?.get() === chain.thisObject ||
                    cls.contains("community.impl") || cls.contains("VideoComment") || cls.contains("Comment"))) {
                gActiveCommentDialog = null
                markCommentDialogActive(false)
            }
            result
        }
        LogUtil.info("  ✓ 评论弹层 dismiss 监听")
    } catch (e: Throwable) {
        LogUtil.warn("  评论弹层 dismiss 监听失败: $e")
    }

    try {
        val helperClass = Class.forName("com.dragon.read.component.shortvideo.impl.rightview.comment.CommentDialogHelper", false, classLoader)
        ham(helperClass, "onShowCommentDialog", "commentDialogShow") { chain ->
            val result = chain.proceed()
            syncCommentDialogState(chain.thisObject)
            result
        }
        ham(helperClass, "onDialogShow", "commentDialogActuallyShown") { chain ->
            val result = chain.proceed()
            syncCommentDialogState(chain.thisObject)
            val helper = java.lang.ref.WeakReference(chain.thisObject)
            mainHandler.post { helper.get()?.let { syncCommentDialogState(it) } }
            result
        }
        ham(helperClass, "doShowCommentDialog", "commentDialogDisplayFinished") { chain ->
            val result = chain.proceed()
            syncCommentDialogState(chain.thisObject)
            result
        }
        ham(helperClass, "hideCommentDialog", "commentDialogHide") { chain ->
            val result = chain.proceed()
            syncCommentDialogState(chain.thisObject)
            val helper = java.lang.ref.WeakReference(chain.thisObject)
            mainHandler.postDelayed({ helper.get()?.let { syncCommentDialogState(it) } }, 80L)
            result
        }
        ham(helperClass, "releaseCurDialog", "commentDialogRelease") { chain ->
            val result = chain.proceed()
            val active = gActiveCommentDialog?.get()
            if (gCommentDialogShowing && active?.isShowing != true) {
                gActiveCommentDialog = null
                markCommentDialogActive(false)
            }
            result
        }
        LogUtil.info("  ✓ 评论弹层布局冻结 CommentDialogHelper")
    } catch (e: Throwable) {
        LogUtil.warn("  评论弹层布局冻结 Hook 失败: $e")
    }

    try {
        val holderBase = Class.forName(gNames.holderBaseS1, false, classLoader)
        ham(holderBase, gNames.shortMultiSpeedMethod, "blockHolderEnterMultipleSpeed") { chain ->
            if (gMasterOn && gDoubleTapCommentOn) {
                val now = android.os.SystemClock.uptimeMillis()
                if (gCommentDialogShowing || now - gLastDoubleTapCommentAt <= 1200L) {
                    LogUtil.incr("doubleTapHolderEnterMultipleSpeedBlocked")
                    LogUtil.info("拦截联播倍速 ${gNames.holderBaseS1}.${gNames.shortMultiSpeedMethod}")
                    return@ham null
                }
            }
            chain.proceed()
        }
        LogUtil.info("  ✓ 联播倍速 ${gNames.holderBaseS1}.${gNames.shortMultiSpeedMethod}")
    } catch (e: Throwable) {
        LogUtil.warn("  联播倍速 ${gNames.holderBaseS1}.${gNames.shortMultiSpeedMethod} Hook 失败: $e")
    }

    try {
        val agencyClass = Class.forName(gNames.rightViewAgency, false, classLoader)
        hac(agencyClass, "rightViewAgencyCtor") { chain ->
            val result = chain.proceed()
            registerRightViewAgency(chain.thisObject)
            result
        }

        ham(agencyClass, gNames.rightViewAgencyEventMethod, "rightViewAgencyEvent") { chain ->
            val result = chain.proceed()
            registerRightViewAgency(chain.thisObject)
            result
        }
        LogUtil.info("  ✓ 评论区 Agency ${gNames.rightViewAgency}.${gNames.rightViewAgencyEventMethod}")
    } catch (e: Throwable) {
        LogUtil.warn("  评论区 Agency Hook 失败: $e")
    }

    try {
        val rightViewClass = Class.forName(SHORT_SERIES_RIGHT_VIEW, false, classLoader)
        hac(rightViewClass, "rightViewCtor") { chain ->
            val result = chain.proceed()
            val root = nativeRightViewRoot(chain.thisObject)
            if (root != null) gKnownRightRoots[root] = true
            enqueueUiRoot(root)
            result
        }
        ham(rightViewClass, "onAttachedToWindow", "rightViewAttached") { chain ->
            val result = chain.proceed()
            enqueueUiRoot(nativeRightViewRoot(chain.thisObject))
            result
        }
        LogUtil.info("  ✓ 右侧互动视图追踪")
    } catch (e: Throwable) {
        LogUtil.warn("  右侧互动视图追踪 Hook 失败: $e")
    }

    val doubleTapHookCount = intArrayOf(0)
    val doubleTapHookedMethods = mutableSetOf<String>()
    val relayGestureType = ProfileInspector.load(if (pkg == TargetNames.CN_PACKAGE) "zc5.h" else "i25.h", classLoader)
        ?.takeIf { type -> type.declaredConstructors.any { ctor ->
            ctor.parameterTypes.singleOrNull()?.name == "com.dragon.read.component.shortvideo.impl.shortserieslayer.speed.VideoGestureDetectLayout"
        } && android.view.GestureDetector.SimpleOnGestureListener::class.java.isAssignableFrom(type) }
    val controlGestureTypes = runCatching {
        val adapter = Class.forName(gNames.speedController, false, classLoader)
        val listeners = ProfileInspector.fields(adapter).map { it.type }.filter { type ->
            android.view.GestureDetector.SimpleOnGestureListener::class.java.isAssignableFrom(type) &&
                type.declaredMethods.any { it.name == "onDoubleTap" } &&
                type.declaredMethods.any { it.name == "onSingleTapConfirmed" }
        }
        (listeners + gNames.doubleTapHandlers.mapNotNull { ProfileInspector.load(it, classLoader) }).distinct()
    }.onFailure { LogUtil.warn("按钮视频手势隔离定位失败: $it") }.getOrDefault(emptyList()) + listOfNotNull(relayGestureType)
    for ((typeIndex, type) in controlGestureTypes.withIndex()) {
        for ((methodIndex, method) in ProfileInspector.allMethods(type).filter {
            it.declaringClass.name.startsWith("android.").not() &&
                it.name in setOf("onSingleTapConfirmed", "onDoubleTap", "onLongPress") &&
                it.parameterTypes.contentEquals(arrayOf(MotionEvent::class.java)) &&
                it.returnType in setOf(Void.TYPE, Boolean::class.javaPrimitiveType)
        }.withIndex()) runCatching {
            module.hook(method).setId("playbackControlGesture_${typeIndex}_$methodIndex")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
                    val event = chain.getArg(0) as? MotionEvent
                    if (event != null && isPlaybackControlGesture(event)) {
                        LogUtil.incr("playbackControlCallbackBlocked")
                        if (method.returnType == Void.TYPE) null else true
                    } else {
                        if (method.name == "onLongPress" && gMasterOn) onNativeSpeedSource("LONG_PRESS", before = true)
                        chain.proceed()
                    }
                })
        }.onFailure { LogUtil.warn("按钮视频手势隔离未安装 | ${type.name}.${method.name}: $it") }
    }
    if (controlGestureTypes.isNotEmpty()) LogUtil.info("按钮视频手势隔离已安装 | listeners=${controlGestureTypes.joinToString { it.name }}")

    if (pkg == TargetNames.OVERSEA_PACKAGE) {
        try {
            val agencyClass = Class.forName(gNames.rightViewAgency, false, classLoader)
            agencyClass.declaredMethods.filter {
                it.parameterCount == 0 && it.returnType == Void.TYPE && !java.lang.reflect.Modifier.isStatic(it.modifiers)
            }.forEachIndexed { index, method ->
                module.hook(method).setId("overseaDoubleTapDiggFinal_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!suppressConfirmedDoubleTapLike()) return@Hooker chain.proceed()
                        LogUtil.incr("doubleTapLikeBlocked")
                        null
                    })
                LogUtil.info("  ✓ 国际版双击最终点赞 ${gNames.rightViewAgency}")
            }
        } catch (e: Throwable) {
            LogUtil.warn("  国际版双击最终点赞 Hook 失败: $e")
        }
    }

    var fullTapTarget: FullscreenComment.Target? = null

    fun installDoubleTapHandler(handlerName: String): Boolean {
        return try {
            val doubleTapClass = Class.forName(handlerName, false, classLoader)
            val methods = buildList {
                var owner: Class<*>? = doubleTapClass
                while (owner != null && owner != Any::class.java && !owner.name.startsWith("android.")) {
                    addAll(owner.declaredMethods.filter {
                        it.name == "onDoubleTap" && it.parameterTypes.contentEquals(arrayOf(MotionEvent::class.java)) &&
                            it.returnType == Boolean::class.javaPrimitiveType
                    })
                    owner = owner.superclass
                }
            }.distinctBy { it.declaringClass.name + "#" + it.name + it.parameterTypes.joinToString(",") { type -> type.name } }
            if (methods.isEmpty()) {
                LogUtil.warn("  双击处理器 $handlerName 未找到 onDoubleTap 方法 | declared=${doubleTapClass.declaredMethods.count { it.name == "onDoubleTap" }} | superclass=${doubleTapClass.superclass?.name}")
            }
            for (method in methods) {
                val key = method.declaringClass.name + "#" + method.name + method.parameterTypes.joinToString(",") { it.name }
                val firstInstall = synchronized(doubleTapHookedMethods) {
                    doubleTapHookedMethods.add(key)
                }
                if (!firstInstall) continue
                module.hook(method).setId("doubleTapComment_${method.declaringClass.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!doubleTapCommentEnabledForCurrentPage() || !doubleTapClass.isInstance(chain.thisObject)) return@Hooker chain.proceed()
                        refreshCommentDialogState()
                        val event = chain.getArg(0) as? MotionEvent ?: return@Hooker chain.proceed()
                        if (gRightControlGesture || isRightControlTouch(event) ||
                            gCommentDialogShowing && !isCommentDialogCloseGraceActive()
                        ) return@Hooker chain.proceed()
                        if (FullscreenComment.isFullscreenActivity(gCurrentActivity) && FullscreenComment.nativeGestureBlocked())
                            return@Hooker chain.proceed()
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - gLastDoubleTapCommentAt <= 350L) {
                            LogUtil.incr("doubleTapDuplicateConsumed")
                            LogUtil.incr("doubleTapLikeBlocked")
                            return@Hooker true
                        }
                        if (FullscreenComment.isFullscreenActivity(gCurrentActivity)) {
                            if (!FullscreenComment.isCurrent(fullTapTarget)) return@Hooker true
                        }
                        val opened = openCurrentCommentFromDoubleTap()
                        LogUtil.incr(if (opened) "doubleTapOpenCommentOK" else "doubleTapOpenCommentNoAgency")
                        LogUtil.info("双击评论回调命中 | class=${method.declaringClass.name} | opened=$opened")
                        if (opened) {
                            gSuppressDoubleTapLikeUntil = maxOf(gSuppressDoubleTapLikeUntil, now + 1500L)
                            LogUtil.incr("doubleTapLikeBlocked")
                            true
                        } else {
                            LogUtil.incr("doubleTapLikeBlocked")
                            true
                        }
                    })
                doubleTapHookCount[0]++
                LogUtil.info("  ✓ 双击评论 ${method.declaringClass.name}.onDoubleTap")
            }
            val longPressMethods = buildList {
                var owner: Class<*>? = doubleTapClass
                while (owner != null && owner != Any::class.java && !owner.name.startsWith("android.")) {
                    addAll(owner.declaredMethods.filter {
                        it.name == "onLongPress" && it.parameterCount == 1
                    })
                    owner = owner.superclass
                }
            }.distinctBy { it.declaringClass.name + "#" + it.name + it.parameterTypes.joinToString(",") { type -> type.name } }
            for (method in longPressMethods) {
                val key = method.declaringClass.name + "#" + method.name + method.parameterTypes.joinToString(",") { it.name }
                val firstInstall = synchronized(doubleTapHookedMethods) {
                    doubleTapHookedMethods.add(key)
                }
                if (!firstInstall) continue
                module.hook(method).setId("doubleTapCommentLongPress_${method.declaringClass.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!doubleTapCommentEnabledForCurrentPage() || gRightControlGesture || !doubleTapClass.isInstance(chain.thisObject)) return@Hooker chain.proceed()
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - gLastDoubleTapCommentAt <= 800L) {
                            LogUtil.incr("doubleTapLongPressBlocked")
                            LogUtil.info("拦截长按倍速 | class=${method.declaringClass.name}")
                            return@Hooker null
                        }
                        chain.proceed()
                    })
                LogUtil.info("  ✓ 双击后拦截长按倍速 ${method.declaringClass.name}.onLongPress")
            }
            val singleTapMethods = buildList {
                var owner: Class<*>? = doubleTapClass
                while (owner != null && owner != Any::class.java && !owner.name.startsWith("android.")) {
                    addAll(owner.declaredMethods.filter {
                        it.name == "onSingleTapConfirmed" &&
                            it.parameterTypes.contentEquals(arrayOf(MotionEvent::class.java)) &&
                            it.returnType == Boolean::class.javaPrimitiveType
                    })
                    owner = owner.superclass
                }
            }.distinctBy { it.declaringClass.name + "#" + it.name + it.parameterTypes.joinToString(",") { type -> type.name } }
            for (method in singleTapMethods) {
                val key = method.declaringClass.name + "#" + method.name + method.parameterTypes.joinToString(",") { type -> type.name }
                val firstInstall = synchronized(doubleTapHookedMethods) {
                    doubleTapHookedMethods.add(key)
                }
                if (!firstInstall) continue
                module.hook(method).setId("doubleTapSingleTapBlock_${method.declaringClass.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!doubleTapCommentEnabledForCurrentPage() || !doubleTapClass.isInstance(chain.thisObject)) return@Hooker chain.proceed()
                        if (gLastDoubleTapCommentAt > 0L &&
                            android.os.SystemClock.uptimeMillis() - gLastDoubleTapCommentAt <= 800L
                        ) {
                            LogUtil.incr("singleTapBlockedAfterDoubleTap")
                            LogUtil.info("拦截双击退化的单击 | class=${method.declaringClass.name}")
                            return@Hooker true
                        }
                        chain.proceed()
                    })
                LogUtil.info("  ✓ 拦截双击退化的单击 ${method.declaringClass.name}.onSingleTapConfirmed")
            }
            methods.isNotEmpty()
        } catch (e: Throwable) {
            LogUtil.warn("  双击处理器 $handlerName Hook 失败: $e")
            false
        }
    }

    val doubleTapHandlers = (gNames.doubleTapHandlers + gNames.doubleTapLikeView)
        .filter { it.isNotBlank() }
        .distinct()
    for (handlerName in doubleTapHandlers) installDoubleTapHandler(handlerName)

    if (pkg == TargetNames.CN_PACKAGE && gNames.holderBaseS1.isNotBlank()) {
        try {
            val holderBaseClass = Class.forName(gNames.holderBaseS1, false, classLoader)
            val holderDoubleTapMethods = holderBaseClass.declaredMethods.filter {
                it.name == "E4" && it.parameterTypes.contentEquals(arrayOf(MotionEvent::class.java)) &&
                    it.returnType == Void.TYPE
            }
            for (method in holderDoubleTapMethods) {
                val key = method.declaringClass.name + "#" + method.name + method.parameterTypes.joinToString(",") { it.name }
                val firstInstall = synchronized(doubleTapHookedMethods) {
                    doubleTapHookedMethods.add(key)
                }
                if (!firstInstall) continue
                module.hook(method).setId("cnHolderDoubleTapComment")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!doubleTapCommentEnabledForCurrentPage() || gRightControlGesture || gCommentDialogShowing) {
                            return@Hooker chain.proceed()
                        }
                        val event = chain.getArg(0) as? MotionEvent ?: return@Hooker chain.proceed()
                        if (isRightControlTouch(event)) return@Hooker chain.proceed()
                        val opened = openCurrentCommentFromDoubleTap()
                        LogUtil.incr(if (opened) "cnHolderDoubleTapOpenCommentOK" else "cnHolderDoubleTapOpenCommentFail")
                        LogUtil.info("国版视频 Holder 双击评论 | class=${method.declaringClass.name} | opened=$opened")
                        if (opened) null else chain.proceed()
                    })
                doubleTapHookCount[0]++
                LogUtil.info("  ✓ 国版视频 Holder 双击评论 ${method.declaringClass.name}.E4")
            }
        } catch (e: Throwable) {
            LogUtil.warn("  国版视频 Holder 双击评论 Hook 失败: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    val retryDelays = longArrayOf(500L, 1500L, 3000L, 6000L, 10000L)
    for (delay in retryDelays) {
        mainHandler.postDelayed({
            if (gMasterOn && gDoubleTapCommentOn && doubleTapHookedMethods.isEmpty()) {
                for (handlerName in doubleTapHandlers) installDoubleTapHandler(handlerName)
            }
        }, delay)
    }
    if (doubleTapHookCount[0] == 0) LogUtil.warn("  双击评论：初始安装未命中，将等待分包类加载后重试")

    try {
        val activityClass = Class.forName("android.app.Activity", false, classLoader)
        val dispatchMethod = activityClass.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
        var downTime = 0L
        var downX = 0f
        var downY = 0f
        var tapCandidate = false
        var consumedDown = -1L
        var collectingDown = -1L
        var pendingFullscreenTarget: FullscreenComment.Target? = null
        val detectors = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<android.view.GestureDetector, Boolean>())
        val detectorTouch = android.view.GestureDetector::class.java.getDeclaredMethod("onTouchEvent", MotionEvent::class.java)
        runCatching {
            module.hook(detectorTouch).setId("commentFirstTapDetector")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    if (Looper.myLooper() == Looper.getMainLooper()) {
                        val ev = chain.getArg(0) as? MotionEvent
                        val detector = chain.thisObject as? android.view.GestureDetector
                        if (detector != null && ev != null && controlGestureTypes.isNotEmpty() && isPlaybackControlGesture(ev)) {
                            val listener = findFieldValue(detector, "mListener")
                            val doubleTapListener = findFieldValue(detector, "mDoubleTapListener")
                            if (controlGestureTypes.any { it.isInstance(listener) || it.isInstance(doubleTapListener) }) {
                                if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                                    val cancel = MotionEvent.obtain(ev)
                                    try {
                                        cancel.action = MotionEvent.ACTION_CANCEL
                                        val args = chain.args.toTypedArray()
                                        args[0] = cancel
                                        chain.proceed(args)
                                    } finally { cancel.recycle() }
                                }
                                LogUtil.incr("playbackControlDetectorBlocked")
                                return@Hooker false
                            }
                        }
                        if (collectingDown >= 0L && detector != null && ev?.actionMasked == MotionEvent.ACTION_UP &&
                            ev.downTime == collectingDown) detectors.add(detector)
                    }
                    chain.proceed()
                })
        }.onFailure { LogUtil.warn("双击评论：无法跟踪延迟单击 ${it.javaClass.simpleName}") }
        var tapOwner: java.lang.ref.WeakReference<Activity>? = null
        module.hook(dispatchMethod)
            .setId("globalDoubleTapComment")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val event = chain.getArg(0) as? MotionEvent ?: return@Hooker chain.proceed()
                if (PlayerLayoutEditor.blocksPlaybackGestures()) {
                    gLastManualTapAt = 0L
                    tapCandidate = false
                    consumedDown = -1L
                    pendingFullscreenTarget = null
                    fullTapTarget = null
                    detectors.clear()
                    return@Hooker chain.proceed()
                }
                if (!gMasterOn || !gDoubleTapCommentOn && !playbackControlGuardEnabled()) return@Hooker chain.proceed()
                val activity = chain.thisObject as? Activity ?: return@Hooker chain.proceed()
                if (activity !== gCurrentActivity || activity.packageName != gPkg) return@Hooker chain.proceed()
                if (event.actionMasked != MotionEvent.ACTION_DOWN && consumedDown == event.downTime) {
                    if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                        consumedDown = -1L
                        val pending = pendingFullscreenTarget
                        pendingFullscreenTarget = null
                        if (event.actionMasked == MotionEvent.ACTION_UP && pending != null &&
                            event.eventTime - event.downTime in 0L..android.view.ViewConfiguration.getLongPressTimeout().toLong())
                            FullscreenComment.postOpen(pending)
                    } else if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE &&
                        ((event.rawX - downX) * (event.rawX - downX) + (event.rawY - downY) * (event.rawY - downY) >
                            android.view.ViewConfiguration.get(activity).scaledTouchSlop.toFloat().let { it * it })) {
                        pendingFullscreenTarget = null
                    }
                    return@Hooker true
                }
                if (!activity.hasWindowFocus()) return@Hooker chain.proceed()
                if (event.actionMasked == MotionEvent.ACTION_MOVE && !tapCandidate) return@Hooker chain.proceed()
                val rightControl = event.actionMasked == MotionEvent.ACTION_DOWN && isPlaybackControlGesture(event)
                if (!doubleTapCommentEnabledForCurrentPage() || FullscreenComment.nativeGestureBlocked()) {
                    gLastManualTapAt = 0L
                    tapCandidate = false
                    consumedDown = -1L
                    pendingFullscreenTarget = null
                    fullTapTarget = null
                    detectors.clear()
                    return@Hooker chain.proceed()
                }
                val config = android.view.ViewConfiguration.get(activity)
                refreshCommentDialogState()
                if (tapOwner?.get() !== activity) {
                    tapOwner = java.lang.ref.WeakReference(activity)
                    fullTapTarget = null
                    gLastManualTapAt = 0L
                    gRightControlGesture = false
                    tapCandidate = false
                    consumedDown = -1L
                    pendingFullscreenTarget = null
                    detectors.clear()
                }
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    val elapsed = event.eventTime - gLastManualTapAt
                    val dx = event.rawX - gLastManualTapX
                    val dy = event.rawY - gLastManualTapY
                    val slop = config.scaledDoubleTapSlop.toFloat()
                    val timeout = android.view.ViewConfiguration.getDoubleTapTimeout().toLong()
                    val nearFirstTap = gLastManualTapAt > 0L && elapsed in 1L..timeout && dx * dx + dy * dy <= slop * slop
                    val inVideoPage = nearFirstTap && !rightControl && if (FullscreenComment.isFullscreenActivity(activity))
                        FullscreenComment.isCurrent(fullTapTarget) else (currentCommentHolder() != null ||
                        rightViewAgencySnapshot().any { isAgencyInCurrentActivityWindow(it) && isRightViewAgencyVisible(it) })
                    val isDoubleTap = inVideoPage && event.pointerCount == 1
                    val dialogBlocked = gCommentDialogShowing && !isCommentDialogCloseGraceActive()
                    if (isDoubleTap && !dialogBlocked) {
                        gRightControlGesture = false
                        gLastManualTapAt = 0L
                        tapCandidate = false
                        consumedDown = event.downTime
                        val cancel = MotionEvent.obtain(event)
                        try {
                            cancel.action = MotionEvent.ACTION_CANCEL
                            for (detector in detectors) runCatching { detector.onTouchEvent(cancel) }
                        } finally {
                            cancel.recycle()
                            detectors.clear()
                        }
                        downX = event.rawX
                        downY = event.rawY
                        pendingFullscreenTarget = if (FullscreenComment.isFullscreenActivity(activity)) fullTapTarget else null
                        if (pendingFullscreenTarget != null) {
                            LogUtil.incr("globalDoubleTapCommentPendingUp")
                            LogUtil.info("全屏双击手势已接管 | 等待第二次抬手后请求当前评论列表 | opened=pending")
                        } else {
                            val opened = openCurrentCommentFromDoubleTap()
                            LogUtil.incr(if (opened) "globalDoubleTapOpenCommentOK" else "globalDoubleTapOpenCommentFail")
                            LogUtil.info("视频双击手势预拦截 | package=$gPkg | hooks=${doubleTapHookCount[0]} | opened=$opened")
                        }
                        return@Hooker true
                    } else if (!rightControl && gLastManualTapAt > 0L && elapsed in 40L..900L &&
                        dx * dx + dy * dy <= slop * slop
                    ) {
                        LogUtil.info(
                            "双击候选被拒 | rightControl=$rightControl | inVideoPage=$inVideoPage | " +
                                "dialogShowing=$gCommentDialogShowing | closeGrace=${isCommentDialogCloseGraceActive()} | elapsed=$elapsed",
                        )
                    }
                    consumedDown = -1L
                    pendingFullscreenTarget = null
                    detectors.clear()
                    gRightControlGesture = rightControl
                    if (gRightControlGesture) {
                        gLastManualTapAt = 0L
                        gSuppressDoubleTapLikeUntil = 0L
                    }
                    downTime = event.downTime
                    downX = event.rawX
                    downY = event.rawY
                    tapCandidate = !gRightControlGesture && event.pointerCount == 1
                } else if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    val slop = config.scaledTouchSlop.toFloat()
                    if (dx * dx + dy * dy > slop * slop) {
                        tapCandidate = false
                        fullTapTarget = null
                        gLastManualTapAt = 0L
                    }
                } else if (event.actionMasked == MotionEvent.ACTION_CANCEL || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                    tapCandidate = false
                    fullTapTarget = null
                    gLastManualTapAt = 0L
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val duration = event.eventTime - downTime
                    val validTap = tapCandidate && event.pointerCount == 1 &&
                        duration in 0L..android.view.ViewConfiguration.getLongPressTimeout().toLong()
                    tapCandidate = false
                    if (!validTap || isRightControlTouch(event)) {
                        gLastManualTapAt = 0L
                        return@Hooker chain.proceed()
                    }
                    fullTapTarget = if (FullscreenComment.isFullscreenActivity(activity)) FullscreenComment.snapshot() else null
                    gLastManualTapAt = event.eventTime
                    gLastManualTapX = event.rawX
                    gLastManualTapY = event.rawY
                    collectingDown = event.downTime
                    try {
                        return@Hooker chain.proceed()
                    } finally {
                        collectingDown = -1L
                    }
                }
                chain.proceed()
            })
        LogUtil.info("  ✓ 双击评论手势隔离：右侧控件点击保持原生行为")
    } catch (e: Throwable) {
        LogUtil.warn("  双击评论手势隔离安装失败: $e")
    }

    if (gNames.doubleTapLikeView.isNotBlank()) {
        try {
            val likeViewClass = Class.forName(gNames.doubleTapLikeView, false, classLoader)
            val pairAction = QueryCandidateContracts.pairAction(likeViewClass)
                ?: error("双击动画 Pair 入口不唯一")
            listOf(pairAction).forEachIndexed { index, method ->
                module.hook(method).setId("doubleTapDiggBlock_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!suppressConfirmedDoubleTapLike()) return@Hooker chain.proceed()
                        LogUtil.incr("doubleTapDiggActionBlocked")
                        null
                    })
            }
            likeViewClass.declaredMethods.filter {
                it.name == "onDoubleTap" && it.parameterTypes.contentEquals(arrayOf(MotionEvent::class.java)) &&
                    it.returnType == Boolean::class.javaPrimitiveType
            }.forEachIndexed { index, method ->
                val key = method.declaringClass.name + "#" + method.name + method.parameterTypes.joinToString(",") { it.name }
                val firstInstall = synchronized(doubleTapHookedMethods) {
                    doubleTapHookedMethods.add(key)
                }
                if (!firstInstall) return@forEachIndexed
                module.hook(method).setId("doubleTapLikeViewOnDoubleTap_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (!doubleTapCommentEnabledForCurrentPage()) return@Hooker chain.proceed()
                        refreshCommentDialogState()
                        val event = chain.getArg(0) as? MotionEvent ?: return@Hooker chain.proceed()
                        if (gRightControlGesture || isRightControlTouch(event) ||
                            gCommentDialogShowing && !isCommentDialogCloseGraceActive()
                        ) return@Hooker chain.proceed()
                        if (FullscreenComment.isFullscreenActivity(gCurrentActivity) && FullscreenComment.nativeGestureBlocked())
                            return@Hooker chain.proceed()
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - gLastDoubleTapCommentAt <= 350L) {
                            LogUtil.incr("doubleTapDuplicateConsumed")
                            LogUtil.incr("doubleTapLikeBlocked")
                            return@Hooker true
                        }
                        if (FullscreenComment.isFullscreenActivity(gCurrentActivity)) {
                            if (!FullscreenComment.isCurrent(fullTapTarget)) return@Hooker true
                        }
                        val opened = openCurrentCommentFromDoubleTap()
                        LogUtil.incr(if (opened) "doubleTapOpenCommentOK" else "doubleTapOpenCommentNoAgency")
                        LogUtil.info("双击评论回调命中 | class=${method.declaringClass.name} | opened=$opened")
                        if (opened) {
                            gSuppressDoubleTapLikeUntil = maxOf(gSuppressDoubleTapLikeUntil, now + 1500L)
                            LogUtil.incr("doubleTapLikeBlocked")
                            true
                        } else {
                            LogUtil.incr("doubleTapLikeBlocked")
                            true
                        }
                    })
                doubleTapHookCount[0]++
                LogUtil.info("  ✓ 双击评论 ${method.declaringClass.name}.onDoubleTap")
            }
            LogUtil.info("  ✓ 已确认双击后的点赞动作抑制 ${gNames.doubleTapLikeView}.${pairAction.name}(Pair)")
        } catch (e: Throwable) {
            LogUtil.warn("  双击点赞动作兜底安装失败: $e")
        }
    }

    if (gNames.doubleTapHolderLikeMethod.isNotBlank()) {
        val holderLikeClasses = linkedSetOf(gNames.shortHolder, gNames.holderBaseS1).filter { it.isNotBlank() }
        for (holderClassName in holderLikeClasses) {
            try {
                val holderClass = Class.forName(holderClassName, false, classLoader)
                holderClass.declaredMethods.filter {
                    it.name == gNames.doubleTapHolderLikeMethod &&
                        it.parameterCount == 0 && it.returnType == Void.TYPE
                }.forEachIndexed { index, method ->
                    module.hook(method).setId("doubleTapHolderLikeBlock_$index")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(Hooker { chain ->
                            if (!suppressConfirmedDoubleTapLike()) return@Hooker chain.proceed()
                            LogUtil.incr("doubleTapHolderLikeBlocked")
                            null
                        })
                }
                LogUtil.info("  ✓ 双击最终点赞兜底 $holderClassName.${gNames.doubleTapHolderLikeMethod}()")
            } catch (e: Throwable) {
                LogUtil.warn("  双击最终点赞兜底安装失败($holderClassName): $e")
            }
        }
    }

    installDoubleTapLikeEffectBlock(module, classLoader, pkg)
}

internal fun Hooks.installDoubleTapLikeEffectBlock(module: MainHook, classLoader: ClassLoader, pkg: String) {
    fun likeWindowActive(): Boolean = suppressConfirmedDoubleTapLike()

    if (gNames.doubleTapLikeView.isNotBlank()) try {
        val diggView = Class.forName(gNames.doubleTapLikeView, false, classLoader)
        val action = QueryCandidateContracts.pairAction(diggView) ?: error("双击动画 Pair 入口不唯一")
        module.hook(action).setId("seriesDiggPairEffectBlock")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                if (likeWindowActive()) {
                    LogUtil.incr("doubleTapDiggEffectBlocked")
                    null
                } else chain.proceed()
            })
        LogUtil.info("  ✓ 双击点赞特效拦截 ${diggView.name}.${action.name}")
    } catch (e: Throwable) {
        LogUtil.warn("  双击点赞特效拦截安装失败: $e")
    }

    try {
        val lottieView = Class.forName("com.airbnb.lottie.LottieAnimationView", false, classLoader)
        var hookCount = 0
        for (method in lottieView.declaredMethods) {
            if (method.name != "playAnimation" && method.name != "resumeAnimation") continue
            try {
                module.hook(method).setId("likeEffectLottieBlock_$hookCount")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain ->
                        if (likeWindowActive()) {
                            val host = try { chain.thisObject?.javaClass?.name } catch (_: Throwable) { "?" }
                            LogUtil.incr("doubleTapLottieBlocked")
                            LogUtil.info("拦截双击点赞动画 | lottie=${method.name} | host=$host")
                            return@Hooker null
                        }
                        chain.proceed()
                    })
                hookCount++
            } catch (_: Throwable) {}
        }
        if (hookCount > 0) LogUtil.info("  ✓ 双击点赞动画拦截 ${lottieView.name} | hooks=$hookCount")
    } catch (e: Throwable) {
        LogUtil.warn("  双击点赞动画拦截安装失败: $e")
    }
}
