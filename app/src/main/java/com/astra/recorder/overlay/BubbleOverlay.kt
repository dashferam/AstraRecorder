package com.astra.recorder.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.astra.recorder.settings.SettingsStore
import kotlin.math.abs

/**
 * Floating bubble (drag, pen, stop) plus a full-screen drawing layer, both shown only while recording.
 * Strokes are part of the screen, so MediaProjection records them.
 * NOTE: Android has no public API that hides only the bubble from full-screen capture,
 * so the bubble and its menu can also appear in the video.
 */
class BubbleOverlay(private val context: Context, private val onStop: () -> Unit) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val store = SettingsStore(context)
    private val density = context.resources.displayMetrics.density

    private val colors = intArrayOf(
        0xFF38BDF8.toInt(), // light blue
        0xFF22C55E.toInt(), // green
        0xFFFACC15.toInt(), // yellow
        0xFFFFFFFF.toInt(), // white
        0xFFEF4444.toInt(), // red
        0xFFA855F7.toInt()  // purple
    )

    private var selectedColor = colors[0]
    private var expanded = false
    private var penOn = false

    private var drawView: DrawView? = null
    private var drawParams: WindowManager.LayoutParams? = null
    private var bubbleView: LinearLayout? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    private fun dp(v: Float): Int = (v * density + 0.5f).toInt()

    /** Returns false if the overlay windows could not be added. Safe to call twice. */
    fun show(): Boolean {
        if (bubbleView != null) return true
        return try {
            // Drawing layer is added first so the bubble always stays above it.
            val draw = DrawView(context)
            val dParams = baseParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT).apply {
                flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                alpha = PASS_THROUGH_ALPHA
                if (Build.VERSION.SDK_INT >= 30) {
                    fitInsetsTypes = 0
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            wm.addView(draw, dParams)
            drawView = draw
            drawParams = dParams

            val bubble = object : LinearLayout(context) {
                override fun onConfigurationChanged(newConfig: Configuration?) {
                    super.onConfigurationChanged(newConfig)
                    post { clampBubble() }
                }
            }
            bubble.orientation = LinearLayout.VERTICAL
            bubble.layoutDirection = View.LAYOUT_DIRECTION_LTR
            val bParams = baseParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT).apply {
                x = dp(12f)
                y = dp(120f)
            }
            bubbleView = bubble
            bubbleParams = bParams
            render()
            wm.addView(bubble, bParams)
            true
        } catch (e: Exception) {
            dismiss()
            false
        }
    }

    fun dismiss() {
        bubbleView?.let { try { wm.removeViewImmediate(it) } catch (e: Exception) { } }
        drawView?.let { try { wm.removeViewImmediate(it) } catch (e: Exception) { } }
        bubbleView = null
        bubbleParams = null
        drawView = null
        drawParams = null
        expanded = false
        penOn = false
    }

    private fun baseParams(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.LEFT }

    private fun setPen(on: Boolean) {
        penOn = on
        val view = drawView ?: return
        val p = drawParams ?: return
        view.finishStroke()
        if (on) {
            p.flags = p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            p.alpha = 1f
        } else {
            // Android 12+ blocks touches through a non-touchable overlay unless its alpha is <= 0.8.
            p.flags = p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            p.alpha = PASS_THROUGH_ALPHA
        }
        try { wm.updateViewLayout(view, p) } catch (e: Exception) { }
    }

    private fun render() {
        val root = bubbleView ?: return
        root.removeAllViews()
        val size = store.bubbleSize.coerceIn(40f, 96f)

        val main = circle(size, 0xFF7C3AED.toInt(), "●", 0xFFFFFFFF.toInt(), "حباب ضبط") {
            if (expanded) setPen(false)
            expanded = !expanded
            render()
        }
        main.alpha = store.bubbleOpacity.coerceIn(0.3f, 1f)
        makeDraggable(main)
        root.addView(main, itemParams(size))

        if (expanded) {
            if (store.penEnabled) {
                val pen = circle(44f, if (penOn) 0xFF7C3AED.toInt() else 0xEE1F1B2E.toInt(), "✏️", Color.WHITE, "قلم") {
                    setPen(!penOn)
                    render()
                }
                root.addView(pen, itemParams(44f))
            }
            if (penOn) root.addView(palette())
            val stop = circle(44f, 0xFFDC2626.toInt(), "■", Color.WHITE, "توقف ضبط") { onStop() }
            root.addView(stop, itemParams(44f))
        }
        root.post { clampBubble() }
    }

    /** Six color dots followed by Clear All, shown right below the pen button. */
    private fun palette(): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            background = GradientDrawable().apply {
                setColor(0xCC14101F.toInt())
                cornerRadius = dp(22f).toFloat()
            }
        }
        for (c in colors) {
            val dot = View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                    // Ring around the selected color: white (purple around the white dot).
                    if (c == selectedColor) {
                        setStroke(dp(3f), if (c == Color.WHITE) 0xFF7C3AED.toInt() else Color.WHITE)
                    }
                }
                setOnClickListener {
                    selectedColor = c
                    render()
                }
            }
            row.addView(dot, LinearLayout.LayoutParams(dp(30f), dp(30f)).apply { marginEnd = dp(5f) })
        }
        val clear = TextView(context).apply {
            text = "Clear All"
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(8f), 0, dp(8f), 0)
            background = GradientDrawable().apply {
                setColor(0xFF4C1D95.toInt())
                cornerRadius = dp(15f).toFloat()
            }
            setOnClickListener { drawView?.clear() }
        }
        row.addView(clear, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(30f)))
        return row
    }

    private fun itemParams(sizeDp: Float) =
        LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply { bottomMargin = dp(6f) }

    private fun circle(sizeDp: Float, fill: Int, label: String, labelColor: Int, description: String, click: () -> Unit) =
        TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, sizeDp * 0.42f)
            setTextColor(labelColor)
            contentDescription = description
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(fill)
            }
            setOnClickListener { click() }
        }

    @SuppressLint("ClickableViewAccessibility")
    private fun makeDraggable(handle: View) {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        handle.setOnTouchListener { v, e ->
            val p = bubbleParams ?: return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = p.x
                    startY = p.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (dragging || abs(dx) > slop || abs(dy) > slop) {
                        dragging = true
                        p.x = startX + dx.toInt()
                        p.y = startY + dy.toInt()
                        clampBubble()
                    }
                }
                MotionEvent.ACTION_UP -> if (!dragging) v.performClick()
            }
            true
        }
    }

    private fun clampBubble() {
        val v = bubbleView ?: return
        val p = bubbleParams ?: return
        val m = context.resources.displayMetrics
        p.x = p.x.coerceIn(0, (m.widthPixels - v.width).coerceAtLeast(0))
        p.y = p.y.coerceIn(0, (m.heightPixels - v.height).coerceAtLeast(0))
        if (v.isAttachedToWindow) {
            try { wm.updateViewLayout(v, p) } catch (e: Exception) { }
        }
    }

    private inner class DrawView(c: Context) : View(c) {
        private val strokes = ArrayList<Pair<Path, Paint>>()
        private var current: Path? = null
        private var lastX = 0f
        private var lastY = 0f

        fun clear() {
            strokes.clear()
            current = null
            invalidate()
        }

        fun finishStroke() {
            current = null
        }

        override fun onDraw(canvas: Canvas) {
            for ((path, paint) in strokes) canvas.drawPath(path, paint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (!penOn) return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val path = Path().apply {
                        moveTo(e.x, e.y)
                        lineTo(e.x + 0.1f, e.y) // a single tap leaves a dot
                    }
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = selectedColor
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                        strokeWidth = store.penWidth.coerceIn(2f, 24f)
                    }
                    strokes.add(path to paint)
                    current = path
                    lastX = e.x
                    lastY = e.y
                }
                MotionEvent.ACTION_MOVE -> {
                    val path = current ?: return true
                    path.quadTo(lastX, lastY, (lastX + e.x) / 2f, (lastY + e.y) / 2f)
                    lastX = e.x
                    lastY = e.y
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    current?.lineTo(e.x, e.y)
                    current = null
                }
            }
            invalidate()
            return true
        }
    }

    private companion object {
        const val PASS_THROUGH_ALPHA = 0.8f
    }
}
