package xyz.kejiyu.hongguo.hooks

import android.os.Looper
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal fun Hooks.installPugcFilterHook(module: MainHook, classLoader: ClassLoader) {
    PugcFilter.install(module, classLoader, gPkg)
}

internal fun Hooks.installAutoPlayBlockHooks(module: MainHook, classLoader: ClassLoader) {
    StartupPlaybackBlock.install(module, classLoader, gNames.shortPlayerClass)
}

internal fun Hooks.installPlaybackHooks(module: MainHook, classLoader: ClassLoader, pkg: String) {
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

    fun hookPlaybackState(className: String, hookId: String) {
        try {
            val c = Class.forName(className, false, classLoader)
            ham(c, "onPlaybackStateChanged", hookId) { chain ->
                val result = chain.proceed()
                try {
                    val state = chain.args.firstOrNull { it is Int } as? Int
                    when (state) {
                        1 -> {
                            onPlaybackSignal(chain.thisObject, false, "$className#state=1")
                            scheduleDefaultSpeedApply("$className#state=1")
                        }
                        2 -> onPlaybackSignal(chain.thisObject, true, "$className#state=2")
                        else -> {
                            val inquirer = chain.args.firstOrNull { arg ->
                                arg?.javaClass?.name?.endsWith(".VideoStateInquirer") == true
                            }
                            updateVideoPausedFromInquirer(inquirer, "$className#inquirer", null)
                        }
                    }
                } catch (e: Throwable) { LogUtil.warn("playback state parse failed: $className: $e") }
                result
            }
            LogUtil.info("  ✓ playback detector: $className")
        } catch (e: Throwable) { LogUtil.warn("  playback detector missing: $className: $e") }
    }

    hookPlaybackState("com.ss.android.videoshop.controller.VideoController", "vcState")
    hookPlaybackState(gNames.playbackState, "nsState")

    fun hookVideoPlayListener(className: String, hookId: String) {
        try {
            val c = Class.forName(className, false, classLoader)
            val captureAgency = className == gNames.rightViewAgency
            ham(c, "onVideoPause", "${hookId}Pause") { chain ->
                if (captureAgency) rememberRightViewAgency(chain.thisObject)
                val result = chain.proceed()
                onPlaybackSignal(chain.thisObject, true, "${className}#onVideoPause")
                if (captureAgency && pauseRestoreActive()) {
                    val agency = chain.thisObject
                    if (agency != null) enqueueUiRoot(rightViewAgencyRoot(agency))
                }
                result
            }
            ham(c, "onVideoPlay", "${hookId}Play") { chain ->
                if (captureAgency) rememberRightViewAgency(chain.thisObject)
                val result = chain.proceed()
                onPlaybackSignal(chain.thisObject, false, "${className}#onVideoPlay")
                scheduleDefaultSpeedApply("${className}#onVideoPlay")
                result
            }
            ham(c, "onPlaybackStateChanged", "${hookId}State") { chain ->
                if (captureAgency) rememberRightViewAgency(chain.thisObject)
                val result = chain.proceed()
                val state = chain.args.firstOrNull { it is Int } as? Int
                when (state) {
                    1 -> {
                        onPlaybackSignal(chain.thisObject, false, "${className}#state=1")
                        scheduleDefaultSpeedApply("${className}#state=1")
                    }
                    2 -> onPlaybackSignal(chain.thisObject, true, "${className}#state=2")
                }
                result
            }
            LogUtil.info("  ✓ video listener detector: $className")
        } catch (e: Throwable) {
            LogUtil.warn("  video listener detector missing: $className: $e")
        }
    }

    hookVideoPlayListener("com.ss.android.videoshop.mediaview.VideoPatchLayout", "videoPatch")
    hookVideoPlayListener("com.ss.android.videoshop.context.VideoContext", "videoContext")
    hookVideoPlayListener(gNames.rightViewAgency, "rightAgency")
    hookVideoPlayListener("com.dragon.read.component.shortvideo.impl.inject.view.FullScreenViewInjectAgency", "fullScreenAgency")

    val shortVideoHolderClasses = listOf(gNames.holderBaseS1)
    var shortPlaybackHookCount = 0
    shortVideoHolderClasses.forEachIndexed { classIndex, className ->
        try {
            val c = Class.forName(className, false, classLoader)
            c.declaredMethods.filter { AdaptiveUiContracts.matchesState(it, gNames.shortStateMethod) }.forEachIndexed { methodIndex, method ->
                module.hook(method).setId("shortState_${classIndex}_$methodIndex")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
                        val result = chain.proceed()
                        try {
                            val holder = chain.thisObject
                            val state = chain.args.firstOrNull { it is Int } as? Int
                            registerShortVideoHolder(holder, state, chain.args.firstOrNull())
                            if (state == 1 || state == 2) {
                                LogUtil.info("播放状态回调命中 | class=$className | method=${gNames.shortStateMethod} | state=$state | visible=${isShortVideoHolderVisible(holder)}")
                                if (Looper.myLooper() == Looper.getMainLooper()) syncShortVideoMask(holder)
                                onPlaybackSignal(chain.thisObject, state == 2, "$className#${gNames.shortStateMethod}=$state", holder = true)
                                if (state == 1) scheduleDefaultSpeedApply("$className#${gNames.shortStateMethod}=1")
                            }
                        } catch (e: Throwable) {
                            LogUtil.warn("short-video playback parse failed: $className: $e")
                        }
                        result
                    })
                shortPlaybackHookCount++
            }
        } catch (_: Throwable) {}
    }

    try {
        val holderCls = Class.forName(gNames.shortHolder, false, classLoader)
        holderCls.declaredMethods.filter { m ->
            AdaptiveUiContracts.matchesState(m, gNames.shortStateMethod)
        }.forEachIndexed { index, method ->
            module.hook(method).setId("shortStateD0_$index")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    val result = chain.proceed()
                    val state = try { chain.getArg(1) as? Int } catch (_: Throwable) { null }
                    registerShortVideoHolder(chain.thisObject, state, chain.args.firstOrNull())
                    if (state == 1) {
                        onPlaybackSignal(chain.thisObject, false, "SingleVideoHolder#${method.name}=1", holder = true)
                        scheduleDefaultSpeedApply("SingleVideoHolder#${method.name}=1")
                    } else if (state == 2) {
                        onPlaybackSignal(chain.thisObject, true, "SingleVideoHolder#${method.name}=2", holder = true)
                    }
                    result
                })
            LogUtil.info("  ✓ SingleVideoHolder 播放状态适配: ${method.name}")
        }
    } catch (e: Throwable) {
        LogUtil.warn("  SingleVideoHolder 状态回调 Hook 未命中: $e")
    }
    try {
        val c = Class.forName(gNames.shortHolder, false, classLoader)
        hac(c, "shortHolderCtor") { chain ->
            val result = chain.proceed()
            registerShortVideoHolder(chain.thisObject)
            result
        }
        val holderBase = Class.forName(gNames.holderBaseS1, false, classLoader)
        val bindOwner = if (holderBase.declaredMethods.any { it.name == "onBind" && it.parameterCount == 2 }) holderBase else c
        ham(bindOwner, "onBind", "shortHolderBind") { chain ->
            if (Looper.myLooper() == Looper.getMainLooper()) onPlaybackHolderRebound(chain.thisObject)
            holderPlayers.remove(chain.thisObject)
            registerShortVideoHolder(chain.thisObject, 0)
            val result = chain.proceed()
            val holder = chain.thisObject
            if (gMasterOn && (gPlayerOn || gControlOn || gBottomTabsOn)) {
                shortVideoHolderRoot(holder)?.post { syncShortVideoMask(holder) }
            }
            refreshVideoPauseState("short-holder-bind")
            result
        }

        try {
            val nativeClean = ProfileInspector.allMethods(c).single { it.name == gNames.shortControlsMethod &&
                it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE, java.lang.Boolean.TYPE)) }
            module.hook(nativeClean)
                .setId("shortNativeClean")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    if (!shouldForceShortVideoCleanMask()) return@Hooker chain.proceed()
                    try {
                        val requested = chain.getArg(0) as? Boolean
                        if (requested == false) {
                            val args = (chain.args as Array<Any?>).copyOf()
                            args[0] = true
                            LogUtil.incr("shortNativeCleanForce")
                            return@Hooker chain.proceed(args)
                        }
                    } catch (_: Throwable) {}
                    chain.proceed()
                })
            LogUtil.info("  ✓ native clean-screen ${gNames.shortHolder}.${gNames.shortControlsMethod}")
        } catch (e: Throwable) {
            LogUtil.warn("  native clean-screen hook missing: $e")
        }

        module.hook(Class.forName(gNames.holderBaseS1, false, classLoader).getDeclaredMethod(gNames.shortMaskMethod, Boolean::class.java))
            .setId("shortMask")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val result = chain.proceed()
                if (Looper.myLooper() == Looper.getMainLooper()) syncShortVideoMask(chain.thisObject)
                result
            })
    } catch (_: Throwable) {}



    if (gPkg == "com.phoenix.read") {
        try {
            val homeFragment = Class.forName(
                "com.dragon.read.component.shortvideo.impl.v2.SeriesBookMallTabFragment",
                false,
                classLoader,
            )
            hac(homeFragment, "cnHomeFragmentCtor") { chain ->
                val result = chain.proceed()
                registerCnHomeFragment(chain.thisObject)
                result
            }
            val homeMaskMethod = gNames.homeFragmentMaskMethod
            if (homeMaskMethod.isBlank()) throw NoSuchMethodException("homeFragmentMaskMethod blank")
            module.hook(homeFragment.getDeclaredMethod(homeMaskMethod, Boolean::class.java))
                .setId("cnHomeMask")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    registerCnHomeFragment(chain.thisObject)

                    val result = if (shouldForceShortVideoCleanMask()) {
                        try {
                            val requested = chain.getArg(0) as? Boolean
                            if (requested == false) {
                                val args = (chain.args as Array<Any?>).copyOf()
                                args[0] = true
                                LogUtil.incr("homeNativeCleanForce")
                                chain.proceed(args)
                            } else chain.proceed()
                        } catch (_: Throwable) { chain.proceed() }
                    } else chain.proceed()
                    forceCnHomeFragmentMaskInvisible(chain.thisObject)
                    result
                })
            LogUtil.info("  ✓ CN home fragment mask ${gNames.homeFragmentMaskMethod}/${gNames.homeFragmentMaskField}")
        } catch (e: Throwable) {
            LogUtil.warn("  CN home fragment mask missing: $e")
        }
    }

    LogUtil.info("  ✓ short-video playback detectors: $shortPlaybackHookCount")

    try {
        val c = Class.forName("com.ss.android.videoshop.mediaview.LayerHostMediaLayout", false, classLoader)
        ham(c, "execCommand", "videoCmd") { chain ->
            var command: Int? = null
            try {
                val cmd = chain.getArg(0)
                if (cmd != null) command = cmd.javaClass.getMethod("getCommand").invoke(cmd) as? Int
            } catch (_: Throwable) {}
            val result = chain.proceed()
            when (command) {
                208 -> onPlaybackSignal(chain.thisObject, true, "command=208")
                207, 214 -> onPlaybackSignal(chain.thisObject, false, "command=$command")
            }
            result
        }
        ham(c, "onVideoPause", "videoPauseDirect") { chain ->
            val result = chain.proceed()
            onPlaybackSignal(chain.thisObject, true, "LayerHostMediaLayout#onVideoPause")
            result
        }
        ham(c, "onVideoPlay", "videoPlayDirect") { chain ->
            val result = chain.proceed()
            onPlaybackSignal(chain.thisObject, false, "LayerHostMediaLayout#onVideoPlay")
            scheduleDefaultSpeedApply("LayerHostMediaLayout#onVideoPlay")
            result
        }
        ham(c, "onPlaybackStateChanged", "videoPlaybackState") { chain ->
            val result = chain.proceed()
            val state = chain.args.firstOrNull { it is Int } as? Int
            when (state) {
                1 -> onPlaybackSignal(chain.thisObject, false, "LayerHostMediaLayout#state=1")
                2 -> onPlaybackSignal(chain.thisObject, true, "LayerHostMediaLayout#state=2")
                else -> {
                    val inquirer = chain.args.firstOrNull { arg ->
                        arg?.javaClass?.name?.endsWith(".VideoStateInquirer") == true
                    }
                    updateVideoPausedFromInquirer(inquirer, "LayerHostMediaLayout#inquirer", null)
                }
            }
            result
        }
        LogUtil.info("  ✓ video command detector")
    } catch (e: Throwable) { LogUtil.warn("  video command detector missing: $e") }

    fun hookToolbarLayer(className: String, hookId: String) {
        try {
            val c = Class.forName(className, false, classLoader)
            hac(c, hookId) { chain ->
                val result = chain.proceed()
                registerVideoToolbarLayer(chain.thisObject)
                refreshVideoPauseState("layer-created:$className")
                result
            }
            LogUtil.info("  ✓ toolbar layer tracker: $className")
        } catch (e: Throwable) { LogUtil.warn("  toolbar layer tracker missing: $className: $e") }
    }
    hookToolbarLayer("com.dragon.read.pages.video.layers.toolbarlayer.ToolbarLayerFixed", "fixedLayer")
    hookToolbarLayer("com.dragon.read.pages.video.customizelayers.CustomizeToolbarLayer", "customLayer")

    fun trackLayerFromCall(chain: XposedInterface.Chain) {
        try { registerVideoToolbarLayer(chain.thisObject) } catch (_: Throwable) {}
    }

    try { val c = Class.forName("com.dragon.read.pages.video.layers.toolbarlayer.ToolbarLayerFixed", false, classLoader)
        ham(c, gNames.fixedToolbarShowMethod, "pb") { chain -> trackLayerFromCall(chain); if (!gMasterOn || !gPlayerOn || (pauseRestoreActive())) chain.proceed() else try { if (chain.getArg(0) as? Boolean == true) { LogUtil.incr("btmBlock"); null } else chain.proceed() } catch (_: Exception) { chain.proceed() } }
        LogUtil.info("  ✓ playerBtm") } catch (e: Exception) { LogUtil.warn("  ToolbarLayerFixed 未找到") }

    try { val c = Class.forName("com.dragon.read.pages.video.customizelayers.CustomizeToolbarLayer", false, classLoader)
        ham(c, gNames.customizeToolbarShowMethod, "pt") { chain -> trackLayerFromCall(chain); if (!gMasterOn || !gPlayerOn || (pauseRestoreActive())) chain.proceed() else try { if (chain.getArg(0) as? Boolean == true) { LogUtil.incr("topBlock"); null } else chain.proceed() } catch (_: Exception) { chain.proceed() } }
        LogUtil.info("  ✓ playerTop") } catch (e: Exception) { LogUtil.warn("  CustomizeToolbarLayer 未找到") }

    try { val c = Class.forName("com.dragon.read.pages.video.customizelayers.CustomizeToolbarLayer", false, classLoader)
        module.hook(c.getDeclaredMethod(gNames.customizeToolbarApplyMethod, Boolean::class.java, Boolean::class.java, Boolean::class.java)).setId("ctS").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain -> trackLayerFromCall(chain); if (!gMasterOn || !gPlayerOn || (pauseRestoreActive())) chain.proceed() else try { if (chain.getArg(0) as? Boolean == true) { LogUtil.incr("topBlock"); null } else chain.proceed() } catch (_: Exception) { chain.proceed() } })
        LogUtil.info("  ✓ CustomizeToolbarLayer.${gNames.customizeToolbarApplyMethod}") } catch (e: Exception) { LogUtil.warn("  CustomizeToolbarLayer.${gNames.customizeToolbarApplyMethod} 未找到") }

    try { val c = Class.forName(gNames.toolbarBase, false, classLoader)
        hac(c, "toolbarBaseCtor") { chain -> val r = chain.proceed(); registerToolbarBaseLayer(chain.thisObject); r }
        module.hook(c.getDeclaredMethod(gNames.toolbarShowMethod, Boolean::class.java)).setId("gt7c").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker { chain ->
            registerToolbarBaseLayer(chain.thisObject)
            if (!gMasterOn || !gPlayerOn || (pauseRestoreActive())) chain.proceed() else try { if (chain.getArg(0) as? Boolean == true) { LogUtil.incr("toolbarBlock"); null } else chain.proceed() } catch (_: Exception) { chain.proceed() }
        })
        LogUtil.info("  ✓ ${gNames.toolbarBase}.${gNames.toolbarShowMethod}") } catch (e: Exception) { LogUtil.warn("  ${gNames.toolbarBase} 未找到") }

    try {
        var parent = Class.forName(gNames.holderBaseS1, false, classLoader).superclass
        var parentIndex = 0
        while (parent != null && parent != Any::class.java) {
            val parentClass = parent
            parentClass.declaredMethods
                .filter { AdaptiveUiContracts.matchesState(it, gNames.shortStateMethod) }
                .forEachIndexed { methodIndex, method ->
                    try {
                        module.hook(method)
                            .setId("shortStateParent_${parentIndex}_$methodIndex")
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(Hooker { chain ->
                                val result = chain.proceed()
                                try {
                                    val state = chain.args.firstOrNull { it is Int } as? Int
                                    if (state == 1 || state == 2) {
                                        registerShortVideoHolder(chain.thisObject, state, chain.args.firstOrNull())
                                        onPlaybackSignal(chain.thisObject, state == 2, "${parentClass.name}#${gNames.shortStateMethod}=$state", holder = true)
                                        if (state == 1) scheduleDefaultSpeedApply("${parentClass.name}#${gNames.shortStateMethod}=1")
                                    }
                                } catch (_: Throwable) {}
                                result
                            })
                    } catch (_: Throwable) {}
                }
            parentClass.declaredMethods
                .filter {
                    it.name == "D2" &&
                        it.parameterTypes.size == 2 &&
                        it.parameterTypes[0] == String::class.java &&
                        it.parameterTypes[1] == java.lang.Boolean.TYPE
                }
                .forEachIndexed { methodIndex, method ->
                    try {
                        module.hook(method)
                            .setId("shortPauseMarker_${parentIndex}_$methodIndex")
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(Hooker { chain ->
                                val result = chain.proceed()
                                try {
                                    if (chain.args.firstOrNull() == "pause") {
                                        LogUtil.info("短视频暂停标记命中 | class=${parentClass.name} | method=D2")
                                        onPlaybackSignal(chain.thisObject, true, "${parentClass.name}#D2=pause")
                                    }
                                } catch (_: Throwable) {}
                                result
                            })
                    } catch (_: Throwable) {}
                }
            parent = parentClass.superclass
            parentIndex++
        }
    } catch (e: Throwable) {
        LogUtil.warn("  short-video parent detector missing: $e")
    }

    if (gNames.shortPlayerClass.isNotBlank()) {
        try {
            val playerClass = Class.forName(gNames.shortPlayerClass, false, classLoader)
            ham(playerClass, "pause", "shortPlayerPause") { chain ->
                if (isResidualDoubleTapSingleTapPause()) {
                    LogUtil.incr("doubleTapResidualSingleTapPauseBlocked")
                    LogUtil.info("拦截双击评论后的原生单击暂停 | class=${playerClass.name}")
                    return@ham null
                }
                val result = chain.proceed()
                try {
                    LogUtil.info("短视频播放器暂停命中 | class=${playerClass.name}")
                    if (doubleTapCommentEnabledForCurrentPage() &&
                        android.os.SystemClock.uptimeMillis() - gLastDoubleTapCommentAt <= 2000L
                    ) {
                        val frames = Throwable().stackTrace
                            .filter { it.className != Thread::class.java.name && !it.className.startsWith("de.robv") }
                            .take(10)
                            .joinToString(" <- ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
                        LogUtil.warn("双击后暂停调用栈 | $frames")
                    }
                    onPlaybackSignal(chain.thisObject, true, "${playerClass.name}#pause")
                } catch (_: Throwable) {}
                result
            }
            ham(playerClass, "resume", "shortPlayerResume") { chain ->
                val result = chain.proceed()
                try {
                    LogUtil.info("短视频播放器恢复命中 | class=${playerClass.name}")
                    onPlaybackSignal(chain.thisObject, false, "${playerClass.name}#resume")
                    scheduleDefaultSpeedApply("${playerClass.name}#resume")
                } catch (_: Throwable) {}
                result
            }
            ham(playerClass, "onPlaybackStateChanged", "shortPlayerState") { chain ->
                val result = chain.proceed()
                try {
                    when (val state = chain.args.firstOrNull { it is Int } as? Int) {
                        1 -> {
                            LogUtil.info("短视频播放器状态命中 | class=${playerClass.name} | state=1")
                            onPlaybackSignal(chain.thisObject, false, "${playerClass.name}#state=1")
                            scheduleDefaultSpeedApply("${playerClass.name}#state=1")
                        }
                        2 -> {
                            LogUtil.info("短视频播放器状态命中 | class=${playerClass.name} | state=2")
                            onPlaybackSignal(chain.thisObject, true, "${playerClass.name}#state=2")
                        }
                    }
                } catch (_: Throwable) {}
                result
            }
            LogUtil.info("  ✓ short-video player detector: ${playerClass.name}")
        } catch (e: Throwable) {
            LogUtil.warn("  short-video player detector missing: ${gNames.shortPlayerClass}: $e")
        }
    }
}
