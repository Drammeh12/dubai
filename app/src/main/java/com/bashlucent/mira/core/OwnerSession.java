package com.bashlucent.mira.core;

/**
 * After the owner verifies (fingerprint, face or phone lock), risky tasks run without asking again
 * for a short time. Locking the screen ends the session at once.
 */
public final class OwnerSession {
    public static final long WINDOW_MS = 5 * 60_000L;

    private long verifiedAt = 0;

    public synchronized void verified(long now) { verifiedAt = now; }

    public synchronized void end() { verifiedAt = 0; }

    public synchronized boolean valid(long now) {
        return verifiedAt > 0 && now >= verifiedAt && now - verifiedAt < WINDOW_MS;
    }
}
