package dev.local.workoutdash;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

/** Shared read-only contract for the supported System Plugin build. */
final class PluginMetrics {
    static final String PKG = "com.onepeloton.systempluginui";
    static final String ACTION = PKG + ".metrics.ISystemPluginMetrics";
    static final String SERVICE = PKG + ".services.metrics.ISystemPluginMetrics";
    static final String CALLBACK = SERVICE + "Callback";
    static final int REGISTER = 1, UNREGISTER = 2, UPDATE = 1;

    static boolean supported(Context app) {
        if (!"tread".equals(DeviceProfile.current().kind)) return false;
        try {
            PackageInfo info = app.getPackageManager().getPackageInfo(PKG, 0);
            return info.versionCode == 1011303 && info.applicationInfo != null
                && (info.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    static Intent intent() {
        return new Intent(ACTION).setClassName(PKG, PKG + ".services.metrics.SystemPluginMetricsService");
    }

    static boolean subscribe(Context app, IBinder service, IBinder listener, boolean add) {
        Parcel request = Parcel.obtain(), reply = Parcel.obtain();
        try {
            if (!supported(app) || !SERVICE.equals(service.getInterfaceDescriptor())) return false;
            request.writeInterfaceToken(SERVICE);
            request.writeStrongBinder(listener);
            if (!service.transact(add ? REGISTER : UNREGISTER, request, reply, 0)) return false;
            reply.readException();
            return true;
        } catch (RemoteException | RuntimeException e) { return false; }
        finally { request.recycle(); reply.recycle(); }
    }
}
