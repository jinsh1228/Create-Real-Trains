package net.createrealtrain.integration;

import java.util.function.BiConsumer;

/** Reviewed male English station clock. Pauses are in milliseconds between the file boundaries. */
final class AtosClock {
    private AtosClock() {}

    // The hour includes the article, minutes 01–09 include "oh". Do not split compound minutes.
    private static final int[] AFTER_TRACK = {115,104,125,125,95,35,125,20,110,80,22,65,
        32,110,80,110,110,122,90,92,125,70,126,90};
    private static final int[] BEFORE_HOUR = {0,141,141,141,141,141,131,146,146,126,141,141,141};
    private static final int[] HOUR_TAIL = {0,56,18,23,23,18,23,28,28,36,63,73,23};
    // Subtract the quiet tail of the preceding hour, not the entire final consonant.
    private static final int[] BEFORE_MINUTE = {
          0,150,150,150,150,140,145,140,150,160,
        175,173,158,135,160,160,195,195,195,190,
        165,155,165,165,160,165,160,160,165,160,
        175,195,160,190,205,185,190,165,175,180,
        200,165,200,200,200,200,185,185,155,200,
        200,165,160,155,160,200,175,185,155,165};
    private static final int[] BEFORE_AM = {
          0,117,109,114,124,124,144,134,122,152,
        137,87,144,104,137,137,137,137,164,154,
        124,134,134,124,144,114,139,99,134,119,
        131,121,136,116,141,111,136,111,141,126,
        127,147,137,142,142,127,147,107,142,57,
        127,142,137,107,132,97,142,107,142,107};

    private static String digits(int n) { return n < 10 ? "0" + n : Integer.toString(n); }

    static void play(int track, int hour, int minute, BiConsumer<Integer, String> english) {
        if (track < 0 || track > AtosScript.LAST_TRACK || hour < 0 || hour > 23 || minute < 0 || minute > 59)
            throw new IllegalArgumentException("ATOSの時刻または番線が範囲外です");
        int h = hour % 12 == 0 ? 12 : hour % 12;
        boolean pm = hour >= 12;
        english.accept(740, "departure_from");
        english.accept(96, "number_" + track);
        english.accept(AFTER_TRACK[track], "will_be");
        english.accept(BEFORE_HOUR[h], "clock_h" + digits(h));
        int gap;
        if (minute == 0) {
            gap = (pm ? 200 : 207) - HOUR_TAIL[h];
        } else {
            english.accept(BEFORE_MINUTE[minute] - HOUR_TAIL[h], "clock_m" + digits(minute));
            gap = BEFORE_AM[minute];
            // Plosive onset of P.M. and the measured shorter release in these three takes.
            if (pm) gap -= minute == 5 || minute == 9 || minute == 33 ? 20 : 10;
        }
        english.accept(gap, pm ? "clock_pm" : "clock_am");
    }
}
