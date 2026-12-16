package com.elvi.tvremote.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

enum class RoomoteStyle(
    val ink: Int, val muted: Int, val background: Int, val surface: Int, val border: Int,
    val accent: Int, val accentLight: Int, val white: Int, val green: Int,
) {
    LIGHT(
        Color.rgb(31, 43, 54), Color.rgb(95, 103, 103), Color.rgb(248, 247, 242),
        Color.rgb(239, 239, 232), Color.rgb(223, 225, 217), Color.rgb(166, 75, 46),
        Color.rgb(250, 231, 218), Color.rgb(255, 255, 252), Color.rgb(67, 112, 86),
    ),
    DARK(
        Color.rgb(242, 241, 234), Color.rgb(180, 186, 189), Color.rgb(18, 22, 26),
        Color.rgb(33, 39, 45), Color.rgb(55, 63, 70), Color.rgb(255, 170, 137),
        Color.rgb(63, 42, 37), Color.rgb(42, 49, 56), Color.rgb(139, 218, 173),
    ),
}

val Context.palette: RoomoteStyle
    get() = if (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
        RoomoteStyle.DARK else RoomoteStyle.LIGHT
