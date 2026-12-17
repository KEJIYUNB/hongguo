package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29,34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class ShareVideoEntryTest {
    private val owner = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = owner.get()

    @After fun close() { owner.pause().stop().destroy() }

    @Test fun composeContentKeepsItsParentAndHeight() {
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val compose = FrameLayout(activity)
        root.addView(compose, LinearLayout.LayoutParams(-1,821))
        val entry = ShareVideoEntry.attachButton(root,1) { fail("mount must not execute a download") }
        root.measure(View.MeasureSpec.makeMeasureSpec(1264,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2247,View.MeasureSpec.AT_MOST))
        assertEquals("下载视频",entry.text.toString())
        assertSame(root,compose.parent)
        assertEquals(821,compose.measuredHeight)
        assertTrue(root.measuredHeight in 822 until 2247)
        assertTrue(entry.measuredHeight >= PanelUi.dp(activity,48f))
        assertSame(compose,root.getChildAt(0))
        assertSame(entry,root.getChildAt(1))
    }

    @Test fun reuseReplacesClickWithoutDuplicatingRows() {
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        var old = 0
        var active = 0
        val first = ShareVideoEntry.attachButton(root,0) { old++ }
        val second = ShareVideoEntry.attachButton(root,1) { active++ }
        assertSame(first,second)
        assertEquals(1,root.childCount)
        second.performClick()
        assertEquals(0,old)
        assertEquals(1,active)
    }

    @Test fun internationalToolbarRetainsCloseAction() {
        val header = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val title = TextView(activity)
        val close = View(activity)
        header.addView(title,LinearLayout.LayoutParams(0,-2,1f))
        header.addView(close,LinearLayout.LayoutParams(36,36))
        val item = ShareVideoEntry.attachButton(header,1) { }
        assertSame(title,header.getChildAt(0))
        assertSame(item,header.getChildAt(1))
        assertSame(close,header.getChildAt(2))
        assertEquals(-2,item.layoutParams.width)
    }

    @Test fun qualityIsLimitedToSupportedNativeOptions() {
        val available = listOf("Standard","High","SuperHigh","ExtremelyHigh")
        assertEquals("720P",ShareDownloadQuality.label("SuperHigh"))
        assertNull(ShareDownloadQuality.label("Unknown"))
        assertTrue(ShareDownloadQuality.eligible("SuperHigh","High",available))
        assertFalse(ShareDownloadQuality.eligible("SuperHigh","ExtremelyHigh",available))
        assertFalse(ShareDownloadQuality.eligible("SuperHigh","H_High",available))
        assertFalse(ShareDownloadQuality.eligible("Unknown","High",available))
        assertFalse(ShareDownloadQuality.eligible("High","Unknown",available))
    }

    @Test fun sharedDownloadEpisodeRangesPreserveValidation() {
        assertEquals(setOf(1, 2, 3, 7), ShareDownloadPlan.episodes("1-3，2,7", setOf(1, 2, 3, 7)))
        assertEquals(setOf(2, 3), ShareDownloadPlan.episodes("2～3", setOf(2, 3)))
        assertTrue(runCatching { ShareDownloadPlan.episodes("1-4", setOf(1, 2, 4)) }.isFailure)
        assertTrue(runCatching { ShareDownloadPlan.episodes("2-1", setOf(1, 2)) }.isFailure)
        assertTrue(runCatching { ShareDownloadPlan.episodes("", setOf(1)) }.isFailure)
    }

    @Test fun sharedDownloadTitlesRemainSafeForAlbumAndFolderNames() {
        assertEquals("样本剧", ShareDownloadPlan.safeTitle(" 样本剧 "))
        assertFalse(ShareDownloadPlan.safeTitle("../片名/剧名").contains('/'))
        assertFalse(ShareDownloadPlan.safeTitle("剧名\u202e.mp4").contains('\u202e'))
        assertTrue(runCatching { ShareDownloadPlan.safeTitle(" ... ") }.isFailure)
        assertTrue(runCatching { ShareDownloadPlan.safeTitle("剧".repeat(49)) }.isFailure)
    }

}
