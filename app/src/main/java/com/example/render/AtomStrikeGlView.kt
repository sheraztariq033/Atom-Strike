package com.example.render

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import com.example.game.GameSimulation

@SuppressLint("ViewConstructor")
class AtomStrikeGlView(
    context: Context,
    private val simulation: GameSimulation
) : GLSurfaceView(context) {

    val renderer: AtomStrikeRenderer

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 0, 16, 0)
        preserveEGLContextOnPause = true
        renderer = AtomStrikeRenderer(context, simulation)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                simulation.onBattlefieldScreenTouchDown(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                simulation.onBattlefieldScreenTouchMove(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                simulation.onBattlefieldTouchUp()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
