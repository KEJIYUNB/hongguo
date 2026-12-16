from hook_sources import read_hooks
import argparse
import importlib.util
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile


FILES = {
    'Tone.kt': '''package com.dragon.read.kmp.mine.page.model
enum class MineForegroundTone { Light, Dark }
''',
    'Id.kt': '''package com.dragon.read.kmp.mine.config
enum class JgZoneItemId { Order, Message, GameCenter, Appointment, Future, Unknown }
''',
    'Flow.kt': '''package kotlinx.coroutines.flow
interface StateFlow
''',
    'State.kt': '''package androidx.compose.runtime
interface State
''',
    'Models.kt': '''package fixture
import com.dragon.read.kmp.mine.config.JgZoneItemId
class Prompt(val token:String="native")
class Item(val subtitle:String,val id:JgZoneItemId,val enabled:Boolean,val title:String,val count:Long,val prompt:Prompt?) {
 companion object {
  @JvmStatic fun changed(original:Item,title:String?,subtitle:String?,red:Boolean,prompt:Prompt?,mask:Int)=
   Item(if(mask and 4!=0) original.subtitle else subtitle!!,original.id,original.enabled,
    if(mask and 2!=0) original.title else title!!,original.count,if(mask and 16!=0) original.prompt else prompt)
 }
}
class OtherItem(val subtitle:String,val id:JgZoneItemId,val title:String,val prompt:Prompt?,val amount:Long) {
 companion object {
  @JvmStatic fun copied(original:OtherItem,title:String?,subtitle:String?,red:Boolean,prompt:Prompt?,mask:Int)=
   OtherItem(if(mask and 4!=0) original.subtitle else subtitle!!,original.id,
    if(mask and 2!=0) original.title else title!!,if(mask and 16!=0) original.prompt else prompt,original.amount)
 }
}
interface Node {
 fun nativeKey():String
 class Function(val data:Item):Node {override fun nativeKey()="function:${data.id}"}
 class Banner(val payload:List<String>):Node {override fun nativeKey()="mine-function-banner"}
 class Other(val payload:List<String>):Node {override fun nativeKey()="mine-function-banner-other"}
 class More:Node {val label="更多\\n功能";val key="mine-function-more";override fun nativeKey()=key}
}
interface OtherNode {
 fun stable():String
 class Function(val value:OtherItem):OtherNode {override fun stable()="function:${value.id}"}
 class Banner(val payload:List<String>):OtherNode {override fun stable()="mine-function-banner"}
 class More:OtherNode {val key="mine-function-more";val label="更多\\n功能";override fun stable()=key}
}
class CnState(val sticky:Boolean,val rows:List<Node>,val prompt:Prompt,val nativeFlag:Boolean) {
 companion object {
  @JvmStatic fun rebuilt(source:CnState,rows:List<Node>?,prompt:Prompt?,sticky:Boolean,nativeFlag:Boolean,mask:Int)=
   CnState(if(mask and 4!=0) source.sticky else sticky,if(mask and 1!=0) source.rows else rows!!,
    if(mask and 2!=0) source.prompt else prompt!!,if(mask and 8!=0) source.nativeFlag else nativeFlag)
 }
}
class OsState(val prompt:Prompt,val rows:List<OtherNode>) {
 companion object {
  @JvmStatic fun recreated(source:OsState,rows:List<OtherNode>?,prompt:Prompt?,mask:Int)=
   OsState(if(mask and 2!=0) source.prompt else prompt!!,if(mask and 1!=0) source.rows else rows!!)
 }
}
class Entry(val show:Boolean,val dot:Boolean)
class Manager
class NativeArguments
class BrokenState(val rows:List<String>,val prompt:Prompt)
''',
    'Test.kt': '''package xyz.kejiyu.hongguo.hooks
import android.content.ApplicationInfo
import android.content.Context
import android.content.Prefs
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.TestComposer
import com.dragon.read.kmp.mine.config.JgZoneItemId
import com.dragon.read.kmp.mine.page.ui.CnPage
import com.dragon.read.kmp.mine.page.ui.OsPage
import com.dragon.read.kmp.mine.page.ui.Decoy
import com.dragon.read.kmp.mine.page.ui.Ambiguous
import dalvik.system.DexFile
import fixture.*
import io.github.libxposed.api.Registry
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.MainHook
private var checks=0
private fun verify(value:Boolean,name:String){check(value){name};checks++}
private fun item(id:JgZoneItemId,title:String)=Item("subtitle:$title",id,true,title,37,Prompt())
private fun other(id:JgZoneItemId,title:String)=OtherItem("subtitle:$title",id,title,Prompt(),83)
private fun rows(target:MineCardsTarget,state:Any)=target.shape.rows.get(state) as List<*>
fun main() {
 val cn=MineCardsContract.target(CnPage::class.java)!!
 val os=MineCardsContract.target(OsPage::class.java)!!
 verify(cn.composerIndex==17&&cn.flagsIndex==18&&cn.entryIndex==6,"domestic contract indices")
 verify(os.composerIndex==15&&os.flagsIndex==16&&os.entryIndex==6,"overseas shorter contract indices")
 verify(cn.shape.rows.name=="rows"&&cn.shape.function.name=="data"&&cn.shape.id.name=="id","structural generic field discovery")
 verify(os.shape.rows.name=="rows"&&os.shape.function.name=="value","different overseas fields discovered")
 verify(MineCardsContract.target(Decoy::class.java)==null,"unrelated static composable rejected")
 verify(MineCardsContract.target(Ambiguous::class.java)==null,"multiple entry methods rejected")
 verify(MineCardsContract.shape(BrokenState::class.java)==null,"non-native list schema rejected")
 val originalItem=item(JgZoneItemId.Order,"商城")
 verify(MineCardsContract.titleField(cn.shape,originalItem)?.name=="title","title copied marker resolves renamed field")
 verify(originalItem.title=="商城"&&originalItem.subtitle=="subtitle:商城"&&originalItem.count==37L,"title marker probe leaves original unchanged")
 val raw=listOf<Node>(Node.Function(originalItem),Node.Function(item(JgZoneItemId.Message,"消息")),
  Node.Banner(listOf("promotion")),Node.Function(item(JgZoneItemId.GameCenter,"游戏中心")),Node.More())
 val rawOther=listOf<OtherNode>(OtherNode.Function(other(JgZoneItemId.Order,"商城")),
  OtherNode.Function(other(JgZoneItemId.Message,"消息")),OtherNode.Banner(listOf("promotion")),
  OtherNode.Function(other(JgZoneItemId.GameCenter,"游戏中心")),OtherNode.More())
 val source=CnState(true,raw,Prompt("session"),true)
 val overseas=OsState(Prompt("overseas"),rawOther)
 val prefs=Prefs()
 MineCardsControls.load(prefs)
 verify(!MineCardsControls.enabled&&!MineCardsControls.individual&&MineCardsControls.hidden.isEmpty(),"new optional feature defaults disabled and whole mode selected")
 val entry=Entry(true,true)
 for ((target,native) in listOf(cn to source,os to overseas)) {
  MineCardsControls.setEnabled(prefs,false)
  MineCardsControls.setIndividual(prefs,false)
  prefs.edit().putBoolean("mine_cards_hide_banner",true).apply()
  MineCardsControls.load(prefs)
  val alone=MineCardsControls.render(target,native,entry)
  val originals=rows(target,native)
  val kept=rows(target,alone.first)
  verify(kept.size==4&&kept.none{it===originals[2]},"banner-only preference removes the native banner while whole section is off")
  verify(kept.indices.all{kept[it]===originals[if(it<2)it else it+1]},"banner removal preserves button identity and order")
  verify(alone.second===entry&&MineCardsControls.hidden.isEmpty(),"banner-only mode leaves more and button selections untouched")
  Hooks.gMasterOn=false
  verify(MineCardsControls.render(target,alone.first,alone.second).first===native,"master off restores original banner")
  Hooks.gMasterOn=true
  MineCardsControls.setEnabled(prefs,true)
  MineCardsControls.setIndividual(prefs,true)
  MineCardsControls.setHidden(prefs,"type:Message",true)
  val combined=MineCardsControls.render(target,alone.first,entry)
  verify(rows(target,combined.first)==listOf(originals[0],originals[3],originals[4]),"banner plus explicitly selected button")
  MineCardsControls.setHidden(prefs,"type:Message",false)
  MineCardsControls.setEnabled(prefs,false)
  MineCardsControls.setIndividual(prefs,false)
  prefs.edit().putBoolean("mine_cards_hide_banner",false).apply()
  MineCardsControls.load(prefs)
  verify(MineCardsControls.render(target,combined.first,entry).first===native,"switch off restores exact source after recompose")
  val untouched=MineCardsControls.render(target,native,entry)
  verify(untouched.first===native&&untouched.second===entry,"disabled exact native state and entry")
  val choices=MineCardsControls.choices()
  verify(choices.map{it.title}==listOf("商城","消息","游戏中心","更多功能"),"full runtime button choices excludes banner")
  verify(choices.map{it.key}==listOf("type:Order","type:Message","type:GameCenter","native:mine-function-more"),"stable business ids not positions")
  MineCardsControls.setEnabled(prefs,true)
  val hidden=MineCardsControls.render(target,native,entry)
  verify(rows(target,hidden.first).isEmpty(),"plain main switch hides full region")
  verify(!(hidden.second as Entry).show&&!(hidden.second as Entry).dot,"empty section suppresses native large-screen more fallback")
  verify(rows(target,native).size==5,"source list not mutated by whole hide")
  verify(MineCardsControls.choices().size==4,"whole hide still discovers complete button list")
  if(native is CnState) verify((hidden.first as CnState).prompt===native.prompt&&(hidden.first as CnState).sticky&&
    (hidden.first as CnState).nativeFlag,"copy preserves all domestic metadata")
  else verify((hidden.first as OsState).prompt===(native as OsState).prompt,"copy preserves overseas metadata")
  val copiedAgain=MineCardsControls.render(target,hidden.first,hidden.second)
  verify(rows(target,copiedAgain.first).isEmpty()&&MineCardsControls.choices().size==4,"restart wrapper keeps full original inventory")
  MineCardsControls.setIndividual(prefs,true)
  val individual=MineCardsControls.render(target,copiedAgain.first,copiedAgain.second)
  verify(individual.first===native&&individual.second===entry,"individual with no choices restores entire source")
  MineCardsControls.setHidden(prefs,"type:Message",true)
  val selected=MineCardsControls.render(target,hidden.first,hidden.second)
  verify(rows(target,selected.first).size==4,"one button only removed")
  verify(selected.second===entry,"non-empty native more-entry configuration preserved")
  verify(rows(target,selected.first).any{it===rows(target,native)[2]},"individual mode preserves banner")
  verify(rows(target,selected.first).none{it===rows(target,native)[1]},"selected message wrapper removed completely")
  verify(rows(target,selected.first).filterIndexed{index,_->index<1}.first()===rows(target,native).first(),"unselected identity preserved")
  MineCardsControls.setHidden(prefs,"native:mine-function-more",true)
  val noMore=MineCardsControls.render(target,selected.first,selected.second)
  verify(rows(target,noMore.first).size==3,"native more button independently selectable")
  MineCardsControls.setEnabled(prefs,false)
  val restored=MineCardsControls.render(target,noMore.first,noMore.second)
  verify(restored.first===native&&restored.second===entry,"disabled restores source state and original more config")
  verify("type:Message" in MineCardsControls.hidden,"disabling preserves blocked selection")
  MineCardsControls.setEnabled(prefs,true)
  Hooks.gMasterOn=false
  verify(MineCardsControls.render(target,noMore.first,noMore.second).first===native,"master off restores original state")
  Hooks.gMasterOn=true
  MineCardsControls.setHidden(prefs,"type:Message",false)
  MineCardsControls.setHidden(prefs,"native:mine-function-more",false)
  verify(MineCardsControls.render(target,noMore.first,noMore.second).first===native,"unchecking restores wrapped source")
 }
 MineCardsControls.setIndividual(prefs,true)
 MineCardsControls.setHidden(prefs,"type:Message",true)
 val reversed=CnState(true,raw.reversed(),source.prompt,true)
 verify(rows(cn,MineCardsControls.render(cn,reversed,entry).first).none{it===raw[1]},"reordering cannot change chosen target")
 val renamed=raw.map { if(it===raw[1]) Node.Function(item(JgZoneItemId.Message,"消息改名")) else it }
 verify(rows(cn,MineCardsControls.render(cn,CnState(false,renamed,source.prompt,false),entry).first).size==4,"title rename keeps stable business id")
 val expanded=CnState(false,raw+Node.Function(item(JgZoneItemId.Future,"新按钮")),source.prompt,false)
 verify(rows(cn,MineCardsControls.render(cn,expanded,entry).first).size==5,"new dynamic button shown by default")
 val absent=CnState(false,raw.filter{it!==raw[1]},source.prompt,false)
 MineCardsControls.render(cn,absent,entry)
 verify("type:Message" in MineCardsControls.hidden,"temporarily absent selection retained")
 verify(rows(cn,MineCardsControls.render(cn,source,entry).first).size==4,"returning item remains blocked")
 val duplicated=MineCardsPolicy.discover(listOf("type:Message","type:Message"),listOf("A","B"))
 verify(duplicated.all{it==null},"duplicate id ambiguous buttons never blocked")
 val duplicates=CnState(false,listOf(Node.Function(item(JgZoneItemId.Message,"A")),Node.Function(item(JgZoneItemId.Message,"B"))),source.prompt,false)
 verify(MineCardsControls.render(cn,duplicates,entry).first===duplicates,"ambiguous duplicate state remains native")
 val unknown=CnState(false,listOf(Node.Function(item(JgZoneItemId.Unknown,"未知按钮"))),source.prompt,false)
 verify(MineCardsControls.render(cn,unknown,entry).first===unknown,"unknown business enum never guessed")
 val keys=setOf("type:Message","title:中文,+%","native:test/a?b=1")
 verify(MineCardsPolicy.decode(MineCardsPolicy.encode(keys))==keys,"selection encoding roundtrip")
 verify(MineCardsPolicy.decode("%XY,").isEmpty(),"malformed encoded key ignored")
 val saved=MineCardsControls.hidden
 MineCardsControls.load(prefs)
 verify(MineCardsControls.hidden==saved&&MineCardsControls.enabled&&MineCardsControls.individual,"mode and choices persisted")
 verify(MineCardsPolicy.discover(emptyList(),listOf("x")).isEmpty(),"misaligned metadata rejected")
 val onlyButtons=CnState(true,raw.filter{it !is Node.Banner},source.prompt,true)
 MineCardsControls.setEnabled(prefs,false)
 prefs.edit().putBoolean("mine_cards_hide_banner",true).apply()
 MineCardsControls.load(prefs)
 verify(MineCardsControls.render(cn,onlyButtons,entry).first===onlyButtons,"no banner leaves whole row intact")
 val other=Node.Other(listOf("promotion"))
 val follow=Node.Function(item(JgZoneItemId.Future,"追更"))
 val later=CnState(true,listOf(raw[2],raw[1],follow,other),source.prompt,true)
 val laterOut=MineCardsControls.render(cn,later,entry)
 verify(rows(cn,laterOut.first)==listOf(raw[1],follow,other),"late first-position banner removed without hiding message, follow or similar key")
 val single=CnState(true,listOf(raw[2]),source.prompt,true)
 val empty=MineCardsControls.render(cn,single,entry)
 verify(rows(cn,empty.first).isEmpty()&&!(empty.second as Entry).show,"banner-only list leaves no more placeholder")
 prefs.edit().putBoolean("mine_cards_hide_banner",false).apply()
 MineCardsControls.load(prefs)
 val original=MineCardsControls.render(cn,empty.first,empty.second)
 verify(original.first===single&&original.second===entry,"banner-only group restores its more configuration")
 MineCardsControls.setEnabled(prefs,true)
 MineCardsControls.render(cn,onlyButtons,entry)
 MineCardsControls.choices().forEach{MineCardsControls.setHidden(prefs,it.key,true)}
 val all=MineCardsControls.render(cn,onlyButtons,entry)
 verify(rows(cn,all.first).isEmpty()&&!(all.second as Entry).show,"all buttons removed and no more fallback")
 MineCardsControls.setIndividual(prefs,false)
 verify(rows(cn,MineCardsControls.render(cn,source,entry).first).isEmpty(),"whole mode overrides existing custom selection")
 MineCardsControls.setEnabled(prefs,false)
 verify(MineCardsControls.render(cn,all.first,all.second).first===onlyButtons,"all hidden reversible")
 DexFile.names=listOf(CnPage::class.java.name,Decoy::class.java.name,"outside.Unrelated")
 verify(MineCardsControls.discover(Context(),CnPage::class.java.classLoader)?.method==cn.method,"enumerated runtime owner discovered by shape")
 val opened=DexFile.closed
 val splits=Context(ApplicationInfo(android.content.apk(),arrayOf(android.content.apk(false))))
 verify(MineCardsControls.discover(splits,CnPage::class.java.classLoader)?.method==cn.method,"resource-only split ignored")
 verify(DexFile.closed==opened+1,"no dex loader for resource-only split")
 DexFile.names=listOf(CnPage::class.java.name,OsPage::class.java.name)
 verify(MineCardsControls.discover(Context(),CnPage::class.java.classLoader)==null,"ambiguous runtime owners rejected")
 DexFile.names=listOf(CnPage::class.java.name)
 MineCardsControls.install(MainHook(),CnPage::class.java.classLoader,Context())
 repeat(100){if(Registry.hooks.isEmpty()){Thread.sleep(5);Handler.drain()}}
 verify(Registry.hooks.containsKey(cn.method),"background query installs exact function group")
 MineCardsControls.setEnabled(prefs,true)
 MineCardsControls.setIndividual(prefs,false)
 val composer=TestComposer()
 val args=arrayOfNulls<Any?>(cn.method.parameterCount)
 args[0]=source
 args[cn.entryIndex]=entry
 args[cn.composerIndex]=composer
 args[cn.flagsIndex]=0
 args[cn.flagsIndex+1]=963
 args[cn.flagsIndex+2]=65536
 var nativeCalls=0
 var delivered:Array<Any?>?=null
 fun invoke(input:Array<Any?>):Any? {
  val chain=object:XposedInterface.Chain {
   override val thisObject:Any?=null
   override val args=input.toList()
   override fun proceed():Any? {nativeCalls++;delivered=input;return input[0]}
   override fun proceed(args:Array<Any?>):Any? {nativeCalls++;delivered=args;return args[0]}
  }
  return Registry.hooks[cn.method]!!.intercept(chain)
 }
 val output=invoke(args)!!
 verify(rows(cn,output).isEmpty(),"production hook applies whole hide")
 verify(nativeCalls==1,"native composable executes exactly once")
 verify(delivered!![cn.flagsIndex]==1,"native restart skip guard invalidated")
 verify(delivered!![cn.flagsIndex+1]==963&&delivered!![cn.flagsIndex+2]==65536,"secondary flags and defaults preserved")
 for(index in args.indices.filter{it !in setOf(0,cn.entryIndex,cn.flagsIndex)})
  verify(delivered!![index]===args[index],"unrelated callback parameter $index unchanged")
 val count=composer.scope.invalidations
 MineCardsControls.setIndividual(prefs,true)
 verify(composer.scope.invalidations==count+1,"mode changes invalidate captured parent scope")
 MineCardsControls.setHidden(prefs,"type:Order",false)
 val restart=delivered!!.copyOf()
 val partial=invoke(restart)!!
 verify(rows(cn,partial).size==2,"custom restart restores unblocked banner and order")
 Hooks.gMasterOn=false
 MineCardsControls.refresh()
 val previous=delivered!!.copyOf()
 verify(invoke(previous)===source,"master off restores exact original after repeated restart")
 verify(delivered!![cn.entryIndex]===entry,"master restores original large-screen entry state")
 Hooks.gMasterOn=true
 Looper.offMain=true
 val invalidations=composer.scope.invalidations
 MineCardsControls.refresh()
 verify(composer.scope.invalidations==invalidations,"background refresh queued not executed")
 verify(invoke(args)===source,"off-main compose preserves native arguments")
 Looper.offMain=false
 Handler.drain()
 verify(composer.scope.invalidations==invalidations+1,"queued scope invalidation reaches main thread")
 val countBefore=Registry.hooks.size
 MineCardsControls.install(MainHook(),CnPage::class.java.classLoader,Context())
 Handler.drain()
 verify(Registry.hooks.size==countBefore,"installer idempotent")
 println("PASS $checks mine cards native discovery, list filtering, whole/custom mode and restoration checks")
}
'''
}


