package dev.local.workoutdash;

import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class CompanionKeyboardTest {
    @Test public void originMustMatchTheSelectedWebsite() {
        assertEquals("accounts.spotify.com", CompanionKeyboard.destination("spotify", "https://accounts.spotify.com/login"));
        assertEquals("www.amazon.com", CompanionKeyboard.destination("audible", "https://www.amazon.com/ap/signin"));
        assertEquals("app.plex.tv", CompanionKeyboard.destination("plex", "https://app.plex.tv/desktop/"));
        assertEquals("accounts.google.com", CompanionKeyboard.destination("youtube", "https://accounts.google.com/"));
        for (String url : new String[]{null, "https://accounts.spotify.com.evil.test/", "https://www.amazon.com/",
                "https://accounts.spotify.com@evil.test/", "https://wrong@accounts.spotify.com/",
                "http://accounts.spotify.com", "https://accounts.spotify.com:8000", "file:///local", "https://dash.local/"})
            assertNull(CompanionKeyboard.destination("spotify", url));
        assertNull(CompanionKeyboard.destination("peloton", "https://www.onepeloton.com/"));
    }
}
