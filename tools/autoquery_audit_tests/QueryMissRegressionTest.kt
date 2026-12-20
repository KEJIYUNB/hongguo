package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Modifier
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder

open class ArtObjectFixture {
    @JvmField var `shadow$_monitor_`:Int=0
}
class ArtDownloadFixture(@JvmField val c3:Int,@JvmField val a1:Int,@JvmField val b2:Int):ArtObjectFixture()
class ArtDownloadSerializer {
    fun getDescriptor():SerialDescriptor=FakeDescriptor(listOf("one_day_max_episode_limit","one_day_max_series_limit","total_max_series_limit"))
    fun deserialize(decoder:Decoder):Any {
        val d=getDescriptor();val c=decoder.beginStructure(d)
        val episode=c.decodeIntElement(d,0);val series=c.decodeIntElement(d,1);val total=c.decodeIntElement(d,2)
        return ArtDownloadFixture(total,episode,series)
    }
}
class ObfuscatedPairView {
    fun c(point:Pair<Float,Float>) {}
    fun hide(value:Boolean) {}
    fun release() {}
}
class ForeignPairView {
    fun a(point:Pair<Float,Float>) {}
}
class TwoPairActions {
    fun a(point:Pair<Float,Float>) {}
    fun c(point:Pair<Float,Float>) {}
}
class NoPairAction { fun a(point:List<Float>) {} }
open class QueryBaseView
class QueryTextView:QueryBaseView()
open class BaseNotice {
    @JvmField val root=QueryBaseView()
    @JvmField val inheritedText=QueryTextView()
}
class DefinitionNotice:BaseNotice() { @JvmField val tip=QueryTextView() }
class TwoTextNotice:BaseNotice() { @JvmField val first=QueryTextView();@JvmField val second=QueryTextView() }
class NoOwnNotice:BaseNotice()
open class AdapterFixture
class SpecificAdapter:AdapterFixture()
class FragmentGetterFixture {
    @JvmField val adapter=SpecificAdapter()
    fun direct():SpecificAdapter=adapter
    fun wrapper():SpecificAdapter=direct()
    fun factory():AdapterFixture=SpecificAdapter()
    fun unrelated():String=""
    companion object { @JvmStatic fun staticGetter():AdapterFixture=SpecificAdapter() }
}

open class HomeMaskFixture {
    @JvmField var cover=QueryBaseView()
    @JvmField var button=QueryBaseView()
    fun unrelated(value:Boolean) {}
    fun changeMask(value:Boolean) {}
    fun otherMask(value:Boolean) {}
    fun lf(first:Boolean,second:Boolean) {}
    fun gf(first:Boolean,second:Boolean) {}
    fun wrongType(value:Int) {}
    fun wrongReturn(value:Boolean):Boolean=value
    companion object { @JvmStatic fun staticMask(value:Boolean) {} }
}
class InheritedHomeMaskFixture:HomeMaskFixture()
class CurrentOverseaDownload(@JvmField val a:Int,@JvmField val b:Int,@JvmField val c:Int) {
    companion object { @JvmStatic fun serializer()=CurrentOverseaDownloadSerializer() }
}
class CurrentOverseaDownloadSerializer {
    fun getDescriptor():SerialDescriptor=FakeDescriptor(DownloadLimitSchema.keys)
    fun deserialize(decoder:Decoder):Any {
        val descriptor=getDescriptor()
        val composite=decoder.beginStructure(descriptor)
        val episode=composite.decodeIntElement(descriptor,0)
        val series=composite.decodeIntElement(descriptor,1)
        val total=composite.decodeIntElement(descriptor,2)
        composite.endStructure(descriptor)
        return CurrentOverseaDownload(episode,series,total)
    }
}

open class MovedSpeedOwner {
    @JvmField var source:com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource?=kotlin.run { null }
    fun scope(value:com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource, block:kotlin.jvm.functions.Function0<*>) {}
    fun commit(index:Int,value:com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource) {}
}
class MovedSpeedWrapper(@JvmField val delegate:MovedSpeedOwner)
class UnrelatedSpeedOwner { @JvmField var source:com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource?=kotlin.run { null } }

class ExpandedDownload(@JvmField val c:Int,@JvmField val a:Int,@JvmField val b:Int,
    @JvmField val d:Integer?,@JvmField val e:Integer?)
