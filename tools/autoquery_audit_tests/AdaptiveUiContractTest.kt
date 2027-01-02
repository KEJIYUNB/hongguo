package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Modifier

private interface EngineState {
    fun engine(): com.ss.ttvideoengine.TTVideoEngine
    fun resolution(): com.ss.ttvideoengine.Resolution
    fun resolutions(): Array<com.ss.ttvideoengine.Resolution>
}
private interface OtherEngineState : EngineState
private open class AmbiguousStateBase {
    open fun a(player: EngineState, state: Int) {}
    open fun b(player: OtherEngineState, state: Int) {}
}
private class AmbiguousStateHolder : AmbiguousStateBase() {
    override fun a(player: EngineState, state: Int) {}
    override fun b(player: OtherEngineState, state: Int) {}
}
private class Payload
private open class StateBase {
    open fun a(player: EngineState, state: Int) {}
    open fun a(data: Payload, index: Int) {}
    fun a(value: Boolean) {}
}
private class StateHolder : StateBase() {
    override fun a(player: EngineState, state: Int) {}
    override fun a(data: Payload, index: Int) {}
}
private class StaticNotice {
    companion object {
        @JvmStatic fun create(style: Int) {}
        @JvmStatic fun finish(msg: String, extra: String?, duration: Int, style: Int) {}
        @JvmStatic fun unrelated(value: String) {}
    }
}
private class InstanceNotice {
    private fun create(style: Int) {}
    fun finish(msg: String, extra: String?, duration: Int, style: Int) {}
    fun unrelated(value: String) {}
}
private class AmbiguousNotice {
    fun create(style: Int) {}
    fun other(style: Int) {}
    fun finish(msg: String, extra: String?, duration: Int, style: Int) {}
}
private open class ProgressBase
private class ProgressChild : ProgressBase()
private class AudioEngine {
    fun setPlaySpeed(value: Int) {}
    fun pause() {}
}
private class VideoEngine : EngineState {
    override fun engine() = com.ss.ttvideoengine.TTVideoEngine("fixture")
    override fun resolution() = com.ss.ttvideoengine.Resolution.Standard
    override fun resolutions() = arrayOf(resolution())
    fun setPlaySpeed(value: Int) {}
}

fun main() {
    var checks = 0
    fun expect(value: Boolean, name: String) { check(value) { name }; checks++ }
    val state = AdaptiveUiContracts.stateMethod(StateHolder::class.java)
    expect(state?.name == "a" && state.parameterTypes[0] == EngineState::class.java, "state ignores same-name payload binding")
    val methods = StateBase::class.java.declaredMethods.filter { AdaptiveUiContracts.matchesState(it, "a") }
    expect(methods.size == 1 && methods[0].parameterTypes[0] == EngineState::class.java, "hook consumer selects only playback signature")
    expect(!AdaptiveUiContracts.isVideoEngine(AudioEngine::class.java), "audio speed wrapper is not a short-video player")
    expect(AdaptiveUiContracts.isVideoEngine(VideoEngine::class.java), "obfuscated engine interface identifies video player")
    for (type in listOf(StaticNotice::class.java, InstanceNotice::class.java)) {
        val finish = AdaptiveUiContracts.qualityFinish(type, "finish")
        expect(finish != null, "static or instance quality finish resolves ${type.name}")
        val create = AdaptiveUiContracts.qualityCreate(type, finish)
        expect(create?.name == "create", "creation matches finish invocation kind ${type.name}")
        expect(create != null && Modifier.isStatic(create.modifiers) == Modifier.isStatic(finish!!.modifiers), "invocation kind agrees")
        expect(AdaptiveUiContracts.qualityFinish(type, "unrelated") == null, "same-name wrong signature rejected")
    }
    val ambiguous = AdaptiveUiContracts.qualityFinish(AmbiguousNotice::class.java, "finish")
    expect(AdaptiveUiContracts.qualityCreate(AmbiguousNotice::class.java, ambiguous) == null, "ambiguous creation is not guessed")
    expect(AdaptiveUiContracts.progressBase(listOf(ProgressBase::class.java, ProgressChild::class.java), listOf(ProgressChild::class.java)) == ProgressChild::class.java, "progress follows holder field inheritance")
    expect(AdaptiveUiContracts.progressBase(listOf(ProgressBase::class.java, ProgressChild::class.java), emptyList()) == null, "unrelated progress candidates remain unresolved")
    expect(AdaptiveUiContracts.stateMethod(AmbiguousStateHolder::class.java) == null, "ambiguous playback overloads fail closed")
    expect(AdaptiveUiContracts.mayReusePartial(listOf("holder"), listOf("holder")), "unchanged partial result is reused")
    expect(AdaptiveUiContracts.mayReusePartial(listOf("holder", "quality"), listOf("holder")), "recovered contracts allow partial reuse")
    expect(!AdaptiveUiContracts.mayReusePartial(listOf("holder"), listOf("holder", "quality")), "new contract failure invalidates partial cache")
    expect(!AdaptiveUiContracts.mayReusePartial(emptyList(), listOf("holder")), "unmarked failure does not bypass cache validation")
    println("ALL $checks ADAPTIVE UI CONTRACT TESTS PASSED")
}
