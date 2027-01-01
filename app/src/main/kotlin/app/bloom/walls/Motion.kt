package app.bloom.walls

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler

/**
 * Turns the way the phone is held into a left-right and up-down tilt, like looking through a window: what is far away moves
 * with the eye, what is near moves against it. The gyroscope also tells how fast the phone is turning, so the picture is
 * drawn for the moment it reaches the eye and not for the moment before. Phones without one use gravity instead. The resting
 * position follows the hand slowly, so the scene settles back however the phone is held.
 */
class Motion(c: Context, private val h: Handler, private val to: To) : SensorEventListener {
    fun interface To { fun tilt(x: Float, y: Float) }

    private val sm: SensorManager? = c.getSystemService(Context.SENSOR_SERVICE) as SensorManager?
    private val s: Sensor?
    private val turn: Sensor?
    private val q = FloatArray(4)
    private val base = FloatArray(4)
    private var has = false
    private var on = false
    private var last = 0L
    /** Turning speed around the phone's own axes. */
    private var wx = 0f
    private var wy = 0f
    private var sx = 9f
    private var sy = 9f

    init {
        turn = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        val g = if (turn == null) null else sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        s = if (g != null || sm == null) g else sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    }

    fun possible(): Boolean = s != null

    fun run(want: Boolean) {
        val sm = this.sm
        if (s == null || sm == null || want == on) return
        on = want
        has = false; last = 0; wx = 0f; wy = 0f; sx = 9f; sy = 9f
        if (!want) { sm.unregisterListener(this); return }
        // Straight to the drawing thread, never collected in bundles.
        sm.registerListener(this, s, 8_000, 0, h)
        if (gyro()) sm.registerListener(this, turn, 8_000, 0, h)
    }

    private fun gyro(): Boolean = s!!.type == Sensor.TYPE_GAME_ROTATION_VECTOR

    override fun onAccuracyChanged(s: Sensor?, a: Int) { }

    override fun onSensorChanged(e: SensorEvent) {
        if (!on) return
        if (e.sensor.type == Sensor.TYPE_GYROSCOPE) { wx += (e.values[0] - wx) * .6f; wy += (e.values[1] - wy) * .6f; return }
        val dt = if (last == 0L) .008f else Math.max(0f, Math.min(.1f, (e.timestamp - last) * 1e-9f))
        last = e.timestamp
        if (gyro()) {
            SensorManager.getQuaternionFromVector(q, e.values) // w x y z
            if (!has) { System.arraycopy(q, 0, base, 0, 4); has = true }
            // How far the phone has turned from its resting position, in its own axes.
            val w = base[0] * q[0] + base[1] * q[1] + base[2] * q[2] + base[3] * q[3]
            var x = base[0] * q[1] - base[1] * q[0] - base[2] * q[3] + base[3] * q[2]
            var y = base[0] * q[2] + base[1] * q[3] - base[2] * q[0] - base[3] * q[1]
            if (w < 0) { x = -x; y = -y }
            out((y * 2 + wy * AHEAD) / FULL, (x * 2 + wx * AHEAD) / FULL)
            follow(Math.min(1f, dt / REST), if (w < 0) -1f else 1f)
        } else {
            val x = e.values[0] / 9.8f
            val y = e.values[1] / 9.8f
            val z = e.values[2] / 9.8f
            if (!has) { base[0] = x; q[0] = x; base[1] = y; q[1] = y; base[2] = z; q[2] = z; has = true }
            val k = Math.min(1f, dt * 14)
            q[0] += (x - q[0]) * k; q[1] += (y - q[1]) * k; q[2] += (z - q[2]) * k
            out(-(q[0] - base[0]) / FULL, (q[1] - base[1] - (q[2] - base[2])) * .7f / FULL)
            for (i in 0 until 3) base[i] += (q[i] - base[i]) * Math.min(1f, dt / REST)
        }
    }

    private fun follow(k: Float, sign: Float) {
        var n = 0f
        for (i in 0 until 4) { base[i] += (q[i] * sign - base[i]) * k; n += base[i] * base[i] }
        n = Math.sqrt(n.toDouble()).toFloat()
        if (n > 0) for (i in 0 until 4) base[i] /= n
    }

    /** Softly limited, so a big turn eases into its end instead of hitting it. A phone lying still wakes nothing. */
    private fun out(ax: Float, ay: Float) {
        val x = -Math.tanh(ax.toDouble()).toFloat()
        val y = -Math.tanh(ay.toDouble()).toFloat()
        if (Math.abs(x - sx) + Math.abs(y - sy) < .004f) return
        sx = x; sy = y
        to.tilt(x, y)
    }

    companion object {
        /** A full move of the scene takes this much turn, in radians; and how far ahead the turn is read, in seconds. */
        private const val FULL = .30f
        private const val AHEAD = .028f
        private const val REST = 7f

        fun possible(c: Context): Boolean = c.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_SENSOR_ACCELEROMETER)
    }
}
