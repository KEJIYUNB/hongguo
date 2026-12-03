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
    private class Frame(val holder: WeakReference<Any>, val identity: CommentVideoIdentity)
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

    private fun call(owner: Any, name: String): Any? = owner.javaClass.getMethod(name).apply {
        isAccessible = true
    }.invoke(owner)

    private fun reset() {
        pending.values.toList().forEach { it.close() }
        rendered.clear()
    }

    fun install(module: MainHook, loader: ClassLoader, playerName: String) {
        if (Hooks.gPkg != "com.phoenix.read" || Hooks.gTargetVersionCode != 74767L) return
        runCatching {
            val api = Class.forName("com.dragon.read.component.shortvideo.api.NsShortVideoApi", false, loader)
            val instance = api.getField("IMPL").get(null) ?: error("短视频服务未初始化")
            val native = api.getMethod("getVideoFeedFastPlayManager").invoke(instance) ?: error("首帧预播管理器不存在")
            val start = PreplayOverlayOwnership.startMethod(native.javaClass) ?: error("首帧预播入口不唯一")
            manager = native
            module.hook(start).setId("preplayOverlayStart")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    if (Looper.myLooper() == Looper.getMainLooper()) reset() else main.post { reset() }
                    chain.proceed()
                })
            val player = Class.forName(playerName, false, loader)
            val callbacks = player.declaredMethods.filter {
                it.name in setOf("onRenderStart", "onVideoSecondFrame", "onFirstAVSyncFrame") &&
                    !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                    it.parameterTypes.map { type -> type.name } == listOf("com.ss.ttvideoengine.TTVideoEngine")
            }
            require(callbacks.isNotEmpty()) { "原生首帧回调未查询到" }
            callbacks.forEachIndexed { index, method ->
                module.hook(method).setId("preplayOverlayFrame_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val result = chain.proceed()
                        if (Looper.myLooper() == Looper.getMainLooper()) frameReady(chain.thisObject)
                        else {
                            val owner = WeakReference(chain.thisObject)
                            main.post { owner.get()?.let(::frameReady) }
                        }
                        result
                    })
            }
            LogUtil.info("首帧预播残留保护已安装 | manager=${native.javaClass.name} | start=${start.name} | handoff=before-draw | callbacks=${callbacks.map { it.name }}")
        }.onFailure { LogUtil.error("首帧预播残留保护未安装", it) }
    }

    private fun frameReady(player: Any) {
        if (!Hooks.gMasterOn) return
        runCatching {
            val surface = call(player, "getSurfaceHolder") ?: return
            val renderer = call(surface, "getView") as? View ?: return
            if (!PreplayOverlayOwnership.isRenderer(renderer)) return
            val owners = Hooks.shortVideoHolderSnapshot().map { it.first }.filter { holder ->
                Hooks.shortVideoHolderRoot(holder)?.let { PreplayOverlayOwnership.contains(it, renderer) } == true
            }
            val holder = owners.singleOrNull() ?: return
            val identity = Hooks.commentVideoIdentity(holder) ?: return
            rendered[renderer] = Frame(WeakReference(holder), identity)
            schedule()
        }.onFailure { LogUtil.warn("首帧预播残留校验失败: ${it.javaClass.simpleName}: ${it.message}") }
    }

    private fun validActivity(activity: Activity): Boolean = Hooks.gMasterOn && Hooks.gUiActive &&
        activity === Hooks.gCurrentActivity && !activity.isFinishing && !activity.isDestroyed

    fun schedule() {
        if (Looper.myLooper() != Looper.getMainLooper() || !Hooks.gMasterOn || !Hooks.gUiActive || rendered.isEmpty()) return
        val activity = Hooks.gCurrentActivity ?: return
        if (!validActivity(activity)) return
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
        rendered.entries.removeAll { it.value.holder.get() === holder }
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
            frame.holder.get() === holder && frame.identity == identity &&
                PreplayOverlayOwnership.contains(page, view) && PreplayOverlayOwnership.majorityVisible(view)
        }
        val active = candidates.singleOrNull()?.key ?: return false
        val native = manager ?: return false
        val containers = native.javaClass.declaredFields.filter {
            WeakReference::class.java.isAssignableFrom(it.type)
        }.mapNotNull { field ->
            runCatching {
                field.isAccessible = true
                ((field.get(if (Modifier.isStatic(field.modifiers)) null else native) as? WeakReference<*>)?.get() as? FrameLayout)
            }.getOrNull()
        }.distinct().filter { it.rootView === activity.window.decorView }
        val container = containers.filter { candidate ->
            candidate !== page && !PreplayOverlayOwnership.contains(page, candidate) &&
                (0 until candidate.childCount).any { PreplayOverlayOwnership.isRenderer(candidate.getChildAt(it)) }
        }.singleOrNull() ?: return false
        var removed = false
        Hooks.internalViewMutation {
            if (PreplayOverlayOwnership.removeTransferred(container, active, page) > 0) {
                removed = true
                LogUtil.incr("preplayStaleRendererRemoved")
                LogUtil.info("已清理首帧预播残留 | container=${Hooks.viewEntryName(container)} | active=${active.javaClass.name} | handoff=$source | 不释放当前播放器")
            }
        }
        return removed
    }
}
