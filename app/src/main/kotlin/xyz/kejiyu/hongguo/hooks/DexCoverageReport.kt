package xyz.kejiyu.hongguo.hooks

internal data class DexCoverageReport(
    val hits: Int,
    val unresolved: Set<String>,
    val nativePaths: Map<String, String>,
) {
    fun summary(): String = buildString {
        append("命中 $hits 项 · 未命中 ${unresolved.size} 项")
        if (nativePaths.isNotEmpty()) append(" · 原生路径 ${nativePaths.size} 项")
        append(" · 已保存")
        append("\n以上统计仅含 DEX；界面控件在打开对应页面时识别。")
        if (unresolved.isNotEmpty()) append("\n未命中：${unresolved.sorted().joinToString()}")
        if (nativePaths.isNotEmpty()) append("\n原生路径：${nativePaths.entries.sortedBy { it.key }.joinToString { "${it.key}（${it.value}）" }}")
    }
}

internal fun nativeFullscreenWatchPath(pkg: String, versionCode: Long): Boolean =
    pkg == "com.phoenix.read" && versionCode == CnHost.CODE

internal fun TargetOverride.coverageReport(pkg: String, versionCode: Long): DexCoverageReport {
    val active = values().filterKeys { it !in UNUSED_TARGET_FIELDS }
    val absent = active.filterValues { it == null }.keys
    val native = buildMap {
        if (hostUiFamily == "native_views") {
            for (field in listOf("commentPromotionStateClass", "commentPromotionTextFields")) if (field in absent)
                put(field, "当前原生 Dialog 评论路径不使用 KMP 状态构造")
            if (!fullscreenWatchField.isNullOrBlank() && "fullscreenWatchClass" in absent)
                put("fullscreenWatchClass", "当前 Holder 自有 TextView 入口")
            if (!shortCleanManagerField.isNullOrBlank() && !shortCleanManagerMethod.isNullOrBlank() && "shortControlsMethod" in absent)
                put("shortControlsMethod", "当前 Holder 使用独立原生沉浸服务")
        }
        if (nativeFullscreenWatchPath(pkg, versionCode) && "fullscreenWatchClass" in absent)
            put("fullscreenWatchClass", "当前国版使用原生全屏文字及父容器识别，无国际版独立按钮布局")
    }
    return DexCoverageReport(active.count { it.value != null }, absent - native.keys, native)
}

internal fun TargetOverride.hostSummary(pkg: String = "", versionCode: Long = -1L): String {
    val identified = ArrayList<String>()
    val pending = ArrayList<String>()
    fun feature(label: String, ready: Boolean) {
        if (ready) identified.add(label) else pending.add(label)
    }
    feature("播放状态", !shortHolder.isNullOrBlank() && !holderBaseS1.isNullOrBlank() && !shortStateMethod.isNullOrBlank())
    feature("默认倍速", !speedPlayer.isNullOrBlank() && !playerSpeedMethod.isNullOrBlank())
    feature("默认最高画质", !resolutionController.isNullOrBlank() && !resolutionModelMethods.isNullOrEmpty() &&
        !resolutionPreferenceClass.isNullOrBlank() && !resolutionPreferenceMethod.isNullOrBlank())
    feature("进度条隐藏", !progressBar.isNullOrBlank() || !progressBarAlt.isNullOrBlank())
    feature("作品介绍隐藏", !videoInfoHeaderClass.isNullOrBlank())
    feature("全屏入口隐藏", !fullscreenWatchField.isNullOrBlank() || !fullscreenWatchClass.isNullOrBlank() ||
        nativeFullscreenWatchPath(pkg, versionCode))
    feature("原生清屏恢复", !shortCleanManagerField.isNullOrBlank() && !shortCleanManagerMethod.isNullOrBlank())
    feature("片尾广告拦截", !adVideoEndClass.isNullOrBlank() && !adVideoEndShowMethod.isNullOrBlank())
    feature("自动横屏", !fullscreenEnterMethod.isNullOrBlank() && !fullscreenDataField.isNullOrBlank())
    feature("下载数量配置", !downloadConfigClass.isNullOrBlank() && downloadLimitFields?.size == 3)
    feature("短剧弹幕按钮", !danmakuEntranceClass.isNullOrBlank())
    feature("评论活动栏", !commentPromotionStateClass.isNullOrBlank() && commentPromotionTextFields?.size == 3)
    feature("右侧互动接口", !rightViewAgency.isNullOrBlank() && !rightContainerField.isNullOrBlank())
    feature("选集控制接口", !seriesPagerGetter.isNullOrBlank() && !seriesHolderGetter.isNullOrBlank() && !seriesFragmentRefreshMethod.isNullOrBlank())
    feature("观看时长倍率", !watchStatRecordModel.isNullOrBlank())
    feature("后台听剧", !listenModeConfigHost.isNullOrBlank() && !listenModeConfigGetter.isNullOrBlank() &&
        !listenModeEntryClass.isNullOrBlank() && !listenModeEntryMethod.isNullOrBlank())
    feature("KMP 弹幕输入长度", !danmakuFactoryClass.isNullOrBlank() && !danmakuFactoryMethod.isNullOrBlank())
    return buildString {
        append("入口已识别：${identified.joinToString("、").ifBlank { "暂无完整功能入口" }}。")
        if (hostUiFamily == "native_views") append("\n当前使用原生 View 和 Dialog 评论，不要求 KMP 评论状态类；清屏按当前原生服务签名识别。")
        if (pending.isNotEmpty()) append("\n仍待适配或确认：${pending.joinToString("、")}。")
        append("\n未识别入口不会按其他实现猜测安装。原始字段诊断保留在日志中。")
        append("\n以上为入口识别结果，仍需实际操作验收。")
    }
}
