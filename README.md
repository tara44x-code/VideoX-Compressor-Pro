# VideoX Compressor Pro 5.3.1

![VideoX Compressor Pro](app/src/main/res/drawable-nodpi/about_image.webp)

تطبيق أندرويد لضغط الفيديو وقصه وتحويله ودمجه واستخراج الصوت. كل المعالجة داخل الجهاز، والتطبيق لا يطلب صلاحية الإنترنت.

- المطور: مهند سات لنك
- الحزمة: `com.mohannadsatlink.videox`
- أقل إصدار: Android 8.0 (API 26)

## الأدوات

| الأداة | الوصف |
|---|---|
| الضغط | عالي (نحو 25% من الأصل) أو متوسط (50%) أو خفيف (75%)، أو حجم محدد بالميغابايت |
| القص | شريط بلقطات من الفيديو، مع الحفاظ على الدقة الأصلية |
| التحويل | MP4 (H.264 وH.265) و3GP وWebM وMKV وMOV وAVI |
| استخراج الصوت | MP3 وWAV وAAC وM4A وOGG |
| الدمج | مقاطع مختلفة الدقة والاتجاه، مع انتقال تلاشي اختياري |
| الدفعة | ضغط عدة فيديوهات بالتتابع |
| HDR | تحويل HLG وPQ إلى ألوان SDR صحيحة، أو الإبقاء على HDR على الأجهزة الداعمة |
| التعديل | تدوير وعكس وسرعة وتحسين صورة وصوت وحذف Metadata |

## دعم المعالجات

مكتبة FFmpeg المضمنة تدعم `arm64-v8a` و`x86_64` فقط. على أجهزة 32-bit يعمل الضغط والقص وMP3 وWAV، وتظهر رسالة واضحة في بقية الأدوات.

## البناء

يحتاج JDK 17 وAndroid SDK 35.

```sh
./gradlew assembleDebug
```

لنسخة موقّعة، انسخ `keystore.properties.example` إلى `keystore.properties` واملأه، ثم:

```sh
./gradlew assembleRelease
```

استخدم مفتاح التوقيع نفسه دائماً، وإلا يرفض الهاتف تثبيت التحديث. ملفات التوقيع مستثناة في `.gitignore`.

كل رفع إلى GitHub يبني APK تجريبياً ويشغّل الاختبار الذاتي على محاكي أندرويد 14. النتائج وملف APK في تبويب Actions.

## هيكل الكود

- `MainActivity`: الواجهة.
- `ProcessingService`: تشغيل كل العمليات بالخلفية.
- `VideoTranscoder` و`CodecSurface`: الضغط بمشفّر الهاتف.
- `FfmpegCommands` و`FfmpegTranscoder`: أوامر FFmpeg وتشغيلها.
- `FrameMath`: حسابات الأبعاد والفريمات ومعدل البت.
- `HdrShaders`: تحويل ألوان HDR على كرت الشاشة.
- `LevelPicker` و`NeonText`: بطاقات الضغط واسم التطبيق المتحرك.
- `SelfTest`: اختبار كل الأدوات على جهاز أو محاكي.
- `VideoMerger`: دمج سريع للمقاطع المتطابقة.
- `Mp3Transcoder` و`WavTranscoder`: الصوت على أجهزة 32-bit.

## المكتبات

- FFmpegKit مع FFmpeg، بترخيص LGPL v3.
- [TAndroidLame](https://github.com/naman14/TAndroidLame) مع LAME، بترخيص LGPL.
