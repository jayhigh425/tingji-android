# 编译听记 Android 版

这是无外部库的 Android Java 项目。源码内含预生成的课程索引、波形和音频。构建脚本使用 Windows 上的 Python 3、PowerShell 7、JDK 21、Android SDK Platform 37 与 Build-Tools 37。无需联网或 Gradle。按实际位置设定环境变量。

~~~powershell
$env:JAVA_HOME = 'D:\JDK\jdk-21'
$env:BUILD_TOOLS = 'D:\Android\sdk\build-tools\37.0.0'
$env:ANDROID_JAR = 'D:\Android\sdk\platforms\android-37\android.jar'
python -X utf8 build.py
~~~

构建产物位于 `gen/app/Tingji.apk`。首次编译时，构建脚本在 `gen/` 生成独立签名密钥。Windows DPAPI 将密钥密码绑定到当前 Windows 账户。发布版使用单独保管的签名材料。自己编译的 APK 通常无法直接覆盖发布版。请在独立设备或测试环境中安装自行编译的版本，并保留密钥和密码文件。切勿提交签名材料。

仓库中的 `assets/` 已包含构建所需的全部素材。`prepare.py` 仅记录原课程音频索引的生成方式，使用原始录制工程中的分段记录、讲稿、MP3 和 FFmpeg。编译和运行本项目无需调用它。为自己的录音添加知识点，请参阅[导入说明](Guide.md#为新录音批量添加知识点)。

## 播放与验证

- 版本 1.2.0 的应用包名为 cn.studyloop.listen。最低 Android 8.0，目标 SDK 36。
- assets 中含两门课程的 PCM、索引和波形。构建 APK 无需重新生成素材。
- Library.java 管理索引、旧分界线迁移、本机副本、笔记和学习状态。ReviewBackup.java 实现按课程导出和补充复习记录。
- VoiceTrack.java 从 APK 映射 PCM，按半开区间 [A,B) 进行样本级拼接，后台向 AudioTrack 供给音频。使用播放头确定当前位置和循环次数。LocalDecode.java 负责对短外部片段预解码。
- StudyService.java 管理播放、音频焦点、后台媒体会话、定时器和复述停顿。ReadAlong.java 为每段原文提供独立的点读和长按循环操作。MainActivity.java 负责界面，Art.java 绘制波形、图标和封面。
- 使用 python -X utf8 build.py --qa 构建隔离的静音测试应用，再用 python -X utf8 build.py --test 构建针对该应用的测试 APK。两个包名分别是 cn.studyloop.listen.qa 和 cn.studyloop.listen.qa.test。测试包不可用于正式版。
- 仅在空闲开发设备上运行测试。安装两个测试包后，用 adb shell am instrument -w cn.studyloop.listen.qa.test/cn.studyloop.listen.Verify 启动测试，在另一终端于 10 秒内执行 adb shell am start -n cn.studyloop.listen.qa/cn.studyloop.listen.MainActivity。测试将操作并还原隔离版的首选项。隔离版静音且不申请音频焦点。
- verification 目录提供各语段的时间和本次真机静音测试摘要。各时间均以原录音为准。测试会逐字节校验每个知识点首遍和第二遍送给音频输出层的数据，无法替代蓝牙耳机或扬声器的实听。
