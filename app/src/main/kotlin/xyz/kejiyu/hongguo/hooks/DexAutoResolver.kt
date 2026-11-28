package xyz.kejiyu.hongguo.hooks

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import xyz.kejiyu.hongguo.LogUtil
import java.util.zip.ZipFile

internal object DexAutoResolver {
    fun resolve(
        context: Context,
        pkg: String,
        versionName: String?,
        versionCode: Long,
        classLoader: ClassLoader,
        base: TargetNames.Names,
        moduleInfo: ApplicationInfo,
        progress: DexScanProgress,
    ): TargetNames.Names {
        val startedAt = SystemClock.elapsedRealtime()
        val detected = versionName?.takeIf { it.isNotBlank() } ?: versionCode.toString()
        val cached = runCatching { DexTargetStore.load(context, pkg, versionCode) }.getOrNull()
        LogUtil.info("DEX自动适配：适配表读取 | pkg=$pkg | version=$detected($versionCode) | hit=${cached != null}")
        if (cached != null) {
            val fromCache = TargetNames.applyOverride(base, cached, detected)
            val cachedHealth = safeScore(fromCache, classLoader)
            LogUtil.info("DEX自动适配：命中已存适配表 | pkg=$pkg | version=$detected($versionCode) | health=$cachedHealth")
            LogUtil.info("DEX自动适配：结果 | shortHolder=${fromCache.shortHolder} | holderBase=${fromCache.holderBaseS1} | toolbar=${fromCache.toolbarBase} | resolution=${fromCache.resolutionController} | doubleTap=${fromCache.doubleTapHandlers}")
            val problems = ProfileInspector.criticalProblems(fromCache, classLoader)
            if (problems.isEmpty()) return fromCache
            LogUtil.warn("DEX自动适配：缓存结构失效，重新查询 | problems=$problems")
        }
        LogUtil.info("DEX自动适配：首次查询 | pkg=$pkg | version=$detected($versionCode) | baseHealth=${safeScore(base, classLoader)}")
        if (Application.getProcessName() != pkg) {
            LogUtil.info("DEX自动适配：子进程不查询 | process=${Application.getProcessName()}")
            return base
        }
        progress.begin("首次启动，正在查询目标类")
        fun failed(reason: String): TargetNames.Names {
            progress.fail(reason)
            LogUtil.warn("DEX自动适配：回退固定配置 | reason=$reason | elapsed=${SystemClock.elapsedRealtime() - startedAt}ms")
            return base
        }
        return try {
            val info = context.applicationInfo
            val paths = (listOf(info.sourceDir) + info.splitSourceDirs.orEmpty().toList()).distinct().filter { path ->
                runCatching {
                    ZipFile(path).use { zip -> zip.entries().asSequence().any { it.name.matches(Regex("classes(\\d+)?\\.dex")) } }
                }.getOrDefault(false)
            }
            if (paths.isEmpty()) return failed("APK中未找到可查询的DEX")
            val totalSteps = DexAutoProbe.PROBE_SLOTS * paths.size
            progress.plan(totalSteps)
            progress.stage("正在加载查询引擎", "初始化 DexKit")
            var stepped = 0
            val result = DexAutoProbe.run(
                context,
                pkg,
                versionCode,
                classLoader,
                paths,
                onStage = { title, detail ->
                    if (stepped > 0) progress.advanceBy(1)
                    stepped++
                    progress.stage(title, detail)
                },
            )
            val resolved = TargetNames.applyOverride(base, result.override, detected)
            val health = safeScore(resolved, classLoader)
            if (result.hits == 0) return failed("本次没有任何目标查询成功，不保存适配表")
            val problems = ProfileInspector.criticalProblems(resolved, classLoader)
            val missing = result.override.missed.sorted()
            LogUtil.info("DEX自动适配：完整性 | 结构问题=$problems | 未命中=$missing | 分数不是功能通过率")
            val saved = runCatching { check(problems.isEmpty()) { "关键功能入口未通过结构校验: $problems" }; DexTargetStore.save(context, pkg, versionCode, result.override) }
                .onSuccess { LogUtil.info("DEX自动适配：适配表已保存 | pkg=$pkg | version=$versionCode") }
                .onFailure { LogUtil.warn("DEX自动适配：适配表保存失败 ${it.javaClass.simpleName}: ${it.message}") }
            saved.getOrNull()
            LogUtil.info("DEX自动适配：完成 | profile=${resolved.profileId} | baseHealth=${safeScore(base, classLoader)} | health=$health | elapsed=${SystemClock.elapsedRealtime() - startedAt}ms")
            LogUtil.info("DEX自动适配：结果 | shortHolder=${resolved.shortHolder} | holderBase=${resolved.holderBaseS1} | toolbar=${resolved.toolbarBase} | topZone=${resolved.topZoneTouch} | playback=${resolved.playbackState} | agency=${resolved.rightViewAgency} | resolution=${resolved.resolutionController} | doubleTap=${resolved.doubleTapHandlers} | kmpVip=${resolved.kmpVipModel}")
            if (saved.isFailure) {
                progress.fail("关键入口校验或缓存保存失败，下次启动重查：${problems.joinToString()}")
                return resolved
            }
            progress.finish()
            runCatching {
                progress.succeed("命中 ${result.hits} 项 · 未命中 ${missing.size} 项 · ${if (saved.isSuccess) "已保存" else "未保存，将重查"}")
            }
            resolved
        } catch (e: Throwable) {
            LogUtil.error("DEX自动适配：异常", e)
            failed("${e.javaClass.simpleName}:${e.message}")
        }
    }

    private fun safeScore(names: TargetNames.Names, loader: ClassLoader): Int =
        runCatching { ProfileInspector.score(names, loader) }.getOrElse {
            LogUtil.warn("DEX自动适配：配置校验异常 ${it.javaClass.simpleName}: ${it.message}")
            0
        }
}
