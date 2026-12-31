package app.bloom.walls;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The wallpapers that come with the app, and the ones the user made. */
final class Catalog {
    static final class Item { final Look look; final String cat; final boolean fresh; Item(Look l, String c, boolean f) { look = l; cat = c; fresh = f; } }

    private static List<Item> items;

    static synchronized void init(Context c) {
        if (items != null) return;
        items = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(read(c, "catalog.json"));
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); Look l = Look.from(o.toString()); l.live = P.b("live_" + l.id, true); items.add(new Item(l, o.optString("cat"), o.optBoolean("new"))); }
        } catch (IOException | JSONException e) { android.util.Log.e("Bloom", "catalog", e); }
    }

    /** An update can leave out the wallpaper in use. The first one takes its place, so the screen never stays black. */
    static void mend() {
        if (items.isEmpty() || P.s(P.LOOK, "").isEmpty()) return;
        LinkedHashSet<String> have = new LinkedHashSet<>();
        for (Item i : items) have.addAll(java.util.Arrays.asList(i.look.pack));
        for (String p : P.look().pack) if (!Pack.mine(p) && !have.contains(p)) { P.set(P.LOOK, first().json()); return; }
    }

    static String read(Context c, String name) throws IOException {
        try (InputStream s = c.getAssets().open(name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = s.read(b)) > 0; ) o.write(b, 0, n);
            return o.toString("UTF-8");
        }
    }

    static List<Item> all() { return items; }

    /** The effect that belongs to one of our own photos, 0 for any other. */
    static int effect(String pack) { if (items != null) for (Item i : items) if (i.look.pack[Look.HOME].equals(pack)) return i.look.fx; return 0; }
    static Look first() { return items.isEmpty() ? new Look() : items.get(0).look.copy(); }
    static List<String> cats() { LinkedHashSet<String> s = new LinkedHashSet<>(); for (Item i : items) s.add(i.cat); return new ArrayList<>(s); }

    static List<Look> mine() {
        List<Look> l = new ArrayList<>();
        try { JSONArray a = new JSONArray(P.s(P.MINE, "[]")); for (int i = 0; i < a.length(); i++) l.add(Look.from(a.getString(i))); } catch (JSONException ignored) { }
        return l;
    }

    private static void store(List<Look> l) { JSONArray a = new JSONArray(); for (Look x : l) a.put(x.json()); P.set(P.MINE, a.toString()); }

    /** Keeps a design under Create with its picture. Call away from the main thread. */
    static void save(Context c, Look l) {
        Bitmap b = Painter.still(c, l, Look.HOME, 360, 780, 0, 0, true);
        if (b != null) { write(b, new File(folder(c, "thumbs"), l.id + ".webp"), 86); b.recycle(); }
        synchronized (Catalog.class) {
            List<Look> m = mine();
            for (int i = m.size() - 1; i >= 0; i--) if (m.get(i).id.equals(l.id)) m.remove(i);
            m.add(0, l);
            store(m);
        }
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> { if (saved != null) saved.run(); });
    }

    /** Told on the drawing thread of the app once a design has been saved. */
    static Runnable saved;

    static synchronized void remove(Context c, Look l) {
        List<Look> m = mine();
        for (int i = m.size() - 1; i >= 0; i--) if (m.get(i).id.equals(l.id)) m.remove(i);
        store(m);
        new File(folder(c, "thumbs"), l.id + ".webp").delete();
        // Photos stay only while some design still uses them.
        LinkedHashSet<String> used = new LinkedHashSet<>(java.util.Arrays.asList(P.look().pack));
        used.add(P.s(P.INTRO_PHOTO, ""));
        for (Look x : m) used.addAll(java.util.Arrays.asList(x.pack));
        for (String p : l.pack) if (Pack.mine(p) && !used.contains(p)) { File d = Pack.dir(c, p); File[] f = d.listFiles(); if (f != null) for (File x : f) x.delete(); d.delete(); }
    }

    /** Photos that were tried and never kept. A day of grace: one may still be on the workbench. */
    static void sweep(Context c) {
        File[] d = new File(c.getFilesDir(), "walls").listFiles();
        if (d == null) return;
        LinkedHashSet<String> used = new LinkedHashSet<>(java.util.Arrays.asList(P.look().pack));
        used.add(P.s(P.INTRO_PHOTO, ""));
        for (Look x : mine()) used.addAll(java.util.Arrays.asList(x.pack));
        for (File x : d) if (Pack.mine(x.getName()) && !used.contains(x.getName()) && System.currentTimeMillis() - x.lastModified() > 86_400_000L) { File[] f = x.listFiles(); if (f != null) for (File y : f) y.delete(); x.delete(); }
    }

    // ---------------------------------------------------------------- favourites

    static LinkedHashSet<String> favs() { LinkedHashSet<String> s = new LinkedHashSet<>(java.util.Arrays.asList(P.s(P.FAVS, "").split("\n"))); s.remove(""); return s; }
    static boolean liked(String id) { return favs().contains(id); }
    static void like(String id, boolean on) { LinkedHashSet<String> s = favs(); if (on) s.add(id); else s.remove(id); P.set(P.FAVS, android.text.TextUtils.join("\n", s)); }

    static File folder(Context c, String n) { File f = new File(c.getFilesDir(), n); f.mkdirs(); return f; }

    @SuppressWarnings("deprecation")
    static boolean write(Bitmap b, File f, int q) {
        try (FileOutputStream o = new FileOutputStream(f)) { return b.compress(Bitmap.CompressFormat.WEBP, q, o); } catch (IOException e) { return false; }
    }

    /** The card picture of a design. */
    static Bitmap card(Context c, Look l) {
        File f = new File(folder(c, "thumbs"), l.id + ".webp");
        if (f.exists()) return BitmapFactory.decodeFile(f.getPath());
        try (InputStream s = c.getAssets().open("thumbs/" + l.id + ".webp")) { return BitmapFactory.decodeStream(s); } catch (IOException e) { return thumb(c, l.pack[Look.LOCK]); }
    }

    /** A small version of a photo, with no clock. */
    static Bitmap thumb(Context c, String pack) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 4; o.inScaled = false;
        try (InputStream s = Pack.open(c, pack, "p")) { return BitmapFactory.decodeStream(s, null, o); } catch (IOException | RuntimeException e) { return null; }
    }
}