def page_fixture():
    common = [
        'tone:com.dragon.read.kmp.mine.page.model.MineForegroundTone',
        'flow:kotlinx.coroutines.flow.StateFlow', 'state:androidx.compose.runtime.State',
        'second:androidx.compose.runtime.State', 'manager:fixture.Manager', 'entry:fixture.Entry',
        'one:(Any?)->Unit', 'two:(Any?,Any?)->Unit', 'three:(Any?,Any?)->Unit', 'four:(Any?)->Unit',
        'five:(Any?,Any?)->Unit', 'six:(Any?,Any?)->Unit',
    ]
    ending = ['modifier:androidx.compose.ui.Modifier?', 'composer:androidx.compose.runtime.Composer',
              'flags:Int', 'flags2:Int', 'defaults:Int']

    def declaration(name, state, domestic):
        parameters = ['source:fixture.' + state] + common
        parameters += ['more:(Any?,Any?,Any?)->Unit', 'action:()->Unit', 'action2:()->Unit'] if domestic else ['action:()->Unit']
        parameters += ending
        return '@JvmStatic fun ' + name + '(' + ','.join(parameters) + ') {}'

    cn = declaration('render', 'CnState', True).replace('runtime.State', 'runtime.a5').replace('runtime.Composer', 'runtime.l')
    os = declaration('bind', 'OsState', False)
    return 'package com.dragon.read.kmp.mine.page.ui\n' + '\n'.join([
        'class CnPage {companion object {' + cn + '}}',
        'class OsPage {companion object {' + os + '}}',
        'class Decoy {companion object {@JvmStatic fun render(value:Any,composer:androidx.compose.runtime.Composer,flags:Int) {}}}',
        'class Ambiguous {companion object {' + cn + cn.replace('fun render(', 'fun alternate(') + '}}',
    ])


