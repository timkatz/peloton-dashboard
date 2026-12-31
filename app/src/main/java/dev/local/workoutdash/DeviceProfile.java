package dev.local.workoutdash;

import android.os.Build;

/** Everything that differs between machines lives here. */
final class DeviceProfile {
    /** "tread" offers walks and runs. Anything not checked yet is "other" and just says workout. */
    final String kind;

    private DeviceProfile(String kind) {
        this.kind = kind;
    }

    static DeviceProfile current() {
        return new DeviceProfile("PLTN-TTR01".equals(Build.MODEL) ? "tread" : "other");
    }
}
