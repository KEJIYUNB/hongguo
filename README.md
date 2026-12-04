<div align="center">

[⭐ 如果喜欢该项目，欢迎 Star 🌟](https://github.com/KEJIYUNB/hongguo)

[![GitHub stars](https://img.shields.io/github/stars/KEJIYUNB/hongguo?style=social)](https://github.com/KEJIYUNB/hongguo/stargazers)

# 红果综合模块

**让观看更专注，让界面更简洁。**

基于 **libxposed API 102** 开发的 Android Xposed / LSPosed 模块，  
为红果短剧客户端提供界面精简、播放优化和个性化设置。

[![GitHub](https://img.shields.io/badge/GitHub-KEJIYUNB%2Fhongguo-181717?style=flat-square&logo=github)](https://github.com/KEJIYUNB/hongguo)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](https://www.gnu.org/licenses/gpl-3.0)
[![Release](https://img.shields.io/badge/Download-Release-2ea44f?style=flat-square&logo=github)](https://github.com/KEJIYUNB/hongguo/releases)
[![Telegram](https://img.shields.io/badge/Telegram-Kmodify-26A5E4?style=flat-square&logo=telegram&logoColor=white)](https://t.me/Kmodify)
[![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#环境要求)
[![libxposed](https://img.shields.io/badge/libxposed-API%20102-blue?style=flat-square)](#环境要求)

**[查看发布版本](https://github.com/KEJIYUNB/hongguo/releases)** ·
**[加入 Telegram 频道](https://t.me/Kmodify)**

</div>

---

## 项目简介

**红果综合模块**是一款面向红果短剧客户端的 Xposed / LSPosed 模块。

模块提供设置面板，可按需调整视频页面、互动控件、播放行为及部分客户端界面。同时使用 DexKit 辅助查询部分目标，并缓存解析结果。

| 项目 | 当前源码配置 |
| :--- | :--- |
| 模块包名 | `xyz.kejiyu.hongguo` |
| 模块版本 | `1.0.7` |
| Version Code | `20261203` |
| 最低 Android 版本 | Android 10（API 29） |
| Xposed 接口 | libxposed API 102 |

> 以上版本信息来自当前源码。实际安装的 APK 或 GitHub Release 版本，请以对应安装包或发布页面为准。

首次安装且没有旧配置时，模块总开关和功能开关默认关闭，请在设置面板中按需开启。升级已有安装时，模块可能保留或迁移旧设置，请以实际设置状态为准。

---

## 当前适配版本

| 客户端 | 包名 | 源码中配置的适配版本 | Version Code |
| :--- | :--- | :--- | :--- |
| 红果免费短剧（国内版） | `com.phoenix.read` | `7.4.7.67` | `74767` |
| 红果短剧（海外版） | `com.phoenix.read.oversea.gp` | `7.4.3.32` | `74332` |

> **兼容性说明**
>
> - 客户端更新后，类名、方法、布局或业务逻辑可能发生变化，部分功能可能失效。
> - 自动查询可以辅助定位部分目标，但不保证适配任意客户端版本。
> - 国内版与海外版的界面结构不同，各项功能的实际效果可能存在差异。
> - 源码中配置了适配版本，不代表所有功能均已在对应设备上完成真机验证。

---

## 功能特性

### 1.0.7 功能补充

- 新增首页顶部频道逐项屏蔽，开启对应频道开关即隐藏，已屏蔽项在暂停时也不恢复。
- 新增底部 Tab 栏独立整栏隐藏与逐项屏蔽，入口按当前账号实际列表动态发现；不再与基础控件隐藏混用。
- 新增评论区顶部活动／奖励推广栏屏蔽，不过滤正常用户评论。
- 新增个人上传视频（PUGC）屏蔽。
- 新增信息流直播推荐屏蔽，与个人上传视频屏蔽独立控制。
- 模块界面新增 QQ 频道入口。
- 设置面板优化为可折叠功能分组，增加展开／收起过渡，调整圆角、间距和底部操作区。

以上为 `1.0.7 / 20261203` 源码的功能补充。屏蔽功能默认关闭，受模块总开关控制；信息流过滤及部分数据入口需重新加载或强停重开后生效。客户端版本、账号下发内容及实际运行环境仍可能影响效果，不代表新增功能均已完成两版真机验收。

### 界面精简

- 隐藏视频页面状态栏。
- 隐藏顶部、底部基础控件及部分作品信息。
- 分别隐藏头像与关注、点赞、评论、收藏、分享及相关作品入口。
- 隐藏首页频道、左侧菜单和搜索入口。
- 隐藏作品标题、标签、简介等介绍内容。
- 独立控制弹幕按钮及“全屏观看”入口。
- 隐藏选集相关控件和视频进度条。
- 隐藏系统手势导航提示条。
- 暂停视频时临时恢复被隐藏的控件。
- 对支持的界面控件设置透明度。

### 播放与手势

- 自动选择当前视频支持的最高画质。
- 隐藏画质切换提示。
- 设置默认播放倍速，并提供手动倍速优先相关设置。
- 将双击操作调整为打开评论区。
- 禁用下拉刷新，或拦截屏幕顶部区域的下滑手势。
- 支持横屏自动全屏。

### 内容与账号

- 拦截已适配的广告层、金宝箱和悬浮挂件。
- 提供已适配的 VIP 状态相关 Hook。
- 控制 VIP 图标相关显示逻辑。

> VIP 状态相关功能依赖客户端实现和实际环境，不保证能够改变服务端权益或在所有版本中生效。

### 其他功能

- OLED 亮度相关处理。
- 通知栏快捷控制。
- 自定义下载数量限制。
- 在红果原生设置页中添加模块入口。
- 对部分混淆目标进行自动查询、校验和缓存。

> 部分功能属于实验性功能，可能受到客户端版本、设备系统或运行环境影响。

---

## 环境要求

- Android 10 或更高版本。
- 支持 **libxposed API 102** 的 Xposed / LSPosed 环境。
- 已安装国内版或海外版红果客户端。
- 已在框架管理器中启用模块，并勾选对应作用域。

---

## 安装与使用

1. 前往 [Releases](https://github.com/KEJIYUNB/hongguo/releases)，查看并下载可安装的发布版本。
2. 安装 APK。
3. 在支持 libxposed API 102 的 Xposed / LSPosed 管理器中启用模块。
4. 根据使用的客户端勾选对应作用域：
   - 国内版：`com.phoenix.read`
   - 海外版：`com.phoenix.read.oversea.gp`
5. 强行停止红果客户端，然后重新打开。
6. 打开模块设置面板，或从红果原生设置页的模块入口进入。
7. 开启模块总开关，再按需开启其他功能。

> 发布页面是否存在可下载的 APK，以页面实际内容为准。未签名 APK 需要签名后才能安装。

---

## 横屏自动全屏

使用前请确认：

1. 手机系统已开启**自动旋转**。
2. 模块总开关和**横屏自动全屏**功能均已开启。
3. 当前客户端版本与源码中对应的目标版本匹配。
4. 自动查询已找到所需入口。
5. 当前视频和页面支持客户端原生横屏。

功能启用后，横放设备时，模块会在符合条件的情况下尝试进入客户端原生横屏页面；竖起设备时，会尝试退出由该功能自动进入的横屏页面。模块不会为了填满屏幕而强制拉伸竖版视频。

系统锁定旋转、应用处于后台或设备处于分屏／小窗等状态时，可能不会触发自动切换。具体效果仍需在实际设备上验证。

---

## 常见问题

### 模块启用后没有效果？

请检查框架是否支持 libxposed API 102、模块是否启用、客户端作用域是否正确，以及模块总开关和对应功能开关是否开启。完成设置后，强行停止客户端并重新打开。

### 为什么部分功能没有生效？

客户端版本变化、页面结构差异或目标查询失败，都可能导致个别功能失效。请先检查客户端版本和模块日志。

### 为什么找不到红果原生设置页的模块入口？

原生设置页结构可能随客户端版本变化。请确认模块已启用、作用域正确，并尝试从模块自身界面进入设置。

### 为什么横屏自动全屏没有触发？

请检查系统自动旋转、模块总开关、功能开关、客户端版本，以及当前视频是否支持原生横屏。所需目标未找到或设备处于不适用的窗口状态时，也可能不会触发。

### 为什么 APK 无法安装？

未签名 APK 需要先签名。如果设备上已安装使用其他密钥签名的同包名版本，也可能无法直接覆盖安装。

---

## 免责声明

> 本项目仅供学习与技术交流使用。
>
> 使用模块可能受到客户端更新、设备环境或相关服务规则影响。请自行了解并遵守适用的法律法规及服务条款，使用前注意备份重要数据，并自行承担使用风险。

---

<div align="center">

**感谢使用。**

[GitHub](https://github.com/KEJIYUNB/hongguo) ·
[Releases](https://github.com/KEJIYUNB/hongguo/releases) ·
[Telegram](https://t.me/Kmodify)

</div>
