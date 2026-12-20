package xyz.kejiyu.hongguo.standalone;

import android.content.Context;
import android.os.Process;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class StandaloneEntry {

    private static volatile boolean sAttached;
    private static volatile boolean sCreated;
    private static volatile File sLogFile;

    private StandaloneEntry() {
    }

    static void onAttach(Context base) {
        if (sAttached) return;
        sAttached = true;
        try {
            initLog(base);
            SignatureForge.prepare(base);
            log("attach | pid=" + Process.myPid() + " | pkg=" + base.getPackageName());
            log("attach | context=" + base.getClass().getName());
            ClassLoader cl = base.getClassLoader();
            log("attach | contextClassLoader=" + (cl == null ? "null" : cl.getClass().getName()));
            log("attach | entryClassLoader=" + StandaloneEntry.class.getClassLoader().getClass().getName());
        } catch (Throwable t) {
            log("attach | error " + t);
        }
    }

    static void onCreate(Context app) {
        if (sCreated) return;
        sCreated = true;
        try {
            log("create | pid=" + Process.myPid() + " | app=" + app.getClass().getName());
            log("create | superclass=" + app.getClass().getSuperclass().getName());
            log("create | process=" + processName(app));
            ClassLoader loader = app.getClassLoader();
            String[] probes = new String[]{
                    "com.dragon.read.component.shortvideo.impl.feedtab.VideoFeedTabFragmentImpl",
                    "com.dragon.read.feed.bookmall.subtab.model.VideoTabSingleLiveModel",
                    "com.ss.ttvideoengine.TTVideoEngine",
            };
            for (String probe : probes) {
                boolean ok;
                try {
                    Class.forName(probe, false, loader);
                    ok = true;
                } catch (Throwable e) {
                    ok = false;
                }
                log("create | probe " + probe + " = " + ok);
            }
            log("create | 宿主类加载完成");
            ModuleHost.launch((android.app.Application) app);
        } catch (Throwable t) {
            log("create | error " + t);
        }
    }

    private static String processName(Context app) {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method cur = at.getDeclaredMethod("currentProcessName");
            cur.setAccessible(true);
            Object name = cur.invoke(null);
            if (name != null) return String.valueOf(name);
        } catch (Throwable ignored) {
        }
        try {
            Method m = Context.class.getMethod("getProcessName");
            Object name = m.invoke(app);
            if (name != null) return String.valueOf(name);
        } catch (Throwable ignored) {
        }
        return app.getPackageName();
    }

    private static void initLog(Context base) {
        File dir = null;
        try {
            File[] dirs = base.getExternalMediaDirs();
            if (dirs != null && dirs.length > 0) dir = dirs[0];
        } catch (Throwable ignored) {
        }
        if (dir == null) dir = new File(base.getFilesDir(), "standalone");
        if (!dir.exists()) dir.mkdirs();
        sLogFile = new File(dir, "standalone.log");
    }

    static synchronized void log(String message) {
        try {
            if (sLogFile == null) return;
            String line = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date())
                    + " " + message + "\n";
            FileOutputStream fos = new FileOutputStream(sLogFile, true);
            try {
                OutputStreamWriter w = new OutputStreamWriter(fos, "UTF-8");
                w.write(line);
                w.flush();
            } finally {
                fos.close();
            }
        } catch (Throwable ignored) {
        }
    }
}
