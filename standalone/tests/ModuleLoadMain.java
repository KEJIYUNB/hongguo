package xyz.kejiyu.hongguo.standalone;

import io.github.libxposed.api.XposedModule;
import java.io.File;

public final class ModuleLoadMain {
    public static void main(String[] args) throws Exception {
        File dex = new File(args[0]);
        if (!dex.setReadOnly()) throw new AssertionError("module DEX readonly");
        ClassLoader loader = new ModuleHost.ChildFirstDexLoader(dex.getAbsolutePath(), args[1], ModuleLoadMain.class.getClassLoader());
        Class<?> type = Class.forName("xyz.kejiyu.hongguo.MainHook", true, loader);
        Object entry = type.getDeclaredConstructor().newInstance();
        if (!(entry instanceof XposedModule)) throw new AssertionError("API ClassLoader mismatch");
        System.out.println("PASS module MainHook loaded with isolated dependencies and matching API identity");
    }
}
