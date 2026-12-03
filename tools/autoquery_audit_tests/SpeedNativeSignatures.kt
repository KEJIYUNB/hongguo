package xyz.kejiyu.hongguo.hooks

import com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource

class CnSpeedNativeSignatures {
    fun z5(source: PlaybackSpeedChangeSource, action: () -> Unit) {}
    fun V2(percent: Int, source: PlaybackSpeedChangeSource) {}
    fun wrongScope(value: Float) {}
    fun wrongCommit(enabled: Boolean, preferred: Float, effective: Float) {}
    fun wrongScopeCallback(source: PlaybackSpeedChangeSource, action: (Int) -> Unit) {}
    fun wrongCommitNumber(percent: Float, source: PlaybackSpeedChangeSource) {}
    fun wrongScopeReturn(source: PlaybackSpeedChangeSource, action: () -> Unit): Boolean = true
    companion object {
        @JvmStatic fun staticScope(source: PlaybackSpeedChangeSource, action: () -> Unit) {}
    }
}

class OverseaSpeedNativeSignatures {
    fun y5(source: PlaybackSpeedChangeSource, action: () -> Unit) {}
    fun U2(percent: Int, source: PlaybackSpeedChangeSource) {}
}

abstract class AbstractScopeSignature {
    abstract fun scope(source: PlaybackSpeedChangeSource, action: () -> Unit)
}
