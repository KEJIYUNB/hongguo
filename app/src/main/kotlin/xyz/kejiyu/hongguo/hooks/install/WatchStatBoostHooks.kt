package xyz.kejiyu.hongguo.hooks

import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

private const val VIDEO_RECORD_CLASS = "com.dragon.read.component.biz.impl.record.VideoRecordImpl"

/**
 * 观看时长倍率：宿主上报播放进度时，交给它一份「播放时长已放大」的副本。
 * 原始记录不就地修改 —— 宿主的统计/倍速界面会复用同一批对象，改了会让倍速显示跟着变。
 */
internal fun Hooks.installWatchStatBoostHook(module: MainHook, classLoader: ClassLoader) {
    try {
        val recordClass = Class.forName(VIDEO_RECORD_CLASS, false, classLoader)
        val method = recordClass.declaredMethods.firstOrNull {
            it.name == "doUploadVideoRecord" && it.parameterCount == 1 &&
                java.util.List::class.java.isAssignableFrom(it.parameterTypes[0])
        }
        if (method == null) {
            LogUtil.warn("观看时长倍率：缺少 $VIDEO_RECORD_CLASS.doUploadVideoRecord(List)")
            return
        }
        module.hook(method)
            .setId("watchStatUpload")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                try {
                    val factor = currentWatchStatFactor()
                    if (gMasterOn && factor > WatchStatBoost.MIN_FACTOR) {
                        val list = chain.getArg(0) as? List<*> ?: emptyList<Any?>()
                        // 只把副本交给宿主上报：原记录还要给统计/倍速界面读，不能就地改。
                        val scaled = WatchStatBoost.scaleAll(list, factor)
                        if (scaled != null) {
                            val args = chain.args.toTypedArray()
                            args[0] = scaled
                            LogUtil.incr("watchStatScaled")
                            return@Hooker chain.proceed(args)
                        }
                    }
                } catch (_: Throwable) {
                    // 放大失败走原路，上报链不能因为这里断掉。
                }
                chain.proceed()
            })
        LogUtil.info("  ✓ 观看时长倍率 ${watchFactorLabel()}（${WatchStatBoost.FACTOR_PREF}=${readWatchFactor()}）")
    } catch (e: Throwable) {
        LogUtil.warn("观看时长倍率安装失败: ${e.javaClass.simpleName}: ${e.message}")
    }
}
