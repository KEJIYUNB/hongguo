from hook_sources import read_hooks
import argparse
import os
import zipfile
import subprocess
import tempfile
from pathlib import Path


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
 fun invoke(method:Method,args:List<Any?> = emptyList(),native:()->Any?):Any? {
  val chain=object:XposedInterface.Chain {
   override val args=args
   override fun proceed():Any?=native()
  }
  return hooks[method]?.intercept(chain) ?: if(method !in hooks) chain.proceed() else null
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
   if(attempted==failAt) error("registration failure")
   check(method !in Registry.hooks)
   Registry.hooks[method]=hooker
   return object:XposedInterface.HookHandle {override fun unhook(){Registry.hooks.remove(method)}}
  }
 }
}
object LogUtil {
 val records=java.util.Collections.synchronizedList(ArrayList<String>())
 fun info(message:String){records.add(message)}
 fun warn(message:String){records.add(message)}
 fun incr(key:String){}
}
''',
    'Hooks.kt': r'''package xyz.kejiyu.hongguo.hooks
internal object Hooks {
 @Volatile var gMasterOn=false
 @Volatile var gMaxQualityOn=false
 @Volatile var gLastQualityNoticeResolution=""
}
''',
    'Resolution.kt': r'''package com.ss.ttvideoengine
enum class Resolution {
 Standard,High,SuperHigh,ExtremelyHigh,FourK,H_High,L_Standard,TwoK,EightK,ExtremelyHighPlus,Auto,Undefined,Unknown
}
''',
    'Model.kt': r'''package com.ss.ttvideoengine.model
import com.ss.ttvideoengine.Resolution
open class VideoModel(val resolutions:Array<Resolution?>?,val offline:Resolution?=null,val fail:Boolean=false) {
 fun getSupportResolutions():Array<Resolution?>? {if(fail) error("model failure");return resolutions}
}
''',
    'Fixtures.kt': r'''package xyz.kejiyu.hongguo.hooks
import com.ss.ttvideoengine.Resolution
import com.ss.ttvideoengine.model.VideoModel
import io.github.libxposed.api.Registry
object Preference {
 var reads=0
 @JvmStatic fun read(series:String?):Resolution?=Registry.invoke(
  Preference::class.java.getDeclaredMethod("read",String::class.java),listOf(series)) {
   reads++;Resolution.Standard
  } as? Resolution
}
class NonStaticPreference { fun read(series:String?):Resolution=Resolution.Standard }
class LegacyPreference {
 fun read(series:String?):Resolution?=Registry.invoke(
  LegacyPreference::class.java.getDeclaredMethod("read",String::class.java),listOf(series)) {Resolution.Standard} as? Resolution
 fun decode(series:String?):Resolution=Resolution.High
}
class LegacyController {
 val preference=LegacyPreference()
 var configs=0
 var last:Resolution?=kotlin.run { null }
 fun before(model:VideoModel?) {}
 fun load(model:VideoModel?,block:()->Unit = {}) {
  Registry.invoke(LegacyController::class.java.getDeclaredMethod("before",VideoModel::class.java),listOf(model)) {
   if(model?.fail==true) error("legacy native model failure")
   val values=model?.resolutions.orEmpty().filterNotNull()
   last=if(values.size<=1) values.firstOrNull() else preference.read("series").takeIf {it in values} ?: values.firstOrNull()
   configs++;block();
  }
 }
}
class Controller {
 var nativeCalls=0
 var configs=0
 var manualSwitches=0
 var preferenceWrites=0
 var prepares=0
 var last:Resolution?=null
 fun before(model:VideoModel?) {}
 fun beforeAgain(model:VideoModel?) {}
 fun manual(value:Resolution) {manualSwitches++;preferenceWrites++;last=value}
 fun load(model:VideoModel?,method:String="before",afterSelect:()->Unit = {}) {
  val entry=Controller::class.java.getDeclaredMethod(method,VideoModel::class.java)
  Registry.invoke(entry,listOf(model)) {
   nativeCalls++
   if(model?.fail==true) error("native model failure")
   if(model==null) return@invoke null
   val resolutions=model.resolutions.orEmpty().filterNotNull()
   last=if(resolutions.size<=1) resolutions.firstOrNull()
    else if(model.offline!=null) model.offline
    else Preference.read("series").takeIf {it in resolutions} ?: resolutions.firstOrNull()
   if(last!=null) configs++
   afterSelect()
   prepares++
   null
  }
 }
}
''',
    'Test.kt': r'''package xyz.kejiyu.hongguo.hooks
