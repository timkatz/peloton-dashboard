package dev.local.workoutdash;

import java.util.List;
import java.util.function.Function;

/** Selection and packet checks for the standard BLE heart-rate service. */
final class HeartBand {
    private HeartBand() {}

    // A system connection may belong to any app and may never advertise again.
    // Only use the address the current profile explicitly chose.
    static <T> T connected(String saved, List<T> devices, Function<T, String> address) {
        if (saved == null || saved.isEmpty()) return null;
        for (T device : devices) {
            if (saved.equals(address.apply(device))) return device;
        }
        return null;
    }

    static int measurement(byte[] data) {
        if (data == null || data.length < 2) return 0;
        if ((data[0] & 1) == 0) return data[1] & 0xff;
        if (data.length < 3) return 0;
        return (data[1] & 0xff) | ((data[2] & 0xff) << 8);
    }
}
