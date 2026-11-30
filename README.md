<div align="center">

# 红果综合模块

基于 libxposed API 102 开发的 Android Xposed/LSPosed 模块，旨在提升红果短剧类应用的使用体验与界面沉浸感。

[![GitHub Repository](https://img.shields.io/badge/GitHub-KEJIYUNB%2Fhongguo-blue?logo=github)](https://github.com/KEJIYUNB/hongguo/)
[![Download Release](https://img.shields.io/badge/Download-Release-brightgreen?logo=github)](https://github.com/KEJIYUNB/hongguo/releases/latest)
[![Telegram](https://img.shields.io/badge/Telegram-Kmodify-blue?logo=telegram)](https://t.me/Kmodify)

👉 **[点击跳转 Release 最新版本下载](https://github.com/KEJIYUNB/hongguo/releases/latest)** 👈
💬 **[点击加入 Telegram 交流频道](https://t.me/Kmodify)**

</div>

---

## 1. 项目简介

本项目（<span dir="ltr"><code>xyz.kejiyu.hongguo</code></span>）是一个针对红果短剧客户端的界面精简与体验增强模块。支持通过模块内置设置面板自由自定义多种沉浸式观影体验、手势拦截、自动最高画质及体验优化功能。

模块当前版本：`1.0.5`（versionCode `20261128`）。所有功能开关首次安装后默认关闭，需在模块菜单或红果原生设置页的模块入口手动开启。

---

## 2. 当前适配版本

* **红果免费短剧（国内版 `com.phoenix.read`）**
  * `v7.4.7.67`（versionCode `74767`）
* **红果短剧（海外版 `com.phoenix.read.oversea.gp`）**
  * `v7.4.3.32`（versionCode `74332`）

宿主版本与上表不一致时，Hook 目标可能失效，不保证功能正常。

---

## 3. 环境

- JDK 17
- Android SDK 36（compileSdk 36 / minSdk 29 / targetSdk 34）
- Gradle Wrapper 9.0
- Android Gradle Plugin 8.13.0
- Kotlin 2.1.0
- libxposed API 102（`compileOnly`，不会打进 APK）
- DexKit 2.2.0

---

## 4. 功能特性

| 功能分类 | 功能说明 |
| :--- | :--- |
| **界面精简** | 隐藏系统状态栏（视频页沉浸显示） |
| | 隐藏系统手势导航提示条（底部小白条） |
| | 隐藏视频播放进度条 |
| | 隐藏选集相关控件 |
| | 隐藏评论、点赞、收藏、分享、作品介绍、头像与关注、相关作品 |
| | 隐藏首页频道、首页搜索栏、左上角菜单入口、右上角搜索入口 |
| | 隐藏画质切换提示（切换中与切换完成两段提示） |
| | 暂停播放时临时恢复全部被隐藏控件 |
| | 独立控制单项控件的透明度 |
| **播放与手势** | 播放时自动选择当前视频支持的最高画质 |
| | 记忆并自定义默认播放倍速（0.75x / 1.0x / 1.25x / 1.5x / 1.75x / 2.0x / 3.0x） |
| | 双击屏幕动作替换为直接打开评论区（屏蔽默认点赞） |
| | 禁用下拉手势并折叠下拉刷新提示区域 |
| | 长按手势优先：长按边缘加速沿用红果原生手势，松手后恢复默认倍速 |
| **内容与账号** | 解锁 VIP 状态与权益 |
| | 显示 VIP 图标 |
| | 拦截已适配的广告层、金宝箱与悬浮挂件 |
| **实验性功能** | OLED 屏幕亮度拦截（防烧屏） |
| | 系统通知栏快捷控制菜单（总开关、配置面板、重启应用） |
| | 自定义下载数量限制 |
| | 自动注入红果原生设置页模块快捷入口（含 footer 兜底） |

---

## 5. 项目结构

```text
.
├── app/
│   ├── build.gradle                   # App 模块构建脚本
│   ├── proguard-rules.pro             # R8 混淆规则
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── kotlin/xyz/kejiyu/hongguo/
│       │   ├── MainActivity.kt         # 模块主界面 Activity
│       │   ├── MainHook.kt             # Xposed Hook 入口类
│       │   ├── LogUtil.kt              # 日志记录与统计辅助类
│       │   ├── UpdateChecker.kt        # 模块与宿主更新检测
│       │   ├── DexRestartActivity.kt   # 扫描完成后的独立进程重启入口
│       │   ├── TributeActivity.kt      # 开源同行者致谢页
│       │   ├── ModernDialog.kt         # 通用确认对话框
│       │   ├── SmoothDialog.kt         # 选择器与输入框组件
│       │   └── hooks/
│       │       ├── Hooks.kt                    # 核心 Hook 业务逻辑与设置面板 UI
│       │       ├── DexTargets.kt               # 目标类名/方法名适配表
│       │       ├── DexBootstrap.kt             # 启动期适配信息加载
│       │       ├── DexAutoResolver.kt          # 混淆目标自动解析
│       │       ├── DexStructuralResolver.kt    # 结构特征兜底解析
│       │       ├── DexCacheStore.kt            # 解析结果缓存
│       │       ├── DexNative.kt                # 原生调用桥
│       │       ├── DexRestart.kt               # 宿主重启调度
│       │       ├── DexScanDialog.kt            # 适配扫描进度对话框
│       │       ├── DexScanProgress.kt          # 扫描进度状态
│       │       ├── ControlOpacity.kt           # 控件透明度控制
│       │       ├── FullscreenStatusPolicy.kt   # 全屏与状态栏策略
│       │       ├── NativeStatusBarState.kt     # 原生状态栏状态读取
│       │       ├── NavigationBarLayout.kt      # 系统导航栏布局处理
│       │       └── SettingsRowDiscovery.kt     # 原生设置页入口定位
│       ├── res/                        # 布局、颜色、图标等资源
│       └── resources/META-INF/xposed/
│           ├── java_init.list          # Xposed 入口声明
│           ├── module.prop             # libxposed 模块属性
│           └── scope.list              # 默认作用域
├── .github/workflows/build.yml         # GitHub Actions 构建工作流
├── build-local.sh                      # 本地一键构建脚本
├── gradle/
│   ├── libs.versions.toml              # Gradle 依赖版本管理
│   └── wrapper/                        # Gradle Wrapper 运行时文件
├── build.gradle                        # 项目根构建配置
├── gradle.properties                   # Gradle 全局属性配置
├── keystore.properties.example         # 签名配置模板
└── settings.gradle                     # 项目 Module 引入配置
```

说明：Xposed 元数据现在统一放在 `src/main/resources/META-INF/xposed/`，不再使用旧的 `src/main/assets/` 方式。`TargetNames` 定义在 `hooks/Hooks.kt` 内。

---

## 6. 构建与安装

### 构建

需要 JDK 17 与 Android SDK 36，Gradle Wrapper 已内置：

```bash
chmod +x gradlew
./gradlew assembleDebug
```

或直接运行仓库根目录的 `./build-local.sh`。产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

需要正式签名时，先复制模板并填写自己的签名信息（该文件已被 `.gitignore` 排除，请勿提交）：

```bash
cp keystore.properties.example keystore.properties
./gradlew assembleRelease
```

### 持续集成

推送到 `main` / `master`、发起 Pull Request 或手动触发时，GitHub Actions 会构建 debug APK，校验 `META-INF/xposed/` 元数据是否完整打包、`libxposed` API 是否被误打包，并把 APK 上传为构建产物。

### 安装

1. 安装 APK
2. 在 LSPosed 中启用模块
3. 勾选作用域：`com.phoenix.read` 或 `com.phoenix.read.oversea.gp`
4. 强停红果后重新打开
5. 在模块菜单或红果原生设置页的模块入口里按需开启功能

---

## 7. 免责声明

> **⚠️ 注意与声明**
>
> 本项目**仅供学习以及技术交流**，开发者不对此模块造成的任何后果承担责任。
