package dev.ember3d.demo.platformer.scene;

import java.util.Locale;

/** Writes times for the player. */
final class TimeText {

    private TimeText() {
    }

    /** Minutes and seconds with one decimal, for example {@code 3:07.4}. */
    static String of(float seconds) {
        int tenths = Math.round(seconds * 10f);
        return String.format(Locale.ROOT, "%d:%02d.%d", tenths / 600, tenths / 10 % 60, tenths % 10);
    }
}
