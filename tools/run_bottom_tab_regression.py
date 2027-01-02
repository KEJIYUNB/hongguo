from hook_sources import read_hooks
import argparse
import importlib.util
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile


def main():
    parser = argparse.ArgumentParser(description='真实底部 Tab 动态发现、View setter、暂停隔离及入口变动的 JVM 模拟，不安装宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--controls-source', type=Path)
    parser.add_argument('--minified', action='store_true')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    spec = importlib.util.spec_from_file_location('home_channel_tests', root / 'tools/run_home_channel_regression.py')
    base = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(base)
    files = dict(base.FILES)
    files['Clock.kt'] = 'package android.os\nobject SystemClock { fun uptimeMillis()=1000L }'
    files['Hooks.kt'] = files['Hooks.kt'].replace('fun isMainBottomNavContainer(view:View?)=view?.javaClass?.name=="com.dragon.read.widget.BottomTabBarLayout"',
        'fun isMainBottomNavContainer(view:View?)=view?.javaClass?.name in setOf("com.dragon.read.widget.BottomTabBarLayout","com.dragon.read.widget.BottomTabFrameLayout","com.dragon.read.widget.BottomTabScaleLayout")')
    files['View.kt'] = files['View.kt'].replace('fun requestLayout(){layouts++}', 'fun requestLayout(){layouts++};var nativeBottomMask=false;var height=148;var measuredHeight=148')
    files['View.kt'] += '\nfun android.view.View.invalidate() {}\n'
    files['View.kt'] = files['View.kt'].replace('var nativeBottomMask=false;', 'var entry="";var background:Any?=kotlin.run { null };var nativeBottomMask=false;')
    files['TextView.kt'] += '\nopen class FrameLayout:android.view.ViewGroup()\n'
    files['Gradient.kt'] = 'package android.graphics.drawable\nclass GradientDrawable'
    files['Activity.kt'] = """package android.app
class Window(val decorView:android.view.View)
open class Activity(val frame:android.view.View) {
    val window=Window(frame)
    var isFinishing=false
    var isDestroyed=false
}
"""
    files['BottomTabPolicyFixture.kt'] = """package xyz.kejiyu.hongguo.hooks
internal object TargetNames {const val OVERSEA_PACKAGE="com.phoenix.read.oversea.gp";const val CN_PACKAGE="com.phoenix.read"}
"""
    bridge = files['Hooks.kt']
    bridge = bridge.replace('import android.os.Looper', 'import android.os.Looper\nimport android.os.SystemClock\nimport android.app.Activity')
    bridge = bridge.replace('    var gMasterOn=true', '    var gMasterOn=true\n    var gControlOn=true\n    var gVideoInfoOn=false')
    bridge = bridge.replace('    fun isNativeVideoFeedBottomMask(view:View?)=false',
        '    fun isNativeVideoFeedBottomMask(view:View?)=view?.nativeBottomMask==true')
    bridge = bridge.replace('    fun opacityControlForView(view:View):OpacityControl?=',
        '    fun opacityControlForView(view:View):OpacityControl?=if(gUiProgressTargets.containsKey(view)) OpacityControl.PROGRESS else if(isMainBottomNavContainer(view)||isNativeVideoFeedBottomMask(view)) null else ')
    bridge = bridge.replace('    fun setModuleVisibility(view:View,visibility:Int) { internalViewMutation { view.visibility=visibility } }', '')
    bridge = bridge.replace('    fun cachedUiVisibility(view:View):Int? {',
        '    fun cachedUiVisibility(view:View):Int? {\n        if(isMainBottomNavContainer(view)||isNativeVideoFeedBottomMask(view)) return if(bottomTabsHidden()) View.GONE else null')
    bridge = bridge.replace('    fun opacityHideEnabled(control:OpacityControl)=gHomeTabsOn',
        '    fun opacityHideEnabled(control:OpacityControl)=if(control==OpacityControl.PROGRESS) gProgressOff else if(control==OpacityControl.BASIC) gControlOn else gHomeTabsOn')
    bridge = bridge.replace('    fun opacityEnabled(control:OpacityControl)=gMasterOn&&gHomeTabsOn&&transparent&&!(gRestoreControlsOnPause&&gVideoPaused)',
        '    fun opacityEnabled(control:OpacityControl)=gMasterOn&&opacityHideEnabled(control)&&transparent&&!(gRestoreControlsOnPause&&gVideoPaused)')
    bridge = bridge.replace('    val homeHeaders=HashSet<View>()', """    val homeHeaders=HashSet<View>()
    val gKnownMainBottomNavViews=HashMap<View,Boolean>()
    val gKnownBottomBackdropViews=HashMap<View,Boolean>()
    val gKnownBottomTabMasks=HashMap<View,Boolean>()
    var gPkg=TargetNames.CN_PACKAGE
    var gCurrentActivity:Activity?=kotlin.run { null }
    var gOriginalMainBottomHeightPx=0
    val mainHandler=android.os.Handler(Looper.getMainLooper())
    var reserveUpdates=0
    var visibleVideo=true
    var gStartupGraceUntil=0L
    fun homeFeedPageVisible()=inHome
    var uiRefreshes=0
    fun currentShortVideoHolder():Any?=if(visibleVideo) this else null
    fun restorePauseForcedViewsForTest() {restorePauseForcedViews()}
    fun updateHomeTabReserves(view:View?) {reserveUpdates++}
    fun rememberNativeNavBarColor(activity:Activity?) {}
    fun applyNavigationBarPolicy(activity:Activity?) {}
    fun updateNativeNavBarRestoreColor(activity:Activity?) {}
    val gUiApplying=ThreadLocal<Boolean>()
    val gUiResourcesReady=true
    val gUiVideoRoots=java.util.WeakHashMap<View,Boolean>()
    val gHomeMenuOn=false;val gHomeSearchOn=false;val gDanmakuOn=false;val gFullscreenWatchHideOn=false
    var gProgressOff=false;val gRefreshOff=false
    object VideoBackgroundStore {val enabled=false}
    object VideoBackground {fun refresh(view:View){}}
    val View.rootView:View get()=generateSequence(this){it.parent}.last()
    object PlayerLayoutEditor {fun attach(view:View){};fun hasSaved()=false}
    object LiquidGlassBar {const val enabled=false;fun sync(view:View){};fun blockOverseaReshow(view:View)=false}
    object LiquidGlassButtons {const val enabled=false;fun scan(view:View){}}
    fun uiFeaturesEnabled()=gMasterOn&&(gControlOn||gPlayerOn||gBottomTabsOn)
    fun resolveUiResources(root:View){}
    fun enqueueUiRoot(root:View){}
    fun scanTreeHomeCompact(root:View){}
    fun scanTreePlayer(root:View){}
    fun scanTreeFeedSeriesEntryBar(root:View){}
    fun scanTreeProgress(root:View){}
    fun scanTreeRefreshAccessory(root:View){}
    fun scanRightControlRoots(root:View){}
    fun reapplyOpacityTargets(){}
    var gTargetVersionCode=75232L
    var gPlayerOn=false
    var inHome=false
    object gNames {val shortMaskField="mask"}
    var maskHolder:View?=kotlin.run { null }
    fun shortVideoHolderSnapshot()=listOfNotNull(maskHolder?.let{it to 1})
    fun findFieldValue(holder:Any,field:String)=holder as? View
    fun shortVideoHolderRoot(holder:Any)=holder as? View
    fun direct(root:ViewGroup,name:String)=root.children.firstOrNull{it.entry==name}
    fun inCnHomeFeed(view:View)=inHome
    fun inOverseaHomeFeed(view:View)=inHome
    fun viewEntryName(view:View)=view.entry.ifBlank{"native-bottom"}
    fun isNativeMainBottomFrame(view:View?)=view?.javaClass?.name=="com.dragon.read.widget.BottomTabFrameLayout"
    fun findNativeMainBottomFrame(activity:Activity?):View?=activity?.frame
    fun isCnPlayerLayout()=gPkg==TargetNames.CN_PACKAGE && !isCnLegacy63599()
    fun isModulePanelView(view:View)=false
    fun isAdaptedHomePager(view:View)=false
    fun syncHomeTabReserve(view:View) {}
    fun syncHomeControlLayer(view:View) {}
    fun isVideoInfoBlock(view:View)=false
    fun isRightContainer(view:View)=false
    fun applyRightControlRoot(view:View) {}
    fun isWatchBottomReserveView(view:View)=false
    fun collapseWatchBottomReserve(view:View) {}
    fun isHomeBottomBackdropMarker(view:View)=false
    fun collapseHomeBottomBackdrop(view:View) {}
    fun isKnownBottomBackdrop(view:View)=false
    fun isVideoRenderNodeForTest(view:View)=false
    fun blockVideoRenderHide(view:View,source:String)=false
    fun quickMatch(view:View)=isMainBottomNavContainer(view)||isNativeVideoFeedBottomMask(view)
    fun syncCnSeriesBottomReserve(view:View) {}
    fun shouldCollapseControl(view:View)=false
""")
    bridge = bridge.replace('    fun install(module:MainHook) {', """    fun installFeedLifecycle(module:MainHook,classLoader:ClassLoader,pkg:String) {
        fun ham(clazz:Class<*>,name:String,id:String,callback:(io.github.libxposed.api.XposedInterface.Chain)->Any?) {
            clazz.declaredMethods.filter {it.name==name}.forEach {method->module.hook(method).intercept(io.github.libxposed.api.XposedInterface.Hooker {chain->callback(chain)})}
        }
__PRODUCTION_NATIVE_LIFECYCLE__
    }
    fun install(module:MainHook) {
        val classLoader=module.javaClass.classLoader
__PRODUCTION_NATIVE_HEIGHT__
""")
    bridge = bridge.replace('    fun requestUiRefresh() {}', '    fun requestUiRefresh() {uiRefreshes++}')
    bridge = bridge.replace('    fun bottomTabsHidden()=BottomTabPolicy.hideWhole(gMasterOn,gBottomTabsOn,gRestoreControlsOnPause,gVideoPaused)', '')
    files['Hooks.kt'] = bridge
    files['BottomHeight.kt'] = """package com.dragon.read.component
import io.github.libxposed.api.Registry
class NsCommonDependImpl {
    fun getMainBottomHeight():Int=Registry.call(this,"getMainBottomHeight",emptyArray(),original={148}) as Int
}
"""
    files['FeedHeight.kt'] = """package com.dragon.read.component.biz.impl.bookmall
class zc(private val height:com.dragon.read.component.NsCommonDependImpl) {
    fun pb()=height.getMainBottomHeight()
    fun wb()=height.getMainBottomHeight()
    fun Bb()=height.getMainBottomHeight()
}
"""
    files['MainLifecycle.kt'] = """package com.dragon.read.pages.main
import io.github.libxposed.api.Registry
class MainFragmentActivity(frame:android.view.View):android.app.Activity(frame) {
    fun onResume() {Registry.call(this,"onResume",emptyArray(),original={Unit})}
    fun onWindowFocusChanged(focused:Boolean) {Registry.call(this,"onWindowFocusChanged",arrayOf(java.lang.Boolean.TYPE),focused,original={Unit})}
    fun B2() {Registry.call(this,"B2",emptyArray(),original={Unit})}
    fun N1() {Registry.call(this,"N1",emptyArray(),original={Unit})}
    fun f1() {Registry.call(this,"f1",emptyArray(),original={Unit})}
    fun j2() {Registry.call(this,"j2",emptyArray(),original={Unit})}
    fun onCreate() {Registry.call(this,"onCreate",emptyArray(),original={Unit})}
}
"""
    files['Enums.kt'] = '''package com.dragon.read.rpc.model
enum class BottomTabBarItemType { Home, Theatre, ShopMall, LuckyBenefit, MyProfile, Future, UnknownTabBar }
'''
    files['BottomTab.kt'] = '''package com.dragon.read.widget
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.libxposed.api.Registry
import com.dragon.read.rpc.model.BottomTabBarItemType
interface TabContract {
    fun getView():View
    fun a():BottomTabBarItemType
    fun f():TextView?
}
open class Tab(private val kind:BottomTabBarItemType, name:String, val root:View=View()):TabContract {
    private val label=TextView().apply { text=name }
    fun rename(name:String){label.text=name}
    var clicks=0
    override fun getView()=root
    override fun a()=kind
    override fun f()=label
}
class WelfareTab:Tab(BottomTabBarItemType.LuckyBenefit,"福利",android.view.ViewGroup()) {
    fun D()=TextView().apply { text="推广气泡" }
}
class ComposeTab(private val kind:BottomTabBarItemType, title:String):TabContract {
    val root=ViewGroup()
    val renderer=z08.a0(title)
    fun B()=renderer
    fun setText(title:String){renderer.title=title}
    override fun getView()=root
    override fun a()=kind
    override fun f():TextView?=null
}
class BottomTabScaleLayout:ViewGroup()
class BottomTabFrameLayout:ViewGroup() {
    fun setBottomTabBackground() {Registry.call(this,"setBottomTabBackground",emptyArray(),original={Unit})}
}
class BottomTabBarLayout:ViewGroup() {
    var compose=false
    fun getMainTabKmpUiEnabled()=compose
    val buttons=ArrayList<TabContract>()
    fun getTabButtonList():List<TabContract> = buttons
    fun addButton(tab:TabContract) {
        Registry.call(this,"addButton",arrayOf(TabContract::class.java),tab) {
            buttons.add(tab);add(tab.getView());
        }
    }
    fun selected(tab:TabContract, selected:Boolean, animated:Boolean) {
        Registry.call(this,"selected",arrayOf(TabContract::class.java,java.lang.Boolean.TYPE,java.lang.Boolean.TYPE),tab,selected,animated) { null }
    }
    fun onMeasure(width:Int,height:Int) {
        Registry.call(this,"onMeasure",arrayOf(Integer.TYPE,Integer.TYPE),width,height) { null }
    }
    fun replace(tabs:List<TabContract>) {
        removeAll();buttons.clear();tabs.forEach(::addButton)
    }
    fun rebuild(tabs:List<TabContract>) {
        removeAll();tabs.forEach(::addButton)
    }
}
'''
    files['ComposeRenderer.kt'] = """package z08
class a0(var title:String) {
    fun f()=com.dragon.read.kmp.mainbar.z0(title,false,true,"签到")
}
"""
    files['ComposeReadback.kt'] = """package com.dragon.read.kmp.mainbar
class z0(@JvmField val a:String,@JvmField val b:Boolean,@JvmField val c:Boolean,@JvmField val d:String)
"""
    files['Test.kt'] = '''package xyz.kejiyu.hongguo.hooks
import android.os.Handler
import android.view.View
import com.dragon.read.widget.*
import com.dragon.read.rpc.model.BottomTabBarItemType as Type
import xyz.kejiyu.hongguo.MainHook
private var count=0
private fun verify(result:Boolean,message:String){count++;check(result){message}}
fun main() {
    Hooks.install(MainHook())
    BottomTabControls.install(MainHook(),BottomTabBarLayout::class.java.classLoader)
    Hooks.gMasterOn=true
    Hooks.gBottomTabsIndividual=true
    val home=Tab(Type.Home,"首页")
    val theatre=Tab(Type.Theatre,"剧场")
    val mall=Tab(Type.ShopMall,"商城")
    val profile=Tab(Type.MyProfile,"我的")
    val bar=BottomTabBarLayout()
    bar.replace(listOf(home,theatre,mall,profile))
    BottomTabControls.apply(bar)
    verify(BottomTabControls.choices().map{it.title}==listOf("首页","剧场","商城","我的"),"actual four tabs without invented welfare")
    val welfare=WelfareTab()
    bar.replace(listOf(home,theatre,mall,welfare,profile))
    verify(BottomTabControls.choices().size==5,"welfare enabled dynamically")
    val welfareKey=BottomTabControls.choices().single{it.title=="福利"}.key
    verify(welfareKey=="type:LuckyBenefit","stable enum identity")
    Hooks.gHiddenBottomTabs=setOf(welfareKey)
    BottomTabControls.refresh()
    verify(welfare.root.visibility==View.GONE,"welfare wrapper hidden")
    verify(profile.root.visibility==View.VISIBLE,"profile not affected")
    verify(bar.childCount==5&&bar.getTabButtonList().size==5,"no native page or button deletion")
    welfare.root.visibility=View.VISIBLE
    verify(welfare.root.visibility==View.GONE,"native rebind cannot show blocked tab")
    welfare.root.alpha=0.6f
    verify(welfare.root.alpha==0.6f,"native alpha retained")
    Hooks.gVideoPaused=true
    Hooks.forceOnePauseRestoreView(welfare.root)
    BottomTabControls.refresh()
    verify(welfare.root.visibility==View.GONE,"pause never restores blocked tab")
    Hooks.transparent=true
    verify(!Hooks.applyOpacity(welfare.root,OpacityControl.BASIC),"opacity cannot reveal blocked tab")
    Hooks.gVideoPaused=false
    bar.replace(listOf(welfare,home,profile,mall,theatre))
    verify(welfare.root.visibility==View.GONE&&profile.root.visibility==View.VISIBLE,"reordering does not hide wrong index")
    welfare.rename("领福利")
    bar.onMeasure(500,50)
    verify(BottomTabControls.choices().first().key==welfareKey&&welfare.root.visibility==View.GONE,"rename keeps stable block")
    bar.replace(listOf(home,theatre,mall,profile))
    verify(BottomTabControls.choices().none{it.key==welfareKey},"removed welfare not listed")
    verify(welfare.root.visibility==View.VISIBLE&&welfare.root.alpha==0.6f,"removed item native state restored")
    verify(welfareKey in Hooks.gHiddenBottomTabs,"temporarily absent tab retains preference")
    bar.replace(listOf(home,welfare,theatre,mall,profile))
    verify(welfare.root.visibility==View.GONE,"returning welfare reapplies block")
    val newTab=Tab(Type.Future,"新入口")
    bar.addButton(newTab)
    verify(newTab.root.visibility==View.VISIBLE&&BottomTabControls.choices().size==6,"unknown newly supplied tab defaults unblocked")
    Hooks.gBottomTabsIndividual=false
    BottomTabControls.refresh()
    verify(welfare.root.visibility==View.VISIBLE,"disable individual restores latest native visibility")
    welfare.root.visibility=View.INVISIBLE
    Hooks.gBottomTabsIndividual=true
    BottomTabControls.refresh()
    verify(welfare.root.visibility==View.GONE,"host invisible still blocked")
    Hooks.gMasterOn=false
    BottomTabControls.refresh()
    verify(welfare.root.visibility==View.INVISIBLE,"master off preserves host invisible")
    welfare.root.visibility=View.GONE
    Hooks.gMasterOn=true
    BottomTabControls.refresh()
    Hooks.gHiddenBottomTabs=emptySet()
    BottomTabControls.refresh()
    verify(welfare.root.visibility==View.GONE,"unblock never forces native gone visible")
    welfare.root.visibility=View.VISIBLE
    verify(welfare.root.visibility==View.VISIBLE,"unblocked setter follows native")
    val reused=Tab(Type.MyProfile,"我的新入口",welfare.root)
    Hooks.gHiddenBottomTabs=setOf(welfareKey)
    bar.replace(listOf(home,reused,theatre,mall,profile))
    verify(reused.root.visibility==View.VISIBLE,"reused View loses old welfare identity")
    val duplicateA=Tab(Type.Future,"重复")
    val duplicateB=Tab(Type.Future,"重复")
    bar.replace(listOf(duplicateA,duplicateB))
    Hooks.gHiddenBottomTabs=setOf("type:Future","title:重复")
    BottomTabControls.refresh()
    verify(BottomTabControls.choices().isEmpty(),"ambiguous identities not guessed")
    verify(duplicateA.root.visibility==View.VISIBLE&&duplicateB.root.visibility==View.VISIBLE,"ambiguous candidates remain untouched")
    val discovery=BottomTabBarLayout()
    val menuHome=Tab(Type.Home,"首页");val menuWelfare=WelfareTab();val menuProfile=Tab(Type.MyProfile,"我的")
    discovery.replace(listOf(menuHome,menuWelfare,menuProfile))
    Hooks.gHiddenBottomTabs=setOf("type:LuckyBenefit");BottomTabControls.apply(discovery)
    bar.inCurrentWindow=false;BottomTabControls.refresh()
    val confirmed=BottomTabControls.choices()
    verify(confirmed.map{it.title}==listOf("首页","福利","我的"),"menu starts from confirmed native list")
    discovery.buttons.clear();BottomTabControls.apply(discovery)
    verify(BottomTabControls.choices()==confirmed,"list/view mismatch retains confirmed menu choices")
    verify(menuWelfare.root.visibility==View.GONE,"temporarily unavailable list does not reveal known blocked item")
    Hooks.gHiddenBottomTabs=emptySet();BottomTabControls.refresh()
    verify(menuWelfare.root.visibility==View.VISIBLE,"uncheck still works for known attached item during rebind")
    Hooks.gHiddenBottomTabs=setOf("type:LuckyBenefit");BottomTabControls.refresh()
    verify(menuWelfare.root.visibility==View.GONE,"recheck still works during temporary list clearing")
    discovery.removeAll();BottomTabControls.apply(discovery)
    verify(BottomTabControls.choices()==confirmed,"native clear during rebuild must not erase menu")
    val emptySibling=BottomTabBarLayout();BottomTabControls.apply(emptySibling)
    verify(BottomTabControls.choices()==confirmed,"empty sibling cannot overwrite already discovered entries")
    discovery.inCurrentWindow=false;emptySibling.inCurrentWindow=false;BottomTabControls.refresh()
    verify(BottomTabControls.choices()==confirmed,"settings window uses last confirmed list without live root")
    discovery.inCurrentWindow=true
    discovery.replace(listOf(menuHome,menuWelfare,menuProfile));BottomTabControls.apply(discovery)
    verify(menuWelfare.root.visibility==View.GONE,"rebuilt root reapplies existing selected block")
    val bubble=View();discovery.add(bubble);BottomTabControls.apply(discovery)
    verify(BottomTabControls.choices()==confirmed,"temporary decorative child does not empty menu")
    discovery.children.remove(bubble);bubble.parent=null
    val emptyLabel=Tab(Type.Future,"")
    discovery.replace(listOf(menuHome,emptyLabel,menuProfile));BottomTabControls.apply(discovery)
    verify(BottomTabControls.choices()==confirmed,"labels not bound yet retain confirmed menu")
    emptyLabel.rename("新入口");BottomTabControls.apply(discovery)
    verify(BottomTabControls.choices().map{it.title}==listOf("首页","新入口","我的"),"completed replacement updates menu and removes absent welfare")
    verify("type:LuckyBenefit" in Hooks.gHiddenBottomTabs,"discovery refresh never clears stored blocks")
    emptySibling.inCurrentWindow=true
    verify(BottomTabControls.choices().map{it.title}==listOf("首页","新入口","我的"),"empty native sibling cannot erase newer valid list")
    discovery.inCurrentWindow=false;emptySibling.inCurrentWindow=false;bar.inCurrentWindow=true
    BottomTabControls.refresh();BottomTabControls.apply(bar)
    verify(BottomTabControls.choices().isEmpty(),"confirmed ambiguous identities remain empty instead of using stale menu")
    Handler.drain()
    val fallback=BottomTabPolicy.discover(listOf("甲","乙"),listOf(null,null))
    verify(fallback.map{it?.key}==listOf("title:甲","title:乙"),"unique title fallback")
    verify(BottomTabPolicy.discover(listOf("福利","福利"),listOf(null,null)).all{java.util.Objects.isNull(it)},"duplicate unknown label not guessed")
    val encoded=BottomTabPolicy.encode(setOf(welfareKey,"title:领,福利","title:我的\\n入口"))
    verify(BottomTabPolicy.decode(encoded)==setOf(welfareKey,"title:领,福利","title:我的\\n入口"),"preference escaping roundtrip")
    bar.replace(listOf(home,welfare,profile))
    Hooks.gHiddenBottomTabs=setOf(welfareKey)
    welfare.root.visibility=View.VISIBLE
    BottomTabControls.refresh()
    repeat(30){welfare.root.visibility=View.VISIBLE}
    verify(Handler.tasks.size<=1,"native events coalesced")
    Handler.drain()
    verify(welfare.root.visibility==View.GONE&&Handler.tasks.isEmpty(),"no permanent polling")
    bar.inCurrentWindow=false
    BottomTabControls.refresh()
    verify(welfare.root.visibility==View.VISIBLE&&bar.listeners.isEmpty()&&bar.attachListeners.isEmpty(),"window exit restores item and clears listeners")
    bar.inCurrentWindow=true
    BottomTabControls.apply(bar)
    val listeners=bar.attachListeners.toList()
    bar.isAttachedToWindow=false
    listeners.forEach{it.onViewDetachedFromWindow(bar)}
    verify(welfare.root.visibility==View.VISIBLE&&bar.listeners.isEmpty()&&bar.attachListeners.isEmpty(),"detach cleanup")
    for(master in listOf(false,true))for(whole in listOf(false,true))for(restore in listOf(false,true))for(paused in listOf(false,true)) {
        verify(BottomTabPolicy.hideWhole(master,whole,restore,paused)==(master&&whole&&!(restore&&paused)),"whole/master/pause truth table")
    }
    val frame=BottomTabFrameLayout()
    Hooks.gMasterOn=true
    Hooks.gBottomTabsOn=true
    Hooks.gVideoPaused=false
    Hooks.rememberViewState(frame)
    Hooks.internalViewMutation { frame.visibility=View.GONE }
    frame.visibility=View.INVISIBLE
    verify(Hooks.gSavedViewStates[frame]?.visibility==View.INVISIBLE,"whole bar captures native visibility while controlled")
    frame.alpha=0.4f
    verify(Hooks.gSavedViewStates[frame]?.alpha==0.4f,"whole bar captures native alpha while controlled")
    Hooks.restoreView(frame)
    verify(frame.visibility==View.INVISIBLE,"generic restore cannot force hidden bar visible")
    Hooks.gVideoPaused=true
    Hooks.forceOnePauseRestoreView(frame)
    verify(frame.visibility==View.INVISIBLE&&frame.alpha==0.4f,"pause follows latest native whole-bar state")
    Hooks.gVideoPaused=false
    Hooks.internalViewMutation { frame.visibility=View.GONE }
    Hooks.gBottomTabsOn=false
    Hooks.restoreView(frame)
    verify(frame.visibility==View.INVISIBLE&&frame.alpha==0.4f,"disable whole hide restores latest native state")
    Hooks.gControlOn=true
    Hooks.gHomeTabsOn=false
    Hooks.transparent=false
    Hooks.gBottomTabsOn=false
    Hooks.gBottomTabsIndividual=true
    Hooks.gHiddenBottomTabs=setOf("type:Theatre","type:ShopMall","type:LuckyBenefit")
    val shell=BottomTabFrameLayout()
    val scale=BottomTabScaleLayout()
    val returnedBar=BottomTabBarLayout()
    scale.add(returnedBar);shell.add(scale)
    val keptHome=Tab(Type.Home,"首页");val blockedTheatre=Tab(Type.Theatre,"剧场")
    val keptProfile=Tab(Type.MyProfile,"我的")
    returnedBar.replace(listOf(keptHome,blockedTheatre,keptProfile))
    val activity=com.dragon.read.pages.main.MainFragmentActivity(shell)
    Hooks.gCurrentActivity=activity
    val module=MainHook()
    for(pkg in listOf(TargetNames.CN_PACKAGE,TargetNames.OVERSEA_PACKAGE)) {
        Hooks.gPkg=pkg
        io.github.libxposed.api.Registry.hooks.keys.filter {it.declaringClass==activity.javaClass}.forEach {
            io.github.libxposed.api.Registry.hooks.remove(it)
        }
        Hooks.installFeedLifecycle(module,activity.javaClass.classLoader,pkg)
        Hooks.scanTreeBottomTabs(shell)
        for(route in listOf("消息","设置","会员","其他页面")) {
            shell.inCurrentWindow=false
            returnedBar.inCurrentWindow=false
            BottomTabControls.refresh()
            shell.inCurrentWindow=true
            returnedBar.inCurrentWindow=true
            if(pkg==TargetNames.CN_PACKAGE) {
                activity.onResume();activity.onWindowFocusChanged(true)
            } else {
                activity.B2();activity.N1();activity.f1();activity.j2()
            }
            shell.setBottomTabBackground()
            Handler.drain()
            Hooks.scanTreeQuick(shell)
            Hooks.enforceNativeMainBottomHidden(activity)
            verify(shell.visibility==View.VISIBLE,"$pkg return from $route keeps parent frame visible")
            verify(scale.visibility==View.VISIBLE&&returnedBar.visibility==View.VISIBLE,"nested native bar containers not collapsed")
            verify(keptHome.root.visibility==View.VISIBLE&&keptProfile.root.visibility==View.VISIBLE,"unblocked home/profile remain visible after return")
            verify(blockedTheatre.root.visibility==View.GONE,"blocked tab never restored by return")
        }
    }
    Hooks.gPkg=TargetNames.CN_PACKAGE
    Hooks.installFeedLifecycle(module,activity.javaClass.classLoader,Hooks.gPkg)
    val height=com.dragon.read.component.NsCommonDependImpl()
    verify(height.getMainBottomHeight()==148,"base controls hide cannot zero native tab height")
    verify(!Hooks.applyOpacity(shell,OpacityControl.BASIC),"base opacity never takes over independent parent")
    val originalAlpha=shell.alpha
    Hooks.transparent=true
    verify(!Hooks.applyOpacity(shell,OpacityControl.BASIC)&&shell.alpha==originalAlpha,"transparent base mode cannot change parent opacity")
    Hooks.transparent=false
    val mask=View().apply {nativeBottomMask=true}
    Hooks.collapseNativeVideoFeedBottomMask(mask)
    verify(mask.visibility==View.VISIBLE,"base mode cannot collapse independent mask")
    Hooks.gBottomTabsOn=true
    Hooks.collapseNativeVideoFeedBottomMask(mask)
    verify(mask.visibility==View.GONE,"whole-bar switch owns mask hide")
    Hooks.gBottomTabsOn=false
    Hooks.collapseNativeVideoFeedBottomMask(mask)
    verify(mask.visibility==View.VISIBLE,"whole-bar off restores only module-owned mask")
    for ((pkg,version,entry) in listOf(Triple(TargetNames.CN_PACKAGE,75164L,"i_q"),Triple(TargetNames.CN_PACKAGE,75232L,"i_q"),Triple(TargetNames.OVERSEA_PACKAGE,74332L,"short_series_player_mask"))) {
        Hooks.gPkg=pkg;Hooks.gTargetVersionCode=version
        val layer=android.widget.FrameLayout()
        val gradient=android.view.ViewGroup().apply {this.entry=entry;background=android.graphics.drawable.GradientDrawable()}
        val other=View();layer.add(gradient);layer.add(other);Hooks.maskHolder=layer
        Hooks.gControlOn=true;Hooks.gVideoPaused=false;Hooks.gBottomTabsOn=false;Hooks.transparent=false
        val page=android.widget.FrameLayout().apply {add(layer)}
        Hooks.gUiVideoRoots[page]=true
        val sibling=android.widget.FrameLayout().apply {add(View())}
        page.add(sibling)
        Hooks.applyUiSubtree(sibling)
        verify(gradient.visibility==View.VISIBLE,"$pkg sibling refresh must not change another subtree")
        gradient.inCurrentWindow=false
        Hooks.syncShortVideoMask(layer)
        verify(gradient.visibility==View.VISIBLE,"$pkg early bind outside window cannot hide a mask")
        gradient.inCurrentWindow=true
        Hooks.applyUiSubtree(android.widget.FrameLayout())
        verify(gradient.visibility==View.VISIBLE,"$pkg unrelated subtree cannot change video mask")
        Hooks.applyUiSubtree(page)
        verify(gradient.visibility==View.INVISIBLE,"$pkg first attached draw hides gradient without a pause")
        Hooks.applyUiSubtree(page)
        verify(Hooks.gForcedShortMaskVisibility[gradient]==View.VISIBLE,"$pkg repeat draw preserves native state")
        Hooks.gVideoPaused=true;Hooks.applyUiSubtree(page)
        verify(gradient.visibility==View.VISIBLE,"$pkg pause still restores the mask")
        Hooks.gVideoPaused=false;Hooks.gRestoreControlsOnPause=false
        val group=android.widget.FrameLayout()
        page.removeAll();page.add(group);group.add(layer)
        layer.isAttachedToWindow=false
        Hooks.applyUiSubtree(layer)
        verify(gradient.visibility==View.VISIBLE,"$pkg detached wrapper is not a drawable page")
        layer.isAttachedToWindow=true
        Hooks.applyUiSubtree(layer)
        verify(gradient.visibility==View.INVISIBLE,"$pkg late wrapper hides already-inflated gradient")
        Hooks.syncShortVideoMask(layer,restoreOnly=true)
        Hooks.applyUiSubtree(group)
        verify(gradient.visibility==View.INVISIBLE,"$pkg merged ancestor draw includes mask subtree")
        Hooks.syncShortVideoMask(layer,restoreOnly=true)
        val next=android.widget.FrameLayout()
        val nextMask=android.view.ViewGroup().apply {this.entry=entry;background=android.graphics.drawable.GradientDrawable()}
        next.add(nextMask);group.add(next);Hooks.maskHolder=next
        Hooks.applyUiSubtree(layer)
        verify(nextMask.visibility==View.VISIBLE,"$pkg late callback from previous episode ignored")
        Hooks.applyUiSubtree(next)
        verify(nextMask.visibility==View.INVISIBLE&&gradient.visibility==View.VISIBLE,"$pkg new episode hides its own mask without pause")
        Hooks.syncShortVideoMask(next,restoreOnly=true);Hooks.maskHolder=layer
        gradient.background=null
        Hooks.applyUiSubtree(page)
        verify(gradient.visibility==View.VISIBLE,"$pkg wait for actual gradient background")
        gradient.background=android.graphics.drawable.GradientDrawable()
        Hooks.applyUiSubtree(gradient)
        verify(gradient.visibility==View.INVISIBLE,"$pkg delayed mask child handled with pause restore disabled")
        Hooks.gRestoreControlsOnPause=true
        Hooks.syncShortVideoMasks()
        verify(gradient.visibility==View.INVISIBLE,"$pkg remove gradient ending above reclaimed bottom strip")
        verify(layer.visibility==View.VISIBLE&&other.visibility==View.VISIBLE,"preserve native wrapper and other controls")
        Hooks.gVideoPaused=true;Hooks.syncShortVideoMasks()
        verify(gradient.visibility==View.VISIBLE,"pause restores native gradient")
        Hooks.gVideoPaused=false;Hooks.transparent=true;Hooks.syncShortVideoMasks()
        verify(gradient.visibility==View.VISIBLE,"transparent controls retain readability")
        Hooks.transparent=false;Hooks.gControlOn=false;Hooks.gPlayerOn=true;Hooks.syncShortVideoMasks()
        verify(gradient.visibility==View.INVISIBLE,"catalog-only fullscreen hides gradient")
        Hooks.gPlayerOn=false;Hooks.syncShortVideoMasks()
        verify(gradient.visibility==View.VISIBLE,"switch off restores gradient")
        Hooks.gBottomTabsOn=true;Hooks.inHome=true;Hooks.syncShortVideoMasks()
        verify(gradient.visibility==View.INVISIBLE,"home bottom tab removal clears short gradient")
        Hooks.gBottomTabsOn=false;Hooks.inHome=false;Hooks.syncShortVideoMasks()
        gradient.visibility=View.GONE;Hooks.gControlOn=true;Hooks.syncShortVideoMasks();Hooks.gControlOn=false;Hooks.syncShortVideoMasks()
        verify(gradient.visibility==View.GONE,"never reveal a natively hidden mask")
        gradient.visibility=View.VISIBLE;gradient.entry="other";Hooks.gControlOn=true;Hooks.syncShortVideoMasks()
        verify(gradient.visibility==View.VISIBLE,"unrelated backgrounds stay visible")
        gradient.entry=entry;gradient.inCurrentWindow=false;Hooks.syncShortVideoMasks()
        verify(gradient.visibility==View.VISIBLE,"ignore other windows")
        gradient.inCurrentWindow=true;Hooks.syncShortVideoMasks();Hooks.gMasterOn=false;Hooks.syncShortVideoMasks()
        verify(gradient.visibility==View.VISIBLE&&Hooks.gForcedShortMaskVisibility.isEmpty(),"master off releases all hidden masks")
        Hooks.gMasterOn=true;Hooks.gTargetVersionCode=-1;Hooks.syncShortVideoMasks()
        verify(gradient.visibility==View.VISIBLE,"ignore unverified host versions")
        Hooks.gTargetVersionCode=version;gradient.add(View());Hooks.syncShortVideoMasks()
        verify(gradient.visibility==View.VISIBLE,"never hide a layer with content")
        Hooks.maskHolder=null
    }
    Hooks.gPkg=TargetNames.CN_PACKAGE;Hooks.gTargetVersionCode=75232L
    Hooks.blindView(shell)
    verify(shell.visibility==View.VISIBLE,"generic blind cannot take over independent bottom frame")
    for(master in listOf(false,true)) for(whole in listOf(false,true))
        for(pause in listOf(false,true)) for(restore in listOf(false,true)) {
            Hooks.gMasterOn=master;Hooks.gBottomTabsOn=whole
            Hooks.gVideoPaused=pause;Hooks.gRestoreControlsOnPause=restore
            Hooks.enforceNativeMainBottomHidden(activity)
            val expected=master&&whole&&!(pause&&restore)
            verify((shell.visibility==View.GONE)==expected,"whole bar only follows its own switches $master/$whole/$pause/$restore")
            verify(height.getMainBottomHeight()==if(expected)0 else 148,"native height matches independent whole-bar switch")
        }
    Hooks.gVideoPaused=false
    val feedHeight=com.dragon.read.component.biz.impl.bookmall.zc(height)
    Hooks.gTargetVersionCode=75164L
    verify(feedHeight.pb()==148,"75164 feed must read the real tab height before adding the gap")
    verify(height.getMainBottomHeight()==0,"75164 non-feed callers retain whole-bar collapse")
    Hooks.gTargetVersionCode=75232L
    verify(feedHeight.wb()==148,"75232 feed must read the real tab height before adding the gap")
    verify(feedHeight.pb()==148,"previous 75232 compatibility entry stays available")
    verify(feedHeight.Bb()==148,"old feed path still receives the host height")
    verify(height.getMainBottomHeight()==0,"non-feed callers retain whole-bar collapse")
    val thin=View()
    Hooks.gUiProgressTargets[thin]=true
    Hooks.rememberViewState(thin)
    Hooks.transparent=true
    Hooks.gProgressOff=true
    thin.visibility=View.GONE
    verify(thin.visibility==View.GONE,"host drag immediately hides the thin bar")
    verify(Hooks.preserveHostVisibility(OpacityControl.PROGRESS,thin),"opacity must not force the thin bar visible during drag")
    Hooks.applyOpacity(thin,OpacityControl.PROGRESS)
    verify(thin.visibility==View.GONE,"refresh must not resurrect a dragging page's thin bar")
    thin.visibility=View.VISIBLE
    verify(thin.visibility==View.VISIBLE,"drag end restores the native thin track")
    Hooks.gUiProgressTargets.clear()
    Hooks.gProgressOff=false
    Hooks.gSavedViewStates.remove(thin)
    Hooks.transparent=false
    Hooks.gMasterOn=true;Hooks.gBottomTabsOn=false;Hooks.gVideoPaused=false;Hooks.gRestoreControlsOnPause=true
    Hooks.enforceNativeMainBottomHidden(activity)
    shell.visibility=View.INVISIBLE
    activity.onResume();activity.onWindowFocusChanged(true);Handler.drain()
    verify(shell.visibility==View.INVISIBLE,"return never forces originally native invisible parent visible")
    shell.visibility=View.VISIBLE
    Hooks.gSavedViewStates[shell]=SavedViewState(View.VISIBLE,0.7f)
    Hooks.gUiHiddenTargets[shell]=View.GONE
    Hooks.internalViewMutation {shell.visibility=View.GONE;shell.alpha=0.1f}
    activity.onResume();Handler.drain()
    verify(shell.visibility==View.VISIBLE&&shell.alpha==0.7f,"old base-owned hidden state restored on lifecycle return")
    verify(!Hooks.gSavedViewStates.containsKey(shell)&&!Hooks.gUiHiddenTargets.containsKey(shell),"stale parent hide bookkeeping removed")
    Hooks.gBottomTabsOn=true
    activity.onResume();Handler.drain()
    verify(shell.visibility==View.GONE,"explicit whole-bar hide still works")
    Hooks.gBottomTabsOn=false
    activity.onResume();Handler.drain()
    verify(shell.visibility==View.VISIBLE,"whole-bar off restores only module-owned parent")
    Hooks.gCurrentActivity=android.app.Activity(View())
    shell.visibility=View.INVISIBLE
    Hooks.enforceNativeMainBottomHidden(activity)
    verify(shell.visibility==View.INVISIBLE,"old activity delayed lifecycle work cannot target new window")
    for(pkg in listOf(TargetNames.CN_PACKAGE,TargetNames.OVERSEA_PACKAGE)) {
        Hooks.gPkg=pkg
        Hooks.gCurrentActivity=activity
        Hooks.gMasterOn=true
        Hooks.gBottomTabsOn=true
        Hooks.gRestoreControlsOnPause=true
        Hooks.gVideoPaused=false
        Hooks.visibleVideo=true
        shell.inCurrentWindow=true
        Hooks.gSavedViewStates.clear()
        Hooks.gPauseForcedStates.clear()
        Hooks.internalViewMutation {shell.visibility=View.VISIBLE;shell.alpha=0.7f}
        Hooks.collapseNativeMainBottomFrame(shell)
        verify(shell.visibility==View.GONE,"$pkg playing home feed hides whole bar")
        Hooks.gVideoPaused=true
        Hooks.forceOnePauseRestoreView(shell)
        verify(shell.visibility==View.VISIBLE,"$pkg paused feed temporarily restores whole bar")
        Hooks.gCurrentActivity=android.app.Activity(View())
        shell.inCurrentWindow=false
        Hooks.gVideoPaused=false
        Hooks.restorePauseForcedViewsForTest()
        verify(shell.visibility==View.VISIBLE&&shell.alpha==0.7f,"$pkg standalone playback never re-hides background main bar")
        Hooks.collapseNativeMainBottomFrame(shell)
        Hooks.scanTreeBottomTabs(shell)
        shell.setBottomTabBackground()
        verify(shell.visibility==View.VISIBLE,"$pkg background scan and native background callback leave bar alone")
        Hooks.gCurrentActivity=activity
        shell.inCurrentWindow=true
        Hooks.visibleVideo=false
        verify(!Hooks.bottomTabsHidden(),"$pkg returning to history ignores stale playing state")
        Hooks.enforceNativeMainBottomHidden(activity)
        verify(shell.visibility==View.VISIBLE,"$pkg returning history keeps whole bar")
        verify(blockedTheatre.root.visibility==View.GONE&&keptHome.root.visibility==View.VISIBLE&&keptProfile.root.visibility==View.VISIBLE,"$pkg return preserves individual blocks")
        Hooks.visibleVideo=true
        Hooks.collapseNativeMainBottomFrame(shell)
        verify(shell.visibility==View.GONE,"$pkg active home feed still hides whole bar")
        Hooks.gVideoPaused=true
        Hooks.forceOnePauseRestoreView(shell)
        Hooks.visibleVideo=false
        Hooks.gVideoPaused=false
        Hooks.restorePauseForcedViewsForTest()
        verify(shell.visibility==View.VISIBLE,"$pkg direct switch to mine restores native instead of hidden pause snapshot")
        Hooks.enforceNativeMainBottomHidden(activity)
        verify(shell.visibility==View.VISIBLE,"$pkg lifecycle after history return stays visible")
        Hooks.visibleVideo=true
        val refreshes=Hooks.uiRefreshes
        returnedBar.selected(keptHome,true,false)
        verify(Hooks.uiRefreshes>refreshes,"$pkg native tab switch requests event-driven reconciliation")
        returnedBar.onMeasure(500,50)
        verify(Hooks.uiRefreshes==refreshes+1,"$pkg measuring bar does not schedule recurring refresh")
        Hooks.collapseNativeMainBottomFrame(shell)
        verify(shell.visibility==View.GONE,"$pkg back to feed reapplies whole hide")
        Hooks.visibleVideo=false
        Hooks.collapseNativeMainBottomFrame(shell)
        verify(shell.visibility==View.VISIBLE,"$pkg mine restores module-owned parent")
        Hooks.gSavedViewStates.clear()
        Hooks.gPauseForcedStates.clear()
        Hooks.internalViewMutation {shell.visibility=View.INVISIBLE}
        Hooks.enforceNativeMainBottomHidden(activity)
        verify(shell.visibility==View.INVISIBLE,"$pkg unowned native invisible bar is never forced visible")
        val unrelated=View()
        Hooks.gPauseForcedStates[unrelated]=PauseForcedState(View.GONE,0.2f,0f,0f,View.VISIBLE,1f)
        Hooks.restorePauseForcedViewsForTest()
        verify(unrelated.visibility==View.GONE&&unrelated.alpha==0.2f,"$pkg non-navigation pause restore keeps existing semantics")
    }
    Hooks.gMasterOn=true;Hooks.gBottomTabsOn=true;Hooks.gRestoreControlsOnPause=true
    Hooks.gBottomTabsIndividual=true;Hooks.gHiddenBottomTabs=setOf("type:Theatre")
    Hooks.gCurrentActivity=activity;Hooks.visibleVideo=true;shell.inCurrentWindow=true
    Hooks.gVideoPaused=false;Hooks.internalViewMutation {shell.visibility=View.VISIBLE}
    Hooks.scanTreeBottomTabs(shell);Hooks.gVideoPaused=true
    Hooks.forceOnePauseRestoreView(shell);BottomTabControls.refresh()
    fun verifyPauseSelection(reason:String) {
        verify(shell.visibility==View.VISIBLE,"pause restores bottom parent: $reason")
        verify(keptHome.root.visibility==View.VISIBLE&&keptProfile.root.visibility==View.VISIBLE,"unchecked home/profile visible: $reason")
        verify(blockedTheatre.root.visibility==View.GONE,"checked theatre stays gone: $reason")
    }
    verifyPauseSelection("play to pause")
    blockedTheatre.root.visibility=View.VISIBLE;Handler.drain();verifyPauseSelection("native blocked setter")
    for(view in listOf(shell,keptHome.root,blockedTheatre.root,keptProfile.root)) Hooks.forceOnePauseRestoreView(view)
    verifyPauseSelection("generic pause restoration")
    Hooks.gVideoPaused=false;Hooks.restorePauseForcedViewsForTest();Hooks.enforceNativeMainBottomHidden(activity)
    verify(shell.visibility==View.GONE&&blockedTheatre.root.visibility==View.GONE,"resume re-hides parent without unblocking selected item")
    Hooks.gVideoPaused=true;Hooks.forceOnePauseRestoreView(shell);verifyPauseSelection("pause again")
    Hooks.gHiddenBottomTabs=emptySet();BottomTabControls.refresh()
    verify(blockedTheatre.root.visibility==View.VISIBLE,"unchecking during pause restores bottom item")
    Hooks.gHiddenBottomTabs=setOf("type:Theatre");BottomTabControls.refresh()
    Hooks.gBottomTabsOn=false;Hooks.enforceNativeMainBottomHidden(activity);verifyPauseSelection("whole hide off")
    Hooks.gBottomTabsIndividual=false;BottomTabControls.refresh()
    verify(blockedTheatre.root.visibility==View.VISIBLE,"individual mode off restores item during pause")
    Hooks.gBottomTabsIndividual=true;BottomTabControls.refresh();verifyPauseSelection("individual mode on")
    Hooks.gMasterOn=false;BottomTabControls.refresh();Hooks.enforceNativeMainBottomHidden(activity)
    verify(shell.visibility==View.VISIBLE&&blockedTheatre.root.visibility==View.VISIBLE,"master off restores parent and selected item")
    bar.inCurrentWindow=false;returnedBar.inCurrentWindow=false
    BottomTabControls.refresh()
    for(pkg in listOf(TargetNames.CN_PACKAGE,TargetNames.OVERSEA_PACKAGE)) {
        Hooks.gPkg=pkg;Hooks.gMasterOn=true;Hooks.gBottomTabsOn=false
        Hooks.gBottomTabsIndividual=true;Hooks.gRestoreControlsOnPause=true;Hooks.gVideoPaused=false
        val blockedKeys=setOf("type:Theatre","type:ShopMall","type:LuckyBenefit")
        Hooks.gHiddenBottomTabs=blockedKeys
        val retained=BottomTabBarLayout()
        fun generation():List<Tab> = listOf(Tab(Type.Home,"首页"),Tab(Type.Theatre,"剧场"),
            Tab(Type.ShopMall,"商城"),WelfareTab(),Tab(Type.MyProfile,"我的"))
        var previous=generation()
        retained.replace(previous);BottomTabControls.apply(retained)
        verify(previous.slice(1..3).all {it.root.visibility==View.GONE},"$pkg initial generation blocks three entries")
        for(round in 1..3) {
            val current=generation()
            retained.rebuild(current)
            verify(retained.buttons.size==(round+1)*5&&retained.childCount==5,"$pkg rebuild retains historical list $round")
            verify(current.slice(1..3).all {it.root.visibility==View.GONE},"$pkg newly attached entries immediately blocked $round")
            retained.onMeasure(500,50);Handler.drain()
            verify(current.slice(1..3).all {it.root.visibility==View.GONE},"$pkg measure and queued refresh keep blocks $round")
            verify(current.first().root.visibility==View.VISIBLE&&current.last().root.visibility==View.VISIBLE,"$pkg home/profile remain visible $round")
            verify(previous.all {it.root.visibility==View.VISIBLE&&!BottomTabControls.contains(it.root)},"$pkg detached generation released $round")
            verify(BottomTabControls.choices().map {it.title}==listOf("首页","剧场","商城","福利","我的"),"$pkg menu contains only current generation $round")
            Hooks.gVideoPaused=true
            current.forEach {Hooks.forceOnePauseRestoreView(it.root)}
            BottomTabControls.refresh()
            verify(current.slice(1..3).all {it.root.visibility==View.GONE},"$pkg pause cannot reveal rebuilt blocked entries $round")
            current.slice(1..3).forEach {it.root.visibility=View.VISIBLE}
            Handler.drain()
            verify(current.slice(1..3).all {it.root.visibility==View.GONE},"$pkg native setter cannot reveal rebuilt entries $round")
            Hooks.gVideoPaused=false
            verify(Hooks.gHiddenBottomTabs==blockedKeys,"$pkg rebuild preserves stored selection $round")
            previous=current
        }
        val active=previous
        val obsolete=Tab(Type.Future,"")
        obsolete.root.parent=BottomTabBarLayout();retained.buttons.add(0,obsolete)
        BottomTabControls.apply(retained)
        verify(active.slice(1..3).all {it.root.visibility==View.GONE},"$pkg detached unbound historical entry ignored")
        retained.buttons.add(active[1]);BottomTabControls.apply(retained)
        verify(BottomTabControls.contains(active[1].root)&&active[1].root.visibility==View.GONE,"$pkg repeated same button object deduplicated")
        verify(BottomTabControls.choices().size==5,"$pkg repeated reference does not duplicate menu")
        val decor=View();retained.add(decor);BottomTabControls.apply(retained)
        verify(!BottomTabControls.contains(decor)&&decor.visibility==View.VISIBLE,"$pkg decorative child is not a tab")
        retained.children.remove(decor);decor.parent=null
        retained.children.reverse();retained.onMeasure(500,50)
        verify(BottomTabControls.choices().map {it.title}==listOf("我的","福利","商城","剧场","首页"),"$pkg discovery follows actual child order")
        val conflict=Tab(Type.Future,"歧义入口",active[1].root)
        retained.buttons.add(conflict);BottomTabControls.apply(retained)
        verify(active[1].root.visibility==View.GONE&&BottomTabControls.choices().none {it.title=="歧义入口"},"$pkg distinct owners of same View not guessed")
        retained.buttons.remove(conflict)
        active[2].root.alpha=0.42f
        Hooks.gBottomTabsIndividual=false;BottomTabControls.refresh()
        verify(active.all {it.root.visibility==View.VISIBLE}&&active[2].root.alpha==0.42f,"$pkg disabling individual restores latest native values")
        active[2].root.visibility=View.INVISIBLE
        Hooks.gBottomTabsIndividual=true;BottomTabControls.refresh()
        verify(active.slice(1..3).all {it.root.visibility==View.GONE},"$pkg individual re-enable hides current entries")
        Hooks.gMasterOn=false;BottomTabControls.refresh()
        verify(active[2].root.visibility==View.INVISIBLE&&active[2].root.alpha==0.42f,"$pkg master off preserves native invisible and alpha")
        Hooks.gMasterOn=true;Hooks.gHiddenBottomTabs=blockedKeys-"type:ShopMall"
        BottomTabControls.refresh()
        verify(active[2].root.visibility==View.INVISIBLE&&active[1].root.visibility==View.GONE,"$pkg unchecking does not force native hidden entry visible")
        active[2].root.visibility=View.VISIBLE
        Hooks.gHiddenBottomTabs=blockedKeys;BottomTabControls.refresh()
        val reduced=listOf(active[4],active[0])
        retained.rebuild(reduced);retained.onMeasure(500,50);Handler.drain()
        verify(BottomTabControls.choices().map {it.title}==listOf("我的","首页"),"$pkg removed tabs absent from current menu")
        verify(active.slice(1..3).all {it.root.visibility==View.VISIBLE&&!BottomTabControls.contains(it.root)},"$pkg absent blocked entries released")
        verify(Hooks.gHiddenBottomTabs==blockedKeys,"$pkg temporarily absent entries keep saved keys")
        retained.rebuild(active);retained.onMeasure(500,50);Handler.drain()
        verify(active.slice(1..3).all {it.root.visibility==View.GONE},"$pkg returning entries blocked with retained duplicate references")
        retained.removeAll();BottomTabControls.apply(retained)
        verify(BottomTabControls.choices().size==5,"$pkg transient empty child tree retains confirmed menu")
        verify(active.all {it.root.visibility==View.VISIBLE&&!BottomTabControls.contains(it.root)},"$pkg transient empty tree releases detached ownership")
        retained.rebuild(active);retained.onMeasure(500,50);Handler.drain()
        verify(active.slice(1..3).all {it.root.visibility==View.GONE},"$pkg complete rebuild after empty tree reapplies blocks")
        retained.inCurrentWindow=false;BottomTabControls.refresh();Handler.drain()
        verify(active.all {it.root.visibility==View.VISIBLE}&&retained.listeners.isEmpty()&&retained.attachListeners.isEmpty(),"$pkg window exit releases rebuilt entries and listeners")
        verify(Handler.tasks.isEmpty(),"$pkg rebuild does not start polling")
    }
    Hooks.gPkg=TargetNames.CN_PACKAGE;Hooks.gTargetVersionCode=75232L
    Hooks.gMasterOn=true;Hooks.gBottomTabsIndividual=true
    Hooks.gHiddenBottomTabs=setOf("type:LuckyBenefit");Hooks.gBottomTabsOn=false
    Hooks.gRestoreControlsOnPause=true;Hooks.gVideoPaused=false
    val composeBar=BottomTabBarLayout().apply {compose=true}
    val composeHome=ComposeTab(Type.Home,"首页")
    val composeWelfare=ComposeTab(Type.LuckyBenefit,"福利")
    val composeProfile=ComposeTab(Type.MyProfile,"我的")
    val composeTabs=listOf(composeHome,composeWelfare,composeProfile)
    composeBar.replace(composeTabs);composeBar.onMeasure(500,50);Handler.drain()
    verify(BottomTabControls.choices().map {it.title}==listOf("首页","福利","我的"),"75164 KMP native readback discovers titles with null TextView")
    verify(composeWelfare.root.visibility==View.GONE&&composeHome.root.visibility==View.VISIBLE,"75164 KMP blocks wrapper without blocking home")
    verify(composeBar.childCount==3&&composeBar.buttons.size==3,"75164 KMP keeps native buttons and pages")
    composeWelfare.root.visibility=View.VISIBLE
    verify(composeWelfare.root.visibility==View.GONE,"75164 KMP native visibility cannot reveal blocked entry")
    Hooks.gVideoPaused=true;BottomTabControls.refresh()
    verify(composeWelfare.root.visibility==View.GONE&&composeProfile.root.visibility==View.VISIBLE,"75164 KMP pause preserves individual blocks")
    composeWelfare.setText("领福利");composeBar.onMeasure(500,50)
    verify(BottomTabControls.choices().single {it.key=="type:LuckyBenefit"}.title=="领福利","75164 KMP rename preserves enum identity")
    verify(BottomTabControls.choices().none {it.title=="签到"},"75164 KMP badge is not main title")
    composeBar.rebuild(listOf(composeProfile,composeWelfare,composeHome));composeBar.onMeasure(500,50);Handler.drain()
    verify(BottomTabControls.choices().map {it.title}==listOf("我的","领福利","首页")&&composeWelfare.root.visibility==View.GONE,"75164 KMP retained historical objects and reordered children")
    composeWelfare.setText("");composeBar.onMeasure(500,50)
    verify(BottomTabControls.choices().any {it.title=="领福利"}&&composeWelfare.root.visibility==View.GONE,"75164 KMP unbound title retains last confirmed menu and block")
    composeWelfare.setText("福利");composeBar.onMeasure(500,50)
    Hooks.gBottomTabsIndividual=false;BottomTabControls.refresh()
    verify(composeWelfare.root.visibility==View.VISIBLE,"75164 KMP disabling individual mode restores native wrapper")
    Hooks.gBottomTabsIndividual=true;BottomTabControls.refresh()
    composeProfile.root.visibility=View.INVISIBLE;composeProfile.root.alpha=0.35f
    Hooks.gMasterOn=false;BottomTabControls.refresh()
    verify(composeWelfare.root.visibility==View.VISIBLE&&composeProfile.root.visibility==View.INVISIBLE&&composeProfile.root.alpha==0.35f,"75164 KMP master off preserves native hidden values")
    Hooks.gMasterOn=true;Hooks.gHiddenBottomTabs=emptySet();BottomTabControls.refresh()
    verify(composeWelfare.root.visibility==View.VISIBLE,"75164 KMP unchecking restores entry")
    val composeFrame=BottomTabFrameLayout().apply {add(composeBar)}
    val composeActivity=com.dragon.read.pages.main.MainFragmentActivity(composeFrame)
    Hooks.gCurrentActivity=composeActivity;Hooks.visibleVideo=true;Hooks.inHome=true
    Hooks.gBottomTabsOn=true;Hooks.gVideoPaused=false
    Hooks.scanTreeBottomTabs(composeFrame)
    verify(composeFrame.visibility==View.GONE,"75164 KMP whole bar switch hides frame")
    Hooks.gVideoPaused=true;Hooks.scanTreeBottomTabs(composeFrame)
    verify(composeFrame.visibility==View.VISIBLE,"75164 KMP pause restores whole bar")
    Hooks.gVideoPaused=false;Hooks.gBottomTabsOn=false
    composeBar.inCurrentWindow=false;BottomTabControls.refresh();Handler.drain()
    verify(composeTabs.all {!BottomTabControls.contains(it.root)},"75164 KMP old window releases ownership")
    for ((pkg,version,enabled) in listOf(Triple(TargetNames.OVERSEA_PACKAGE,75232L,true),Triple(TargetNames.CN_PACKAGE,75118L,true),Triple(TargetNames.CN_PACKAGE,75232L,false))) {
        Hooks.gPkg=pkg;Hooks.gTargetVersionCode=version
        val rejected=BottomTabBarLayout().apply {compose=enabled}
        val tab=ComposeTab(Type.Future,"不应读取")
        rejected.replace(listOf(tab));rejected.onMeasure(500,50);Handler.drain()
        verify(!BottomTabControls.contains(tab.root)&&BottomTabControls.choices().none {it.title=="不应读取"},"KMP readback rejects unverified package/version/mode $pkg/$version/$enabled")
        rejected.inCurrentWindow=false;BottomTabControls.refresh();Handler.drain()
    }
    verify(Handler.tasks.isEmpty(),"75164 KMP does not start polling")
    Hooks.gPkg=TargetNames.CN_PACKAGE
    Hooks.gTargetVersionCode=63599L
    Hooks.gMasterOn=true
    Hooks.gBottomTabsOn=true
    Hooks.gRestoreControlsOnPause=true
    Hooks.visibleVideo=true
    Hooks.gCurrentActivity=activity
    Hooks.gSavedViewStates.clear()
    Hooks.gPauseForcedStates.clear()
    val legacyMask=View().apply {nativeBottomMask=true;inCurrentWindow=true}
    for(paused in listOf(false,true,false,true)) {
        Hooks.gVideoPaused=paused
        Hooks.scanTreeBottomTabs(legacyMask)
        val expected=if(paused) View.VISIBLE else View.GONE
        verify(legacyMask.visibility==expected,"63599 real bottom mask follows whole-bar hide and pause restore paused=$paused")
        Hooks.forceOnePauseRestoreView(legacyMask)
        verify(legacyMask.visibility==expected,"63599 pause restoration keeps bottom mask visible while paused paused=$paused")
    }
    Hooks.gRestoreControlsOnPause=false
    Hooks.gVideoPaused=true
    Hooks.scanTreeBottomTabs(legacyMask)
    verify(legacyMask.visibility==View.GONE,"63599 pause keeps bottom mask hidden when restore-on-pause is off")
    Hooks.gRestoreControlsOnPause=true
    Hooks.gVideoPaused=false
    Hooks.scanTreeBottomTabs(legacyMask)
    verify(legacyMask.visibility==View.GONE,"63599 resume hides bottom mask again")
    Hooks.gBottomTabsOn=false
    Hooks.scanTreeBottomTabs(legacyMask)
    verify(legacyMask.visibility==View.VISIBLE,"63599 turning whole-bar hide off restores native mask")
    Hooks.gBottomTabsOn=true
    Hooks.gMasterOn=false
    Hooks.scanTreeBottomTabs(legacyMask)
    verify(legacyMask.visibility==View.VISIBLE,"63599 master off leaves native mask visible")
    Hooks.gMasterOn=true
    Hooks.visibleVideo=false
    Hooks.inHome=false
    Hooks.gStartupGraceUntil=0L
    Hooks.gVideoPaused=false
    Hooks.gCurrentActivity=com.dragon.read.pages.main.MainFragmentActivity(shell)
    Hooks.scanTreeBottomTabs(legacyMask)
    verify(legacyMask.visibility==View.VISIBLE,"63599 non-video history page does not keep video bottom mask hidden")
    Hooks.gTargetVersionCode=75232L
    println("ALL $count PRODUCTION BOTTOM TAB DISCOVERY/VIEW/SETTER/PAUSE/IDENTITY/LIFECYCLE TESTS PASSED")
}
'''
    source = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    hooks = read_hooks(source)
    files['TextView.kt'] += '\nclass ImageView:android.view.View()\n'
    files['Hooks.kt'] = files['Hooks.kt'].replace('    fun isNativeConditionalView(view:View)=false', '''    val gUiProgressTargets=HashMap<View,Boolean>()
    enum class RightControlKind { AUTHOR, RELATED }
    val gKnownRightControlViews=HashMap<View,RightControlKind>()''').replace('import android.view.ViewGroup', 'import android.view.ViewGroup\nimport android.widget.ImageView')
    files['Hooks.kt'] = files['Hooks.kt'].replace('    var gTargetVersionCode=75232L', '    fun isCnLegacy63599()=gPkg==TargetNames.CN_PACKAGE&&gTargetVersionCode==63599L\n    var gTargetVersionCode=75232L')
    names = ['isCnHomeHeightRequest', 'rememberViewState', 'recordConditionalNativeVisibility', 'recordConditionalNativeAlpha',
             'applyOpacity', 'clearOpacity', 'applyOptionalHide', 'restoreView', 'forceOnePauseRestoreView',
             'initializeHomeChannelSelection', 'syncHomeChannelRoot', 'collapseNativeMainBottomFrame',
             'collapseNativeVideoFeedBottomMask', 'enforceNativeMainBottomHidden', 'scanTreeBottomTabs',
             'setModuleVisibility', 'blindView', 'scanTreeQuick', 'scanTreeAlwaysHide', 'bottomTabsHidden', 'restorePauseForcedViews', 'isDescendantOf', 'isVideoEventView', 'applyUiSubtree']
    production = '\n'.join(base.method(hooks, name) for name in names)
    production += hooks[hooks.index('    internal fun isNativeConditionalView('):hooks.index('    internal fun recordConditionalNativeVisibility(')]
    production += next(line for line in hooks.splitlines() if 'internal fun pauseRestoreActive()' in line) + '\n'
    production += hooks[hooks.index('    internal fun syncShortVideoMask('):hooks.index('    internal fun registerCnHomeFragment(')]
    start = hooks.index('    internal inline fun <T> internalViewMutation(')
    production += hooks[start:hooks.index('    internal fun rememberViewState(', start)]
    start = hooks.index('    internal fun preserveHostVisibility(')
    production += hooks[start:hooks.index('    internal fun applyOpacity(', start)]
    start = hooks.index('    try {\n        val visibility = View::class.java.getDeclaredMethod')
    setters = hooks[start:hooks.index('    try {\n        val method = ViewGroup::class.java.getDeclaredMethod', start)]
    rule = next(line.strip() for line in hooks.splitlines() if 'if (gKnownHomeTabViews.containsKey(view)) return' in line)
    lifecycle_start = hooks.index('    if (pkg == TargetNames.CN_PACKAGE || pkg == TargetNames.OVERSEA_PACKAGE) {',
        hooks.index('internal fun Hooks.installFeedHooks('))
    lifecycle_end = hooks.index('        try {\n            val maskClassName =', lifecycle_start)
    lifecycle = hooks[lifecycle_start:lifecycle_end] + '\n    }\n'
    height_start = hooks.index('    try {\n        val depend = Class.forName("com.dragon.read.component.NsCommonDependImpl"')
    height_end = hooks.index('\n}\n\ninternal fun Hooks.installDemoHooksInternal', height_start)
    height = hooks[height_start:height_end]
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'

    def jar(group, artifact, version):
        matches = list((cache / group / artifact / version).rglob('*.jar'))
        if len(matches) != 1:
            raise ValueError(f'Missing or ambiguous dependency: {group}:{artifact}:{version}')
        return str(matches[0])

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.1.0')
    compiler = ':'.join([
        jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.1.0'), stdlib,
        jar('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.1.0'),
        jar('org.jetbrains.kotlin', 'kotlin-daemon-embeddable', '2.1.0'),
        jar('org.jetbrains.intellij.deps', 'trove4j', '1.0.20200330'),
        jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.6.4'),
        jar('org.jetbrains', 'annotations', '13.0'),
    ])
    with tempfile.TemporaryDirectory(prefix='hongguo-bottom-tabs-regression-') as temp:
        work = Path(temp)
        for name, text in files.items():
            text = text.replace('__PRODUCTION_METHODS__', production).replace('__PRODUCTION_SETTERS__', setters)
            text = text.replace('__CACHED_HOME_RULE__', rule)
            text = text.replace('__PRODUCTION_NATIVE_LIFECYCLE__', lifecycle).replace('__PRODUCTION_NATIVE_HEIGHT__', height)
            (work / name).write_text(text)
        sources = list(work.glob('*.kt')) + [source / name for name in
            ['CnHost.kt', 'BottomTabPolicy.kt', 'HomeChannelControls.kt', 'HomeChannelPolicy.kt', 'PauseRestorePolicy.kt']]
        sources.append(args.controls_source or source / 'BottomTabControls.kt')
        result = subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
            '-nowarn', '-no-stdlib', '-no-reflect', '-classpath', stdlib, '-d', str(work / 'classes')]
            + list(map(str, sources)), capture_output=True, text=True)
        if result.returncode:
            print(result.stdout + result.stderr)
            raise SystemExit(result.returncode)
        runtime = str(work / 'classes') + ':' + stdlib
        if args.minified:
            program = work / 'program.jar'
            libraries = work / 'libraries.jar'
            with zipfile.ZipFile(program, 'w') as app, zipfile.ZipFile(libraries, 'w') as lib:
                for path in (work / 'classes').rglob('*.class'):
                    name = path.relative_to(work / 'classes').as_posix()
                    destination = app if name.startswith(('xyz/kejiyu/hongguo/hooks/BottomTabControls',
                                                         'xyz/kejiyu/hongguo/hooks/BottomTabPolicy')) else lib
                    destination.write(path, name)
            rules = work / 'rules.pro'
            rules.write_text('-dontwarn **\n-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.BottomTabControls** { *; }\n'
                             '-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.BottomTabPolicy { *; }\n')
            output = work / 'minified'
            output.mkdir()
            subprocess.run(['java', '-Xmx768m', '-cp', jar('com.android.tools.build', 'builder', '8.13.0'),
                            'com.android.tools.r8.R8', '--release', '--classfile', '--output', str(output),
                            '--lib', os.environ.get('JAVA_HOME', '/usr/lib/jvm/java-17-openjdk-arm64'),
                            '--lib', str(libraries), '--lib', stdlib, '--pg-conf', str(rules), str(program)], check=True)
            assert (output / 'xyz/kejiyu/hongguo/hooks/BottomTabControls.class').is_file()
            optimized = work / 'optimized.jar'
            with zipfile.ZipFile(optimized, 'w') as archive:
                for path in output.rglob('*.class'):
                    archive.write(path, path.relative_to(output).as_posix())
            runtime = str(optimized) + ':' + str(libraries) + ':' + stdlib
            print('R8 optimized production bottom-tab discovery and policy; original classes excluded from runtime')
        subprocess.run(['java', '-cp', runtime, 'xyz.kejiyu.hongguo.hooks.TestKt'], check=True)


if __name__ == '__main__':
    main()
