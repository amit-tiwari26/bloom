package app.bloom.walls;

import android.content.Context;
import android.os.PowerManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Changes the wallpaper by itself. It does so while the screen is dark, so the new one is simply there. */
final class Shuffle {
    static final int OFF = 0, UNLOCK = 1, HOUR = 2;
    /** Unlocked since the last change. Lighting the screen only to read the time does not use a wallpaper up. */
    private static boolean opened = true;
    private static long closed = -9999;

    static boolean on() { return P.i(P.AUTO, OFF) > OFF; }

    static void set(Context c, int mode) {
        P.set(P.AUTO, mode);
        P.set(P.AUTO_AT, minute());
        opened = true;
        Keeper.sync(c);
    }

    static void opened() { opened = true; }

    /** The screen has just gone off. Asked by the wallpaper and by always-on, whichever hears of it first. */
    static void dark(Context c) {
        if (P.i(P.AUTO, OFF) != UNLOCK) { due(c); return; }
        AodActivity v = AodActivity.current;
        long now = android.os.SystemClock.elapsedRealtime();
        // Power pressed on always-on only closes it. The second listener hears of the same press a moment later.
        if (v != null && !v.preview) { closed = now; return; }
        if (!opened || now - closed < 2000 || !BloomWallpaper.active(c)) return;
        opened = false;
        next(c);
    }

    /** An hour, or a day, has gone by. */
    static void due(Context c) {
        int m = P.i(P.AUTO, OFF);
        if (m < HOUR) return;
        int now = minute(), last = P.i(P.AUTO_AT, 0);
        if ((m == HOUR ? now - last >= 60 : day(now) != day(last)) && BloomWallpaper.active(c)) next(c);
    }

    /** The same, but never in front of the user's eyes. */
    static void quiet(Context c) {
        if (P.i(P.AUTO, OFF) < HOUR) return;
        AodActivity v = AodActivity.current;
        if (v != null && !v.preview || !((PowerManager) c.getSystemService(Context.POWER_SERVICE)).isInteractive()) due(c);
    }

    private static int minute() { return (int) (System.currentTimeMillis() / 60_000); }
    private static int day(int min) { return (min + java.util.TimeZone.getDefault().getOffset(min * 60_000L) / 60_000) / 1440; }

    /** 0 all, 1 favourites, 2 the user's own. */
    static List<Look> pool(int from) {
        List<Look> l = new ArrayList<>();
        if (from == 2) return Catalog.mine();
        java.util.Set<String> f = from == 1 ? Catalog.favs() : null;
        for (Catalog.Item i : Catalog.all()) if (f == null || f.contains(i.look.id)) l.add(i.look);
        return l;
    }

    /** Like a pack of cards: every wallpaper has its turn before one comes again. */
    static void next(Context c) {
        P.set(P.AUTO_AT, minute());
        List<Look> l = pool(P.i(P.AUTO_FROM, 0));
        if (l.isEmpty()) l = pool(0);
        List<String> ids = new ArrayList<>();
        for (Look x : l) ids.add(x.id);
        String now = P.look().id;
        List<String> bag = new ArrayList<>(Arrays.asList(P.s(P.AUTO_BAG, "").split("\n")));
        bag.retainAll(ids); bag.remove(now);
        if (bag.isEmpty()) { bag.addAll(ids); bag.remove(now); Collections.shuffle(bag); }
        if (bag.isEmpty()) return;
        String id = bag.remove(0);
        P.set(P.AUTO_BAG, android.text.TextUtils.join("\n", bag));
        P.set(P.LOOK, l.get(ids.indexOf(id)).json());
        App.log("auto-change to " + id);
        BloomWallpaper.changed(P.i(P.AUTO, OFF) != UNLOCK);
        AodActivity.fresh();
    }
}
