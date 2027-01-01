package dev.local.workoutdash;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.util.Base64;
import android.view.View;
import java.io.ByteArrayOutputStream;

/** In-memory preview of a single supplied view, at most 960 by 540. */
final class DashboardFrame {
    private DashboardFrame() {}

    static Bitmap draw(View dashboard) {
        int width = dashboard.getWidth(), height = dashboard.getHeight();
        if (width < 1 || height < 1) return null;
        float scale = Math.min(1f, Math.min(960f / width, 540f / height));
        Bitmap bitmap = Bitmap.createBitmap(Math.max(1, Math.round(width * scale)),
            Math.max(1, Math.round(height * scale)), Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(bitmap);
            canvas.scale(scale, scale);
            dashboard.draw(canvas);
            return bitmap;
        } catch (RuntimeException ignored) {
            bitmap.recycle();
            return null;
        }
    }

    static String jpeg(Bitmap bitmap) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 72, out) || out.size() > 380_000) return "";
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }
}
