# معمارية تطبيق مركز الكتاب للأندرويد

## البنية المختارة
يعتمد التطبيق على **غلاف أصلي بـ Kotlin + Jetpack Compose + Material 3** يحيط بتطبيق الويب المحلي المحفوظ داخل `android/app/src/main/assets/web/` ويُشغَّل عبر `WebViewAssetLoader` على النطاق الآمن `https://appassets.androidplatform.net/assets/web/index.html`.

## هيكل المستودع
- `/android`: مشروع الأندرويد الكامل (Kotlin، Compose، Gradle، `debug.keystore`).
- `/web`: ملفات تطبيق الويب الأصلية (`app/`، `index.html`، `sql/`، `tests/`).
- `/docs`: الوثائق التقنية ودليل التشغيل.
- `/.github/workflows/auto-unpack-build.yml`: مسار البناء التلقائي للـ APK.

## المزايا الأصلية المضافة
1. **دعم العربية افتراضياً (RTL)** مع إمكانية التبديل للإنجليزية (LTR) وتناسق الوضعين الفاتح والداكن.
2. **شاشات ترحيب (Onboarding)** تظهر عند أول تشغيل فقط مع زر تخطي وزر التالي/ابدأ الآن، تليها مطالبة تلقائية بالأذونات.
3. **جسور WebView (`AndroidBridge` + `android-bridge.js`)**:
   - ربط `localStorage` و`JavaScript` وزر الرجوع.
   - رفع الملفات والصور والصوت والفيديو عبر `onShowFileChooser`.
   - التقاط تحميلات `blob:` و`data:` وحفظها في التنزيلات أو مشاركتها عبر `FileProvider`.
   - فتح الروابط الخارجية (واتساب، تيليجرام، المتصفح) خارج WebView.