def main():
    parser = argparse.ArgumentParser(description='真实个人功能区查询、整块隐藏、逐项屏蔽与恢复的 JVM 模拟，不安装宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--minified', action='store_true')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    spec = importlib.util.spec_from_file_location('cards_test_base', root / 'tools/run_mine_sidebar_regression.py')
    base = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(base)
    hooks_spec = importlib.util.spec_from_file_location('cards_hook_base', root / 'tools/run_home_channel_regression.py')
    hook_base = importlib.util.module_from_spec(hooks_spec)
    hooks_spec.loader.exec_module(hook_base)
    files = dict(FILES)
    for name in ['Context.kt', 'Platform.kt', 'DexFile.kt', 'Hooks.kt', 'Compose.kt', 'Modifier.kt']:
        files[name] = base.FILES[name]
    for name in ['Api.kt', 'Module.kt']:
        files[name] = hook_base.FILES[name]
    files['Pages.kt'] = page_fixture()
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
    with tempfile.TemporaryDirectory(prefix='hongguo-mine-cards-') as directory:
        work = Path(directory)
        for name, content in files.items():
            (work / name).write_text(content)
        sources = list(work.glob('*.kt')) + [hooks / name for name in
                  ['ComposeUiContract.kt', 'MineCardsPolicy.kt', 'MineCardsContract.kt', 'MineCardsControls.kt']]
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
                    target = app if name.startswith('xyz/kejiyu/hongguo/hooks/MineCard') else lib
                    target.write(item, name)
            rules = work / 'r8.pro'
            rules.write_text('-dontwarn **\n-keep,allowoptimization class xyz.kejiyu.hongguo.hooks.MineCard** { *; }\n')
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
    assert 'MineCardsControls.load(gPrefs!!)' in source
    assert 'MineCardsControls.install(module, classLoader, appCtx)' in source
    master = source[source.index('    internal fun setMasterEnabled('):source.index('    internal fun doToggle(')]
    assert master.index('gMasterOn = enabled') < master.index('MineCardsControls.refresh()')
    assert 'MineCardsEditor.show(act, p)' in source
    print('PASS 4 production preferences, installer, master and extension editor wiring checks')


if __name__ == '__main__':
    main()
