package xyz.kejiyu.hongguo.hooks

import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object CommentPromotionHooks {
    fun install(module: MainHook, loader: ClassLoader, stateName: String, fieldNames: List<String>) {
        if (stateName.isBlank() || fieldNames.size != 3) {
            LogUtil.warn("评论活动屏蔽未安装：自动查询缺失")
            return
        }
        runCatching {
            val state = Class.forName(stateName, false, loader)
            val ctor = CommentPromotionContract.constructor(state) ?: error("评论状态构造签名不匹配")
            val model = ctor.parameterTypes[4]
            val fields = fieldNames.map { model.getDeclaredField(it).apply { isAccessible = true } }
            require(fields.all { it.type == String::class.java })
            module.hook(ctor).setId("commentPromotionState")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val filtered = CommentPromotionContract.filterArguments(ctor, fields, chain.args.toTypedArray(),
                        Hooks.gMasterOn && Hooks.gCommentPromotionOn)
                    if (filtered == null) chain.proceed() else {
                        LogUtil.incr("commentPromotionBlocked")
                        LogUtil.info("评论活动栏已屏蔽 | state=$stateName | rank=${ctor.parameterCount == 14 && chain.getArg(6) != null}")
                        chain.proceed(filtered)
                    }
                })
            LogUtil.info("评论活动屏蔽已安装 | state=$stateName | fields=$fieldNames")
        }.onFailure { LogUtil.error("评论活动屏蔽安装失败", it) }
    }
}
