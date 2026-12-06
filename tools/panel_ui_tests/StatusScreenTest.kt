package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.Switch
import android.widget.EditText
import android.view.WindowManager
import com.dragon.read.pages.main.MainFragmentActivity
import com.dragon.read.rpc.model.BottomTabBarItemType as Tab
import com.dragon.read.base.AbsFragment
import com.dragon.read.component.biz.impl.mine.settings.KmpRootSettingsActivity
import io.github.libxposed.api.XposedInterface
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import xyz.kejiyu.hongguo.MainHook

class StatusOuterPage(activity:Activity,root:View):AbsFragment(activity,root)
class StatusHistoryPage(activity:Activity,root:View):AbsFragment(activity,root)

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[29,34],manifest=Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class StatusScreenTest {
    private lateinit var activity:MainFragmentActivity
    private lateinit var root:FrameLayout
    private lateinit var page:StatusOuterPage

    @Before fun setup() {
        activity=Robolectric.buildActivity(MainFragmentActivity::class.java).setup().get()
        activity.actionBar?.hide()
        Hooks.gPkg="com.phoenix.read"
        Hooks.gTargetVersionCode=74767L
        Hooks.gCurrentActivity=activity
        Hooks.gMasterOn=true
        Hooks.gStatusOn=true
        Hooks.gPrefs=activity.getSharedPreferences("screen-rules-test",0).apply{edit().clear().commit()}
        StatusScreenPolicy.load(Hooks.gPrefs!!)
        StatusScreenRules.changed()
        root=FrameLayout(activity)
        activity.setContentView(root)
        page=StatusOuterPage(activity,root)
        activity.selected=page
        layout(root)
    }

    private fun layout(view:View) {
        val decor=activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400,View.MeasureSpec.EXACTLY))
        decor.layout(0,0,1080,2400)
        var ancestor=view.parent as? View
        while(ancestor!==decor) {
            val current=ancestor?:break
            current.layout(0,0,1080,2400)
            ancestor=current.parent as? View
        }
        view.layout(0,0,1080,2400)
        Shadows.shadowOf(view).setGlobalVisibleRect(android.graphics.Rect(0,0,1080,2400))
    }

    @After fun cleanup() {
        StatusScreenPolicy.setEnabled(Hooks.gPrefs,false)
        StatusScreenRules.stopWatching()
        Hooks.frameHolder=null
        Hooks.gVideoPaused=false
        Hooks.gStatusPauseShowOn=false
        org.robolectric.shadows.ShadowDialog.getLatestDialog()?.dismiss()
        Hooks.gCurrentActivity=null
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1,TimeUnit.SECONDS)
        activity.finish()
    }

    private fun choose(tab:Tab) {activity.d=tab;activity.c=tab;StatusScreenRules.changed()}
    private fun enable() {StatusScreenPolicy.setEnabled(Hooks.gPrefs,true);StatusScreenRules.changed()}
    private fun nodes(view:View):List<View> = listOf(view)+if(view is ViewGroup)(0 until view.childCount).flatMap{nodes(view.getChildAt(it))}else emptyList()

    @Test fun defaultsDoNotChangeExistingBehaviorUntilEnabled() {
        assertFalse(StatusScreenPolicy.enabled)
        assertEquals(setOf("tab:BookStore","tab:MyProfile","page:settings"),StatusScreenPolicy.keys)
        choose(Tab.MyProfile)
        assertFalse(StatusScreenRules.keepVisible(activity))
        enable()
        assertTrue(StatusScreenRules.keepVisible(activity))
    }

    @Test fun theatreMineAndSettingsAreIndependentFromOtherMainEntries() {
        enable()
        for(tab in Tab.entries) {
            choose(tab)
            assertEquals(tab==Tab.BookStore||tab==Tab.MyProfile,StatusScreenRules.keepVisible(activity))
        }
    }

    @Test fun sameActivitySwitchIsNotMatchedAsWholeWindowByMistake() {
        enable()
        choose(Tab.BookStore)
        assertTrue(StatusScreenRules.keepVisible(activity))
        choose(Tab.VideoSeriesFeedTab)
        assertFalse(StatusScreenRules.keepVisible(activity))
    }

    @Test fun internationalMainFieldsUseTheirOwnNativeContract() {
        Hooks.gPkg="com.phoenix.read.oversea.gp"
        Hooks.gTargetVersionCode=74332L
        activity.d=Tab.VideoSeriesFeedTab
        activity.c=Tab.MyProfile
        enable()
        assertTrue(StatusScreenRules.keepVisible(activity))
        activity.c=Tab.VideoSeriesFeedTab
        StatusScreenRules.changed()
        assertFalse(StatusScreenRules.keepVisible(activity))
    }

    @Test fun settingsFamilyAlwaysVisibleOnlyWithEnabledRule() {
        val settings=Robolectric.buildActivity(KmpRootSettingsActivity::class.java).setup().get()
        Hooks.gCurrentActivity=settings
        enable()
        assertTrue(StatusScreenRules.keepVisible(settings))
        StatusScreenPolicy.setSelected(Hooks.gPrefs,"page:settings",false)
        assertFalse(StatusScreenRules.keepVisible(settings))
        settings.finish()
    }

    @Test fun newStandalonePlayerNeverInheritsMineRule() {
        enable()
        choose(Tab.MyProfile)
        assertTrue(StatusScreenRules.keepVisible(activity))
        val player=Robolectric.buildActivity(Activity::class.java).setup().get()
        Hooks.gCurrentActivity=player
        assertFalse(StatusScreenRules.keepVisible(player))
        assertFalse(StatusScreenRules.keepVisible(activity))
        player.finish()
    }

    @Test fun masterAndParentSwitchesRemainNecessary() {
        enable()
        choose(Tab.MyProfile)
        Hooks.gMasterOn=false
        assertFalse(StatusScreenRules.keepVisible(activity))
        Hooks.gMasterOn=true
        Hooks.gStatusOn=false
        assertFalse(StatusScreenRules.keepVisible(activity))
        assertFalse(StatusScreenPolicy.matches(true,true,setOf("tab:MyProfile"),true))
    }

    @Test fun disablingExceptionSwitchRetainsChosenRules() {
        enable()
        StatusScreenPolicy.setSelected(Hooks.gPrefs,"tab:ShopMall",true)
        choose(Tab.ShopMall)
        assertTrue(StatusScreenRules.keepVisible(activity))
        StatusScreenPolicy.setEnabled(Hooks.gPrefs,false)
        assertFalse(StatusScreenRules.keepVisible(activity))
        assertTrue("tab:ShopMall" in StatusScreenPolicy.keys)
        StatusScreenPolicy.load(Hooks.gPrefs!!)
        assertTrue("tab:ShopMall" in StatusScreenPolicy.keys)
        assertFalse(StatusScreenPolicy.enabled)
    }

    @Test fun explicitEmptySelectionDoesNotRestorePresetDefaults() {
        for(key in StatusScreenPolicy.keys.toList())StatusScreenPolicy.setSelected(Hooks.gPrefs,key,false)
        StatusScreenPolicy.load(Hooks.gPrefs!!)
        assertTrue(StatusScreenPolicy.keys.isEmpty())
    }

    @Test fun invalidCustomRulesNeverSaveOrExecute() {
        for(key in listOf("activity:*","fragment:com.*","activity:bad name","https://bad","tab:","activity:com.a;")) {
            assertFalse(StatusScreenPolicy.valid(key))
            StatusScreenPolicy.setSelected(Hooks.gPrefs,key,true)
            assertFalse(key in StatusScreenPolicy.keys)
        }
        assertTrue(StatusScreenPolicy.valid("activity:com.dragon.TestActivity"))
        assertTrue(StatusScreenPolicy.valid("fragment:com.dragon.Page\$Inner"))
    }

    @Test fun selectedVisibleFragmentIsDiscoveredAndCanBeMatched() {
        enable()
        val key="fragment:"+page.javaClass.name
        assertTrue(StatusScreenRules.current(activity).any{it.key==key})
        StatusScreenPolicy.setSelected(Hooks.gPrefs,key,true)
        assertTrue(StatusScreenRules.keepVisible(activity))
        page.pageVisible=false
        StatusScreenRules.changed()
        assertFalse(StatusScreenRules.keepVisible(activity))
    }

    @Test fun offscreenOrHiddenFragmentsNeverMatchHistoryRule() {
        enable()
        StatusScreenPolicy.setSelected(Hooks.gPrefs,"fragment:"+page.javaClass.name,true)
        root.visibility=View.GONE
        StatusScreenRules.changed()
        assertFalse(StatusScreenRules.keepVisible(activity))
    }

    @Test fun nestedVisiblePageSupportsPreciseCustomRule() {
        enable()
        val child=FrameLayout(activity)
        root.addView(child,FrameLayout.LayoutParams(-1,-1))
        layout(root)
        layout(child)
        val history=StatusHistoryPage(activity,child)
        page.manager.fragments.add(history)
        StatusScreenRules.changed()
        val key="fragment:"+history.javaClass.name
        assertTrue(StatusScreenRules.current(activity).any{it.key==key})
        StatusScreenPolicy.setSelected(Hooks.gPrefs,key,true)
        assertTrue(StatusScreenRules.keepVisible(activity))
        history.pageVisible=false
        StatusScreenRules.changed()
        assertFalse(StatusScreenRules.keepVisible(activity))
    }

    @Test fun exactActivityRuleIsExplicitWholeMainWindowChoice() {
        enable()
        val key="activity:"+activity.javaClass.name
        StatusScreenPolicy.setSelected(Hooks.gPrefs,key,true)
        for(tab in Tab.entries) {
            choose(tab)
            assertTrue(StatusScreenRules.keepVisible(activity))
        }
    }

    @Test fun rememberedCustomScreensPersistAndAreBounded() {
        StatusScreenPolicy.remember(Hooks.gPrefs,(0 until 100).map{StatusScreen("activity:com.sample.Page$it","界面$it")})
        StatusScreenPolicy.load(Hooks.gPrefs!!)
        assertEquals(46,StatusScreenPolicy.choices().size)
        assertTrue(StatusScreenPolicy.choices().any{it.key=="activity:com.sample.Page99"})
    }

    @Test fun disabledRuleDoesNotRememberEveryVisitedPage() {
        StatusScreenRules.current(activity)
        assertFalse(StatusScreenPolicy.choices().any{it.key=="fragment:"+page.javaClass.name})
    }

    @Test fun runtimeEventsCoalesceAndOriginalMethodRunsOnce() {
        enable()
        val module=MainHook()
        StatusScreenRules.install(module,activity.javaClass.classLoader)
        val method=module.hooks.keys.single{it.name=="switched"}
        var originals=0
        repeat(10) {
            module.hooks.getValue(method).intercept(object:XposedInterface.Chain {
                override val thisObject:Any=activity
                override val args:List<Any?> = listOf(Tab.VideoSeriesFeedTab,Tab.MyProfile,"click")
                override fun proceed():Any?{originals++;activity.c=Tab.MyProfile;activity.d=Tab.MyProfile;return Unit}
            })
        }
        val before=Hooks.statusApplications
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(10,originals)
        assertEquals(before+1,Hooks.statusApplications)
        assertTrue(StatusScreenRules.keepVisible(activity))
    }

    @Test fun editorKeepsExistingPauseSettingAndShowsPresetExceptions() {
        Hooks.showStatusBarEditor(activity,Hooks.panelPalette(activity))
        val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val elements=nodes(dialog.window!!.decorView)
        assertEquals(1,elements.filterIsInstance<Switch>().count{it.contentDescription=="暂停时显示状态栏"})
        val mode=elements.filterIsInstance<Switch>().single{it.contentDescription=="启用界面例外"}
        assertFalse(mode.isChecked)
        assertTrue(elements.filterIsInstance<Switch>().any{it.contentDescription=="剧场 · 保留状态栏"&&it.isChecked})
        mode.performClick()
        assertTrue(StatusScreenPolicy.enabled)
        val mine=nodes(dialog.window!!.decorView).filterIsInstance<Switch>().single{it.contentDescription=="我的 · 保留状态栏"}
        mine.performClick()
        assertFalse("tab:MyProfile" in StatusScreenPolicy.keys)
    }

    @Test fun addCurrentScreenDoesNotEnableFeatureWithoutConsent() {
        Hooks.showStatusBarEditor(activity,Hooks.panelPalette(activity))
        val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        nodes(dialog.window!!.decorView).filterIsInstance<Button>().single{it.text=="将当前界面加入保留名单"}.performClick()
        assertFalse(StatusScreenPolicy.enabled)
        assertTrue("tab:VideoSeriesFeedTab" in StatusScreenPolicy.keys)
    }

    @Test fun realStatusDecisionPrioritizesSelectedTabAndKeepsPlayingHomeHidden() {
        enable()
        choose(Tab.MyProfile)
        assertFalse(Hooks.shouldHideStatusBar(activity))
        choose(Tab.VideoSeriesFeedTab)
        assertTrue(Hooks.shouldHideStatusBar(activity))
        Hooks.gStatusPauseShowOn=true
        Hooks.gVideoPaused=true
        Hooks.frameHolder=FrameHolder(root,CommentVideoIdentity("series","vid",""))
        assertFalse(Hooks.shouldHideStatusBar(activity))
        Hooks.gVideoPaused=false
        assertTrue(Hooks.shouldHideStatusBar(activity))
        Hooks.frameHolder=null
        Hooks.gStatusPauseShowOn=false
    }

    @Test fun independentSeriesPlayerKeepsPlaybackPolicyUnlessExplicitlySelected() {
        enable()
        val player=Robolectric.buildActivity(com.dragon.read.component.shortvideo.impl.ShortSeriesActivity::class.java).setup().get()
        Hooks.gCurrentActivity=player
        Hooks.gVideoPaused=false
        assertTrue(Hooks.shouldHideStatusBar(player))
        StatusScreenPolicy.setSelected(Hooks.gPrefs,"activity:"+player.javaClass.name,true)
        assertFalse(Hooks.shouldHideStatusBar(player))
        player.finish()
    }

    @Suppress("DEPRECATION")
    @Test fun exceptionActuallyShowsNativeFullscreenWindowWithoutChangingNavFlags() {
        enable()
        choose(Tab.MyProfile)
        val decor=activity.window.decorView
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        decor.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        NativeStatusBarState.capture(activity)
        assertTrue(StatusScreenRules.keepVisible(activity))
        NativeStatusBarState.restore(activity,forceVisible=StatusScreenRules.keepVisible(activity))
        assertEquals(0,activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN)
        assertEquals(0,decor.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN)
        assertTrue(decor.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
    }

    @Test fun latePageLayoutInvalidatesCachedFragmentMatch() {
        enable()
        root.layout(0,0,0,0)
        StatusScreenRules.changed()
        val key="fragment:"+page.javaClass.name
        StatusScreenPolicy.setSelected(Hooks.gPrefs,key,true)
        assertFalse(StatusScreenRules.keepVisible(activity))
        layout(root)
        assertTrue(StatusScreenRules.keepVisible(activity))
    }

    @Test fun windowLookupRejectsBackgroundOrDialogWindows() {
        assertSame(activity,StatusScreenRules.owner(listOf(activity.window)))
        val other=Robolectric.buildActivity(Activity::class.java).setup().get()
        assertNull(StatusScreenRules.owner(listOf(other.window)))
        other.finish()
    }

    @Test fun manualRuleEditorValidatesAndSavesExactClass() {
        Hooks.showStatusBarEditor(activity,Hooks.panelPalette(activity))
        val outer=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        nodes(outer.window!!.decorView).filterIsInstance<Button>().single{it.text=="手动添加 Activity / Fragment"}.performClick()
        val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val input=nodes(dialog.window!!.decorView).filterIsInstance<EditText>().single()
        val add=nodes(dialog.window!!.decorView).filterIsInstance<android.widget.TextView>().single{it.text=="添加到保留名单"}
        input.setText("activity:*")
        add.performClick()
        assertNotNull(input.error)
        assertFalse("activity:*" in StatusScreenPolicy.keys)
        input.setText("fragment:com.dragon.read.CustomHistoryFragment")
        add.performClick()
        assertTrue("fragment:com.dragon.read.CustomHistoryFragment" in StatusScreenPolicy.keys)
        assertFalse(StatusScreenPolicy.enabled)
        outer.dismiss()
    }

    @Test fun newNativeTabCanBeRememberedWithoutHardcodedTitle() {
        StatusScreenPolicy.remember(Hooks.gPrefs,listOf(StatusScreen("tab:FutureEntrance","新下发入口")))
        StatusScreenPolicy.load(Hooks.gPrefs!!)
        assertTrue(StatusScreenPolicy.choices().any{it.key=="tab:FutureEntrance"&&it.title=="新下发入口"})
    }

    @Test fun corruptedPreferencesFailSafelyWithFeatureOff() {
        Hooks.gPrefs!!.edit().putString(StatusScreenPolicy.KEYS,"{broken").commit()
        StatusScreenPolicy.load(Hooks.gPrefs!!)
        assertFalse(StatusScreenPolicy.enabled)
        assertEquals(StatusScreenPolicy.defaults,StatusScreenPolicy.keys)
    }

    @Test fun unsupportedEditionNeverClaimsPresetProtection() {
        Hooks.gTargetVersionCode=1L
        enable()
        choose(Tab.MyProfile)
        assertFalse(StatusScreenRules.keepVisible(activity))
    }
}
