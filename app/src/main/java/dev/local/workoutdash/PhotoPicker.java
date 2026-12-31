package dev.local.workoutdash;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Parcelable;
import android.provider.MediaStore;
import android.webkit.ValueCallback;
import android.widget.Toast;
import java.io.File;

/** Gets one picture for the page's "Upload a photo": from the gallery, or a new one from the camera. */
final class PhotoPicker {
    static final int REQUEST = 41;
    private final Activity activity;
    private ValueCallback<Uri[]> waiting;

    PhotoPicker(Activity activity) {
        this.activity = activity;
        PhotoProvider.file(activity).delete(); // left from last time
    }

    void open(ValueCallback<Uri[]> callback) {
        answer(null);
        waiting = callback;
        PhotoProvider.file(activity).delete();
        Uri target = PhotoProvider.uri(activity);
        int access = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        Intent camera = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, target).addFlags(access);
        camera.setClipData(ClipData.newRawUri("", target));
        Intent gallery = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        Intent chooser = Intent.createChooser(gallery, "Choose a photo");
        if (camera.resolveActivity(activity.getPackageManager()) != null)
            chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Parcelable[] { camera });
        try {
            activity.startActivityForResult(chooser, REQUEST);
        } catch (ActivityNotFoundException e) {
            answer(null);
            Toast.makeText(activity, "No photo app on this tablet. Use the companion page.", Toast.LENGTH_LONG).show();
        }
    }

    void result(int code, Intent data) {
        File taken = PhotoProvider.file(activity);
        Uri picked = code == Activity.RESULT_OK && data != null ? data.getData() : null;
        if (picked == null && code == Activity.RESULT_OK && taken.length() > 0) picked = PhotoProvider.uri(activity);
        answer(picked == null ? null : new Uri[] { picked });
    }

    /** The page's file button stays dead until it hears back, so a cancel is answered too. */
    private void answer(Uri[] uris) {
        ValueCallback<Uri[]> callback = waiting;
        waiting = null;
        if (callback != null) callback.onReceiveValue(uris);
    }
}
