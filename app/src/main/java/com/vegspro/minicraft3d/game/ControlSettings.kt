package com.vegspro.minicraft3d.game

import android.content.Context

/**
 * Player control preferences — Minecraft PE style vs joystick.
 */
data class ControlSettings(
    /** true = virtual joystick left; false = split-touch D-pad style (tap zones) */
    var useJoystick: Boolean = true,
    /** invert look Y */
    var invertLook: Boolean = false,
    /** look sensitivity multiplier */
    var lookSensitivity: Float = 1f,
    /** auto-jump when walking into blocks (PE-like) */
    var autoJump: Boolean = false
) {
    fun save(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("useJoystick", useJoystick)
            .putBoolean("invertLook", invertLook)
            .putFloat("lookSensitivity", lookSensitivity)
            .putBoolean("autoJump", autoJump)
            .apply()
    }

    companion object {
        private const val PREFS = "minicraft_controls"

        fun load(ctx: Context): ControlSettings {
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return ControlSettings(
                useJoystick = p.getBoolean("useJoystick", true),
                invertLook = p.getBoolean("invertLook", false),
                lookSensitivity = p.getFloat("lookSensitivity", 1f),
                autoJump = p.getBoolean("autoJump", false)
            )
        }
    }
}
