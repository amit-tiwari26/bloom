package app.bloom.walls;

import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.BatteryManager;
import android.text.format.DateFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Draws the time as four grey pictures packed in one texture: the part behind the subject, the part in front of it, a
 * soft height map that the glass and metal styles read their curves from, and the small lines of text.
 */
final class ClockArt {
    ByteBuffer px;
    int w, h;
    /** Where the picture sits on the screen, 0..1. */
    float left, top, right, bottom;
    /** Middle of the digits themselves, the point the clock scales around. */
    float cx, cy;
    /** Half the size of the digits, for touch and gradients. */
    float hw, hh;
    /** The same before the turn, in screen widths, and where hours end and minutes begin along it (-1..1). */
    float lw, lh, cut;
    boolean tall;

    static final int INFO_NONE = 0, INFO_DATE = 1, INFO_BATTERY = 2, INFO_TEXT = 3, INFO_CITY = 4, INFO_ALARM = 5, INFO_DATE_LONG = 6, INFO_DAY = 7, INFO_WEEKDAY = 8, INFO_YEAR = 9, INFO_SHORT = 10;
    static final String[] INFO = {"Nothing", "Date", "Battery", "Your text", "World clock", "Next alarm", "Full date", "30 May", "Saturday", "30 May 2026", "Sat, May 30"};

    /** A fixed moment for the gallery pictures; 0 means now. */
    static long frozen;

    static long now() { return frozen != 0 ? frozen : System.currentTimeMillis(); }

    /** The widest digits, used by one thread while it looks for a place for the clock. */
    static final ThreadLocal<Boolean> widest = new ThreadLocal<>();

    static String[] time(Context c, Look l, TimeZone z) {
        if (widest.get() != null) return new String[]{digits(l.layout > 0 || l.hours == 2 ? "08" : "10", l.digits), digits("48", l.digits)};
        Calendar k = Calendar.getInstance(z == null ? TimeZone.getDefault() : z);
        k.setTimeInMillis(now());
        boolean h24 = l.hours == 2 || l.hours == 0 && DateFormat.is24HourFormat(c);
        int hr = k.get(Calendar.HOUR_OF_DAY);
        if (!h24) { hr %= 12; if (hr == 0) hr = 12; }
        String a = h24 || l.layout > 0 ? String.format(Locale.US, "%02d", hr) : String.valueOf(hr), b = String.format(Locale.US, "%02d", k.get(Calendar.MINUTE));
        return new String[]{digits(a, l.digits), digits(b, l.digits)};
    }

