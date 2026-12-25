package app.bloom.walls;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import java.io.File;

/** Debug builds only: renders each design to a file for the gallery cards. */
public class Shots extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        PendingResult r = goAsync();
        new Thread(() -> {
            ClockArt.frozen = 1795846140000L;
            if (i.getBooleanExtra("wide", false)) ClockArt.widest.set(true);
            File d = new File(c.getExternalFilesDir(null), "shots"); d.mkdirs();
            for (Catalog.Item k : Catalog.all()) for (int s = 0; s < 3; s++) { Bitmap b = Painter.still(c, k.look, s, 540, s == 1 ? 1080 : 1200, 0, 0, true); if (b != null) Catalog.write(b, new File(d, k.look.id + "_" + s + ".webp"), 90); }
            for (Look l : Catalog.mine()) { Bitmap b = Painter.still(c, l, 1, 540, 1080, 0, 0, true); if (b != null) Catalog.write(b, new File(d, l.id + "_1.webp"), 90); }
            ClockArt.frozen = 0;
            android.util.Log.i("Bloom", "shots done");
            r.finish();
        }).start();
    }
}
