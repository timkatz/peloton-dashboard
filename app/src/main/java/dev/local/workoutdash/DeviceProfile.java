package dev.local.workoutdash;

import android.os.Build;

/** Everything that differs between machines lives here. */
final class DeviceProfile {
    final String startLabel;

    private DeviceProfile(String startLabel) {
        this.startLabel = startLabel;
    }

    static DeviceProfile current() {
        if ("PLTN-TTR01".equals(Build.MODEL)) {
            return new DeviceProfile("Start walk");
        }
        // The Bike has not been checked yet, so stay generic.
        return new DeviceProfile("Start workout");
    }
}
