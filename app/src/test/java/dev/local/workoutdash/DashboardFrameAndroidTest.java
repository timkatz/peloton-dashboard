package dev.local.workoutdash;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.util.Base64;
import android.view.View;
import android.widget.FrameLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DashboardFrameAndroidTest {
    @Test public void capturesOnlyDashboardAndLimitsSize() {
        var context = RuntimeEnvironment.getApplication();
        var root = new FrameLayout(context);
        View dash = new View(context), other = new View(context);
        assertNull(DashboardFrame.draw(dash));
        dash.setBackgroundColor(Color.GREEN);
        other.setBackgroundColor(Color.RED);
        root.addView(dash);
        root.addView(other);
        dash.layout(0, 0, 1920, 1080);
        other.layout(0, 0, 1920, 1080);
        Bitmap preview = DashboardFrame.draw(dash);
        assertNotNull(preview);
        byte[] data = Base64.decode(DashboardFrame.jpeg(preview), Base64.NO_WRAP);
        Bitmap decoded = BitmapFactory.decodeByteArray(data, 0, data.length);
        assertEquals(960, decoded.getWidth());
        assertEquals(540, decoded.getHeight());
        assertTrue(Color.green(decoded.getPixel(800, 200)) > 240);
        assertTrue(Color.red(decoded.getPixel(800, 200)) < 10);
        decoded.recycle();
        preview.recycle();
    }
}
