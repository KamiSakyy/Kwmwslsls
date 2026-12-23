package app.circlestudio.creator;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PorterDuff;

import com.airbnb.lottie.LottieComposition;
import com.airbnb.lottie.LottieCompositionFactory;
import com.airbnb.lottie.LottieDrawable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Resource access expected by the code ported from Telegram (AndroidUtilities / RLottieNative). */
public final class TelegramResources {
    private static volatile Context context;

    private TelegramResources() {}

    static void init(Context value) {
        context = value.getApplicationContext();
    }

    public static String readRes(int id) {
        try (InputStream in = context.getResources().openRawResource(id)) {
            return readAll(in);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read Telegram resource", e);
        }
    }

    public static Bitmap readWordmark() {
        try (InputStream in = context.getAssets().open("round_blur_overlay_text.png")) {
            Bitmap bitmap = BitmapFactory.decodeStream(in);
            if (bitmap == null) throw new IOException("bad wordmark");
            return bitmap;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read Telegram wordmark", e);
        }
    }

    public static Plane readPlane(int size) {
        try (InputStream in = context.getAssets().open("plane_logo_plain.json")) {
            LottieComposition composition = LottieCompositionFactory
                    .fromJsonStringSync(readAll(in), "telegram-round-plane").getValue();
            if (composition == null) throw new IOException("bad animation");
            return new Plane(composition, size);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read Telegram plane animation", e);
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = in.read(buffer)) >= 0) out.write(buffer, 0, read);
        return out.toString("UTF-8");
    }

    /** RLottie numbers frames from the start of the composition; Lottie frames are absolute. */
    public static final class Plane {
        private final LottieDrawable drawable = new LottieDrawable();
        private final int firstFrame;

        Plane(LottieComposition composition, int size) {
            drawable.setComposition(composition);
            drawable.setBounds(0, 0, size, size);
            firstFrame = Math.round(composition.getStartFrame());
        }

        public void getFrame(int frame, Bitmap into) {
            drawable.setFrame(firstFrame + frame);
            Canvas canvas = new Canvas(into);
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
            drawable.draw(canvas);
        }
    }
}
