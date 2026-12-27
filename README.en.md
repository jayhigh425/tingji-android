# Tingji 听记 · Offline Android study player

[Download APK for Android 8.0+](https://github.com/jayhigh425/tingji-android/releases/download/v1.2.0/Tingji-v1.2.0.apk) · [Latest release](https://github.com/jayhigh425/tingji-android/releases/latest) · [Source archive](https://github.com/jayhigh425/tingji-android/releases/download/v1.2.0/Tingji-v1.2.0-source.zip) · [简体中文](README.md)

Tingji helps you study with recorded lessons on an Android phone or tablet. Practice listening, shadow a speaker or memorize a passage through A–B repeat and timed recall. The app interface and the two included courses are in Simplified Chinese.

## Listen to a specific passage

Tap a paragraph to start at its first word. Long-press to loop that paragraph. Switch between paragraph, topic and chapter loops without setting timestamps. The included Human Resource Management and Introduction to Public Policy recordings have 59 topics and 115 timed paragraphs.

| Tap to listen | Loop one paragraph | Browse a chapter |
|:---:|:---:|:---:|
| ![Tap to play from the highlighted paragraph](docs/images/tap-to-read.png) | ![Repeat a passage](docs/images/paragraph-loop.png) | ![Navigate a chapter by its transcript](docs/images/chapter-navigation.png) |

## Practice with your own MP3 files

1. Tap **导入** to import a local recording.
2. Tap **设 A** at the start and **设 B** at the end. Preview the edges with **微调**, then save with **保存**. The original audio stays intact.
3. Set the playback speed from 0.6× to 2×. Use **复述停顿** to hide the text and leave a pause for recall after each pass.

You can also import timestamped segments as a [JSON index](Guide.md#为新录音批量添加知识点). The app does not generate a transcript from unmarked audio. Long or unsupported selections may use the Android system player, where seeking precision varies.

## Offline use

No account or internet connection is required in the app. Imported recordings and study progress stay on your device. Export review notes before uninstalling. The backup is a plain JSON file and does not include audio.

The [versioned release](https://github.com/jayhigh425/tingji-android/releases/tag/v1.2.0) includes an APK, a source archive and SHA-256 checksums. The Java project includes all required audio assets. See [build instructions](BUILDING.md), [device verification](verification/check.txt) or [report an issue](https://github.com/jayhigh425/tingji-android/issues).
