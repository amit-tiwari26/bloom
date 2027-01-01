package app.bloom.walls

import android.app.Activity
import android.content.Context

/** The build from GitHub sells nothing: every wallpaper is open. */
object Shop {
    fun start(c: Context) { }
    fun price(): String? = null
    fun buy(a: Activity, done: (Boolean, String?) -> Unit) { done(true, null) }
    fun restore(c: Context, done: (Boolean, String?) -> Unit) { done(true, null) }
}
