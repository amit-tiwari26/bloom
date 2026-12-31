package app.bloom.walls;

import android.animation.TimeInterpolator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The app's controls, drawn by hand so they look and feel the same on every phone. */
final class Ui {
    interface OnInt { void set(int v); }
    interface OnBool { void set(boolean v); }

    static final TimeInterpolator SPRING = x -> x >= 1 ? 1 : (float) (1 - Math.pow(2, -9 * x) * Math.cos(x * 8.2));
    static final TimeInterpolator EASE = new PathInterpolator(.2f, .8f, .2f, 1);
    static float d = 1;

    static void init(Context c) {
        d = c.getResources().getDisplayMetrics().density;
        Type.medium = Fonts.face(c, "outfit", 500);
        Type.bold = Fonts.face(c, "outfit", 650);
        Type.brand = Fonts.face(c, "unbounded", 700);
    }

    static final class Type { static Typeface medium, bold, brand; }
    static final class Skin {
        static final Skin s = new Skin();
        final int base = 0xFF08070B, ink = 0xFFFFFFFF, onAccent = 0xFF0E0B14;
        /** Follows the wallpaper on show. */
        int accent = 0xFFE6DEFF;
        static int ink(float a) { return Pen.alpha(s.ink, a); }
    }
    /** A rounded patch in the colour of the wallpaper on show, always the present one. */
    static final class Lit extends android.graphics.drawable.Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float r;
        Lit(float r) { this.r = r; }
        @Override public void draw(Canvas c) { p.setColor(Skin.s.accent); android.graphics.Rect b = getBounds(); c.drawRoundRect(new RectF(b), r, r, p); }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
    static final class Pen {
        static int alpha(int c, float a) { return (c & 0xFFFFFF) | Math.round(255 * Math.max(0, Math.min(1, a))) << 24; }
        static int mix(int a, int b, float t) {
            int r = 0;
            for (int s = 0; s < 32; s += 8) { int x = a >>> s & 255, y = b >>> s & 255; r |= Math.round(x + (y - x) * t) << s; }
            return r;
        }
    }

    static int dp(float v) { return Math.round(v * d); }

