package com.elvi.tvremote.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import com.elvi.tvremote.Appearance
import com.elvi.tvremote.RemotePreferences

private fun Context.switchTrack() = horizontal(this).apply {
    background = rounded(palette.surface, 20f, palette.border, context)
    setPadding(dp(4), dp(4), dp(4), dp(4))
}

internal fun Context.navigationSwitch(dpad: View, pad: TouchpadView, preferences: RemotePreferences): LinearLayout {
    val track = switchTrack()
    val buttons = IconButton(this, Symbol.DPAD, "D-pad")
    val gesture = IconButton(this, Symbol.TOUCHPAD, "Touchpad")

    fun select(touch: Boolean) {
        dpad.visibility = if (touch) View.GONE else View.VISIBLE
        pad.visibility = if (touch) View.VISIBLE else View.GONE
        for (button in listOf(buttons, gesture)) {
            val active = (button === gesture) == touch
            button.isSelected = active
            button.symbolView.tint = if (active) palette.accent else palette.muted
            button.symbolView.invalidate()
            button.background = ripple(this, if (active) palette.white else palette.surface, 16f)
        }
    }
    listOf(buttons, gesture).forEach { button ->
        track.addView(button, LinearLayout.LayoutParams(0, dp(48), 1f))
        button.setOnClickListener {
            preferences.touchpad = button === gesture
            select(preferences.touchpad)
        }
    }
    select(preferences.touchpad)
    return track
}

internal fun Context.appearanceSwitch(preferences: RemotePreferences, onChange: () -> Unit): LinearLayout {
    val track = switchTrack()
    Appearance.entries.forEach { option ->
        val current = preferences.appearance == option
        val label = text(this, option.label, 13f, if (current) palette.accent else palette.muted, current).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            isSelected = current
            isFocusable = true
            background = ripple(context, if (current) palette.white else palette.surface, 16f)
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = "android.widget.RadioButton"
                    info.isCheckable = true
                    info.isChecked = current
                }
            }
            setOnClickListener {
                if (!current) {
                    preferences.appearance = option
                    onChange()
                }
            }
        }
        track.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
    }
    return track
}
