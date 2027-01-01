package dev.local.workoutdash;

import java.util.List;

/** Synthetic devices and notifications only. Run with Java assertions enabled. */
public final class HeartBandTest {
    private record Band(String address, String name) {}

    public static void main(String[] args) {
        Band mine = new Band("saved", "Band"), other = new Band("different", "Band");
        assert HeartBand.connected("saved", List.of(other, mine), Band::address) == mine;
        assert HeartBand.connected("saved", List.of(other), Band::address) == null;
        assert HeartBand.connected(null, List.of(mine), Band::address) == null;
        assert HeartBand.connected("", List.of(mine), Band::address) == null;
        assert HeartBand.connected("saved", List.<Band>of(), Band::address) == null;

        assert HeartBand.measurement(null) == 0;
        assert HeartBand.measurement(new byte[]{0}) == 0;
        assert HeartBand.measurement(new byte[]{1, 72}) == 0; // incomplete 16-bit value
        assert HeartBand.measurement(new byte[]{0, (byte) 155}) == 155;
        assert HeartBand.measurement(new byte[]{1, 72, 0}) == 72;
        assert HeartBand.measurement(new byte[]{0x10, 70, 1, 2}) == 70;
    }
}