class ExpandedDownloadSerializer {
    fun getDescriptor():SerialDescriptor=FakeDescriptor(DownloadLimitSchema.keys + DownloadLimitSchema.optionalKeys)
    fun deserialize(decoder:Decoder):Any {
        val d=getDescriptor();val c=decoder.beginStructure(d)
        val first=c.decodeIntElement(d,0);val second=c.decodeIntElement(d,1);val third=c.decodeIntElement(d,2)
        val one=c.decodeNullableSerializableElement(d,3,kotlin.run { null },kotlin.run { null }) as Integer?
        val two=c.decodeNullableSerializableElement(d,4,kotlin.run { null },kotlin.run { null }) as Integer?
        c.endStructure(d)
        return ExpandedDownload(third,first,second,one,two)
    }
}

fun main() {
    var count=0
    fun verify(value:Boolean,reason:String) { check(value) {reason};count++ }
    val allInts=ProfileInspector.fields(ArtDownloadFixture::class.java).filter { it.type==Int::class.javaPrimitiveType&&!Modifier.isStatic(it.modifiers) }
    verify(allInts.size==4,"ART inherited monitor reproduces four-int old false negative")
    verify(DownloadLimitSchema.resolve(ArtDownloadFixture::class.java,ArtDownloadSerializer())==listOf("a1","b2","c3"),"only model declared fields are mapped")
    verify(QueryCandidateContracts.pairAction(ObfuscatedPairView::class.java)?.name=="c","CN Pair action not fixed to a")
    verify(QueryCandidateContracts.pairAction(ForeignPairView::class.java)?.name=="a","overseas Pair action")
    verify(QueryCandidateContracts.pairAction(TwoPairActions::class.java)==null,"two Pair actions fail closed")
    verify(QueryCandidateContracts.pairAction(NoPairAction::class.java)==null,"wrong Pair signature rejected")
    val text:(Class<*>)->Boolean={QueryTextView::class.java.isAssignableFrom(it)}
    verify(QueryCandidateContracts.qualityTextField(DefinitionNotice::class.java,text)?.name=="tip","use own TextView not inherited base root")
    verify(QueryCandidateContracts.qualityTextField(TwoTextNotice::class.java,text)==null,"ambiguous declared tip rejected")
    verify(QueryCandidateContracts.qualityTextField(NoOwnNotice::class.java,text)==null,"only inherited tip not guessed")
    val type=FragmentGetterFixture::class.java;val adapter=AdapterFixture::class.java
    verify(QueryCandidateContracts.directGetter(type.getDeclaredMethod("direct"),adapter,true,false),"field getter selected")
    verify(!QueryCandidateContracts.directGetter(type.getDeclaredMethod("wrapper"),adapter,false,false),"wrapper without field read rejected")
    verify(!QueryCandidateContracts.directGetter(type.getDeclaredMethod("factory"),adapter,false,true),"adapter factory rejected")
    verify(!QueryCandidateContracts.directGetter(type.getDeclaredMethod("factory"),adapter,true,true),"factory that also reads field rejected")
    verify(!QueryCandidateContracts.directGetter(type.getDeclaredMethod("unrelated"),adapter,true,false),"wrong return rejected")
    verify(!QueryCandidateContracts.directGetter(type.getDeclaredMethod("staticGetter"),adapter,true,false),"static getter rejected")
    val loader=ArtDownloadFixture::class.java.classLoader
    val artCache=TargetOverride(downloadConfigClass=ArtDownloadFixture::class.java.name,
        downloadLimitFields=listOf("a1","b2","c3"))
    verify(DexTargetValidation.problems(artCache,loader).isEmpty(),"declared download mapping validates")
    verify("downloadLimitFields" in DexTargetValidation.problems(artCache.copy(
        downloadLimitFields=listOf("a1","b2","shadow\$_monitor_")),loader),"ART monitor cannot pass cached mapping")
    val recordedMisses=setOf("doubleTapLikeView","downloadLimitFields","fullscreenWatchClass","qualityNoticeClass",
        "qualityNoticeEventMethod","qualityNoticeResolutionMethod","qualityNoticeViewField","seriesPagerGetter")
    val constructor=TargetOverride::class.java.declaredConstructors.single { it.parameterCount==TARGET_FIELDS.size+1 }
    val fields=TargetOverride::class.java.declaredFields.filter {it.name in TARGET_FIELDS}
    val arguments=fields.map { f -> if(f.name in recordedMisses||f.name in UNUSED_TARGET_FIELDS) null
        else if(f.name in TARGET_LIST_FIELDS) listOf("hit") else "hit" }.toMutableList<Any?>().apply {add(emptySet<String>())}.toTypedArray()
    val recorded=(constructor.newInstance(*arguments) as TargetOverride).normalized()
    verify(recorded.missed==recordedMisses,"screenshot eight retained in raw diagnostics")
    val report=recorded.coverageReport("com.phoenix.read",75117L)
    verify(report.hits==TARGET_FIELDS.size-UNUSED_TARGET_FIELDS.size-recordedMisses.size&&report.unresolved.size==7&&report.nativePaths.size==1,"raw screenshot splits seven real misses from one native path")
    verify("downloadLimitFields" in report.unresolved&&"fullscreenWatchClass" in report.nativePaths,"no real miss hidden")
    verify(recorded.coverageReport("com.phoenix.read.oversea.gp",74332L).unresolved.size==8,"overseas full screen remains real miss")
    verify(recorded.coverageReport("com.phoenix.read",74768L).nativePaths.isEmpty(),"other CN version not silently exempted")
    val fixed=recorded.copy(doubleTapLikeView="View",downloadLimitFields=listOf("a","b","c"),
        qualityNoticeClass="Notice",qualityNoticeEventMethod="event",qualityNoticeResolutionMethod="resolution",
        qualityNoticeViewField="tip",seriesPagerGetter="direct").normalized()
    val fixedReport=fixed.coverageReport("com.phoenix.read",75117L)
    verify(fixedReport.hits==TARGET_FIELDS.size-UNUSED_TARGET_FIELDS.size-1&&fixedReport.unresolved.isEmpty()&&fixedReport.nativePaths.size==1,"all seven repaired does not fake independent CN class")
    verify(fixed.missed==setOf("fullscreenWatchClass"),"raw empty slot still retained")
    verify(report.summary().contains("未命中 7 项")&&report.summary().contains("downloadLimitFields"),"completion includes exact unresolved names")
    verify(fixedReport.summary().contains("原生路径 1 项"),"completion distinguishes native control path")
    verify(QueryCandidateContracts.speedController(listOf(MovedSpeedWrapper::class.java,MovedSpeedOwner::class.java))==MovedSpeedOwner::class.java,
        "75117 chooses moved implementation instead of wrapper")
    verify(QueryCandidateContracts.speedController(listOf(UnrelatedSpeedOwner::class.java))==kotlin.run { null },
        "source field alone cannot identify speed implementation")
    verify(DownloadLimitSchema.resolve(ExpandedDownload::class.java,ExpandedDownloadSerializer())==listOf("a","b","c"),
        "75117 optional boxed values stay untouched and only three original fields are mapped")
    val home=HomeMaskFixture::class.java
    val lf=home.declaredMethods.single { it.name=="lf" }
    val gf=home.declaredMethods.single { it.name=="gf" }
    val choices=home.declaredMethods.toList()
    verify(QueryCandidateContracts.seriesRefreshMethod(home,choices,{it==lf},{it==lf},{false})==lf,"74964 mask refresh without system UI call")
    verify(QueryCandidateContracts.seriesRefreshMethod(home,choices,{false},{true},{it==gf})==gf,"legacy system UI refresh")
    verify(QueryCandidateContracts.seriesRefreshMethod(home,choices,{true},{true},{false}) == null,"reject conflicting refresh methods")
    verify(QueryCandidateContracts.seriesRefreshMethod(home,choices,{true},{false},{false}) == null,"reject mask without visibility changes")
    val unrelated=home.getDeclaredMethod("unrelated",Boolean::class.javaPrimitiveType)
    val mask=home.getDeclaredMethod("changeMask",Boolean::class.javaPrimitiveType)
    val second=home.getDeclaredMethod("otherMask",Boolean::class.javaPrimitiveType)
    val wrong=home.getDeclaredMethod("wrongType",Int::class.javaPrimitiveType)
    val wrongReturn=home.getDeclaredMethod("wrongReturn",Boolean::class.javaPrimitiveType)
    val static=home.getDeclaredMethod("staticMask",Boolean::class.javaPrimitiveType)
    verify(QueryCandidateContracts.homeMaskMethod(listOf(unrelated,mask),{it==mask},{true})==mask,
        "home mask chooses anchored method rather than first boolean method")
    verify(QueryCandidateContracts.homeMaskMethod(listOf(mask,unrelated),{it==mask},{true})==mask,
        "home mask independent of reflection method order")
    verify(QueryCandidateContracts.homeMaskMethod(listOf(mask),{false},{true})==mask,"single unanchored visibility method remains supported")
    verify(QueryCandidateContracts.homeMaskMethod(listOf(unrelated,mask),{false},{true})==null,"unanchored ambiguity is rejected")
    verify(QueryCandidateContracts.homeMaskMethod(listOf(mask,second),{true},{true})==null,"two anchored methods are rejected")
    verify(QueryCandidateContracts.homeMaskMethod(listOf(mask),{true},{false})==null,"anchor without visibility use is rejected")
    verify(QueryCandidateContracts.homeMaskMethod(listOf(wrong,wrongReturn,static),{true},{true})==null,"static and wrong signatures are rejected")
    val isView:(Class<*>)->Boolean={QueryBaseView::class.java.isAssignableFrom(it)}
    verify(QueryCandidateContracts.homeMaskField(home,setOf("cover"),isView)?.name=="cover","selected method exact mask field is resolved")
    verify(QueryCandidateContracts.homeMaskField(home,setOf("button","cover"),isView)==null,"multiple touched views are not guessed")
    verify(QueryCandidateContracts.homeMaskField(home,setOf("missing"),isView)==null,"missing field is rejected")
    verify(QueryCandidateContracts.homeMaskField(InheritedHomeMaskFixture::class.java,setOf("cover"),isView)?.name=="cover",
        "inherited owner field remains resolvable")
    verify(DownloadLimitSchema.keys==listOf("one_day_max_episode_limit","one_day_max_series_limit","total_max_series_limit"),
        "download discovery anchors use all three semantic descriptor keys")
    verify(DownloadLimitSchema.resolve(CurrentOverseaDownload::class.java,CurrentOverseaDownloadSerializer())==listOf("a","b","c"),
        "actual overseas model layout resolves semantic field order")
    val overseaAbsent=setOf("downloadConfigClass","downloadLimitFields","homeFragmentMaskField","rightBindingMethods")
    val overseaAll=TARGET_FIELDS.fold(TargetOverride()) { value,key ->
        if(key in UNUSED_TARGET_FIELDS||key in overseaAbsent)value else {
            val field=value.javaClass.getDeclaredField(key).apply{isAccessible=true}
            field.set(value,if(java.util.List::class.java.isAssignableFrom(field.type))listOf("value")else "value")
            value
        }
    }.normalized()
    val overseaReport=overseaAll.coverageReport("com.phoenix.read.oversea.gp",74332L)
    verify(overseaReport.hits==TARGET_FIELDS.size-UNUSED_TARGET_FIELDS.size-overseaAbsent.size&&overseaReport.unresolved==overseaAbsent-setOf("rightBindingMethods"),
        "observed international screenshot keeps three true missing slots")
    verify(overseaReport.nativePaths.keys==setOf("rightBindingMethods"),"CN-specific binding is identified as native overseas path")
    verify(overseaReport.summary().contains("保留原生")&&overseaReport.summary().contains("rightBindingMethods"),
        "native binding reason is explicitly visible")
    val overseaFixed=overseaAll.copy(downloadConfigClass="tr5.f",downloadLimitFields=listOf("a","b","c"),homeFragmentMaskField="e").normalized()
    val overseaFixedReport=overseaFixed.coverageReport("com.phoenix.read.oversea.gp",74332L)
    verify(overseaFixedReport.hits==TARGET_FIELDS.size-UNUSED_TARGET_FIELDS.size-1&&overseaFixedReport.unresolved.isEmpty()&&overseaFixedReport.nativePaths.size==1,
        "three repaired overseas slots and one native path never claim a fabricated hit")
    verify(overseaFixed.missed==setOf("rightBindingMethods"),"raw overseas empty binding remains empty")
    verify(overseaAll.coverageReport("com.phoenix.read.oversea.gp",74333L).nativePaths.isEmpty(),"unknown overseas version is never exempted")
    verify(overseaAll.coverageReport("com.phoenix.read",75117L).nativePaths.isEmpty(),"overseas binding exemption never applies to CN")
    verify(overseaAll.copy(rightBindingMethods=listOf("real")).coverageReport("com.phoenix.read.oversea.gp",74332L).nativePaths.isEmpty(),
        "a genuinely resolved binding is still counted as a hit")
    verify(DexCacheStore.tag("com.phoenix.read.oversea.gp",74332L).endsWith(":s14"),"overseas low-level query cache upgraded after changing discovery")
    verify(DexCacheStore.tag("com.phoenix.read",75117L).endsWith(":s17"),"CN low-level query cache upgraded after shared mask discovery change")
    val context=android.content.Context()
    context.getSharedPreferences("kejiyu_dex_target_v17",0).edit().putBoolean("complete",true).putLong("version=com.phoenix.read.oversea.gp",74332L).apply()
    verify(DexTargetStore.load(context,"com.phoenix.read.oversea.gp",74332L)==null,"old international target table is not reused")
    verify("kejiyu_dex_target_v18" in context.prefs.keys,"overseas target table uses new namespace")
    val progress=DexScanProgress {};progress.begin("scan");progress.plan(26);progress.finish();progress.succeed(report.summary(),true)
    verify(progress.snapshot.title=="查询完成（部分入口未命中）","partial success never claims all targets hit")
    println("ALL $count EIGHT-MISS CONTRACT/ART/FIELD/STATISTICS TESTS PASSED")
}
