package app.bloom.walls;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.MotionEvent;
import android.view.View;

/** Every hue around, paler towards the middle. */
@SuppressLint("ViewConstructor")
final class Wheel extends View {
    private final Ui.OnInt cb;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Shader ring;
    private final float[] hsv = new float[3];

    Wheel(Context c, int col, Ui.OnInt cb) { super(c); this.cb = cb; setContentDescription("Colour wheel"); set(col); }

    void set(int col) { float h = hsv[0]; Color.colorToHSV(col, hsv); if (hsv[1] < .01f) hsv[0] = h; invalidate(); }

    @Override protected void onMeasure(int w, int h) { int s = Math.min(MeasureSpec.getSize(w), Ui.dp(168)); setMeasuredDimension(s, s); }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        getParent().requestDisallowInterceptTouchEvent(e.getActionMasked() != MotionEvent.ACTION_UP);
        float r = getWidth() / 2f, x = e.getX() - r, y = e.getY() - r;
        hsv[0] = (float) (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
        hsv[1] = Math.min(1, (float) Math.hypot(x, y) / (r - Ui.dp(12)));
        if (hsv[2] < .15f) hsv[2] = 1; // black has no hue to turn
        cb.set(Color.HSVToColor(hsv));
        invalidate();
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        float r = getWidth() / 2f, in = r - Ui.dp(12);
        if (ring == null) ring = new ComposeShader(new SweepGradient(r, r, new int[]{0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000}, null),
                new RadialGradient(r, r, in, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP), PorterDuff.Mode.SRC_OVER);
        p.setStyle(Paint.Style.FILL); p.setShader(ring);
        c.drawCircle(r, r, in, p);
        p.setShader(null);
        double a = Math.toRadians(hsv[0]);
        float x = r + (float) Math.cos(a) * in * hsv[1], y = r + (float) Math.sin(a) * in * hsv[1];
        p.setColor(0xFFFFFFFF); c.drawCircle(x, y, Ui.dp(11), p);
        p.setColor(Color.HSVToColor(hsv)); c.drawCircle(x, y, Ui.dp(8.5f), p);
    }
}
