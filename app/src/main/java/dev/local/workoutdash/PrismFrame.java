package dev.local.workoutdash;

import java.nio.ByteBuffer;

/**
 * Original Prism status layout, adapted from doudar/AfferFree TreadStatus
 * c1a44475b7da1d7d71a008ea595074c30102c9e0 (assets/licenses/AfferFree.txt).
 * Only the checked 256-byte example layout. Never retain the source packet.
 */
record PrismFrame(double mph, double grade) {
    static final int SIZE = 256;

    static PrismFrame decode(byte[] bytes) {
        if (bytes == null || bytes.length != SIZE) return null;
        ByteBuffer frame = ByteBuffer.wrap(bytes);
        if (frame.getInt(0) != 0xc0eeffc0 || frame.getInt(250) != 0xefbeadde) return null;
        int sum = 0;
        for (int i = 0; i < 250; i++) sum += bytes[i] & 255;
        if (sum != (frame.getShort(254) & 65535) || bytes[87] != 1) return null;
        int speed = bytes[92] & 255;
        int incline = bytes[93] & 255;
        // The adjacent fields at 94 and 95 are setpoints.
        if (speed > 125 || incline > 125) return null;
        return new PrismFrame(speed / 10.0, incline / 10.0);
    }
}
