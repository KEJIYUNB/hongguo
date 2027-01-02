package xyz.kejiyu.hongguo.hooks

import android.view.View
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.syncShortVideoMask(holder: Any, restoreOnly: Boolean = false, scope: View? = null) {
    if (isCnLegacy63599()) {
        val page = shortVideoHolderRoot(holder) as? android.view.ViewGroup ?: return
        val layer = direct(page, "f2p") as? android.view.ViewGroup ?: return
        syncLegacyHomeGradient(layer, restoreOnly, scope)
        return
    }
    if (gNames.shortMaskField.isBlank()) return
    val name = shortVideoGradientName() ?: return
    val wrapper = findFieldValue(holder, gNames.shortMaskField) as? android.widget.FrameLayout ?: return
    val gradient = direct(wrapper, name) as? android.view.ViewGroup ?: return
    syncPlayerGradient(gradient, restoreOnly, scope)
}

internal fun Hooks.syncLegacyHomeGradient(layer: android.view.ViewGroup, restoreOnly: Boolean = false, scope: View? = null) {
    if (!isCnLegacy63599() || viewEntryName(layer) != "f2p" ||
        layer.javaClass.name != "android.widget.RelativeLayout" ||
        layer.parent?.javaClass?.name != "com.dragon.read.component.shortvideo.impl.shortserieslayer.progressbarlayer.ExpandSeekBarDragFrameLayout") return
    for (index in 0 until layer.childCount) {
        val wrapper = layer.getChildAt(index) as? android.widget.FrameLayout ?: continue
        if (wrapper.javaClass.name != "com.dragon.read.component.shortvideo.impl.shortserieslayer.c.a") continue
        val gradient = direct(wrapper, "f5u") as? android.view.ViewGroup ?: continue
        if (gradient.javaClass.name != "androidx.constraintlayout.widget.ConstraintLayout") continue
        syncPlayerGradient(gradient, restoreOnly || !inCnHomeFeed(layer), scope)
    }
}

private fun Hooks.syncPlayerGradient(gradient: android.view.ViewGroup, restoreOnly: Boolean, scope: View?) {
    if (scope != null && !isDescendantOf(gradient, scope)) return
    if (isVideoRenderNode(gradient)) return
    val hide = !restoreOnly && gMasterOn && !pauseRestoreActive() && isInsideCurrentActivityDecor(gradient) &&
        gradient.childCount == 0 && gradient.background is android.graphics.drawable.GradientDrawable &&
        !opacityEnabled(OpacityControl.BASIC) && !opacityEnabled(OpacityControl.PLAYER) &&
        (gControlOn || gPlayerOn ||
            gBottomTabsOn && (inCnHomeFeed(gradient) || inOverseaHomeFeed(gradient)) && bottomTabsHidden())
    if (hide) {
        if (gradient.visibility != View.VISIBLE) return
        gForcedShortMaskVisibility[gradient] = gradient.visibility
        internalViewMutation { gradient.visibility = View.INVISIBLE }
    } else {
        val original = gForcedShortMaskVisibility.remove(gradient) ?: return
        if (gradient.visibility == View.INVISIBLE) internalViewMutation { gradient.visibility = original }
    }
}

private fun Hooks.shortVideoGradientName(): String? = when {
    isCnLegacy63599() -> "f5u"
    gPkg == TargetNames.CN_PACKAGE && CnHost.supportsFeedViewport(gTargetVersionCode) -> CnHost.GRADIENT
    gPkg == TargetNames.OVERSEA_PACKAGE && gTargetVersionCode == 74332L -> "short_series_player_mask"
    else -> null
}

internal fun Hooks.syncShortVideoMasks(scope: View? = null) {
    if (gForcedShortMaskVisibility.isEmpty() && (!gMasterOn || !gControlOn && !gPlayerOn && !gBottomTabsOn)) return
    if (scope != null) {
        if (scope !is android.view.ViewGroup || !scope.isAttachedToWindow || !isInsideCurrentActivityDecor(scope)) return
        if (scope.childCount == 0) {
            if (viewEntryName(scope) != shortVideoGradientName()) return
        } else if (scope !== gCurrentActivity?.window?.decorView && !isVideoEventView(scope)) return
    }
    if (isCnLegacy63599() && scope != null) {
        val layer = generateSequence<View>(scope) { it.parent as? View }.take(4)
            .firstOrNull { viewEntryName(it) == "f2p" } as? android.view.ViewGroup
        if (layer != null) {
            syncLegacyHomeGradient(layer, scope = scope)
            return
        }
    }
    for ((holder, _) in shortVideoHolderSnapshot()) syncShortVideoMask(holder, scope = scope)
}

internal fun Hooks.registerCnHomeFragment(fragment: Any?) {
    if (fragment == null || gPkg != "com.phoenix.read") return
    synchronized(gCnHomeFragments) {
        gCnHomeFragments.removeAll { it.get() == null }
        val old = gCnHomeFragments.firstOrNull { it.get() === fragment }
        if (old != null) gCnHomeFragments.remove(old)
        gCnHomeFragments.add(java.lang.ref.WeakReference(fragment))
    }
}

internal fun Hooks.cnHomeFragmentSnapshot(): List<Any> = synchronized(gCnHomeFragments) {
    val result = mutableListOf<Any>()
    val it = gCnHomeFragments.iterator()
    while (it.hasNext()) {
        val item = it.next().get()
        if (item == null) it.remove() else result.add(item)
    }
    result
}

