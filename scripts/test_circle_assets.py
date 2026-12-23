import json
import pathlib
import re
import struct
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
JAVA = ROOT / "android/app/src/main/java/app/circlestudio/creator/CircleComposer.java"
ASSETS = ROOT / "android/app/src/main/assets"


class TelegramOverlayAssetTests(unittest.TestCase):
    def test_official_lottie_is_present_and_has_expected_timeline(self):
        composition = json.loads((ASSETS / "plane_logo_plain.json").read_text())
        self.assertEqual(composition["w"], 512)
        self.assertEqual(composition["h"], 512)
        self.assertEqual(composition["fr"], 60)
        self.assertEqual(composition["ip"], 20)
        self.assertEqual(composition["op"] - composition["ip"], 54)
        self.assertGreaterEqual(len(composition["layers"]), 1)
        renderer = JAVA.read_text()
        self.assertIn("overlay.plane.setFrame(20 + (frame%LOGO_FRAMES)*2)", renderer)

    def test_official_telegram_wordmark_png_dimensions(self):
        png = (ASSETS / "round_blur_overlay_text.png").read_bytes()
        self.assertEqual(png[:8], b"\x89PNG\r\n\x1a\n")
        self.assertEqual(struct.unpack(">II", png[16:24]), (248, 248))

    def test_native_editor_covers_reference_interaction_features(self):
        main = (ROOT / "android/app/src/main/java/app/circlestudio/creator/MainActivity.java").read_text()
        composer = JAVA.read_text()
        for expected in (
            "MediaStore.ACTION_VIDEO_CAPTURE",
            "cropZoom",
            "cropPanX",
            "cropPanY",
            "mirror",
            "watermark",
            "chatPreview",
            "Отменить создание",
            "requestDisallowInterceptTouchEvent(true)",
            "private int outputSize = 320",
        ):
            self.assertIn(expected, main)
        self.assertIn("format.setInteger(MediaFormat.KEY_BIT_RATE, 531_426)", composer)
        self.assertIn("AVCProfileBaseline", composer)
        self.assertIn("KEY_MAX_B_FRAMES, 0", composer)
        self.assertIn("waitUntilFrameTime(realtimeEpochNs + ptsUs * 1000L, cancelled)", composer)
        self.assertIn("clipFrames", main)
        self.assertIn("OUTPUT_FPS = 30", main)
        self.assertIn("BooleanSupplier cancelled", composer)
        self.assertIn("cancelled.getAsBoolean()", composer)

    def test_bot_send_uses_selected_original_uri_without_composer(self):
        main = (ROOT / "android/app/src/main/java/app/circlestudio/creator/MainActivity.java").read_text()
        send_method = main[main.index("private boolean postVideoNote"):main.index("private void writeMultipartField")]
        self.assertIn("/sendVideoNote", send_method)
        self.assertIn("openInputStream(originalUri)", send_method)
        self.assertNotIn("CircleComposer", send_method)
        manifest = (ROOT / "android/app/src/main/AndroidManifest.xml").read_text()
        self.assertIn("android.permission.INTERNET", manifest)

    def test_renderer_uses_requested_video_circle_parameters(self):
        source = JAVA.read_text()
        for expected in (
            "BLUR_SIDE = 48",
            "GAUSSIAN_RADIUS = 4",
            "GAUSSIAN_SIGMA = 1.75",
            "outputSize*372f/1536f",
            "outputSize*.2f",
            "center+2f",
            "Math.exp(-(i*i)/(2*GAUSSIAN_SIGMA*GAUSSIAN_SIGMA))",
        ):
            self.assertIn(expected, source)


if __name__ == "__main__":
    unittest.main()

# CI workflow changes are validated on every Circle Studio build.

# The reference downloader workflow also gets exercised alongside asset tests.

# Keep source import covered by this workflow.
