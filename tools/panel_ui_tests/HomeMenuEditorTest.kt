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

internal enum class HomeMenuTestKind { RESERVE, OFFLINE_CACHE }
internal class HomeMenuTestTitle(val a: String, val b: String, val c: Boolean)
internal class HomeMenuTestRow(val kind: HomeMenuTestKind, val name: String, val icon: String, val dark: String, val route: String)
internal class HomeMenuTestSection(val title: HomeMenuTestTitle, val rows: List<HomeMenuTestRow>)
internal class HomeMenuTestUser(val login: Boolean, val name: String, val avatar: String, val pendant: String, val extra: String)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class HomeMenuEditorTest {
    private lateinit var activity: Activity
    private lateinit var controller: org.robolectric.android.controller.ActivityController<Activity>

    @Before fun prepare() {
        controller = Robolectric.buildActivity(Activity::class.java).setup()
        activity = controller.get()
        Hooks.gCurrentActivity = activity
        Hooks.gPrefs = activity.getSharedPreferences("home-menu-editor", Context.MODE_PRIVATE)
        Hooks.gPrefs!!.edit().clear().commit()
        HomeMenuControls.load(Hooks.gPrefs!!)
        Hooks::class.java.getDeclaredField("gMasterOn").apply { isAccessible = true }.setBoolean(Hooks, true)
        choices().clear()
    }

    @After fun cleanup() {
        ShadowDialog.getShownDialogs().filterIsInstance<SmoothDialog>().forEach { it.cancel() }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        controller.pause().stop().destroy()
    }

    @Suppress("UNCHECKED_CAST")
    private fun choices(): MutableMap<String, String> =
        HomeMenuControls::class.java.getDeclaredField("choices").apply { isAccessible = true }
            .get(HomeMenuControls) as MutableMap<String, String>

    private fun nodes(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()

    private fun open(): Dialog {
        HomeMenuEditor.show(activity, Hooks.panelPalette(activity))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return ShadowDialog.getShownDialogs().last { it.isShowing }
    }

    private fun row(dialog: Dialog, title: String): ViewGroup = nodes(dialog.window!!.decorView)
        .filterIsInstance<TextView>().first { it.text.toString() == title }.parent as ViewGroup

    private fun toggle(dialog: Dialog, title: String): Switch = nodes(row(dialog, title).parent as View)
        .filterIsInstance<Switch>().first()

    private fun section(vararg rows: String): HomeMenuTestSection = HomeMenuTestSection(
        HomeMenuTestTitle("常用功能", "", false),
        rows.map { HomeMenuTestRow(HomeMenuTestKind.RESERVE, it, "res://1", "res://2", "") })

    @Test fun editorShowsModeWholeAndDiscoveredRows() {
        choices()["sec:常用功能"] = "常用功能"
        choices()["row:我的下载"] = "我的下载 · 常用功能"
        val dialog = open()
        assertFalse(toggle(dialog, "逐个屏蔽侧栏内容").isChecked)
        assertFalse(toggle(dialog, "隐藏整个侧栏界面").isChecked)
        assertFalse(toggle(dialog, "我的下载 · 常用功能").isEnabled)
        assertEquals(4, nodes(dialog.window!!.decorView).filterIsInstance<Switch>().size)
        assertTrue(nodes(dialog.window!!.decorView).filterIsInstance<TextView>().any { it.text.toString() == "首页左侧菜单" })
        toggle(dialog, "逐个屏蔽侧栏内容").isChecked = true
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(HomeMenuControls.enabled)
        assertTrue(toggle(dialog, "我的下载 · 常用功能").isEnabled)
        toggle(dialog, "我的下载 · 常用功能").isChecked = true
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("row:我的下载" in HomeMenuControls.hidden)
        toggle(dialog, "隐藏整个侧栏界面").isChecked = true
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(HomeMenuControls.hideWhole)
        HomeMenuControls.load(Hooks.gPrefs!!)
        assertTrue("row:我的下载" in HomeMenuControls.hidden)
        assertTrue(HomeMenuControls.hideWhole)
    }

    @Test fun disabledKeepsNativeRows() {
        val value = section("我的预约", "我的下载")
        HomeMenuControls.setHidden(Hooks.gPrefs, "row:我的下载", true)
        assertSame(value, HomeMenuControls.process("e", value))
        HomeMenuControls.setEnabled(Hooks.gPrefs, true)
        val filtered = HomeMenuControls.process("e", value) as HomeMenuTestSection
        assertEquals(listOf("我的预约"), filtered.rows.map { it.name })
    }

    @Test fun sectionAndWholeBlockEveryRow() {
        HomeMenuControls.setEnabled(Hooks.gPrefs, true)
        val value = section("我的预约", "我的下载")
        assertEquals(2, (HomeMenuControls.process("e", value) as HomeMenuTestSection).rows.size)
        HomeMenuControls.setHidden(Hooks.gPrefs, "sec:常用功能", true)
        assertTrue((HomeMenuControls.process("e", value) as HomeMenuTestSection).rows.isEmpty())
        HomeMenuControls.setHidden(Hooks.gPrefs, "sec:常用功能", false)
        assertEquals(2, (HomeMenuControls.process("e", value) as HomeMenuTestSection).rows.size)
        HomeMenuControls.setHideWhole(Hooks.gPrefs, true)
        assertTrue((HomeMenuControls.process("e", value) as HomeMenuTestSection).rows.isEmpty())
    }

    @Test fun discoveredRowsComeFromLoadedData() {
        HomeMenuControls.setEnabled(Hooks.gPrefs, true)
        HomeMenuControls.process("e", section("我的预约", "我的下载"))
        assertTrue(choices().containsKey("sec:常用功能"))
        assertTrue(choices().containsKey("row:我的预约"))
        assertTrue(choices().containsKey("row:我的下载"))
    }

    @Test fun userInfoIsNeverBlanked() {
        HomeMenuControls.setEnabled(Hooks.gPrefs, true)
        HomeMenuControls.setHidden(Hooks.gPrefs, "sec:a", true)
        val value = HomeMenuTestUser(true, "KEJIYU", "https://avatar", "", "")
        assertSame(value, HomeMenuControls.process("a", value))
        assertTrue(choices().containsKey("sec:a"))
    }

    @Test fun policyRoundTripAndBlockDecision() {
        val keys = setOf("sec:常用功能", "row:我的下载", "game:bottom")
        assertEquals(keys, HomeMenuPolicy.decode(HomeMenuPolicy.encode(keys)))
        assertTrue(HomeMenuPolicy.blocked(true, true, true, emptySet(), "sec:任意"))
        assertTrue(HomeMenuPolicy.blocked(true, true, false, keys, "row:我的下载"))
        assertFalse(HomeMenuPolicy.blocked(false, true, true, keys, "row:我的下载"))
        assertFalse(HomeMenuPolicy.blocked(true, false, true, keys, "row:我的下载"))
        assertFalse(HomeMenuPolicy.blocked(true, true, false, keys, null))
    }
}
