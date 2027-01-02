from hook_sources import read_hooks
import argparse
import os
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
  val thisObject:Any?
  fun getArg(index:Int)=args[index]
  fun proceed():Any?
 }
}
object Registry {
 val hooks=LinkedHashMap<Method,XposedInterface.Hooker>()
 var proceeded=0
 fun invoke(method:Method,target:Any?,args:List<Any?> = emptyList(),native:(List<Any?>)->Any?):Any? {
  val chain=object:XposedInterface.Chain {
   override val args=args
   override val thisObject=target
   override fun proceed():Any? {proceeded++;return native(args)}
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
internal object Hooks {
 var gPkg="com.phoenix.read"
 var gTargetVersionCode=75232L
 var gMasterOn=false
 var gPrefs:android.content.SharedPreferences?=kotlin.run { null }
 var initializations=0
 fun initPrefs(context:android.content.Context) {
  initializations++
  gPrefs=android.content.MemoryPreferences()
 }
}
''',
    'Engine.kt': r'''package com.ss.ttvideoengine
import io.github.libxposed.api.Registry
class TTVideoEngine {
 val options=LinkedHashMap<Int,Int>()
 var radioCalls=0
 var optionCalls=0
 fun setIntOption(id:Int,value:Int) {
  optionCalls++
  Registry.invoke(option,this,listOf<Any?>(id,value)){args -> options[args[0] as Int]=args[1] as Int;Unit}
 }
 fun setRadioMode(radio:Boolean) {
  radioCalls++
  setIntOption(480,if(radio) 1 else 0)
 }
 companion object {
  val option:java.lang.reflect.Method=TTVideoEngine::class.java.getDeclaredMethod(
   "setIntOption",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType)
 }
}
''',
    'Test.kt': r'''package xyz.kejiyu.hongguo.hooks
import android.app.ActivityThread
import android.app.Application
import android.content.Context
import android.content.MemoryPreferences
import com.ss.ttvideoengine.TTVideoEngine
import io.github.libxposed.api.Registry
import xyz.kejiyu.hongguo.MainHook
import java.lang.reflect.Field
import java.lang.reflect.Method

private var checks=0
private fun verify(ok:Boolean,message:String){check(ok){message};checks++}

private fun field(name:String):Field=BackgroundAudioOnly.javaClass.getDeclaredField(name).apply{isAccessible=true}
@Suppress("UNCHECKED_CAST")
private fun installedSet()=field("installed").get(BackgroundAudioOnly) as MutableSet<*>
@Suppress("UNCHECKED_CAST")
private fun engineMap()=field("engines").get(BackgroundAudioOnly) as MutableMap<Any,Boolean>
@Suppress("UNCHECKED_CAST")
private fun forcedMap()=field("forced").get(BackgroundAudioOnly) as MutableMap<Any,Boolean>

private fun reset(){
 Registry.hooks.clear();Registry.proceeded=0
 installedSet().clear();engineMap().clear();forcedMap().clear()
 field("foreground").set(BackgroundAudioOnly,true)
 field("radio").set(BackgroundAudioOnly,null)
 BackgroundAudioOnly.enabled=false
 Hooks.gPkg="com.phoenix.read";Hooks.gTargetVersionCode=75232L;Hooks.gMasterOn=true
 Hooks.gPrefs=MemoryPreferences();Hooks.initializations=0
 Application.process=Hooks.gPkg;ActivityThread.current=null
}
private fun install(module:MainHook=MainHook(),loader:ClassLoader=BackgroundAudioOnly.javaClass.classLoader){
 BackgroundAudioOnly.install(module,loader,Hooks.gPkg,Application.process)
}
private fun newEngine()=TTVideoEngine().also{it.setIntOption(1,0)}

fun main(){
 reset();install()
 verify(Registry.hooks.size==1,"exactly one engine option hook installed")
 verify(Registry.hooks.keys.single().name=="setIntOption","only TTVideoEngine.setIntOption is hooked")
 val off=TTVideoEngine();off.setIntOption(1,0)
 BackgroundAudioOnly.onBackground()
 verify(off.options[480]==null && off.radioCalls==0,"default off keeps radio mode untouched")
 verify(BackgroundAudioOnly.enabled==false,"feature switch default off")
 BackgroundAudioOnly.enabled=true
 BackgroundAudioOnly.onBackground()
 verify(off.options[480]==1,"enabled applies radio mode on background")
 verify(off.radioCalls==1&&off.optionCalls==2,"radio mode goes through the single engine option call")
 verify(forcedMap().size==1,"forced engines recorded for restore")
 BackgroundAudioOnly.onForeground()
 verify(off.options[480]==0,"foreground restores video rendering")
 verify(forcedMap().isEmpty(),"restored engines cleared")
 verify(off.radioCalls==2,"foreground restore calls radio mode once")
 BackgroundAudioOnly.onForeground()
 verify(off.radioCalls==2,"foreground without session does nothing")
 BackgroundAudioOnly.onBackground()
 verify(off.radioCalls==3&&off.options[480]==1,"second background re-applies radio mode")
 val seen=off.optionCalls
 off.setIntOption(999,1)
 verify(off.optionCalls==seen+1&&off.radioCalls==3,"already forced engine is not re-switched")
 off.setIntOption(480,0)
 verify(off.options[480]==1,"native radio off is overridden while backgrounded")
 verify(off.radioCalls==4,"override happens once")
 val fresh=TTVideoEngine()
 fresh.setIntOption(1,0)
 verify(fresh.options[480]==1,"engine created in background is switched immediately")
 verify(forcedMap().size==2,"new engine joins the forced set")
 verify(fresh.optionCalls==2,"no recursive option loop")
 BackgroundAudioOnly.onForeground()
 verify(fresh.options[480]==0&&off.options[480]==0,"all forced engines restored on foreground")
 BackgroundAudioOnly.onBackground()
 BackgroundAudioOnly.enabled=false
 BackgroundAudioOnly.release()
 verify(off.options[480]==0&&fresh.options[480]==0,"panel switch off releases forced radio mode")
 BackgroundAudioOnly.onBackground()
 verify(off.options[480]==0,"disabled switch stops applying radio mode")
 BackgroundAudioOnly.enabled=true
 Hooks.gMasterOn=false
 BackgroundAudioOnly.onBackground()
 verify(off.options[480]==0,"master off preserves native behaviour")
 Hooks.gMasterOn=true
 for(version in listOf(-1L,74332L,74767L,75117L,75118L,75164L)) {
  Hooks.gTargetVersionCode=version
  BackgroundAudioOnly.onBackground()
  verify(off.options[480]==1,"version code no longer gates radio mode $version")
  BackgroundAudioOnly.onForeground()
  verify(off.options[480]==0,"restore after version-independent activation $version")
 }
 Hooks.gTargetVersionCode=75232L;Hooks.gPkg="com.phoenix.read.oversea.gp"
 BackgroundAudioOnly.onBackground()
 verify(off.options[480]==0,"international edition not forced")
 Hooks.gPkg="com.phoenix.read";Hooks.gPrefs=null
 BackgroundAudioOnly.onBackground()
 verify(off.options[480]==0,"no context preserves native")
 ActivityThread.current=Context("other.package")
 BackgroundAudioOnly.onBackground()
 verify(Hooks.initializations==0,"foreign context not loaded")
 ActivityThread.current=Context()
 BackgroundAudioOnly.onBackground()
 verify(Hooks.initializations==1,"lazy preferences load activates hooks")
 verify(off.options[480]==1,"lazy activation applies radio mode")
 BackgroundAudioOnly.onForeground()
 verify(off.options[480]==0,"lazy activation restores on foreground")
 val hookCount=Registry.hooks.size;install()
 verify(Registry.hooks.size==hookCount,"duplicate install ignored")
 reset();Application.process="com.phoenix.read:push";install()
 verify(Registry.hooks.isEmpty(),"secondary process skipped")
 reset();Hooks.gPkg="com.phoenix.read.oversea.gp";Application.process=Hooks.gPkg;install()
 verify(Registry.hooks.isEmpty(),"international install skipped")
 reset()
 val denied=object:ClassLoader(BackgroundAudioOnly.javaClass.classLoader){
  override fun loadClass(name:String,resolve:Boolean):Class<*> {
   if(name=="com.ss.ttvideoengine.TTVideoEngine") throw ClassNotFoundException(name)
   return super.loadClass(name,resolve)
  }
 }
 install(loader=denied)
 verify(Registry.hooks.isEmpty(),"contract failure installs no partial feature")
 verify(field("radio").get(BackgroundAudioOnly)==null,"contract failure keeps radio handle empty")
 reset();val module=MainHook().apply{failAt=1};install(module)
 verify(Registry.hooks.isEmpty(),"registration failure rolls back all hooks")
 verify(field("radio").get(BackgroundAudioOnly)==null,"registration failure clears radio handle")
 module.failAt=0;install(module)
 verify(Registry.hooks.size==1,"failed registration permits retry")
 BackgroundAudioOnly.enabled=true
 val retry=TTVideoEngine();retry.setIntOption(1,0)
 BackgroundAudioOnly.onBackground()
 verify(retry.options[480]==1,"retry activates only complete installation")
 println("PASS $checks actual background-audio-only installer checks; no device installation or network mutation")
}
''',
}


def main():
    parser = argparse.ArgumentParser(description='后台播放只播音频真实 Hook 安装器 JVM 回归，不启动或安装宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--minified', action='store_true')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    source = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo'
    hooks = read_hooks(source / 'hooks')
    entry = (source / 'MainHook.kt').read_text()
    feature = (source / 'hooks/BackgroundAudioOnly.kt').read_text()
    lifecycle = (source / 'hooks/install/LifecycleHooks.kt').read_text()
    assert entry.index('ListenModeUnlock.install(') < entry.index('BackgroundAudioOnly.install(')
    assert entry.index('BackgroundAudioOnly.install(') < entry.index('Hooks.installBusinessHooks(')
    assert 'BackgroundAudioOnly.enabled = gPrefs!!.getBoolean(BackgroundAudioOnly.PREF, false)' in hooks
    assert 'BackgroundAudioOnly.onForeground()' in lifecycle and 'BackgroundAudioOnly.onBackground()' in lifecycle
    assert lifecycle.index('gAppForeground = true') < lifecycle.index('BackgroundAudioOnly.onForeground()')
    assert lifecycle.index('gAppForeground = false') < lifecycle.index('BackgroundAudioOnly.onBackground()')
    experimental = hooks.split('addSection("实验性功能")', 1)[1].split('"重新查询适配"', 1)[0]
    assert 'addSwitch("后台播放只播音频"' in experimental and 'BackgroundAudioOnly.PREF' in experimental
    assert '仅适配国版' in experimental
    assert '.edit(' not in feature and '.setBoolean(' not in feature
    index = (source / 'hooks/PanelSearchIndex.kt').read_text()
    assert '"后台播放只播音频" to "' in index
    assert '0x1e0' in feature and 'setRadioMode' in feature and 'setIntOption' in feature
    print('PASS early install, persistent default-off switch, background/foreground wiring', flush=True)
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
    with tempfile.TemporaryDirectory(prefix='hongguo-background-audio-only-') as temporary:
        work = Path(temporary)
        for name, text in FILES.items():
            (work / name).write_text(text)
        sources = list(work.glob('*.kt')) + [source / 'hooks/CnHost.kt', source / 'hooks/BackgroundAudioOnly.kt']
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn', '-no-stdlib', '-no-reflect',
            '-classpath', stdlib, '-d', str(work / 'classes')] + list(map(str, sources)), check=True)
        runtime = str(work / 'classes') + ':' + stdlib
        if args.minified:
            program = work / 'program.jar'
            fixture = work / 'fixture.jar'
            with zipfile.ZipFile(program, 'w') as out, zipfile.ZipFile(fixture, 'w') as lib:
                for item in (work / 'classes').rglob('*.class'):
                    name = item.relative_to(work / 'classes').as_posix()
                    (out if name.startswith('xyz/kejiyu/hongguo/hooks/BackgroundAudioOnly') else lib).write(item, name)
            rules = work / 'rules.pro'
            rules.write_text("-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.BackgroundAudioOnly { *; }\n"
                             "-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.BackgroundAudioOnly$* { *; }\n-dontwarn **\n")
            output = work / 'minified'
            output.mkdir()
            java_home = os.environ.get('JAVA_HOME', '/usr/lib/jvm/java-17-openjdk-arm64')
            subprocess.run(['java', '-Xmx768m', '-cp', jar('com.android.tools.build', 'builder', '8.13.0'),
                'com.android.tools.r8.R8', '--release', '--classfile', '--output', str(output), '--lib', java_home,
                '--lib', str(fixture), '--pg-conf', str(rules), str(program), stdlib], check=True)
            runtime = str(output) + ':' + runtime
            print('R8 regression: optimized production background-audio-only installer', flush=True)
        subprocess.run(['java', '-cp', runtime, 'xyz.kejiyu.hongguo.hooks.TestKt'], check=True)


if __name__ == '__main__':
    main()
