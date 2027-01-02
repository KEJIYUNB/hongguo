package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object StartupPlaybackBlock {
    private class Player(val owner: WeakReference<Any>, val pause: Method, val engine: Field) {
        @Volatile var frameKey: String? = null
        @Volatile var frameIdentity: CommentVideoIdentity? = null
        @Volatile var frameRenderer: WeakReference<View>? = null
    }

    private class Hold(val holder: WeakReference<Any>, val engine: WeakReference<Any>, val entry: Player,
        val identity: CommentVideoIdentity, val key: String) {
        @Volatile var pauseRequested = false
    }

    @Volatile private var activeHold: Hold? = null

    private class DrawGuard(activity: Activity, root: View) : ViewTreeObserver.OnPreDrawListener {
        val activity = WeakReference(activity)
        private val root = WeakReference(root)
        private val observer = root.viewTreeObserver
        private val timeout = Runnable {
            if (holding()) LogUtil.warn("启动暂停等待结束 | reason=$waiting | 未确认成功，等待后续播放事件")
            close()
        }
        private var closed = false
        var waiting = "frame-or-page-not-ready"

        fun attach() {
            observer.addOnPreDrawListener(this)
            main.postDelayed(timeout, 1200L)
            root.get()?.invalidate()
        }

        fun close() {
            if (closed) return
            closed = true
            val current = observer.takeIf { it.isAlive } ?: root.get()?.viewTreeObserver
            if (current?.isAlive == true) current.removeOnPreDrawListener(this)
            main.removeCallbacks(timeout)
            if (pending === this) pending = null
        }

        override fun onPreDraw(): Boolean {
            val owner = activity.get()
            if (!holding() || owner == null || owner !== Hooks.gCurrentActivity || owner.isFinishing || owner.isDestroyed) close()
            else if (pauseVisible(owner)) close()
            return true
        }
    }

    private class AudioMute(var requested: Boolean, var temporary: Boolean = false)
    private val muted = WeakHashMap<Any, AudioMute>()
    private val writingMute = ThreadLocal<Boolean>()
    private var muteMethod: Method? = null

    private fun writeMute(engine: Any, value: Boolean) {
        val previous = writingMute.get()
        writingMute.set(true)
        try { muteMethod?.invoke(engine, value) } finally {
            if (previous == null) writingMute.remove() else writingMute.set(previous)
        }
    }

    private fun ownsEngine(engine: Any): Boolean {
        val entry = players[engine] ?: return false
        val owner = entry.owner.get() ?: return false
        return entry.engine.get(owner) === engine
    }

    private fun muteUntilRelease(engine: Any) {
        if (muteMethod == null || !holding()) return
        synchronized(muted) {
            if (!holding() || !ownsEngine(engine)) return
            val state = muted[engine] ?: AudioMute(call(engine, "isMute") as? Boolean ?: return).also { muted[engine] = it }
            if (state.temporary) return
            writeMute(engine, true)
            state.temporary = true
        }
    }

    private fun restoreAudio(engine: Any? = null) {
        synchronized(muted) {
            if (muted.isEmpty() || engine != null && muted[engine]?.temporary != true) return
            val targets = if (engine == null) muted.keys.toCollection(ArrayList()) else listOf(engine)
            for (target in targets) {
                val state = muted[target]?.takeIf { it.temporary } ?: continue
                runCatching { writeMute(target, state.requested); state.temporary = false }
                    .onFailure { LogUtil.error("启动临时静音恢复失败", it) }
            }
        }
    }

    internal fun refreshAudio() {
        if (!holding()) {
            restoreAudio()
            return
        }
        val snapshot = synchronized(players) { players.entries.map { it.key to it.value } }
        snapshot.forEach { (engine, entry) ->
            runCatching {
                val owner = entry.owner.get()
                if (owner != null && entry.engine.get(owner) === engine) muteUntilRelease(engine) else restoreAudio(engine)
            }.onFailure { LogUtil.error("启动临时静音校验失败", it) }
        }
    }

    private val players = Collections.synchronizedMap(WeakHashMap<Any, Player>())
    private val main = Handler(Looper.getMainLooper())
    private var pending: DrawGuard? = null
    @Volatile private var released = false
    private var touchHolder: WeakReference<Any>? = null
    private var touchIdentity: CommentVideoIdentity? = null
    private var downTime = -1L
    private var downX = 0f
    private var downY = 0f

    internal fun holding(): Boolean = Hooks.gMasterOn && Hooks.gAutoPlayOff && !released

    internal fun arm() {
        released = false
        synchronized(players) {
            players.values.forEach { it.frameKey = null; it.frameIdentity = null; it.frameRenderer = null }
        }
        onUiStopped()
        refreshAudio()
    }

    internal fun releaseForManualPlayback(reason: String) {
        released = true
        restoreAudio()
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { onUiStopped() }
        } else onUiStopped()
        LogUtil.info("启动暂停已解除 | reason=$reason")
    }

    fun onUiStopped() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { onUiStopped() }
            return
        }
        pending?.close()
        activeHold = null
        restoreAudio()
        clearTouch()
    }

    private fun clearTouch() {
        touchHolder = null
        touchIdentity = null
        downTime = -1L
    }

    private fun hit(view: View, event: MotionEvent): Boolean {
        val rect = Rect()
        return view.isShown && view.alpha > 0f && view.getGlobalVisibleRect(rect) &&
            rect.contains(event.rawX.toInt(), event.rawY.toInt())
    }

    private fun playButton(holder: Any): View? = runCatching {
        ProfileInspector.fields(holder.javaClass).mapNotNull { field ->
            if (Modifier.isStatic(field.modifiers)) return@mapNotNull null
            val getter = field.type.methods.singleOrNull {
                it.name == "getPlayButtonView" && it.parameterCount == 0 && View::class.java.isAssignableFrom(it.returnType)
            } ?: return@mapNotNull null
            field.isAccessible = true
            val value = field.get(holder) ?: return@mapNotNull null
            getter.invoke(value) as? View
        }.distinct().singleOrNull()
    }.getOrNull()

    private fun playbackTap(holder: Any, root: View, event: MotionEvent): Boolean {
        if (!hit(root, event) || Hooks.isRightControlTouch(event)) return false
        val button = playButton(holder)
        if (button != null && hit(button, event)) return true
        fun allowed(view: View, depth: Int): Boolean {
            if (depth > 24) return false
            if (view is ViewGroup) {
                for (index in view.childCount - 1 downTo 0) {
                    val child = view.getChildAt(index)
                    if (hit(child, event)) return allowed(child, depth + 1)
                }
            }
            var node: View? = view
            while (node != null && node !== root) {
                if ((node.isClickable || node.hasOnClickListeners()) && !Hooks.isVideoRenderNode(node)) return false
                node = node.parent as? View
            }
            return true
        }
        return allowed(root, 0)
    }

    internal fun recordTouch(activity: Activity, event: MotionEvent) {
        if (!holding() || activity !== Hooks.gCurrentActivity || !activity.hasWindowFocus() || Hooks.gCommentDialogShowing) {
            clearTouch()
            return
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                clearTouch()
                if (event.pointerCount != 1) return
                val current = Hooks.currentCommentHolder() ?: return
                val root = Hooks.shortVideoHolderRoot(current) ?: return
                if (!playbackTap(current, root, event)) return
                touchIdentity = Hooks.commentVideoIdentity(current) ?: return
                touchHolder = WeakReference(current)
                downTime = event.downTime
                downX = event.rawX
                downY = event.rawY
            }
            MotionEvent.ACTION_MOVE -> {
                if (downTime < 0L) return
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                val slop = ViewConfiguration.get(activity).scaledTouchSlop.toFloat()
                if (dx * dx + dy * dy > slop * slop) clearTouch()
            }
            MotionEvent.ACTION_UP -> {
                if (downTime < 0L) return
                val current = Hooks.currentCommentHolder()
                val elapsed = event.eventTime - downTime
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                val slop = ViewConfiguration.get(activity).scaledTouchSlop.toFloat()
                val identity = current?.let { Hooks.commentVideoIdentity(it) }
                if (event.downTime != downTime || touchHolder?.get() !== current ||
                    identity == null || identity != touchIdentity || event.pointerCount != 1 ||
                    dx * dx + dy * dy > slop * slop || elapsed !in 0L..ViewConfiguration.getLongPressTimeout().toLong()) {
                    clearTouch()
                    return
                }
                releaseForManualPlayback("当前视频有效单击，不等待暂停回调或播放器就绪")
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> clearTouch()
        }
    }

    private fun call(owner: Any, name: String): Any? = PlaybackReflectionCache.call(owner, name)

    private fun mediaKey(engine: Any): String? {
        val vid = call(engine, "getVideoID") as? String
        if (!vid.isNullOrBlank()) return "vid:$vid"
        val path = call(engine, "getCurrentPlayPath") as? String
        return path?.takeIf { it.isNotBlank() }?.let { "path:$it" }
    }

    private fun heldEntry(engine: Any): Player? {
        if (!holding()) return null
        val hold = activeHold ?: return null
        if (hold.engine.get() !== engine || players[engine] !== hold.entry) return null
        val owner = hold.entry.owner.get() ?: return null
        if (hold.entry.engine.get(owner) !== engine || hold.key != mediaKey(engine) ||
            CommentTargetPolicy.boundIdentity(owner) != hold.identity || hold.entry.frameRenderer?.get() !== renderer(owner)) return null
        if (hold.holder.get() == null) return null
        if (Looper.myLooper() == Looper.getMainLooper() && (Hooks.currentCommentHolder() !== hold.holder.get() ||
                Hooks.commentVideoIdentity(hold.holder.get()!!) != hold.identity)) return null
        return hold.entry
    }

    private fun renderer(owner: Any): View? = call(owner, "getSurfaceHolder")?.let { call(it, "getView") as? View }

    private fun rememberFrame(engine: Any, entry: Player) {
        val owner = entry.owner.get() ?: return
        val identity = CommentTargetPolicy.boundIdentity(owner) ?: return
        val key = mediaKey(engine) ?: return
        val view = renderer(owner)?.takeIf { PreplayOverlayOwnership.isRenderer(it) } ?: return
        val changed = entry.frameIdentity != identity || entry.frameKey != key
        entry.frameIdentity = identity
        entry.frameRenderer = entry.frameRenderer?.takeIf { it.get() === view } ?: WeakReference(view)
        entry.frameKey = key
        if (holding() && changed) LogUtil.info("启动首帧已记录 | 作品身份与流身份分别校验")
    }

    fun schedule() {
        refreshAudio()
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { schedule() }
            return
        }
        if (!holding()) {
            pending?.close()
            return
        }
        val activity = Hooks.gCurrentActivity ?: return
        if (!Hooks.gUiActive || activity.isFinishing || activity.isDestroyed) return
        if (pending?.activity?.get() === activity) return
        pending?.close()
        val root = activity.window.decorView
        if (!root.isAttachedToWindow || !root.viewTreeObserver.isAlive) return
        pending = DrawGuard(activity, root).also { it.attach() }
    }

    private fun pauseVisible(activity: Activity): Boolean = runCatching {
        if (!Hooks.gUiActive || !activity.hasWindowFocus() || Hooks.gCommentDialogShowing ||
            activity.isInPictureInPictureMode || activity.isInMultiWindowMode) return false
        val holder = Hooks.currentCommentHolder() ?: run { pending?.waiting = "visible-holder"; return false }
        val page = Hooks.shortVideoHolderRoot(holder) ?: return false
        val identity = Hooks.commentVideoIdentity(holder) ?: run { pending?.waiting = "holder-content-identity"; return false }
        val candidates = synchronized(players) { players.entries.map { it.key to it.value } }.filter { (engine, entry) ->
            val owner = entry.owner.get() ?: return@filter false
            val view = entry.frameRenderer?.get() ?: return@filter false
            entry.engine.get(owner) === engine && entry.frameKey != null && entry.frameKey == mediaKey(engine) &&
                entry.frameIdentity == identity && CommentTargetPolicy.boundIdentity(owner) == identity &&
                renderer(owner) === view && PreplayOverlayOwnership.contains(page, view)
        }
        if (candidates.size != 1) {
            pending?.waiting = "frame-owner-or-content-identity"
            return false
        }
        val (engine, entry) = candidates.single()
        val owner = entry.owner.get() ?: return false
        val renderer = entry.frameRenderer?.get() ?: return false
        if (!PreplayOverlayOwnership.isRenderer(renderer) || !PreplayOverlayOwnership.contains(page, renderer) ||
            !PreplayOverlayOwnership.majorityVisible(renderer) || !PreplayOverlayOwnership.majorityVisible(page)) {
            pending?.waiting = "current-renderer-visible"
            return false
        }
        PreplayOverlayRecovery.schedule()
        val state = call(engine, "getPlaybackState") as? Int ?: return false
        if (state != 1 && state != 2 || !holding() || Hooks.currentCommentHolder() !== holder ||
            Hooks.commentVideoIdentity(holder) != identity || entry.engine.get(owner) !== engine) return false
        val key = entry.frameKey ?: return false
        val previous = activeHold
        val hold = previous?.takeIf { it.entry === entry && it.key == key && it.holder.get() === holder && it.identity == identity }
            ?: Hold(WeakReference(holder), WeakReference(engine), entry, identity, key)
        activeHold = hold
        if (state == 1) {
            if (hold.pauseRequested) return false
            hold.pauseRequested = true
            try { entry.pause.invoke(owner) } catch (error: Throwable) {
                activeHold = null
                throw error
            }
            LogUtil.incr("startupVideoPauseRequested")
            LogUtil.info("启动暂停请求已提交 | 首帧及当前页已确认 | 等待原生 state=2")
            pending?.waiting = "native-pause-ack"
            return call(engine, "getPlaybackState") == 2
        }
        if (previous?.entry !== entry || previous.key != key) LogUtil.info("启动暂停保持已接管 | 原生 state=2")
        true
    }.onFailure { LogUtil.error("启动首帧暂停校验失败", it) }.getOrDefault(false)

    fun install(module: MainHook, loader: ClassLoader, playerClass: String) {
        runCatching {
            val engine = Class.forName("com.ss.ttvideoengine.TTVideoEngine", false, loader)
            val player = Class.forName(playerClass, false, loader)
            val callback = Class.forName("com.ss.ttvideoengine.VideoEngineCallback", false, loader)
            require(callback.isAssignableFrom(player)) { "短剧播放器不是原生引擎回调" }
            val pauseMethod = player.getMethod("pause").apply { require(returnType == Void.TYPE) }
            val engineField = ProfileInspector.fields(player).single {
                !Modifier.isStatic(it.modifiers) && it.type == engine
            }.apply { isAccessible = true }
            val mute = engine.getDeclaredMethod("setIsMute", java.lang.Boolean.TYPE).apply { require(returnType == Void.TYPE) }
            engine.getDeclaredMethod("isMute").apply { require(returnType == java.lang.Boolean.TYPE) }
            muteMethod = mute
            module.hook(mute).setId("startupTemporaryAudioGate")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    if (writingMute.get() == true) return@Hooker chain.proceed()
                    val target = chain.thisObject ?: return@Hooker chain.proceed()
                    val requested = chain.getArg(0) as? Boolean ?: return@Hooker chain.proceed()
                    synchronized(muted) {
                        val state = muted[target]
                        if (!holding() || !ownsEngine(target)) {
                            val result = chain.proceed()
                            state?.requested = requested
                            state?.temporary = false
                            result
                        } else {
                            val current = state ?: AudioMute(requested).also { muted[target] = it }
                            val args = chain.args.toTypedArray()
                            args[0] = true
                            val result = chain.proceed(args)
                            current.requested = requested
                            current.temporary = true
                            result
                        }
                    }
                })
            val setter = engine.getDeclaredMethod("setVideoEngineCallback", callback)
            module.hook(setter).setId("startupPlayerOwnership")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val result = chain.proceed()
                    val target = chain.thisObject
                    val owner = chain.getArg(0)
                    if (target != null) {
                        if (player.isInstance(owner)) {
                            val previous = players[target]
                            if (previous?.owner?.get() !== owner) players[target] = Player(WeakReference(owner!!), pauseMethod, engineField)
                            muteUntilRelease(target)
                        } else {
                            restoreAudio(target)
                            players.remove(target)
                            if (activeHold?.engine?.get() === target) activeHold = null
                        }
                    }
                    result
                })
            val resume = player.getMethod("resume").apply { require(returnType == Void.TYPE) }
            module.hook(resume).setId("startupHoldNativeResume")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val target = chain.thisObject?.let { engineField.get(it) }
                    if (target != null) {
                        if (holding()) muteUntilRelease(target) else restoreAudio(target)
                    }
                    if (target != null && heldEntry(target) != null) {
                        LogUtil.incr("startupNativeResumeBlocked")
                        return@Hooker null
                    }
                    chain.proceed()
                })
            val play = engine.getDeclaredMethod("play").apply { require(returnType == Void.TYPE) }
            module.hook(play).setId("startupVideoPlayPause")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val target = chain.thisObject
                    if (target != null) {
                        if (holding() && players.containsKey(target)) muteUntilRelease(target) else restoreAudio(target)
                    }
                    if (target != null && heldEntry(target) != null) {
                        LogUtil.incr("startupEnginePlayBlocked")
                        return@Hooker null
                    }
                    val result = chain.proceed()
                    val entry = target?.let { players[it] }
                    if (holding() && entry?.frameKey != null) main.post { schedule() }
                    result
                })
            for (name in listOf("onPrepare", "onPrepared", "onRenderStart", "onVideoSecondFrame", "onFirstAVSyncFrame", "onCurrentPlaybackTimeUpdate", "onPlaybackStateChanged")) {
                val types = if (name == "onPlaybackStateChanged" || name == "onCurrentPlaybackTimeUpdate") arrayOf(engine, Integer.TYPE) else arrayOf(engine)
                val method = player.getDeclaredMethod(name, *types)
                module.hook(method).setId("startupPause_$name")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val target = chain.getArg(0)
                        val owner = chain.thisObject
                        if (target != null && owner != null && engineField.get(owner) === target) {
                            if (holding()) muteUntilRelease(target) else restoreAudio(target)
                        }
                        val result = chain.proceed()
                        if (target != null && owner != null && engineField.get(owner) === target) {
                            val previous = players[target]
                            val entry = if (previous?.owner?.get() === owner) previous else Player(WeakReference(owner), pauseMethod, engineField)
                            if (previous !== entry) players[target] = entry
                            if (name == "onCurrentPlaybackTimeUpdate" && !holding()) return@Hooker result
                            if (name == "onPrepare" || name == "onPrepared") {
                                if (name == "onPrepare" || heldEntry(target) == null) {
                                    entry.frameKey = null
                                    entry.frameIdentity = null
                                    entry.frameRenderer = null
                                    if (activeHold?.engine?.get() === target) activeHold = null
                                }
                            } else if (name != "onPlaybackStateChanged" && (name != "onCurrentPlaybackTimeUpdate" ||
                                    (chain.getArg(1) as? Int ?: 0) > 0 && call(target, "isPrepared") == true &&
                                        (call(target, "getCurrentPlaybackTime") as? Int ?: 0) > 0)) rememberFrame(target, entry)
                            if (name == "onPlaybackStateChanged" && chain.getArg(1) == 1) {
                                activeHold?.takeIf { it.engine.get() === target }?.pauseRequested = false
                                if (call(target, "isPrepared") == true && (call(target, "getCurrentPlaybackTime") as? Int ?: 0) > 0)
                                    rememberFrame(target, entry)
                            }
                            if (holding() && name == "onPlaybackStateChanged" && chain.getArg(1) == 2 &&
                                activeHold?.engine?.get() === target) {
                                LogUtil.incr("startupVideoPauseConfirmed")
                                LogUtil.info("启动暂停已确认 | 原生 state=2 | 保持至用户首次有效播放点击")
                            }
                            if (holding() && entry.frameKey != null && (name != "onPlaybackStateChanged" || chain.getArg(1) == 1)) {
                                main.post { schedule() }
                            }
                        }
                        result
                    })
            }
            val dispatch = Activity::class.java.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
            module.hook(dispatch).setId("startupManualPlaybackTouch")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val activity = chain.thisObject as? Activity
                    val event = chain.getArg(0) as? MotionEvent
                    if (activity != null && event != null) recordTouch(activity, event)
                    chain.proceed()
                })
            LogUtil.info("启动自动暂停已安装 | player=$playerClass | 首帧后原生暂停并保持，作品ID与流ID分别校验，首次有效单击放行，临时静音仅在功能开启时生效 | enabled=${holding()}")
        }.onFailure { LogUtil.error("启动自动暂停入口安装失败", it) }
    }
}
