# قنواتي

تطبيق أندرويد شخصي كيتابع قنوات يوتيوب: كيجيب ليك إشعار ملي كتنشر قناة فيديو جديد،
وكتشوف الفيديو داخل التطبيق بلا ما تخرج ليويتيوب.

## شنو كيدير

- **زيادة قناة**: كتلصق `@handle` ولا رابط القناة (`youtube.com/@x`، `/channel/UC...`، `/c/...`)
  ولا غير الـ id (`UC...`). التطبيق كيقلب على القناة، كيوريك سميتها باش تأكد، ومن بعد كيسجلها.
- **الإشعارات**: كل 15 دقيقة (أقل فترة كيسمح بها أندرويد) التطبيق كيقرا RSS ديال كل قناة
  وكيقارن آخر فيديو مع آخر واحد شفتو. أول مرة كيسجل غير آخر فيديو بلا ما يإشعرك.
- **المشاهدة داخل التطبيق**: الفيديو كيتشغل فـ WebView بالـ YouTube IFrame embed،
  واخا يكون التطبيق ديال يوتيوب مطفي.
- **الواجهة**: عربية، RTL، لائحة القنوات + فيد مشترك بأحدث الفيديوهات من جميع القنوات.

## بلا API key، بلا حساب، بلا سيرفر

التطبيق كيقرا الفيد الرسمي ديال يوتيوب:

```
https://www.youtube.com/feeds/videos.xml?channel_id=UCxxxx
```

وما كيحتاجش لا YouTube Data API لا Google Cloud لا backend. كلشي كيتم فالهافت.

## البناء

البناء كيتم أوتوماتيكيا فـ GitHub Actions عند كل push على `main`.
الـ APK كيتنشر فـ Releases:

[https://github.com/memoai27/yt-channels/releases/latest/download/yt-channels.apk](https://github.com/memoai27/yt-channels/releases/latest/download/yt-channels.apk)

التركيب: حمّل الـ APK، ومن بعد سمح بالتركيب من خارج Play Store فإعدادات الهافت.

### البناء عندك

```bash
gradle assembleDebug --no-daemon
# app/build/outputs/apk/debug/app-debug.apk
```

## تفاصيل تقنية

- Java، بلا Compose، بلا AppCompat.
- `namespace` = `com.ahmed.ytchannels`، AGP 8.1.4، Gradle 8.5، JDK 17.
- `compileSdk 34`، `minSdk 24`، `targetSdk 34`.
- الاعتمادية الوحيدة: `androidx.work:work-runtime:2.9.0`.
- الملفات: `MainActivity`، `PlayerActivity`، `ChannelStore`، `Rss`، `NewVideoWorker`.

## ملاحظات

- الإشعارات كتحتاج إذن على أندرويد 13+، التطبيق كيطلبو أول مرة كتحلو.
- بعض الأجهزة كتقتل الخدمات فالخلفية باش توفر البطارية؛ إلا ما وصلوش الإشعارات،
  سمح للتطبيق بالخدمة فالخلفية (Battery → Unrestricted).
