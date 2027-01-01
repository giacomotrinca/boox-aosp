package org.booxaosp.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

/**
 * Clears the ghosting: one full refresh of what is on screen, without leaving the app. Asked by the dock (Launcher3),
 * by the shade and by Settings. The dock also asks here to turn the screen and
 * to close all the applications.
 */
public class Refresh extends BroadcastReceiver {
    private static final int EPDC_REFRESH = 1048; // SurfaceFlinger::onTransact

    @Override
    public void onReceive(Context context, Intent intent) {
        if ("org.booxaosp.home.action.ROTATE".equals(intent.getAction())) Light.rotate(context);
        else if ("org.booxaosp.home.action.CLOSE_ALL".equals(intent.getAction())) OpenApps.closeAll(context);
        else now(context);
    }

    static void now(Context context) {
        if (ask()) return;
        // A system image without the command: a black page, then a white one.
        context.startActivity(new Intent(context, CleanActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private static boolean ask() {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            IBinder flinger = (IBinder) Class.forName("android.os.ServiceManager")
                    .getMethod("getService", String.class).invoke(null, "SurfaceFlinger");
            data.writeInterfaceToken("android.ui.ISurfaceComposer");
            return flinger.transact(EPDC_REFRESH, data, reply, 0);
        } catch (RemoteException | ReflectiveOperationException | RuntimeException e) {
            Log.w("Refresh", "no full refresh from SurfaceFlinger: " + e);
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }
}
