package app.bloom.walls;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The small floating glass bar. Its drop of colour stretches as it moves. */
@SuppressLint("ViewConstructor")
final class Dock extends FrameLayout {
    static final String[] NAMES = {"Walls", "Create", "Settings"};
    private final Glass g = new Glass();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Icon[] icons = new Icon[3];
    private final TextView[] labels = new TextView[3];
    private int sel;
    private float a, b = 1;
    private ValueAnimator an;

    Dock(Context c, Ui.OnInt go) {
        super(c);
        setWillNotDraw(false);
        LinearLayout row = Ui.row(c);
        for (int i = 0; i < 3; i++) {
            int k = i;
            LinearLayout t = Ui.col(c);
            t.setGravity(Gravity.CENTER);
            icons[i] = new Icon(c, i);
            t.addView(icons[i], Ui.lp(Ui.dp(22), Ui.dp(22), 0));
            labels[i] = Ui.text(c, NAMES[i], 11.5f, Ui.Type.medium, 0);
            labels[i].setPadding(0, Ui.dp(4), 0, 0);
            labels[i].setMaxLines(1);
            t.addView(labels[i], Ui.lp(-2, -2, 0));
            t.setOnClickListener(v -> { if (k != sel) { Ui.tap(v); go.set(k); } });
            t.setContentDescription(NAMES[i]);
            row.addView(t, Ui.lp(0, -1, 1));
        }
        int m = Ui.dp(5);
        row.setPadding(m, m, m, m);
        addView(row, new LayoutParams(-1, -1));
        pick(0, false);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); Glass.add(this); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.remove(this); }

    void pick(int k, boolean animate) {
        boolean right = k > sel;
        sel = k;
        for (int i = 0; i < 3; i++) {
            int col = i == k ? Ui.Skin.s.onAccent : 0xF2FFFFFF;
            icons[i].col = col; icons[i].invalidate();
            labels[i].setTextColor(col);
            ((View) icons[i].getParent()).setSelected(i == k);
        }
        if (an != null) an.cancel();
        if (!animate) { a = k; b = k + 1; invalidate(); return; }
        float fa = a, fb = b;
        an = ValueAnimator.ofFloat(0, 1);
        an.setDuration(560);
        an.setInterpolator(null);
        an.addUpdateListener(v -> {
            float x = v.getAnimatedFraction(), lead = Ui.SPRING.getInterpolation(Math.min(1, x * 1.35f)), lag = Ui.EASE.getInterpolation(Math.max(0, x * 1.3f - .3f));
            a = fa + (k - fa) * (right ? lag : lead);
            b = fb + (k + 1 - fb) * (right ? lead : lag);
            invalidate();
        });
        an.start();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        g.draw(c, this, w, h, h / 2, .10f);
        float m = Ui.dp(5), cw = (w - 2 * m) / 3, sq = Math.max(0, b - a - 1) * Ui.dp(3);
        r.set(Math.max(m, m + cw * a), m + sq, Math.min(w - m, m + cw * b), h - m - sq);
        p.setStyle(Paint.Style.FILL); p.setColor(Ui.Skin.s.accent);
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, p);
    }

    static final class Icon extends View {
        final int k;
        int col;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Icon(Context c, int k) { super(c); this.k = k; }
        @Override protected void onDraw(Canvas c) {
            float s = getWidth() / 24f;
            c.scale(s, s);
            p.setColor(col); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2f); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            Path q = new Path();
            if (k == 0) {
                q.addRoundRect(new RectF(6, 2.5f, 18, 21.5f), 3.5f, 3.5f, Path.Direction.CW);
                q.moveTo(6, 17); q.cubicTo(9, 12, 11, 12, 13, 15); q.cubicTo(14.5f, 13, 16, 13, 18, 15.5f);
            } else if (k == 1) {
                q.addRoundRect(new RectF(3, 3, 21, 21), 6, 6, Path.Direction.CW); q.moveTo(12, 8); q.lineTo(12, 16); q.moveTo(8, 12); q.lineTo(16, 12);
            } else if (k == 2) {
                float[] y = {6, 12, 18}, x = {15.5f, 8, 13};
                for (int i = 0; i < 3; i++) { q.moveTo(3, y[i]); q.lineTo(x[i] - 2.5f, y[i]); q.moveTo(x[i] + 2.5f, y[i]); q.lineTo(21, y[i]); q.addCircle(x[i], y[i], 2.5f, Path.Direction.CW); }
            } else if (k == 3) { q.moveTo(12, 3); q.lineTo(12, 21); q.moveTo(3, 12); q.lineTo(21, 12); }
            else { q.moveTo(20, 14.2f); q.cubicTo(14, 17, 7.2f, 11.5f, 9.8f, 4); q.cubicTo(1.6f, 6.6f, 1.6f, 17.6f, 9.4f, 20.2f); q.cubicTo(14, 21.6f, 18.4f, 18.8f, 20, 14.2f); q.close(); }
            c.drawPath(q, p);
        }
    }
}
