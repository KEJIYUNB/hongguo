package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.Dialog
import android.content.ContentValues
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.lang.ref.WeakReference
import java.io.FileOutputStream
import java.io.IOException
import java.lang.reflect.Modifier
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import xyz.kejiyu.hongguo.LogUtil

internal object ShareDownloadFlow {
    private const val DETAIL = "com.dragon.read.component.shortvideo.data.saas.video.SaasVideoDetailModel"
    private const val VIDEO = "com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData"
    private fun fetcher(): String = if (Hooks.isOversea74332()) "b85.v" else "i95.f0"
    private fun data(): String = if (Hooks.isOversea74332()) "com.dragon.read.component.shortvideo.impl.v2.data.b" else "com.dragon.read.component.shortvideo.impl.v2.data.b"
    private const val LIMIT = 300
    private const val REFERER = "https://novelquickapp.com/"
    private const val DIR_KEY = "downloadSaveDir"
    private const val TREE_KEY = "downloadSaveTree"
    private const val REQUEST_TREE = 0x53A7
    private const val DIR_DEFAULT = "Movies/红果短剧/{title}"
    private val DIR_ROOTS = setOf("Movies", "Download", "DCIM", "Pictures", "Documents")

    private class Episode(val number: Int, val vid: String, val data: Any?)
    private class Choice(val resolution: Any, val label: String, val rank: Int, val size: Long)
    private class Fetched(val detail: Any, val models: List<Any>)
    private class Target(val number: Int, val label: String, val address: String, val backup: String, val spade: String?, val size: Long)

    private fun value(owner: Any?, name: String): Any? {
        if (owner == null) return null
        var type: Class<*>? = owner.javaClass
        while (type != null) {
            val field = runCatching { type.declaredFields.firstOrNull { it.name == name && !Modifier.isStatic(it.modifiers) } }.getOrNull()
            if (field != null) return runCatching { field.isAccessible = true; field.get(owner) }.getOrNull()
            type = type.superclass
        }
        return null
    }

    private fun invoke(owner: Any?, name: String): Any? {
        if (owner == null) return null
        val method = runCatching { owner.javaClass.methods.firstOrNull { it.name == name && it.parameterCount == 0 } }.getOrNull() ?: return null
        return runCatching { method.isAccessible = true; method.invoke(owner) }.getOrNull()
    }

    private fun items(value: Any?): List<Any> {
        if (value == null || !value.javaClass.isArray) return emptyList()
        val length = java.lang.reflect.Array.getLength(value)
        val out = ArrayList<Any>(length)
        for (index in 0 until length) java.lang.reflect.Array.get(value, index)?.let { out.add(it) }
        return out
    }

    private fun toast(owner: Activity, text: String) = Toast.makeText(owner, text, Toast.LENGTH_SHORT).show()

    private fun engineModel(model: Any?): Any? {
        if (model == null) return null
        if (runCatching { model.javaClass.getMethod("getVideoInfoList") }.isSuccess) return model
        return value(model, "a")?.takeIf { runCatching { it.javaClass.getMethod("getVideoInfoList") }.isSuccess }
    }

    private fun videoInfos(model: Any?): List<Any> {
        val engine = engineModel(model) ?: return emptyList()
        return (invoke(engine, "getVideoInfoList") as? List<*>)?.filterNotNull() ?: emptyList()
    }

    private fun episodesOf(detail: Any): List<Episode> {
        val list = value(detail, "episodesListWithTrail") as? List<*> ?: return emptyList()
        val out = ArrayList<Episode>()
        for ((index, item) in list.withIndex()) {
            val vid = (value(item, "vid") as? String)?.takeIf { it.isNotBlank() } ?: continue
            val indexed = ((value(item, "vidIndex") as? Number)?.toInt() ?: 0).takeIf { it > 0 }
            val ordered = ((value(item, "indexInList") as? Number)?.toInt() ?: index) + 1
            out.add(Episode(indexed ?: ordered, vid, item))
        }
        return out.sortedBy { it.number }
    }

    private fun modelList(detail: Any, loader: ClassLoader): List<Any> {
        val fetcher = Class.forName(fetcher(), false, loader)
        val method = fetcher.declaredMethods.firstOrNull {
            it.name == "a" && it.parameterCount == 1 && it.parameterTypes[0].name == DETAIL &&
                it.returnType.name == "io.reactivex.Observable"
        } ?: throw IllegalStateException("未找到剧集分析入口")
        method.isAccessible = true
        val observable = method.invoke(null, detail) ?: throw IllegalStateException("未取得剧集数据")
        val first = observable.javaClass.getMethod("blockingFirst").invoke(observable)
        return (first as? List<*>)?.filterNotNull() ?: emptyList()
    }

