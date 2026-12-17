# 免框架独立版（standalone）

目标：把模块做成**不依赖 LSPosed / NPatch** 的集成包，直接改宿主动手。

## 当前进度：阶段 1（入口骨架）

- 宿主 7.4.9.64 / 74964 原包，28 个 dex，新增 `classes29.dex`。
- 改 `AndroidManifest.xml` 里 `<application android:name>`：
  `com.dragon.read.base.mute.MuteApplicationStub` → `xyz.kejiyu.hongguo.standalone.HostApp`
- `HostApp extends MuteApplicationStub`，只在 `attachBaseContext` / `onCreate` 调 `super` 后再调 `StandaloneEntry`。
- `StandaloneEntry` 只做只读探针，写日志：
  `/storage/emulated/0/Android/media/com.phoenix.read/standalone.log`
  （`getExternalMediaDirs()[0]`，拿不到时 `filesDir/standalone/standalone.log`）
- 签名：新建 `standalone.keystore`（alias=standalone，密码同文件内常量，**不是**项目原来的 keystore）。

## 文件

- `src/.../HostApp.java`       入口 Application 包装
- `src/.../StandaloneEntry.java` 探针与日志
- `stub/.../MuteApplicationStub.java` 仅编译期使用的桩类，**不会**进 dex
- `tools/axml.py`               AXML 字符串池追加 + `<application android:name>` 改写
- `tools/build_standalone.py`   编译 → d8 → 注入 dex → 改 Manifest → zipalign → apksigner
- `build/`                      中间产物（unsigned / aligned）
- `out/`                        成品

## 构建

    cd standalone
    python3 -B tools/build_standalone.py --out out/K_standalone_stage1_74964.apk

## 注意

- 签名换了 → **不能覆盖安装**官方 7.4.9.64，装之前得卸载（会丢登录）。另一点：签名变了本身就会触发红果服务端的包校验，这一版只验证“不用框架能不能跑起来”。
- 阶段 1 没有任何 hook，只写日志。

## 阶段 2（待做）

- 把 DexKit 独立跑起来（dexkit 2.2.0 + libdexkit.so，`DexKitBridge.create(ClassLoader, boolean)`）。
- 无框架 hook 引擎：静态 smali 改写 + 自己的 dispatcher（不依赖 ART 内部，Android 17 / SDK 37 可跑）。
- 逐个把模块的 hook 搬过来。

## 阶段 2：把模块 dex 直接搬进宿主

- 新增 `assets/k_standalone/module.dex`（= 模块最新 release 的 `classes.dex`，1,055,648 字节）
- 新增 `lib/arm64-v8a/libdexkit.so`（= 模块包里的 dexkit so，381,024 字节）
- `libs/libxposed-api-102.jar`：官方 libxposed api 102.0.0 的 classes.jar，原样进 dex（不自己造签名）
- `StandaloneFramework.java`：自己实现的 `XposedInterface`（hook 只登记，不拦截）
- `ModuleHost.java`：child-first DexClassLoader（kotlin./kotlinx./org.luckypray./xyz.kejiyu.hongguo.* 优先自己，
  其余走宿主）→ 反射 `xyz.kejiyu.hongguo.MainHook` → `attachFramework` → 依次调
  onModuleLoaded / onPackageLoaded / onPackageReady
- 仍不能生效：`hook()` 现在只把 Hooker 记下来，没有真正拦截 → 阶段 3 用静态 smali 补丁实现

### 阶段 2 预期日志

`/storage/emulated/0/Android/media/com.phoenix.read/standalone.log`：

    module dex=... size=1055648
    module MainHook=xyz.kejiyu.hongguo.MainHook loader=xyz.kejiyu.hongguo.standalone.ModuleHost$ChildFirstDexLoader@...
    module callbacks done | process=com.phoenix.read
    hook 登记 | id=... | ...

`K_红果logs/` 下应该同时出现模块自己的日志（模块 = 1.1.0）。
