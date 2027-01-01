package app.bloom.walls

import android.annotation.TargetApi
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallClient
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.mlkit.common.MlKit
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions

/**
 * Finds the subject of a photo with the model in Google Play services. The photo never leaves the phone:
 * Play services fetches the model once, and Bloom itself sends no photo anywhere.
 */
@TargetApi(24)
class Cutter(c: Context) {
    fun interface Done { fun result(mask: FloatArray?, problem: String?) }
    fun interface Busy { fun say(s: String) }

    private val c: Context = c.applicationContext
    private var seg: SubjectSegmenter? = null
    private lateinit var mods: ModuleInstallClient
    private var ear: InstallStatusListener? = null
    private var closed = false
    private var ran = false

    fun run(src: Bitmap, busy: Busy, done: Done) {
        if (!possible()) { fail(UnsupportedOperationException("Android " + Build.VERSION.SDK_INT), done); return }
        try {
            if (!ready) { MlKit.initialize(c); ready = true }
            val seg = this.seg ?: SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build())
            this.seg = seg
            mods = ModuleInstall.getClient(c)
            ran = false
            mods.areModulesAvailable(seg).addOnSuccessListener { r ->
                if (closed) return@addOnSuccessListener
                if (r.areModulesAvailable()) { cut(src, busy, done); return@addOnSuccessListener }
                busy.say("Google Play services is fetching the cutout tool. This happens once.")
                val e = InstallStatusListener { u ->
                    if (closed) return@InstallStatusListener
                    if (u.installState == InstallState.STATE_COMPLETED) { quiet(); cut(src, busy, done) }
                    else if (u.installState == InstallState.STATE_FAILED || u.installState == InstallState.STATE_CANCELED) { quiet(); done.result(null, "The cutout tool could not be fetched. Check your internet and try again. For now the depth map decides what stands in front.") }
                }
                ear = e
                mods.installModules(ModuleInstallRequest.newBuilder().addApi(seg).setListener(e).build())
                    .addOnSuccessListener { x -> if (x.areModulesAlreadyInstalled()) { quiet(); cut(src, busy, done) } }
                    .addOnFailureListener { x -> quiet(); fail(x, done) }
            }.addOnFailureListener { e -> fail(e, done) }
        } catch (e: RuntimeException) { fail(e, done) }
        catch (e: LinkageError) { fail(e, done) }
    }

    private fun cut(src: Bitmap, busy: Busy, done: Done) {
        if (closed || ran) return
        ran = true
        busy.say("Finding the subject…")
        val n = src.width * src.height
        seg!!.process(InputImage.fromBitmap(src, 0)).addOnSuccessListener { r ->
            val f: java.nio.FloatBuffer? = r.foregroundConfidenceMask
            var m: FloatArray? = null
            var sum = 0f
            if (f != null && f.remaining() >= n) { val a = FloatArray(n); m = a; f.get(a); for (x in a) sum += x }
            if (!closed) done.result(if (sum > n * .003f) m else null, if (sum > n * .003f) null else "No clear subject was found, so the depth map decides what stands in front.")
        }.addOnFailureListener { e -> fail(e, done) }
    }

    private fun fail(e: Throwable, done: Done) {
        android.util.Log.w("Bloom", "cutout unavailable", e)
        if (!closed) done.result(null, "Automatic cutout is not available on this phone, so the depth map decides what stands in front.")
    }

    private fun quiet() { ear?.let { mods.unregisterListener(it); ear = null } }

    /** Whether the tool itself was there, found something or not. */
    fun worked(): Boolean = ran

    fun close() {
        closed = true
        quiet()
        seg?.close()
    }

    companion object {
        private var ready = false

        fun possible(): Boolean = Build.VERSION.SDK_INT >= 24
    }
}
