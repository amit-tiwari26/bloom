package app.bloom.walls

import android.content.Context
import android.content.SharedPreferences

/** Every user setting, in one place. */
object P {
    lateinit var sp: SharedPreferences

    fun init(c: Context) { sp = c.getSharedPreferences("bloom", Context.MODE_PRIVATE) }

    const val ON = "on"
    const val BRIGHT = "bright"
    const val AUTODIM = "autodim"
    const val TIMER = "timer"
    const val CHARGE_ONLY = "chargeOnly"
    const val NIGHT = "night"
    const val NIGHT_FROM = "nightFrom"
    const val NIGHT_TO = "nightTo"
    const val MIN_BATT = "minBatt"
    const val POCKET = "pocket"
    const val POWER = "power"
    const val OEM_DONE = "oemDone"
    const val BLOCKED = "blocked"
    const val SLOW_LOCK = "slowLock"
    const val SEEN = "seen"
    const val ROUTE = "route"
    const val FAILS = "fails"
    const val FAILED_AT = "failedAt"
    const val DARK = "dark"
    const val NOTES = "notes"
    const val LOOK = "look"
    const val MINE = "mine"
    const val INTRO = "intro"
    const val INTRO_PHOTO = "introPhoto"
    const val MOTION = "motion"
    const val SPATIAL = "spatial"
    const val WELCOMED = "welcomed"
    const val THEME = "theme"
    const val UPDATES = "updates"
    const val UPDATE = "update"
    const val UPDATE_TOLD = "updateTold"
    const val UPDATE_LATER = "updateLater"
    const val UPDATE_GO = "updateGo"
    const val FAVS = "favs"
    const val AUTO = "auto"
    const val AUTO_FROM = "autoFrom"
    const val AUTO_AT = "autoAt"
    const val AUTO_BAG = "autoBag"
    const val ICON = "icon"
    const val PRO = "pro"

    fun b(k: String, d: Boolean): Boolean = sp.getBoolean(k, d)
    @JvmStatic fun i(k: String, d: Int): Int = sp.getInt(k, d)
    fun s(k: String, d: String): String = sp.getString(k, d) ?: d
    fun set(k: String, v: Boolean) { sp.edit().putBoolean(k, v).apply() }
    fun set(k: String, v: Int) { sp.edit().putInt(k, v).apply() }
    fun set(k: String, v: String) { sp.edit().putString(k, v).apply() }

    /** Off by default where budget phones often have a guessed, not real, proximity sensor. */
    fun pocket(): Boolean = b(POCKET, !Setup.guessesProximity())

    /** Whether the scenes move in depth as the phone is tilted. */
    fun spatial(): Boolean = b(SPATIAL, true)

    @JvmStatic fun on(): Boolean = b(ON, false)
    fun bright(): Int = i(BRIGHT, 14)

    /** The design now in use on the wallpaper, the lock screen and always-on. */
    fun look(): Look { val v = s(LOOK, ""); return if (v.isEmpty()) Catalog.first() else Look.from(v) }

    /** True while the quiet hours the user picked are running. Handles ranges that cross midnight. */
    fun inNight(minuteOfDay: Int): Boolean {
        if (!b(NIGHT, false)) return false
        return inRange(minuteOfDay, i(NIGHT_FROM, 23 * 60 + 30), i(NIGHT_TO, 6 * 60))
    }

    fun inRange(m: Int, from: Int, to: Int): Boolean {
        if (from == to) return false
        return if (from < to) m >= from && m < to else m >= from || m < to
    }
}
