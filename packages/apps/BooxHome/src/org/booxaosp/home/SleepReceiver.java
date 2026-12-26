package org.booxaosp.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The system tells that the screen is about to go off and waits (briefly) for this to finish. */
public class SleepReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        PendingResult result = goAsync();
        LockScreen.get(context).sleep(result::finish);
    }
}