    static TextView text(Context c, String s, float size, Typeface f, int col) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(size); t.setTypeface(f); t.setTextColor(col);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0, 1.12f);
        return t;
    }

    /** The font's tall ascent makes centred labels look high; this settles them on the optical centre. */
    static void settle(TextView t, float size) { t.setTranslationY(0); }

    /** Content fades out before it reaches the status bar instead of colliding with it. */
    static class Page extends android.widget.ScrollView {
        Page(Context c) { super(c); setVerticalFadingEdgeEnabled(true); }
        @Override protected float getTopFadingEdgeStrength() { return Math.min(1, getScrollY() / (float) dp(24)); }
        @Override protected float getBottomFadingEdgeStrength() { return 0; }
        @Override protected void onScrollChanged(int l, int t, int ol, int ot) { super.onScrollChanged(l, t, ol, ot); Glass.touch(); }
    }

    static LinearLayout.LayoutParams lp(int w, int h, float wt) { return new LinearLayout.LayoutParams(w, h, wt); }
    static LinearLayout.LayoutParams top(View v, int m) {
        LinearLayout.LayoutParams p = lp(-1, -2, 0);
        p.topMargin = dp(m);
        v.setLayoutParams(p);
        return p;
    }

    static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }

    /** Gives any view a soft squeeze while pressed. */
    @SuppressLint("ClickableViewAccessibility")
    static void squish(View v) {
        v.setOnTouchListener((x, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) x.animate().scaleX(.95f).scaleY(.95f).setDuration(110).setInterpolator(EASE).start();
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) x.animate().scaleX(1).scaleY(1).setDuration(520).setInterpolator(SPRING).start();
            return false;
        });
    }

    static void tap(View v) { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); }

    /** A pane of glass that holds other views. A solid colour makes it a plain filled shape. */
    static class Pane extends LinearLayout {
        float rad = 28, tint = .09f;
        boolean main, clear;
        private final Glass g = new Glass();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Pane(Context c) { super(c); setWillNotDraw(false); setOrientation(VERTICAL); }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); Glass.add(this); }
        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.remove(this); }
        @Override protected void onDraw(Canvas c) {
            if (!main && !clear) { g.draw(c, this, getWidth(), getHeight(), dp(rad), tint); return; }
            float k = Math.min(dp(rad), getHeight() / 2f);
            r.set(0, 0, getWidth(), getHeight());
            p.setColor(main ? Skin.s.accent : 0x17FFFFFF);
            c.drawRoundRect(r, k, k, p);
        }
    }

    static Pane card(Context c) { Pane p = new Pane(c); p.setPadding(dp(20), dp(16), dp(20), dp(16)); return p; }

    static Pane button(Context c, String s, boolean main, Runnable r) {
        Pane p = new Pane(c);
        p.rad = 26;
        p.main = main;
        p.setGravity(Gravity.CENTER);
        p.setMinimumHeight(dp(50));
        p.setPadding(dp(18), dp(8), dp(18), dp(8));
        TextView t = text(c, s, 16, Type.bold, main ? Skin.s.onAccent : Skin.s.ink);
        t.setGravity(Gravity.CENTER);
        settle(t, 16);
        p.addView(t);
        p.setOnClickListener(v -> { tap(v); r.run(); });
        p.setContentDescription(s);
        squish(p);
        return p;
    }

    /** Switch with a droplet that stretches as it travels. */
    static class Toggle extends View {
        private boolean on;
        private float pos, vel;
        OnBool cb;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final boolean big;
        private android.animation.ValueAnimator an;

        Toggle(Context c, boolean on, boolean big, String label, OnBool cb) {
            super(c);
            this.on = on; this.big = big; this.cb = cb; pos = on ? 1 : 0;
            setContentDescription(label);
            setClickable(true); setFocusable(true);
            setOnClickListener(v -> { tap(v); flip(!this.on, true); });
        }

        void flip(boolean v, boolean tell) {
            if (v == on) return;
            on = v;
            if (an != null) an.cancel();
            an = android.animation.ValueAnimator.ofFloat(pos, v ? 1 : 0);
            an.setDuration(620);
            an.setInterpolator(SPRING);
            an.addUpdateListener(a -> { float n = (float) a.getAnimatedValue(); vel = Math.min(1, Math.abs(n - pos) * 9); pos = n; invalidate(); });
            an.start();
            if (tell && cb != null) cb.set(v);
        }

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(dp(big ? 116 : 60), dp(big ? 64 : 48)); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = big ? getHeight() : dp(34), y0 = (getHeight() - h) / 2, k = Math.max(0, Math.min(1, pos));
            r.set(0, y0, w, y0 + h);
            p.setStyle(Paint.Style.FILL); p.setShader(null);
            p.setColor(Pen.mix(Skin.ink(.16f), Skin.s.accent, k));
            c.drawRoundRect(r, h / 2, h / 2, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(1)); p.setColor(Skin.ink(.22f));
            r.inset(dp(.5f), dp(.5f));
            c.drawRoundRect(r, h / 2, h / 2, p);
            float m = dp(big ? 6 : 3.5f), s = h - 2 * m, st = s * .34f * vel, x = m + (w - 2 * m - s) * pos;
            r.set(x - st * .5f, y0 + m + st * .22f, x + s + st * .5f, y0 + h - m - st * .22f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setShader(new android.graphics.LinearGradient(0, r.top, 0, r.bottom, 0xFFFFFFFF, 0xFFE3DDD8, android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, p);
            p.setShader(null);
            if (big) {
                p.setColor(Pen.mix(0x55000000, Skin.s.accent, k));
                float cx = r.centerX(), cy = r.centerY() + s * .27f, fh = s * .56f;
                android.graphics.Path f = new android.graphics.Path();
                f.moveTo(cx, cy - fh); f.cubicTo(cx + fh * .1f, cy - fh * .62f, cx + fh * .42f, cy - fh * .5f, cx + fh * .36f, cy - fh * .22f);
                f.cubicTo(cx + fh * .3f, cy + fh * .06f, cx - fh * .3f, cy + fh * .06f, cx - fh * .36f, cy - fh * .22f);
                f.cubicTo(cx - fh * .42f, cy - fh * .5f, cx - fh * .1f, cy - fh * .62f, cx, cy - fh); f.close();
                c.drawPath(f, p);
            }
            if (vel > 0) { vel *= .86f; if (vel < .02f) vel = 0; postInvalidateOnAnimation(); }
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(i);
            i.setClassName("android.widget.Switch"); i.setCheckable(true); i.setChecked(on);
        }
    }

    /** Slider with a glass drop for a thumb. */
    @SuppressLint("ViewConstructor")
    static class Slide extends View {
        final int min, max;
        int val;
        final OnInt cb;
        private boolean held;
        private float grow, downX, downY;
        private final int slop;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Slide(Context c, String label, int min, int max, int val, OnInt cb) {
            super(c);
            this.min = min; this.max = max; this.val = Math.max(min, Math.min(max, val)); this.cb = cb;
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
            setContentDescription(label);
            setFocusable(true);
        }

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), dp(48)); }

        private void at(float x) {
            float pad = dp(15);
            int v = Math.round(min + (max - min) * Math.max(0, Math.min(1, (x - pad) / (getWidth() - 2 * pad))));
            if (v != val) { val = v; cb.set(v); invalidate(); }
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: downX = e.getX(); downY = e.getY(); return true;
                case MotionEvent.ACTION_MOVE:
                    // Claim the gesture only once it is clearly sideways, so the page can still scroll.
                    if (!held && Math.abs(e.getX() - downX) > slop && Math.abs(e.getX() - downX) > Math.abs(e.getY() - downY)) {
                        held = true;
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (held) at(e.getX());
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP: at(e.getX()); tap(this); // fall through
                default: held = false; invalidate(); return true;
            }
        }

        @Override protected void onDraw(Canvas c) {
            float pad = dp(15), cy = getHeight() / 2f, w = getWidth() - 2 * pad, x = pad + w * (val - min) / (float) (max - min), t = dp(5);
            r.set(0, cy - t, getWidth(), cy + t);
            p.setStyle(Paint.Style.FILL); p.setColor(Skin.ink(.18f));
            c.drawRoundRect(r, t, t, p);
            r.right = x;
            p.setColor(Skin.s.accent);
            c.drawRoundRect(r, t, t, p);
            float want = held ? 1 : 0;
            grow += (want - grow) * .25f;
            float rx = dp(17) + dp(5) * grow, ry = dp(12) + dp(3) * grow;
            r.set(x - rx, cy - ry, x + rx, cy + ry);
            p.setColor(Pen.alpha(0xFFFFFFFF, 1 - .35f * grow));
            c.drawRoundRect(r, ry, ry, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(1)); p.setColor(0x33000000);
            c.drawRoundRect(r, ry, ry, p);
            if (Math.abs(want - grow) > .02f) postInvalidateOnAnimation();
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(i);
            i.setClassName("android.widget.SeekBar");
            i.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, min, max, val));
            i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }

        @Override public boolean performAccessibilityAction(int a, Bundle b) {
            int s = Math.max(1, (max - min) / 10);
            if (a == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || a == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
                val = Math.max(min, Math.min(max, val + (a == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? s : -s)));
                cb.set(val); invalidate();
                return true;
            }
            return super.performAccessibilityAction(a, b);
        }
    }

    /** A row of choices with one liquid highlight. The leading edge moves first, so it stretches. */
    static class Seg extends ViewGroup {
        private int sel;
        /** On top of a photo it needs a darker ground. */
        boolean dark;
        private float a, b;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Glass g = new Glass();
        private android.animation.ValueAnimator an;

        Seg(Context c, String[] items, int sel, OnInt cb) {
            super(c);
            this.sel = sel;
            setWillNotDraw(false);
            for (int i = 0; i < items.length; i++) {
                int k = i;
                TextView t = text(c, items[i], 14.5f, Type.medium, 0);
                t.setGravity(Gravity.CENTER);
                t.setMaxLines(1);
                settle(t, 14.5f);
                t.setOnClickListener(v -> { if (k != this.sel) { tap(v); go(k); cb.set(k); } });
                addView(t);
            }
            tint();
        }

        private void tint() {
            for (int i = 0; i < getChildCount(); i++) {
                TextView t = (TextView) getChildAt(i);
                t.setTextColor(i == sel ? Skin.s.onAccent : Skin.ink(.86f));
                t.setSelected(i == sel);
            }
        }

        void pick(int k) { if (k != sel) go(k); }

        private void go(int k) {
            float fa = a, fb = b, ta = k, tb = k + 1;
            boolean right = k > sel;
            sel = k;
            tint();
            if (an != null) an.cancel();
            an = android.animation.ValueAnimator.ofFloat(0, 1);
            an.setDuration(480);
            an.setInterpolator(null);
            an.addUpdateListener(v -> {
                float x = v.getAnimatedFraction(), lead = EASE.getInterpolation(Math.min(1, x * 1.7f)), lag = EASE.getInterpolation(Math.max(0, x * 1.25f - .25f));
                a = fa + (ta - fa) * (right ? lag : lead);
                b = fb + (tb - fb) * (right ? lead : lag);
                invalidate();
            });
            an.start();
        }

        @Override protected void onMeasure(int w, int h) {
            int W = MeasureSpec.getSize(w), n = getChildCount(), cw = (W - dp(8)) / n;
            for (int i = 0; i < n; i++) {
                TextView t = (TextView) getChildAt(i);
                t.setTextSize(14.5f);
                float tw = t.getPaint().measureText(t.getText().toString());
                if (tw > cw - dp(8)) t.setTextSize(Math.max(11, 14.5f * (cw - dp(8)) / tw));
                t.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(40), MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(W, dp(48));
        }

        @Override protected void onLayout(boolean ch, int l, int t, int rr, int bb) {
            int n = getChildCount(), cw = (getWidth() - dp(8)) / n;
            for (int i = 0; i < n; i++) getChildAt(i).layout(dp(4) + cw * i, dp(4), dp(4) + cw * (i + 1), dp(44));
            if (an == null || !an.isRunning()) { a = sel; b = sel + 1; }
        }

        @Override protected void onDraw(Canvas c) {
            r.set(0, 0, getWidth(), getHeight());
            p.setColor(Skin.ink(.10f));
            if (dark) g.draw(c, this, getWidth(), getHeight(), getHeight() / 2f, .10f); else c.drawRoundRect(r, getHeight() / 2f, getHeight() / 2f, p);
            float cw = (getWidth() - dp(8)) / (float) getChildCount();
            r.set(dp(4) + cw * a, dp(4), dp(4) + cw * b, dp(44));
            p.setColor(Skin.s.accent);
            c.drawRoundRect(r, dp(20), dp(20), p);
        }
    }

    /** A row of round swatches. */
    static class Swatch extends View {
        final int a, b;
        boolean sel;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Swatch(Context c, int a, int b, boolean sel, String label, Runnable r) {
            super(c);
            this.a = a; this.b = b; this.sel = sel;
            setContentDescription(label);
            setSelected(sel);
            setOnClickListener(v -> { tap(v); r.run(); });
            squish(this);
        }
        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(dp(50), dp(50)); }
        @Override protected void onDraw(Canvas c) {
            float x = getWidth() / 2f, y = getHeight() / 2f, r = dp(sel ? 16 : 19);
            p.setStyle(Paint.Style.FILL); p.setColor(Color.WHITE);
            p.setShader(new android.graphics.LinearGradient(x - r, y - r, x + r, y + r, a, b, android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            if (sel) { p.setStrokeWidth(dp(2.4f)); p.setColor(Skin.s.ink); c.drawCircle(x, y, dp(21.5f), p); }
            else { p.setStrokeWidth(dp(1)); p.setColor(0x4DFFFFFF); c.drawCircle(x, y, r, p); }
        }
    }

    /** A small round button with a drawn icon: 0 torch, 1 camera, 2 close, 3 dice, 4 back, 5 bin, 6 sliders, 7 plus, 8 heart. */
    static class Round extends View {
        private final int k;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Glass g = new Glass();
        /** A heart that has been given is filled. */
        boolean full;
        void fill(boolean on, String label) { full = on; setContentDescription(label); invalidate(); }
        Round(Context c, int k, String label, Runnable r) { super(c); this.k = k; setContentDescription(label); setOnClickListener(v -> { tap(v); r.run(); }); squish(this); }
        @Override protected void onMeasure(int w, int h) { int z = dp(k < 2 ? 56 : k == 6 || k == 8 ? 54 : 48); setMeasuredDimension(z, z); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), s = w * .46f / 24;
            g.draw(c, this, w, w, w / 2, .10f);
            p.setStyle(Paint.Style.STROKE);
            c.translate(w * .27f, w * .27f); c.scale(s, s);
            p.setColor(0xFFFFFFFF); p.setStrokeWidth(2); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            android.graphics.Path q = new android.graphics.Path();
            if (k == 0) { q.moveTo(7, 2); q.lineTo(17, 2); q.lineTo(17, 6); q.lineTo(14.5f, 10); q.lineTo(14.5f, 22); q.lineTo(9.5f, 22); q.lineTo(9.5f, 10); q.lineTo(7, 6); q.close(); q.moveTo(12, 13); q.lineTo(12, 15); }
            else if (k == 1) { q.addRoundRect(new RectF(2, 6, 22, 20), 3, 3, android.graphics.Path.Direction.CW); q.addCircle(12, 13, 4, android.graphics.Path.Direction.CW); q.moveTo(8, 6); q.lineTo(9.5f, 3); q.lineTo(14.5f, 3); q.lineTo(16, 6); }
            else if (k == 2) { q.moveTo(5, 5); q.lineTo(19, 19); q.moveTo(19, 5); q.lineTo(5, 19); }
            else if (k == 3) { q.addRoundRect(new RectF(3, 3, 21, 21), 4, 4, android.graphics.Path.Direction.CW); for (float[] a : new float[][]{{8, 8}, {16, 16}, {12, 12}}) q.addCircle(a[0], a[1], .8f, android.graphics.Path.Direction.CW); }
            else if (k == 4) { q.moveTo(15, 4); q.lineTo(7, 12); q.lineTo(15, 20); }
            else if (k == 6) { float[] y = {6, 12, 18}, x = {15, 8, 13}; for (int i = 0; i < 3; i++) { q.moveTo(3, y[i]); q.lineTo(x[i] - 2.4f, y[i]); q.moveTo(x[i] + 2.4f, y[i]); q.lineTo(21, y[i]); q.addCircle(x[i], y[i], 2.4f, android.graphics.Path.Direction.CW); } }
            else if (k == 8) { heart(q); if (full) { p.setStyle(Paint.Style.FILL_AND_STROKE); p.setColor(LOVE); } }
            else if (k == 7) { q.moveTo(12, 4); q.lineTo(12, 20); q.moveTo(4, 12); q.lineTo(20, 12); }
            else { q.moveTo(4, 6); q.lineTo(20, 6); q.moveTo(6, 6); q.lineTo(7, 21); q.lineTo(17, 21); q.lineTo(18, 6); q.moveTo(9, 6); q.lineTo(9, 3); q.lineTo(15, 3); q.lineTo(15, 6); }
            c.drawPath(q, p);
        }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); Glass.add(this); }
        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.remove(this); }
    }

    static final int LOVE = 0xFFFF4F78;

    /** In a field of 24. */
    static void heart(android.graphics.Path q) { q.moveTo(12, 20.5f); q.cubicTo(5, 15.5f, 2.5f, 12, 2.5f, 8.6f); q.cubicTo(2.5f, 3.2f, 9.2f, 1.8f, 12, 6.4f); q.cubicTo(14.8f, 1.8f, 21.5f, 3.2f, 21.5f, 8.6f); q.cubicTo(21.5f, 12, 19, 15.5f, 12, 20.5f); q.close(); }

    /** The small heart on a card: no glass of its own, so a page full of them scrolls freely. */
    static final class Heart extends View {
        private boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path q = new android.graphics.Path();
        Heart(Context c) { super(c); heart(q); p.setStrokeWidth(2); p.setStrokeJoin(Paint.Join.ROUND); squish(this); }
        void set(boolean on, String name) { this.on = on; setContentDescription((on ? "Remove from favourites: " : "Add to favourites: ") + name); invalidate(); }
        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(dp(44), dp(44)); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), r = dp(15), s = dp(17) / 24f;
            p.setStyle(Paint.Style.FILL); p.setColor(0x73000000);
            c.drawCircle(w / 2, w / 2, r, p);
            c.translate(w / 2 - 12 * s, w / 2 - 11.4f * s); c.scale(s, s);
            p.setStyle(on ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE); p.setColor(on ? LOVE : 0xFFFFFFFF);
            c.drawPath(q, p);
        }
    }

    /** A pill in a row of choices. */
    static TextView chip(Context c, String s, boolean on, Runnable r) {
        TextView t = text(c, s, 14.5f, Type.medium, on ? Skin.s.onAccent : Skin.ink(.9f));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), 0, dp(16), 0);
        t.setMinHeight(dp(40));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(dp(20)); g.setColor(on ? Skin.s.accent : 0x1AFFFFFF);
        t.setBackground(on ? new Lit(dp(20)) : g);
        t.setSelected(on);
        t.setOnClickListener(v -> { tap(v); r.run(); });
        squish(t);
        return t;
    }

    /** Rounds the corners of anything, video surfaces included. */
    static void round(View v, float rad) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new android.view.ViewOutlineProvider() { @Override public void getOutline(View x, android.graphics.Outline o) { o.setRoundRect(0, 0, x.getWidth(), x.getHeight(), dp(rad)); } });
    }
}
