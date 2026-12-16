package xyz.kejiyu.hongguo.hooks

import xyz.kejiyu.hongguo.LogUtil

internal object HostLoader {
    private val PROBES = arrayOf(
        "com.ss.ttvideoengine.TTVideoEngine",
        "com.dragon.read.component.shortvideo.api.model.ShortSeriesLaunchArgs",
        "com.dragon.read.base.ssconfig.template.VideoDanmakuLibraConfig",
        "com.dragon.read.base.ssconfig.settings.interfaces.IGoldCoinPatchAdConfig",
        "com.dragon.read.base.ssconfig.model.GoldCoinPatchAdConfig",
        "com.dragon.read.component.biz.impl.community.service.p1",
    )

    fun usable(loader: ClassLoader): Boolean = probe(loader).isNotEmpty()

    fun probe(loader: ClassLoader): List<String> = PROBES.filter {
        runCatching { Class.forName(it, false, loader) }.isSuccess
    }

    fun describe(loader: ClassLoader): String {
        val hit = probe(loader)
        return if (hit.isEmpty()) "宿主类探针 0/${PROBES.size} 命中"
        else "宿主类探针 ${hit.size}/${PROBES.size} 命中 | ${hit.first()}"
    }

    fun report(loader: ClassLoader, pkg: String, process: String) {
        LogUtil.info("ClassLoader 校验 | package=$pkg | process=$process | ${describe(loader)} | loader=${loader.javaClass.name}@${System.identityHashCode(loader)}")
    }
}
