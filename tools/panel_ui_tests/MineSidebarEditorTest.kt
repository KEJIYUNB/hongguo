package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import xyz.kejiyu.hongguo.SmoothDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class MineSidebarEditorTest {
    private lateinit var activity: Activity
    private lateinit var controller: org.robolectric.android.controller.ActivityController<Activity>

    @Before fun prepare() {
        controller = Robolectric.buildActivity(Activity::class.java).setup()
        activity = controller.get()
        Hooks.gCurrentActivity = activity
        Hooks.gPrefs = activity.getSharedPreferences("mine-sidebar-editor", Context.MODE_PRIVATE)
        Hooks.gPrefs!!.edit().clear().commit()
        MineSidebarControls.load(Hooks.gPrefs!!)
        setChoices(listOf(MineSidebarItem("type:1", "添加好友"), MineSidebarItem("type:2", "设置"),
            MineSidebarItem("type:3", "游戏中心")))
    }

    @After fun cleanup() {
        ShadowDialog.getShownDialogs().filterIsInstance<SmoothDialog>().forEach { it.cancel() }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        controller.pause().stop().destroy()
    }

    private fun setChoices(items: List<MineSidebarItem>) {
        MineSidebarControls::class.java.getDeclaredField("items").apply { isAccessible = true }
            .set(MineSidebarControls, items)
    }

    private fun nodes(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()

    private fun open(): Dialog {
        MineSidebarEditor.show(activity, Hooks.panelPalette(activity))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return ShadowDialog.getShownDialogs().last { it.isShowing }
    }

    private fun row(dialog: Dialog, title: String): ViewGroup = nodes(dialog.window!!.decorView)
        .filterIsInstance<TextView>().first { it.text.toString() == title }.parent as ViewGroup

    private fun toggle(dialog: Dialog, title: String): Switch = nodes(row(dialog, title).parent as View)
        .filterIsInstance<Switch>().first()

    private fun click(dialog: Dialog, label: String) {
        nodes(dialog.window!!.decorView).filterIsInstance<TextView>().first { it.text.toString() == label }.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test fun initialModeAndDynamicNames() {
        val dialog = open()
        assertFalse(toggle(dialog, "逐个屏蔽侧栏入口").isChecked)
        assertFalse(toggle(dialog, "游戏中心").isEnabled)
        assertEquals(4, nodes(dialog.window!!.decorView).filterIsInstance<Switch>().size)
        assertTrue(nodes(dialog.window!!.decorView).filterIsInstance<TextView>().any { it.text.toString() == "我的侧边栏" })
    }

    @Test fun editsPersistAndModeDisableKeepsSelection() {
        val dialog = open()
        toggle(dialog, "逐个屏蔽侧栏入口").isChecked = true
        val game = toggle(dialog, "游戏中心")
        assertTrue(game.isEnabled)
        game.isChecked = true
        assertTrue("type:3" in MineSidebarControls.hidden)
        assertTrue(MineSidebarPolicy.decode(Hooks.gPrefs!!.getString(MineSidebarControls.BLOCKED, "").orEmpty()).contains("type:3"))
        toggle(dialog, "逐个屏蔽侧栏入口").isChecked = false
        assertFalse(game.isEnabled)
        assertTrue(game.isChecked)
        assertTrue("type:3" in MineSidebarControls.hidden)
    }

    @Test fun repeatedReloadReplacesChoicesAndSummaryWithoutAccumulatingSwitches() {
        MineSidebarControls.setEnabled(Hooks.gPrefs, true)
        val dialog = open()
        repeat(5) { index ->
            setChoices(listOf(MineSidebarItem("type:8", "动态入口$index")))
            click(dialog, "重新读取当前名单")
            val all = nodes(dialog.window!!.decorView)
            assertEquals(2, all.filterIsInstance<Switch>().size)
            assertTrue(all.filterIsInstance<TextView>().any { it.text.toString() == "1 项设置 · 0 项已开启" })
            assertFalse(all.filterIsInstance<TextView>().any { it.text.toString() == "游戏中心" })
            assertTrue(toggle(dialog, "动态入口$index").isEnabled)
        }
    }

    @Test fun emptyListExplainsHowToDiscoverThenCanRefresh() {
        setChoices(emptyList())
        val dialog = open()
        assertEquals(1, nodes(dialog.window!!.decorView).filterIsInstance<Switch>().size)
        assertTrue(nodes(dialog.window!!.decorView).filterIsInstance<TextView>().any {
            it.text.toString().contains("请先展开“我的”页面右侧侧栏")
        })
        setChoices(listOf(MineSidebarItem("type:7", "后加载入口")))
        click(dialog, "重新读取当前名单")
        assertEquals(2, nodes(dialog.window!!.decorView).filterIsInstance<Switch>().size)
    }

    @Test fun entireRowTogglesAndAllSelectionsCanBeCleared() {
        val dialog = open()
        val mode = toggle(dialog, "逐个屏蔽侧栏入口")
        (row(dialog, "逐个屏蔽侧栏入口").parent as View).performClick()
        assertTrue(mode.isChecked)
        for (title in listOf("添加好友", "设置", "游戏中心")) {
            (row(dialog, title).parent as View).performClick()
            assertTrue(toggle(dialog, title).isChecked)
        }
        assertEquals(3, MineSidebarControls.hidden.size)
        for (title in listOf("添加好友", "设置", "游戏中心")) {
            (row(dialog, title).parent as View).performClick()
        }
        assertTrue(MineSidebarControls.hidden.isEmpty())
    }
}
