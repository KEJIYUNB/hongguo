package xyz.kejiyu.hongguo

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29,34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class VideoSaveTest {
    private fun descendants(v: View): List<View> = listOf(v) + if (v is ViewGroup)
        (0 until v.childCount).flatMap { descendants(v.getChildAt(it)) } else emptyList()

    private val rows = "1 720P https://example.com/a.mp4\n1 1080P https://example.com/b.mp4\n2 720P https://example.com/c.mp4"

    @Test fun selectAndConfirmDoesNotDownloadWithoutExplicitApproval() {
        val owner = Robolectric.buildActivity(VideoSaveActivity::class.java).setup()
        try {
            val root = owner.get().window.decorView
            fun click(label: String) = descendants(root).filterIsInstance<Button>().single { it.text.toString() == label }.performClick()
            fun field(prompt: String) = descendants(root).filterIsInstance<EditText>().single { it.hint.toString().contains(prompt) }
            fun text(label: String) = descendants(root).filterIsInstance<TextView>().any { it.text.toString().contains(label) }
            assertTrue(click("填写直链"))
            field("https").setText(rows)
            assertTrue(click("载入链接清单"))
            assertTrue(text("已选 1 / 2 集"))
            assertTrue(click("全选"))
            assertTrue(text("已选 2 / 2 集"))
            assertTrue(click("反选"))
            assertTrue(text("尚未选择剧集"))
            field("范围").setText("2,1")
            assertTrue(click("按范围选"))
            field("剧名").setText("样本剧")
            assertTrue(click("保存 2 集到相册"))
            val confirm = ShadowAlertDialog.getLatestAlertDialog()
            assertTrue(confirm.isShowing)
            confirm.cancel()
            assertTrue(text("已选 2 / 2 集"))
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun availableQualityListKeepsAutomaticChoice() {
        val owner = Robolectric.buildActivity(VideoSaveActivity::class.java).setup()
        try {
            val root=owner.get().window.decorView
            fun click(prefix: String) = descendants(root).filterIsInstance<Button>().single { it.text.toString().startsWith(prefix) }.performClick()
            click("填写直链")
            descendants(root).filterIsInstance<EditText>().single { it.hint.toString().contains("https") }.setText(rows)
            click("载入链接清单")
            click("全选")
            click("画质 ·")
            val picker=ShadowAlertDialog.getLatestAlertDialog()
            assertEquals(3,picker.listView.adapter.count)
            assertEquals(0,picker.listView.checkedItemPosition)
            assertTrue(picker.listView.adapter.getItem(1).toString().contains("1080P"))
            assertTrue(picker.listView.adapter.getItem(2).toString().contains("720P"))
            picker.cancel()
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun rejectsWrongSourcesAndAmbiguousQuality() {
        for (s in listOf("file:///sdcard/1.mp4", "https://example.com/a.m3u8", "https://example.com/show.html", "http://example.com/a.mp4", "", "https://localhost/a.mp4", "0 720P https://example.com/a.mp4", rows+"\n1 720P https://example.com/d.mp4")) {
            assertTrue(runCatching { VideoSavePlan.parse(s) }.isFailure)
        }
        val sources=VideoSavePlan.parse(rows)
        assertEquals(listOf(1080,720),VideoSavePlan.select(sources,setOf(2,1),null).map { it.quality })
        assertEquals(listOf(720,720),VideoSavePlan.select(sources,setOf(1,2),720).map { it.quality })
        assertTrue(runCatching { VideoSavePlan.select(sources,setOf(1,2),1080) }.isFailure)
        assertTrue(runCatching { VideoSavePlan.select(sources,emptySet(),null) }.isFailure)
    }

    @Test fun rangeAndFileNames() {
        assertEquals(setOf(1,2,3,7),VideoSavePlan.episodes("1-3，2,7",setOf(1,2,3,7)))
        assertEquals(3,VideoSavePlan.number("剧名_第003集_1080P.mp4"))
        assertEquals(10,VideoSavePlan.number("EP10.mp4"))
        assertEquals(1,VideoSavePlan.number("001.mp4"))
        assertFalse(VideoSavePlan.safeTitle("../片名/剧名").contains('/'))
        assertTrue(runCatching { VideoSavePlan.episodes("1-4",setOf(1,2,4)) }.isFailure)
        assertTrue(runCatching { VideoSavePlan.episodes("2-1",setOf(1,2)) }.isFailure)
        assertTrue(runCatching { VideoSavePlan.episodes("",setOf(1)) }.isFailure)
    }
}
