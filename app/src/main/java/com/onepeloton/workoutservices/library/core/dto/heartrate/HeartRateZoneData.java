package com.onepeloton.workoutservices.library.core.dto.heartrate;

import android.os.*;

/** Android 10 eagerly decodes bundles. Skip the known no-plan notice without reading its values. */
public final class HeartRateZoneData implements Parcelable {
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int flags) { throw new UnsupportedOperationException(); }
    public static final Creator<HeartRateZoneData> CREATOR = new Creator<>() {
        public HeartRateZoneData createFromParcel(Parcel p) {
            if (p.readInt() != 0) throw new BadParcelableException("Unexpected plan");
            int status = p.readInt();
            if (status == 1 && p.dataAvail() >= 44) p.setDataPosition(p.dataPosition() + 44);
            else if (status != 0) throw new BadParcelableException("Unexpected zone notice");
            return new HeartRateZoneData();
        }
        public HeartRateZoneData[] newArray(int n) { return new HeartRateZoneData[n]; }
    };
}
