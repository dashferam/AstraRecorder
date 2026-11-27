package com.astra.recorder.settings

import android.content.Context

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("astra_settings", Context.MODE_PRIVATE)

    // Recording
    var quality by PrefState(prefs, "quality", "1080p")
    var fps by PrefState(prefs, "fps", 30)
    var audioMode by PrefState(prefs, "audio_mode", 1)
    var countdown by PrefState(prefs, "countdown", 3)
    var bitrate by PrefState(prefs, "bitrate", 2)
    var orientation by PrefState(prefs, "orientation", 0)

    // Floating bubble
    var bubbleEnabled by PrefState(prefs, "bubble_enabled", true)
    var bubbleSize by PrefState(prefs, "bubble_size", 64f)
    var bubbleOpacity by PrefState(prefs, "bubble_opacity", 0.9f)

    // Pen
    var penEnabled by PrefState(prefs, "pen_enabled", true)
    var penColor by PrefState(prefs, "pen_color", 0xFFA78BFA.toInt())
    var penWidth by PrefState(prefs, "pen_width", 6f)

    // Noise cancellation
    var ncEnabled by PrefState(prefs, "nc_enabled", true)
    var ncStrength by PrefState(prefs, "nc_strength", 0.6f)
    var ncAmbient by PrefState(prefs, "nc_ambient", true)
    var ncWind by PrefState(prefs, "nc_wind", true)
    var ncVibration by PrefState(prefs, "nc_vibration", true)
    var ncImpact by PrefState(prefs, "nc_impact", true)
    var ncFan by PrefState(prefs, "nc_fan", true)
    var ncBackground by PrefState(prefs, "nc_background", true)
    var ncSpeech by PrefState(prefs, "nc_speech", true)
    var ncMultiStage by PrefState(prefs, "nc_multistage", true)

    // Studio voice
    var studioEnabled by PrefState(prefs, "studio_enabled", true)
    var studioPreset by PrefState(prefs, "studio_preset", "natural")
    var stAi by PrefState(prefs, "st_ai", true)
    var stBoost by PrefState(prefs, "st_boost", false)
    var stBoostAmount by PrefState(prefs, "st_boost_amount", 0.3f)
    var stEq by PrefState(prefs, "st_eq", true)
    var stComp by PrefState(prefs, "st_comp", true)
    var stLimiter by PrefState(prefs, "st_limiter", true)
    var stDeEsser by PrefState(prefs, "st_deesser", true)
    var stGate by PrefState(prefs, "st_gate", false)
    var stWind by PrefState(prefs, "st_wind", true)

    // Studio voice fine-tuning (v3)
    var stWarmth by PrefState(prefs, "st_warmth", 0f)
    var stPresence by PrefState(prefs, "st_presence", 0f)
    var stAir by PrefState(prefs, "st_air", 0f)
    var stCompAmount by PrefState(prefs, "st_comp_amount", 1f)
    var stDeEssAmount by PrefState(prefs, "st_deess_amount", 1f)
    var stCeiling by PrefState(prefs, "st_ceiling", -1f)
    var stGateThr by PrefState(prefs, "st_gate_thr", -55f)

    // Enhance Voice (handling / wind / scratch removal + studio tone)
    var enhEnabled by PrefState(prefs, "enh_enabled", false)
    var enhStrength by PrefState(prefs, "enh_strength", 0.7f)
    var enhHandling by PrefState(prefs, "enh_handling", true)
    var enhScratch by PrefState(prefs, "enh_scratch", true)
    var enhTone by PrefState(prefs, "enh_tone", true)

    companion object {
        val AUDIO_MODES = listOf("فقط صدای سیستم", "صدای سیستم و میکروفن", "فقط میکروفن", "بدون صدا")
        val BITRATES = listOf("کم (فایل کوچک‌تر)", "متوسط (پیشنهادی)", "بالا (بهترین کیفیت)")
        val ORIENTATIONS = listOf("خودکار", "عمودی", "افقی")
        const val SAVE_FOLDER = "Movies/ASTRA"
    }
}
