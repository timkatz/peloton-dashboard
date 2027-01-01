package com.onepeloton.workoutservices.library.core.dto.metrics;

import android.os.*;

/** Wire marker for standalone tracking notifications on build 1041598. */
public enum MetricsCallbackType implements Parcelable {
    WORKOUT_STATE;
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int flags) { p.writeString(name()); }
    public static final Creator<MetricsCallbackType> CREATOR = new Creator<>() {
        public MetricsCallbackType createFromParcel(Parcel p) { return valueOf(p.readString()); }
        public MetricsCallbackType[] newArray(int n) { return new MetricsCallbackType[n]; }
    };
}
