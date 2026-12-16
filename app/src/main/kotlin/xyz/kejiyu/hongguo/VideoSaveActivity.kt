package xyz.kejiyu.hongguo

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors

class VideoSaveActivity : Activity() {
    private val bg = Color.rgb(12, 15, 19)
    private val card = Color.rgb(30, 35, 43)
    private val accent = Color.rgb(240, 193, 114)
    private val primary = Color.rgb(245, 247, 251)
    private val secondary = Color.rgb(180, 188, 200)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val transfer by lazy { VideoSaveTransfer(applicationContext) }
    private val settings by lazy { getSharedPreferences("video_save_preferences", MODE_PRIVATE) }
    private val selection = sortedSetOf<Int>()
    private var sources = emptyList<VideoSource>()
    private var chosen: Int? = null
    private var shared = emptyList<Uri>()
    private var busy = false
    @Volatile private var cancelled = false
    @Volatile private var paused = false
    private lateinit var body: LinearLayout
    private lateinit var titleField: EditText
    private lateinit var range: EditText
    private lateinit var linkField: EditText
    private lateinit var links: LinearLayout
    private lateinit var qualityRow: Button
    private lateinit var episodeGrid: LinearLayout
    private lateinit var options: LinearLayout
    private lateinit var summary: TextView
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var wifi: CheckBox
    private lateinit var save: Button
    private lateinit var pause: Button
    private lateinit var stop: Button
    private lateinit var controls: LinearLayout
    private lateinit var scroll: ScrollView
    private val episodeButtons = linkedMapOf<Int,Button>()

