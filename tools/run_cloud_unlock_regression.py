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
    'Comment.kt': r'''package com.dragon.read.component.biz.impl.community.service
class r0 {fun d()=false;fun g()=false;fun t()=false}
class o1 {fun P(id:String?,kind:seriessdk.com.dragon.read.saas.rpc.model.VideoContentType?,mode:java.lang.Integer?)=false}
''',
    'Publish.kt': r'''package u57
class i {fun c0()=true;fun h0()=true}
''',
    'Danmaku.kt': r'''package com.dragon.read.video.danmaku
class i {
 companion object {
  @JvmField var b:android.content.SharedPreferences=android.content.MemoryPreferences()
  @JvmStatic fun a(value:String?)=false
  @JvmStatic fun k()=false
  @JvmStatic fun j()=false
  @JvmStatic fun i()=false
 }
}
''',
    'Content.kt': r'''package seriessdk.com.dragon.read.saas.rpc.model
enum class VideoContentType {ShortSeriesPlay,ScenePlay,ExpertRecommendBook,PPTRecommendBook,Movie,TelePlay,ShortPlay,DropMaterial,PUGC,UnrealShortPlay,Album,MotionComic,FamousSceneVideo,UgcPostVideo,UnrealMotionComic,CommerceVideoSlice,AIRewriteDraft,Video1ColPushBookVideo,FamousSceneTtv,AdReplacePlay,NewYearVideo,PaidMovie}
''',
    'Test.kt': r'''package xyz.kejiyu.hongguo.hooks
import android.app.ActivityThread
import android.app.Application
import android.content.Context
import android.content.MemoryPreferences
import com.dragon.read.component.biz.impl.community.service.o1
import com.dragon.read.component.biz.impl.community.service.r0
import com.dragon.read.video.danmaku.i
import io.github.libxposed.api.Registry
import seriessdk.com.dragon.read.saas.rpc.model.VideoContentType
import xyz.kejiyu.hongguo.MainHook
import java.lang.reflect.Method

private var checks=0
private fun verify(ok:Boolean,message:String){check(ok){message};checks++}
private fun reset(){
 Registry.hooks.clear();Registry.proceeded=0
 CloudControlUnlock.javaClass.getDeclaredField("installed").apply{isAccessible=true}.get(null).let{(it as MutableSet<*>).clear()}
 Hooks.gPkg="com.phoenix.read";Hooks.gTargetVersionCode=75232L;Hooks.gMasterOn=true
 Hooks.gPrefs=MemoryPreferences();Hooks.initializations=0;CloudControlUnlock.enabled=false
 Application.process=Hooks.gPkg;ActivityThread.current=null;i.b=MemoryPreferences()
}
private fun install(module:MainHook=MainHook(),loader:ClassLoader=CloudControlUnlock.javaClass.classLoader){
 CloudControlUnlock.install(module,loader,Hooks.gPkg,Application.process)
}
private fun call(method:Method,vararg args:Any?,native:()->Any?={false})=Registry.invoke(method,args.toList(),native)
fun main(){
 val comment=r0::class.java.getDeclaredMethod("d")
 val all=r0::class.java.getDeclaredMethod("t")
 val userMode=r0::class.java.getDeclaredMethod("g")
 val publish=listOf("c0","h0").map{u57.i::class.java.getDeclaredMethod(it)}
 val ab=i::class.java.getDeclaredMethod("a",String::class.java)
 val total=i::class.java.getDeclaredMethod("k")
 val user=i::class.java.getDeclaredMethod("j")
 val density=i::class.java.getDeclaredMethod("i")
 val series=o1::class.java.getDeclaredMethod("P",String::class.java,VideoContentType::class.java,java.lang.Integer::class.java)
 reset();install()
 verify(Registry.hooks.size==8,"exactly eight validated gates installed")
 verify(call(comment)==false,"default off keeps comment closed")
 verify(call(total)==false,"default off keeps danmaku closed")
 verify(call(publish[0],native={true})==true,"default off keeps publish block")
 CloudControlUnlock.enabled=true
 for(method in listOf(comment,all,total)) verify(call(method)==true,"enabled gate "+method.name)
 verify(call(userMode)==false,"pugc comment gate stays native")
 verify(call(density)==false,"density reduce gate stays native")
 for(method in publish) verify(call(method,native={true})==false,"negative publish flag "+method.name)
 for(value in listOf(null,"","0","1","2","invalid")) verify(call(ab,value)==true,"AB value bypass: $value")
 verify(Registry.proceeded==5,"enabled pure gates do not execute native side effects")
 val prefs=i.b as MemoryPreferences
 verify(call(user)==true,"no explicit preference opens server-disabled default")
 for(value in listOf(false,true)) {
  prefs.values["key_enable_danmaku_by_user"]=value
  verify(call(user,native={value})==value,"explicit user choice respected $value")
 }
 verify(prefs.values==mapOf("key_enable_danmaku_by_user" to true),"user preference never overwritten")
 for(kind in listOf(VideoContentType.ShortSeriesPlay,VideoContentType.MotionComic,VideoContentType.PUGC,VideoContentType.TelePlay,VideoContentType.Movie)) {
  verify(call(series,"123",kind,1)==true,"valid video support $kind")
 }
 for(id in listOf(null,""," ")) verify(call(series,id,VideoContentType.ShortSeriesPlay,1)==false,"invalid series id not forced")
 for(kind in listOf(null,VideoContentType.ScenePlay,VideoContentType.Album,VideoContentType.DropMaterial,VideoContentType.Video1ColPushBookVideo,VideoContentType.PaidMovie)) {
  verify(call(series,"123",kind,1)==false,"unsupported type not forced $kind")
 }
 Hooks.gMasterOn=false
 for(method in listOf(comment,total,all,user)) verify(call(method)==false,"master off restores "+method.name)
 verify(call(publish[0],native={true})==true,"master off restores publish")
 Hooks.gMasterOn=true;CloudControlUnlock.enabled=false
 verify(call(comment)==false,"feature off restores comment")
 val failure=IllegalStateException("native network failure")
 verify(runCatching{call(total,native={throw failure})}.exceptionOrNull()===failure,"native errors not forged as success")
 CloudControlUnlock.enabled=true
 for(version in listOf(-1L,74767L,75117L,75118L,74332L)) {
  Hooks.gTargetVersionCode=version
  verify(call(total)==false,"version isolation $version")
 }
 Hooks.gTargetVersionCode=75232L;Hooks.gPkg="com.phoenix.read.oversea.gp"
 verify(call(comment)==false,"international edition not forced")
 Hooks.gPkg="com.phoenix.read";Hooks.gPrefs=null
 verify(call(comment)==false,"no context preserves native")
 ActivityThread.current=Context("other.package")
 verify(call(comment)==false&&Hooks.initializations==0,"foreign context not loaded")
 ActivityThread.current=Context()
 verify(call(comment)==true&&Hooks.initializations==1,"lazy preferences load")
 val hookCount=Registry.hooks.size;install()
 verify(Registry.hooks.size==hookCount,"duplicate install ignored")
 CloudControlUnlock.enabled=false
 verify(call(series,"123",VideoContentType.Movie,1)==false,"closing does not retain series override")
 verify(call(user)==false,"closing restores native user default")
 reset();Application.process="com.phoenix.read:push";install()
 verify(Registry.hooks.isEmpty(),"secondary process skipped")
 reset();Hooks.gPkg="com.phoenix.read.oversea.gp";Application.process=Hooks.gPkg;install()
 verify(Registry.hooks.isEmpty(),"international install skipped")
 reset()
 val denied=object:ClassLoader(CloudControlUnlock.javaClass.classLoader){
  override fun loadClass(name:String,resolve:Boolean):Class<*> {
   if(name=="u57.i") throw ClassNotFoundException(name)
   return super.loadClass(name,resolve)
  }
 }
 install(loader=denied)
 verify(Registry.hooks.isEmpty(),"contract failure installs no partial feature")
 reset();val module=MainHook().apply{failAt=4};install(module)
 verify(Registry.hooks.isEmpty(),"registration failure rolls back all hooks")
 module.failAt=0;install(module)
 verify(Registry.hooks.size==8,"failed registration permits retry")
 CloudControlUnlock.enabled=true
 verify(call(comment)==true,"retry activates only complete installation")
 verify(Registry.hooks.keys.none{it.name in setOf("addComment","setUserConfig","getUserConfig","publish")},"RPC and posting untouched")
 println("PASS $checks actual cloud-unlock installer checks; no device installation or network mutation")
}
''',
}


