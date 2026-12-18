package com.digicam.retro

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

enum class DateStyle(val label: String) {
    NONE("Off"),
    DIGICAM_ORANGE("Digicam orange"),
    DIGICAM_WHITE("Digicam white"),
    VHS("VHS time + PLAY"),
    CAMCORDER("Camcorder REC")
}

enum class FrameStyle(val label: String) {
    NONE("None"),
    POLAROID("Polaroid"),
    FILMSTRIP("Film strip"),
    BLACK_BORDER("Black border"),
    ROUNDED("Rounded black")
}

/** One complete "look": colour grade + overlays. Everything the filter engine needs. */
data class Look(
    val name: String,
    val category: String,
    val sat: Float = 1f,        // 0..2
    val con: Float = 1f,        // 0.5..1.8
    val bri: Float = 0f,        // -0.3..0.3
    val warm: Float = 0f,       // -1..1  (+ = warm/orange, - = cool/blue)
    val tint: Float = 0f,       // -1..1  (+ = magenta, - = green)
    val fade: Float = 0f,       // 0..0.4 lifted blacks
    val liftR: Float = 0f,      // -30..30 shadow colour push
    val liftG: Float = 0f,
    val liftB: Float = 0f,
    val tone: Int = 0,          // duotone colour (0 = none)
    val toneAmt: Float = 0f,    // 0..1
    val grain: Float = 0f,      // 0..1
    val vignette: Float = 0f,   // 0..1
    val bloom: Float = 0f,      // 0..1 glow on highlights (capture only)
    val blur: Float = 0f,       // 0..1 soft focus
    val dust: Float = 0f,       // 0..1 dust + scratches
    val leak: Int = 0,          // 0 = none, 1..8 light leak type
    val leakAmt: Float = 0.6f,  // 0..1
    val date: DateStyle = DateStyle.NONE,
    val frame: FrameStyle = FrameStyle.NONE,
    val custom: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("sat", sat.toDouble()); put("con", con.toDouble()); put("bri", bri.toDouble())
        put("warm", warm.toDouble()); put("tint", tint.toDouble()); put("fade", fade.toDouble())
        put("liftR", liftR.toDouble()); put("liftG", liftG.toDouble()); put("liftB", liftB.toDouble())
        put("tone", tone); put("toneAmt", toneAmt.toDouble())
        put("grain", grain.toDouble()); put("vignette", vignette.toDouble())
        put("bloom", bloom.toDouble()); put("blur", blur.toDouble()); put("dust", dust.toDouble())
        put("leak", leak); put("leakAmt", leakAmt.toDouble())
        put("date", date.name); put("frame", frame.name)
    }

    companion object {
        private fun JSONObject.f(key: String, def: Float): Float = optDouble(key, def.toDouble()).toFloat()

        fun fromJson(o: JSONObject): Look = Look(
            name = o.optString("name", "Custom"),
            category = "Mine",
            sat = o.f("sat", 1f), con = o.f("con", 1f), bri = o.f("bri", 0f),
            warm = o.f("warm", 0f), tint = o.f("tint", 0f), fade = o.f("fade", 0f),
            liftR = o.f("liftR", 0f), liftG = o.f("liftG", 0f), liftB = o.f("liftB", 0f),
            tone = o.optInt("tone", 0), toneAmt = o.f("toneAmt", 0f),
            grain = o.f("grain", 0f), vignette = o.f("vignette", 0f),
            bloom = o.f("bloom", 0f), blur = o.f("blur", 0f), dust = o.f("dust", 0f),
            leak = o.optInt("leak", 0), leakAmt = o.f("leakAmt", 0.6f),
            date = try { DateStyle.valueOf(o.optString("date", "NONE")) } catch (e: Exception) { DateStyle.NONE },
            frame = try { FrameStyle.valueOf(o.optString("frame", "NONE")) } catch (e: Exception) { FrameStyle.NONE },
            custom = true
        )
    }
}

object PresetStore {
    private const val PREF = "retrocam"
    private const val KEY = "custom_presets"

    fun load(ctx: Context): MutableList<Look> {
        val out = mutableListOf<Look>()
        try {
            val arr = JSONArray(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, "[]"))
            for (i in 0 until arr.length()) out.add(Look.fromJson(arr.getJSONObject(i)))
        } catch (e: Exception) {
            // corrupted data: start fresh
        }
        return out
    }

    fun save(ctx: Context, list: List<Look>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}

