/**
 * CompassView.kt
 *
 * Custom [View] that renders a rotating compass rose and a Qibla needle using Canvas.
 *
 * Drawing layers (bottom → top):
 *  1. Compass background circle
 *  2. Cardinal direction marks + degree tick marks (rotated by compassRotation)
 *  3. N / S / E / W labels (counter-rotated to stay upright)
 *  4. Qibla needle (green triangle + Kaaba square at tip)
 *  5. Centre dot
 *
 * Package: com.dursunkatar.kibleyon.ui
 */
package com.dursunkatar.kibleyon.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/**
 * Circular compass widget that visually represents device heading and Qibla direction.
 */
class CompassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // ──────────────────────────────────────────────────────────────────────
    // State
    // ──────────────────────────────────────────────────────────────────────

    /** Rotation applied to the compass rose dial (negative azimuth). */
    private var compassRotation: Float = 0f

    /** Rotation applied to the Qibla needle from the 12-o'clock position. */
    private var needleRotation: Float = 0f

    /** Controls Qibla needle visibility; hidden until a location fix is available. */
    private var isNeedleVisible: Boolean = false

    // ──────────────────────────────────────────────────────────────────────
    // Paints
    // ──────────────────────────────────────────────────────────────────────

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1A1A2E")
        style = Paint.Style.FILL
    }

    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E0E0E0")
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#AAAAAA")
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private val majorTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E0E0E0")
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    private val cardinalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val northPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E53935")
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4CAF50")
        style = Paint.Style.FILL
    }

    private val needleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#388E3C")
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private val kaabaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD700")
        style = Paint.Style.FILL
    }

    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val centerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#555555")
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    // ──────────────────────────────────────────────────────────────────────
    // Measurement
    // ──────────────────────────────────────────────────────────────────────

    /** Ensures the view is always square (min of measured width and height). */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = min(
            MeasureSpec.getSize(widthMeasureSpec),
            MeasureSpec.getSize(heightMeasureSpec)
        )
        val spec = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)
        super.onMeasure(spec, spec)
    }

    // ──────────────────────────────────────────────────────────────────────
    // Drawing
    // ──────────────────────────────────────────────────────────────────────

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val cx = width / 2f
        val cy = height / 2f
        val radius = min(width, height) / 2f - 16f

        // 1. Background circle
        canvas.drawCircle(cx, cy, radius, backgroundPaint)
        canvas.drawCircle(cx, cy, radius, rimPaint)

        // 2–3. Compass rose (rotates with device heading)
        canvas.save()
        canvas.rotate(compassRotation, cx, cy)
        drawCompassRose(canvas, cx, cy, radius)
        canvas.restore()

        // 4. Qibla needle (independent rotation, only when location available)
        if (isNeedleVisible) {
            canvas.save()
            canvas.rotate(needleRotation, cx, cy)
            drawQiblaNeedle(canvas, cx, cy, radius)
            canvas.restore()
        }

        // 5. Centre dot (always on top, never rotated)
        canvas.drawCircle(cx, cy, radius * 0.04f, centerPaint)
        canvas.drawCircle(cx, cy, radius * 0.04f, centerRimPaint)
    }

    /**
     * Draws tick marks, degree markers and cardinal labels on the rotating rose layer.
     * N/S/E/W labels are counter-rotated so they always read upright.
     */
    private fun drawCompassRose(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val fontSize = radius * 0.13f
        cardinalPaint.textSize = fontSize
        northPaint.textSize = fontSize

        val cardinals = mapOf(0f to "N", 90f to "E", 180f to "S", 270f to "W")

        // Draw 72 ticks (every 5°)
        for (deg in 0 until 360 step 5) {
            val isMajor = deg % 30 == 0
            val isCardinal = deg % 90 == 0
            val tickLen = when {
                isCardinal -> radius * 0.14f
                isMajor -> radius * 0.10f
                else -> radius * 0.06f
            }
            val paint = if (isMajor || isCardinal) majorTickPaint else tickPaint

            canvas.save()
            canvas.rotate(deg.toFloat(), cx, cy)
            canvas.drawLine(cx, cy - radius, cx, cy - radius + tickLen, paint)
            canvas.restore()
        }

        // Cardinal labels — counter-rotated to remain readable
        cardinals.forEach { (angle, label) ->
            canvas.save()
            canvas.rotate(angle, cx, cy)
            val labelY = cy - radius + fontSize * 1.6f + radius * 0.14f
            // Counter-rotate the label so it stays upright
            canvas.rotate(-angle, cx, labelY)
            val paint = if (label == "N") northPaint else cardinalPaint
            canvas.drawText(label, cx, labelY + fontSize * 0.35f, paint)
            canvas.restore()
        }
    }

    /**
     * Draws a green arrow pointing toward Mecca, with a small golden Kaaba square at the tip.
     * Needle occupies ~40% of the radius from centre to tip.
     */
    private fun drawQiblaNeedle(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val needleLength = radius * 0.72f
        val needleWidth = radius * 0.065f
        val tailLength = radius * 0.28f
        val kaabaSide = radius * 0.07f

        // Arrow triangle path (pointing up = toward 12-o'clock = Qibla)
        val arrowPath = Path().apply {
            moveTo(cx, cy - needleLength)                      // tip
            lineTo(cx - needleWidth, cy + tailLength * 0.3f)   // bottom-left
            lineTo(cx, cy + tailLength * 0.5f)                 // bottom centre indent
            lineTo(cx + needleWidth, cy + tailLength * 0.3f)   // bottom-right
            close()
        }

        canvas.drawPath(arrowPath, needlePaint)
        canvas.drawPath(arrowPath, needleStrokePaint)

        // Kaaba square at needle tip
        val tipX = cx - kaabaSide / 2f
        val tipY = cy - needleLength - kaabaSide
        canvas.drawRect(tipX, tipY, tipX + kaabaSide, tipY + kaabaSide, kaabaPaint)
    }

    // ──────────────────────────────────────────────────────────────────────
    // Public setters (called by MainActivity via updateUi)
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Updates the compass rose dial rotation and triggers a redraw.
     *
     * @param rotation Degrees to rotate; equals -deviceAzimuth.
     */
    fun setCompassRotation(rotation: Float) {
        compassRotation = rotation
        invalidate()
    }

    /**
     * Updates the Qibla needle rotation and triggers a redraw.
     *
     * @param rotation Degrees clockwise from 12-o'clock.
     */
    fun setNeedleRotation(rotation: Float) {
        needleRotation = rotation
        invalidate()
    }

    /**
     * Shows or hides the Qibla needle and triggers a redraw.
     *
     * @param visible `true` once a valid location fix has been received.
     */
    fun setNeedleVisible(visible: Boolean) {
        isNeedleVisible = visible
        invalidate()
    }
}
