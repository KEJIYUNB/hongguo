package xyz.kejiyu.hongguo.hooks

import com.dragon.community.base.sdk.load.KmpCSSLoadStatus
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder

class PromotionDescriptor(private val name: String, private val keys: List<String>) : SerialDescriptor {
    override fun getSerialName() = name
    override fun getElementsCount() = keys.size
    override fun getElementName(index: Int) = keys[index]
}

class PromotionModel(@JvmField val h9: String?, @JvmField val t2: String?, @JvmField val s4: String?) {
    class Serializer {
        companion object { @JvmField val INSTANCE = Serializer() }
        fun getDescriptor(): SerialDescriptor = PromotionDescriptor("com.dragon.read.saas.ugc.model.UgcScrollBarV2",
            listOf("schema", "relative_id", "title", "header"))
        fun deserialize(decoder: Decoder): Any {
            val descriptor = getDescriptor()
            val composite = decoder.beginStructure(descriptor)
            check(composite.decodeSequentially())
            val values = (0..3).map { composite.decodeNullableSerializableElement(descriptor, it, null, null) as? String }
            composite.endStructure(descriptor)
            return PromotionModel(values[3], values[2], values[0])
        }
    }
}

class OverseasPromotionModel(@JvmField val z: String?, @JvmField val a: String?, @JvmField val c: String?) {
    class Serializer {
        companion object { @JvmField val INSTANCE = Serializer() }
        fun getDescriptor(): SerialDescriptor = PromotionDescriptor("com.dragon.read.rpc.kmp.community.model.UgcScrollBarV2",
            listOf("header", "title", "schema", "relative_type"))
        fun deserialize(decoder: Decoder): Any {
            val descriptor=getDescriptor()
            val c=decoder.beginStructure(descriptor)
            check(c.decodeSequentially())
            val h=c.decodeNullableSerializableElement(descriptor,0,null,null) as? String
            val t=c.decodeNullableSerializableElement(descriptor,1,null,null) as? String
            val s=c.decodeNullableSerializableElement(descriptor,2,null,null) as? String
            check(c.decodeNullableSerializableElement(descriptor,3,null,null)==null)
            c.endStructure(descriptor)
            return OverseasPromotionModel(s,h,t)
        }
    }
}

class InvalidPromotionModel {
    class Serializer {
        companion object { @JvmField val INSTANCE = Serializer() }
        fun getDescriptor(): SerialDescriptor=PromotionDescriptor("OtherModel",listOf("header","title","schema"))
        fun deserialize(decoder:Decoder):Any=InvalidPromotionModel()
    }
}

class DuplicatePromotionFields(@JvmField val h:String?,@JvmField val another:String?,@JvmField val t:String?,@JvmField val s:String?) {
    class Serializer {
        companion object { @JvmField val INSTANCE = Serializer() }
        fun getDescriptor():SerialDescriptor=PromotionDescriptor("test.UgcScrollBarV2",listOf("header","title","schema"))
        fun deserialize(decoder:Decoder):Any {
            val d=getDescriptor();val c=decoder.beginStructure(d)
            val h=c.decodeNullableSerializableElement(d,0,null,null) as? String
            val t=c.decodeNullableSerializableElement(d,1,null,null) as? String
            val s=c.decodeNullableSerializableElement(d,2,null,null) as? String
            return DuplicatePromotionFields(h,h,t,s)
        }
    }
}

class CnPromotionState(
    @JvmField val page:KmpCSSLoadStatus,@JvmField val load:KmpCSSLoadStatus,@JvmField val mode:Boolean,
    @JvmField val adapter:Any,@JvmField val ugc:PromotionModel?,@JvmField val topics:List<Any>,
    @JvmField val rank:PromotionModel?,@JvmField val count:Long,@JvmField val score:Boolean,
    @JvmField val episode:Boolean,@JvmField val intro:Any?,@JvmField val first:Boolean,
    @JvmField val highlight:Boolean,@JvmField val follow:Any?,
)
class OverseasPromotionState(
    @JvmField val page:KmpCSSLoadStatus,@JvmField val load:KmpCSSLoadStatus,@JvmField val mode:Boolean,
    @JvmField val adapter:Any,@JvmField val ugc:OverseasPromotionModel?,@JvmField val count:Long,
    @JvmField val score:Boolean,@JvmField val episode:Boolean,@JvmField val intro:Any?,
    @JvmField val first:Boolean,@JvmField val highlight:Boolean,@JvmField val follow:Any?,
)
class InvalidPromotionState(val status:String,val args:List<Any>)

