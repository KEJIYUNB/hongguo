package xyz.kejiyu.hongguo.hooks

import android.os.Looper
import android.view.View
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal fun Hooks.recordRightNativeVisibility(view: View, visibility: Int) {
    rightBindingRecovery.requestedVisibility(view, visibility)
    nativeContentLoad.requested(view, visibility)
}

internal fun Hooks.allowRightNativeBind(view: View): Boolean {
    val bindingRoot = rightBindingRecovery.bindingRoot() as? View
    val loadingRoot = nativeContentLoad.root() as? View
    return bindingRoot?.let { isDescendantOf(view, it) } == true ||
        loadingRoot?.let { isDescendantOf(view, it) } == true
}

internal fun Hooks.installRightBindingFix(module: MainHook, loader: ClassLoader) {
    if (!isCnProfile() && !isOversea74332()) return
    for (encoded in gNames.rightBindingMethods) runCatching {
        val parts = encoded.split('|')
        require(parts.size == 4)
        val kind = RightControlKind.valueOf(parts[0])
        val name = parts[1]
        val type = Class.forName(name, false, loader)
        val method = type.declaredMethods.single { it.name == parts[2] && it.returnType == Void.TYPE &&
            it.parameterTypes.singleOrNull()?.name == parts[3] }.apply { isAccessible = true }
        rightBindingKinds[type] = kind
        module.hook(method).setId("rightCaptionBind_${kind.name}_${name.hashCode()}")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                val view = chain.thisObject as? View ?: return@Hooker chain.proceed()
                if ((!isCnPlayerLayout() && !isOversea74332()) || rightBindingRecovery.bindingRoot() === view ||
                    Looper.myLooper() != Looper.getMainLooper()) return@Hooker chain.proceed()
                val value = chain.getArg(0) ?: return@Hooker chain.proceed()
                synchronized(gKnownRightControlViews) { gKnownRightControlViews[view] = kind }
                val saved = synchronized(gSavedViewStates) { gSavedViewStates[view] }
                val nativeVisibility = rightBindingRecovery.visibility(view) ?: saved?.visibility
                    ?: synchronized(gPauseForcedStates) { gPauseForcedStates[view]?.nativeVisibility } ?: view.visibility
                try {
                    rightBindingRecovery.bind(view, method, value, nativeVisibility) {
                        internalViewMutation {
                            view.visibility = nativeVisibility
                            if (saved != null) view.alpha = saved.alpha
                        }
                        chain.proceed()
                    }
                } finally {
                    if (gMasterOn && rightControlEnabled(kind)) {
                        rememberViewState(view, rightBindingRecovery.visibility(view) ?: nativeVisibility)
                        if (nativeContentLoad.root() === view) {
                            LogUtil.incr("commentCountBindingDeferredHide")
                        } else if (rightControlHidingActive()) {
                            if (!applyOpacity(view, opacityControlForRight(kind))) setModuleVisibility(view, View.GONE)
                        } else if (pauseRestoreActive()) {
                            forceOnePauseRestoreView(view)
                        } else restoreView(view)
                    }
                }
            })
        if (isOversea74332()) LogUtil.info("国际版互动文字绑定已安装 | $encoded")
        type.declaredMethods.singleOrNull { it.name == "release" && it.parameterCount == 0 }?.let { release ->
            module.hook(release).setId("rightCaptionRelease_${kind.name}_${name.hashCode()}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    chain.thisObject?.let { rightBindingRecovery.forget(it) }
                    chain.proceed()
                })
        }
    }.onFailure { LogUtil.error("右侧文字绑定未安装 | $encoded", it) }
}

