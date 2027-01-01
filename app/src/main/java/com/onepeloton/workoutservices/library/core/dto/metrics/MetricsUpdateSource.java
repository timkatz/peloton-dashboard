package com.onepeloton.workoutservices.library.core.dto.metrics;

import android.os.BadParcelableException;
import android.os.Parcel;
import android.os.Parcelable;
import java.util.function.IntFunction;

/**
 * Local wire types for the three source markers in a Workout Services bundle.
 * Android 10 resolves names while unpacking the whole bundle, even for keys
 * Stride never reads. No Peloton classes are loaded from outside the app.
 * These markers convey no speed, incline or key information.
 */
public interface MetricsUpdateSource extends Parcelable {
    @Override default int describeContents() { return 0; }
    @Override default void writeToParcel(Parcel dest, int flags) { dest.writeInt(1); }

    static <T extends MetricsUpdateSource> Creator<T> marker(T value, IntFunction<T[]> array) {
        return new Creator<T>() {
            @Override public T createFromParcel(Parcel in) {
                if (in.readInt() != 1) throw new BadParcelableException("Unexpected metrics source format");
                return value;
            }
            @Override public T[] newArray(int size) { return array.apply(size); }
        };
    }

    final class App implements MetricsUpdateSource {
        public static final Creator<App> CREATOR = marker(new App(), App[]::new);
    }

    final class Hardware implements MetricsUpdateSource {
        public static final Creator<Hardware> CREATOR = marker(new Hardware(), Hardware[]::new);
    }

    final class Unknown implements MetricsUpdateSource {
        public static final Creator<Unknown> CREATOR = marker(new Unknown(), Unknown[]::new);
    }
}
