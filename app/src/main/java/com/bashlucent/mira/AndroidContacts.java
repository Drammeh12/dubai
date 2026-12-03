package com.bashlucent.mira;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import com.bashlucent.mira.core.Contact;
import com.bashlucent.mira.core.ContactBook;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Reads the phone's contacts. Only names and numbers, only when Mira is asked to find someone. */
final class AndroidContacts implements ContactBook {
    private final Context ctx;

    AndroidContacts(Context ctx) {
        this.ctx = ctx;
    }

    /** The saved contact for a phone number, or null if the number isn't saved. */
    Contact byNumber(String number) {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null;
        Uri uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
        String[] cols = {ContactsContract.PhoneLookup.DISPLAY_NAME};
        try (Cursor c = ctx.getContentResolver().query(uri, cols, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return new Contact(c.getString(0), number);
        }
        return null;
    }

    /** The contact whose saved name is exactly this (as shown on a message), or null. */
    Contact exact(String name) {
        for (Contact c : find(name)) if (c.name.equalsIgnoreCase(name)) return c;
        return null;
    }

    @Override
    public List<Contact> find(String name) {
        List<Contact> out = new ArrayList<>();
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return out;
        String[] cols = {
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        };
        String where = ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?";
        String[] args = {"%" + name + "%"};
        Set<String> seen = new HashSet<>();
        try (Cursor c = ctx.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, cols, where, args,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC")) {
            while (c != null && c.moveToNext() && out.size() < 10) {
                String n = c.getString(0);
                String num = c.getString(1);
                if (n == null || num == null || num.trim().isEmpty()) continue;
                if (seen.add(n.toLowerCase(Locale.ROOT))) out.add(new Contact(n, num));
            }
        }
        return out;
    }
}
