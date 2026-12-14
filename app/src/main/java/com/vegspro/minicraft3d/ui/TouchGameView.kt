package com.vegspro.minicraft3d.ui

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import com.vegspro.minicraft3d.game.ControlSettings
import com.vegspro.minicraft3d.game.GameEngine
import com.vegspro.minicraft3d.render.VoxelRenderer

/**
 * GLSurfaceView with proper multi-touch:
 * - Left half / joystick zone: movement
 * - Right half: look
 * Pointer IDs tracked independently so walk + look work together.
 */
@SuppressLint("ClickableViewAccessibility")
class TouchGameView(
    context: Context,
    private val engine: GameEngine,
    private val controls: ControlSettings
) : GLSurfaceView(context) {

    private var lookPointerId = -1
    private var movePointerId = -1
    private var lastLookX = 0f
    private var lastLookY = 0f
    private var moveOriginX = 0f
    private var moveOriginY = 0f

    // PE-style button zones (screen coords, set from layout)
    var jumpLeft = 0f
    var jumpTop = 0f
    var jumpRight = 0f
    var jumpBottom = 0f
    var breakLeft = 0f
    var breakTop = 0f
    var breakRight = 0f
    var breakBottom = 0f
    var placeLeft = 0f
    var placeTop = 0f
    var placeRight = 0f
    var placeBottom = 0f

    private var jumpPointerId = -1
    private var breakPointerId = -1

    init {
        setEGLContextClientVersion(2)
        val renderer = VoxelRenderer(
            world = engine.world,
            player = engine.player,
            mobs = engine.mobs,
            otherPlayers = { engine.network?.remotePlayers?.values?.toList() ?: emptyList() }
        )
        engine.renderer = renderer
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val index = event.actionIndex
        val id = event.getPointerId(index)
        val x = event.getX(index)
        val y = event.getY(index)
        val mid = width / 2f

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                when {
                    inRect(x, y, jumpLeft, jumpTop, jumpRight, jumpBottom) -> {
                        jumpPointerId = id
                        engine.jumpHeld = true
                        engine.jumpPressed = true
                    }
                    inRect(x, y, breakLeft, breakTop, breakRight, breakBottom) -> {
                        breakPointerId = id
                        engine.breakHeld = true
                        engine.attackPressed = true
                    }
                    inRect(x, y, placeLeft, placeTop, placeRight, placeBottom) -> {
                        engine.placePressed = true
                    }
                    x < mid && movePointerId < 0 -> {
                        movePointerId = id
                        moveOriginX = x
                        moveOriginY = y
                        engine.moveForward = 0f
                        engine.moveStrafe = 0f
                    }
                    x >= mid && lookPointerId < 0 -> {
                        lookPointerId = id
                        lastLookX = x
                        lastLookY = y
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val pid = event.getPointerId(i)
                    val px = event.getX(i)
                    val py = event.getY(i)
                    when (pid) {
                        lookPointerId -> {
                            engine.lookDx += px - lastLookX
                            engine.lookDy += py - lastLookY
                            lastLookX = px
                            lastLookY = py
                        }
                        movePointerId -> {
                            val maxR = 120f
                            var dx = (px - moveOriginX) / maxR
                            var dy = (py - moveOriginY) / maxR
                            val len = kotlin.math.sqrt(dx * dx + dy * dy)
                            if (len > 1f) {
                                dx /= len
                                dy /= len
                            }
                            engine.moveStrafe = dx
                            engine.moveForward = -dy
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                when (id) {
                    lookPointerId -> lookPointerId = -1
                    movePointerId -> {
                        movePointerId = -1
                        engine.moveForward = 0f
                        engine.moveStrafe = 0f
                    }
                    jumpPointerId -> {
                        jumpPointerId = -1
                        engine.jumpHeld = false
                    }
                    breakPointerId -> {
                        breakPointerId = -1
                        engine.breakHeld = false
                    }
                }
            }
        }
        return true
    }

    private fun inRect(x: Float, y: Float, l: Float, t: Float, r: Float, b: Float): Boolean {
        if (r <= l || b <= t) return false
        return x in l..r && y in t..b
    }

    fun updateButtonZones(
        jumpL: Float, jumpT: Float, jumpR: Float, jumpB: Float,
        breakL: Float, breakT: Float, breakR: Float, breakB: Float,
        placeL: Float, placeT: Float, placeR: Float, placeB: Float
    ) {
        jumpLeft = jumpL; jumpTop = jumpT; jumpRight = jumpR; jumpBottom = jumpB
        breakLeft = breakL; breakTop = breakT; breakRight = breakR; breakBottom = breakB
        placeLeft = placeL; placeTop = placeT; placeRight = placeR; placeBottom = placeB
    }
}
