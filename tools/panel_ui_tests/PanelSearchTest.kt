package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PanelSearchTest {
    private val controller = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = controller.get()
    private val palette = Hooks.panelPalette(activity)
    private val sheet = PanelSheet(activity, palette, "模块", "设置")
    private val search = PanelSearch(sheet, palette)
    private val input get() = children(sheet).filterIsInstance<EditText>().single()
    private fun children(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { children(view.getChildAt(it)) } else emptyList()
    private fun section(name: String, open: Boolean = false) = PanelSection(activity, name, palette, open).also { search.menu.addView(it) }
    private fun row(group: PanelSection, title: String, description: String = "") =
        PanelUi.row(activity, title, description, false, palette, false, true).also { (row, toggle) ->
            group.addSetting(row, toggle)
            search.add(group, row, title, description)
        }
    private fun layout(w: Int = 360, h: Int = 640) {
        repeat(2) {
            sheet.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            sheet.layout(0, 0, w, h)
        }
    }
    private fun results() = children(sheet.content).mapNotNull { it.contentDescription?.toString()?.takeIf { text -> text.startsWith("定位到") } }
    @After fun close() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1700))
        controller.pause().stop().destroy()
    }

    @Test fun typingFindsRelatedSettingsByPurposeAndSupportsVariants() {
        val items = listOf("默认倍速", "默认最高画质", "隐藏画质切换提示", "定时关闭软件", "无触控自动关闭软件", "隐藏评论", "双击打开评论区", "隐藏底部 Tab 栏", "隐藏视频进度条", "打开后不自动播放", "隐藏点赞", "隐藏首页频道", "重新查询适配").map {
            PanelSearchIndex.Item(it, if (it == "隐藏点赞") "右侧互动控件" else "其他", if (it == "隐藏点赞") "透明显示" else "")
        }
        fun query(text: String) = PanelSearchIndex.search(items, text).matches.map { it.label }
        assertEquals(listOf("定时关闭软件", "无触控自动关闭软件"), query("睡觉"))
        assertEquals("默认倍速", query("ＢＥＩＳＵ").first())
        assertEquals("默认最高画质", query("超清").first())
        assertEquals("隐藏底部 Tab 栏", query("底部 tAb").first())
        assertEquals("隐藏视频进度条", query("进度条 固定").first())
        assertEquals("打开后不自动播放", query("不记历史").first())
        assertEquals("隐藏点赞", query("爱心").first())
        assertEquals("隐藏点赞", query("右侧 透明度").first())
        assertEquals("双击打开评论区", query("横屏评论").first())
        assertEquals("重新查询适配", query("自动查询").first())
        assertEquals("隐藏首页频道", query("逐个屏蔽频道").first())
        assertTrue(query("完全无关的词").isEmpty())
        assertTrue(query("　").isEmpty())
        val result=PanelSearchIndex.search(items,"默认最高画质")
        assertEquals("隐藏画质切换提示",result.suggestions.single().label)
        assertTrue(result.suggestions.none { it in result.matches })
    }

    @Test fun sameSearchPanelRespectsDomesticAndOverseasRows() {
        for (overseas in listOf(false,true)) {
            val page=PanelSheet(activity,palette,"模块","搜索")
            val lookup=PanelSearch(page,palette)
            val group=PanelSection(activity,"视频画面与控件",palette)
            lookup.menu.addView(group)
            val desc=if(overseas) "隐藏首页观看完整短剧入口" else "隐藏国版视频右下角的清屏入口"
            val (entry,toggle)=PanelUi.row(activity,"选集相关功能",desc,false,palette,false,true)
            group.addSetting(entry,toggle)
            lookup.add(group,entry,"选集相关功能",desc)
            val field=children(page).filterIsInstance<EditText>().single()
            for (term in listOf("清屏入口","完整短剧","xj","选集")) {
                field.setText(term)
                val count=children(page.content).count { it.contentDescription?.startsWith("定位到")==true }
                assertEquals("$overseas $term",if ((overseas && term=="清屏入口") || (!overseas && term=="完整短剧")) 0 else 1,count)
            }
        }
    }

    @Test fun relatedItemsAreSeparateAndNeverExecuteOnSelection() {
        val group=section("播放、画质与下载")
        row(group,"默认最高画质")
        val (notice,toggle)=row(group,"隐藏画质切换提示")
        notice.setOnClickListener { toggle.isChecked=true }
        activity.setContentView(sheet)
        layout()
        input.setText("超清")
        layout()
        assertEquals(2,results().size)
        assertTrue(children(sheet).filterIsInstance<TextView>().any { it.text.toString()=="你可能还想找" })
        val second=children(sheet).single { it.contentDescription==results().last() }
        second.performClick()
        layout()
        assertNotNull(notice.foreground)
        assertFalse(toggle.isChecked)
    }

    @Test fun onlyRegisteredRowsAreVisibleAndLookupUsesTheCurrentHost() {
        val group=section("视频画面与控件")
        row(group,"选集相关功能","隐藏首页观看完整短剧入口")
        row(group,"隐藏评论")
        input.setText("完整短剧")
        assertEquals(1,results().size)
        input.setText("清屏入口")
        assertTrue(results().isEmpty())
        input.setText("超清")
        assertTrue(results().isEmpty())
        input.setText("评论")
        assertEquals(1,results().size)
        input.setText(" ")
        assertEquals(View.VISIBLE, search.menu.visibility)
    }

    @Test fun resultExpandsOriginalSectionWithoutInvokingActionsOrSavingSwitches() {
        val other=section("模块与快捷入口",true)
        repeat(12) { row(other,"设置 $it") }
        val group=section("版本与适配")
        val (row, toggle)=row(group,"重新查询适配")
        var calls=0
        row.setOnClickListener { calls++ }
        toggle.setOnCheckedChangeListener { _,_->calls++ }
        activity.setContentView(sheet)
        layout()
        input.setText("重新适配")
        layout()
        assertEquals(View.GONE,search.menu.visibility)
        assertEquals(1,results().size)
        children(sheet).single { it.contentDescription==results().single() }.performClick()
        layout()
        assertEquals(0,calls)
        assertEquals("",input.text.toString())
        assertEquals(View.VISIBLE,other.body.visibility)
        assertEquals(View.VISIBLE,group.body.visibility)
        assertTrue(sheet.scroll.scrollY>0)
        assertNotNull(row.foreground)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1650))
        assertNull(row.foreground)
        row.performClick()
        assertEquals(1,calls)
    }

    @Test fun emptySuggestionsBackClearAndCompactLayoutKeepMenuUsable() {
        val group=section("测试",true)
        repeat(12) { row(group,"原设置 $it") }
        row(group,"定时关闭软件")
        activity.setContentView(sheet)
        layout(320,568)
        sheet.scroll.scrollTo(0,240)
        val before=sheet.scroll.scrollY
        input.setText("没有匹配")
        layout(320,568)
        assertTrue(children(sheet).filterIsInstance<TextView>().any { it.text.startsWith("没有找到") })
        children(sheet).filterIsInstance<TextView>().single { it.text.toString()=="睡眠" }.performClick()
        assertEquals(1,results().size)
        assertTrue(search.onKey(KeyEvent.KEYCODE_BACK,KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK)))
        layout(320,568)
        assertEquals(before,sheet.scroll.scrollY)
        assertEquals(View.VISIBLE,group.body.visibility)
        assertFalse(search.onKey(KeyEvent.KEYCODE_BACK,KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK)))
        input.setText("睡眠")
        children(sheet).single { it.contentDescription=="清空搜索" }.performClick()
        assertEquals(View.VISIBLE,search.menu.visibility)
        assertTrue(input.text.isEmpty())
        layout(720,320)
        assertEquals(View.GONE,sheet.heading.visibility)
        assertTrue(sheet.scroll.height>48)
        layout(360,720)
        assertEquals(View.VISIBLE,sheet.heading.visibility)
    }
}
