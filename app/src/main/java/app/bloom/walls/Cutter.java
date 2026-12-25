package app.bloom.walls;

import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import com.google.android.gms.common.moduleinstall.InstallStatusListener;
import com.google.android.gms.common.moduleinstall.ModuleInstall;
import com.google.android.gms.common.moduleinstall.ModuleInstallClient;
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest;
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState;
import com.google.mlkit.common.MlKit;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions;

/**
 * Finds the subject of a photo with the model in Google Play services. The photo never leaves the phone:
 * Play services fetches the model once, and Bloom itself still has no internet permission.
 */
@TargetApi(24)
final class Cutter {
    interface Done { void result(float[] mask, String problem); }
    interface Busy { void say(String s); }

    private static boolean ready;
    private final Context c;
    private SubjectSegmenter seg;
    private ModuleInstallClient mods;
    private InstallStatusListener ear;
    private boolean closed, ran;

    Cutter(Context c) { this.c = c.getApplicationContext(); }

    static boolean possible() { return Build.VERSION.SDK_INT >= 24; }

    void run(Bitmap src, Busy busy, Done done) {
        if (!possible()) { fail(new UnsupportedOperationException("Android " + Build.VERSION.SDK_INT), done); return; }
        try {
            if (!ready) { MlKit.initialize(c); ready = true; }
            if (seg == null) seg = SubjectSegmentation.getClient(new SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build());
            mods = ModuleInstall.getClient(c);
            ran = false;
            mods.areModulesAvailable(seg).addOnSuccessListener(r -> {
                if (closed) return;
                if (r.areModulesAvailable()) { cut(src, busy, done); return; }
                busy.say("Google Play services is fetching the cutout tool. This happens once.");
                ear = u -> {
                    if (closed) return;
                    if (u.getInstallState() == InstallState.STATE_COMPLETED) { quiet(); cut(src, busy, done); }
                    else if (u.getInstallState() == InstallState.STATE_FAILED || u.getInstallState() == InstallState.STATE_CANCELED) { quiet(); done.result(null, "The cutout tool could not be fetched. Check your internet and try again. For now the depth map decides what stands in front."); }
                };
                mods.installModules(ModuleInstallRequest.newBuilder().addApi(seg).setListener(ear).build())
                        .addOnSuccessListener(x -> { if (x.areModulesAlreadyInstalled()) { quiet(); cut(src, busy, done); } })
                        .addOnFailureListener(e -> { quiet(); fail(e, done); });
            }).addOnFailureListener(e -> fail(e, done));
        } catch (RuntimeException | LinkageError e) { fail(e, done); }
    }

    private void cut(Bitmap src, Busy busy, Done done) {
        if (closed || ran) return;
        ran = true;
        busy.say("Finding the subject…");
        int n = src.getWidth() * src.getHeight();
        seg.process(InputImage.fromBitmap(src, 0)).addOnSuccessListener(r -> {
            java.nio.FloatBuffer f = r.getForegroundConfidenceMask();
            float[] m = null;
            float sum = 0;
            if (f != null && f.remaining() >= n) { m = new float[n]; f.get(m); for (float x : m) sum += x; }
            if (!closed) done.result(sum > n * .003f ? m : null, sum > n * .003f ? null : "No clear subject was found, so the depth map decides what stands in front.");
        }).addOnFailureListener(e -> fail(e, done));
    }

    private void fail(Throwable e, Done done) {
        android.util.Log.w("Bloom", "cutout unavailable", e);
        if (!closed) done.result(null, "Automatic cutout is not available on this phone, so the depth map decides what stands in front.");
    }

    private void quiet() { if (ear != null) { mods.unregisterListener(ear); ear = null; } }

    /** Whether the tool itself was there, found something or not. */
    boolean worked() { return ran; }

    void close() {
        closed = true;
        quiet();
        if (seg != null) seg.close();
    }
}
