package xyz.kejiyu.hongguo.standalone;

import android.content.Context;

public class HostApp extends com.dragon.read.base.mute.MuteApplicationStub {

    @Override
    public void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        try {
            StandaloneEntry.onAttach(base);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            StandaloneEntry.onCreate(this);
        } catch (Throwable ignored) {
        }
    }
}
