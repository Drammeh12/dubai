package com.bashlucent.pa;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * An invisible screen that opens for a split second when the phone rings. Android only lets an app
 * start using the microphone while one of its screens is showing, so this starts P.A. and closes.
 */
public final class ListenActivity extends Activity {
    static final String EXTRA_INCOMING = "incoming";

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        Intent s = new Intent(this, PAService.class);
        String number = getIntent().getStringExtra(EXTRA_INCOMING);
        if (number != null) s.setAction(PAService.INCOMING).putExtra(PAService.EXTRA_NUMBER, number);
        else s.setAction(PAService.START);
        try {
            startForegroundService(s);
        } catch (RuntimeException ignored) {
            // Android refused; the phone keeps ringing as normal
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
