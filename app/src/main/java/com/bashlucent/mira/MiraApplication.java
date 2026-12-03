package com.bashlucent.mira;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;

/** Ends the owner check the moment the screen turns off, so a locked phone never carries an open session. */
public final class MiraApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Mira.testBuild = (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        BroadcastReceiver screenOff = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                Mira.session.end();
            }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenOff, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(screenOff, f);
        }
    }
}