def main():
    parser = argparse.ArgumentParser(description='解除云控真实 Hook 安装器 JVM 回归，不启动或安装宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--minified', action='store_true')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    source = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo'
    hooks = read_hooks(source / 'hooks')
    entry = (source / 'MainHook.kt').read_text()
    feature = (source / 'hooks/CloudControlUnlock.kt').read_text()
    assert entry.index('CloudControlUnlock.install(') < entry.index('Hooks.installBusinessHooks(')
    assert 'CloudControlUnlock.enabled = gPrefs!!.getBoolean(CloudControlUnlock.PREF, false)' in hooks
    experimental = hooks.split('addSection("实验性功能")', 1)[1].split('"重新查询适配"', 1)[0]
    assert 'addSwitch("解除云控"' in experimental and 'CloudControlUnlock.PREF' in experimental
    assert '服务端拒绝无法绕过' in experimental and '切换后重启' in experimental
    assert '.edit(' not in feature and '.setBoolean(' not in feature and 'getUgcAB' not in feature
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
    with tempfile.TemporaryDirectory(prefix='hongguo-cloud-unlock-') as temporary:
        work = Path(temporary)
        for name, text in FILES.items():
            (work / name).write_text(text)
        sources = list(work.glob('*.kt')) + [source / 'hooks/CnHost.kt', source / 'hooks/CloudControlUnlock.kt']
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn', '-no-stdlib', '-no-reflect',
            '-classpath', stdlib, '-d', str(work / 'classes')] + list(map(str, sources)), check=True)
        runtime = str(work / 'classes') + ':' + stdlib
        if args.minified:
            program = work / 'program.jar'
            fixture = work / 'fixture.jar'
            with zipfile.ZipFile(program, 'w') as out, zipfile.ZipFile(fixture, 'w') as lib:
                for item in (work / 'classes').rglob('*.class'):
                    name = item.relative_to(work / 'classes').as_posix()
                    (out if name.startswith('xyz/kejiyu/hongguo/hooks/CloudControlUnlock') else lib).write(item, name)
            rules = work / 'rules.pro'
            rules.write_text("-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.CloudControlUnlock { *; }\n"
                             "-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.CloudControlUnlock$* { *; }\n-dontwarn **\n")
            output = work / 'minified'
            output.mkdir()
            import os
            java_home = os.environ.get('JAVA_HOME', '/usr/lib/jvm/java-17-openjdk-arm64')
            subprocess.run(['java', '-Xmx768m', '-cp', jar('com.android.tools.build', 'builder', '8.13.0'),
                'com.android.tools.r8.R8', '--release', '--classfile', '--output', str(output), '--lib', java_home,
                '--lib', str(fixture), '--pg-conf', str(rules), str(program), stdlib], check=True)
            runtime = str(output) + ':' + runtime
            print('R8 regression: optimized production cloud-unlock installer', flush=True)
        subprocess.run(['java', '-cp', runtime, 'xyz.kejiyu.hongguo.hooks.TestKt'], check=True)


if __name__ == '__main__':
    main()
