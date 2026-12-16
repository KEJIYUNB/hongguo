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
class MineCardsEditorTest {
    private lateinit var activity: Activity
    private lateinit var controller: org.robolectric.android.controller.ActivityController<Activity>

    @Before fun prepare() {
        controller = Robolectric.buildActivity(Activity::class.java).setup()
        activity = controller.get()
        Hooks.gCurrentActivity = activity
        Hooks.gPrefs = activity.getSharedPreferences("mine-cards-editor", Context.MODE_PRIVATE)
        Hooks.gPrefs!!.edit().clear().commit()
        MineCardsControls.load(Hooks.gPrefs!!)
        setChoices(listOf(MineCardChoice("type:Order", "商城"), MineCardChoice("type:Message", "消息"),
            MineCardChoice("type:GameCenter", "游戏中心")))
    }

    @After fun cleanup() {
        ShadowDialog.getShownDialogs().filterIsInstance<SmoothDialog>().forEach { it.cancel() }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        controller.pause().stop().destroy()
    }

    private fun setChoices(items: List<MineCardChoice>) {
        MineCardsControls::class.java.getDeclaredField("items").apply { isAccessible = true }
            .set(MineCardsControls, items)
    }

    private fun nodes(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()

    private fun open(): Dialog {
        MineCardsEditor.show(activity, Hooks.panelPalette(activity))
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

    @Test fun newFeatureDisabledWithWholeBlockAsDefaultMode() {
        val dialog = open()
        assertFalse(toggle(dialog, "隐藏个人功能区").isChecked)
        assertFalse(toggle(dialog, "只屏蔽选中的按钮").isChecked)
        assertFalse(toggle(dialog, "只屏蔽选中的按钮").isEnabled)
        assertFalse(toggle(dialog, "消息").isEnabled)
        assertEquals(6, nodes(dialog.window!!.decorView).filterIsInstance<Switch>().size)
    }

    @Test fun bannerSwitchExistsBeforeAnyCardLoadsAndSurvivesRefresh() {
        setChoices(emptyList())
        val dialog = open()
        val name = "隐藏个人页推广横幅"
        assertFalse(toggle(dialog, name).isChecked)
        assertTrue(toggle(dialog, name).isEnabled)
        (row(dialog, name).parent as View).performClick()
        assertTrue(Hooks.gPrefs!!.getBoolean("mine_cards_hide_banner", false))
        assertFalse(MineCardsControls.enabled)
        assertTrue(MineCardsControls.hidden.isEmpty())
        setChoices(listOf(MineCardChoice("type:Message", "消息"), MineCardChoice("type:Follow", "追更")))
        repeat(3) { click(dialog, "重新读取当前按钮") }
        assertEquals(1, nodes(dialog.window!!.decorView).filterIsInstance<Switch>().count { it.contentDescription == name })
        assertTrue(toggle(dialog, name).isChecked)
        assertFalse(toggle(dialog, "消息").isChecked)
        assertFalse(toggle(dialog, "追更").isChecked)
        dialog.cancel()
        MineCardsControls.load(Hooks.gPrefs!!)
        val reopened = open()
        assertTrue(toggle(reopened, name).isChecked)
        toggle(reopened, name).isChecked = false
        assertFalse(Hooks.gPrefs!!.getBoolean("mine_cards_hide_banner", true))
    }

    @Test fun mainToggleDoesNotSilentlyEnableIndividualMode() {
        val dialog = open()
        toggle(dialog, "隐藏个人功能区").isChecked = true
        assertTrue(MineCardsControls.enabled)
        assertFalse(MineCardsControls.individual)
        assertTrue(toggle(dialog, "只屏蔽选中的按钮").isEnabled)
        assertFalse(toggle(dialog, "消息").isEnabled)
        assertTrue(Hooks.gPrefs!!.getBoolean(MineCardsControls.ENABLED, false))
        assertFalse(Hooks.gPrefs!!.getBoolean(MineCardsControls.INDIVIDUAL, false))
    }

    @Test fun customSelectionPersistsAcrossWholeBlockAndDisabledModes() {
        val dialog = open()
        toggle(dialog, "隐藏个人功能区").isChecked = true
        toggle(dialog, "只屏蔽选中的按钮").isChecked = true
        val message = toggle(dialog, "消息")
        assertTrue(message.isEnabled)
        message.isChecked = true
        assertEquals(setOf("type:Message"), MineCardsControls.hidden)
        assertEquals(setOf("type:Message"), MineCardsPolicy.decode(Hooks.gPrefs!!.getString(MineCardsControls.BLOCKED, "").orEmpty()))
        toggle(dialog, "只屏蔽选中的按钮").isChecked = false
        assertFalse(message.isEnabled)
        assertTrue(message.isChecked)
        toggle(dialog, "隐藏个人功能区").isChecked = false
        assertFalse(toggle(dialog, "只屏蔽选中的按钮").isEnabled)
        toggle(dialog, "隐藏个人功能区").isChecked = true
        toggle(dialog, "只屏蔽选中的按钮").isChecked = true
        assertTrue(message.isEnabled)
        assertTrue(message.isChecked)
    }

    @Test fun repeatedRefreshDoesNotDuplicateSwitchesOrSummary() {
        MineCardsControls.setEnabled(Hooks.gPrefs, true)
        MineCardsControls.setIndividual(Hooks.gPrefs, true)
        val dialog = open()
        repeat(5) { index ->
            setChoices(listOf(MineCardChoice("type:Future", "新入口$index")))
            click(dialog, "重新读取当前按钮")
            val all = nodes(dialog.window!!.decorView)
            assertEquals(4, all.filterIsInstance<Switch>().size)
            assertTrue(all.filterIsInstance<TextView>().any { it.text.toString() == "1 项设置 · 0 项已开启" })
            assertFalse(all.filterIsInstance<TextView>().any { it.text.toString() == "消息" })
            assertTrue(toggle(dialog, "新入口$index").isEnabled)
            assertFalse(toggle(dialog, "新入口$index").isChecked)
        }
    }

    @Test fun emptyStateExplainsLoadingAndRefreshCanPopulateWithoutTurningOffWholeHide() {
        MineCardsControls.setEnabled(Hooks.gPrefs, true)
        setChoices(emptyList())
        val dialog = open()
        assertEquals(3, nodes(dialog.window!!.decorView).filterIsInstance<Switch>().size)
        assertTrue(nodes(dialog.window!!.decorView).filterIsInstance<TextView>().any {
            it.text.toString().contains("请先进入“我的”主页加载")
        })
        setChoices(listOf(MineCardChoice("type:Future", "后加载按钮")))
        click(dialog, "重新读取当前按钮")
        assertEquals(4, nodes(dialog.window!!.decorView).filterIsInstance<Switch>().size)
        assertFalse(toggle(dialog, "后加载按钮").isEnabled)
        assertTrue(MineCardsControls.enabled)
        assertFalse(MineCardsControls.individual)
    }

    @Test fun fullRowsToggleAndClearCustomSelection() {
        val dialog = open()
        (row(dialog, "隐藏个人功能区").parent as View).performClick()
        (row(dialog, "只屏蔽选中的按钮").parent as View).performClick()
        assertTrue(MineCardsControls.individual)
        for (title in listOf("商城", "消息", "游戏中心")) {
            (row(dialog, title).parent as View).performClick()
            assertTrue(toggle(dialog, title).isChecked)
        }
        assertEquals(3, MineCardsControls.hidden.size)
        for (title in listOf("商城", "消息", "游戏中心")) {
            (row(dialog, title).parent as View).performClick()
        }
        assertTrue(MineCardsControls.hidden.isEmpty())
    }
}
