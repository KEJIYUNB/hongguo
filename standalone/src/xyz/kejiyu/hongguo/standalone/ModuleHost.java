package xyz.kejiyu.hongguo.standalone;

import android.app.AppComponentFactory;
import android.app.Application;
import android.content.Context;
import android.content.pm.ApplicationInfo;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

import dalvik.system.DexClassLoader;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

final class ModuleHost {

    private static final String ASSET_DEX = "k_standalone/module.dex";
    private static volatile boolean sLaunched;
    private static volatile java.lang.ref.WeakReference<android.app.Activity> currentActivity;

    static void launch(Application app) {
        if (sLaunched || !app.getPackageName().equals(Application.getProcessName())) return;
        sLaunched = true;
        try {
            File dex = extractDex(app);
            StandaloneEntry.log("module dex=" + dex.getAbsolutePath() + " size=" + dex.length());
            File optDir = new File(app.getCodeCacheDir(), "k_standalone");
            if (!optDir.exists()) optDir.mkdirs();

            ClassLoader hostLoader = app.getClassLoader();
            File scanSource = extract(app, "k_standalone/scan.apk", "scan.apk");
            RuntimePaths.initialize(app.getApplicationInfo().sourceDir, scanSource.getAbsolutePath());
            ChildFirstDexLoader loader = new ChildFirstDexLoader(dex.getAbsolutePath(), optDir.getAbsolutePath(), hostLoader);

            Class<?> mainClass = Class.forName("xyz.kejiyu.hongguo.MainHook", true, loader);
            Constructor<?> ctor = mainClass.getDeclaredConstructor();
            ctor.setAccessible(true);
            Object instance = ctor.newInstance();
            StandaloneEntry.log("module MainHook=" + mainClass.getName() + " loader=" + mainClass.getClassLoader()
                    + " instance=" + instance.getClass().getName());

            XposedModule module = (XposedModule) instance;
            ApplicationInfo moduleInfo = new ApplicationInfo(app.getApplicationInfo());
            File moduleApk = extract(app, "k_standalone/module.apk", "module.apk");
            moduleInfo.sourceDir = moduleApk.getAbsolutePath();
            moduleInfo.publicSourceDir = moduleInfo.sourceDir;
            module.attachFramework(new StandaloneFramework(app, moduleInfo), () -> { });
            bindLifecycle(app);

            String process = processName(app);
            String pkg = app.getPackageName();
            ApplicationInfo info = app.getApplicationInfo();
            AppComponentFactory factory = null;
            try {
                Method m = app.getClass().getMethod("getAppComponentFactory");
                Object v = m.invoke(app);
                if (v instanceof AppComponentFactory) factory = (AppComponentFactory) v;
            } catch (Throwable ignored) {
            }

            module.onModuleLoaded(new ModuleLoaded(process));
            module.onPackageLoaded(new PackageLoaded(pkg, info, true, hostLoader));
            module.onPackageReady(new PackageReady(pkg, info, true, hostLoader, hostLoader, factory));
            Method applicationCreate = android.app.Instrumentation.class.getDeclaredMethod("callApplicationOnCreate", Application.class);
            StaticBridge.invoke(applicationCreate, null, new Object[]{app}, (target, values) -> null);
            StandaloneEntry.log("module callbacks done | process=" + process);
        } catch (Throwable t) {
            StandaloneEntry.log("module launch 失败 " + t);
            StackTraceElement[] st = t.getStackTrace();
            for (int i = 0; i < st.length && i < 12; i++) {
                StandaloneEntry.log("    at " + st[i]);
            }
        }
    }

    private static String processName(Application app) {
        try {
            return Application.getProcessName();
        } catch (Throwable ignored) {
            return app.getPackageName();
        }
    }

    private static File extractDex(Context app) throws Exception {
        return extract(app, ASSET_DEX, "module.dex");
    }

