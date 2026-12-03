import argparse
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile


def main():
    parser = argparse.ArgumentParser(description='Robolectric 检查真实面板组件和频道编辑器，不安装 APK')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--repository', default='https://maven.aliyun.com/repository/public')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    source = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo'
    hooks = (source / 'hooks/Hooks.kt').read_text()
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
        env = dict(os.environ, GRADLE_USER_HOME=str(args.gradle_cache))
        subprocess.run(['sh', str(root / 'gradlew'), '-p', str(work), 'testClasspath', '--no-daemon'],
                       env=env, check=True)
        palette = hooks[hooks.index('internal data class PanelPalette('):hooks.index('internal data class NativeSettingsSpec(')]
        start = hooks.index('    internal fun dp(ctx: Context, value: Float)')
        end = hooks.index('    internal fun makePanelRow(', start)
        theme = hooks[start:end]
        editor = hooks[end:hooks.index('    internal fun showDefaultSpeedEditor(', end)]
        render_start = hooks.index('    internal fun isVideoRenderNode(')
        render_safety = hooks[render_start:hooks.index('    internal fun blockVideoRenderHide(', render_start)]
        remember_start = hooks.index('    internal fun rememberViewState(')
        render_safety += hooks[remember_start:hooks.index('    private val rightBindingRecovery', remember_start)]
        bridge = """package xyz.kejiyu.hongguo.hooks
import android.content.Context
import android.graphics.Color
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.widget.Switch
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.view.View
import android.view.ViewGroup
import android.app.Activity
import xyz.kejiyu.hongguo.SmoothDialog
import xyz.kejiyu.hongguo.LogUtil
""" + palette + """
internal data class SavedViewState(var visibility:Int,val alpha:Float)
internal data class CommentVideoIdentity(val seriesId:String,val vid:String,val postId:String)
internal class FrameHolder(val root:View,var identity:CommentVideoIdentity)
object Hooks {
var gPkg="com.phoenix.read"
var gTargetVersionCode=74767L
var gMasterOn=true
var gUiActive=true
var gCommentDialogShowing=false
var gCurrentActivity:Activity?=kotlin.run { null }
internal var frameHolder:FrameHolder?=kotlin.run { null }
fun currentCommentHolder():Any?=frameHolder
fun shortVideoHolderSnapshot():List<Pair<Any,Int>> = frameHolder?.let {listOf(it to 1)}?:emptyList()
fun shortVideoHolderRoot(holder:Any):View?=(holder as? FrameHolder)?.root
internal fun commentVideoIdentity(holder:Any):CommentVideoIdentity?=(holder as? FrameHolder)?.identity
fun viewEntryName(view:View)="native_preplay_container"
fun <T> internalViewMutation(block:()->T):T=block()
internal val gSavedViewStates=java.util.WeakHashMap<View,SavedViewState>()
var gIsNight=false
fun safeRgb(r:Int,g:Int,b:Int)=Color.rgb(r,g,b)
fun safeArgb(a:Int,r:Int,g:Int,b:Int)=Color.argb(a,r,g,b)
var gHomeChannelsIndividual=true
var gBottomTabsIndividual=false
var gHiddenBottomTabs:Set<String> = emptySet()
val BOTTOM_TABS_BLOCKED_PREF="bottom_tabs_blocked_v1"
val BOTTOM_TABS_MODE_PREF="bottom_tabs_individual"
fun scanTreeBottomTabs(view:View) {}
var gHiddenHomeChannels:Set<String> = emptySet()
var gHomeChannelSelectionReady=true
var gPrefs:android.content.SharedPreferences?=kotlin.run { null }
val HOME_CHANNEL_BLOCKED_PREF="home_channels_blocked_v2"
val HOME_CHANNEL_MODE_PREF="home_channels_individual"
fun savePref(key:String,value:Boolean) { gPrefs?.edit()?.putBoolean(key,value)?.apply() }
fun scanTreeHomeCompact(view:View) {}
fun applyToCurrent() {}
""" + theme + editor + render_safety + """
}
internal data class HomeChannel(val key:String,val title:String)
internal data class BottomTab(val key:String,val title:String)
internal object BottomTabControls {
var discovered:List<BottomTab> = listOf(BottomTab("type:Home","首页"),BottomTab("type:LuckyBenefit","福利"),BottomTab("type:MyProfile","我的"))
fun choices()=discovered
}
internal object BottomTabPolicy {
fun encode(keys:Set<String>)=keys.sorted().joinToString(",") { java.net.URLEncoder.encode(it,"UTF-8") }
}
internal object HomeChannelControls {
fun choices()=listOf(HomeChannel("id:1","社区"),HomeChannel("id:2","找剧"))
}
internal object HomeChannelPolicy { fun encode(keys:Set<String>)=keys.sorted().joinToString(",") }
"""
        (work / 'Hooks.kt').write_text(bridge)
        (work / 'LogUtil.kt').write_text('''package xyz.kejiyu.hongguo
object LogUtil {
    fun error(message:String,error:Throwable) { throw AssertionError(message,error) }
    fun warn(message:String) {}
    fun info(message:String) {}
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
    }
}
""")
        (work / 'MainHook.kt').write_text("""package xyz.kejiyu.hongguo
import java.lang.reflect.Method
import io.github.libxposed.api.XposedInterface
class MainHook {
    val hooks=LinkedHashMap<Method,XposedInterface.Hooker>()
    fun hook(method:Method)=Builder(method)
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
        (work / 'TTVideoEngine.kt').write_text("""package com.ss.ttvideoengine
class TTVideoEngine
""")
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
        files = [work / 'Hooks.kt', work / 'LogUtil.kt',
                 root / 'tools/panel_ui_tests/PanelUiTest.kt', source / 'hooks/PanelComponents.kt', source / 'hooks/BottomTabEditor.kt',
                 source / 'hooks/ControlOpacity.kt', source / 'hooks/PreplayOverlayOwnership.kt', source / 'hooks/PreplayOverlayRecovery.kt',
                 work / 'PreplayApi.kt', work / 'MainHook.kt', work / 'NativePreplayService.kt', work / 'TTVideoEngine.kt', source / 'SmoothDialog.kt']
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                        '-no-stdlib', '-no-reflect', '-classpath', classpath, '-d', str(work / 'classes')]
                       + list(map(str, files)), check=True)
        subprocess.run(['java', '-Drobolectric.dependency.repo.url=' + args.repository,
                        '-cp', str(work / 'classes') + ':' + classpath, 'org.junit.runner.JUnitCore',
                        'xyz.kejiyu.hongguo.hooks.PanelUiTest'], check=True)


if __name__ == '__main__':
    main()
