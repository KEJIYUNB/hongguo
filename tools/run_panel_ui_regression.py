from hook_sources import logic_members, read_hooks
import argparse
import importlib.util
import os
import re
from pathlib import Path
import subprocess
import tempfile
import zipfile


def main():
    parser = argparse.ArgumentParser(description='Robolectric 检查真实面板组件和频道编辑器，不安装 APK')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--repository', default='https://maven.aliyun.com/repository/public')
    parser.add_argument('--minified', action='store_true')
    parser.add_argument('--test-class', action='append', default=[])
    parser.add_argument('--header-source', type=Path)
    parser.add_argument('--home-layout-source', type=Path)
    parser.add_argument('--progress-source', type=Path)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    source = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo'
    hooks = read_hooks(source / 'hooks')
    spec = importlib.util.spec_from_file_location('viewport_source_reader', root / 'tools/run_home_channel_regression.py')
    source_reader = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(source_reader)
    entry = (source / 'MainHook.kt').read_text()
    install = entry[entry.index('    override fun onPackageReady('):entry.index('    override fun onSystemServerStarting(')]
    assert install.index('CouponPopupBlock.install(this, param.classLoader, pkg, proc)') < install.index('Hooks.installBusinessHooks(')
    assert install.index('AutoClose.install(this, pkg, proc)') < install.index('Hooks.installBusinessHooks(')
    prefs = source_reader.method(hooks, 'initPrefs')
    assert 'ProgressPin.enabled = gPrefs!!.getBoolean(ProgressPin.PREF, false)' in prefs
    assert 'ProgressPin.attached(view)' in source_reader.method(hooks, 'onVideoViewBound')
    assert 'ProgressPin.stop()' in source_reader.method(hooks, 'stopPeriodicScan')
    assert 'ProgressPin.stop()' in source_reader.method(hooks, 'applyToCurrent')
    feature_defaults = [('gAdOn', 'ad_block'), ('gVipOn', 'vip_unlock'), ('gVipIconOn', 'vip_icon')]
    default_fields = []
    default_loads = []
    for flag, key in feature_defaults:
        fields = re.findall(r'    (?:@Volatile )?internal var ' + flag + r' = (?:true|false)', hooks)
        loads = re.findall(r'            ' + flag + r' = gPrefs!!\.getBoolean\("' + key + r'", (?:true|false)\)', prefs)
        assert len(fields) == len(loads) == 1, (flag, fields, loads)
        default_fields.append(fields[0])
        default_loads.append(loads[0].replace('gPrefs!!', 'preferences'))
    assert prefs.index('AutoCloseStore.load(gPrefs!!)') < prefs.index('gMasterOn =') < prefs.index('AutoClose.bind(ctx)')
    panel = hooks[hooks.index('    internal fun showPanel('):hooks.index('    internal fun openPanel(')]
    assert panel.index('AutoClose.bind(act)') < panel.index('val p = panelPalette(act)')
    assert 'AutoCloseStatusText(act, p, timed, summary = true)' in panel
    assert 'liveDescription = status' in panel
    startup = source_reader.method(hooks, 'scheduleStartupUiApply')
    assert 'AutoClose.bind(activity)' in startup
    master = hooks[hooks.index('    internal fun setMasterEnabled('):hooks.index('    internal fun doToggle(')]
    assert master.index('gMasterOn = enabled') < master.index('AutoClose.refresh()')
    panel_labels = re.findall(r'\badd(?:Hide)?Switch\(\s*"([^"]+)"', panel)
    panel_labels += re.findall(r'\badSlot\([^,]+,\s*"([^"]+)"', panel)
    panel_labels += list(re.search(r'addSwitch\(if \(timed\) "([^"]+)" else "([^"]+)"', panel).groups())
    panel_labels += ['版本与兼容信息', '重新查询适配', '测试闪退（仅一次）', '配置备份到 WebDAV']
    index = (source / 'hooks/PanelSearchIndex.kt').read_text()
    aliases = re.findall(r'^        "([^"]+)" to "', index, re.M)
    assert len(panel_labels) == len(set(panel_labels)) and sorted(panel_labels) == sorted(aliases)
    assert 'search.add(versionSection, row, sw.contentDescription.toString(), detail)' in panel
    assert panel.count('search.add(') == 5 and 'search.add(owner, row, title, description)' in panel
    assert panel.index('targetCompatLabel(act)') < panel.index('isOversea74332()')
    print(f'PASS {len(panel_labels)} main menu labels and search aliases, including optional settings')
    print('PASS 7 automatic-close entry/prefs/startup/panel/master wiring checks')
    assert install.index('Hooks.gPkg = pkg') < install.index('PugcFilter.install(this, param.classLoader, pkg)')
    assert install.index('PugcFilter.install(this, param.classLoader, pkg)') < install.index('Hooks.installBusinessHooks(')
    print('PASS startup feed filter installed before asynchronous Dex bootstrap')
    assert install.index('StartupHistory.install(this, param.classLoader, pkg)') < install.index('Hooks.installBusinessHooks(')
    assert 'StartupHistory.enabled = gPrefs!!.getBoolean(StartupHistory.PREF, false)' in prefs
    assert 'AUTO_PLAY_OFF_PREF, onRowAction = { StartupPlaybackEditor.show(act, p) }' in panel
    assert 'HostCrashReporter.install(this, currentProcessName.substringBefore' in entry
    assert install.index('StartupManualPlayback.install(') < install.index('Hooks.installBusinessHooks(')
    print('PASS crash capture and manual playback early-install wiring checks')
    assert 'NetDiag.install(module, classLoader)' in hooks
    netdiag = (source / 'hooks/NetDiag.kt').read_text()
    assert 'NetReqUtil' in netdiag and 'doAfterDeserialization' in netdiag and 'analyseCode' in netdiag and 'assertIllegalAccess' in netdiag
    identity = (source / 'hooks/OfficialIdentity.kt').read_text()
    assert 'hexFromConfigText' in identity and 'metaData' in identity and '"lspatch"' in identity
    print('PASS NetDiag and OfficialIdentity config/meta-data wiring checks')
    experimental = panel[panel.index('addSection("实验性功能")'):panel.index('"重新查询适配"')]
    assert 'CrashTest.row(act, p)' in experimental
    assert 'owner.addSetting(row, toggle)' in experimental
    crash_test = (source / 'hooks/CrashTest.kt').read_text()
    assert 'SharedPreferences' not in crash_test and 'savePref(' not in crash_test
    assert 'HostCrashStore.save' not in crash_test and 'HostCrashReporter.capture' not in crash_test
    assert 'CrashTest.' not in entry
    print('PASS 5 one-shot crash UI/no-persistence/no-startup/no-direct-save wiring checks')
    print('PASS 3 startup-history early-install/persisted-setting/editor wiring checks')
    fragment_tracker = hooks[hooks.index('        val className =\n            "com.dragon.read.component.shortvideo.impl.v2.ShortSeriesSingleFragment"', hooks.index('internal fun Hooks.installWindowBusinessHooks')):]
    assert 'refreshLayout = methodName == "onConfigurationChanged"' in fragment_tracker
    refresh = hooks[hooks.index('    internal fun refreshOneShortVideoHolder('):hooks.index('    internal fun applyWindowedTop(')]
    assert 'getMethod(gNames.shortLayoutResetMethod)' not in refresh
    assert 'val holders = LinkedHashSet<Any>()' in refresh
    print('PASS series-entry avoids forced configuration/reset and deduplicates current-window holders')
    assert 'HistoryEditLayout.install(module, classLoader)' in hooks
    assert 'HistoryEditLayout.stop()' in hooks[hooks.index('    internal fun restoreMasterDisabledUi('):hooks.index('    internal fun setMasterEnabled(')]
    history_gap = (source / 'hooks/HistoryEditLayout.kt').read_text()
    assert 'SharedPreferences' not in history_gap and 'deleteSelected' not in history_gap and 'performClick' not in history_gap
    print('PASS history-gap installer/master-cleanup/no-preferences/no-delete wiring')
    assert 'StatusScreenRules.install(module, classLoader)' in hooks
    assert 'StatusScreenPolicy.load(gPrefs!!)' in prefs
    status_decision = hooks[hooks.index('    internal fun shouldHideStatusBar('):hooks.index('    internal fun applyStatusBarPolicy(')]
    assert status_decision.index('StatusScreenRules.keepVisible(act)') < status_decision.index('FullscreenStatusPolicy.shouldHide(')
    show = hooks[hooks.index('    internal fun showStatusBar('):hooks.index('    internal fun applyNavigationBarPolicy(')]
    assert 'forceVisible = keepVisible || paused' in show
    assert 'transparentOverlay = paused && !keepVisible && isFullscreenPlaybackActivity(act, landscapeOnly = true)' in show
    assert 'StatusScreenEditor.populate(act, sheet, p)' in hooks
    print('PASS status-screen prefs/install/priority/window-show/editor wiring')
    assert hooks.count('NativeStatusBarState.capture(') == 1
    clean_top = hooks[hooks.index('    internal fun applyCleanTop('):hooks.index('    internal fun showStatusBar(')]
    assert 'NativeStatusBarState.capture(act)' in clean_top
    assert 'NativeStatusBarState.capture(' not in show
    print('PASS status bar snapshot only captured before module hide')
    assert '2099-12-31 23:59:59' not in hooks
    assert 'ham(c, "b", "vipSubType")' not in hooks
    assert 'it.name == "b" && it.returnType == java.lang.Boolean.TYPE' in hooks
    assert 'if (m.returnType != eCls || java.lang.reflect.Modifier.isAbstract(m.modifiers)) continue' in hooks
    print('PASS vip override return types and expire timestamp')
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'

    def jar(group, artifact, version):
        matches = list((cache / group / artifact / version).rglob('*.jar'))
        if len(matches) != 1:
            raise ValueError(f'Missing or ambiguous dependency: {group}:{artifact}:{version}')
        return str(matches[0])

    with tempfile.TemporaryDirectory(prefix='hongguo-panel-ui-regression-') as temp:
        work = Path(temp)
        (work / 'settings.gradle').write_text("rootProject.name = 'panel-ui-regression'\n")
        repository = args.repository.replace('\\', '\\\\').replace("'", "\\'")
        (work / 'CoreFeatureDefaultsFixture.kt').write_text(
            'package xyz.kejiyu.hongguo.hooks\ninternal class CoreFeatureDefaultsFixture {\n' +
            '\n'.join(default_fields) + '\nfun load(preferences:android.content.SharedPreferences) {\n' +
            '\n'.join(default_loads) + '\n}\n}\n')
        (work / 'build.gradle').write_text("""
plugins { id 'java' }
repositories {
    maven { url '%s' }
    maven { url 'https://maven.aliyun.com/repository/google' }
    mavenCentral()
    google()
}
dependencies {
    testImplementation 'junit:junit:4.13.2'
    testImplementation 'org.robolectric:robolectric:4.14.1'
    testImplementation 'org.robolectric:android-all:14-robolectric-10818077'
}
tasks.register('testClasspath') {
    doLast { file('classpath.txt').text = configurations.testRuntimeClasspath.asPath }
}
""" % repository)
        env = dict(os.environ, GRADLE_USER_HOME=str(args.gradle_cache), JAVA_HOME=os.environ.get('JAVA_HOME', '/usr/lib/jvm/java-17-openjdk-arm64'), PATH=os.environ.get('PATH', ''))
        env['PATH'] = str(Path(env['JAVA_HOME']) / 'bin') + ':' + env['PATH']
        subprocess.run(['sh', str(root / 'gradlew'), '-p', str(work), 'testClasspath', '--no-daemon'],
                       env=env, check=True)
        palette = hooks[hooks.index('internal data class PanelPalette('):hooks.index('internal data class NativeSettingsSpec(')]
        theme = logic_members(source / 'hooks', 'PanelTheme')
        theme = theme[theme.index('    internal fun dp(ctx: Context, value: Float)'):]
        editor = logic_members(source / 'hooks', 'PanelControls')
        render_start = hooks.index('    internal fun isVideoRenderNode(')
        render_safety = hooks[render_start:hooks.index('    internal fun blockVideoRenderHide(', render_start)]
        render_safety += source_reader.method(hooks, 'rememberViewState')
        bridge = """package xyz.kejiyu.hongguo.hooks
import android.content.Context
import android.graphics.Color
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.widget.Switch
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.FrameLayout
import android.widget.RelativeLayout
import android.view.View
import android.view.ViewGroup
import android.app.Activity
import android.os.Looper
import android.view.MotionEvent
import xyz.kejiyu.hongguo.SmoothDialog
import xyz.kejiyu.hongguo.LogUtil
""" + palette + """
internal data class SavedViewState(var visibility:Int,val alpha:Float)
internal class FrameHolder(val root:View,var identity:CommentVideoIdentity)
object Hooks {
var gPkg="com.phoenix.read"
var gTargetVersionCode=75232L
internal data class Names(val holderBaseS1:String,val shortMaskField:String="s",val progressBar:String="fixture.Track",val progressBarAlt:String="fixture.ProgressLayer",val fullscreenWatchClass:String="",val fullscreenWatchField:String="",val hostUiFamily:String="",val videoInfoHeaderClass:String="",val danmakuEntranceClass:String="",val glassFrameClass:String="com.dragon.read.widget.BottomTabFrameLayout",val glassBarClass:String="com.dragon.read.widget.BottomTabBarLayout",val glassTabListMethod:String="getTabButtonList",val glassItemClass:String="com.dragon.read.widget.StartupButton",val glassTypeMethod:String="type",val glassTextMethod:String="label",val glassActivityClass:String="com.dragon.read.pages.main.MainFragmentActivity",val glassSelectedField:String="d",val glassNavigateMethod:String="G2",val rightBindingMethods:List<String> = emptyList(),val watchStatRecordModel:String="",val listenModeConfigHost:String="",val listenModeConfigGetter:String="",val listenModeEntryClass:String="",val listenModeEntryMethod:String="",val danmakuFactoryClass:String="",val danmakuFactoryMethod:String="")
internal var gNames=Names("fixture.HolderBase")
var gProgressOff=false
var gNavBarOff=false
var gControlOn=false
val gForcedShortMaskVisibility=java.util.WeakHashMap<View,Int>()
val gVideoScrolling=java.util.WeakHashMap<View,Boolean>()
fun pauseRestoreActive()=gRestoreControlsOnPause && gVideoPaused && gAppForeground
fun bottomTabsHidden()=gMasterOn && gBottomTabsOn && !pauseRestoreActive()
fun inOverseaHomeFeed(view:View)=false
fun isVideoEventView(view:View?):Boolean {
 var node=view
 repeat(14) {
  val current=node ?: return false
  if (gUiVideoRoots.containsKey(current)) return true
  val name=current.javaClass.name
  if (name.startsWith("com.dragon.read.component.shortvideo.")||name=="com.dragon.read.widget.BottomTabFrameLayout") return true
  node=current.parent as? View
 }
 return false
}
val gUiVideoRoots=java.util.WeakHashMap<View,Boolean>()
var gStartupGraceUntil=0L
var gOriginalMainBottomHeightPx=0
fun homeFeedPageVisible()=false
fun isCommentLayoutFrozen()=gCommentDialogShowing
private val playbackMethods=HashMap<Class<*>,MutableMap<String,java.lang.reflect.Method?>>()
""" + source_reader.method(hooks,'isDescendantOf') + source_reader.method(hooks,'playbackValue') + """
var gMasterOn=true
var gAutoPlayOff=false
var gDoubleTapCommentOn=false
var gDoubleTapFullscreenOn=false
val DOUBLE_TAP_FULLSCREEN_PREF="double_tap_comment_fullscreen"
var gRightControlGesture=false
var gCommentDialogClosedAt=0L
var gLastDoubleTapCommentAt=0L
var gSuppressDoubleTapLikeUntil=0L
var gResidualTapPauseMuteUntil=0L
val gCommentOpenInFlight=java.util.concurrent.atomic.AtomicBoolean(false)
""" + hooks[hooks.index('    internal fun doubleTapCommentEnabledForCurrentPage()'):hooks.index('    internal fun suppressConfirmedDoubleTapLike()')] + """
fun refreshCommentDialogState() {}
fun syncCommentDialogState(helper:Any) {
 gCommentDialogShowing=helper.javaClass.getMethod("isCommentDialogShowing").invoke(helper)==true
}
var gLastManualTapAt=0L
var gLastManualTapX=0f
var gLastManualTapY=0f
fun playbackControlGuardEnabled()=gMasterOn&&gDoubleTapCommentOn
fun findFieldValue(owner:Any,name:String):Any?=runCatching {
 generateSequence(owner.javaClass){it.superclass}.mapNotNull {runCatching{it.getDeclaredField(name).apply{isAccessible=true}}.getOrNull()}.first().get(owner)
}.getOrNull()
var gPlaybackControlTouchOwner:java.lang.ref.WeakReference<Activity>? = null
val gPlaybackControlTouches=LinkedHashMap<Long,Boolean>()
var touchChecks=0
""" + source_reader.method(hooks,'recordPlaybackControlTouch') + source_reader.method(hooks,'isPlaybackControlGesture') + """
fun isCommentDialogCloseGraceActive()=false
fun rightViewAgencySnapshot():List<Any> = emptyList()
fun isAgencyInCurrentActivityWindow(value:Any)=false
fun isRightViewAgencyVisible(value:Any)=false
fun openCurrentCommentFromDoubleTap()=FullscreenComment.open()
val holderPlayers=java.util.Collections.synchronizedMap(java.util.WeakHashMap<Any,java.lang.ref.WeakReference<Any>>())
val knownRight=ArrayList<View>()
fun isRightControlTouch(event:MotionEvent):Boolean {
 touchChecks++
 return knownRight.any {view->val rect=android.graphics.Rect();view.getGlobalVisibleRect(rect)&&rect.contains(event.rawX.toInt(),event.rawY.toInt())}
}
var gStatusOn=true
var gStatusPauseShowOn=false
var gStatusContrastOn=false
var gVideoPaused=false
fun isWindowedMode(activity:Activity?)=activity?.isInMultiWindowMode==true || activity?.isInPictureInPictureMode==true
val STATUS_PAUSE_SHOW_PREF="status_bar_show_on_pause"
var gUiActive=true
var gAppForeground=true
var gCommentDialogShowing=false
var gCurrentActivity:Activity?=kotlin.run { null }
internal var frameHolder:FrameHolder?=kotlin.run { null }
fun currentCommentHolder():Any?=frameHolder
fun currentShortVideoHolder():Pair<Any,Int>?=frameHolder?.let {it to 2}
val topNames=java.util.WeakHashMap<View,String>()
fun shortVideoHolderSnapshot():List<Pair<Any,Int>> = windowHolders.map {it to 1} + (frameHolder?.let {listOf(it to 1)}?:emptyList())
fun shortVideoHolderRoot(holder:Any):View?=(holder as? FrameHolder)?.root ?: runCatching {
    holder.javaClass.getMethod("getRootView").invoke(holder) as? View
}.getOrNull()
internal fun commentVideoIdentity(holder:Any):CommentVideoIdentity?=(holder as? FrameHolder)?.identity
fun viewEntryName(view:View?)=topNames[view]?:"native_preplay_container"
var panelOpens=0
fun showPanel(activity:Activity){panelOpens++}
inline fun <T> internalViewMutation(block:()->T):T=block()
internal val gSavedViewStates=java.util.WeakHashMap<View,SavedViewState>()
internal data class PauseSnapshot(val nativeVisibility:Int)
internal val gPauseForcedStates=java.util.WeakHashMap<View,PauseSnapshot>()
var gBottomTabsOn=false
var gPlayerOn=false
internal val gUiHiddenTargets=java.util.WeakHashMap<View,Int>()
fun isCnPlayerLayout()=gPkg=="com.phoenix.read"&&gNames.hostUiFamily!="native_views"
fun reflectIntField(owner:Any?,name:String):Int?=runCatching{owner?.javaClass?.getField(name)?.getInt(owner)}.getOrNull()
fun setReflectIntField(owner:Any?,name:String,value:Int):Boolean=runCatching{owner?.javaClass?.getField(name)?.setInt(owner,value);true}.getOrDefault(false)
internal fun opacityEnabled(control:OpacityControl)=false

var gIsNight=false
fun safeRgb(r:Int,g:Int,b:Int)=Color.rgb(r,g,b)
fun safeArgb(a:Int,r:Int,g:Int,b:Int)=Color.argb(a,r,g,b)
var gHomeChannelsIndividual=true
var gBottomTabsIndividual=false
var gHiddenBottomTabs:Set<String> = emptySet()
val BOTTOM_TABS_BLOCKED_PREF="bottom_tabs_blocked_v1"
val BOTTOM_TABS_MODE_PREF="bottom_tabs_individual"
internal fun rightKindForView(view:View):RightControlKind?=when(topNames[view]) {
 "frw"->RightControlKind.LIKE
 "fid"->RightControlKind.FAVORITE
 "ckg"->RightControlKind.COMMENT
 "i8k"->RightControlKind.SHARE
 "f3_","dv4"->RightControlKind.AUTHOR
 else->null
}
fun scanTreeBottomTabs(view:View) {}
var gHiddenHomeChannels:Set<String> = emptySet()
var gHomeChannelSelectionReady=true
val HOME_CHANNEL_SHOWN_PREF="home_channels_shown"
val HOME_CHANNEL_KEYS_PREF="home_channels_hidden"
""" + source_reader.method(hooks, 'initializeHomeChannelSelection') + """
var gPrefs:android.content.SharedPreferences?=kotlin.run { null }
val HOME_CHANNEL_BLOCKED_PREF="home_channels_blocked_v2"
val HOME_CHANNEL_MODE_PREF="home_channels_individual"
var gBlockPugcOn=false
var gBlockLiveOn=false
var gBlockMiniGameOn=false
var gBlockMotionComicOn=false
var gBlockFeedTagsOn=false
var gBlockedFeedVideoTypes:Set<String> = emptySet()
var gBlockedFeedTags:Set<String> = emptySet()
fun saveBlockedFeedVideoTypes(types:Collection<String>) {
    gBlockedFeedVideoTypes=FeedVideoTypePolicy.normalizeBlocked(types)
    gPrefs?.edit()?.putString("blocked_feed_video_types",FeedVideoTypePolicy.encode(gBlockedFeedVideoTypes))?.apply()
}
fun saveBlockedFeedTags(tags:Collection<String>) {
    gBlockedFeedTags=FeedTagPolicy.distinctTags(tags)
    gPrefs?.edit()?.putString("blocked_feed_tags",FeedTagPolicy.encode(gBlockedFeedTags))?.apply()
}
fun savePref(key:String,value:Boolean) { gPrefs?.edit()?.putBoolean(key,value)?.apply() }
fun initPrefs(context:Context) {
 if(gPrefs==kotlin.run { null }) {
  gPrefs=context.getSharedPreferences("kejiyu",0)
  gMasterOn=gPrefs!!.getBoolean("master_on",false)
  gAutoPlayOff=gPrefs!!.getBoolean("auto_play_off",false)
  StartupHistory.enabled=gPrefs!!.getBoolean(StartupHistory.PREF,false)
  StartupDestinationStore.load(gPrefs!!)
  gBlockPugcOn=gPrefs!!.getBoolean("block_pugc_video",false)
  gBlockLiveOn=gPrefs!!.getBoolean("block_feed_live",false)
  gBlockMiniGameOn=gPrefs!!.getBoolean("block_feed_minigame",false)
  gBlockMotionComicOn=gPrefs!!.getBoolean("block_feed_motion_comic",false)
  gBlockedFeedVideoTypes=if(gPrefs!!.contains("blocked_feed_video_types")) FeedVideoTypePolicy.decode(gPrefs!!.getString("blocked_feed_video_types","")) else if(gBlockMotionComicOn) FeedVideoTypePolicy.DEFAULT_BLOCKED else emptySet()
  gBlockFeedTagsOn=gPrefs!!.getBoolean("block_feed_tags",false)
  gBlockedFeedTags=FeedTagPolicy.decode(gPrefs!!.getString("blocked_feed_tags",""))
 }
}

fun refreshVideoPauseState(reason:String) {pauseReconciliations++}
var statusApplications=0
var navigationApplications=0
var pauseReconciliations=0
var layoutScans=0
var gRestoreControlsOnPause=true
var gLastWindowedMode:Boolean?=false
val mainHandler=android.os.Handler(android.os.Looper.getMainLooper())
internal data class WindowNames(val shortConfigMethod:String="configure",val seriesPagerGetter:String="pager",val seriesHolderGetter:String="holder",val seriesLayoutFields:List<String> = emptyList())
internal val windowNames=WindowNames()
internal val windowHolders=ArrayList<Any>()
internal val windowFragments=ArrayList<Any>()
fun shortSeriesFragmentSnapshot():List<Any> = windowFragments.toList()
fun activityFromFragment(fragment:Any?):Activity?=fragment?.javaClass?.getMethod("getActivity")?.invoke(fragment) as? Activity
fun isShortVideoHolderVisible(holder:Any)=shortVideoHolderRoot(holder)?.isShown==true
fun isInsideCurrentActivityDecor(view:View?)=view?.rootView===gCurrentActivity?.window?.decorView
fun registerShortVideoHolder(holder:Any) {if(holder !in windowHolders) windowHolders.add(holder)}
fun applyStatusBarPolicy(activity:Activity?) {statusApplications++}
fun applyNavigationBarPolicy(activity:Activity?) {navigationApplications++}
fun refreshVideoPauseState(reason:String,fallback:Boolean?=false) {pauseReconciliations++}
fun scanAllWindows() {layoutScans++}
fun scanTreeHomeCompact(view:View) {}
fun applyToCurrent() {}
""" + theme + editor + render_safety + """
}
internal object ProfileInspector {
fun fields(type:Class<*>):List<java.lang.reflect.Field> = generateSequence(type) {it.superclass}.flatMap {it.declaredFields.asSequence()}.toList()
fun validRecordModel(model:Class<*>):Boolean {
 if(model.isInterface||java.lang.reflect.Modifier.isAbstract(model.modifiers))return false
 if(runCatching{model.getDeclaredConstructor()}.isFailure)return false
 val declared=model.declaredFields
 return listOf("q","n","o").all{name->declared.any{it.name==name&&it.type==String::class.java&&!java.lang.reflect.Modifier.isStatic(it.modifiers)}}
}
fun uploadRecordModel(method:java.lang.reflect.Method):Class<*>? {
 if(java.lang.reflect.Modifier.isStatic(method.modifiers))return null
 if(method.parameterCount!=1||method.parameterTypes[0]!=java.util.List::class.java)return null
 val declared=runCatching{method.genericParameterTypes.single().typeName}.getOrNull()?:return null
 val inner=declared.substringAfter('<',"").substringBefore('>',"").trim()
 if(inner.isEmpty())return null
 val name=inner.substringAfterLast(' ').trim().removePrefix("?").substringBefore('<').trim()
 if(name.isEmpty()||'?' in name)return null
 val model=runCatching{Class.forName(name,false,method.declaringClass.classLoader)}.getOrNull()?:return null
 return model.takeIf{validRecordModel(it)}
}
}
internal object BottomTabControls {
var discovered:List<BottomTab> = listOf(BottomTab("type:Home","首页"),BottomTab("type:LuckyBenefit","福利"),BottomTab("type:MyProfile","我的"))
fun choices()=discovered
}
internal object HomeChannelControls {
fun choices()=listOf(HomeChannel("id:1","社区"),HomeChannel("id:2","找剧"))
}
internal object TargetNames {const val CN_PACKAGE="com.phoenix.read";const val OVERSEA_PACKAGE="com.phoenix.read.oversea.gp"}
"""
        global_start = hooks.index('    try {\n        val activityClass = Class.forName("android.app.Activity", false, classLoader)\n        val dispatchMethod = activityClass.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)')
        global_end = hooks.index('    if (gNames.doubleTapLikeView.isNotBlank())', global_start)
        gesture = """package xyz.kejiyu.hongguo.hooks
import android.app.Activity
import android.os.Looper
import android.view.MotionEvent
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.MainHook
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.hooks.Hooks.*
internal fun installTestGesture(module:MainHook,classLoader:ClassLoader) {
 var fullTapTarget:FullscreenComment.Target?=kotlin.run { null }
 val doubleTapHookCount=intArrayOf(1)
 val controlGestureTypes=emptyList<Class<*>>()
""" + hooks[global_start:global_end] + "\n}\n"
        gesture = gesture.replace('import xyz.kejiyu.hongguo.hooks.Hooks.*\n', '')
        names = ['gMasterOn','gDoubleTapCommentOn','gRightControlGesture','gCommentDialogShowing','gCurrentActivity',
                 'gPkg','gLastManualTapAt','gLastManualTapX','gLastManualTapY','gSuppressDoubleTapLikeUntil',
                 'gLastDoubleTapCommentAt','playbackControlGuardEnabled','findFieldValue','isPlaybackControlGesture',
                 'recordPlaybackControlTouch','doubleTapCommentEnabledForCurrentPage','refreshCommentDialogState',
                 'isRightControlTouch','isCommentDialogCloseGraceActive','currentCommentHolder','rightViewAgencySnapshot',
                 'isAgencyInCurrentActivityWindow','isRightViewAgencyVisible','openCurrentCommentFromDoubleTap']
        for name in names:
            gesture = re.sub(r'\b' + name + r'\b', 'Hooks.' + name, gesture)
        (work / 'FullscreenGesture.kt').write_text(gesture)
        window_start = hooks.index('    internal fun refreshOneShortVideoHolder(')
        window_refresh = hooks[window_start:hooks.index('    internal fun applyWindowedTop(', window_start)]
        mode_start = hooks.index('    internal fun reapplyAfterWindowModeChange(')
        window_refresh += hooks[mode_start:hooks.index('    internal fun applyCleanTop(', mode_start)]
        window_refresh = window_refresh.replace('gNames.', 'windowNames.')
        bridge = bridge.replace('fun scanTreeHomeCompact(view:View) {}', window_refresh + '\nfun scanTreeHomeCompact(view:View) {}')
        reserve_start = hooks.index('    internal data class HomeReserve(')
        reserve_source = hooks[reserve_start:hooks.index('    internal val cnGapLayout =', reserve_start)]
        layout = logic_members(args.home_layout_source or source / 'hooks', 'HomePagerLayout')
        reserve_source += layout[layout.index('    private fun applyHomeControlInset('):layout.index('    private fun cnPlayingGap(')]
        reserve_source += layout[layout.index('    internal fun syncCnHomeVisibility('):]
        reserve_source += source_reader.method(layout, 'isNativeVideoFeedBottomMask')
        visibility = logic_members(source / 'hooks', 'PlayerVisibility')
        reserve_source += visibility[visibility.index('    internal fun syncShortVideoMask('):visibility.index('    internal fun registerCnHomeFragment(')]
        reserve_source = reserve_source.replace('    private fun homeControlBottomInset', '    internal fun homeControlBottomInset')
        reserve_source = reserve_source.replace('    private ', '    internal ')
        reserve_source += hooks[hooks.index('    internal val homePagerDetach ='):hooks.index('    internal val mainBottomNavLabels =')]
        reserve_source += source_reader.method(hooks, 'keepPausedViewport')
        reserve_source += source_reader.method(hooks, 'stopPlaybackViewport')
        assert 'stopPeriodicScan(pausing = a)' in hooks and 'stopPlaybackViewport(pausing)' in hooks
        assert 'if (!keepPausedViewport(a))' in hooks
        bridge = bridge.replace('fun scanTreeHomeCompact(view:View) {}', reserve_source + """
var bottomFrameForTest:View?=kotlin.run { null }
fun findNativeMainBottomFrame(activity:Activity?)=bottomFrameForTest
fun isNativeMainBottomFrame(view:View?)=view!=kotlin.run { null }&&view===bottomFrameForTest
val cnGapLayout=View.OnLayoutChangeListener { view,_,_,_,_,_,_,_,_->
 homeControlInsets[view]?.owner?.get()?.let {syncHomeTabReserve(it)}
}
fun isOversea74332()=gPkg=="com.phoenix.read.oversea.gp" && gTargetVersionCode==74332L
var reserveGapForTest=0
fun cnPlayingGap(pager:View,tab:View?,native:Int)=reserveGapForTest
fun reserveForTest(pager:View,tab:View) {applyHomeTabReserve(pager,shouldReleaseHomeTabReserve(tab),kotlin.run { null },tab)}
fun restoreReserveForTest(pager:View) {applyHomeTabReserve(pager,false,kotlin.run { null })}
fun clearReserveForTest() {homeTabReserves.clear();homeControlInsets.clear()}

fun scanTreeHomeCompact(view:View) {}
""")
        status_rules = source_reader.method(hooks, 'shouldShowStatusBarOnPause') + source_reader.method(hooks, 'shouldHideStatusBar') + source_reader.method(hooks, 'showStatusBar')
        bridge = bridge.replace('fun scanTreeHomeCompact(view:View) {}', status_rules + """
fun isCnProfile()=gPkg=="com.phoenix.read"
fun updateSeriesMallTopMargin(activity:Activity,hidden:Boolean) {}
fun isFullscreenPlaybackActivity(activity:Activity?,landscapeOnly:Boolean=false):Boolean {
 val owner=activity ?: return false
 if(isWindowedMode(owner)) return false
 val known=FullscreenStatusPolicy.knownPlaybackActivity(owner.javaClass.name)
 if(known && !landscapeOnly) return true
 val decor=owner.window.decorView
 val landscape=owner.resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE || decor.width>decor.height
 return landscape && (known || frameHolder?.root?.rootView===decor)
}
fun scanTreeHomeCompact(view:View) {}
""")
        controls = logic_members(source / 'hooks', 'RightControls')
        slots = controls[controls.index('    private val nativeActionSlots'):controls.index('    internal fun rightKindFromSemantic')]
        slots += source_reader.method(hooks, 'isFullscreenWatchControl')
        bridge = bridge.replace('fun scanTreeHomeCompact(view:View) {}', slots + '\nfun scanTreeHomeCompact(view:View) {}')
        bridge += '\n' + next(line for line in hooks.splitlines() if 'internal enum class RightControlKind ' in line) + '\n'
        right_binding = logic_members(source / 'hooks', 'RightBinding')
        right_members = '\n'.join(source_reader.method(right_binding, name) for name in
                                  ['recordRightNativeVisibility', 'allowRightNativeBind', 'installRightBindingFix'])
        bridge = bridge.replace('import android.os.Looper', 'import android.os.Looper\nimport io.github.libxposed.api.XposedInterface\nimport io.github.libxposed.api.XposedInterface.Hooker\nimport xyz.kejiyu.hongguo.MainHook')
        right_helpers = """
internal val rightBindingRecovery=RightBindingRecovery()
internal val nativeContentLoad=NativeContentLoadScope()
internal val rightBindingKinds=java.util.concurrent.ConcurrentHashMap<Class<*>,RightControlKind>()
internal val gKnownRightControlViews=java.util.WeakHashMap<View,RightControlKind>()
internal var rightHiddenForTest=true
internal fun rightControlEnabled(kind:RightControlKind)=true
fun rightControlHidingActive()=rightHiddenForTest
internal fun opacityControlForRight(kind:RightControlKind)=OpacityControl.COMMENT
internal fun applyOpacity(view:View,control:OpacityControl)=false
internal fun setModuleVisibility(view:View,visibility:Int){view.visibility=visibility}
internal fun forceOnePauseRestoreView(view:View){view.visibility=View.VISIBLE}
internal fun restoreView(view:View){gSavedViewStates.remove(view)?.let { view.visibility=it.visibility;view.alpha=it.alpha }}
"""
        bridge = bridge.replace('fun scanTreeHomeCompact(view:View) {}', right_members + right_helpers + '\nfun scanTreeHomeCompact(view:View) {}')
        header = logic_members(args.header_source or source / 'hooks', 'HomeHeader').replace('    private fun ', '    internal fun ')
        names = ['isInsideHomeHeader', 'isCnFeedHeaderChild', 'isCnHomeSearchBar', 'isHomeSearchButton',
                 'isHomeMenuButton', 'isHomeTopTab', 'containsViewClass', 'hasParentPath',
                 'isVideoInfoBlock', 'isCnInfoRow', 'isDanmakuEntrance', 'isCnLegacy63599', 'isCnLegacyHomeHeader']
        header_methods = '\n'.join(source_reader.method(header, name) for name in names if '    internal fun ' + name + '(' in header)
        header_methods += '\nprivate val overseaInfoSections=emptySet<String>()\nfun isOverseaHomeSearchButton(view:View?)=false\nfun isOverseaHomeTopTab(view:View?)=false\nfun isOverseaHeaderAction(view:View?,entry:String)=false\n'
        bridge = bridge.replace('fun scanTreeHomeCompact(view:View) {}', header_methods + '\nfun scanTreeHomeCompact(view:View) {}')
        for filename, text in {
            'HeaderFeedPager.kt': 'package com.dragon.read.component.shortvideo.impl.v2\nclass SingleViewPager2Container(ctx:android.content.Context):android.widget.FrameLayout(ctx)',
            'HeaderFeedParent.kt': 'package com.dragon.read.component.shortvideo.impl.view\nclass ContainerTouchListenView(ctx:android.content.Context):android.widget.FrameLayout(ctx)',
            'HeaderConstraint.kt': 'package androidx.constraintlayout.widget\nclass ConstraintLayout(ctx:android.content.Context):android.widget.FrameLayout(ctx)',
            'HeaderScale.kt': 'package com.dragon.read.base.basescale\nclass ScaleImageView(ctx:android.content.Context):android.widget.ImageView(ctx)\nclass ScaleLayout(ctx:android.content.Context):android.widget.FrameLayout(ctx)',
            'HeaderDrawee.kt': 'package com.facebook.drawee.view\nclass SimpleDraweeView(ctx:android.content.Context):android.widget.ImageView(ctx)',
            'HeaderStretch.kt': 'package androidx.appcompat.widget\nclass StretchLeftLayout(ctx:android.content.Context):android.widget.FrameLayout(ctx)',
            'HeaderSearchWord.kt': 'package com.dragon.read.component.biz.impl.bookmall.search\nclass SearchWordDisplayView(ctx:android.content.Context):android.widget.FrameLayout(ctx)',
        }.items():
            (work / filename).write_text(text)
        controls = (source / 'hooks/BottomTabControls.kt').read_text()
        title_reader = controls[controls.index('    private fun value(owner:'):controls.index('    private fun unavailable(')]
        bridge = bridge.replace('internal object BottomTabControls {', 'internal object BottomTabControls {\n' + title_reader)
        (work / 'Hooks.kt').write_text(bridge)
        (work / 'SidebarState.kt').write_text("""package androidx.compose.runtime
interface a5 {fun getValue():Any?}
interface z1:a5 {override fun getValue():Any?;fun setValue(data:Any?)}
class Box(private var current:Any?):z1 {
 override fun getValue()=current
 override fun setValue(data:Any?){current=data}
}
interface d1 {fun invalidate()}
interface l {fun scope():d1}
""")
        (work / 'MineBannerStateFixture.kt').write_text("""package qc6
class c(@JvmField val a:Short,@JvmField val b:List<Any?>,@JvmField val c:Boolean)
""")
        (work / 'MineBannerStateFlowFixture.kt').write_text("""package kotlinx.coroutines.flow
interface StateFlow<T> { val value:T }
""")
        (work / 'MineBannerComposeFixture.kt').write_text("""@file:JvmName("KmpMineLargeBannerKt")
package com.dragon.read.kmp.mine.page.ui
fun a(state:qc6.c,flow:kotlinx.coroutines.flow.StateFlow<*>,c:Any?,f:Any?,m:Any?,g:Any?,composer:androidx.compose.runtime.l,i:Int,j:Int) {}
""")
        (work / 'MineBannerItemComposeFixture.kt').write_text("""@file:JvmName("KmpMineBannerItemKt")
package com.dragon.read.kmp.mine.page.ui
fun a(items:java.util.List<*>,pager:Any?,height:Float,flag:Boolean,first:Any?,second:Any?,modifier:Any?,composer:androidx.compose.runtime.l,i:Int,j:Int) {}
""")
        (work / 'SidebarRows.kt').write_text("""package com.dragon.read.leftslidepage
import androidx.compose.runtime.*
enum class FunctionItemType { RESERVE, OFFLINE_CACHE }
class m1(val kind:FunctionItemType,val name:String,val light:String,val dark:String,val link:String)
class n1(val header:Any,val rows:List<m1>)
class q1(val a:z1) {
 val b:z1=Box(1);val c:z1=Box(2);val d:z1=Box(3);val e:z1=Box(4)
 val f:z1=Box(5);val g:z1=Box(6);val h:z1=Box(7)
}
""")
        (work / 'SidebarFragment.kt').write_text("""package com.dragon.read.component.biz.impl.bookmall.videotab.leftslidepage
import android.app.Activity
import com.dragon.read.leftslidepage.*
class VideoFeedTabLeftSlideKmpFragment(val h:q1,val activity:Activity) {
 fun onCreateContent(inflater:android.view.LayoutInflater,group:android.view.ViewGroup,state:android.os.Bundle):android.view.View = group
 class `funDepend$1`(val page:VideoFeedTabLeftSlideKmpFragment) {fun e(row:m1,extra:Map<*,*>) {}}
}
""")
        (work / 'ReserveRootFixture.kt').write_text("""package com.dragon.read.component.shortvideo.impl.shortserieslayer.progressbarlayer
class ExpandSeekBarDragFrameLayout(context:android.content.Context):android.widget.FrameLayout(context)
""")
        (work / 'LegacyBottomFixture.kt').write_text("""package com.dragon.read.component.biz.impl.bookmall.widge
class PageEdgeOverTouchLayout(context:android.content.Context):android.widget.FrameLayout(context)
""")
        (work / 'LegacyPullFixture.kt').write_text("""package com.dragon.read.component.shortvideo.impl.v2.widget
class PullToRefreshDetectLayout(context:android.content.Context):android.widget.FrameLayout(context)
""")
        (work / 'ReserveGestureFixture.kt').write_text("""package com.dragon.read.component.shortvideo.impl.shortserieslayer.speed
class VideoGestureDetectLayout(context:android.content.Context):android.widget.FrameLayout(context)
""")
        (work / 'StatusScreenTabFixture.kt').write_text("""package com.dragon.read.rpc.model
enum class BottomTabBarItemType {VideoSeriesFeedTab,BookStore,ShopMall,LuckyBenefit,MyProfile}
""")
        (work / 'StatusScreenFragmentFixture.kt').write_text("""package com.dragon.read.base
open class AbsFragment(val activity:android.app.Activity,val root:android.view.View) {
 var pageVisible=true
 val manager=StatusManager()
 fun getView():android.view.View=root
 fun getTitle():String=javaClass.simpleName
 fun isPageVisible()=pageVisible
 fun isHidden()=false
 fun isAdded()=true
 fun getUserVisibleHint()=true
 fun getChildFragmentManager()=manager
 fun dispatchVisibilityInternal(visible:Boolean) {pageVisible=visible}
 fun onDestroyView() {}
}
class StatusManager {val fragments=ArrayList<Any>();fun getFragments():List<Any> = fragments.toList()}
""")
        (work / 'StatusScreenMainFixture.kt').write_text("""package com.dragon.read.pages.main
import com.dragon.read.rpc.model.BottomTabBarItemType
class MainFragmentActivity:android.app.Activity() {
 @JvmField var d=BottomTabBarItemType.VideoSeriesFeedTab
 @JvmField var c=BottomTabBarItemType.VideoSeriesFeedTab
 var selected:com.dragon.read.base.AbsFragment?=kotlin.run { null }
 fun J1():com.dragon.read.base.AbsFragment?=selected
 @kotlin.jvm.JvmName("S1") fun currentFragment75164():com.dragon.read.base.AbsFragment?=selected
 fun G1():com.dragon.read.base.AbsFragment?=selected
 @JvmField var r=false
 @JvmField var s:com.dragon.read.widget.BottomTabBarLayout?=kotlin.run { null }
 @JvmField var p:com.dragon.read.widget.BottomTabBarLayout?=kotlin.run { null }
 fun Z1()=d
 fun S1()=c
 fun F1(state:android.os.Bundle?) {}
 fun z1(state:android.os.Bundle?) {}
 fun e2(bar:com.dragon.read.widget.BottomTabBarLayout,first:Boolean) {}
 fun X1(bar:com.dragon.read.widget.BottomTabBarLayout,first:Boolean) {}
 fun G2(type:BottomTabBarItemType,one:Boolean,two:Boolean,reason:String,three:Boolean,four:Boolean) {d=type}
 fun s2(type:BottomTabBarItemType,one:Boolean,two:Boolean,reason:String,three:Boolean) {c=type}
 public override fun onCreate(state:android.os.Bundle?) {super.onCreate(state)}
 public override fun onResume() {super.onResume()}
 public override fun onNewIntent(intent:android.content.Intent) {super.onNewIntent(intent)}
 public override fun onPause() {super.onPause()}
 fun switched(old:BottomTabBarItemType,next:BottomTabBarItemType,reason:String) {d=next;c=next}
}
""")
        assert 'addSection("启动默认界面")' not in panel
        navigation = panel[panel.index('        addSection("首页与导航")'):panel.index('        addSection("评论与弹幕")')]
        assert all(title in navigation for title in ["启动时打开底部页面", "启动时打开顶部频道", "隐藏首页频道"])
        startup_rows = navigation[:navigation.index('        addHideSwitch("隐藏首页频道"')]
        (work / 'StartupDestinationRowsFixture.kt').write_text("""package xyz.kejiyu.hongguo.hooks
import android.app.Activity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
internal fun startupDestinationRows(act:Activity,p:PanelPalette):PanelSection {
 val gPrefs=Hooks.gPrefs
 lateinit var section:PanelSection
 fun addSection(title:String) {section=PanelSection(act,title,p,true)}
 fun addSwitch(title:String,description:String,getter:()->Boolean,setter:(Boolean)->Unit,
     saveKey:String,onRowAction:(()->Unit)?=kotlin.run { null }):Pair<LinearLayout,Switch> {
  val pair=Hooks.makePanelRow(act,title,description,getter(),p,hasSubmenu=onRowAction!=kotlin.run { null })
  pair.second.setOnCheckedChangeListener {_,enabled->setter(enabled);section.refreshSummary()}
  pair.first.setOnClickListener {onRowAction?.invoke()}
  section.addSetting(pair.first,pair.second)
  return pair
 }
""" + startup_rows + '\n return section\n}\n')
        (work / 'StartupDestinationReadbackFixture.kt').write_text("""package com.dragon.read.kmp.mainbar
class z0(@JvmField val a:String,@JvmField val d:String)
""")
        (work / 'StartupDestinationRendererFixture.kt').write_text("""package h18
class a0(val text:String) {fun f()=com.dragon.read.kmp.mainbar.z0(text,"签到")}
""")
        (work / 'StartupDestinationRegistryFixture.kt').write_text("""package com.dragon.read.pages.main
import com.dragon.read.rpc.model.BottomTabBarItemType
object w5
object u5 {@JvmField var e=java.util.ArrayList<BottomTabBarItemType>()}
object q4 {@JvmField var e=java.util.ArrayList<BottomTabBarItemType>()}
""")
        (work / 'StatusScreenPlayerFixture.kt').write_text("""package com.dragon.read.component.shortvideo.impl
class ShortSeriesActivity:android.app.Activity()
""")
        (work / 'StatusScreenSettingsFixture.kt').write_text("""package com.dragon.read.component.biz.impl.mine.settings
class KmpRootSettingsActivity:android.app.Activity()
""")
        (work / 'HistoryGapMainFixture.kt').write_text("""package com.dragon.read.component.biz.impl.mine.widget
class HongguoMineMainLayout(context:android.content.Context):android.widget.FrameLayout(context)
""")
        (work / 'HistoryGapFrameFixture.kt').write_text("""package com.dragon.read.widget
class BottomTabFrameLayout(context:android.content.Context,attrs:android.util.AttributeSet?):android.widget.FrameLayout(context,attrs) {
 constructor(context:android.content.Context):this(context,null)
}
""")
        (work / 'GlassBarScaleFixture.kt').write_text("""package com.dragon.read.widget
class BottomTabScaleLayout(context:android.content.Context):android.widget.FrameLayout(context)
""")
        (work / 'HistoryGapContainerFixture.kt').write_text("""package com.dragon.read.compose
class TreeLifecycleComposeContainer(context:android.content.Context):android.widget.FrameLayout(context)
""")
        (work / 'HistoryGapSelectionFixture.kt').write_text("""package com.dragon.read.kmp.historytab
class EditState(@JvmField val b:Set<String>,@JvmField val c:Boolean=false,@JvmField val a:Boolean=true)
class EditFlow {
 var current=EditState(emptySet())
 fun getValue():Any=current
}
class OverseasHistoryModel {
 @JvmField val E=EditFlow()
 var deletes=0
 fun B2():List<String> = E.current.b.toList()
 fun l2() { deletes++ }
}
class MineHistoryTabViewModel {
 @JvmField val F=EditFlow()
 var reads=0
 var deletes=0
 fun Y1():List<String> { reads++; return F.current.b.toList() }
 fun L2() { deletes++ }
}
""")
        (work / 'HistoryGapConfirmFixture.kt').write_text("""package com.dragon.read.widget
class ConfirmDialogBuilder(private val context:android.content.Context) {
 interface ActionListener {fun onConfirm();fun onNegative()}
 companion object {var shown:ActionListener?=kotlin.run { null } }
 private lateinit var listener:ActionListener
 fun setTitle(value:String)=this
 fun setConfirmText(value:String)=this
 fun setNegativeText(value:String)=this
 fun setCancelable(value:Boolean)=this
 fun setCancelOutside(value:Boolean)=this
 fun setActionListener(action:ActionListener)=apply {listener=action}
 fun show():android.app.Dialog {
  val dialog=android.app.Dialog(context)
  shown=object:ActionListener {
   override fun onConfirm() { listener.onConfirm();dialog.dismiss() }
   override fun onNegative() { listener.onNegative();dialog.dismiss() }
  }
  dialog.show()
  return dialog
 }
}
""")
        (work / 'HistoryGapFragmentFixture.kt').write_text("""package com.dragon.read.component.biz.impl.bookshelf.minetab
open class HistoryVisibilityFixture {
 fun onInvisible() {}
}
class BookshelfHistoryMineTabFragment(private val page:android.view.View,private val header:android.view.View,private val bottom:android.view.View) {
 fun getView()=page
 fun vh()=header
 fun uh()=bottom
 fun ph() {}
 fun qh() {}
 fun onInvisible() {}
 fun onVisible() {}
 fun onDestroyView() {}
 fun onDetach() {}
}
class BookshelfHistoryMineTabKMPFragment(@JvmField var content:android.view.View):HistoryVisibilityFixture() {
 @JvmField var title:com.dragon.read.compose.TreeLifecycleComposeContainer?=kotlin.run { null }
 @JvmField var bottom:com.dragon.read.compose.TreeLifecycleComposeContainer?=kotlin.run { null }
 val model=com.dragon.read.kmp.historytab.MineHistoryTabViewModel()
 val overseas=com.dragon.read.kmp.historytab.OverseasHistoryModel()
 fun Zg()=overseas
 fun Qi()=model
 fun getView():android.view.View=content
 fun onDestroyView() {}
 fun onVisible() {}
 fun onDetach() {}
 class `observeEditState$1$a`(@JvmField val a:BookshelfHistoryMineTabKMPFragment) {
  fun emit(value:Any, continuation:kotlin.coroutines.Continuation<Any?>?):Any?=value
 }
}
""")
        (work / 'StartupDestinationBottomFixture.kt').write_text("""package com.dragon.read.widget
import android.content.Context
import android.view.View
import android.widget.TextView
import com.dragon.read.rpc.model.BottomTabBarItemType
interface StartupButton {fun type():BottomTabBarItemType;fun getView():View;fun label():TextView?}
class StartupButtonImpl(context:Context,private val kind:BottomTabBarItemType,private val text:String):StartupButton {
 private val view=TextView(context).apply {text=this@StartupButtonImpl.text}
 override fun type()=kind
 override fun getView():View=view
 override fun label()=view
}
class KmpButton(context:Context,private val kind:BottomTabBarItemType,text:String):StartupButton {
 private val view=android.widget.FrameLayout(context)
 private val renderer=h18.a0(text)
 fun B()=renderer
 override fun type()=kind
 override fun getView():View=view
 override fun label():TextView? = null
}
class BottomTabBarLayout(context:Context):android.widget.LinearLayout(context) {
 var kmp=false
 fun getMainTabKmpUiEnabled()=kmp
 val buttons=ArrayList<StartupButton>()
 fun getTabButtonList():List<StartupButton> = buttons
 fun add(type:BottomTabBarItemType,title:String) {val item=if(kmp) KmpButton(context,type,title) else StartupButtonImpl(context,type,title);buttons.add(item);addView(item.getView())}
}
""")
        (work / 'HomeChannelModelFixture.kt').write_text("""package com.dragon.read.model
class BookMallDefaultTabData {
 @JvmField var bookMallTabDataList:List<Any> = emptyList()
 @JvmField var selectIndex=0
 @JvmField var defaultTabType=19
 @JvmField var serverToken="original"
}
class Channel(@JvmField val tabName:String, @JvmField val tabType:Int=0)
""")
        (work / 'HomeChannelCacheFixture.kt').write_text("""package com.dragon.read.component.shortvideo.model
class VideoFeedLandingCacheTabData(
 @JvmField val tabIds:List<Int>, @JvmField val tabNames:List<String>,
 @JvmField val selectIndex:Int, @JvmField val bookMallTabDataList:List<Any>?,
 @JvmField val cacheFrom:String?,
)
""")
        for file_name, package_name, class_name, methods in [
            ('HomeChannelSeriesFixture.kt','com.dragon.read.component.biz.impl.seriesmall','SeriesMallFragment',['Ij','Mh']),
            ('HomeChannelLegacyFixture.kt','com.dragon.read.component.biz.impl','NewVideoMallFragment',['mj','Kh']),
        ]:
            (work / file_name).write_text('package '+package_name+'\nclass '+class_name+'(private val owner:android.app.Activity) {\n' +
                'fun getActivity()=owner\n' + '\n'.join('fun '+name+'(data:com.dragon.read.model.BookMallDefaultTabData) {}' for name in methods) + '\n}')
        (work / 'HomeChannelSeriesFixture.kt').write_text("""package com.dragon.read.component.biz.impl.seriesmall
import android.app.Activity
import com.dragon.read.model.BookMallDefaultTabData
import com.dragon.read.component.biz.impl.seriesmall.pagecomponent.action.SeriesMallTopTabCommitSource
class SeriesMallFragment(private val owner:Activity) {
 @JvmField val t=com.dragon.read.widget.viewpager.CustomScrollViewPager()
 @JvmField val h=com.dragon.read.widget.tab.SlidingTabLayout(owner,t)
 var committed=-1
 fun getActivity()=owner
 fun Ij(data:BookMallDefaultTabData) {}
 fun Mh(data:BookMallDefaultTabData) {}
 fun onCreateContent(inflater:android.view.LayoutInflater,parent:android.view.ViewGroup?,state:android.os.Bundle?):android.view.View=h
 fun Ti(source:SeriesMallTopTabCommitSource,ids:List<Int>,index:Int,one:String?,two:String?,three:String?,model:BookMallDefaultTabData?) {committed=index;t.current=index}
 fun bh(source:SeriesMallTopTabCommitSource,ids:List<Int>,index:Int,one:String?,two:String?,three:String?,model:BookMallDefaultTabData?) {committed=index;t.current=index}
}
""")
        for package_name, class_name in [('in4', 'd3'), ('ed4', 'q2')]:
            (work / ('HomeChannelObserver' + class_name + 'Fixture.kt')).write_text(
                'package ' + package_name + '\nclass ' + class_name + '(val a:com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment) {fun onChanged(data:Any?) {}}')
        (work / 'HomeChannelLaunchFixture.kt').write_text("""package com.dragon.read.base.ssconfig.settings.template
class SeriesLaunchOptV709 {fun b(name:String)=true}
""")
        (work / 'HomeChannelDefaultDataFixture.kt').write_text("""package com.dragon.read.feed.bookmall.subtab
open class BaseBookMallFragment(val type:Int) {
 var usesDefault=false
 fun B()=type
 fun w()=type
 fun kj(value:Boolean) {usesDefault=value}
 fun th(value:Boolean) {usesDefault=value}
}
""")
        for package_name in ['d44','av3']:
            (work / ('HomeChannelFactory' + package_name + 'Fixture.kt')).write_text(
                'package ' + package_name + '\nclass b {companion object { @JvmStatic fun a(host:Any,tab:com.dragon.read.model.Channel,data:Any?,selected:Boolean,items:List<Any>?,extra:Map<String,Any>?):com.dragon.read.feed.bookmall.subtab.BaseBookMallFragment {return com.dragon.read.feed.bookmall.subtab.BaseBookMallFragment(tab.tabType).apply {usesDefault=selected}}}}')
        (work / 'HomeChannelCommitFixture.kt').write_text("""package com.dragon.read.component.biz.impl.seriesmall.pagecomponent.action
enum class SeriesMallTopTabCommitSource {CACHE,RESPONSE}
""")
        (work / 'HomeChannelPagerFixture.kt').write_text("""package com.dragon.read.widget.viewpager
class CustomScrollViewPager(context:android.content.Context=org.robolectric.RuntimeEnvironment.getApplication()):android.widget.FrameLayout(context) {var current=-1;fun getCurrentItem()=current}
""")
        (work / 'HomeChannelTabsFixture.kt').write_text("""package com.dragon.read.widget.tab
import com.dragon.read.widget.viewpager.CustomScrollViewPager
enum class CallType {DEFAULT,CLICK_FOR_SET,CLICK_FOR_SMOOTH,FLIP,IGNORE}
class SlidingTabLayout(context:android.content.Context,val pager:CustomScrollViewPager):android.widget.FrameLayout(context) {
 var labels:List<String> = emptyList()
 var selected=-1
 fun getTitles()=labels
 fun getCurrentTab()=selected
 fun setCurrentTab(index:Int) {u(index,false,false,CallType.DEFAULT)}
 fun u(index:Int,force:Boolean,smooth:Boolean,source:CallType) {selected=index;pager.current=index}
}
""")
        (work / 'HomeChannelHelperFixture.kt').write_text("""package com.dragon.read.component.shortvideo.impl.landingcache
import com.dragon.read.component.shortvideo.model.VideoFeedLandingCacheTabData
open class Cache {fun t():VideoFeedLandingCacheTabData?=kotlin.run { null }}
class VideoFeedLandingCacheHelperV2 {fun t():VideoFeedLandingCacheTabData?=kotlin.run { null }; fun n(data:VideoFeedLandingCacheTabData) {}}
class a {fun t():VideoFeedLandingCacheTabData?=kotlin.run { null }}
class b {fun t():VideoFeedLandingCacheTabData?=kotlin.run { null }}
class e {fun t():VideoFeedLandingCacheTabData?=kotlin.run { null }}
""")
        for file_name, package_name, classes in [
            ('HomeChannelOverseaHelperFixture.kt', 'ww4', ['a', 'b', 't', 'u']),
            ('HomeChannelOverseaSecondFixture.kt', 'vu4', ['k2']),
            ('HomeChannelCnSecondFixture.kt', 'p65', ['l2']),
            ('HomeChannelCnThirdFixture.kt', 'r85', ['j']),
        ]:
            (work / file_name).write_text('package '+package_name+'\n' +
                'import com.dragon.read.component.shortvideo.model.VideoFeedLandingCacheTabData\n' +
                '\n'.join('class '+name+' {fun '+'u'+'():VideoFeedLandingCacheTabData?=kotlin.run { null };fun '+'o'+'(data:VideoFeedLandingCacheTabData) {}}'
                            for name in classes))
        (work / 'CatalogViewFixture.kt').write_text("""package com.dragon.read.component.shortvideo.impl.bottombar.view
class BottomRelateSeriesView(context:android.content.Context):android.widget.FrameLayout(context) {
 var snapshot="vid=first"
 fun d(data:y15.b) {}
 fun f(data:y15.b,check:Boolean)=check
 fun n(data:y15.b) {}
 fun d(data:aq4.b) {}
 fun a(data:aq4.b) {}
 fun getBottomBarLogInfo()=snapshot
}
""")
        (work / 'CatalogCnDataFixture.kt').write_text('package y15\nclass b')
        (work / 'CatalogOverseaDataFixture.kt').write_text('package aq4\nclass b')
        (work / 'CatalogControllerFixture.kt').write_text("""package com.dragon.read.component.shortvideo.impl.inject.view
class w0 {
 @JvmField val e=Video()
 fun W0(reason:String) {}
 class Video {
  @JvmField val seriesId="catalog-series"
  @JvmField val vid="catalog-vid"
 }
}
""")
        (work / 'NativeTitleFixture.kt').write_text("""package com.dragon.read.component.seriessdk.ui.titlebar
open class CommonTitleBar(context:android.content.Context):android.widget.FrameLayout(context)
""")
        (work / 'LogUtil.kt').write_text('''package xyz.kejiyu.hongguo
object LogUtil {
fun debug(text:String) {}
    fun error(message:String,error:Throwable?) { if(error!=null)throw AssertionError(message,error) else records.add(message) }
    fun warn(message:String) { if(message.startsWith("历史")) println(message) }
    val records=ArrayList<String>()
    fun info(message:String) { records.add(message) }
    fun incr(key:String) {}
}
''')
        (work / 'PreplayApi.kt').write_text("""package io.github.libxposed.api
interface XposedInterface {
    enum class ExceptionMode { PROTECTIVE }
    fun interface Hooker { fun intercept(chain:Chain):Any? }
    interface Chain {
        val thisObject:Any
        val args:List<Any?>
        fun getArg(index:Int):Any?=args[index]
        fun proceed():Any?
        fun proceed(args:Array<Any?>):Any?=proceed()
    }
}
""")
        (work / 'BuildConfig.kt').write_text('''package xyz.kejiyu.hongguo
object BuildConfig {const val VERSION_NAME="1.0.8";const val VERSION_CODE=20261206;const val DIAGNOSTIC_BUILD_ID="test-diagnostic-build"}
''')
        (work / 'LaunchArgs.kt').write_text('''package com.dragon.read.component.shortvideo.api.model
class PageRecorder {val values=HashMap<String,java.io.Serializable>();fun getParam(name:String):java.io.Serializable?=values[name]}
class ShortSeriesLaunchArgs {
 @JvmField var context:android.content.Context?=kotlin.run { null }
 @JvmField var seriesId="series"
 @JvmField var isAutoEnter=false
 @JvmField var pageRecorder:PageRecorder?=PageRecorder()
}
''')
        (work / 'LaunchService.kt').write_text('''package com.dragon.read.component.shortvideo.impl
class NsShortVideoImpl {fun openShortSeriesActivity(args:com.dragon.read.component.shortvideo.api.model.ShortSeriesLaunchArgs) {}}
''')

        (work / 'PugcModelsFixture.kt').write_text("""package com.dragon.read.component.shortvideo.data.ugc
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData
open class SaaSUgcPostData:SaasVideoData()
class SaaSSeriesUgcPostData:SaaSUgcPostData()
open class SaaSUgcPostDataWrapper(@JvmField val data:SaaSUgcPostData=SaaSUgcPostData()) {
 fun getVideoData():SaasVideoData=data
}
class SaaSSeriesUgcPostDataWrapper:SaaSUgcPostDataWrapper()
""")
        (work / 'FeedRequestFixture.kt').write_text('package com.dragon.read.component.shortvideo.data.saas.rpcmodel\nclass SaasClientReqType')
        (work / 'FeedStartupFixture.kt').write_text("""package com.dragon.read.component.shortvideo.impl.feedtab
import android.content.Context
import android.view.View
import com.dragon.read.component.shortvideo.data.saas.rpcmodel.SaasClientReqType
open class VideoFeedTabFragmentImpl {
 @JvmField var p:FeedTabDataStrategyAgency?=kotlin.run { null }
 @JvmField var context:Context?=kotlin.run { null }
 @JvmField var view:View?=kotlin.run { null }
 @JvmField var firstItems:List<Any?> = emptyList()
 @JvmField var firstPosition:Int?=kotlin.run { null }
 @JvmField var rendered=ArrayList<Any?>()
 @JvmField var loads=0
 fun getContext():Context?=context
 fun getView():View?=view
 fun first(position:Int?,items:List<Any?>) { firstPosition=position;firstItems=items;rendered.addAll(items) }
 fun Vi(items:List<Any?>) { rendered.addAll(items) }
 fun eh(items:List<Any?>) { rendered.addAll(items) }
 fun deep(position:Int,append:Boolean,head:List<Any?>,tail:List<Any?>) { rendered.addAll(head+tail) }
 fun loadMore(first:String,second:String,third:String) { loads++ }
}
class FeedTabDataStrategyAgency {
 @JvmField var b:VideoFeedTabFragmentImpl?=kotlin.run { null }
 @JvmField var size=0
 fun refresh(items:List<Any?>,request:SaasClientReqType,mode:Int,callback:()->Unit) { callback() }
 fun M4(success:Boolean) {}
 fun B3(success:Boolean) {}
 fun O4() {}
 fun D3() {}
 fun V3()=""
 fun b4()=""
 fun X3()=""
 fun T2()=""
 fun Z2()=""
 fun V2()=""
 fun R3():Int=size
 fun Q2():Int=size
}
class VideoFeedTabFragmentImpl75164 {
 @JvmField var p:FeedTabDataStrategyAgency75164?=kotlin.run { null }
 @JvmField var context:Context?=kotlin.run { null }
 @JvmField var view:View?=kotlin.run { null }
 @JvmField var firstItems:List<Any?> = emptyList()
 @JvmField var firstPosition:Int?=kotlin.run { null }
 @JvmField var rendered=ArrayList<Any?>()
 @JvmField var loads=0
 fun getContext():Context?=context
 fun getView():View?=view
 fun bj(position:Int?,items:List<Any?>) { firstPosition=position;firstItems=items;rendered.addAll(items) }
 fun Vi(items:List<Any?>) { bj(kotlin.run { null },items) }
 fun Wi(items:List<Any?>) { rendered.addAll(items) }
 fun Xi(items:List<Any?>,request:SaasClientReqType,mode:Int,callback:()->Unit) { callback() }
 fun aj(position:Int,append:Boolean,head:List<Any?>,tail:List<Any?>) { rendered.addAll(head+tail) }
 fun N6(first:String,second:String,third:String) { loads++ }
}
class FeedTabDataStrategyAgency75164 {
 @JvmField var b:VideoFeedTabFragmentImpl75164?=kotlin.run { null }
 @JvmField var size=0
 @JvmField var completed=0
 @JvmField var synced=0
 fun u4(items:List<Any?>,request:SaasClientReqType,mode:Int,callback:()->Unit) { callback() }
 fun L4(success:Boolean) { completed++ }
 fun M4() {}
 fun N4() { synced++ }
 fun O4(index:Int) {}
 fun V3()="v3"
 fun b4()="b4"
 fun X3()="x3"
 fun R3():Int=size
}
""")
        (work / 'Feed75232Fixture.kt').write_text("""package com.dragon.read.component.shortvideo.impl.feedtab75232
import android.content.Context
import android.view.View
import com.dragon.read.component.shortvideo.data.saas.rpcmodel.SaasClientReqType
open class VideoFeedTabFragmentImpl {
 @JvmField var p:FeedTabDataStrategyAgency?=kotlin.run { null }
 @JvmField var context:Context?=kotlin.run { null }
 @JvmField var view:View?=kotlin.run { null }
 @JvmField var firstItems:List<Any?> = emptyList()
 @JvmField var firstPosition:Int?=kotlin.run { null }
 @JvmField var rendered=ArrayList<Any?>()
 @JvmField var loads=0
 fun getContext():Context?=context
 fun getView():View?=view
 fun dj(position:Int?,items:List<Any?>) { firstPosition=position;firstItems=items;rendered.addAll(items) }
 fun Yi(items:List<Any?>) { rendered.addAll(items) }
 fun b7(first:String,second:String,third:String) { loads++ }
 fun cj(position:Int,append:Boolean,head:List<Any?>,tail:List<Any?>) { rendered.addAll(head+tail) }
}
class FeedTabDataStrategyAgency {
 @JvmField var b:VideoFeedTabFragmentImpl?=kotlin.run { null }
 @JvmField var size=0
 @JvmField var completed=0
 @JvmField var synced=0
 fun w4(items:List<Any?>,request:SaasClientReqType,mode:Int,callback:()->Unit) { callback() }
 fun N4(success:Boolean) { completed++ }
 fun O4() { synced++ }
 fun M4(index:Int) {}
 fun R3():Int=size
 fun W3()="w3"
 fun d4()="d4"
 fun Z3()="z3"
}
""")
        (work / 'MainHook.kt').write_text("""package xyz.kejiyu.hongguo
import java.lang.reflect.Method
import io.github.libxposed.api.XposedInterface
class MainHook {
    val hooks=LinkedHashMap<Method,XposedInterface.Hooker>()
    val rejected=HashSet<String>()
    val constructors=LinkedHashMap<java.lang.reflect.Constructor<*>,XposedInterface.Hooker>()
    val deoptimized=HashSet<java.lang.reflect.Executable>()
    fun hook(method:java.lang.reflect.Constructor<*>):ConstructorBuilder {
        if(method.name in rejected)throw IllegalStateException("simulated registration failure")
        return ConstructorBuilder(method)
    }
    inner class ConstructorBuilder(val method:java.lang.reflect.Constructor<*>) {
        fun setId(value:String)=this
        fun setExceptionMode(value:XposedInterface.ExceptionMode)=this
        fun intercept(hooker:XposedInterface.Hooker) { constructors[method]=hooker }
    }
    fun deoptimize(method:java.lang.reflect.Executable):Boolean {deoptimized.add(method);return true}
    fun hook(method:Method):Builder {
        if(method.name in rejected)throw IllegalStateException("simulated registration failure")
        return Builder(method)
    }
    inner class Builder(val method:Method) {
        fun setId(value:String)=this
        fun setExceptionMode(value:XposedInterface.ExceptionMode)=this
        fun intercept(hooker:XposedInterface.Hooker) { hooks[method]=hooker }
    }
}
""")
        (work / 'NativePreplayService.kt').write_text("""package com.dragon.read.component.shortvideo.api
open class NsShortVideoApi {
    companion object { @JvmField val IMPL=Service() }
    open fun getVideoFeedFastPlayManager():Any=Any()
    class Service:NsShortVideoApi() {
        @JvmField var manager:Any=Any()
        override fun getVideoFeedFastPlayManager():Any=manager
    }
}
""")
        (work / 'HistoryFixture.kt').write_text("""package com.dragon.read.component.shortvideo.impl.videorecod
interface HistoryProvider { fun getVideoData():com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData }
interface HistoryInput {fun getDataProvider():HistoryProvider}
class RecordDataManager {
 @JvmField var playWrites=0
 @JvmField var pauseWrites=0
 @JvmField val existing=ArrayList<String>()
 fun insertVideoRecordOnPlay(input:HistoryInput,a:Boolean,b:Boolean) {playWrites++}
 fun insertVideoRecordOnPause(input:HistoryInput) {pauseWrites++}
}
""")
        (work / 'SaasVideoData.kt').write_text('''package com.dragon.read.component.shortvideo.data.saas.video
open class SaasVideoData(@JvmField var seriesId:String="series",@JvmField var vid:String="startup-current",@JvmField var postId:String="") {
 @JvmField var contentType:Any?=kotlin.run { null }
 @JvmField var categorySchema:List<Any> = emptyList()
 @JvmField var subTitleList:List<Any> = emptyList()
 @JvmField var secondaryInfoList:List<Any> = emptyList()
}
''')
        (work / 'TTVideoEngine.kt').write_text("""package com.ss.ttvideoengine
interface VideoEngineCallback
class TTVideoEngine {
@JvmField var state=1
@JvmField var vid="v02-stream-startup"
@JvmField var pauseCalls=0
@JvmField var muted=false
@JvmField var muteWrites=0
@JvmField var asyncMute=false
private val muteQueue=java.util.ArrayDeque<Boolean>()
fun isMute():Boolean=muted
fun setIsMute(value:Boolean){muteWrites++;if(asyncMute)muteQueue.addLast(value) else muted=value}
fun drainMute(){while(muteQueue.isNotEmpty())muted=muteQueue.removeFirst()}
@JvmField var prepared=true
@JvmField var position=0
fun isPrepared():Boolean=prepared
fun getCurrentPlaybackTime():Int=position
fun play(){state=1}
fun pause(){state=2;pauseCalls++}
fun getPlaybackState():Int=state
fun getVideoID():String=vid
fun getCurrentPlayPath():String=""
fun setVideoEngineCallback(callback:VideoEngineCallback?){}
}
""")
        (work / 'SolidRoundFixture.kt').write_text("""package com.dragon.read.component.shortvideo.impl.v2.view.holder
class RoundFrameLayout(ctx:android.content.Context):android.widget.FrameLayout(ctx) {
 public override fun onMeasure(w:Int,h:Int){super.onMeasure(w,h)}
 public override fun onAttachedToWindow(){super.onAttachedToWindow()}
 public override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int){super.onLayout(changed,l,t,r,b)}
}
""")
        (work / 'SolidHolderFixture.kt').write_text("""package fixture
open class HolderBase(@JvmField val itemView:android.view.View) {
 fun bind(data:com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData){}
}
""")
        for name, text in {
            'FullscreenNative.kt': """package com.dragon.read.component.shortvideo.impl.fullscreen
class ShortSeriesLandActivity:android.app.Activity() {override fun getPackageName()="com.phoenix.read"}
class u0 {
 @JvmField var a=false
 companion object {@JvmField val state=u0()}
}
class `u0$a` {companion object {@JvmStatic fun a()=u0.state}}
class s1(root:android.view.View):com.dragon.read.component.shortvideo.impl.v2.view.holder.a(root) {
 @JvmField var blocked=false
 @JvmField var resizePrepared=false
 @JvmField val resizeEvents=java.util.ArrayList<String>()
 fun Pg(info:com.dragon.read.widget.dialog.AdaptedToDialogInfo){resizePrepared=true;resizeEvents.add("prepare")}
 fun B0(show:Boolean){resizeEvents.add("show")}
 fun L6(progress:Float,info:com.dragon.read.widget.dialog.AdaptedToDialogInfo?){
  if(!resizePrepared||info==kotlin.run { null })return
  val fraction=progress.coerceIn(0f,1f)
  renderer.scaleX=1f+(0.6f-1f)*fraction
  renderer.scaleY=renderer.scaleX
  renderer.translationX=-getRootView().width*0.2f*fraction
  resizeEvents.add("progress")
 }
 fun E0(info:com.dragon.read.widget.dialog.AdaptedToDialogInfo?){
  if(!resizePrepared)return
  resizePrepared=false;renderer.scaleX=1f;renderer.scaleY=1f;renderer.translationX=0f
  resizeEvents.add("dismiss")
 }
 fun F3()=blocked
 fun onBind(value:Any?,position:Int){}
 fun onAppear(){}
 fun release(){}
}
""",
            'FullscreenBase.kt': """package com.dragon.read.component.shortvideo.impl.v2.view.holder
open class a(private val root:android.view.View):dy4.i {
 @JvmField val renderer=android.view.View(root.context).also {
  (root as android.view.ViewGroup).addView(it,android.widget.FrameLayout.LayoutParams(-1,-1))
 }
 @JvmField var i:fy4.a?=pv4.a(root.context as android.app.Activity)
 @JvmField var k=com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData()
 @JvmField var calls=0
 @JvmField var event=""
 @JvmField var fail=false
 @JvmField var onRequest:(()->Unit)?=kotlin.run { null }
 fun getRootView()=root
 fun e():com.dragon.read.component.shortvideo.data.saas.video.SaasVideoDetailModel?=kotlin.run { null }
 fun h():com.dragon.read.component.shortvideo.data.ugc.AlbumDetailModel?=kotlin.run { null }
 fun G(bundle:android.os.Bundle,name:String){event=name}

}
""",
            'FullscreenRegistry.kt': """package fy4
interface a
class b(private val type:com.dragon.read.component.shortvideo.api.docker.viewmamanager.HandlerStyleType){fun getType()=type}
""",
            'FullscreenRegistryImpl.kt': """package pv4
class a(activity:android.app.Activity):fy4.a {
 @JvmField var a=kv4.b(activity)
 @JvmField var g:o05.d?=kotlin.run { null }
 fun l(bundle:android.os.Bundle,event:String){}
 fun z2()=fy4.b(com.dragon.read.component.shortvideo.api.docker.viewmamanager.HandlerStyleType.Special)
}
""",
            'FullscreenProvider.kt': """package o05
interface d {fun getVideoData():com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData}
""",
            'FullscreenBiz.kt': """package kv4
class b(activity:android.app.Activity) {
 @JvmField var helper:com.dragon.read.component.shortvideo.impl.rightview.comment.ICommentDialogHelperApi?=
   com.dragon.read.component.shortvideo.impl.rightview.comment.CommentDialogHelper(this,activity)
 fun w(type:Class<*>):Any?=helper?.takeIf {type.isInstance(it)}
}
""",
            'FullscreenHelper.kt': """package com.dragon.read.component.shortvideo.impl.rightview.comment
interface ICommentDialogHelperApi {fun isCommentDialogShowing():Boolean}
class CommentDialogHelper(@JvmField var bizContext:kv4.b,@JvmField var activity:android.app.Activity):ICommentDialogHelperApi {
 @JvmField var commentDialog:android.app.Dialog?=kotlin.run { null }
 @JvmField var calls=0
 @JvmField var disabled=false
 @JvmField var lastData:com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData?=kotlin.run { null }
 @JvmField var landscape=false
 @JvmField var curRightView:Any?=kotlin.run { null }
 @JvmField var viewModel:com.dragon.community.kmp_video_comment.VideoCommentListViewModel?=kotlin.run { null }
 @JvmField var lastSource=""
 @JvmField var listedComments:List<String> = emptyList()
 @JvmField var nativeDispatcher:((java.lang.reflect.Method,Any,List<Any?>,()->Any?)->Any?)?=kotlin.run { null }
 fun onShowCommentDialog(data:com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData,callback:b?,land:Boolean) {
  show(data,land,callback)
 }
 override fun isCommentDialogShowing()=commentDialog?.isShowing==true
 fun show(data:com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData,land:Boolean,callback:b?=kotlin.run { null }) {
  calls++;lastData=data;landscape=land
  listedComments=if(curRightView is com.dragon.read.component.shortvideo.impl.rightview.ShortSeriesRightView)
   listOf("native-comment-1","native-comment-2") else emptyList()
  viewModel=com.dragon.community.kmp_video_comment.VideoCommentListViewModel(uv2.c(data.seriesId,data.vid),nativeDispatcher)
  if(disabled)return
  commentDialog=android.app.Dialog(activity).also {
   it.setContentView(CommentList(activity,viewModel!!.a))
   it.setOnShowListener {
    callback?.onShow()
    com.dragon.read.widget.dialog.h.j(1f,activity.hashCode())
    if(listedComments.isEmpty())viewModel?.autoEmpty()
   }
   it.setOnDismissListener {callback?.onDismiss()}
   it.show()
  }
 }
 class CommentList(context:android.content.Context,private val param:uv2.c):android.widget.FrameLayout(context) {
  fun getKmpVideoListParam()=param
 }
 interface b {fun onShow();fun onDismiss()}
}
class a {
 companion object {
  @JvmField val a=a()
  @JvmStatic fun request(owner:a,source:String,secondary:seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfo?,
   map:Map<*,*>,position:Long?,text:String?,user:com.dragon.read.saas.ugc.model.UgcUserInfo?,time:Long,list:List<*>?,
   activity:android.app.Activity,provider:o05.d,detail:com.dragon.read.component.shortvideo.data.saas.video.SaasVideoDetailModel?,
   album:com.dragon.read.component.shortvideo.data.ugc.AlbumDetailModel?,data:com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData,
   right:w95.d0?,holder:dy4.i,helper:ICommentDialogHelperApi,
   style:com.dragon.read.component.shortvideo.api.docker.viewmamanager.HandlerStyleType?,landscape:Boolean,
   callback:CommentDialogHelper.b?,clean:Boolean,extra:Map<*,*>?,mask:Int) {
    val page=holder as com.dragon.read.component.shortvideo.impl.v2.view.holder.a
    page.calls++
    if(page.fail)throw IllegalStateException("native failure")
    check(mask==0&&landscape&&!clean&&right===kotlin.run { null })
    check(data===provider.getVideoData())
    check((helper as CommentDialogHelper).activity===activity)
    helper.onShowCommentDialog(data,callback,landscape)
    page.onRequest?.invoke()
  }
 }
}
""",
            'FullscreenNativeButton.kt': """package j65
class e(ctx:android.content.Context,@JvmField var a:kv4.b,@JvmField var b:dy4.i,@JvmField var e:o05.d?):android.widget.FrameLayout(ctx) {
 @JvmField var d:android.view.View=android.view.View(ctx)
 @JvmField var nativeClicks=0
 @JvmField var showCallbacks=0
 @JvmField var dismissCallbacks=0
 @JvmField var scaleNotified=false
 @JvmField var onNativeOpen:(()->Unit)?=kotlin.run { null }
 init {addView(d)}
 companion object {
  @JvmStatic fun b(component:e,view:android.view.View) {
   check(view===component.d)
   component.nativeClicks++
   val holder=component.b as com.dragon.read.component.shortvideo.impl.fullscreen.s1
   val page=holder as com.dragon.read.component.shortvideo.impl.v2.view.holder.a
   page.calls++
   if(page.fail)throw IllegalStateException("native click failure")
   val data=component.e?.getVideoData()?:return
   val helper=component.a.helper as? com.dragon.read.component.shortvideo.impl.rightview.comment.CommentDialogHelper?:return
   helper.lastSource="legacy"
   val callback=object:com.dragon.read.component.shortvideo.impl.rightview.comment.CommentDialogHelper.b {
    override fun onShow(){component.showCallbacks++;com.dragon.read.widget.dialog.h.l(helper.activity.hashCode());component.scaleNotified=holder.resizePrepared}
    override fun onDismiss(){component.dismissCallbacks++;com.dragon.read.widget.dialog.h.g(helper.activity.hashCode());component.scaleNotified=false}
   }
   val method=helper.javaClass.getMethod("onShowCommentDialog",data.javaClass,
    com.dragon.read.component.shortvideo.impl.rightview.comment.CommentDialogHelper.b::class.java,Boolean::class.javaPrimitiveType)
   val invoke={helper.onShowCommentDialog(data,callback,true);kotlin.run { null }}
   if(helper.nativeDispatcher==kotlin.run { null })invoke() else helper.nativeDispatcher!!.invoke(method,helper,listOf(data,callback,true),invoke)
   if(!helper.disabled)com.dragon.read.widget.dialog.h.a(holder,helper.activity.hashCode())
   component.onNativeOpen?.invoke()
   page.onRequest?.invoke()
  }
 }
}
""",
            'FullscreenResize.kt': """package com.dragon.read.widget.dialog
class AdaptedToDialogInfo
object h {
 private val pages=java.util.HashMap<Int,com.dragon.read.component.shortvideo.impl.fullscreen.s1>()
 private val infos=java.util.HashMap<Int,AdaptedToDialogInfo>()
 fun a(holder:com.dragon.read.component.shortvideo.impl.fullscreen.s1,owner:Int){
  pages[owner]=holder
  val info=AdaptedToDialogInfo();infos[owner]=info;holder.Pg(info)
 }
 fun l(owner:Int){pages[owner]?.B0(true)}
 fun j(progress:Float,owner:Int){pages[owner]?.L6(progress,infos[owner])}
 fun g(owner:Int){pages.remove(owner)?.E0(infos.remove(owner))}
 fun reset(){pages.clear();infos.clear()}
}
""",
            'FullscreenSelectedRight.kt': """package com.dragon.read.component.shortvideo.impl.rightview
class ShortSeriesRightView(@JvmField val c:android.widget.FrameLayout,@JvmField var e:dy4.i,@JvmField var f:kv4.b,@JvmField var w:o05.d?,
 @JvmField var r:com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData) {
 @JvmField var n:com.dragon.read.component.shortvideo.ssbiz.rightinteraction.comment.ui.a=CommentHandle(c.context)
 class CommentHandle(context:android.content.Context):com.dragon.read.component.shortvideo.ssbiz.rightinteraction.comment.ui.a {
  val view=CommentView(context)
  override fun asView():android.view.View=view
 }
 class CommentView(context:android.content.Context):android.view.View(context) {
  var action:(()->Unit)?=kotlin.run { null }
  private var callback:kotlin.jvm.functions.Function0<Any?>?=kotlin.run { null }
  fun getOnClick():kotlin.jvm.functions.Function0<Any?>? {
   if(callback==kotlin.run { null }&&action!=kotlin.run { null })callback=object:kotlin.jvm.functions.Function0<Any?>{override fun invoke():Any?{action?.invoke();return kotlin.run { null }}}
   return callback
  }
 }
}
""",
            'FullscreenSelectedHandle.kt': """package com.dragon.read.component.shortvideo.ssbiz.rightinteraction.comment.ui
interface a {fun asView():android.view.View}
""",
            'FullscreenVmParam.kt': """package uv2
class c(@JvmField var a:String,@JvmField var b:String)
""",
            'FullscreenViewModel.kt': """package com.dragon.community.kmp_video_comment
class VideoCommentListViewModel(@JvmField var a:uv2.c,private val dispatcher:((java.lang.reflect.Method,Any,List<Any?>,()->Any?)->Any?)?) {
 @JvmField var editorCalls=0
 fun k2(){O2()}
 fun O2():Boolean{editorCalls++;return true}
 fun autoEmpty(){
  val method=javaClass.getMethod("k2")
  val original={k2();kotlin.run { null }}
  if(dispatcher==kotlin.run { null })original() else dispatcher!!.invoke(method,this,emptyList(),original)
 }
}
""",
            'FullscreenDetail.kt': """package com.dragon.read.component.shortvideo.data.saas.video
class SaasVideoDetailModel
""",
            'FullscreenAlbum.kt': """package com.dragon.read.component.shortvideo.data.ugc
class AlbumDetailModel
""",
            'FullscreenHolderApi.kt': """package dy4
interface i
""",
            'FullscreenRightApi.kt': """package w95
interface d0
""",
            'FullscreenUser.kt': """package com.dragon.read.saas.ugc.model
class UgcUserInfo
""",
            'FullscreenStyle.kt': """package com.dragon.read.component.shortvideo.api.docker.viewmamanager
@Suppress("EnumEntryName")
enum class HandlerStyleType {Inner,Outer,Special,Others}
""",
            'FullscreenProgressPinPager.kt': """package androidx.viewpager2.widget
class ViewPager2(ctx:android.content.Context):android.widget.FrameLayout(ctx) {var orientation=1;var currentItem=3;var scrollState=0}
""",
            'FullscreenLegacyMask.kt': """package com.dragon.read.component.shortvideo.impl.shortserieslayer.c
class a(ctx:android.content.Context):android.widget.FrameLayout(ctx)
""",
            'FullscreenLegacyData.kt': """package com.dragon.read.video
class VideoData
""",
            'FullscreenLegacyHolder.kt': """package com.dragon.read.component.shortvideo.impl.v2.view.holder
class c(@JvmField val itemView:android.view.View) {
 fun a(data:com.dragon.read.video.VideoData,model:com.dragon.read.component.shortvideo.api.model.m,detail:com.dragon.read.pages.video.a.a){}
 fun a(state:Any,number:Int){}
}
""",
            'FullscreenLegacyModel.kt': """package com.dragon.read.component.shortvideo.api.model
class m
""",
            'FullscreenLegacyDetail.kt': """package com.dragon.read.pages.video.a
class a
""",
            'FullscreenProgressPinBar.kt':  """package fixture
open class Track(ctx:android.content.Context):android.view.View(ctx)
class LegacyTrack(ctx:android.content.Context):Track(ctx)
class ProgressLayer(ctx:android.content.Context):android.widget.FrameLayout(ctx)
""",
            'FullscreenScroll.kt': """package androidx.recyclerview.widget
class RecyclerView(ctx:android.content.Context):android.widget.FrameLayout(ctx) {
 @JvmField var state=0
 fun getScrollState()=state
 var pending=false
 fun hasPendingAdapterUpdates()=pending
 fun isComputingLayout()=false
 fun getChildAdapterPosition(child:android.view.View)=indexOfChild(child)+3
 var shifts=0
 override fun scrollBy(dx:Int,dy:Int){shifts++;for(i in 0 until childCount)getChildAt(i).offsetTopAndBottom(-dy)}
}
""",
        }.items():
            (work / name).write_text(text)
        dependencies = (work / 'classpath.txt').read_text().split(':')
        for index, value in enumerate(dependencies):
            if value.endswith('.aar'):
                output = work / (Path(value).stem + '-classes.jar')
                with zipfile.ZipFile(value) as archive:
                    output.write_bytes(archive.read('classes.jar'))
                dependencies[index] = str(output)
        stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.1.0')
        classpath = ':'.join(dependencies + [stdlib])
        compiler = ':'.join([
            jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.1.0'), stdlib,
            jar('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.1.0'),
            jar('org.jetbrains.kotlin', 'kotlin-daemon-embeddable', '2.1.0'),
            jar('org.jetbrains.intellij.deps', 'trove4j', '1.0.20200330'),
            jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.6.4'),
            jar('org.jetbrains', 'annotations', '13.0'),
        ])
        ad_activities = []
        for package, name in [('com.dragon.read.ad.openingscreenad', 'OpeningScreenADActivity'),
                              ('com.dragon.read.ad.dark.ui', 'AdLandingActivity'),
                              ('com.dragon.read.ad.immersive', 'ImmersiveActivity')]:
            fixture = work / (name + '.kt')
            fixture.write_text('package ' + package + '\nclass ' + name +
                               ':xyz.kejiyu.hongguo.hooks.AdSlotFixtureActivity() {\n' +
                               'override fun onCreate(state:android.os.Bundle?) {' +
                               'dispatchCreate(state) { super.onCreate(state) }}\n}\n')
            ad_activities.append(fixture)
        (work / 'DanmakuConfigFixture.kt').write_text("""package bx2
class d1 {
 companion object {
  @JvmField val F:Lazy<Int> = lazy {30}
  @JvmField val E:Lazy<Int> = lazy {1}
  @JvmStatic fun k()=F.value
  @JvmStatic fun l()=E.value
 }
}
""")
        (work / 'DanmakuEditorFixture.kt').write_text("""package com.dragon.community.kmp.publish.ui
open class l3 {@JvmField var b=30}
""")
        (work / 'DanmakuModelFixture.kt').write_text("""package com.dragon.community.kmp_video_danmaku.publish
class a(limit:Int):com.dragon.community.kmp.publish.ui.l3() {
 @JvmField val N=limit
 init {b=limit}
 fun g()=N
}
class k(val maximum:Int)
""")
        (work / 'DanmakuMessageFixture.kt').write_text("""package mp2
class a {
 companion object {@JvmStatic fun a()=com.dragon.community.kmp_video_danmaku.publish.k(bx2.d1.k())}
}
""")
        (work / 'DanmakuLegacyFixture.kt').write_text("""package qo6
class a {fun d()=30}
""")
        files = ad_activities + [*work.glob('Danmaku*Fixture.kt'), source / 'hooks/DanmakuLimit.kt',
                 root / 'tools/panel_ui_tests/DanmakuLimitTest.kt', source / 'hooks/AdSlotBlock.kt', root / 'tools/panel_ui_tests/AdSlotBlockTest.kt', source / 'hooks/CouponPopupBlock.kt', root / 'tools/panel_ui_tests/CouponPopupBlockTest.kt',
                 work / 'CoreFeatureDefaultsFixture.kt', root / 'tools/panel_ui_tests/CoreFeatureDefaultsTest.kt', work / 'BuildConfig.kt', work / 'LaunchArgs.kt', work / 'LaunchService.kt',
                 source / 'HostCrashDiagnostics.kt', source / 'HostCrashStore.kt', source / 'HostCrashReporter.kt', source / 'hooks/StartupManualPlayback.kt',
                 source / 'hooks/CrashTest.kt', root / 'tools/panel_ui_tests/CrashTestTest.kt',
                 source / 'hooks/CrashDialogs.kt', root / 'tools/panel_ui_tests/CrashDialogsTest.kt',
                 root / 'tools/panel_ui_tests/HostCrashTest.kt',
                 source / 'hooks/RightBindingRecovery.kt', source / 'hooks/NativeContentLoadScope.kt',
                 work / 'Hooks.kt', work / 'LogUtil.kt',
                 source / 'hooks/PugcFilter.kt', source / 'hooks/PugcHostContract.kt',
                 work / 'FeedStartupFixture.kt', work / 'Feed75232Fixture.kt', work / 'FeedRequestFixture.kt', work / 'PugcModelsFixture.kt', root / 'tools/panel_ui_tests/FeedStartupFilterTest.kt',
                 root / 'tools/panel_ui_tests/StartupHistoryTest.kt', work / 'HistoryFixture.kt', source / 'hooks/StartupHistory.kt', source / 'hooks/StartupPlaybackEditor.kt', root / 'tools/panel_ui_tests/AutoCloseTest.kt', source / 'hooks/AutoClosePolicy.kt', source / 'hooks/AutoClose.kt', source / 'hooks/AutoCloseBar.kt', source / 'hooks/AutoCloseStatusText.kt', source / 'hooks/AutoCloseEditor.kt', source / 'hooks/AutoCloseEndDialog.kt', root / 'tools/panel_ui_tests/PanelUiTest.kt', root / 'tools/panel_ui_tests/HomeHeaderTest.kt', *work.glob('Header*.kt'), source / 'hooks/NativeStatusBarState.kt', source / 'hooks/StatusScreenPolicy.kt', source / 'hooks/StatusScreenRules.kt', source / 'hooks/StatusScreenEditor.kt', root / 'tools/panel_ui_tests/StatusScreenTest.kt', root / 'tools/panel_ui_tests/NativeStatusBarOverlayTest.kt', *work.glob('StatusScreen*Fixture.kt'), source / 'hooks/PauseTopInsets.kt', source / 'hooks/FullscreenStatusPolicy.kt', root / 'tools/panel_ui_tests/PauseTopInsetsTest.kt', root / 'tools/panel_ui_tests/SeriesEntryLayoutTest.kt', root / 'tools/panel_ui_tests/ViewportStabilityTest.kt', root / 'tools/panel_ui_tests/LegacyBottomLayoutTest.kt', root / 'tools/panel_ui_tests/HistoryEditLayoutTest.kt', source / 'hooks/HistoryEditLayout.kt', source / 'hooks/HistoryEditDelete.kt', source / 'hooks/HistoryTrashView.kt', *work.glob('HistoryGap*Fixture.kt'), source / 'hooks/CnSeriesBottomReserve.kt', work / 'ReserveRootFixture.kt', work / 'LegacyBottomFixture.kt', work / 'LegacyPullFixture.kt',  work / 'ReserveGestureFixture.kt', work / 'NativeTitleFixture.kt', source / 'hooks/StatusBarContrast.kt', root / 'tools/panel_ui_tests/StatusBarContrastTest.kt', source / 'hooks/PanelComponents.kt', source / 'hooks/ShareVideoEntry.kt', source / 'hooks/ShareDownloadFlow.kt', source / 'hooks/CencVideo.kt', source / 'hooks/ShareDownloadQuality.kt', root / 'tools/panel_ui_tests/ShareVideoEntryTest.kt', source / 'hooks/ShareDownloadPlan.kt', source / 'hooks/CatalogDiagnostics.kt', root / 'tools/panel_ui_tests/CatalogDiagnosticsTest.kt', root / 'tools/panel_ui_tests/FeedTagMetadataTest.kt', root / 'tools/autoquery_audit_tests/NativeSecondaryInfo.kt', *work.glob('Catalog*Fixture.kt'), source / 'hooks/FeedTagPolicy.kt', source / 'hooks/FeedTagRegistry.kt', source / 'hooks/FeedVideoTypePolicy.kt', source / 'hooks/FeedContentFilterPolicy.kt', source / 'hooks/PugcFilterPolicy.kt', source / 'hooks/FeedTagEditor.kt', source / 'hooks/FeedVideoTypeEditor.kt', root / 'tools/panel_ui_tests/FeedFilterEditorTest.kt', source / 'hooks/HomeChannelPolicy.kt', source / 'hooks/HomeChannelSource.kt', source / 'hooks/StartupDestinationStore.kt', source / 'hooks/StartupNavigation.kt', source / 'hooks/StartupDestinationEditor.kt', root / 'tools/panel_ui_tests/StartupDestinationTest.kt', *work.glob('StartupDestination*Fixture.kt'), root / 'tools/panel_ui_tests/HomeChannelSourceTest.kt', *work.glob('HomeChannel*Fixture.kt'), source / 'hooks/WebDavClient.kt', source / 'hooks/WebDavBackupStore.kt', source / 'hooks/WebDavBackup.kt', source / 'hooks/WebDavBackupEditor.kt', source / 'hooks/WebDavAutoBackup.kt', source / 'hooks/WebDavAutoBackupEditor.kt', source / 'hooks/PanelSearchIndex.kt', source / 'hooks/PanelSearch.kt', root / 'tools/panel_ui_tests/PanelSearchTest.kt', root / 'tools/panel_ui_tests/WebDavBackupTest.kt', source / 'hooks/BottomTabEditor.kt',
                 source / 'hooks/MineCardsPolicy.kt', source / 'hooks/MineCardsContract.kt', source / 'hooks/MineCardsControls.kt', source / 'hooks/MineCardsEditor.kt', root / 'tools/panel_ui_tests/MineCardsEditorTest.kt', source / 'hooks/MineBannerHide.kt', root / 'tools/panel_ui_tests/MineBannerHideTest.kt',
                 source / 'hooks/MineSidebarPolicy.kt', source / 'hooks/MineSidebarContract.kt', source / 'hooks/MineSidebarControls.kt', source / 'hooks/MineSidebarEditor.kt', root / 'tools/panel_ui_tests/MineSidebarEditorTest.kt',
                 source / 'hooks/HomeMenuPolicy.kt', source / 'hooks/HomeMenuContract.kt', source / 'hooks/HomeMenuControls.kt', source / 'hooks/HomeMenuEditor.kt', root / 'tools/panel_ui_tests/HomeMenuEditorTest.kt',
                 source / 'hooks/ControlOpacity.kt', args.progress_source or source / 'hooks/ProgressPin.kt', source / 'hooks/LegacySwipeViewport.kt', source / 'hooks/VideoBackground.kt', source / 'hooks/SolidColorPicker.kt', source / 'hooks/VideoBackgroundEditor.kt', source / 'hooks/FullscreenComment.kt', source / 'hooks/FullscreenCommentRequest.kt', source / 'hooks/DoubleTapCommentEditor.kt', root / 'tools/panel_ui_tests/FullscreenCommentTest.kt', *work.glob('Fullscreen*.kt'), work / 'SolidRoundFixture.kt', work / 'SolidHolderFixture.kt', root / 'tools/panel_ui_tests/VideoBackgroundTest.kt', source / 'hooks/ComposeUiContract.kt', source / 'hooks/CnHost.kt', source / 'hooks/SidebarSettingsPolicy.kt', source / 'hooks/SidebarSettingsEntry.kt', work / 'SidebarFragment.kt', work / 'SidebarState.kt', work / 'SidebarRows.kt', work / 'MineBannerStateFixture.kt', work / 'MineBannerStateFlowFixture.kt', work / 'MineBannerComposeFixture.kt', work / 'MineBannerItemComposeFixture.kt', source / 'hooks/PreplayOverlayOwnership.kt', source / 'hooks/PreplayOverlayRecovery.kt', source / 'hooks/StartupPlaybackBlock.kt', source / 'hooks/CommentTargetPolicy.kt', source / 'hooks/PlaybackReflectionCache.kt', work / 'SaasVideoData.kt',
                 work / 'PreplayApi.kt', work / 'MainHook.kt', work / 'NativePreplayService.kt', work / 'TTVideoEngine.kt', source / 'hooks/BottomTabPolicy.kt', source / 'hooks/NewFeatureContracts.kt', root / 'tools/panel_ui_tests/NewFeatureQueryTest.kt', source / 'hooks/WatchStatBoost.kt', root / 'tools/panel_ui_tests/WatchStatBoostTest.kt', source / 'hooks/LiquidGlassBar.kt', source / 'hooks/LiquidGlassView.kt', source / 'hooks/LiquidGlassButtons.kt', source / 'hooks/PlayerLayoutEditor.kt', root / 'tools/panel_ui_tests/PlayerLayoutEditorTest.kt', root / 'tools/panel_ui_tests/LiquidGlassButtonsTest.kt', source / 'hooks/LiquidVideoBackdrop.kt', source / 'hooks/LiquidSpringAnim.kt', source / 'hooks/LiquidGlassShaders.kt', source / 'hooks/LiquidGravityLight.kt', work / 'GlassBarScaleFixture.kt', root / 'tools/panel_ui_tests/LiquidGlassBarTest.kt', source / 'SmoothDialog.kt']
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                        '-no-stdlib', '-no-reflect', '-classpath', classpath, '-d', str(work / 'classes')]
                       + list(map(str, files)), check=True)
        runtime = str(work / 'classes') + ':' + classpath
        if args.minified:
            program = work / 'request.jar'
            libraries = work / 'fixture.jar'
            with zipfile.ZipFile(program, 'w') as out, zipfile.ZipFile(libraries, 'w') as lib:
                for item in (work / 'classes').rglob('*.class'):
                    name = item.relative_to(work / 'classes').as_posix()
                    if name.startswith(('xyz/kejiyu/hongguo/hooks/Liquid', 'xyz/kejiyu/hongguo/hooks/HistoryTrashView',
                                        'xyz/kejiyu/hongguo/hooks/HistoryEditDelete')):
                        out.write(item, name)
                    elif 'Test' not in Path(name).name and not name.startswith(('xyz/kejiyu/hongguo/hooks/VideoBackgroundEditor', 'xyz/kejiyu/hongguo/hooks/AutoCloseEditor', 'xyz/kejiyu/hongguo/hooks/StartupDestinationEditor', 'xyz/kejiyu/hongguo/hooks/StartupDestinationRowsFixture')) and name.startswith(('xyz/kejiyu/hongguo/hooks/LegacySwipeViewport','xyz/kejiyu/hongguo/hooks/VideoBackground','xyz/kejiyu/hongguo/hooks/DanmakuLimit', 'xyz/kejiyu/hongguo/hooks/StartupNavigation', 'xyz/kejiyu/hongguo/hooks/StartupDestination', 'xyz/kejiyu/hongguo/hooks/AdSlotBlock', 'xyz/kejiyu/hongguo/hooks/ShareDownloadPlan', 'xyz/kejiyu/hongguo/hooks/PugcFilter', 'xyz/kejiyu/hongguo/hooks/PugcHostContract', 'xyz/kejiyu/hongguo/hooks/AutoClose', 'xyz/kejiyu/hongguo/hooks/FullscreenCommentRequest', 'xyz/kejiyu/hongguo/hooks/HistoryEditLayout', 'xyz/kejiyu/hongguo/hooks/StatusScreenRules', 'xyz/kejiyu/hongguo/hooks/NativeStatusBarState', 'xyz/kejiyu/hongguo/hooks/FeedTagPolicy', 'xyz/kejiyu/hongguo/hooks/FeedTagRegistry', 'xyz/kejiyu/hongguo/hooks/FeedVideoTypePolicy', 'xyz/kejiyu/hongguo/hooks/FeedVideoTypeRegistry', 'xyz/kejiyu/hongguo/hooks/FeedContentFilter', 'xyz/kejiyu/hongguo/hooks/FeedFilter', 'xyz/kejiyu/hongguo/hooks/HomeChannelSource', 'xyz/kejiyu/hongguo/hooks/HomeChannelPolicy', 'xyz/kejiyu/hongguo/hooks/HomeChannelPlan')):
                        out.write(item, name)
                    else:
                        lib.write(item, name)
            rules = work / 'r8.pro'
            rules.write_text("""-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.LegacySwipeViewport** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.VideoBackground** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.DanmakuLimit** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.StartupNavigation** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.StartupDestination** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.ShareDownloadPlan { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.PugcFilter** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.PugcHostContract** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.AdSlotBlock** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.AutoClose** { *; }
-keep class kotlin.enums.** { *; }
-keep class kotlin.Pair { *; }
-keep class kotlin.Triple { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.FullscreenCommentRequest { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.FullscreenCommentRequest$* { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.FeedTagPolicy** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.FeedTagRegistry** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.FeedVideoTypePolicy** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.FeedVideoTypeRegistry** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.FeedContentFilter** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.FeedFilter** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.HomeChannelSource** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.HomeChannelPolicy** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.HomeChannelPlan** { *; }
-keep class kotlin.jvm.internal.DefaultConstructorMarker { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.HistoryEditLayout { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.HistoryEditLayout$* { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.HistoryEditDelete** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.HistoryTrashView** { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.Liquid** { *; }
-keep class xyz.kejiyu.hongguo.hooks.Liquid**Test** { *; }
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault,InnerClasses,EnclosingMethod
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.StatusScreenRules { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.StatusScreenRules$* { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.NativeStatusBarState { *; }
-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.NativeStatusBarState$* { *; }
-dontwarn **
-applymapping %s
""" % str(work / 'callback-mapping.txt'))
            (work / 'callback-mapping.txt').write_text("""kotlin.jvm.functions.Function0 -> fixture.minified.ModuleFunction:
    java.lang.Object invoke() -> a
""")
            output = work / 'minified'
            output.mkdir()
            subprocess.run(['java', '-Xmx768m', '-cp', jar('com.android.tools.build', 'builder', '8.13.0'),
                            'com.android.tools.r8.R8', '--release', '--classfile', '--output', str(output),
                            '--lib', env['JAVA_HOME'], '--lib', str(libraries), '--lib',
                            next(value for value in dependencies if 'android-all-' in value),
                            '--pg-conf', str(rules), '--pg-map-output', str(work / 'r8-mapping.txt'),
                            str(program), stdlib], check=True)
            mapping = (work / 'r8-mapping.txt').read_text()
            if 'kotlin.jvm.functions.Function0 -> fixture.minified.ModuleFunction:' not in mapping:
                raise AssertionError('Release regression did not relocate module callback interface')
            optimized = work / 'minified.jar'
            with zipfile.ZipFile(optimized, 'w') as out:
                for item in output.rglob('*.class'):
                    out.write(item, item.relative_to(output).as_posix())
            runtime = str(optimized) + ':' + runtime
            print('R8 regression: production share download plan, startup feed filter, auto-close state/runtime, live status, request, history edit layout, status-screen, feed filters and home channel sources runtime optimized; module Function0 renamed, host callback kept in fixture loader')
        subprocess.run(['java', '-Drobolectric.dependency.repo.url=' + args.repository,
                        '-cp', runtime, 'org.junit.runner.JUnitCore'] + (args.test_class or [
                        'xyz.kejiyu.hongguo.hooks.DanmakuLimitTest', 'xyz.kejiyu.hongguo.hooks.ShareVideoEntryTest', 'xyz.kejiyu.hongguo.hooks.PanelSearchTest', 'xyz.kejiyu.hongguo.hooks.WebDavBackupTest', 'xyz.kejiyu.hongguo.hooks.CoreFeatureDefaultsTest',
                        'xyz.kejiyu.hongguo.hooks.HomeHeaderTest', 'xyz.kejiyu.hongguo.hooks.StartupDestinationTest',
                        'xyz.kejiyu.hongguo.hooks.AdSlotBlockTest', 'xyz.kejiyu.hongguo.hooks.CouponPopupBlockTest',
                        'xyz.kejiyu.hongguo.hooks.HostCrashTest',
                        'xyz.kejiyu.hongguo.hooks.CrashTestTest',
                        'xyz.kejiyu.hongguo.hooks.CrashDialogsTest',
                        'xyz.kejiyu.hongguo.hooks.StartupHistoryTest', 'xyz.kejiyu.hongguo.hooks.AutoCloseTest', 'xyz.kejiyu.hongguo.hooks.FeedStartupFilterTest', 'xyz.kejiyu.hongguo.hooks.MineSidebarEditorTest', 'xyz.kejiyu.hongguo.hooks.HomeMenuEditorTest', 'xyz.kejiyu.hongguo.hooks.MineCardsEditorTest', 'xyz.kejiyu.hongguo.hooks.MineBannerHideTest', 'xyz.kejiyu.hongguo.hooks.PanelUiTest', 'xyz.kejiyu.hongguo.hooks.FeedFilterEditorTest', 'xyz.kejiyu.hongguo.hooks.CatalogDiagnosticsTest', 'xyz.kejiyu.hongguo.hooks.FeedTagMetadataTest', 'xyz.kejiyu.hongguo.hooks.HomeChannelSourceTest', 'xyz.kejiyu.hongguo.hooks.StatusScreenTest', 'xyz.kejiyu.hongguo.hooks.PauseTopInsetsTest', 'xyz.kejiyu.hongguo.hooks.SeriesEntryLayoutTest', 'xyz.kejiyu.hongguo.hooks.ViewportStabilityTest', 'xyz.kejiyu.hongguo.hooks.LegacyBottomLayoutTest', 'xyz.kejiyu.hongguo.hooks.HistoryEditLayoutTest', 'xyz.kejiyu.hongguo.hooks.StatusBarContrastTest', 'xyz.kejiyu.hongguo.hooks.VideoBackgroundTest', 'xyz.kejiyu.hongguo.hooks.FullscreenCommentTest', 'xyz.kejiyu.hongguo.hooks.NativeStatusBarOverlayTest', 'xyz.kejiyu.hongguo.hooks.NewFeatureQueryTest', 'xyz.kejiyu.hongguo.hooks.WatchStatBoostTest', 'xyz.kejiyu.hongguo.hooks.PlayerLayoutEditorTest', 'xyz.kejiyu.hongguo.hooks.LiquidGlassButtonsTest', 'xyz.kejiyu.hongguo.hooks.LiquidGlassBarTest']), check=True)


if __name__ == '__main__':
    main()
