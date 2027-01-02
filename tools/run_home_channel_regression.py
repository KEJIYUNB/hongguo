from hook_sources import read_hooks
import argparse
from pathlib import Path
import subprocess
import tempfile


FILES = {
    'Api.kt': '''package io.github.libxposed.api
import java.lang.reflect.Method
interface XposedInterface {
    enum class ExceptionMode { PROTECTIVE }
    fun interface Hooker { fun intercept(chain: Chain): Any? }
    interface Chain {
        val thisObject: Any?
        val args: List<Any?>
        fun getArg(index: Int): Any? = args[index]
        fun proceed(): Any?
        fun proceed(args: Array<Any?>): Any?
    }
}
object Registry {
    val hooks = LinkedHashMap<Method, XposedInterface.Hooker>()
    fun call(host: Any, name: String, types: Array<Class<*>>, vararg values: Any?, original: (Array<Any?>) -> Any?): Any? {
        val method = host.javaClass.getMethod(name, *types)
        val args = values.toList()
        val chain = object : XposedInterface.Chain {
            override val thisObject = host
            override val args = args
            override fun proceed() = original(args.toTypedArray())
            override fun proceed(args: Array<Any?>) = original(args)
        }
        return hooks[method]?.intercept(chain) ?: if (hooks.containsKey(method)) null else chain.proceed()
    }
}
''',
    'HomeChannelSource.kt': '''package xyz.kejiyu.hongguo.hooks
internal object HomeChannelSource {
    fun refresh(view:android.view.View) {}
    fun choices():List<HomeChannel> = emptyList()
    fun install(module:xyz.kejiyu.hongguo.MainHook, loader:ClassLoader) {}
}
''',
    'Module.kt': '''package xyz.kejiyu.hongguo
import io.github.libxposed.api.Registry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
class MainHook {
    fun hook(method: Method) = Builder(method)
    class Builder(val method: Method) {
        fun setId(value: String) = this
        fun setExceptionMode(value: XposedInterface.ExceptionMode) = this
        fun intercept(hooker: XposedInterface.Hooker) { Registry.hooks[method] = hooker }
    }
}
object LogUtil {
    val records = ArrayList<String>()
    fun info(message: String) { records.add(message) }
    fun warn(message: String) { records.add(message) }
    fun incr(key: String) { }
    fun error(message: String, error: Throwable) { records.add("$message $error") }
}
''',
    'Platform.kt': '''package android.os
class Looper{companion object{val main=Looper();fun getMainLooper()=main;fun myLooper()=main}}
class Handler(looper:Looper){fun post(task:Runnable){tasks.add(task)};companion object{val tasks=ArrayList<Runnable>();fun drain(){var n=0;while(tasks.isNotEmpty()){check(++n<100);val t=tasks.toList();tasks.clear();t.forEach{it.run()}}}}}
''',
    'Resources.kt': '''package android.content.res
class DisplayMetrics { val density=3f }
class Resources { val displayMetrics=DisplayMetrics() }
''',
    'View.kt': '''package android.view
import io.github.libxposed.api.Registry
open class View{
 var id:Int=0;var parent:View?=kotlin.run { null };var isAttachedToWindow=true;var inCurrentWindow=true;var nativeVisibility=0;var nativeAlpha=1f;var translationX=0f;var translationY=0f;val resources=android.content.res.Resources();var layouts=0
 var visibility:Int
  get()=nativeVisibility
  set(value){Registry.call(this,"setVisibility",arrayOf(Integer.TYPE),value){args ->nativeVisibility=args[0] as Int;}}
 var alpha:Float
  get()=nativeAlpha
  set(value){Registry.call(this,"setAlpha",arrayOf(java.lang.Float.TYPE),value){args ->nativeAlpha=args[0] as Float;}}
 val attachListeners=ArrayList<OnAttachStateChangeListener>();fun addOnAttachStateChangeListener(l:OnAttachStateChangeListener){attachListeners.add(l)};fun removeOnAttachStateChangeListener(l:OnAttachStateChangeListener){attachListeners.remove(l)}
 interface OnAttachStateChangeListener{fun onViewAttachedToWindow(v:View);fun onViewDetachedFromWindow(v:View)}
 val listeners=ArrayList<OnLayoutChangeListener>();fun addOnLayoutChangeListener(l:OnLayoutChangeListener){listeners.add(l)};fun removeOnLayoutChangeListener(l:OnLayoutChangeListener){listeners.remove(l)}
 fun requestLayout(){layouts++}
 fun interface OnLayoutChangeListener{fun onLayoutChange(v:View,l:Int,t:Int,r:Int,b:Int,ol:Int,ot:Int,or:Int,ob:Int)}
 companion object{const val VISIBLE=0;const val INVISIBLE=4;const val GONE=8}
}
open class ViewGroup:View(){val children=ArrayList<View>();val childCount get()=children.size;fun getChildAt(i:Int)=children[i];fun add(v:View){children.add(v);v.parent=this};fun removeAll(){children.forEach{it.parent=null};children.clear()}}

class ViewStub:View()
''',
    'TextView.kt': '''package android.widget
open class TextView:android.view.View(){var text:CharSequence=""}
''',
    'Tab.kt': '''package com.dragon.read.widget.tab
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.Registry
class SlidingTabLayout:ViewGroup(){
    val tabs=ViewGroup().also{add(it)}
    private var names=emptyList<String>()
    private var tags=emptyList<Int>()
    private var position=0
    private var indicator=6f
    fun getTabContainer()=tabs
    fun getTitles()=names
    fun getTagList()=tags
    fun getCurrentTab()=position
    fun getIndicatorHeight()=indicator
    fun setIndicatorHeight(value:Float){indicator=(value*resources.displayMetrics.density+0.5f).toInt().toFloat()}
    fun setCurrentTab(value:Int){ Registry.call(this,"setCurrentTab",arrayOf(Int::class.javaPrimitiveType!!),value){position=value} }
    fun rebind(titles:List<String>,ids:List<Int>){names=titles;tags=ids}
    fun setData(titles:List<String>,ids:List<Int>){
        Registry.call(this,"setData",arrayOf(List::class.java,List::class.java),titles,ids){
            names=titles;tags=ids;tabs.removeAll();titles.forEach{tabs.add(View())};
        }
    }
}
''',
    'StartupDestinationFixture.kt': '''package xyz.kejiyu.hongguo.hooks
internal object StartupDestinationStore {fun ensureChannelVisible() {}}
''',
    'PauseTop.kt': '''package xyz.kejiyu.hongguo.hooks
internal object PauseTopInsets {fun nativeTranslationY(view:android.view.View)=view.translationY}
''',
    'Hooks.kt': '''package xyz.kejiyu.hongguo.hooks

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.MainHook
import xyz.kejiyu.hongguo.LogUtil

internal enum class OpacityControl {
    BASIC, AUTHOR, LIKE, COMMENT, FAVORITE, SHARE, RELATED, HOME_TABS, HOME_MENU,
    HOME_SEARCH, VIDEO_INFO, DANMAKU, FULLSCREEN_WATCH, PLAYER, PROGRESS
}
internal data class SavedViewState(var visibility:Int, val alpha:Float)
internal data class PauseForcedState(val visibility:Int, val alpha:Float, val translationX:Float,
    val translationY:Float, val nativeVisibility:Int, val nativeAlpha:Float)
internal class Preferences {
    val values=HashMap<String,String>()
    fun contains(key:String)=key in values
    fun getString(key:String,fallback:String)=values[key]?:fallback
    fun edit()=this
    fun putString(key:String,value:String):Preferences { values[key]=value;return this }
    fun apply() {}
}
internal object Hooks {
    var gMasterOn=true
    var gBottomTabsOn=false
    var gBottomTabsIndividual=false
    var gHiddenBottomTabs:Set<String> = emptySet()
    var gHomeTabsOn=false
    var gHomeChannelsIndividual=true
    var gRestoreControlsOnPause=true
    var gAppForeground=true
    var gVideoPaused=false
    var transparent=false
    var gHiddenHomeChannels:Set<String> = emptySet()
    var gHomeChannelSelectionReady=true
    val HOME_CHANNEL_KEYS_PREF="home_channels_hidden"
    val HOME_CHANNEL_SHOWN_PREF="home_channels_shown"
    val HOME_CHANNEL_BLOCKED_PREF="home_channels_blocked_v2"
    var gPrefs:Preferences?=Preferences()
    val gInternalViewMutation=ThreadLocal<Boolean>()
    val gSavedViewStates=HashMap<View,SavedViewState>()
    val gPauseForcedStates=HashMap<View,PauseForcedState>()
    val gForcedShortMaskVisibility=HashMap<View,Int>()
    val gKnownHomeTabViews=HashMap<View,Boolean>()
    val gKnownHomeMenuViews=HashMap<View,Boolean>()
    val gKnownHomeSearchViews=HashMap<View,Boolean>()
    val gKnownVideoInfoViews=HashMap<View,Boolean>()
    val gKnownDanmakuViews=HashMap<View,Boolean>()
    val gKnownFullscreenWatchViews=HashMap<View,Boolean>()
    val gKnownSeriesToolbars=HashMap<View,Int>()
    val gKnownFeedSeriesEntryViews=HashMap<View,Boolean>()
    val gUiHiddenTargets=HashMap<View,Int>()
    val gAlwaysHideIdSet=HashSet<Int>()
    var gRelatedSearchHideOn=false
    val homeHeaders=HashSet<View>()
    val OVERSEA_EPISODE_STRIP=1
    fun isHomeTopTab(view:View)=view in homeHeaders
    fun isInsideCurrentActivityDecor(view:View)=view.inCurrentWindow
    fun requestUiRefresh() {}
    fun opacityEnabled(control:OpacityControl)=gMasterOn&&gHomeTabsOn&&transparent&&!(gRestoreControlsOnPause&&gVideoPaused)
    fun opacityHideEnabled(control:OpacityControl)=gHomeTabsOn
    fun opacityValue(control:OpacityControl)=0.3f
    fun opacityControlForView(view:View):OpacityControl?=
        if(HomeChannelControls.contains(view)) null else if(view in gKnownHomeTabViews) OpacityControl.HOME_TABS else null
    fun syncCnHomeVisibility(view:View) {}
    fun allowRightNativeBind(view:View)=false
    fun recordRightNativeVisibility(view:View,v:Int) {}
    fun nativeSpeedHoldActive()=false
    fun isNativeConditionalView(view:View)=false
    fun bottomTabsHidden()=BottomTabPolicy.hideWhole(gMasterOn,gBottomTabsOn,gRestoreControlsOnPause,gVideoPaused)
    fun isMainBottomNavContainer(view:View?)=view?.javaClass?.name=="com.dragon.read.widget.BottomTabBarLayout"
    fun isNativeVideoFeedBottomMask(view:View?)=false
    fun isVideoRenderNode(view:View)=false
    fun isOversea74332()=false
    fun keepPauseRestored(view:View)=false
    fun shouldShowPausedSeriesAction(view:View)=false
    fun recordInterceptedRightHide(view:View,v:Int) {}
    fun qualityNoticeBlockingEnabled()=false
    fun isKnownQualityNoticeView(view:View)=false
    fun restorePausedVideoInfoView(view:View) {}
    fun applyHomeHeaderUi(view:View) {}
    fun setModuleVisibility(view:View,visibility:Int) { internalViewMutation { view.visibility=visibility } }
    fun cachedUiVisibility(view:View):Int? {
        if(!gMasterOn || gRestoreControlsOnPause&&gVideoPaused) return null
        __CACHED_HOME_RULE__
        return null
    }
__PRODUCTION_METHODS__
    fun install(module:MainHook) {
__PRODUCTION_SETTERS__
    }
}
''',
    'Test.kt': '''package xyz.kejiyu.hongguo.hooks

import android.os.Handler
import android.view.View
import com.dragon.read.widget.tab.SlidingTabLayout
import xyz.kejiyu.hongguo.MainHook

fun main() {
    var tests=0
    fun verify(value:Boolean,reason:String) { check(value) { reason };tests++ }
    val module=MainHook()
    Hooks.install(module)
    HomeChannelControls.install(module,SlidingTabLayout::class.java.classLoader)
    val tab=SlidingTabLayout()
    Hooks.homeHeaders.add(tab)
    tab.setData(listOf("动态甲","动态乙","动态丙"),listOf(91,92,93))
    Handler.drain()
    val a=tab.tabs.getChildAt(0)
    val b=tab.tabs.getChildAt(1)
    val c=tab.tabs.getChildAt(2)
    a.visibility=View.INVISIBLE
    c.visibility=View.GONE
    HomeChannelControls.refresh()
    verify(a.visibility==View.INVISIBLE&&c.visibility==View.GONE,"unblocked preserves native visibility")
    verify(HomeChannelControls.visibility(a,View.VISIBLE).let { it == null },"unblocked setter not owned")
    Hooks.gHiddenHomeChannels=setOf("id:92")
    HomeChannelControls.refresh()
    verify(b.visibility==View.GONE,"checked means blocked")
    verify(tab.visibility==View.VISIBLE,"bar off leaves native bar alone")
    Hooks.gHomeTabsOn=true
    HomeChannelControls.refresh()
    verify(tab.visibility==View.INVISIBLE,"individual mode must not bypass bar hide")
    b.visibility=View.VISIBLE
    b.alpha=0.9f
    Handler.drain()
    verify(b.visibility==View.GONE&&b.alpha==0.9f,"native setter cannot reveal blocked item")
    repeat(4) {
        Hooks.gVideoPaused=it%2==0
        HomeChannelControls.refresh()
        verify(tab.visibility==(if(Hooks.gVideoPaused) View.VISIBLE else View.INVISIBLE),"pause/play bar state")
        verify(b.visibility==View.GONE,"pause cannot reveal blocked item")
        verify(a.visibility==View.INVISIBLE&&c.visibility==View.GONE,"pause cannot reveal native hidden item")
        Hooks.forceOnePauseRestoreView(b)
        verify(b.visibility==View.GONE,"generic pause recovery cannot reveal blocked item")
    }
    Hooks.gRestoreControlsOnPause=false
    Hooks.gVideoPaused=true
    HomeChannelControls.refresh()
    verify(tab.visibility==View.INVISIBLE,"pause restoration disabled")
    Hooks.gRestoreControlsOnPause=true
    HomeChannelControls.refresh()
    Hooks.gHiddenHomeChannels=emptySet()
    HomeChannelControls.refresh()
    verify(b.visibility==View.VISIBLE&&b.alpha==0.9f,"uncheck restores latest native state")
    verify(a.visibility==View.INVISIBLE&&c.visibility==View.GONE,"uncheck no force show")
    Hooks.gHiddenHomeChannels=setOf("id:92")
    HomeChannelControls.refresh()
    b.visibility=View.INVISIBLE
    b.alpha=0.4f
    Handler.drain()
    verify(b.visibility==View.GONE,"blocked native invisible still gone")
    Hooks.gHiddenHomeChannels=emptySet()
    HomeChannelControls.refresh()
    verify(b.visibility==View.INVISIBLE&&b.alpha==0.4f,"uncheck native invisible and latest alpha")
    Hooks.gHomeTabsOn=false
    Hooks.gVideoPaused=false
    Hooks.transparent=false
    HomeChannelControls.refresh()
    tab.visibility=View.GONE
    tab.alpha=0.2f
    HomeChannelControls.refresh()
    verify(tab.visibility==View.GONE&&tab.alpha==0.2f,"no module hide never force shows root")
    tab.visibility=View.VISIBLE
    Hooks.gHomeTabsOn=true
    HomeChannelControls.refresh()
    tab.visibility=View.GONE
    Hooks.gVideoPaused=true
    HomeChannelControls.refresh()
    verify(tab.visibility==View.GONE,"latest native gone survives pause")
    Hooks.gHomeTabsOn=false
    HomeChannelControls.refresh()
    verify(tab.visibility==View.GONE,"bar hide off cannot reveal native gone")
    tab.visibility=View.VISIBLE
    tab.alpha=0.8f
    Hooks.gVideoPaused=false
    Hooks.gHomeTabsOn=true
    Hooks.transparent=true
    Hooks.gHiddenHomeChannels=setOf("id:92")
    HomeChannelControls.refresh()
    verify(tab.alpha==0.3f&&b.visibility==View.GONE,"opacity never reveals blocked item")
    tab.visibility=View.GONE
    tab.alpha=0.6f
    HomeChannelControls.refresh()
    verify(tab.visibility==View.GONE,"opacity preserves native gone")
    Hooks.gVideoPaused=true
    HomeChannelControls.refresh()
    verify(tab.visibility==View.GONE&&tab.alpha==0.6f,"opacity restores latest native state")
    Hooks.gHomeTabsOn=false
    Hooks.transparent=false
    HomeChannelControls.refresh()
    tab.visibility=View.VISIBLE
    b.visibility=View.VISIBLE
    Handler.drain()
    verify(b.visibility==View.GONE,"bar hide off still respects blocked item")
    Hooks.gHomeChannelsIndividual=false
    HomeChannelControls.refresh()
    verify(b.visibility==View.VISIBLE,"individual off restores native item")
    Hooks.gHomeTabsOn=true
    Hooks.gVideoPaused=false
    HomeChannelControls.refresh()
    verify(tab.visibility==View.INVISIBLE,"individual off still respects bar hide")
    Hooks.gHomeChannelsIndividual=true
    HomeChannelControls.refresh()
    Hooks.gMasterOn=false
    HomeChannelControls.refresh()
    verify(tab.visibility==View.VISIBLE&&b.visibility==View.VISIBLE,"master off restores module changes only")
    Hooks.gMasterOn=true
    Hooks.gHomeTabsOn=false
    HomeChannelControls.refresh()
    verify(b.visibility==View.GONE,"master on reapplies item block")
    tab.setCurrentTab(1)
    Handler.drain()
    verify(tab.getIndicatorHeight()==0f,"blocked selected indicator hidden")
    tab.setCurrentTab(0)
    Handler.drain()
    verify(tab.getIndicatorHeight()==6f,"native indicator restored")
    tab.setData(listOf("改名乙","动态丙","动态甲"),listOf(92,93,91))
    Handler.drain()
    verify(tab.tabs.getChildAt(0).visibility==View.GONE,"stable id survives rename and reorder")
    verify(b.visibility==View.VISIBLE,"removed old child restored")
    val reused=tab.tabs.getChildAt(0)
    tab.rebind(listOf("新频道","动态丙","动态甲"),listOf(94,93,91))
    HomeChannelControls.refresh()
    Handler.drain()
    verify(reused.visibility==View.VISIBLE,"reused child/new channel defaults unblocked")
    Hooks.gHiddenHomeChannels=setOf("id:94")
    HomeChannelControls.refresh()
    val before=Handler.tasks.size
    repeat(30) { reused.visibility=View.VISIBLE }
    verify(Handler.tasks.size<=before+1,"native events merged")
    Handler.drain()
    verify(reused.visibility==View.GONE&&Handler.tasks.isEmpty(),"queue bounded")
    tab.inCurrentWindow=false
    HomeChannelControls.refresh()
    verify(reused.visibility==View.VISIBLE&&tab.listeners.isEmpty(),"window exit clears listeners and restores item")
    Hooks.gMasterOn=true;Hooks.gHomeTabsOn=true;Hooks.gVideoPaused=true;Hooks.gRestoreControlsOnPause=true
    Hooks.transparent=false;Hooks.gHomeChannelsIndividual=true;Hooks.gHiddenHomeChannels=setOf("id:202")
    val pausedNew=SlidingTabLayout();Hooks.homeHeaders.add(pausedNew)
    pausedNew.setData(listOf("显示甲","屏蔽乙","显示丙"),listOf(201,202,203));Handler.drain()
    val showA=pausedNew.tabs.getChildAt(0);val hideB=pausedNew.tabs.getChildAt(1);val showC=pausedNew.tabs.getChildAt(2)
    fun verifySelectedOnly(reason:String) {
        verify(pausedNew.visibility==View.VISIBLE,"pause restores parent: $reason")
        verify(showA.visibility==View.VISIBLE&&showC.visibility==View.VISIBLE,"unchecked channels remain visible: $reason")
        verify(hideB.visibility==View.GONE,"checked channel remains gone: $reason")
    }
    HomeChannelControls.refresh();verifySelectedOnly("new layout while paused")
    hideB.visibility=View.VISIBLE;Handler.drain();verifySelectedOnly("native blocked setter")
    for(view in listOf(pausedNew,showA,hideB,showC)) Hooks.forceOnePauseRestoreView(view)
    verifySelectedOnly("generic pause restoration")
    Hooks.gVideoPaused=false;HomeChannelControls.refresh()
    verify(pausedNew.visibility==View.INVISIBLE&&hideB.visibility==View.GONE,"resume hides parent and keeps checked block")
    Hooks.gVideoPaused=true;HomeChannelControls.refresh();verifySelectedOnly("pause again")
    Hooks.transparent=true;HomeChannelControls.refresh()
    verify(pausedNew.alpha==1f,"pause restores native opacity rather than play-time transparency")
    verifySelectedOnly("opacity enabled while paused")
    Hooks.gHiddenHomeChannels=emptySet();HomeChannelControls.refresh()
    verify(hideB.visibility==View.VISIBLE,"unchecking during pause immediately restores item")
    Hooks.gHiddenHomeChannels=setOf("id:202");HomeChannelControls.refresh()
    Hooks.gHomeTabsOn=false;HomeChannelControls.refresh();verifySelectedOnly("parent hide off")
    Hooks.gHomeChannelsIndividual=false;HomeChannelControls.refresh()
    verify(hideB.visibility==View.VISIBLE,"individual mode off restores unblocked item during pause")
    Hooks.gHomeChannelsIndividual=true;HomeChannelControls.refresh();verifySelectedOnly("individual mode on")
    Hooks.gMasterOn=false;HomeChannelControls.refresh()
    verify(pausedNew.visibility==View.VISIBLE&&hideB.visibility==View.VISIBLE,"master off restores parent and selected item")
    Hooks.gMasterOn=true;Hooks.gHomeTabsOn=false;Hooks.transparent=false
    for(master in listOf(false,true)) for(whole in listOf(false,true)) for(paused in listOf(false,true)) for(restore in listOf(false,true)) {
        Hooks.gMasterOn=false;HomeChannelControls.refresh();pausedNew.visibility=View.VISIBLE
        Hooks.gMasterOn=master;Hooks.gHomeTabsOn=whole;Hooks.gVideoPaused=paused;Hooks.gRestoreControlsOnPause=restore
        HomeChannelControls.refresh()
        val parentHidden=master&&whole&&!(paused&&restore)
        verify(pausedNew.visibility==if(parentHidden) View.INVISIBLE else View.VISIBLE,"parent pause truth table $master/$whole/$paused/$restore")
        verify(hideB.visibility==if(master) View.GONE else View.VISIBLE,"selection independent from parent $master/$whole/$paused/$restore")
        verify(showA.visibility==View.VISIBLE&&showC.visibility==View.VISIBLE,"unchecked children untouched $master/$whole/$paused/$restore")
    }
    Hooks.gMasterOn=true;Hooks.gHomeTabsOn=false;Hooks.gVideoPaused=false;Hooks.gRestoreControlsOnPause=true
    val menu=SlidingTabLayout();Hooks.homeHeaders.add(menu)
    pausedNew.inCurrentWindow=false
    menu.setData(listOf("找剧","推荐"),listOf(301,302));Handler.drain()
    val confirmedMenu=HomeChannelControls.choices()
    verify(confirmedMenu.map{it.title}==listOf("找剧","推荐"),"top menu starts from confirmed current root")
    Hooks.gHiddenHomeChannels=setOf("id:302");HomeChannelControls.refresh()
    val hiddenMenuChild=menu.tabs.getChildAt(1)
    menu.rebind(emptyList(),emptyList());HomeChannelControls.refresh()
    verify(HomeChannelControls.choices()==confirmedMenu,"top list/child mismatch retains menu")
    verify(hiddenMenuChild.visibility==View.GONE,"transient channel list does not reveal selected blocked item")
    Hooks.gHiddenHomeChannels=emptySet();HomeChannelControls.refresh()
    verify(hiddenMenuChild.visibility==View.VISIBLE,"unchecking known channel works during transient list clearing")
    menu.tabs.removeAll();HomeChannelControls.refresh()
    verify(HomeChannelControls.choices()==confirmedMenu,"cleared channel root retains loaded menu")
    val emptyHeader=SlidingTabLayout();Hooks.homeHeaders.add(emptyHeader)
    HomeChannelControls.apply(emptyHeader)
    verify(HomeChannelControls.choices()==confirmedMenu,"empty sibling header does not erase menu")
    menu.inCurrentWindow=false;emptyHeader.inCurrentWindow=false;HomeChannelControls.refresh()
    verify(HomeChannelControls.choices()==confirmedMenu,"settings window keeps confirmed channel snapshot")
    menu.inCurrentWindow=true;menu.setData(listOf("找剧","新频道"),listOf(301,303));Handler.drain()
    verify(HomeChannelControls.choices().map{it.title}==listOf("找剧","新频道"),"complete new channels replace stale snapshot")
    menu.setData(listOf("找剧",""),listOf(301,303));Handler.drain()
    verify(HomeChannelControls.choices().map{it.title}==listOf("找剧","新频道"),"temporarily blank labels do not erase confirmed channel menu")
    menu.setData(listOf("重复","重复"),listOf(0,0));Handler.drain()
    verify(HomeChannelControls.choices().isEmpty(),"ambiguous live channels do not fall back to stale menu")
    val channels=HomeChannelPolicy.discover(listOf("甲","乙","丙"),listOf(91,92,93)).filterNotNull()
    fun migrate(values:Map<String,String>):Set<String> {
        Hooks.gPrefs=Preferences().also { it.values.putAll(values) }
        Hooks.gHiddenHomeChannels=emptySet()
        Hooks.gHomeChannelSelectionReady=false
        Hooks.initializeHomeChannelSelection(channels)
        return Hooks.gHiddenHomeChannels
    }
    verify(migrate(emptyMap()).isEmpty(),"fresh defaults unblocked")
    verify(migrate(mapOf(Hooks.HOME_CHANNEL_KEYS_PREF to HomeChannelPolicy.encode(setOf("id:92"))))==setOf("id:92"),"legacy hidden preserved")
    verify(migrate(mapOf(Hooks.HOME_CHANNEL_SHOWN_PREF to HomeChannelPolicy.encode(setOf("id:91","id:93"))))==setOf("id:92"),"previous shown list converted once")
    verify(migrate(mapOf(Hooks.HOME_CHANNEL_KEYS_PREF to HomeChannelPolicy.encode(setOf("id:91")),
        Hooks.HOME_CHANNEL_SHOWN_PREF to HomeChannelPolicy.encode(setOf("id:91","id:93"))))==setOf("id:92"),"most recent schema wins")
    verify(migrate(mapOf(Hooks.HOME_CHANNEL_SHOWN_PREF to ""))==setOf("id:91","id:92","id:93"),"empty old shown means all known blocked")
    Hooks.gHomeChannelSelectionReady=false
    Hooks.gPrefs=Preferences().also { it.values[Hooks.HOME_CHANNEL_SHOWN_PREF]="" }
    Hooks.initializeHomeChannelSelection(emptyList())
    verify(!Hooks.gHomeChannelSelectionReady&&!Hooks.gPrefs!!.contains(Hooks.HOME_CHANNEL_BLOCKED_PREF),"migration waits for actual channels")
    Hooks.initializeHomeChannelSelection(channels)
    val prefs=Hooks.gPrefs!!
    Hooks.gHiddenHomeChannels=emptySet()
    prefs.values[Hooks.HOME_CHANNEL_BLOCKED_PREF]=""
    Hooks.initializeHomeChannelSelection(channels)
    verify(Hooks.gHiddenHomeChannels.isEmpty(),"initialized config never inverted again")
    verify("id:new" !in HomeChannelPolicy.decode(prefs.values[Hooks.HOME_CHANNEL_BLOCKED_PREF].orEmpty()),"new channels unblocked")
    println("ALL $tests PRODUCTION HOME CHANNEL VIEW/SETTER/PAUSE/MIGRATION TESTS PASSED")
}
''',
}


