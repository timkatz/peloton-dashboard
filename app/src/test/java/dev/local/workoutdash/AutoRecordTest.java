package dev.local.workoutdash;

import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic receiver timestamps. No tablet, permissions or service needed. */
public class AutoRecordTest {
    private final TreadStats stats = new TreadStats();

    private void sample(long ms, double speed, double grade, double miles) {
        stats.accept(new TreadStats.Reading(speed, grade, miles), ms);
    }

    @Test public void waitingAndStationaryValuesNeverCreatePeaksOrTime() {
        stats.recordAutomatic(1, true, 0, false, 0);
        sample(100, 0, 12, 1);
        sample(1100, 0, 12, 1.001);
        sample(2100, 3, 1, 1.002);
        sample(3100, 3, 1, 1.002);
        assertTrue(stats.snapshot(3100).contains("\"autoState\":\"waiting\""));
        assertFalse(stats.snapshot(3100).contains("peak_"));
        sample(4100, 4, 2, 1.004);
        String moving = stats.snapshot(4100);
        assertTrue(moving.contains("\"autoMs\":2000,"));
        assertTrue(moving.contains("\"peak_grade\":2.0"));
        assertTrue(moving.contains("\"autoState\":\"recording\""));
        sample(5100, 0, 10, 1.004);
        assertTrue(stats.snapshot(5100).contains("\"autoState\":\"paused\""));
        sample(6100, 3, 1, 1.01);
        sample(7100, 3, 1, 1.011);
        assertTrue(stats.snapshot(7100).contains("\"autoMs\":3000,"));
    }

    @Test public void neverBridgeGapsInvalidPacketsCounterJumpsOrPauses() {
        stats.recordAutomatic(1, true, 0, false, 0);
        sample(100, 3, 1, 0);
        sample(1100, 3, 1, .001);
        sample(7100, 3, 1, .005);
        sample(7200, 3, 1, 0);
        sample(7300, 3, 1, 1);
        sample(7400, 3, Double.NaN, 1.001);
        sample(7500, 3, 1, 1.002);
        sample(7600, 3, 1, Double.NaN);
        sample(7700, 3, 1, 1.003);
        stats.disconnected();
        sample(7800, 3, 1, 1.004);
        stats.recordAutomatic(1, false, 0, false, 8000);
        sample(8100, 3, 1, 1.005);
        stats.recordAutomatic(1, true, 0, false, 8200);
        sample(8300, 3, 1, 1.006);
        assertTrue(stats.snapshot(8300).contains("\"autoMs\":1000,"));
        assertTrue(stats.snapshot(8300).contains("\"partial\":true"));
        stats.record(0, false, false, 9000);
        assertEquals("{}", stats.snapshot(9000));
    }

    @Test public void timeoutCannotRearmFromAnotherPacketOrLap() {
        stats.recordAutomatic(1, true, 0, false, 0);
        sample(100, 3, 1, 0);
        stats.recordAutomatic(1, true, 0, false, 110000);
        sample(120000, 3, 1, 1);
        sample(121000, 3, 1, 1.001);
        assertTrue(stats.snapshot(121000).contains("\"autoState\":\"expired\""));
        assertFalse(stats.snapshot(121000).contains("mph"));
        stats.recordAutomatic(1, false, 0, false, 122000);
        stats.recordAutomatic(1, true, 0, false, 123000);
        sample(124000, 3, 1, 2);
        sample(125000, 3, 1, 2.001);
        assertTrue(stats.snapshot(125000).contains("\"autoMs\":1000,"));
    }

    @Test public void floatingBarNeedsExplicitConsentAndNeverReusesStaleReadings() {
        stats.record(1, true, false, 0);
        sample(100, 2, 5, 1);
        stats.showBar(2, true, 0, 100);
        assertEquals("", stats.readout(100, true));
        stats.showBar(1, true, 62000, 100);
        assertEquals("2.0 mph   5.0%", stats.readout(100, true));
        assertTrue(stats.readout(1100, false).startsWith("01:03"));
        sample(2000, Double.NaN, 4, 1.001);
        assertEquals("— mph   4.0%", stats.readout(2000, true));
        assertEquals("01:09", stats.readout(7100, true));
        stats.record(1, false, false, 8100);
        assertEquals("", stats.readout(8100, true));
        stats.record(1, true, false, 9100);
        assertEquals("", stats.readout(9100, true));
        stats.showBar(1, true, 0, 9200);
        stats.record(2, true, false, 9300);
        assertEquals("", stats.readout(9300, false));
    }
}
