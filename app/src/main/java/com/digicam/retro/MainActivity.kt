package com.digicam.retro

import android.Manifest
import android.app.AlertDialog
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.InputType
import android.text.TextUtils
import android.util.Size
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

@OptIn(ExperimentalCamera2Interop::class)
class MainActivity : ComponentActivity() {

    enum class Mode { NORMAL, FILTER, PRO }

    private val ACCENT = Color.parseColor("#FF9A2E")
    private val DIM = Color.parseColor("#2A2A2A")
    private val AWB_NAMES = listOf("AUTO", "INCANDESCENT", "FLUORESCENT", "DAYLIGHT", "CLOUDY")
    private val AWB_MODES = listOf(
        CameraMetadata.CONTROL_AWB_MODE_AUTO,
        CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT,
        CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT,
        CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
        CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
    )

    // ---- state
    private var mode = Mode.FILTER
    private var look: Look = Presets.all.first { it.name == "CCD Classic" }
    private var basePreset: Look = look
    private var customList = mutableListOf<Look>()
    private var category = "Digicam"
    private var editing = false

    private var lensFront = false
    private var flashMode = ImageCapture.FLASH_MODE_OFF
    private var timerSec = 0
    private var ratio16 = false
    private var counting = false
    private var comparing = false

    // pro settings
    private var manualExp = false
    private var manualFocus = false
    private var iso = 400
    private var shutterNs = 16_666_666L
    private var focusDist = 0f
    private var awbIndex = 0
    private var isoRange: android.util.Range<Int>? = null
    private var expRange: android.util.Range<Long>? = null
    private var minFocus = 0f

