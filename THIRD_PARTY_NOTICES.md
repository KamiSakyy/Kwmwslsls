# Third-party notices

## Telegram Android round-video overlay

This app uses the following overlay assets from the official Android source repository maintained by TelegramMessenger/DrKLO:

- `android/app/src/main/assets/plane_logo_plain.json`
- `android/app/src/main/assets/round_blur_overlay_text.png`

The export path includes a Java port of Telegram Android's `RoundVideoOverlayRenderer.java` in `android/app/src/main/java/app/circlestudio/creator/RoundVideoOverlayRenderer.java`; its GLES shader pipeline retains the upstream blur, temporal smoothing, mask and watermark geometry. Telegram's RLottie resource loading is adapted to the bundled Lottie Android library and Android asset files. `CircleComposer` feeds square source frames into the port through EGL and an external texture. The AVC encoder uses MediaCodec surface input and follows the upstream encoder-format shape (AVC, selected bitrate/FPS, one-second keyframe interval); `MediaMuxer` and the hardware codec remain platform-specific.

For the MP4 `ftyp` brand box, the app uses the same `com.googlecode.mp4parser` `FileTypeBox` API and the same brand list as Telegram Android's `MP4Builder.createFileTypeBox(false)`. If Android `MediaMuxer` emits a differently-sized `ftyp`, the app rewrites that atom and adjusts `stco`/`co64` chunk offsets before exposing the finished file.

Source (pinned revision): [`TelegramMessenger/Telegram-Android` commit `4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7`](https://github.com/TelegramMessenger/Telegram-Android/tree/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7).

Upstream sources: [`RoundVideoOverlayRenderer.java`](https://github.com/TelegramMessenger/Telegram-Android/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/utils/recorder/round/RoundVideoOverlayRenderer.java) and [`RoundVideoCodecRecorder.java`](https://github.com/TelegramMessenger/Telegram-Android/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/utils/recorder/round/RoundVideoCodecRecorder.java) and [`MP4Builder.java`](https://github.com/TelegramMessenger/Telegram-Android/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/messenger/video/MP4Builder.java). Telegram Android pins `com.googlecode.mp4parser:isoparser:1.0.6` for its ISO BMFF box writer.

The Telegram Android project is licensed under GNU GPL version 2. This application and the included derived overlay assets/code are distributed under GPL-2.0; see `LICENSE`.

Animation playback uses Airbnb Lottie Android, licensed under Apache-2.0: https://github.com/airbnb/lottie-android.

The official iOS implementation was also reviewed for comparison (Telegram-iOS revision `4334a025cfdfcbf10ed5d98d5f07914797e7c19f`, files `RoundVideoFrameProcessor.swift`, `RoundVideoDecoration.swift`, and `CameraRoundVideoFilter.swift`). It is a Metal/CoreVideo pipeline with platform-specific processing; it is not compiled into this Android app. Its blur/output choices differ from Android's renderer, so this app follows the Android renderer reference rather than claiming cross-platform pixel identity.

This is an unofficial, independent utility. It is not affiliated with or endorsed by Telegram. The Telegram name and logo in the rendered video are retained only as part of the requested Telegram-compatible format.
