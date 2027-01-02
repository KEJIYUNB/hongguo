package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object FullscreenComment {
    const val ACTIVITY = "com.dragon.read.component.shortvideo.impl.fullscreen.ShortSeriesLandActivity"
    private const val VIDEO = "com.dragon.read.component.shortvideo.impl.fullscreen."
    private data class Contract(val base: String, val registry: String, val cn: Boolean)
    private class Access(val registry: Field, val provider: Field, val video: Method, val request: FullscreenCommentRequest, val blocked: Method)
    internal class Target(holder: Any, val identity: CommentVideoIdentity) {
        val holder = WeakReference(holder)
    }
    private val holders = WeakHashMap<Any, Access>()
    private val main = Handler(Looper.getMainLooper())
    private var lock: Any? = null
    private var lockField: Field? = null
    private var accepted: Target? = null
    private var acceptedAt = 0L
    private var installed = false
    private var openingHelper: Any? = null
    private val requestedHelpers = WeakHashMap<Any, Target>()

    fun isFullscreenActivity(activity: Activity?): Boolean = activity?.javaClass?.name == ACTIVITY

    private fun contract(): Contract? = when {
        Hooks.gPkg == "com.phoenix.read" && Hooks.gTargetVersionCode == CnHost.CODE -> Contract("com.dragon.read.component.shortvideo.impl.v2.view.holder.a", "fy4.a", true)
        Hooks.gPkg == "com.phoenix.read.oversea.gp" && Hooks.gTargetVersionCode == 74332L -> Contract("x35.a", "qm4.a", false)
        else -> null
    }

    fun available(): Boolean = installed

    fun install(module: MainHook, loader: ClassLoader) {
        installed = false
        val contract = contract() ?: return
        runCatching {
            val type = Class.forName(VIDEO + if (contract.cn) "s1" else "i", false, loader)
            val base = generateSequence(type) { it.superclass }.single { it.name == contract.base }
            val registry = base.getDeclaredField("i").apply {
                require(!Modifier.isStatic(modifiers) && this.type.name == contract.registry)
                isAccessible = true
            }
            val registryBase = Class.forName(if (contract.cn) "pv4.a" else "lk4.a", false, loader)
            require(registry.type.isAssignableFrom(registryBase))
            val provider = registryBase.getDeclaredField("g").apply { isAccessible = true }
            val video = provider.type.getMethod("getVideoData").apply { require(returnType.name == CommentTargetPolicy.DATA_CLASS) }
            val request = FullscreenCommentRequest.resolve(type, registryBase, provider.type, contract.cn)
            val lockType = Class.forName(VIDEO + if (contract.cn) "u0" else "h", false, loader)
            val lockCompanion = Class.forName(lockType.name + "\$a", false, loader)
            val lockGetter = lockCompanion.getDeclaredMethod("a").apply {
                require(Modifier.isStatic(modifiers) && returnType == lockType)
                isAccessible = true
            }
            lock = lockGetter.invoke(null)
            lockField = lockType.getDeclaredField("a").apply { require(this.type == Boolean::class.javaPrimitiveType); isAccessible = true }
            val blocked = type.getMethod(if (contract.cn) "F3" else "g3").apply {
                require(returnType == Boolean::class.javaPrimitiveType)
                isAccessible = true
            }
            val access = Access(registry, provider, video, request, blocked)
            val helperType = Class.forName("com.dragon.read.component.shortvideo.impl.rightview.comment.CommentDialogHelper", false, loader)
            val show = helperType.declaredMethods.single { it.name == "onShowCommentDialog" && it.parameterCount == 3 }
            val vm = Class.forName("com.dragon.community.kmp_video_comment.VideoCommentListViewModel", false, loader)
            val param = vm.getDeclaredField("a").apply {
                require(this.type.name == if (contract.cn) "uv2.c" else "ro2.c")
                isAccessible = true
            }
            val series = param.type.getDeclaredField("a").apply { require(this.type == String::class.java); isAccessible = true }
            val vid = param.type.getDeclaredField("b").apply { require(this.type == String::class.java); isAccessible = true }
            val autoEditor = vm.getDeclaredMethod(if (contract.cn) "k2" else "G2").apply { require(returnType == Void.TYPE) }
            for (name in listOf("onBind", "onAppear", "release")) {
                val method = type.declaredMethods.single { it.name == name &&
                    (if (name == "onBind") it.parameterTypes.contentEquals(arrayOf(Any::class.java, Integer.TYPE)) else it.parameterCount == 0) }
                module.hook(method).setId("fullscreenComment_$name").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val result = chain.proceed()
                        if (Looper.myLooper() == Looper.getMainLooper()) {
                            if (name == "release") holders.remove(chain.thisObject) else holders[chain.thisObject] = access
                        }
                        result
                    })
            }
            module.hook(show).setId("fullscreenComment_nativeRequest").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    if (Looper.myLooper() == Looper.getMainLooper() && openingHelper !== chain.thisObject)
                        requestedHelpers.remove(chain.thisObject)
                    chain.proceed()
                })
            module.hook(autoEditor).setId("fullscreenComment_autoEmptyEditor").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val args = param.get(chain.thisObject)
                    val owned = if (args != null && Looper.myLooper() == Looper.getMainLooper()) requestedHelpers.entries.any { (helper, target) ->
                        val holder = target.holder.get()
                        val current = holder?.let { holders[it] }
                        val registryValue = holder?.let { current?.registry?.get(it) }
                        val owner = Hooks.gCurrentActivity
                        target.identity.seriesId == series.get(args) && target.identity.vid == vid.get(args) &&
                            holder != null && current != null && registryValue != null && owner != null &&
                            isFullscreenActivity(owner) && Hooks.doubleTapCommentEnabledForCurrentPage() &&
                            CommentTargetPolicy.boundIdentity(holder) == target.identity && root(holder, owner) != null &&
                            current.request.ownedBy(helper, registryValue, owner) &&
                            (openingHelper === helper || current.request.isShowing(helper)) && current.request.ownsListParameter(helper, args)
                    } else false
                    if (!owned) chain.proceed() else {
                        LogUtil.info("全屏双击评论仅浏览列表 | 已阻止当前视频空列表自动唤起编辑器 | 手动输入不受影响")
                        null
                    }
                })
            installed = true
            LogUtil.info("全屏双击评论已安装 | selectedControl=true | hostCallback=signature | openAfterUp=true | autoEditor=false | resizeLifecycle=native")
        }.onFailure { LogUtil.error("全屏双击评论入口未安装，不使用竖屏旧页面兜底", it) }
    }

    private fun activity(): Activity? = Hooks.gCurrentActivity?.takeIf {
        installed && isFullscreenActivity(it) && Hooks.doubleTapCommentEnabledForCurrentPage() &&
            !it.isFinishing && !it.isDestroyed && it.hasWindowFocus() &&
            !it.isInPictureInPictureMode && !it.isInMultiWindowMode
    }

    private fun root(holder: Any, activity: Activity): View? = Hooks.shortVideoHolderRoot(holder)?.takeIf {
        it.isAttachedToWindow && it.isShown && it.width > 0 && it.height > 0 && it.rootView === activity.window.decorView
    }

    fun snapshot(): Target? {
        if (Looper.myLooper() != Looper.getMainLooper()) return null
        val activity = activity() ?: return null
        if (lockField?.getBoolean(lock) != false) return null
        val pages = holders.keys.toList().mapNotNull { holder ->
            val view = root(holder, activity) ?: return@mapNotNull null
            val rect = Rect()
            if (!view.getGlobalVisibleRect(rect) || scrolling(view) || holders[holder]?.blocked?.invoke(holder) != false) return@mapNotNull null
            CommentPage(holder, rect.width().toLong() * rect.height(), view.width.toLong() * view.height)
        }
        val holder = CommentTargetPolicy.currentPage(pages) ?: return null
        val identity = CommentTargetPolicy.boundIdentity(holder) ?: return null
        return Target(holder, identity)
    }

    private fun scrolling(view: View): Boolean {
        var node: View? = view
        repeat(32) {
            val current = node ?: return false
            if (generateSequence<Class<*>>(current.javaClass) { it.superclass }.any {
                it.name == "androidx.recyclerview.widget.RecyclerView" || it.name == "androidx.viewpager2.widget.ViewPager2"
            }) {
                val state = current.javaClass.getMethod("getScrollState").invoke(current) as? Int ?: return true
                if (state != 0) return true
            }
            node = current.parent as? View
        }
        return true
    }

    fun nativeGestureBlocked(): Boolean {
        if (!installed || !isFullscreenActivity(Hooks.gCurrentActivity)) return false
        if (lockField?.getBoolean(lock) != false) return true
        val activity = activity() ?: return true
        return holders.entries.any { (holder, access) -> root(holder, activity) != null && access.blocked.invoke(holder) == true }
    }

    fun isCurrent(target: Target?): Boolean {
        val holder = target?.holder?.get() ?: return false
        val current = snapshot() ?: return false
        return current.holder.get() === holder && target.identity == current.identity
    }

    fun postOpen(target: Target) {
        main.post {
            if (isCurrent(target)) {
                val submitted = open()
                LogUtil.incr(if (submitted) "fullscreenDoubleTapRequestOK" else "fullscreenDoubleTapRequestFail")
            }
        }
    }

    fun open(): Boolean {
        if (PlayerLayoutEditor.blocksPlaybackGestures()) return false
        if (Looper.myLooper() != Looper.getMainLooper() || Hooks.gRightControlGesture) return false
        Hooks.refreshCommentDialogState()
        if (Hooks.gCommentDialogShowing) return false
        val target = snapshot() ?: return false
        val holder = target.holder.get() ?: return false
        val access = holders[holder] ?: return false
        val registry = access.registry.get(holder) ?: return false
        if (!access.provider.declaringClass.isInstance(registry)) return false
        val provider = access.provider.get(registry) ?: return false
        if (CommentTargetPolicy.identity(access.video.invoke(provider)) != target.identity) return false
        val activity = activity() ?: return false
        val prepared = access.request.prepare(holder, registry, provider, activity) ?: run {
            LogUtil.warn("全屏评论未请求 | 原生当前选中控件缺失或与本窗口视频不一致，不改用旁路旧组件")
            return false
        }
        val now = SystemClock.uptimeMillis()
        if (accepted?.holder?.get() === holder && accepted?.identity == target.identity &&
            now - acceptedAt in 0L..350L && Hooks.gCommentDialogClosedAt < acceptedAt) return true
        if (!Hooks.gCommentOpenInFlight.compareAndSet(false, true)) return true
        return try {
            val data = access.video.invoke(provider) ?: return false
            if (!isCurrent(target) || access.registry.get(holder) !== registry || access.provider.get(registry) !== provider ||
                CommentTargetPolicy.identity(data) != target.identity || !access.request.current(prepared, holder, registry, provider, activity)) return false
            requestedHelpers[prepared.helper] = target
            val previous = openingHelper
            openingHelper = prepared.helper
            try {
                access.request.show(prepared)
            } finally {
                openingHelper = previous
            }
            accepted = target
            acceptedAt = now
            Hooks.gLastDoubleTapCommentAt = now
            Hooks.gSuppressDoubleTapLikeUntil = maxOf(Hooks.gSuppressDoubleTapLikeUntil, now + 1500L)
            Hooks.gResidualTapPauseMuteUntil = maxOf(Hooks.gResidualTapPauseMuteUntil, now + 1600L)
            val shown = access.request.isShowing(prepared)
            if (shown) Hooks.syncCommentDialogState(prepared.helper)
            LogUtil.info("全屏当前选中评论控件入口已调用 | vid=${target.identity.vid} | selected=${prepared.component.javaClass.name} | browseOnly=true | resizeLifecycle=native | dialogShowing=$shown")
            if (!shown) {
                val owner = WeakReference(activity)
                val helper = WeakReference(prepared.helper)
                main.postDelayed({
                    if (!Hooks.doubleTapCommentEnabledForCurrentPage() || Hooks.gCurrentActivity !== owner.get() ||
                        accepted !== target || target.holder.get()?.let {
                        CommentTargetPolicy.boundIdentity(it) == target.identity
                    } != true) return@postDelayed
                    val currentHelper = helper.get() ?: return@postDelayed
                    Hooks.syncCommentDialogState(currentHelper)
                    if (!Hooks.gCommentDialogShowing) LogUtil.warn("全屏评论服务已调用但未观察到弹层显示 | 可能原生禁评或数据未就绪 | vid=${target.identity.vid}")
                }, 1500L)
            }
            true
        } catch (error: Throwable) {
            requestedHelpers.remove(prepared.helper)
            LogUtil.error("全屏当前视频评论请求失败，不回退其他页面", error)
            false
        } finally { Hooks.gCommentOpenInFlight.set(false) }
    }
}