    // camera
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private val exec = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    // views
    private lateinit var previewFrame: FrameLayout
    private lateinit var stage: FrameLayout
    private lateinit var previewView: PreviewView
    private lateinit var overlay: OverlayView
    private lateinit var countdownText: TextView
    private lateinit var panelHost: FrameLayout
    private lateinit var flashBtn: TextView
    private lateinit var timerBtn: TextView
    private lateinit var ratioBtn: TextView
    private lateinit var thumb: ImageView
    private val modeTabs = mutableListOf<Pair<Mode, TextView>>()
    private val tileViews = mutableListOf<Pair<View, Look>>()
    private val sampleBmp: Bitmap by lazy { buildSample() }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startCamera() else toast("Camera permission is needed")
    }

    // =====================================================================
    // lifecycle
    // =====================================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        customList = PresetStore.load(this)
        buildUi()
        setMode(Mode.FILTER)
        refreshThumb()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        exec.shutdown()
        super.onDestroy()
    }

    // =====================================================================
    // UI building
    // =====================================================================

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun lp(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h, weight)

    private fun chip(text: String, onClick: () -> Unit): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(Color.WHITE)
        t.textSize = 12f
        t.gravity = Gravity.CENTER
        t.typeface = Typeface.DEFAULT_BOLD
        t.setPadding(dp(10), dp(8), dp(10), dp(8))
        t.setOnClickListener { onClick() }
        return t
    }

    private fun label(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(Color.LTGRAY)
        t.textSize = 12f
        t.setPadding(dp(12), dp(8), dp(12), dp(8))
        return t
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.BLACK)

        // ---- top bar
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(dp(6), dp(2), dp(6), dp(2))
        flashBtn = chip("FLASH OFF") { cycleFlash() }
        timerBtn = chip("TIMER OFF") { cycleTimer() }
        ratioBtn = chip("4:3") { toggleRatio() }
        val flipBtn = chip("FLIP") { lensFront = !lensFront; bindCamera() }
        val compareBtn = chip("HOLD = ORIGINAL") {}
        compareBtn.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { comparing = true; applyLook() }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { comparing = false; applyLook() }
            }
            true
        }
        for (b in listOf(flashBtn, timerBtn, ratioBtn, flipBtn)) top.addView(b, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(compareBtn, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f))
        root.addView(top, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // ---- preview area (stage keeps the exact camera aspect ratio)
        previewFrame = FrameLayout(this)
        stage = FrameLayout(this)
        previewView = PreviewView(this)
        previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        previewView.scaleType = PreviewView.ScaleType.FILL_CENTER
        overlay = OverlayView(this)
        overlay.sampler = { w, h -> findTextureView(previewView)?.getBitmap(w, h) }
        stage.addView(previewView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        stage.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        countdownText = TextView(this)
        countdownText.setTextColor(Color.WHITE)
        countdownText.textSize = 96f
        countdownText.gravity = Gravity.CENTER
        countdownText.visibility = View.GONE
        stage.addView(countdownText, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        previewFrame.addView(stage, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        previewFrame.addOnLayoutChangeListener { v, l, t, r, b, _, _, _, _ -> sizeStage(r - l, b - t) }
        root.addView(previewFrame, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // pinch zoom + tap to focus
        val scale = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val cam = camera ?: return true
                val z = cam.cameraInfo.zoomState.value?.zoomRatio ?: 1f
                cam.cameraControl.setZoomRatio(z * detector.scaleFactor)
                return true
            }
        })
        overlay.setOnTouchListener { _, ev ->
            scale.onTouchEvent(ev)
            if (ev.action == MotionEvent.ACTION_UP && !scale.isInProgress && ev.eventTime - ev.downTime < 250) {
                focusAt(ev.x, ev.y)
            }
            true
        }

        // ---- bottom: panel, mode tabs, shutter row
        panelHost = FrameLayout(this)
        panelHost.setBackgroundColor(Color.parseColor("#111111"))
        root.addView(panelHost, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.setBackgroundColor(Color.parseColor("#111111"))
        for ((m, name) in listOf(Mode.NORMAL to "NORMAL", Mode.FILTER to "FILTER", Mode.PRO to "PRO")) {
            val t = chip(name) { setMode(m) }
            modeTabs.add(m to t)
            tabs.addView(t, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(tabs, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val shutterRow = LinearLayout(this)
        shutterRow.orientation = LinearLayout.HORIZONTAL
        shutterRow.gravity = Gravity.CENTER_VERTICAL
        shutterRow.setPadding(dp(24), dp(8), dp(24), dp(10))
        shutterRow.setBackgroundColor(Color.parseColor("#111111"))

        thumb = ImageView(this)
        thumb.scaleType = ImageView.ScaleType.CENTER_CROP
        thumb.setBackgroundColor(DIM)
        thumb.setOnClickListener { openGallery() }
        shutterRow.addView(thumb, lp(dp(54), dp(54)))

        val spacer1 = View(this)
        shutterRow.addView(spacer1, lp(0, 1, 1f))

        val shutter = View(this)
        val shape = GradientDrawable()
        shape.shape = GradientDrawable.OVAL
        shape.setColor(Color.WHITE)
        shape.setStroke(dp(5), Color.parseColor("#888888"))
        shutter.background = shape
        shutter.setOnClickListener { capture() }
        shutterRow.addView(shutter, lp(dp(72), dp(72)))

        val spacer2 = View(this)
        shutterRow.addView(spacer2, lp(0, 1, 1f))
        shutterRow.addView(View(this), lp(dp(54), dp(54)))
        root.addView(shutterRow, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        setContentView(root)
    }

    private fun sizeStage(aw: Int, ah: Int) {
        if (aw <= 0 || ah <= 0) return
        val aspect = if (ratio16) 9f / 16f else 3f / 4f   // width / height
        var w = aw
        var h = (aw / aspect).toInt()
        if (h > ah) {
            h = ah
            w = (ah * aspect).toInt()
        }
        val cur = stage.layoutParams as FrameLayout.LayoutParams
        if (cur.width != w || cur.height != h) {
            stage.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.CENTER)
        }
    }

    private fun setMode(m: Mode) {
        val changedPro = (m == Mode.PRO) != (mode == Mode.PRO)
        mode = m
        for ((mm, t) in modeTabs) t.setTextColor(if (mm == m) ACCENT else Color.WHITE)
        if (changedPro && cameraProvider != null) bindCamera()
        applyLook()
        when (m) {
            Mode.NORMAL -> {
                panelHost.removeAllViews()
                panelHost.addView(label("Normal camera: plain photo, no filter. Pinch to zoom, tap to focus."))
            }
            Mode.FILTER -> buildFilterPanel()
            Mode.PRO -> buildProPanel()
        }
    }

    // =====================================================================
    // FILTER panel
    // =====================================================================

    private fun listFor(cat: String): List<Look> = when (cat) {
        "All" -> Presets.all + customList
        "Mine" -> customList
        else -> Presets.all.filter { it.category == cat }
    }

    private fun sameLook(a: Look, b: Look) = a.name == b.name && a.custom == b.custom

    private fun buildFilterPanel() {
        panelHost.removeAllViews()
        tileViews.clear()
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL

        if (editing) {
            col.addView(buildEditSheet())
        } else {
            // category chips
            val cats = listOf("All") + Presets.categories + listOf("Mine")
            val catRow = LinearLayout(this)
            catRow.orientation = LinearLayout.HORIZONTAL
            for (cat in cats) {
                val t = chip(cat) {
                    category = cat
                    buildFilterPanel()
                }
                t.setTextColor(if (cat == category) ACCENT else Color.LTGRAY)
                catRow.addView(t)
            }
            val catScroll = HorizontalScrollView(this)
            catScroll.isHorizontalScrollBarEnabled = false
            catScroll.addView(catRow)
            col.addView(catScroll)

            // preset tiles
            val tileRow = LinearLayout(this)
            tileRow.orientation = LinearLayout.HORIZONTAL
            tileRow.setPadding(dp(4), 0, dp(4), 0)
            val list = listFor(category)
            if (list.isEmpty()) tileRow.addView(label("No custom presets yet. Tap EDIT, adjust, then SAVE."))
            for (l in list) tileRow.addView(makeTile(l))
            val tileScroll = HorizontalScrollView(this)
            tileScroll.isHorizontalScrollBarEnabled = false
            tileScroll.addView(tileRow)
            col.addView(tileScroll)
            highlightTiles()
        }

        // action row
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        if (editing) {
            actions.addView(chip("DONE") { editing = false; buildFilterPanel() }, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            actions.addView(chip("SAVE AS PRESET") { askSaveName() }, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.5f))
            actions.addView(chip("RESET") { look = basePreset; applyLook(); buildFilterPanel() }, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        } else {
            actions.addView(chip("EDIT / CUSTOM") { editing = true; buildFilterPanel() }, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (look.custom) {
                actions.addView(chip("DELETE PRESET") { confirmDelete(look) }, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        col.addView(actions)
        panelHost.addView(col)
    }

    private fun makeTile(l: Look): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(dp(3), dp(3), dp(3), dp(3))
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setImageBitmap(swatch(l))
        col.addView(iv, lp(dp(60), dp(60)))
        val tv = TextView(this)
        tv.text = l.name
        tv.setTextColor(Color.WHITE)
        tv.textSize = 10f
        tv.maxLines = 1
        tv.ellipsize = TextUtils.TruncateAt.END
        tv.gravity = Gravity.CENTER
        col.addView(tv, lp(dp(60), ViewGroup.LayoutParams.WRAP_CONTENT))
        col.setOnClickListener {
            look = l
            basePreset = l
            applyLook()
            highlightTiles()
        }
        col.setOnLongClickListener {
            if (l.custom) confirmDelete(l)
            true
        }
        tileViews.add(col to l)
        return col
    }

    private fun highlightTiles() {
        for ((v, l) in tileViews) {
            v.setBackgroundColor(if (sameLook(l, basePreset)) Color.argb(110, 255, 154, 46) else Color.TRANSPARENT)
        }
    }

    private fun buildSample(): Bitmap {
        val b = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, 40f, Color.rgb(120, 170, 230), Color.rgb(250, 235, 215), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 72f, 40f, p)
        p.shader = LinearGradient(0f, 40f, 0f, 72f, Color.rgb(90, 140, 70), Color.rgb(120, 90, 60), Shader.TileMode.CLAMP)
        c.drawRect(0f, 40f, 72f, 72f, p)
        p.shader = null
        p.color = Color.rgb(200, 50, 45)
        c.drawRect(8f, 28f, 30f, 50f, p)
        p.color = Color.rgb(240, 200, 60)
        c.drawCircle(52f, 22f, 8f, p)
        p.color = Color.rgb(235, 190, 160)
        c.drawCircle(44f, 48f, 9f, p)
        return b
    }

    private fun swatch(l: Look): Bitmap {
        val out = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.colorFilter = ColorMatrixColorFilter(FilterEngine.colorMatrix(l))
        c.drawBitmap(sampleBmp, 0f, 0f, p)
        return out
    }

    private fun askSaveName() {
        val et = EditText(this)
        et.inputType = InputType.TYPE_CLASS_TEXT
        et.hint = "Preset name"
        et.setText(if (look.custom) look.name else look.name + " custom")
        AlertDialog.Builder(this)
            .setTitle("Save preset")
            .setView(et)
            .setPositiveButton("Save") { _, _ ->
                val name = et.text.toString().trim().ifEmpty { "My preset" }
                val saved = look.copy(name = name, category = "Mine", custom = true)
                customList.removeAll { it.name == name }
                customList.add(saved)
                PresetStore.save(this, customList)
                look = saved
                basePreset = saved
                category = "Mine"
                editing = false
                buildFilterPanel()
                toast("Saved \"$name\"")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDelete(l: Look) {
        AlertDialog.Builder(this)
            .setTitle("Delete \"${l.name}\"?")
            .setPositiveButton("Delete") { _, _ ->
                customList.removeAll { it.name == l.name }
                PresetStore.save(this, customList)
                if (sameLook(look, l)) {
                    look = Presets.original
                    basePreset = look
                    applyLook()
                }
                buildFilterPanel()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---- edit sheet with all parameters

    private fun f2(v: Float) = "%.2f".format(v)

    private fun buildEditSheet(): View {
        val sv = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(12), dp(4), dp(12), dp(4))
        sv.addView(col)

        fun s(label: String, lo: Float, hi: Float, v: Float, set: (Float) -> Unit) {
            col.addView(slider(label, lo, hi, v, { f2(it) }, { x -> set(x); applyLook() }, null))
        }
        s("Saturation", 0f, 2f, look.sat) { look = look.copy(sat = it) }
        s("Contrast", 0.5f, 1.8f, look.con) { look = look.copy(con = it) }
        s("Brightness", -0.3f, 0.3f, look.bri) { look = look.copy(bri = it) }
        s("Warmth", -1f, 1f, look.warm) { look = look.copy(warm = it) }
        s("Tint (green/magenta)", -1f, 1f, look.tint) { look = look.copy(tint = it) }
        s("Fade", 0f, 0.4f, look.fade) { look = look.copy(fade = it) }
        s("Shadow red", -30f, 30f, look.liftR) { look = look.copy(liftR = it) }
        s("Shadow green", -30f, 30f, look.liftG) { look = look.copy(liftG = it) }
        s("Shadow blue", -30f, 30f, look.liftB) { look = look.copy(liftB = it) }
        s("Grain", 0f, 1f, look.grain) { look = look.copy(grain = it) }
        s("Vignette", 0f, 1f, look.vignette) { look = look.copy(vignette = it) }
        s("Bloom (photo)", 0f, 1f, look.bloom) { look = look.copy(bloom = it) }
        s("Blur / soft focus", 0f, 1f, look.blur) { look = look.copy(blur = it) }
        s("Dust + scratches", 0f, 1f, look.dust) { look = look.copy(dust = it) }
        s("Light leak amount", 0f, 1f, look.leakAmt) { look = look.copy(leakAmt = it) }

        val leakBtn = chip("LEAK: " + LEAK_NAMES[look.leak]) {}
        leakBtn.setOnClickListener {
            look = look.copy(leak = (look.leak + 1) % LEAK_NAMES.size)
            leakBtn.text = "LEAK: " + LEAK_NAMES[look.leak]
            applyLook()
        }
        col.addView(leakBtn)

        val dateBtn = chip("DATE STAMP: " + look.date.label) {}
        dateBtn.setOnClickListener {
            val all = DateStyle.values()
            look = look.copy(date = all[(look.date.ordinal + 1) % all.size])
            dateBtn.text = "DATE STAMP: " + look.date.label
            applyLook()
        }
        col.addView(dateBtn)

        val frameBtn = chip("FRAME: " + look.frame.label) {}
        frameBtn.setOnClickListener {
            val all = FrameStyle.values()
            look = look.copy(frame = all[(look.frame.ordinal + 1) % all.size])
            frameBtn.text = "FRAME: " + look.frame.label
            applyLook()
        }
        col.addView(frameBtn)

        sv.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(210))
        return sv
    }

    private fun slider(
        name: String, lo: Float, hi: Float, value: Float,
        fmt: (Float) -> String, onChange: (Float) -> Unit, onRelease: (() -> Unit)?
    ): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val tv = TextView(this)
        tv.setTextColor(Color.WHITE)
        tv.textSize = 11f
        tv.text = name + "  " + fmt(value)
        row.addView(tv, lp(dp(130), ViewGroup.LayoutParams.WRAP_CONTENT))
        val sb = SeekBar(this)
        sb.max = 1000
        val span = if (hi > lo) hi - lo else 1f
        sb.progress = (((value - lo) / span) * 1000f).toInt().coerceIn(0, 1000)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (!fromUser) return
                val v = lo + span * p / 1000f
                tv.text = name + "  " + fmt(v)
                onChange(v)
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {
                onRelease?.invoke()
            }
        })
        row.addView(sb, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    // =====================================================================
    // PRO panel (manual controls, no filter)
    // =====================================================================

    private fun shutterLabel(ns: Long): String {
        val sec = ns / 1_000_000_000.0
        return if (sec >= 0.5) "%.1fs".format(sec) else "1/" + (1.0 / sec).roundToInt()
    }

    private fun buildProPanel() {
        panelHost.removeAllViews()
        val sv = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(12), dp(4), dp(12), dp(4))
        sv.addView(col)
        sv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(210))
        panelHost.addView(sv)

        val cam = camera
        if (cam == null) {
            col.addView(label("Camera not ready yet. Switch tabs and come back."))
            return
        }

        // exposure compensation
        val es = cam.cameraInfo.exposureState
        val er = es.exposureCompensationRange
        if (er.upper > er.lower) {
            val step = es.exposureCompensationStep.toFloat()
            col.addView(slider("EV", er.lower.toFloat(), er.upper.toFloat(), es.exposureCompensationIndex.toFloat(),
                { v -> "%+.1f".format(v.roundToInt() * step) },
                { v -> cam.cameraControl.setExposureCompensationIndex(v.roundToInt()) }, null))
        }

        // zoom
        col.addView(slider("ZOOM", 0f, 1f, cam.cameraInfo.zoomState.value?.linearZoom ?: 0f,
            { v -> (v * 100f).toInt().toString() + "%" },
            { v -> cam.cameraControl.setLinearZoom(v) }, null))

        // manual exposure
        val ir = isoRange
        val er2 = expRange
        if (ir != null && er2 != null) {
            col.addView(chip(if (manualExp) "EXPOSURE: MANUAL (tap for auto)" else "EXPOSURE: AUTO (tap for manual)") {
                manualExp = !manualExp
                bindCamera()
                buildProPanel()
            })
            if (manualExp) {
                val isoHi = minOf(ir.upper, 3200)
                iso = iso.coerceIn(ir.lower, isoHi)
                col.addView(slider("ISO", ir.lower.toFloat(), isoHi.toFloat(), iso.toFloat(),
                    { v -> v.toInt().toString() },
                    { v -> iso = v.toInt() },
                    { bindCamera() }))
                val lo = maxOf(er2.lower, 100_000L).toDouble()
                val hi = minOf(er2.upper, 500_000_000L).toDouble()
                shutterNs = shutterNs.coerceIn(lo.toLong(), hi.toLong())
                val p0 = (ln(shutterNs / lo) / ln(hi / lo)).toFloat()
                col.addView(slider("SHUTTER", 0f, 1f, p0,
                    { v -> shutterLabel((lo * exp(v * ln(hi / lo))).toLong()) },
                    { v -> shutterNs = (lo * exp(v * ln(hi / lo))).toLong() },
                    { bindCamera() }))
            }
        } else {
            col.addView(label("Manual ISO / shutter not supported by this camera."))
        }

        // manual focus
        if (minFocus > 0f) {
            col.addView(chip(if (manualFocus) "FOCUS: MANUAL (tap for auto)" else "FOCUS: AUTO (tap for manual)") {
                manualFocus = !manualFocus
                bindCamera()
                buildProPanel()
            })
            if (manualFocus) {
                col.addView(slider("FOCUS", 0f, minFocus, focusDist,
                    { v -> if (v < 0.1f) "far" else "%.0f cm".format(100f / v) },
                    { v -> focusDist = v },
                    { bindCamera() }))
            }
        }

        // white balance
        col.addView(chip("WHITE BALANCE: " + AWB_NAMES[awbIndex]) {
            awbIndex = (awbIndex + 1) % AWB_NAMES.size
            bindCamera()
            buildProPanel()
        })
    }

    private fun applyPro(ext: Camera2Interop.Extender<*>) {
        if (manualExp) {
            ext.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            ext.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            ext.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, shutterNs)
        }
        if (manualFocus) {
            ext.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
            ext.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDist)
        }
        if (awbIndex != 0) {
            ext.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, AWB_MODES[awbIndex])
        }
    }

    // =====================================================================
    // camera
    // =====================================================================

    private fun startCamera() {
        val f = ProcessCameraProvider.getInstance(this)
        f.addListener({
            cameraProvider = f.get()
            bindCamera()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val provider = cameraProvider ?: return
        provider.unbindAll()
        val ar = if (ratio16) AspectRatio.RATIO_16_9 else AspectRatio.RATIO_4_3

        val pb = Preview.Builder().setTargetAspectRatio(ar)
        val cb = ImageCapture.Builder()
            .setTargetAspectRatio(ar)
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setFlashMode(flashMode)
        if (mode == Mode.PRO) {
            applyPro(Camera2Interop.Extender(pb))
            applyPro(Camera2Interop.Extender(cb))
        }
        val preview = pb.build()
        preview.setSurfaceProvider(previewView.surfaceProvider)
        val ic = cb.build()
        imageCapture = ic

        val sel = if (lensFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        try {
            camera = provider.bindToLifecycle(this, sel, preview, ic)
        } catch (e: Exception) {
            toast("Could not open camera: " + e.message)
            return
        }
        loadCaps()
        sizeStage(previewFrame.width, previewFrame.height)
        previewView.post { applyLook() }
    }

    private fun loadCaps() {
        val cam = camera ?: return
        try {
            val ci = Camera2CameraInfo.from(cam.cameraInfo)
            isoRange = ci.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            expRange = ci.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            minFocus = ci.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        } catch (e: Exception) {
            isoRange = null
            expRange = null
            minFocus = 0f
        }
    }

    private fun focusAt(x: Float, y: Float) {
        val cam = camera ?: return
        val pt = previewView.meteringPointFactory.createPoint(x, y)
        cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(pt).build())
    }

    private fun cycleFlash() {
        flashMode = when (flashMode) {
            ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
            else -> ImageCapture.FLASH_MODE_OFF
        }
        imageCapture?.flashMode = flashMode
        flashBtn.text = when (flashMode) {
            ImageCapture.FLASH_MODE_AUTO -> "FLASH AUTO"
            ImageCapture.FLASH_MODE_ON -> "FLASH ON"
            else -> "FLASH OFF"
        }
    }

    private fun cycleTimer() {
        timerSec = when (timerSec) {
            0 -> 3
            3 -> 10
            else -> 0
        }
        timerBtn.text = if (timerSec == 0) "TIMER OFF" else "TIMER " + timerSec + "s"
    }

    private fun toggleRatio() {
        ratio16 = !ratio16
        ratioBtn.text = if (ratio16) "16:9" else "4:3"
        bindCamera()
    }

    // =====================================================================
    // live look on the preview
    // =====================================================================

    private fun applyLook() {
        val filterOn = mode == Mode.FILTER && !comparing
        val l = if (filterOn) look else Presets.original
        overlay.look = l
        applyPreviewEffect(l, filterOn)
    }

    private fun findTextureView(v: View): TextureView? {
        if (v is TextureView) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val r = findTextureView(v.getChildAt(i))
                if (r != null) return r
            }
        }
        return null
    }

    private fun applyPreviewEffect(l: Look, active: Boolean) {
        val filter = ColorMatrixColorFilter(FilterEngine.colorMatrix(l))
        if (Build.VERSION.SDK_INT >= 31) {
            if (!active) {
                previewView.setRenderEffect(null)
                return
            }
            var eff = RenderEffect.createColorFilterEffect(filter)
            if (l.blur > 0f) {
                val r = 1f + l.blur * 14f
                eff = RenderEffect.createChainEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP), eff)
            }
            previewView.setRenderEffect(eff)
        } else {
            val tv = findTextureView(previewView) ?: return
            if (active) {
                val paint = Paint()
                paint.colorFilter = filter
                tv.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
            } else {
                tv.setLayerType(View.LAYER_TYPE_NONE, null)
            }
        }
    }

    // =====================================================================
    // capture + save
    // =====================================================================

    private fun capture() {
        val ic = imageCapture ?: run { toast("Camera not ready"); return }
        if (counting) return
        if (timerSec > 0) {
            counting = true
            var i = timerSec
            fun tick() {
                if (i <= 0) {
                    countdownText.visibility = View.GONE
                    counting = false
                    doCapture(ic)
                    return
                }
                countdownText.text = i.toString()
                countdownText.visibility = View.VISIBLE
                i--
                handler.postDelayed({ tick() }, 1000)
            }
            tick()
        } else {
            doCapture(ic)
        }
    }

    private fun doCapture(ic: ImageCapture) {
        val lk: Look? = if (mode == Mode.FILTER) look else null
        val front = lensFront
        ic.takePicture(exec, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val rot = image.imageInfo.rotationDegrees
                val raw: Bitmap = try {
                    image.toBitmap()
                } finally {
                    image.close()
                }
                try {
                    val prepared = prepare(raw, rot, front)
                    val result = if (lk != null) {
                        val r = FilterEngine.apply(prepared, lk)
                        prepared.recycle()
                        r
                    } else prepared
                    val uri = saveBitmap(result)
                    result.recycle()
                    runOnUiThread {
                        toast(if (uri != null) "Saved to Pictures/RetroCam" else "Save failed")
                        refreshThumb()
                    }
                } catch (t: Throwable) {
                    runOnUiThread { toast("Capture failed: " + t.message) }
                }
            }

            override fun onError(exception: ImageCaptureException) {
                runOnUiThread { toast("Capture failed: " + exception.message) }
            }
        })
    }

    private fun prepare(src: Bitmap, rot: Int, mirror: Boolean): Bitmap {
        var b = src
        if (rot != 0 || mirror) {
            val m = Matrix()
            if (rot != 0) m.postRotate(rot.toFloat())
            if (mirror) m.postScale(-1f, 1f)
            b = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
            if (b !== src) src.recycle()
        }
        val mx = maxOf(b.width, b.height)
        if (mx > 4096) {
            val s = 4096f / mx
            val nb = Bitmap.createScaledBitmap(b, (b.width * s).toInt(), (b.height * s).toInt(), true)
            if (nb !== b) b.recycle()
            b = nb
        }
        return b
    }

    private fun saveBitmap(bmp: Bitmap): Uri? {
        val name = "RETRO_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
        val values = ContentValues()
        values.put(MediaStore.Images.Media.DISPLAY_NAME, name)
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/RetroCam")
        values.put(MediaStore.Images.Media.IS_PENDING, 1)
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        contentResolver.update(uri, values, null, null)
        return uri
    }

    // =====================================================================
    // gallery shortcut
    // =====================================================================

    private fun lastPhotoUri(): Uri? {
        val proj = arrayOf(MediaStore.Images.Media._ID)
        val cursor = contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj,
            MediaStore.Images.Media.RELATIVE_PATH + " LIKE ?", arrayOf("Pictures/RetroCam%"),
            MediaStore.Images.Media.DATE_ADDED + " DESC"
        ) ?: return null
        cursor.use {
            if (it.moveToFirst()) {
                return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it.getLong(0))
            }
        }
        return null
    }

    private fun refreshThumb() {
        try {
            val uri = lastPhotoUri() ?: return
            thumb.setImageBitmap(contentResolver.loadThumbnail(uri, Size(160, 160), null))
        } catch (e: Exception) {
            // no thumbnail yet
        }
    }

    private fun openGallery() {
        val uri = lastPhotoUri()
        if (uri == null) {
            toast("No photos yet")
            return
        }
        val i = Intent(Intent.ACTION_VIEW)
        i.setDataAndType(uri, "image/*")
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(i)
        } catch (e: Exception) {
            toast("No gallery app found")
        }
    }
}
