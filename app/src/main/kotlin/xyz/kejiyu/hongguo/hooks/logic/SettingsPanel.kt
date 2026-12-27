package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.BuildConfig
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal fun Hooks.targetCompatLabel(ctx: Context): String {
    try {
        @Suppress("DEPRECATION")
        val pi = ctx.packageManager.getPackageInfo(gPkg, 0)
        val version = pi.versionName?.trim()?.substringBefore(' ') ?: gTargetVersionName
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
        gTargetVersionName = version
        gTargetVersionCode = code
        val state = if (TargetNames.isSupported(gPkg, version)) "已适配" else "兼容表未列出"
        return "$version  ·  versionCode $code  ·  $state\n${gNames.profileId}"
    } catch (_: Throwable) {
        return "$gTargetVersionName  ·  versionCode $gTargetVersionCode\n${gNames.profileId}"
    }
}

internal fun Hooks.showPanel(ctx: Context?) {
    val act: Activity = (ctx as? Activity) ?: gCurrentActivity ?: return
    try {
        initPrefs(act.applicationContext)
        AutoClose.bind(act)
        val p = panelPalette(act)
        val dialog = SmoothDialog(act)
        val sheet = PanelSheet(act, p, "KEJIYU", "红果综合模块 · ${BuildConfig.VERSION_NAME} · 点开分类或搜索功能")
        sheet.tag = "KEJIYU_PANEL_ROOT"
        val versionInfo = targetCompatLabel(act)
        val search = PanelSearch(sheet, p)
        val content = search.menu
        var section: PanelSection? = null
        fun addSection(title: String) {
            section = PanelSection(act, title, p, content.childCount == 0)
            content.addView(section, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = if (content.childCount == 0) 0 else dp(act, 12f) })
        }

        fun addSwitch(
            title: String,
            description: String,
            getter: () -> Boolean,
            setter: (Boolean) -> Unit,
            saveKey: String,
            emphasis: Boolean = false,
            onRowAction: (() -> Unit)? = null,
            liveDescription: TextView? = null,
        ): Pair<LinearLayout, Switch> {
            val (row, sw) = makePanelRow(act, title, description, getter(), p, emphasis, onRowAction != null)
            if (liveDescription != null) {
                val labels = row.getChildAt(0) as ViewGroup
                labels.removeViewAt(1)
                labels.addView(liveDescription, 1)
            }
            val owner = requireNotNull(section)
            sw.setOnCheckedChangeListener { _, v ->
                setter(v)
                if (saveKey.isNotEmpty() && saveKey != "master_on") {
                    savePref(saveKey, v)
                    if (saveKey != "ad_block") applyToCurrent()
                }
                owner.refreshSummary()
            }
            row.setOnClickListener {
                if (onRowAction != null) onRowAction() else sw.isChecked = !sw.isChecked
            }
            owner.addSetting(row, sw)
            search.add(owner, row, title, description)
            return row to sw
        }

        fun opacitySummary(control: OpacityControl): String =
            (when {
                control == OpacityControl.HOME_TABS && gHomeChannelsIndividual -> "逐项模式 · "
                control == OpacityControl.PROGRESS && ProgressPin.enabled -> "位置已固定 · "
                else -> ""
            }) +
                if (ControlOpacityStore.isEnabled(control)) "透明显示 ${ControlOpacityStore.percentage(control)}%" else "透明显示关闭"

        fun addHideSwitch(
            title: String,
            description: String,
            getter: () -> Boolean,
            setter: (Boolean) -> Unit,
            saveKey: String,
            control: OpacityControl,
            onDisabled: (() -> Unit)? = null,
            onChanged: ((Boolean) -> Unit)? = null,
        ) {
            lateinit var row: LinearLayout
            val pair = addSwitch(
                title,
                "$description · ${opacitySummary(control)}",
                getter,
                { enabled ->
                    setter(enabled)
                    if (!enabled) onDisabled?.invoke()
                    onChanged?.invoke(enabled)
                },
                saveKey,
                onRowAction = {
                    showOpacityEditor(act, p, control) {
                        try {
                            val labels = row.getChildAt(0) as? ViewGroup
                            (labels?.getChildAt(1) as? TextView)?.text = "$description · ${opacitySummary(control)}"
                        } catch (_: Throwable) {}
                    }
                },
            )
            row = pair.first
        }

        addSection("模块与快捷入口")
        addSwitch("模块总开关", "所有功能的总控制；关闭后恢复模块修改的界面", { gMasterOn }, {
            setMasterEnabled(it, act.applicationContext, "panel")
        }, "master_on", true)
        addSwitch("通知栏快捷菜单", "从通知栏打开面板、切换模块或重启红果。需允许红果发送通知", { gNotificationMenuOn }, {
            gNotificationMenuOn = it
            createNotification(act.applicationContext)
        }, "notification_menu")

        addSection("播放、画质与下载")
        addSwitch("打开后不自动播放", "冷启动保持暂停；点击此行设置暂停不入最近观看扩展；开启后重启生效", { gAutoPlayOff }, { enabled ->
            gAutoPlayOff = enabled
            StartupPlaybackBlock.arm()
        }, AUTO_PLAY_OFF_PREF, onRowAction = { StartupPlaybackEditor.show(act, p) })
        addSwitch("横屏自动全屏", "独立于系统自动旋转：横放进入原生全屏，竖起退出；仅支持可横屏视频", { gAutoFullscreenOn }, { gAutoFullscreenOn = it }, AUTO_FULLSCREEN_PREF)
        lateinit var watchFactorRow: LinearLayout
        lateinit var watchFactorSwitch: Switch
        fun refreshWatchFactorRow() {
            try {
                val labels = watchFactorRow.getChildAt(0) as? ViewGroup
                (labels?.getChildAt(1) as? TextView)?.text = watchFactorSummary()
                val active = currentWatchStatFactor() > WatchStatBoost.MIN_FACTOR
                if (watchFactorSwitch.isChecked != active) watchFactorSwitch.isChecked = active
            } catch (_: Throwable) {}
        }
        val watchFactorPair = addSwitch(
            "观看时长倍率",
            watchFactorSummary(),
            { currentWatchStatFactor() > WatchStatBoost.MIN_FACTOR },
            { enabled ->
                if (!enabled) saveWatchFactor(WatchStatBoost.MIN_FACTOR)
                else if (currentWatchStatFactor() <= WatchStatBoost.MIN_FACTOR) saveWatchFactor(2f)
                refreshWatchFactorRow()
            },
            "",
            onRowAction = {
                showWatchFactorEditor(act, p) { _ -> refreshWatchFactorRow() }
            },
        )
        watchFactorRow = watchFactorPair.first
        watchFactorSwitch = watchFactorPair.second
        lateinit var defaultSpeedRow: LinearLayout
        lateinit var defaultSpeedSwitch: Switch
        val defaultSpeedPair = addSwitch(
            "默认倍速",
            defaultSpeedSummary(),
            { gDefaultSpeedOn },
            { enabled ->
                gDefaultSpeedOn = enabled
                if (enabled) scheduleDefaultSpeedApply("switch-enabled")
            },
            DEFAULT_SPEED_PREF,
            onRowAction = {
                showDefaultSpeedEditor(act, p) { _ ->
                    try {
                        val labels = defaultSpeedRow.getChildAt(0) as? ViewGroup
                        (labels?.getChildAt(1) as? TextView)?.text = defaultSpeedSummary()
                        if (!defaultSpeedSwitch.isChecked) defaultSpeedSwitch.isChecked = true
                    } catch (_: Throwable) {}
                }
            },
        )
        defaultSpeedRow = defaultSpeedPair.first
        defaultSpeedSwitch = defaultSpeedPair.second
        if (gNames.resolutionController.isNotBlank() && gNames.resolutionModelMethods.isNotEmpty() &&
            gNames.resolutionPreferenceClass.isNotBlank() && gNames.resolutionPreferenceMethod.isNotBlank()) {
            addSwitch("默认最高画质", "从下次视频加载起选择原生最高可用画质，不中断当前播放", { gMaxQualityOn }, {
                gMaxQualityOn = it
            }, "max_quality")
            addSwitch("隐藏画质切换提示", "隐藏切换中与切换完成两段提示", { gHideQualityNoticeOn }, {
                gHideQualityNoticeOn = it
            }, HIDE_QUALITY_NOTICE_PREF)
        }

        addSwitch(
            "自定义下载数量限制",
            downloadLimitSummary(),
            { gDownloadLimitUnlimitOn },
            {
                gDownloadLimitUnlimitOn = it
                if (it) Toast.makeText(act, "已开启。为确保下载进程读取新配置，请强停红果后重新打开", Toast.LENGTH_LONG).show()
            },
            DOWNLOAD_LIMIT_PREF,
            onRowAction = { showDownloadLimitEditor(act, p) {  } },
        )

        addSection("视频画面与控件")
        addHideSwitch("隐藏基础控件", "隐藏视频基础控件和作品信息；底部 Tab 栏与右侧互动分别独立控制", { gControlOn }, {
            gControlOn = it
        }, "control_hide", OpacityControl.BASIC, onDisabled = {
            restoreAllSavedViews()
            restoreShortVideoNativeControls()
            restoreNativeBottomWindowColor(gCurrentActivity)
            refreshRightControlVisibility()
            forceRestoreBottomChrome("control-off")
            mainHandler.postDelayed({ restoreShortVideoNativeControls(); scanAllWindows() }, 120L)
            mainHandler.postDelayed({ forceRestoreBottomChrome("control-off-late") }, 200L)
        })
        addHideSwitch("隐藏作品介绍", "隐藏标题、标签、简介、热评和作者声明，弹幕按钮单独控制", { gVideoInfoOn }, { gVideoInfoOn = it }, VIDEO_INFO_PREF, OpacityControl.VIDEO_INFO, onDisabled = { restoreOptionalViews(gKnownVideoInfoViews) })
        addHideSwitch("隐藏全屏观看入口", "单独隐藏视频页的全屏观看按钮，不受基础控件和选集开关影响", { gFullscreenWatchHideOn }, { gFullscreenWatchHideOn = it }, FULLSCREEN_WATCH_PREF, OpacityControl.FULLSCREEN_WATCH, onDisabled = { restoreOptionalViews(gKnownFullscreenWatchViews) })
        addHideSwitch("选集相关功能", if (isOversea74332()) "隐藏首页观看完整短剧入口，以及连续播放页底部选集和操作栏" else "隐藏选集栏及国版视频右下角的清屏入口", { gPlayerOn }, { gPlayerOn = it }, "player_bar", OpacityControl.PLAYER,
            onDisabled = { setVideoToolbarsVisible(true); restoreFeedSeriesEntryBars(gControlOn) },
            onChanged = { enabled ->
                if (enabled && !(pauseRestoreActive())) setVideoToolbarsVisible(false)
                if (enabled) mainHandler.post { scanAllWindows() }
            })
        addHideSwitch("隐藏视频进度条", "隐藏进度线和圆点；点此设置滑动时固定位置", { gProgressOff }, { gProgressOff = it }, "progress_off", OpacityControl.PROGRESS,
            onDisabled = { for (root in collectAllWindows()) scanTreeProgressRestore(root) })
        addSwitch("暂停后恢复所有控件", "暂停时恢复播放控件及未屏蔽的顶／底栏入口；逐项勾选的入口不恢复", { gRestoreControlsOnPause }, {
            gRestoreControlsOnPause = it
            if (it) refreshVideoPauseState("switch-enabled", gVideoPaused)
            else mainHandler.post { scanAllWindows() }
        }, "restore_controls_pause")
        lateinit var backgroundRow: LinearLayout
        fun backgroundDescription(): String = "视频上下及四周留白改为纯色 · " +
            String.format(java.util.Locale.US, "#%06X", VideoBackgroundStore.color and 0xffffff)
        backgroundRow = addSwitch("视频留白纯色背景", backgroundDescription(), { VideoBackgroundStore.enabled }, {
            VideoBackgroundStore.setEnabled(gPrefs, it)
            VideoBackground.refresh(act.window.decorView)
        }, VideoBackgroundStore.ENABLED, onRowAction = {
            VideoBackgroundEditor.show(act, p) {
                val labels = backgroundRow.getChildAt(0) as? ViewGroup
                (labels?.getChildAt(1) as? TextView)?.text = backgroundDescription()
            }
        }).first

        addSection("右侧互动控件")
        addHideSwitch("隐藏头像与关注", "只隐藏作者头像、关注和订阅入口", { gRightAuthorOn }, { gRightAuthorOn = it }, RIGHT_AUTHOR_PREF, OpacityControl.AUTHOR)
        addHideSwitch("隐藏点赞", "只隐藏点赞图标和点赞数量", { gRightLikeOn }, { gRightLikeOn = it }, RIGHT_LIKE_PREF, OpacityControl.LIKE)
        addHideSwitch("隐藏评论", "只隐藏评论入口，不影响双击打开评论区", { gRightCommentOn }, { gRightCommentOn = it }, RIGHT_COMMENT_PREF, OpacityControl.COMMENT)
        addHideSwitch("隐藏收藏", "只隐藏收藏、追剧或加入书架入口", { gRightFavoriteOn }, { gRightFavoriteOn = it }, RIGHT_FAVORITE_PREF, OpacityControl.FAVORITE)
        addHideSwitch("隐藏分享", "只隐藏分享和转发入口", { gRightShareOn }, { gRightShareOn = it }, RIGHT_SHARE_PREF, OpacityControl.SHARE)
        addHideSwitch("隐藏相关作品", "只隐藏视频页的相关作品和推荐入口", { gRightRelatedOn }, { gRightRelatedOn = it }, RIGHT_RELATED_PREF, OpacityControl.RELATED)

        addSection("首页与导航")
        lateinit var startupBottom: Pair<LinearLayout, Switch>
        lateinit var startupChannel: Pair<LinearLayout, Switch>
        fun refreshStartupDestinations() {
            startupBottom.second.isChecked = StartupDestinationStore.value.mode == StartupDestinationMode.BOTTOM
            startupChannel.second.isChecked = StartupDestinationStore.value.mode == StartupDestinationMode.CHANNEL
            for ((pair, mode) in listOf(startupBottom to StartupDestinationMode.BOTTOM,
                startupChannel to StartupDestinationMode.CHANNEL)) {
                val labels = pair.first.getChildAt(0) as? ViewGroup
                (labels?.getChildAt(1) as? TextView)?.text = StartupDestinationStore.summary(mode)
            }
        }
        startupBottom = addSwitch("启动时打开底部页面", StartupDestinationStore.summary(StartupDestinationMode.BOTTOM),
            { StartupDestinationStore.value.mode == StartupDestinationMode.BOTTOM }, { enabled ->
                StartupDestinationStore.enable(gPrefs, StartupDestinationMode.BOTTOM, enabled)
                refreshStartupDestinations()
            }, "", onRowAction = {
                StartupDestinationEditor.show(act, p, StartupDestinationMode.BOTTOM, ::refreshStartupDestinations)
            })
        startupChannel = addSwitch("启动时打开顶部频道", StartupDestinationStore.summary(StartupDestinationMode.CHANNEL),
            { StartupDestinationStore.value.mode == StartupDestinationMode.CHANNEL }, { enabled ->
                StartupDestinationStore.enable(gPrefs, StartupDestinationMode.CHANNEL, enabled)
                refreshStartupDestinations()
            }, "", onRowAction = {
                StartupDestinationEditor.show(act, p, StartupDestinationMode.CHANNEL, ::refreshStartupDestinations)
            })

        addHideSwitch("隐藏首页频道", "播放时隐藏整栏；逐项模式同时移除频道和左右滑动页面，保存后重建首页，至少保留一个频道", { gHomeTabsOn }, { gHomeTabsOn = it }, HOME_TABS_PREF, OpacityControl.HOME_TABS, onDisabled = { restoreOptionalViews(gKnownHomeTabViews) })
        addSwitch("隐藏底部 Tab 栏", "播放时隐藏整栏；暂停恢复未勾选入口，点此设置逐项屏蔽",
            { gBottomTabsOn }, { enabled ->
                gBottomTabsOn = enabled
                if (!enabled) forceRestoreBottomChrome("bottom-tabs-off")
            }, BOTTOM_TABS_HIDE_PREF, onRowAction = { BottomTabEditor.show(act, p) })
        addHideSwitch("隐藏首页左侧菜单", "隐藏首页左上角三横杠菜单入口", { gHomeMenuOn }, { gHomeMenuOn = it }, HOME_MENU_PREF, OpacityControl.HOME_MENU, onDisabled = { restoreOptionalViews(gKnownHomeMenuViews) })
        addHideSwitch("隐藏首页搜索", "隐藏首页右上角搜索入口和搜索栏", { gHomeSearchOn }, { gHomeSearchOn = it }, HOME_SEARCH_PREF, OpacityControl.HOME_SEARCH, onDisabled = { restoreOptionalViews(gKnownHomeSearchViews) })

        addSection("评论与弹幕")
        addSwitch("双击打开评论区", "替换双击点赞；点此展开全屏播放扩展", { gDoubleTapCommentOn },
            { gDoubleTapCommentOn = it }, "double_tap_comment", onRowAction = { DoubleTapCommentEditor.show(act, p) })
        addHideSwitch("隐藏弹幕按钮", "单独隐藏作品介绍旁的发弹幕入口", { gDanmakuOn }, { gDanmakuOn = it }, DANMAKU_PREF, OpacityControl.DANMAKU, onDisabled = { restoreOptionalViews(gKnownDanmakuViews) })
        addSwitch("解除弹幕输入字数限制", "取消发布框本地 30 字限制，重新打开输入框生效；实际发送长度由平台决定",
            { DanmakuLimit.enabled }, { DanmakuLimit.enabled = it }, DanmakuLimit.PREF)

        addSection("滑动手势")
        addSwitch("禁用下拉刷新", "禁用下拉手势，并折叠下拉刷新提示区域", { gRefreshOff }, {
            gRefreshOff = it
            if (!it) restoreRefreshAccessories() else mainHandler.post { scanAllWindows() }
        }, "pull_refresh")
        addSwitch("顶部区域拦截下滑", "拦截屏幕顶部区域向下滑动手势", { gTopZoneOn }, { gTopZoneOn = it }, "top_zone")

        addSection("状态栏与系统显示")
        addSwitch("隐藏状态栏", "点此设置暂停显示和剧场／我的／设置等界面例外", { gStatusOn }, { hidden ->
            gStatusOn = hidden
            applyStatusBarPolicy(act)
        }, "status_bar", onRowAction = { showStatusBarEditor(act, p) })
        addSwitch("状态栏自动明暗", "按顶部背景切换黑白图标，修正暂停时看不清；不改变状态栏显隐", { gStatusContrastOn }, {
            gStatusContrastOn = it
            StatusBarContrast.refresh(act, invalidate = true)
        }, STATUS_CONTRAST_PREF)
        addSwitch("隐藏底部小白条", "隐藏系统手势导航提示条", { gNavBarOff }, { gNavBarOff = it }, "nav_bar_off")
        addSwitch("OLED 亮度拦截", "实验功能：仅在需要时手动开启", { gOledProtectOn }, { gOledProtectOn = it }, "oled_protect")

        addSection("我的页面与账号")
        addSwitch("隐藏个人功能区", "开关隐藏整排；点此可单独隐藏推广横幅或指定按钮",
            { MineCardsControls.enabled }, { MineCardsControls.setEnabled(gPrefs, it) },
            MineCardsControls.ENABLED, onRowAction = { MineCardsEditor.show(act, p) })
        addSwitch("自定义屏蔽我的侧栏", "自动查询当前侧栏入口；点此选择要隐藏的整行控件",
            { MineSidebarControls.enabled }, { MineSidebarControls.setEnabled(gPrefs, it) },
            MineSidebarControls.ENABLED, onRowAction = { MineSidebarEditor.show(act, p) })

        addSwitch("解锁 VIP", "启用已适配的 VIP 状态 Hook", { gVipOn }, { gVipOn = it }, "vip_unlock")
        addSwitch("显示 VIP 图标", "控制 VIP 图标相关显示逻辑", { gVipIconOn }, { gVipIconOn = it }, "vip_icon")

        addSection("内容过滤")
        addSwitch("屏蔽个人上传视频", "从新加载的信息流中移除个人上传视频（PUGC），已有缓存需重启或重新加载", { gBlockPugcOn }, {
            gBlockPugcOn = it
            mainHandler.post { scanAllWindows() }
        }, PUG_VIDEO_PREF)
        addSwitch("屏蔽信息流直播推荐", "只移除刷视频时插入的直播卡片，不处理头像直播标记；已有缓存需重启或重新加载", { gBlockLiveOn }, {
            gBlockLiveOn = it
        }, LIVE_FEED_PREF)
        addSwitch("屏蔽信息流小游戏推荐", "只移除刷视频时插入的小游戏卡片，不处理游戏中心入口；已有缓存需重启或重新加载", { gBlockMiniGameOn }, {
            gBlockMiniGameOn = it
        }, MINI_GAME_PREF)
        addSwitch("屏蔽指定视频类型", "选择不想看的视频类型", { gBlockMotionComicOn }, { enabled ->
            if (enabled && gBlockedFeedVideoTypes.isEmpty()) saveBlockedFeedVideoTypes(FeedVideoTypePolicy.DEFAULT_BLOCKED)
            gBlockMotionComicOn = enabled
        }, MOTION_COMIC_FEED_PREF, onRowAction = { FeedVideoTypeEditor.show(act, p) })
        addSwitch("按题材标签屏蔽推荐", "添加不想看的题材标签", { gBlockFeedTagsOn }, {
            gBlockFeedTagsOn = it
        }, TAG_FEED_PREF, onRowAction = { FeedTagEditor.show(act, p) })
        addSwitch("拦截广告 / 挂件", "拦截已适配的广告层、金宝箱和悬浮挂件", { gAdOn }, { gAdOn = it }, "ad_block")
        addSwitch("屏蔽评论区活动广告", "屏蔽评论顶部活动／奖励推广栏；开关后重启红果生效，不影响正常评论", { gCommentPromotionOn }, { gCommentPromotionOn = it }, "comment_promotion_hide")

        addSection("广告位拦截")
        fun adSlot(key: String, title: String, description: String) =
            addSwitch(title, description, { AdSlotBlock.value(key) }, { }, AdSlotBlock.pref(key))
        adSlot(AdSlotBlock.SPLASH, "开屏广告", "跳过冷启动开屏广告页，直接进入首页")
        adSlot(AdSlotBlock.LANDING, "广告落地页与跳转", "拦截广告落地页、表单、下载引导、广告浏览器等 Activity")
        adSlot(AdSlotBlock.IMMERSIVE, "沉浸式广告页", "拦截全屏沉浸式广告 Activity")
        adSlot(AdSlotBlock.FEED_DRAW, "信息流抽奖广告", "屏蔽信息流抽奖广告（FeedDrawAdManager）")
        adSlot(AdSlotBlock.GAME_LIVE, "游戏直播广告", "关闭 Windmill 广告请求与卡片")
        adSlot(AdSlotBlock.BANNER, "阅读与短剧 Banner", "不展示 ShortSeries Banner 资源")
        adSlot(AdSlotBlock.REWARD, "激励视频广告跳转", "拦截激励视频广告打开创意页与网页")

        addSection("定时与自动关闭")
        fun addAutoClose(timed: Boolean) {
            val status = AutoCloseStatusText(act, p, timed, summary = true)
            addSwitch(if (timed) "定时关闭软件" else "无触控自动关闭软件", status.text.toString(),
                { if (timed) AutoCloseStore.timedEnabled else AutoCloseStore.idleEnabled },
                {
                    AutoClose.bind(act)
                    AutoCloseStore.setEnabled(gPrefs, timed, it)
                    status.update()
                    Toast.makeText(act, AutoClose.status(timed), Toast.LENGTH_SHORT).show()
                },
                if (timed) AutoCloseStore.TIMED_ENABLED else AutoCloseStore.IDLE_ENABLED,
                onRowAction = {
                    AutoCloseEditor.show(act, p, timed) { status.update() }
                }, liveDescription = status)
        }
        addAutoClose(true)
        addAutoClose(false)

        addSection("实验性功能")
        addSwitch("解除云控", "强制启用国版评论和弹幕客户端开关；弹幕仍可手动关闭。切换后重启，服务端拒绝无法绕过", { CloudControlUnlock.enabled }, {
            CloudControlUnlock.enabled = it
            Toast.makeText(act, "解除云控设置已保存，请强行停止并重新打开红果；仅适配国版 ${CnHost.VERSION}", Toast.LENGTH_LONG).show()
        }, CloudControlUnlock.PREF)
        run {
            val owner = requireNotNull(section)
            val (row, toggle) = CrashTest.row(act, p) { owner.refreshSummary() }
            owner.addSetting(row, toggle)
            search.add(owner, row, toggle.contentDescription.toString(), "故障排查")
        }

        addSection("版本与适配")
        addSwitch("屏蔽软件更新", "不显示红果自身的版本更新检查和更新弹窗", { gBlockAppUpdate }, { gBlockAppUpdate = it }, BLOCK_APP_UPDATE_PREF)

        val versionRow = PanelUi.text(act, "版本与兼容信息\n$versionInfo", 12f, p.textSecondary).apply {
            setPadding(dp(act, 8f), dp(act, 8f), dp(act, 8f), dp(act, 12f))
        }
        val versionSection = requireNotNull(section)
        versionSection.addSetting(versionRow)
        search.add(versionSection, versionRow, "版本与兼容信息", versionInfo)
        run {
            val detail = "清空适配表并重启红果，重新查询目标类。控件在进入对应页面时识别。"
            val (row, sw) = makePanelRow(
                act,
                "重新查询适配",
                detail,
                false,
                p,
                hasSubmenu = true,
            )
            sw.visibility = View.GONE
            row.setOnClickListener {
                DexTargetStore.clear(act.applicationContext, gPkg)
                Toast.makeText(act, "适配表已清空，正在重启红果重新查询", Toast.LENGTH_LONG).show()
                mainHandler.postDelayed({
                    DexRestart.request(act, onReady = { }, onFailure = { err ->
                        Toast.makeText(act, "$err\n请手动强停红果后重新打开", Toast.LENGTH_LONG).show()
                    })
                }, 320L)
            }
            versionSection.addSetting(row)
            search.add(versionSection, row, sw.contentDescription.toString(), detail)
        }

        content.addView(PanelUi.text(act, "免费模块 · 请勿倒卖", 11f, p.textSecondary).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(act, 20f), 0, dp(act, 4f))
        })
        sheet.setAction { dialog.dismiss() }
        dialog.setContentView(sheet)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnDismissListener { mainHandler.post { showRecoverySafetyWarning(act) } }
        dialog.setOnKeyListener { _, keyCode, event -> search.onKey(keyCode, event) }
        dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.86f, dimAmount = 0.66f,
            softInputMode = android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        dialog.show()
        LogUtil.info("模块面板已显示 | owner=${act.javaClass.simpleName}")
    } catch (e: Exception) {
        LogUtil.error("面板", e)
    }
}
internal fun Hooks.openPanel() { mainHandler.post { showPanel(gCurrentActivity) } }
