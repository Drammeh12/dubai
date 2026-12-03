package com.bashlucent.mira;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * An invisible screen that opens for a split second when the phone rings. Android only lets an app
 * start using the microphone while one of its screens is showing, so this starts Mira and closes.
 */
public final class ListenActivity extends Activity {
    static final String EXTRA_INCOMING = "incoming";
    static final String EXTRA_STANDBY = "standby";

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        Store store = new Store(this);
        if (!store.ownerVerified() || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        Intent s = new Intent(this, MiraService.class);
        if (getIntent().getBooleanExtra(EXTRA_STANDBY, false)) {
            s.setAction(MiraService.STANDBY);
            try {
                startForegroundService(s);
            } catch (RuntimeException ignored) {
                // Android refused
            }
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        String number = getIntent().getStringExtra(EXTRA_INCOMING);
        if (number != null) s.setAction(MiraService.INCOMING).putExtra(MiraService.EXTRA_NUMBER, number);
        else s.setAction(MiraService.START);
        try {
            startForegroundService(s);
        } catch (RuntimeException ignored) {
            // Android refused; the phone keeps ringing as normal
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
