package dev.local.workoutdash;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        // Android stops the old process on update. Restore just the existing
        // overlay when already permitted, without bringing an activity forward.
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {
            ReturnButtonService.start(c);
        }
    }
}
