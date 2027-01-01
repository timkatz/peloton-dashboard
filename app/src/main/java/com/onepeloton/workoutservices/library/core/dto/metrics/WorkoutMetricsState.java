package com.onepeloton.workoutservices.library.core.dto.metrics;

import android.os.*;

/** Only the inactive marker from build 1041598 is understood. */
public interface WorkoutMetricsState {
    final class Inactive implements Parcelable {
        public int describeContents() { return 0; }
        public void writeToParcel(Parcel p, int flags) { p.writeInt(1); }
        public static final Creator<Inactive> CREATOR = new Creator<>() {
            public Inactive createFromParcel(Parcel p) {
                if (p.readInt() != 1) throw new BadParcelableException("Unexpected state");
                return new Inactive();
            }
            public Inactive[] newArray(int n) { return new Inactive[n]; }
        };
    }
}