    private fun fetchSeries(seriesId: String, fallback: Any?, loader: ClassLoader): Fetched {
        val fetcher = Class.forName(fetcher(), false, loader)
        val bySeries = fetcher.declaredMethods.firstOrNull {
            it.name == "b" && it.parameterCount == 1 && it.parameterTypes[0].name == "java.lang.String" &&
                it.returnType.name == "io.reactivex.Observable"
        }
        if (seriesId.isNotBlank() && bySeries != null) {
            val tried = runCatching {
                bySeries.isAccessible = true
                val observable = bySeries.invoke(null, seriesId) ?: throw IllegalStateException("未取得剧集详情")
                val pair = observable.javaClass.getMethod("blockingFirst").invoke(observable)
                val detail = invoke(pair, "getFirst") ?: throw IllegalStateException("未取得剧集详情")
                val models = (invoke(pair, "getSecond") as? List<*>)?.filterNotNull()?.filterIsInstance<Any>() ?: emptyList()
                Fetched(detail, models)
            }
            tried.getOrNull()?.let { return it }
            tried.onFailure { LogUtil.warn("剧集详情查询失败: ${it.javaClass.simpleName}") }
        }
        val detail = fallback ?: throw IllegalStateException("未取得剧集详情")
        return Fetched(detail, modelList(detail, loader))
    }

    private fun hydrate(episode: Episode, detail: Any, currentVid: String, loader: ClassLoader): Any? {
        return runCatching {
            val videoClass = Class.forName(VIDEO, false, loader)
            val request = videoClass.newInstance()
            fun put(name: String, data: Any?) {
                if (data == null) return
                runCatching { videoClass.getField(name).set(request, data) }
            }
            put("vid", episode.vid)
            put("seriesId", value(detail, "episodesId"))
            put("videoPlatform", value(episode.data, "videoPlatform") ?: value(detail, "videoPlatformType"))
            put("videoSeriesIdType", value(episode.data, "videoSeriesIdType"))
            put("contentType", value(episode.data, "contentType") ?: value(detail, "videoContentType"))
            runCatching { videoClass.getField("isRelatedMaterialId").setBoolean(request, false) }
            val oversea = Hooks.isOversea74332()
            val factory = Class.forName(if (oversea) "xx4.f\$a" else "xy4.f\$a", false, loader)
            val build = factory.declaredMethods.firstOrNull {
                it.parameterCount == 3 && it.parameterTypes[0].name == VIDEO &&
                    it.parameterTypes[1].name == "java.lang.String" && it.parameterTypes[2] == Integer.TYPE
            } ?: throw IllegalStateException("未找到视频模型请求")
            build.isAccessible = true
            val modelRequest = build.invoke(null, request, currentVid.ifBlank { episode.vid }, 0)
            val dataClass = Class.forName(data(), false, loader)
            val companion = dataClass.getField("d").get(null)
            val service = companion.javaClass.getMethod("b").invoke(companion)
            val loadName = if (oversea) "d" else "j"
            val load = dataClass.declaredMethods.firstOrNull { it.name == loadName && it.parameterCount == 3 }
                ?: throw IllegalStateException("未找到视频模型服务")
            load.isAccessible = true
            val observable = load.invoke(service, modelRequest, false, false)
            observable?.javaClass?.getMethod("blockingFirst")?.invoke(observable)
        }.onFailure { LogUtil.warn("单集视频模型获取失败: ${it.javaClass.simpleName}") }.getOrNull()
    }

    private fun choicesOf(model: Any?): List<Choice> {
        if (model == null) return emptyList()
        val out = ArrayList<Choice>()
        for (info in videoInfos(model)) {
            val resolution = invoke(info, "getResolution") ?: continue
            val name = (resolution as? Enum<*>)?.name ?: continue
            val label = ShareDownloadQuality.label(name) ?: continue
            val size = (value(info, "mSize") as? Number)?.toLong() ?: -1L
            out.add(Choice(resolution, label, ShareDownloadQuality.rank(name), size))
        }
        if (out.isEmpty()) {
            for (resolution in items(invoke(engineModel(model), "getSupportResolutions"))) {
                val name = (resolution as? Enum<*>)?.name ?: continue
                val label = ShareDownloadQuality.label(name) ?: continue
                out.add(Choice(resolution, label, ShareDownloadQuality.rank(name), -1L))
            }
        }
        return out.distinctBy { it.rank }.sortedByDescending { it.rank }
    }

    private fun codecRank(info: Any): Int {
        val raw = listOfNotNull(value(info, "mVType") as? String, value(info, "mCodecType") as? String)
            .joinToString(" ").lowercase(Locale.ROOT)
        return when {
            raw.contains("264") || raw.contains("avc") -> 3
            raw.contains("265") || raw.contains("hevc") || raw.contains("hvc") -> 3
            raw.contains("bytevc1") || raw.contains("bv1") || raw.contains("bvc1") -> 2
            raw.contains("bytevc2") || raw.contains("bv2") || raw.contains("bvc2") -> 1
            raw.isBlank() -> 2
            else -> 2
        }
    }

