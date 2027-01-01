package dev.local.workoutdash;

import org.junit.Test;
import static org.junit.Assert.*;

public class BundledImageTest {
    @Test public void webViewServesBundledImagesAsBinary() {
        assertEquals("image/png", MainActivity.bundledImageType("/assets/alpine-abc.png"));
        assertEquals("image/png", MainActivity.bundledImageType("/assets/plex-xyz.png"));
        assertEquals("image/jpeg", MainActivity.bundledImageType("/art/work.jpg"));
        assertNull(MainActivity.bundledImageType("/assets/index.js"));
    }
}
