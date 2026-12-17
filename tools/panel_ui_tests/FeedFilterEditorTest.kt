package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Switch
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
@LooperMode(LooperMode.Mode.PAUSED)
@ConscryptMode(ConscryptMode.Mode.OFF)
class FeedFilterEditorTest {
    private fun nodes(root: View): List<View> = listOf(root) + if (root is ViewGroup) {
        (0 until root.childCount).flatMap { nodes(root.getChildAt(it)) }
    } else emptyList()

    private fun sheet(): PanelSheet {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return nodes(ShadowDialog.getLatestDialog().window!!.decorView).filterIsInstance<PanelSheet>().single()
    }

    private fun click(root: View, label: String) {
        assertTrue(nodes(root).filterIsInstance<TextView>().first { it.text.toString() == label }.performClick())
    }

    @Before fun reset() {
        Hooks.gBlockedFeedTags = emptySet()
        Hooks.gBlockedFeedVideoTypes = emptySet()
        Hooks.gBlockMotionComicOn = false
        FeedTagRegistry.reset()
        FeedVideoTypeRegistry.reset()
        FeedFilterDiagnostics.reset()
    }

    @Test fun pendingTagInputIsSavedAndPersists() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        Hooks.gPrefs = activity.getSharedPreferences("feed-filter-test", 0).also { it.edit().clear().commit() }
        FeedTagEditor.show(activity, Hooks.panelPalette(activity))
        val root = sheet()
        nodes(root).filterIsInstance<EditText>().first().setText("都市爱情 | 悬疑")
        click(root, "完成")
        assertEquals(setOf("都市爱情", "悬疑"), Hooks.gBlockedFeedTags)
        assertEquals(setOf("都市爱情", "悬疑"), FeedTagPolicy.decode(Hooks.gPrefs!!.getString("blocked_feed_tags", "")))
    }

    @Test fun searchDoesNotChangeSavedTags() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        Hooks.gPrefs = activity.getSharedPreferences("feed-filter-search-test", 0)
        Hooks.gBlockedFeedTags = setOf("都市爱情", "悬疑")
        FeedTagEditor.show(activity, Hooks.panelPalette(activity))
        val root = sheet()
        val inputs = nodes(root).filterIsInstance<EditText>()
        assertEquals(2, inputs.size)
        inputs[1].setText("爱情")
        click(root, "完成")
        assertEquals(setOf("都市爱情", "悬疑"), Hooks.gBlockedFeedTags)
    }

    @Test fun removingLastTypePersistsEmptyWithoutReaddingDefaults() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        Hooks.gPrefs = activity.getSharedPreferences("feed-filter-type-test", 0).also { it.edit().clear().commit() }
        Hooks.gBlockMotionComicOn = true
        Hooks.gBlockedFeedVideoTypes = setOf("1004")
        FeedVideoTypeEditor.show(activity, Hooks.panelPalette(activity))
        val first = sheet()
        val toggle = nodes(first).filterIsInstance<Switch>().single { it.tag == "KEJIYU_TYPE_1004" }
        assertTrue(toggle.isChecked)
        toggle.performClick()
        assertTrue(Hooks.gBlockedFeedVideoTypes.isEmpty())
        assertTrue(Hooks.gPrefs!!.contains("blocked_feed_video_types"))
        assertEquals("", Hooks.gPrefs!!.getString("blocked_feed_video_types", "missing"))
        ShadowDialog.getLatestDialog().dismiss()
        FeedVideoTypeEditor.show(activity, Hooks.panelPalette(activity))
        val reopened = nodes(sheet()).filterIsInstance<Switch>().single { it.tag == "KEJIYU_TYPE_1004" }
        assertFalse(reopened.isChecked)
    }

    @Test fun bothEditorsUseShortCopyWithoutDiagnosticBlocks() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val forbidden = listOf("contentType", "categorySchema", "内部类型", "读取统计", "推荐流检查", "本次已读", "宿主")
        fun verifyCompact(root: View) {
            val labels = nodes(root).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(labels.none { label -> forbidden.any(label::contains) })
            assertTrue(labels.all { it.length <= 45 })
        }
        FeedTagEditor.show(activity, Hooks.panelPalette(activity))
        verifyCompact(sheet())
        ShadowDialog.getLatestDialog().dismiss()
        FeedVideoTypeEditor.show(activity, Hooks.panelPalette(activity))
        val root = sheet()
        verifyCompact(root)
        assertTrue(nodes(root).filterIsInstance<PanelSection>().any { it.title == "屏蔽类型" })
        val other = nodes(root).filterIsInstance<PanelSection>().single { it.title == "其他类型" }
        assertEquals(View.GONE, other.body.visibility)
        val comic = nodes(root).filterIsInstance<Switch>().single { it.tag == "KEJIYU_TYPE_1004" }
        assertTrue(comic.minimumHeight >= Hooks.dp(activity, 44f))
    }

    @Test fun officialSubcategoryDoesNotRenameAnEntireVideoType() {
        assertEquals("短剧连播", FeedVideoTypePolicy.displayLabel("1", listOf("真人剧")))
        assertEquals("漫剧", FeedVideoTypePolicy.displayLabel("1004", listOf("AI剧")))
        assertEquals("新分类", FeedVideoTypePolicy.displayLabel("9999", listOf("新分类")))
        assertEquals("其他类型", FeedVideoTypePolicy.displayLabel("9999"))
    }

    @Test fun realPersonSwitchUsesItsOwnRuleInsteadOfBlockingAllSeries() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        FeedVideoTypeEditor.show(activity, Hooks.panelPalette(activity))
        val toggle = nodes(sheet()).filterIsInstance<Switch>().single { it.tag == "KEJIYU_TYPE_official:真人剧" }
        toggle.performClick()
        assertEquals(setOf(FeedVideoTypePolicy.REAL_PERSON), Hooks.gBlockedFeedVideoTypes)
        assertFalse("1" in Hooks.gBlockedFeedVideoTypes)
        assertFalse("7" in Hooks.gBlockedFeedVideoTypes)
    }

    @Test fun typeRowsUseSwitchesAndPersistOnRowTap() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        Hooks.gPrefs = activity.getSharedPreferences("feed-filter-row-test", 0).also { it.edit().clear().commit() }
        FeedVideoTypeEditor.show(activity, Hooks.panelPalette(activity))
        val root = sheet()
        val toggle = nodes(root).filterIsInstance<Switch>().single { it.tag == "KEJIYU_TYPE_1" }
        assertFalse(toggle.isChecked)
        assertTrue((toggle.parent as View).performClick())
        assertTrue(toggle.isChecked)
        assertTrue("1" in Hooks.gBlockedFeedVideoTypes)
        assertTrue("1" in FeedVideoTypePolicy.decode(Hooks.gPrefs!!.getString("blocked_feed_video_types", "")))
        (toggle.parent as View).performClick()
        assertFalse(toggle.isChecked)
        assertTrue(Hooks.gBlockedFeedVideoTypes.isEmpty())
    }

}
