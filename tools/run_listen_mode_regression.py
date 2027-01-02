
from hook_sources import read_hooks
import argparse
from pathlib import Path
import subprocess
import tempfile
import zipfile


FILES = {
    'Api.kt': r'''package io.github.libxposed.api
import java.lang.reflect.Method
interface XposedInterface {
 enum class ExceptionMode { PROTECTIVE }
 fun interface Hooker { fun intercept(chain:Chain):Any? }
 interface HookHandle { fun unhook() }
 interface Chain {
  val args:List<Any?>
  fun getArg(index:Int)=args[index]
  fun proceed():Any?
 }
}
object Registry {
 val hooks=LinkedHashMap<Method,XposedInterface.Hooker>()
 var proceeded=0
 fun invoke(method:Method,args:List<Any?> = emptyList(),native:()->Any?):Any? {
  val chain=object:XposedInterface.Chain {
   override val args=args
   override fun proceed():Any? {proceeded++;return native()}
  }
  return if(hooks.containsKey(method)) hooks.getValue(method).intercept(chain) else chain.proceed()
 }
}
''',
    'Module.kt': r'''package xyz.kejiyu.hongguo
import io.github.libxposed.api.Registry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
class MainHook {
 var attempted=0
 var failAt=0
 fun hook(method:Method)=Builder(method)
 inner class Builder(val method:Method) {
  fun setId(id:String)=this
  fun setExceptionMode(mode:XposedInterface.ExceptionMode)=this
  fun intercept(hooker:XposedInterface.Hooker):XposedInterface.HookHandle {
   attempted++
   if(attempted==failAt) error("registration failed")
   check(!Registry.hooks.containsKey(method))
   Registry.hooks[method]=hooker
   return object:XposedInterface.HookHandle {override fun unhook(){Registry.hooks.remove(method)}}
  }
 }
}
object LogUtil {
 val records=ArrayList<String>()
 fun info(message:String){records.add(message)}
 fun warn(message:String){records.add(message)}
}
''',
    'Context.kt': r'''package android.content
open class Context(val packageName:String="com.phoenix.read")
interface SharedPreferences {fun contains(key:String):Boolean}
class MemoryPreferences:SharedPreferences {
 val values=LinkedHashMap<String,Boolean>()
 override fun contains(key:String)=values.containsKey(key)
}
''',
    'Application.kt': r'''package android.app
object Application {var process="com.phoenix.read";fun getProcessName()=process}
object ActivityThread {var current:android.content.Context?=kotlin.run { null };@JvmStatic fun currentApplication()=current}
''',
    'Hooks.kt': r'''package xyz.kejiyu.hongguo.hooks
internal class Names {
 var listenModeConfigHost=""
 var listenModeConfigGetter=""
 var listenModeEntryClass=""
 var listenModeEntryMethod=""
}
internal object Hooks {
 var gPkg="com.phoenix.read"
 var gTargetVersionCode=75232L
 var gMasterOn=false
 var gPrefs:android.content.SharedPreferences?=kotlin.run { null }
 var gNames=Names()
 var initializations=0
 fun initPrefs(context:android.content.Context) {
  initializations++
  gPrefs=android.content.MemoryPreferences()
 }
}
''',
    'ListenMode.kt': r'''package com.dragon.read.component.shortvideo.config
class VideoListenModeConfig(
 @JvmField val supportPugcDerivative:Boolean,
 @JvmField val supportMotionComic:Boolean,
 @JvmField val supportTypes:IntArray,
 @JvmField val rightEntrance:Int,
 @JvmField val enableAd:Boolean,
 @JvmField val skipBackgroundAd:Boolean,
 @JvmField val keepAlive:Int,
 @JvmField val reqRetry:Int,
 @JvmField val notificationOpt:Int,
 @JvmField val revisitRecord:Int
) {
 companion object a {
  @JvmStatic fun a():VideoListenModeConfig = VideoListenModeConfig(false,false,IntArray(0),0,false,false,0,0,0,0)
 }
 fun a():Boolean = (keepAlive and 8)!=0
}
''',
    'Entry.kt': r'''package com.dragon.read.component.shortvideo.data.saas.video
class SaasVideoData { @JvmField var supportListen:Boolean=false }
class SaasVideoDetailModel { @JvmField var supportListen:Boolean=false }
''',
    'EntryOwner.kt': r'''package com.dragon.read.component.shortvideo.impl.listenmode
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoDetailModel
class p {
 companion object {
  @JvmStatic fun e(data:SaasVideoData?,detail:SaasVideoDetailModel?):Boolean=false
  @JvmStatic fun c():Unit=Unit
 }
}
''',
    'Test.kt': r'''package xyz.kejiyu.hongguo.hooks
import android.app.ActivityThread
import android.app.Application
import android.content.Context
import android.content.MemoryPreferences
import com.dragon.read.component.shortvideo.config.VideoListenModeConfig
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoDetailModel
import com.dragon.read.component.shortvideo.impl.listenmode.p
import io.github.libxposed.api.Registry
import xyz.kejiyu.hongguo.MainHook
import java.lang.reflect.Method

private var checks=0
private fun verify(ok:Boolean,message:String){check(ok){message};checks++}

private fun newConfig(
 keepAlive:Int=0,notificationOpt:Int=0,rightEntrance:Int=0,
 supportTypes:IntArray=intArrayOf(3),enableAd:Boolean=false,reqRetry:Int=2,revisitRecord:Int=7
)=VideoListenModeConfig(true,false,supportTypes,rightEntrance,enableAd,false,keepAlive,reqRetry,notificationOpt,revisitRecord)

private fun reset(){
 Registry.hooks.clear();Registry.proceeded=0
 ListenModeUnlock.javaClass.getDeclaredField("installed").apply{isAccessible=true}.get(null).let{(it as MutableSet<*>).clear()}
 Hooks.gPkg="com.phoenix.read";Hooks.gTargetVersionCode=75232L;Hooks.gMasterOn=true
 Hooks.gPrefs=MemoryPreferences();Hooks.initializations=0;ListenModeUnlock.enabled=false
 Hooks.gNames.listenModeConfigHost=VideoListenModeConfig.a.javaClass.name
 Hooks.gNames.listenModeConfigGetter="a"
 Hooks.gNames.listenModeEntryClass=p::class.java.name
 Hooks.gNames.listenModeEntryMethod="e"
 Application.process=Hooks.gPkg;ActivityThread.current=null
}
private fun install(module:MainHook=MainHook(),loader:ClassLoader=ListenModeUnlock.javaClass.classLoader){
 ListenModeUnlock.install(module,loader,Hooks.gPkg,Application.process)
}
private fun call(method:Method, args:List<Any?> = emptyList(), native:()->Any? = {false}) = Registry.invoke(method, args, native)
private fun entryCall(native:()->Any?={false})=call(entry,native=native)

private val getter:Method=VideoListenModeConfig.a.javaClass.getDeclaredMethod("a").also{it.isAccessible=true}
private val entry:Method=p::class.java.declaredMethods.single{it.name=="e"&&it.parameterTypes.size==2}.also{it.isAccessible=true}
private val data=SaasVideoData()
private val detail=SaasVideoDetailModel()

fun main(){
 reset();install()
 verify(Registry.hooks.size==2,"exactly two listen-mode gates installed")
 verify(Registry.hooks.keys.map{it.name}.toSet()==setOf("a","e"),"only config accessor and listen entry are hooked")
 val off=newConfig()
 val pass=call(getter,native={off})
 verify(pass===off,"default off passes config through")
 verify(entryCall()==false,"default off keeps listen entry closed")
 verify(Registry.proceeded==2,"default off calls native path")
 ListenModeUnlock.enabled=true
 val patched=call(getter,native={newConfig()}) as VideoListenModeConfig
 verify(patched.keepAlive and 8 !=0,"keep_alive bit 8 forced")
 verify(patched.notificationOpt and 4 !=0,"notification_opt bit 4 forced")
 verify(patched.rightEntrance and 4 !=0,"right_entrance bit 4 forced")
 verify(patched.supportTypes.contains(-1),"support_types wildcard -1 appended")
 verify(patched.supportPugcDerivative&&patched.supportMotionComic,"pugc and motion comic flags forced true")
 verify(patched.skipBackgroundAd,"skip background ad forced true")
 verify(!patched.enableAd&&patched.reqRetry==2&&patched.revisitRecord==7,"unrelated fields retained")
 verify(patched.supportTypes.contains(3),"original support type retained")
 verify(off.keepAlive==0&&off.notificationOpt==0&&off.rightEntrance==0,"original instance untouched")
 verify(off.supportTypes.contentEquals(intArrayOf(3)),"original support_types array untouched")
 val before=Registry.proceeded
 verify(entryCall()==true,"enabled forces listen entry eligible")
 verify(Registry.proceeded==before,"entry override skips native call")
 val ready=call(getter,native={newConfig(keepAlive=15,notificationOpt=5,rightEntrance=12,supportTypes=intArrayOf(3,-1))}) as VideoListenModeConfig
 verify(ready.keepAlive==15&&ready.notificationOpt==5&&ready.rightEntrance==12,"already enabled config retained")
 verify(ready.supportTypes.contentEquals(intArrayOf(3,-1)),"existing wildcard not duplicated")
 val weird="not a config"
 verify(call(getter,native={weird})===weird,"patch failure returns original object")
 verify(call(getter,native={null})==null,"null config preserved")
 val failure=IllegalStateException("native failure")
 verify(runCatching{call(getter,native={throw failure})}.exceptionOrNull()===failure,"native exceptions propagate")
 Hooks.gMasterOn=false
 verify(call(getter,native={off})===off,"master off restores config accessor")
 verify(entryCall()==false,"master off restores listen entry")
 Hooks.gMasterOn=true;ListenModeUnlock.enabled=false
 verify(call(getter,native={off})===off,"feature off restores config accessor")
 ListenModeUnlock.enabled=true
 for(version in listOf(-1L,74332L,74767L,75117L,75118L)) {
  Hooks.gTargetVersionCode=version
  verify(call(getter,native={off})!==off,"version code no longer gates config $version")
  verify(entryCall()==true,"version code no longer gates entry $version")
 }
 Hooks.gTargetVersionCode=75232L;Hooks.gPkg="com.phoenix.read.oversea.gp"
 verify(call(getter,native={off})===off,"international edition not forced")
 Hooks.gPkg="com.phoenix.read";Hooks.gPrefs=null
 verify(call(getter,native={off})===off,"no context preserves native")
 ActivityThread.current=Context("other.package")
 verify(entryCall()==false&&Hooks.initializations==0,"foreign context not loaded")
 ActivityThread.current=Context()
 val lazy=call(getter,native={off}) as VideoListenModeConfig
 verify(Hooks.initializations==1&&lazy.keepAlive and 8 !=0,"lazy preferences load activates hooks")
 val hookCount=Registry.hooks.size;install()
 verify(Registry.hooks.size==hookCount,"duplicate install ignored")
 ListenModeUnlock.enabled=false
 verify(call(getter,native={off})===off,"closing restores native config")
 verify(entryCall()==false,"closing restores native entry")
 reset();Application.process="com.phoenix.read:push";install()
 verify(Registry.hooks.isEmpty(),"secondary process skipped")
 reset();Hooks.gPkg="com.phoenix.read.oversea.gp";Application.process=Hooks.gPkg;install()
 verify(Registry.hooks.isEmpty(),"international install skipped")
 reset()
 val denied=object:ClassLoader(ListenModeUnlock.javaClass.classLoader){
  override fun loadClass(name:String,resolve:Boolean):Class<*> {
   if(name=="com.dragon.read.component.shortvideo.impl.listenmode.p") throw ClassNotFoundException(name)
   return super.loadClass(name,resolve)
  }
 }
 install(loader=denied)
 verify(Registry.hooks.isEmpty(),"contract failure installs no partial feature")
 reset();val module=MainHook().apply{failAt=2};install(module)
 verify(Registry.hooks.isEmpty(),"registration failure rolls back all hooks")
 module.failAt=0;install(module)
 verify(Registry.hooks.size==2,"failed registration permits retry")
 ListenModeUnlock.enabled=true
 verify(entryCall()==true,"retry activates only complete installation")
 verify(Registry.hooks.keys.none{it.name=="c"},"listen mode click entry untouched")
 println("PASS $checks actual listen-mode unlock installer checks; no device installation or network mutation")
}
''',
}


