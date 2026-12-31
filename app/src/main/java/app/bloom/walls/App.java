package app.bloom.walls;

import android.app.Application;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class App extends Application {
    /** Debug builds can pretend to be a phone that refuses to open apps while its screen is off. */
    static boolean simulateBlock() { return BuildConfig.DEBUG && P.b("simBlock", false); }
    /** ...or like one that opens them behind the lock screen, where nobody sees them. */
    static boolean simulateHidden() { return BuildConfig.DEBUG && P.b("simHide", false); }
    static void log(String s) { if (BuildConfig.DEBUG) android.util.Log.i("BLOOM", s); }

    /** Keeps the last few results on the phone, for the report a user can choose to copy. Nothing is sent. */
    static void note(String s) {
        log(s);
        String[] old = P.s(P.NOTES, "").split("\n");
        StringBuilder b = new StringBuilder(new SimpleDateFormat("d MMM HH:mm:ss", Locale.ENGLISH).format(new Date())).append("  ").append(s);
        for (int i = 0; i < old.length && i < 14; i++) if (!old[i].isEmpty()) b.append('\n').append(old[i]);
        P.set(P.NOTES, b.toString());
    }

    @Override public void onCreate() {
        super.onCreate();
        P.init(this);
        Ui.init(this);
        Catalog.init(this);
        Catalog.mend();
        new Thread(() -> Catalog.sweep(this), "bloom-sweep").start();
        Icons.watch(this);
    }
}
