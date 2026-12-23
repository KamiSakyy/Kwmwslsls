# Third-party notices

## Telegram Android round-video overlay

This app uses the following overlay assets from the official Android source repository maintained by TelegramMessenger/DrKLO:

- `android/app/src/main/assets/plane_logo_plain.json`
- `android/app/src/main/assets/round_blur_overlay_text.png`

The 48×48 Gaussian background pass, 1.75 sigma, 0.25 background brightness, antialiased radius+2 circular mask, 27-frame plane cadence, 20%-of-frame plane size, and lower-right wordmark placement are implemented in `CircleComposer.java` based on `RoundVideoOverlayRenderer.java`.

Source (pinned revision): [`TelegramMessenger/Telegram-Android` commit `4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7`](https://github.com/TelegramMessenger/Telegram-Android/tree/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7).

Upstream source file: [`RoundVideoOverlayRenderer.java`](https://github.com/TelegramMessenger/Telegram-Android/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/utils/recorder/round/RoundVideoOverlayRenderer.java).

The Telegram Android project is licensed under GNU GPL version 2. This application and the included derived overlay assets/code are distributed under GPL-2.0; see `LICENSE`.

Animation playback uses Airbnb Lottie Android, licensed under Apache-2.0: https://github.com/airbnb/lottie-android.

The official iOS implementation was also reviewed for comparison (Telegram-iOS revision `4334a025cfdfcbf10ed5d98d5f07914797e7c19f`, files `RoundVideoFrameProcessor.swift`, `RoundVideoDecoration.swift`, and `CameraRoundVideoFilter.swift`). It is a Metal/CoreVideo pipeline with platform-specific processing; it is not compiled into this Android app. Its blur/output choices differ from Android's renderer, so this app follows the Android renderer reference rather than claiming cross-platform pixel identity.

This is an unofficial, independent utility. It is not affiliated with or endorsed by Telegram. The Telegram name and logo in the rendered video are retained only as part of the requested Telegram-compatible format.
