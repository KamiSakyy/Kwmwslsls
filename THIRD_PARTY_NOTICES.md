# Third-party notices

## Telegram Android round-video overlay

This app uses the following overlay assets from the official Android source repository maintained by TelegramMessenger/DrKLO:

- `android/app/src/main/assets/plane_logo_plain.json`
- `android/app/src/main/assets/round_blur_overlay_text.png`

Code ported from [DrKLO/Telegram](https://github.com/DrKLO/Telegram):

- `org/telegram/ui/Components/InstantCameraVideoEncoderOverlayHelper.java`, `res/raw/round_blur_*.glsl`, and the encoder settings, drawing code and sampling shader of `InstantCameraView.java` (in `RoundVideoExporter.java`): commit `21f7d109da6ab3506c9e9577f98c6a38771ab335` (13.2.2). This recorder wrote the reference video described in `reference-metadata/`.
- `org/telegram/messenger/video/{MP4Builder,Mp4Movie,Track,Sample}.java`, and the decode/encode loop and NAL conversion of `RoundVideoTranscoder.java` and `RoundVideoMp4Writer.java`: commit `4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7` (13.4.6).

Local changes are listed at the top of each file. Telegram records from the camera; this app decodes a selected file, and applies a box filter first when the source is more than twice the output size.

The Telegram Android project is licensed under GNU GPL version 2. This application and the included derived overlay assets/code are distributed under GPL-2.0; see `LICENSE`.

MP4 boxes are written with isoparser 1.0.6 (Apache-2.0), the version Telegram uses: https://github.com/sannies/mp4parser.

Animation playback uses Airbnb Lottie Android, licensed under Apache-2.0: https://github.com/airbnb/lottie-android.

This is an unofficial, independent utility. It is not affiliated with or endorsed by Telegram. The Telegram name and logo in the rendered video are retained only as part of the requested Telegram-compatible format.
