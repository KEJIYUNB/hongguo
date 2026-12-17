package xyz.kejiyu.hongguo.standalone;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.ParcelFileDescriptor;
import io.github.libxposed.api.XposedInterface;
import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

final class StandaloneFramework implements XposedInterface {
    private final Context context;
    private final ApplicationInfo moduleInfo;
    private final Set<String> supported = new HashSet<>();

    StandaloneFramework(Context context, ApplicationInfo moduleInfo) throws Exception {
        this.context = context;
        this.moduleInfo = moduleInfo;
        try (BufferedReader input = new BufferedReader(new InputStreamReader(context.getAssets().open("k_standalone/hooks.txt"), "UTF-8"))) {
            String line;
            while ((line = input.readLine()) != null) supported.add(line);
        }
        StaticBridge.initialize(context.getClassLoader(), StandaloneEntry::log);
    }

    public String getFrameworkName() { return "KejiyuStandaloneStatic"; }
    public String getFrameworkVersion() { return "1.0.0"; }
    public long getFrameworkVersionCode() { return 1L; }
    public long getFrameworkProperties() { return 0L; }

    public HookBuilder hook(Executable executable) {
        String key = StaticBridge.key(executable);
        if (!supported.contains(key) && !ModuleHost.lifecycleSupported(executable)) {
            throw new UnsupportedOperationException("未改写的方法: " + key);
        }
        return new Builder(executable);
    }

    public HookBuilder hookClassInitializer(Class<?> type) {
        throw new UnsupportedOperationException("静态初始化拦截未实现: " + type.getName());
    }

    public boolean deoptimize(Executable executable) { return false; }
    public Invoker<?, Method> getInvoker(Method method) { throw new UnsupportedOperationException("getInvoker"); }
    public <T> CtorInvoker<T> getInvoker(Constructor<T> constructor) { throw new UnsupportedOperationException("getInvoker"); }
    public void log(int level, String tag, String message) { StandaloneEntry.log("module | " + tag + " | " + message); }
    public void log(int level, String tag, String message, Throwable error) { log(level, tag, message + " | " + error); }
    public ApplicationInfo getModuleApplicationInfo() { return moduleInfo; }
    public SharedPreferences getRemotePreferences(String name) { return context.getSharedPreferences(name, Context.MODE_PRIVATE); }
    public String[] listRemoteFiles() { return new String[0]; }
    public ParcelFileDescriptor openRemoteFile(String name) throws FileNotFoundException { throw new FileNotFoundException(name); }

    private final class Builder implements HookBuilder {
        private final Executable executable;
        private int priority = PRIORITY_DEFAULT;
        private ExceptionMode mode = ExceptionMode.PROTECTIVE;
        private String id;

        Builder(Executable executable) { this.executable = executable; }
        public HookBuilder setPriority(int value) { priority = value; return this; }
        public HookBuilder setExceptionMode(ExceptionMode value) { mode = value; return this; }
        public HookBuilder setId(String value) { id = value; return this; }
        public HookHandle intercept(Hooker callback) {
            HookHandle handle = StaticBridge.register(executable, id, priority, mode, callback);
            StandaloneEntry.log("hook 已接通 | id=" + id + " | " + StaticBridge.key(executable));
            if ("or".equals(id) && executable.getDeclaringClass() == android.app.Activity.class) ModuleHost.replayResumed();
            return handle;
        }
    }
}
