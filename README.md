# EhssansList (Ehssan-s-list-app)

تطبيق Android بسيط لنشر مراجعات أفلام على مدونتك [ehssanslist.com](https://www.ehssanslist.com/)
بأقل جهد ممكن: تكتب اسم الفيلم بالإنجليزي، تختار النتيجة الصح من TMDb، تحط تقييمك، تختار
التريلر من نتائج يوتيوب، والتطبيق ينشر البوست مباشرة بنفس الصيغة اللي تستخدمها حالياً:

```
<اسم الفيلم> <السنة> <رقم>/10 [<معرّف فيديو يوتيوب>]
```
مع صورة الغلاف وعنوان مكرر تحتها، بالظبط متل البوستات الموجودة عندك.

## قبل أول استخدام — إعداد لمرة وحدة

التطبيق يحتاج 3 أشياء، كل وحدة منها مجانية:

### 1) مفتاح TMDb (لجلب الغلاف والعنوان والسنة)
- سوي حساب على https://www.themoviedb.org/ (مجاني)
- من إعدادات الحساب → API → اطلب "API Key (v3 auth)"
- انسخ المفتاح وحطه بالتطبيق (شاشة الإعداد)

### 2) مفتاح YouTube Data API (لجلب نتائج التريلر)
- روح https://console.cloud.google.com/ وسوي مشروع جديد (أو استخدم مشروع عندك)
- من "APIs & Services" → "Library" فعّل **YouTube Data API v3**
- من "Credentials" سوي **API Key** جديد وانسخه

### 3) تسجيل الدخول بجوجل للنشر على المدونة (Blogger API)
المدونة حقتك على Blogger، فالنشر يحتاج موافقتك عبر حسابك بجوجل (نفس الحساب المالك للمدونة).
بنفس مشروع Google Cloud اللي فوق:
- من "APIs & Services" → "Library" فعّل **Blogger API v3**
- من "APIs & Services" → "OAuth consent screen": اختر External، وحط بريدك كـ Test user
  (ما يحتاج نشر/مراجعة من جوجل، بس يشتغل وانت مضاف كـ test user)
- من "Credentials" → "Create Credentials" → "OAuth client ID" → النوع **Android**
  - Package name: `dev.ehssan.ehssanslist`
  - SHA-1: شغّل هذا الأمر بمجلد المشروع وانسخ قيمة SHA1:
    ```
    keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
    ```
- بعدها افتح التطبيق، اضغط "تسجيل الدخول بجوجل"، واختر نفس الحساب المالك للمدونة.

التطبيق ما يطلب من حسابك إلا صلاحية **Blogger** فقط (نشر البوستات) — ولا يقرأ إيميلاتك
أو أي شي ثاني.

## كيف مبني
- `Tmdb.kt` — البحث عن الفيلم (العنوان، السنة، رابط الغلاف).
- `YouTube.kt` — البحث عن التريلر، يرجع قائمة فيديوهات تختار منها.
- `Auth.kt` — تسجيل الدخول بجوجل والحصول على توكن محصور بصلاحية Blogger فقط.
- `Blogger.kt` — نشر البوست فعلياً عبر Blogger API v3.
- `MainActivity.kt` — الواجهة: بحث → اختيار الفيلم → التقييم → اختيار التريلر → نشر.

كل الطلبات مباشرة (HttpURLConnection + org.json) بدون مكتبات ثقيلة، بنفس روح باقي تطبيقاتك.
