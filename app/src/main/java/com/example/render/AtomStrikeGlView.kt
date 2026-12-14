package com.example.render

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.View
import com.example.R
import com.example.game.GameSimulation

@SuppressLint("ViewConstructor")
class AtomStrikeGlView(
    context: Context,
    private val simulation: GameSimulation
) : GLSurfaceView(context) {

    val renderer: AtomStrikeRenderer

    private val rayHit = FloatArray(3)

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 0, 16, 0)
        preserveEGLContextOnPause = true
        contentDescription = context.getString(R.string.battlefield_content_description)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        renderer = AtomStrikeRenderer(context, simulation)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (renderer.screenToTerrain(event.x, event.y, rayHit)) {
                    simulation.onBattlefieldTouchDown(rayHit[0], rayHit[1], rayHit[2])
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (renderer.screenToTerrain(event.x, event.y, rayHit)) {
                    simulation.onBattlefieldTouchMove(rayHit[0], rayHit[1], rayHit[2])
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                simulation.onBattlefieldTouchUp()
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                simulation.onBattlefieldTouchUp()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
