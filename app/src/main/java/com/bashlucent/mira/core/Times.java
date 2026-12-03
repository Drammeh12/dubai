package com.bashlucent.mira.core;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Understands spoken times: "at 6 30 am", "in 20 minutes", "tomorrow", "tonight at 9". */
public final class Times {
    private Times() {}

    /** What was found in the sentence. */
    public static final class Found {
        public final long atMillis;
        public final int minutesOfDay;
        /** What is left of the sentence once the time words are taken out. */
        public final String rest;

        Found(long atMillis, int minutesOfDay, String rest) {
            this.atMillis = atMillis;
            this.minutesOfDay = minutesOfDay;
            this.rest = rest;
        }
    }

    private static final Map<String, Integer> NUM = new HashMap<>();

    static {
        String[] w = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve"};
        for (int i = 0; i < w.length; i++) NUM.put(w[i], i);
        NUM.put("a", 1);
        NUM.put("an", 1);
        NUM.put("noon", 12);
        NUM.put("midday", 12);
        NUM.put("midnight", 0);
        NUM.put("fifteen", 15);
        NUM.put("twenty", 20);
        NUM.put("thirty", 30);
        NUM.put("forty", 40);
        NUM.put("forty five", 45);
    }

    private static final String NUMBER = "(\\d{1,3}|a|an|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|fifteen|twenty|thirty|forty five|forty)";
    private static final String HOUR = "(\\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|noon|midday|midnight)";
    private static final String HALF = "(am|pm|a m|p m|in the morning|in the afternoon|in the evening|at night)";

    private static final Pattern IN = Pattern.compile(
            "\\b(?:in|after|for) (?:(half an hour|half hour)|" + NUMBER + " (seconds?|secs?|minutes?|mins?|hours?|hrs?))\\b");
    private static final Pattern AT = Pattern.compile(
            "\\b(?:at|by|for|around|by around|to) " + HOUR + "(?:[ :](\\d{2}))?(?: o'?clock)?(?: " + HALF + ")?\\b");
    private static final Pattern BARE = Pattern.compile("\\b(\\d{1,2})(?:[ :](\\d{2}))? " + HALF + "\\b");
    private static final Pattern DAY = Pattern.compile("\\b(tomorrow morning|tomorrow evening|tomorrow night|tomorrow|today|tonight|this morning|this afternoon|this evening)\\b");

    private static int num(String s) {
        Integer n = NUM.get(s);
        return n != null ? n : Integer.parseInt(s);
    }

    /** How long, in seconds, from words like "10 minutes", "an hour", "half an hour", "30 seconds". 0 if none. */
    public static long duration(String t) {
        Matcher h = Pattern.compile("\\bhalf an? hour\\b").matcher(t);
        if (h.find()) return 30 * 60;
        Matcher m = Pattern.compile("\\b" + NUMBER + " (seconds?|secs?|minutes?|mins?|hours?|hrs?)\\b").matcher(t);
        long total = 0;
        while (m.find()) {
            long n = num(m.group(1));
            String unit = m.group(2);
            total += unit.startsWith("s") ? n : unit.startsWith("m") ? n * 60 : n * 3600;
        }
        return total;
    }

