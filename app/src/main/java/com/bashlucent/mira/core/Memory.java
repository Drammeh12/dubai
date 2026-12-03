package com.bashlucent.mira.core;

import java.util.List;
import java.util.Map;

/**
 * Personal Memory Engine: what the owner asked Mira to remember.
 * People ("my wife is Aisha Musa") and notes ("my car is at level 2"). Never passwords or PINs.
 */
public interface Memory {
    /** The contact the owner calls "wife", "boss", "mum"... or null. */
    Contact person(String role);

    void rememberPerson(String role, Contact c);

    boolean forgetPerson(String role);

    /** role to contact name, for "what do you remember". */
    Map<String, String> people();

    List<String> notes();

    void addNote(String note);

    /** Removes notes containing these words. True if any were removed. */
    boolean forgetNote(String words);
}
