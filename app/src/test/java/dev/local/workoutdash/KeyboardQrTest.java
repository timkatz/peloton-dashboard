package dev.local.workoutdash;

import android.graphics.Bitmap;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KeyboardQrTest {
    @Test public void scanKeepsLeadingZerosAndUsesFragment() throws Exception {
        int size = 164;
        Bitmap qr = CompanionKeyboard.keyboardQr("companion.example.test", "plex", "0012345678", size);
        int[] pixels = new int[size * size];
        qr.getPixels(pixels, 0, size, 0, 0, size, size);
        var source = new RGBLuminanceSource(size, size, pixels);
        var scan = new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source)));
        assertEquals("https://companion.example.test/#keyboard/plex/0012345678", scan.getText());
    }
}