    /**
     * Finds a moment in the sentence, after now. preferMorning: "at 6" means 6 AM (alarms);
     * otherwise "at 6" means the next 6 o'clock to come.
     */
    public static Found find(String t, long now, ZoneId zone, boolean preferMorning) {
        ZonedDateTime n = Instant.ofEpochMilli(now).atZone(zone);
        String rest = t;

        Matcher in = IN.matcher(t);
        if (in.find() && !t.startsWith("set a timer") && !t.contains(" timer")) {
            long secs = in.group(1) != null ? 30 * 60 : duration(in.group(0).replaceFirst("^(in|after|for) ", ""));
            if (secs > 0) {
                ZonedDateTime at = n.plusSeconds(secs);
                rest = cut(t, in);
                return new Found(at.toInstant().toEpochMilli(), at.getHour() * 60 + at.getMinute(), rest);
            }
        }

        String day = null;
        Matcher d = DAY.matcher(rest);
        if (d.find()) {
            day = d.group(1);
            rest = cut(rest, d);
        }

        Integer hour = null;
        int minute = 0;
        String half = null;
        Matcher a = AT.matcher(rest);
        if (a.find()) {
            hour = num(a.group(1));
            if (a.group(2) != null) minute = Integer.parseInt(a.group(2));
            half = a.group(3);
            rest = cut(rest, a);
        } else {
            Matcher b = BARE.matcher(rest);
            if (b.find()) {
                hour = Integer.parseInt(b.group(1));
                if (b.group(2) != null) minute = Integer.parseInt(b.group(2));
                half = b.group(3);
                rest = cut(rest, b);
            }
        }
        if (hour == null && day == null) return null;
        if (hour != null && (hour > 23 || minute > 59)) return null;

        boolean tomorrow = day != null && day.startsWith("tomorrow");
        boolean evening = (half != null && (half.startsWith("p") || half.contains("evening") || half.contains("night")
                || half.contains("afternoon"))) || (day != null && (day.contains("evening") || day.contains("night")
                || day.contains("afternoon") || day.equals("tonight")));
        boolean morning = (half != null && (half.startsWith("a") || half.contains("morning")))
                || (day != null && day.contains("morning"));

        LocalDate date = tomorrow ? n.toLocalDate().plusDays(1) : n.toLocalDate();
        LocalTime time;
        if (hour == null) {
            int h = day.contains("morning") || day.equals("tomorrow") ? 9 : day.contains("afternoon") ? 15 : 20;
            time = LocalTime.of(h, 0);
        } else {
            int h = hour;
            if (evening && h < 12) h += 12;
            if (morning && h == 12) h = 0;
            time = LocalTime.of(h, minute);
            if (!evening && !morning && hour < 12 && hour > 0) {
                LocalTime pm = LocalTime.of(hour + 12, minute);
                if (preferMorning) {
                    time = LocalTime.of(hour, minute);
                } else if (!tomorrow) {
                    // the next of 6:00 and 18:00 still to come today
                    ZonedDateTime am = ZonedDateTime.of(date, LocalTime.of(hour, minute), zone);
                    time = am.isAfter(n) ? LocalTime.of(hour, minute) : pm;
                } else if (hour < 7) {
                    time = pm; // "tomorrow at 3" means 3 PM
                }
            }
        }
        ZonedDateTime at = ZonedDateTime.of(date, time, zone);
        if (!at.isAfter(n)) at = at.plusDays(1);
        return new Found(at.toInstant().toEpochMilli(), time.getHour() * 60 + time.getMinute(), rest);
    }

    private static String cut(String t, Matcher m) {
        return (t.substring(0, m.start()) + " " + t.substring(m.end())).replaceAll("\\s+", " ").trim();
    }

    /** 390 becomes "6:30 AM". */
    public static String clock(int minutesOfDay) {
        int h = minutesOfDay / 60;
        int m = minutesOfDay % 60;
        String half = h < 12 ? "AM" : "PM";
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return h12 + ":" + (m < 10 ? "0" : "") + m + " " + half;
    }

    /** "10 minutes", "1 hour and 30 minutes", "45 seconds". */
    public static String duration(long seconds) {
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        StringBuilder b = new StringBuilder();
        if (h > 0) b.append(h).append(h == 1 ? " hour" : " hours");
        if (m > 0) b.append(b.length() > 0 ? " and " : "").append(m).append(m == 1 ? " minute" : " minutes");
        if (s > 0 && h == 0) b.append(b.length() > 0 ? " and " : "").append(s).append(s == 1 ? " second" : " seconds");
        return b.toString();
    }

    /** "in 20 minutes", "at 5:00 PM", "tomorrow at 9:00 AM", "on Friday at 8:00 AM". */
    public static String when(long atMillis, long now, ZoneId zone) {
        ZonedDateTime at = Instant.ofEpochMilli(atMillis).atZone(zone);
        ZonedDateTime n = Instant.ofEpochMilli(now).atZone(zone);
        long mins = Duration.between(n, at).toMinutes();
        if (mins >= 0 && mins < 60) {
            long secs = Duration.between(n, at).getSeconds();
            return "in " + duration(Math.max(1, mins >= 1 ? mins * 60 : secs));
        }
        String clock = clock(at.getHour() * 60 + at.getMinute());
        long days = at.toLocalDate().toEpochDay() - n.toLocalDate().toEpochDay();
        if (days == 0) return "at " + clock;
        if (days == 1) return "tomorrow at " + clock;
        String dow = at.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH);
        return "on " + dow + " at " + clock;
    }
}