def method(source, name):
    start = source.index('    internal fun ' + name + '(')
    depth = 0
    opened = False
    for index in range(source.index('{', start), len(source)):
        if source[index] == '{':
            depth += 1
            opened = True
        elif source[index] == '}':
            depth -= 1
            if opened and depth == 0:
                return source[start:index + 1] + '\n'
    raise ValueError('Incomplete method: ' + name)


def main():
    parser = argparse.ArgumentParser(description='真实首页频道 View/setter/暂停与配置迁移的 JVM 模拟，不安装宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    source = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    hooks = read_hooks(source)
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
    names = ['rememberViewState', 'recordConditionalNativeVisibility', 'recordConditionalNativeAlpha',
             'applyOpacity', 'clearOpacity', 'applyOptionalHide', 'restoreView', 'forceOnePauseRestoreView',
             'initializeHomeChannelSelection', 'syncHomeChannelRoot']
    production = '\n'.join(method(hooks, name) for name in names)
    production += next(line for line in hooks.splitlines() if 'internal fun pauseRestoreActive()' in line) + '\n'
    start = hooks.index('    internal inline fun <T> internalViewMutation(')
    production += hooks[start:hooks.index('    internal fun rememberViewState(', start)]
    start = hooks.index('    internal fun preserveHostVisibility(')
    production += hooks[start:hooks.index('    internal fun applyOpacity(', start)]
    start = hooks.index('    try {\n        val visibility = View::class.java.getDeclaredMethod')
    setters = hooks[start:hooks.index('    try {\n        val method = ViewGroup::class.java.getDeclaredMethod', start)]
    cached_rule = next(line.strip() for line in hooks.splitlines() if 'if (gKnownHomeTabViews.containsKey(view)) return' in line)
    with tempfile.TemporaryDirectory(prefix='hongguo-home-channel-regression-') as temp:
        work = Path(temp)
        (work / 'HostVersion.kt').write_text('package xyz.kejiyu.hongguo.hooks\ninternal object TargetNames {const val CN_PACKAGE="com.phoenix.read"}')
        for name, text in FILES.items():
            if name == 'Hooks.kt':
                text = text.replace('internal object Hooks {', 'internal object Hooks {\n    var gPkg=TargetNames.CN_PACKAGE\n    var gTargetVersionCode=75232L\n    fun isCnLegacy63599()=gPkg==TargetNames.CN_PACKAGE&&gTargetVersionCode==63599L')
            text = text.replace('__PRODUCTION_METHODS__', production)
            text = text.replace('__PRODUCTION_SETTERS__', setters).replace('__CACHED_HOME_RULE__', cached_rule)
            (work / name).write_text(text)
        sources = list(work.glob('*.kt')) + [source / name for name in
            ['CnHost.kt', 'HomeChannelControls.kt', 'HomeChannelPolicy.kt', 'PauseRestorePolicy.kt', 'BottomTabControls.kt', 'BottomTabPolicy.kt']]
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
