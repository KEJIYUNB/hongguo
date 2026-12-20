package xyz.kejiyu.hongguo.hooks

import androidx.compose.runtime.Box
import com.dragon.read.component.biz.impl.bookmall.videotab.leftslidepage.VideoFeedTabLeftSlideKmpFragment
import com.dragon.read.leftslidepage.*
import io.github.libxposed.api.XposedInterface
import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Canvas
import android.graphics.Rect
import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PanelUiTest {
    private val activities = ArrayList<org.robolectric.android.controller.ActivityController<Activity>>()
    private fun activity(): Activity {
        val controller=Robolectric.buildActivity(Activity::class.java).setup()
        activities.add(controller)
        return controller.get()
    }

    @Test fun cnResourceAliasesNeverReplaceInternationalLegacyIds() {
        val previous = Hooks.gPkg
        try {
            val view = View(activity())
            Hooks.gPkg = "com.phoenix.read.oversea.gp"
            Hooks.topNames[view] = "fnc"
            assertEquals(RightControlKind.LIKE, Hooks.rightKindByKnownId(view))
            Hooks.topNames[view] = "fn4"
            assertNull(Hooks.rightKindByKnownId(view))
            Hooks.gPkg = "com.phoenix.read"
            assertEquals(RightControlKind.LIKE, Hooks.rightKindByKnownId(view))
        } finally {
            Hooks.gPkg = previous
        }
    }

    @Test fun sidebar74964RetainsOfflineAndFollowsNativeRefresh() {
        val original=activity()
        val res=original.resources
        val icons=object:android.content.res.Resources(res.assets,res.displayMetrics,res.configuration) {
            override fun getIdentifier(name:String?,type:String?,pkg:String?)=when(name) {
                "icon_mine_icon_setting_new_light" -> 11
                "icon_mine_icon_setting_new_dark" -> 12
                else -> 0
            }
        }
        val host=object:Activity() {
            override fun getResources()=icons
            override fun getPackageName()="com.phoenix.read"
        }
        val item=m1(FunctionItemType.OFFLINE_CACHE,"离线缓存","a","b","")
        val reserve=m1(FunctionItemType.RESERVE,"预约","c","d","")
        val source=n1(Any(),listOf(item,reserve))
        val box=Box(source)
        val page=VideoFeedTabLeftSlideKmpFragment(q1(box),host)
        val module=xyz.kejiyu.hongguo.MainHook()
        SidebarSettingsEntry.install(module,page.javaClass.classLoader!!)
        fun run(name:String,owner:Any,arguments:List<Any?>,native:()->Any?) {
            val hook=module.hooks.entries.single { it.key.name==name }.value
            hook.intercept(object:XposedInterface.Chain {
                override val thisObject=owner
                override val args=arguments
                override fun proceed()=native()
            })
        }
        val root=LinearLayout(original)
        run("onCreateContent",page,emptyList()){root}
        val first=box.getValue() as n1
        assertSame(source.header, first.header)
        assertEquals(listOf("离线缓存","模块设置","预约"),first.rows.map { it.name })
        assertEquals(2,source.rows.size)
        assertSame(item,first.rows.first())
        assertEquals("res:///11",first.rows[1].light)
        assertEquals("res:///12",first.rows[1].dark)
        run("setValue",box,listOf(first)){box.setValue(first)}
        assertSame(first,box.getValue())
        val incoming=n1(Any(),listOf(reserve,item))
        run("setValue",box,listOf(incoming)){box.setValue(incoming)}
        val second=box.getValue() as n1
        assertEquals(listOf("预约","离线缓存","模块设置"),second.rows.map { it.name })
        val cb=VideoFeedTabLeftSlideKmpFragment.`funDepend$1`(page)
        var nativeClicks=0
        Hooks.panelOpens=0
        for (row in second.rows) run("e",cb,listOf(row,emptyMap<String,String>())) {nativeClicks++}
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(2,nativeClicks)
        assertEquals(1,Hooks.panelOpens)
    }

    @Test fun playbackSlots75117NeedTheirOwnParentAndLabel() {
        val context=activity()
        val stack=LinearLayout(context)
        Hooks.topNames[stack]="g8h"
        for ((id,role) in mapOf("ckg" to RightControlKind.COMMENT,"frw" to RightControlKind.LIKE,"i8k" to RightControlKind.SHARE,
            "fid" to RightControlKind.FAVORITE,"hga" to RightControlKind.RELATED,"gdl" to RightControlKind.RELATED)) {
            val view=LinearLayout(context)
            Hooks.topNames[view]=id
            assertNull(Hooks.rightKindByKnownId(view))
            Hooks.topNames[stack]=when(id){"fid"->"i_e"; "hga","gdl"->"hgb";else->"g8h"}
            stack.addView(view)
            assertEquals(role,Hooks.rightKindByKnownId(view))
        }
        val row=LinearLayout(context)
        val label=TextView(context).apply { text="全屏观看" }
        Hooks.topNames[label]="cys"
        row.addView(label)
        assertFalse(Hooks.isFullscreenWatchControl(row))
        stack.addView(row)
        Hooks.topNames[stack]="jux"
        assertTrue(Hooks.isFullscreenWatchControl(row))
        label.text="其他"
        assertFalse(Hooks.isFullscreenWatchControl(row))
    }

    @Test fun sidebarStateOwnerRecognitionMatchesObservedObfuscatedContracts() {
        assertTrue(SidebarSettingsPolicy.isFunctionStateOwner("com.dragon.read.leftslidepage.q1", 8))
        assertTrue(SidebarSettingsPolicy.isFunctionStateOwner("com.dragon.read.leftslidepage.a1", 8))
        assertFalse(SidebarSettingsPolicy.isFunctionStateOwner("com.example.Unrelated", 8))
        assertFalse(SidebarSettingsPolicy.isFunctionStateOwner("com.dragon.read.leftslidepage.q1", 7))
    }

    @Test fun sidebarNativeSettingsRowUsesIdentityAndKeepsOfflineCacheReachable() {
        val settingsRow = String(charArrayOf('s', 'e', 't', 't', 'i', 'n', 'g', 's'))
        val equivalentRow = String(charArrayOf('s', 'e', 't', 't', 'i', 'n', 'g', 's'))
        val offlineCacheRow = Any()
        val rows = arrayListOf<Any?>(Any(), offlineCacheRow)
        assertTrue(SidebarSettingsPolicy.addAfterOfflineRow(rows, settingsRow, offlineCacheRow))
        assertEquals(3, rows.size)
        assertSame(offlineCacheRow, rows[1])
        assertSame(settingsRow, rows[2])
        assertFalse(SidebarSettingsPolicy.addAfterOfflineRow(rows, settingsRow, offlineCacheRow))
        assertTrue(SidebarSettingsPolicy.addAfterOfflineRow(rows, equivalentRow, offlineCacheRow))
        assertSame(equivalentRow, rows[2])
        assertSame(settingsRow, rows[3])
        val injectedRows = SidebarSettingsPolicy.identityWeakSet()
        injectedRows.add(settingsRow)
        assertTrue(SidebarSettingsPolicy.isSettingsEntry(settingsRow, listOf(String::class.java), injectedRows))
        assertFalse(SidebarSettingsPolicy.isSettingsEntry(equivalentRow, listOf(String::class.java), injectedRows))
        assertFalse(SidebarSettingsPolicy.isSettingsEntry(offlineCacheRow, listOf(Any::class.java), injectedRows))
    }

    @Test fun sidebarNativeSettingsRowAppendsWhenOfflineCacheIsAbsent() {
        val settingsRow = Any()
        val rows = arrayListOf<Any?>(Any(), Any())
        assertTrue(SidebarSettingsPolicy.addAfterOfflineRow(rows, settingsRow, null))
        assertSame(settingsRow, rows.last())
        assertEquals(3, rows.size)
    }

    @Before fun animationScale() {
        ReflectionHelpers.callStaticMethod<Unit>(ValueAnimator::class.java,"setDurationScale",
            ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType,1f))
    }

    @After fun releaseWindows() {
        ProgressPin.stop()
        ProgressPin.enabled=false
        Hooks.gProgressOff=false
        PreplayOverlayRecovery.onUiStopped()
        org.robolectric.shadows.ShadowDialog.getLatestDialog()?.dismiss()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(1,java.util.concurrent.TimeUnit.SECONDS)
        activities.reversed().forEach { it.pause().stop().destroy() }
        activities.clear()
        ReflectionHelpers.callStaticMethod<Unit>(ValueAnimator::class.java,"setDurationScale",
            ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType,1f))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Suppress("DEPRECATION")
    @Test fun nativeStatusBarPauseOverrideRestoresOriginalFlagsAndKeepsNavigationState() {
        val owner=activity()
        val fullscreen=android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN
        val decor=owner.window.decorView
        owner.window.statusBarColor=android.graphics.Color.BLACK
        owner.window.addFlags(fullscreen)
        decor.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        NativeStatusBarState.capture(owner)
        owner.window.clearFlags(fullscreen)
        decor.systemUiVisibility=View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        owner.window.statusBarColor=android.graphics.Color.RED
        NativeStatusBarState.restore(owner, forceVisible=true)
        assertEquals(0, owner.window.attributes.flags and fullscreen)
        assertEquals(0, decor.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN)
        assertTrue(decor.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
        assertEquals(android.graphics.Color.BLACK, owner.window.statusBarColor)
        owner.window.clearFlags(fullscreen)
        decor.systemUiVisibility=View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        NativeStatusBarState.restore(owner)
        assertTrue(owner.window.attributes.flags and fullscreen != 0)
        assertTrue(decor.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0)
        assertTrue(decor.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
        assertEquals(android.graphics.Color.BLACK, owner.window.statusBarColor)
    }

    @Test fun statusBarExpansionOpensNestedPauseSwitchAndPersistsIt() {
        val activity=activity()
        Hooks.gPrefs=activity.getSharedPreferences("status-bar-test",0)
        Hooks.gPrefs!!.edit().clear().commit()
        Hooks.gStatusPauseShowOn=false
        Hooks.showStatusBarEditor(activity,Hooks.panelPalette(activity))
        val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val pause=descendants(dialog.window!!.decorView).filterIsInstance<Switch>().single {
            it.contentDescription=="暂停时显示状态栏"
        }
        assertFalse(pause.isChecked)
        pause.performClick()
        assertTrue(Hooks.gStatusPauseShowOn)
        assertTrue(Hooks.gPrefs!!.getBoolean(Hooks.STATUS_PAUSE_SHOW_PREF,false))
        assertTrue(descendants(dialog.window!!.decorView).any { it is TextView && it.text.toString().contains("暂停行为") })
        dialog.dismiss()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    @Test fun groupedRowsAndFooterReachability() {
        val activity = activity()
        val p = Hooks.panelPalette(activity)
        val sheet = PanelSheet(activity, p, "首页频道", "开启即屏蔽")
        val collapsed = PanelSection(activity, "其他设置", p)
        assertEquals(View.GONE,collapsed.body.visibility)
        val group = PanelSection(activity, "屏蔽名单", p, true)
        sheet.content.addView(group)
        val controls = ArrayList<Switch>()
        repeat(24) {
            val (row, toggle) = PanelUi.row(activity, "频道 $it", "", it % 2 == 0, p, false, false)
            row.setOnClickListener { toggle.isChecked = !toggle.isChecked;group.refreshSummary() }
            group.addSetting(row, toggle)
            controls.add(toggle)
        }
        activity.setContentView(sheet)
        sheet.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY))
        sheet.layout(0, 0, 360, 720)
        assertEquals(24, group.body.childCount)
        for (i in 1 until group.body.childCount) {
            val row=group.body.getChildAt(i)
            assertTrue((row.layoutParams as LinearLayout.LayoutParams).topMargin > 0)
        }
        sheet.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY))
        sheet.layout(0, 0, 360, 720)
        val scroll = descendants(sheet).filterIsInstance<ScrollView>().single()
        assertFalse(descendants(sheet.content).any { it is ScrollView })
        assertTrue(scroll.paddingBottom >= 80)
        scroll.scrollTo(0, Int.MAX_VALUE)
        val action=descendants(sheet).filterIsInstance<TextView>().single { it.text.toString()=="完成" }
        assertTrue(action.height >= 48)
        assertTrue(scroll.height > 0)
        assertEquals(0, scroll.scrollX)
        val last = group.body.getChildAt(group.body.childCount-1)
        val lastBottom = last.bottom+group.body.top+group.top+sheet.content.top-scroll.scrollY+scroll.paddingTop
        val footer = action.parent as View
        assertTrue("Last row remains fully above footer: $lastBottom / ${footer.top}", lastBottom<=footer.top)
        assertEquals(View.VISIBLE, group.body.visibility)
        val header=group.getChildAt(0)
        header.performClick()
        assertEquals(View.VISIBLE,group.body.visibility)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        assertEquals(View.GONE,group.body.visibility)
        header.performClick()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        assertEquals(View.VISIBLE,group.body.visibility)
        group.body.getChildAt(0).performClick()
        assertFalse(controls[0].isChecked)
        assertTrue(header.contentDescription.toString().contains("11 项已开启"))
        var completed=false
        sheet.setAction { completed=true }
        action.performClick()
        assertTrue(completed)
    }

    @Test fun nestedSheetsRestoreOnlyVisibleParent() {
        val first=activity()
        val p=Hooks.panelPalette(first)
        val parent=PanelSheet(first,p,"主面板","设置")
        first.setContentView(parent)
        assertTrue(parent.isAttachedToWindow)
        val childActivity=activity()
        val child=PanelSheet(childActivity,p,"子面板","设置")
        childActivity.setContentView(child)
        assertEquals(View.INVISIBLE,parent.visibility)
        childActivity.setContentView(View(childActivity))
        assertEquals(View.VISIBLE,parent.visibility)
        first.setContentView(View(first))
    }

    @Test fun compactRowsAndLargeFontDoNotLoseDescriptions() {
        val activity=activity()
        val config=Configuration(activity.resources.configuration)
        config.fontScale=1.6f
        config.uiMode=Configuration.UI_MODE_NIGHT_YES
        val context=activity.createConfigurationContext(config)
        val p=Hooks.panelPalette(context)
        val (row,toggle)=PanelUi.row(context,"通知栏快捷菜单","在通知栏显示模块开关、面板和重启快捷操作。\n没有效果时请检查通知权限。",true,p,false,true)
        row.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        row.layout(0,0,320,row.measuredHeight)
        val description=descendants(row).filterIsInstance<TextView>().first { it.text.toString().startsWith("在通知栏") }
        assertTrue(description.lineCount>=2)
        assertTrue(description.height>=description.layout.height)
        assertTrue(toggle.measuredHeight>=48)
        assertEquals("通知栏快捷菜单",toggle.contentDescription)
        val compact=PanelUi.row(context,"社区","",false,p,false,false).first
        assertEquals(1,(compact.getChildAt(0) as ViewGroup).childCount)
    }
    @Test fun productionBottomEditorUsesActualChoicesAndPersists() {
        val activity=activity()
        Hooks.gPrefs=activity.getSharedPreferences("bottom-ui-test",0)
        Hooks.gPrefs!!.edit().clear().commit()
        Hooks.gHiddenBottomTabs=emptySet()
        Hooks.gBottomTabsIndividual=true
        BottomTabControls.discovered=listOf(BottomTab("type:Home","首页"),BottomTab("type:LuckyBenefit","福利"),BottomTab("type:MyProfile","我的"))
        BottomTabEditor.show(activity,Hooks.panelPalette(activity))
        val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val root=dialog.window!!.decorView
        val controls=descendants(root).filterIsInstance<Switch>()
        val welfare=controls.single { it.contentDescription=="福利" }
        welfare.performClick()
        assertEquals(setOf("type:LuckyBenefit"),Hooks.gHiddenBottomTabs)
        assertEquals("type%3ALuckyBenefit",Hooks.gPrefs!!.getString(Hooks.BOTTOM_TABS_BLOCKED_PREF,""))
        assertFalse(controls.single { it.contentDescription=="我的" }.isChecked)
        val mode=controls.single { it.contentDescription=="逐个屏蔽底部入口" }
        mode.performClick()
        assertFalse(welfare.isEnabled)
        assertFalse(Hooks.gPrefs!!.getBoolean(Hooks.BOTTOM_TABS_MODE_PREF,true))
        assertEquals(setOf("type:LuckyBenefit"),Hooks.gHiddenBottomTabs)
        mode.performClick()
        assertTrue(welfare.isEnabled)
        assertTrue(welfare.isChecked)
        assertTrue(Hooks.gPrefs!!.getBoolean(Hooks.BOTTOM_TABS_MODE_PREF,false))
        dialog.dismiss()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        BottomTabControls.discovered=listOf(BottomTab("type:Home","首页"),BottomTab("type:MyProfile","我的"))
        BottomTabEditor.show(activity,Hooks.panelPalette(activity))
        val second=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertFalse(descendants(second.window!!.decorView).filterIsInstance<Switch>().any { it.contentDescription=="福利" })
        assertEquals(setOf("type:LuckyBenefit"),Hooks.gHiddenBottomTabs)
        second.dismiss()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        BottomTabControls.discovered=emptyList()
        BottomTabEditor.show(activity,Hooks.panelPalette(activity))
        val empty=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertTrue(descendants(empty.window!!.decorView).filterIsInstance<TextView>().any { it.text.toString().startsWith("尚未发现底部入口") })
    }

    @Test fun progressExtensionIsIndependentAndSaved() {
        val a=activity()
        Hooks.gPrefs=a.getSharedPreferences("progress-menu",0).apply {edit().clear().commit()}
        ControlOpacityStore.load(Hooks.gPrefs!!)
        Hooks.showOpacityEditor(a,Hooks.panelPalette(a),OpacityControl.PROGRESS) {}
        val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val switches=descendants(dialog.window!!.decorView).filterIsInstance<Switch>()
        val pin=switches.single {it.contentDescription=="固定进度条位置"}
        assertFalse(pin.isChecked)
        (pin.parent as View).performClick()
        assertTrue(ProgressPin.enabled)
        assertTrue(Hooks.gPrefs!!.getBoolean(ProgressPin.PREF,false))
        assertFalse(Hooks.gProgressOff)
        assertFalse(switches.single {it.contentDescription=="透明显示"}.isChecked)
        pin.performClick()
        assertFalse(ProgressPin.enabled)
        assertFalse(Hooks.gPrefs!!.getBoolean(ProgressPin.PREF,true))
    }

    @Config(qualifiers="w400dp-h850dp-mdpi")
    @Test fun progressStaysInListCoordinatesUntilIdleOrCancel() {
        val a=activity()
        val pager=androidx.viewpager2.widget.ViewPager2(a)
        val list=androidx.recyclerview.widget.RecyclerView(a)
        a.setContentView(pager)
        pager.addView(list,360,700)
        fun page():fixture.ProgressLayer {
            val page=android.widget.FrameLayout(a)
            val bar=fixture.ProgressLayer(a)
            bar.addView(fixture.Track(a),360,12)
            bar.addView(View(a),4,4)
            page.addView(bar,android.widget.FrameLayout.LayoutParams(360,24).apply {topMargin=620})
            list.addView(page,360,700)
            return bar
        }
        val outgoing=page()
        val incoming=page()
        val from=outgoing.parent as View
        val to=incoming.parent as View
        Hooks.gCurrentActivity=a
        Hooks.gUiActive=true
        Hooks.gMasterOn=true
        measurePanel(a.window.decorView,400,850)
        measurePanel(pager,360,700)
        assertTrue(outgoing.isShown)
        assertTrue("visible progress layer",outgoing.getGlobalVisibleRect(Rect()))
        assertEquals(1,Hooks.playbackValue(pager,"getOrientation"))
        assertTrue(Hooks.isInsideCurrentActivityDecor(list))
        to.translationY=700f
        outgoing.alpha=0.5f
        outgoing.transitionAlpha=0.8f
        ProgressPin.start(list)
        assertEquals(0.8f,outgoing.transitionAlpha,0.01f)
        ProgressPin.enabled=true
        pager.orientation=0
        ProgressPin.start(list)
        assertEquals(0.8f,outgoing.transitionAlpha,0.01f)
        pager.orientation=1
        Hooks.gProgressOff=true
        ControlOpacityStore.setEnabled(null,OpacityControl.PROGRESS,false)
        ProgressPin.start(list)
        assertEquals(0.8f,outgoing.transitionAlpha,0.01f)
        Hooks.gProgressOff=false
        Hooks.gMasterOn=false
        ProgressPin.start(list)
        assertEquals(0.8f,outgoing.transitionAlpha,0.01f)
        Hooks.gMasterOn=true
        ProgressPin.start(list)
        assertEquals(0f,outgoing.transitionAlpha,0f)
        assertEquals(0f,incoming.transitionAlpha,0f)
        assertEquals(1f,outgoing.getChildAt(0).transitionAlpha,0f)
        assertEquals(0.5f,outgoing.alpha,0f)
        val overlay=ReflectionHelpers.getField<ViewGroup>(list.overlay,"mOverlayViewGroup")
        val drawings=ReflectionHelpers.getField<List<android.graphics.drawable.Drawable>>(overlay,"mDrawables")
        val pinned=drawings.single()
        assertEquals(Rect(0,620,360,644),pinned.bounds)
        assertEquals(102,pinned.alpha)
        val late=page()
        ProgressPin.attached(late.parent as View)
        assertEquals(0f,late.transitionAlpha,0f)
        for(offset in listOf(-210,-450,-40,0,140,380,700)) {
            from.translationY=offset.toFloat()
            to.translationY=(offset-700).toFloat()
            ProgressPin.start(list)
            assertEquals(Rect(0,620,360,644),drawings.single().bounds)
        }
        ProgressPin.stop(pager)
        assertEquals(1,drawings.size)
        ProgressPin.stop(list)
        assertTrue(drawings.isEmpty())
        assertEquals(0.8f,outgoing.transitionAlpha,0.01f)
        assertEquals(1f,incoming.transitionAlpha,0f)
        assertEquals(1f,late.transitionAlpha,0f)
        assertSame(to,incoming.parent)
        from.translationY=0f
        to.translationY=700f
        ProgressPin.start(list)
        assertEquals(0f,outgoing.transitionAlpha,0f)
        outgoing.transitionAlpha=0.6f
        list.layout(0,0,360,680)
        assertEquals(0.6f,outgoing.transitionAlpha,0.01f)
        assertTrue(drawings.isEmpty())
        outgoing.transitionAlpha=0.8f
        ProgressPin.start(list)
        assertEquals(0f,outgoing.transitionAlpha,0f)
        pager.removeView(list)
        assertEquals(0.8f,outgoing.transitionAlpha,0.01f)
        assertTrue(drawings.isEmpty())
        Hooks.gCurrentActivity=null
    }

    @Test fun productionChannelEditorPersistsSameSwitchSemantics() {
        val activity=activity()
        Hooks.gPrefs=activity.getSharedPreferences("ui-test",0)
        Hooks.gPrefs!!.edit().clear().commit()
        Hooks.gHiddenHomeChannels=emptySet()
        Hooks.gHomeChannelsIndividual=true
        val p=Hooks.panelPalette(activity)
        Hooks.showOpacityEditor(activity,p,OpacityControl.HOME_TABS) {}
        val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val root=dialog.window!!.decorView
        val controls=descendants(root).filterIsInstance<Switch>()
        val community=controls.single { it.contentDescription=="社区" }
        community.performClick()
        assertEquals(setOf("id:1"),Hooks.gHiddenHomeChannels)
        assertEquals(setOf("id:1"),HomeChannelPolicy.decode(Hooks.gPrefs!!.getString(Hooks.HOME_CHANNEL_BLOCKED_PREF,"").orEmpty()))
        community.performClick()
        assertTrue(Hooks.gHiddenHomeChannels.isEmpty())
        val mode=controls.single { it.contentDescription=="逐个屏蔽频道" }
        mode.performClick()
        assertFalse(community.isEnabled)
        assertFalse(Hooks.gHomeChannelsIndividual)
        mode.performClick()
        assertTrue(community.isEnabled)
        val opacity=controls.single { it.contentDescription=="透明显示" }
        opacity.performClick()
        assertTrue(ControlOpacityStore.isEnabled(OpacityControl.HOME_TABS))
        val scrolls=descendants(root).filterIsInstance<ScrollView>()
        assertEquals(1,scrolls.size)
        assertEquals(1,descendants(root).filterIsInstance<TextView>().count { it.text.toString()=="完成" })
        dialog.dismiss()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test fun landscapeSmallAndTabletLayoutsRemainScrollable() {
        val activity=activity()
        val p=Hooks.panelPalette(activity)
        for ((width,height) in listOf(320 to 568,375 to 720,720 to 320,800 to 1100)) {
            val sheet=PanelSheet(activity,p,"设置","分组查看")
            val group=PanelSection(activity,"功能",p,true)
            repeat(12) { group.addSetting(PanelUi.row(activity,"选项 $it","两行说明\n不会压住按钮",false,p,false,false).first) }
            sheet.content.addView(group)
            sheet.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
            sheet.layout(0,0,width,height)
            sheet.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
            sheet.layout(0,0,width,height)
            val scroll=descendants(sheet).filterIsInstance<ScrollView>().single()
            scroll.scrollTo(0,Int.MAX_VALUE)
            assertTrue(scroll.height>48)
            assertTrue(scroll.paddingBottom>48)
            val action=descendants(sheet).filterIsInstance<TextView>().single { it.text.toString()=="完成" }
            assertTrue(action.height>=48)
            val last=group.body.getChildAt(group.body.childCount-1)
            val lastBottom=last.bottom+group.body.top+group.top+sheet.content.top-scroll.scrollY+scroll.paddingTop
            assertTrue(lastBottom<=(action.parent as View).top)
        }
    }

    private fun measurePanel(view:View,width:Int=360,height:Int=720) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
        view.layout(0,0,width,height)
    }

    @Test fun sectionsRevealGraduallyAndReverseWithoutJump() {
        val activity=activity()
        val sheet=PanelSheet(activity,Hooks.panelPalette(activity),"设置","柔和展开")
        val section=PanelSection(activity,"测试分组",Hooks.panelPalette(activity))
        repeat(4) { section.addSetting(PanelUi.row(activity,"选项 $it","说明",false,Hooks.panelPalette(activity),false,false).first) }
        sheet.content.addView(section)
        activity.setContentView(sheet)
        measurePanel(sheet)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
        ReflectionHelpers.callStaticMethod<Unit>(ValueAnimator::class.java,"setDurationScale",
            ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType,1f))
        measurePanel(sheet)
        val header=section.getChildAt(0)
        val arrow=descendants(header).filterIsInstance<PanelGlyph>().single()
        header.performClick()
        measurePanel(sheet)
        assertEquals(View.VISIBLE,section.body.visibility)
        assertEquals(0f,section.body.alpha,0.01f)
        assertEquals(0,section.body.height)
        val running=ReflectionHelpers.getField<ValueAnimator>(section,"revealAnimator")
        assertEquals(280L,running.duration)
        running.currentPlayTime=64L
        measurePanel(sheet)
        val middle=section.body.alpha
        assertTrue("Reveal has intermediate alpha: $middle",middle>0f&&middle<1f)
        assertTrue(section.body.height>0)
        assertTrue(arrow.rotation>0f&&arrow.rotation<180f)
        header.performClick()
        assertEquals(middle,section.body.alpha,0.001f)
        ReflectionHelpers.getField<ValueAnimator>(section,"revealAnimator").end()
        measurePanel(sheet)
        assertEquals(View.GONE,section.body.visibility)
        assertEquals(0f,arrow.rotation,0.01f)
        header.performClick()
        ReflectionHelpers.getField<ValueAnimator>(section,"revealAnimator").end()
        measurePanel(sheet)
        val fullHeight=section.body.height
        assertTrue(fullHeight>0)
        assertEquals(1f,section.body.alpha,0.001f)
        header.performClick()
        val collapse=ReflectionHelpers.getField<ValueAnimator>(section,"revealAnimator")
        assertEquals(220L,collapse.duration)
        collapse.currentPlayTime=48L
        measurePanel(sheet)
        assertTrue(section.body.height in 1 until fullHeight)
        header.performClick()
        ReflectionHelpers.getField<ValueAnimator>(section,"revealAnimator").end()
        measurePanel(sheet)
        assertEquals(fullHeight,section.body.height)
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT,section.body.layoutParams.height)
        repeat(15) { header.performClick() }
        ReflectionHelpers.getField<ValueAnimator?>(section,"revealAnimator")?.end()
        assertEquals(View.GONE,section.body.visibility)
    }

    @Test fun detachedSectionsSettleAndReducedMotionSkipsAnimation() {
        val activity=activity()
        val section=PanelSection(activity,"测试",Hooks.panelPalette(activity))
        section.addSetting(PanelUi.row(activity,"选项","说明",false,Hooks.panelPalette(activity),false,false).first)
        activity.setContentView(section)
        measurePanel(section)
        val header=section.getChildAt(0)
        header.performClick()
        val running=ReflectionHelpers.getField<ValueAnimator>(section,"revealAnimator")
        running.currentPlayTime=48L
        assertTrue(section.body.alpha>0f&&section.body.alpha<1f)
        activity.setContentView(View(activity))
        assertFalse(running.isStarted)
        assertNull(ReflectionHelpers.getField<ValueAnimator?>(section,"revealAnimator"))
        assertEquals(View.VISIBLE,section.body.visibility)
        assertEquals(1f,section.body.alpha,0.001f)
        assertEquals(0f,section.body.translationY,0.001f)
        activity.setContentView(section)
        measurePanel(section)
        ReflectionHelpers.callStaticMethod<Unit>(ValueAnimator::class.java,"setDurationScale",
            ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType,0f))
        assertFalse(ValueAnimator.areAnimatorsEnabled())
        header.performClick()
        assertEquals(View.GONE,section.body.visibility)
        header.performClick()
        assertEquals(View.VISIBLE,section.body.visibility)
        assertEquals(1f,section.body.alpha,0.001f)
    }

    @Test fun watermarkKeepsOriginalTextAndStaysFixedWhenContentScrolls() {
        val activity=activity()
        val p=Hooks.panelPalette(activity)
        val sheet=PanelSheet(activity,p,"设置","固定水印")
        repeat(20) { sheet.content.addView(PanelUi.row(activity,"选项 $it","说明",false,p,false,false).first) }
        activity.setContentView(sheet)
        measurePanel(sheet)
        val watermark=ReflectionHelpers.getField<PanelWatermark>(sheet,"watermark")
        assertEquals(Rect(0,0,360,720),watermark.bounds)
        val panelCanvas=Canvas()
        sheet.draw(panelCanvas)
        val panelHistory=Shadows.shadowOf(panelCanvas)
        assertTrue((0 until panelHistory.textHistoryCount).any {
            panelHistory.getDrawnTextEvent(it).text=="免费模块倒卖死全家"
        })
        val first=Canvas()
        watermark.draw(first)
        val history=Shadows.shadowOf(first)
        assertTrue(history.textHistoryCount>1)
        val event=history.getDrawnTextEvent(0)
        assertEquals("免费模块倒卖死全家",event.text)
        assertEquals(24,ReflectionHelpers.getField<android.graphics.Paint>(watermark,"paint").alpha)
        val scroll=descendants(sheet).filterIsInstance<ScrollView>().single()
        scroll.scrollTo(0,Int.MAX_VALUE)
        val second=Canvas()
        watermark.draw(second)
        val after=Shadows.shadowOf(second)
        assertEquals(history.textHistoryCount,after.textHistoryCount)
        assertEquals(event.x,after.getDrawnTextEvent(0).x,0.001f)
        assertEquals(event.y,after.getDrawnTextEvent(0).y,0.001f)
        measurePanel(sheet,720,360)
        assertEquals(Rect(0,0,720,360),watermark.bounds)
        val empty=PanelWatermark(activity,p.textSecondary)
        val emptyCanvas=Canvas()
        empty.draw(emptyCanvas)
        assertEquals(0,Shadows.shadowOf(emptyCanvas).textHistoryCount)
    }

    private class NativeTexture(context:android.content.Context):android.view.TextureView(context)
    private class NativeSurface(context:android.content.Context):android.view.SurfaceView(context)
    private class StartupCallback
    private class StartupHandoff {
        fun renamed(activity:Activity,container:android.widget.FrameLayout,content:View,bottom:Int,
            before:StartupCallback,after:StartupCallback) {}
        fun unrelated(activity:Activity,container:android.widget.FrameLayout,content:View) {}
    }
    private data class RenderScene(val root:android.widget.FrameLayout,val page:android.widget.FrameLayout,
        val active:NativeTexture,val overlay:android.widget.FrameLayout,val stale:NativeTexture)

    private fun renderScene():RenderScene {
        val activity=activity()
        val root=android.widget.FrameLayout(activity)
        val page=android.widget.FrameLayout(activity)
        val active=NativeTexture(activity)
        page.addView(active,android.widget.FrameLayout.LayoutParams(360,200).apply { topMargin=200 })
        root.addView(page,android.widget.FrameLayout.LayoutParams(360,720))
        val overlay=android.widget.FrameLayout(activity)
        val stale=NativeTexture(activity)
        overlay.addView(stale,android.widget.FrameLayout.LayoutParams(360,200).apply { topMargin=200 })
        root.addView(overlay,android.widget.FrameLayout.LayoutParams(360,720))
        activity.setContentView(root)
        measurePanel(root)
        return RenderScene(root,page,active,overlay,stale)
    }

    @Test fun transferredStartupRendererRemovedWithoutTouchingActivePage() {
        val scene=renderScene()
        val marker=View(scene.root.context)
        scene.overlay.addView(marker,android.widget.FrameLayout.LayoutParams(10,10))
        assertTrue(PreplayOverlayOwnership.majorityVisible(scene.active))
        assertEquals(1,PreplayOverlayOwnership.removeTransferred(scene.overlay,scene.active,scene.page))
        assertNull(scene.stale.parent)
        assertSame(scene.page,scene.active.parent)
        assertEquals(View.VISIBLE,scene.active.visibility)
        assertSame(scene.overlay,marker.parent)
        assertEquals(0,PreplayOverlayOwnership.removeTransferred(scene.overlay,scene.active,scene.page))
        assertEquals(1,scene.overlay.childCount)
    }

    @Test fun activeStartupOnlyAndNonRendererAreNeverRemoved() {
        val scene=renderScene()
        assertEquals(0,PreplayOverlayOwnership.removeTransferred(scene.overlay,scene.stale,scene.overlay))
        val placeholder=View(scene.root.context)
        scene.page.addView(placeholder,android.widget.FrameLayout.LayoutParams(360,200))
        assertEquals(0,PreplayOverlayOwnership.removeTransferred(scene.overlay,placeholder,scene.page))
        assertSame(scene.overlay,scene.stale.parent)
    }

    @Test fun offscreenWrongPageAndAmbiguousRendererFailClosed() {
        val scene=renderScene()
        scene.page.translationY=650f
        assertEquals(0,PreplayOverlayOwnership.removeTransferred(scene.overlay,scene.active,scene.page))
        scene.page.translationY=0f
        val second=NativeTexture(scene.root.context)
        scene.overlay.addView(second,android.widget.FrameLayout.LayoutParams(100,100))
        assertEquals(0,PreplayOverlayOwnership.removeTransferred(scene.overlay,scene.active,scene.page))
        scene.overlay.removeView(second)
        val other=android.widget.FrameLayout(scene.root.context)
        scene.root.addView(other,android.widget.FrameLayout.LayoutParams(360,720))
        assertEquals(0,PreplayOverlayOwnership.removeTransferred(scene.overlay,scene.active,other))
        assertSame(scene.overlay,scene.stale.parent)
    }

    @Test fun anotherWindowRendererAndDetachedViewsNeverProveHandoff() {
        val scene=renderScene()
        val activity=activity()
        val secondRoot=android.widget.FrameLayout(activity)
        val secondPage=android.widget.FrameLayout(activity)
        val renderer=NativeTexture(activity)
        secondPage.addView(renderer,android.widget.FrameLayout.LayoutParams(360,200))
        secondRoot.addView(secondPage,android.widget.FrameLayout.LayoutParams(360,720))
        activity.setContentView(secondRoot)
        measurePanel(secondRoot)
        assertEquals(0,PreplayOverlayOwnership.removeTransferred(scene.overlay,renderer,secondPage))
        scene.root.removeView(scene.page)
        assertEquals(0,PreplayOverlayOwnership.removeTransferred(scene.overlay,scene.active,scene.page))
        assertSame(scene.overlay,scene.stale.parent)
    }

    @Test fun obfuscatedSurfaceAndTextureExcludedFromModuleRestoreTracking() {
        val activity=activity()
        val texture=NativeTexture(activity)
        val surface=NativeSurface(activity)
        assertTrue(Hooks.isVideoRenderNode(texture))
        assertTrue(Hooks.isVideoRenderNode(surface))
        val wrapper=android.widget.FrameLayout(activity)
        wrapper.addView(texture)
        assertTrue(Hooks.isVideoRenderNode(wrapper))
        Hooks.gSavedViewStates.clear()
        Hooks.rememberViewState(texture)
        Hooks.rememberViewState(surface)
        Hooks.rememberViewState(wrapper)
        assertTrue(Hooks.gSavedViewStates.isEmpty())
        val control=View(activity)
        Hooks.rememberViewState(control)
        assertTrue(Hooks.gSavedViewStates.containsKey(control))
    }

    @Test fun startupHandoffSignatureDoesNotDependOnObfuscatedMethodName() {
        val method=PreplayOverlayOwnership.startMethod(StartupHandoff::class.java)
        assertNotNull(method)
        assertEquals("renamed",method!!.name)
        assertNull(PreplayOverlayOwnership.startMethod(Any::class.java))
    }

    class NativePreplayManager {
        @JvmField var holder=java.lang.ref.WeakReference<android.widget.FrameLayout>(null)
        fun begin(activity:Activity,container:android.widget.FrameLayout,content:View,bottom:Int,
            before:Any,after:Any) {}
    }
    class NativePlayer(private val view:View):com.ss.ttvideoengine.VideoEngineCallback {
        @JvmField var engine=com.ss.ttvideoengine.TTVideoEngine()
        @JvmField var data=com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData()
        fun resume(){}
        fun pause(){engine.pause()}
        fun onPrepare(engine:com.ss.ttvideoengine.TTVideoEngine){}
        fun onPrepared(engine:com.ss.ttvideoengine.TTVideoEngine){}
        fun onPlaybackStateChanged(engine:com.ss.ttvideoengine.TTVideoEngine,state:Int){}
        fun onCurrentPlaybackTimeUpdate(engine:com.ss.ttvideoengine.TTVideoEngine,time:Int){}
        fun onFirstAVSyncFrame(engine:com.ss.ttvideoengine.TTVideoEngine){}
        class NativeHolder(private val view:View) { fun getView():View=view }
        fun getSurfaceHolder():NativeHolder=NativeHolder(view)
        fun onRenderStart(engine:com.ss.ttvideoengine.TTVideoEngine) {}
        fun onVideoSecondFrame(engine:com.ss.ttvideoengine.TTVideoEngine) {}
    }

    @Test fun realRecoveryWaitsForFrameAndRejectsReboundHolder() {
        val scene=renderScene()
        val manager=NativePreplayManager()
        manager.holder=java.lang.ref.WeakReference(scene.overlay)
        com.dragon.read.component.shortvideo.api.NsShortVideoApi.IMPL.manager=manager
        Hooks.gPkg="com.phoenix.read"
        Hooks.gTargetVersionCode=75117L
        Hooks.gMasterOn=true
        Hooks.gUiActive=true
        Hooks.gCommentDialogShowing=false
        Hooks.gCurrentActivity=scene.root.context as Activity
        activities.last().windowFocusChanged(true)
        val identity=CommentVideoIdentity("series","current-video","")
        Hooks.frameHolder=FrameHolder(scene.page,identity)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
        measurePanel(scene.root)
        val module=xyz.kejiyu.hongguo.MainHook()
        PreplayOverlayRecovery.install(module,NativePlayer::class.java.classLoader,NativePlayer::class.java.name)
        assertEquals(7,module.hooks.size)
        val player=NativePlayer(scene.active)
        player.data.vid="current-video"
        val method=NativePlayer::class.java.getDeclaredMethod("onRenderStart",com.ss.ttvideoengine.TTVideoEngine::class.java)
        var originalCalls=0
        val chain=object:io.github.libxposed.api.XposedInterface.Chain {
            override val thisObject:Any=player
            override val args=listOf<Any?>(player.engine)
            override fun proceed():Any? { originalCalls++;return null }
        }
        PreplayOverlayRecovery.schedule()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        assertSame(scene.overlay,scene.stale.parent)
        activities.last().windowFocusChanged(false)
        module.hooks.getValue(method).intercept(chain)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        Hooks.frameHolder!!.identity=CommentVideoIdentity("series","next-video","")
        activities.last().windowFocusChanged(true)
        (scene.root.context as Activity).window.decorView.viewTreeObserver.dispatchOnPreDraw()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        assertSame(scene.overlay,scene.stale.parent)
        Hooks.frameHolder!!.identity=identity
        Hooks.gMasterOn=false
        module.hooks.getValue(method).intercept(chain)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        assertSame(scene.overlay,scene.stale.parent)
        Hooks.gMasterOn=true
        module.hooks.getValue(method).intercept(chain)
        assertNull(scene.stale.parent)
        assertSame(scene.page,scene.active.parent)
        assertEquals(3,originalCalls)
        Hooks.frameHolder=null
        Hooks.gCurrentActivity=null
    }

    private data class StartupScene(val scene:RenderScene,val module:xyz.kejiyu.hongguo.MainHook,
        val player:NativePlayer,val callback:java.lang.reflect.Method)

    private fun startupScene(overseas:Boolean=false):StartupScene {
        val scene=renderScene()
        val activity=scene.root.context as Activity
        val manager=NativePreplayManager()
        manager.holder=java.lang.ref.WeakReference(scene.overlay)
        com.dragon.read.component.shortvideo.api.NsShortVideoApi.IMPL.manager=manager
        Hooks.gPkg=if(overseas) "com.phoenix.read.oversea.gp" else "com.phoenix.read"
        Hooks.gTargetVersionCode=if(overseas) 74332L else 75117L
        if(overseas) Hooks.topNames[scene.overlay]="fl_pre_play_container"
        Hooks.gMasterOn=true
        Hooks.gUiActive=true
        Hooks.gCommentDialogShowing=false
        Hooks.gCurrentActivity=activity
        Hooks.frameHolder=FrameHolder(scene.page,CommentVideoIdentity("series","startup-current",""))
        activities.last().windowFocusChanged(true)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
        measurePanel(scene.root)
        val module=xyz.kejiyu.hongguo.MainHook()
        PreplayOverlayRecovery.onUiStopped()
        PreplayOverlayRecovery.install(module,NativePlayer::class.java.classLoader,NativePlayer::class.java.name)
        assertTrue("expected preplay hooks for ${Hooks.gPkg}",module.hooks.keys.any { it.name=="begin" })
        val start=module.hooks.keys.single {it.name=="begin"}
        module.hooks.getValue(start).intercept(object:io.github.libxposed.api.XposedInterface.Chain {
            override val thisObject:Any=manager
            override val args=listOf<Any?>(activity,scene.overlay,scene.root,0,Any(),Any())
            override fun proceed():Any?=null
        })
        val callback=NativePlayer::class.java.getDeclaredMethod("onRenderStart",com.ss.ttvideoengine.TTVideoEngine::class.java)
        return StartupScene(scene,module,NativePlayer(scene.active),callback)
    }

    @Test fun internationalStartupOnlyClearsAfterCurrentFrame() {
        val value=startupScene(true)
        val scene=value.scene
        val marker=View(scene.root.context)
        scene.overlay.addView(marker,android.widget.FrameLayout.LayoutParams(4,4))
        assertSame(scene.overlay,scene.stale.parent)
        val holder=Hooks.frameHolder
        Hooks.frameHolder=null
        firstFrame(value)
        assertSame(scene.overlay,scene.stale.parent)
        Hooks.frameHolder=holder
        PreplayOverlayRecovery.schedule()
        assertNull(scene.stale.parent)
        assertSame(scene.page,scene.active.parent)
        assertSame(scene.overlay,marker.parent)
        assertEquals(1,scene.overlay.childCount)
    }

    @Test fun internationalCoverCanOutlivePreviewRenderer() {
        val value=startupScene(true)
        val scene=value.scene
        scene.overlay.removeView(scene.stale)
        val cover=View(scene.root.context).apply { tag="prePlayVideoCoverView" }
        val search=android.widget.FrameLayout(scene.root.context).apply { tag="prePlayVideoSearchIconView" }
        scene.overlay.setBackgroundColor(android.graphics.Color.BLACK)
        scene.overlay.addView(cover)
        scene.overlay.addView(search)
        val engine=value.player.engine
        startupHook(value.module,"onPlaybackStateChanged",value.player,listOf(engine,1))
        assertSame(scene.overlay,cover.parent)
        engine.position=120
        startupHook(value.module,"onCurrentPlaybackTimeUpdate",value.player,listOf(engine,120))
        assertNull(cover.parent)
        assertSame(scene.overlay,search.parent)
        assertEquals(android.graphics.Color.TRANSPARENT,(scene.overlay.background as android.graphics.drawable.ColorDrawable).color)
        assertSame(scene.page,scene.active.parent)
    }

    @Test fun internationalAmbiguousCoverAndRenderersAreNotRemoved() {
        val value=startupScene(true)
        val scene=value.scene
        val cover=View(scene.root.context).apply { tag="prePlayVideoCoverView" }
        val copy=View(scene.root.context).apply { tag="prePlayVideoCoverView" }
        scene.overlay.addView(cover)
        scene.overlay.addView(copy)
        firstFrame(value)
        assertEquals(3,scene.overlay.childCount)
        scene.overlay.removeView(copy)
        val extra=NativeSurface(scene.root.context)
        scene.overlay.addView(extra)
        firstFrame(value)
        assertEquals(3,scene.overlay.childCount)
        scene.overlay.removeView(extra)
        firstFrame(value)
        assertEquals(0,scene.overlay.childCount)
        assertSame(scene.page,scene.active.parent)
    }

    @Test fun internationalStartupHonorsFocusAndSameStream() {
        val value=startupScene(true)
        val scene=value.scene
        activities.last().windowFocusChanged(false)
        firstFrame(value)
        assertSame(scene.overlay,scene.stale.parent)
        value.player.engine.vid="other-stream"
        activities.last().windowFocusChanged(true)
        PreplayOverlayRecovery.schedule()
        assertSame(scene.overlay,scene.stale.parent)
        firstFrame(value)
        assertNull(scene.stale.parent)
        assertSame(scene.page,scene.active.parent)
    }

    @Test fun internationalStartupSkipsUnrelatedContainer() {
        val value=startupScene(true)
        Hooks.topNames[value.scene.overlay]="fragment_frame"
        firstFrame(value)
        assertSame(value.scene.overlay,value.scene.stale.parent)
    }

    @Test fun internationalMissedStartStillFindsOrphanedPreview() {
        val value=startupScene(true)
        val manager=com.dragon.read.component.shortvideo.api.NsShortVideoApi.IMPL.manager as NativePreplayManager
        manager.holder.clear()
        Hooks.topNames[value.scene.root]="root_layout"
        Hooks.topNames[value.scene.page]="fragment_frame"
        val module=xyz.kejiyu.hongguo.MainHook()
        PreplayOverlayRecovery.install(module,NativePlayer::class.java.classLoader,NativePlayer::class.java.name)
        firstFrame(value.copy(module=module))
        assertNull(value.scene.stale.parent)
        assertSame(value.scene.page,value.scene.active.parent)
    }

    @Test fun unsupportedInternationalBuildLeavesPreplayAlone() {
        Hooks.gPkg="com.phoenix.read.oversea.gp"
        Hooks.gTargetVersionCode=74333L
        val module=xyz.kejiyu.hongguo.MainHook()
        PreplayOverlayRecovery.install(module,NativePlayer::class.java.classLoader,NativePlayer::class.java.name)
        assertTrue(module.hooks.isEmpty())
    }

    private fun firstFrame(value:StartupScene) {
        value.module.hooks.getValue(value.callback).intercept(object:io.github.libxposed.api.XposedInterface.Chain {
            override val thisObject:Any=value.player
            override val args=listOf<Any?>(value.player.engine)
            override fun proceed():Any?=null
        })
    }

    @Test fun staleEngineFrameCannotRemoveOverlayAfterPlayerReusesRenderer() {
        val value=startupScene()
        val old=value.player.engine
        value.player.engine=com.ss.ttvideoengine.TTVideoEngine()
        value.module.hooks.getValue(value.callback).intercept(object:io.github.libxposed.api.XposedInterface.Chain {
            override val thisObject:Any=value.player
            override val args=listOf<Any?>(old)
            override fun proceed():Any?=kotlin.run { null }
        })
        assertSame(value.scene.overlay,value.scene.stale.parent)
        firstFrame(value)
        assertNull(value.scene.stale.parent)
    }

    @Test fun firstFrameBeforeHolderRegistrationIsNotLost() {
        val value=startupScene()
        val holder=Hooks.frameHolder
        Hooks.frameHolder=null
        firstFrame(value)
        assertSame(value.scene.overlay,value.scene.stale.parent)
        Hooks.frameHolder=holder
        PreplayOverlayRecovery.schedule()
        assertNull(value.scene.stale.parent)
    }

    @Test fun progressAfterMissedRenderCallbackRecoversOldLayer() {
        val value=startupScene()
        startupHook(value.module,"onPlaybackStateChanged",value.player,listOf(value.player.engine,1))
        assertSame(value.scene.overlay,value.scene.stale.parent)
        value.player.engine.position=120
        value.player.engine.prepared=false
        startupHook(value.module,"onCurrentPlaybackTimeUpdate",value.player,listOf(value.player.engine,120))
        assertSame(value.scene.overlay,value.scene.stale.parent)
        value.player.engine.prepared=true
        startupHook(value.module,"onCurrentPlaybackTimeUpdate",value.player,listOf(value.player.engine,120))
        assertNull(value.scene.stale.parent)
        assertSame(value.scene.page,value.scene.active.parent)
    }

    @Test fun frameEvidenceCannotSurviveEngineOrMediaReuseWhileWaitingForLayout() {
        val value=startupScene()
        value.scene.page.translationY=720f
        firstFrame(value)
        assertSame(value.scene.overlay,value.scene.stale.parent)
        value.player.engine=com.ss.ttvideoengine.TTVideoEngine()
        value.scene.page.translationY=0f
        (value.scene.root.context as Activity).window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertSame(value.scene.overlay,value.scene.stale.parent)
        firstFrame(value)
        assertNull(value.scene.stale.parent)
    }

    @Test fun mediaKeyReuseCannotClearOverlayUsingOldFrame() {
        val value=startupScene()
        value.scene.page.translationY=720f
        firstFrame(value)
        value.player.engine.vid="different-stream"
        value.scene.page.translationY=0f
        (value.scene.root.context as Activity).window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertSame(value.scene.overlay,value.scene.stale.parent)
        firstFrame(value)
        assertNull(value.scene.stale.parent)
    }

    @Test fun prepareStartInvalidatesPreplayFrameEvenWithSameEngineAndContent() {
        val value=startupScene()
        value.scene.page.translationY=720f
        firstFrame(value)
        startupHook(value.module,"onPrepare",value.player,listOf(value.player.engine))
        value.scene.page.translationY=0f
        (value.scene.root.context as Activity).window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertSame(value.scene.overlay,value.scene.stale.parent)
        firstFrame(value)
        assertNull(value.scene.stale.parent)
    }

    @Test fun asynchronousOldFrameCannotAcquireNewEngineOwnership() {
        val value=startupScene()
        val thread=Thread {firstFrame(value)}
        thread.start();thread.join()
        value.player.engine=com.ss.ttvideoengine.TTVideoEngine()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertSame(value.scene.overlay,value.scene.stale.parent)
        firstFrame(value)
        assertNull(value.scene.stale.parent)
    }

    @Test fun startupPauseUsesRenderedOwnerWithoutHolderCallbackMapAndSurvivesLatePrepared() {
        val value=startupScene()
        Hooks.gAutoPlayOff=true
        StartupPlaybackBlock.arm()
        val module=xyz.kejiyu.hongguo.MainHook()
        StartupPlaybackBlock.install(module,NativePlayer::class.java.classLoader,NativePlayer::class.java.name)
        Hooks.holderPlayers.clear()
        val engine=value.player.engine
        startupHook(module,"onRenderStart",value.player,listOf(engine)) {firstFrame(value);kotlin.run { null }}
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val activity=value.scene.root.context as Activity
        activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(2,engine.state)
        assertNull(value.scene.stale.parent)
        startupHook(module,"onPrepared",value.player,listOf(engine))
        var resumed=0
        startupHook(module,"resume",value.player,emptyList()) {resumed++;engine.play();kotlin.run { null }}
        startupHook(module,"play",engine,emptyList()) {resumed++;engine.play();kotlin.run { null }}
        assertEquals(0,resumed)
        assertEquals(2,engine.state)
    }

    @Test fun playbackProgressAfterHandoffDoesNotLeavePersistentDrawListeners() {
        val value=startupScene()
        firstFrame(value)
        assertNull(value.scene.stale.parent)
        value.player.engine.position=120
        repeat(5) {
            startupHook(value.module,"onCurrentPlaybackTimeUpdate",value.player,listOf(value.player.engine,120))
        }
        val pending=ReflectionHelpers.getField<java.util.WeakHashMap<*,*>>(PreplayOverlayRecovery,"pending")
        assertTrue(pending.isEmpty())
    }

    @Test fun startupAudioIsMutedBeforeRenderAndRestoredOnFirstNativeTap() {
        val value=startupScene()
        Hooks.gAutoPlayOff=true
        StartupPlaybackBlock.arm()
        val module=xyz.kejiyu.hongguo.MainHook()
        StartupPlaybackBlock.install(module,NativePlayer::class.java.classLoader,NativePlayer::class.java.name)
        val engine=value.player.engine
        startupHook(module,"setVideoEngineCallback",engine,listOf(value.player))
        assertTrue(engine.isMute())
        startupHook(module,"play",engine,emptyList()) {assertTrue(engine.isMute());engine.play();}
        assertEquals(1,engine.state)
        startupHook(module,"onRenderStart",value.player,listOf(engine)) {firstFrame(value);}
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val activity=value.scene.root.context as Activity
        activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(2,engine.state)
        assertTrue(engine.isMute())
        assertNull(value.scene.stale.parent)
        val location=IntArray(2)
        value.scene.page.getLocationOnScreen(location)
        val now=android.os.SystemClock.uptimeMillis()
        val x=location[0]+value.scene.page.width/2f
        val y=location[1]+value.scene.page.height/2f
        val down=android.view.MotionEvent.obtain(now,now,android.view.MotionEvent.ACTION_DOWN,x,y,0)
        val up=android.view.MotionEvent.obtain(now,now+40,android.view.MotionEvent.ACTION_UP,x,y,0)
        startupHook(module,"dispatchTouchEvent",activity,listOf(down))
        startupHook(module,"dispatchTouchEvent",activity,listOf(up)) {assertFalse(engine.isMute());}
        down.recycle();up.recycle()
        startupHook(module,"resume",value.player,emptyList()) {assertFalse(engine.isMute());engine.play();}
        assertEquals(1,engine.state)
    }

    @Test fun disabledStartupFeatureDoesNotWriteMuteWhileNativeFirstFrameStillCleansOverlay() {
        val value=startupScene()
        Hooks.gAutoPlayOff=false
        StartupPlaybackBlock.arm()
        val module=xyz.kejiyu.hongguo.MainHook()
        StartupPlaybackBlock.install(module,NativePlayer::class.java.classLoader,NativePlayer::class.java.name)
        val engine=value.player.engine
        val writes=engine.muteWrites
        startupHook(module,"setVideoEngineCallback",engine,listOf(value.player))
        startupHook(module,"play",engine,emptyList()) {engine.play();}
        startupHook(module,"onPrepared",value.player,listOf(engine))
        startupHook(module,"onRenderStart",value.player,listOf(engine)) {firstFrame(value);}
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val activity=value.scene.root.context as Activity
        activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(1,engine.state)
        assertFalse(engine.isMute())
        assertEquals(writes,engine.muteWrites)
        assertNull(value.scene.stale.parent)
    }

    @Test fun disablingAfterAsyncRearmRestoresOriginalAudioDespiteLateFrameCallbacks() {
        val value=startupScene()
        Hooks.gAutoPlayOff=true
        StartupPlaybackBlock.arm()
        val module=xyz.kejiyu.hongguo.MainHook()
        StartupPlaybackBlock.install(module,NativePlayer::class.java.classLoader,NativePlayer::class.java.name)
        val engine=value.player.engine
        engine.asyncMute=true
        startupHook(module,"setVideoEngineCallback",engine,listOf(value.player))
        engine.drainMute()
        assertTrue(engine.isMute())
        repeat(3){StartupPlaybackBlock.arm()}
        engine.drainMute()
        Hooks.gAutoPlayOff=false
        StartupPlaybackBlock.arm()
        engine.drainMute()
        assertFalse(engine.isMute())
        val writes=engine.muteWrites
        startupHook(module,"onPrepared",value.player,listOf(engine))
        startupHook(module,"onRenderStart",value.player,listOf(engine)) {firstFrame(value);}
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        engine.drainMute()
        assertFalse(engine.isMute())
        assertEquals(writes,engine.muteWrites)
        assertNull(value.scene.stale.parent)
    }

    @Test fun startupCleanupIsSynchronousAfterRealFrameRatherThanDelayed160ms() {
        val value=startupScene()
        firstFrame(value)
        assertNull(value.scene.stale.parent)
        assertSame(value.scene.page,value.scene.active.parent)
        val pending=ReflectionHelpers.getField<java.util.WeakHashMap<*,*>>(PreplayOverlayRecovery,"pending")
        assertTrue(pending.isEmpty())
    }

    @Test fun realFrameBeforeUiSessionIsRetainedUntilHandoffCanDraw() {
        val value=startupScene()
        Hooks.gUiActive=false
        firstFrame(value)
        assertSame(value.scene.overlay,value.scene.stale.parent)
        Hooks.gUiActive=true
        PreplayOverlayRecovery.schedule()
        assertNull(value.scene.stale.parent)
    }

    @Test fun startupLayoutRaceCleansBeforeFirstEligibleDrawWithoutSkippingDraw() {
        val value=startupScene()
        value.scene.page.translationY=720f
        firstFrame(value)
        assertSame(value.scene.overlay,value.scene.stale.parent)
        val activity=value.scene.root.context as Activity
        val pending=ReflectionHelpers.getField<java.util.WeakHashMap<*,*>>(PreplayOverlayRecovery,"pending")
        assertEquals(1,pending.size)
        value.scene.page.translationY=0f
        val guard=pending[activity] as android.view.ViewTreeObserver.OnPreDrawListener
        assertTrue(guard.onPreDraw())
        assertNull(value.scene.stale.parent)
        assertTrue(pending.isEmpty())
    }

    @Test fun startupDrawGuardTimesOutWithoutTouchingSolePreplayOrBlockingFrames() {
        val value=startupScene()
        value.scene.page.translationY=720f
        firstFrame(value)
        val activity=value.scene.root.context as Activity
        val pending=ReflectionHelpers.getField<java.util.WeakHashMap<*,*>>(PreplayOverlayRecovery,"pending")
        assertEquals(1,pending.size)
        val guard=pending[activity] as android.view.ViewTreeObserver.OnPreDrawListener
        assertTrue(guard.onPreDraw())
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(750))
        assertTrue(pending.isEmpty())
        assertSame(value.scene.overlay,value.scene.stale.parent)
        value.scene.page.translationY=0f
        activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertSame(value.scene.overlay,value.scene.stale.parent)
    }

    @Test fun startupGuardIsRemovedWhenUiStopsOrHolderRebinds() {
        val value=startupScene()
        value.scene.page.translationY=720f
        firstFrame(value)
        val pending=ReflectionHelpers.getField<java.util.WeakHashMap<*,*>>(PreplayOverlayRecovery,"pending")
        assertEquals(1,pending.size)
        PreplayOverlayRecovery.onHolderRebound(Hooks.frameHolder!!)
        value.scene.page.translationY=0f
        (value.scene.root.context as Activity).window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertSame(value.scene.overlay,value.scene.stale.parent)
        PreplayOverlayRecovery.onUiStopped()
        assertTrue(pending.isEmpty())
    }

    private fun startupHook(module:xyz.kejiyu.hongguo.MainHook,name:String,owner:Any,args:List<Any?>,action:()->Any?={kotlin.run { null }}) {
        val method=module.hooks.keys.single {it.name==name}
        module.hooks.getValue(method).intercept(object:io.github.libxposed.api.XposedInterface.Chain {
            override val thisObject:Any=owner
            override val args=args
            override fun proceed():Any?=action()
        })
    }

    @Test fun startupPauseAndPreplayHandoffRunAfterFrameNotBeforePreparation() {
        val value=startupScene()
        Hooks.gAutoPlayOff=true
        StartupPlaybackBlock.arm()
        val module=xyz.kejiyu.hongguo.MainHook()
        StartupPlaybackBlock.install(module,NativePlayer::class.java.classLoader,NativePlayer::class.java.name)
        Hooks.holderPlayers[Hooks.frameHolder!!]=java.lang.ref.WeakReference(value.player)
        val engine=value.player.engine
        startupHook(module,"setVideoEngineCallback",engine,listOf(value.player))
        startupHook(module,"play",engine,emptyList()) {engine.play();kotlin.run { null }}
        startupHook(module,"onPrepared",value.player,listOf(engine))
        assertEquals(0,engine.pauseCalls)
        assertSame(value.scene.overlay,value.scene.stale.parent)
        startupHook(module,"onRenderStart",value.player,listOf(engine)) {firstFrame(value);kotlin.run { null }}
        assertEquals(0,engine.pauseCalls)
        assertNull(value.scene.stale.parent)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        (value.scene.root.context as Activity).window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(1,engine.pauseCalls)
        assertEquals(2,engine.state)
        assertSame(value.scene.page,value.scene.active.parent)
        StartupPlaybackBlock.onUiStopped()
        Hooks.gAutoPlayOff=false
        Hooks.holderPlayers.clear()
    }

    @Test fun firstTapReleasesDuringLoadingAndLateFrameCannotRepause() {
        val value=startupScene()
        Hooks.gAutoPlayOff=true
        StartupPlaybackBlock.arm()
        val module=xyz.kejiyu.hongguo.MainHook()
        StartupPlaybackBlock.install(module,NativePlayer::class.java.classLoader,NativePlayer::class.java.name)
        val engine=value.player.engine
        startupHook(module,"setVideoEngineCallback",engine,listOf(value.player))
        startupHook(module,"onPrepared",value.player,listOf(engine))
        val activity=value.scene.root.context as Activity
        val page=value.scene.page
        val location=IntArray(2)
        page.getLocationOnScreen(location)
        val now=android.os.SystemClock.uptimeMillis()
        val x=location[0]+page.width/2f
        val y=location[1]+page.height/2f
        val down=android.view.MotionEvent.obtain(now,now,android.view.MotionEvent.ACTION_DOWN,x,y,0)
        val up=android.view.MotionEvent.obtain(now,now+50,android.view.MotionEvent.ACTION_UP,x,y,0)
        var originals=0
        startupHook(module,"dispatchTouchEvent",activity,listOf(down)) {originals++;kotlin.run { null }}
        startupHook(module,"dispatchTouchEvent",activity,listOf(up)) {originals++;assertFalse(StartupPlaybackBlock.holding());kotlin.run { null }}
        down.recycle();up.recycle()
        assertEquals(2,originals)
        startupHook(module,"onRenderStart",value.player,listOf(engine)) {firstFrame(value);kotlin.run { null }}
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(0,engine.pauseCalls)
        assertNull(value.scene.stale.parent)
        StartupPlaybackBlock.onUiStopped()
        Hooks.gAutoPlayOff=false
        Hooks.holderPlayers.clear()
    }

    @Test fun startupHoldRejectsNativeAutoplayUntilFirstRealTap() {
        val value=startupScene()
        Hooks.gAutoPlayOff=true
        StartupPlaybackBlock.arm()
        val module=xyz.kejiyu.hongguo.MainHook()
        StartupPlaybackBlock.install(module,NativePlayer::class.java.classLoader,NativePlayer::class.java.name)
        Hooks.holderPlayers[Hooks.frameHolder!!]=java.lang.ref.WeakReference(value.player)
        val engine=value.player.engine
        startupHook(module,"setVideoEngineCallback",engine,listOf(value.player))
        startupHook(module,"onRenderStart",value.player,listOf(engine)) {firstFrame(value);kotlin.run { null }}
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val activity=value.scene.root.context as Activity
        activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(2,engine.state)
        var calls=0
        repeat(4) {
            startupHook(module,"resume",value.player,emptyList()) {calls++;engine.play();kotlin.run { null }}
            startupHook(module,"play",engine,emptyList()) {calls++;engine.play();kotlin.run { null }}
        }
        assertEquals(0,calls)
        assertEquals(2,engine.state)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        startupHook(module,"play",engine,emptyList()) {calls++;engine.play();kotlin.run { null }}
        assertEquals(0,calls)
        assertEquals(2,engine.state)
        val location=IntArray(2)
        value.scene.page.getLocationOnScreen(location)
        val now=android.os.SystemClock.uptimeMillis()
        val x=location[0]+value.scene.page.width/2f
        val y=location[1]+value.scene.page.height/2f
        val down=android.view.MotionEvent.obtain(now,now,android.view.MotionEvent.ACTION_DOWN,x,y,0)
        val up=android.view.MotionEvent.obtain(now,now+40,android.view.MotionEvent.ACTION_UP,x,y,0)
        startupHook(module,"dispatchTouchEvent",activity,listOf(down))
        startupHook(module,"dispatchTouchEvent",activity,listOf(up))
        down.recycle();up.recycle()
        startupHook(module,"resume",value.player,emptyList()) {calls++;engine.play();kotlin.run { null }}
        assertEquals(1,calls)
        assertEquals(1,engine.state)
        StartupPlaybackBlock.onUiStopped()
        Hooks.gAutoPlayOff=false
        Hooks.holderPlayers.clear()
    }

}