    static String digits(String s, int kind) {
        if (kind == 0) return s;
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) b.append(ch >= '0' && ch <= '9' ? (char) ((kind == 1 ? 0x966 : 0x660) + ch - '0') : ch);
        return b.toString();
    }

    static String info(Context c, Look l, int kind) {
        Date now = new Date(now());
        switch (kind) {
            case INFO_DATE: return new SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(now);
            case INFO_DATE_LONG: return new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now);
            case INFO_DAY: return new SimpleDateFormat("d MMM", Locale.getDefault()).format(now);
            case INFO_WEEKDAY: return new SimpleDateFormat("EEEE", Locale.getDefault()).format(now);
            case INFO_YEAR: return new SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(now);
            case INFO_SHORT: return new SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now);
            case INFO_BATTERY: {
                Intent i = c.getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (i == null) return "";
                int pc = Math.round(i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100f / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)));
                return (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 ? "Charging " : "Battery ") + pc + "%";
            }
            case INFO_TEXT: return l.text;
            case INFO_CITY: {
                if (l.city.isEmpty()) return "";
                String[] t = time(c, l, TimeZone.getTimeZone(l.city));
                return l.city.substring(l.city.lastIndexOf('/') + 1).replace('_', ' ') + "  " + t[0] + ":" + t[1];
            }
            case INFO_ALARM: {
                AlarmManager.AlarmClockInfo a = ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).getNextAlarmClock();
                return a == null ? "No alarm" : "Alarm " + DateFormat.format(DateFormat.is24HourFormat(c) ? "EEE HH:mm" : "EEE h:mm a", a.getTriggerTime());
            }
            default: return "";
        }
    }

    /** Two paths, hours (with any colon) and minutes, centred on the origin, for a screen w pixels wide. */
    private static Path[] shapes(ClockArt o, Context c, Look l, float w, Paint p) {
        String[] t = time(c, l, null);
        p.setTypeface(Fonts.face(c, l.font, l.weight));
        p.setTextSize(200);
        p.setLetterSpacing(l.spacing);
        // Sized by a fixed pattern, so the clock does not breathe as the digits change.
        boolean two = l.layout == 1 || l.layout == 3;
        float ref = p.measureText(digits(two ? "00" : l.layout == 2 ? "0000" : "00:00", l.digits)) + (l.layout == 2 ? 14 : 0);
        p.setTextSize(200 * l.size * w * (two ? .78f : 1) / ref);
        Path a = new Path(), b = new Path();
        RectF r = new RectF();
        Path full = new Path();
        String zero = digits("0", l.digits);
        p.getTextPath(zero, 0, zero.length(), 0, 0, full);
        full.computeBounds(r, true);
        float dh = r.height(), mid = r.centerY();
        if (two) {
            float gap = dh * .12f, dx = l.layout == 3 ? p.measureText(zero) * .42f : 0;
            p.setTextAlign(Paint.Align.CENTER);
            p.getTextPath(t[0], 0, t[0].length(), -dx, -mid - (dh + gap) / 2, a);
            p.getTextPath(t[1], 0, t[1].length(), dx, -mid + (dh + gap) / 2, b);
            p.setTextAlign(Paint.Align.LEFT);
        } else {
            String s = l.layout == 2 ? t[0] : t[0] + ":";
            float gap = l.layout == 2 ? p.getTextSize() * .07f : 0, wa = p.measureText(s), wb = p.measureText(t[1]), x = -(wa + gap + wb) / 2;
            if (l.layout == 2) p.getTextPath(s, 0, s.length(), x, -mid, a);
            else {
                p.getTextPath(t[0], 0, t[0].length(), x, -mid, a);
                // The colon is lifted to the middle of the digits; most fonts leave it sitting low.
                Path colon = new Path();
                p.getTextPath(":", 0, 1, x + p.measureText(t[0]), -mid, colon);
                colon.computeBounds(r, true);
                colon.offset(0, -r.centerY());
                a.addPath(colon);
            }
            p.getTextPath(t[1], 0, t[1].length(), x + wa + gap, -mid, b);
        }
        Matrix m = new Matrix();
        m.setScale(1, l.stretch);
        a.transform(m); b.transform(m);
        RectF u = new RectF();
        a.computeBounds(r, true); b.computeBounds(u, true);
        o.tall = two; o.cut = two ? (r.bottom + u.top) / 2 : (r.right + u.left) / 2;
        u.union(r);
        // Centred on what is drawn, so turning and scaling keep it in place.
        o.cut = two ? (o.cut - u.centerY()) / (u.height() / 2) : (o.cut - u.centerX()) / (u.width() / 2);
        o.lw = u.width() / 2 / w; o.lh = u.height() / 2 / w;
        m.reset(); if (!two) m.setTranslate(-u.centerX(), 0); m.postRotate(l.rot);
        a.transform(m); b.transform(m);
        return new Path[]{a, b};
    }

    static ClockArt draw(Context c, Look l, int sw, int sh) {
        ClockArt o = new ClockArt();
        float k = Math.min(1, 1080f / sw);
        float W = sw * k, H = sh * k;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path[] s = shapes(o, c, l, W, p);
        RectF ra = new RectF(), rb = new RectF(), all = new RectF();
        s[0].computeBounds(ra, true); s[1].computeBounds(rb, true);
        all.set(ra); all.union(rb);
        // Nothing is ever cut by the edge of the screen: too wide is made smaller, too far out is moved in.
        float most = Math.min(1, Math.min(.93f * W / Math.max(1, all.width()), Math.min(.90f * H, 1700) / Math.max(1, all.height())));
        if (most < 1) { Matrix m = new Matrix(); m.setScale(most, most); s[0].transform(m); s[1].transform(m); all.left *= most; all.right *= most; all.top *= most; all.bottom *= most; o.lw *= most; o.lh *= most; }
        final float X = Math.max(.03f - all.left / W, Math.min(.97f - all.right / W, l.x)), Y = Math.max(.02f - all.top / H, Math.min(.98f - all.bottom / H, l.y));
        o.cx = X; o.cy = Y; o.hw = all.width() / 2 / W; o.hh = all.height() / 2 / H;

        // Small lines of text around it.
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setTypeface(Fonts.face(c, l.line == 2 ? l.font : l.line == 1 ? "bebas" : Fonts.get(l.font).variable() && !l.font.equals("unbounded") ? l.font : "outfit", l.line == 2 ? l.weight : 600));
        float ts = W * (l.line == 1 ? .088f : l.line == 2 ? .066f : l.place == 0 ? .052f : .056f);
        q.setTextSize(ts);
        if (l.line == 1) { q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1.6f, W * .0024f)); q.setLetterSpacing(.05f); }
        String up = info(c, l, l.above), dn = info(c, l, l.below);
        if (l.line > 0) { up = up.toUpperCase(Locale.getDefault()); dn = dn.toUpperCase(Locale.getDefault()); }
        float upW = q.measureText(up), dnW = q.measureText(dn), ux, uy, dx, dy, z = .90f * W / Math.max(1, Math.max(upW, dnW));
        // A long line of the user's own is made smaller until it fits the screen.
        if (z < 1) { ts *= z; q.setTextSize(ts); upW = q.measureText(up); dnW = q.measureText(dn); }
        float edgeL = W * .07f - X * W, edgeR = W * .93f - X * W;
        if (l.place == 1) {
            float a0 = Math.max(edgeL, Math.min(all.left, -W * .2f)), a1 = Math.min(edgeR, Math.max(all.right, W * .2f));
            ux = a0; dx = a1 - dnW; uy = dy = all.top - ts * .75f;
        } else if (l.place == 2) {
            ux = edgeR - upW; dx = edgeR - dnW; uy = Math.max(all.top + ts * .9f, H * .13f - Y * H); dy = uy + ts * 1.32f;
        } else if (l.place == 3) {
            ux = -upW / 2; dx = -dnW / 2; dy = all.top - ts * .55f; uy = dn.isEmpty() ? dy : dy - ts * 1.12f;
        } else { ux = -upW / 2; dx = -dnW / 2; uy = all.top - ts * .85f; dy = all.bottom + ts * 1.6f; }

        float r = Math.max(6, Math.min(W * .02f, Math.max(o.lw, o.lh) * W * .03f)), pad = r * 2.6f + 4;
        RectF box = new RectF(all.left - pad, all.top - pad, all.right + pad, all.bottom + pad);
        if (!up.isEmpty()) box.union(ux - 6, uy - ts * 1.1f, ux + upW + 6, uy + ts * .4f);
        if (!dn.isEmpty()) box.union(dx - 6, dy - ts * 1.1f, dx + dnW + 6, dy + ts * .4f);
        o.w = Math.min(2048, (int) Math.ceil(box.width()));
        o.h = Math.min(2048, (int) Math.ceil(box.height()));
        o.left = X + box.left / W; o.top = Y + box.top / H;
        o.right = o.left + o.w / W; o.bottom = o.top + o.h / H;

        Bitmap g = Bitmap.createBitmap(o.w, o.h, Bitmap.Config.ALPHA_8);
        Canvas v = new Canvas(g);
        v.translate(-box.left, -box.top);
        byte[] out = new byte[o.w * o.h * 4], one = new byte[g.getRowBytes() * o.h];
        boolean hf = l.depth == 1 || l.depth == 3, mf = l.depth == 1 || l.depth == 2;
        // Fonts that come in one weight are thickened by hand.
        if (!Fonts.get(l.font).variable() && l.weight > 420) { p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeWidth((l.weight - 400) / 500f * W * .020f * Math.min(1.4f, l.size)); }
        else p.setStyle(Paint.Style.FILL);
        if (!hf) v.drawPath(s[0], p);
        if (!mf) v.drawPath(s[1], p);
        take(g, one, out, o.w, o.h, 0);
        if (hf || mf) {
            if (hf) v.drawPath(s[0], p);
            if (mf) v.drawPath(s[1], p);
            take(g, one, out, o.w, o.h, 1);
        }
        p.setMaskFilter(new BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL));
        v.drawPath(s[0], p); v.drawPath(s[1], p);
        take(g, one, out, o.w, o.h, 2);
        if (!up.isEmpty()) v.drawText(up, ux, uy, q);
        if (!dn.isEmpty()) v.drawText(dn, dx, dy, q);
        take(g, one, out, o.w, o.h, 3);
        g.recycle();
        o.px = ByteBuffer.allocateDirect(out.length).order(ByteOrder.nativeOrder());
        o.px.put(out).position(0);
        return o;
    }

    private static void take(Bitmap g, byte[] one, byte[] out, int w, int h, int ch) {
        g.copyPixelsToBuffer(ByteBuffer.wrap(one));
        int rb = g.getRowBytes();
        for (int y = 0; y < h; y++) for (int x = 0, i = y * rb, j = y * w * 4 + ch; x < w; x++, i++, j += 4) out[j] = one[i];
        g.eraseColor(0);
    }
}
