package com.astra.recorder.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

enum class Screen(val title: String) {
    Home("صفحه اصلی"),
    Record("تنظیمات ضبط"),
    Audio("تنظیمات صدا"),
    Quality("کیفیت تصویر"),
    Fps("نرخ فریم (FPS)"),
    Bubble("تنظیمات حباب"),
    Pen("تنظیمات قلم"),
    Noise("حذف نویز هوشمند"),
    Studio("Studio Voice"),
    Videos("مدیریت ویدیوها"),
    Permissions("مدیریت مجوزها"),
    About("درباره برنامه")
}

/** Bumped on every Activity resume so screens re-read permissions and files. */
object AppState {
    var resumeTick by mutableIntStateOf(0)
}
