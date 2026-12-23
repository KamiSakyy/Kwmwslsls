package app.circlestudio.creator;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Exports the bundled clips with the real app code; scripts/verify_export.py inspects the MP4 files. */
public final class ExportInstrumentation extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            export("portrait.mp4", 1000, 6000);
            export("landscape60.mp4", 0, 3000);
            result.putString("export", "OK");
        } catch (Throwable e) {
            result.putString("export", "FAILED " + Log.getStackTraceString(e));
        }
        finish(Activity.RESULT_OK, result);
    }

    private void export(String name, long startMs, long durationMs) throws Exception {
        Context app = getTargetContext();
        File input = new File(app.getCacheDir(), name);
        try (InputStream in = getContext().getAssets().open(name); OutputStream out = new FileOutputStream(input)) {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        }
        File output = new File(app.getExternalFilesDir(null), "round_" + name);
        CircleComposer.compose(app, Uri.fromFile(input), output, 384, startMs, durationMs, true,
                1f, 0f, 0f, false, true, () -> false, (percent, label) -> Log.i("ExportCheck", percent + " " + label));
    }
}
