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
            "private int outputSize = 384",
            "size384.setOnClickListener(v -> setSize(384))",
        ):
            self.assertIn(expected, main)
        self.assertIn("format.setInteger(MediaFormat.KEY_BIT_RATE, 356_750)", composer)
        self.assertIn("COLOR_FormatSurface", composer)
        self.assertIn("MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)", composer)
        self.assertNotIn("MediaFormat.KEY_PROFILE", composer)
        self.assertNotIn("MediaFormat.KEY_LEVEL", composer)
        self.assertIn("encoder.signalEndOfInputStream()", composer)
        self.assertIn("EGL_RECORDABLE_ANDROID", composer)
        self.assertNotIn("waitUntilFrameTime", composer)  # Offline encoding keeps timestamps without artificial throttling.
        self.assertIn("clipFrames", main)
        self.assertIn("OUTPUT_FPS = 20", main)
        self.assertIn("private static final int FPS = 20", composer)
        self.assertIn("BooleanSupplier cancelled", composer)
        self.assertIn("cancelled.getAsBoolean()", composer)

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

    def test_official_android_gl_renderer_port_is_in_export_path(self):
        source = (ROOT / "android/app/src/main/java/app/circlestudio/creator/RoundVideoOverlayRenderer.java").read_text()
        composer = JAVA.read_text()
        for expected in (
            "BLUR_SIZE = 48",
            "BACKGROUND_GAUSSIAN_KERNEL_RADIUS = 4",
            "BACKGROUND_GAUSSIAN_SIGMA = 1.75f",
            "TEMPORAL_TIME_CONSTANT_NS = 280_000_000.0",
            "LOGO_FRAME_COUNT = 27",
            "radius = center + 2f",
            "texture2D(sTexture, vTextureCoord)",
        ):
            self.assertIn(expected, source)
        self.assertIn("RoundVideoOverlayRenderer(appContext", composer)
        self.assertIn("telegramRenderer.render(textureId", composer)
        self.assertIn("Telegram-Android` commit `4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7", (ROOT / "THIRD_PARTY_NOTICES.md").read_text())

    def test_sample_video_metadata_is_the_export_target(self):
        report = json.loads((ROOT / "technical-reference/telegram-sample-ffprobe.json").read_text())
        fmt = report["format"]
        self.assertEqual(fmt["tags"]["major_brand"], "isom")
        self.assertEqual(fmt["tags"]["compatible_brands"], "isomiso2avc1mp41")
        video = next(stream for stream in report["streams"] if stream["codec_type"] == "video")
        audio = next(stream for stream in report["streams"] if stream["codec_type"] == "audio")
        self.assertEqual((video["width"], video["height"], video["r_frame_rate"]), (384, 384, "20/1"))
        self.assertEqual((video["profile"], video["level"]), ("Constrained Baseline", 20))
        self.assertEqual((audio["codec_name"], audio["profile"], audio["sample_rate"], audio["channels"]), ("aac", "LC", "48000", 1))
        main = (ROOT / "android/app/src/main/java/app/circlestudio/creator/MainActivity.java").read_text()
        composer = JAVA.read_text()
        self.assertIn("private int outputSize = 384", main)
        self.assertIn("private static final int FPS = 20", composer)
        self.assertIn("KEY_BIT_RATE, 356_750", composer)
        ftyp = (ROOT / "android/app/src/main/java/app/circlestudio/creator/TelegramIsomFtyp.java").read_text()
        gradle = (ROOT / "android/app/build.gradle").read_text()
        self.assertIn("TelegramIsomFtyp.rewrite(output)", composer)
        self.assertIn("new FileTypeBox(\"isom\", 512, compatibleBrands)", ftyp)
        self.assertIn("compatibleBrands.add(\"avc1\")", ftyp)
        self.assertIn("patchChunkOffsets(temp, delta)", ftyp)
        self.assertIn("com.googlecode.mp4parser:isoparser:1.0.6", gradle)

    def test_renderer_uses_requested_video_circle_parameters(self):
        source = (ROOT / "android/app/src/main/java/app/circlestudio/creator/RoundVideoOverlayRenderer.java").read_text()
        for expected in (
            "BLUR_SIZE = 48",
            "BACKGROUND_GAUSSIAN_KERNEL_RADIUS = 4",
            "BACKGROUND_GAUSSIAN_SIGMA = 1.75f",
            "TEMPORAL_TIME_CONSTANT_NS = 280_000_000.0",
            "texture2D(bTexture, vScreenTextureCoord).rgb * 0.25",
            "float radius = center + 2f",
            "Math.round(outputSize * 372f / 1536f)",
            "Math.round(outputSize * 0.2f)",
        ):
            self.assertIn(expected, source)


if __name__ == "__main__":
    unittest.main()

# CI workflow changes are validated on every Circle Studio build.

# The reference downloader workflow also gets exercised alongside asset tests.

# Keep source import covered by this workflow.