    private fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()
    private fun params(top: Int = 0) = LayoutParams(-1,-2).apply { topMargin = dp(top) }
    private fun box(horizontal: Boolean = false) = LinearLayout(this).apply {
        orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
    }
    private fun shape(color: Int) = GradientDrawable().apply {
        cornerRadius = dp(13).toFloat()
        setColor(color)
    }
    private fun label(value: String, size: Float = 13f, strong: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(if (strong) primary else secondary)
        if (strong) setTypeface(Typeface.DEFAULT,Typeface.BOLD)
        setLineSpacing(dp(2).toFloat(),1f)
    }
    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        textSize = 14f
        minimumHeight = dp(48)
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(6),dp(7),dp(6),dp(7))
        setTextColor(primary)
        background = android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33ffffff),shape(card),null)
        setOnClickListener { action() }
    }
    private fun line(vararg buttons: Button) = box(true).apply {
        buttons.forEachIndexed { i,b -> addView(b,LayoutParams(0,-2,1f).apply { if (i>0) marginStart=dp(6) }) }
    }
    private fun input(prompt: String, multiline: Boolean = false) = EditText(this).apply {
        hint = prompt
        contentDescription = prompt
        setTextColor(primary)
        setHintTextColor(secondary)
        textSize = 15f
        setSingleLine(!multiline)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            (if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
        filters = arrayOf(InputFilter.LengthFilter(if (multiline) 300000 else 1500))
        background = shape(card)
        setPadding(dp(13),dp(11),dp(13),dp(11))
        minimumHeight = dp(48)
        if (multiline) { minLines=3; maxLines=7; gravity=Gravity.TOP or Gravity.START }
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    }
    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(body.windowToken,0)
        body.requestFocus()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        val root=box().apply { setBackgroundColor(bg); setPadding(dp(16),dp(6),dp(16),dp(12)) }
        val heading=box(true).apply { gravity=Gravity.CENTER_VERTICAL }
        heading.addView(label("视频保存到相册",21f,true),LayoutParams(0,-2,1f))
        heading.addView(button("返回") { onBackPressed() }, LayoutParams(dp(68),-2))
        root.addView(heading,params(4))
        scroll=ScrollView(this)
        body=box().apply { isFocusableInTouchMode=true; setPadding(0,0,0,dp(16)) }
        scroll.addView(body,ViewGroup.LayoutParams(-1,-2))
        root.addView(scroll,LayoutParams(-1,0,1f))
        body.addView(label("仅保存你有权使用的 MP4 原片。不转码、不加水印，原有水印会保留。红果离线缓存和剧集网页不能直接导入。"),params(12))
        body.addView(label("01   选择来源",16f,true),params(20))
        body.addView(line(button("选择 MP4") { pick() },button("填写直链") {
            links.visibility=if (links.visibility==View.VISIBLE) View.GONE else View.VISIBLE
            if (links.visibility==View.GONE) hideKeyboard()
        }),params(10))
        shared=sharedUris(intent)
        if (shared.isNotEmpty()) {
            body.addView(button("读取分享的 ${shared.size} 个视频") { readLocal(shared) },params(8))
        }
        body.addView(label("文件名带“第03集”或“EP03”时自动识别集数，其余按导入顺序编号。画质只从已提供的版本中选，不会放大画面。"),params(8))
        links=box().apply { visibility=View.GONE }
        links.addView(label("一行一个 HTTPS 直链，按行编号。指定集数与画质时用空格分隔，同一集可写多行。"),params())
        linkField=input("1 720P https://example.com/01.mp4\n1 1080P https://example.com/01-hd.mp4\n2 原片 https://example.com/02.mp4",true)
        links.addView(linkField,params(8))
        links.addView(button("载入链接清单") {
            try {
                val list=VideoSavePlan.parse(linkField.text.toString())
                accept(list)
                linkField.text.clear()
            } catch (e: IllegalArgumentException) { message(e.message ?: "请检查链接清单") }
        },params(8))
        body.addView(links,params(10))
        body.addView(label("02   命名与画质",16f,true),params(20))
        titleField=input("填写剧名，用作相册目录")
        titleField.filters=arrayOf(InputFilter.LengthFilter(48))
        body.addView(titleField,params(9))
        qualityRow=button("画质 · 请先选择来源") { chooseQuality() }
        body.addView(qualityRow,params(9))
        options=box().apply { visibility=View.GONE }
        options.addView(label("03   选择集数",16f,true),params(20))
        options.addView(line(button("全选") { setEpisodes(numbers()) },button("反选") { setEpisodes(numbers()-selection) },button("清空") { setEpisodes(emptySet()) }),params(10))
        val rangeLine=box(true)
        range=input("范围，如 1-3,5,8")
        rangeLine.addView(range,LayoutParams(0,-2,1f))
        rangeLine.addView(button("按范围选") {
            try { setEpisodes(VideoSavePlan.episodes(range.text.toString(),numbers())); hideKeyboard() }
            catch (e: IllegalArgumentException) { message(e.message ?: "范围错误") }
        },LayoutParams(dp(90),-2).apply { marginStart=dp(6) })
        options.addView(rangeLine,params(8))
        episodeGrid=box()
        options.addView(episodeGrid,params(4))
        body.addView(options,params())
        wifi=CheckBox(this).apply {
            text="网络下载仅使用 Wi-Fi"
            setTextColor(primary)
            minHeight=dp(48)
            isChecked=settings.getBoolean("wifi",true)
        }
        body.addView(wifi,params(9))
        body.addView(label("保存到 Movies/红果短剧/剧名。已保存的同名文件将跳过。传输时请保持此页面打开。"),params(4))
        summary=label("请选择来源",14f,true)
        status=label("",13f).apply { accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE }
        progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply { max=1000;visibility=View.GONE }
        root.addView(summary,params(6))
        root.addView(status,params(4))
        root.addView(progress,LayoutParams(-1,dp(8)).apply { topMargin=dp(5) })
        save=button("开始保存") { confirm() }.apply { setTextColor(bg);background=shape(accent) }
        root.addView(save,params(8))
        pause=button("暂停") { paused=!paused;pause.text=if (paused) "继续" else "暂停";if(paused)message("已暂停，点击继续恢复传输") }
        stop=button("取消任务") { cancel() }
        controls=line(pause,stop).apply { visibility=View.GONE }
        root.addView(controls,params(8))
        setContentView(root)
        body.requestFocus()
        refresh()
    }

    @Suppress("DEPRECATION")
    private fun sharedUris(data: Intent): List<Uri> = runCatching {
        if (data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) return emptyList()
        val incoming = when(data.action) {
            Intent.ACTION_SEND -> listOfNotNull(data.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> data.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            else -> emptyList()
        }
        incoming.distinct().takeIf { batch ->
            batch.size in 1..VideoSavePlan.MAX && batch.all { uri ->
                uri.scheme == "content" && !uri.authority.isNullOrBlank() &&
                    checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED
            }
        }.orEmpty()
    }.getOrDefault(emptyList())

    @Suppress("DEPRECATION")
    private fun pick() {
        val request=Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type="video/mp4"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { startActivityForResult(request,701) } catch (_: android.content.ActivityNotFoundException) {message("系统文件选择器不可用")}
    }

    @Deprecated("Activity result compatibility")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode!=701 || resultCode!=RESULT_OK || data == null || busy) return
        val uris=linkedSetOf<Uri>()
        data.data?.let { uris.add(it) }
        data.clipData?.let { clip -> for(i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uris.add(it) } }
        if(uris.isNotEmpty())readLocal(uris.toList())
    }

    private fun readLocal(uris:List<Uri>) {
        if (busy) return
        setBusy(true,false)
        message("正在读取原片画质…")
        worker.execute {
            val result=runCatching { transfer.local(uris) }
            post {
                setBusy(false,false)
                result.onSuccess { accept(it) }.onFailure { message(problem(it)) }
            }
        }
    }

    private fun numbers()=sources.map { it.episode }.toSortedSet()
    private fun qualities()=sources.map { it.quality }.distinct().sortedDescending()
    private fun accept(list:List<VideoSource>) {
        hideKeyboard()
        sources=list
        links.visibility=View.GONE
        options.visibility=View.VISIBLE
        chosen=settings.getInt("quality",-1).takeIf { it in qualities() }
        range.text.clear()
        episodeButtons.clear()
        episodeGrid.removeAllViews()
        val columns=((resources.configuration.screenWidthDp-32)/72).coerceIn(2,6)
        for (chunk in numbers().chunked(columns)) {
            val strip=box(true)
            for (i in 0 until columns) {
                val number=chunk.getOrNull(i)
                val child=if(number == null) View(this) else button(number.toString()) {
                    if (!selection.add(number)) selection.remove(number)
                    refresh()
                }.also { episodeButtons[number]=it }
                strip.addView(child,LayoutParams(0,-2,1f).apply { if(i>0)marginStart=dp(5) })
            }
            episodeGrid.addView(strip,params(6))
        }
        setEpisodes(numbers().take(1).toSet())
        message("共 ${numbers().size} 集，${list.size} 个文件。默认只选首集。")
        scroll.post { scroll.smoothScrollTo(0,titleField.top-dp(42)) }
    }

    private fun setEpisodes(next:Set<Int>) {
        selection.clear()
        selection.addAll(next)
        refresh()
    }

    private fun labelFor(q:Int?)=when(q) { null->"优先原片，其次最高";0->"原片（未标注分辨率）";else->"${q}P" }
    private fun chooseQuality() {
        if(sources.isEmpty())return
        val options = listOf<Int?>(null) + qualities()
        val labels=options.map { q -> if (q == null)labelFor(q) else "${labelFor(q)} · ${sources.count{it.quality==q}} 集" }
        AlertDialog.Builder(this).setTitle("可用画质").setSingleChoiceItems(labels.toTypedArray(),options.indexOf(chosen)) { dialog,index ->
            chosen=options[index]
            refresh()
            dialog.dismiss()
        }.setNegativeButton("取消",null).show()
    }

    private fun refresh() {
        qualityRow.isEnabled=sources.isNotEmpty() && !busy
        if(sources.isNotEmpty())qualityRow.text="画质 · ${labelFor(chosen)}  ›"
        val available=sources.filter { chosen == null || chosen==it.quality }.mapTo(hashSetOf()) { it.episode }
        for ((n,b) in episodeButtons) {
            val checked=n in selection
            b.isSelected=checked
            b.setTextColor(if (checked) bg else primary)
            b.background=shape(if (checked) accent else card)
            b.contentDescription="第 $n 集，"+(if(checked) "已选" else "未选")
            b.text=if(n in available) n.toString() else "$n 缺"
        }
        val plan = if (selection.isEmpty() || !available.containsAll(selection)) null else VideoSavePlan.select(sources, selection, chosen)
        val amount=if(plan != null && plan.all { it.bytes>0 }) " · %.1f MB".format(plan.sumOf {it.bytes}/1048576.0) else ""
        summary.text=when {
            sources.isEmpty()->"请选择来源"
            selection.isEmpty()->"尚未选择剧集"
            plan == null ->"${selection.count{it !in available}} 集缺少所选画质，请调整选择"
            else->"已选 ${selection.size} / ${numbers().size} 集$amount"
        }
        save.isEnabled=plan != null && !busy
        save.alpha=if(save.isEnabled)1f else 0.45f
        save.text=if (plan == null) "开始保存" else "保存 ${plan.size} 集到相册"
    }

    private fun confirm() {
        if (busy) return
        hideKeyboard()
        val title=try { VideoSavePlan.safeTitle(titleField.text.toString()) } catch(e:IllegalArgumentException) {
            titleField.error=e.message;titleField.requestFocus();return
        }
        val plan=VideoSavePlan.select(sources,selection,chosen)
        val info=plan.take(6).joinToString("\n") { it.toString() } + if(plan.size>6) "\n共 ${plan.size} 集" else ""
        AlertDialog.Builder(this).setTitle("确认保存到相册").setMessage("$title\n$info\n\n请确认你有权保存这些视频。原片已有的水印会保留。")
            .setPositiveButton("开始保存") { _,_->start(title,plan) }.setNegativeButton("取消",null).show()
    }

    private fun message(text:String){status.text=text}
    private fun post(action:()->Unit) { main.post { if(!isDestroyed && !isFinishing) action() } }
    private fun setBusy(value:Boolean, downloading:Boolean) {
        busy=value
        fun enable(view:View) {
            view.isEnabled=!value
            if(view is ViewGroup)for(index in 0 until view.childCount)enable(view.getChildAt(index))
        }
        enable(body)
        save.visibility=if(value)View.GONE else View.VISIBLE
        controls.visibility=if(value && downloading)View.VISIBLE else View.GONE
        progress.visibility=if(value)View.VISIBLE else View.GONE
        progress.isIndeterminate=!downloading
        pause.text="暂停"
        pause.isEnabled=true
        stop.isEnabled=true
        if(!value)refresh()
    }

    private fun wifiNetwork():Network {
        val service=requireNotNull(getSystemService(ConnectivityManager::class.java)) { "无法检测网络" }
        val network=service.activeNetwork ?: throw IllegalArgumentException("请连接 Wi-Fi 后重试")
        require(service.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true) { "当前不是 Wi-Fi，未使用移动数据" }
        return network
    }

    private fun checkpoint() {
        while(paused && !cancelled)Thread.sleep(120)
        if(cancelled || Thread.interrupted())throw CancellationException()
    }

    private fun problem(error:Throwable)=when(error) {
        is IllegalArgumentException -> error.message?.takeIf { it.length<85 && !it.contains("://") } ?: "无法识别视频或来源"
        is SecurityException -> "没有读取权限，请重新选择或分享文件"
        is java.net.SocketTimeoutException -> "连接超时，请重试"
        is IOException -> "读写失败，请检查网络、文件或可用空间"
        else -> "无法保存，请确认是完整的 MP4 原片"
    }

    private fun start(title:String,plan:List<VideoSource>) {
        if(busy)return
        cancelled=false
        paused=false
        val onlyWifi=wifi.isChecked
        settings.edit().putInt("quality",chosen ?: -1).putBoolean("wifi",onlyWifi).apply()
        setBusy(true,true)
        progress.progress=0
        message("准备保存…")
        worker.execute {
            val remaining=plan.mapTo(sortedSetOf()) { it.episode }
            var saved=0
            var skipped=0
            var failure=""
            try {
                val network=if(onlyWifi && plan.any { it.address.startsWith("https:",true) })wifiNetwork() else null
                for((index,source) in plan.withIndex()) {
                    checkpoint()
                    var last=0L
                    try {
                        val written=transfer.save(title,source,network) { bytes,total ->
                            checkpoint()
                            val now=SystemClock.elapsedRealtime()
                            if(now-last>=300 && bytes>=0) {
                                last=now
                                val fraction=if(total>0)(bytes.toDouble()/total).coerceIn(0.0,1.0) else 0.0
                                val info=if(total>0) "${(fraction*100).toInt()}%" else "%.1f MB".format(bytes/1048576.0)
                                post {
                                    if(!paused && !cancelled) {
                                        message("第 ${source.episode} 集 · $info · ${index+1}/${plan.size}")
                                        progress.progress=((index+fraction)*1000/plan.size).toInt()
                                    }
                                }
                            }
                        }
                        remaining.remove(source.episode)
                        if(written)saved++ else skipped++
                    } catch(e:Exception) {
                        if(cancelled || e is CancellationException || e is InterruptedException)break
                        failure="第 ${source.episode} 集：${problem(e)}"
                    }
                }
            } catch(e:Exception) { if(!cancelled)failure=problem(e) }
            finally {
                val report="已保存 $saved 集，跳过 $skipped 集"+when {
                    cancelled -> "。任务已取消"
                    remaining.isNotEmpty() -> "，剩余 ${remaining.size} 集可重试。\n$failure"
                    else -> "。请到系统相册查看"
                }
                post {
                    setBusy(false,false)
                    if (remaining.isNotEmpty()) {
                        setEpisodes(remaining)
                        save.text = "重试剩余 ${remaining.size} 集"
                    }
                    message(report)
                }
            }
        }
    }

    private fun cancel() {
        cancelled=true
        paused=false
        pause.isEnabled=false
        stop.isEnabled=false
        message("正在取消并清理未完成的文件…")
    }

    @Deprecated("Activity back compatibility")
    override fun onBackPressed() {
        if(!busy) { finish();return }
        AlertDialog.Builder(this).setTitle("停止当前任务？").setMessage("已保存的剧集不会删除。")
            .setPositiveButton("停止并返回") { _,_->cancel();finish() }.setNegativeButton("留在此页",null).show()
    }
    override fun onDestroy() {
        cancelled=true
        worker.shutdownNow()
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