def main():
    parser = argparse.ArgumentParser(description='后台听剧真实 Hook 安装器 JVM 回归，不启动或安装宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--minified', action='store_true')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    source = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo'
    hooks = read_hooks(source / 'hooks')
    entry = (source / 'MainHook.kt').read_text()
    feature = (source / 'hooks/ListenModeUnlock.kt').read_text()
    assert entry.index('CloudControlUnlock.install(') < entry.index('ListenModeUnlock.install(')
    assert entry.index('ListenModeUnlock.install(') < entry.index('Hooks.installBusinessHooks(')
    assert 'ListenModeUnlock.enabled = gPrefs!!.getBoolean(ListenModeUnlock.PREF, false)' in hooks
    experimental = hooks.split('addSection("实验性功能")', 1)[1].split('"重新查询适配"', 1)[0]
    assert 'addSwitch("后台听剧"' in experimental and 'ListenModeUnlock.PREF' in experimental
    assert '仅适配国版' in experimental
    assert '.edit(' not in feature and '.setBoolean(' not in feature and 'getUgcAB' not in feature
    index = (source / 'hooks/PanelSearchIndex.kt').read_text()
    assert '"后台听剧" to "' in index
    print('PASS early install, persistent default-off switch, scope notice and non-mutating wiring', flush=True)
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'

    def jar(group, artifact, version):
        matches = list((cache / group / artifact / version).rglob('*.jar'))
        if len(matches) != 1:
            parser.error(f'编译依赖缺失或不唯一: {group}:{artifact}:{version}')
        return str(matches[0])

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.1.0')
    compiler = ':'.join([jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.1.0'), stdlib,
        jar('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.1.0'), jar('org.jetbrains.kotlin', 'kotlin-daemon-embeddable', '2.1.0'),
        jar('org.jetbrains.intellij.deps', 'trove4j', '1.0.20200330'), jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.6.4'),
        jar('org.jetbrains', 'annotations', '13.0')])
    with tempfile.TemporaryDirectory(prefix='hongguo-listen-mode-') as temporary:
        work = Path(temporary)
        for name, text in FILES.items():
            (work / name).write_text(text)
        sources = list(work.glob('*.kt')) + [source / 'hooks/CnHost.kt', source / 'hooks/ListenModeUnlock.kt']
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn', '-no-stdlib', '-no-reflect',
            '-classpath', stdlib, '-d', str(work / 'classes')] + list(map(str, sources)), check=True)
        runtime = str(work / 'classes') + ':' + stdlib
        if args.minified:
            program = work / 'program.jar'
            fixture = work / 'fixture.jar'
            with zipfile.ZipFile(program, 'w') as out, zipfile.ZipFile(fixture, 'w') as lib:
                for item in (work / 'classes').rglob('*.class'):
                    name = item.relative_to(work / 'classes').as_posix()
                    (out if name.startswith('xyz/kejiyu/hongguo/hooks/ListenModeUnlock') else lib).write(item, name)
            rules = work / 'rules.pro'
            rules.write_text("-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.ListenModeUnlock { *; }\n"
                             "-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.ListenModeUnlock$* { *; }\n-dontwarn **\n")
            output = work / 'minified'
            output.mkdir()
            import os
            java_home = os.environ.get('JAVA_HOME', '/usr/lib/jvm/java-17-openjdk-arm64')
            subprocess.run(['java', '-Xmx768m', '-cp', jar('com.android.tools.build', 'builder', '8.13.0'),
                'com.android.tools.r8.R8', '--release', '--classfile', '--output', str(output), '--lib', java_home,
                '--lib', str(fixture), '--pg-conf', str(rules), str(program), stdlib], check=True)
            runtime = str(output) + ':' + runtime
            print('R8 regression: optimized production listen-mode installer', flush=True)
        subprocess.run(['java', '-cp', runtime, 'xyz.kejiyu.hongguo.hooks.TestKt'], check=True)


if __name__ == '__main__':
    main()
