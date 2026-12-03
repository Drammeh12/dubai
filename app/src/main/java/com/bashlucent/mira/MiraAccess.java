package com.bashlucent.mira;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

/**
 * Auto-send for WhatsApp. It does nothing unless MiraService asked it to send one exact message,
 * after the owner said yes and confirmed with fingerprint. Then, for a few seconds, it checks the
 * WhatsApp chat box holds exactly that message and presses Send. It never reads chats otherwise.
 */
public final class MiraAccess extends AccessibilityService {
    interface Done {
        void sent();
    }

    private static volatile MiraAccess live;
    private static String wantPkg;
    private static String wantText;
    private static Done done;
    private static long until;

    /** True when the owner has switched on "Mira auto-send" in Android's Accessibility settings. */
    static boolean on() {
        return live != null;
    }

    static synchronized void expect(String pkg, String text, Done d) {
        wantPkg = pkg;
        wantText = text.trim();
        done = d;
        until = System.currentTimeMillis() + 12_000;
    }

    static synchronized void cancel() {
        wantPkg = null;
        wantText = null;
        done = null;
    }

    /** Phone control by voice: back, home, screenshot, lock, notifications, recent apps. Null when done. */
    static String global(String what) {
        MiraAccess a = live;
        if (a == null) return "Turn on Mira phone control in App Access first, then ask me again.";
        int action;
        switch (what) {
            case "back": action = GLOBAL_ACTION_BACK; break;
            case "home": action = GLOBAL_ACTION_HOME; break;
            case "screenshot": action = GLOBAL_ACTION_TAKE_SCREENSHOT; break;
            case "lock": action = GLOBAL_ACTION_LOCK_SCREEN; break;
            case "notifications": action = GLOBAL_ACTION_NOTIFICATIONS; break;
            default: action = GLOBAL_ACTION_RECENTS;
        }
        return a.performGlobalAction(action) ? null : "Android didn't let me do that.";
    }

    @Override
    protected void onServiceConnected() {
        live = this;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        live = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        live = null;
        super.onDestroy();
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        Done d;
        synchronized (MiraAccess.class) {
            if (done == null || wantPkg == null || System.currentTimeMillis() > until) return;
            CharSequence pkg = e.getPackageName();
            if (pkg == null || !wantPkg.contentEquals(pkg)) return;
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null || !boxHoldsMessage(root)) return;
            AccessibilityNodeInfo send = sendButton(root);
            if (send == null || !send.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
            d = done;
            wantPkg = null;
            wantText = null;
            done = null;
        }
        d.sent();
    }

    /** Only press Send when the chat box holds exactly the message the owner approved. */
    private boolean boxHoldsMessage(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> boxes = root.findAccessibilityNodeInfosByViewId(wantPkg + ":id/entry");
        for (AccessibilityNodeInfo n : boxes) {
            CharSequence t = n.getText();
            if (t != null && t.toString().trim().equals(wantText)) return true;
        }
        return boxes.isEmpty() && anyFieldHolds(root, 0);
    }

    private boolean anyFieldHolds(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 25) return false;
        if (n.isEditable() && n.getText() != null && n.getText().toString().trim().equals(wantText)) return true;
        for (int i = 0; i < n.getChildCount(); i++) {
            if (anyFieldHolds(n.getChild(i), depth + 1)) return true;
        }
        return false;
    }

    private AccessibilityNodeInfo sendButton(AccessibilityNodeInfo root) {
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId(wantPkg + ":id/send")) {
            if (n.isEnabled()) return n.isClickable() ? n : clickableParent(n);
        }
        return byDescription(root, 0);
    }

    private AccessibilityNodeInfo byDescription(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 25) return null;
        CharSequence d = n.getContentDescription();
        if (d != null && d.toString().equalsIgnoreCase("Send") && n.isEnabled()) {
            return n.isClickable() ? n : clickableParent(n);
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = byDescription(n.getChild(i), depth + 1);
            if (f != null) return f;
        }
        return null;
    }

    private static AccessibilityNodeInfo clickableParent(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo p = n.getParent();
        for (int i = 0; p != null && i < 3; i++) {
            if (p.isClickable()) return p;
            p = p.getParent();
        }
        return null;
    }
}
