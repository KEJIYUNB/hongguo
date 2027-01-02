package xyz.kejiyu.hongguo.hooks
import android.content.pm.ApplicationInfo
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
class RenamedModel(@JvmField var z9: Int, @JvmField var q4: Int, @JvmField var b2: Int)
class DifferentOrder(@JvmField var tag: Int, @JvmField var x: Int, @JvmField var y: Int)
class TestAdapter {
    fun setSpeed(request:Boolean,value:Float,notify:Boolean) {}
    fun cache(key:String):Float=1f
}
class FullscreenWatchFixture(context: android.content.Context) : android.widget.LinearLayout(context)
class FakeDescriptor(val keys: List<String>): SerialDescriptor {
    override fun getElementsCount() = keys.size
    override fun getElementName(index: Int) = keys[index]
}
class Serializer(val type: Int=0) {
    fun getDescriptor(): SerialDescriptor = if(type==2) FakeDescriptor(listOf("wrong", "one_day_max_series_limit", "total_max_series_limit")) else FakeDescriptor(listOf("one_day_max_episode_limit", "one_day_max_series_limit", "total_max_series_limit"))
    fun deserialize(decoder: Decoder): Any {
        val d = getDescriptor(); val c = decoder.beginStructure(d)
        check(c.decodeSequentially())
        val e=c.decodeIntElement(d,0); val s=c.decodeIntElement(d,1); val t=c.decodeIntElement(d,2)
        c.endStructure(d)
        return if(type==1) DifferentOrder(t,e,s) else RenamedModel(e,s,t)
    }
}
var count=0
fun verify(value:Boolean, title:String) { check(value) {title}; println("PASS "+title);count++ }
fun main() {
    val appContext=android.content.Context()
    val wrapper=object:android.content.Context() {
        override val applicationContext:android.content.Context get()=appContext
    }
    val bridge=org.luckypray.dexkit.DexKitCacheBridge
    bridge.initializationFailure=IllegalStateException("initialization failure fixture")
    verify(!DexCacheStore.install(wrapper),"cache initialization failure is reported")
    verify(appContext.prefs.size==2 && wrapper.prefs.isEmpty(),"cache prefers the available application context")
    bridge.initializationFailure=null
    val attachedContext=object:android.content.Context() {
        override val applicationContext:android.content.Context? get()=null
    }
    verify(DexCacheStore.install(attachedContext),"attached context with null application context can initialize cache")
    verify(bridge.initCalls==2,"failed cache initialization remains retryable")
    val queryCache=checkNotNull(bridge.initializedCache)
    queryCache.putString("startup-text","ready")
    verify(queryCache.getString("startup-text",null)=="ready","startup cache string roundtrip")
    queryCache.putStringList("startup-list",listOf("first","second"))
    verify(queryCache.getStringList("startup-list",null)==listOf("first","second"),"startup cache list roundtrip")
    queryCache.putStringList("empty-list",emptyList())
    verify(queryCache.getStringList("empty-list",null)==emptyList<String>(),"startup cache empty list roundtrip")
    verify(queryCache.getAllKeys().toSet()==setOf("startup-text","startup-list","empty-list"),"startup cache keys include both stores")
    queryCache.remove("startup-text")
    verify(queryCache.getString("startup-text",null)==null,"startup cache removal")
    queryCache.clearAll()
    verify(queryCache.getAllKeys().isEmpty(),"startup cache clear")
    verify(attachedContext.prefs.size==2,"startup cache uses attached context preferences")
    val initCalls=bridge.initCalls
    verify(DexCacheStore.install(android.content.Context()) && bridge.initCalls==initCalls,"installed cache is not initialized twice")
    val earlyFailure=DexScanProgress {}
    earlyFailure.fail("package metadata unavailable")
    verify(earlyFailure.snapshot.phase==DexScanPhase.FAILED && earlyFailure.snapshot.terminal,"failure before scanning becomes terminal")
    val snapshots=mutableListOf<DexScanSnapshot>()
    val scan=DexScanProgress {snapshots+=it}
    scan.begin("waiting for worker")
    val initialStartedAt=scan.snapshot.startedAt
    scan.begin("resolver started")
    verify(scan.snapshot.phase==DexScanPhase.SCANNING && scan.snapshot.startedAt==initialStartedAt,"resolver startup preserves the early query state")
    scan.plan(25)
    scan.stage("engine initialization")
    scan.fail("initialization failed")
    val failed=scan.snapshot
    scan.stage("late stage")
    scan.advanceBy(25)
    scan.finish()
    verify(scan.snapshot==failed,"late stage and progress do not overwrite failure")
    verify(failed.terminal && failed.completed==0,"failed initialization is not reported as completed scanning")
    val cachedProgress=DexScanProgress {}
    cachedProgress.begin("正在读取适配表")
    cachedProgress.finishFromCache("已命中已保存的适配表")
    verify(cachedProgress.snapshot.phase==DexScanPhase.CACHE_HIT && cachedProgress.snapshot.terminal,"cached query is represented as a cache hit")
    verify(!cachedProgress.snapshot.promptRequired,"cached query never offers a restart prompt")
    verify(cachedProgress.snapshot.total==0 && cachedProgress.snapshot.completed==0,"cached profile is not misreported as one probe")
    val skippedProgress=DexScanProgress {}
    skippedProgress.begin("子进程启动")
    skippedProgress.skipWithoutPrompt("当前进程不执行自动查询")
    verify(skippedProgress.snapshot.phase==DexScanPhase.SKIPPED && !skippedProgress.snapshot.promptRequired,"skipped process query never opens a restart prompt")
    val timeoutUpdates=mutableListOf<DexScanSnapshot>()
    val timeout=DexScanProgress {timeoutUpdates+=it}
    timeout.begin("正在准备后台适配任务")
    timeout.fail("后台查询超过60秒仍未结束")
    verify(timeout.snapshot.phase==DexScanPhase.FAILED && timeout.snapshot.terminal,"long-running query timeout becomes terminal")
    verify(timeoutUpdates.last().title=="查询未完成" && timeoutUpdates.last().detail.contains("超过60秒"),"query timeout publishes a user-visible failure")
    val success=DexScanProgress {}
    success.begin("first launch")
    success.plan(25)
    success.finish()
    success.succeed("saved")
    val completed=success.snapshot
    success.fail("late timeout")
    verify(success.snapshot==completed && completed.terminal,"late failure does not overwrite saved success")
    verify(snapshots.last()==failed,"terminal scan snapshot is delivered to observer")
    val empty=TargetOverride().normalized()
    verify(empty.missed==TARGET_FIELDS.toSet()-UNUSED_TARGET_FIELDS,"every absent active field is reported")
    val present=TargetOverride(shortHolder="Holder",resolutionModelMethods=listOf("load"),progressBar="Progress",downloadLimitFields=listOf("x","y","z"),shortCleanManagerMethod="exit").normalized()
    verify("shortHolder" !in present.missed && "downloadLimitFields" !in present.missed,"present fields removed from missed")
    verify(empty.values().keys==TARGET_FIELDS.toSet(),"coverage values exactly match target table")
    verify(KEY_TO_FIELD.values.toSet().containsAll(TARGET_FIELDS),"every slot has diagnostics mapping")
    verify(TargetOverride(doubleTapHandlers=emptyList()).normalized().missed.contains("doubleTapHandlers"),"empty list is a miss")
    val stale=TargetOverride(shortHolder="A",missed=setOf("shortHolder")).normalized()
    verify("shortHolder" !in stale.missed,"old miss does not override actual hit")
    val merge=TargetOverride(shortHolder="old",fullscreenEnterMethod="enter",fullscreenWatchClass="Button").merge(TargetOverride(shortHolder="new",progressBar="bar")).normalized()
    verify(merge.shortHolder=="new" && merge.fullscreenEnterMethod=="enter" && merge.fullscreenWatchClass=="Button" && merge.progressBar=="bar","merge preserves independent hits")
    verify(DownloadLimitSchema.resolve(RenamedModel::class.java,Serializer())==listOf("z9","q4","b2"),"download field semantic mapping does not require a b c")
    verify(DownloadLimitSchema.resolve(DifferentOrder::class.java,Serializer(1))==listOf("x","y","tag"),"download field physical order irrelevant")
    verify(DownloadLimitSchema.resolve(RenamedModel::class.java,Serializer(2))==null,"wrong serializer keys fail closed")
    val a=java.io.File.createTempFile("query-source", ".apk"); val b=java.io.File.createTempFile("query-split", ".apk")
    a.writeText("base");b.writeText("split")
    val info=ApplicationInfo().apply {sourceDir=a.path;splitSourceDirs=arrayOf(b.path)}
    val first=DexSourceIdentity.key(info)
    verify(first==DexSourceIdentity.key(info),"same APK source identity stable")
    info.splitSourceDirs=arrayOf(b.path,b.path)
    verify(first==DexSourceIdentity.key(info),"source identity de-duplicates paths")
    b.writeText("changed-split-longer")
    verify(first!=DexSourceIdentity.key(info),"split change invalidates cached targets")
    val ctx=android.content.Context()
    ctx.applicationInfo.sourceDir=a.path
    ctx.applicationInfo.splitSourceDirs=arrayOf(b.path)
    val fields=TargetOverride::class.java.declaredFields.filter {it.name in TARGET_FIELDS}
    val constructor=TargetOverride::class.java.declaredConstructors.single {it.parameterCount==TARGET_FIELDS.size+1}
    val arguments=fields.map {field -> if(field.name in TARGET_LIST_FIELDS) listOf(field.name+".first",field.name+".second") else field.name+".value"}.toMutableList<Any>().apply {add(setOf("custom-missing"))}.toTypedArray()
    val fixture=constructor.newInstance(*arguments) as TargetOverride
    for(pkg in listOf(TargetNames.CN_PACKAGE,TargetNames.OVERSEA_PACKAGE)) {
        DexTargetStore.save(ctx,pkg,123L,fixture)
        verify(DexTargetStore.load(ctx,pkg,123L)==fixture,"all target fields roundtrip " + pkg)
        verify(DexTargetStore.load(ctx,pkg,124L)==null,"version mismatch rejects target table " + pkg)
    }
    DexTargetStore.save(ctx, TargetNames.CN_PACKAGE, CnHost.CODE, fixture)
    verify(DexTargetStore.load(ctx, TargetNames.CN_PACKAGE, CnHost.CODE) == fixture,
        "current CN complete glass navigation cache remains reusable")
    val missingGlass = fixture.copy(glassFrameClass = null, glassBarClass = null,
        glassTabListMethod = null, glassItemClass = null, glassTypeMethod = null,
        glassTextMethod = null, glassActivityClass = null, glassSelectedField = null,
        glassNavigateMethod = null).normalized()
    DexTargetStore.save(ctx, TargetNames.CN_PACKAGE, CnHost.CODE, missingGlass)
    verify(DexTargetStore.load(ctx, TargetNames.CN_PACKAGE, CnHost.CODE) == null,
        "current CN cache without glass navigation must be rediscovered")
    DexTargetStore.save(ctx, TargetNames.CN_PACKAGE, CnHost.CODE, fixture.copy(glassSelectedField = null))
    verify(DexTargetStore.load(ctx, TargetNames.CN_PACKAGE, CnHost.CODE) == null,
        "current CN partial glass navigation must be rediscovered")
    DexTargetStore.save(ctx, TargetNames.OVERSEA_PACKAGE, 74332L, missingGlass)
    verify(DexTargetStore.load(ctx, TargetNames.OVERSEA_PACKAGE, 74332L) == null,
        "international cache without glass navigation must be rediscovered")
    DexTargetStore.save(ctx, TargetNames.OVERSEA_PACKAGE, 74332L, fixture.copy(rightBindingMethods = null))
    verify(DexTargetStore.load(ctx, TargetNames.OVERSEA_PACKAGE, 74332L) == null,
        "international cache without count binding must be rediscovered")
    DexTargetStore.save(ctx, TargetNames.OVERSEA_PACKAGE, 74332L, fixture)
    verify(DexTargetStore.load(ctx, TargetNames.OVERSEA_PACKAGE, 74332L) == fixture,
        "international cache with glass and count binding remains reusable")
    DexTargetStore.save(ctx, TargetNames.CN_PACKAGE, 63599L, missingGlass)
    verify(DexTargetStore.load(ctx, TargetNames.CN_PACKAGE, 63599L) == missingGlass,
        "legacy CN cache does not require unsupported glass navigation")
    for (pkg in listOf(TargetNames.CN_PACKAGE, TargetNames.OVERSEA_PACKAGE))
        DexTargetStore.save(ctx, pkg, 123L, fixture)
    val oldIdentity=DexSourceIdentity.key(ctx.applicationInfo)
    b.writeText("same-version-replaced-split-content")
    verify(oldIdentity!=DexSourceIdentity.key(ctx.applicationInfo),"same version file replacement changes identity")
    verify(DexTargetStore.load(ctx,TargetNames.CN_PACKAGE,123L)==null,"source mismatch invalidates CN table")
    verify(DexTargetStore.load(ctx,TargetNames.OVERSEA_PACKAGE,123L)==null,"source mismatch invalidates international table")
    DexTargetStore.save(ctx,TargetNames.CN_PACKAGE,123L,fixture)
    DexTargetStore.save(ctx,TargetNames.OVERSEA_PACKAGE,123L,fixture)
    DexTargetStore.clear(ctx,TargetNames.CN_PACKAGE)
    verify(DexTargetStore.load(ctx,TargetNames.CN_PACKAGE,123L)==null,"clear only removes own target table")
    verify(DexTargetStore.load(ctx,TargetNames.OVERSEA_PACKAGE,123L)==fixture,"CN clear preserves international target table")
    val loader=TestAdapter::class.java.classLoader
    val valid=TargetOverride(speedController=TestAdapter::class.java.name,speedControllerSetMethod="setSpeed",speedControllerCacheMethod="cache")
    verify(DexTargetValidation.problems(valid,loader).isEmpty(),"valid optional methods pass cache validation")
    verify("speedControllerSetMethod" in DexTargetValidation.problems(valid.copy(speedControllerSetMethod="renamed"),loader),"optional method rename invalidates cache")
    verify("speedControllerCacheMethod" in DexTargetValidation.problems(valid.copy(speedControllerCacheMethod="setSpeed"),loader),"wrong optional method signature invalidates cache")
    verify("downloadLimitFields" in DexTargetValidation.problems(TargetOverride(downloadConfigClass=RenamedModel::class.java.name,downloadLimitFields=listOf("missing","q4","b2")),loader),"missing download field invalidates cache")
    verify(DexTargetValidation.problems(TargetOverride(),loader).isEmpty(),"known absent optional slots do not force endless rescans")
    val qualityPreference=TargetOverride(resolutionPreferenceClass="com.ss.ttvideoengine.QualityPreferenceFixture",resolutionPreferenceMethod="read")
    verify(DexTargetValidation.problems(qualityPreference,loader).isEmpty(),"native static quality preference validates")
    verify("resolutionPreferenceMethod" in DexTargetValidation.problems(qualityPreference.copy(resolutionPreferenceMethod="instance"),loader),"instance quality preference rejected")
    verify("resolutionPreferenceMethod" in DexTargetValidation.problems(qualityPreference.copy(resolutionPreferenceMethod="wrong"),loader),"wrong quality preference return type rejected")
    verify("resolutionPreferenceMethod" in DexTargetValidation.problems(qualityPreference.copy(resolutionPreferenceMethod="missing"),loader),"renamed quality preference invalidates cached targets")
    val oldQuality=android.content.Context()
    for((pkg,previous,current) in listOf(Triple(TargetNames.CN_PACKAGE,"kejiyu_dex_target_cn_v21","kejiyu_dex_target_cn_v27"),
        Triple(TargetNames.OVERSEA_PACKAGE,"kejiyu_dex_target_v17","kejiyu_dex_target_v20"))) {
        oldQuality.getSharedPreferences(previous,0).edit().putBoolean("complete",true).putLong("version=$pkg",123L)
            .putString("sourceIdentity",DexSourceIdentity.key(oldQuality.applicationInfo)).putString("resolutionController","old").commit()
        verify(DexTargetStore.load(oldQuality,pkg,123L)==null,"upgrade rejects pre-fix quality table $pkg")
        verify(current in oldQuality.prefs.keys,"upgrade uses new quality table namespace $pkg")
    }
    val fullscreenWatch=TargetOverride(fullscreenWatchClass=FullscreenWatchFixture::class.java.name)
    verify(DexTargetValidation.problems(fullscreenWatch,loader).isEmpty(),"fullscreen-watch target validates its class and Context constructor")
    verify("fullscreenWatchClass" in DexTargetValidation.problems(fullscreenWatch.copy(fullscreenWatchClass=TestAdapter::class.java.name),loader),"fullscreen-watch target rejects unrelated classes")
    verify("rightBindingMethods" in DexTargetValidation.problems(TargetOverride(rightBindingMethods=listOf("bad")),loader),"bad binding encoding invalidates cache")
    val sourceName="com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource"
    for ((type,scope,commit,layout) in listOf(
        listOf(CnSpeedNativeSignatures::class.java.name,"z5","V2","xi"),
        listOf(OverseaSpeedNativeSignatures::class.java.name,"y5","U2","Zg"),
    )) {
        val candidate=ProfileInspector.load(type,loader)!!
        val scopeHits=ProfileInspector.allMethods(candidate).filter {DexMethodContracts.matches("speedControllerScopeMethod",it)}
        val commitHits=ProfileInspector.allMethods(candidate).filter {DexMethodContracts.matches("speedControllerCommitMethod",it)}
        verify(scopeHits.map {it.name}==listOf(scope),"native source scope uniquely selected " + type)
        verify(commitHits.map {it.name}==listOf(commit),"native percent commit uniquely selected " + type)
        val native=TargetOverride(speedController=type,speedControllerScopeMethod=scope,speedControllerCommitMethod=commit,feedTabLayoutMethod=layout)
        verify(DexTargetValidation.problems(native,loader).isEmpty(),"three screenshot slots pass native signatures " + type)
        verify(scopeHits.single().parameterTypes.map {it.name}==listOf(sourceName,"kotlin.jvm.functions.Function0"),"scope uses source and Function0 " + type)
        verify(commitHits.single().parameterTypes.map {it.name}==listOf("int",sourceName),"commit uses percent and source " + type)
    }
    val cn=CnSpeedNativeSignatures::class.java
    for ((key,name) in listOf(
        "speedControllerScopeMethod" to "wrongScope",
        "speedControllerScopeMethod" to "wrongScopeCallback",
        "speedControllerScopeMethod" to "wrongScopeReturn",
        "speedControllerScopeMethod" to "staticScope",
        "speedControllerCommitMethod" to "wrongCommit",
        "speedControllerCommitMethod" to "wrongCommitNumber",
    )) {
        verify(!DexMethodContracts.matches(key,cn.declaredMethods.single {it.name==name}),"invalid contract rejected " + name)
    }
    verify(!DexMethodContracts.matches("speedControllerScopeMethod",AbstractScopeSignature::class.java.declaredMethods.single()),"abstract scope rejected")
    verify("speedControllerScopeMethod" in DexTargetValidation.problems(TargetOverride(speedController=cn.name,speedControllerScopeMethod="wrongScope"),loader),"old float scope remains rejected by validation")
    verify("speedControllerCommitMethod" in DexTargetValidation.problems(TargetOverride(speedController=cn.name,speedControllerCommitMethod="wrongCommit"),loader),"old three parameter commit remains rejected by validation")
    val feed=com.dragon.read.component.shortvideo.impl.feedtab.VideoFeedTabFragmentImpl::class.java
    for (name in listOf("xi","Zg")) verify(DexMethodContracts.matches("feedTabLayoutMethod",feed.declaredMethods.single {it.name==name}),"single view feed callback accepted " + name)
    verify(!DexMethodContracts.matches("feedTabLayoutMethod",feed.declaredMethods.single {it.name=="legacy"}),"old view and boolean feed signature rejected")
    verify("feedTabLayoutMethod" in DexTargetValidation.problems(TargetOverride(feedTabLayoutMethod="legacy"),loader),"bad feed overload still invalidates cache")
    verify(!DexMethodContracts.matches("unknown",cn.declaredMethods.first()),"unknown contract key rejected")
    val absentContract=TargetOverride(speedController=cn.name,speedControllerScopeMethod="missing")
    verify("speedControllerScopeMethod" in DexTargetValidation.problems(absentContract,loader),"missing source scope still invalidates cache")
    a.delete();b.delete()
    println("ALL "+count+" QUERY/CACHE/SCHEMA TESTS PASSED")
}