fun main() {
    var checks=0
    fun verify(value:Boolean,reason:String) { check(value) {reason};checks++ }
    val cnCtor=checkNotNull(CommentPromotionContract.constructor(CnPromotionState::class.java))
    val overseaCtor=checkNotNull(CommentPromotionContract.constructor(OverseasPromotionState::class.java))
    val cnFields=checkNotNull(CommentPromotionContract.textFields(PromotionModel::class.java))
    val overseaFields=checkNotNull(CommentPromotionContract.textFields(OverseasPromotionModel::class.java))
    verify(cnFields.map {it.name}==listOf("h9","t2","s4"),"CN semantic fields not declaration order")
    verify(overseaFields.map {it.name}==listOf("a","c","z"),"overseas obfuscated fields")
    verify(CommentPromotionContract.textFields(InvalidPromotionModel::class.java)==null,"wrong serial name rejected")
    verify(CommentPromotionContract.textFields(DuplicatePromotionFields::class.java)==null,"ambiguous field rejected")
    verify(CommentPromotionContract.constructor(InvalidPromotionState::class.java)==null,"wrong state signature rejected")
    verify(CommentPromotionContract.model(CnPromotionState::class.java)==PromotionModel::class.java,"CN model discovered")
    verify(CommentPromotionContract.model(OverseasPromotionState::class.java)==OverseasPromotionModel::class.java,"overseas model discovered")
    for(label in listOf("活动","广告","福利","任务"," 活动 ")) verify(CommentPromotionContract.isPromotion(label,"普通标题"),"promotion label $label")
    verify(CommentPromotionContract.isPromotion(null,"来评论区聊两句·解锁千元奖励"),"exact screenshot campaign")
    for(label in listOf(null,"", "话题", "公告", "讨论")) verify(!CommentPromotionContract.isPromotion(label,"正常评论讨论"),"nonpromotion retained")
    verify(!CommentPromotionContract.isPromotion("话题","这个千元奖励是真的吗"),"no broad reward text match")
    val adapter=Any();val topics=listOf(Any());val intro=Any();val follow=Any()
    val activity=PromotionModel("活动","来评论区聊两句·解锁千元奖励","sslocal://activity")
    val normal=PromotionModel("话题","作品讨论","sslocal://topic")
    val args=arrayOf<Any?>(KmpCSSLoadStatus.Success,KmpCSSLoadStatus.LoadMore,true,adapter,normal,topics,activity,952L,true,false,intro,true,false,follow)
    for(master in listOf(false,true)) for(enabled in listOf(false,true)) {
        val filtered=CommentPromotionContract.filterArguments(cnCtor,cnFields,args,master&&enabled)
        if(master&&enabled) {
            verify(filtered!=null&&filtered[6]==null,"rank activity removed")
            verify(filtered!![4]===normal,"normal topic retained")
            for(i in args.indices.filter {it!=6}) verify(filtered[i]===args[i],"unrelated CN argument $i retained")
            val state=cnCtor.newInstance(*filtered) as CnPromotionState
            verify(state.count==952L&&state.adapter===adapter&&state.topics===topics&&state.follow===follow,"comments/count/adapter retained")
        } else verify(filtered==null,"disabled original arguments untouched")
    }
    verify(args[6]===activity,"input args never mutated")
    val ordinaryArgs=args.copyOf().apply {this[6]=null}
    verify(CommentPromotionContract.filterArguments(cnCtor,cnFields,ordinaryArgs,true)==null,"normal state remains original")
    val two=args.copyOf().apply {this[4]=activity}
    val stripped=checkNotNull(CommentPromotionContract.filterArguments(cnCtor,cnFields,two,true))
    verify(stripped[4]==null&&stripped[6]==null,"both promotional slots removed")
    val overseaActivity=OverseasPromotionModel("sslocal://activity","活动","奖励推广")
    val foreign=arrayOf<Any?>(KmpCSSLoadStatus.Success,KmpCSSLoadStatus.Success,false,adapter,overseaActivity,952L,false,false,intro,false,true,follow)
    val filtered=checkNotNull(CommentPromotionContract.filterArguments(overseaCtor,overseaFields,foreign,true))
    verify(filtered[4]==null,"overseas ugc promotion removed")
    val foreignState=overseaCtor.newInstance(*filtered) as OverseasPromotionState
    verify(foreignState.count==952L&&foreignState.follow===follow&&foreignState.adapter===adapter,"overseas comment state retained")
    foreign[4]=OverseasPromotionModel("sslocal://topic","话题","普通内容")
    verify(CommentPromotionContract.filterArguments(overseaCtor,overseaFields,foreign,true)==null,"overseas normal topic retained")
    verify(CommentPromotionContract.filterArguments(cnCtor,emptyList(),args,true)==null,"missing fields no mutation")
    verify(CommentPromotionContract.filterArguments(cnCtor,cnFields,arrayOf(),true)==null,"wrong argument count no mutation")
    val valid=TargetOverride(commentPromotionStateClass=CnPromotionState::class.java.name,commentPromotionTextFields=cnFields.map {it.name})
    verify(DexTargetValidation.problems(valid,CnPromotionState::class.java.classLoader).isEmpty(),"query cache validates semantic state")
    verify("commentPromotionTextFields" in DexTargetValidation.problems(valid.copy(commentPromotionTextFields=listOf("s4","t2","h9")),CnPromotionState::class.java.classLoader),"wrong semantic cache order rejected")
    val module=xyz.kejiyu.hongguo.MainHook()
    CommentPromotionHooks.install(module,CnPromotionState::class.java.classLoader,CnPromotionState::class.java.name,cnFields.map {it.name})
    verify(module.handlers.size==1,"actual installer registers one full constructor")
    for(master in listOf(false,true)) for(enabled in listOf(false,true)) {
        Hooks.gMasterOn=master;Hooks.gCommentPromotionOn=enabled
        var calls=0
        val chain=object:io.github.libxposed.api.XposedInterface.Chain {
            override val args=two.toList()
            override fun proceed():Any { calls++;return cnCtor.newInstance(*two) }
            override fun proceed(args:Array<Any?>):Any { calls++;return cnCtor.newInstance(*args) }
        }
        val actual=module.handlers.getValue(cnCtor).intercept(chain) as CnPromotionState
        verify(calls==1,"original constructor called exactly once")
        verify((actual.rank==null)==(master&&enabled),"real installer respects both switches")
        verify(actual.count==952L&&actual.adapter===adapter&&actual.topics===topics,"real hook preserves comments and count")
    }
    val foreignModule=xyz.kejiyu.hongguo.MainHook()
    CommentPromotionHooks.install(foreignModule,OverseasPromotionState::class.java.classLoader,OverseasPromotionState::class.java.name,overseaFields.map {it.name})
    verify(foreignModule.handlers.size==1,"overseas constructor installed")
    foreign[4]=overseaActivity
    Hooks.gMasterOn=true;Hooks.gCommentPromotionOn=true
    val foreignChain=object:io.github.libxposed.api.XposedInterface.Chain {
        override val args=foreign.toList()
        override fun proceed():Any=overseaCtor.newInstance(*foreign)
        override fun proceed(args:Array<Any?>):Any=overseaCtor.newInstance(*args)
    }
    val overseasActual=foreignModule.handlers.getValue(overseaCtor).intercept(foreignChain) as OverseasPromotionState
    verify(overseasActual.ugc==null&&overseasActual.count==952L,"overseas actual installer strips only promo")
    val missingModule=xyz.kejiyu.hongguo.MainHook()
    CommentPromotionHooks.install(missingModule,CnPromotionState::class.java.classLoader,"",emptyList())
    verify(missingModule.handlers.isEmpty(),"missing query does not install guessed hook")
    println("ALL $checks COMMENT PROMOTION QUERY/SCHEMA/FILTER TESTS PASSED")
}