    private fun pickInfo(model: Any, choice: Choice?): Any? {
        val infos = videoInfos(model)
        if (infos.isEmpty()) return null
        val wanted = (choice?.resolution as? Enum<*>)?.name
        val exact = if (wanted != null) infos.filter { (invoke(it, "getResolution") as? Enum<*>)?.name == wanted } else emptyList()
        val pool = if (exact.isNotEmpty()) exact else infos
        return pool.maxWithOrNull(
            compareBy<Any>({ codecRank(it) }, { ShareDownloadQuality.rank((invoke(it, "getResolution") as? Enum<*>)?.name.orEmpty()) })
        )
    }

    private fun sizeText(bytes: Long): String =
        if (bytes <= 0L) "" else String.format(Locale.ROOT, " · %.1fMB", bytes / 1048576.0)

    private fun dirTemplate(): String {
        val raw = Hooks.gPrefs?.getString(DIR_KEY, null)?.trim().orEmpty()
        return raw.ifBlank { DIR_DEFAULT }
    }

    private var dirViewRef: WeakReference<TextView>? = null

    private fun treeUri(): Uri? {
        val raw = Hooks.gPrefs?.getString(TREE_KEY, null)?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return runCatching { Uri.parse(raw) }.getOrNull()
    }

    private fun locationText(): String {
        val tree = treeUri()
        if (tree != null) {
            val id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
            if (!id.isNullOrBlank()) {
                val text = if (id.startsWith("primary:")) "内部存储/" + id.removePrefix("primary:") else id
                return text.trimEnd('/')
            }
            return "所选文件夹"
        }
        return dirTemplate()
    }

    private fun refreshDirLabel() {
        val view = dirViewRef?.get() ?: return
        runCatching { view.text = "保存位置 · " + locationText() }
    }