internal fun Hooks.forceCnHomeFragmentMaskInvisible(fragment: Any) {
    if (gPkg != "com.phoenix.read" || !shouldForceShortVideoCleanMask()) return
    try {
        val fieldName = gNames.homeFragmentMaskField
        if (fieldName.isBlank()) return
        val mask = findFieldValue(fragment, fieldName) as? View ?: return
        if (mask.visibility != View.VISIBLE) return
        rememberViewState(mask)
        synchronized(gCleanMaskViews) { gCleanMaskViews[mask] = true }
        setModuleVisibility(mask, View.INVISIBLE)
        LogUtil.incr("homeFragmentMaskHide")
    } catch (e: Throwable) {
        LogUtil.warn("home fragment mask hide failed: $e")
    }
}

internal fun Hooks.syncCnHomeFragmentMasks() {
    if (gPkg != "com.phoenix.read" || !shouldForceShortVideoCleanMask()) return
    for (fragment in cnHomeFragmentSnapshot().asReversed()) {
        forceCnHomeFragmentMaskInvisible(fragment)
    }
}

internal fun Hooks.setOneShortVideoControlsVisible(holder: Any, visible: Boolean) {
    if (!visible || (isOversea74332() && inOverseaHomeFeed(shortVideoHolderRoot(holder)))) return
    val holderKey = holder.javaClass.name + "#" + gNames.shortCleanManagerField
    val managerKey = holder.javaClass.name + "#cleanManager"
    val controlsKey = holder.javaClass.name + "#" + gNames.shortControlsMethod
    var managerHandled = false
    val managerKnownBad = gNames.shortCleanManagerField.isBlank() || synchronized(gCleanManagerUnsupported) { gCleanManagerUnsupported.contains(managerKey) }
    if (!managerKnownBad) {
        try {
            val cleanScreenManager = findFieldValue(holder, gNames.shortCleanManagerField)
            if (cleanScreenManager != null && cleanScreenManager.javaClass != java.lang.Integer::class.java) {
                val method = AdaptiveUiContracts.clearMethod(cleanScreenManager.javaClass, gNames.shortCleanManagerMethod)
                if (method != null) {
                    method.isAccessible = true
                    if (method.parameterCount == 1) method.invoke(cleanScreenManager, false)
                    else method.invoke(cleanScreenManager, false, true)
                    managerHandled = true
                } else {
                    synchronized(gCleanManagerUnsupported) { gCleanManagerUnsupported.add(managerKey) }
                    LogUtil.warn("清屏管理器方法不可用，已熔断: ${cleanScreenManager.javaClass.name}")
                }
            } else if (cleanScreenManager != null) {
                synchronized(gCleanManagerUnsupported) { gCleanManagerUnsupported.add(managerKey) }
                LogUtil.warn("清屏管理器字段类型异常(${cleanScreenManager.javaClass.name})，已熔断")
            }
        } catch (e: Throwable) {
            synchronized(gCleanManagerUnsupported) { gCleanManagerUnsupported.add(managerKey) }
            LogUtil.warn("exit short-video clean screen failed: $e")
        }
    }

    val controlsKnownBad = synchronized(gShortControlsUnsupported) { gShortControlsUnsupported.contains(controlsKey) }
    if (!controlsKnownBad) {
        try {
            val m = holder.javaClass.methods.firstOrNull {
                it.name == gNames.shortControlsMethod && it.parameterCount == 2 &&
                    it.parameterTypes[0] == java.lang.Boolean.TYPE && it.parameterTypes[1] == java.lang.Boolean.TYPE
            }
            if (m != null) {
                m.isAccessible = true
                m.invoke(holder, false, true)
            } else {
                synchronized(gShortControlsUnsupported) { gShortControlsUnsupported.add(controlsKey) }
                if (!managerHandled) {
                    LogUtil.warn("清屏方法缺失，已熔断: ${holderKey}")
                }
            }
        } catch (e: Throwable) {
            synchronized(gShortControlsUnsupported) { gShortControlsUnsupported.add(controlsKey) }
            if (!managerHandled) {
                LogUtil.warn("show short-video controls failed: ${holder.javaClass.name}: $e")
            }
        }
    }
}

internal fun Hooks.restoreShortVideoNativeControls() {
    val holders = listOfNotNull(currentShortVideoHolder())
    for ((holder, _) in holders) {
        val root = shortVideoHolderRoot(holder) ?: continue
        if (!isInsideCurrentActivityDecor(root)) continue
        if (!isCnLegacy63599() && !isShortVideoHolderVisible(holder)) continue
        setOneShortVideoControlsVisible(holder, true)
        syncShortVideoMask(holder, restoreOnly = true)
        root.requestLayout()
    }
}

internal fun Hooks.registerVideoToolbarLayer(layer: Any?) {
    if (layer == null) return
    var added = false
    synchronized(gVideoToolbarLayers) {
        gVideoToolbarLayers.removeAll { it.get() == null }
        val old = gVideoToolbarLayers.firstOrNull { it.get() === layer }
        if (old != null) {

            gVideoToolbarLayers.remove(old)
        } else {
            added = true
        }
        gVideoToolbarLayers.add(java.lang.ref.WeakReference(layer))
    }
    if (added) LogUtil.info("video layer registered: ${layer.javaClass.name}")
    if (added && gMasterOn && pauseRestoreActive()) {
        mainHandler.post { setOneVideoToolbarVisible(layer, true) }
    }
}
