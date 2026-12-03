package com.bashlucent.mira;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;

/**
 * Owner check with Android's own fingerprint, face or screen lock (BiometricPrompt).
 * Mira never sees the fingerprint or the phone PIN: Android only tells it yes or no.
 */
public final class AuthActivity extends Activity {
    static final String EXTRA_PURPOSE = "purpose";
    /** First-time setup: proves the owner is the person who controls this phone's lock. */
    static final String PURPOSE_REGISTER = "register";
    /** A risky task (call, message) is waiting in MiraService. */
    static final String PURPOSE_TASK = "task";

    private boolean done;
    private CancellationSignal cancel;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (!km.isDeviceSecure()) {
            finishWith(false); // no screen lock: nothing can prove who you are
            return;
        }
        boolean register = PURPOSE_REGISTER.equals(getIntent().getStringExtra(EXTRA_PURPOSE));
        BiometricPrompt.Builder b = new BiometricPrompt.Builder(this)
                .setTitle(register ? "Set up Mira" : "Confirm it's you")
                .setSubtitle(register ? "Prove you are this phone's owner" : "Mira needs your OK for this task");
        if (Build.VERSION.SDK_INT >= 30) {
            b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG
                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        } else {
            b.setDeviceCredentialAllowed(true);
        }
        cancel = new CancellationSignal();
        b.build().authenticate(cancel, getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                finishWith(true);
            }

            @Override
            public void onAuthenticationError(int errorCode, CharSequence errString) {
                finishWith(false); // cancelled, too many tries, or no lock set
            }

            @Override
            public void onAuthenticationFailed() {
                // a finger that isn't the owner's: the prompt stays open for another try
            }
        });
    }

    private void finishWith(boolean ok) {
        if (done) return;
        done = true;
        String purpose = getIntent().getStringExtra(EXTRA_PURPOSE);
        if (PURPOSE_REGISTER.equals(purpose)) {
            if (ok) {
                new Store(this).setOwnerVerified();
                Mira.session.verified(System.currentTimeMillis());
            }
            setResult(ok ? RESULT_OK : RESULT_CANCELED);
        } else {
            startService(new Intent(this, MiraService.class).setAction(MiraService.AUTH_RESULT).putExtra(MiraService.EXTRA_OK, ok));
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
