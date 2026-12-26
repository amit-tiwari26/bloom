package app.bloom.walls;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    static final String CHECK = "app.bloom.walls.CHECK";

    @Override public void onReceive(Context c, Intent i) {
        String a = i == null ? null : i.getAction();
        if (CHECK.equals(a)) AodService.check(c);
        else if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)
                || "android.intent.action.QUICKBOOT_POWERON".equals(a)) {
            AodService.sync(c);
            Update.schedule(c);
            if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) Update.replaced(c);
        }
    }
}
