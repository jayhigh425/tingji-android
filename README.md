# 听记 Tingji · 安卓离线复读机

**轻点朗读稿里的段落，从段首开始听。长按这一段，就能反复听。**

[下载 Android 安装包 · v1.2.0](https://github.com/jayhigh425/tingji-android/releases/download/v1.2.0/Tingji-v1.2.0.apk)　·　[最新发布](https://github.com/jayhigh425/tingji-android/releases/latest)　·　[使用说明](Guide.md)　·　[English](README.en.md)

听记是一款用于课程复习、听力精听和背诵的 Android 音频播放器。支持本地 MP3、A-B 循环复读、段落点读、章节循环和变速跟读。手机和平板均可使用，应用内无需联网或注册。

Tingji is an offline Android study player with A–B repeat, interactive transcripts, chapter loops and adjustable playback speed. The app interface is in Chinese.

| 轻点原文，从段首听 | 长按一段，反复听 | 滑动全章，跨节听 |
|:---:|:---:|:---:|
| ![听记安卓播放器，当前朗读的第二段以绿色高亮](docs/images/tap-to-read.png) | ![长按第一段后，下方本段循环按钮亮起](docs/images/paragraph-loop.png) | ![全章朗读稿中定位到第二个知识点](docs/images/chapter-navigation.png) |

## 下载与安装

支持 **Android 8.0 及以上**。下载 [Tingji-v1.2.0.apk](https://github.com/jayhigh425/tingji-android/releases/download/v1.2.0/Tingji-v1.2.0.apk) 后，在安卓设备上打开安装包。已有正式版的用户可以直接覆盖升级。保留原有应用数据，升级前也可以在课程菜单导出复习记录。

安装包约 87 MB，包含《人力资源管理》和《公共政策概论》的中文复习录音，共 59 个知识点和 115 个可点读段落。下载后即可离线使用。可在[版本发布页](https://github.com/jayhigh425/tingji-android/releases/tag/v1.2.0)查看源码包与 SHA-256 校验值。

## 用自己的 MP3 复读

1. 在首页点「导入」，选择本地音频。
2. 听到开头点「设 A」，听到结尾点「设 B」。可以整段循环，无需剪切原始录音。
3. 在「微调」里试听头尾，确认后保存片段，写下容易忘的词或复习提示。

内置课程已经标好时间。点章名或知识点，在朗读稿里轻点段落就能定位。波形下方可选「本段循环」「本节循环」或「本章循环」。普通 MP3 需要手动选区，也可以[导入配套的 JSON 时间索引](Guide.md#为新录音批量添加知识点)来批量建立片段。应用不会自动转写录音。

## 从听懂到背会

- **变速跟读**　支持 0.6 至 2 倍速，每段可以听 1、3、5 或 10 遍后自动切换。
- **遮词复述**　选「复述停顿」后，朗读结束时自动隐藏原文。试着自己背一遍，点文字区即可查看提示。
- **集中复习**　把薄弱知识点标为「待复习」，在复习夹里跨课程播放。支持书签、笔记、后台播放和定时暂停。
- **保护首字**　如果蓝牙耳机启动时漏字，可在「微调区间与起播保护」中增加预留静音。部分较长或编码不支持的外部选段会使用系统播放器，定位精度可能有所区别。

## 数据与源码

音频副本和进度保存在设备上。复习记录可按课程导出为明文 JSON，文件不包含原录音。卸载或清除数据前，请单独保存录音和导出的记录。

[完整源码包](https://github.com/jayhigh425/tingji-android/releases/download/v1.2.0/Tingji-v1.2.0-source.zip)　·　[构建与验证](BUILDING.md)　·　[Android Java 源码](src/cn/studyloop/listen)　·　[真机验证记录](verification/check.txt)　·　[反馈问题](https://github.com/jayhigh425/tingji-android/issues)
