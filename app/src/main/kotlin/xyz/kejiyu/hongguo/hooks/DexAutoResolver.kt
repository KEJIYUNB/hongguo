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
            LogUtil.info("DEX自动适配：结果 | shortHolder=${fromCache.shortHolder} | holderBase=${fromCache.holderBaseS1} | toolbar=${fromCache.toolbarBase} | resolution=${fromCache.resolutionController} | doubleTap=${fromCache.doubleTapHandlers} | qualityCapsule=${fromCache.qualityCapsule} | qualityFinish=${fromCache.qualityCapsuleFinishMethod} | qualityToast=${fromCache.qualityToast}")
            val fullscreenWatchRequired = if (pkg == TargetNames.OVERSEA_PACKAGE && cached.fullscreenWatchClass.isNullOrBlank()) {
                listOf("fullscreenWatchClass")
            } else emptyList()
            val problems = ProfileInspector.criticalProblems(fromCache, classLoader) +
                DexTargetValidation.problems(cached, classLoader) + fullscreenWatchRequired +
                commentPromotionRequired(cached)
            if (problems.isEmpty()) {
                val coverage = cached.coverageReport(pkg, versionCode)
                LogUtil.info("DEX缓存字段覆盖 | 命中=${coverage.hits} | 未命中=${coverage.unresolved.sorted()} | 原生路径=${coverage.nativePaths.keys.sorted()} | 界面入口单独核验")
                progress.finishFromCache("已命中已保存的适配表")
                return fromCache
            }
            val partialProblems = DexTargetStore.partialProblems(context, pkg, versionCode)
            if (AdaptiveUiContracts.mayReusePartial(partialProblems, problems)) {
                val coverage = cached.coverageReport(pkg, versionCode)
                LogUtil.warn("DEX自动适配：命中已保存的部分适配表 | pkg=$pkg | version=$detected($versionCode) | 结构问题=$partialProblems | 未命中=${coverage.unresolved.sorted()}")
                progress.finishFromCache("已使用上次保存的部分适配结果")
                return fromCache
            }
            LogUtil.warn("DEX自动适配：缓存结构失效，清除旧查询缓存后重新查询 | problems=$problems")
            if (Application.getProcessName() == pkg) DexTargetStore.clear(context, pkg)
            else return base
        }
        LogUtil.info("DEX自动适配：首次查询 | pkg=$pkg | version=$detected($versionCode) | baseHealth=${safeScore(base, classLoader)}")
        if (Application.getProcessName() != pkg) {
            LogUtil.info("DEX自动适配：子进程不查询 | process=${Application.getProcessName()}")
            progress.skipWithoutPrompt("当前进程不执行自动查询")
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
            val totalSteps = DexAutoProbe.PROBE_SLOTS
            progress.plan(totalSteps)
            progress.stage("正在加载查询引擎", "初始化 DexKit")
            var stepped = 0
            val result = DexAutoProbe.run(
                context,
                pkg,
                versionCode,
                classLoader,
                paths,
                moduleInfo,
                onStage = { title, detail ->
                    if (stepped > 0) progress.advanceBy(1)
                    stepped++
                    progress.stage(title, detail)
                },
            )
            val resolved = TargetNames.applyOverride(base, result.override, detected)
            val health = safeScore(resolved, classLoader)
            if (result.hits == 0) return failed("本次没有任何目标查询成功，不保存适配表")
            val fullscreenWatchRequired = if (pkg == TargetNames.OVERSEA_PACKAGE && result.override.fullscreenWatchClass.isNullOrBlank()) {
                listOf("fullscreenWatchClass")
            } else emptyList()
            val problems = ProfileInspector.criticalProblems(resolved, classLoader) +
                DexTargetValidation.problems(result.override, classLoader) + fullscreenWatchRequired +
                commentPromotionRequired(result.override)
            val coverage = result.override.coverageReport(pkg, versionCode)
            val missing = coverage.unresolved.sorted()
            LogUtil.info("DEX字段覆盖：总槽位=${TARGET_FIELDS.size} | 保留未用=$UNUSED_TARGET_FIELDS | 未命中=$missing | 原生路径=${coverage.nativePaths} | 原始空字段=${result.override.missed.sorted()} | 布局资源与稳定接口另行校验")
            LogUtil.info("DEX自动适配：横屏全屏入口 | method=${resolved.fullscreenEnterMethod} | dataField=${resolved.fullscreenDataField} | 未命中时不启用自动横屏")
            if (nativeFullscreenWatchPath(pkg, versionCode)) LogUtil.info("全屏观看：进入播放页时按图标、标题和父层定位")
            else LogUtil.info("DEX自动适配：全屏观看按钮 | class=${resolved.fullscreenWatchClass} | 未命中时只关闭独立隐藏功能")
            LogUtil.info("DEX自动适配：完整性 | 结构问题=$problems | 未命中=$missing | 分数不是功能通过率")
            if (problems.isNotEmpty()) {
                LogUtil.warn("DEX自动适配：关键入口未通过结构校验，改存部分适配表 | problems=$problems")
                val savedPartial = runCatching { DexTargetStore.save(context, pkg, versionCode, result.override, problems) }
                    .onSuccess { LogUtil.info("DEX自动适配：部分适配表已保存 | pkg=$pkg | version=$versionCode | problems=$problems") }
                    .onFailure { LogUtil.error("DEX自动适配：部分适配表保存失败", it) }
                if (savedPartial.isFailure) {
                    val error = savedPartial.exceptionOrNull()
                    progress.fail("部分适配表保存失败，下次启动重查：${error?.javaClass?.simpleName}: ${error?.message}")
                    return resolved
                }
                progress.finish()
                runCatching { progress.succeed("部分已识别入口仍未通过校验，相关功能尚待适配。\n" + result.override.hostSummary(pkg, versionCode), true) }
                return resolved
            }
            val saved = runCatching { DexTargetStore.save(context, pkg, versionCode, result.override) }
                .onSuccess { LogUtil.info("DEX自动适配：适配表已保存 | pkg=$pkg | version=$versionCode") }
                .onFailure { LogUtil.error("DEX自动适配：适配表保存失败", it) }
            LogUtil.info("DEX自动适配：完成 | profile=${resolved.profileId} | baseHealth=${safeScore(base, classLoader)} | health=$health | elapsed=${SystemClock.elapsedRealtime() - startedAt}ms")
            LogUtil.info("DEX自动适配：结果 | shortHolder=${resolved.shortHolder} | holderBase=${resolved.holderBaseS1} | toolbar=${resolved.toolbarBase} | topZone=${resolved.topZoneTouch} | playback=${resolved.playbackState} | agency=${resolved.rightViewAgency} | resolution=${resolved.resolutionController} | doubleTap=${resolved.doubleTapHandlers} | kmpVip=${resolved.kmpVipModel} | qualityCapsule=${resolved.qualityCapsule} | qualityFinish=${resolved.qualityCapsuleFinishMethod} | qualityToast=${resolved.qualityToast}")
            if (saved.isFailure) {
                val error = saved.exceptionOrNull()
                progress.fail("适配表保存失败，下次启动重查：${error?.javaClass?.simpleName}: ${error?.message}")
                return resolved
            }
            progress.finish()
            runCatching {
                progress.succeed(result.override.hostSummary(pkg, versionCode), missing.isNotEmpty())
            }
            resolved
        } catch (e: Throwable) {
            LogUtil.error("DEX自动适配：异常", e)
            failed("${e.javaClass.simpleName}:${e.message}")
        }
    }

    private fun commentPromotionRequired(o: TargetOverride): List<String> = buildList {
        if (!o.commentPromotionStateClass.isNullOrBlank() && o.commentPromotionTextFields?.size != 3)
            add("commentPromotionTextFields")
    }

    private fun safeScore(names: TargetNames.Names, loader: ClassLoader): Int =
        runCatching { ProfileInspector.score(names, loader) }.getOrElse {
            LogUtil.warn("DEX自动适配：配置校验异常 ${it.javaClass.simpleName}: ${it.message}")
            0
        }
}
