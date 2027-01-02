import argparse
from pathlib import Path
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[1]


def section(text, start, end):
    return text[text.index(start):text.index(end)]


def main():
    parser = argparse.ArgumentParser(description='当前宿主设置行结构发现与注入回归，不安装宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    args = parser.parse_args()
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'

    def jar(group, artifact, version):
        files = list((cache / group / artifact / version).rglob('*.jar'))
        if len(files) != 1:
            raise ValueError(f'依赖不唯一: {group}:{artifact}:{version}')
        return str(files[0])

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.1.0')
    compiler = ':'.join([jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.1.0'), stdlib,
                         jar('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.1.0'),
                         jar('org.jetbrains.kotlin', 'kotlin-daemon-embeddable', '2.1.0'),
                         jar('org.jetbrains.intellij.deps', 'trove4j', '1.0.20200330'),
                         jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.6.4'),
                         jar('org.jetbrains', 'annotations', '13.0')])
    binding = (ROOT / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks/logic/SettingsBinding.kt').read_text()
    production = section(binding, 'internal data class LegacySettingsRowPlan(', 'internal fun Hooks.isBrightnessAction(')
    is_likely = section(binding, 'internal fun Hooks.isLikelySettingsActivity(', 'internal fun Hooks.installSettingsFooterFallback(')
    api = r'''package android.app
open class Activity { var isDestroyed=false; var isFinishing=false }
'''
    view = r'''package android.view
open class View
'''
    stubs = r'''package xyz.kejiyu.hongguo
object LogUtil {
 val records=ArrayList<String>()
 fun info(message:String){records.add("INFO $message")}
 fun warn(message:String){records.add("WARN $message")}
}
'''
    host = r'''package com.dragon.read.component.biz.impl.mine.settings
class SettingsActivity : android.app.Activity()
'''
    hooks = r'''package xyz.kejiyu.hongguo.hooks
import android.app.Activity
import android.view.View
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil

internal data class NativeSettingsSpec(
 val listMethods:Set<String>, val itemClass:String, val clickClass:String,
 val checkedClass:String?, val style:String, val callbackClass:String, val callbackMethod:String,
)
internal object Hooks {
 var gCurrentActivity:Activity?=null
 var gSettingsActivity:Activity?=null
 var panelOpens=0
 val mainHandler=Handler()
 class Handler { fun post(action:()->Unit){action()} }
 fun nativeSettingsSpec()=NativeSettingsSpec(emptySet(),"","",null,"native-arrow","","")
 fun showPanel(activity:Activity?){panelOpens++}
}
//LIKELY_HERE
//PRODUCTION_HERE
interface LegacyCallback { fun a(view:View,item:LegacyRow,index:Int) }
open class LegacyRow() {
 var d:CharSequence?=null
 var e:CharSequence?=null
 var k:LegacyCallback?=null
 constructor(title:CharSequence, callback:LegacyCallback):this(){d=title;k=callback}
}
class LegacyTemplate : LegacyRow() { init{d="账号与安全";e="登录与账号"} }
open class KmpEvent { fun a(message:String) {} }
interface KmpEventInterface { fun a(message:String) }
open class KmpEventClass { fun a(message:String) {} }
open class KmpClickable(
 val key:String?, val route:String?, val group:String?, val title:String?, val extra:String?, val desc:String?,
 val visible:Boolean, val type:Int, val clickable:Boolean, val dot:Boolean, val mask:Int,
) {
 fun d(event:KmpEvent) {}
}
class KmpPlain : KmpClickable("x","y","z","原生设置",null,null,true,3,true,false,0)
fun main() {
 var checks=0
 fun expect(value:Boolean,name:String){check(value){name};checks++}
 val activity=com.dragon.read.component.biz.impl.mine.settings.SettingsActivity()
 Hooks.gSettingsActivity=activity
 val rows=linkedSetOf<Any?>(LegacyTemplate(),LegacyTemplate(),LegacyTemplate())
 val mutable=rows.toMutableList()
 expect(Hooks.findLegacySettingsRowPlan(mutable)?.modelClass==LegacyRow::class.java,"legacy row model is discovered from common native type")
 expect(Hooks.findLegacySettingsRowPlan(mutable)?.callbackMethod?.name=="a","legacy callback signature is validated")
 expect(Hooks.injectNativeSettingsList(mutable,LegacyRow::class.java.classLoader),"legacy native list row injected")
 expect(mutable.size==4 && (mutable[0] as LegacyRow).d?.toString()=="模块设置","module entry uses native model constructor and title")
 val callback=(mutable[0] as LegacyRow).k
 expect(callback!=null && java.lang.reflect.Proxy.isProxyClass(callback!!.javaClass),"module row callback is a dynamic proxy")
 LegacyCallback::class.java.declaredMethods.single().invoke(callback,View(),mutable[0],0)
 expect(Hooks.panelOpens==1,"legacy module row callback opens panel")
 val duplicate=ArrayList<Any?>(mutable)
 expect(Hooks.injectNativeSettingsList(duplicate,LegacyRow::class.java.classLoader) && duplicate.size==4,"existing module row is not duplicated")
 expect(!Hooks.injectNativeSettingsList(listOf("not a row").toMutableList(),LegacyRow::class.java.classLoader),"invalid legacy list fails closed")
 //CALL_LIKELY_HERE
 val kmpRows=listOf<Any?>(KmpPlain(),KmpPlain())
 val kmpPlan=Hooks.findKmpSettingsRowPlan(kmpRows)
 expect(kmpPlan!=null && kmpPlan.rowClass==KmpClickable::class.java,"KMP row plan is discovered from native clickable base")
 expect(kmpPlan?.clickMethod?.name=="d" && kmpPlan.clickMethod.parameterCount==1,"KMP native click signature is validated")
 val moduleRow=Hooks.newKmpModuleRow(kmpPlan!!) as KmpClickable
 expect(moduleRow.title=="模块设置" && moduleRow.desc=="点击打开模块设置","KMP module row carries title and description")
 expect(moduleRow.clickable && !moduleRow.dot && moduleRow.visible,"KMP module row is an enabled visible arrow row")
 expect(Hooks.findKmpSettingsRowPlan(listOf("invalid"))==null,"invalid KMP list fails closed")
 println("ALL $checks CURRENT SETTINGS ENTRY CHECKS PASSED")
}
'''
    hooks = hooks.replace('//LIKELY_HERE', is_likely).replace('//PRODUCTION_HERE', production).replace(
        '//CALL_LIKELY_HERE', 'expect(Hooks.isLikelySettingsActivity(activity),"real settings activity predicate accepts host settings class")')
    with tempfile.TemporaryDirectory(prefix='hongguo-settings-entry-') as temp:
        work = Path(temp)
        files = [('Api.kt', api), ('View.kt', view), ('Stubs.kt', stubs), ('Host.kt', host), ('Fixture.kt', hooks)]
        for name, text in files:
            (work / name).write_text(text)
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn',
                        '-no-stdlib', '-no-reflect', '-classpath', stdlib, '-d', str(work / 'classes'),
                        *[str(work / name) for name, _ in files]], check=True)
        subprocess.run(['java', '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.FixtureKt'], check=True)
    print('PASS current legacy and KMP settings row factories; JVM only, device acceptance pending')


if __name__ == '__main__':
    main()
