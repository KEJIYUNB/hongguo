import argparse
import importlib.util
import os
import re
from pathlib import Path
import subprocess
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description='核验实际混淆 UI 契约与画质提示 Hook，支持模块 R8，不安装宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--minified', action='store_true')
    parser.add_argument('--source-root', type=Path, default=ROOT)
    args = parser.parse_args()
    source = ROOT / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'

    def jar(group, artifact, version):
        paths = list((cache / group / artifact / version).rglob('*.jar'))
        if len(paths) != 1:
            raise ValueError(f'依赖不唯一: {group}:{artifact}:{version}')
        return str(paths[0])

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.1.0')
    compiler = ':'.join([jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.1.0'), stdlib,
                         jar('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.1.0'),
                         jar('org.jetbrains.kotlin', 'kotlin-daemon-embeddable', '2.1.0'),
                         jar('org.jetbrains.intellij.deps', 'trove4j', '1.0.20200330'),
                         jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.6.4'),
                         jar('org.jetbrains', 'annotations', '13.0')])
    spec = importlib.util.spec_from_file_location('quality_regression_fixtures', ROOT / 'tools/run_quality_regression.py')
    fixtures = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(fixtures)
    hooks = (args.source_root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks/install/QualityHooks.kt').read_text()
    begin = hooks.index('    if (gNames.qualityCapsule.isNotBlank()) {')
    end = hooks.index('\n    val resolutionNoticeClasses', begin)
    capsule = hooks[begin:end]
    predicate = re.search(r'internal fun Hooks\.qualityNoticeBlockingEnabled\(\): Boolean \{(.*?)\n\}',
                          (source / 'logic/WindowMode.kt').read_text(), re.S).group(1)
    tests = r'''package xyz.kejiyu.hongguo.hooks
import android.widget.Toast
import io.github.libxposed.api.Registry
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.MainHook
import xyz.kejiyu.hongguo.LogUtil
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
internal object TargetNames {const val CN_PACKAGE="com.phoenix.read"}
internal data class NoticeNames(val qualityCapsule:String,val qualityHelperClass:String,val qualityCapsuleFinishMethod:String,
 val qualityToast:String="android.widget.Toast",val qualityToastField:String="toast",val qualitySpinnerField:String="spinner",val qualityTextField:String="text")
internal object Hooks {
 var gMasterOn=false
 var gMaxQualityOn=false
 var gHideQualityNoticeOn=false
 var gNames=NoticeNames("","","")
 fun qualityNoticeBlockingEnabled():Boolean {
PREDICATE
 }
 fun install(module:MainHook,classLoader:ClassLoader,pkg:String) {
CAPSULE
 }
}
class Capsule {
 companion object {
  @JvmField var toast:Toast?=kotlin.run { null }
  @JvmField var spinner:Any?=kotlin.run { null }
  @JvmField var text:Any?=kotlin.run { null }
 }
}
class LegacyHelper {
 private fun create(style:Int) {}
 fun finish(msg:String,extra:String?,duration:Int,style:Int) {}
}
class CurrentHelper {
 companion object {
  @JvmStatic fun create(style:Int) {}
  @JvmStatic fun finish(msg:String,extra:String?,duration:Int,style:Int) {}
 }
}
fun main() {
 var checks=0
 fun expect(value:Boolean,name:String){check(value){name};checks++}
 for(type in listOf(LegacyHelper::class.java,CurrentHelper::class.java)) {
  Registry.hooks.clear()
  Hooks.gNames=NoticeNames(Capsule::class.java.name,type.name,"finish")
  Hooks.gMasterOn=false;Hooks.gHideQualityNoticeOn=false
  Hooks.install(MainHook(),type.classLoader,"com.phoenix.read")
  val finish=type.getDeclaredMethod("finish",String::class.java,String::class.java,Int::class.javaPrimitiveType,Int::class.javaPrimitiveType)
  val create=type.getDeclaredMethod("create",Int::class.javaPrimitiveType)
  val show=Toast::class.java.getDeclaredMethod("show")
  expect(Registry.hooks.keys==setOf(create,finish,show),"all actual capsule hooks installed ${type.name}")
  var calls=0
  Registry.invoke(create){calls++;}
  Registry.invoke(finish){calls++;}
  expect(calls==2,"master off preserves native paths")
  Hooks.gMasterOn=true
  Registry.invoke(create){calls++;}
  expect(calls==3,"notice off preserves native creation")
  Hooks.gHideQualityNoticeOn=true
  val tracked=Toast();Capsule.toast=tracked;Capsule.spinner=Any();Capsule.text=Any()
  Registry.invoke(create){calls++;}
  Registry.invoke(finish){calls++;}
  expect(calls==3,"enabled blocking skips both creation and completion")
  expect(tracked.cancelled==1&&Capsule.toast==kotlin.run { null }&&Capsule.spinner==kotlin.run { null }&&Capsule.text==kotlin.run { null },"only tracked quality window is cancelled")
  val ordinary=Toast()
  Registry.receiver=ordinary
  Registry.invoke(show){calls++;}
  expect(calls==4,"ordinary toast is not blocked")
  val quality=Toast();Capsule.toast=quality;Registry.receiver=quality
  Registry.invoke(show){calls++;}
  expect(calls==4&&quality.cancelled==1,"quality toast blocked before showing")
  Hooks.gMasterOn=false
  Registry.invoke(finish){calls++;}
  expect(calls==5,"master off restores native finish")
 }
 println("ALL $checks ACTUAL QUALITY CAPSULE HOOK CHECKS PASSED")
}
'''.replace('\nCAPSULE\n', '\n' + capsule + '\n').replace('\nPREDICATE\n', '\n' + predicate + '\n')
    with tempfile.TemporaryDirectory(prefix='hongguo-adaptive-ui-') as temp:
        work = Path(temp)
        api = fixtures.FILES['Api.kt'].replace('  val args:List<Any?>', '  val thisObject:Any?\n  val args:List<Any?>')
        api = api.replace(' val hooks=LinkedHashMap<Method,XposedInterface.Hooker>()',
                          ' var receiver:Any?=kotlin.run { null }\n val hooks=LinkedHashMap<Method,XposedInterface.Hooker>()')
        api = api.replace('   override val args=args', '   override val thisObject=receiver\n   override val args=args')
        (work / 'Api.kt').write_text(api)
        (work / 'Module.kt').write_text(fixtures.FILES['Module.kt'])
        (work / 'Toast.kt').write_text('package android.widget\nclass Toast {var cancelled=0;fun cancel(){cancelled++};fun show(){}}\n')
        (work / 'Engine.kt').write_text('package com.ss.ttvideoengine\nclass TTVideoEngine(val token:String)\nenum class Resolution {Standard}\n')
        (work / 'CapsuleTest.kt').write_text(tests)
        paths = [str(p) for p in work.glob('*.kt')] + [str(source / 'AdaptiveUiContracts.kt'),
            str(ROOT / 'tools/autoquery_audit_tests/AdaptiveUiContractTest.kt')]
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn',
                        '-no-stdlib', '-no-reflect', '-classpath', stdlib, '-d', str(work / 'classes'), *paths], check=True)
        runtime = str(work / 'classes') + ':' + stdlib
        if args.minified:
            program = work / 'program.jar'
            libraries = work / 'libraries.jar'
            with zipfile.ZipFile(program, 'w') as app, zipfile.ZipFile(libraries, 'w') as lib:
                for p in (work / 'classes').rglob('*.class'):
                    name = p.relative_to(work / 'classes').as_posix()
                    destination = app if name.startswith('xyz/kejiyu/hongguo/hooks/AdaptiveUiContracts') else lib
                    destination.write(p, name)
            rules = work / 'rules.pro'
            rules.write_text('-dontwarn **\n-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.AdaptiveUiContracts { *; }\n')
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
        for main_class in ('AdaptiveUiContractTestKt', 'CapsuleTestKt'):
            subprocess.run(['java', '-cp', runtime, 'xyz.kejiyu.hongguo.hooks.' + main_class], check=True)
    print('PASS actual quality capsule source and adaptive contracts; JVM only, device acceptance pending')


if __name__ == '__main__':
    main()
