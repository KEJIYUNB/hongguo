import argparse
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description='真实原生倍速 setter/prepare Hook 与反射消费回归，不安装宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--minified', action='store_true')
    parser.add_argument('--source-root', type=Path, default=ROOT)
    args = parser.parse_args()
    source = ROOT / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'

    def jar(group, artifact, version):
        files = list((cache / group / artifact / version).rglob('*.jar'))
        if len(files) != 1:
            raise ValueError((group, artifact, version))
        return str(files[0])

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.1.0')
    compiler = ':'.join([jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.1.0'), stdlib,
                         jar('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.1.0'),
                         jar('org.jetbrains.kotlin', 'kotlin-daemon-embeddable', '2.1.0'),
                         jar('org.jetbrains.intellij.deps', 'trove4j', '1.0.20200330'),
                         jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.6.4'),
                         jar('org.jetbrains', 'annotations', '13.0')])
    tested_source = args.source_root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    native = (tested_source / 'install/SpeedHooks.kt').read_text()
    begin = native.index('        val percentPlayerClassName =')
    end_marker = '        LogUtil.info("原生播放器倍速入口已安装'
    if end_marker not in native:
        end_marker = '        val controllerClass = Class.forName(controllerClassName'
    end = native.index(end_marker, begin)
    install = native[begin:end]
    ads = (source / 'install/ServiceHooks.kt').read_text()
    ad_begin = ads.index('    try {\n        val c = Class.forName(gNames.adVideoEndClass')
    ad_end = ads.index('\n    try { val c =', ad_begin + 10)
    ad_install = ads[ad_begin:ad_end]
    logic = (tested_source / 'logic/PlaybackSpeed.kt').read_text()
    begin = logic.index('internal fun Hooks.findSpeedMethod(')
    end = logic.index('internal fun Hooks.applySpeedToFloatPlayer(', begin)
    reflection = logic[begin:end].replace('internal fun Hooks.', 'fun ')
    restore_source = (source / 'logic/PlayerVisibility.kt').read_text()
    restore_begin = restore_source.index('internal fun Hooks.setOneShortVideoControlsVisible(')
    restore_end = restore_source.index('internal fun Hooks.restoreShortVideoNativeControls(', restore_begin)
    restore = restore_source[restore_begin:restore_end].replace('internal fun Hooks.', 'fun ')

    api = r'''package io.github.libxposed.api
import java.lang.reflect.Method
interface XposedInterface {
 enum class ExceptionMode {PROTECTIVE}
 fun interface Hooker {fun intercept(chain:Chain):Any?}
 interface Chain {
  val thisObject:Any
  val args:List<Any?>
  fun getArg(index:Int)=args[index]
  fun proceed():Any?
  fun proceed(args:Array<Any?>):Any?
 }
}
object Registry {
 val hooks=LinkedHashMap<Method,XposedInterface.Hooker>()
 fun invoke(target:Any,method:Method,args:List<Any?>,native:(List<Any?>)->Any?):Any? {
  val chain=object:XposedInterface.Chain {
   override val thisObject=target
   override val args=args
   override fun proceed()=native(args)
   override fun proceed(args:Array<Any?>)=native(args.toList())
  }
  return hooks[method]?.let {it.intercept(chain)} ?: if(method !in hooks) chain.proceed() else null
 }
}
'''
    fixture = r'''package xyz.kejiyu.hongguo.hooks
import java.lang.reflect.Modifier
import java.lang.reflect.Method
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.Registry
import xyz.kejiyu.hongguo.MainHook
import xyz.kejiyu.hongguo.LogUtil
internal data class Names(val speedPlayer:String,val playerSpeedMethod:String,val playerMediaKeyMethod:String,
 val speedController:String="",val speedControllerSetMethod:String="",val speedControllerCacheMethod:String="",
 val adVideoEndClass:String="",val adVideoEndShowMethod:String="")
internal object TargetNames {const val OVERSEA_PACKAGE="oversea"}
internal object Hooks {
 var gMasterOn=false
 var gDefaultSpeedOn=false
 var gAdOn=false
 var gManualSpeedPriority=true
 var gDefaultSpeed=1.5f
 val gPkg="cn"
 var gNames=Names("","","")
 val gKnownPercentSpeedPlayers=java.util.WeakHashMap<Any,Boolean>()
 val mainHandler=Handler()
 var visiblePlayer:Any?=kotlin.run { null }
 fun defaultSpeedEnabledNow()=gMasterOn&&gDefaultSpeedOn
 fun defaultSpeedPercent()=(gDefaultSpeed*100).toInt()
 class Handler {
  val tasks=ArrayList<()->Unit>()
  fun postDelayed(action:()->Unit,delay:Long){tasks.add(action)}
 }
 fun install(module:MainHook,classLoader:ClassLoader) {
  fun hac(clazz:Class<*>,id:String,callback:(XposedInterface.Chain)->Any?) {}
  fun ham(clazz:Class<*>,name:String,id:String,callback:(XposedInterface.Chain)->Any?) {
   for(method in clazz.declaredMethods.filter {it.name==name}) module.hook(method).setId(id)
    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(Hooker {callback(it)})
  }
INSTALL
 }
REFLECTION
 fun installAd(module:MainHook,classLoader:ClassLoader) {
ADINSTALL
 }
}
class NativePlayer {
 var media="one"
 var actual=1f
 var calls=0
 var prepared=0
 fun e()=media
 fun a(percent:Int) {
  Registry.invoke(this,NativePlayer::class.java.getDeclaredMethod("a",Int::class.javaPrimitiveType),listOf(percent)) {
   calls++;actual=(it[0] as Int)/100f;Unit
  }
 }
 fun a(value:String)=value
 fun onPrepared() {
  Registry.invoke(this,NativePlayer::class.java.getDeclaredMethod("onPrepared"),emptyList()) {prepared++;Unit}
 }
 fun onRenderStart() {
  Registry.invoke(this,NativePlayer::class.java.getDeclaredMethod("onRenderStart"),emptyList()) {Unit}
 }
}
private object ClearRestoreFixture {
 data class ClearNames(val shortCleanManagerField:String="service",val shortCleanManagerMethod:String="leave",val shortControlsMethod:String="")
 var gNames=ClearNames()
 val gCleanManagerUnsupported=HashSet<String>()
 val gShortControlsUnsupported=HashSet<String>()
 fun isOversea74332()=false
 fun inOverseaHomeFeed(view:Any?)=false
 fun shortVideoHolderRoot(holder:Any):Any?=kotlin.run { null }
 fun findFieldValue(holder:Any,name:String):Any?=runCatching {
  holder.javaClass.getDeclaredField(name).apply{isAccessible=true}.get(holder)
 }.getOrNull()
RESTORE
}
class NativePairClear {
 var state=true
 var userAction=false
 var calls=0
 fun leave(value:Boolean,user:Boolean){state=value;userAction=user;calls++}
}
class NativeFlagClear {
 var state=true
 var calls=0
 fun leave(value:Boolean){state=value;calls++}
}
class NativeServiceHolder(@JvmField val service:Any)
class NativeAdLayer {
 var shown=0
 var cleaned=0
 fun l() {Registry.invoke(this,NativeAdLayer::class.java.getDeclaredMethod("l"),emptyList()) {shown++;Unit}}
 fun m() {cleaned++}
}
fun main() {
 var count=0
 fun expect(value:Boolean,title:String){check(value){title};count++}
 val player=NativePlayer()
 Hooks.gNames=Names(player.javaClass.name,"a","e")
 Hooks.install(MainHook(),player.javaClass.classLoader)
 expect(Registry.hooks.size==3,"actual setter and prepare/render lifecycle hooks installed")
 player.onPrepared()
 expect(player.actual==1f&&player.calls==0,"disabled module does not set playback speed")
 Hooks.gMasterOn=true;Hooks.gDefaultSpeedOn=true
 player.onPrepared()
 expect(player.actual==1.5f&&player.calls==1,"native engine receives actual 150 percent not just title")
 expect(!NativeSpeedPolicy.active(player,"one"),"module setter call cannot create manual hold")
 player.a(250)
 expect(player.actual==2.5f,"manual priority preserves real native long press speed")
 expect(!Hooks.applySpeedToPercentPlayer(player,"test"),"scheduled default cannot undo manual speed on same video")
 player.onRenderStart()
 expect(player.actual==2.5f,"render callback preserves active manual priority")
 player.media="two";player.onPrepared()
 expect(player.actual==1.5f,"new video restores configured default speed")
 expect(player.a("other")=="other","same-name non-speed overload remains native")
 Hooks.gManualSpeedPriority=false;player.a(75)
 expect(player.actual==1.5f,"module priority changes actual incoming native percent")
 Hooks.gDefaultSpeed=1.75f
 expect(Hooks.applySpeedToPercentPlayer(player,"setting")&&player.actual==1.75f,"changing default immediately calls renamed native setter")
 Hooks.gMasterOn=false;player.a(80)
 expect(player.actual==0.8f,"master off restores original speed setter")
 Hooks.gMasterOn=true;Hooks.gDefaultSpeedOn=false;player.a(100)
 expect(player.actual==1f,"feature off restores original speed setter")
 Hooks.gDefaultSpeedOn=true;NativeSpeedPolicy.reset()
 repeat(100){index->player.media="item"+index;player.onPrepared()}
 expect(player.actual==1.75f&&player.prepared==103,"reused player across 100 items uses real native setter")
 val ad=NativeAdLayer()
 Hooks.gNames=Hooks.gNames.copy(adVideoEndClass=ad.javaClass.name,adVideoEndShowMethod="l")
 Hooks.installAd(MainHook(),ad.javaClass.classLoader)
 Hooks.gMasterOn=false;Hooks.gAdOn=true;ad.l()
 expect(ad.shown==1,"ad master off preserves native display")
 Hooks.gMasterOn=true;Hooks.gAdOn=false;ad.l()
 expect(ad.shown==2,"ad independent switch off preserves display")
 Hooks.gAdOn=true;ad.l()
 expect(ad.shown==2,"renamed ad show entry actually blocked")
 ad.m()
 expect(ad.cleaned==1,"ad cleanup remains native")
 Hooks.gAdOn=false;ad.l()
 expect(ad.shown==3,"ad disabled immediately restores native display")
 val pairClear=NativePairClear()
 val pairHolder=NativeServiceHolder(pairClear)
 ClearRestoreFixture.setOneShortVideoControlsVisible(pairHolder,true)
 expect(!pairClear.state&&pairClear.userAction&&pairClear.calls==1,"actual restore consumer calls current two-flag service with false,true")
 ClearRestoreFixture.setOneShortVideoControlsVisible(pairHolder,false)
 expect(pairClear.calls==1,"visibility false cannot mutate native service")
 val flagClear=NativeFlagClear()
 ClearRestoreFixture.setOneShortVideoControlsVisible(NativeServiceHolder(flagClear),true)
 expect(!flagClear.state&&flagClear.calls==1,"actual restore consumer preserves original one-flag contract")
 println("ALL $count ACTUAL NATIVE SPEED/AD/CLEAR HOOK CHECKS PASSED")
}
'''.replace('\nINSTALL\n', '\n' + install + '\n').replace('\nREFLECTION\n', '\n' + reflection + '\n').replace('\nADINSTALL\n', '\n' + ad_install + '\n').replace('\nRESTORE\n', '\n' + restore + '\n')
    module = r'''package xyz.kejiyu.hongguo
import java.lang.reflect.Method
import io.github.libxposed.api.Registry
import io.github.libxposed.api.XposedInterface
class MainHook {
 fun hook(method:Method)=Builder(method)
 class Builder(val method:Method) {
  fun setId(id:String)=this
  fun setExceptionMode(mode:XposedInterface.ExceptionMode)=this
  fun intercept(hooker:XposedInterface.Hooker){Registry.hooks[method]=hooker}
 }
}
object LogUtil {
 fun info(msg:String){}
 fun debug(msg:String){}
 fun warn(msg:String){}
 fun incr(key:String){}
}
'''
    with tempfile.TemporaryDirectory(prefix='hongguo-native-speed-') as temp:
        work = Path(temp)
        for name, text in [('Api.kt', api), ('Fixture.kt', fixture), ('Module.kt', module)]:
            (work / name).write_text(text)
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn',
                        '-no-stdlib', '-no-reflect', '-classpath', stdlib, '-d', str(work / 'classes'),
                        *[str(p) for p in work.glob('*.kt')], str(source / 'NativeSpeedPolicy.kt'), str(source / 'AdaptiveUiContracts.kt')], check=True)
        runtime = str(work / 'classes') + ':' + stdlib
        if args.minified:
            program = work / 'program.jar'
            libraries = work / 'libraries.jar'
            with zipfile.ZipFile(program, 'w') as app, zipfile.ZipFile(libraries, 'w') as lib:
                for p in (work / 'classes').rglob('*.class'):
                    name = p.relative_to(work / 'classes').as_posix()
                    destination = app if name.startswith(('xyz/kejiyu/hongguo/hooks/NativeSpeedPolicy', 'xyz/kejiyu/hongguo/hooks/Hooks', 'xyz/kejiyu/hongguo/hooks/AdaptiveUiContracts')) else lib
                    destination.write(p, name)
            rules = work / 'rules.pro'
            rules.write_text('-dontwarn **\n-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.Hooks { *; }\n-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.NativeSpeedPolicy { *; }\n-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.AdaptiveUiContracts { *; }\n')
            output = work / 'minified'
            output.mkdir()
            subprocess.run(['java', '-Xmx768m', '-cp', jar('com.android.tools.build', 'builder', '8.13.0'),
                            'com.android.tools.r8.R8', '--release', '--classfile', '--output', str(output),
                            '--lib', os.environ.get('JAVA_HOME', '/usr/lib/jvm/java-17-openjdk-arm64'),
                            '--lib', str(libraries), '--lib', stdlib, '--pg-conf', str(rules), str(program)], check=True)
            optimized = work / 'optimized.jar'
            with zipfile.ZipFile(optimized, 'w') as archive:
                for p in output.rglob('*.class'):
                    archive.write(p, p.relative_to(output).as_posix())
            runtime = str(optimized) + ':' + runtime
        subprocess.run(['java', '-cp', runtime, 'xyz.kejiyu.hongguo.hooks.FixtureKt'], check=True)


if __name__ == '__main__':
    main()
