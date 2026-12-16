package com.elvi.tvremote.ui

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.FutureTask

@RunWith(AndroidJUnit4::class)
class TouchpadViewTest {
    @Test fun tapSelectsOnceAndCancelledOrHeldTouchesNeverSelect() = withPad {
        touch(MotionEvent.ACTION_DOWN)
        touch(MotionEvent.ACTION_UP, x = 121)
        touch(MotionEvent.ACTION_DOWN)
        touch(MotionEvent.ACTION_CANCEL)
        touch(MotionEvent.ACTION_UP)
        touch(MotionEvent.ACTION_DOWN)
        touch(MotionEvent.ACTION_UP, duration = ViewConfiguration.getLongPressTimeout() + 100)

        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_CENTER), keys)
        assertEquals(listOf(true, false, true, false, true, false), interception)
    }

    @Test fun shortSwipesFinishOnUpWithoutSendingAnExtraOk() = withPad {
        for ((x, y) in listOf(120 to 56, 120 to 144, 76 to 100, 164 to 100)) {
            touch(MotionEvent.ACTION_DOWN)
            touch(MotionEvent.ACTION_UP, x, y)
        }
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT), keys)
    }

    @Test fun longSwipeRepeatsByDistanceAndDiscardsCrossAxisDrift() = withPad {
        touch(MotionEvent.ACTION_DOWN, x = 20)
        touch(MotionEvent.ACTION_MOVE, x = 70, y = 108)
        touch(MotionEvent.ACTION_MOVE, x = 190, y = 124)
        touch(MotionEvent.ACTION_UP, x = 190, y = 124)
        assertEquals(List(3) { KeyEvent.KEYCODE_DPAD_RIGHT }, keys)
        assertEquals(listOf(true, false), interception)
    }

    @Test fun secondPointerInvalidatesTheWholeGesture() = withPad {
        touch(MotionEvent.ACTION_DOWN)
        val pointers = Array(2) { MotionEvent.PointerProperties().apply { id = it } }
        val coords = Array(2) { MotionEvent.PointerCoords().apply { x = 100f; y = 80f } }
        val event = MotionEvent.obtain(start, start + 20, MotionEvent.ACTION_POINTER_DOWN or
            (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, pointers, coords,
            0, 0, 1f, 1f, 0, 0, 0, 0)
        try { pad.dispatchTouchEvent(event) } finally { event.recycle() }
        touch(MotionEvent.ACTION_MOVE, x = 230)
        touch(MotionEvent.ACTION_UP, x = 230)
        assertTrue(keys.isEmpty())
        assertEquals(listOf(true, false), interception)
    }

    @Test fun disconnectInvalidatesAnInFlightTouchEvenIfThePadIsReenabled() = withPad {
        touch(MotionEvent.ACTION_DOWN)
        pad.isEnabled = false
        assertFalse(pad.performClick())
        assertFalse(pad.performAccessibilityAction(AccessibilityAction.ACTION_SCROLL_DOWN.id, null))
        pad.isEnabled = true
        touch(MotionEvent.ACTION_UP)
        assertTrue(keys.isEmpty())
        assertEquals(listOf(true, false), interception)
    }

    @Test fun keyboardAndAccessibilityExposeTheSameFiveCommands() = withPad {
        pad.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
        pad.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT))
        val info = pad.createAccessibilityNodeInfo()
        for (action in listOf(AccessibilityAction.ACTION_SCROLL_UP, AccessibilityAction.ACTION_SCROLL_RIGHT,
            AccessibilityAction.ACTION_SCROLL_DOWN, AccessibilityAction.ACTION_SCROLL_LEFT,
            AccessibilityAction.ACTION_CLICK)) {
            assertTrue(info.actionList.any { it.id == action.id && !it.label.isNullOrEmpty() })
            assertTrue(pad.performAccessibilityAction(action.id, null))
        }
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_CENTER), keys)
    }

    private fun withPad(block: Fixture.() -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val task = FutureTask { Fixture(instrumentation.targetContext).block() }
        instrumentation.runOnMainSync(task)
        task.get()
    }

    private class Fixture(context: Context) {
        val start = SystemClock.uptimeMillis()
        val keys = mutableListOf<Int>()
        val interception = mutableListOf<Boolean>()
        val pad = TouchpadView(context) { keys.add(it) }
        private val scale = context.resources.displayMetrics.density

        init {
            val parent = object : FrameLayout(context) {
                override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
                    interception.add(disallowIntercept)
                    super.requestDisallowInterceptTouchEvent(disallowIntercept)
                }
            }
            parent.addView(pad)
            pad.layout(0, 0, context.dp(240), context.dp(204))
        }

        fun touch(action: Int, x: Int = 120, y: Int = 100, duration: Int = 80) {
            val event = MotionEvent.obtain(start, start + duration, action, x * scale, y * scale, 0)
            try { pad.dispatchTouchEvent(event) } finally { event.recycle() }
        }
    }
}
