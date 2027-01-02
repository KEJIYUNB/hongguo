package xyz.kejiyu.hongguo.hooks

import java.text.Normalizer
import java.util.Locale

internal object PanelSearchIndex {
    private val aliases = mapOf(
        "屏蔽自动领券弹窗" to "领券 优惠券 券红包 消费券 领取福利 开屏 弹窗 营销 商城 coupon popup",
        "播放页实时布局" to "美化 拖动 位置 大小 缩放 布局 编辑 实时 预览 layout editor",
        "观看时长倍率" to "观看统计 播放时长 上报 倍率 watch time factor",
        "通知栏快捷菜单" to "快捷菜单 快捷入口 常驻通知 通知权限 快捷开关 快捷方式 tzl tongzhilan notification",
        "打开后不自动播放" to "开屏 启动暂停 启动不播放 冷启动 暂停播放 开机暂停 打开暂停 不要自动播放 关闭自动播放 停止自动播放 不自动播 自动播放 历史记录 最近观看 观看记录 不留记录 无痕 暂停时不加入最近观看 不记录历史 历史 不记历史 开屏不播放 autoplay zidongbofang zdbf",
        "重力翻转" to "横屏自动全屏 转屏 旋转 横过来 横着看 横放 横屏播放 横屏全屏 自动旋转 屏幕方向 重力 横竖 竖屏 hengping hp quanping qp rotate landscape fullscreen gravity",
        "横屏翻转" to "横屏方向 横屏自动全屏 左右翻转 左翻转 右翻转 左边 右边 固定方向 反向横屏 两方向横屏 全屏翻转 横屏旋转 手动 官方 横屏播放 重力 横屏 hengping hp fanzhuan zuofanzhuan youfanzhuan quanping qp rotate landscape fullscreen flip",
        "横屏记时" to "横屏计时 全屏计时 观看计时 观看时长 横屏观看 计时补记 横屏时间 hengping jishi hpjs watch time",
        "默认倍速" to "调速 加速 减速 慢放 快放 播放速度 速度 倍数 二倍速 2倍 2x 1.5x 播放快一点 快速播放 长按 长按倍速 长按加速 长按手势 手势优先 自定义 自定义倍速 自定义倍率 自定义长按倍速 自定义长按倍率 自己写 任意倍速 手动输入 输入倍率 beisu bs speed longpress zidingyi",
        "默认最高画质" to "画面不清楚 清晰 分辨率 清晰度 超清 高清 蓝光 原画 4k 1080p 画面模糊 huazhi hz quality hd",
        "隐藏画质切换提示" to "清晰度提示 画质弹窗 画质提醒 切换中 toast huazhi hz quality",
        "视频留白纯色背景" to "黑边 白边 填充 上下黑条 背景色 背景颜色 调色 取色器 黑色背景 边框 beijing bj background",
        "观看全集页铺满" to "观看全集 铺满 底部黑边 黑色遮罩 黑条 底部预留 预留 56dp 导引线 guide 视频铺满 fill bottom series",
        "隐藏基础控件" to "净屏 清屏 纯净模式 沉浸式 去控件 遮挡 qingping clean",
        "隐藏相关搜索" to "相关搜索 播放页相关搜索 相关推荐 搜索行 相关搜索行 推荐搜索 book_container related search",
        "隐藏作品介绍" to "视频信息 作品信息 视频标题 文案 剧名 简介 描述 热评 标签 标题 介绍 wenan jianjie caption",
        "隐藏备案号水印" to "备案号 备案 水印 许可证 播放页水印 隐藏水印 备案号水印 备案信息 编号 beian watermark",
        "隐藏全屏观看入口" to "全屏按钮 横屏按钮 全屏图标 全屏入口 quanping qp fullscreen",
        "选集相关功能" to "选集栏 剧集列表 看全集 全集 集数 换集 下一集 操作栏 追剧栏 xuanji xj episodes",
        "隐藏视频进度条" to "进度线 固定进度条 拖动进度 时间轴 固定进度条位置 进度条固定 锁定进度条 固定位置 圆点 播放进度 jindutiao jdt progress seekbar",
        "暂停后恢复所有控件" to "暂停显示 暂停恢复 暂停显示控件 还原控件 暂停按钮 zanting zt pause",
        "隐藏头像与关注" to "作者 订阅 头像 关注按钮 加号 touxiang guanzhu avatar follow",
        "隐藏点赞" to "爱心 红心 小红心 点赞数 赞数 dianzan dz like",
        "隐藏评论" to "隐藏评论区 评论按钮 评论数 评论气泡 留言 消息气泡 pinglun pl comment",
        "隐藏收藏" to "星星 五角星 书架 追剧 加入书架 追更 shoucang sc favorite bookmark",
        "隐藏分享" to "转发 分享箭头 分享按钮 fenxiang fx share",
        "隐藏相关作品" to "类似作品 同类推荐 关联作品 相关推荐 related",
        "启动时打开底部页面" to "启动 默认界面 默认页面 主页 首页 底部 tab 默认tab 冷启动 qidong startup launch",
        "启动时打开顶部频道" to "启动 默认频道 顶部tab 频道 播放频道 冷启动 qidong pindao startup channel",
        "隐藏首页频道" to "顶栏 顶部导航 频道栏 分类栏 逐个屏蔽频道 隐藏频道 顶部标签 频道管理 channel pindao pd",
        "隐藏底部 Tab 栏" to "底栏 底部栏 底部导航 导航栏 底部菜单 底部按钮 单独隐藏 底部标签 底部入口 逐项屏蔽 dibu tab bottom",
        "液态玻璃底栏" to "美化 液态玻璃 玻璃 玻璃底栏 磨砂 毛玻璃 模糊 背景模糊 高斯模糊 半透明 悬浮 悬浮胶囊 胶囊 圆角 高光 阴影 分类标签栏 导航栏外观 liquid glass backdrop blur glassbar bottombar",
        "隐藏首页左侧菜单" to "左侧边栏 左边栏 左侧栏 侧边栏 左抽屉 三横 三条杠 汉堡菜单 常用功能 caidan menu drawer",
        "自定义屏蔽首页左侧菜单" to "左侧边栏 左边栏 左侧栏 侧边栏 左抽屉 三横 三条杠 汉堡菜单 我的消息 最近在看 游戏中心 常用功能 区块 按钮 逐个屏蔽 caidan menu drawer sidebar",
        "隐藏首页搜索" to "搜索框 放大镜 搜索按钮 搜索栏 sousuo ss search",
        "隐藏「大家都在搜」" to "大家都在搜 搜索推荐 评论搜索 评论区搜索 推荐搜索 相关搜索 搜索行 dajiadouzai comment search",
        "双击打开评论区" to "双击手势 双击评论 双击看评论 双击屏幕 点两下 连点两下 全屏双击 横屏评论 全屏评论 横屏双击 全屏时也可双击打开评论区 shuangji sj pinglun pl doubletap comment",
        "隐藏弹幕按钮" to "弹屏 飘屏 发弹幕 弹幕入口 danmu dm danmaku",
        "解除弹幕输入字数限制" to "弹幕字数 输入长度 发长弹幕 30字 danmu dm danmaku",
        "禁用下拉刷新" to "下拉 刷新提示 下滑刷新 关闭刷新 刷新手势 shuaxin sx refresh",
        "顶部区域拦截下滑" to "下拉 顶部手势 顶部下滑 误触 防误触 下滑手势 swipe",
        "隐藏状态栏" to "顶部时间 电量 信号 沉浸模式 通知栏 暂停显示状态栏 状态栏例外 页面例外 zhuangtailan ztl statusbar",
        "状态栏自动明暗" to "黑白图标 时间看不清 图标颜色 深色模式 浅色模式 对比度 自动明暗 zhuangtailan ztl statusbar",
        "隐藏底部小白条" to "小黑条 白条 手势条 底部白条 导航条 导航栏 系统导航 底部横线 全面屏手势 小横条 xiaobaitiao xbt navbar",
        "OLED 亮度拦截" to "亮度 屏幕发亮 刺眼 自动亮度 护眼 亮屏 liangdu brightness",
        "隐藏个人功能区" to "我的页面 我的功能 九宫格 个人主页 编辑资料 横幅 推广卡片 个人中心 卡片 mine profile",
        "隐藏我的页大横幅" to "我的页面 大横幅 运营横幅 活动横幅 追剧社 破20亿 活动图 推广图 mine banner",
        "自定义屏蔽我的侧栏" to "我的侧边栏 右侧边栏 我的页面 右侧栏 侧边栏 我的菜单 右侧菜单 个人中心 右抽屉 右边栏 sidebar mine",
        "屏蔽指定视频类型" to "视频类型 漫剧 动态漫剧 动态短剧 名场面 电影 电视剧 带货切片 真人剧 个人上传 广告替换 新年视频 付费电影 类型名单 contentType 1001 1004 1007 1013 1014",
        "按题材标签屏蔽推荐" to "题材 标签 推荐过滤 都市 爱情 分类 关键词 名单 categorySchema tag",
        "屏蔽个人上传视频" to "用户投稿 自制视频 个人作品 过滤投稿 pugc ugc",
        "屏蔽信息流直播推荐" to "不看直播 不想看直播 去直播 直播间 直播卡片 直播入口 zhibo zb live",
        "屏蔽信息流小游戏推荐" to "不看小游戏 去小游戏 小游戏卡片 小游戏入口 游戏广告 游戏推荐 minigame game youxi",
        "开屏广告" to "启动广告 开屏 广告页 冷启动广告 kaiping splash ad",
        "广告落地页与跳转" to "广告落地页 广告下载 下载引导 跳转页 广告浏览器 landing ad",
        "沉浸式广告页" to "沉浸广告 全屏广告 广告沉浸页 immersive ad",
        "信息流抽奖广告" to "抽奖广告 抽奖卡片 广告转盘 feed draw ad",
        "游戏直播广告" to "游戏直播 广告直播 windmill game live ad",
        "阅读与短剧 Banner" to "banner 横幅广告 阅读广告 短剧banner banner ad",
        "激励视频广告跳转" to "激励视频 激励广告 广告激励 reward ad exciting",
        "拦截广告 / 挂件" to "去广告 屏蔽广告 金币 宝箱 悬浮窗 悬浮球 浮标 guanggao gg ads",
        "屏蔽评论区活动广告" to "去广告 屏蔽广告 奖励 活动横幅 推广 评论广告 guanggao gg ads",
        "定时关闭软件" to "自动关闭 定时退出 定时停止播放 睡眠 睡觉 睡前 睡着了 到点关闭 睡眠定时器 自动退出 倒计时 定时关软件 睡眠模式 关软件 前台计时 后台暂停 结束进程 退出到桌面 关闭方式 关闭前提醒 提前提醒 剩余秒数 toast dingshi ds sleep timer 重置时长 不再提示 提示条 悬浮提示 蓝色按钮 显示时长 提示秒数 小巧卡片 弹窗位置 观看视频界面 播放界面 播放页 到时提醒卡 等待弹窗 提前提醒样式 提前提醒 提前弹窗 剩余时间 弹窗提醒",
        "无触控自动关闭软件" to "睡眠 睡觉 睡前 睡着了 没操作 不操作 无操作 自动关闭 没人操作 无人操作 不触摸 挂机 自动退出 超时 前台计时 后台暂停 结束进程 退出到桌面 关闭方式 关闭前提醒 提前提醒 剩余秒数 toast sleep idle timeout 重置时长 不再提示 提示条 悬浮提示 蓝色按钮 显示时长 提示秒数 小巧卡片 弹窗位置 观看视频界面 播放界面 播放页 到时提醒卡 等待弹窗 提前提醒样式 提前提醒 提前弹窗 剩余时间 弹窗提醒",
        "解锁 VIP" to "会员 vip huiyuan",
        "显示 VIP 图标" to "会员标识 会员图标 vip huiyuan",
        "自定义下载数量限制" to "下载设置 缓存剧集 离线缓存 下载集数 xiazai xz download",
        "解除云控" to "云控 yunkong",
        "后台听剧" to "听剧 听视频 听视频模式 听剧模式 后台播放 后台听 后台音频 后台听书 后台保活 锁屏 息屏 锁屏播放 息屏播放 锁屏播控 退后台 切后台 音频 音频播放 listenmode listen background",
        "后台播放只播音频" to "听剧 后台 后台播放 只播音频 纯音频 只音频 不播视频 不渲染视频 radio audio only 省电 耗电 电量 内存 进程 解码 音轨 后台听剧 退后台 切后台 listenmode listen",
        "强制官方签名识别" to "官方签名 签名伪造 签名校验 版本不安全 110 环境异常 证书 包身份 签名一致 官方证书 绕过签名 sig signature spoof bypass 安全校验",
        "测试闪退（仅一次）" to "崩溃测试 闪退测试 日志 crash",
        "屏蔽软件更新" to "升级弹窗 版本更新 更新提醒 更新提示 gengxin update",
        "版本与兼容信息" to "版本号 宿主版本 支持版本 兼容性 banben version",
        "重新查询适配" to "自动查询 重新适配 重新扫描 适配表 重新检测 重查 重新匹配 缓存失效 功能失效 重启红果 dex dexkit chaxun shipei rescan",
        "配置备份到 WebDAV" to "备份 还原 恢复 同步 云备份 网盘 坚果云 webdav 导出 导入 换机 配置迁移 beifen huifu backup restore"
    )
    private val related = listOf(
        setOf("隐藏评论", "双击打开评论区", "隐藏「大家都在搜」", "屏蔽评论区活动广告"),
        setOf("默认最高画质", "隐藏画质切换提示"),
        setOf("定时关闭软件", "无触控自动关闭软件"),
        setOf("重力翻转", "横屏翻转", "横屏记时", "隐藏全屏观看入口", "双击打开评论区"),
        setOf("隐藏状态栏", "状态栏自动明暗", "隐藏底部小白条"),
        setOf("隐藏弹幕按钮", "解除弹幕输入字数限制"),
        setOf("隐藏底部 Tab 栏", "隐藏首页频道", "隐藏底部小白条"),
        setOf("启动时打开底部页面", "启动时打开顶部频道"),
        setOf("隐藏个人功能区", "自定义屏蔽我的侧栏", "隐藏首页左侧菜单", "自定义屏蔽首页左侧菜单"),
        setOf("打开后不自动播放", "暂停后恢复所有控件"),
        setOf("禁用下拉刷新", "顶部区域拦截下滑"),
        setOf("版本与兼容信息", "重新查询适配", "配置备份到 WebDAV")
    )
    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private fun clean(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
    private fun compact(text: String) = clean(text).replace(separators, "")

    class Item(val label: String, category: String, description: String) {
        val title = compact(label)
        val group = compact(category)
        val details = compact(description)
        val words = buildList {
            aliases[label]?.split(' ')?.mapTo(this) { compact(it) }
            if (description.contains("透明显示")) addAll(listOf("透明度", "半透明", "淡化", "不透明度", "opacity"))
        }
    }

    data class Results(val matches: List<Item>, val suggestions: List<Item>)

    private fun score(item: Item, key: String): Int = when {
        item.title == key -> 100
        item.title.startsWith(key) -> 92
        key in item.title -> 88
        key in item.words -> 82
        key.length >= 2 && item.words.any { it.startsWith(key) || key.any { c -> c.isLetter() && c.code > 127 } && key in it } -> 73
        item.group == key -> 60
        key in item.group -> 50
        key.length >= 2 && key in item.details -> 44
        else -> 0
    }

    fun search(items: List<Item>, query: String): Results {
        val terms = clean(query).split(separators).filter { it.isNotBlank() }
        if (terms.isEmpty()) return Results(emptyList(), emptyList())
        val whole = terms.joinToString("")
        val hits = items.mapNotNull { item ->
            val exact = score(item, whole)
            val rank = if (exact > 0 || terms.size == 1) exact else terms.minOf { score(item, it) }
            if (rank == 0) null else item to rank
        }.sortedByDescending { it.second }
        val direct = hits.filter { it.second >= 73 }
        val matches = hits.filter { direct.isEmpty() || it.second >= 50 }.map { it.first }
        val seeds = direct.take(2).map { it.first.label }
        val neighbors = related.filter { row -> seeds.any { it in row } }.flatten().toSet()
        val linked = items.filter { it.label in neighbors }
        val extra = hits.filter { it.second == 44 }.map { it.first }
        val suggestions = (linked + extra).distinct().filterNot { it in matches }.take(4)
        return Results(matches, suggestions)
    }
}
