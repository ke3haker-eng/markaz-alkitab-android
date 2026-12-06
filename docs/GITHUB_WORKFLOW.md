# دليل البناء والتحديث التلقائي من الهاتف عبر GitHub

## التثبيت لأول مرة
1. أنشئ مستودعاً على GitHub، وارفع إليه ملف `.github/workflows/auto-unpack-build.yml` أولاً (لأن GitHub يمنع تعديل ملفات `workflows` تلقائياً عبر `GITHUB_TOKEN`).
2. ارفع ملف المشروع المضغوط `markaz-alkitab-v2.5.0.zip` إلى جذر الفرع `main`.
3. سيعمل الـ Workflow تلقائياً:
   - يفك ضغط الملف (مع استثناء `.github/workflows/*`).
   - يحذف ملف الـ ZIP ويرفع الملفات المستخرجة تلقائياً.
   - يشغّل الاختبارات ويبني ملف APK موقّعاً بمفتاح `android/app/debug.keystore`.
   - يعيد تسمية الملف إلى `markaz-alkitab-v<versionName>.apk` ويرفعه في **Artifacts**.

## التحديثات اللاحقة دون تعارض توقيع
- تأكد من رفع `versionCode` بمقدار `1` وتحديث `versionName` في `android/app/build.gradle.kts` مع كل تحديث.
- بفضل وجود `android/app/debug.keystore` الثابت، يمكنك تثبيت كل APK جديد مباشرة فوق النسخة السابقة على الهاتف دون حذف التطبيق أو فقدان البيانات.
