package com.bashlucent.mira.core;

/** Permission & Security Engine: how risky an action is, and whether it needs the user's "yes" first. */
public final class Security {
    public enum Risk { LOW, MEDIUM, HIGH }

    private Security() {}

    public static Risk riskOf(Action a) {
        switch (a.type) {
            case WHATSAPP_MESSAGE:
            case SMS_MESSAGE:
            case REPLY:
                return Risk.HIGH;   // goes to another person: always ask first
            case CALL:
            case OPEN_APP:
                return Risk.MEDIUM; // do it, and say what is happening
            default:
                return Risk.LOW;    // torch, camera, search: just do it
        }
    }

    /** High-risk actions wait for a spoken "yes" before anything happens. */
    public static boolean needsYes(Action a) {
        return riskOf(a) == Risk.HIGH;
    }

    /**
     * Actions that reach another person need the owner's fingerprint, face or phone lock
     * (or a recent check, see OwnerSession). Voice alone never authorises them.
     */
    public static boolean needsOwner(Action a) {
        switch (a.type) {
            case CALL:
            case CALL_BACK:
            case MISSED_CALLS:
            case WHATSAPP_MESSAGE:
            case SMS_MESSAGE:
            case READ_MESSAGES:
            case REPLY:
                return true;
            default:
                return false;
        }
    }

    /** The App Access level this action needs, or null when no app is involved (torch, camera, search). */
    public static Apps.Access accessNeeded(Action a) {
        switch (a.type) {
            case OPEN_APP: return Apps.Access.OPEN;
            case CALL:
            case END_CALL:
            case ANSWER_CALL:
            case BUSY_REPLY:
            case CALL_BACK:
            case MISSED_CALLS:
            case READ_MESSAGES:
            case REPLY:
            case SMS_MESSAGE:
            case WHATSAPP_MESSAGE: return Apps.Access.FULL;
            default: return null;
        }
    }

    public static boolean allowed(Apps apps, Action a) {
        Apps.Access need = accessNeeded(a);
        if (need == null) return true;
        return apps.access(a.app).ordinal() >= need.ordinal();
    }
}
