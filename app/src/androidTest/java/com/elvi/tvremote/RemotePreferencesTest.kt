package com.elvi.tvremote

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RemotePreferencesTest {
    private val base = InstrumentationRegistry.getInstrumentation().targetContext
    private val fileName = "roomote.control_test.${UUID.randomUUID()}"
    private val context = object : ContextWrapper(base) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            baseContext.getSharedPreferences(fileName, mode)
    }

    @After fun clear() { base.deleteSharedPreferences(fileName) }

    @Test fun defaultsAreStandardUntilChangedThenSurviveAnAddressChange() {
        val first = TvDevice(UUID.randomUUID().toString(), "TV", "192.0.2.1", saved = true)
        val next = first.copy(host = "192.0.2.2")
        val other = first.copy(id = UUID.randomUUID().toString())
        val controls = RemotePreferences(context)
        val input = RemoteButton.INPUT
        val menu = RemoteButton.MENU
        assertEquals(KeyEvent.KEYCODE_TV_INPUT, controls.shortcut(first.id, input).key)
        assertEquals(KeyEvent.KEYCODE_MENU, controls.shortcut(first.id, menu).key)
        assertEquals(Appearance.SYSTEM, controls.appearance)
        assertFalse(controls.touchpad)
        controls.appearance = Appearance.DARK
        controls.touchpad = true
        controls.setShortcut(first.id, input, input.choices.single { it.key == KeyEvent.KEYCODE_TV_INPUT_HDMI_2 })
        controls.setShortcut(first.id, menu, menu.choices.single { it.key == KeyEvent.KEYCODE_SETTINGS })

        val restored = RemotePreferences(context)
        assertEquals(KeyEvent.KEYCODE_TV_INPUT_HDMI_2, restored.shortcut(next.id, input).key)
        assertEquals(KeyEvent.KEYCODE_SETTINGS, restored.shortcut(next.id, menu).key)
        assertEquals(KeyEvent.KEYCODE_TV_INPUT, restored.shortcut(other.id, input).key)
        assertEquals(KeyEvent.KEYCODE_MENU, restored.shortcut(other.id, menu).key)
        restored.setShortcut(next.id, input, input.default)
        assertEquals(KeyEvent.KEYCODE_TV_INPUT, restored.shortcut(next.id, input).key)
        assertEquals(KeyEvent.KEYCODE_SETTINGS, restored.shortcut(next.id, menu).key)
        restored.forget(next.id)
        assertEquals(KeyEvent.KEYCODE_MENU, restored.shortcut(first.id, menu).key)
        assertEquals(Appearance.DARK, restored.appearance)
        assertTrue(restored.touchpad)
    }

    @Test fun shortcutsRestrictKeysToTheChosenButton() {
        val controls = RemotePreferences(context)
        val id = UUID.randomUUID().toString()
        val input = RemoteButton.INPUT
        val result = runCatching { controls.setShortcut(id, input, RemoteButton.MENU.default) }
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        assertEquals(KeyEvent.KEYCODE_TV_INPUT, controls.shortcut(id, input).key)
    }
}
