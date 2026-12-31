package app.bloom.walls;

import android.content.Context;
import android.content.SharedPreferences;

/** Every user setting, in one place. */
final class P {
    static SharedPreferences sp;

    static void init(Context c) { sp = c.getSharedPreferences("bloom", Context.MODE_PRIVATE); }

    static final String ON = "on", BRIGHT = "bright", AUTODIM = "autodim", TIMER = "timer", CHARGE_ONLY = "chargeOnly", NIGHT = "night",
            NIGHT_FROM = "nightFrom", NIGHT_TO = "nightTo", MIN_BATT = "minBatt", POCKET = "pocket", POWER = "power", OEM_DONE = "oemDone",
            BLOCKED = "blocked", SLOW_LOCK = "slowLock", SEEN = "seen", ROUTE = "route", FAILS = "fails", FAILED_AT = "failedAt", DARK = "dark",
            NOTES = "notes", LOOK = "look", MINE = "mine", INTRO = "intro", INTRO_PHOTO = "introPhoto",
            MOTION = "motion", SPATIAL = "spatial", WELCOMED = "welcomed", THEME = "theme",
            UPDATES = "updates", UPDATE = "update", UPDATE_TOLD = "updateTold", UPDATE_LATER = "updateLater", UPDATE_GO = "updateGo",
            FAVS = "favs", AUTO = "auto", AUTO_FROM = "autoFrom", AUTO_AT = "autoAt", AUTO_BAG = "autoBag", ICON = "icon";

    static boolean b(String k, boolean d) { return sp.getBoolean(k, d); }
    static int i(String k, int d) { return sp.getInt(k, d); }
    static String s(String k, String d) { return sp.getString(k, d); }
    static void set(String k, boolean v) { sp.edit().putBoolean(k, v).apply(); }
    static void set(String k, int v) { sp.edit().putInt(k, v).apply(); }
    static void set(String k, String v) { sp.edit().putString(k, v).apply(); }

    /** Off by default where budget phones often have a guessed, not real, proximity sensor. */
    static boolean pocket() { return b(POCKET, !Setup.guessesProximity()); }

    /** Whether the scenes move in depth as the phone is tilted. */
    static boolean spatial() { return b(SPATIAL, true); }

    static boolean on() { return b(ON, false); }
    static int bright() { return i(BRIGHT, 14); }

    /** The design now in use on the wallpaper, the lock screen and always-on. */
    static Look look() { String s = s(LOOK, ""); return s.isEmpty() ? Catalog.first() : Look.from(s); }

    /** True while the quiet hours the user picked are running. Handles ranges that cross midnight. */
    static boolean inNight(int minuteOfDay) {
        if (!b(NIGHT, false)) return false;
        return inRange(minuteOfDay, i(NIGHT_FROM, 23 * 60 + 30), i(NIGHT_TO, 6 * 60));
    }

    static boolean inRange(int m, int from, int to) {
        if (from == to) return false;
        return from < to ? m >= from && m < to : m >= from || m < to;
    }
}
