package app.bloom.walls;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;

/**
 * Turns the way the phone is held into a small left-right and up-down tilt. With a gyroscope every turn counts, like
 * looking through a window; without one it falls back to the direction of gravity, which budget phones always have.
 * The resting position follows the hand slowly, so the scene settles back however the phone is held.
 */
final class Motion implements SensorEventListener {
    interface To { void tilt(float x, float y); }

    private final SensorManager sm;
    private final Sensor s;
    private final boolean gyro;
    private final Handler h;
    private final To to;
    private final float[] q = new float[4], base = new float[4];
    private boolean has, on;
    private long last;

    Motion(Context c, Handler h, To to) {
        this.h = h;
        this.to = to;
        sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        Sensor g = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        if (g != null && sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) == null) g = null;
        gyro = g != null;
        s = gyro || sm == null ? g : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
    }

    boolean possible() { return s != null; }

    void run(boolean want) {
        if (s == null || want == on) return;
        on = want;
        has = false;
        if (want) sm.registerListener(this, s, 16_000, 0, h); else sm.unregisterListener(this);
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    @Override public void onSensorChanged(SensorEvent e) {
        float dt = last == 0 ? .016f : Math.min(.1f, (e.timestamp - last) * 1e-9f);
        last = e.timestamp;
        if (gyro) {
            SensorManager.getQuaternionFromVector(q, e.values); // w x y z
            if (!has) { System.arraycopy(q, 0, base, 0, 4); has = true; }
            // How far the phone has turned from its resting position, in its own axes.
            float w = base[0] * q[0] + base[1] * q[1] + base[2] * q[2] + base[3] * q[3];
            float x = base[0] * q[1] - base[1] * q[0] - base[2] * q[3] + base[3] * q[2];
            float y = base[0] * q[2] + base[1] * q[3] - base[2] * q[0] - base[3] * q[1];
            if (w < 0) { x = -x; y = -y; }
            out(y * 2 / .34f, x * 2 / .34f);
            follow(dt / 5f, Math.signum(w));
        } else {
            float x = e.values[0] / 9.8f, y = e.values[1] / 9.8f, z = e.values[2] / 9.8f;
            if (!has) { q[0] = base[0] = x; q[1] = base[1] = y; q[2] = base[2] = z; has = true; }
            float k = Math.min(1, dt * 9);
            q[0] += (x - q[0]) * k; q[1] += (y - q[1]) * k; q[2] += (z - q[2]) * k;
            out(-(q[0] - base[0]) / .34f, (q[1] - base[1] - (q[2] - base[2])) * .7f / .34f);
            for (int i = 0; i < 3; i++) base[i] += (q[i] - base[i]) * dt / 5f;
        }
    }

    private void follow(float k, float sign) {
        float n = 0;
        for (int i = 0; i < 4; i++) { base[i] += (q[i] * (sign == 0 ? 1 : sign) - base[i]) * k; n += base[i] * base[i]; }
        n = (float) Math.sqrt(n);
        if (n > 0) for (int i = 0; i < 4; i++) base[i] /= n;
    }

    /** Softly limited, so a big turn eases into its end instead of hitting it. */
    private void out(float x, float y) { to.tilt((float) Math.tanh(x), (float) Math.tanh(y)); }
}