    fun pickFolder(owner: Activity) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        runCatching { owner.startActivityForResult(intent, REQUEST_TREE) }.onFailure {
            LogUtil.warn("打开文件夹选择器失败: ${it.javaClass.simpleName}")
            toast(owner, "无法打开文件夹选择器")
        }
    }

    private var lastTreeAt = 0L
    private var lastTreeUri = ""

    fun onActivityResult(owner: Activity?, requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQUEST_TREE || owner == null) return
        if (resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        val stamp = android.os.SystemClock.elapsedRealtime()
        if (uri.toString() == lastTreeUri && stamp - lastTreeAt < 2000L) return
        lastTreeUri = uri.toString()
        lastTreeAt = stamp
        runCatching {
            owner.contentResolver.takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.onFailure { LogUtil.warn("保存目录授权失败: ${it.javaClass.simpleName}") }
        Hooks.gPrefs?.edit()?.putString(TREE_KEY, uri.toString())?.apply()
        refreshDirLabel()
        toast(owner, "保存位置已设为 " + locationText())
    }

    private fun resolveDir(title: String): String {
        val safe = runCatching { ShareDownloadPlan.safeTitle(title.take(48)) }.getOrDefault("红果短剧")
        val text = dirTemplate().replace("{title}", safe).replace('\\', '/')
        val tokens = text.split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .map { segment -> segment.map { c -> if (c in "\\/:*?\"<>|" || c.isISOControl()) '_' else c }.joinToString("") }
            .filter { it.isNotEmpty() }
            .toMutableList()
        if (tokens.isEmpty()) tokens.addAll(listOf("Movies", "红果短剧", safe))
        else if (tokens[0] !in DIR_ROOTS) tokens.add(0, "Movies")
        return tokens.joinToString("/").take(120).trimEnd('/') + "/"
    }

    private fun window(owner: Activity, content: View, ratio: Float): Dialog {
        val dialog = Dialog(owner)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(content)
        dialog.show()
        dialog.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val width = (owner.resources.displayMetrics.widthPixels * ratio).toInt()
            window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        return dialog
    }

    fun open(owner: Activity, fallbackTitle: String, seriesId: String, currentVid: String, detail: Any?,
        loader: ClassLoader, alive: () -> Boolean, dismiss: () -> Unit) {
        val handler = Handler(Looper.getMainLooper())
        val loading = AlertLoading(owner, fallbackTitle)
        Thread {
            val prepared = runCatching {
                val fetched = fetchSeries(seriesId, detail, loader)
                val episodes = episodesOf(fetched.detail)
                if (episodes.isEmpty()) throw IllegalStateException("无法读取当前短剧的集数")
                val byVid = HashMap<String, Any>()
                for (model in fetched.models) {
                    val vid = (value(model, "g") as? String)?.takeIf { it.isNotBlank() } ?: continue
                    byVid[vid] = model
                }
                val current = episodes.firstOrNull { it.vid == currentVid } ?: episodes.first()
                if (choicesOf(byVid[current.vid]).isEmpty()) {
                    hydrate(current, fetched.detail, currentVid, loader)?.let { byVid[current.vid] = it }
                }
                Triple(fetched.detail, episodes, byVid)
            }
            handler.post {
                if (!loading.isShowing || !alive()) {
                    if (loading.isShowing) loading.dismiss()
                    return@post
                }
                loading.dismiss()
                prepared.onFailure {
                    LogUtil.warn("直链分析失败: ${it.javaClass.simpleName}")
                    toast(owner, it.message?.take(60) ?: "读取剧集信息失败，请稍后再试")
                }
                prepared.onSuccess { (detailData, episodes, byVid) ->
                    runCatching {
                        val title = ((value(detailData, "episodesTitle") as? String)?.trim().orEmpty()).ifBlank { fallbackTitle }
                        showPanel(owner, title, currentVid, detailData, episodes, byVid, loader, alive, dismiss)
                    }.onFailure {
                        LogUtil.warn("保存面板打开失败: ${it.javaClass.simpleName}")
                        toast(owner, "暂时无法打开保存面板")
                    }
                }
            }
        }.start()
    }

    private fun showPanel(owner: Activity, title: String, currentVid: String, detail: Any,
        episodes: List<Episode>, byVid: Map<String, Any>, loader: ClassLoader, alive: () -> Boolean, dismiss: () -> Unit) {
        val current = episodes.firstOrNull { it.vid == currentVid } ?: episodes.first()
        val choices = choicesOf(byVid[current.vid])
        val currentNumber = current.number
        var selectedQuality = 0
        val palette = Hooks.panelPalette(owner)
        val side = PanelUi.dp(owner, 20f)

        val content = LinearLayout(owner).apply {
            orientation = LinearLayout.VERTICAL
            background = PanelUi.background(owner, palette.page, 24f, palette.divider)
            setPadding(side, PanelUi.dp(owner, 18f), side, PanelUi.dp(owner, 14f))
        }
        content.addView(PanelUi.text(owner, "保存到相册", 18f, palette.text, true))
        content.addView(PanelUi.text(owner, title, 13f, palette.textSecondary).apply {
            setPadding(0, PanelUi.dp(owner, 5f), 0, 0)
        })
        content.addView(PanelUi.text(owner, "共 ${episodes.size} 集 · 当前第 ${currentNumber} 集", 12f, palette.textSecondary).apply {
            setPadding(0, PanelUi.dp(owner, 10f), 0, 0)
        })
        val dirView = PanelUi.text(owner, "保存位置 · " + locationText(), 12f, palette.textSecondary)
        dirView.apply {
            setPadding(PanelUi.dp(owner, 14f), PanelUi.dp(owner, 12f), PanelUi.dp(owner, 14f), PanelUi.dp(owner, 12f))
            background = PanelUi.ripple(owner, palette.surfaceAlt, 14f, palette)
            isFocusable = true
            setOnClickListener { editLocation(owner, palette) { dirView.text = "保存位置 · " + locationText() } }
        }
        content.addView(dirView, LinearLayout.LayoutParams(-1, -2).apply { topMargin = PanelUi.dp(owner, 12f) })
        dirViewRef = WeakReference(dirView)

        val qualityBox = LinearLayout(owner).apply { orientation = LinearLayout.VERTICAL }
        val qualityRows = ArrayList<TextView>()
        fun paint(index: Int) {
            selectedQuality = index
            qualityRows.forEachIndexed { i, row ->
                val active = i == index
                row.background = if (active) PanelUi.background(owner, palette.accentSoft, 14f, palette.accent)
                    else PanelUi.background(owner, palette.surfaceAlt, 14f, null)
                row.setTextColor(if (active) palette.accent else palette.text)
            }
        }
        choices.forEachIndexed { index, choice ->
            val row = PanelUi.text(owner, choice.label + sizeText(choice.size), 14f, palette.text).apply {
                setPadding(PanelUi.dp(owner, 14f), PanelUi.dp(owner, 14f), PanelUi.dp(owner, 14f), PanelUi.dp(owner, 14f))
                isFocusable = true
                setOnClickListener { paint(index) }
            }
            qualityRows.add(row)
            qualityBox.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = PanelUi.dp(owner, if (index == 0) 10f else 8f)
            })
        }
        content.addView(qualityBox)

        val input = EditText(owner).apply {
            hint = "集数：1-5,8"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(currentNumber.toString())
            setSelection(text.length)
            textSize = 15f
            setTextColor(palette.text)
            setHintTextColor(palette.textSecondary)
            background = PanelUi.background(owner, palette.surfaceAlt, 14f, palette.divider)
            setPadding(PanelUi.dp(owner, 14f), PanelUi.dp(owner, 12f), PanelUi.dp(owner, 14f), PanelUi.dp(owner, 12f))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        content.addView(input, LinearLayout.LayoutParams(-1, -2).apply { topMargin = PanelUi.dp(owner, 14f) })

        val chips = LinearLayout(owner).apply { orientation = LinearLayout.HORIZONTAL }
        fun chip(label: String, value: String) {
            val view = PanelUi.text(owner, label, 12f, palette.textSecondary).apply {
                gravity = Gravity.CENTER
                setPadding(PanelUi.dp(owner, 8f), PanelUi.dp(owner, 13f), PanelUi.dp(owner, 8f), PanelUi.dp(owner, 13f))
                background = PanelUi.ripple(owner, palette.surfaceAlt, 12f, palette)
                setOnClickListener { input.setText(value); input.setSelection(value.length) }
            }
            chips.addView(view, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (chips.childCount > 0) marginStart = PanelUi.dp(owner, 8f)
            })
        }
        val head = minOf(5, episodes.size)
        chip("当前集", currentNumber.toString())
        chip("前 $head 集", if (head <= 1) "1" else "1-$head")
        chip("全集", if (episodes.size <= 1) "1" else "1-${episodes.size}")
        content.addView(chips, LinearLayout.LayoutParams(-1, -2).apply { topMargin = PanelUi.dp(owner, 10f) })

        val actions = LinearLayout(owner).apply { orientation = LinearLayout.HORIZONTAL }
        var panel: Dialog? = null
        val cancel = PanelUi.text(owner, "取消", 14f, palette.textSecondary, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, PanelUi.dp(owner, 15f), 0, PanelUi.dp(owner, 15f))
            background = PanelUi.ripple(owner, palette.surfaceAlt, 16f, palette)
            setOnClickListener { panel?.dismiss() }
        }
        val start = PanelUi.text(owner, "开始保存", 14f, palette.text, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, PanelUi.dp(owner, 15f), 0, PanelUi.dp(owner, 15f))
            background = PanelUi.ripple(owner, palette.accentSoft, 16f, palette)
            setOnClickListener { view ->
                runCatching {
                    if (!alive()) return@setOnClickListener toast(owner, "视频已切换，请重新点分享")
                    val available = episodes.map { it.number }.toSet()
                    val picked = ShareDownloadPlan.episodes(input.text?.toString()?.trim().orEmpty(), available)
                    if (picked.isEmpty()) return@setOnClickListener toast(owner, "请至少选择一集")
                    if (picked.size > LIMIT) return@setOnClickListener toast(owner, "一次最多保存 $LIMIT 集")
                    val choice = choices.getOrNull(selectedQuality)
                    view.isEnabled = false
                    val snapshot = HashMap(byVid)
                    Thread {
                        val targets = runCatching { collectTargets(detail, episodes, snapshot, picked, choice, currentVid, loader) }
                        Handler(Looper.getMainLooper()).post {
                            targets.onFailure {
                                LogUtil.warn("保存直链解析失败: ${it.javaClass.simpleName}")
                                toast(owner, it.message?.take(60) ?: "读取剧集直链失败")
                                view.isEnabled = true
                            }
                            targets.onSuccess { list ->
                                if (list.isEmpty()) {
                                    view.isEnabled = true
                                    return@onSuccess toast(owner, "所选剧集没有可保存的直链")
                                }
                                panel?.dismiss()
                                dismiss()
                                runCatching { run(owner, title, list) }.onFailure {
                                    LogUtil.warn("保存进度窗口打开失败: ${it.javaClass.simpleName}")
                                    toast(owner, "无法打开保存进度窗口")
                                }
                            }
                        }
                    }.start()
                }.onFailure {
                    LogUtil.warn("保存按钮处理失败: ${it.javaClass.simpleName}")
                    toast(owner, it.message?.take(60) ?: "无法开始保存")
                }
            }
        }
        actions.addView(cancel, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(start, LinearLayout.LayoutParams(0, -2, 1.4f).apply { marginStart = PanelUi.dp(owner, 10f) })
        content.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = PanelUi.dp(owner, 16f) })

        panel = window(owner, content, 0.9f)
        if (choices.isNotEmpty()) paint(0)
    }

    private fun editLocation(owner: Activity, palette: PanelPalette, changed: () -> Unit) {
        val margin = PanelUi.dp(owner, 20f)
        val content = LinearLayout(owner).apply {
            orientation = LinearLayout.VERTICAL
            background = PanelUi.background(owner, palette.page, 24f, palette.divider)
            setPadding(margin, PanelUi.dp(owner, 18f), margin, PanelUi.dp(owner, 14f))
        }
        content.addView(PanelUi.text(owner, "保存位置", 17f, palette.text, true))
        content.addView(PanelUi.text(owner, "当前：" + locationText(), 13f, palette.textSecondary).apply {
            setPadding(0, PanelUi.dp(owner, 6f), 0, 0)
        })
        var dialog: Dialog? = null
        val row = LinearLayout(owner).apply { orientation = LinearLayout.HORIZONTAL }
        val pick = PanelUi.text(owner, "选择文件夹", 14f, palette.text, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, PanelUi.dp(owner, 15f), 0, PanelUi.dp(owner, 15f))
            background = PanelUi.ripple(owner, palette.accentSoft, 16f, palette)
            setOnClickListener { dialog?.dismiss(); pickFolder(owner) }
        }
        val manual = PanelUi.text(owner, "手动路径", 14f, palette.textSecondary, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, PanelUi.dp(owner, 15f), 0, PanelUi.dp(owner, 15f))
            background = PanelUi.ripple(owner, palette.surfaceAlt, 16f, palette)
            setOnClickListener { dialog?.dismiss(); editDir(owner, palette) { changed(); refreshDirLabel() } }
        }
        row.addView(pick, LinearLayout.LayoutParams(0, -2, 1.2f))
        row.addView(manual, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = PanelUi.dp(owner, 10f) })
        content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = PanelUi.dp(owner, 16f) })
        val reset = PanelUi.text(owner, "恢复默认（Movies/红果短剧/{title}）", 12f, palette.textSecondary).apply {
            gravity = Gravity.CENTER
            setPadding(0, PanelUi.dp(owner, 15f), 0, PanelUi.dp(owner, 6f))
            setOnClickListener {
                val edit = Hooks.gPrefs?.edit() ?: return@setOnClickListener
                edit.remove(TREE_KEY)
                edit.remove(DIR_KEY)
                edit.apply()
                changed()
                refreshDirLabel()
                dialog?.dismiss()
            }
        }
        content.addView(reset, LinearLayout.LayoutParams(-1, -2).apply { topMargin = PanelUi.dp(owner, 8f) })
        dialog = window(owner, content, 0.88f)
    }

    private fun editDir(owner: Activity, palette: PanelPalette, changed: () -> Unit) {
        val margin = PanelUi.dp(owner, 20f)
        val content = LinearLayout(owner).apply {
            orientation = LinearLayout.VERTICAL
            background = PanelUi.background(owner, palette.page, 24f, palette.divider)
            setPadding(margin, PanelUi.dp(owner, 18f), margin, PanelUi.dp(owner, 14f))
        }
        content.addView(PanelUi.text(owner, "保存目录", 17f, palette.text, true))
        content.addView(PanelUi.text(owner, "相册内相对路径，可用 {title} 占位剧名。清空恢复默认。", 12f, palette.textSecondary).apply {
            setPadding(0, PanelUi.dp(owner, 6f), 0, 0)
        })
        val field = EditText(owner).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            hint = DIR_DEFAULT
            setText(dirTemplate())
            setSelection(text.length)
            textSize = 14f
            setTextColor(palette.text)
            setHintTextColor(palette.textSecondary)
            background = PanelUi.background(owner, palette.surfaceAlt, 14f, palette.divider)
            setPadding(PanelUi.dp(owner, 14f), PanelUi.dp(owner, 12f), PanelUi.dp(owner, 14f), PanelUi.dp(owner, 12f))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        content.addView(field, LinearLayout.LayoutParams(-1, -2).apply { topMargin = PanelUi.dp(owner, 12f) })
        content.addView(PanelUi.text(owner, "支持 Movies、Download、DCIM、Pictures、Documents 及其子目录。", 12f, palette.textSecondary).apply {
            setPadding(0, PanelUi.dp(owner, 8f), 0, 0)
        })
        val row = LinearLayout(owner).apply { orientation = LinearLayout.HORIZONTAL }
        var dialog: Dialog? = null
        val cancel = PanelUi.text(owner, "取消", 14f, palette.textSecondary, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, PanelUi.dp(owner, 15f), 0, PanelUi.dp(owner, 15f))
            background = PanelUi.ripple(owner, palette.surfaceAlt, 16f, palette)
            setOnClickListener { dialog?.dismiss() }
        }
        val confirm = PanelUi.text(owner, "保存目录", 14f, palette.text, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, PanelUi.dp(owner, 15f), 0, PanelUi.dp(owner, 15f))
            background = PanelUi.ripple(owner, palette.accentSoft, 16f, palette)
            setOnClickListener {
                val raw = field.text?.toString()?.trim().orEmpty()
                val prefs = Hooks.gPrefs?.edit() ?: return@setOnClickListener
                if (raw.isBlank()) prefs.remove(DIR_KEY) else prefs.putString(DIR_KEY, raw.take(120))
                prefs.apply()
                changed()
                refreshDirLabel()
                dialog?.dismiss()
            }
        }
        row.addView(cancel, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(confirm, LinearLayout.LayoutParams(0, -2, 1.4f).apply { marginStart = PanelUi.dp(owner, 10f) })
        content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = PanelUi.dp(owner, 16f) })
        dialog = window(owner, content, 0.88f)
    }

    private class AlertLoading(owner: Activity, title: String) {
        private val dialog: Dialog
        val isShowing: Boolean get() = dialog.isShowing

        init {
            val palette = Hooks.panelPalette(owner)
            val side = PanelUi.dp(owner, 20f)
            val content = LinearLayout(owner).apply {
                orientation = LinearLayout.VERTICAL
                background = PanelUi.background(owner, palette.page, 24f, palette.divider)
                setPadding(side, PanelUi.dp(owner, 20f), side, PanelUi.dp(owner, 20f))
            }
            content.addView(PanelUi.text(owner, "保存到相册", 17f, palette.text, true))
            content.addView(PanelUi.text(owner, title, 13f, palette.textSecondary).apply {
                setPadding(0, PanelUi.dp(owner, 5f), 0, 0)
            })
            val bar = ProgressBar(owner, null, android.R.attr.progressBarStyleHorizontal).apply {
                isIndeterminate = true
                indeterminateTintList = ColorStateList.valueOf(palette.accent)
            }
            content.addView(bar, LinearLayout.LayoutParams(-1, PanelUi.dp(owner, 6f)).apply { topMargin = PanelUi.dp(owner, 18f) })
            dialog = window(owner, content, 0.86f)
        }

        fun dismiss() {
            runCatching { dialog.dismiss() }
        }
    }

    private fun collectTargets(detail: Any, episodes: List<Episode>, byVid: HashMap<String, Any>,
        picked: Set<Int>, choice: Choice?, currentVid: String, loader: ClassLoader): List<Target> {
        val out = ArrayList<Target>()
        for (number in picked) {
            val episode = episodes.firstOrNull { it.number == number } ?: continue
            var model = byVid[episode.vid]
            if (model == null || videoInfos(model).isEmpty()) {
                val extra = hydrate(episode, detail, currentVid, loader)
                if (extra != null) {
                    byVid[episode.vid] = extra
                    model = extra
                }
            }
            val usable = model ?: continue
            val info = pickInfo(usable, choice) ?: continue
            val address = (value(info, "mMainUrl") as? String)?.trim().orEmpty()
            if (address.isEmpty()) continue
            val backup = (value(info, "mBackupUrl1") as? String)?.trim().orEmpty()
            val spade = value(info, "mSpadea") as? String
            val size = (value(info, "mSize") as? Number)?.toLong() ?: -1L
            val name = (invoke(info, "getResolution") as? Enum<*>)?.name.orEmpty()
            val label = ShareDownloadQuality.label(name) ?: choice?.label ?: "原片"
            out.add(Target(number, label, address, backup, spade, size))
        }
        return out
    }

    private fun run(owner: Activity, title: String, targets: List<Target>) {
        val palette = Hooks.panelPalette(owner)
        val side = PanelUi.dp(owner, 20f)
        val content = LinearLayout(owner).apply {
            orientation = LinearLayout.VERTICAL
            background = PanelUi.background(owner, palette.page, 24f, palette.divider)
            setPadding(side, PanelUi.dp(owner, 18f), side, PanelUi.dp(owner, 14f))
        }
        content.addView(PanelUi.text(owner, "正在保存到相册", 17f, palette.text, true))
        content.addView(PanelUi.text(owner, title, 13f, palette.textSecondary).apply {
            setPadding(0, PanelUi.dp(owner, 5f), 0, 0)
        })
        val counter = PanelUi.text(owner, "0 / ${targets.size} 集", 14f, palette.text, true).apply {
            setPadding(0, PanelUi.dp(owner, 18f), 0, 0)
        }
        content.addView(counter)
        val bar = ProgressBar(owner, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progress = 0
            progressTintList = ColorStateList.valueOf(palette.accent)
            progressBackgroundTintList = ColorStateList.valueOf(palette.surfaceAlt)
        }
        content.addView(bar, LinearLayout.LayoutParams(-1, PanelUi.dp(owner, 8f)).apply { topMargin = PanelUi.dp(owner, 10f) })
        val percent = PanelUi.text(owner, "0%", 12f, palette.textSecondary).apply {
            gravity = Gravity.END
            setPadding(0, PanelUi.dp(owner, 8f), 0, 0)
        }
        content.addView(percent)

        val cancelled = BooleanArray(1)
        val stop = PanelUi.text(owner, "取消", 14f, palette.textSecondary, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, PanelUi.dp(owner, 15f), 0, PanelUi.dp(owner, 15f))
            background = PanelUi.ripple(owner, palette.surfaceAlt, 16f, palette)
            setOnClickListener { cancelled[0] = true }
        }
        content.addView(stop, LinearLayout.LayoutParams(-1, -2).apply { topMargin = PanelUi.dp(owner, 16f) })

        val dialog = window(owner, content, 0.86f)
        dialog.setCancelable(false)

        val handler = Handler(Looper.getMainLooper())
        val known = targets.all { it.size > 0L }
        val totalBytes = targets.sumOf { if (it.size > 0L) it.size else 0L }
        var shown = -1
        var shownCount = -1
        fun report(completed: Int, overall: Double) {
            val permille = (overall.coerceIn(0.0, 1.0) * 1000.0).toInt()
            if (permille == shown && completed == shownCount) return
            shown = permille
            shownCount = completed
            handler.post {
                if (!dialog.isShowing) return@post
                bar.progress = permille
                counter.text = "$completed / ${targets.size} 集"
                percent.text = "${permille / 10}%"
            }
        }

        Thread {
            val dir = File(owner.cacheDir, "hongguo_save").apply { mkdirs() }
            val errors = ArrayList<String>()
            var saved = 0
            var baseBytes = 0L
            for ((index, target) in targets.withIndex()) {
                if (cancelled[0]) break
                val enc = File(dir, "e_${target.number}_${target.label}.enc")
                val plain = File(dir, "p_${target.number}_${target.label}.mp4")
                val result = runCatching {
                    fetch(target, owner, enc) { done, total ->
                        val full = if (target.size > 0L) target.size.toDouble() else total.toDouble()
                        val frac = if (full > 0.0) (done / full).coerceIn(0.0, 1.0) else 0.0
                        val overall = if (known && totalBytes > 0L) (baseBytes + done).toDouble() / totalBytes
                        else (index + frac) / targets.size
                        report(index, overall)
                    }
                    val key = CencVideo.deriveKey(target.spade)
                    if (key != null) CencVideo.decrypt(enc, plain, key) else enc.copyTo(plain, overwrite = true)
                    publish(owner, plain, title, target.number, target.label)
                }
                result.onSuccess { saved++ }
                result.onFailure {
                    LogUtil.warn("保存第${target.number}集失败: ${it.javaClass.simpleName} ${it.message}")
                    errors.add("第${target.number}集 ${it.message?.take(30) ?: "失败"}")
                }
                runCatching { enc.delete() }
                runCatching { plain.delete() }
                if (target.size > 0L) baseBytes += target.size
                val next = if (known && totalBytes > 0L) baseBytes.toDouble() / totalBytes else (index + 1.0) / targets.size
                report(index + 1, next)
            }
            handler.post {
                if (dialog.isShowing) dialog.dismiss()
                val message = when {
                    saved == 0 && errors.isNotEmpty() -> "保存失败：${errors.first()}"
                    saved == 0 -> "已取消"
                    errors.isEmpty() -> "已保存 $saved 集到相册（红果短剧/${title.take(16)}）"
                    else -> "已保存 $saved 集，${errors.size} 集失败：${errors.first()}"
                }
                toast(owner, message)
            }
        }.start()
    }

    private fun fetch(target: Target, owner: Activity, file: File, progress: (Long, Long) -> Unit) {
        val candidates = ArrayList<Pair<String, String?>>()
        candidates.add(target.address to null)
        if (target.backup.isNotBlank() && target.backup != target.address) candidates.add(target.backup to null)
        candidates.add(target.address to REFERER)
        if (target.backup.isNotBlank() && target.backup != target.address) candidates.add(target.backup to REFERER)
        var failure: Throwable? = null
        for ((address, referer) in candidates) {
            try {
                stream(address, referer, owner, file, progress)
                return
            } catch (error: Throwable) {
                failure = error
                runCatching { file.delete() }
            }
        }
        throw failure ?: IOException("下载失败")
    }

    private fun stream(address: String, referer: String?, owner: Activity, file: File, progress: (Long, Long) -> Unit) {
        val connection = URL(address).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 15000
            connection.readTimeout = 25000
            connection.instanceFollowRedirects = true
            connection.useCaches = false
            connection.setRequestProperty("User-Agent", userAgent(owner))
            connection.setRequestProperty("Accept", "*/*")
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (referer != null) connection.setRequestProperty("Referer", referer)
            val code = connection.responseCode
            if (code != 200) throw IOException("HTTP $code")
            val type = connection.contentType.orEmpty()
            if (type.startsWith("text/", true)) throw IOException("直链返回网页")
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                FileOutputStream(file).use { out ->
                    val buffer = ByteArray(128 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        done += read
                        progress(done, total)
                    }
                }
            }
            if (file.length() < 1024L) throw IOException("返回文件过小")
        } finally {
            connection.disconnect()
        }
    }

    private fun userAgent(owner: Activity): String {
        val version = runCatching { owner.packageManager.getPackageInfo(owner.packageName, 0).versionName }
            .getOrNull().orEmpty().ifBlank { "7.4.9.64" }
        return "com.phoenix.read/$version (Linux; U; Android ${Build.VERSION.RELEASE}; ${Build.MODEL}; Build/${Build.ID}; tt-ok/3.12.13.20)"
    }

    private fun saveIntoTree(owner: Activity, tree: Uri, file: File, display: String): Boolean {
        val resolver = owner.applicationContext.contentResolver
        val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val created = DocumentsContract.createDocument(resolver, root, "video/mp4", display) ?: return false
        var done = false
        try {
            resolver.openOutputStream(created, "w")?.use { out ->
                file.inputStream().use { input -> input.copyTo(out, 128 * 1024) }
                done = true
            } ?: return false
        } finally {
            if (!done) runCatching { DocumentsContract.deleteDocument(resolver, created) }
        }
        return done
    }

    private fun publish(owner: Activity, file: File, title: String, number: Int, label: String) {
        val safe = ShareDownloadPlan.safeTitle(title.take(48))
        val display = String.format(Locale.ROOT, "%s_第%03d集_%s.mp4", safe, number, label)
        val tree = treeUri()
        if (tree != null) {
            val written = runCatching { saveIntoTree(owner, tree, file, display) }.getOrElse {
                LogUtil.warn("写入所选文件夹失败: ${it.javaClass.simpleName}")
                false
            }
            if (written) return
        }
        val folder = resolveDir(title)
        val resolver = owner.applicationContext.contentResolver
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, display)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("无法创建相册文件")
        try {
            resolver.openOutputStream(uri, "w")?.use { out ->
                file.inputStream().use { input -> input.copyTo(out, 128 * 1024) }
            } ?: throw IOException("无法写入相册")
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (error: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }
}
