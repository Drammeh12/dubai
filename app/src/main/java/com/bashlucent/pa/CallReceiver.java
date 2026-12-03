package com.bashlucent.pa;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.telephony.TelephonyManager;

/** Hears when the phone starts or stops ringing, and wakes P.A. up to help with the call. */
public final class CallReceiver extends BroadcastReceiver {
    private static String handled;

    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context ctx, Intent intent) {
        if (!TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(intent.getAction())) return;
        Store store = new Store(ctx);
        if (!store.callHelp() || !store.ownerVerified() || !Overlay.allowed(ctx)) return;
        String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
        String number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);

        if (TelephonyManager.EXTRA_STATE_RINGING.equals(state)) {
            boolean canSeeNumber = ctx.checkSelfPermission(Manifest.permission.READ_CALL_LOG)
                    == PackageManager.PERMISSION_GRANTED;
            // Android sends this twice; only the copy with the number counts when we can read numbers.
            if (number == null && canSeeNumber) return;
            String key = number == null ? "" : number;
            if (key.equals(handled)) return;
            handled = key;
            Overlay.get(ctx).show(); // a visible P.A. window lets Android open P.A. from the background
            Intent open = new Intent(ctx, ListenActivity.class)
                    .putExtra(ListenActivity.EXTRA_INCOMING, key)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            try {
                ctx.startActivity(open);
            } catch (RuntimeException e) {
                Overlay.get(ctx).hide();
            }
        } else {
            handled = null;
            try {
                ctx.startService(new Intent(ctx, PAService.class).setAction(PAService.CALL_OVER));
            } catch (RuntimeException ignored) {
                // P.A. wasn't running: nothing to tidy up
            }
        }
    }
}
