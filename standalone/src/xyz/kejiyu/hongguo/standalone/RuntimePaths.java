package xyz.kejiyu.hongguo.standalone;

import android.content.pm.ApplicationInfo;

public final class RuntimePaths {
    private static volatile String installedSource;
    private static volatile String scanSource;

    private RuntimePaths() {
    }

    public static void initialize(String installed, String scan) {
        installedSource = installed;
        scanSource = scan;
    }

    public static String sourceDir(ApplicationInfo info) {
        String path = info.sourceDir;
        return path != null && path.equals(installedSource) && scanSource != null ? scanSource : path;
    }
}
