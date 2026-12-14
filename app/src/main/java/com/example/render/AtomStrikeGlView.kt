package com.example.render

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import com.example.game.GameSimulation

@SuppressLint("ViewConstructor")
class AtomStrikeGlView(
    context: Context,
    private val simulation: GameSimulation,
) : GLSurfaceView(context) {
    val renderer: AtomStrikeRenderer

    private val rayBuffer = FloatArray(6)
    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID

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
                val index = event.actionIndex
                activePointerId = event.getPointerId(index)
                if (renderer.screenToRay(event.getX(index), event.getY(index), rayBuffer)) {
                    simulation.onBattlefieldRayDown(
                        rayBuffer[0],
                        rayBuffer[1],
                        rayBuffer[2],
                        rayBuffer[3],
                        rayBuffer[4],
                        rayBuffer[5],
                    )
                }
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                    activePointerId = event.getPointerId(index)
                    if (renderer.screenToRay(event.getX(index), event.getY(index), rayBuffer)) {
                        simulation.onBattlefieldRayDown(
                            rayBuffer[0],
                            rayBuffer[1],
                            rayBuffer[2],
                            rayBuffer[3],
                            rayBuffer[4],
                            rayBuffer[5],
                        )
                    }
                } else if (renderer.screenToRay(event.getX(index), event.getY(index), rayBuffer)) {
                    simulation.onBattlefieldSecondaryTapRay(
                        rayBuffer[0],
                        rayBuffer[1],
                        rayBuffer[2],
                        rayBuffer[3],
                        rayBuffer[4],
                        rayBuffer[5],
                    )
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
                    val index = event.findPointerIndex(activePointerId)
                    if (index >= 0 && renderer.screenToRay(event.getX(index), event.getY(index), rayBuffer)) {
                        simulation.onBattlefieldRayMove(
                            rayBuffer[0],
                            rayBuffer[1],
                            rayBuffer[2],
                            rayBuffer[3],
                            rayBuffer[4],
                            rayBuffer[5],
                        )
                    }
                }
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val actionIndex = event.actionIndex
                val liftedPointerId = event.getPointerId(actionIndex)
                if (liftedPointerId == activePointerId) {
                    val newIndex = if (actionIndex == 0) 1 else 0
                    if (newIndex < event.pointerCount) {
                        activePointerId = event.getPointerId(newIndex)
                        if (renderer.screenToRay(event.getX(newIndex), event.getY(newIndex), rayBuffer)) {
                            simulation.onBattlefieldRayMove(
                                rayBuffer[0],
                                rayBuffer[1],
                                rayBuffer[2],
                                rayBuffer[3],
                                rayBuffer[4],
                                rayBuffer[5],
                            )
                        }
                    } else {
                        activePointerId = MotionEvent.INVALID_POINTER_ID
                        simulation.onBattlefieldTouchUp()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activePointerId = MotionEvent.INVALID_POINTER_ID
                simulation.onBattlefieldTouchUp()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
