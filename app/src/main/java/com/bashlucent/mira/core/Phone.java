package com.bashlucent.mira.core;

/** Phone number helpers. */
public final class Phone {
    private Phone() {}

    /**
     * Digits only, with a country code, as WhatsApp's click-to-chat links need.
     * A local Nigerian number (11 digits starting with 0) gets 234 in front.
     */
    public static String forWhatsApp(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        boolean plus = s.startsWith("+");
        String digits = s.replaceAll("[^0-9]", "");
        if (plus) return digits;
        if (digits.startsWith("00")) return digits.substring(2);
        if (digits.length() == 11 && digits.startsWith("0")) return "234" + digits.substring(1);
        return digits;
    }
}