    static File extract(Context app, String asset, String suffix) throws Exception {
        java.security.MessageDigest hash = java.security.MessageDigest.getInstance("SHA-256");
        File dir = new File(app.getCodeCacheDir(), "k-standalone");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("创建目录失败: " + dir);
        File temporary = File.createTempFile("incoming-", ".tmp", dir);
        try {
            try (InputStream input = app.getAssets().open(asset);
                 FileOutputStream output = new FileOutputStream(temporary)) {
                if (!temporary.setReadOnly()) throw new java.io.IOException("设置DEX只读失败");
                byte[] buffer = new byte[65536];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    hash.update(buffer, 0, count);
                    output.write(buffer, 0, count);
                }
                output.getFD().sync();
            }
            StringBuilder digest = new StringBuilder();
            for (byte value : hash.digest()) digest.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
            File destination = new File(dir, digest + "-" + suffix);
            if (!destination.exists() && !temporary.renameTo(destination)) throw new java.io.IOException("发布DEX失败");
            return destination;
        } finally {
            if (temporary.exists() && !temporary.delete()) StandaloneEntry.log("临时文件清理失败: " + temporary);
        }
    }

    static boolean lifecycleSupported(java.lang.reflect.Executable executable) {
        Class<?> owner = executable.getDeclaringClass();
        String name = executable.getName();
        if (owner == android.app.Activity.class) {
            if (name.equals("dispatchTouchEvent") && java.util.Arrays.equals(executable.getParameterTypes(), new Class<?>[]{android.view.MotionEvent.class})) return true;
            if (name.equals("onWindowFocusChanged") && java.util.Arrays.equals(executable.getParameterTypes(), new Class<?>[]{boolean.class})) return true;
            return java.util.Arrays.asList("onCreate", "onStart", "onResume", "onPause", "onStop", "onDestroy").contains(name)
                    && (executable.getParameterCount() == 0 || name.equals("onCreate") && executable.getParameterCount() == 1);
        }
        if (owner == android.app.Instrumentation.class) {
            return java.util.Arrays.asList("callApplicationOnCreate", "callActivityOnCreate", "callActivityOnResume", "callActivityOnPause", "callActivityOnDestroy").contains(name)
                    && (name.equals("callActivityOnCreate") ? java.util.Arrays.equals(executable.getParameterTypes(), new Class<?>[]{android.app.Activity.class, android.os.Bundle.class})
                        : name.equals("callApplicationOnCreate") ? java.util.Arrays.equals(executable.getParameterTypes(), new Class<?>[]{Application.class})
                        : java.util.Arrays.equals(executable.getParameterTypes(), new Class<?>[]{android.app.Activity.class}));
        }
        return false;
    }

    private static void bindLifecycle(Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            public void onActivityCreated(android.app.Activity activity, android.os.Bundle state) { bindWindow(activity); event(activity, "onCreate", state); }
            public void onActivityStarted(android.app.Activity activity) { event(activity, "onStart"); }
            public void onActivityResumed(android.app.Activity activity) { currentActivity = new java.lang.ref.WeakReference<>(activity); bindWindow(activity); event(activity, "onResume"); }
            public void onActivityPaused(android.app.Activity activity) { event(activity, "onPause"); }
            public void onActivityStopped(android.app.Activity activity) { event(activity, "onStop"); }
            public void onActivityDestroyed(android.app.Activity activity) { event(activity, "onDestroy"); }
            public void onActivitySaveInstanceState(android.app.Activity activity, android.os.Bundle state) { }
        });
    }

    private static final ThreadLocal<Boolean> inWindowCallback = new ThreadLocal<>();

    private static void bindWindow(android.app.Activity activity) {
        bindWindow(activity.getWindow(), activity);
    }

    static void bindDialog(android.app.Dialog dialog) {
        bindWindow(dialog.getWindow(), dialog);
    }

    private static void bindWindow(android.view.Window window, Object owner) {
        android.view.Window.Callback previous = window == null ? null : window.getCallback();
        if (previous == null) return;
        if (java.lang.reflect.Proxy.isProxyClass(previous.getClass())
                && java.lang.reflect.Proxy.getInvocationHandler(previous) instanceof WindowCallback) return;
        window.setCallback((android.view.Window.Callback) java.lang.reflect.Proxy.newProxyInstance(
                android.view.Window.Callback.class.getClassLoader(),
                new Class<?>[]{android.view.Window.Callback.class}, new WindowCallback(owner, previous)));
    }

    private static final class WindowCallback implements java.lang.reflect.InvocationHandler {
        private final java.lang.ref.WeakReference<Object> owner;
        private final android.view.Window.Callback previous;

        WindowCallback(Object owner, android.view.Window.Callback previous) {
            this.owner = new java.lang.ref.WeakReference<>(owner);
            this.previous = previous;
        }

        public Object invoke(Object proxy, Method method, Object[] values) throws Throwable {
            StaticBridge.Terminal original = (target, arguments) -> {
                try {
                    return method.invoke(previous, arguments);
                } catch (java.lang.reflect.InvocationTargetException failure) {
                    throw failure.getCause();
                }
            };
            Object[] args = values == null ? new Object[0] : values;
            Object targetOwner = owner.get();
            if (targetOwner == null || Boolean.TRUE.equals(inWindowCallback.get())
                    || !(method.getName().equals("dispatchTouchEvent") || method.getName().equals("onWindowFocusChanged"))) {
                return original.call(previous, args);
            }
            Class<?> targetClass = targetOwner instanceof android.app.Dialog ? android.app.Dialog.class : android.app.Activity.class;
            Method target = targetClass.getDeclaredMethod(method.getName(), method.getParameterTypes());
            inWindowCallback.set(true);
            try {
                return StaticBridge.invoke(target, targetOwner, args, original);
            } finally {
                inWindowCallback.remove();
            }
        }
    }

    static void replayResumed() {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            java.lang.ref.WeakReference<android.app.Activity> owner = currentActivity;
            android.app.Activity activity = owner == null ? null : owner.get();
            if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) event(activity, "onResume");
        });
    }

    private static void event(android.app.Activity activity, String name, Object... args) {
        try {
            Class<?>[] types = name.equals("onCreate") ? new Class<?>[]{android.os.Bundle.class} : new Class<?>[0];
            Method callback = android.app.Activity.class.getDeclaredMethod(name, types);
            StaticBridge.invoke(callback, activity, args, (target, values) -> null);
            if (name.equals("onCreate") || name.equals("onResume") || name.equals("onPause") || name.equals("onDestroy")) {
                String instrumentName = "callActivity" + name.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + name.substring(1);
                Class<?>[] parameterTypes = name.equals("onCreate") ? new Class<?>[]{android.app.Activity.class, android.os.Bundle.class} : new Class<?>[]{android.app.Activity.class};
                Method instrumentation = android.app.Instrumentation.class.getDeclaredMethod(instrumentName, parameterTypes);
                Object[] values = name.equals("onCreate") ? new Object[]{activity, args[0]} : new Object[]{activity};
                StaticBridge.invoke(instrumentation, null, values, (target, current) -> null);
            }
        } catch (Throwable error) {
            StandaloneEntry.log("生命周期回调失败 | " + name + " | " + error);
        }
    }

    static final class ChildFirstDexLoader extends DexClassLoader {
        ChildFirstDexLoader(String dexPath, String optimizedDirectory, ClassLoader parent) {
            super(dexPath, optimizedDirectory, null, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (needsOwnFirst(name)) {
                synchronized (this) {
                    Class<?> c = findLoadedClass(name);
                    if (c == null) {
                        try {
                            c = findClass(name);
                        } catch (ClassNotFoundException ignored) {
                        }
                    }
                    if (c != null) {
                        if (resolve) resolveClass(c);
                        return c;
                    }
                }
            }
            return super.loadClass(name, resolve);
        }

        private static boolean needsOwnFirst(String name) {
            if (name.startsWith("xyz.kejiyu.hongguo.standalone.generated.")) return true;
            return !name.startsWith("java.") && !name.startsWith("javax.")
                    && !name.startsWith("android.") && !name.startsWith("dalvik.")
                    && !name.startsWith("io.github.libxposed.api.")
                    && !name.startsWith("xyz.kejiyu.hongguo.standalone.");
        }

    }

    private static final class ModuleLoaded implements XposedModuleInterface.ModuleLoadedParam {
        private final String process;

        ModuleLoaded(String process) {
            this.process = process;
        }

        @Override
        public boolean isSystemServer() {
            return false;
        }

        @Override
        public String getProcessName() {
            return process;
        }
    }

    private static class PackageLoaded implements XposedModuleInterface.PackageLoadedParam {
        private final String packageName;
        private final ApplicationInfo info;
        private final boolean first;
        private final ClassLoader loader;

        PackageLoaded(String packageName, ApplicationInfo info, boolean first, ClassLoader loader) {
            this.packageName = packageName;
            this.info = info;
            this.first = first;
            this.loader = loader;
        }

        @Override
        public String getPackageName() {
            return packageName;
        }

        @Override
        public ApplicationInfo getApplicationInfo() {
            return info;
        }

        @Override
        public boolean isFirstPackage() {
            return first;
        }

        @Override
        public ClassLoader getDefaultClassLoader() {
            return loader;
        }
    }

    private static final class PackageReady extends PackageLoaded
            implements XposedModuleInterface.PackageReadyParam {
        private final ClassLoader classLoader;
        private final AppComponentFactory factory;

        PackageReady(String packageName, ApplicationInfo info, boolean first, ClassLoader defaultLoader,
                     ClassLoader classLoader, AppComponentFactory factory) {
            super(packageName, info, first, defaultLoader);
            this.classLoader = classLoader;
            this.factory = factory;
        }

        @Override
        public ClassLoader getClassLoader() {
            return classLoader;
        }

        @Override
        public AppComponentFactory getAppComponentFactory() {
            return factory;
        }
    }
}
