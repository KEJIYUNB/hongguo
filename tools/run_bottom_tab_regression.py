import argparse
import importlib.util
from pathlib import Path
import subprocess
import tempfile


def main():
    parser = argparse.ArgumentParser(description='真实底部 Tab 动态发现、View setter、暂停隔离及入口变动的 JVM 模拟，不安装宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    spec = importlib.util.spec_from_file_location('home_channel_tests', root / 'tools/run_home_channel_regression.py')
    base = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(base)
    files = dict(base.FILES)
    files['Hooks.kt'] = files['Hooks.kt'].replace('fun isMainBottomNavContainer(view:View?)=view?.javaClass?.name=="com.dragon.read.widget.BottomTabBarLayout"',
        'fun isMainBottomNavContainer(view:View?)=view?.javaClass?.name in setOf("com.dragon.read.widget.BottomTabBarLayout","com.dragon.read.widget.BottomTabFrameLayout","com.dragon.read.widget.BottomTabScaleLayout")')
    files['View.kt'] = files['View.kt'].replace('fun requestLayout(){layouts++}', 'fun requestLayout(){layouts++};var nativeBottomMask=false;var height=148;var measuredHeight=148')
    files['Activity.kt'] = """package android.app
open class Activity(val frame:android.view.View) {
    var isFinishing=false
    var isDestroyed=false
}
"""
    files['BottomTabPolicyFixture.kt'] = """package xyz.kejiyu.hongguo.hooks
internal object TargetNames {const val OVERSEA_PACKAGE="com.phoenix.read.oversea.gp";const val CN_PACKAGE="com.phoenix.read"}
"""
    bridge = files['Hooks.kt']
    bridge = bridge.replace('import android.os.Looper', 'import android.os.Looper\nimport android.app.Activity')
    bridge = bridge.replace('    var gMasterOn=true', '    var gMasterOn=true\n    var gControlOn=true\n    var gVideoInfoOn=false')
    bridge = bridge.replace('    fun isNativeVideoFeedBottomMask(view:View?)=false',
        '    fun isNativeVideoFeedBottomMask(view:View?)=view?.nativeBottomMask==true')
    bridge = bridge.replace('    fun opacityControlForView(view:View):OpacityControl?=',
        '    fun opacityControlForView(view:View):OpacityControl?=if(isMainBottomNavContainer(view)||isNativeVideoFeedBottomMask(view)) null else ')
    bridge = bridge.replace('    fun setModuleVisibility(view:View,visibility:Int) { internalViewMutation { view.visibility=visibility } }', '')
    bridge = bridge.replace('    fun cachedUiVisibility(view:View):Int? {',
        '    fun cachedUiVisibility(view:View):Int? {\n        if(isMainBottomNavContainer(view)||isNativeVideoFeedBottomMask(view)) return if(bottomTabsHidden()) View.GONE else null')
    bridge = bridge.replace('    fun opacityHideEnabled(control:OpacityControl)=gHomeTabsOn',
        '    fun opacityHideEnabled(control:OpacityControl)=if(control==OpacityControl.BASIC) gControlOn else gHomeTabsOn')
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
    fun updateHomeTabReserves(view:View?) {reserveUpdates++}
    fun rememberNativeNavBarColor(activity:Activity?) {}
    fun applyNavigationBarPolicy(activity:Activity?) {}
    fun updateNativeNavBarRestoreColor(activity:Activity?) {}
    fun viewEntryName(view:View)="native-bottom"
    fun isNativeMainBottomFrame(view:View?)=view?.javaClass?.name=="com.dragon.read.widget.BottomTabFrameLayout"
    fun findNativeMainBottomFrame(activity:Activity?):View?=activity?.frame
    fun isCnHomeHeightRequest()=false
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
    files['Hooks.kt'] = bridge
    files['BottomHeight.kt'] = """package com.dragon.read.component
import io.github.libxposed.api.Registry
class NsCommonDependImpl {
    fun getMainBottomHeight():Int=Registry.call(this,"getMainBottomHeight",emptyArray(),original={148}) as Int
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
    fun f():TextView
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
class BottomTabScaleLayout:ViewGroup()
class BottomTabFrameLayout:ViewGroup() {
    fun setBottomTabBackground() {Registry.call(this,"setBottomTabBackground",emptyArray(),original={Unit})}
}
class BottomTabBarLayout:ViewGroup() {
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
}
'''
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
    println("ALL $count PRODUCTION BOTTOM TAB DISCOVERY/VIEW/SETTER/PAUSE/IDENTITY/LIFECYCLE TESTS PASSED")
}
'''
    source = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    hooks = (source / 'Hooks.kt').read_text()
    names = ['rememberViewState', 'recordConditionalNativeVisibility', 'recordConditionalNativeAlpha',
             'applyOpacity', 'clearOpacity', 'applyOptionalHide', 'restoreView', 'forceOnePauseRestoreView',
             'initializeHomeChannelSelection', 'syncHomeChannelRoot', 'collapseNativeMainBottomFrame',
             'collapseNativeVideoFeedBottomMask', 'enforceNativeMainBottomHidden', 'scanTreeBottomTabs',
             'setModuleVisibility', 'blindView', 'scanTreeQuick']
    production = '\n'.join(base.method(hooks, name) for name in names)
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
            ['BottomTabControls.kt', 'BottomTabPolicy.kt', 'HomeChannelControls.kt', 'HomeChannelPolicy.kt', 'PauseRestorePolicy.kt']]
        result = subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
            '-nowarn', '-no-stdlib', '-no-reflect', '-classpath', stdlib, '-d', str(work / 'classes')]
            + list(map(str, sources)), capture_output=True, text=True)
        if result.returncode:
            print(result.stdout + result.stderr)
            raise SystemExit(result.returncode)
        subprocess.run(['java', '-cp', str(work / 'classes') + ':' + stdlib,
            'xyz.kejiyu.hongguo.hooks.TestKt'], check=True)


if __name__ == '__main__':
    main()
