from hook_sources import read_hooks
import argparse
import importlib.util
import os
import zipfile
from pathlib import Path
import subprocess
import tempfile


FILES = {
    'Context.kt': '''package android.content
fun apk(dex:Boolean=true):String {
 val file=java.io.File.createTempFile("sidebar-fixture-", ".apk").apply {deleteOnExit()}
 java.util.zip.ZipOutputStream(file.outputStream()).use { zip ->
  zip.putNextEntry(java.util.zip.ZipEntry(if(dex) "classes.dex" else "res/drawable/icon.png"))
  zip.write(byteArrayOf(1));zip.closeEntry()
 }
 return file.absolutePath
}
class ApplicationInfo(val sourceDir:String=apk(),val splitSourceDirs:Array<String>?=null)
open class Context(val applicationInfo:ApplicationInfo=ApplicationInfo())
interface SharedPreferences {
 fun getBoolean(key:String,default:Boolean):Boolean
 fun getString(key:String,default:String?):String?
 fun edit():Editor
 interface Editor {fun putBoolean(key:String,value:Boolean):Editor;fun putString(key:String,value:String):Editor;fun apply()}
}
class Prefs:SharedPreferences {
 val values=HashMap<String,Any>()
 override fun getBoolean(key:String,default:Boolean)=values[key] as? Boolean?:default
 override fun getString(key:String,default:String?)=values[key] as? String?:default
 override fun edit()=object:SharedPreferences.Editor {
  override fun putBoolean(key:String,value:Boolean):SharedPreferences.Editor {values[key]=value;return this}
  override fun putString(key:String,value:String):SharedPreferences.Editor {values[key]=value;return this}
  override fun apply() {}
 }
}
''',
    'Platform.kt': '''package android.os
class Looper {
 companion object {private val main=Looper();var offMain=false;fun getMainLooper()=main;fun myLooper()=if(offMain) null else main}
}
class Handler(looper:Looper) {
 fun post(task:Runnable):Boolean {synchronized(tasks){tasks.add(task)};return true}
 companion object {
  private val tasks=ArrayList<Runnable>()
  fun drain() {while(true){val task=synchronized(tasks){if(tasks.isEmpty()) null else tasks.removeAt(0)}?:return;task.run()}}
 }
}
''',
    'DexFile.kt': '''package dalvik.system
class DexFile(path:String) {
 fun entries():java.util.Enumeration<String> = java.util.Collections.enumeration(names)
 fun close() {closed++}
 companion object {var names:List<String> = emptyList();var closed=0}
}
''',
    'Hooks.kt': '''package xyz.kejiyu.hongguo.hooks
internal object Hooks {var gMasterOn=true}
''',
    'Compose.kt': '''package androidx.compose.runtime
interface Scope {fun invalidate()}
interface Composer {fun getRecomposeScope():Scope?}
interface l {fun h():Scope?}
interface z1 {fun getValue():Any?; fun setValue(item:Any?)}
interface a5 {fun getValue():Any?}
class TestScope:Scope {var invalidations=0;override fun invalidate(){invalidations++}}
class TestComposer(val scope:TestScope=TestScope()):Composer,l {override fun getRecomposeScope()=scope;override fun h()=scope}
''',
    'Modifier.kt': '''package androidx.compose.ui
interface Modifier
''',
    'Descriptor.kt': '''package kotlinx.serialization.descriptors
interface SerialDescriptor {fun getSerialName():String;fun getElementsCount():Int;fun getElementName(index:Int):String}
''',
    'Decoder.kt': '''package kotlinx.serialization.encoding
interface Decoder {fun beginStructure(descriptor:kotlinx.serialization.descriptors.SerialDescriptor):CompositeDecoder}
interface CompositeDecoder {
 fun decodeSequentially():Boolean
 fun decodeNullableSerializableElement(descriptor:kotlinx.serialization.descriptors.SerialDescriptor,index:Int,serializer:Any?,previous:Any?):Any?
 fun endStructure(descriptor:kotlinx.serialization.descriptors.SerialDescriptor)
}
''',
    'Model.kt': '''package com.dragon.read.kmp.mine.model
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
class n(val route:String?,val dark:String?,val id:Int?,val red:Boolean?,val title:String?,val icon:String?) {
 object Serializer {
  var valid=true
  val descriptor=object:SerialDescriptor {
   val names=listOf("cell_type","cell_name","jump_url","icon","dark_icon","red_dot_id")
   override fun getSerialName()=if(valid) "com.dragon.read.kmp.mine.model.SidebarFunctionItemModel" else "WrongModel"
   override fun getElementsCount()=names.size
   override fun getElementName(index:Int)=names[index]
  }
  fun deserialize(decoder:Decoder):n {
   val composite=decoder.beginStructure(descriptor)
   check(composite.decodeSequentially())
   fun value(index:Int)=composite.decodeNullableSerializableElement(descriptor,index,null,null)
   val result=n(value(2) as? String,value(4) as? String,value(0) as? Int,value(5) as? Boolean,value(1) as? String,value(3) as? String)
   composite.endStructure(descriptor)
   return result
  }
 }
}
''',
    'Pages.kt': '''package com.dragon.read.kmp.mine.sidebar
import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import com.dragon.read.kmp.mine.model.n
class Domestic {
 companion object {
  @JvmStatic fun group(items:List<*>,footer:()->Unit,click:()->Any?,modifier:Modifier?,composer:Composer,flags:Int) {}
  @JvmStatic fun item(item:n,index:Int,footer:(Composer,Int)->Unit,click:()->Any?,composer:Composer,flags:Int) {}
 }
}
class CnPage {
 companion object {
  @JvmStatic fun group(items:List<*>,footer:(Composer,Int)->Unit,click:()->Any?,modifier:Modifier?,composer:androidx.compose.runtime.l,flags:Int) {}
  @JvmStatic fun item(item:n,index:Int,footer:(Composer,Int)->Unit,click:()->Any?,composer:androidx.compose.runtime.l,flags:Int) {}
 }
}
class Overseas {
 companion object {
  @JvmStatic fun group(flags:Int,composer:Composer,items:List<*>,click:()->Any?,footer:(Composer,Int)->Unit) {}
  @JvmStatic fun item(item:n,index:Int,footer:(Composer,Int)->Unit,click:()->Any?,composer:Composer,flags:Int) {}
 }
}
class Decoy {
 companion object {
  @JvmStatic fun group(items:List<*>,footer:(Composer,Int)->Unit,click:()->Any?,composer:Composer,flags:Int) {}
 }
}
class Ambiguous {
 companion object {
  @JvmStatic fun group(items:List<*>,footer:(Composer,Int)->Unit,click:()->Any?,composer:Composer,flags:Int) {}
  @JvmStatic fun another(items:List<*>,footer:(Composer,Int)->Unit,click:()->Any?,modifier:Modifier?,composer:Composer,flags:Int) {}
  @JvmStatic fun item(item:n,index:Int,footer:(Composer,Int)->Unit,click:()->Any?,composer:Composer,flags:Int) {}
 }
}
''',
    'Test.kt': '''package xyz.kejiyu.hongguo.hooks
import android.content.Context
import android.content.Prefs
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.TestComposer
import com.dragon.read.kmp.mine.model.n
import com.dragon.read.kmp.mine.sidebar.*
import dalvik.system.DexFile
import io.github.libxposed.api.Registry
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.MainHook
private var checks=0
private fun verify(value:Boolean,name:String){check(value){name};checks++}
private fun row(id:Int?,title:String,route:String="app://$title")=n(route,"dark",id,false,title,"light")
fun main() {
 val cn=MineSidebarContract.target(CnPage::class.java)!!
 val overseas=MineSidebarContract.target(Overseas::class.java)!!
 verify(ComposeUiContract.isMutableState(androidx.compose.runtime.z1::class.java),"obfuscated mutable state")
 verify(!ComposeUiContract.isMutableState(androidx.compose.runtime.a5::class.java),"reject read-only state")
 verify(cn.listIndex==0&&cn.composerIndex==4&&cn.flagsIndex==5,"domestic signature discovered")
 verify(overseas.listIndex==2&&overseas.composerIndex==1&&overseas.flagsIndex==0,"overseas reordered signature discovered")
 verify(cn.shape.id.name=="id"&&cn.shape.title.name=="title"&&cn.shape.route.name=="route","serializer maps fields by markers not declaration order")
 verify(MineSidebarContract.target(Domestic::class.java)==null,"wrong function contract rejected")
 verify(MineSidebarContract.target(Decoy::class.java)==null,"unrelated lists rejected")
 verify(MineSidebarContract.target(Ambiguous::class.java)==null,"ambiguous methods rejected")
 n.Serializer.valid=false
 verify(MineSidebarContract.target(CnPage::class.java)==null,"incorrect serialization schema rejected")
 n.Serializer.valid=true
 val prefs=Prefs()
 MineSidebarControls.load(prefs)
 verify(!MineSidebarControls.enabled&&MineSidebarControls.hidden.isEmpty(),"default disabled")
 val raw=listOf(row(1,"添加好友"),row(2,"设置"),row(3,"我的钱包"),row(4,"游戏中心"))
 for(target in listOf(cn,overseas)) {
  MineSidebarControls.setEnabled(prefs,false)
  verify(MineSidebarControls.render(target,raw)===raw,"disabled returns exact native list")
  verify(MineSidebarControls.choices().map{it.title}==raw.map{it.title},"choices captured with filtering disabled")
  MineSidebarControls.setHidden(prefs,"type:3",true)
  MineSidebarControls.setEnabled(prefs,true)
  val filtered=MineSidebarControls.render(target,raw)
  verify(filtered.size==3&&filtered.none{it===raw[2]},"entire row removed")
  verify(raw.size==4&&raw[2].title=="我的钱包","native source never mutated")
  verify(MineSidebarControls.choices().size==4,"hidden row stays in editor")
  val twice=MineSidebarControls.render(target,filtered)
  verify(twice.size==3&&MineSidebarControls.choices().size==4,"restart wrapper retains full source")
  Hooks.gMasterOn=false
  verify(MineSidebarControls.render(target,twice)===raw,"master disabled restores original identities and order")
  Hooks.gMasterOn=true
  MineSidebarControls.setHidden(prefs,"type:3",false)
  verify(MineSidebarControls.render(target,twice)===raw,"unchecking restores source from restart wrapper")
  MineSidebarControls.setHidden(prefs,"type:3",true)
  verify(MineSidebarControls.render(target,raw.reversed()).size==3,"reorder uses type not index")
  val renamed=raw.map{if(it.id==3)row(3,"钱包新名称") else it}
  verify(MineSidebarControls.render(target,renamed).size==3,"renamed title retains stable identity")
  val expanded=raw+row(88,"新功能")
  verify(MineSidebarControls.render(target,expanded).size==4,"unknown new entrance visible by default")
  verify(MineSidebarControls.render(target,raw.filter{it.id!=3}).size==3,"absent row harmless")
  verify("type:3" in MineSidebarControls.hidden,"absent selection retained")
  verify(MineSidebarControls.render(target,raw).size==3,"returning row blocked again")
  MineSidebarControls.setEnabled(prefs,false)
  verify(MineSidebarControls.render(target,filtered)===raw,"mode disabled restores full source")
 }
 val discoveries=MineSidebarPolicy.discover(listOf(1,1,null,null),listOf("A","B","C","D"),listOf("url:a","url:b","",""))
 verify(discoveries.map{it?.key}==listOf("route:url:a","route:url:b","title:C","title:D"),"safe route and title fallbacks")
 val duplicates=MineSidebarPolicy.discover(listOf(1,1),listOf("相同","相同"),listOf("same","same"))
 verify(duplicates.all{it==null},"ambiguous duplicate remains native")
 verify(!MineSidebarPolicy.blocked(true,true,setOf("type:1"),null),"unresolved never blocked")
 verify(MineSidebarPolicy.discover(listOf(1),emptyList(),emptyList()).isEmpty(),"malformed metadata rejected")
 val keys=setOf("type:1","title:中文,百分% +","route:app://x?a=1&b=2")
 verify(MineSidebarPolicy.decode(MineSidebarPolicy.encode(keys))==keys,"encoded keys roundtrip")
 verify(MineSidebarPolicy.decode("%XX,").isEmpty(),"broken encoding ignored")
 val previous=MineSidebarControls.hidden
 MineSidebarControls.load(prefs)
 verify(MineSidebarControls.hidden==previous,"preferences survive reload")
 MineSidebarControls.setEnabled(prefs,true)
 raw.forEach{MineSidebarControls.setHidden(prefs,"type:${it.id}",true)}
 val allHidden=MineSidebarControls.render(cn,raw)
 verify(allHidden.isEmpty()&&MineSidebarControls.choices().size==4,"all hidden remains recoverable")
 MineSidebarControls.setEnabled(prefs,false)
 verify(MineSidebarControls.render(cn,allHidden)===raw,"all hidden reversible")
 verify(MineSidebarControls.render(cn,listOf("unknown"))==listOf("unknown"),"unmatched model unchanged")
 verify(MineSidebarControls.choices().isEmpty(),"unmatched model clears stale choices")
 verify(MineSidebarControls.render(cn,emptyList<Any>()).isEmpty(),"empty native list unchanged")
 DexFile.names=listOf(CnPage::class.java.name,Decoy::class.java.name,"outside.Package")
 verify(MineSidebarControls.discover(Context(),CnPage::class.java.classLoader)?.method==cn.method,"enumerated runtime structure discovered")
 verify(DexFile.closed>0,"dex files closed")
 val opened=DexFile.closed
 val splitContext=Context(android.content.ApplicationInfo(android.content.apk(),arrayOf(android.content.apk(false))))
 verify(MineSidebarControls.discover(splitContext,CnPage::class.java.classLoader)?.method==cn.method,"resource-only language and ABI splits ignored")
 verify(DexFile.closed==opened+1,"resource-only split never sent to dex loader")
 DexFile.names=listOf(CnPage::class.java.name,Overseas::class.java.name)
 verify(MineSidebarControls.discover(Context(),CnPage::class.java.classLoader)==null,"ambiguous owner rejected")
 DexFile.names=listOf(CnPage::class.java.name,Decoy::class.java.name)
 MineSidebarControls.install(MainHook(),CnPage::class.java.classLoader,Context())
 repeat(100){if(Registry.hooks.isEmpty()){Thread.sleep(5);Handler.drain()}}
 verify(Registry.hooks.containsKey(cn.method),"background query installs exact group hook")
 val composer=TestComposer()
 var calls=0
 var lastArgs:Array<Any?>?=null
 val args=arrayOf<Any?>(raw,({_:androidx.compose.runtime.Composer,_:Int->Unit}),({}),null,composer,0)
 fun renderHook(input:Array<Any?>):List<*> {
  val chain=object:XposedInterface.Chain {
   override val thisObject:Any?=null
   override val args=input.toList()
   override fun proceed():Any? {calls++;lastArgs=input;return input[0]}
   override fun proceed(args:Array<Any?>):Any? {calls++;lastArgs=args;return args[0]}
  }
  return Registry.hooks[cn.method]!!.intercept(chain) as List<*>
 }
 MineSidebarControls.setEnabled(prefs,true)
 val hooked=renderHook(args)
 verify(hooked.isEmpty(),"hook filters selected full native list")
 verify(lastArgs!![5]==1,"restart forced through native compose skip guard")
 verify(lastArgs!![1]===args[1]&&lastArgs!![2]===args[2]&&lastArgs!![3]===args[3],"callbacks modifiers preserved")
 verify(calls==1,"native group invoked once")
 val before=composer.scope.invalidations
 MineSidebarControls.setHidden(prefs,"type:1",false)
 verify(composer.scope.invalidations==before+1,"selection invalidates captured parent compose scope")
 val resumed=renderHook(args.copyOf().apply{this[0]=hooked})
 verify(resumed.size==1&&(resumed[0] as n).id==1,"filtered restart input can restore one row")
 Hooks.gMasterOn=false
 MineSidebarControls.refresh()
 verify(renderHook(args.copyOf().apply{this[0]=resumed})===raw,"master restoration via production hook")
 Hooks.gMasterOn=true
 Looper.offMain=true
 val invalid=composer.scope.invalidations
 MineSidebarControls.refresh()
 verify(composer.scope.invalidations==invalid,"off-main refresh deferred")
 verify(renderHook(args)===raw,"off-main render preserves native list")
 Looper.offMain=false
 Handler.drain()
 verify(composer.scope.invalidations==invalid+1,"deferred refresh reaches main")
 println("PASS $checks mine sidebar runtime, schema, discovery, persistence and restoration checks")
}
'''
}


