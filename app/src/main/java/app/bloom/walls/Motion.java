package app.bloom.walls;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;

/**
 * Turns the way the phone is held into a left-right and up-down tilt, like looking through a window: what is far away moves
 * with the eye, what is near moves against it. The gyroscope also tells how fast the phone is turning, so the picture is
 * drawn for the moment it reaches the eye and not for the moment before. Phones without one use gravity instead. The resting
 * position follows the hand slowly, so the scene settles back however the phone is held.
 */
final class Motion implements SensorEventListener {
    interface To { void tilt(float x, float y); }

    /** A full move of the scene takes this much turn, in radians; and how far ahead the turn is read, in seconds. */
    private static final float FULL = .30f, AHEAD = .028f, REST = 7f;

    private final SensorManager sm;
    private final Sensor s, turn;
    private final Handler h;
    private final To to;
    private final float[] q = new float[4], base = new float[4];
    private boolean has, on;
    private long last;
    /** Turning speed around the phone's own axes. */
    private float wx, wy, sx = 9, sy = 9;

    Motion(Context c, Handler h, To to) {
        this.h = h;
        this.to = to;
        sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        turn = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        Sensor g = turn == null ? null : sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        s = g != null || sm == null ? g : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
    }

    boolean possible() { return s != null; }

    static boolean possible(Context c) { return c.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_SENSOR_ACCELEROMETER); }

    void run(boolean want) {
        if (s == null || want == on) return;
        on = want;
        has = false; last = 0; wx = wy = 0; sx = sy = 9;
        if (!want) { sm.unregisterListener(this); return; }
        // Straight to the drawing thread, never collected in bundles.
        sm.registerListener(this, s, 8_000, 0, h);
        if (gyro()) sm.registerListener(this, turn, 8_000, 0, h);
    }

    private boolean gyro() { return s.getType() == Sensor.TYPE_GAME_ROTATION_VECTOR; }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    @Override public void onSensorChanged(SensorEvent e) {
        if (!on) return;
        if (e.sensor.getType() == Sensor.TYPE_GYROSCOPE) { wx += (e.values[0] - wx) * .6f; wy += (e.values[1] - wy) * .6f; return; }
        float dt = last == 0 ? .008f : Math.max(0, Math.min(.1f, (e.timestamp - last) * 1e-9f));
        last = e.timestamp;
        if (gyro()) {
            SensorManager.getQuaternionFromVector(q, e.values); // w x y z
            if (!has) { System.arraycopy(q, 0, base, 0, 4); has = true; }
            // How far the phone has turned from its resting position, in its own axes.
            float w = base[0] * q[0] + base[1] * q[1] + base[2] * q[2] + base[3] * q[3];
            float x = base[0] * q[1] - base[1] * q[0] - base[2] * q[3] + base[3] * q[2];
            float y = base[0] * q[2] + base[1] * q[3] - base[2] * q[0] - base[3] * q[1];
            if (w < 0) { x = -x; y = -y; }
            out((y * 2 + wy * AHEAD) / FULL, (x * 2 + wx * AHEAD) / FULL);
            follow(Math.min(1, dt / REST), w < 0 ? -1 : 1);
        } else {
            float x = e.values[0] / 9.8f, y = e.values[1] / 9.8f, z = e.values[2] / 9.8f;
            if (!has) { q[0] = base[0] = x; q[1] = base[1] = y; q[2] = base[2] = z; has = true; }
            float k = Math.min(1, dt * 14);
            q[0] += (x - q[0]) * k; q[1] += (y - q[1]) * k; q[2] += (z - q[2]) * k;
            out(-(q[0] - base[0]) / FULL, (q[1] - base[1] - (q[2] - base[2])) * .7f / FULL);
            for (int i = 0; i < 3; i++) base[i] += (q[i] - base[i]) * Math.min(1, dt / REST);
        }
    }

    private void follow(float k, float sign) {
        float n = 0;
        for (int i = 0; i < 4; i++) { base[i] += (q[i] * sign - base[i]) * k; n += base[i] * base[i]; }
        n = (float) Math.sqrt(n);
        if (n > 0) for (int i = 0; i < 4; i++) base[i] /= n;
    }

    /** Softly limited, so a big turn eases into its end instead of hitting it. A phone lying still wakes nothing. */
    private void out(float x, float y) {
        x = -(float) Math.tanh(x); y = -(float) Math.tanh(y);
        if (Math.abs(x - sx) + Math.abs(y - sy) < .004f) return;
        to.tilt(sx = x, sy = y);
    }
}
