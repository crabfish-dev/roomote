package com.elvi.tvremote.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import kotlin.math.abs

/** A relative navigation surface. It sends the same five keys as the button pad. */
class TouchpadView(context: Context, private val onKey: (Int) -> Unit) : View(context) {
    private enum class Direction(val key: Int, val action: AccessibilityAction, val label: String) {
        UP(KeyEvent.KEYCODE_DPAD_UP, AccessibilityAction.ACTION_SCROLL_UP, "Move up"),
        RIGHT(KeyEvent.KEYCODE_DPAD_RIGHT, AccessibilityAction.ACTION_SCROLL_RIGHT, "Move right"),
        DOWN(KeyEvent.KEYCODE_DPAD_DOWN, AccessibilityAction.ACTION_SCROLL_DOWN, "Move down"),
        LEFT(KeyEvent.KEYCODE_DPAD_LEFT, AccessibilityAction.ACTION_SCROLL_LEFT, "Move left")
    }

    private val colors = context.palette
    private val density = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val firstStep = maxOf(22f * density, slop * 1.5f)
    private val repeatStep = maxOf(54f * density, firstStep)
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var anchorX = 0f
    private var anchorY = 0f
    private var tap = false
    private var moved = false
    private var highlight = KeyEvent.KEYCODE_UNKNOWN
    private val clearHighlight = Runnable { highlight = KeyEvent.KEYCODE_UNKNOWN; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val heading = labelPaint(16f, true)
    private val hint = labelPaint(13f, false)
    private val headingSize = heading.textSize
    private val hintSize = hint.textSize
    private var dots = FloatArray(0)

    init {
        background = rounded(colors.surface, 30f, colors.border, context)
        isFocusable = true
        contentDescription = "TV touchpad. Swipe to move, tap for OK."
        setOnClickListener { send(KeyEvent.KEYCODE_DPAD_CENTER) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pointer = event.getPointerId(0)
                anchorX = event.x
                anchorY = event.y
                tap = true
                moved = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP ->
                endGesture()
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (event.pointerCount != 1 || event.getPointerId(0) != pointer) {
                    endGesture()
                    return true
                }
                // A fast swipe can arrive as a single batched event, or even just down/up.
                for (i in 0 until event.historySize) move(event.getHistoricalX(i), event.getHistoricalY(i))
                move(event.x, event.y)
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val click = tap && event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout() &&
                        event.x >= 0 && event.x < width && event.y >= 0 && event.y < height
                    endGesture()
                    if (click) performClick()
                }
            }
        }
        return true
    }

    private fun move(rawX: Float, rawY: Float) {
        val x = rawX.coerceIn(0f, width.toFloat())
        val y = rawY.coerceIn(0f, height.toFloat())
        val dx = x - anchorX
        val dy = y - anchorY
        if (dx * dx + dy * dy > slop * slop) tap = false
        val horizontal = abs(dx) > abs(dy)
        val distance = if (horizontal) dx else dy
        val threshold = if (moved) repeatStep else firstStep
        if (abs(distance) < threshold) return
        val direction = when {
            horizontal && dx > 0 -> Direction.RIGHT
            horizontal -> Direction.LEFT
            dy > 0 -> Direction.DOWN
            else -> Direction.UP
        }
        // Keep unconsumed travel along the dominant axis only. Minor diagonal drift
        // must never accumulate into a second direction or cause a click on release.
        val extraSteps = ((abs(distance) - threshold) / repeatStep).toInt()
        val travel = (threshold + extraSteps * repeatStep) * if (distance > 0) 1f else -1f
        anchorX = if (horizontal) anchorX + travel else x
        anchorY = if (horizontal) y else anchorY + travel
        moved = true
        repeat(1 + extraSteps) { send(direction.key) }
    }

    private fun endGesture() {
        if (pointer != MotionEvent.INVALID_POINTER_ID) parent?.requestDisallowInterceptTouchEvent(false)
        pointer = MotionEvent.INVALID_POINTER_ID
        tap = false
    }

    override fun setEnabled(enabled: Boolean) {
        if (!enabled) endGesture()
        super.setEnabled(enabled)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) endGesture()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) endGesture()
    }

    override fun onDetachedFromWindow() {
        endGesture()
        removeCallbacks(clearHighlight)
        highlight = KeyEvent.KEYCODE_UNKNOWN
        super.onDetachedFromWindow()
    }

    private fun send(code: Int) {
        if (!isEnabled) return
        highlight = code
        invalidate()
        removeCallbacks(clearHighlight)
        postDelayed(clearHighlight, 140)
        onKey(code)
    }

    override fun performClick(): Boolean = isEnabled && super.performClick()

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (isEnabled && Direction.entries.any { it.key == keyCode }) {
            send(keyCode)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun getAccessibilityClassName(): CharSequence = "android.widget.Button"

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (!isEnabled) return
        info.addAction(AccessibilityAction(AccessibilityAction.ACTION_CLICK.id, "OK"))
        Direction.entries.forEach { info.addAction(AccessibilityAction(it.action.id, it.label)) }
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (!isEnabled && action == AccessibilityAction.ACTION_CLICK.id) return false
        val direction = Direction.entries.firstOrNull { it.action.id == action }
            ?: return super.performAccessibilityAction(action, arguments)
        if (!isEnabled) return false
        send(direction.key)
        return true
    }

    private fun labelPaint(sp: Float, bold: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val stride = density * 14f
        val columns = ((w / 2f - density * 16f) / stride).toInt()
        val rows = ((h / 2f - density * 16f) / stride).toInt()
        heading.textSize = headingSize
        val scale = minOf(1f, (w - 84f * density).coerceAtLeast(1f) / heading.measureText(TITLE))
        heading.textSize = headingSize * scale
        hint.textSize = hintSize * scale
        val blankWidth = maxOf(heading.measureText(TITLE), hint.measureText(HINT)) / 2f + 10f * density
        val blankHeight = (heading.fontSpacing + hint.fontSpacing) / 2f + 10f * density
        dots = buildList {
            for (column in -columns..columns) for (row in -rows..rows) {
                val x = column * stride
                val y = row * stride
                if (abs(x) < blankWidth && abs(y) < blankHeight) continue
                if (column == 0 && abs(y) > h / 2f - 40f * density) continue
                if (row == 0 && abs(x) > w / 2f - 40f * density) continue
                add(w / 2f + x)
                add(h / 2f + y)
            }
        }.toFloatArray()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        paint.strokeWidth = density * 2f
        paint.color = colors.muted
        paint.alpha = if (isEnabled) 62 else 35
        canvas.drawPoints(dots, paint)
        for (direction in Direction.entries) {
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(90f * direction.ordinal)
            canvas.translate(0f, 24f * density - if (direction.ordinal % 2 == 0) cy else cx)
            if (isEnabled && direction.key == highlight) {
                paint.color = colors.accentLight
                canvas.drawCircle(0f, 0f, 16f * density, paint)
                paint.color = colors.accent
            } else {
                paint.color = if (isEnabled) colors.ink else colors.muted
            }
            canvas.drawLine(-6f * density, 3f * density, 0f, -3f * density, paint)
            canvas.drawLine(0f, -3f * density, 6f * density, 3f * density, paint)
            canvas.restore()
        }
        heading.color = if (isEnabled) colors.ink else colors.muted
        hint.color = if (isEnabled && highlight == KeyEvent.KEYCODE_DPAD_CENTER) colors.accent else colors.muted
        val gap = 4f * density
        canvas.drawText(TITLE, cx, cy - gap / 2f - heading.descent(), heading)
        canvas.drawText(HINT, cx, cy + gap / 2f - hint.ascent(), hint)
    }

    private companion object {
        const val TITLE = "Swipe to move"
        const val HINT = "Tap for OK"
    }
}
