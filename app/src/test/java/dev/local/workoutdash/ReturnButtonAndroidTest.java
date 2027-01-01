package dev.local.workoutdash;

import android.content.ContextWrapper;
import android.content.ComponentName;
import android.content.Intent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public class ReturnButtonAndroidTest {
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void statsReuseReturnButtonWithoutExpandingItsTouchArea() {
        var button = new ReturnButtonService.ReturnButton(RuntimeEnvironment.getApplication(), "Stride");
        button.measure(0, 0);
        int width = button.getMeasuredWidth(), height = button.getMeasuredHeight();
        String original = button.getText().toString();
        for (String value : new String[] {"20.0 mph   25.0%", "— mph   0.0%", "Auto waiting", "01:20"}) {
            button.showStats(value);
            button.measure(0, 0);
            assertEquals(width, button.getMeasuredWidth());
            assertEquals(height, button.getMeasuredHeight());
            assertEquals(original + "\n" + value, button.getText().toString());
            assertEquals(2, button.getLineCount());
        }
        button.showStats("");
        assertEquals(original, button.getText().toString());
    }

    @Test public void bootAndOwnUpdateOnlyRestoreAnAlreadyAllowedButton() {
        int[] calls = {0};
        ContextWrapper context = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public ComponentName startForegroundService(Intent i) {
                assertEquals(ReturnButtonService.class.getName(), i.getComponent().getClassName());
                calls[0]++;
                return i.getComponent();
            }
            @Override public void startActivity(Intent i) { fail("No foreground activity"); }
        };
        BootReceiver receiver = new BootReceiver();
        ShadowSettings.setCanDrawOverlays(false);
        receiver.onReceive(context, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        assertEquals(0, calls[0]);
        ShadowSettings.setCanDrawOverlays(true);
        receiver.onReceive(context, new Intent(Intent.ACTION_PACKAGE_REPLACED));
        assertEquals(0, calls[0]);
        receiver.onReceive(context, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        assertEquals(1, calls[0]);
        receiver.onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertEquals(2, calls[0]);
    }
}
