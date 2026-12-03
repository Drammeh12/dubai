package com.bashlucent.mira.core;

import java.util.List;

/** Looks people up by name. On the phone this reads Android contacts; in tests it is a fixed list. */
public interface ContactBook {
    /** People whose name contains the given text, ignoring case. Empty when nobody matches. */
    List<Contact> find(String name);
}
