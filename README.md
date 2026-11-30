<div align="center">

# 红果综合模块

**让观看更专注，让界面更简洁。**

基于 **libxposed API 102** 开发的 Android Xposed / LSPosed 模块，  
为红果短剧客户端提供界面精简、播放优化和个性化设置。

[![GitHub](https://img.shields.io/badge/GitHub-KEJIYUNB%2Fhongguo-181717?style=flat-square&logo=github)](https://github.com/KEJIYUNB/hongguo)
[![Release](https://img.shields.io/badge/Download-Release-2ea44f?style=flat-square&logo=github)](https://github.com/KEJIYUNB/hongguo/releases)
[![Telegram](https://img.shields.io/badge/Telegram-Kmodify-26A5E4?style=flat-square&logo=telegram&logoColor=white)](https://t.me/Kmodify)
[![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#环境要求)
[![libxposed](https://img.shields.io/badge/libxposed-API%20102-blue?style=flat-square)](#环境要求)

**[查看发布版本](https://github.com/KEJIYUNB/hongguo/releases)** ·
**[加入 Telegram 频道](https://t.me/Kmodify)** ·
**[反馈问题](https://github.com/KEJIYUNB/hongguo/issues)**

</div>

---

## 目录

- [项目简介](#项目简介)
- [当前适配版本](#当前适配版本)
- [功能特性](#功能特性)
- [环境要求](#环境要求)
- [安装与使用](#安装与使用)
- [横屏自动全屏](#横屏自动全屏)
- [构建项目](#构建项目)
- [项目结构](#项目结构)
- [常见问题](#常见问题)
- [反馈问题](#反馈问题)
- [致谢](#致谢)
- [免责声明](#免责声明)

---

## 项目简介

**红果综合模块**是一款面向红果短剧客户端的 Xposed / LSPosed 模块。

模块提供设置面板，可按需调整视频页面、互动控件、播放行为及部分客户端界面。项目同时使用 DexKit 辅助查询部分目标，并对解析结果进行缓存。

| 项目 | 当前源码配置 |
| :--- | :--- |
| 模块包名 | `xyz.kejiyu.hongguo` |
| 模块版本 | `1.0.5` |
| Version Code | `20261128` |
| 最低 Android 版本 | Android 10，API 29 |
| 目标 Android API | API 34 |
| 编译 Android API | API 36 |
| Xposed 接口 | libxposed API 102 |

> 以上模块版本来自当前源码的 `app/build.gradle`。实际安装的 APK 或 GitHub Release 版本，请以对应安装包或发布页面为准。

首次安装且没有旧配置时，模块总开关和功能开关默认关闭。请在模块设置面板中按需开启。

升级已有安装时，模块可能保留或迁移旧设置，请以实际设置状态为准。

---

## 当前适配版本

| 客户端 | 包名 | 源码中配置的适配版本 | Version Code |
| :--- | :--- | :--- | :--- |
| 红果免费短剧，国内版 | `com.phoenix.read` | `7.4.7.67` | `74767` |
| 红果短剧，海外版 | `com.phoenix.read.oversea.gp` | `7.4.3.32` | `74332` |

> **兼容性说明**
>
> - 客户端更新后，类名、方法、布局或业务逻辑可能发生变化，部分功能可能失效。
> - 自动查询能够辅助定位部分目标，但不保证适配任意客户端版本。
> - 国内部署与海外版的界面结构不同，各项功能的实际效果可能存在差异。
> - 源码中配置了适配版本，不代表所有功能均已在对应设备上完成真机验证。
> - 遇到问题时，请先核对客户端版本、模块版本、模块开关与作用域。

---

## 功能特性

### 界面精简

- 隐藏视频页面状态栏。
- 隐藏顶部、底部基础控件及部分作品信息。
- 分别隐藏头像与关注、点赞、评论、收藏、分享及相关作品入口。
- 隐藏首页频道、左侧菜单和搜索入口。
- 隐藏作品标题、标签、简介等介绍内容。
- 独立控制弹幕按钮的显示。
- 独立控制“全屏观看”入口。
- 隐藏选集相关控件和视频进度条。
- 隐藏系统手势导航提示条。
- 暂停视频时临时恢复被隐藏的控件。
- 对支持的界面控件设置透明度。

### 播放与手势

- 自动选择当前视频支持的最高画质。
- 隐藏画质切换提示。
- 设置默认播放倍速。
- 提供手动倍速优先相关设置。
- 将双击操作调整为打开评论区。
- 禁用下拉刷新。
- 拦截屏幕顶部区域的下滑手势。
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

### 使用环境

- Android 10 或更高版本。
- 支持 **libxposed API 102** 的 Xposed / LSPosed 环境。
- 已安装国内版或海外版红果客户端。
- 已在框架管理器中启用模块，并勾选对应作用域。

### 构建环境

| 工具或依赖 | 当前配置 |
| :--- | :--- |
| JDK | 17 |
| Android SDK | Platform 36 |
| Gradle Wrapper | 9.0 |
| Android Gradle Plugin | 8.13.0 |
| Kotlin | 2.1.0 |
| libxposed API | 102.0.0 |
| DexKit | 2.2.0 |

libxposed API 通过 `compileOnly` 引入，DexKit 通过 `implementation` 引入。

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

模块自身包名 `xyz.kejiyu.hongguo` 也存在于源码的静态作用域列表中，用于模块自身相关逻辑；实际可选作用域以所使用的框架管理器为准。

> GitHub 的 Release 页面是否存在可下载 APK，以发布页面实际内容为准。自行构建的未签名 APK 需要签名后才能安装。

---

## 横屏自动全屏

该功能使用客户端原生横屏能力，使用前请确认：

1. 手机系统已开启**自动旋转**。
2. 模块总开关已开启。
3. **横屏自动全屏**功能已开启。
4. 当前客户端版本与源码中对应的目标版本匹配。
5. 自动查询已找到所需入口。
6. 当前视频和页面支持客户端原生横屏。

功能启用后：

- 横放设备时，模块会在符合条件下尝试进入客户端原生横屏页面。
- 竖起设备时，模块会尝试退出由该功能自动进入的横屏页面。
- 不会为了填满屏幕而强制拉伸竖版视频。
- 系统锁定旋转、进入后台或处于分屏／小窗时，可能不会触发自动切换。

> 具体效果受客户端页面、视频类型和设备环境影响，仍需在实际设备上验证。

---

## 构建项目

### 获取源码

```bash
git clone https://github.com/KEJIYUNB/hongguo.git
cd hongguo
```

### 配置环境

请准备：

- JDK 17。
- Android SDK Platform 36。
- 可访问 Gradle 和项目依赖仓库的网络环境。

Android SDK 可通过 Android Studio 配置，也可使用 `ANDROID_HOME` 或本地 SDK 配置文件指定。

### 构建 Release

Linux 或 macOS：

```bash
chmod +x gradlew
./gradlew assembleRelease
```

Windows：

```bat
gradlew.bat assembleRelease
```

未配置 Release 签名时，产物通常位于：

```text
app/build/outputs/apk/release/app-release-unsigned.apk
```

**未签名 APK 需要签名后才能安装。**

当前 Release 构建启用了代码压缩和资源压缩。当前 Debug 构建也配置了代码压缩和资源压缩，并将 `debuggable` 设为 `false`，不要将其当作默认 Android 调试配置。

### 配置 Release 签名

如需使用自己的密钥签名，可在项目根目录创建 `keystore.properties`，填写以下配置：

```properties
storeFile=/path/to/your-release-key.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=YOUR_KEY_ALIAS
keyPassword=YOUR_KEY_PASSWORD
```

`storeFile` 应指向你的密钥文件；相对路径会由模块构建脚本按其路径解析。

填写完成后重新构建：

```bash
./gradlew assembleRelease
```

签名配置有效时，产物通常位于：

```text
app/build/outputs/apk/release/app-release.apk
```

> **签名与提交安全**
>
> - 不要把真实的 `keystore.properties`、密钥文件或密码提交到 GitHub。
> - 当前仓库未提供 `.gitignore`。本地构建或配置签名后，提交前请检查待提交文件。
> - 如果自行配置 CI，请将密钥和密码放入平台的 Secrets／机密中，不要写入源码或工作流明文。
> - 使用不同密钥签名的 APK，通常无法直接覆盖安装已有版本。
> - 请妥善保管自己的签名密钥。

### 构建验证说明

当前源码曾完成 Release 构建，并通过查询、缓存和字段映射相关的模拟回归检查。

构建成功和模拟检查通过，不代表所有功能都已在国内版、海外版及不同 Android 设备上完成真机验收。

---

## 项目结构

```text
.
├── app
│   ├── build.gradle
│   ├── proguard-rules.pro
│   └── src
│       └── main
│           ├── AndroidManifest.xml
│           ├── kotlin
│           │   └── xyz
│           │       └── kejiyu
│           │           └── hongguo
│           │               ├── DexRestartActivity.kt
│           │               ├── LogUtil.kt
│           │               ├── MainActivity.kt
│           │               ├── MainHook.kt
│           │               ├── ModernDialog.kt
│           │               ├── SmoothDialog.kt
│           │               ├── TributeActivity.kt
│           │               ├── UpdateChecker.kt
│           │               └── hooks
│           │                   ├── AutoFullscreen.kt
│           │                   ├── AutoFullscreenPolicy.kt
│           │                   ├── CnSeriesBottomReserve.kt
│           │                   ├── ControlOpacity.kt
│           │                   ├── DexAutoResolver.kt
│           │                   ├── DexBootstrap.kt
│           │                   ├── DexCacheStore.kt
│           │                   ├── DexMethodContracts.kt
│           │                   ├── DexNative.kt
│           │                   ├── DexQueryCoverage.kt
│           │                   ├── DexRestart.kt
│           │                   ├── DexScanDialog.kt
│           │                   ├── DexScanProgress.kt
│           │                   ├── DexStructuralResolver.kt
│           │                   ├── DexTargetValidation.kt
│           │                   ├── DexTargets.kt
│           │                   ├── DownloadLimitSchema.kt
│           │                   ├── FullscreenStatusPolicy.kt
│           │                   ├── Hooks.kt
│           │                   ├── NativeStatusBarState.kt
│           │                   ├── NavigationBarLayout.kt
│           │                   ├── PlaybackRecoveryState.kt
│           │                   └── SettingsRowDiscovery.kt
│           ├── res
│           └── resources
│               └── META-INF
│                   └── xposed
│                       ├── java_init.list
│                       ├── module.prop
│                       └── scope.list
├── build.gradle
├── gradle
│   ├── libs.versions.toml
│   └── wrapper
│       ├── gradle-wrapper.jar
│       └── gradle-wrapper.properties
├── gradle.properties
├── gradlew
├── gradlew.bat
└── settings.gradle
```

### 主要组件

| 组件 | 主要职责 |
| :--- | :--- |
| `MainHook.kt` | libxposed 模块入口及目标进程加载 |
| `MainActivity.kt` | 模块主界面 |
| `Hooks.kt` | 主要 Hook 逻辑与设置面板相关实现 |
| `DexTargets.kt` | 目标适配与解析相关实现 |
| `DexAutoResolver.kt` | 部分混淆目标的自动解析 |
| `DexStructuralResolver.kt` | 基于结构特征的辅助解析 |
| `DexCacheStore.kt` | 适配结果缓存 |
| `AutoFullscreen.kt` | 横屏自动全屏逻辑 |
| `LogUtil.kt` | 日志记录 |
| `UpdateChecker.kt` | 更新检查及项目链接 |

Xposed 元数据位于：

```text
app/src/main/resources/META-INF/xposed/
```

---

## 常见问题

### 模块启用后没有效果？

请依次检查：

1. 使用的框架是否支持 libxposed API 102。
2. 模块是否已经启用。
3. 是否勾选了正确的客户端作用域。
4. 客户端版本是否与当前适配版本一致。
5. 是否已强行停止客户端并重新打开。
6. 模块总开关及对应功能开关是否已开启。
7. 自动查询是否完成，所需目标是否成功解析。

### 为什么部分功能没有生效？

客户端版本变化、页面结构差异或目标查询失败，都可能导致个别功能失效。国内版与海外版的实现也可能不同。

请先检查客户端版本和模块日志，再反馈具体场景。

### 为什么找不到红果原生设置页的模块入口？

原生设置页结构可能随客户端版本变化。请确认模块已启用、作用域正确，并尝试从模块自身界面进入设置。

### 为什么横屏自动全屏没有触发？

请检查系统自动旋转、模块总开关、功能开关、客户端版本，以及当前视频是否支持原生横屏。

当所需目标未找到，或设备处于后台、分屏／小窗等状态时，也可能不会触发。

### 为什么自行构建的 APK 无法安装？

如果产物文件名包含 `unsigned`，说明该 APK 未签名，需要先签名。

如果设备上已安装使用其他密钥签名的同包名版本，也可能无法直接覆盖安装。

### 为什么 GitHub 没有自动构建？

当前仓库没有包含 GitHub Actions 工作流。如果需要自动构建，可自行添加工作流并配置相应的构建环境与机密。

---

## 反馈问题

欢迎通过 [GitHub Issues](https://github.com/KEJIYUNB/hongguo/issues) 反馈问题。

为方便定位，建议提供：

- 模块版本。
- 客户端版本和版本号。
- 国内版或海外版。
- Android 版本与设备型号。
- 使用的 Xposed / LSPosed 环境。
- 已开启的功能开关。
- 问题出现的页面、操作步骤和实际表现。
- 可提供时附上相关日志或截图。

分享日志和截图前，请先检查并移除账号信息、隐私内容和其他敏感数据。

---

## 致谢

感谢以下项目和相关贡献者：

- [libxposed API](https://github.com/libxposed/api)
- [libxposed Service](https://github.com/libxposed/service)
- [DexKit](https://github.com/LuckyPray/DexKit)
- [Dear ImGui](https://github.com/ocornut/imgui)
- [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)

---

## 免责声明

> 本项目仅供学习与技术交流使用。
>
> 使用模块可能受到客户端更新、设备环境或相关服务规则影响。请自行了解并遵守适用的法律法规及服务条款，使用前注意备份重要数据，并自行承担使用风险。

---

<div align="center">

**感谢使用与反馈。**

[GitHub](https://github.com/KEJIYUNB/hongguo) ·
[Releases](https://github.com/KEJIYUNB/hongguo/releases) ·
[Telegram](https://t.me/Kmodify)

</div>