val LEAK_NAMES = listOf("None", "Orange glow", "Red corner", "Red edge", "Sunset", "Magenta", "Rainbow prism", "Pink top", "Amber")

object Presets {
    val original = Look("Original", "Basic")

    val categories = listOf("Digicam", "Film", "Dreamy", "Light Leak", "VHS", "Tones", "Frames")

    val all: List<Look> = listOf(
        original,

        // ---------------- DIGICAM / CCD ----------------
        Look("CCD Classic", "Digicam", sat = 1.15f, con = 1.2f, bri = 0.03f, warm = 0.15f, fade = 0.05f, grain = 0.25f, vignette = 0.25f, bloom = 0.25f, date = DateStyle.DIGICAM_ORANGE),
        Look("Flash Night", "Digicam", sat = 1.2f, con = 1.35f, bri = 0.05f, warm = 0.1f, grain = 0.3f, vignette = 0.45f, bloom = 0.3f, date = DateStyle.DIGICAM_ORANGE),
        Look("Y2K Silver", "Digicam", sat = 0.8f, con = 1.25f, warm = -0.2f, fade = 0.08f, liftB = 8f, grain = 0.2f, bloom = 0.2f, date = DateStyle.DIGICAM_WHITE),
        Look("S95 Compact", "Digicam", sat = 1.3f, con = 1.1f, warm = 0.05f, grain = 0.15f, vignette = 0.15f, date = DateStyle.DIGICAM_ORANGE),
        Look("G7X Sharp", "Digicam", sat = 1.1f, con = 1.25f, warm = -0.05f, grain = 0.1f, date = DateStyle.DIGICAM_WHITE),
        Look("X100 Warm", "Digicam", sat = 1.05f, con = 1.1f, warm = 0.3f, fade = 0.06f, grain = 0.2f, vignette = 0.2f),
        Look("T2 Point and Shoot", "Digicam", sat = 1.1f, con = 1.3f, warm = 0.12f, grain = 0.3f, vignette = 0.35f, date = DateStyle.DIGICAM_ORANGE),
        Look("Cyber Shot 03", "Digicam", sat = 1.25f, con = 1.15f, warm = -0.1f, liftB = 10f, bloom = 0.35f, grain = 0.15f, date = DateStyle.DIGICAM_WHITE),
        Look("Disposable Flash", "Digicam", sat = 1.2f, con = 1.3f, warm = 0.2f, grain = 0.4f, vignette = 0.5f, dust = 0.3f, date = DateStyle.DIGICAM_ORANGE),
        Look("Green Cast 99", "Digicam", sat = 1.05f, con = 1.15f, tint = -0.4f, liftG = 8f, grain = 0.3f, date = DateStyle.DIGICAM_ORANGE),
        Look("Overexposed Day", "Digicam", con = 1.1f, bri = 0.12f, warm = 0.1f, fade = 0.12f, bloom = 0.4f, grain = 0.15f, date = DateStyle.DIGICAM_ORANGE),
        Look("Blue Hour CCD", "Digicam", sat = 1.1f, con = 1.2f, warm = -0.3f, liftB = 12f, grain = 0.25f, date = DateStyle.DIGICAM_WHITE),

        // ---------------- FILM ----------------
        Look("Kodak Gold", "Film", sat = 1.15f, con = 1.1f, warm = 0.35f, fade = 0.07f, grain = 0.35f, vignette = 0.25f, dust = 0.15f),
        Look("Portra Soft", "Film", sat = 0.95f, con = 0.95f, warm = 0.15f, fade = 0.1f, grain = 0.2f, bloom = 0.15f),
        Look("Fuji Superia", "Film", sat = 1.2f, con = 1.1f, tint = -0.25f, liftG = 5f, grain = 0.3f, vignette = 0.2f),
        Look("Ektar Vivid", "Film", sat = 1.5f, con = 1.25f, warm = 0.1f, grain = 0.15f),
        Look("CineStill 800T", "Film", sat = 1.1f, con = 1.15f, warm = -0.25f, liftB = 10f, bloom = 0.45f, grain = 0.35f, leak = 3, leakAmt = 0.25f),
        Look("Tri-X B&W", "Film", sat = 0f, con = 1.4f, grain = 0.6f, vignette = 0.3f, dust = 0.2f),
        Look("HP5 Mono", "Film", sat = 0f, con = 1.2f, fade = 0.1f, grain = 0.45f, vignette = 0.2f),
        Look("Ilford Soft Mono", "Film", sat = 0f, con = 0.95f, fade = 0.15f, grain = 0.3f, bloom = 0.2f),
        Look("Sepia 1920", "Film", sat = 0f, con = 1.1f, fade = 0.1f, tone = Color.rgb(255, 224, 178), toneAmt = 1f, grain = 0.45f, vignette = 0.55f, dust = 0.5f),
        Look("Faded 70s", "Film", sat = 0.85f, warm = 0.3f, fade = 0.22f, grain = 0.4f, vignette = 0.3f, leak = 1, leakAmt = 0.4f),
        Look("Teal and Orange", "Film", sat = 1.15f, con = 1.2f, warm = 0.25f, liftG = 6f, liftB = 14f, grain = 0.2f),
        Look("35mm Grainy", "Film", sat = 1.05f, con = 1.15f, grain = 0.7f, vignette = 0.35f, dust = 0.4f, frame = FrameStyle.FILMSTRIP),
        Look("Super 8", "Film", sat = 0.9f, warm = 0.25f, fade = 0.15f, grain = 0.6f, vignette = 0.6f, blur = 0.3f, dust = 0.6f),
        Look("Redscale", "Film", con = 1.2f, warm = 0.6f, liftR = 25f, liftB = -20f, grain = 0.35f),
        Look("Cross Process", "Film", sat = 1.4f, con = 1.3f, tint = -0.5f, liftG = 8f, liftB = 10f, grain = 0.25f),
        Look("Expired Film", "Film", sat = 0.9f, warm = -0.1f, tint = 0.3f, fade = 0.25f, grain = 0.5f, dust = 0.5f, leak = 2, leakAmt = 0.4f),
        Look("Warm Matte", "Film", sat = 0.9f, con = 0.9f, warm = 0.2f, fade = 0.2f, grain = 0.15f),

        // ---------------- DREAMY ----------------
        Look("Dreamy Glow", "Dreamy", sat = 1.1f, bri = 0.06f, warm = 0.1f, fade = 0.1f, bloom = 0.7f, blur = 0.25f),
        Look("Soft Pink", "Dreamy", warm = 0.1f, tint = 0.3f, fade = 0.12f, liftR = 10f, bloom = 0.5f, blur = 0.2f),
        Look("Hazy Gold", "Dreamy", warm = 0.45f, fade = 0.15f, bloom = 0.6f, blur = 0.15f, leak = 1, leakAmt = 0.4f),
        Look("Sunset Leak", "Dreamy", sat = 1.2f, warm = 0.4f, bloom = 0.3f, grain = 0.25f, leak = 4, leakAmt = 0.7f),
        Look("Rainbow Prism", "Dreamy", bloom = 0.2f, grain = 0.3f, vignette = 0.3f, leak = 6, leakAmt = 0.75f),
        Look("Moody Blur", "Dreamy", sat = 0.9f, con = 1.3f, bri = -0.05f, liftB = 6f, vignette = 0.6f, blur = 0.3f, bloom = 0.35f),
        Look("Neon Night", "Dreamy", sat = 1.5f, con = 1.3f, liftR = 6f, liftB = 10f, vignette = 0.4f, bloom = 0.6f),
        Look("Lomo Burn", "Dreamy", sat = 1.35f, con = 1.4f, warm = 0.1f, grain = 0.35f, vignette = 0.8f, leak = 5, leakAmt = 0.45f),
        Look("Dream Haze Mono", "Dreamy", sat = 0.2f, fade = 0.15f, bloom = 0.6f, blur = 0.35f),
        Look("Cloud Nine", "Dreamy", sat = 0.85f, bri = 0.1f, fade = 0.2f, liftB = 6f, bloom = 0.5f, blur = 0.3f),
        Look("Golden Hour", "Dreamy", sat = 1.15f, con = 1.1f, warm = 0.5f, vignette = 0.25f, bloom = 0.35f, leak = 1, leakAmt = 0.45f),

        // ---------------- LIGHT LEAK ----------------
        Look("Leak Orange", "Light Leak", sat = 1.1f, warm = 0.15f, fade = 0.05f, grain = 0.25f, leak = 1, leakAmt = 0.7f),
        Look("Leak Red Corner", "Light Leak", sat = 1.1f, con = 1.1f, grain = 0.25f, leak = 2, leakAmt = 0.75f),
        Look("Leak Red Edge", "Light Leak", sat = 1.05f, con = 1.15f, grain = 0.3f, vignette = 0.3f, leak = 3, leakAmt = 0.7f),
        Look("Leak Sunset", "Light Leak", sat = 1.15f, warm = 0.25f, grain = 0.2f, leak = 4, leakAmt = 0.8f),
        Look("Leak Magenta", "Light Leak", sat = 1.1f, tint = 0.15f, grain = 0.25f, leak = 5, leakAmt = 0.7f),
        Look("Leak Prism", "Light Leak", grain = 0.2f, vignette = 0.2f, leak = 6, leakAmt = 0.85f),
        Look("Leak Pink", "Light Leak", warm = 0.1f, fade = 0.1f, bloom = 0.25f, grain = 0.2f, leak = 7, leakAmt = 0.7f),
        Look("Leak Amber", "Light Leak", sat = 1.1f, warm = 0.3f, grain = 0.3f, leak = 8, leakAmt = 0.75f),

        // ---------------- VHS / CAMCORDER ----------------
        Look("VHS 90s", "VHS", sat = 0.85f, con = 1.1f, fade = 0.12f, liftG = 4f, grain = 0.5f, vignette = 0.3f, blur = 0.2f, date = DateStyle.VHS),
        Look("Camcorder REC", "VHS", sat = 0.9f, con = 1.15f, liftB = 6f, grain = 0.4f, blur = 0.15f, date = DateStyle.CAMCORDER),
        Look("Home Video 05", "VHS", sat = 1.1f, warm = 0.15f, fade = 0.08f, grain = 0.35f, date = DateStyle.VHS),
        Look("Night Vision", "VHS", sat = 0f, con = 1.2f, tone = Color.rgb(150, 255, 160), toneAmt = 1f, grain = 0.7f, vignette = 0.5f, date = DateStyle.CAMCORDER),
        Look("Betamax Faded", "VHS", sat = 0.7f, warm = 0.2f, fade = 0.25f, grain = 0.5f, blur = 0.3f, date = DateStyle.VHS),

        // ---------------- COLOUR TONES ----------------
        Look("Duotone Blue", "Tones", sat = 0f, con = 1.1f, tone = Color.rgb(140, 170, 215), toneAmt = 1f, grain = 0.2f),
        Look("Duotone Amber", "Tones", sat = 0f, con = 1.1f, tone = Color.rgb(255, 195, 115), toneAmt = 1f, grain = 0.2f),
        Look("Violet Dusk", "Tones", sat = 0f, con = 1.1f, tone = Color.rgb(175, 150, 225), toneAmt = 1f, grain = 0.2f, vignette = 0.3f),
        Look("Forest Green", "Tones", sat = 0f, con = 1.15f, tone = Color.rgb(135, 195, 155), toneAmt = 1f, grain = 0.2f),
        Look("Rust Red", "Tones", sat = 0f, con = 1.15f, tone = Color.rgb(235, 140, 110), toneAmt = 1f, grain = 0.25f),
        Look("Cool Grey", "Tones", sat = 0.3f, con = 1.1f, warm = -0.3f, fade = 0.1f),

        // ---------------- FRAMES ----------------
        Look("Filmstrip B&W", "Frames", sat = 0f, con = 1.25f, grain = 0.5f, dust = 0.3f, frame = FrameStyle.FILMSTRIP),
        Look("Polaroid Classic", "Frames", sat = 1f, con = 0.95f, warm = 0.2f, fade = 0.12f, vignette = 0.3f, bloom = 0.15f, frame = FrameStyle.POLAROID),
        Look("Instax Mini", "Frames", sat = 1.1f, warm = 0.05f, fade = 0.1f, bloom = 0.2f, frame = FrameStyle.POLAROID, date = DateStyle.DIGICAM_ORANGE),
        Look("Black Border Cine", "Frames", sat = 1.1f, con = 1.25f, liftB = 8f, grain = 0.3f, frame = FrameStyle.BLACK_BORDER),
        Look("Rounded Retro", "Frames", sat = 1.1f, con = 1.15f, warm = 0.15f, grain = 0.3f, vignette = 0.3f, frame = FrameStyle.ROUNDED, date = DateStyle.DIGICAM_ORANGE)
    )
}
