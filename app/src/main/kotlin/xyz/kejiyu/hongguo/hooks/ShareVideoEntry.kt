package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.ArrayList
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object ShareVideoEntry {
    private const val VIDEO = "com.dragon.read.component.shortvideo.impl."
    private const val MORE = VIDEO + "moredialog."
    private const val KMP = "com.dragon.read.kmp.share.panel.KmpWebSharePanelDialog"
    private const val LEGACY = "com.dragon.read.base.share2.view.ShortSeriesSharePanelDialog"
    private const val CONTROLLER = "com.dragon.read.kmp.share.business.series.VideoPlayerSharePanelController"
    private const val ENGINE_QUALITY = "com.ss.ttvideoengine.Resolution"
    private const val TAG = "KEJIYU_CURRENT_SERIES_DOWNLOAD"
    private val opening = ThreadLocal<Boolean>()
    private val panelOwners = java.util.WeakHashMap<Dialog, CommentVideoIdentity>()

    private class Page(val holder: Any, val identity: CommentVideoIdentity, val adapter: Any, val title: String)
    private class Action(val item: Any, val method: Method, val index: Int) {
        fun open(source: View) {
            if (method.parameterCount == 2) method.invoke(item, index, source) else method.invoke(item, source)
        }
    }

    private fun read(owner: Any, name: String): Any? {
        for (type in generateSequence(owner.javaClass as Class<*>?) { it.superclass }) {
            val field = type.declaredFields.firstOrNull { it.name == name && !Modifier.isStatic(it.modifiers) } ?: continue
            field.isAccessible = true
            return field.get(owner)
        }
        return null
    }

    private fun call(owner: Any, name: String): Any? = owner.javaClass.getMethod(name).apply { isAccessible = true }.invoke(owner)

    private fun activity(context: Context): Activity? {
        var current = context
        repeat(12) {
            val next = current
            if (next is Activity) return next
            if (next !is ContextWrapper) return null
            current = next.baseContext
        }
        return null
    }

    private fun current(activity: Activity): Page? {
        if (!Hooks.gMasterOn || activity !== Hooks.gCurrentActivity || activity.isDestroyed || activity.isFinishing) return null
        val holder = Hooks.currentCommentHolder() ?: return null
        val identity = Hooks.commentVideoIdentity(holder) ?: return null
        if (identity.seriesId.isBlank() || identity.vid.isBlank()) return null
        val root = Hooks.shortVideoHolderRoot(holder) ?: return null
        if (!root.isAttachedToWindow || !root.isShown || root.rootView !== activity.window.decorView) return null
        val overseas = Hooks.isOversea74332()
        val adapterBase = VIDEO + if (overseas) "v2.view.adapter.a" else "v2.view.adapter.AbsDataAdapter"
        for (node in generateSequence(root) { it.parent as? View }.take(18)) {
            if (generateSequence(node.javaClass as Class<*>?) { it.superclass }.none { it.name == "androidx.recyclerview.widget.RecyclerView" }) continue
            val adapter = call(node, "getAdapter") ?: continue
            if (generateSequence(adapter.javaClass as Class<*>?) { it.superclass }.none { it.name == adapterBase }) continue
            if (call(adapter, if (overseas) "Q0" else "V0") !== holder) continue
            val data = call(adapter, if (overseas) "m0" else "N") ?: return null
            val actual = CommentTargetPolicy.identity(data) ?: return null
            if (!identity.matches(actual)) return null
            val title = (read(data, "seriesName") as? String)?.trim().orEmpty().ifBlank { "当前短剧" }
            return Page(holder, identity, adapter, title)
        }
        return null
    }

    private fun nativeAction(page: Page, loader: ClassLoader): Action? {
        val detail = call(page.holder, "e") ?: return null
        if (read(detail, "canShowDownloadIcon") != true) return null
        val type = read(detail, "videoContentType") ?: return null
        val data = call(page.adapter, if (Hooks.isOversea74332()) "m0" else "N") ?: return null
        val config = read(data, "videoDetailData")?.let { read(it, "downloadConfig") }
        if (config != null && read(config, "canDownload") != true) return null
        val service = Class.forName(VIDEO + "HGSeriesPanelServiceImpl", false, loader)
        val add = service.declaredMethods.singleOrNull { method ->
            val p = method.parameterTypes
            method.name == "tryAddDownloadAction" && method.returnType == Void.TYPE && p.size == 4 &&
                p[0] == ArrayList::class.java && p[1] == ArrayList::class.java && p[2].isInstance(page.adapter) && p[3].isInstance(type)
        } ?: return null
        val first = ArrayList<Any>()
        val second = ArrayList<Any>()
        add.invoke(service.getDeclaredConstructor().newInstance(), first, second, page.adapter, type)
        val entry = (first.withIndex() + second.withIndex()).singleOrNull { it.value.javaClass.name == MORE + "action.f" } ?: return null
        val item = entry.value
        if (read(item, "k") !== page.adapter) return null
        val method = if (Hooks.isOversea74332()) item.javaClass.getDeclaredMethod("d", View::class.java)
            else item.javaClass.getDeclaredMethod("d", Integer.TYPE, View::class.java)
        if (Modifier.isStatic(method.modifiers) || method.returnType != Void.TYPE) return null
        return Action(item, method.apply { isAccessible = true }, entry.index)
    }

    internal fun attachButton(parent: LinearLayout, before: Int, click: (View) -> Unit): TextView {
        val old = parent.findViewWithTag<TextView>(TAG)
        if (old != null) {
            old.setOnClickListener { click(it) }
            return old
        }
        val ctx = parent.context
        val palette = Hooks.panelPalette(ctx)
        val horizontal = parent.orientation == LinearLayout.HORIZONTAL
        val button = PanelUi.text(ctx, "下载视频", 14f, palette.text, true).apply {
            tag = TAG
            gravity = Gravity.CENTER
            isFocusable = true
            contentDescription = "下载视频，打开当前短剧的画质与选集"
            background = PanelUi.ripple(ctx, palette.accentSoft, 15f, palette)
            minimumHeight = PanelUi.dp(ctx, 48f)
            val side = PanelUi.dp(ctx, 14f)
            setPadding(side, 0, side, 0)
            setOnClickListener { click(it) }
        }
        val params = LinearLayout.LayoutParams(if (horizontal) -2 else -1, -2).apply {
            val inset = PanelUi.dp(ctx, if (horizontal) 6f else 14f)
            setMargins(inset, 0, inset, if (horizontal) 0 else PanelUi.dp(ctx, 6f))
        }
        parent.addView(button, before.coerceIn(0, parent.childCount), params)
        return button
    }

    private fun mount(dialog: Dialog, loader: ClassLoader) {
        val decor = dialog.window?.decorView ?: return
        val owner = activity(dialog.context) ?: Hooks.gCurrentActivity ?: return
        val entered = Hooks.currentCommentHolder()?.let { Hooks.commentVideoIdentity(it) } ?: return
        fun bind() {
            if (!dialog.isShowing || !decor.isAttachedToWindow) return
            val page = current(owner) ?: return
            if (!entered.matches(page.identity)) return
            if (dialog.javaClass.name == KMP && panelOwners[dialog]?.matches(page.identity) != true) return
            val overseas = Hooks.isOversea74332()
            val names = when (dialog.javaClass.name) {
                KMP -> listOf(if (overseas) "cnf" else "cng")
                LEGACY -> listOf("i7a")
                MORE + "ShortSeriesMorePanelDialogImmersive" -> listOf(if (overseas) "embedded_share_row_container" else "dcz")
                else -> listOf(if (overseas) "tv_share_title" else "kbg", if (overseas) "rv_share_icon" else "hqd")
            }
            val anchor = names.firstNotNullOfOrNull { name ->
                val id = decor.resources.getIdentifier(name, "id", Hooks.gPkg)
                if (id == 0) null else decor.findViewById<View>(id)?.takeIf { it.isShown }
            } ?: return
            val action: (View) -> Unit = { button ->
                runCatching { prompt(owner, page, dialog, button, loader) }.onFailure {
                    LogUtil.warn("分享下载入口不可用: ${it.javaClass.simpleName}")
                    toast(owner, "暂时无法打开红果的下载选集")
                }
            }
            val parent = anchor.parent
            if (dialog.javaClass.name == KMP && (parent !is LinearLayout || parent.orientation != LinearLayout.VERTICAL ||
                    Hooks.viewEntryName(parent) != "root_view" || anchor !is android.widget.FrameLayout)) return
            if (parent is LinearLayout) {
                val offset = if (parent.orientation == LinearLayout.HORIZONTAL) parent.indexOfChild(anchor) + 1 else parent.childCount
                attachButton(parent, offset, action)
            } else if (dialog.javaClass.name == LEGACY) {
                val group = parent as? ViewGroup ?: return
                val frame = group.parent as? ViewGroup ?: return
                val holder = frame.parent as? android.widget.FrameLayout ?: return
                if (holder.childCount != 1 || holder.getChildAt(0) !== frame) return
                val wrapper = LinearLayout(owner).apply { orientation = LinearLayout.VERTICAL }
                val old = frame.layoutParams
                holder.removeView(frame)
                try {
                    wrapper.addView(frame, LinearLayout.LayoutParams(-1,0,1f))
                    attachButton(wrapper, 1, action)
                    holder.addView(wrapper, old)
                } catch (e: Exception) {
                    wrapper.removeView(frame)
                    holder.removeView(wrapper)
                    holder.addView(frame, old)
                    throw e
                }
            } else return
            LogUtil.info("当前短剧下载入口已挂载 | panel=${dialog.javaClass.simpleName}")
        }
        decor.post {
            runCatching { bind() }.onFailure { LogUtil.warn("分享面板匹配失败: ${it.javaClass.simpleName}") }
        }
    }

    private fun toast(activity: Activity, text: String) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()

    private fun prompt(owner: Activity, page: Page, dialog: Dialog, button: View, loader: ClassLoader) {
        if (!dialog.isShowing || !button.isAttachedToWindow) return
        val next = current(owner) ?: return
        if (next.holder !== page.holder || next.adapter !== page.adapter || !page.identity.matches(next.identity)) {
            return toast(owner, "当前视频已切换，请重新点分享")
        }
        val detail = runCatching { call(page.holder, "e") }.getOrNull()
        runCatching {
            ShareDownloadFlow.open(owner, page.title, page.identity.seriesId, page.identity.vid, detail, loader,
                {
                    dialog.isShowing && current(owner)?.let {
                        it.holder === page.holder && it.adapter === page.adapter && page.identity.matches(it.identity)
                    } == true
                },
                { if (dialog.isShowing) dialog.dismiss() })
        }.onFailure {
            LogUtil.warn("保存到相册入口失败: ${it.javaClass.simpleName}")
            toast(owner, "暂时无法打开保存面板")
        }
    }

    fun install(module: MainHook, loader: ClassLoader) {
        val cn = Hooks.gPkg == "com.phoenix.read" && Hooks.gTargetVersionCode == CnHost.CODE
        if (!cn && !Hooks.isOversea74332()) return
        if (cn) listOf("android.app.Activity", "androidx.activity.ComponentActivity", "androidx.fragment.app.FragmentActivity")
            .forEachIndexed { index, name ->
                runCatching {
                    val type = Class.forName(name, false, loader)
                    val result = type.getDeclaredMethod("onActivityResult",
                        Integer.TYPE, Integer.TYPE, android.content.Intent::class.java)
                    module.hook(result).setId("shareSaveTreeResult" + index).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(XposedInterface.Hooker { chain ->
                            runCatching {
                                val args = chain.args.toTypedArray()
                                ShareDownloadFlow.onActivityResult(chain.thisObject as? Activity,
                                    (args.getOrNull(0) as? Number)?.toInt() ?: -1,
                                    (args.getOrNull(1) as? Number)?.toInt() ?: Activity.RESULT_CANCELED,
                                    args.getOrNull(2) as? android.content.Intent)
                            }.onFailure { LogUtil.warn("保存目录结果处理失败: ${it.javaClass.simpleName}") }
                            chain.proceed()
                        })
                }.onFailure { LogUtil.warn("保存目录选择器对接跳过 $name: ${it.javaClass.simpleName}") }
            }
        if (cn) runCatching {
            val controller = Class.forName(CONTROLLER, false, loader)
            val show = controller.getDeclaredMethod("b")
            check(show.returnType == Void.TYPE)
            module.hook(show).setId("seriesShareScope").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val previous = opening.get()
                    opening.set(true)
                    try {
                        val result = chain.proceed()
                        runCatching {
                            val wrapper = read(chain.thisObject, "e") ?: return@runCatching
                            val active = read(wrapper, "a") as? Dialog ?: return@runCatching
                            if (active.javaClass.name == KMP && Hooks.gMasterOn) {
                                val holder = Hooks.currentCommentHolder() ?: return@runCatching
                                val identity = Hooks.commentVideoIdentity(holder) ?: return@runCatching
                                if (panelOwners[active] != identity) {
                                    panelOwners[active] = identity
                                    if (active.isShowing) mount(active, loader)
                                }
                            }
                        }.onFailure { LogUtil.warn("分享窗口归属检查跳过: ${it.javaClass.simpleName}") }
                        result
                    } finally {
                        if (previous == null) opening.remove() else opening.set(previous)
                    }
                })
        }.onFailure { LogUtil.warn("视频分享场景不可用: ${it.javaClass.simpleName}") }
        val panels = mutableListOf(MORE + "ShortSeriesMorePanelDialogV2", MORE + "ShortSeriesMorePanelDialogImmersive")
        if (cn) panels.addAll(listOf(LEGACY, KMP))
        panels.forEachIndexed { index, name -> runCatching {
            val type = Class.forName(name, false, loader)
            check(Dialog::class.java.isAssignableFrom(type))
            val lifecycle = type.getDeclaredMethod(if (name == KMP) "onStart" else "show")
            module.hook(lifecycle).setId("seriesShareDownload$index").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val result = chain.proceed()
                    val dialog = chain.thisObject as? Dialog
                    if (dialog != null && Hooks.gMasterOn && (name != KMP || opening.get() == true || panelOwners.containsKey(dialog))) {
                        runCatching {
                            if (name == KMP && opening.get() == true) {
                                val current = Hooks.currentCommentHolder() ?: return@runCatching
                                panelOwners[dialog] = Hooks.commentVideoIdentity(current) ?: return@runCatching
                            }
                            mount(dialog, loader)
                        }.onFailure { LogUtil.warn("分享下载定位失败: ${it.javaClass.simpleName}") }
                    }
                    result
                })
        }.onFailure { LogUtil.warn("分享下载面板 $index 未注册: ${it.javaClass.simpleName}") } }
        ShareDownloadQuality.install(module, loader, cn)
    }
}