def main():
    parser = argparse.ArgumentParser(description='我的侧栏真实 Kotlin 查询契约、列表过滤和恢复的 JVM 模拟，不安装 APK')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--minified', action='store_true')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    spec = importlib.util.spec_from_file_location('sidebar_test_base', root / 'tools/run_home_channel_regression.py')
    base = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(base)
    files = dict(FILES)
    for name in ['Api.kt', 'Module.kt']:
        files[name] = base.FILES[name]
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'

    def jar(group, artifact, version):
        matches = list((cache / group / artifact / version).rglob('*.jar'))
        assert len(matches) == 1, (group, artifact, version)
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
    hooks = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    production = ['ComposeUiContract.kt', 'MineSidebarPolicy.kt', 'MineSidebarContract.kt', 'MineSidebarControls.kt']
    with tempfile.TemporaryDirectory(prefix='hongguo-mine-sidebar-') as directory:
        work = Path(directory)
        for name, content in files.items():
            (work / name).write_text(content)
        sources = list(work.glob('*.kt')) + [hooks / name for name in production]
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn',
                        '-no-stdlib', '-no-reflect', '-classpath', stdlib, '-d', str(work / 'classes')]
                       + list(map(str, sources)), check=True)
        runtime = str(work / 'classes') + ':' + stdlib
        if args.minified:
            program = work / 'program.jar'
            libraries = work / 'libraries.jar'
            with zipfile.ZipFile(program, 'w') as app, zipfile.ZipFile(libraries, 'w') as lib:
                for item in (work / 'classes').rglob('*.class'):
                    name = item.relative_to(work / 'classes').as_posix()
                    target = app if name.startswith('xyz/kejiyu/hongguo/hooks/MineSidebar') else lib
                    target.write(item, name)
            rules = work / 'r8.pro'
            rules.write_text('-dontwarn **\n-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.MineSidebar** { *; }\n')
            output = work / 'minified'
            output.mkdir()
            home = os.environ.get('JAVA_HOME', '/usr/lib/jvm/java-17-openjdk-arm64')
            subprocess.run(['java', '-Xmx768m', '-cp', jar('com.android.tools.build', 'builder', '8.13.0'),
                            'com.android.tools.r8.R8', '--release', '--classfile', '--output', str(output),
                            '--lib', home, '--lib', str(libraries), '--lib', stdlib,
                            '--pg-conf', str(rules), str(program)], check=True)
            optimized = work / 'minified.jar'
            with zipfile.ZipFile(optimized, 'w') as archive:
                for item in output.rglob('*.class'):
                    archive.write(item, item.relative_to(output).as_posix())
            runtime = str(optimized) + ':' + runtime
        subprocess.run(['java', '-cp', runtime, 'xyz.kejiyu.hongguo.hooks.TestKt'], check=True)
    source = read_hooks(hooks)
    assert 'MineSidebarControls.load(gPrefs!!)' in source
    assert 'MineSidebarControls.install(module, classLoader, appCtx)' in source
    master = source[source.index('    internal fun setMasterEnabled('):source.index('    internal fun doToggle(')]
    assert master.index('gMasterOn = enabled') < master.index('MineSidebarControls.refresh()')
    assert 'MineSidebarEditor.show(act, p)' in source
    print('PASS 4 production preferences, installer, master and editor wiring checks')


if __name__ == '__main__':
    main()
