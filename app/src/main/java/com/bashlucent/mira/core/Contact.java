package com.bashlucent.mira.core;

/** One person from the phone's contacts. */
public final class Contact {
    public final String name;
    public final String number;

    public Contact(String name, String number) {
        this.name = name;
        this.number = number;
    }

    /** The number in the form WhatsApp links need: digits only, with the country code (Nigeria by default). */
    public String whatsappNumber() {
        return Phone.forWhatsApp(number);
    }

    @Override
    public String toString() {
        return name;
    }
}
