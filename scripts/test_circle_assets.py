import json
import pathlib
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
            "private int outputSize = RoundVideoExporter.ROUND_VIDEO_SIZE",
        ):
            self.assertIn(expected, main)
        self.assertIn("clipFrames", main)
        self.assertIn("OUTPUT_FPS = 30", main)
        self.assertIn("BooleanSupplier cancelled", composer)

    def test_local_conversion_and_optional_bot_upload_are_separate(self):
        main = (ROOT / "android/app/src/main/java/app/circlestudio/creator/MainActivity.java").read_text()
        manifest = (ROOT / "android/app/src/main/AndroidManifest.xml").read_text()
        self.assertIn("Intent.ACTION_OPEN_DOCUMENT", main)
        self.assertIn("Intent.ACTION_CREATE_DOCUMENT", main)
        self.assertIn("/sendVideoNote", main)
        self.assertIn("postVideoNote(token, chatId", main)
        self.assertIn("openInputStream(inputUri)", main)
        self.assertIn("new java.io.FileInputStream(rendered)", main)
        self.assertIn("android.permission.INTERNET", manifest)
        self.assertIn("input.setSaveEnabled(false)", main)

    def test_export_uses_telegram_recorder_parameters_and_container(self):
        exporter = (JAVA.parent / "RoundVideoExporter.java").read_text()
        for expected in (
            "ROUND_VIDEO_SIZE = 384",
            "ROUND_VIDEO_BITRATE = 1000 * 1024",
            "ROUND_AUDIO_BITRATE = 64 * 1024",
            "FRAME_RATE = 30",
            "IFRAME_INTERVAL = 1",
            "AUDIO_CHUNK_SAMPLES = 10",
            "new MP4Builder().createMovie",
            "new InstantCameraVideoEncoderOverlayHelper(size, size)",
        ):
            self.assertIn(expected, exporter)
        java = ROOT / "android/app/src/main/java"
        self.assertNotIn("MediaMuxer", "".join(p.read_text() for p in java.rglob("*.java")))
        for name in ("vert", "stage_0_frag", "stage_1_frag", "stage_2_frag", "stage_3_frag"):
            self.assertTrue((ROOT / f"android/app/src/main/res/raw/round_blur_{name}.glsl").is_file())


if __name__ == "__main__":
    unittest.main()
