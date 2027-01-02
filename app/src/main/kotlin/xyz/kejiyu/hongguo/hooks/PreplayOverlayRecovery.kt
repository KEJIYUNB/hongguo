package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object PreplayOverlayRecovery {
    private class Frame(val player: WeakReference<Any>, val engine: WeakReference<Any>,
        val renderer: WeakReference<View>, val key: String, val identity: CommentVideoIdentity)
    private class DrawGuard(activity: Activity, root: View) : ViewTreeObserver.OnPreDrawListener {
        val owner = WeakReference(activity)
        private val root = WeakReference(root)
        private val observer = root.viewTreeObserver
        private val timeout = Runnable { close() }
        private var closed = false

        fun attach() {
            observer.addOnPreDrawListener(this)
            main.postDelayed(timeout, 700L)
        }

        fun close() {
            if (closed) return
            closed = true
            val currentObserver = observer.takeIf { it.isAlive } ?: root.get()?.viewTreeObserver
            if (currentObserver?.isAlive == true) currentObserver.removeOnPreDrawListener(this)
            main.removeCallbacks(timeout)
            owner.get()?.let { if (pending[it] === this) pending.remove(it) }
        }

        override fun onPreDraw(): Boolean {
            val activity = owner.get()
            if (activity == null || !validActivity(activity)) close()
            else if (repairSafely(activity, "before-draw")) close()
            return true
        }
    }

    private val rendered = WeakHashMap<View, Frame>()
    private val pending = WeakHashMap<Activity, DrawGuard>()
    private val main = Handler(Looper.getMainLooper())
    private var manager: Any? = null
    private var preview: WeakReference<FrameLayout>? = null

    private fun call(owner: Any, name: String): Any? = PlaybackReflectionCache.call(owner, name)

    private fun engine(player: Any): Any? = PlaybackReflectionCache.engine(player)

    private fun mediaKey(engine: Any): String? {
        val vid = call(engine, "getVideoID") as? String
        if (!vid.isNullOrBlank()) return "vid:$vid"
        return (call(engine, "getCurrentPlayPath") as? String)?.takeIf { it.isNotBlank() }?.let { "path:$it" }
    }

    private fun progressed(engine: Any): Boolean {
        if (call(engine, "isPrepared") != true) return false
        val state = call(engine, "getPlaybackState") as? Int
        return (state == 1 || state == 2) && (call(engine, "getCurrentPlaybackTime") as? Int ?: 0) > 0
    }

    private fun reset() {
        pending.values.toList().forEach { it.close() }
        rendered.clear()
        preview = null
    }

    fun install(module: MainHook, loader: ClassLoader, playerName: String) {
        val domestic = Hooks.gPkg == "com.phoenix.read" && Hooks.gTargetVersionCode == CnHost.CODE
        if (!domestic && !Hooks.isOversea74332() && !Hooks.isCnLegacy63599()) return
        runCatching {
            val api = Class.forName("com.dragon.read.component.shortvideo.api.NsShortVideoApi", false, loader)
            val instance = api.getField("IMPL").get(null) ?: error("短视频服务未初始化")
            val native = api.getMethod("getVideoFeedFastPlayManager").invoke(instance) ?: error("首帧预播管理器不存在")
            val start = PreplayOverlayOwnership.startMethod(native.javaClass) ?: error("首帧预播入口不唯一")
            reset()
            manager = native
            module.hook(start).setId("preplayOverlayStart")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val container = chain.getArg(1) as? FrameLayout
                    val begin = Runnable {
                        reset()
                        if (container != null && Hooks.isOversea74332() && isPreviewSlot(container)) {
                            preview = WeakReference(container)
                        }
                    }
                    if (Looper.myLooper() == Looper.getMainLooper()) begin.run() else main.post(begin)
                    chain.proceed()
                })
            val player = Class.forName(playerName, false, loader)
            val callbacks = player.declaredMethods.filter {
                val progress = it.name in setOf("onCurrentPlaybackTimeUpdate", "onPlaybackStateChanged")
                it.name in setOf("onPrepare", "onRenderStart", "onVideoSecondFrame", "onFirstAVSyncFrame", "onCurrentPlaybackTimeUpdate", "onPlaybackStateChanged") &&
                    !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                    it.parameterTypes.map { type -> type.name } == if (progress)
                        listOf("com.ss.ttvideoengine.TTVideoEngine", "int") else listOf("com.ss.ttvideoengine.TTVideoEngine")
            }
            require(callbacks.isNotEmpty()) { "原生首帧回调未查询到" }
            callbacks.forEachIndexed { index, method ->
                module.hook(method).setId("preplayOverlayFrame_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val result = chain.proceed()
                        val owner = chain.thisObject
                        val target = chain.getArg(0)
                        if (method.name == "onPrepare") {
                            val invalidate = Runnable { rendered.entries.removeAll { it.value.player.get() === owner } }
                            if (Looper.myLooper() == Looper.getMainLooper()) invalidate.run() else main.post(invalidate)
                        } else {
                            val frame = runCatching {
                                if (!Hooks.gMasterOn || method.parameterCount == 2 && (target == null || !progressed(target))) null
                                else capture(owner, target)
                            }.onFailure { LogUtil.warn("首帧预播证据采集跳过: ${it.javaClass.simpleName}: ${it.message}") }.getOrNull()
                            if (frame != null) {
                                if (Looper.myLooper() == Looper.getMainLooper()) frameReady(frame) else main.post { frameReady(frame) }
                            }
                        }
                        result
                    })
            }
            LogUtil.info("首帧预播残留保护已安装 | manager=${native.javaClass.name} | start=${start.name} | handoff=before-draw | callbacks=${callbacks.map { it.name }}")
        }.onFailure { LogUtil.error("首帧预播残留保护未安装", it) }
    }

    private fun capture(player: Any?, target: Any?): Frame? {
        if (!Hooks.gMasterOn || player == null || target == null || engine(player) !== target) return null
        val identity = CommentTargetPolicy.boundIdentity(player) ?: return null
        val key = mediaKey(target) ?: return null
        val surface = call(player, "getSurfaceHolder") ?: return null
        val renderer = call(surface, "getView") as? View ?: return null
        if (!PreplayOverlayOwnership.isRenderer(renderer)) return null
        return Frame(WeakReference(player), WeakReference(target), WeakReference(renderer), key, identity)
    }

    private fun validFrame(frame: Frame, view: View): Boolean {
        val owner = frame.player.get() ?: return false
        val target = frame.engine.get() ?: return false
        return frame.renderer.get() === view && CommentTargetPolicy.boundIdentity(owner) == frame.identity &&
            engine(owner) === target && mediaKey(target) == frame.key &&
            call(owner, "getSurfaceHolder")?.let { call(it, "getView") } === view
    }

    private fun frameReady(frame: Frame) {
        if (!Hooks.gMasterOn) return
        runCatching {
            val renderer = frame.renderer.get() ?: return
            if (!validFrame(frame, renderer)) return
            rendered[renderer] = frame
            schedule()
        }.onFailure { LogUtil.warn("首帧预播残留校验失败: ${it.javaClass.simpleName}: ${it.message}") }
    }

    private fun validActivity(activity: Activity): Boolean = Hooks.gMasterOn && Hooks.gUiActive &&
        activity === Hooks.gCurrentActivity && !activity.isFinishing && !activity.isDestroyed

    private fun isPreviewSlot(view: View): Boolean = Hooks.viewEntryName(view) == "fl_pre_play_container"

    private fun findPreviewSibling(decor: View): FrameLayout? {
        for (renderer in rendered.keys.toList()) {
            if (renderer.rootView !== decor) continue
            val content = generateSequence(renderer) { it.parent as? View }
                .firstOrNull { Hooks.viewEntryName(it) == "fragment_frame" } ?: continue
            val root = content.parent as? FrameLayout ?: continue
            if (Hooks.viewEntryName(root) != "root_layout") continue
            val slot = (0 until root.childCount).mapNotNull { root.getChildAt(it) as? FrameLayout }
                .singleOrNull(::isPreviewSlot) ?: continue
            preview = WeakReference(slot)
            return slot
        }
        return null
    }

    private fun overlayContainers(activity: Activity): List<FrameLayout> {
        val native = manager ?: return emptyList()
        val overseas = Hooks.isOversea74332()
        val decor = activity.window.decorView
        val known = if (overseas) preview?.get()?.takeIf { it.rootView === decor && isPreviewSlot(it) } else null
        if (known != null) return listOfNotNull(known.takeIf { PreplayOverlayOwnership.hasPreview(it, true) })
        val fields = PlaybackReflectionCache.weakReferenceFields(native.javaClass)
        if (!overseas && fields.size == 1) {
            val field = fields.single()
            val container = runCatching {
                field.isAccessible = true
                (field.get(native) as? WeakReference<*>)?.get() as? FrameLayout
            }.getOrNull() ?: return emptyList()
            return if (container.rootView === decor && PreplayOverlayOwnership.hasPreview(container, false))
                listOf(container) else emptyList()
        }
        val candidates = fields.mapNotNull { field ->
            runCatching {
                field.isAccessible = true
                ((field.get(if (Modifier.isStatic(field.modifiers)) null else native) as? WeakReference<*>)?.get() as? FrameLayout)
            }.getOrNull()
        }.distinct().filter { container ->
            container.rootView === decor && (!overseas || isPreviewSlot(container))
        }
        if (overseas && candidates.isEmpty()) {
            return listOfNotNull(findPreviewSibling(decor)?.takeIf { PreplayOverlayOwnership.hasPreview(it, true) })
        }
        if (overseas && candidates.size == 1) preview = WeakReference(candidates.single())
        return candidates.filter { PreplayOverlayOwnership.hasPreview(it, overseas) }
    }

    fun schedule() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { schedule() }
            return
        }
        if (!Hooks.gMasterOn || !Hooks.gUiActive || rendered.isEmpty()) return
        val activity = Hooks.gCurrentActivity ?: return
        if (!validActivity(activity)) return
        if (overlayContainers(activity).isEmpty()) {
            pending[activity]?.close()
            return
        }
        if (repairSafely(activity, "frame-ready")) {
            pending[activity]?.close()
            return
        }
        val decor = activity.window.decorView
        if (pending.containsKey(activity) || !decor.isAttachedToWindow || !decor.viewTreeObserver.isAlive) return
        val guard = DrawGuard(activity, decor)
        pending[activity] = guard
        guard.attach()
    }

    fun onHolderRebound(holder: Any) {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        val page = Hooks.shortVideoHolderRoot(holder)
        rendered.entries.removeAll { page != null && PreplayOverlayOwnership.contains(page, it.key) }
        if (rendered.isEmpty()) pending.values.toList().forEach { it.close() }
    }

    fun onUiStopped() {
        if (Looper.myLooper() == Looper.getMainLooper()) pending.values.toList().forEach { it.close() }
    }

    private fun repairSafely(activity: Activity, source: String): Boolean = runCatching {
        if (!validActivity(activity) || !activity.hasWindowFocus() || activity.isInPictureInPictureMode ||
            activity.isInMultiWindowMode || Hooks.gCommentDialogShowing) return false
        repair(activity, source)
    }.onFailure {
        LogUtil.warn("首帧预播残留清理跳过: ${it.javaClass.simpleName}: ${it.message}")
    }.getOrDefault(false)

    private fun repair(activity: Activity, source: String): Boolean {
        val holder = Hooks.currentCommentHolder() ?: return false
        val page = Hooks.shortVideoHolderRoot(holder) ?: return false
        val identity = Hooks.commentVideoIdentity(holder) ?: return false
        val candidates = rendered.entries.filter { (view, frame) ->
            frame.identity == identity && validFrame(frame, view) &&
                PreplayOverlayOwnership.contains(page, view) && PreplayOverlayOwnership.majorityVisible(view)
        }
        val active = candidates.singleOrNull()?.key ?: return false
        val container = overlayContainers(activity).filter { candidate ->
            candidate !== page && !PreplayOverlayOwnership.contains(page, candidate)
        }.singleOrNull() ?: return false
        var removed = false
        Hooks.internalViewMutation {
            val count = PreplayOverlayOwnership.removeTransferred(container, active, page, Hooks.isOversea74332())
            if (count > 0) {
                removed = true
                LogUtil.incr("preplayStaleRendererRemoved")
                LogUtil.info("已清理首帧预播残留 | count=$count | container=${Hooks.viewEntryName(container)} | active=${active.javaClass.name} | handoff=$source | 不释放当前播放器")
            }
        }
        return removed
    }
}
