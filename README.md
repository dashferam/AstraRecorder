# ASTRA Recorder — نسخه ۱ (رابط کاربری)

اپلیکیشن ضبط صفحه اندروید با Kotlin + Jetpack Compose، تم مشکی-بنفش و RTL فارسی.

## در نسخه ۱ چه هست
- ۱۲ صفحه + منوی کشویی (Drawer) و دکمه بازگشت
- تنظیمات ماندگار (SharedPreferences): ضبط، صدا، کیفیت، FPS، حباب، قلم، حذف نویز، Studio Voice
- بررسی واقعی توانایی انکودر H.264 دستگاه برای 720p/1080p/1440p/4K و FPS 24..120
- مدیریت مجوزها (میکروفن، Overlay، اعلان) با وضعیت زنده و راهنما
- مدیریت ویدیوها در `Movies/ASTRA`: لیست، بندانگشتی، پخش، اشتراک، حذف
- `VideoStorage.create()` برای ذخیره ویدیو در پوشه Movies آماده است
- آیکون Adaptive اختصاصی (بردار)

## هنوز نیست (نسخه ۲ به بعد)
ضبط واقعی MediaProjection، ضبط صدا، حباب و قلم Overlay، موتور Rust (`rust-engine/` فعلاً اسکلت است و به Gradle وصل نیست).

## ساخت
1. پوشه را در Android Studio (Koala یا جدیدتر) باز کنید و Sync کنید.
2. Run روی دستگاه/شبیه‌ساز Android 10+.


## نسخه ۲ و ۳
نسخه ۲: موتور ضبط واقعی (docs/V2_FEATURES_FA.md). نسخه ۳: حذف نویز و Studio Voice (docs/V3_FEATURES_FA.md).
