# تطبيق خصوصية (Android - Kotlin)

## بناء ملف APK تلقائياً عبر GitHub (دون تثبيت Android Studio)
1. أنشئ مستودعاً جديداً (Repository) على **GitHub**.
2. فك ضغط هذا الملف وارفع جميع الملفات (بما فيها مجلد `.github`) إلى المستودع.
3. ادخل إلى تبويب **Actions** في المستودع، وبعد انتهاء عملية البناء حمّل ملف **`khususiya-apk`** من قسم **Artifacts**، ثم فك ضغطه وثبّت ملف `.apk` على هاتفك.

## أو التشغيل عبر Android Studio
1. افتح المجلد `khususiya-android` في **Android Studio**.
2. انتظر مزامنة **Gradle** ثم اضغط **Build > Build APK(s)**.