import com.ss.ttvideoengine.Resolution
import com.ss.ttvideoengine.model.VideoModel
import io.github.libxposed.api.Registry
import xyz.kejiyu.hongguo.MainHook
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
private var count=0
private fun verify(value:Boolean,title:String){check(value){title};count++;println("PASS $title")}
private fun model(vararg values:Resolution?)=VideoModel(arrayOf(*values))
private fun install(module:MainHook=MainHook(),method:String="read",type:String=Preference::class.java.name) {
 QualitySelection.install(module,Controller::class.java.classLoader,Controller::class.java.name,
  listOf("before","beforeAgain"),type,method)
}
fun main() {
 val cn="com.phoenix.read"
 val overseas="com.phoenix.read.oversea.gp"
 for(edition in listOf(cn,overseas)) {
  Registry.hooks.clear()
  Hooks.gMasterOn=false;Hooks.gMaxQualityOn=false
  install()
  verify(Registry.hooks.size==3,"$edition three passive selection hooks installed")
  val player=Controller()
  val high=model(Resolution.Standard,Resolution.SuperHigh,Resolution.ExtremelyHigh)
  player.load(high)
  verify(player.last==Resolution.Standard,"$edition disabled preserves native selection")
  Hooks.gMaxQualityOn=true
  player.load(high)
  verify(player.last==Resolution.Standard,"$edition feature without master preserves native selection")
  Hooks.gMasterOn=true;Hooks.gMaxQualityOn=false
  player.load(high)
  verify(player.last==Resolution.Standard,"$edition master without feature preserves native selection")
  Hooks.gMaxQualityOn=true
  val before=player.configs
  player.load(high)
  verify(player.last==Resolution.ExtremelyHigh,"$edition native preference selects supported highest")
  verify(player.configs==before+1,"$edition only original config executes once")
  verify(player.manualSwitches==0 && player.preferenceWrites==0,"$edition no manual switch or preference write")
  verify(Preference.read("outside")==Resolution.Standard,"$edition outside model scope unchanged")
  player.load(model(Resolution.Standard,Resolution.SuperHigh))
  verify(player.last==Resolution.SuperHigh,"$edition reused player cannot inherit previous higher quality")
  player.load(model(Resolution.ExtremelyHigh,Resolution.Standard,Resolution.EightK,Resolution.FourK))
  verify(player.last==Resolution.EightK,"$edition supported order does not control highest")
  player.load(model(Resolution.Standard,Resolution.ExtremelyHigh),"beforeAgain")
  verify(player.last==Resolution.ExtremelyHigh,"$edition every verified model entry scoped")
  player.load(model(Resolution.High))
  verify(player.last==Resolution.High,"$edition single definition remains native")
  val reads=Preference.reads
  player.load(VideoModel(arrayOf(Resolution.Standard,Resolution.ExtremelyHigh),Resolution.Standard))
  verify(player.last==Resolution.Standard && Preference.reads==reads,"$edition native offline branch never overridden")
  player.load(model())
  verify(player.last==null,"$edition empty support does not inject a resolution")
  player.load(VideoModel(null))
  verify(player.last==null,"$edition null support does not inject a resolution")
  player.load(model(Resolution.Unknown,Resolution.Standard,Resolution.Auto))
  verify(player.last==Resolution.Standard,"$edition auto and unknown do not outrank a known definition")
  player.load(model(null,Resolution.High,Resolution.SuperHigh))
  verify(player.last==Resolution.SuperHigh,"$edition null support entries ignored")
  val first=Controller();val next=Controller()
  first.load(high) {next.load(model(Resolution.Standard,Resolution.High));verify(Preference.read("outer")==Resolution.ExtremelyHigh,"$edition nested model restores outer scope")}
  verify(next.last==Resolution.High && first.last==Resolution.ExtremelyHigh,"$edition nested players retain separate selections")
  first.load(high) {next.load(null);verify(Preference.read("outer")==Resolution.ExtremelyHigh,"$edition nested null model does not leak outer scope")}
  verify(Preference.read("outside")==Resolution.Standard,"$edition scope removed after nested loads")
  val failure=runCatching {player.load(VideoModel(arrayOf(Resolution.Standard,Resolution.EightK),fail=true))}
  verify(failure.isFailure,"$edition original exception propagated")
  verify(Preference.read("outside")==Resolution.Standard,"$edition original exception cannot leak scope")
  val nativeBefore=player.nativeCalls
  player.load(null)
  verify(player.nativeCalls==nativeBefore+1,"$edition null model still proceeds once")
  val was=player.configs
  Hooks.gMaxQualityOn=false
  verify(player.configs==was,"$edition disabling never reconfigures cached engines")
  player.load(high)
  verify(player.last==Resolution.Standard,"$edition disable immediately restores later native loads")
  Hooks.gMaxQualityOn=true
  verify(player.configs==was+1,"$edition enabling does not touch current or preloaded engines")
  player.load(high)
  verify(player.last==Resolution.ExtremelyHigh,"$edition enabling takes effect on next native load")
  val beforeMany=player.nativeCalls
  val configsBeforeMany=player.configs
  val preparesBeforeMany=player.prepares
  repeat(300){index->player.load(if(index%2==0) high else model(Resolution.Standard,Resolution.High))}
  verify(player.nativeCalls==beforeMany+300,"$edition 300 sequential loads execute once each")
  verify(player.configs-configsBeforeMany==300 && player.prepares-preparesBeforeMany==300 && player.manualSwitches==0,"$edition sequential loads add no secondary switches")
  val pool=Executors.newFixedThreadPool(2)
  val entered=CountDownLatch(2);val release=CountDownLatch(1)
  val futures=listOf(Resolution.High,Resolution.ExtremelyHigh).map {want->pool.submit<Boolean> {
   val current=Controller()
   current.load(model(Resolution.Standard,want)) {
    entered.countDown();check(release.await(10,TimeUnit.SECONDS));check(Preference.read("thread")==want)
   }
   current.last==want && Preference.read("after")==Resolution.Standard
  }}
  verify(entered.await(10,TimeUnit.SECONDS),"$edition simultaneous preloads both reached native selection")
  release.countDown()
  verify(futures.all {it.get(10,TimeUnit.SECONDS)},"$edition cross-thread scope isolated and cleared")
  pool.shutdownNow()
 }
 Registry.hooks.clear()
 val failing=MainHook().apply {failAt=3}
 install(failing)
 verify(Registry.hooks.isEmpty(),"partial registration failure rolls back every hook")
 install()
 verify(Registry.hooks.size==3,"installation retry after rollback succeeds")
 Registry.hooks.clear()
 install(method="missing")
 verify(Registry.hooks.isEmpty(),"missing preference method fails closed")
 install(type=NonStaticPreference::class.java.name)
 verify(Registry.hooks.isEmpty(),"instance preference method rejected")
 QualitySelection.install(MainHook(),Controller::class.java.classLoader,Controller::class.java.name,
  listOf("before","missing"),Preference::class.java.name,"read")
 verify(Registry.hooks.isEmpty(),"all model signatures checked before registration")
 QualitySelection.install(MainHook(),Controller::class.java.classLoader,Controller::class.java.name,
  emptyList(),Preference::class.java.name,"read")
 verify(Registry.hooks.isEmpty(),"incomplete query never installs fallback switching")
 Registry.hooks.clear()
 val legacy=LegacyController()
 QualitySelection.install(MainHook(),legacy.javaClass.classLoader,legacy.javaClass.name,listOf("before"),
  LegacyPreference::class.java.name,"read","instance")
 verify(Registry.hooks.size==2,"legacy instance preference and model hook installed")
 Hooks.gMasterOn=true;Hooks.gMaxQualityOn=true
 legacy.load(model(Resolution.Standard,Resolution.ExtremelyHigh))
 verify(legacy.last==Resolution.ExtremelyHigh&&legacy.configs==1,"legacy actual native selection chooses supported highest once")
 verify(legacy.preference.read("outside")==Resolution.Standard,"legacy outside model scope unchanged")
 verify(legacy.preference.decode("outside")==Resolution.High,"legacy unrelated same parameter decode unchanged")
 val nested=LegacyController()
 legacy.load(model(Resolution.Standard,Resolution.ExtremelyHigh)) {
  nested.load(model(Resolution.Standard,Resolution.High))
  verify(legacy.preference.read("outer")==Resolution.ExtremelyHigh,"legacy nested selection restores caller scope")
 }
 verify(nested.last==Resolution.High,"legacy nested player has its own supported set")
 Hooks.gMaxQualityOn=false
 legacy.load(model(Resolution.Standard,Resolution.ExtremelyHigh))
 verify(legacy.last==Resolution.Standard,"legacy feature off preserves native selection")
 Hooks.gMaxQualityOn=true;Hooks.gMasterOn=false
 legacy.load(model(Resolution.Standard,Resolution.ExtremelyHigh))
 verify(legacy.last==Resolution.Standard,"legacy master off preserves native selection")
 Hooks.gMasterOn=true
 verify(runCatching {legacy.load(VideoModel(arrayOf(Resolution.Standard,Resolution.EightK),fail=true))}.isFailure,
  "legacy model exception is propagated")
 verify(legacy.preference.read("outside")==Resolution.Standard,"legacy exception clears scope")
 Registry.hooks.clear()
 QualitySelection.install(MainHook(),legacy.javaClass.classLoader,legacy.javaClass.name,listOf("before"),
  LegacyPreference::class.java.name,"read","static")
 verify(Registry.hooks.isEmpty(),"legacy wrong cached invocation mode rejected")
 QualitySelection.install(MainHook(),legacy.javaClass.classLoader,legacy.javaClass.name,listOf("before"),
  LegacyPreference::class.java.name,"read","unknown")
 verify(Registry.hooks.isEmpty(),"unknown preference mode rejected")
 QualitySelection.install(MainHook().apply {failAt=2},legacy.javaClass.classLoader,legacy.javaClass.name,listOf("before"),
  LegacyPreference::class.java.name,"read","instance")
 verify(Registry.hooks.isEmpty(),"legacy partial installation rolled back")
 for(value in Resolution.entries.filter {it !in setOf(Resolution.Auto,Resolution.Undefined,Resolution.Unknown)}) {
  verify(QualitySelection.highest(model(Resolution.Auto,value,Resolution.Undefined))==value,"rank known ${value.name}")
 }
 verify(QualitySelection.highest(model(Resolution.Auto,Resolution.Undefined,Resolution.Unknown))==null,"no arbitrary unknown definition selected")
 println("QUALITY $count assertions passed; JVM simulation only, not Android device acceptance")
}
''',
}


def main():
    parser = argparse.ArgumentParser(description='原生画质选择安装器回归，不安装或启动红果')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--minified', action='store_true')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    source = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    hooks = read_hooks(source)
    for obsolete in ('applyHighestViaController', 'applyHighestToKnownEngines', 'gControllerMaxResolution',
                     'gEngineMaxResolution', 'rememberAndApplyHighestResolution'):
        assert obsolete not in hooks, obsolete
    assert 'QualitySelection.install(module, classLoader, gNames.resolutionController' in hooks
    production = (source / 'QualitySelection.kt').read_text()
    assert 'configResolution' not in production
    assert 'getDeclaredMethod(preferenceMethod, String::class.java)' in production
    assert 'handles.forEach { runCatching { it.unhook() } }' in production
    assert 'if (it) mainHandler.post { applyHighest' not in hooks
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'

    def jar(group, artifact, version):
        found = list((cache / group / artifact / version).rglob('*.jar'))
        assert len(found) == 1, (group, artifact, version)
        return str(found[0])

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.1.0')
    compiler = ':'.join([jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.1.0'), stdlib,
                         jar('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.1.0'),
                         jar('org.jetbrains.kotlin', 'kotlin-daemon-embeddable', '2.1.0'),
                         jar('org.jetbrains.intellij.deps', 'trove4j', '1.0.20200330'),
                         jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.6.4'),
                         jar('org.jetbrains', 'annotations', '13.0')])
    with tempfile.TemporaryDirectory(prefix='hongguo-quality-regression-') as temp:
        work = Path(temp)
        for name, text in FILES.items():
            (work / name).write_text(text)
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn',
                        '-no-stdlib', '-no-reflect', '-classpath', stdlib, '-d', str(work / 'classes')]
                       + [str(path) for path in work.glob('*.kt')] + [str(source / 'QualitySelection.kt'), str(source / 'AdaptiveUiContracts.kt')], check=True)
        runtime = str(work / 'classes') + ':' + stdlib
        if args.minified:
            program = work / 'program.jar'
            libraries = work / 'libraries.jar'
            with zipfile.ZipFile(program, 'w') as app, zipfile.ZipFile(libraries, 'w') as lib:
                for path in (work / 'classes').rglob('*.class'):
                    name = path.relative_to(work / 'classes').as_posix()
                    destination = app if name.startswith(('xyz/kejiyu/hongguo/hooks/QualitySelection', 'xyz/kejiyu/hongguo/hooks/AdaptiveUiContracts')) else lib
                    destination.write(path, name)
            rules = work / 'rules.pro'
            rules.write_text('-dontwarn **\n-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.QualitySelection { *; }\n')
            output = work / 'minified'
            output.mkdir()
            home = os.environ.get('JAVA_HOME', '/usr/lib/jvm/java-17-openjdk-arm64')
            subprocess.run(['java', '-Xmx768m', '-cp', jar('com.android.tools.build', 'builder', '8.13.0'),
                            'com.android.tools.r8.R8', '--release', '--classfile', '--output', str(output),
                            '--lib', home, '--lib', str(libraries), '--lib', stdlib,
                            '--pg-conf', str(rules), str(program)], check=True)
            optimized = work / 'optimized.jar'
            with zipfile.ZipFile(optimized, 'w') as archive:
                for path in output.rglob('*.class'):
                    archive.write(path, path.relative_to(output).as_posix())
            runtime = str(optimized) + ':' + runtime
            print('R8 optimized actual QualitySelection installer and nested scope before regression')
        subprocess.run(['java', '-cp', runtime, 'xyz.kejiyu.hongguo.hooks.TestKt'], check=True)
    print('PASS production wiring excludes active switches and engine-wide reconfiguration')


if __name__ == '__main__':
    main()
