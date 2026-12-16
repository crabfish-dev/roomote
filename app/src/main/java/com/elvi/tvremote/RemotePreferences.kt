package com.elvi.tvremote

import android.content.Context
import android.view.KeyEvent

internal enum class Appearance(val label: String) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark")
}

internal data class Shortcut(val key: Int, val label: String)

internal enum class RemoteButton(val title: String, val choices: List<Shortcut>, val fallback: String) {
    INPUT("Input", listOf(
        Shortcut(KeyEvent.KEYCODE_TV_INPUT, "Input"),
        Shortcut(KeyEvent.KEYCODE_TV_INPUT_HDMI_1, "HDMI 1"),
        Shortcut(KeyEvent.KEYCODE_TV_INPUT_HDMI_2, "HDMI 2"),
        Shortcut(KeyEvent.KEYCODE_TV_INPUT_HDMI_3, "HDMI 3"),
        Shortcut(KeyEvent.KEYCODE_TV_INPUT_HDMI_4, "HDMI 4"),
        Shortcut(KeyEvent.KEYCODE_TV, "Live TV"),
    ), "If your TV ignores these keys, press Home, find Inputs with the arrows and press OK."),
    MENU("Menu", listOf(
        Shortcut(KeyEvent.KEYCODE_MENU, "Menu"),
        Shortcut(KeyEvent.KEYCODE_SETTINGS, "Settings"),
        Shortcut(KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU, "Media menu"),
        Shortcut(KeyEvent.KEYCODE_TV_CONTENTS_MENU, "Contents"),
    ), "If your TV ignores these keys, press Home, find the Settings gear with the arrows and press OK.");

    val default get() = choices.first()
}

/** Appearance and navigation belong to the phone. Button overrides belong to one paired TV. */
internal class RemotePreferences(context: Context) {
    private val prefs = context.getSharedPreferences("roomote.controls", Context.MODE_PRIVATE)

    var appearance: Appearance
        get() = Appearance.entries.find { it.name == prefs.getString("theme", null) } ?: Appearance.SYSTEM
        set(value) = prefs.edit().putString("theme", value.name).apply()

    var touchpad: Boolean
        get() = prefs.getBoolean("touchpad", false)
        set(value) = prefs.edit().putBoolean("touchpad", value).apply()

    fun shortcut(tvId: String?, button: RemoteButton): Shortcut {
        if (tvId == null) return button.default
        val key = prefs.getInt("$tvId.${button.name}", button.default.key)
        return button.choices.find { it.key == key } ?: button.default
    }

    fun setShortcut(tvId: String, button: RemoteButton, shortcut: Shortcut) {
        require(shortcut in button.choices)
        val name = "$tvId.${button.name}"
        val edit = prefs.edit()
        if (shortcut == button.default) edit.remove(name) else edit.putInt(name, shortcut.key)
        edit.apply()
    }

    fun forget(tvId: String) {
        val edit = prefs.edit()
        RemoteButton.entries.forEach { edit.remove("$tvId.${it.name}") }
        edit.apply()
    }
}