internal fun Hooks.installCommentCountLoading(module: MainHook, loader: ClassLoader) {
    runCatching {
        val api = "com.dragon.read.component.shortvideo.ssbiz.rightinteraction.comment.ui.a"
        val right = Class.forName(SHORT_SERIES_RIGHT_VIEW, false, loader)
        val types = right.declaredFields.map { it.type }.flatMap { parent ->
            runCatching { parent.declaredFields.map { it.type } }.getOrDefault(emptyList())
        }.distinct().filter { type -> type.declaredFields.any { it.type.name == api } &&
            type.declaredMethods.any { it.parameterCount == 0 && it.returnType.name == CommentTargetPolicy.DATA_CLASS } }
        val type = types.single()
        val method = type.declaredMethods.single { it.name == (if (gPkg == TargetNames.OVERSEA_PACKAGE) "o" else "q") &&
            it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE)) }
        val field = type.declaredFields.single { it.type.name == api }.apply { isAccessible = true }
        module.hook(method).setId("commentCountNativeLoad")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                if (!gMasterOn || !gRightCommentOn || Looper.myLooper() != Looper.getMainLooper()) return@Hooker chain.proceed()
                val handle = field.get(chain.thisObject) ?: return@Hooker chain.proceed()
                val view = handle.javaClass.getMethod("asView").apply { isAccessible = true }.invoke(handle) as? View
                    ?: return@Hooker chain.proceed()
                if (nativeContentLoad.root() === view) return@Hooker chain.proceed()
                val saved = synchronized(gSavedViewStates) { gSavedViewStates[view] }
                val native = rightBindingRecovery.visibility(view) ?: saved?.visibility ?: return@Hooker chain.proceed()
                if (native != View.VISIBLE || view.visibility == View.VISIBLE || saved == null) return@Hooker chain.proceed()
                nativeContentLoad.run(view, native, {
                    internalViewMutation { view.visibility = native }
                    LogUtil.incr("commentCountHiddenLoadAllowed")
                    chain.proceed()
                }, { visibility ->
                    rememberViewState(view, visibility)
                    if (visibility != View.VISIBLE) internalViewMutation { view.visibility = visibility }
                    else if (rightControlHidingActive() && gRightCommentOn) {
                        if (!applyOpacity(view, OpacityControl.COMMENT)) setModuleVisibility(view, View.GONE)
                    } else internalViewMutation { view.visibility = visibility }
                })
            })
        LogUtil.info("评论数量原生加载保护已安装 | ${type.name}.${method.name} | 仅同步加载期间还原原生可见性")
    }.onFailure { LogUtil.error("评论数量原生加载保护安装失败", it) }
}

private fun Hooks.restorePausedControlAncestors(view: View) {
    val holder = currentShortVideoHolder()?.first ?: return
    val root = shortVideoHolderRoot(holder) ?: return
    if (!isDescendantOf(view, root)) return
    var parent = view.parent as? View
    repeat(8) {
        val current = parent ?: return
        if (current === root || isNativeConditionalView(current) || isVideoRenderNode(current)) return
        forceOnePauseRestoreView(current)
        current.requestLayout()
        parent = current.parent as? View
    }
}

internal fun Hooks.restorePausedRightBindings(repair: Boolean = false) {
    if (!gUiActive || !gMasterOn || !pauseRestoreActive() || (!isCnPlayerLayout() && !isOversea74332())) return
    val views = rightBindingRecovery.views().filterIsInstance<View>()
    var rebound = 0
    for (view in views) {
        val kind = rightBindingKinds[view.javaClass] ?: rightKindByClassName(view.javaClass) ?: continue
        if (!rightControlEnabled(kind) || !shouldShowPausedSeriesAction(view)) continue
        try {
            restorePausedControlAncestors(view)
            if (rightBindingRecovery.replay(view, pauseRecovery.revision, repair) { method, value ->
                method.invoke(view, value)
            }) {
                rebound++
                LogUtil.incr("pauseRightNativeRebind")
            }
            forceOnePauseRestoreView(view)
            view.requestLayout()
            view.invalidate()
            (view.parent as? View)?.requestLayout()
        } catch (error: Throwable) {
            LogUtil.error("暂停右侧重新绑定失败 | class=${view.javaClass.name}", error)
        }
    }
    if (rebound > 0) LogUtil.info("暂停右侧原生数据已重绑 | count=$rebound | revision=${pauseRecovery.revision}")
}
